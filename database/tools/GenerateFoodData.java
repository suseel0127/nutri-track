import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Builds the starting food database SQL files from:
 *   1. the USDA FoodData Central "SR Legacy" CSV download (public domain, CC0)
 *   2. indian_recipes.txt  (Indian dishes calculated from USDA ingredients)
 *   3. common_foods.txt    (English / Hindi / Telugu names for common foods)
 *
 * This is a one-time helper tool. It is NOT part of the web application.
 *
 * How to run (from the project folder):
 *   java database/tools/GenerateFoodData.java "C:/path/to/FoodData_Central_sr_legacy_food_csv_2018-04"
 *
 * Output: database/food_data.sql, database/food_aliases.sql, database/food_servings.sql
 */
public class GenerateFoodData {

    // USDA nutrient ids
    static final String ENERGY = "1008", ENERGY_ATWATER_SPECIFIC = "2048", ENERGY_ATWATER_GENERAL = "2047";
    static final String PROTEIN = "1003", FAT = "1004", CARBS = "1005";

    // USDA categories we leave out: Baby Foods, Fast Foods, American Indian/Alaska Native,
    // Restaurant Foods, Branded Food Products, Quality Control Materials
    static final Set<String> SKIPPED_CATEGORIES = Set.of("3", "21", "24", "25", "26", "27");

    static final Set<String> PLANT_CATEGORIES = Set.of("2", "9", "11", "12", "16", "20"); // spices, fruits, vegetables, nuts, legumes, grains
    static final Set<String> MEAT_CATEGORIES = Set.of("5", "7", "10", "13", "15", "17");  // poultry, sausages, pork, beef, fish, lamb

    static final String[] PREPARATION_WORDS = {"raw", "boiled", "steamed", "fried", "roasted", "baked", "grilled",
            "broiled", "stewed", "braised", "cooked", "dried", "dry", "canned", "frozen"};

    static final Set<String> MEAT_WORDS = Set.of("chicken", "beef", "pork", "fish", "meat", "bacon", "ham", "lard",
            "gelatin", "anchovy", "anchovies", "shrimp", "tuna", "salmon", "turkey", "lamb", "veal", "sausage", "crab",
            "tallow", "mutton", "duck", "goat");
    static final Set<String> DAIRY_WORDS = Set.of("milk", "butter", "cheese", "cream", "yogurt", "whey", "ghee", "honey", "casein");
    static final Set<String> EGG_WORDS = Set.of("egg", "eggs");

    static class Food {
        String source, externalId, name, category, preparation, diet, quality;
        double calories, protein, fat, carbs;
        boolean recommendable;
    }

    static class Serving {
        String unit, description, source;
        double grams;
        boolean estimate;
    }

    static Map<String, Food> foods = new LinkedHashMap<>();          // key = source + ":" + externalId
    static Map<String, List<Serving>> servings = new LinkedHashMap<>();
    static Map<String, List<String[]>> aliases = new LinkedHashMap<>(); // value = {alias, language}

    public static void main(String[] args) throws Exception {
        if (args.length != 1) {
            System.out.println("Usage: java database/tools/GenerateFoodData.java <USDA SR Legacy CSV folder>");
            return;
        }
        Path usda = Paths.get(args[0]);
        Path tools = Paths.get("database", "tools");

        loadUsdaFoods(usda);
        loadUsdaServings(usda);
        loadCommonFoods(tools.resolve("common_foods.txt"));
        loadRecipes(tools.resolve("indian_recipes.txt"));

        writeFoods(Paths.get("database", "food_data.sql"));
        writeAliases(Paths.get("database", "food_aliases.sql"));
        writeServings(Paths.get("database", "food_servings.sql"));

        long recipes = foods.values().stream().filter(f -> f.source.equals("NUTRITRACK_RECIPE")).count();
        int aliasCount = aliases.values().stream().mapToInt(List::size).sum();
        int servingCount = servings.values().stream().mapToInt(List::size).sum();
        System.out.println("Foods: " + foods.size() + " (USDA: " + (foods.size() - recipes) + ", recipe estimates: " + recipes + ")");
        System.out.println("Aliases: " + aliasCount + ", servings: " + servingCount);
    }

    // ---------------- USDA foods ----------------

