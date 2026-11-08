import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.util.*;
import java.io.*;
import com.example.citygame.domain.language.*;

/** Independent source/SQLite/TSV check. Uses core language rules, not catalog-tool importer or audit. */
class VerifyReview {
 static final class City {
  String[] raw; long line; boolean valid; List<Name> names=new ArrayList<>(); List<Name> retained=new ArrayList<>();
  City(String[] raw,long line) {this.raw=raw;this.line=line;}
  long id(){return Long.parseLong(raw[0]);}
  String code(){return raw[7];}
 }
 static final class Name {
  String[] raw; long line; String reason="",key="",display="",first="",last="",outcome="excluded"; int start,end; long retainedId;
  Name(String[] raw,long line){this.raw=raw;this.line=line;}
  long id(){return Long.parseLong(raw[0]);}
 }
 static void check(boolean ok,String reason){if(!ok) throw new IllegalStateException(reason);}
 static String decode(String text){
  var out=new StringBuilder();
  for(int i=0;i<text.length();i++) {
   char c=text.charAt(i);
   if(c=='\\') {check(++i<text.length(),"Invalid escape"); c=switch(text.charAt(i)){case '\\'->'\\';case 't'->'\t';case 'r'->'\r';case 'n'->'\n';default->throw new IllegalStateException("Unknown escape");};}
   out.append(c);
  }
  return out.toString();
 }
 static List<Map<String,String>> tsv(Path file)throws Exception {
  var result=new ArrayList<Map<String,String>>();
  try(var reader=Files.newBufferedReader(file,StandardCharsets.UTF_8)){
   var header=reader.readLine().split("\t",-1); String line;
   while((line=reader.readLine())!=null){var f=line.split("\t",-1);check(f.length==header.length,"Wrong TSV width: "+file);var row=new LinkedHashMap<String,String>();for(int i=0;i<f.length;i++)row.put(header[i],decode(f[i]));result.add(row);}
  }
  return result;
 }
 static Map<Long,List<String>> rows(Connection db,String sql)throws Exception {
  var result=new TreeMap<Long,List<String>>();
  try(var s=db.createStatement();var r=s.executeQuery(sql)){
   while(r.next()){var value=new ArrayList<String>();for(int i=1;i<=r.getMetaData().getColumnCount();i++)value.add(r.getString(i));check(result.put(r.getLong(1),value)==null,"Duplicate DB ID");}
  }
  return result;
 }
 static Connection open(Path file)throws Exception{return DriverManager.getConnection("jdbc:sqlite:"+file.toRealPath().toUri()+"?mode=ro");}
 static String issueKey(String type,String city,String name,long line){return type+"/"+city+"/"+name+"/"+line;}
 static void same(Map<String,String> row,String column,Object value){check(Objects.equals(row.get(column),String.valueOf(value)),"TSV mismatch "+column+": "+row+" expected="+value);}
 static String esc(String s){return s.replace("\\","\\\\").replace("\t","\\t").replace("\r","\\r").replace("\n","\\n");}
 static void write(Path file,String header,List<List<String>> values)throws Exception{
  try(var w=Files.newBufferedWriter(file,StandardCharsets.UTF_8)){w.write(header+"\n");for(var value:values){w.write(String.join("\t",value.stream().map(VerifyReview::esc).toList())+"\n");}}
 }
 public static void main(String[] args)throws Exception {
  System.setOut(new PrintStream(System.out,true,StandardCharsets.UTF_8));
  Path release=Path.of(args[0]), review=Path.of(args[1]);Files.createDirectories(review);
  var cities=new TreeMap<Long,City>();
  long cityLines=0,nameLines=0;
  try(var r=Files.newBufferedReader(Path.of("geo-names/cities5000.txt"),StandardCharsets.UTF_8)){
   String line;while((line=r.readLine())!=null){cityLines++;var f=line.split("\t",-1);if(f.length<8||!Set.of("PPLC","PPLA").contains(f[7]))continue;
    check(f.length==19,"Unexpected malformed priority city in real source");var c=new City(f,cityLines);
    try {double lat=Double.parseDouble(f[4]),lon=Double.parseDouble(f[5]);c.valid=c.id()>0&&Double.isFinite(lat)&&Double.isFinite(lon)&&lat>=-90&&lat<=90&&lon>=-180&&lon<=180&&f[8].matches("[A-Z]{2}");}catch(NumberFormatException ex){c.valid=false;}
    check(c.valid,"Real-source priority attribute issue needs independent verifier extension: "+f[0]);check(cities.put(c.id(),c)==null,"Duplicate priority source ID");
   }
  }
  var overrides=new HashMap<Long,String>();
  for(var row:tsv(release.resolve("applied-name-overrides.tsv")))overrides.put(Long.parseLong(row.get("alternateNameId")),row.get("displayName"));
  var normalizer=new RussianCityNameNormalizer();var rules=new RussianCityLetterRules();
  try(var r=Files.newBufferedReader(Path.of("geo-names/alternateNamesV2.txt"),StandardCharsets.UTF_8)){
   String line;while((line=r.readLine())!=null){nameLines++;
    int a=line.indexOf('\t'),b=a<0?-1:line.indexOf('\t',a+1),d=b<0?-1:line.indexOf('\t',b+1);
    if(d<0||!line.substring(b+1,d).equals("ru"))continue;
    long cityId;try{cityId=Long.parseLong(line.substring(a+1,b));}catch(NumberFormatException ex){continue;}
    City city=cities.get(cityId);if(city==null)continue;
    var f=line.split("\t",-1);var n=new Name(f,nameLines);city.names.add(n);
    if(f.length!=10){n.reason="names.bad_fields";continue;}
    try{if(n.id()<=0)throw new NumberFormatException();}catch(NumberFormatException ex){n.reason="names.bad_id";continue;}
    boolean flags=true;for(int i=4;i<8;i++)flags&=Set.of("","0","1").contains(f[i]);
    if(!flags){n.reason="names.bad_flags";continue;}
    if(f[7].equals("1")){n.reason="names.historic";continue;}
    n.display=overrides.getOrDefault(n.id(),f[3]);
    var normalized=normalizer.normalize(n.display);
    if(!(normalized instanceof NameNormalizationResult.Success success)){n.reason="names.invalid_name";continue;}
    n.key=success.getKey();var first=rules.firstSymbol(n.display);var last=rules.lastSymbol(n.display);
    if(!(first instanceof CitySymbolResult.Found start)||!(last instanceof CitySymbolResult.Found end)){n.reason="names.no_playable_letter";continue;}
    n.first=String.valueOf(start.getLetter());n.last=String.valueOf(end.getLetter());n.start=end.getRange().getStartInclusive();n.end=end.getRange().getEndExclusive();
    n.outcome="eligible";
   }
  }
  for(var c:cities.values()) {
   var candidates=c.names.stream().filter(n->n.outcome.equals("eligible")).sorted(Comparator.<Name>comparingInt(n->n.raw[4].equals("1")?0:1).thenComparingInt(n->n.raw[5].equals("1")?1:0).thenComparingLong(Name::id)).toList();
   var keys=new LinkedHashMap<String,Name>();for(var n:candidates){var retained=keys.putIfAbsent(n.key,n);if(retained==null){n.outcome="accepted";n.retainedId=n.id();}else{n.outcome="merged";n.reason="duplicate_normalized_key";n.retainedId=retained.id();}}
   c.retained.addAll(keys.values());
  }
  var coverage=new TreeMap<Long,Map<String,String>>();
  for(var row:tsv(release.resolve("priority-city-coverage.tsv")))check(coverage.put(Long.parseLong(row.get("cityId")),row)==null,"Duplicate coverage city");
  check(coverage.keySet().equals(cities.keySet()),"Coverage source ID mismatch");
  var issues=new HashMap<String,Map<String,String>>();
  for(var row:tsv(release.resolve("priority-city-exclusions.tsv"))){var key=issueKey(row.get("entityType"),row.get("cityId"),row.get("alternateNameId"),Long.parseLong(row.get("sourceLine")));check(issues.put(key,row)==null,"Duplicate audit issue");}
  long accepted=0,merged=0,rejected=0,colloquial=0,ignoredDates=0,included=0;
  var totals=new TreeMap<String,int[]>();totals.put("PPLC",new int[3]);totals.put("PPLA",new int[3]);
  try(var db=open(release.resolve("cities-ru.sqlite"));var old=open(Path.of("app/src/main/assets/catalog/cities-ru.sqlite"))) {
   var actualCities=rows(db,"SELECT * FROM cities WHERE featureCode IN ('PPLC','PPLA')");
   var actualNames=rows(db,"SELECT n.* FROM city_names n JOIN cities c ON c.id=n.cityId WHERE c.featureCode IN ('PPLC','PPLA')");
   var expectedCityIds=new TreeSet<Long>();var expectedNameIds=new TreeSet<Long>();
   for(var c:cities.values()){
    boolean present=!c.retained.isEmpty();if(present){included++;expectedCityIds.add(c.id());}var t=totals.get(c.code());t[0]++;t[present?1:2]++;
    var row=coverage.get(c.id());same(row,"sourceCityName",c.raw[1]);same(row,"countryCode",c.raw[8]);same(row,"featureCode",c.code());same(row,"sourceLine",c.line);same(row,"included",present);
    long ca=c.names.stream().filter(n->n.outcome.equals("accepted")).count(),cm=c.names.stream().filter(n->n.outcome.equals("merged")).count(),cr=c.names.stream().filter(n->n.outcome.equals("excluded")).count();
    same(row,"ruCandidateRows",c.names.size());same(row,"acceptedNameRows",ca);same(row,"mergedNameRows",cm);same(row,"rejectedNameRows",cr);
    check(ca+cm+cr==c.names.size(),"Unaccounted names");accepted+=ca;merged+=cm;rejected+=cr;
    String cityReason=present?"":c.names.isEmpty()?"no_ru_candidates":"all_ru_candidates_rejected";same(row,"cityReason",cityReason);
    same(row,"canonicalName",present?c.retained.getFirst().display:"");same(row,"canonicalNameId",present?c.retained.getFirst().id():"");
    if(!present){var issue=issues.remove(issueKey("city",c.raw[0],"",c.line));check(issue!=null,"Missing city issue "+c.id());same(issue,"reasonCode",cityReason);same(issue,"sourceFile","cities5000.txt");}
    for(var n:c.names){
     if(n.outcome.equals("accepted")){
      expectedNameIds.add(n.id());var values=actualNames.get(n.id());check(values!=null,"Missing accepted name "+n.id());
      check(values.get(1).equals(c.raw[0])&&values.get(2).equals("ru")&&values.get(3).equals(n.display)&&values.get(4).equals(n.key)&&values.get(5).equals(n.first)&&values.get(6).equals(n.last)&&values.get(7).equals(""+n.start)&&values.get(8).equals(""+n.end)&&values.get(9).equals(n==c.retained.getFirst()?"1":"0"),"Stored name mismatch "+n.id());
      if(n.raw[6].equals("1"))colloquial++;if(!n.raw[8].isEmpty()||!n.raw[9].isEmpty())ignoredDates++;
     }else{
      var issue=issues.remove(issueKey("name",c.raw[0],n.raw[0],n.line));check(issue!=null,"Missing name issue "+n.raw[0]);same(issue,"outcome",n.outcome);same(issue,"reasonCode",n.reason);
      same(issue,"sourceName",n.raw[3]);same(issue,"sourcePreferred",n.raw[4]);same(issue,"sourceColloquial",n.raw[6]);same(issue,"sourceHistoric",n.raw[7]);same(issue,"sourceFrom",n.raw[8]);same(issue,"sourceTo",n.raw[9]);same(issue,"sourceFile","alternateNamesV2.txt");
      same(issue,"retainedNameId",n.outcome.equals("merged")?n.retainedId:"");check(!issue.get("reason").isBlank(),"Missing human explanation");
     }
    }
   }
   check(actualCities.keySet().equals(expectedCityIds),"Priority SQLite city ID mismatch");check(actualNames.keySet().equals(expectedNameIds),"Priority SQLite name ID mismatch");check(issues.isEmpty(),"Unexpected audit rows: "+issues.keySet());
   check(actualNames.containsKey(1593294L)&&actualNames.get(1593294L).get(3).equals("Ереван"),"Yerevan missing");check(!actualNames.containsKey(20848923L),"Historic Erivan accepted");
   String nonpriority=" NOT IN ('PPLC','PPLA')";
   check(rows(db,"SELECT * FROM cities WHERE featureCode"+nonpriority).equals(rows(old,"SELECT * FROM cities WHERE featureCode"+nonpriority)),"Nonpriority cities changed");
   check(rows(db,"SELECT n.* FROM city_names n JOIN cities c ON c.id=n.cityId WHERE c.featureCode"+nonpriority).equals(rows(old,"SELECT n.* FROM city_names n JOIN cities c ON c.id=n.cityId WHERE c.featureCode"+nonpriority)),"Nonpriority names or indicators changed");
   var newMeta=rowsText(db,"SELECT key,value FROM catalog_metadata");var oldMeta=rowsText(old,"SELECT key,value FROM catalog_metadata");
   for(var key:List.of("source_cities_sha256","source_names_sha256","source_overrides_sha256","model_sha256","centers_sha256"))check(newMeta.get(key).equals(oldMeta.get(key)),"Input/model hash changed: "+key);
   var allCities=rows(db,"SELECT * FROM cities");var oldCities=rows(old,"SELECT * FROM cities");var allNames=rows(db,"SELECT * FROM city_names");var oldNames=rows(old,"SELECT * FROM city_names");
   var cityChanges=new ArrayList<List<String>>();var nameChanges=new ArrayList<List<String>>();
   var cityIds=new TreeSet<Long>(allCities.keySet());cityIds.addAll(oldCities.keySet());
   for(var id:cityIds)if(!Objects.equals(allCities.get(id),oldCities.get(id))){var c=allCities.getOrDefault(id,oldCities.get(id));cityChanges.add(List.of(""+id,oldCities.containsKey(id)?allCities.containsKey(id)?"CHANGED":"REMOVED":"ADDED",c.get(1),c.get(2)));}
   var nameIds=new TreeSet<Long>(allNames.keySet());nameIds.addAll(oldNames.keySet());
   for(var id:nameIds)if(!Objects.equals(allNames.get(id),oldNames.get(id))){var n=allNames.get(id);var o=oldNames.get(id);nameChanges.add(List.of(""+id,(n==null?o:n).get(1),o==null?"ADDED":n==null?"REMOVED":"CHANGED",o==null?"":o.get(3),n==null?"":n.get(3),o==null?"":o.get(9),n==null?"":n.get(9)));}
   write(review.resolve("city-changes.tsv"),"cityId\tchange\tcountryCode\tfeatureCode",cityChanges);write(review.resolve("name-changes.tsv"),"nameId\tcityId\tchange\toldName\tnewName\toldCanonical\tnewCanonical",nameChanges);
   var summary=new StringBuilder("Independent source/SQLite/audit verification: PASS\n");
   summary.append("cities5000 rows=").append(cityLines).append("; alternateNames rows=").append(nameLines).append('\n');
   totals.forEach((code,t)->summary.append(code).append(" source=").append(t[0]).append(" included=").append(t[1]).append(" missing=").append(t[2]).append('\n'));
   summary.append("priority ru candidates=").append(accepted+merged+rejected).append(" accepted=").append(accepted).append(" merged=").append(merged).append(" rejected=").append(rejected).append('\n');
   summary.append("accepted colloquial=").append(colloquial).append(" accepted dated=").append(ignoredDates).append('\n');
   summary.append("nonpriority logical cities/names/indicators unchanged; all source/model hashes equal\n");
   summary.append("city change rows=").append(cityChanges.size()).append("; name change rows=").append(nameChanges.size()).append('\n');
   summary.append("Yerevan accepted; historic Erivan excluded; every coverage and exclusion row reconciled\n");
   Files.writeString(review.resolve("independent-verification.txt"),summary,StandardCharsets.UTF_8);System.out.print(summary);
  }
 }
 static Map<String,String> rowsText(Connection db,String sql)throws Exception{var result=new TreeMap<String,String>();try(var s=db.createStatement();var r=s.executeQuery(sql)){while(r.next())result.put(r.getString(1),r.getString(2));}return result;}
}
