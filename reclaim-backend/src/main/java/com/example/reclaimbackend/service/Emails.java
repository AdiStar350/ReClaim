package com.example.reclaimbackend.service;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.Locale;

/**
 * One stored form for emails, so upper/lower case never makes a second account.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class Emails {

    static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