    static void loadUsdaFoods(Path folder) throws IOException {
        Map<String, String> categoryNames = new HashMap<>();
        for (String[] row : readCsv(folder.resolve("food_category.csv"))) {
            categoryNames.put(row[0], row[2]);
        }

        // nutrient values: fdcId -> (nutrientId -> amount)
        Set<String> wanted = Set.of(ENERGY, ENERGY_ATWATER_SPECIFIC, ENERGY_ATWATER_GENERAL, PROTEIN, FAT, CARBS);
        Map<String, Map<String, Double>> nutrients = new HashMap<>();
        for (String[] row : readCsv(folder.resolve("food_nutrient.csv"))) {
            if (wanted.contains(row[2]) && !row[3].isEmpty()) {
                nutrients.computeIfAbsent(row[1], k -> new HashMap<>()).put(row[2], Double.parseDouble(row[3]));
            }
        }

        int skippedMissing = 0;
        for (String[] row : readCsv(folder.resolve("food.csv"))) {
            String fdcId = row[0], name = row[2], categoryId = row[3];
            if (SKIPPED_CATEGORIES.contains(categoryId)) continue;

            Map<String, Double> n = nutrients.getOrDefault(fdcId, Map.of());
            Double energy = n.containsKey(ENERGY) ? n.get(ENERGY)
                    : n.containsKey(ENERGY_ATWATER_SPECIFIC) ? n.get(ENERGY_ATWATER_SPECIFIC) : n.get(ENERGY_ATWATER_GENERAL);
            // Missing values are never treated as zero: the food is left out instead
            if (energy == null || !n.containsKey(PROTEIN) || !n.containsKey(FAT) || !n.containsKey(CARBS)) {
                skippedMissing++;
                continue;
            }

            Food f = new Food();
            f.source = "USDA_FDC";
            f.externalId = fdcId;
            f.name = name.replace(" (Includes foods for USDA's Food Distribution Program)", "");
            f.category = categoryNames.get(categoryId);
            f.preparation = preparationFromName(f.name);
            f.diet = dietFromCategory(categoryId, f.name);
            f.quality = "REFERENCE";
            f.calories = energy;
            f.protein = n.get(PROTEIN);
            f.fat = n.get(FAT);
            f.carbs = n.get(CARBS);
            foods.put(key(f.source, fdcId), f);
        }
        System.out.println("USDA foods skipped because a nutrient value was missing: " + skippedMissing);
    }

    static String preparationFromName(String name) {
        Set<String> words = new HashSet<>(Arrays.asList(normalize(name).split(" ")));
        for (String p : PREPARATION_WORDS) {
            if (words.contains(p)) {
                String label = p.equals("dry") ? "dried" : p;
                return Character.toUpperCase(label.charAt(0)) + label.substring(1);
            }
        }
        return "Not specified";
    }

    /** Conservative rule: if we are not sure, the food is UNKNOWN. */
    static String dietFromCategory(String categoryId, String name) {
        Set<String> words = new HashSet<>(Arrays.asList(normalize(name).split(" ")));
        boolean hasMeat = !Collections.disjoint(words, MEAT_WORDS);
        boolean hasDairy = !Collections.disjoint(words, DAIRY_WORDS);
        boolean hasEgg = !Collections.disjoint(words, EGG_WORDS);

        if (MEAT_CATEGORIES.contains(categoryId) || hasMeat) return "NON_VEG";
        if (PLANT_CATEGORIES.contains(categoryId)) return (hasDairy || hasEgg) ? "UNKNOWN" : "VEGAN";
        if (categoryId.equals("1")) return hasEgg ? "EGG" : "VEGETARIAN";           // Dairy and Egg Products
        if (categoryId.equals("4")) {                                                // Fats and Oils
            if (name.startsWith("Oil,") && !name.contains("fish")) return "VEGAN";
            if (hasDairy) return "VEGETARIAN";
            return "UNKNOWN";
        }
        if (categoryId.equals("14")) return (hasDairy || hasEgg) ? "UNKNOWN" : "VEGAN"; // non-alcoholic beverages
        return "UNKNOWN";
    }

    // ---------------- USDA serving sizes ----------------

