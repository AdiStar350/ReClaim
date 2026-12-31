package com.example.reclaim.model;

import com.google.gson.annotations.SerializedName;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.Accessors;

/**
 * A lost or found item.
 */
@Getter
@NoArgsConstructor
public class Item {

    @SerializedName("id")
    private String id;

    @Setter
    @SerializedName("title")
    private String title;

    @Setter
    @SerializedName("description")
    private String description;

    @Setter
    @SerializedName("category")
    private String category;

    @Setter
    @SerializedName("location")
    private String location;

    @SerializedName("status")
    private String status;

    @SerializedName("closureReason")
    private String closureReason;

    @Setter
    @SerializedName("type")
    private String type;

    @Setter
    @SerializedName("imageUrl")
    private String imageUrl;

    @Setter
    @SerializedName("verificationQuestion")
    private String verificationQuestion;

    @Setter
    @SerializedName("latitude")
    private Double latitude;

    @Setter
    @SerializedName("longitude")
    private Double longitude;

    @SerializedName("reportedAt")
    private String reportedAt;

    @SerializedName("ownerId")
    private String ownerId;

    @SerializedName("ownerName")
    private String ownerName;

    @SerializedName("ownerProfilePictureUrl")
    private String ownerProfilePictureUrl;

    @Setter
    @SerializedName("targetLostReportId")
    private String targetLostReportId;

    /** Read with {@code hasUserAlreadyInteracted()}. */
    @Accessors(fluent = true)
    @SerializedName("hasUserAlreadyInteracted")
    private boolean hasUserAlreadyInteracted;
}
