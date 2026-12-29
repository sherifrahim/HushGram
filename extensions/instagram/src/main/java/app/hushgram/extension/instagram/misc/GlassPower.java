/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.misc;

import android.content.Context;
import android.os.PowerManager;
import android.os.SystemClock;

import app.hushgram.extension.instagram.settings.Settings;
import app.hushgram.extension.shared.Utils;

/**
 * How much work every glass surface puts into its blur, the Full blur switch under Liquid glass.
 *
 * <p>Off, the everyday blur: worked out at a quarter of the size and recorded again at most
 * {@link GlassTabBar#RECORD_EVERY_MS} apart, which costs little and looks the same standing still. On, it's
 * worked out at half the size and recorded in every frame, so the glass is sharper at its edges and moves
 * exactly with what's under it. While the phone's own battery saver is on, Full blur rests on the everyday one.
 */
public final class GlassPower {
    /** Full blur is worked out at half the size, four times the pixels of the everyday blur. */
    static final int FULL_DOWNSAMPLE = 2;
    /** Under one frame at 120 Hz, so every frame records. */
    static final long FULL_EVERY_MS = 4;
    /** How long an answer about the phone's battery saver is kept, since the glass asks in every frame. */
    static final long SAVER_KEPT_MS = 3_000;

    private static long saverReadAt = Long.MIN_VALUE / 2;
    private static boolean saver;

    private GlassPower() {
    }

    /** Whether Full blur is on and the phone's battery saver isn't. */
    public static boolean full() {
        return Utils.settingsReady() && Settings.GLASS_FULL_BLUR.get() && !batterySaver();
    }

    /** How many times smaller than the screen the blur is worked out, on each side. */
    public static int downsample() {
        return full() ? FULL_DOWNSAMPLE : GlassTabBar.DOWNSAMPLE;
    }

    /** The least time between two recordings of what's under a glass that hasn't moved. */
    public static long everyMs() {
        return full() ? FULL_EVERY_MS : GlassTabBar.RECORD_EVERY_MS;
    }

    private static boolean batterySaver() {
        long now = SystemClock.uptimeMillis();
        if (now - saverReadAt < SAVER_KEPT_MS) return saver;
        saverReadAt = now;
        try {
            Context context = Utils.getContext();
            PowerManager power = context == null ? null : context.getSystemService(PowerManager.class);
            saver = power != null && power.isPowerSaveMode();
        } catch (Throwable unreadable) {
            saver = false;
        }
        return saver;
    }

    /** Reads the battery saver again at the next ask, for tests. */
    static void forgetForTests() {
        saverReadAt = Long.MIN_VALUE / 2;
    }
}
