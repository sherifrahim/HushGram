/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.profile;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import app.hushgram.extension.instagram.feed.FrostedBackdrop;
import app.hushgram.extension.instagram.settings.FamilyNames;

/**
 * The background of a profile's top bar once the page is scrolled ({@link ProfileCover}): what's right under the
 * bar, blurred and carried on up behind it and the clock. The page's list ends at the bar, so there's nothing
 * behind it to blur, and this is it turned over instead, which meets the page with no seam.
 */
final class ProfileTopFrost extends Drawable {
    private final View bar;
    private final int base;
    private final FrostedBackdrop frost =
            new FrostedBackdrop(FamilyNames.CLEAN_LOOK, "profile top frost", "hushgram-profile-top-frost");
    private final Paint tint = new Paint(Paint.DITHER_FLAG);
    private final Paint solid = new Paint();
    private final RectF whole = new RectF();
    private int above;
    private float shows;
    /** How far up the bar is slid, below 0. */
    private float moved;

    ProfileTopFrost(View bar, boolean night) {
        this.bar = bar;
        base = night ? 0 : 0xffffff;
    }

    void above(int above) {
        if (this.above == above) return;
        this.above = above;
        make();
    }

    @Override protected void onBoundsChange(@NonNull Rect bounds) {
        make();
    }

    private void make() {
        Rect bounds = getBounds();
        // Slid up off the page as it scrolls, the bar leaves the clock's room to this.
        whole.set(bounds.left, bounds.top - above - moved, bounds.right, Math.max(bounds.top, bounds.bottom) + Math.max(0f, -moved - bounds.height()));
        tint.setShader(new LinearGradient(0, whole.top, 0, whole.bottom,
                new int[]{0x99000000 | base, 0x80000000 | base, 0x40000000 | base}, new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        invalidateSelf();
    }

    /** [share] of it shows. Records what's under the bar again when it's due. */
    void show(float share) {
        float moved = Math.min(0f, bar.getY() - bar.getTop());
        if (this.moved != moved) {
            this.moved = moved;
            make();
        }
        float shows = Math.max(0f, Math.min(1f, share));
        if (shows > 0f && whole.height() > 0) {
            // As tall as the frost, from the bar's bottom edge down.
            frost.record(bar, under(),
                    SystemClock.uptimeMillis());
            invalidateSelf();
        }
        if (this.shows == shows) return;
        this.shows = shows;
        invalidateSelf();
    }

    /** What the frost is made of: as tall as it is, from its bottom edge down. */
    private RectF under() {
        return new RectF(whole.left, whole.bottom, whole.right, whole.bottom + whole.height());
    }

    void release() {
        frost.release();
    }

    @Override public void draw(@NonNull Canvas canvas) {
        if (shows <= 0f || whole.height() <= 0) return;
        int layer = shows < 1f ? canvas.saveLayerAlpha(whole, Math.round(255 * shows)) : canvas.save();
        // What scrolled past is behind here too, sharp: nothing of it shows through.
        solid.setColor(0xff000000 | base);
        canvas.drawRect(whole, solid);
        int turned = canvas.save();
        canvas.clipRect(whole);
        // The recording starts at the bar's bottom edge: turned over there, it runs up.
        canvas.scale(1f, -1f, 0f, whole.bottom);
        boolean blurred = frost.draw(canvas, under(), 0f);
        canvas.restoreToCount(turned);
        if (blurred) canvas.drawRect(whole, tint);
        canvas.restoreToCount(layer);
    }

    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(@Nullable ColorFilter filter) { }
    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
