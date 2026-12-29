/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.profile;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Picture;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import app.hushgram.extension.instagram.settings.FamilyNames;
import app.hushgram.extension.shared.diagnostics.HookStatus;

/**
 * The photo behind a profile's header ({@link ProfileCover}): from the screen's top edge, above the view it's the
 * background of, down past the buttons, where it fades into the page. Shaded where words are on it.
 */
final class ProfileCoverPhoto extends Drawable {
    static final long FADE_MS = 350;

    private final int base;
    private final Paint now = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint before = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint shade = new Paint(Paint.DITHER_FLAG);
    private final RectF place = new RectF();
    @Nullable private Bitmap bitmap;
    @Nullable private Bitmap last;
    private float above;
    private float end;
    private long shownAt;

    ProfileCoverPhoto(boolean night) {
        base = night ? 0 : 0xffffff;
    }

    /** It starts [above] over the view's top edge and ends [end] under it. */
    void place(float above, float end) {
        if (this.above == above && this.end == end) return;
        this.above = above;
        this.end = end;
        make();
        invalidateSelf();
    }

    void show(Bitmap photo) {
        last = bitmap;
        bitmap = photo;
        shownAt = SystemClock.uptimeMillis();
        make();
        invalidateSelf();
    }

    @Override protected void onBoundsChange(@NonNull Rect bounds) {
        make();
    }

    private void make() {
        Rect bounds = getBounds();
        place.set(bounds.left, bounds.top - above, bounds.right, bounds.top + end);
        if (place.width() <= 0 || place.height() <= 0) return;
        now.setShader(bitmap == null ? null : fading(bitmap));
        before.setShader(last == null ? null : fading(last));
        // Darker under the clock, clear where the photo shows alone, darker again under the words.
        shade.setShader(new LinearGradient(0, place.top, 0, place.bottom,
                new int[]{0x80000000 | base, 0x26000000 | base, 0x1a000000 | base, 0x80000000 | base, 0x8c000000 | base, base},
                new float[]{0f, 0.2f, 0.36f, 0.6f, 0.85f, 1f}, Shader.TileMode.CLAMP));
    }

    /** [photo] filling the place, its middle kept, solid until past the words and gone at the end. */
    private Shader fading(Bitmap photo) {
        BitmapShader picture = new BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        // Under another shader the paint's own filtering is lost, and a small picture shows in squares.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) picture.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        Matrix fill = new Matrix();
        fill.setValues(fill(photo.getWidth(), photo.getHeight(), place));
        picture.setLocalMatrix(fill);
        LinearGradient gone = new LinearGradient(0, place.top, 0, place.bottom,
                new int[]{0xff000000, 0xff000000, 0x8c000000, 0}, new float[]{0f, 0.52f, 0.82f, 1f}, Shader.TileMode.CLAMP);
        return new ComposeShader(picture, gone, PorterDuff.Mode.DST_IN);
    }

    /** The matrix scaling a [wide] by [tall] picture to cover [place], centered. */
    static float[] fill(int wide, int tall, RectF place) {
        float scale = Math.max(place.width() / wide, place.height() / tall);
        return new float[]{scale, 0, place.centerX() - wide * scale / 2f, 0, scale, place.centerY() - tall * scale / 2f, 0, 0, 1};
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService worker = Executors.newSingleThreadExecutor(work -> new Thread(work, "hushgram-profile-cover"));

    /** Hands [then] what [from] shows, without the marks on it, [wide] by [tall], or null when it can't be copied. */
    static void copy(ImageView from, int wide, int tall, Consumer<Bitmap> then) {
        Drawable shown = from.getDrawable();
        Picture picture = new Picture();
        Canvas canvas = picture.beginRecording(wide, Math.max(1, tall));
        canvas.scale(wide / (float) from.getWidth(), tall / (float) from.getHeight());
        if (shown != null) {
            canvas.translate(from.getPaddingLeft(), from.getPaddingTop());
            canvas.concat(from.getImageMatrix());
            shown.draw(canvas);
        }
        picture.endRecording();
        worker.execute(() -> {
            Bitmap made = null;
            try {
                made = Bitmap.createBitmap(picture, wide, Math.max(1, tall), Bitmap.Config.HARDWARE)
                        .copy(Bitmap.Config.ARGB_8888, false);
            } catch (Throwable failure) {
                HookStatus.threw(FamilyNames.CLEAN_LOOK, "profile cover copy", failure);
            }
            Bitmap ready = made;
            // Not through the view: one taken off the page meanwhile would never hand it over.
            MAIN.post(() -> then.accept(ready));
        });
    }

    /** Whether [pixels] are all about one color, as an image not loaded yet is. */
    static boolean flat(int[] pixels) {
        for (int pixel : pixels) {
            if (Math.abs((pixel >> 16 & 255) - (pixels[0] >> 16 & 255)) > 6 || Math.abs((pixel >> 8 & 255) - (pixels[0] >> 8 & 255)) > 6
                    || Math.abs((pixel & 255) - (pixels[0] & 255)) > 6 || Math.abs((pixel >>> 24) - (pixels[0] >>> 24)) > 6) return false;
        }
        return true;
    }

    @Override public void draw(@NonNull Canvas canvas) {
        if (bitmap == null || place.width() <= 0) return;
        float shows = Math.min(1f, (SystemClock.uptimeMillis() - shownAt) / (float) FADE_MS);
        if (shows < 1f && last != null) canvas.drawRect(place, before);
        now.setAlpha(Math.round(255 * shows));
        canvas.drawRect(place, now);
        canvas.drawRect(place, shade);
        if (shows < 1f) {
            invalidateSelf();
        } else {
            last = null;
        }
    }

    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(@Nullable ColorFilter filter) { }
    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
