package com.example.reclaim.network;

import com.google.gson.annotations.SerializedName;

import lombok.RequiredArgsConstructor;

/** Body for saving this device's push token. */
@RequiredArgsConstructor
public class FcmTokenRequest {

    @SerializedName("token")
    private final String token;
}
