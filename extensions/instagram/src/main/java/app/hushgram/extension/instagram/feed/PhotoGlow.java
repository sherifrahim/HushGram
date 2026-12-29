/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.feed;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.PixelCopy;
import android.view.View;
import android.view.Window;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;

import app.hushgram.extension.instagram.misc.GlassPower;
import app.hushgram.extension.instagram.settings.FamilyNames;
import app.hushgram.extension.shared.diagnostics.HookStatus;

/**
 * The first post's colors running on up behind the stories, the top bar and the clock ({@link PhotoPosts}): the
 * top of the photo, turned over at its edge and blurred, so the screen has no black strip and nothing of the photo
 * is covered. It's the background of the stories' row, drawn past the row's top.
 *
 * <p>What it draws is a copy {@link #WIDE} pixels wide of what the screen shows there, blurred once as it lands,
 * so drawing it costs next to nothing. While Home is at its top and something moves, like a video, a new copy is
 * taken every {@link #EVERYDAY_MS}, or {@link #FULL_MS} with Full blur, and fades in. A still photo stops asking.
 */
public final class PhotoGlow extends Drawable {
    static final int WIDE = 48;
    static final int TALL = 32;
    static final long EVERYDAY_MS = 500;
    static final long FULL_MS = 200;
    static final long FADE_MS = 300;
    /** The least a color changes, summed over the copy, for it to be another picture. */
    static final int SAME = WIDE * TALL * 2;

    private final WeakReference<View> row;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint tint = new Paint();
    private final Rect edge = new Rect();
    private final RectF under = new RectF();
    private final Runnable later = this::copyNow;
    private WeakReference<View> photo = new WeakReference<>(null);
    @Nullable private Bitmap shown;
    @Nullable private Bitmap before;
    private int[] last = new int[0];
    private long shownAt;
    private long copiedAt;
    private boolean copying;
    private int above;
    private int behind;
    private int base;
    private int shadeFor;

    PhotoGlow(View row) {
        this.row = new WeakReference<>(row);
    }

    /**
     * [photo] starts right under the row, and the glow reaches [above] over it, and [behind] down it, to show in
     * its cut corners. [night] picks what dims it.
     */
    void at(View photo, int above, boolean night, int behind) {
        if (this.photo.get() != photo) {
            this.photo = new WeakReference<>(photo);
            copiedAt = 0;
        }
        int base = night ? 0 : 0xffffff;
        if (this.above != above || this.base != base || this.behind != behind) {
            this.behind = behind;
            this.above = above;
            this.base = base;
            shadeFor = 0;
            invalidateSelf();
        }
    }

    /** Before a frame: something on the screen changed, so the photo may have. */
    void frame() {
        if (copying) return;
        long wait = (GlassPower.full() ? FULL_MS : EVERYDAY_MS) - (SystemClock.uptimeMillis() - copiedAt);
        if (wait <= 0) {
            copyNow();
        } else {
            handler.removeCallbacks(later);
            handler.postDelayed(later, wait);
        }
    }

    private void copyNow() {
        handler.removeCallbacks(later);
        View photo = this.photo.get();
        View row = this.row.get();
        Window window = row == null ? null : window(row.getContext());
        if (copying || photo == null || window == null || !photo.isShown() || !photo.isAttachedToWindow()) return;
        int[] at = new int[2];
        photo.getLocationInWindow(at);
        // As tall as the glow, or what a wide photo has above the words on it.
        int tall = Math.min(above + row.getHeight(), Math.round(photo.getHeight() * 0.45f));
        Rect strip = new Rect(at[0], at[1], at[0] + photo.getWidth(), at[1] + tall);
        // Only with the photo's top on screen, clear of the bar: scrolled, the last copy stays.
        if (tall <= 0 || at[1] < above || strip.bottom > photo.getRootView().getHeight()) return;
        Bitmap copy = Bitmap.createBitmap(WIDE, TALL, Bitmap.Config.ARGB_8888);
        copying = true;
        copiedAt = SystemClock.uptimeMillis();
        try {
            PixelCopy.request(window, strip, copy, result -> {
                copying = false;
                try {
                    if (result == PixelCopy.SUCCESS) landed(copy);
                } catch (Throwable failure) {
                    HookStatus.threw(FamilyNames.CLEAN_LOOK, "photo glow", failure);
                }
            }, handler);
        } catch (IllegalArgumentException noSurface) {
            // The window has nothing drawn yet; the next frame asks again.
            copying = false;
        }
    }

