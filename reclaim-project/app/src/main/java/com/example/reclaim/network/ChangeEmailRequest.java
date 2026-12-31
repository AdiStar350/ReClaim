package com.example.reclaim.network;

import com.google.gson.annotations.SerializedName;

import lombok.RequiredArgsConstructor;

/**
 * Body for {@code POST /api/users/me/email/send-otp}.
 */
@RequiredArgsConstructor
public class ChangeEmailRequest {

    @SerializedName("email")
    private final String email;
}
