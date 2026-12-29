/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.reels;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.view.MotionEvent;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
public class FadeTapTest {
    private final FadeTap tap = new FadeTap();
    private final List<Integer> replayed = new ArrayList<>();

    private MotionEvent send(int action, long downAt, long at, float x, float y, boolean faded) {
        MotionEvent event = MotionEvent.obtain(downAt, at, action, x, y, 0);
        return tap.follow(event, faded, again -> replayed.add(again.getActionMasked()));
    }

    @Test
    public void aTapOnAFadedReelReachesInstagramAsACancel() {
        assertNull(send(MotionEvent.ACTION_DOWN, 1000, 1000, 200, 400, true));
        MotionEvent sent = send(MotionEvent.ACTION_UP, 1000, 1080, 202, 401, false);
        assertNotNull(sent);
        assertEquals(MotionEvent.ACTION_CANCEL, sent.getActionMasked());
        assertEquals(0, replayed.size());
    }

    @Test
    public void aTapWithTheControlsShowingIsInstagrams() {
        assertNull(send(MotionEvent.ACTION_DOWN, 1000, 1000, 200, 400, false));
        assertNull(send(MotionEvent.ACTION_UP, 1000, 1080, 200, 400, false));
    }

    @Test
    public void aSwipeAndAHoldOnAFadedReelAreInstagrams() {
        send(MotionEvent.ACTION_DOWN, 1000, 1000, 200, 800, true);
        assertNull(send(MotionEvent.ACTION_MOVE, 1000, 1040, 200, 500, false));
        assertNull("a swipe", send(MotionEvent.ACTION_UP, 1000, 1090, 200, 300, false));
        send(MotionEvent.ACTION_DOWN, 5000, 5000, 200, 800, true);
        assertNull("a hold", send(MotionEvent.ACTION_UP, 5000, 6200, 200, 800, false));
    }

    @Test
    public void aSecondTapRightAfterMakesItADoubleTap() {
        send(MotionEvent.ACTION_DOWN, 1000, 1000, 200, 400, true);
        send(MotionEvent.ACTION_UP, 1000, 1070, 200, 400, false);
        assertNull(send(MotionEvent.ACTION_DOWN, 1200, 1200, 210, 405, false));
        assertEquals(java.util.Arrays.asList(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP), replayed);
        assertNull(send(MotionEvent.ACTION_UP, 1200, 1260, 210, 405, false));
    }

    @Test
    public void aSecondTapLaterIsOnItsOwn() {
        send(MotionEvent.ACTION_DOWN, 1000, 1000, 200, 400, true);
        send(MotionEvent.ACTION_UP, 1000, 1070, 200, 400, false);
        send(MotionEvent.ACTION_DOWN, 1900, 1900, 200, 400, false);
        assertEquals(0, replayed.size());
    }

    @Test
    public void theFadeEasesFromWholeToNothing() {
        assertEquals(1f, BurnInGuard.faded(0, 500), 0f);
        assertEquals(0.5f, BurnInGuard.faded(250, 500), 0.001f);
        assertEquals(0f, BurnInGuard.faded(500, 500), 0f);
        assertEquals(0f, BurnInGuard.faded(9000, 500), 0f);
    }
}
