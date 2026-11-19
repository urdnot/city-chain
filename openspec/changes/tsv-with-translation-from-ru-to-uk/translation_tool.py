"""Isolated read-only selection and data checks; not a translator or importer."""
import argparse
import csv
import hashlib
import io
import json
import re
import sqlite3
import unicodedata
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
HOME = Path(__file__).resolve().parent
HEADER = ['geonameid', 'ru_name_id', 'ru_display_name', 'uk_display_name', 'review_status']
LETTERS = set('абвгґдеєжзиіїйклмнопрстуфхцчшщьюя')
SPACES = set(map(chr, [*range(9, 14), 32, 160, 5760, *range(8192, 8203),
                       8232, 8233, 8239, 8287, 12288]))
HYPHENS = set('-‐‑')
APOSTROPHES = set("'’ʼ")
INPUTS = {
    'catalog': ROOT / 'app/src/main/assets/catalog/cities-ru.sqlite',
    'cities': ROOT / 'geo-names/cities5000.txt',
    'names': ROOT / 'geo-names/alternateNamesV2.txt',
    'rules': ROOT / 'codex-artifacts/uk_import_rules.md',
}


def sha256(path):
    with Path(path).open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def normalize(value):
    # NFC before validation allows Ukrainian decomposed letters, not accent removal.
    source = unicodedata.normalize('NFC', value)
    source = source.lower()
    allowed = LETTERS | SPACES | HYPHENS | APOSTROPHES
    for ch in source:
        if ch not in allowed:
            raise ValueError(f'unsupported_character: U+{ord(ch):04X}')
    if not any(ch in LETTERS for ch in source):
        raise ValueError('no_letters')
    key = ''.join(' ' if ch in SPACES else '-' if ch in HYPHENS else
                  "'" if ch in APOSTROPHES else 'г' if ch == 'ґ' else ch
                  for ch in source)
    key = re.sub(' +', ' ', key)
    key = re.sub(r" *([-']) *", r'\1', key).strip(" -'")
    key = re.sub(r"([-'])\1+", r'\1', key)
    return key


def playable(value):
    key = normalize(value)
    last = next((ch for ch in reversed(key) if ch in LETTERS - set('иїйь')), None)
    if last is None:
        raise ValueError('no_playable_letter')
    return key, next(ch for ch in key if ch in LETTERS), last


def name_issue(fields, feature):
    if len(fields) != 10:
        return 'bad_fields'
    if not fields[0].isascii() or not fields[0].isdigit() or int(fields[0]) <= 0:
        return 'bad_name_id'
    if any(flag not in ('', '0', '1') for flag in fields[4:8]):
        return 'bad_flags'
    if fields[7] == '1':
        return 'historic'
    if feature not in ('PPLC', 'PPLA'):
        if fields[6] == '1':
            return 'colloquial'
        if fields[8] or fields[9]:
            return 'dated'
    try:
        playable(fields[3])
    except ValueError as error:
        return str(error)
    return None


def choose_fallback(cities, stream):
    raw, usable, rejected = set(), set(), Counter()
    seen_ids = set()
    raw_rows = 0
    for line_number, line in enumerate(stream, 1):
        fields = line.rstrip('\r\n').split('\t')
        if len(fields) < 3 or fields[2] != 'uk':
            continue
        try:
            city_id = int(fields[1])
        except ValueError:
            rejected['bad_city_id'] += 1
            continue
        if city_id not in cities:
            continue
        raw.add(city_id)
        raw_rows += 1
        if len(fields) == 10 and fields[0].isdigit() and int(fields[0]) > 0:
            name_id = int(fields[0])
            if name_id in seen_ids:
                raise ValueError(f'duplicate relevant UK alternateNameId {name_id}: {line_number}')
            seen_ids.add(name_id)
        reason = name_issue(fields, cities[city_id]['featureCode'])
        if reason:
            rejected[reason] += 1
        else:
            usable.add(city_id)
    missing = set(cities) - usable
    return missing, {
        'ru_cities': len(cities), 'raw_uk_rows': raw_rows, 'raw_uk_cities': len(raw),
        'usable_uk_cities': len(usable), 'no_raw_uk_cities': len(set(cities) - raw),
        'all_uk_rejected_cities': len(raw - usable), 'fallback_cities': len(missing),
        'rejected_uk_rows_by_reason': dict(sorted(rejected.items())),
    }


