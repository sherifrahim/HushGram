/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.misc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.RectF;
import android.os.PowerManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;

import app.hushgram.extension.instagram.settings.Settings;
import app.hushgram.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
public class GlassPowerTest {
    private final PowerManager power = RuntimeEnvironment.getApplication().getSystemService(PowerManager.class);

    @Before
    public void start() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        Settings.GLASS_FULL_BLUR.resetToDefault();
        GlassPower.forgetForTests();
    }

    @After
    public void end() {
        Settings.GLASS_FULL_BLUR.resetToDefault();
        Shadows.shadowOf(power).setIsPowerSaveMode(false);
        GlassPower.forgetForTests();
    }

    @Test
    public void everydayBlurIsTheStart() {
        assertFalse(GlassPower.full());
        assertEquals(GlassTabBar.DOWNSAMPLE, GlassPower.downsample());
        assertEquals(GlassTabBar.RECORD_EVERY_MS, GlassPower.everyMs());
    }

    @Test
    public void fullBlurIsFinerAndInEveryFrameUntilThePhoneSavesBattery() {
        Settings.GLASS_FULL_BLUR.save(true);
        assertTrue(GlassPower.full());
        assertTrue(GlassPower.downsample() < GlassTabBar.DOWNSAMPLE);
        assertTrue("under a frame at 120 Hz", GlassPower.everyMs() < 8);
        Shadows.shadowOf(power).setIsPowerSaveMode(true);
        GlassPower.forgetForTests();
        assertFalse(GlassPower.full());
    }

    @Test
    public void aFadedReelGetsNoBlurWork() {
        android.app.Activity activity = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
        android.widget.FrameLayout page = new android.widget.FrameLayout(activity);
        android.widget.FrameLayout overlay = new android.widget.FrameLayout(activity);
        android.view.View column = new android.view.View(activity);
        overlay.addView(column, 50, 200);
        page.addView(overlay, 300, 600);
        activity.setContentView(page);
        page.measure(android.view.View.MeasureSpec.makeMeasureSpec(300, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(600, android.view.View.MeasureSpec.EXACTLY));
        page.layout(0, 0, 300, 600);
        assertTrue(ReelGlass.seen(column, page));
        overlay.setAlpha(0f);
        assertFalse("its overlay faded away", ReelGlass.seen(column, page));
        overlay.setAlpha(1f);
        column.setAlpha(0f);
        assertFalse("it faded away itself", ReelGlass.seen(column, page));
    }

    @Test
    public void theCapsuleIsCenteredOnTheButtonsAndKeepsItsWidthWithinLimits() {
        RectF narrow = ReelGlass.capsuleBox(new RectF(20, 100, 44, 300), 1f);
        assertEquals(ReelGlass.CAPSULE_MIN_DP, narrow.width(), 0.01f);
        assertEquals(32f, narrow.centerX(), 0.01f);
        assertEquals(100f - ReelGlass.CAPSULE_PAD_Y_DP, narrow.top, 0.01f);
        assertEquals(300f + ReelGlass.CAPSULE_PAD_Y_DP, narrow.bottom, 0.01f);
        RectF wide = ReelGlass.capsuleBox(new RectF(0, 100, 90, 300), 1f);
        assertEquals(ReelGlass.CAPSULE_MAX_DP, wide.width(), 0.01f);
    }
}
