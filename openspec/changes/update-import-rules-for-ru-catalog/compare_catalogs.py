"""Read-only semantic acceptance of the Russian source refresh; run from project root."""
import csv
import hashlib
import json
import re
import sqlite3
from collections import Counter
from pathlib import Path

CHANGE=Path(__file__).resolve().parent
EVIDENCE=CHANGE/'evidence'
WORK=Path('build/update-import-rules-for-ru-catalog')
NEW=Path('catalog-tool/build/catalog/ru-feature-manual-names-v1/cities-ru.sqlite')
REPORTS=Path('catalog-tool/build/catalog/ru-feature-manual-source-v1/ru')
ALLOWED={'PPL','PPLA','PPLA2','PPLA3','PPLA4','PPLA5','PPLC','PPLCD'}

def sha(path):
    h=hashlib.sha256()
    with open(path,'rb') as f:
        for block in iter(lambda:f.read(1024*1024),b''):h.update(block)
    return h.hexdigest()

def db(path):
    c=sqlite3.connect(Path(path).resolve().as_uri()+'?mode=ro',uri=True);c.row_factory=sqlite3.Row;return c

def rows(c,sql):return [dict(r) for r in c.execute(sql)]
def tsv(path):
    with open(path,encoding='utf-8-sig',newline='') as f:return list(csv.DictReader(f,delimiter='\t'))
def write_tsv(name,data,fields):
    with (EVIDENCE/name).open('w',encoding='utf8',newline='') as f:
        w=csv.DictWriter(f,fieldnames=fields,delimiter='\t',lineterminator='\n');w.writeheader();w.writerows(data)
def cleanup(key):return re.sub(r"([-'])\1+",r"\1",key.strip("-'"))

