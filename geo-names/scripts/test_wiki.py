import io
import json
import sqlite3
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import Mock, patch
from urllib.error import HTTPError

from collect_wikipedia import collect, export, save, seed_cache
from wiki_api import Client, chunks, journal, retry_seconds
from wiki_match import Resolver, query_titles
from wiki_source import country_sites, link, grouped, read, sites, title_link


class Local(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)

    def test_catalog(self):
        files = [self.root / str(i) for i in range(4)]
        db = sqlite3.connect(files[0])
        db.executescript("""
        create table cities(id,countryCode,latitude,longitude,featureCode);
        insert into cities values(1,'CH',0,0,'PPL'),(2,'CH',1,1,'PPLC');
        create table city_names(cityId,language,displayName,isCanonical,nameId);
        insert into city_names values(1,'ru','А',1,1),(1,'uk','А',1,2),(2,'en','B',1,3);
        """)
        db.close()
        files[1].write_text("1\tA\tA\tAlias\t0\t0\tP\tPPL\tCH\t\t01\n")
        files[2].write_text("1\t1\twkdt\tQ7\n2\t1\twkdt\tQ7\n3\t1\tlink\thttps://de.wikipedia.org/wiki/A_B\n")
        files[3].write_text("CH" + "\t"*15 + "de-CH,fr\n")
        before = files[0].read_bytes()
        cities, langs = read(files)
        self.assertEqual(files[0].read_bytes(), before)
        self.assertEqual(cities[1]["q"], ["Q7"])
        self.assertEqual(cities[1]["links"], [("de","A B")])
        self.assertEqual(list(grouped(cities)), ["PPLC","PPL"])
        self.assertEqual(langs["CH"][0], "de-ch")
        self.assertIsNone(title_link("https://en.wikipedia.org.evil/wiki/X"))
        self.assertIsNone(title_link("https://en.wikipedia.org/wiki/X#Section"))

    def test_languages(self):
        langs = {"CH": ("de-ch",""), "SG": ("cmn",""), "GL": ("kl",""), "AQ": ("","")}
        self.assertEqual(country_sites(langs, {"de":"dewiki","zh":"zhwiki"}),
                         {"CH":"dewiki","SG":"zhwiki","GL":None,"AQ":None})
        self.assertRaises(ValueError, country_sites, {"X": ("unknown","")}, {})
        self.assertEqual(sites("enwiki"), ["enwiki"])
        self.assertEqual(sites(None), ["enwiki"])
        self.assertTrue(link("Q7","jawiki").endswith("/enwiki,jawiki/Q7"))

    def test_restart_and_publication(self):
        path = self.root/"work"
        db = journal(path,"v1")
        r = dict(id=1,qid=7,has=1,url=link("Q7",None),candidates=["Q7"])
        save(db,[r])
        db.close()
        db = journal(path,"v1")
        self.assertEqual(json.loads(db.execute("select record from result").fetchone()[0]),r)
        db.close()
        self.assertRaises(ValueError,journal,path,"v2")
        out = self.root/"final"
        export(out,{1},[r],{"US":"enwiki"},"v1")
        old = out.read_bytes()
        for records in ([],[r,r],[dict(r,qid=0)],[dict(r,has=0)]):
            self.assertRaises(ValueError,export,out,{1},records,{},"v2")
            self.assertEqual(out.read_bytes(),old)

    def test_seed_excludes_old_decisions_and_searches(self):
        path = self.root/"old.sqlite"
        old = journal(path,"v")
        with old:
            old.executemany("insert into cache values(?,?)", [("query",b"a"),("geosearch",b"b")])
            old.execute("insert into result(id,state) values(1,'found')")
        old.close()
        db = journal(":memory:","new")
        self.addCleanup(db.close)
        seed_cache(db,path,"v")
        self.assertEqual(db.execute("select url from cache").fetchall(),[("query",)])
        self.assertEqual(db.execute("select count(*) from result").fetchone()[0],0)

    def test_resume_stop_and_explicit_next_group(self):
        cities = {i: dict(id=i,cc="CH",names=["Town"],q=[],links=[],
                          group="PPLC" if i<101 else "PPLA") for i in range(102)}
        args = SimpleNamespace(output=self.root,mode="PPLA",contact="test@example.org",revalidate_cached=False)
        calls = []
        def run(batch):
            calls.append({c["id"] for c in batch})
            if len(calls)==2:
                raise TimeoutError("interrupted")
            return [dict(id=c["id"],qid=None,has=None,reason="unresolved",verified=[]) for c in batch]
        with (patch("collect_wikipedia.snapshot",return_value="fixture"),
              patch("collect_wikipedia.read",return_value=(cities,{"CH":("de","Switzerland")})),
              patch("collect_wikipedia.editions",return_value=({"de":"dewiki"},{})),
              patch("collect_wikipedia.Resolver.run",side_effect=run),patch("builtins.print")):
            self.assertRaises(ValueError,collect,args)
            args.mode="PPLC"
            self.assertRaises(TimeoutError,collect,args)
            collect(args)
            collect(args)
            self.assertEqual([len(x) for x in calls],[100,1,1])
            args.revalidate_cached=True
            collect(args)
            self.assertEqual([len(x) for x in calls[-2:]],[100,1])
            args.revalidate_cached=False
            path=self.root/"city-wikipedia.sqlite"
            db=sqlite3.connect(path)
            self.assertEqual(db.execute("select count(*) from city_wikipedia").fetchone()[0],101)
            self.assertEqual(db.execute("select value from metadata where key='completed_groups'").fetchone()[0],"PPLC")
            db.close()
            args.mode="PPLA"
            collect(args)
            self.assertEqual(calls[-1],{101})
            db=sqlite3.connect(path)
            self.assertEqual(db.execute("select count(*) from city_wikipedia").fetchone()[0],102)
            db.close()

    def test_export_unknown_and_local(self):
        out = self.root/"pilot.sqlite"
        records = [dict(id=1,qid=None,has=None),dict(id=2,qid=None,has=0),
                   dict(id=3,qid=None,has=1),dict(id=4,qid=7,has=1,url=link("Q7","dewiki"))]
        export(out,range(1,5),records,{"CH":"dewiki"},"rules-v1")
        db = sqlite3.connect(out)
        self.addCleanup(db.close)
        self.assertEqual(db.execute("select * from city_wikipedia order by city_id").fetchall(),
                         [(1,None,None),(2,None,0),(3,None,1),(4,7,1)])
        self.assertEqual(db.execute("select value from metadata where key='snapshot'").fetchone(),("rules-v1",))


