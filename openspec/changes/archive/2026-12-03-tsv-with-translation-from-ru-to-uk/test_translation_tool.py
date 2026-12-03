import copy
import io
import tempfile
import unittest
from pathlib import Path

import translation_tool as tool


def geo(name='Львів', city='1', name_id='1', **flags):
    row = [name_id, city, 'uk', name, '', '', '', '', '', '']
    for key, value in flags.items():
        row[{'preferred': 4, 'short': 5, 'colloquial': 6, 'historic': 7,
             'start': 8, 'end': 9}[key]] = value
    return row


class UkrainianPolicyTest(unittest.TestCase):
    def test_normalization_and_letters(self):
        for source, key, last in [
            ('Ґадяч', 'гадяч', 'ч'), ('Київ', 'київ', 'в'),
            ('Чернівці', 'чернівці', 'і'), ('Стрий', 'стрий', 'р'),
            ('Ізмаїл', 'ізмаїл', 'л'), ('--’’Львів’--', 'львів', 'в'),
            ('А--’’Б', "а-'б", 'б'), ("А-'-Б", "а-'-б", 'б'),
            ('А - - ’ ʼ Б', "а-'б", 'б'), (' А\u00a0\u2003Б ', 'а б', 'б'),
            ('І\u0308', 'ї', None), ('И\u0306', 'й', None),
        ]:
            with self.subTest(source=source):
                self.assertEqual(key, tool.normalize(source))
                self.assertEqual(key, tool.normalize(key))
                if last:
                    self.assertEqual(last, tool.playable(source)[2])
                else:
                    with self.assertRaisesRegex(ValueError, 'no_playable'):
                        tool.playable(source)
        self.assertEqual('г', tool.playable('Ґадяч')[1])
        self.assertEqual('і и ї є е', tool.normalize('І И Ї Є Е'))

    def test_invalid_input_cannot_be_repaired_by_trimming(self):
        for value in ('Київ2', 'Орёл', 'Мoсква', 'А`Б', '!Київ--', 'а\u0301',
                      'ы', 'э', 'ъ', 'А😀', '', ' --’’ '):
            with self.subTest(value=value), self.assertRaises(ValueError):
                tool.playable(value)
        self.assertEqual('иїйь', tool.normalize('Иїйь'))
        with self.assertRaisesRegex(ValueError, 'no_playable'):
            tool.playable('Иїйь')

    def test_name_flags_and_dates_are_ru_analogous(self):
        for feature in ('PPLC', 'PPLA', 'PPL', 'PPLA2', 'PPLA3', 'PPLA4', 'PPLA5', 'PPLCD'):
            self.assertEqual('historic', tool.name_issue(geo(historic='1'), feature))
            self.assertEqual('bad_flags', tool.name_issue(geo(preferred='yes'), feature))
            self.assertEqual('bad_name_id', tool.name_issue(geo(name_id='0'), feature))
            priority = feature in ('PPLC', 'PPLA')
            self.assertEqual(None if priority else 'colloquial',
                             tool.name_issue(geo(colloquial='1'), feature))
            for kwargs in ({'start': 'not-a-date'}, {'end': '2999'}, {'start': '1990'}):
                self.assertEqual(None if priority else 'dated', tool.name_issue(geo(**kwargs), feature))
            self.assertIsNotNone(tool.name_issue(geo('Київ2'), feature))
        self.assertEqual('bad_fields', tool.name_issue(['1'], 'PPLC'))

    def test_absent_rejected_and_usable_names_are_distinguished(self):
        cities = {i: {'featureCode': 'PPL'} for i in range(1, 5)}
        rows = [geo(city='2', name_id='1', historic='1'), geo(city='3', name_id='2'),
                geo('Иїйь', city='4', name_id='3'), geo(city='999', name_id='4')]
        stream = io.StringIO('\n'.join('\t'.join(row) for row in rows))
        missing, stats = tool.choose_fallback(cities, stream)
        self.assertEqual({1, 2, 4}, missing)
        self.assertEqual(1, stats['no_raw_uk_cities'])
        self.assertEqual(2, stats['all_uk_rejected_cities'])
        self.assertEqual(1, stats['usable_uk_cities'])
        self.assertEqual(3, stats['raw_uk_rows'])

    def test_duplicate_relevant_alternate_ids_stop_selection(self):
        stream = io.StringIO('\n'.join('\t'.join(geo()) for _ in range(2)))
        with self.assertRaisesRegex(ValueError, 'duplicate'):
            tool.choose_fallback({1: {'featureCode': 'PPL'}}, stream)


class OutputContractTest(unittest.TestCase):
    def setUp(self):
        self.selection = {'rows': [
            {'geonameid': 1, 'ru_name_id': 10, 'ru_display_name': 'Львов'},
            {'geonameid': 1, 'ru_name_id': 11, 'ru_display_name': 'Львов-город'},
            {'geonameid': 2, 'ru_name_id': 12, 'ru_display_name': 'Львов'},
        ]}
        self.rows = [dict(zip(tool.HEADER, [str(r['geonameid']), str(r['ru_name_id']),
                                           r['ru_display_name'], 'Львів', 'draft']))
                     for r in self.selection['rows']]

    def test_aliases_and_same_keys_do_not_lose_ru_ids(self):
        result = tool.validate_rows(self.rows, self.selection)
        self.assertEqual(3, result['rows'])
        self.assertEqual(0, result['missing'])
        self.assertEqual(1, result['same_city_uk_key_collisions'])
        self.assertEqual({'draft': 3}, result['statuses'])

    def test_missing_duplicate_extra_reordered_source_rejected(self):
        for rows in (self.rows[:-1], self.rows + [self.rows[0]], list(reversed(self.rows))):
            with self.assertRaises(ValueError):
                tool.validate_rows(rows, self.selection)
        for field, value in [('geonameid', '99'), ('ru_name_id', '99'),
                             ('geonameid', '01'), ('ru_display_name', 'ЛЬВОВ'),
                             ('uk_display_name', ''), ('uk_display_name', 'Львів2'),
                             ('uk_display_name', 'А\tБ'), ('review_status', 'APPROVED')]:
            rows = copy.deepcopy(self.rows)
            rows[0][field] = value
            with self.subTest(field=field, value=value), self.assertRaises(ValueError):
                tool.validate_rows(rows, self.selection)
        self.assertEqual(1, tool.validate_rows(self.rows[:-1], self.selection, partial=True)['missing'])

    def test_existing_approved_is_accepted_without_changing_it(self):
        self.rows[0]['review_status'] = 'approved'
        self.assertEqual(1, tool.validate_rows(self.rows, self.selection)['statuses']['approved'])
        self.assertEqual('approved', self.rows[0]['review_status'])

    def test_reproducible_tsv_roundtrip_and_exact_header(self):
        data = tool.render_tsv(self.rows)
        self.assertEqual(data, tool.render_tsv(self.rows))
        self.assertTrue(data.startswith('\t'.join(tool.HEADER).encode('utf-8')))
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / 'batch.tsv'
            path.write_bytes(data)
            self.assertEqual(self.rows, tool.read_tsv(path))
            path.write_text('bad header\n', encoding='utf-8')
            with self.assertRaisesRegex(ValueError, 'header'):
                tool.read_tsv(path)

    def test_snapshot_refuses_to_overwrite_modified_file(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / 'snapshot.json'
            tool.json_write(path, {'source': 'original'})
            tool.json_write(path, {'source': 'original'})
            with self.assertRaisesRegex(ValueError, 'differs'):
                tool.json_write(path, {'source': 'new'})


if __name__ == '__main__':
    unittest.main()
