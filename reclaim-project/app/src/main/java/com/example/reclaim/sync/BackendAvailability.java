package com.example.reclaim.sync;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Whether the API last answered.
 * The device can have internet while the server is down.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class BackendAvailability {

    @Getter
    private static volatile boolean reachable = true;

    public static void markReachable() {
        reachable = true;
        OfflineProtocol.resetOutageAck();
    }

    public static void markUnreachable() {
        reachable = false;
    }

    /**
     * Status codes that mean the API did not answer,
     * even though HTTP finished.
     */
    public static boolean isUnreachableStatus(int code) {
        return code == 502 || code == 503 || code == 504
                || code == 521 || code == 522 || code == 523;
    }
}
