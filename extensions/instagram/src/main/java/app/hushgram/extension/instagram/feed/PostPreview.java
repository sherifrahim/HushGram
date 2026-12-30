/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.feed;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import app.hushgram.extension.instagram.settings.FamilyNames;
import app.hushgram.extension.instagram.settings.Settings;
import app.hushgram.extension.instagram.settings.SettingsStatus;
import app.hushgram.extension.shared.Utils;
import app.hushgram.extension.shared.diagnostics.HookStatus;
import app.hushgram.extension.shared.ui.Dim;

/**
 * Clean look's Hold a post to preview it: while a finger holds a post in a feed, its photo or video alone grows to the
 * middle {@link #SHARE} of the screen, over the feed blurred behind it, and goes back into its place as the finger lifts.
 *
 * <p>{@link LongPressZoom} hears the press and the lift. The picture is the one the post already shows: a photo's
 * drawable shares its bitmap, and a video is Instagram's own, still playing in the feed, drawn a second time from the
 * layer its frames land in. So nothing is fetched, copied or started, and the sound goes on as it was.
 */
final class PostPreview {
    /** How much of the screen's height the preview may take. The rest stays the feed's, half above and half below. */
    static final float SHARE = 0.8f;
    static final long OPEN_MS = 240L;
    static final long CLOSE_MS = 180L;
    /** How dark the feed behind it gets, and how blurred in dp. Without a blur, before Android 12, it gets darker. */
    static final int DIM = 0x73;
    static final int DIM_ALONE = 0xb3;
    private static final float BLUR = 22f;
    /** The hairline round it, so a dark photo still has an edge. */
    private static final int RIM = 0x33;

    static final String SHOWN = "posts previewed";
    static final String NOTHING = "holds with nothing to preview";
    private static final String DRAW = "post preview";

    /** The preview up, or on its way back, or null. Main thread only. */
    @Nullable private static Preview shown;

    /** Whether a test says this build has the Clean look patch, instead of asking {@link SettingsStatus}. */
    @Nullable static volatile Boolean inBuildForTests;

    private PostPreview() { }

    static boolean on() {
        Boolean inBuild = inBuildForTests;
        return Utils.settingsReady() && (inBuild == null ? SettingsStatus.cleanLook() : inBuild)
                && Settings.CLEAN_HOME_PREVIEW.get();
    }

    static boolean isShown() {
        return shown != null;
    }

    /** The view drawing the preview, or null. For tests. */
    @Nullable static Preview view() {
        return shown;
    }

