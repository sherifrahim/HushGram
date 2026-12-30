/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.RectF;
import android.os.Looper;
import android.view.MotionEvent;
import android.widget.FrameLayout;
import android.widget.ImageView;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import app.hushgram.extension.instagram.settings.Settings;
import app.hushgram.extension.shared.SettingsContextRule;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 37})
public class PostPreviewTest {
    @Rule public final SettingsContextRule settings = new SettingsContextRule();

    private ActivityController<Activity> controller;
    private LongPressZoomTest.Feed feed;
    private FrameLayout frame;
    private ImageView image;
    private final Object media = new Object();
    private float x0;
    private float y0;

    @Before
    public void open() {
        PostPreview.inBuildForTests = true;
        Settings.CLEAN_HOME_PREVIEW.save(true);
        LongPressZoom.resetForTests();
        controller = Robolectric.buildActivity(Activity.class).setup();
        Activity activity = controller.get();
        feed = new LongPressZoomTest.Feed(activity);
        frame = new FrameLayout(activity);
        image = new ImageView(activity);
        image.setScaleType(ImageView.ScaleType.FIT_XY);
        image.setImageBitmap(Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888));
        frame.addView(image, new FrameLayout.LayoutParams(200, 200));
        feed.addView(frame, new FrameLayout.LayoutParams(200, 200));
        activity.setContentView(feed);
        idle();
        int[] spot = new int[2];
        image.getLocationOnScreen(spot);
        x0 = spot[0];
        y0 = spot[1];
    }

    @After
    public void close() {
        LongPressZoom.resetForTests();
        controller.close();
        Settings.CLEAN_HOME_PREVIEW.resetToDefault();
        Settings.LONG_PRESS_TO_ZOOM.resetToDefault();
        PostPreview.inBuildForTests = null;
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void touch(int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(0L, 0L, action, x0 + x, y0 + y, 0);
        LongPressZoom.touch(event);
        event.recycle();
    }

    private int hold() {
        touch(MotionEvent.ACTION_DOWN, 50, 60);
        return LongPressZoom.press(frame, media, post -> LongPressZoom.PHOTO);
    }

    @Test
    public void aHeldPostGrowsAndGoesBackAsTheFingerLifts() {
        assertEquals(1, hold());
        assertTrue(PostPreview.isShown());
        assertTrue("the feed doesn't scroll under it", feed.held);
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400));
        assertEquals(1f, PostPreview.view().progress(), 0f);

        touch(MotionEvent.ACTION_MOVE, 90, 160);
        assertTrue("a finger sliding on it keeps it", PostPreview.isShown());
        touch(MotionEvent.ACTION_UP, 90, 160);
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400));

        assertFalse(PostPreview.isShown());
        assertEquals("nothing left over the feed", -1,
                ((android.view.ViewGroup) frame.getRootView()).indexOfChild(PostPreview.view()));
    }

    @Test
    public void itGoesBeforeTheZoomAndLeavesThePressAloneWhileOff() {
        Settings.LONG_PRESS_TO_ZOOM.save(true);
        assertEquals(1, hold());
        assertTrue(PostPreview.isShown());
        assertFalse(LongPressZoom.isShown());
        PostPreview.gone();

        Settings.CLEAN_HOME_PREVIEW.save(false);
        assertEquals(1, hold());
        assertFalse(PostPreview.isShown());
        assertTrue(LongPressZoom.isShown());
        LongPressZoom.close();

        Settings.LONG_PRESS_TO_ZOOM.save(false);
        assertEquals("Instagram's own", 0, hold());
    }

    @Test
    public void aFingerThatWanderedOrACancelLeavesNothingUp() {
        touch(MotionEvent.ACTION_DOWN, 50, 60);
        touch(MotionEvent.ACTION_MOVE, 50, 190);
        assertEquals(0, LongPressZoom.press(frame, media, post -> LongPressZoom.PHOTO));
        assertNull(PostPreview.view());

        assertEquals(1, hold());
        assertNotNull(PostPreview.view());
        touch(MotionEvent.ACTION_CANCEL, 50, 60);
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400));
        assertNull(PostPreview.view());
    }

    @Test
    public void instagramDoesntTakeTheLiftForATap() {
        hold();
        MotionEvent lift = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_UP, x0 + 50, y0 + 60, 0);
        LongPressZoom.touch(lift);
        assertEquals(MotionEvent.ACTION_CANCEL, lift.getActionMasked());

        touch(MotionEvent.ACTION_DOWN, 50, 60);
        MotionEvent tap = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_UP, x0 + 50, y0 + 60, 0);
        LongPressZoom.touch(tap);
        assertEquals("a tap with nothing up stays one", MotionEvent.ACTION_UP, tap.getActionMasked());
    }

    @Test
    public void aPostWithNothingToShowIsLeftToInstagram() {
        frame.removeView(image);
        assertEquals(0, hold());
        assertFalse(PostPreview.isShown());
    }

    @Test
    public void aTenthOfTheScreenStaysTheFeedsAboveAndBelow() {
        RectF tall = PostPreview.place(1080, 1920, 1080, 2400, 20);
        assertEquals("as wide as it goes", 20, tall.left, 0.01f);
        assertTrue(tall.top >= 240 && tall.bottom <= 2160);

        RectF taller = PostPreview.place(500, 2000, 1080, 2400, 20);
        assertEquals(240, taller.top, 0.01f);
        assertEquals(2160, taller.bottom, 0.01f);
        assertEquals("in the middle", 540, taller.centerX(), 0.01f);

        RectF wide = PostPreview.place(1910, 1000, 1080, 2400, 20);
        assertEquals("never cropped or stretched", 1.91f, wide.width() / wide.height(), 0.001f);
        assertEquals(1200, wide.centerY(), 0.01f);

        RectF unfolded = PostPreview.place(1080, 1920, 1840, 2208, 20);
        assertEquals(2208 * PostPreview.SHARE, unfolded.height(), 0.01f);
    }
}
