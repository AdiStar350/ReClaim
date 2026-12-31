package com.example.reclaim.network;

import com.google.gson.annotations.SerializedName;

import lombok.Getter;

/**
 * Reply from {@code POST /api/auth/login}.
 */
@Getter
public class LoginResponse {

    @SerializedName("token")
    private String token;
}
