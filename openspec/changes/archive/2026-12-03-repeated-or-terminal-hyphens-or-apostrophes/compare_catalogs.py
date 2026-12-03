"""Read-only evidence for the EN refresh; run from the project root."""
import csv
import re
import hashlib
import json
from collections import Counter
from pathlib import Path
import sqlite3

CHANGE = Path(__file__).resolve().parent
EVIDENCE = CHANGE / "evidence"
WORK = Path("build/repeated-or-terminal-hyphens-or-apostrophes")
NEW = Path("catalog-tool/build/catalog/english-separators-v3/cities-ru.sqlite")


def sha(path):
    result = hashlib.sha256()
    with open(path, "rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            result.update(block)
    return result.hexdigest()


def open_db(path):
    db = sqlite3.connect(Path(path).resolve().as_uri() + "?mode=ro", uri=True)
    db.row_factory = sqlite3.Row
    return db


def rows(db, sql):
    return [dict(row) for row in db.execute(sql)]


def provenance(path):
    with open(path, encoding="utf-8", newline="") as stream:
        return {int(row["nameId"]): row for row in csv.DictReader(stream, delimiter="\t")}


def cleanup(key):
    return re.sub(r"([-'])\1+", r"\1", key.strip("-'"))


def main():
    EVIDENCE.mkdir(exist_ok=True)
    before = json.loads((WORK / "before-hashes.json").read_text(encoding="utf-8"))
    after = {name: sha(name) for name in before}
    assert before == after, "Source/config/baseline changed"
    for label, data in [("before-hashes", before), ("after-hashes", after)]:
        (EVIDENCE / (label + ".json")).write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")
    old = open_db(WORK / "baseline.sqlite")
    new = open_db(NEW)
    om = dict(old.execute("SELECT key,value FROM catalog_metadata"))
    nm = dict(new.execute("SELECT key,value FROM catalog_metadata"))
    ru_equal = {}
    for table, condition, order in [
        ("city_names", "language='ru'", "nameId"),
        ("country_names", "languageCode='ru'", "countryCode"),
        ("cities", "id IN (SELECT cityId FROM city_names WHERE language='ru')", "id"),
    ]:
        sql = f"SELECT * FROM {table} WHERE {condition} ORDER BY {order}"
        ru_equal[table] = rows(old, sql) == rows(new, sql)
        assert ru_equal[table], table
    ru_equal["metadata"] = {k:v for k,v in om.items() if k.startswith("language.ru.")} == {k:v for k,v in nm.items() if k.startswith("language.ru.")}
    assert ru_equal["metadata"]
    a = {r["nameId"]:r for r in rows(old, "SELECT * FROM city_names WHERE language='en'")}
    b = {r["nameId"]:r for r in rows(new, "SELECT * FROM city_names WHERE language='en'")}
    old_prov = provenance(Path("catalog-tool/build/catalog/english-apostrophe-en-source-v2/en/en-name-provenance.tsv"))
    new_prov = provenance(Path("catalog-tool/build/catalog/english-separators-en-source-v3/en/en-name-provenance.tsv"))
    changes = []
    reasons = Counter()
    fields = Counter()
    for name_id in sorted(a.keys() | b.keys()):
        left, right = a.get(name_id), b.get(name_id)
        if left == right:
            continue
        kind = "added" if left is None else "removed" if right is None else "changed"
        changed = [] if left is None or right is None else [k for k in left if left[k] != right[k]]
        if kind == "added":
            raise AssertionError(("Unexpected new representative",name_id))
        elif kind == "removed":
            assert new_prov[name_id]["decision"] == "merged"
            retained=int(new_prov[name_id]["retainedId"])
            assert retained in b and b[retained]["cityId"]==left["cityId"]
            assert b[retained]["normalizedKey"]==cleanup(left["normalizedKey"])
            reason = "merged_under_separator_v3"
        else:
            assert set(changed) <= {"normalizedKey", "isCanonical"}, (name_id, changed)
            assert cleanup(left["normalizedKey"])==right["normalizedKey"], name_id
            reason = "separator_cleanup_or_canonical_selection"
        p = new_prov[name_id]
        row = right or left
        changes.append([kind,name_id,row["cityId"],row["displayName"],left["normalizedKey"] if left else "",
                        right["normalizedKey"] if right else "",left["isCanonical"] if left else "",
                        right["isCanonical"] if right else "",",".join(changed),reason,
                        p["sourceKind"],p["sourceId"],p["sourceLine"],old_prov[name_id]["retainedId"],p["retainedId"]])
        reasons[kind + ":" + reason] += 1
        fields.update(changed)
    with open(EVIDENCE / "en-name-diff.tsv", "w", encoding="utf-8", newline="") as stream:
        writer=csv.writer(stream,delimiter="\t",lineterminator="\n")
        writer.writerow(["change","nameId","cityId","displayName","oldKey","newKey","oldCanonical","newCanonical",
                         "changedFields","reason","sourceKind","sourceId","sourceLine","oldRetainedId","newRetainedId"])
        writer.writerows(changes)
    old_ids={r["cityId"] for r in a.values()}; new_ids={r["cityId"] for r in b.values()}
    assert old_ids == new_ids, "Unexpected city membership change"
    assert rows(old,"SELECT * FROM cities ORDER BY id") == rows(new,"SELECT * FROM cities ORDER BY id")
    assert rows(old,"SELECT * FROM country_names ORDER BY languageCode,countryCode") == rows(new,"SELECT * FROM country_names ORDER BY languageCode,countryCode")
    # Compare unique indicators in SQL rather than rescanning every name for each city.
    indicators="SELECT DISTINCT cityId,difficulty,familiarityRank FROM city_names WHERE language='en' ORDER BY cityId"
    assert rows(old,indicators)==rows(new,indicators)
    def counts(db):
        result={"union":db.execute("SELECT COUNT(*) FROM cities").fetchone()[0]}
        for code in ["ru","en"]:
            names=rows(db,f"SELECT * FROM city_names WHERE language='{code}'")
            canonical=[r for r in names if r["isCanonical"]]
            result[code]={"cities":len(canonical),"names":len(names),"aliases":len(names)-len(canonical),
                          "difficulty":[sum(r["difficulty"]==d for r in canonical) for d in range(1,5)],
                          "countries":db.execute("SELECT COUNT(*) FROM country_names WHERE languageCode=?",(code,)).fetchone()[0],
                          "capitals":db.execute("SELECT COUNT(*) FROM cities WHERE featureCode='PPLC' AND id IN (SELECT cityId FROM city_names WHERE language=?)",(code,)).fetchone()[0]}
        return result
    result={"ru_equal":ru_equal,"all_city_attributes_equal":True,"all_country_names_equal":True,
            "common_en_indicators_equal":True,"added_cityIds":[],"removed_cityIds":[],
            "name_changes":dict(reasons),"changed_fields":dict(fields),"before":counts(old),"after":counts(new),
            "db_sha256":sha(NEW),"manifest_sha256":sha(NEW.parent/"catalog-manifest.json"),"db_bytes":NEW.stat().st_size,
            "en_storage":nm["language.en.normalization_version"],"ru_storage":nm["language.ru.normalization_version"]}
    (EVIDENCE/"semantic-comparison.json").write_text(json.dumps(result,indent=2,ensure_ascii=False)+"\n",encoding="utf-8")
    print(json.dumps(result,indent=2,ensure_ascii=False))


if __name__ == "__main__":
    main()
