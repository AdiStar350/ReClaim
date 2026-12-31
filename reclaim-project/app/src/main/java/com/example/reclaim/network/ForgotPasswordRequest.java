package com.example.reclaim.network;

import com.google.gson.annotations.SerializedName;

import lombok.RequiredArgsConstructor;

/**
 * Body for {@code POST /api/auth/forgot-password/send-otp}.
 */
@RequiredArgsConstructor
public class ForgotPasswordRequest {

    @SerializedName("email")
    private final String email;
}
