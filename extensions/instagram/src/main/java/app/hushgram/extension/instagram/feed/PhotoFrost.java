/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.feed;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Picture;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import app.hushgram.extension.instagram.reels.ReelBlurBars;
import app.hushgram.extension.instagram.settings.FamilyNames;
import app.hushgram.extension.shared.diagnostics.HookStatus;

/**
 * What a post's words sit on in {@link PhotoPosts}: the bottom of the photo, frosted and a little darker, melting
 * into the sharp photo above it with no edge. It's the foreground of the view holding the photo.
 *
 * <p>The frost is a copy of the photo's bottom {@link PhotoGlow#WIDE} pixels wide, blurred once, so drawing it
 * costs next to nothing. A still photo is copied until two copies match and then left alone; a video or a
 * carousel is looked at again every {@link #MOVING_MS} while the screen draws. Copies are made off the main thread.
 * Until the first lands, or where none can be made, a darker plain shade stands in.
 */
final class PhotoFrost extends Drawable {
    static final long MOVING_MS = 500;
    private static final int TALL = 24;
    private static final ExecutorService worker = Executors.newSingleThreadExecutor(work -> {
        Thread thread = new Thread(work, "hushgram-photo-frost");
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });

    private final WeakReference<View> photo;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable later = this::frame;
    private final Paint image = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint shade = new Paint();
    private final RectF place = new RectF();
    @Nullable private Bitmap frost;
    private int[] last = new int[0];
    private float from = -1f;
    private float shadeFrom;
    private boolean settled;
    private boolean copying;
    private long copiedAt;
    /** Raised as the view moves on to another post, so a copy still being made for the last one is dropped. */
    private int turn;

    PhotoFrost(View photo) {
        this.photo = new WeakReference<>(photo);
    }

    /**
     * The name's row starts a little under [from], and a caption over it a little under [shadeFrom], which gets a
     * soft shade and no frost, so the photo stays clear down to the name. Called after each layout, when the photo may be another.
     */
    void from(float from, float shadeFrom) {
        settled = false;
        if (this.from == from && this.shadeFrom == shadeFrom) return;
        this.from = from;
        this.shadeFrom = shadeFrom;
        make();
        invalidateSelf();
    }

    /** The view shows another post now. */
    void another() {
        turn++;
        last = new int[0];
        frost = null;
        settled = false;
        make();
        invalidateSelf();
    }

    /** Before a frame, and once more after the last one of a photo still loading. */
    void frame() {
        try {
            handler.removeCallbacks(later);
            View photo = this.photo.get();
            if (settled || copying || photo == null || from < 0f || !photo.isShown() || photo.getHeight() <= from) return;
            Rect seen = new Rect();
            if (!photo.getLocalVisibleRect(seen) || seen.bottom < from) return;
            long wait = MOVING_MS - (SystemClock.uptimeMillis() - copiedAt);
            if (frost != null && wait > 0) {
                handler.postDelayed(later, wait);
                return;
            }
            copy((ViewGroup) photo);
        } catch (Throwable failure) {
            settled = true;
            HookStatus.threw(FamilyNames.CLEAN_LOOK, "photo frost", failure);
        }
    }

    private void copy(ViewGroup photo) {
        if (photo.getChildCount() == 0) return;
        View content = photo.getChildAt(0);
        int wide = photo.getWidth();
        float tall = photo.getHeight() - from;
        copiedAt = SystemClock.uptimeMillis();
        TextureView video = video(content);
        if (video != null) {
            // The whole frame, small, and then its bottom lines.
            int lines = Math.round(TALL * photo.getHeight() / tall);
            Bitmap frame = video.getBitmap(PhotoGlow.WIDE, Math.min(lines, 256));
            if (frame == null) return;
            int first = Math.max(0, frame.getHeight() - TALL);
            hand(() -> {
                int[] lower = pixels(frame, first);
                ReelBlurBars.withoutPadding(lower, PhotoGlow.WIDE, lower.length / PhotoGlow.WIDE);
                return lower;
            }, false);
            return;
        }
        Picture picture = new Picture();
        Canvas canvas = picture.beginRecording(PhotoGlow.WIDE, TALL);
        canvas.scale(PhotoGlow.WIDE / (float) wide, TALL / tall);
        canvas.translate(0f, -from);
        content.draw(canvas);
        picture.endRecording();
        boolean moves = content.getClass().getSimpleName().equals(PhotoPosts.PAGER);
        hand(() -> {
            Bitmap drawn = Bitmap.createBitmap(picture, PhotoGlow.WIDE, TALL, Bitmap.Config.HARDWARE);
            return pixels(drawn.copy(Bitmap.Config.ARGB_8888, false), 0);
        }, !moves);
    }