class Clock:
    now = 0
    def time(self):
        return self.now
    def sleep(self, n):
        self.now += n


def response(data):
    stream = io.BytesIO(json.dumps(data).encode())
    stream.headers = {}
    return stream


class Network(unittest.TestCase):
    def setUp(self):
        self.db = journal(":memory:","v")
        self.addCleanup(self.db.close)
        self.clock = Clock()
        self.send = Mock()
        self.api = Client(self.db,"operator@example.org",self.clock,self.send)
        self.host = "en.wikipedia.org"

    def test_cache_pacing_continuation(self):
        self.assertRaises(ValueError,Client,self.db,"")
        self.send.side_effect = [response({"query":{}, "continue":{"x":"2"}}),response({"query":{}})]
        for _ in range(2):
            self.assertEqual(len(list(self.api.pages(self.host,action="query"))),2)
        self.assertEqual(self.send.call_count,2)
        self.assertGreaterEqual(self.clock.now,2)
        request = self.send.call_args.args[0]
        self.assertIn("operator@example.org",request.get_header("User-agent"))
        self.assertIn("maxlag=5",request.full_url)
        self.assertIn("x=2",request.full_url)
        self.assertEqual(self.send.call_args.kwargs["timeout"],30)
        self.assertEqual([len(x) for x in chunks(map(str,range(101)))],[50,50,1])

    def test_cache_only_never_opens_network(self):
        api = Client(self.db,None,self.clock,self.send,cache_only=True)
        self.assertRaisesRegex(RuntimeError,"Cache miss",api.get,self.host)
        self.send.assert_not_called()
        self.send.return_value = response({"query":{}})
        self.api.get(self.host)
        self.assertEqual(api.get(self.host),{"query":{}})
        self.send.assert_called_once()

    def test_lag_and_retry(self):
        self.send.side_effect = [HTTPError("",429,"",{"Retry-After":"60"},None),
                                 response({"error":{"code":"maxlag"}}),TimeoutError(),response({"query":{}})]
        self.api.get(self.host)
        self.assertGreaterEqual(self.clock.now,90)
        self.assertEqual(retry_seconds("Thu, 01 Jan 1970 00:01:00 GMT",10),50)

    def test_search_busy_is_not_absence(self):
        self.send.side_effect = [response({"error":{"code":"cirrussearch-too-busy-error"}}),
                                 response({"query":{"geosearch":[]}})]
        self.api.get(self.host)
        self.assertGreaterEqual(self.clock.now,30)
        self.assertEqual(self.db.execute("select count(*) from cache").fetchone()[0],1)

    def test_stop_and_resume_delay(self):
        self.send.side_effect = HTTPError("",403,"",{"Retry-After":"120"},None)
        self.assertRaises(RuntimeError,self.api.get,self.host)
        self.assertEqual(self.send.call_count,1)
        api = Client(self.db,"a@b.org",self.clock,self.send)
        self.send.side_effect = HTTPError("",503,"",{},None)
        self.assertRaises(RuntimeError,api.get,self.host)
        self.assertEqual(self.send.call_count,7)
        self.assertGreaterEqual(self.clock.now,120)

    def test_redirects_and_incomplete(self):
        api = Mock()
        api.pages.return_value = [{"query":{"normalized":[{"from":"a","to":"A"}],
            "redirects":[{"from":"A","to":"B"},{"from":"C","to":"B","tofragment":"town"}],
            "pages":[{"title":"D","ns":0,"pageid":2,"pageprops":{"disambiguation":""}},
                     {"title":"B","ns":0,"pageid":1,"pageprops":{"wikibase_item":"Q7"}}]}}]
        pages = dict(query_titles(api,self.host,["a","C","D"]))
        self.assertTrue(pages["a"]["valid"])
        self.assertFalse(pages["C"]["valid"])
        self.assertFalse(pages["D"]["valid"])
        self.assertRaises(ValueError,list,query_titles(api,self.host,["X"]))


