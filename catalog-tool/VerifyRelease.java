import java.nio.file.*;
import java.security.*;
import java.sql.*;
import java.util.*;

/** Independent SQL comparison; does not reimplement normalization or ranking. Run with JDK 21 source launcher. */
class VerifyRelease {
    static Connection open(Path database) throws Exception {
        return DriverManager.getConnection("jdbc:sqlite:" + database.toRealPath().toUri() + "?mode=ro");
    }
    static List<List<String>> rows(Connection c, String sql) throws Exception {
        var result = new ArrayList<List<String>>();
        try (var s = c.createStatement(); var r = s.executeQuery(sql)) {
            while (r.next()) {
                var row = new ArrayList<String>();
                for (int i=1; i<=r.getMetaData().getColumnCount(); i++) {
                    Object value = r.getObject(i);
                    row.add(value instanceof Double d ? Double.toHexString(d) : r.getString(i));
                }
                result.add(row);
            }
        }
        return result;
    }
    static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
    static String hash(Path file) throws Exception {
        var digest = MessageDigest.getInstance("SHA-256");
        try (var input = new DigestInputStream(Files.newInputStream(file),digest)) { input.transferTo(java.io.OutputStream.nullOutputStream()); }
        return HexFormat.of().formatHex(digest.digest());
    }
    public static void main(String[] args) throws Exception {
        if (args.length!=4) throw new IllegalArgumentException("baseline-dir repeat-dir recalculated-dir output-json");
        var baseline = Path.of(args[0]); var repeat = Path.of(args[1]); var updated = Path.of(args[2]);
        String db = "cities-ru.sqlite";
        try (var a = open(baseline.resolve(db)); var b = open(repeat.resolve(db)); var c = open(updated.resolve(db))) {
            var cities = rows(a,"SELECT * FROM cities ORDER BY id");
            var names = rows(a,"SELECT * FROM city_names ORDER BY nameId");
            check(cities.equals(rows(b,"SELECT * FROM cities ORDER BY id")),"Repeated cities differ");
            check(names.equals(rows(b,"SELECT * FROM city_names ORDER BY nameId")),"Repeated names differ");
            check(rows(a,"SELECT * FROM catalog_metadata ORDER BY key").equals(rows(b,"SELECT * FROM catalog_metadata ORDER BY key")),"Repeated stable metadata differ");
            check(cities.equals(rows(c,"SELECT * FROM cities ORDER BY id")),"Recalculation changed cities");
            String immutable = "SELECT nameId,cityId,language,displayName,normalizedKey,firstLetter,lastLetter,lastStart,lastEnd,isCanonical FROM city_names ORDER BY nameId";
            check(rows(a,immutable).equals(rows(c,immutable)),"Recalculation changed immutable names");
            String provenance = "SELECT key,value FROM catalog_metadata WHERE key LIKE 'source_%' OR key IN ('license','attribution','schema_version','normalization_version','letter_rules_version') ORDER BY key";
            check(rows(a,provenance).equals(rows(c,provenance)),"Source provenance changed");
            var before = rows(a,"SELECT nameId,familiarityRank,difficulty FROM city_names ORDER BY nameId");
            var after = rows(c,"SELECT nameId,familiarityRank,difficulty FROM city_names ORDER BY nameId");
            check(before.size()==after.size(),"Recalculation changed name count");
            int changed = 0;
            for (int i=0; i<before.size(); i++) if (!before.get(i).equals(after.get(i))) changed++;
            check(changed>0,"Tuning did not change any score");
            for (var dir: List.of(baseline,repeat,updated)) {
                check(Files.readString(dir.resolve("database.sha256")).startsWith(hash(dir.resolve(db))),"Database hash changed: " + dir);
                check(!Files.exists(dir.resolve(db+"-wal")) && !Files.exists(dir.resolve(db+"-journal")),"Sidecar dependency remains");
            }
            String result = "{\n  \"repeated_logical_data_equal\": true,\n  \"repeated_stable_metadata_equal\": true,\n  \"recalculated_immutable_data_equal\": true,\n  \"source_provenance_preserved\": true,\n  \"release_file_hashes_unchanged\": true,\n  \"cities\": "+cities.size()+",\n  \"names\": "+names.size()+",\n  \"changed_name_scores\": "+changed+"\n}\n";
            Files.writeString(Path.of(args[3]),result);
            System.out.print(result);
        }
    }
}
