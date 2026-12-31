package com.example.reclaim.network;

import com.google.gson.annotations.SerializedName;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Body for {@code POST /api/auth/login}.
 */
@Getter
@RequiredArgsConstructor
public class LoginRequest {

    @SerializedName("email")
    private final String email;

    @SerializedName("password")
    private final String password;
}
