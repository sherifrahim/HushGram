/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.feed;

import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import java.util.HashSet;
import java.util.Set;

import app.hushgram.extension.instagram.misc.BlurCheck;
import app.hushgram.extension.instagram.misc.GlassBlur;
import app.hushgram.extension.instagram.misc.GlassPower;
import app.hushgram.extension.instagram.misc.GlassTabBar;
import app.hushgram.extension.shared.diagnostics.HookStatus;

/**
 * The frosted glass under one of HushGram's small overlays on a photo or video (#471), the way the glass
 * top bar makes its own: the views drawn before the overlay in its parent, under the overlay and the
 * blur's reach past it, are recorded into a render node at a quarter of their size and blurred there on
 * the GPU. The node keeps a reference to each view's own render node, so a video playing under the
 * overlay plays on in the glass, and nothing is read back from the screen.
 *
 * <p>Android 12 and later, on a hardware canvas. Anywhere else, and while recordings fail
 * ({@link GlassTabBar.BlurTries}), {@link #draw} draws nothing and says so, and the overlay draws its
 * see-through tint. Main thread.
 */
public final class FrostedBackdrop {
    /** The blur's radius. Smaller than the bars', since the overlays are small and sit over the picture itself. */
    static final int BLUR_DP = 12;
    /** Worked out at a quarter of the size, which also blurs it more for the same work. */
    static final int DOWNSAMPLE = 4;
    /** How many times smaller the last recording is, which Full blur changes ({@link GlassPower}). */
    private int nodeDown = DOWNSAMPLE;

    private final String family;
    private final String hook;
    private final String name;
    private final GlassTabBar.BlurTries tries = new GlassTabBar.BlurTries();
    private final Set<View> leftOut = new HashSet<>();
    private final Path clip = new Path();
    private RenderNode node;
    private boolean recorded;
    private long recordedAt;
    private float lastX, lastY, nodePad;
    /** Where the recording starts beside the overlay or its area, and how wide each of its pixels is drawn. */
    private float nodeLeft, nodeWide = 1f;
    /** Where the recording starts in the overlay, for one of an area of its own. */
    private float areaLeft, areaTop;
    private int lastWidth, lastHeight;

    public FrostedBackdrop(String family, String hook, String name) {
        this.family = family;
        this.hook = hook;
        this.name = name;
    }

    /**
     * Records what's under [overlay] at [now] when it moved or changed size since the last recording, or
     * {@link GlassTabBar#RECORD_EVERY_MS} after it, for views coming and going under it.
     */
    public void record(View overlay, long now) {
        record(overlay, null, now);
    }

    /** {@link #record(View, long)}, of [area] of what's under it instead, in the overlay's own coordinates. */
    public void record(View overlay, @Nullable RectF area, long now) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
        recordUnder(overlay, area, now);
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private void recordUnder(View overlay, @Nullable RectF area, long now) {
        ViewParent up = overlay.getParent();
        int width = area == null ? overlay.getWidth() : Math.round(area.width());
        int height = area == null ? overlay.getHeight() : Math.round(area.height());
        if (!(up instanceof ViewGroup) || width <= 0 || height <= 0) {
            recorded = false;
            return;
        }
        ViewGroup source = (ViewGroup) up;
        int index = source.indexOfChild(overlay);
        if (index <= 0) {
            recorded = false;
            return;
        }
        float x = overlay.getX() + (area == null ? 0f : area.left);
        float y = overlay.getY() + (area == null ? 0f : area.top);
        boolean same = recorded && x == lastX && y == lastY && width == lastWidth && height == lastHeight;
        int down = GlassPower.downsample();
        if (same && down == nodeDown && now - recordedAt < GlassPower.everyMs()) return;
        if (!BlurCheck.blurDraws() || tries.resting(now)) return;
        try {
            float density = overlay.getResources().getDisplayMetrics().density;
            if (down != nodeDown) {
                // The blur's radius is worked out for the size, so another size starts a node of its own.
                release();
                nodeDown = down;
            }
            float scale = 1f / down;
            float pad = GlassBlur.radiusPx(BLUR_DP, density);
            // At the screen's own sides the edge is blurred on, not the nothing past it, which came out dark.
            float left = Math.max(0f, x - pad);
            float wide = Math.min(source.getWidth(), x + width + pad) - left;
            if (wide <= 0f) {
                recorded = false;
                return;
            }
            float tall = height + 2 * pad;
            int nodeWidth = Math.max(1, (int) Math.ceil(wide * scale));
            int nodeHeight = Math.max(1, (int) Math.ceil(tall * scale));
            RenderNode backdrop = node;
            if (backdrop == null) {
                backdrop = new RenderNode(name);
                float blur = GlassBlur.effectRadius(BLUR_DP, density, scale);
                ColorMatrix saturate = new ColorMatrix();
                saturate.setSaturation(1.5f);
                backdrop.setRenderEffect(RenderEffect.createChainEffect(
                        RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(saturate)),
                        RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)));
                node = backdrop;
            }
            backdrop.setPosition(0, 0, nodeWidth, nodeHeight);
            float top = y - pad;
            Canvas recording = backdrop.beginRecording(nodeWidth, nodeHeight);
            try {
                recording.scale(nodeWidth / wide, scale);
                recording.translate(-left, -top);
                recording.clipRect(left, top, left + wide, top + tall);
                GlassTabBar.surfacePaths(source, index, leftOut);
                for (int i = 0; i < index; i++) {
                    View sibling = source.getChildAt(i);
                    if (sibling.getWidth() <= 0 || sibling.getHeight() <= 0) continue;
                    Throwable leftOutDraw = GlassTabBar.drawLeavingOutSurfaces(recording, sibling, leftOut, 0);
                    if (leftOutDraw != null) HookStatus.threw(family, hook + " view", leftOutDraw);
                }
            } finally {
                backdrop.endRecording();
            }
            nodePad = pad;
            nodeLeft = left - x;
            nodeWide = wide / nodeWidth;
            areaLeft = area == null ? 0f : area.left;
            areaTop = area == null ? 0f : area.top;
            recorded = true;
            recordedAt = now;
            lastX = x;
            lastY = y;
            lastWidth = width;
            lastHeight = height;
            tries.worked();
        } catch (Throwable failure) {
            // A recording cut short isn't shown: the overlay draws its see-through tint until one works.
            recorded = false;
            if (tries.failed(now)) HookStatus.threw(family, hook, failure);
        }
    }

    /** Draws the blur inside [shape], a round rect with [radius] corners in the overlay's own coordinates, and says whether it did. */
    public boolean draw(Canvas canvas, RectF shape, float radius) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !recorded || node == null
                || !canvas.isHardwareAccelerated()) return false;
        int saved = canvas.save();
        try {
            clip.rewind();
            clip.addRoundRect(shape, radius, radius, Path.Direction.CW);
            canvas.clipPath(clip);
            canvas.translate(areaLeft + nodeLeft, areaTop - nodePad);
            canvas.scale(nodeWide, nodeDown);
            canvas.drawRenderNode(node);
        } finally {
            canvas.restoreToCount(saved);
        }
        return true;
    }

    /** Whether a recording is ready to draw. */
    boolean recorded() {
        return recorded;
    }

    /** Lets the recording go, for a look that isn't frosted any more. The next {@link #record} starts over. */
    public void release() {
        recorded = false;
        RenderNode held = node;
        node = null;
        if (held != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) held.discardDisplayList();
    }
}
