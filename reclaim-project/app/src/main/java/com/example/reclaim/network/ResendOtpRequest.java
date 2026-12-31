package com.example.reclaim.network;

import com.google.gson.annotations.SerializedName;

import lombok.RequiredArgsConstructor;

/**
 * Body for {@code POST /api/auth/register/resend-otp}.
 */
@RequiredArgsConstructor
public class ResendOtpRequest {

    @SerializedName("email")
    private final String email;
}
