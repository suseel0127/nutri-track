# Food Data Sources

## Summary

| Source | Foods | data_quality | Licence |
|--------|-------|--------------|---------|
| USDA FoodData Central – SR Legacy (April 2018) | 6,862 | `REFERENCE` | Public domain (CC0 1.0) |
| NutriTrack recipe estimates (calculated from USDA ingredients) | 47 | `RECIPE_ESTIMATE` | Our own calculation |
| Foods added by users through online search (USDA API) | grows over time | `EXTERNAL_API` | Public domain (CC0 1.0) |

Total at start: **6,909 foods**, **386 alternative names**, **4,424 serving sizes**.

No nutrition value was typed in by hand or invented. Every number comes either directly from USDA or from a
documented calculation on USDA ingredient values.

## 1. USDA FoodData Central – SR Legacy

- Download: https://fdc.nal.usda.gov/download-datasets (file `FoodData_Central_sr_legacy_food_csv_2018-04.zip`)
- Licence: USDA states the data are in the public domain, published under CC0 1.0. No permission is needed;
  USDA asks users to cite FoodData Central as the source.
- Citation: *U.S. Department of Agriculture, Agricultural Research Service. FoodData Central, 2019. fdc.nal.usda.gov.*

What we kept:
- All foods except these categories: Baby Foods, Fast Foods, Restaurant Foods, American Indian/Alaska Native Foods,
  Branded Food Products, Quality Control Materials.
- Only foods that have all four values: energy (kcal), protein, fat, carbohydrate. In SR Legacy every kept food had
  all four values, so no food had to be dropped for missing data.
- Energy uses USDA nutrient 1008 (kcal); 2048/2047 (Atwater energy) only when 1008 is missing.
- Serving sizes from `food_portion.csv`: the first "cup", "tbsp" and "tsp" entry, and a "piece" from the
  "medium" portion (else "piece", "large", "small", "slice"). Millilitres are only offered for liquids and are
  worked out from that food's own cup weight (1 US cup = 236.6 ml), never by assuming 1 ml = 1 g.

Dietary classification is assigned by a conservative rule using the USDA category and words in the name
(see `GenerateFoodData.java`). When the rule is not sure, the food is marked `UNKNOWN` and is not used for
vegetarian, eggetarian or vegan recommendations.

## 2. NutriTrack recipe estimates (Indian dishes)

SR Legacy has very few Indian dishes. 47 common dishes (idli, dosa, pesarattu, sambar, dal, biryani, paneer
dishes, curries, chutneys, sweets and more) were **calculated** from USDA ingredients. The full recipes, with
every ingredient and its weight, are in [`tools/indian_recipes.txt`](tools/indian_recipes.txt).

Method: sum the ingredient nutrients, divide by the cooked weight of the dish, multiply by 100.
Cooked weights and serving sizes are typical home-cooking estimates, so these values are approximate. The app
shows "estimate" next to these foods and the message *"Nutritional values are approximate and may vary depending
on ingredients and preparation."*

Special cases:
- **Paneer**: made from 1 kg whole milk giving 180 g paneer, keeping 80% of the protein, 90% of the fat and 10%
  of the carbohydrate (the rest leaves with the whey). Calories are then 4/9/4 kcal per gram of protein/fat/carbs.
- **Poha**: flattened rice is approximated by parboiled rice (dry), because SR Legacy has no flattened rice.
- **Soya chunks**: approximated by USDA defatted soy flour (soya chunks are made from it).
- **Chapati, paratha, naan** are direct USDA entries ("commercially prepared"), not estimates.

Not included because no reliable value was available in the datasets used: ragi (finger millet), bajra (pearl
millet), gongura leaves (USDA "Roselle" is the fruit calyx, not the leaves). Users can still look for these with
"Search more foods online".

## 3. Foods added through online search

When a user picks a food from the USDA online results, the server fetches its details from USDA itself, checks
the values (0–900 kcal, each macronutrient 0–100 g, and protein + fat + carbs at most 105 g per 100 g) and stores
it with `data_quality = EXTERNAL_API`. Only Foundation, SR Legacy and Survey (FNDDS) foods are offered; branded
products are not. Imported foods get dietary classification `UNKNOWN`, because we do not guess.

## Regenerating the SQL files

```powershell
java database/tools/GenerateFoodData.java "C:\path\to\FoodData_Central_sr_legacy_food_csv_2018-04"
```

This rewrites `food_data.sql`, `food_aliases.sql` and `food_servings.sql`. Running `setup.ps1` again updates
existing foods (ids and usage counts are kept).
