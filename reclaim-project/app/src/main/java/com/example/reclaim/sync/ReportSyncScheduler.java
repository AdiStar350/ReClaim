package com.example.reclaim.sync;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.BackoffPolicy;
import androidx.work.Constraints;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.concurrent.TimeUnit;

/**
 * Queues unique work that runs only when the device is online.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ReportSyncScheduler {

    public static final String UNIQUE_WORK_NAME = "reclaim_pending_report_sync";

    public static void enqueue(@NonNull Context context) {
        enqueue(context, ExistingWorkPolicy.KEEP);
    }

    /**
     * Replaces any older work so a new session can retry
     * uploads that waited while unsigned.
     */
    public static void enqueueAfterAuth(@NonNull Context context) {
        enqueue(context, ExistingWorkPolicy.REPLACE);
    }

    private static void enqueue(@NonNull Context context, @NonNull ExistingWorkPolicy policy) {
        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build();

        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(ReportSyncWorker.class)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build();

        WorkManager.getInstance(context.getApplicationContext())
                .enqueueUniqueWork(UNIQUE_WORK_NAME, policy, request);
    }
}
