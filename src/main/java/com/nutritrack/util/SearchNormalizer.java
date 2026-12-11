package com.nutritrack.util;

import java.util.Locale;

/** Cleans up search text so that "  Paneer-Tikka " and "paneer tikka" are searched the same way. */
public class SearchNormalizer {

    public static final int MIN_LENGTH = 2;
    public static final int MAX_LENGTH = 50;

    /**
     * Lowercase, replace anything that is not a letter or digit with a space,
     * and collapse repeated spaces. The food data generator uses the same rule.
     */
    public static String normalize(String text) {
        if (text == null) return "";
        return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }

    /** Escapes the LIKE wildcards % and _ so they are searched as normal characters. */
    public static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
