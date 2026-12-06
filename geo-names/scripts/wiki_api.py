"""One persistent, paced Wikimedia client shared by all sites."""
import email.utils
import gzip
import http.client
import json
import random
import re
import sqlite3
import time
import zlib
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode
from urllib.request import Request, HTTPRedirectHandler, build_opener


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


def journal(path, fingerprint):
    db = sqlite3.connect(path)
    db.executescript("""
    create table if not exists meta(k text primary key,v text);
    create table if not exists cache(url text primary key,body blob);
    create table if not exists traffic(at real,url text,status text,resume real);
    create table if not exists result(id integer primary key,state text,record text,checked text default current_timestamp);
    create table if not exists failures(at text default current_timestamp,error text);
    create table if not exists queue(id integer primary key,state text not null);
    """)
    with db:
        db.execute("insert or ignore into meta values('snapshot',?)", (fingerprint,))
    if db.execute("select v from meta where k='snapshot'").fetchone()[0] != fingerprint:
        db.close()
        raise ValueError("Different inputs or rules. Use a fresh output directory.")
    return db


def retry_seconds(value, now):
    if not value:
        return 0
    if value.isdigit():
        return int(value)
    try:
        return max(0, email.utils.parsedate_to_datetime(value).timestamp() - now)
    except (TypeError, ValueError, OverflowError):
        return 0


def chunks(values, limit=50):
    batch, length = [], 0
    for value in sorted(set(values)):
        n = len(urlencode({"x": value})) + 3
        if batch and (len(batch) >= min(limit, 50) or length + n > 5500):
            yield batch
            batch, length = [], 0
        batch.append(value)
        length += n
    if batch:
        yield batch


class Client:
    def __init__(self, db, contact, clock=time, opener=None, *, cache_only=False):
        self.cache_only = cache_only
        if not cache_only and not re.fullmatch(r"[^@\s()]+@[^@\s()]+\.[^@\s()]+", contact or ""):
            raise ValueError("Supply a real contact email")
        self.db, self.clock = db, clock
        self.open = opener or build_opener(NoRedirect()).open
        self.headers = {"User-Agent": f"CityChainWikipediaCollector/1.0 ({contact})",
                        "Accept-Encoding": "gzip", "Accept": "application/json"}
        self.resume = db.execute("select coalesce(max(resume),0) from traffic").fetchone()[0]

    def get(self, host, **params):
        if not re.fullmatch(r"([a-z0-9-]+\.wikipedia|www\.wikidata|meta\.wikimedia)\.org", host):
            raise ValueError(host)
        args = dict(params, format="json", formatversion=2, maxlag=5)
        url = "https://" + host + "/w/api.php?" + urlencode(sorted(args.items()))
        hit = self.db.execute("select body from cache where url=?", (url,)).fetchone()
        if hit:
            return json.loads(zlib.decompress(hit[0]))
        if self.cache_only:
            raise RuntimeError(f"Cache miss, network disabled: {url}")
        for attempt in range(6):
            self.clock.sleep(max(0, self.resume - self.clock.time()))
            retry, delay, data = False, 0, None
            try:
                with self.open(Request(url, headers=self.headers), timeout=30) as response:
                    delay = retry_seconds(response.headers.get("Retry-After"), self.clock.time())
                    raw = response.read()
                    if response.headers.get("Content-Encoding") == "gzip":
                        raw = gzip.decompress(raw)
                    obj = json.loads(raw)
                    error = obj.get("error") or (obj.get("errors") or [{}])[0]
                    status = error.get("code", "ok")
                    retry = status in ("maxlag", "ratelimited", "readonly", "internal_api_error_DBQueryError",
                                       "cirrussearch-too-busy-error", "cirrussearch-backend-error")
                    if status.startswith("cirrussearch-") and retry:
                        delay = max(delay, 30 * 2**attempt)
                    if not error and not obj.get("warnings") and any(k in obj for k in
                            ("query", "entities", "search", "sitematrix", "batchcomplete")):
                        data = obj
                    elif not retry:
                        status = str(error or obj.get("warnings") or "Incomplete API response")[:400]
            except HTTPError as exc:
                status = str(exc.code)
                retry = exc.code == 429 or 500 <= exc.code < 600
                delay = retry_seconds(exc.headers.get("Retry-After"), self.clock.time())
                exc.close()
            except (URLError, OSError, EOFError, http.client.HTTPException, ValueError, zlib.error) as exc:
                status, retry = str(exc), True
            now = self.clock.time()
            self.resume = now + max(2, delay, 5 * 2**attempt + random.random() if retry else 0)
            with self.db:
                self.db.execute("insert into traffic values(?,?,?,?)", (now, url, status, self.resume))
                if data is not None:
                    self.db.execute("insert into cache values(?,?)", (url, zlib.compress(raw)))
            if data is not None:
                return data
            if not retry or attempt == 5:
                raise RuntimeError(f"{host}: {status} (attempt {attempt+1})")
            print("Retry", host, status, round(self.resume-now), "s", flush=True)

    def pages(self, host, **args):
        cursor, seen = {}, set()
        while True:
            data = self.get(host, **{**args, **cursor})
            yield data
            if "continue" not in data:
                return
            cursor = data["continue"]
            key = json.dumps(cursor, sort_keys=True)
            if not cursor or key in seen:
                raise ValueError("Invalid continuation")
            seen.add(key)


def editions(api):
    active, hosts = {}, {}
    for data in api.pages("meta.wikimedia.org", action="sitematrix", smtype="language",
                          smlangprop="code|site", smsiteprop="url|dbname|code", smlimit=500):
        for group in data["sitematrix"].values():
            if not isinstance(group, dict):
                continue
            for site in group.get("site", []):
                if site["code"] != "wiki" or any(k in site for k in ("closed", "private", "fishbowl")):
                    continue
                host = site["url"].removeprefix("https://")
                if re.fullmatch(r"[a-z0-9-]+\.wikipedia\.org", host):
                    active[group["code"]] = site["dbname"]
                    hosts[site["dbname"]] = host
    if active.get("en") != "enwiki":
        raise ValueError("Incomplete site matrix")
    return active, hosts
