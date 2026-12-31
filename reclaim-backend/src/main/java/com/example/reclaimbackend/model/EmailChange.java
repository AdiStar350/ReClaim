package com.example.reclaimbackend.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * A new email waiting for its code. The user keeps the old email until then.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Document(collection = "email_change_otps")
public class EmailChange {

    /** The user's id, so each user has at most one change waiting. */
    @Id
    private String userId;

    private String newEmail;

    /** Hashed 6-digit code. */
    private String otpHash;

    /** How many wrong codes have been tried. */
    private int attempts;

    private Instant expiresAt;
}
