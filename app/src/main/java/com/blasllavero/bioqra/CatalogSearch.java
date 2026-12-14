package com.blasllavero.bioqra;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Normalize pasted phrases for matching only, never for display or storage. */
final class CatalogSearch {
    private static final Pattern SPACES = Pattern.compile("[\\s\\p{Z}]+");

    private CatalogSearch() {}

    static String key(String value) {
        String compact = SPACES.matcher(value).replaceAll(" ").trim();
        return Normalizer.normalize(compact.toLowerCase(Locale.ROOT), Normalizer.Form.NFC);
    }
}
