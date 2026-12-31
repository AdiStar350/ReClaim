package com.example.reclaim.network;

import com.google.gson.annotations.SerializedName;

import lombok.Getter;

/**
 * Reply from {@code POST /api/auth/forgot-password/verify-otp}.
 * Holds the token used to set a new password.
 */
@Getter
public class ResetTokenResponse {

    @SerializedName("resetToken")
    private String resetToken;
}
