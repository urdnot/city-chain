import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.sql.*;
import java.util.*;
import java.util.stream.*;

/** Offline analysis only: source database is opened mode=ro with query_only enabled. */
class Recalculate {
    record City(long id, String name, String country, String countryName, String feature,
                long population, double lat, double lon, String first, String last, double old, int difficulty) {
        boolean capital() { return feature.equals("PPLC"); }
        double rank(double bonus) { return capital() ? old + bonus * (1 - old) : old; }
    }
    static Properties model;
    static List<double[]> centers = new ArrayList<>();
    static double value(String key) { return Double.parseDouble(model.getProperty(key)); }
    static double baseline(City c) {
        double minDistance = Double.POSITIVE_INFINITY;
        for (double[] center : centers) {
            double a = Math.pow(Math.sin(Math.toRadians(center[0] - c.lat) / 2), 2)
                + Math.cos(Math.toRadians(c.lat)) * Math.cos(Math.toRadians(center[0]))
                * Math.pow(Math.sin(Math.toRadians(center[1] - c.lon) / 2), 2);
            a = Math.max(0, Math.min(1, a));
            minDistance = Math.min(minDistance, 2 * value("earth.radius.km") * Math.atan2(Math.sqrt(a), Math.sqrt(1-a)));
        }
        double status = Double.parseDouble(model.getProperty("status." + c.feature, model.getProperty("status.default")));
        double distance = Math.exp(-minDistance / value("distance.scale.km"));
        double population = Math.max(0, Math.min(1, Math.log(c.population / value("population.min")) /
                Math.log(value("population.max") / value("population.min"))));
        return value("weight.status") * status + value("weight.distance") * distance + value("weight.population") * population;
    }
    static String hash(Path path) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path)));
    }
    static int difficulty(double rank, double easy) {
        return rank >= easy ? 1 : rank >= value("difficulty.medium") ? 2 : rank >= value("difficulty.hard") ? 3 : 4;
    }
    static String tsv(Object... cells) {
        return Arrays.stream(cells).map(Object::toString).map(s -> s.replace('\t',' ').replace('\n',' ')).collect(Collectors.joining("\t"));
    }
    static void write(Path dir, String name, List<String> rows) throws Exception {
        Files.write(dir.resolve(name), rows, StandardCharsets.UTF_8);
    }
    public static void main(String[] args) throws Exception {
        Path db = Path.of(args[0]).toRealPath(), out = Path.of(args[1]).toAbsolutePath();
        Files.createDirectories(out);
        String before = hash(db);
        Class.forName("org.sqlite.JDBC");
        List<City> cities = new ArrayList<>();
        Map<String,String> metadata = new TreeMap<>();
        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + db.toUri() + "?mode=ro");
             Statement s = conn.createStatement()) {
            s.execute("PRAGMA query_only=ON");
            try (ResultSet rs = s.executeQuery("SELECT key,value FROM catalog_metadata")) {
                while (rs.next()) metadata.put(rs.getString(1), rs.getString(2));
            }
            model = new Properties();
            model.load(new java.io.StringReader(metadata.get("model_config")));
            for (String line : metadata.get("centers_config").lines().skip(1).toList()) {
                String[] f = line.split("\t");
                if (f[0].equals("ru")) centers.add(new double[]{Double.parseDouble(f[3]),Double.parseDouble(f[4])});
            }
            try (ResultSet rs = s.executeQuery("""
                SELECT c.id,n.displayName,c.countryCode,k.name,c.featureCode,c.population,c.latitude,c.longitude,
                    n.firstLetter,n.lastLetter,n.familiarityRank,n.difficulty
                FROM cities c JOIN city_names n ON n.cityId=c.id AND n.isCanonical=1 AND n.language='ru'
                LEFT JOIN country_names k ON k.countryCode=c.countryCode AND k.languageCode='ru' ORDER BY c.id
                """)) {
                while (rs.next()) cities.add(new City(rs.getLong(1),rs.getString(2),rs.getString(3),rs.getString(4),
                    rs.getString(5),rs.getLong(6),rs.getDouble(7),rs.getDouble(8),rs.getString(9),rs.getString(10),rs.getDouble(11),rs.getInt(12)));
            }
            try (ResultSet rs = s.executeQuery("SELECT cityId FROM city_names GROUP BY cityId,language HAVING MIN(familiarityRank)<>MAX(familiarityRank)")) {
                if (rs.next()) throw new IllegalStateException("Aliases disagree on rank");
            }
        }
        double maxError = cities.stream().mapToDouble(c -> Math.abs(baseline(c) - c.old)).max().orElseThrow();
        if (maxError > 1e-12) throw new IllegalStateException("Baseline mismatch " + maxError);
        List<City> capitals = cities.stream().filter(City::capital).sorted(Comparator.comparingDouble(City::old).thenComparingLong(City::id)).toList();
        if (capitals.isEmpty()) throw new IllegalStateException("No PPLC");
        City weakest = capitals.getFirst();
        double recommended = 0.50;
        double exactEasy = weakest.rank(recommended);
        double easy = Math.floor(exactEasy * 1000) / 1000; // Round down: rounding up can exclude the weakest capital.
        double minimalBonusForOldEasy = Math.max(0,(value("difficulty.easy")-weakest.old)/(1-weakest.old));
        double maxNonCapital = cities.stream().filter(c -> !c.capital()).mapToDouble(City::old).max().orElseThrow();
        double pureCapitalsBonus = (maxNonCapital-weakest.old)/(1-weakest.old);
        List<String> scenarios = new ArrayList<>(List.of("bonus\teasyThreshold\teasyTotal\teasyPPLC\teasyNonPPLC\tthresholdOrderValid\tdifficulty2\tdifficulty3\tdifficulty4"));
        double[] bonuses = {0,.1,.2,.25,.3,.35,.4,.5,.6,.7,.75,.8,minimalBonusForOldEasy};
        for (double bonus : bonuses) {
            double threshold = weakest.rank(bonus);
            long[] counts = new long[5];
            for (City c : cities) counts[difficulty(c.rank(bonus),threshold)]++;
            boolean valid = threshold > value("difficulty.medium");
            scenarios.add(tsv(bonus,threshold,counts[1],capitals.size(),counts[1]-capitals.size(),valid,
                valid ? counts[2] : "n/a", valid ? counts[3] : "n/a", valid ? counts[4] : "n/a"));
        }
        write(out,"scenarios.tsv",scenarios);
        List<String> all = new ArrayList<>(List.of("cityId\tcity\tcountryCode\tcountry\tfeatureCode\tpopulation\toldRank\tnewRank\toldDifficulty\tnewDifficulty\tfirstLetter\tlastLetter"));
        List<String> cap = new ArrayList<>(all), easyRows = new ArrayList<>(all), extras = new ArrayList<>(all);
        Comparator<City> order = Comparator.<City>comparingDouble(c -> c.rank(recommended)).reversed().thenComparingLong(City::id);
        for (City c : cities.stream().sorted(order).toList()) {
            String row = tsv(c.id,c.name,c.country,c.countryName,c.feature,c.population,c.old,c.rank(recommended),c.difficulty,
                difficulty(c.rank(recommended),easy),c.first,c.last);
            all.add(row);
            if (c.capital()) cap.add(row);
            if (c.rank(recommended)>=easy) { easyRows.add(row); if (!c.capital()) extras.add(row); }
        }
        write(out,"all-cities.tsv",all); write(out,"capitals.tsv",cap);
        write(out,"easy.tsv",easyRows); write(out,"easy-non-capitals.tsv",extras);
        List<String> status = new ArrayList<>(List.of("featureCode\ttotal\toldEasy\tnewEasy"));
        for (String f : cities.stream().map(City::feature).distinct().sorted().toList()) {
            List<City> group = cities.stream().filter(c -> c.feature.equals(f)).toList();
            status.add(tsv(f,group.size(),group.stream().filter(c->c.difficulty==1).count(),group.stream().filter(c->c.rank(recommended)>=easy).count()));
        }
        write(out,"status-distribution.tsv",status);
        List<String> letters = new ArrayList<>(List.of("letter\teasyStarts\teasyCapitalsStart\teasyEnds\teasyCapitalsEnd"));
        var letterSet = new TreeSet<String>();
        cities.forEach(c->{letterSet.add(c.first);letterSet.add(c.last);});
        for (String letter : letterSet) {
            List<City> e = cities.stream().filter(c -> c.rank(recommended)>=easy).toList();
            letters.add(tsv(letter,e.stream().filter(c->c.first.equals(letter)).count(),e.stream().filter(c->c.capital()&&c.first.equals(letter)).count(),
                e.stream().filter(c->c.last.equals(letter)).count(),e.stream().filter(c->c.capital()&&c.last.equals(letter)).count()));
        }
        write(out,"easy-letter-coverage.tsv",letters);
        // Audit which source PPLC records lie outside the active Russian catalog; do not import them.
        Set<Long> included = cities.stream().map(City::id).collect(Collectors.toSet());
        List<String> missing = new ArrayList<>(List.of("cityId\tsourceName\tcountryCode\tpopulation\tnote"));
        Path source = Path.of("geo-names/cities5000.txt");
        String sourceHash = hash(source);
        if (!sourceHash.equals(metadata.get("source_cities_sha256"))) throw new IllegalStateException("Source TSV differs from catalog snapshot");
        try (var lines = Files.lines(source,StandardCharsets.UTF_8)) {
            lines.forEach(line->{String[] f=line.split("\t",-1); if(f.length>=15&&f[7].equals("PPLC")&&!included.contains(Long.parseLong(f[0])))
                missing.add(tsv(f[0],f[1],f[8],f[14],"Not present in active ru catalog; threshold cannot include an absent city"));});
        }
        write(out,"source-capitals-outside-catalog.tsv",missing);
        String after = hash(db);
        if (!before.equals(after)) throw new IllegalStateException("Source database changed");
        List<String> summary = new ArrayList<>(List.of(
            "source="+db,"sourceSha256="+before,"sourceSha256After="+after,"catalog="+metadata.get("catalog_version"),
            "canonicalCities="+cities.size(),"capitals="+capitals.size(),"capitalsCurrentlyEasy="+capitals.stream().filter(c->c.difficulty==1).count(),
            "baselineMaxError="+maxError,"weakestCapital="+tsv(weakest.id,weakest.name,weakest.country,weakest.population,weakest.old),
            "bonus="+recommended,"maxEasyThresholdToIncludeAllPPLC="+exactEasy,"easyThreshold="+easy,
            "easyTotal="+(easyRows.size()-1),"easyNonCapitals="+(extras.size()-1),
            "minimumBonusForOldEasy="+minimalBonusForOldEasy,"maxNonCapitalRank="+maxNonCapital,
            "bonusBoundaryToSeparateAllCapitals="+pureCapitalsBonus,"sourceCapitalsMissing="+(missing.size()-1),"sourceCitiesSha256="+sourceHash,
            "unchangedNonCapitalRanks="+cities.stream().filter(c->!c.capital()).count()));
        write(out,"summary.txt",summary);
        write(out,"source-model.properties",metadata.get("model_config").lines().toList());
        write(out,"source-cultural-centers.tsv",metadata.get("centers_config").lines().toList());
        summary.forEach(System.out::println);
    }
}
