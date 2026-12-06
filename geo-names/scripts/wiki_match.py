"""Resolve GeoNames pointers, then verify the two eligible Wikipedia editions."""
from collections import defaultdict
import json
from urllib.parse import parse_qs, urlsplit
import zlib

from wiki_api import chunks
from wiki_source import sites, link

WD = "www.wikidata.org"


def resolve(mapping, key):
    seen = set()
    while key in mapping:
        if key in seen:
            raise ValueError("Redirect cycle")
        seen.add(key)
        key = mapping[key]
    return key


def parse_pages(batch, responses):
    aliases, pages, sections = {}, {}, set()
    for data in responses:
        query = data["query"]
        for item in query.get("normalized", []) + query.get("redirects", []):
            aliases[item["from"]] = item["to"]
            if item.get("tofragment"):
                sections.add(item["from"])
        for page in query.get("pages", []):
            pages.setdefault(page["title"], {}).update(page)
    for title in batch:
        target = resolve(aliases, title)
        if target not in pages:
            raise ValueError(f"Incomplete page response for {title}")
        page = pages[target]
        props = page.get("pageprops", {})
        if "disambiguation" in props:
            reason = "disambiguation"
        elif not sections.isdisjoint(path(aliases, title)) or "#" in title:
            reason = "section"
        elif page.get("ns") != 0 or page.get("pageid", 0) <= 0 or any(
                k in page for k in ("missing", "invalid", "redirect")):
            reason = "not an article"
        else:
            reason = None
        yield title, dict(title=target, valid=reason is None, reason=reason,
                          q=props.get("wikibase_item"))


def query_titles(api, host, titles):
    for batch in chunks(titles):
        responses = api.pages(host, action="query", titles="|".join(batch), redirects=1,
                              prop="pageprops", ppprop="wikibase_item|disambiguation")
        yield from parse_pages(batch, responses)


def path(mapping, key):
    while key in mapping:
        yield key
        key = mapping[key]


class Resolver:
    def __init__(self, api, hosts, countries):
        self.api, self.hosts, self.countries = api, hosts, countries
        self.pages, self.items = {}, {}
        self.by_language = {host.split(".")[0]: site for site, host in hosts.items()}

    def load_pages(self, pairs):
        groups = defaultdict(set)
        for site, title in pairs:
            if (site, title) not in self.pages and "#" not in title:
                groups[site].add(title)
        for site, titles in sorted(groups.items()):
            for title, page in query_titles(self.api, self.hosts[site], titles):
                self.pages[site, title] = page

    def restore_items(self, db):
        # Reuse individual pages and items even when the new batches differ.
        for url, body in db.execute("select url,body from cache order by rowid"):
            u = urlsplit(url)
            args = parse_qs(u.query)
            if args.get("action") == ["wbgetentities"]:
                self.index(json.loads(zlib.decompress(body)))
            elif "titles" in args and "pageprops" in args.get("prop", [""])[0]:
                data = json.loads(zlib.decompress(body))
                if "continue" in data or "continue" in args:
                    continue
                site = self.by_language.get(u.hostname.split(".")[0])
                if site:
                    for title, page in parse_pages(args["titles"][0].split("|"), [data]):
                        self.pages[site, title] = page

    def index(self, data):
        redirects = {r["from"]: r["to"] for r in data.get("redirects", [])}
        for key, e in data["entities"].items():
            if e.get("redirects"):
                r = e["redirects"]
                redirects[r["from"]] = r["to"]
            if "missing" in e:
                self.items[key] = {}
                continue
            item = dict(id=e["id"], titles={k: v["title"] for k,v in e["sitelinks"].items()})
            self.items[key] = self.items[item["id"]] = item
        for q in redirects:
            self.items[q] = self.items[resolve(redirects, q)]

    def load(self, ids):
        for batch in chunks(set(ids) - self.items.keys()):
            self.index(self.api.get(WD, action="wbgetentities", ids="|".join(batch),
                                    props="sitelinks", redirects="yes"))
            if not set(batch) <= self.items.keys():
                raise ValueError("Incomplete Wikidata response")

    def run(self, cities):
        pointers = {}
        for c in cities:
            # A supplied wkdt is authoritative, even if a URL points elsewhere.
            if not c["q"]:
                pointers[c["id"]] = [(self.by_language[lang], title) for lang,title in c["links"]
                                     if lang in self.by_language]
        self.load_pages(p for pairs in pointers.values() for p in pairs)
        ids = {}
        for c in cities:
            i = c["id"]
            ids[i] = set(c["q"]) or {p["q"] for key in pointers.get(i, [])
                                    if (p := self.pages[key])["valid"] and p["q"]}
        self.load(q for group in ids.values() for q in group)
        targets = []
        results = []
        for c in cities:
            i = c["id"]
            source = "wkdt" if c["q"] else "url" if c["links"] else "none"
            canonical = {self.items[q]["id"] for q in ids[i] if self.items[q]}
            r = dict(id=i, name=c["names"][0], country=c["cc"], group=c["group"],
                     source=source, pointers=sorted(ids[i]), candidates=sorted(canonical),
                     source_pages=[dict(site=k[0], **self.pages[k]) for k in pointers.get(i, [])],
                     qid=None, has=None, checked_item=None, verified=[], checks={})
            results.append(r)
            if not canonical:
                r["reason"] = {"none":"no GeoNames pointer", "url":"no QID from URL",
                               "wkdt":"missing Wikidata item"}[source]
                continue
            if len(canonical) != 1:
                r["reason"] = "conflicting QIDs"
                continue
            q = r["checked_item"] = next(iter(canonical))
            titles = self.items[q]["titles"]
            for site in sites(self.countries[c["cc"]]):
                if site in titles and "#" not in titles[site]:
                    targets.append((site,titles[site]))
        self.load_pages(targets)
        self.load(p["q"] for key in targets if (p := self.pages[key])["q"]
                  and p["q"] not in self.items)
        for r in results:
            q = r["checked_item"]
            if q:
                local = self.countries[r["country"]]
                for site in sites(local):
                    title = self.items[q]["titles"].get(site)
                    state = "absent"
                    if title:
                        page = self.pages.get((site,title))
                        if not page or not page["valid"]:
                            state = page["reason"] if page else "section"
                        elif self.items.get(page["q"], {}).get("id") != q:
                            state = "page QID mismatch"
                        else:
                            state = "verified"
                            r["verified"].append(site)
                    r["checks"][site] = [state,title]
                if r["verified"]:
                    r.update(qid=int(q[1:]), has=1, reason="verified", url=link(q,local))
                else:
                    r.update(has=0, reason="no qualifying article")
            yield r
