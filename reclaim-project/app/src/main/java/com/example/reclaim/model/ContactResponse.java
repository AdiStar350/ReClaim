package com.example.reclaim.model;

import com.google.gson.annotations.SerializedName;

import lombok.Getter;

@Getter
public class ContactResponse {

    @SerializedName("name")
    private String name;

    @SerializedName("email")
    private String email;

    @SerializedName("phoneNumber")
    private String phoneNumber;
}
