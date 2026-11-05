import java.io.StringReader;
import java.nio.file.*;
import java.security.*;
import java.sql.*;
import java.util.*;

/** Independent SQL verification of a threshold-only catalog release. */
class VerifyDifficulty {
    static void check(boolean value, String message) {
        if (!value) throw new IllegalStateException(message);
    }
    static Connection open(Path path) throws Exception {
        return DriverManager.getConnection("jdbc:sqlite:" + path.toRealPath().toUri() + "?mode=ro");
    }
    static String hash(Path path) throws Exception {
        var digest = MessageDigest.getInstance("SHA-256");
        try (var input = new DigestInputStream(Files.newInputStream(path), digest)) {
            input.transferTo(java.io.OutputStream.nullOutputStream());
        }
        return HexFormat.of().formatHex(digest.digest());
    }
    static List<List<String>> rows(Connection c, String sql) throws Exception {
        var result = new ArrayList<List<String>>();
        try (var s = c.createStatement(); var r = s.executeQuery(sql)) {
            while (r.next()) {
                var row = new ArrayList<String>();
                for (int i = 1; i <= r.getMetaData().getColumnCount(); i++) {
                    Object value = r.getObject(i);
                    row.add(value instanceof Double d ? Double.toHexString(d) : r.getString(i));
                }
                result.add(row);
            }
        }
        return result;
    }
    static Map<String,String> metadata(Connection c) throws Exception {
        var result = new TreeMap<String,String>();
        for (var row : rows(c, "SELECT key,value FROM catalog_metadata ORDER BY key")) result.put(row.get(0), row.get(1));
        return result;
    }
    static Properties model(String text) throws Exception {
        var result = new Properties();
        result.load(new StringReader(text));
        return result;
    }
    public static void main(String[] args) throws Exception {
        check(args.length == 3, "Usage: baseline.sqlite updated.sqlite output.json");
        var baseline = Path.of(args[0]); var updated = Path.of(args[1]);
        String baselineHash = hash(baseline), updatedHash = hash(updated);
        check(baselineHash.equals("5a5111feab179c3e98e9a8eac17f427ffe0a3edb5ce4bb8fb8c4b807bfcf9b90"), "Wrong baseline hash");
        try (var a = open(baseline); var b = open(updated)) {
            check(rows(a,"SELECT * FROM cities ORDER BY id").equals(rows(b,"SELECT * FROM cities ORDER BY id")), "City data changed");
            String immutableNames = "SELECT nameId,cityId,language,displayName,normalizedKey,firstLetter,lastLetter,lastStart,lastEnd,isCanonical,familiarityRank FROM city_names ORDER BY nameId";
            check(rows(a,immutableNames).equals(rows(b,immutableNames)), "Name data or exact familiarityRank changed");
            var expected = List.of(List.of("1","595"),List.of("2","2400"),List.of("3","10000"),List.of("4","20396"));
            var distribution = rows(b,"SELECT difficulty,COUNT(*) FROM city_names WHERE isCanonical=1 AND language='ru' GROUP BY difficulty ORDER BY difficulty");
            check(distribution.equals(expected), "Unexpected city distribution: " + distribution);
            check(rows(b,"SELECT COUNT(*) FROM city_names WHERE difficulty != CASE WHEN familiarityRank>=0.6 THEN 1 WHEN familiarityRank>=0.4585 THEN 2 WHEN familiarityRank>=0.288127 THEN 3 ELSE 4 END").equals(List.of(List.of("0"))), "Incorrect classification");
            check(rows(b,"SELECT COUNT(*) FROM (SELECT cityId,language FROM city_names GROUP BY cityId,language HAVING MIN(difficulty)!=MAX(difficulty))").equals(List.of(List.of("0"))), "Alias difficulty differs");
            var before = metadata(a); var after = metadata(b);
            check(after.get("catalog_version").equals("stage3-difficulty-v1"), "Wrong version");
            check(after.get("parent_catalog_version").equals(before.get("catalog_version")), "Wrong parent");
            check(!after.get("model_sha256").equals(before.get("model_sha256")), "Model hash did not change");
            var originalModel = model(before.get("model_config")); var updatedModel = model(after.get("model_config"));
            check(updatedModel.getProperty("difficulty.easy").equals("0.6") && updatedModel.getProperty("difficulty.medium").equals("0.4585") && updatedModel.getProperty("difficulty.hard").equals("0.288127"), "Wrong model thresholds");
            for (String key : List.of("difficulty.medium","difficulty.hard")) { originalModel.remove(key); updatedModel.remove(key); }
            check(originalModel.equals(updatedModel), "Other model parameters changed");
            for (String key : List.of("catalog_version","parent_catalog_version","model_sha256","model_config")) { before.remove(key); after.remove(key); }
            check(before.equals(after), "Other metadata/provenance/centers changed");
            for (var path : List.of(baseline,updated)) {
                check(!Files.exists(Path.of(path+"-wal")) && !Files.exists(Path.of(path+"-journal")), "Sidecar dependency remains");
                check(Files.readString(path.getParent().resolve("database.sha256")).startsWith(hash(path)), "Release hash mismatch");
            }
            var oldScores = rows(a,"SELECT nameId,difficulty FROM city_names ORDER BY nameId");
            var newScores = rows(b,"SELECT nameId,difficulty FROM city_names ORDER BY nameId");
            int changed = 0;
            for (int i = 0; i < oldScores.size(); i++) if (!oldScores.get(i).equals(newScores.get(i))) changed++;
            String result = "{\n  \"city_distribution\": [595,2400,10000,20396],\n  \"cities_equal\": true,\n  \"names_and_exact_familiarity_rank_equal\": true,\n  \"all_names_classified_correctly\": true,\n  \"alias_difficulty_equal\": true,\n  \"source_hashes_centers_and_other_model_parameters_preserved\": true,\n  \"baseline_sha256\": \""+baselineHash+"\",\n  \"updated_sha256\": \""+updatedHash+"\",\n  \"changed_name_difficulties\": "+changed+"\n}\n";
            Files.writeString(Path.of(args[2]),result);
            System.out.print(result);
        }
        check(hash(baseline).equals(baselineHash), "Baseline changed during verification");
    }
}