    static void loadUsdaServings(Path folder) throws IOException {
        Map<String, Map<String, Serving>> best = new HashMap<>();
        Map<String, Integer> piecePriority = new HashMap<>();

        for (String[] row : readCsv(folder.resolve("food_portion.csv"))) {
            String fdcId = row[1];
            if (!foods.containsKey(key("USDA_FDC", fdcId)) || row[3].isEmpty() || row[7].isEmpty()) continue;
            double amount = Double.parseDouble(row[3]);
            double grams = Double.parseDouble(row[7]);
            String modifier = row[6].trim();
            String m = modifier.toLowerCase();
            if (amount <= 0 || grams <= 0) continue;

            String unit = null;
            int priority = 0;
            if (m.startsWith("cup")) unit = "cup";
            else if (m.startsWith("tbsp") || m.startsWith("tablespoon")) unit = "tbsp";
            else if (m.startsWith("tsp") || m.startsWith("teaspoon")) unit = "tsp";
            else if (m.startsWith("medium")) { unit = "piece"; priority = 1; }
            else if (m.startsWith("piece")) { unit = "piece"; priority = 2; }
            else if (m.startsWith("large")) { unit = "piece"; priority = 3; }
            else if (m.startsWith("small")) { unit = "piece"; priority = 4; }
            else if (m.startsWith("slice")) { unit = "piece"; priority = 5; }
            if (unit == null) continue;

            Map<String, Serving> forFood = best.computeIfAbsent(fdcId, k -> new HashMap<>());
            if (unit.equals("piece")) {
                Integer old = piecePriority.get(fdcId);
                if (old != null && old <= priority) continue;
                piecePriority.put(fdcId, priority);
            } else if (forFood.containsKey(unit)) {
                continue; // keep the first cup / tbsp / tsp listed by USDA
            }

            Serving s = new Serving();
            s.unit = unit;
            s.grams = grams / amount;
            s.description = formatNumber(amount) + " " + modifier;
            s.source = "USDA FoodData Central";
            forFood.put(unit, s);
        }

        for (Map.Entry<String, Map<String, Serving>> e : best.entrySet()) {
            Food food = foods.get(key("USDA_FDC", e.getKey()));
            List<Serving> list = new ArrayList<>(e.getValue().values());

            // Millilitres only for liquids, using the food's own cup weight (1 US cup = 236.6 ml)
            Serving cup = e.getValue().get("cup");
            if (cup != null && isLiquid(food)) {
                Serving ml = new Serving();
                ml.unit = "ml";
                ml.grams = cup.grams / 236.588;
                ml.description = "1 ml (from USDA cup weight " + formatNumber(cup.grams) + " g)";
                ml.source = "USDA FoodData Central (from cup weight)";
                list.add(ml);
            }
            servings.put(key("USDA_FDC", e.getKey()), list);
        }
    }

    static boolean isLiquid(Food f) {
        String n = f.name.toLowerCase();
        return "Beverages".equals(f.category) || n.startsWith("milk,") || n.startsWith("oil,")
                || n.startsWith("soymilk") || n.contains("juice") || n.contains("coconut water");
    }

    // ---------------- common foods (aliases + recommendable) ----------------

