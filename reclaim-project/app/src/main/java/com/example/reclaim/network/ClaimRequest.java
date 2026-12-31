package com.example.reclaim.network;

import com.google.gson.annotations.SerializedName;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Body for {@code POST /api/claims}.
 * Item id and the answer to the check question.
 */
@Getter
@RequiredArgsConstructor
public class ClaimRequest {

    @SerializedName("itemId")
    private final String itemId;

    @SerializedName("validationAnswer")
    private final String validationAnswer;
}
