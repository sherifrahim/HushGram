/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.misc;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import app.hushgram.extension.instagram.reels.ReelControls;
import app.hushgram.extension.instagram.settings.FamilyNames;
import app.hushgram.extension.instagram.settings.Settings;
import app.hushgram.extension.instagram.settings.SettingsStatus;
import app.hushgram.extension.shared.Utils;
import app.hushgram.extension.shared.ViewWatcher;
import app.hushgram.extension.shared.diagnostics.HookStatus;
import app.hushgram.extension.shared.settings.HushgramPause;

/**
 * Glass behind a reel's buttons (Clean look): the column of buttons beside a reel sits in one tall glass
 * capsule, and the author's picture, name and Follow in a small glass pill, both blurring the reel under them.
 *
 * <p>Nothing of Instagram's moves. The glass is the background of the view holding the buttons, or the name,
 * drawn round where the shown buttons are, so a button another switch hides makes the capsule shorter. What
 * it blurs is a small copy of the reel's newest frame ({@link ReelFrames}): drawing the video itself a second
 * time froze the reel on its cover (#222). With {@link GlassPower#full() Full blur} on, a fresh copy is asked for
 * in every frame and the glass bends light at its rim; off, about fifteen times a second and without the bend.
 * Before the first copy lands, or below Android 12, it's a dark see-through tint, so the buttons stay readable.
 */
public final class ReelGlass {
    static final String HOOK = "reel glass";
    static final String COUNT_CAPSULES = "Reel buttons put in glass";
    static final String COUNT_NAMES = "Reel names put in glass";
    /** The blur under the glass, and its room round what it holds. */
    static final int BLUR_DP = 14;
    static final int CAPSULE_PAD_X_DP = 6;
    static final int CAPSULE_PAD_Y_DP = 12;
    /** The narrowest and widest a capsule is, whatever the buttons under it say. */
    static final int CAPSULE_MIN_DP = 46;
    static final int CAPSULE_MAX_DP = 50;
    /** The room between the capsule and the screen's edge. */
    static final int EDGE_DP = 10;
    static final int NAME_PAD_DP = 5;
    /** The least time between two copies of the reel with Full blur off. */
    static final long EVERYDAY_COPY_MS = 66;

    private static final WeakHashMap<Activity, Session> sessions = new WeakHashMap<>();
    /** Each view wearing the glass, so all of it comes off at once. */
    private static final WeakHashMap<View, Glass> worn = new WeakHashMap<>();
    private static final ReelFrames frames = new ReelFrames();
    private static volatile boolean registered;

    private ReelGlass() {
    }

    /** Called as the application starts. Does nothing in a build without Clean look. */
    public static void install(Context context) {
        try {
            if (registered || !(context instanceof Application) || !SettingsStatus.cleanLook()) return;
            registered = true;
            ViewWatcher.onResumeAndPause((Application) context, ReelGlass::watch, ReelGlass::unwatch);
        } catch (Throwable failure) {
            HookStatus.threw(FamilyNames.CLEAN_LOOK, HOOK + " start", failure);
        }
    }

    static boolean wanted() {
        return Utils.settingsReady() && !HushgramPause.isPaused()
                && (Settings.CLEAN_REEL_BUTTONS.get() || Settings.CLEAN_REEL_NAME.get());
    }

    static void watch(Activity activity) {
        Session session;
        synchronized (sessions) {
            session = sessions.computeIfAbsent(activity, made -> new Session());
        }
        if (!ViewWatcher.joined(activity, session)) ViewWatcher.join(activity, session);
    }

    static void unwatch(Activity activity) {
        Session session;
        synchronized (sessions) {
            session = sessions.remove(activity);
        }
        if (session != null) ViewWatcher.leave(activity, session);
    }

