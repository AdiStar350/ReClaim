package com.example.reclaimbackend.service;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Compares report titles. The app's {@code ItemMatchHelper} uses the same rule,
 * so keep the two in step.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class TitleMatch {

    /**
     * How many whole words longer than 2 letters both titles share, ignoring case.
     * "Car keys" and "Green scarf" share none.
     */
    static int score(String firstTitle, String secondTitle) {
        Set<String> shared = words(firstTitle);
        shared.retainAll(words(secondTitle));
        return shared.size();
    }

    private static Set<String> words(String title) {
        Set<String> words = new HashSet<>();
        if (title == null) {
            return words;
        }
        // Split on anything that is not a letter or digit, in any language.
        for (String word : title.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{M}\\p{N}]+")) {
            if (word.length() > 2) {
                words.add(word);
            }
        }
        return words;
    }
}
