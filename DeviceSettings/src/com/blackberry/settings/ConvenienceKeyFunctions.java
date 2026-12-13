/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.blackberry.settings;

import android.app.KeyguardManager;
import android.app.NotificationManager;
import android.app.UiModeManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.os.UserHandle;
import android.os.UserManager;
import android.provider.Settings;
import android.sysprop.TelephonyProperties;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.util.Log;
import android.view.KeyEvent;
import android.widget.Toast;

import com.android.internal.view.RotationPolicy;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Toggles the system function chosen for the Convenience key and tells the user its new state.
 * Runs in system_server, see {@link ConvenienceKeyHandler}. Only framework APIs may be used here.
 */
class ConvenienceKeyFunctions {

    private static final String TAG = "ConvenienceKeyFunctions";

    /** Same property as the keyboard touchpad tile of SystemUI. */
    private static final String PROP_TOUCHPAD_DISABLED = "persist.vendor.touchkeypad.disabled";

    private final Context mContext;
    private final Handler mHandler;
    private final CameraManager mCameraManager;
    /** IDs of the cameras whose flash is used as a torch, by anyone. */
    private final Set<String> mActiveTorches = ConcurrentHashMap.newKeySet();
    private Toast mToast;

    /** @param handler where the functions run, some of them block on other services */
    ConvenienceKeyFunctions(Context context, Handler handler) {
        mContext = context;
        mHandler = handler;
        mCameraManager = context.getSystemService(CameraManager.class);
        mCameraManager.registerTorchCallback(new CameraManager.TorchCallback() {
            @Override
            public void onTorchModeChanged(String cameraId, boolean enabled) {
                if (enabled) {
                    mActiveTorches.add(cameraId);
                } else {
                    mActiveTorches.remove(cameraId);
                }
            }

            @Override
            public void onTorchModeUnavailable(String cameraId) {
                mActiveTorches.remove(cameraId);
            }
        }, handler);
    }

    /** Must be called on the handler given to the constructor. */
    void run(String function, int userId) {
        final int label = getLabel(function);
        if (label == 0) {
            Log.w(TAG, "Unknown function " + function);
            return;
        }

        Boolean enabled = null;
        try {
            if (!isAllowedWhileLocked(function)
                    && mContext.getSystemService(KeyguardManager.class).isDeviceLocked(userId)) {
                showToast(userId, R.string.convenience_key_function_locked, label);
                return;
            }
            if (function.equals(ConvenienceKey.FUNCTION_PLAY_PAUSE)) {
                playPause();
                return;
            }
            if (function.equals(ConvenienceKey.FUNCTION_SCREEN_OFF)) {
                turnScreenOff();
                return;
            }
            if (!isRestricted(function, userId)) {
                enabled = toggle(function);
            }
        } catch (CameraAccessException | RuntimeException e) {
            // Never let a failing service take system_server down
            Log.w(TAG, "Failed to run " + function, e);
        }

        if (enabled == null) {
            showToast(userId, R.string.convenience_key_function_unavailable, label);
        } else {
            showToast(userId, enabled ? R.string.convenience_key_function_on
                    : R.string.convenience_key_function_off, label);
        }
    }

    private static int getLabel(String function) {
        switch (function) {
            case ConvenienceKey.FUNCTION_FLASHLIGHT:
                return R.string.convenience_key_function_flashlight;
            case ConvenienceKey.FUNCTION_SILENT:
                return R.string.convenience_key_function_silent;
            case ConvenienceKey.FUNCTION_DND:
                return R.string.convenience_key_function_dnd;
            case ConvenienceKey.FUNCTION_PLAY_PAUSE:
                return R.string.convenience_key_function_play_pause;
            case ConvenienceKey.FUNCTION_AIRPLANE:
                return R.string.convenience_key_function_airplane;
            case ConvenienceKey.FUNCTION_WIFI:
                return R.string.convenience_key_function_wifi;
            case ConvenienceKey.FUNCTION_BLUETOOTH:
                return R.string.convenience_key_function_bluetooth;
            case ConvenienceKey.FUNCTION_MOBILE_DATA:
                return R.string.convenience_key_function_mobile_data;
            case ConvenienceKey.FUNCTION_AUTO_ROTATE:
                return R.string.convenience_key_function_auto_rotate;
            case ConvenienceKey.FUNCTION_DARK_THEME:
                return R.string.convenience_key_function_dark_theme;
            case ConvenienceKey.FUNCTION_SCREEN_OFF:
                return R.string.convenience_key_function_screen_off;
            case ConvenienceKey.FUNCTION_BATTERY_SAVER:
                return R.string.convenience_key_function_battery_saver;
            case ConvenienceKey.FUNCTION_TOUCHPAD:
                return R.string.convenience_key_function_touchpad;
            default:
                return 0;
        }
    }