    /** One look before a frame: finds the reels on screen after a layout, and brings each glass up to date. */
    static void look(Activity owner, boolean laidOut, Session session) {
        if (!wanted()) {
            if (!worn.isEmpty()) takeOff();
            return;
        }
        if (laidOut) session.reels = ReelControls.shown(owner.getWindow().getDecorView());
        long now = SystemClock.uptimeMillis();
        for (ReelControls.Reel reel : session.reels) {
            if (!reel.page.isAttachedToWindow()) continue;
            float density = reel.page.getResources().getDisplayMetrics().density;
            if (reel.column != null && reel.column.isShown()) {
                boolean on = Settings.CLEAN_REEL_BUTTONS.get();
                dress(reel, reel.column, on ? ReelControls.buttonsBox(reel.column) : null, true, now);
                // The buttons stand at the screen's edge, so the capsule round them is moved off it.
                shift(reel.column, on ? inset(reel.column, density) : 0f);
            }
            if (reel.nameRow != null && reel.nameRow.isShown()) {
                dress(reel, reel.nameRow, Settings.CLEAN_REEL_NAME.get() ? ReelControls.nameBox(reel) : null, false, now);
            }
        }
    }

    private static void dress(ReelControls.Reel reel, View holder, @Nullable RectF inside, boolean capsule, long now) {
        Glass glass = worn.get(holder);
        if (inside == null) {
            if (glass != null) {
                glass.takeOff();
                worn.remove(holder);
            }
            return;
        }
        if (glass == null) {
            glass = new Glass(holder);
            worn.put(holder, glass);
            HookStatus.counted(FamilyNames.CLEAN_LOOK, capsule ? COUNT_CAPSULES : COUNT_NAMES);
        }
        float density = holder.getResources().getDisplayMetrics().density;
        glass.place(capsule ? capsuleBox(inside, density) : nameBox(inside, density));
        glass.putOn(reel.page);
        // Faded away, or on a reel scrolled off, nobody sees it: no copies and no blur, so it costs nothing.
        if (seen(holder, reel.page)) glass.record(reel.page, now);
    }

