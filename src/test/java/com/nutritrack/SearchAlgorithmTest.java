package com.nutritrack;

import com.nutritrack.util.LevenshteinDistance;
import com.nutritrack.util.SearchNormalizer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SearchAlgorithmTest {

    @Test
    void levenshteinBasicCases() {
        assertEquals(0, LevenshteinDistance.distance("rice", "rice"));
        assertEquals(1, LevenshteinDistance.distance("chiken", "chicken"));   // one insert
        assertEquals(1, LevenshteinDistance.distance("panner", "paneer"));    // one replace
        assertEquals(1, LevenshteinDistance.distance("bannana", "banana"));   // one delete
        assertEquals(1, LevenshteinDistance.distance("idly", "idli"));
        assertEquals(1, LevenshteinDistance.distance("biriyani", "biryani"));
        assertEquals(2, LevenshteinDistance.distance("chappathi", "chapati"));
        assertEquals(3, LevenshteinDistance.distance("kitten", "sitting"));
        assertEquals(4, LevenshteinDistance.distance("", "dosa"));
    }

    @Test
    void typoExamplesAreWithinAllowedDistance() {
        String[][] examples = {{"chiken", "chicken"}, {"biriyani", "biryani"}, {"panner", "paneer"},
                {"bannana", "banana"}, {"chappathi", "chapati"}, {"idly", "idli"}};
        for (String[] pair : examples) {
            int allowed = LevenshteinDistance.allowedDistance(pair[0].length());
            assertTrue(LevenshteinDistance.distance(pair[0], pair[1]) <= allowed, pair[0] + " -> " + pair[1]);
        }
    }

    @Test
    void allowedDistanceGrowsWithWordLength() {
        assertEquals(1, LevenshteinDistance.allowedDistance(4));
        assertEquals(2, LevenshteinDistance.allowedDistance(6));
        assertEquals(3, LevenshteinDistance.allowedDistance(10));
    }

    @Test
    void normalizeCleansSearchText() {
        assertEquals("paneer tikka", SearchNormalizer.normalize("  Paneer-Tikka  "));
        assertEquals("rice white cooked", SearchNormalizer.normalize("Rice,   white (cooked)"));
        assertEquals("lady s finger", SearchNormalizer.normalize("Lady's Finger"));
        assertEquals("", SearchNormalizer.normalize(null));
    }

    @Test
    void escapeLikeWildcards() {
        assertEquals("50\\%", SearchNormalizer.escapeLike("50%"));
        assertEquals("a\\_b", SearchNormalizer.escapeLike("a_b"));
    }
}