    /**
     * Anyone holding the phone can press the key, so while it is locked only allow what can't be
     * used against the owner. E.g. airplane mode would keep a stolen phone from being located.
     */
    private static boolean isAllowedWhileLocked(String function) {
        switch (function) {
            case ConvenienceKey.FUNCTION_FLASHLIGHT:
            case ConvenienceKey.FUNCTION_SILENT:
            case ConvenienceKey.FUNCTION_DND:
            case ConvenienceKey.FUNCTION_PLAY_PAUSE:
            case ConvenienceKey.FUNCTION_SCREEN_OFF:
                return true;
            default:
                return false;
        }
    }

    /** Whether a device policy forbids the user to change the function. */
    private boolean isRestricted(String function, int userId) {
        final String restriction;
        switch (function) {
            case ConvenienceKey.FUNCTION_SILENT:
                restriction = UserManager.DISALLOW_ADJUST_VOLUME;
                break;
            case ConvenienceKey.FUNCTION_AIRPLANE:
                restriction = UserManager.DISALLOW_AIRPLANE_MODE;
                break;
            case ConvenienceKey.FUNCTION_WIFI:
                restriction = UserManager.DISALLOW_CHANGE_WIFI_STATE;
                break;
            case ConvenienceKey.FUNCTION_BLUETOOTH:
                restriction = UserManager.DISALLOW_BLUETOOTH;
                break;
            case ConvenienceKey.FUNCTION_MOBILE_DATA:
                restriction = UserManager.DISALLOW_CONFIG_MOBILE_NETWORKS;
                break;
            default:
                return false;
        }
        return mContext.getSystemService(UserManager.class)
                .hasUserRestrictionForUser(restriction, UserHandle.of(userId));
    }

    /** @return the new state, or null if the function can't be changed now */
    private Boolean toggle(String function) throws CameraAccessException {
        switch (function) {
            case ConvenienceKey.FUNCTION_FLASHLIGHT:
                return toggleFlashlight();
            case ConvenienceKey.FUNCTION_SILENT:
                return toggleSilentMode();
            case ConvenienceKey.FUNCTION_DND:
                return toggleDoNotDisturb();
            case ConvenienceKey.FUNCTION_AIRPLANE:
                return toggleAirplaneMode();
            case ConvenienceKey.FUNCTION_WIFI:
                return toggleWifi();
            case ConvenienceKey.FUNCTION_BLUETOOTH:
                return toggleBluetooth();
            case ConvenienceKey.FUNCTION_MOBILE_DATA:
                return toggleMobileData();
            case ConvenienceKey.FUNCTION_AUTO_ROTATE:
                return toggleAutoRotate();
            case ConvenienceKey.FUNCTION_DARK_THEME:
                return toggleDarkTheme();
            case ConvenienceKey.FUNCTION_BATTERY_SAVER:
                return toggleBatterySaver();
            case ConvenienceKey.FUNCTION_TOUCHPAD:
                return toggleTouchpad();
            default:
                return null;
        }
    }

    private Boolean toggleFlashlight() throws CameraAccessException {
        final String cameraId = getRearFlashCameraId();
        if (cameraId == null) {
            return null;
        }
        final boolean enable = !mActiveTorches.contains(cameraId);
        // Throws if an app is using the camera
        mCameraManager.setTorchMode(cameraId, enable);
        return enable;
    }

    private String getRearFlashCameraId() throws CameraAccessException {
        for (String id : mCameraManager.getCameraIdList()) {
            final CameraCharacteristics c = mCameraManager.getCameraCharacteristics(id);
            final Boolean hasFlash = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
            final Integer facing = c.get(CameraCharacteristics.LENS_FACING);
            if (hasFlash != null && hasFlash
                    && facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                return id;
            }
        }
        return null;
    }

    private Boolean toggleSilentMode() {
        final AudioManager audioManager = mContext.getSystemService(AudioManager.class);
        final boolean enable =
                audioManager.getRingerModeInternal() != AudioManager.RINGER_MODE_SILENT;
        audioManager.setRingerModeInternal(
                enable ? AudioManager.RINGER_MODE_SILENT : AudioManager.RINGER_MODE_NORMAL);
        return enable;
    }

