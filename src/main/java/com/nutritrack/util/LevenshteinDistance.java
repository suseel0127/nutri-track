package com.nutritrack.util;

/**
 * Levenshtein distance = the smallest number of single-letter changes
 * (insert, delete or replace) needed to turn one word into another.
 * Example: "chiken" -> "chicken" needs 1 insert, so the distance is 1.
 */
public class LevenshteinDistance {

    public static int distance(String a, String b) {
        // previous[j] = distance between the first i-1 letters of a and the first j letters of b
        int[] previous = new int[b.length() + 1];
        int[] current = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) previous[j] = j;

        for (int i = 1; i <= a.length(); i++) {
            current[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int replaceCost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                current[j] = Math.min(Math.min(
                                current[j - 1] + 1,          // insert
                                previous[j] + 1),            // delete
                        previous[j - 1] + replaceCost);      // replace (or keep)
            }
            int[] temp = previous;
            previous = current;
            current = temp;
        }
        return previous[b.length()];
    }

    /** Short words may have fewer mistakes than long words. */
    public static int allowedDistance(int wordLength) {
        if (wordLength <= 4) return 1;
        if (wordLength <= 8) return 2;
        return 3;
    }
}
