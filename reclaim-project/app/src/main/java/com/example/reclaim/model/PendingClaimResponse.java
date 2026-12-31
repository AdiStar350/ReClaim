package com.example.reclaim.model;

import com.google.gson.annotations.SerializedName;

import lombok.Getter;

@Getter
public class PendingClaimResponse {

    @SerializedName("claimId")
    private String claimId;

    @SerializedName("itemId")
    private String itemId;

    @SerializedName("itemTitle")
    private String itemTitle;

    @SerializedName("itemImageUrl")
    private String itemImageUrl;

    @SerializedName("claimantId")
    private String claimantId;

    @SerializedName("claimantName")
    private String claimantName;

    @SerializedName("validationAnswer")
    private String validationAnswer;

    @SerializedName("status")
    private String status;

    @SerializedName("verificationQuestion")
    private String verificationQuestion;
}
