package com.nutritrack.service;

import com.nutritrack.dto.Responses.*;
import com.nutritrack.exception.ApiException;
import com.nutritrack.model.Food;
import com.nutritrack.model.FoodServing;
import com.nutritrack.repository.FoodRepository;
import com.nutritrack.repository.FoodRepository.FoodMatch;
import com.nutritrack.util.LevenshteinDistance;
import com.nutritrack.util.SearchNormalizer;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Food search, in this order of priority:
 *   1. exact name
 *   2. exact alternative name (e.g. "brinjal" -> Eggplant, raw)
 *   3. prefix of a name or alternative name ("pa" -> Paneer, Papaya, Paratha)
 *   4. partial match (all words appear in the name)
 *   5. typo correction with Levenshtein distance (only if 1-4 found nothing)
 * Inside each step, popular foods come first, then common foods, then alphabetical order.
 */
@Service
public class FoodSearchService {

    public static final int AUTOCOMPLETE_SIZE = 10;
    public static final int PAGE_SIZE = 20;
    public static final int MAX_PAGE = 5;

    private final FoodRepository foodRepository;
    private final ExternalFoodApiService externalApi;
    private final CacheService cacheService;
    private final RateLimitService rateLimitService;

    /** Every word used in food names and aliases, kept in memory for typo correction. */
    private volatile Set<String> vocabulary = null;

    public FoodSearchService(FoodRepository foodRepository, ExternalFoodApiService externalApi,
                             CacheService cacheService, RateLimitService rateLimitService) {
        this.foodRepository = foodRepository;
        this.externalApi = externalApi;
        this.cacheService = cacheService;
        this.rateLimitService = rateLimitService;
    }

    public static String validateSearchTerm(String query) {
        if (query == null || query.length() > SearchNormalizer.MAX_LENGTH) {
            throw ApiException.badRequest("Search text must be at most " + SearchNormalizer.MAX_LENGTH + " characters.");
        }
        String normalized = SearchNormalizer.normalize(query);
        if (normalized.length() < SearchNormalizer.MIN_LENGTH) {
            throw ApiException.badRequest("Please type at least 2 letters.");
        }
        return normalized;
    }

    // ---------------- local search ----------------

    public SearchResult search(String query, int page, int size) {
        String term = validateSearchTerm(query);
        if (page < 1 || page > MAX_PAGE) throw ApiException.badRequest("Invalid page number.");
        if (size < 1 || size > PAGE_SIZE) throw ApiException.badRequest("Invalid page size.");

        int needed = page * size + 1; // one extra row tells us if there is another page
        List<FoodMatch> matches = searchLocal(term, needed);
        String correctedQuery = null;

        if (matches.isEmpty()) {
            String corrected = correctTypos(term);
            if (!corrected.equals(term)) {
                matches = searchLocal(corrected, needed);
                correctedQuery = corrected;
            }
        }

        int from = Math.min((page - 1) * size, matches.size());
        int to = Math.min(page * size, matches.size());
        List<FoodSearchItem> items = new ArrayList<>();
        for (FoodMatch m : matches.subList(from, to)) items.add(toItem(m));
        return new SearchResult(items, correctedQuery, page, matches.size() > page * size);
    }

    private List<FoodMatch> searchLocal(String term, int needed) {
        // LinkedHashMap keeps the priority order and removes duplicate foods
        Map<Long, FoodMatch> results = new LinkedHashMap<>();
        addAll(results, foodRepository.findByExactName(term, needed), needed);
        addAll(results, foodRepository.findByExactAlias(term, needed), needed);
        addAll(results, foodRepository.findByPrefix(term, needed), needed);
        if (results.size() < needed) {
            List<String> words = Arrays.stream(term.split(" ")).limit(5).toList();
            addAll(results, foodRepository.findByAllWords(words, needed), needed);
        }
        return new ArrayList<>(results.values());
    }

    private static void addAll(Map<Long, FoodMatch> results, List<FoodMatch> found, int needed) {
        for (FoodMatch m : found) {
            if (results.size() >= needed) return;
            results.putIfAbsent(m.food().id(), m);
        }
    }

    private static FoodSearchItem toItem(FoodMatch m) {
        Food f = m.food();
        return new FoodSearchItem(f.id(), f.foodName(), f.category(), f.preparationType(),
                f.calories(), f.protein(), f.fat(), f.carbohydrates(), f.dataQuality(), m.matchedAlias());
    }

