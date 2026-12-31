package com.example.reclaim.network;

import com.google.gson.annotations.SerializedName;

import lombok.RequiredArgsConstructor;

/**
 * Body for {@code POST /api/auth/forgot-password/reset}.
 */
@RequiredArgsConstructor
public class ResetPasswordRequest {

    @SerializedName("email")
    private final String email;

    @SerializedName("resetToken")
    private final String resetToken;

    @SerializedName("newPassword")
    private final String newPassword;
}
