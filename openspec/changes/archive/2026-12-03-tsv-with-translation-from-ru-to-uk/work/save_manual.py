"""Bind manually proposed lines to an explicit immutable selection slice."""
import json
import sys
from pathlib import Path

HOME = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(HOME))
import translation_tool as t

start, end = map(int, sys.argv[1:3])
proposals_path = HOME / f'work/manual-{start}-{end}.txt'
values = proposals_path.read_text(encoding='utf-8').splitlines()
selection = t.load_selection(HOME / 'work')
source = selection['rows'][start-1:end]
assert len(source) == len(values) == end-start+1, (len(source), len(values))
rows = [dict(zip(t.HEADER, [str(r['geonameid']), str(r['ru_name_id']),
                          r['ru_display_name'], value, 'draft']))
        for r, value in zip(source, values)]
result = t.validate_rows(rows, selection, partial=True)
output = HOME / f'work/batches/root-{start:05}-{end:05}.tsv'
with output.open('xb') as stream:
    stream.write(t.render_tsv(rows))
print(json.dumps(result, ensure_ascii=False))
