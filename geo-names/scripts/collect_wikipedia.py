"""Build the intermediate city/Wikidata mapping. No Android writes."""
import argparse
from collections import Counter
from contextlib import closing
import json
import os
from pathlib import Path
import sqlite3
import time

from wiki_api import Client, editions, journal
from wiki_match import Resolver
from wiki_source import ROOT, FILES, coverage, country_sites, GROUPS, grouped, read, snapshot


def write_json(path, obj):
    temp = path.with_suffix(".json.tmp")
    temp.write_text(json.dumps(obj, ensure_ascii=False, indent=2), encoding="utf8")
    temp.replace(path)


def save(db, records):
    with db:
        for r in records:
            state = "found" if r["qid"] else "not_found" if r["has"] == 0 else "ambiguous"
            db.execute("insert or replace into result(id,state,record) values(?,?,?)",
                       (r["id"], state, json.dumps(r, ensure_ascii=False)))
            db.execute("update queue set state='done' where id=?", (r["id"],))


def export(path, expected, records, countries, fingerprint, completed=()):
    if not expected or len(records) != len(expected) or {r["id"] for r in records} != set(expected):
        raise ValueError("Incomplete or duplicate result set")
    for r in records:
        if r["has"] not in (None, 0, 1) or (r["qid"] is not None and
                (type(r["qid"]) is not int or r["qid"] <= 0 or r["has"] != 1 or not r.get("url"))):
            raise ValueError(f"Invalid result {r['id']}")
    temp = path.with_suffix(".building")
    if temp.exists():
        raise ValueError(f"Inspect incomplete export {temp} first")
    with closing(sqlite3.connect(temp)) as out, out:
        out.executescript("""
        create table city_wikipedia(city_id integer primary key,
          wikidata_id integer check(wikidata_id is null or (wikidata_id>0 and has_article is 1)),
          has_article integer check(has_article in (0,1))) strict;
        create table country_wiki(country_code text primary key,site_id text);
        create table metadata(key text primary key,value text);
        """)
        out.executemany("insert into city_wikipedia values(?,?,?)",
                        ((r["id"], r["qid"], r["has"]) for r in records))
        out.executemany("insert into country_wiki values(?,?)", countries.items())
        out.execute("insert into metadata values('snapshot',?)", (fingerprint,))
        out.execute("insert into metadata values('validation','pointer-v3')")
        out.execute("insert into metadata values('completed_groups',?)", (",".join(completed),))
        out.execute("insert into metadata values('coverage',?)", ("complete" if set(completed)==set(GROUPS) else "partial",))
        out.execute("insert into metadata values('created_utc',current_timestamp)")
        out.execute("create temp table expected(id integer primary key)")
        out.executemany("insert into expected values(?)", ((i,) for i in expected))
        if (out.execute("select id from expected except select city_id from city_wikipedia").fetchone()
                or out.execute("select city_id from city_wikipedia except select id from expected").fetchone()
                or dict(out.execute("select * from country_wiki")) != countries
                or out.execute("pragma integrity_check").fetchall() != [("ok",)]):
            raise ValueError("Export integrity check failed")
    os.replace(temp, path)


def report(db, folder, mode, ids, langs, countries, started):
    records = [r for (body,) in db.execute("select record from result order by id")
               if (r := json.loads(body))["id"] in ids]
    counts = Counter(r["qid"] for r in records if r["qid"])
    duplicates = {q: n for q, n in counts.items() if n > 1}
    requests = dict(db.execute("select status,count(*) from traffic group by status"))
    elapsed = db.execute("select coalesce(max(at)-min(at),0) from traffic").fetchone()[0]
    summary = dict(mode=mode, target=len(ids), processed=len(records),
                   sources=dict(Counter(r.get("source") for r in records)),
                   english=sum("enwiki" in r["verified"] for r in records),
                   local_only=sum(bool(r["verified"]) and "enwiki" not in r["verified"] for r in records),
                   exported=sum(counts.values()), duplicate_qids=duplicates,
                   reasons=dict(Counter(r["reason"] for r in records)),
                   has_article=dict(Counter(str(r["has"]) for r in records)),
                   requests_all_runs=requests, seconds_this_run=round(time.monotonic()-started),
                   elapsed_between_requests_seconds=round(elapsed),
                   no_local_site={cc: langs[cc][0] or "empty" for cc, site in countries.items() if not site},
                   failures=list(db.execute("select * from failures order by rowid desc limit 20")))
    write_json(folder / (mode+"-report.json"), summary)
    write_json(folder / (mode+"-results.json"), records)
    print(json.dumps(summary, ensure_ascii=True), flush=True)
    return records, duplicates