def json_write(path, value):
    # Never silently overwrite saved decisions or an earlier snapshot.
    text = json.dumps(value, ensure_ascii=False, indent=2) + '\n'
    if path.exists():
        if path.read_text(encoding='utf-8') != text:
            raise ValueError(f'existing file differs: {path}')
        return
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open('x', encoding='utf-8', newline='\n') as stream:
        stream.write(text)


def prepare(out_dir):
    hashes = {key: sha256(path) for key, path in INPUTS.items()}
    with sqlite3.connect(INPUTS['catalog'].resolve().as_uri() + '?mode=ro', uri=True) as db:
        db.row_factory = sqlite3.Row
        cities = {row['id']: dict(row) for row in db.execute(
            "SELECT * FROM cities WHERE id IN (SELECT cityId FROM city_names WHERE language='ru')")}
        ru_names = [dict(row) for row in db.execute(
            "SELECT cityId, nameId, displayName, isCanonical FROM city_names WHERE language='ru' ORDER BY cityId,nameId")]
        metadata = dict(db.execute('SELECT key,value FROM catalog_metadata'))
        english = {row['cityId']: row['displayName'] for row in db.execute(
            "SELECT cityId,displayName FROM city_names WHERE language='en' AND isCanonical=1")}
    with INPUTS['names'].open(encoding='utf-8') as stream:
        missing, stats = choose_fallback(cities, stream)
    source_context = {}
    with INPUTS['cities'].open(encoding='utf-8') as stream:
        for line in stream:
            f = line.rstrip('\r\n').split('\t')
            if len(f) == 19 and f[0].isdigit() and int(f[0]) in missing:
                source_context[int(f[0])] = {'source_name': f[1], 'asciiname': f[2]}
    rows = []
    for row in ru_names:
        city_id = row['cityId']
        if city_id not in missing:
            continue
        city = cities[city_id]
        rows.append({'geonameid': city_id, 'ru_name_id': row['nameId'],
                     'ru_display_name': row['displayName'], 'isCanonical': row['isCanonical'],
                     'context': {**city, **source_context.get(city_id, {}),
                                 'en_name': english.get(city_id)}})
    if hashes != {key: sha256(path) for key, path in INPUTS.items()}:
        raise ValueError('inputs changed during selection')
    stats['ru_names_to_translate'] = len(rows)
    stats['fallback_aliases'] = sum(not row['isCanonical'] for row in rows)
    selection = {'inputs': {k: {'path': str(p.relative_to(ROOT)), 'sha256': hashes[k]}
                            for k, p in INPUTS.items()},
                 'catalog_version': metadata.get('catalog_version'), 'counts': stats, 'rows': rows}
    json_write(out_dir / 'selection.json', selection)
    json_write(out_dir / 'summary.json', {k: v for k, v in selection.items() if k != 'rows'})
    print(json.dumps(stats, ensure_ascii=False))


