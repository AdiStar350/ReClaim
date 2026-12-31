package com.example.reclaim.util;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * Keeps content clear of the phone's navigation bar.
 * Newer Android versions draw the app behind that bar.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class SystemBars {

    /** Adds the navigation bar's height to the bottom padding from the layout. */
    public static void padBottom(@NonNull View view) {
        int layoutPadding = view.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> {
            int bar = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom;
            v.setPadding(v.getPaddingLeft(), v.getPaddingTop(),
                    v.getPaddingRight(), layoutPadding + bar);
            return insets;
        });
    }
}
