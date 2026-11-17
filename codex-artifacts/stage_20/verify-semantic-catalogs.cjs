// node codex-artifacts/stage_20/verify-semantic-catalogs.cjs <baseline> <candidate>
const fs=require('node:fs'),crypto=require('node:crypto'),{DatabaseSync}=require('node:sqlite');
if(process.argv.length!==4) throw Error('Expected baseline and candidate SQLite paths');
const paths=process.argv.slice(2),dbs=paths.map(p=>new DatabaseSync(p,{readOnly:true}));
const digest=value=>crypto.createHash('sha256').update(value).digest('hex');
const result={files:paths.map(p=>({path:p,size:fs.statSync(p).size,sha256:digest(fs.readFileSync(p))})),tables:{}};
for(const [table,order] of [['cities','id'],['city_names','cityId,language,normalizedKey,nameId'],['country_names','countryCode,languageCode']]) {
  const rows=dbs.map(d=>d.prepare(`SELECT * FROM ${table} ORDER BY ${order}`).all());
  const json=rows.map(JSON.stringify);
  result.tables[table]={counts:rows.map(r=>r.length),fingerprints:json.map(digest),equal:json[0]===json[1]};
}
result.difficulty=dbs.map(d=>d.prepare('SELECT difficulty,COUNT(*) AS count FROM city_names WHERE isCanonical=1 GROUP BY difficulty ORDER BY difficulty').all());
result.equal=Object.values(result.tables).every(t=>t.equal);
dbs.forEach(d=>d.close());process.stdout.write(JSON.stringify(result,null,2)+'\n');
if(!result.equal)process.exitCode=1;
