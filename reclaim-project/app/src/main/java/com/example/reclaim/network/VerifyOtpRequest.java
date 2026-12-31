package com.example.reclaim.network;

import com.google.gson.annotations.SerializedName;

import lombok.RequiredArgsConstructor;

/**
 * Body for {@code POST /api/auth/register/verify-otp}.
 */
@RequiredArgsConstructor
public class VerifyOtpRequest {

    @SerializedName("email")
    private final String email;

    @SerializedName("code")
    private final String code;
}