def main():
    EVIDENCE.mkdir(exist_ok=True)
    before=json.loads((WORK/'before-hashes.json').read_text(encoding='utf8'))
    after={p:sha(p) for p in before};assert before==after,'Immutable input changed'
    for name,data in [('before-hashes',before),('after-hashes',after)]:
        (EVIDENCE/(name+'.json')).write_text(json.dumps(data,indent=2)+'\n',encoding='utf8')
    old_config=(WORK/'baseline-language-profiles.properties').read_text(encoding='utf8')
    config=Path('catalog-tool/language-profiles.properties').read_text(encoding='utf8')
    added='ru.supplementalNames=codex-artifacts/ru-catalog-correction-missed-populated-cities.tsv\n'
    assert config.count(added)==1 and config.replace(added,'')==old_config,'Unexpected profile configuration change'
    old=db(WORK/'baseline.sqlite');new=db(NEW)
    om=dict(old.execute('SELECT key,value FROM catalog_metadata'));nm=dict(new.execute('SELECT key,value FROM catalog_metadata'))
    assert sha(REPORTS/'supplemental-names.tsv')==sha('codex-artifacts/ru-catalog-correction-missed-populated-cities.tsv')==nm['language.ru.source_supplemental_names_sha256']
    en_equal={}
    for table,condition,order in [('city_names',"language='en'",'nameId'),('country_names',"languageCode='en'",'countryCode'),('cities',"id IN (SELECT cityId FROM city_names WHERE language='en')",'id')]:
        sql=f'SELECT * FROM {table} WHERE {condition} ORDER BY {order}'
        en_equal[table]=rows(old,sql)==rows(new,sql);assert en_equal[table],table
    en_equal['metadata']={k:v for k,v in om.items() if k.startswith('language.en.')}=={k:v for k,v in nm.items() if k.startswith('language.en.')};assert en_equal['metadata']
    a={r['nameId']:r for r in rows(old,"SELECT * FROM city_names WHERE language='ru'")}
    b={r['nameId']:r for r in rows(new,"SELECT * FROM city_names WHERE language='ru'")}
    oc={r['id']:r for r in rows(old,'SELECT * FROM cities')};nc={r['id']:r for r in rows(new,'SELECT * FROM cities')}
    for i in oc.keys() & nc.keys():assert oc[i]==nc[i],('city attributes',i)
    provenance={int(r['nameId']):r for r in tsv(REPORTS/'ru-name-provenance.tsv')}
    changes=[];reasons=Counter()
    for i in sorted(a.keys()|b.keys()):
        left,right=a.get(i),b.get(i)
        if left==right:continue
        row=right or left;changed=[]
        if left is None:
            kind='added';p=provenance[i]
            assert p['decision'] in ('canonical','alias')
            reason='manual_supplement' if p['sourceKind']=='manual_supplement' else 'newly_eligible_source_name_under_existing_v3'
            assert i>=3_000_000_000_000 if reason=='manual_supplement' else i<1_000_000_000_000
        elif right is None:
            kind='removed';p=provenance[i]
            if oc[row['cityId']]['featureCode'] not in ALLOWED:
                assert p['decision']=='skipped' and p['reason']=='parent_city_rejected';reason='unsupported_ru_feature_code'
            else:
                assert p['decision']=='merged'
                retained=b[int(p['retainedId'])];assert retained['cityId']==row['cityId'] and retained['normalizedKey']==cleanup(left['normalizedKey'])
                reason='merged_under_existing_separator_v3'
        else:
            kind='changed';p=provenance[i];changed=[k for k in left if left[k]!=right[k]]
            assert set(changed)<={'normalizedKey','isCanonical'},(i,changed)
            assert right['normalizedKey']==cleanup(left['normalizedKey'])
            reason='existing_v3_key_or_source_canonical_selection'
        changes.append(dict(change=kind,nameId=i,cityId=row['cityId'],displayName=row['displayName'],oldKey=left['normalizedKey'] if left else '',newKey=right['normalizedKey'] if right else '',changedFields=','.join(changed),reason=reason,source=p['source'],sourceLine=p['sourceLine'],retainedId=p['retainedId']))
        reasons[kind+':'+reason]+=1
    write_tsv('ru-name-diff.tsv',changes,['change','nameId','cityId','displayName','oldKey','newKey','changedFields','reason','source','sourceLine','retainedId'])
    oi={r['cityId'] for r in a.values()};ni={r['cityId'] for r in b.values()}
    removed=oi-ni;added_ids=ni-oi
    assert removed=={i for i in oi if oc[i]['featureCode'] not in ALLOWED}
    rank_sql="SELECT DISTINCT cityId,difficulty,familiarityRank FROM city_names WHERE language='ru'"
    old_rank={r['cityId']:(r['difficulty'],r['familiarityRank']) for r in rows(old,rank_sql)}
    new_rank={r['cityId']:(r['difficulty'],r['familiarityRank']) for r in rows(new,rank_sql)}
    assert all(old_rank[i]==new_rank[i] for i in oi & ni)
    manual=tsv(REPORTS/'supplemental-name-decisions.tsv');source=tsv(Path('codex-artifacts/ru-catalog-correction-missed-populated-cities.tsv'))
    assert len(manual)==len(source)==2760 and {r['cityId'] for r in manual}=={r['geonameid'] for r in source}
    for r in manual:
        if r['decision']=='skipped':assert r['reason'] and int(r['nameId']) not in b
        else:
            assert int(r['cityId']) in ni and int(r['retainedId']) in b
            if r['decision']!='merged':assert b[int(r['nameId'])]['displayName']==r['displayName']
    assert [r['cityId'] for r in manual if r['decision']=='skipped']==['601417']
    city_diff=[dict(cityId=i,change='removed',reason='unsupported_ru_feature_code',featureCode=oc[i]['featureCode']) for i in sorted(removed)]
    manual_accepted={int(r['cityId']) for r in manual if r['decision']!='skipped'}
    city_diff += [dict(cityId=i,change='added',reason='manual_supplement' if i in manual_accepted else 'newly_eligible_geonames',featureCode=nc[i]['featureCode']) for i in sorted(added_ids)]
    write_tsv('ru-city-diff.tsv',city_diff,['cityId','change','reason','featureCode'])
    write_tsv('supplemental-name-decisions.tsv',manual,list(manual[0]))
    def counts(c):
        result={'union':c.execute('SELECT COUNT(*) FROM cities').fetchone()[0]}
        for code in ['ru','en']:
            data=rows(c,f"SELECT * FROM city_names WHERE language='{code}'");canonical=[r for r in data if r['isCanonical']]
            result[code]={'cities':len(canonical),'names':len(data),'aliases':len(data)-len(canonical),'difficulty':[sum(r['difficulty']==d for r in canonical) for d in range(1,5)],'countries':c.execute('SELECT COUNT(*) FROM country_names WHERE languageCode=?',(code,)).fetchone()[0]}
        return result
    result={'en_equal':en_equal,'common_city_attributes_equal':True,'retained_ru_indicators_equal':True,'immutable_hashes_equal':len(before),
        'profile_config_change':'only ru.supplementalNames added','profile_config_sha256':sha('catalog-tool/language-profiles.properties'),
        'name_changes':dict(reasons),'removed_ru_cityIds':len(removed),'added_ru_cityIds':len(added_ids),'manual_decisions':dict(Counter(r['decision'] for r in manual)),
        'skipped_manual_names':[r for r in manual if r['decision']=='skipped'],'before':counts(old),'after':counts(new),
        'db_sha256':sha(NEW),'manifest_sha256':sha(NEW.parent/'catalog-manifest.json'),'db_bytes':NEW.stat().st_size}
    (EVIDENCE/'semantic-comparison.json').write_text(json.dumps(result,indent=2,ensure_ascii=False)+'\n',encoding='utf8')
    print(json.dumps(result,indent=2,ensure_ascii=False))

if __name__=='__main__':main()
