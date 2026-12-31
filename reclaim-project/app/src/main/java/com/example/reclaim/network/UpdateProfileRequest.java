package com.example.reclaim.network;

import com.google.gson.annotations.SerializedName;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class UpdateProfileRequest {

    @SerializedName("name")
    private final String name;

    @SerializedName("email")
    private final String email;

    @SerializedName("phoneNumber")
    private final String phoneNumber;

    @SerializedName("profilePictureUrl")
    private final String profilePictureUrl;
}
