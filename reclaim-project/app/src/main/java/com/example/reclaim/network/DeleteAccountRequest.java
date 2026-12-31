package com.example.reclaim.network;

import com.google.gson.annotations.SerializedName;

import lombok.RequiredArgsConstructor;

/**
 * Body for {@code DELETE /api/users/me}.
 */
@RequiredArgsConstructor
public class DeleteAccountRequest {

    @SerializedName("name")
    private final String name;

    @SerializedName("password")
    private final String password;
}
