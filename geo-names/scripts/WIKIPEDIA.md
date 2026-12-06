# Collect city links by importance

From the repository root, use Python 3.11+ with SQLite 3.37+. No external packages
are required. Keep the published catalog and GeoNames cities5000.txt,
alternateNamesV2.txt and countryInfo.txt in their usual locations. An optional
admin1CodesASCII.txt enables regional cross-checks.

~~~powershell
python -B -m unittest discover -s geo-names/scripts -p "test_wiki*.py"
python geo-names/scripts/collect_wikipedia.py offline
python geo-names/scripts/collect_wikipedia.py PPLC --contact mr.urdnot@gmail.com
~~~

Run exactly one group per invocation. Review its report before explicitly
selecting the next group. The order is PPLC, PPLA, PPLA2, PPLA3, PPLA4, PPLA5,
PPL. Skipping an unfinished group is rejected. Repeating a completed group
does nothing. After an interruption repeat the same command. Offline only
counts sources and groups.

To revalidate a completed group without network access, run
`python geo-names/scripts/collect_wikipedia.py PPLC --revalidate-cached`.
A missing cached response stops the replay before replacing group decisions.
Use GeoNames wkdt whenever present, ignoring source URLs in that case.
Otherwise resolve the linked Wikipedia pages in any language to a single
canonical item. Without either pointer return NULL. Check actual articles
linked to that item in English and the first country language. One verified
article suffices. Coordinates, reverse GeoNames IDs and entity types are
not filters. Incorrect source links can therefore carry through to the output.

The shared client sends the operator contact in User-Agent, uses maxlag=5,
waits at least two seconds after each response and backs off on overload.

Under tmp/wikipedia (or --output), pointers.sqlite stores the queue, cache and
diagnostics. An existing compatible groups.sqlite or work.sqlite contributes cached responses
only. Use a fresh directory for a new snapshot. Each completed group produces
a JSON report and detailed results, then atomically updates city-wikipedia.sqlite.
This cumulative database includes every processed city, even unresolved ones.
Read metadata.completed_groups and metadata.coverage before importing. Until
the final group the snapshot is partial. Cross-city duplicate QIDs are retained
and recorded in duplicate-qids.json.

city_wikipedia contains the original city_id, nullable numeric wikidata_id and
has_article (1 confirmed, 0 established absence, NULL uncertain). A missing
direct ID does not establish absence. Network errors interrupt the group.
country_wiki maps the first language from GeoNames to an active edition.
Check English and that edition only. Future app integration will prepend the
game language, keeping the first occurrence of each site. No Android files change.
