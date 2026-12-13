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

    /** Package of this app. */
    static final String PACKAGE_NAME = "com.blackberry.settings";

    /** Settings.Secure key of the action, one of the ACTION_* values. */
    public static final String SETTING_ACTION = "convenience_key_action";
    /** Settings.Secure key of the package launched by {@link #ACTION_APP}. */
    public static final String SETTING_APP = "convenience_key_app";
    /** Settings.Secure key of the function toggled by {@link #ACTION_FUNCTION}. */
    public static final String SETTING_FUNCTION = "convenience_key_function";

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
    /** Toggle the system function chosen in {@link #SETTING_FUNCTION}. */
    public static final int ACTION_FUNCTION = 5;

    // Values of SETTING_FUNCTION, keep in sync with convenience_key_function_values
    public static final String FUNCTION_FLASHLIGHT = "flashlight";
    public static final String FUNCTION_SILENT = "silent";
    public static final String FUNCTION_DND = "dnd";
    public static final String FUNCTION_PLAY_PAUSE = "play_pause";
    public static final String FUNCTION_AIRPLANE = "airplane";
    public static final String FUNCTION_WIFI = "wifi";
    public static final String FUNCTION_BLUETOOTH = "bluetooth";
    public static final String FUNCTION_MOBILE_DATA = "mobile_data";
    public static final String FUNCTION_AUTO_ROTATE = "auto_rotate";
    public static final String FUNCTION_DARK_THEME = "dark_theme";
    public static final String FUNCTION_SCREEN_OFF = "screen_off";
    public static final String FUNCTION_BATTERY_SAVER = "battery_saver";
    public static final String FUNCTION_TOUCHPAD = "touchpad";

    private ConvenienceKey() {}

    public static int getAction(ContentResolver resolver, int userId) {
        final int action = Settings.Secure.getIntForUser(resolver, SETTING_ACTION,
                ACTION_ASSISTANT, userId);
        if (action < ACTION_ASSISTANT || action > ACTION_FUNCTION) {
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

    public static String getFunction(ContentResolver resolver, int userId) {
        final String function =
                Settings.Secure.getStringForUser(resolver, SETTING_FUNCTION, userId);
        return TextUtils.isEmpty(function) ? FUNCTION_FLASHLIGHT : function;
    }
}