def validate_rows(rows, selection, partial=False):
    expected = {(r['geonameid'], r['ru_name_id']): r for r in selection['rows']}
    seen, keys, statuses = set(), Counter(), Counter()
    previous = None
    for index, row in enumerate(rows, 2):
        if set(row) != set(HEADER) or any(not isinstance(row[h], str) for h in HEADER):
            raise ValueError(f'bad columns at row {index}')
        if any(any(ch in row[h] for ch in '\t\r\n\x00') for h in HEADER):
            raise ValueError(f'embedded control character at row {index}')
        try:
            pair = int(row['geonameid']), int(row['ru_name_id'])
        except ValueError as error:
            raise ValueError(f'bad IDs at row {index}') from error
        if any(str(n) != row[h] or n <= 0 for n, h in zip(pair, HEADER)):
            raise ValueError(f'noncanonical IDs at row {index}')
        if pair not in expected:
            raise ValueError(f'unexpected RU source {pair}')
        if pair in seen:
            raise ValueError(f'duplicate RU source {pair}')
        if previous is not None and previous >= pair:
            raise ValueError('rows must be sorted by numeric cityId/nameId')
        previous = pair
        if row['ru_display_name'] != expected[pair]['ru_display_name']:
            raise ValueError(f'RU display mismatch: {pair}')
        if row['review_status'] not in ('draft', 'approved'):
            raise ValueError(f'unknown review status: {pair}')
        key, _, _ = playable(row['uk_display_name'])
        seen.add(pair)
        keys[(pair[0], key)] += 1
        statuses[row['review_status']] += 1
    missing = len(expected.keys() - seen)
    if not partial and missing:
        raise ValueError(f'incomplete set: {missing} RU names missing')
    return {'rows': len(seen), 'missing': missing,
            'same_city_uk_key_collisions': sum(n-1 for n in keys.values()),
            'statuses': dict(statuses)}


def load_selection(directory):
    selection = json.loads((directory / 'selection.json').read_text(encoding='utf-8'))
    return selection


def verify_inputs(selection):
    for source in selection['inputs'].values():
        if sha256(ROOT / source['path']) != source['sha256']:
            raise ValueError(f'input changed: {source["path"]}')


def read_tsv(path):
    with path.open(encoding='utf-8-sig', newline='') as stream:
        reader = csv.DictReader(stream, delimiter='\t')
        if reader.fieldnames != HEADER:
            raise ValueError('TSV header differs from contract')
        return list(reader)


def render_tsv(rows):
    stream = io.StringIO(newline='')
    writer = csv.DictWriter(stream, HEADER, delimiter='\t', lineterminator='\n')
    writer.writeheader()
    writer.writerows(rows)
    return stream.getvalue().encode('utf-8')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest='command', required=True)
    p = sub.add_parser('prepare')
    p.add_argument('--work', type=Path, default=HOME / 'work')
    p = sub.add_parser('validate')
    p.add_argument('tsv', type=Path)
    p.add_argument('--partial', action='store_true')
    p.add_argument('--work', type=Path, default=HOME / 'work')
    p = sub.add_parser('assemble')
    p.add_argument('--batches', type=Path, default=HOME / 'work/batches')
    p.add_argument('--work', type=Path, default=HOME / 'work')
    p.add_argument('--output', type=Path, default=ROOT / 'codex-artifacts/uk-catalog-correction-missed-populated-cities.tsv')
    args = parser.parse_args()
    if args.command == 'prepare':
        prepare(args.work)
        return
    selection = load_selection(args.work)
    verify_inputs(selection)
    if args.command == 'validate':
        print(json.dumps(validate_rows(read_tsv(args.tsv), selection, args.partial), ensure_ascii=False))
        return
    rows = []
    for path in sorted(args.batches.glob('*.tsv')):
        part = read_tsv(path)
        if len(part) > 500:
            raise ValueError(f'batch exceeds 500: {path}')
        validate_rows(part, selection, partial=True)
        rows.extend(part)
    rows.sort(key=lambda r: (int(r['geonameid']), int(r['ru_name_id'])))
    result = validate_rows(rows, selection)
    data = render_tsv(rows)
    if args.output.exists():
        if args.output.read_bytes() != data:
            raise ValueError('output already exists and differs; refusing to overwrite manual edits')
    else:
        with args.output.open('xb') as stream:
            stream.write(data)
    print(json.dumps({**result, 'sha256': hashlib.sha256(data).hexdigest()}, ensure_ascii=False))


if __name__ == '__main__':
    main()
