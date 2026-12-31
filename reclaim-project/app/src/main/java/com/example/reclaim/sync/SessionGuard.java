package com.example.reclaim.sync;

import android.app.Activity;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.example.reclaim.R;
import com.example.reclaim.data.AppStateEvents;
import com.example.reclaim.network.TokenManager;
import com.example.reclaim.notifications.FcmTokenRegistrar;
import com.example.reclaim.ui.auth.LoginActivity;
import com.example.reclaim.ui.report.ReportActivity;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * Sends the user to sign in when the server no longer accepts their token:
 * it expired, the password was reset, or the account was deleted.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class SessionGuard {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** Called when a signed-in request gets a 401. Fine from any thread. */
    public static void onUnauthorized(@NonNull String rejectedAuthHeader) {
        MAIN.post(() -> signOut(rejectedAuthHeader));
    }

    private static void signOut(@NonNull String rejectedAuthHeader) {
        Activity activity = OfflineProtocol.currentActivity();
        // In the background, wait: the next request in the foreground gets here again.
        // The report form saves the report itself first, so nothing typed is lost.
        if (activity == null || activity.isFinishing() || activity instanceof ReportActivity) {
            return;
        }
        // A late reply for an old token must not end a newer session.
        if (!rejectedAuthHeader.equals(TokenManager.getAuthHeader(activity))) {
            return;
        }
        FcmTokenRegistrar.unregister();
        AppStateEvents.clearAllInteracted();
        TokenManager.clearToken(activity);
        Toast.makeText(activity.getApplicationContext(),
                R.string.msg_session_expired, Toast.LENGTH_LONG).show();
        Intent intent = new Intent(activity, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        activity.startActivity(intent);
    }
}
