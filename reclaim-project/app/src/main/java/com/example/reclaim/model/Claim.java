package com.example.reclaim.model;

import com.google.gson.annotations.SerializedName;

import lombok.Getter;

/**
 * A claim on a found item.
 */
@Getter
public class Claim {

    @SerializedName("id")
    private String id;

    @SerializedName("itemId")
    private String itemId;

    @SerializedName("validationAnswer")
    private String validationAnswer;

    @SerializedName("status")
    private String status;

    @SerializedName("closureReason")
    private String closureReason;

    @SerializedName("itemTitle")
    private String itemTitle;

    @SerializedName("itemImageUrl")
    private String itemImageUrl;

    @SerializedName("decisionAcknowledged")
    private boolean decisionAcknowledged;
}