    // ---------------- typo correction ----------------

    /**
     * Replaces each unknown word with the closest known word.
     * Only words with the same first letter and a similar length are compared,
     * so we never compare against every food in the database.
     */
    String correctTypos(String term) {
        Set<String> words = getVocabulary();
        List<String> corrected = new ArrayList<>();
        for (String word : term.split(" ")) {
            if (word.length() < 3 || words.contains(word)) {
                corrected.add(word);
                continue;
            }
            int allowed = LevenshteinDistance.allowedDistance(word.length());
            String best = word;
            int bestDistance = allowed + 1;
            for (String candidate : words) {
                if (candidate.charAt(0) != word.charAt(0)) continue;
                if (Math.abs(candidate.length() - word.length()) > allowed) continue;
                int d = LevenshteinDistance.distance(word, candidate);
                if (d < bestDistance || (d == bestDistance && candidate.compareTo(best) < 0)) {
                    best = candidate;
                    bestDistance = d;
                }
            }
            corrected.add(bestDistance <= allowed ? best : word);
        }
        return String.join(" ", corrected);
    }

    private Set<String> getVocabulary() {
        if (vocabulary == null) {
            synchronized (this) {
                if (vocabulary == null) {
                    Set<String> words = ConcurrentHashMap.newKeySet();
                    for (String name : foodRepository.findAllSearchNames()) addWords(words, name);
                    vocabulary = words;
                }
            }
        }
        return vocabulary;
    }

    /** Called after a new food is imported, so typo correction knows its words too. */
    public void addToVocabulary(String normalizedName) {
        if (vocabulary != null) addWords(vocabulary, normalizedName);
    }

    private static void addWords(Set<String> words, String name) {
        for (String w : name.split(" ")) {
            if (w.length() >= 3 && Character.isLetter(w.charAt(0))) words.add(w);
        }
    }

    // ---------------- food details ----------------

    public FoodDetail getFood(long id) {
        Food food = foodRepository.findById(id).orElseThrow(() -> ApiException.notFound("Food not found."));
        List<FoodServing> servings = foodRepository.findServings(id);
        List<String> aliases = foodRepository.findAliases(id);
        return new FoodDetail(food, servings, aliases, qualityNote(food.dataQuality()));
    }

    public static String qualityNote(String dataQuality) {
        return switch (dataQuality) {
            case "REFERENCE" -> "Source: USDA FoodData Central reference data.";
            case "EXTERNAL_API" -> "Source: USDA FoodData Central (added through online search).";
            case "RECIPE_ESTIMATE" -> "Nutritional values are approximate and may vary depending on ingredients and preparation.";
            default -> "Source information not available.";
        };
    }

    // ---------------- online search (USDA API) ----------------

    public OnlineSearchResult searchOnline(String query, long userId) {
        String term = validateSearchTerm(query);
        if (!externalApi.isConfigured()) {
            throw new ApiException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                    "Online food search is not set up (no USDA API key). You can still search the local food database.");
        }

        // 1. temporary cache  2. negative cache  3. one shared API call for identical searches
        List<OnlineFood> results = cacheService.getOnlineResults(term);
        if (results == null) {
            if (cacheService.isKnownNoResult(term)) {
                return new OnlineSearchResult(List.of(), "No foods found online for \"" + term + "\".");
            }
            results = cacheService.runOnce("search:" + term, () -> {
                rateLimitService.checkExternalRequest(userId);
                List<OnlineFood> found = externalApi.search(term);
                if (found.isEmpty()) cacheService.putNoResult(term);
                else cacheService.putOnlineResults(term, found);
                return found;
            }, 15);
        }
        if (results.isEmpty()) {
            return new OnlineSearchResult(List.of(), "No foods found online for \"" + term + "\".");
        }

        // Mark foods that are already in our database
        List<String> ids = results.stream().map(r -> String.valueOf(r.fdcId())).toList();
        Map<String, Long> local = foodRepository.findLocalIdsForExternalIds(FoodImportService.SOURCE_USDA, ids);
        List<OnlineFood> marked = results.stream()
                .map(r -> r.withLocalFoodId(local.get(String.valueOf(r.fdcId()))))
                .toList();
        return new OnlineSearchResult(marked, null);
    }
}