    /** Opens a preview of what [frame] shows under the finger at ([x], [y]) on the screen. Answers whether it did. */
    static boolean open(View frame, float x, float y) {
        gone();
        View root = frame.getRootView();
        if (!(root instanceof ViewGroup) || !frame.isAttachedToWindow() || !frame.isShown()
                || root.getWidth() <= 0 || root.getHeight() <= 0) {
            return false;
        }
        Preview preview = Preview.of(frame, root, x, y);
        if (preview == null) {
            HookStatus.counted(FamilyNames.CLEAN_LOOK, NOTHING);
            return false;
        }
        shown = preview;
        ((ViewGroup) root).addView(preview, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        frame.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        preview.to(1f, OPEN_MS);
        HookStatus.counted(FamilyNames.CLEAN_LOOK, SHOWN);
        return true;
    }

    /** Sends the preview back into the feed. Answers whether one was up. */
    static boolean close() {
        Preview preview = shown;
        if (preview == null || preview.closing) return false;
        preview.closing = true;
        preview.to(0f, CLOSE_MS);
        return true;
    }

    /** Takes the preview off now. */
    static void gone() {
        Preview preview = shown;
        if (preview == null) return;
        shown = null;
        preview.leave();
    }

    /** Where a picture [wide] by [tall] sits in a window [width] by [height]: whole, in the middle, clear of the sides by [side]. */
    static RectF place(float wide, float tall, float width, float height, float side) {
        float scale = Math.min((width - 2 * side) / wide, height * SHARE / tall);
        float halfWide = wide * scale / 2f;
        float halfTall = tall * scale / 2f;
        return new RectF(width / 2f - halfWide, height / 2f - halfTall, width / 2f + halfWide, height / 2f + halfTall);
    }

    static final class Preview extends View {
        /** The video under the finger, or null for a photo, which is [picture] then, and [bitmap] what it draws. */
        @Nullable final TextureView video;
        @Nullable private final Drawable picture;
        @Nullable private final Bitmap bitmap;
        /** What's drawn, in its own coordinates, where all of it sits in the feed and how much of that shows there. */
        private final RectF whole;
        private final RectF feed;
        private final RectF seen;
        private final RectF full;
        private final float corner;
        @Nullable private final View behind;

        private final RectF at = new RectF();
        private final RectF cut = new RectF();
        private final Path path = new Path();
        private final Matrix matrix = new Matrix();
        private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        @Nullable private ValueAnimator moving;
        private float progress;
        private boolean closing;
        private boolean leaving;

        private Preview(Context context, View root, @Nullable TextureView video, @Nullable Drawable picture,
                        @Nullable Bitmap bitmap, RectF whole, RectF feed, RectF seen) {
            super(context);
            this.video = video;
            this.picture = picture;
            this.bitmap = bitmap;
            this.whole = whole;
            this.feed = feed;
            this.seen = seen;
            full = place(feed.width(), feed.height(), root.getWidth(), root.getHeight(), Dim.dp8);
            corner = Dim.dp24;
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(Dim.dp1);
            behind = root.findViewById(android.R.id.content);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            setTranslationZ(1000f);
        }

        @Nullable static Preview of(View frame, View root, float x, float y) {
            View surface = LongPressZoom.Zoom.surface(frame, x, y);
            TextureView video = null;
            Drawable picture = null;
            Bitmap bitmap = null;
            RectF whole;
            RectF feed;
            if (surface instanceof TextureView && ((TextureView) surface).isAvailable()) {
                video = (TextureView) surface;
                // All of the video, what Instagram's own scaling pushes out of its view included.
                whole = new RectF(0, 0, video.getWidth(), video.getHeight());
                video.getTransform(null).mapRect(whole);
                int[] spot = new int[2];
                video.getLocationInWindow(spot);
                feed = new RectF(whole);
                feed.offset(spot[0], spot[1]);
            } else {
                // A video in a view of its own window layer can't be drawn twice.
                if (surface != null && !(surface instanceof TextureView)) return null;
                ImageView image = LongPressZoom.Zoom.picture(frame, x, y);
                LongPressZoom.ZoomView copy = image == null ? null : LongPressZoom.ZoomView.of(frame.getContext(), image);
                if (copy == null) return null;
                picture = copy.picture();
                bitmap = copy.bitmap();
                whole = new RectF(picture.getBounds());
                feed = copy.placed(whole);
            }
            if (whole.isEmpty() || feed.isEmpty()) return null;
            int[] corner = new int[2];
            frame.getLocationInWindow(corner);
            RectF seen = new RectF(corner[0], corner[1], corner[0] + frame.getWidth(), corner[1] + frame.getHeight());
            if (!seen.intersect(feed)) return null;
            return new Preview(frame.getContext(), root, video, picture, bitmap, whole, feed, seen);
        }

        RectF full() {
            return new RectF(full);
        }

        float progress() {
            return progress;
        }

        private void to(float end, long millis) {
            if (moving != null) moving.cancel();
            ValueAnimator animator = ValueAnimator.ofFloat(progress, end);
            moving = animator;
            animator.setDuration(millis);
            animator.setInterpolator(new DecelerateInterpolator(1.8f));
            animator.addUpdateListener(now -> show((float) now.getAnimatedValue()));
            if (end == 0f) {
                animator.addListener(new AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(@NonNull Animator ended) {
                        if (shown == Preview.this && closing) gone();
                    }
                });
            }
            animator.start();
        }

        private void show(float progress) {
            if (leaving) return;
            this.progress = progress;
            blur(progress);
            invalidate();
        }

        private void blur(float share) {
            if (Build.VERSION.SDK_INT < 31 || behind == null) return;
            float radius = Dim.dp(1) * BLUR * share;
            behind.setRenderEffect(radius < 1f ? null : RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP));
        }

        private void leave() {
            if (leaving) return;
            leaving = true;
            if (moving != null) moving.cancel();
            blur(0f);
            if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
        }

        private static float between(float from, float to, float share) {
            return from + (to - from) * share;
        }

        private static void between(RectF from, RectF to, float share, RectF into) {
            into.set(between(from.left, to.left, share), between(from.top, to.top, share),
                    between(from.right, to.right, share), between(from.bottom, to.bottom, share));
        }

        @Override protected void onDraw(@NonNull Canvas canvas) {
            int dim = Build.VERSION.SDK_INT < 31 || behind == null ? DIM_ALONE : DIM;
            canvas.drawColor(Math.round(dim * progress) << 24);
            if (bitmap != null && bitmap.isRecycled() || video != null && !video.isAttachedToWindow()) {
                // Instagram let go of the photo or the video under it.
                post(PostPreview::gone);
                return;
            }
            between(feed, full, progress, at);
            between(seen, full, progress, cut);
            int saved = canvas.save();
            try {
                path.rewind();
                float round = corner * progress;
                path.addRoundRect(cut, round, round, Path.Direction.CW);
                canvas.clipPath(path);
                matrix.setRectToRect(whole, at, Matrix.ScaleToFit.FILL);
                canvas.concat(matrix);
                if (video != null) {
                    video.draw(canvas);
                } else if (picture != null) {
                    picture.draw(canvas);
                }
            } catch (Throwable failure) {
                HookStatus.threw(FamilyNames.CLEAN_LOOK, DRAW, failure);
                post(PostPreview::gone);
            } finally {
                canvas.restoreToCount(saved);
            }
            rim.setColor(Math.round(RIM * progress) << 24 | 0xffffff);
            canvas.drawPath(path, rim);
            // The feed only redraws the video's own place as a frame lands, so this asks for the next one itself.
            if (video != null) postInvalidateOnAnimation();
        }

        /** Only a new touch lands here, and only if the lift of the one that opened it was never seen. */
        @Override public boolean onTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) close();
            return true;
        }

        @Override protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (visibility != VISIBLE && !leaving) post(PostPreview::gone);
        }

        @Override protected void onConfigurationChanged(Configuration changed) {
            super.onConfigurationChanged(changed);
            post(PostPreview::gone);
        }

        @Override protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            leaving = true;
            blur(0f);
            if (shown == this) shown = null;
        }
    }
}
