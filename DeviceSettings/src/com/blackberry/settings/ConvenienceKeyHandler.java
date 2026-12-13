/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.blackberry.settings;

import android.app.ActivityManager;
import android.app.StatusBarManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.UserHandle;
import android.service.quickaccesswallet.QuickAccessWalletClient;
import android.util.Log;
import android.view.KeyEvent;
import android.view.WindowManager;

import com.android.internal.os.BackgroundThread;
import com.android.internal.os.DeviceKeyHandler;
import com.android.internal.util.ScreenshotHelper;

/**
 * Runs the action chosen for the Convenience key. Loaded into system_server by
 * PhoneWindowManager through config_deviceKeyHandlerLibs, which hands it every key before the
 * policy handles it, so it can take KEYCODE_ASSIST away from the default assistant.
 * Only framework APIs may be used here.
 */
public class ConvenienceKeyHandler implements DeviceKeyHandler {

    private static final String TAG = "ConvenienceKeyHandler";

    private final Context mContext;
    private final Handler mHandler;
    private final PowerManager mPowerManager;
    private final ConvenienceKeyFunctions mFunctions;
    private ScreenshotHelper mScreenshotHelper;

    /** Action to run when the key comes up, or -1 if the key down was left to the system. */
    private int mPendingAction = -1;

    public ConvenienceKeyHandler(Context context) {
        mContext = context;
        mHandler = new Handler(Looper.getMainLooper());
        mPowerManager = context.getSystemService(PowerManager.class);
        mFunctions = new ConvenienceKeyFunctions(context, BackgroundThread.getHandler());
    }

    @Override
    public KeyEvent handleKeyEvent(KeyEvent event) {
        if (event.getKeyCode() != KeyEvent.KEYCODE_ASSIST) {
            return event;
        }

        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            if (event.getRepeatCount() == 0) {
                final int action = ConvenienceKey.getAction(mContext.getContentResolver(),
                        ActivityManager.getCurrentUser());
                // With the screen off the key only wakes the device, like the assistant does
                mPendingAction = action != ConvenienceKey.ACTION_ASSISTANT
                        && mPowerManager.isInteractive() ? action : -1;
            }
            return mPendingAction == -1 ? event : null;
        }

        if (event.getAction() == KeyEvent.ACTION_UP) {
            final int action = mPendingAction;
            mPendingAction = -1;
            if (action == -1) {
                return event;
            }
            if (!event.isCanceled()) {
                mHandler.post(() -> runAction(action));
            }
            return null;
        }

        return mPendingAction == -1 ? event : null;
    }

    private void runAction(int action) {
        final int userId = ActivityManager.getCurrentUser();
        switch (action) {
            case ConvenienceKey.ACTION_APP:
                launchApp(userId);
                break;
            case ConvenienceKey.ACTION_WALLET:
                launchWallet(userId);
                break;
            case ConvenienceKey.ACTION_SCREENSHOT:
                takeScreenshot();
                break;
            case ConvenienceKey.ACTION_FUNCTION:
                final String function =
                        ConvenienceKey.getFunction(mContext.getContentResolver(), userId);
                BackgroundThread.getHandler().post(() -> mFunctions.run(function, userId));
                break;
            case ConvenienceKey.ACTION_NOTHING:
            default:
                break;
        }
    }

    private void launchApp(int userId) {
        final String packageName = ConvenienceKey.getApp(mContext.getContentResolver(), userId);
        if (packageName == null) {
            return;
        }
        final Intent intent = getUserContext(userId).getPackageManager()
                .getLaunchIntentForPackage(packageName);
        if (intent == null) {
            Log.w(TAG, "No launcher activity in " + packageName);
            return;
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        startActivity(intent, userId);
    }

    private void launchWallet(int userId) {
        final Intent intent = QuickAccessWalletClient.create(getUserContext(userId))
                .createWalletIntent();
        if (intent == null) {
            Log.w(TAG, "No default wallet app");
            return;
        }
        startActivity(intent, userId);
    }

    private void takeScreenshot() {
        if (mScreenshotHelper == null) {
            mScreenshotHelper = new ScreenshotHelper(mContext);
        }
        mScreenshotHelper.takeScreenshot(WindowManager.TAKE_SCREENSHOT_FULLSCREEN,
                WindowManager.ScreenshotSource.SCREENSHOT_KEY_OTHER, mHandler, null);
    }

    private void startActivity(Intent intent, int userId) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        final StatusBarManager statusBar = mContext.getSystemService(StatusBarManager.class);
        if (statusBar != null) {
            statusBar.collapsePanels();
        }
        try {
            mContext.startActivityAsUser(intent, UserHandle.of(userId));
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.w(TAG, "Failed to start " + intent, e);
        }
    }

    private Context getUserContext(int userId) {
        return mContext.createContextAsUser(UserHandle.of(userId), 0);
    }
}
