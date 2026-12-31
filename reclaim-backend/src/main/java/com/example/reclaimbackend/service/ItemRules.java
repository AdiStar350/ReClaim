package com.example.reclaimbackend.service;

import com.example.reclaimbackend.model.Item;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.Set;

/**
 * What a report must contain. Same rules as the app's report form.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ItemRules {

    /** Same list as {@code item_categories} in the app's strings.xml. */
    static final Set<String> CATEGORIES = Set.of(
            "Electronics", "Documents", "Keys", "Wallets", "Clothing", "Bags", "Other");

    /**
     * Stops with 400 if a required field is missing or a value makes no sense.
     */
    static void check(Item item) {
        item.setType(normalizeType(item.getType()));
        requireText(item.getTitle(), "Title");
        requireText(item.getDescription(), "Description");
        requireText(item.getCategory(), "Category");
        requireText(item.getLocation(), "Location");
        if ("Found".equals(item.getType())) {
            requireText(item.getVerificationQuestion(), "Verification question");
        }
        requireRange(item.getLatitude(), 90, "Latitude");
        requireRange(item.getLongitude(), 180, "Longitude");
    }

    /** Stops with 400 if this is not one of the app's categories. */
    static void checkCategory(String category) {
        if (category == null || !CATEGORIES.contains(category)) {
            throw badRequest("Unknown category");
        }
    }

    /** Returns exactly "Lost" or "Found", since search compares the exact text. */
    static String normalizeType(String type) {
        if ("Lost".equalsIgnoreCase(type)) {
            return "Lost";
        }
        if ("Found".equalsIgnoreCase(type)) {
            return "Found";
        }
        throw badRequest("Type must be Lost or Found");
    }

    private static void requireText(String value, String field) {
        if (!StringUtils.hasText(value)) {
            throw badRequest(field + " is required");
        }
    }

    private static void requireRange(Double value, double limit, String field) {
        if (value != null && !(Math.abs(value) <= limit)) {
            throw badRequest(field + " is out of range");
        }
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