    private Boolean toggleDoNotDisturb() {
        final NotificationManager notificationManager =
                mContext.getSystemService(NotificationManager.class);
        final boolean enable =
                notificationManager.getZenMode() == Settings.Global.ZEN_MODE_OFF;
        notificationManager.setZenMode(enable ? Settings.Global.ZEN_MODE_IMPORTANT_INTERRUPTIONS
                : Settings.Global.ZEN_MODE_OFF, null /* conditionId */, TAG, true /* fromUser */);
        return enable;
    }

    private Boolean toggleAirplaneMode() {
        final boolean enable = Settings.Global.getInt(mContext.getContentResolver(),
                Settings.Global.AIRPLANE_MODE_ON, 0) == 0;
        if (enable && TelephonyProperties.in_ecm_mode().orElse(false)) {
            // Emergency services may be calling back
            return null;
        }
        mContext.getSystemService(ConnectivityManager.class).setAirplaneMode(enable);
        return enable;
    }

    private Boolean toggleWifi() {
        final WifiManager wifiManager = mContext.getSystemService(WifiManager.class);
        final boolean enable = !wifiManager.isWifiEnabled();
        if (!wifiManager.setWifiEnabled(enable)) {
            return null;
        }
        return enable;
    }

    private Boolean toggleBluetooth() {
        final BluetoothAdapter adapter =
                mContext.getSystemService(BluetoothManager.class).getAdapter();
        if (adapter == null) {
            return null;
        }
        final boolean enable = !adapter.isEnabled();
        final boolean accepted = enable ? adapter.enable() : adapter.disable();
        if (!accepted) {
            return null;
        }
        return enable;
    }

    private Boolean toggleMobileData() {
        final int subId = SubscriptionManager.getDefaultDataSubscriptionId();
        if (!SubscriptionManager.isValidSubscriptionId(subId)) {
            // No SIM card
            return null;
        }
        final TelephonyManager telephonyManager = mContext.getSystemService(TelephonyManager.class)
                .createForSubscriptionId(subId);
        final boolean enable = !telephonyManager.isDataEnabledForReason(
                TelephonyManager.DATA_ENABLED_REASON_USER);
        telephonyManager.setDataEnabledForReason(
                TelephonyManager.DATA_ENABLED_REASON_USER, enable);
        return enable;
    }

    private Boolean toggleAutoRotate() {
        final boolean enable = RotationPolicy.isRotationLocked(mContext);
        RotationPolicy.setRotationLock(mContext, !enable, TAG);
        return enable;
    }

    private Boolean toggleDarkTheme() {
        final int nightMode = mContext.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        final boolean enable = nightMode != Configuration.UI_MODE_NIGHT_YES;
        if (!mContext.getSystemService(UiModeManager.class).setNightModeActivated(enable)) {
            return null;
        }
        return enable;
    }

    private Boolean toggleBatterySaver() {
        final PowerManager powerManager = mContext.getSystemService(PowerManager.class);
        final boolean enable = !powerManager.isPowerSaveMode();
        if (!powerManager.setPowerSaveModeEnabled(enable)) {
            // Refused while charging
            return null;
        }
        return enable;
    }

    private Boolean toggleTouchpad() {
        final boolean enable = "1".equals(SystemProperties.get(PROP_TOUCHPAD_DISABLED, "0"));
        SystemProperties.set(PROP_TOUCHPAD_DISABLED, enable ? "0" : "1");
        return enable;
    }

    private void playPause() {
        final AudioManager audioManager = mContext.getSystemService(AudioManager.class);
        final long now = SystemClock.uptimeMillis();
        audioManager.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN,
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0));
        audioManager.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP,
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0));
    }

    /** Like the power button, so "Power button instantly locks" applies as well. */
    private void turnScreenOff() {
        mContext.getSystemService(PowerManager.class).goToSleep(SystemClock.uptimeMillis(),
                PowerManager.GO_TO_SLEEP_REASON_POWER_BUTTON, 0 /* flags */);
    }

    /** @param message string with a placeholder for the name of the function */
    private void showToast(int userId, int message, int label) {
        final String text;
        try {
            // The resources of system_server don't include the ones of this app
            final Context context = mContext.createPackageContextAsUser(
                    ConvenienceKey.PACKAGE_NAME, 0 /* flags */, UserHandle.of(userId));
            text = context.getString(message, context.getString(label));
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            Log.w(TAG, "Failed to load strings", e);
            return;
        }
        if (mToast != null) {
            mToast.cancel();
        }
        mToast = Toast.makeText(mContext, mHandler.getLooper(), text, Toast.LENGTH_SHORT);
        mToast.show();
    }
}