    static void loadCommonFoods(Path file) throws IOException {
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] p = line.split("\\|", -1);
            String k = key("USDA_FDC", p[0].trim());
            Food f = foods.get(k);
            if (f == null) throw new IllegalStateException("common_foods.txt: unknown USDA id " + p[0]);
            addAliases(k, p[1]);
            f.recommendable = p[2].trim().equals("yes");
            if (!p[3].isBlank()) f.diet = p[3].trim();
        }
    }

    // ---------------- recipe estimates ----------------

    static void loadRecipes(Path file) throws IOException {
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] p = line.split("\\|", -1);
            String code = p[0].trim();
            double yield = Double.parseDouble(p[4].trim());

            double cal = 0, pro = 0, fat = 0, carb = 0;
            List<String> diets = new ArrayList<>();
            for (String item : p[5].split(";")) {
                String[] parts = item.trim().split(":");
                Food ing;
                double grams;
                if (parts[0].equals("R")) {
                    ing = foods.get(key("NUTRITRACK_RECIPE", parts[1]));
                    grams = Double.parseDouble(parts[2]);
                } else {
                    ing = foods.get(key("USDA_FDC", parts[0]));
                    grams = Double.parseDouble(parts[1]);
                }
                if (ing == null) throw new IllegalStateException("Recipe " + code + ": unknown ingredient " + item);
                cal += ing.calories * grams / 100;
                pro += ing.protein * grams / 100;
                fat += ing.fat * grams / 100;
                carb += ing.carbs * grams / 100;
                diets.add(ing.diet);
            }

            if (!p[6].isBlank()) { // retention factors, for example paneer (whey is drained away)
                for (String r : p[6].split(";")) {
                    String[] kv = r.split(":");
                    double factor = Double.parseDouble(kv[1]);
                    if (kv[0].equals("protein")) pro *= factor;
                    if (kv[0].equals("fat")) fat *= factor;
                    if (kv[0].equals("carbs")) carb *= factor;
                }
                cal = pro * 4 + fat * 9 + carb * 4;
            }

            Food f = new Food();
            f.source = "NUTRITRACK_RECIPE";
            f.externalId = code;
            f.name = p[1].trim();
            f.category = p[2].trim();
            f.preparation = p[3].trim();
            f.diet = combineDiets(diets);
            f.quality = "RECIPE_ESTIMATE";
            // Dry ingredients (soya chunks) and chutneys are not suggested as a meal
            f.recommendable = !f.preparation.equals("Dry") && !f.category.equals("Indian - Chutneys");
            f.calories = cal * 100 / yield;
            f.protein = pro * 100 / yield;
            f.fat = fat * 100 / yield;
            f.carbs = carb * 100 / yield;
            String k = key(f.source, code);
            foods.put(k, f);
            addAliases(k, p[7]);

            List<Serving> list = new ArrayList<>();
            for (String s : p[8].split(";")) {
                if (s.isBlank()) continue;
                String[] sp = s.split(":", 3);
                Serving sv = new Serving();
                sv.unit = sp[0];
                sv.grams = Double.parseDouble(sp[1]);
                sv.description = sp[2];
                sv.source = "NutriTrack estimate";
                sv.estimate = true;
                list.add(sv);
            }
            servings.put(k, list);
        }
    }

    /** The dish gets the most restrictive class of its ingredients. */
    static String combineDiets(List<String> diets) {
        if (diets.contains("NON_VEG")) return "NON_VEG";
        if (diets.contains("UNKNOWN")) return "UNKNOWN";
        if (diets.contains("EGG")) return "EGG";
        if (diets.contains("VEGETARIAN")) return "VEGETARIAN";
        return "VEGAN";
    }

    static void addAliases(String foodKey, String text) {
        List<String[]> list = aliases.computeIfAbsent(foodKey, k -> new ArrayList<>());
        for (String a : text.split(";")) {
            if (a.isBlank()) continue;
            String[] parts = a.split(":");
            String name = parts[0].trim();
            boolean duplicate = list.stream().anyMatch(x -> normalize(x[0]).equals(normalize(name)));
            if (!duplicate) list.add(new String[]{name, parts.length > 1 ? parts[1].trim() : "English"});
        }
    }

    // ---------------- writing SQL ----------------

    static void writeFoods(Path out) throws IOException {
        try (PrintWriter w = writer(out)) {
            w.println("-- Generated by database/tools/GenerateFoodData.java. Do not edit by hand.");
            w.println("-- Sources: USDA FoodData Central SR Legacy (public domain) and NutriTrack recipe estimates.");
            w.println("-- All nutrition values are per 100 grams.");
            w.println("-- Running it again updates the reference values but keeps ids and usage counts.");
            String onConflict = "ON CONFLICT (source, external_id) DO UPDATE SET food_name = EXCLUDED.food_name,"
                    + " normalized_name = EXCLUDED.normalized_name, category = EXCLUDED.category,"
                    + " preparation_type = EXCLUDED.preparation_type, dietary_classification = EXCLUDED.dietary_classification,"
                    + " calories = EXCLUDED.calories, protein = EXCLUDED.protein, fat = EXCLUDED.fat,"
                    + " carbohydrates = EXCLUDED.carbohydrates, data_quality = EXCLUDED.data_quality,"
                    + " recommendable = EXCLUDED.recommendable, updated_at = CURRENT_TIMESTAMP;";
            int i = 0;
            for (Food f : foods.values()) {
                if (i % 500 == 0) {
                    if (i > 0) w.println(onConflict);
                    w.println("INSERT INTO foods (food_name, normalized_name, category, preparation_type, dietary_classification,"
                            + " calories, protein, fat, carbohydrates, source, external_id, data_quality, recommendable) VALUES");
                } else {
                    w.println(",");
                }
                w.print("(" + q(f.name) + "," + q(normalize(f.name)) + "," + q(f.category) + "," + q(f.preparation) + ","
                        + q(f.diet) + "," + round(f.calories) + "," + round(f.protein) + "," + round(f.fat) + ","
                        + round(f.carbs) + "," + q(f.source) + "," + q(f.externalId) + "," + q(f.quality) + ","
                        + f.recommendable + ")");
                i++;
            }
            w.println();
            w.println(onConflict);
        }
    }

    static void writeAliases(Path out) throws IOException {
        try (PrintWriter w = writer(out)) {
            w.println("-- Generated by database/tools/GenerateFoodData.java. Run after food_data.sql.");
            w.println("INSERT INTO food_aliases (food_id, alias_name, normalized_alias, language)");
            w.println("SELECT f.id, v.alias_name, v.normalized_alias, v.language FROM (VALUES");
            List<String> rows = new ArrayList<>();
            for (Map.Entry<String, List<String[]>> e : aliases.entrySet()) {
                Food f = foods.get(e.getKey());
                for (String[] a : e.getValue()) {
                    rows.add("(" + q(f.source) + "," + q(f.externalId) + "," + q(a[0]) + "," + q(normalize(a[0])) + "," + q(a[1]) + ")");
                }
            }
            w.println(String.join(",\n", rows));
            w.println(") AS v(source, external_id, alias_name, normalized_alias, language)");
            w.println("JOIN foods f ON f.source = v.source AND f.external_id = v.external_id");
            w.println("ON CONFLICT (food_id, normalized_alias) DO NOTHING;");
        }
    }

    static void writeServings(Path out) throws IOException {
        try (PrintWriter w = writer(out)) {
            w.println("-- Generated by database/tools/GenerateFoodData.java. Run after food_data.sql.");
            List<String> rows = new ArrayList<>();
            for (Map.Entry<String, List<Serving>> e : servings.entrySet()) {
                Food f = foods.get(e.getKey());
                for (Serving s : e.getValue()) {
                    rows.add("(" + q(f.source) + "," + q(f.externalId) + "," + q(s.unit) + "," + q(s.description) + ","
                            + String.format(Locale.ROOT, "%.3f", s.grams) + "," + q(s.source) + "," + s.estimate + ")");
                }
            }
            for (int start = 0; start < rows.size(); start += 1000) {
                w.println("INSERT INTO food_servings (food_id, unit_name, serving_description, grams_per_unit, source, is_estimate)");
                w.println("SELECT f.id, v.unit_name, v.description, v.grams, v.source_text, v.is_estimate FROM (VALUES");
                w.println(String.join(",\n", rows.subList(start, Math.min(start + 1000, rows.size()))));
                w.println(") AS v(source, external_id, unit_name, description, grams, source_text, is_estimate)");
                w.println("JOIN foods f ON f.source = v.source AND f.external_id = v.external_id");
                w.println("ON CONFLICT (food_id, unit_name) DO NOTHING;");
            }
        }
    }

    // ---------------- small helpers ----------------

    /** Same rule as SearchNormalizer in the web application. */
    static String normalize(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }

    static String key(String source, String id) { return source + ":" + id; }

    static String q(String s) { return s == null ? "NULL" : "'" + s.replace("'", "''") + "'"; }

    static String round(double v) { return String.format(Locale.ROOT, "%.2f", v); }

    static String formatNumber(double v) {
        return v == Math.floor(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.2f", v).replaceAll("0+$", "");
    }

    static PrintWriter writer(Path p) throws IOException {
        return new PrintWriter(Files.newBufferedWriter(p, StandardCharsets.UTF_8));
    }

    /** Reads a CSV file (with quoted fields) and skips the header line. */
    static List<String[]> readCsv(Path file) throws IOException {
        List<String[]> rows = new ArrayList<>();
        try (BufferedReader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line = r.readLine(); // header
            while ((line = r.readLine()) != null) {
                rows.add(parseCsvLine(line));
            }
        }
        return rows;
    }

    static String[] parseCsvLine(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (inQuotes) {
                if (c == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') { cur.append('"'); i++; }
                else if (c == '"') inQuotes = false;
                else cur.append(c);
            } else if (c == '"') {
                inQuotes = true;
            } else if (c == ',') {
                fields.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        fields.add(cur.toString());
        return fields.toArray(new String[0]);
    }
}
