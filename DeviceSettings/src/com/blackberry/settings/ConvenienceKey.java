/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.blackberry.settings;

import android.content.ContentResolver;
import android.provider.Settings;
import android.text.TextUtils;

/**
 * Settings of the Convenience key, the side key below the volume rocker (KEYCODE_ASSIST).
 * Shared by the settings screen and {@link ConvenienceKeyHandler}, which runs in system_server,
 * so this class must only use framework APIs.
 */
public final class ConvenienceKey {

    /** Settings.Secure key of the action, one of the ACTION_* values. */
    public static final String SETTING_ACTION = "convenience_key_action";
    /** Settings.Secure key of the package launched by {@link #ACTION_APP}. */
    public static final String SETTING_APP = "convenience_key_app";

    /** Let the system handle the key: open the default digital assistant. */
    public static final int ACTION_ASSISTANT = 0;
    /** Open the app chosen in {@link #SETTING_APP}. */
    public static final int ACTION_APP = 1;
    /** Open the default wallet app. */
    public static final int ACTION_WALLET = 2;
    /** Take a screenshot. */
    public static final int ACTION_SCREENSHOT = 3;
    /** Do nothing. */
    public static final int ACTION_NOTHING = 4;

    private ConvenienceKey() {}

    public static int getAction(ContentResolver resolver, int userId) {
        final int action = Settings.Secure.getIntForUser(resolver, SETTING_ACTION,
                ACTION_ASSISTANT, userId);
        if (action < ACTION_ASSISTANT || action > ACTION_NOTHING) {
            return ACTION_ASSISTANT;
        }
        if (action == ACTION_APP && TextUtils.isEmpty(getApp(resolver, userId))) {
            // No app chosen yet, keep the default behaviour
            return ACTION_ASSISTANT;
        }
        return action;
    }

    public static String getApp(ContentResolver resolver, int userId) {
        return Settings.Secure.getStringForUser(resolver, SETTING_APP, userId);
    }
}
