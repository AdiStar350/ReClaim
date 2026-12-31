package com.example.reclaim.network;

import com.google.gson.annotations.SerializedName;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class ClaimReviewRequest {

    @SerializedName("status")
    private final String status;
}