    private void landed(Bitmap copy) {
        int[] pixels = new int[WIDE * TALL];
        copy.getPixels(pixels, 0, WIDE, 0, 0, WIDE, TALL);
        if (last.length == pixels.length && difference(last, pixels) < SAME) return;
        last = pixels.clone();
        for (int i = 0; i < 3; i++) blur(pixels, WIDE, TALL, 3);
        copy.setPixels(pixels, 0, WIDE, 0, 0, WIDE, TALL);
        before = shown;
        shown = copy;
        shownAt = SystemClock.uptimeMillis();
        HookStatus.counted(FamilyNames.CLEAN_LOOK, "photo colors run up behind the stories");
        View row = this.row.get();
        if (row != null) row.invalidate();
    }

    public static int difference(int[] a, int[] b) {
        int sum = 0;
        for (int i = 0; i < a.length; i++) {
            sum += Math.abs((a[i] >> 16 & 255) - (b[i] >> 16 & 255)) + Math.abs((a[i] >> 8 & 255) - (b[i] >> 8 & 255))
                    + Math.abs((a[i] & 255) - (b[i] & 255));
        }
        return sum;
    }

    /** Averages each pixel with those [reach] beside it, then above and below; past an edge the edge goes on. */
    public static void blur(int[] pixels, int wide, int tall, int reach) {
        int[] line = new int[Math.max(wide, tall)];
        for (int y = 0; y < tall; y++) average(pixels, y * wide, 1, wide, reach, line);
        for (int x = 0; x < wide; x++) average(pixels, x, wide, tall, reach, line);
    }

    private static void average(int[] pixels, int start, int step, int count, int reach, int[] line) {
        for (int i = 0; i < count; i++) line[i] = pixels[start + i * step];
        int size = reach * 2 + 1;
        for (int i = 0; i < count; i++) {
            int r = 0, g = 0, b = 0;
            for (int j = -reach; j <= reach; j++) {
                int color = line[Math.max(0, Math.min(count - 1, i + j))];
                r += color >> 16 & 255;
                g += color >> 8 & 255;
                b += color & 255;
            }
            pixels[start + i * step] = 0xff000000 | r / size << 16 | g / size << 8 | b / size;
        }
    }

    @Override public void draw(@NonNull Canvas canvas) {
        Bitmap now = shown;
        if (now == null) return;
        Rect bounds = getBounds();
        float shows = Math.min(1f, (SystemClock.uptimeMillis() - shownAt) / (float) FADE_MS);
        int save = canvas.save();
        RectF whole = new RectF(bounds.left, bounds.top - above, bounds.right, bounds.bottom);
        // Turned over, so its first line meets the photo's.
        canvas.scale(1f, -1f, 0f, whole.centerY());
        if (before != null && shows < 1f) {
            paint.setAlpha(255);
            canvas.drawBitmap(before, null, whole, paint);
        }
        paint.setAlpha(Math.round(255 * shows));
        canvas.drawBitmap(now, null, whole, paint);
        canvas.restoreToCount(save);
        if (behind > 0) {
            // Its first line, carried on down behind the photo's round corners.
            edge.set(0, 0, now.getWidth(), 1);
            under.set(bounds.left, bounds.bottom, bounds.right, bounds.bottom + behind);
            paint.setAlpha(255);
            canvas.drawBitmap(now, edge, under, paint);
        }
        // Dimmed enough to read the stories' names and the clock on. A photo with square corners it meets without a
        // seam, so not at all where that starts. A card stands on it, so it stays even, past the card's corners too.
        int tall = Math.round(whole.height());
        if (shadeFor != tall) {
            shadeFor = tall;
            tint.setDither(true);
            tint.setShader(new android.graphics.LinearGradient(0, whole.top, 0, whole.bottom,
                    new int[]{0x8c000000 | base, 0x59000000 | base, 0x59000000 | base, behind > 0 ? 0x59000000 | base : base},
                    new float[]{0f, 0.45f, 0.95f, 1f}, android.graphics.Shader.TileMode.CLAMP));
        }
        whole.bottom += behind;
        canvas.drawRect(whole, tint);
        if (shows < 1f) {
            View row = this.row.get();
            if (row != null) row.postInvalidateOnAnimation();
        } else {
            before = null;
        }
    }

    @Nullable private static Window window(Context context) {
        for (Context step = context; step instanceof ContextWrapper; step = ((ContextWrapper) step).getBaseContext()) {
            if (step instanceof Activity) return ((Activity) step).getWindow();
        }
        return null;
    }

    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(@Nullable ColorFilter filter) { }
    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