def seed_cache(db, legacy, source):
    """Reuse successful HTTP responses only. Old pilot decisions never count."""
    if not legacy.exists() or db.execute("select 1 from cache limit 1").fetchone():
        return
    with closing(sqlite3.connect(legacy.resolve().as_uri()+"?mode=ro", uri=True)) as previous:
        if previous.execute("select v from meta where k='snapshot'").fetchone() == (source,):
            with db:
                db.executemany("insert or ignore into cache values(?,?)", previous.execute(
                    "select url,body from cache where url not like '%wbsearchentities%' and url not like '%geosearch%'"))
                wait = previous.execute("select max(resume) from traffic").fetchone()[0]
                if wait and wait > time.time():
                    db.execute("insert into traffic values(?,?,?,?)", (time.time(),"","prior cooldown",wait))


def collect(args):
    started = time.monotonic()
    folder = args.output.resolve()
    files = FILES
    source = snapshot(files)
    fingerprint = "pointer-v3/" + source
    cities, langs = read()
    groups = grouped(cities)
    print(coverage(cities), {g: len(ids) for g,ids in groups.items()}, flush=True)
    if args.mode == "offline":
        return
    mode = args.mode
    if mode not in groups:
        raise ValueError(f"No cities in {mode}")
    folder.mkdir(parents=True, exist_ok=True)
    for name in ("pointers.sqlite", "lock.sqlite", "city-wikipedia.sqlite"):
        if (folder / name).resolve() in [p.resolve() for p in files]:
            raise ValueError("Output aliases input")

    with closing(sqlite3.connect(folder/"lock.sqlite", timeout=0)) as lock:
        lock.execute("begin exclusive")
        with closing(journal(folder/"pointers.sqlite", fingerprint)) as db:
            completed = [g for g in groups if db.execute(
                "select 1 from meta where k=?", ("done/"+g,)).fetchone()]
            replay = args.revalidate_cached
            if replay and mode not in completed:
                raise ValueError("Only completed groups can be revalidated")
            if mode in completed and not replay:
                print(mode, "already complete. No further groups started.")
                return
            required = mode if replay else next(g for g in groups if g not in completed)
            if mode != required:
                raise ValueError(f"Next group is {required}, requested {mode}")
            if not replay:
                seed_cache(db, folder/"groups.sqlite", "direct-v1/" + source)
                seed_cache(db, folder/"work.sqlite", source)
            api = Client(db, args.contact, cache_only=replay)
            active, hosts = editions(api)
            countries = country_sites(langs, active)
            missing = {c["cc"] for c in cities.values()} - countries.keys()
            if missing:
                raise ValueError(f"Missing countries: {missing}")
            resolver = Resolver(api, hosts, countries)
            resolver.restore_items(db)
            order = groups[mode]
            done = {i for i, in db.execute("select id from result")}
            revised = []
            with db:
                db.executemany("insert or ignore into queue values(?,'pending')", ((i,) for i in order))
            try:
                for start in range(0, len(order), 100):
                    keys = order[start:start+100]
                    if not replay and set(keys) <= done:
                        continue
                    with db:
                        db.executemany("update queue set state='running' where id=? and state!='done'",
                                       ((i,) for i in keys))
                    records = list(resolver.run([cities[i] for i in keys]))
                    if {r["id"] for r in records} != set(keys) or len(records) != len(keys):
                        raise ValueError("Incomplete group batch")
                    if replay:
                        revised.extend(records)
                    else:
                        save(db, records)
                    print(f"{mode} {start+len(keys)}/{len(order)} checked", flush=True)
            except (Exception, KeyboardInterrupt) as exc:
                if replay:
                    raise
                with db:
                    db.execute("update queue set state='error' where state='running'")
                    db.execute("insert into failures(error) values(?)", (repr(exc),))
                report(db, folder, mode, set(order), langs, countries, started)
                raise
            if replay:
                if source != snapshot(files):
                    raise ValueError("Inputs changed during revalidation")
                save(db, revised)
            report(db, folder, mode, set(order), langs, countries, started)
            if db.execute("select count(*) from queue where state!='done'").fetchone()[0]:
                raise ValueError("Unfinished queue")
            if source != snapshot(files):
                raise ValueError("Inputs changed during collection")
            if not replay:
                completed.append(mode)
            expected = {i for g in completed for i in groups[g]}
            records = [json.loads(body) for body, in db.execute("select record from result order by id")]
            counts = Counter(r["qid"] for r in records if r["qid"])
            conflicts = [r for r in records if r["qid"] and counts[r["qid"]] > 1]
            write_json(folder/"duplicate-qids.json", conflicts)
            path = folder/"city-wikipedia.sqlite"
            export(path, expected, records, countries, fingerprint, completed)
            with db:
                db.execute("insert or replace into meta values(?,current_timestamp)", ("done/"+mode,))
            print("Saved", path, "groups", completed, "shared QID rows reported", len(conflicts))
            print("STOP. Select the next group explicitly.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", type=str.upper, choices=["OFFLINE", *GROUPS])
    parser.add_argument("--output", type=Path, default=ROOT/"tmp/wikipedia")
    parser.add_argument("--contact", help="Operator email required for Wikimedia")
    parser.add_argument("--revalidate-cached", action="store_true",
                        help="Recheck a completed group using cached responses only")
    args = parser.parse_args()
    if args.mode == "OFFLINE":
        args.mode = "offline"
    collect(args)