class Matching(unittest.TestCase):
    def setUp(self):
        self.api = Mock()
        self.r = Resolver(self.api, {"enwiki":"en.wikipedia.org","dewiki":"de.wikipedia.org",
                                    "frwiki":"fr.wikipedia.org"}, {"CH":"dewiki"})
        self.city = dict(id=1,cc="CH",names=["Town"],links=[],q=[],group="PPLC")
        self.r.items["Q7"] = dict(id="Q7",titles={"enwiki":"Town","dewiki":"Stadt"})
        self.r.items["Q8"] = dict(id="Q8",titles={"frwiki":"Ville"})
        for site,title in [("enwiki","Town"),("dewiki","Stadt"),("frwiki","Ville")]:
            self.r.pages[site,title] = dict(title=title,valid=True,q="Q7",reason=None)

    def result(self, **changes):
        result, = self.r.run([dict(self.city,**changes)])
        self.api.get.assert_not_called()
        self.api.pages.assert_not_called()
        return result

    def test_no_pointer_no_lookup(self):
        r=self.result()
        self.assertEqual((r["qid"],r["has"]),(None,None))

    def test_url_in_other_language_resolves_item(self):
        r=self.result(links=[("fr","Ville")])
        self.assertEqual((r["qid"],r["has"],r["verified"]),(7,1,["enwiki","dewiki"]))

    def test_wkdt_ignores_even_conflicting_url(self):
        r=self.result(q=["Q8"],links=[("en","Town")])
        self.assertEqual((r["qid"],r["has"],r["source_pages"]),(None,0,[]))

    def test_wkdt_local_only(self):
        self.r.items["Q7"]["titles"]={"dewiki":"Stadt"}
        r=self.result(q=["Q7"])
        self.assertEqual((r["qid"],r["has"],r["verified"]),(7,1,["dewiki"]))

    def test_disambiguation_is_not_a_city_pointer(self):
        self.r.pages["frwiki","Ville"]["valid"]=False
        self.assertIsNone(self.result(links=[("fr","Ville")])["qid"])

    def test_conflicting_urls_or_ids(self):
        self.r.pages["frwiki","Ville"]["q"]="Q8"
        self.assertIsNone(self.result(links=[("fr","Ville"),("en","Town")])["qid"])
        self.assertIsNone(self.result(q=["Q7","Q8"])["qid"])

    def test_article_must_link_back(self):
        self.r.items["Q7"]["titles"]={"enwiki":"Town"}
        self.r.pages["enwiki","Town"]["q"]="Q8"
        self.assertIsNone(self.result(q=["Q7"])["qid"])

    def test_redirected_item(self):
        self.r.index({"entities":{"Q20":{"id":"Q7","sitelinks":{"enwiki":{"title":"Town"}},
                                         "redirects":{"from":"Q20","to":"Q7"}}}})
        self.assertEqual(self.result(q=["Q20","Q7"])["qid"],7)

    def test_same_item_for_multiple_cities(self):
        rows=list(self.r.run([dict(self.city,id=i,q=["Q7"]) for i in (1,2)]))
        self.assertEqual([r["qid"] for r in rows],[7,7])