    private interface Copy {
        int[] make();
    }

    private void hand(Copy copy, boolean still) {
        copying = true;
        int turn = this.turn;
        worker.execute(() -> {
            int[] made = null;
            Bitmap ready = null;
            try {
                made = copy.make();
                ready = frosted(made);
            } catch (Throwable failure) {
                HookStatus.threw(FamilyNames.CLEAN_LOOK, "photo frost copy", failure);
            }
            int[] pixels = made;
            Bitmap frosted = ready;
            handler.post(() -> {
                copying = false;
                if (turn != this.turn) return;
                if (frosted == null) {
                    settled = true;
                    return;
                }
                boolean same = last.length == pixels.length && PhotoGlow.difference(last, pixels) < PhotoGlow.SAME;
                if (same) {
                    settled = still;
                    return;
                }
                last = pixels;
                boolean first = frost == null;
                frost = frosted;
                if (first) make();
                if (first) HookStatus.counted(FamilyNames.CLEAN_LOOK, "photos frosted under their words");
                View photo = this.photo.get();
                if (photo != null) photo.invalidate();
            });
        });
    }

    private static int[] pixels(Bitmap from, int firstLine) {
        int tall = Math.min(TALL, from.getHeight() - firstLine);
        int[] pixels = new int[PhotoGlow.WIDE * TALL];
        from.getPixels(pixels, 0, PhotoGlow.WIDE, 0, firstLine, PhotoGlow.WIDE, tall);
        return pixels;
    }

    /** [pixels] blurred, and see-through at the top, easing in, so the sharp photo melts into it. */
    private static Bitmap frosted(int[] pixels) {
        int[] made = pixels.clone();
        for (int i = 0; i < 2; i++) PhotoGlow.blur(made, PhotoGlow.WIDE, TALL, 2);
        for (int y = 0; y < TALL; y++) {
            float t = Math.min(1f, y / (TALL * 0.4f));
            int alpha = Math.round(255 * t * t * (3f - 2f * t));
            for (int x = 0; x < PhotoGlow.WIDE; x++) {
                made[y * PhotoGlow.WIDE + x] = made[y * PhotoGlow.WIDE + x] & 0xffffff | alpha << 24;
            }
        }
        Bitmap bitmap = Bitmap.createBitmap(PhotoGlow.WIDE, TALL, Bitmap.Config.ARGB_8888);
        bitmap.setPixels(made, 0, PhotoGlow.WIDE, 0, 0, PhotoGlow.WIDE, TALL);
        return bitmap;
    }

    /** The video playing in [content], or null while it's a photo or shows its cover. */
    @Nullable private static TextureView video(View content) {
        ArrayDeque<View> pending = new ArrayDeque<>();
        pending.add(content);
        for (int seen = 0; !pending.isEmpty() && seen < 40; seen++) {
            View view = pending.poll();
            if (view.getVisibility() != View.VISIBLE) continue;
            if (view instanceof TextureView) return ((TextureView) view).isAvailable() ? (TextureView) view : null;
            for (int i = 0; view instanceof ViewGroup && i < ((ViewGroup) view).getChildCount(); i++) {
                pending.add(((ViewGroup) view).getChildAt(i));
            }
        }
        return null;
    }

    @Override protected void onBoundsChange(@NonNull Rect bounds) {
        make();
    }

    private void make() {
        Rect bounds = getBounds();
        shade.setDither(true);
        float name = Math.max(0.05f, Math.min(0.9f, (from - shadeFrom) / Math.max(1f, bounds.bottom - shadeFrom)));
        shade.setShader(from < 0f || bounds.height() <= from ? null : new LinearGradient(0, shadeFrom, 0, bounds.bottom,
                frost == null ? new int[]{0, 0x40000000, 0x73000000, 0xa6000000}
                        : new int[]{0, 0x38000000, 0x59000000, 0x80000000},
                new float[]{0f, name * 0.6f, name, 1f}, Shader.TileMode.CLAMP));
    }

    @Override public void draw(@NonNull Canvas canvas) {
        if (shade.getShader() == null) return;
        Rect bounds = getBounds();
        place.set(bounds.left, from, bounds.right, bounds.bottom);
        if (frost != null) canvas.drawBitmap(frost, null, place, image);
        place.top = shadeFrom;
        canvas.drawRect(place, shade);
    }

    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(@Nullable ColorFilter filter) { }
    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
