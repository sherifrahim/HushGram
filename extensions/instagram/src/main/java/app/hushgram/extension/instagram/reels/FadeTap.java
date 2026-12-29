/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.reels;

import android.view.MotionEvent;
import android.view.ViewConfiguration;

import androidx.annotation.Nullable;

import java.util.function.Consumer;

/**
 * The tap that brings a reel's faded controls back (Clean look, {@link BurnInGuard}), so it does only that.
 *
 * <p>Instagram gets the finger as usual, so a swipe to the next reel, a hold for 2x and a pinch all work on a
 * faded reel. Only when the finger turns out to be a plain tap does its lift reach Instagram as a cancel, and the
 * reel doesn't pause, nor is a button pressed that nobody could see. A second tap right after makes it a double
 * tap: the first is handed over then, both ends of it, so Instagram counts two and likes the reel.
 */
final class FadeTap {
    private float slop = -1f;
    private boolean following;
    private float downX, downY;
    @Nullable private MotionEvent down;
    @Nullable private MotionEvent up;

    /**
     * Follows [event]. Answers the event to send on in its place, or null to send it on as it is. [faded] says
     * whether the controls are faded as it arrives, and [replay] sends an earlier event on first.
     */
    @Nullable
    MotionEvent follow(MotionEvent event, boolean faded, Consumer<MotionEvent> replay) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (up != null && down != null && near(event)
                        && event.getEventTime() - up.getEventTime() <= ViewConfiguration.getDoubleTapTimeout()) {
                    replay.accept(down);
                    replay.accept(up);
                }
                forget();
                following = faded;
                if (!faded) return null;
                downX = event.getX();
                downY = event.getY();
                down = MotionEvent.obtain(event);
                return null;
            case MotionEvent.ACTION_POINTER_DOWN:
                following = false;
                return null;
            case MotionEvent.ACTION_MOVE:
                if (following && !near(event)) following = false;
                return null;
            case MotionEvent.ACTION_UP:
                if (!following) return null;
                following = false;
                if (!near(event) || event.getEventTime() - event.getDownTime() >= ViewConfiguration.getLongPressTimeout()) {
                    return null;
                }
                up = MotionEvent.obtain(event);
                MotionEvent cancelled = MotionEvent.obtain(event);
                cancelled.setAction(MotionEvent.ACTION_CANCEL);
                return cancelled;
            case MotionEvent.ACTION_CANCEL:
                following = false;
                return null;
            default:
                return null;
        }
    }

    /** Within a tap's reach of where the finger went down; a second tap may land a bit farther, as Android allows. */
    private boolean near(MotionEvent event) {
        if (slop < 0f) slop = 8f * android.content.res.Resources.getSystem().getDisplayMetrics().density;
        float reach = event.getActionMasked() == MotionEvent.ACTION_DOWN ? slop * 6f : slop;
        float dx = event.getX() - downX;
        float dy = event.getY() - downY;
        return dx * dx + dy * dy <= reach * reach;
    }

    private void forget() {
        if (down != null) down.recycle();
        if (up != null) up.recycle();
        down = null;
        up = null;
    }
}
