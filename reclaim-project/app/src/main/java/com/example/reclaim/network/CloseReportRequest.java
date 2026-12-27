package com.example.reclaim.network;

import com.google.gson.annotations.SerializedName;

/** Body for closing a report. The server accepts only these two reasons. */
public class CloseReportRequest {

    public static final String OWNER_FOUND = "owner found";
    public static final String OWNER_NOT_FOUND = "owner not found";

    @SerializedName("closureReason")
    private final String closureReason;

    public CloseReportRequest(String closureReason) {
        this.closureReason = closureReason;
    }
}