    /** Whether any of [holder] shows: its reel is on screen, and nothing from it up to [page] is faded out. */
    static boolean seen(View holder, View page) {
        View step = holder;
        for (int depth = 0; depth < 100; depth++) {
            float shows = step.getAlpha();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) shows *= step.getTransitionAlpha();
            if (shows < 0.02f) return false;
            if (step == page || !(step.getParent() instanceof View)) break;
            step = (View) step.getParent();
        }
        return page.getGlobalVisibleRect(new Rect());
    }

    /** How far [column] moves so the capsule round its buttons ends {@link #EDGE_DP} before the screen's edge. */
    private static float inset(View column, float density) {
        RectF buttons = ReelControls.buttonsBox(column);
        if (buttons == null || !(column.getParent() instanceof View)) return column.getTranslationX();
        float right = column.getLeft() + capsuleBox(buttons, density).right;
        float edge = ((View) column.getParent()).getWidth() - EDGE_DP * density;
        // Only one at the right edge: a row of buttons elsewhere stays put.
        return right > edge && right < edge + 40 * density ? edge - right : 0f;
    }

    private static final WeakHashMap<View, Float> shifted = new WeakHashMap<>();

    private static void shift(View column, float by) {
        Float ours = shifted.get(column);
        if (by == 0f) {
            if (ours != null && column.getTranslationX() == ours) column.setTranslationX(0f);
            shifted.remove(column);
            return;
        }
        if (ours != null || column.getTranslationX() == 0f) {
            if (column.getTranslationX() != by) column.setTranslationX(by);
            shifted.put(column, by);
        }
    }

    /** The capsule round buttons that take up [inside]: as wide as they are within limits, centered on them. */
    static RectF capsuleBox(RectF inside, float density) {
        float wide = Math.max(CAPSULE_MIN_DP * density,
                Math.min(CAPSULE_MAX_DP * density, inside.width() + 2 * CAPSULE_PAD_X_DP * density));
        float middle = inside.centerX();
        return new RectF(middle - wide / 2f, inside.top - CAPSULE_PAD_Y_DP * density,
                middle + wide / 2f, inside.bottom + CAPSULE_PAD_Y_DP * density);
    }

    /** The pill round a name's row that takes up [inside], with more room at its end, past the last word. */
    static RectF nameBox(RectF inside, float density) {
        float pad = NAME_PAD_DP * density;
        return new RectF(inside.left - pad, inside.top - pad, inside.right + 2.4f * pad, inside.bottom + pad);
    }

    static void takeOff() {
        for (Glass glass : new ArrayList<>(worn.values())) if (glass != null) glass.takeOff();
        worn.clear();
        for (View column : new ArrayList<>(shifted.keySet())) if (column != null) shift(column, 0f);
        frames.clear();
    }

    static final class Session implements ViewWatcher.Member {
        List<ReelControls.Reel> reels = new ArrayList<>();

        @Override public boolean wanted() {
            return true;
        }

        @Override public boolean followsScrolls() {
            return ReelGlass.wanted();
        }

        @Override public boolean preDraw(Activity owner, boolean laidOut) {
            try {
                look(owner, laidOut, this);
            } catch (Throwable failure) {
                HookStatus.threw(FamilyNames.CLEAN_LOOK, HOOK, failure);
            }
            return false;
        }
    }

    /** The glass on one view: its background, drawn round [box] in the view's own coordinates. */
    static final class Glass extends Drawable {
        private final View holder;
        private final float density;
        private final RectF box = new RectF();
        private final RectF line = new RectF();
        private final Path shape = new Path();
        private final Paint tint = new Paint();
        private final Paint sheen = new Paint();
        private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        @Nullable private Drawable original;
        private boolean on;
        private boolean askedOnce;
        private long copiedAt;
        @Nullable private RenderNode node;
        private int nodeDown;
        private float nodePad;
        private boolean recorded;
        private long recordedAt;
        private boolean recordedFull;
        private final RectF recordedBox = new RectF();
        @Nullable private GlassLens lens;

        Glass(View holder) {
            this.holder = holder;
            density = holder.getResources().getDisplayMetrics().density;
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(Math.max(1f, density * 0.9f));
        }

        void place(RectF wanted) {
            if (box.equals(wanted)) return;
            box.set(wanted);
            float radius = radius();
            shape.rewind();
            shape.addRoundRect(box, radius, radius, Path.Direction.CW);
            // Light from above: bright at the top edge, nearly gone at the sides, back a little at the bottom.
            rim.setShader(new LinearGradient(box.left, box.top, box.left + box.width() * 0.35f, box.bottom,
                    new int[]{0xb3ffffff, 0x4dffffff, 0x33ffffff, 0x80ffffff}, new float[]{0f, 0.3f, 0.7f, 1f},
                    Shader.TileMode.CLAMP));
            sheen.setShader(new LinearGradient(0, box.top, 0, box.top + Math.min(box.height(), 64 * density),
                    0x2effffff, 0x00ffffff, Shader.TileMode.CLAMP));
            invalidateSelf();
        }

        float radius() {
            return Math.min(box.width(), box.height()) / 2f;
        }

        /** The groups between the holder and its reel that cut their children off, let go of while the glass is on. */
        private final List<ViewGroup> opened = new ArrayList<>();

        void putOn(ViewGroup page) {
            // The glass reaches past the buttons, so nothing up to the reel may cut it at its own edge.
            for (ViewParent up = holder.getParent(); up instanceof ViewGroup; up = up.getParent()) {
                ViewGroup group = (ViewGroup) up;
                if (group.getClipChildren()) {
                    group.setClipChildren(false);
                    if (!opened.contains(group)) opened.add(group);
                }
                if (group == page) break;
            }
            Drawable now = holder.getBackground();
            if (now == this) return;
            original = now;
            holder.setBackground(this);
            on = true;
        }

        void takeOff() {
            if (!on) return;
            on = false;
            for (ViewGroup group : opened) group.setClipChildren(true);
            opened.clear();
            if (holder.getBackground() == this) holder.setBackground(original);
            original = null;
            recorded = false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && node != null) node.discardDisplayList();
            node = null;
            if (lens != null) lens.discard();
        }

        /** Asks for a copy of the reel when one is due, and records the last one into the blur. */
        void record(ViewGroup page, long now) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !BlurCheck.blurDraws()) return;
            if (!(page.getParent() instanceof ViewGroup) || box.isEmpty()) return;
            boolean full = GlassPower.full();
            if (!askedOnce || now - copiedAt >= (full ? GlassPower.everyMs() : EVERYDAY_COPY_MS)) {
                askedOnce = true;
                copiedAt = now;
                ViewGroup parent = (ViewGroup) page.getParent();
                frames.copy(page, parent, page.getTop(), page.getHeight(), now);
            }
            if (!frames.has(page)) {
                // A paused reel draws nothing by itself, so its first copy is looked for a little later.
                holder.postInvalidateDelayed(EVERYDAY_COPY_MS);
                return;
            }
            // A new copy or a new shape is worth recording again. Anything else would draw every frame for nothing.
            long landed = frames.landed(page);
            if (recorded && landed == recordedAt && full == recordedFull && box.equals(recordedBox)) return;
            recordedAt = landed;
            recordedFull = full;
            recordedBox.set(box);
            recordNow(page, full);
        }

        @RequiresApi(Build.VERSION_CODES.S)
        private void recordNow(ViewGroup page, boolean full) {
            float[] at = ReelControls.placeIn(holder, page);
            if (at == null || box.isEmpty()) return;
            int down = full ? GlassPower.FULL_DOWNSAMPLE : GlassTabBar.DOWNSAMPLE;
            float pad = GlassBlur.radiusPx(BLUR_DP, density);
            float scale = 1f / down;
            int width = Math.max(1, (int) Math.ceil((box.width() + 2 * pad) * scale));
            int height = Math.max(1, (int) Math.ceil((box.height() + 2 * pad) * scale));
            RenderNode backdrop = node;
            if (backdrop == null || nodeDown != down) {
                if (backdrop != null) backdrop.discardDisplayList();
                backdrop = new RenderNode("hushgram-reel-glass");
                float blur = GlassBlur.effectRadius(BLUR_DP, density, scale);
                ColorMatrix vivid = new ColorMatrix();
                vivid.setSaturation(1.6f);
                backdrop.setRenderEffect(RenderEffect.createChainEffect(
                        RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(vivid)),
                        RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)));
                node = backdrop;
                nodeDown = down;
            }
            backdrop.setPosition(0, 0, width, height);
            Canvas recording = backdrop.beginRecording(width, height);
            try {
                recording.scale(scale, scale);
                recording.translate(-(at[0] + box.left - pad) - page.getLeft(), -(at[1] + box.top - pad) - page.getTop());
                frames.draw(recording, page);
            } finally {
                backdrop.endRecording();
            }
            nodePad = pad;
            recorded = frames.has(page);
            invalidateSelf();
        }

        @Override public void draw(@NonNull Canvas canvas) {
            if (box.isEmpty()) return;
            float radius = radius();
            int saved = canvas.save();
            boolean blurred = false;
            try {
                canvas.clipPath(shape);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && recorded && node != null
                        && canvas.isHardwareAccelerated()) {
                    blurred = true;
                    int inner = canvas.save();
                    canvas.translate(box.left - nodePad, box.top - nodePad);
                    canvas.scale(nodeDown, nodeDown);
                    canvas.drawRenderNode(node);
                    canvas.restoreToCount(inner);
                    if (GlassPower.full() && GlassLens.supported()) bend(canvas, radius);
                }
                // A touch of dark under the white icons, then the light the glass catches.
                tint.setColor(blurred ? 0x1f000000 : 0x59000000);
                canvas.drawRect(box, tint);
                canvas.drawRect(box, sheen);
            } finally {
                canvas.restoreToCount(saved);
            }
            float half = rim.getStrokeWidth() / 2f;
            line.set(box);
            line.inset(half, half);
            canvas.drawRoundRect(line, radius - half, radius - half, rim);
        }

        private void bend(Canvas canvas, float radius) {
            GlassLens made = lens;
            if (made == null) lens = made = new GlassLens(true);
            int saved = canvas.save();
            canvas.translate(box.left, box.top);
            line.set(0, 0, box.width(), box.height());
            made.paint(canvas, node, -nodePad, -nodePad, nodeDown, Math.round(box.width()), Math.round(box.height()),
                    line, radius);
            canvas.restoreToCount(saved);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(@Nullable ColorFilter filter) { }
        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    static Map<View, Glass> wornForTests() {
        return worn;
    }
}
