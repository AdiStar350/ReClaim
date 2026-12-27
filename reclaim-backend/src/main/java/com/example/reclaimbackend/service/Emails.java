package com.example.reclaimbackend.service;

import java.util.Locale;

/**
 * One stored form for emails, so upper/lower case never makes a second account.
 */
final class Emails {

    private Emails() {
    }

    static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
