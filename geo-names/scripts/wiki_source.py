"""Local, read-only catalog inputs and reproducible sampling."""
import hashlib
import json
import re
import sqlite3
from pathlib import Path
from urllib.parse import unquote, urlsplit

ROOT = Path(__file__).resolve().parents[2]
CAT = ROOT / "app/src/main/assets/catalog/cities-ru.sqlite"
GEO = ROOT / "geo-names"
FILES = [CAT, *(GEO / (name + ".txt") for name in ("cities5000", "alternateNamesV2", "countryInfo"))]
VERSION = "1"


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def snapshot(files):
    return json.dumps([VERSION, *map(digest, files)])


def rows(path):
    with path.open(encoding="utf-8-sig") as stream:
        for line in stream:
            if line.strip() and not line.startswith("#"):
                yield line.rstrip("\r\n").split("\t")


def title_link(url):
    u = urlsplit(url)
    m = re.fullmatch(r"([a-z0-9-]+)\.wikipedia\.org", u.netloc.lower())
    if m and u.scheme in ("http", "https") and u.path.startswith("/wiki/") and not u.fragment:
        title = unquote(u.path[6:]).replace("_", " ")
        if title and not re.search(r"[#|\x00-\x1f]", title):
            return m[1], title


def read(files=FILES):
    catalog, names, alternate, countries = files
    langs = {r[0]: (r[15].split(",")[0].strip().lower(), r[4]) for r in rows(countries)}
    db = sqlite3.connect(catalog.resolve().as_uri() + "?mode=ro", uri=True)
    try:
        cities = {i: dict(id=i, group=feature, cc=cc, lat=lat, lon=lon, names=[], q=[], links=[], region="")
                  for i, cc, lat, lon, feature in db.execute("select id,countryCode,latitude,longitude,featureCode from cities order by id")}
        for i, name in db.execute("select cityId,displayName from city_names order by language!='en',isCanonical desc,nameId"):
            cities[i]["names"].append(name)
    finally:
        db.close()
    for r in rows(names):
        c = cities.get(int(r[0]))
        if c:
            c["names"][:0] = r[1:3]
            c["region"] = r[10]
            c["names"].extend(r[3].split(","))
    # Avoid decoding/splitting all fields of millions of unrelated aliases.
    with alternate.open(encoding="utf-8") as stream:
        for line in stream:
            if "\twkdt\t" not in line and "\tlink\t" not in line:
                continue
            _, key, kind, value, *_ = line.rstrip("\r\n").split("\t", 4)
            c = cities.get(int(key))
            if c and kind == "wkdt" and re.fullmatch(r"Q[1-9]\d*", value):
                c["q"].append(value)
            elif c and kind == "link" and (link := title_link(value)):
                c["links"].append(link)
    for c in cities.values():
        for k in ("names", "q", "links"):
            c[k] = list(dict.fromkeys(filter(bool, c[k])))
        c["country"] = langs.get(c["cc"], ("", ""))[1]
    return cities, langs


GROUPS = ("PPLC", "PPLA", "PPLA2", "PPLA3", "PPLA4", "PPLA5", "PPL")


def grouped(cities):
    result = {group: [] for group in GROUPS}
    for i, city in cities.items():
        if city["group"] not in result:
            raise ValueError(f"Unknown feature code {city['group']}")
        result[city["group"]].append(i)
    return {g: sorted(ids, key=lambda i: (cities[i]["cc"], i))
            for g, ids in result.items() if ids}


def coverage(cities):
    q = {i for i, c in cities.items() if c["q"]}
    en = {i for i, c in cities.items() if any(lang == "en" for lang, _ in c["links"])}
    return dict(total=len(cities), wkdt=len(q), english_links=len(en), either=len(q | en))


def sites(local):
    return list(dict.fromkeys(filter(None, ("enwiki", local))))


def link(qid, local):
    if not re.fullmatch(r"Q[1-9]\d*", qid):
        raise ValueError(qid)
    return "https://www.wikidata.org/wiki/Special:GoToLinkedPage/" + ",".join(sites(local)) + "/" + qid


def country_sites(langs, active):
    # These codes have no dedicated active edition in the reference mapping.
    absent = {"aa", "mh", "niu", "pau", "tkl", "tvl", "wls", "fil", "kl", "na"}
    result = {}
    for cc, (tag, _) in langs.items():
        code = tag.split("-")[0]
        site = active.get(tag) or active.get({"cmn": "zh"}.get(code, code))
        if not site and code and code not in absent:
            raise ValueError(f"Review unmapped first language {cc} {tag}")
        result[cc] = site
    return result
