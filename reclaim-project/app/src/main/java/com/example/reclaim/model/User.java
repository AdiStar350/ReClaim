package com.example.reclaim.model;

import com.google.gson.annotations.SerializedName;

import lombok.Getter;

/**
 * A ReClaim user.
 */
@Getter
public class User {

    @SerializedName("id")
    private String id;

    @SerializedName("email")
    private String email;

    @SerializedName("name")
    private String name;

    @SerializedName("phoneNumber")
    private String phoneNumber;

    @SerializedName("profilePictureUrl")
    private String profilePictureUrl;
}
