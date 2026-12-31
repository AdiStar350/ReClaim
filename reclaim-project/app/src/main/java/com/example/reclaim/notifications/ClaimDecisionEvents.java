package com.example.reclaim.notifications;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * App-wide note that a {@code CLAIM_DECISION} push arrived.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ClaimDecisionEvents {

    private static final MutableLiveData<Long> SIGNAL = new MutableLiveData<>();

    public static LiveData<Long> live() {
        return SIGNAL;
    }

    public static void notifyReceived() {
        SIGNAL.postValue(System.currentTimeMillis());
    }
}
