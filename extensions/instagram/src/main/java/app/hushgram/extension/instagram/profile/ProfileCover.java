/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.profile;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import app.hushgram.extension.instagram.feed.PhotoGlow;
import app.hushgram.extension.instagram.feed.PhotoPosts;
import app.hushgram.extension.instagram.misc.ScreenShape;
import app.hushgram.extension.instagram.settings.FamilyNames;
import app.hushgram.extension.instagram.settings.Settings;
import app.hushgram.extension.instagram.settings.SettingsStatus;
import app.hushgram.extension.shared.ResourceIdCache;
import app.hushgram.extension.shared.Utils;
import app.hushgram.extension.shared.ViewWatcher;
import app.hushgram.extension.shared.diagnostics.HookStatus;
import app.hushgram.extension.shared.settings.HushgramPause;

/**
 * Cover photo on profiles, and Floating profile tabs (Clean look). A profile opens on its first post's photo,
 * large behind the clock, the top bar, the name and the buttons, fading into the page under them. The name is big,
 * the counts are one line, and the buttons are pills, the first one solid. Scrolled, what passes under the top bar
 * blurs up behind it, and the tabs, gone with the rest of the header, stay as a glass pill ({@link ProfileTabsPill}).
 *
 * <p>All of it is Instagram's own header, restyled: every button does what it did. The cover is the background of
 * the bar holding the header ({@link ProfileCoverPhoto}), so it scrolls away with it. Instagram has no cover photos,
 * so it's the first photo of the grid, already loaded, and the profile picture, blurred, until there is one or on a
 * profile showing none. What's changed on a page is put back when the switch goes off ({@link Page#undo}).
 */
public final class ProfileCover {
    static final String APP_BAR = "tab_appbar";
    static final String HEADER = "profile_header_container";
    static final String HEADER_ROW = "row_profile_header";
    static final String AVATAR = "row_profile_header_imageview";
    static final String NAME = "profile_header_full_name_above_vanity";
    /** The pronouns, or whether they follow you, beside the name on some accounts. */
    static final String BESIDE_NAME = "profile_header_pronouns_above_vanity";
    static final String COUNTS = "profile_header_metrics_full_width";
    static final String ACTIONS = "profile_header_actions_top_row";
    static final String TABS = "profile_tabs_container";
    static final String TAB_LAYOUT = "profile_tab_layout";
    static final String TOP_BAR = "profile_action_bar";
    static final String BAR_END = "right_action_bar_buttons";
    static final String PAGER = "profile_viewpager";
    static final String TILE = "image_button";

    /** The room above the header where the cover shows alone. */
    static final int ROOM_DP = 92;
    static final int NAME_SP = 27;
    static final float COUNT_SP = 13.5f;
    static final float COUNT_LEAST_SP = 10.5f;
    static final int PAST_BUTTONS_DP = 20;
    /** How far the page scrolls until the top bar's frost is all there. */
    static final int FROST_DP = 28;
    /** How long a grid photo has to stay the same to be the cover: Instagram shows a coarse one first. */
    static final long SETTLED_MS = 300;
    /** How long it keeps looking on its own. After that it looks when the page is laid out again. */
    static final long LOOK_MS = 20_000;
    static final int MOST_FAILURES = 5;
    /** How wide the photo is copied to tell whether it's loaded, and to show. */
    static final int SMALL = 24;
    static final int LARGE = 720;
    static final int LARGEST = 1440;
    /** How far under the top bar its frost melts away: a little, and past the tabs' pill once that's there. */
    static final int MELT_DP = 20;
    static final int MELT_PILL_DP = 74;
    /** The room kept under what stands beside the picture, like the Follows you chip. */
    static final int CHIP_GAP_DP = 8;
    static final int CHIP_LEAST_DP = 16;

    /** How often in a row a frame is held back for another layout. */
    static final int MOST_REPEATS = 2;

    private static final ResourceIdCache ids = new ResourceIdCache();
    private static final Map<Activity, Member> members = new WeakHashMap<>();
    private static boolean registered;

    private ProfileCover() {
    }

    /** Called as the application starts. Does nothing in a build without Clean look. */
    public static void install(Context context) {
        try {
            if (registered || !(context instanceof Application) || !SettingsStatus.cleanLook()) return;
            registered = true;
            ViewWatcher.onResumeAndPause((Application) context, activity -> {
                Member member = members.computeIfAbsent(activity, made -> new Member());
                if (!ViewWatcher.joined(activity, member)) ViewWatcher.join(activity, member);
            }, activity -> {
                Member member = members.remove(activity);
                if (member != null) ViewWatcher.leave(activity, member);
            });
        } catch (Throwable failure) {
            HookStatus.threw(FamilyNames.CLEAN_LOOK, "profile cover start", failure);
        }
    }

    private static boolean on() {
        return Utils.settingsReady() && !HushgramPause.isPaused();
    }

    static boolean coverOn() {
        return on() && Settings.CLEAN_PROFILE_COVER.get();
    }

    static boolean tabsOn() {
        return on() && Settings.CLEAN_PROFILE_TABS.get();
    }

    private static final Map<View, Page> pages = new WeakHashMap<>();

    private static final class Member implements ViewWatcher.Member {
        private boolean broken;
        private int repeats;

        @Override public boolean wanted() {
            return true;
        }

        @Override public boolean preDraw(Activity owner, boolean laidOut) {
            if (broken) return false;
            try {
                if (!coverOn() && !tabsOn()) {
                    putAllBack();
                    return false;
                }
                boolean again = false;
                if (laidOut) {
                    for (View bar : appBars(owner.getWindow().getDecorView())) {
                        Page page = pages.get(bar);
                        if (page != null && page.shape != ScreenShape.of(bar)) {
                            // Unfolded, turned or resized: dressed again from how Instagram lays it out now.
                            page.takeOff();
                            pages.remove(bar);
                            page = null;
                        }
                        if (page == null) {
                            page = Page.of((ViewGroup) bar);
                            if (page == null) continue;
                            pages.put(bar, page);
                        }
                        again |= page.dress();
                    }
                }
                for (Page page : new ArrayList<>(pages.values())) {
                    if (page != null) page.frame();
                }
                // A page that never settles is shown as it is: a frame held back over and over shows nothing.
                repeats = again ? repeats + 1 : 0;
                return again && repeats <= MOST_REPEATS;
            } catch (Throwable failure) {
                // Once is enough to know this Instagram isn't laid out the way this expects.
                broken = true;
                HookStatus.threw(FamilyNames.CLEAN_LOOK, "profile cover", failure);
                putAllBack();
                return false;
            }
        }
    }

    private static void putAllBack() {
        if (pages.isEmpty()) return;
        for (Page page : new ArrayList<>(pages.values())) if (page != null) page.takeOff();
        pages.clear();
    }

    /** The bars holding a profile's header on screen under [root]. */
    private static List<View> appBars(View root) {
        List<View> found = new ArrayList<>(1);
        int wanted = id(root, APP_BAR);
        if (wanted == 0) return found;
        ArrayDeque<View> pending = new ArrayDeque<>();
        pending.add(root);
        for (int seen = 0; !pending.isEmpty() && seen < 400; seen++) {
            View view = pending.poll();
            if (!(view instanceof ViewGroup) || view.getVisibility() != View.VISIBLE) continue;
            if (view.getId() == wanted) {
                if (in(view, HEADER_ROW) != null) found.add(view);
                continue;
            }
            // Another tab's page beside this one, and lists of posts, hold no profile.
            if (view.getParent() instanceof View && (view.getLeft() >= ((View) view.getParent()).getWidth()
                    || view.getRight() <= 0) && view.getWidth() > 0) continue;
            String name = view.getClass().getName();
            if (name.startsWith("com.facebook.litho.") || name.startsWith("androidx.compose.")) continue;
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) pending.add(group.getChildAt(i));
        }
        return found;
    }

    private static int id(View view, String name) {
        Context context = view.getContext();
        return ids.resolve(context.getResources(), Utils.resourcePackage(context), name, false);
    }

    @Nullable static View in(View view, String name) {
        int id = id(view, name);
        return id == 0 ? null : view.findViewById(id);
    }

    /** Where [view]'s top edge is in [above], one of the views it's in, moved as it's shown. */
    static float topIn(View view, View above) {
        float top = 0f;
        for (View step = view; step != null && step != above; ) {
            top += step.getY();
            step = step.getParent() instanceof View ? (View) step.getParent() : null;
        }
        return top;
    }

    /** How far the tabs, [tall] and [top] down the page, have come to the [bar]'s end: 0 until a row away, 1 there. */
    static float docked(float top, float bar, float tall) {
        return Math.max(0f, Math.min(1f, 1f - (top - bar) / tall));
    }

    /** The size [text] fits [wide] at, from [size] down to [least], as wide as it is ([measured]) at [size]. */
    static float fits(float size, float least, float measured, float wide) {
        return measured <= wide ? size : Math.max(least, size * wide / measured);
    }

    /** One profile on screen. */
    private static final class Page {
        final ViewGroup appBar;
        final ViewGroup header;
        final View row;
        /** The top bar, over the page, and the view both are in. */
        final View topBar;
        final ViewGroup root;
        final View content;
        final boolean night;
        final float density;
        final int shape;
        /** What puts each changed view back, by the view and what of it was changed. */
        private final Map<Object, Runnable> undo = new LinkedHashMap<>();
        @Nullable private ProfileCoverPhoto photo;
        @Nullable private ProfileTopFrost frost;
        @Nullable private ProfileTabsPill pill;
        private int[] last = new int[0];
        private boolean avatarUsed;
        private boolean copying;
        private boolean settled;
        private long lookFrom;
        private long lookedAt;
        private boolean sawTile;
        private int failures;
        private final Runnable lookAgain = this::lookForPhoto;

        private Page(ViewGroup appBar, ViewGroup header, View row, View topBar, ViewGroup root, View content) {
            this.appBar = appBar;
            this.header = header;
            this.row = row;
            this.topBar = topBar;
            this.root = root;
            this.content = content;
            night = PhotoPosts.night(appBar);
            density = appBar.getResources().getDisplayMetrics().density;
            shape = ScreenShape.of(appBar);
        }

        @Nullable static Page of(ViewGroup appBar) {
            View header = in(appBar, HEADER);
            View row = in(appBar, HEADER_ROW);
            View child = appBar;
            for (ViewParent up = appBar.getParent(); up instanceof ViewGroup; up = up.getParent()) {
                ViewGroup group = (ViewGroup) up;
                int bar = id(group, TOP_BAR);
                for (int i = 0; i < group.getChildCount(); i++) {
                    View topBar = group.getChildAt(i);
                    if (topBar.getId() == bar && bar != 0 && group instanceof FrameLayout && header instanceof ViewGroup) {
                        return new Page(appBar, (ViewGroup) header, row, topBar, group, child);
                    }
                }
                child = group;
            }
            return null;
        }

        /** How far down the page the top bar ends. */
        private float barEnd() {
            return topBar.getY() + topBar.getHeight();
        }

        /** After a layout: everything in its place. Whether something changed size. */
        boolean dress() {
            if (!topBar.isShown() || topBar.getHeight() <= 0) return false;
            boolean again = false;
            if (coverOn()) {
                again = cover();
            } else if (photo != null) {
                takeOff();
            }
            if (tabsOn()) again |= tabs();
            else if (pill != null) dropPill();
            return again;
        }

        // ---- the cover

        private boolean cover() {
            boolean again = false;
            if (photo == null) {
                photo = new ProfileCoverPhoto(night);
                Drawable own = appBar.getBackground();
                appBar.setBackground(photo);
                undo.put(appBar, () -> appBar.setBackground(own));
                frost = new ProfileTopFrost(topBar, night);
                Drawable bar = topBar.getBackground();
                topBar.setBackground(frost);
                undo.put(topBar, () -> topBar.setBackground(bar));
                open();
                HookStatus.counted(FamilyNames.CLEAN_LOOK, "profiles given a cover");
            } else {
                if (appBar.getBackground() != photo) appBar.setBackground(photo);
                if (topBar.getBackground() != frost) topBar.setBackground(frost);
            }
            clear(header, 0);
            clear(topBar, 1);
            clear(content, 1);
            again |= room();
            name();
            again |= counts();
            again |= chip();
            buttons();
            place();
            lookForPhoto();
            return again;
        }

        /** The cover and the frost reach up behind the clock, past every view they're in. */
        private void open() {
            for (ViewParent up = appBar.getParent(); up instanceof ViewGroup; up = up.getParent()) {
                ViewGroup group = (ViewGroup) up;
                boolean children = group.getClipChildren();
                boolean padding = group.getClipToPadding();
                if (!children && !padding) continue;
                group.setClipChildren(false);
                group.setClipToPadding(false);
                undo.put(group, () -> {
                    group.setClipChildren(children);
                    group.setClipToPadding(padding);
                });
            }
        }

        /** Takes solid backgrounds off [view], [skip] levels under it on, and what fills it: the photo is behind them. */
        private void clear(View view, int skip) {
            if (view.getWidth() < root.getWidth() * 0.9f) return;
            Drawable background = view.getBackground();
            if (skip == 0 && background != null && background != photo && background != frost) {
                view.setBackground(null);
                if (!undo.containsKey(view)) undo.put(view, () -> view.setBackground(background));
            }
            if (!(view instanceof ViewGroup) || view.getId() == id(view, TABS) || view == appBar) return;
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount() && view != content; i++) clear(group.getChildAt(i), Math.max(0, skip - 1));
        }

        private boolean room() {
            int top = Math.round(ROOM_DP * density);
            if (header.getPaddingTop() == top) return false;
            int own = header.getPaddingTop();
            header.setPadding(header.getPaddingLeft(), top, header.getPaddingRight(), header.getPaddingBottom());
            undo.computeIfAbsent("room", made -> () ->
                    header.setPadding(header.getPaddingLeft(), own, header.getPaddingRight(), header.getPaddingBottom()));
            return true;
        }

        /**
         * The name drawn larger, up from its line. Only its scale changes: Instagram cuts the text itself to fit the
         * size it's set in, so a larger one would come back shortened.
         */
        private void name() {
            View view = in(row, NAME);
            if (!(view instanceof TextView) || view.getVisibility() != View.VISIBLE) return;
            TextView name = (TextView) view;
            View beside = in(row, BESIDE_NAME);
            if (beside != null && (beside.getVisibility() != View.VISIBLE || beside.getWidth() <= 0
                    || beside.getTop() >= name.getBottom() || beside.getBottom() <= name.getTop())) beside = null;
            float wide = row.getWidth() - name.getLeft() - 16 * density - (beside == null ? 0 : beside.getWidth() + 8 * density);
            if (wide <= 0 || name.getWidth() <= 0 || name.getTextSize() <= 0) return;
            if (!undo.containsKey(name)) {
                Typeface face = name.getTypeface();
                undo.put(name, () -> {
                    name.setTypeface(face);
                    name.setScaleX(1f);
                    name.setScaleY(1f);
                    name.resetPivot();
                });
                name.setTypeface(Typeface.DEFAULT_BOLD);
            }
            float scaled = name.getResources().getDisplayMetrics().scaledDensity;
            float scale = Math.max(1f, Math.min(NAME_SP * scaled / name.getTextSize(), wide / name.getWidth()));
            boolean rtl = name.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            if (beside != null) {
                // Moved along as far as the name grew, and up to stand on its line.
                View label = beside;
                float along = name.getWidth() * (scale - 1f) * (rtl ? -1 : 1);
                float up = -(scale - 1f) * name.getPaint().descent();
                if (label.getTranslationX() != along) label.setTranslationX(along);
                if (label.getTranslationY() != up) label.setTranslationY(up);
                // Its grey is lost on a bright photo.
                ColorStateList grey = label instanceof TextView ? ((TextView) label).getTextColors() : null;
                int ink = night ? 0xccffffff : 0xb3000000;
                if (grey != null && grey.getDefaultColor() != ink) ((TextView) label).setTextColor(ink);
                undo.putIfAbsent("beside", () -> {
                    if (grey != null) ((TextView) label).setTextColor(grey);
                    label.setTranslationX(0f);
                    label.setTranslationY(0f);
                });
            }
            name.setPivotX(rtl ? name.getWidth() : 0f);
            name.setPivotY(name.getHeight());
            if (name.getScaleX() != scale) {
                name.setScaleX(scale);
                name.setScaleY(scale);
            }
        }

        /** Each count and its word side by side, small enough for all three on one line. */
        private boolean counts() {
            View view = in(row, COUNTS);
            if (!(view instanceof ViewGroup)) return false;
            ViewGroup counts = (ViewGroup) view;
            float scaled = counts.getResources().getDisplayMetrics().scaledDensity;
            float gap = 3 * density;
            float between = 11 * density;
            List<TextView[]> pairs = new ArrayList<>();
            float measured = 0f;
            for (int i = 0; i < counts.getChildCount(); i++) {
                View each = counts.getChildAt(i);
                if (!(each instanceof LinearLayout) || ((ViewGroup) each).getChildCount() != 2
                        || each.getVisibility() != View.VISIBLE) continue;
                View value = ((ViewGroup) each).getChildAt(0);
                View word = ((ViewGroup) each).getChildAt(1);
                if (!(value instanceof TextView) || !(word instanceof TextView)) continue;
                pairs.add(new TextView[]{(TextView) value, (TextView) word});
                for (TextView text : new TextView[]{(TextView) value, (TextView) word}) {
                    android.text.TextPaint paint = new android.text.TextPaint(text.getPaint());
                    paint.setTextSize(COUNT_SP * scaled);
                    measured += paint.measureText(text.getText(), 0, text.length());
                }
            }
            if (pairs.isEmpty()) return false;
            float wide = row.getWidth() - counts.getLeft() - 18 * density - pairs.size() * gap - (pairs.size() - 1) * between;
            float size = fits(COUNT_SP * scaled, COUNT_LEAST_SP * scaled, measured, wide);
            boolean changed = false;
            for (int i = 0; i < pairs.size(); i++) {
                TextView value = pairs.get(i)[0];
                TextView word = pairs.get(i)[1];
                LinearLayout both = (LinearLayout) value.getParent();
                if (both.getOrientation() == LinearLayout.HORIZONTAL && Math.abs(value.getTextSize() - size) < 0.5f) continue;
                changed = true;
                LinearLayout.LayoutParams place = both.getLayoutParams() instanceof LinearLayout.LayoutParams
                        ? (LinearLayout.LayoutParams) both.getLayoutParams() : null;
                LinearLayout.LayoutParams wordPlace = (LinearLayout.LayoutParams) word.getLayoutParams();
                LinearLayout.LayoutParams valuePlace = (LinearLayout.LayoutParams) value.getLayoutParams();
                int[] own = {both.getOrientation(), both.getGravity(), place == null ? 0 : place.width,
                        wordPlace.getMarginStart(), valuePlace.getMarginStart(), value.getPaddingLeft(), word.getPaddingLeft(), both.getPaddingLeft(), both.getPaddingRight(),
                        valuePlace.width, wordPlace.width};
                float[] weights = {valuePlace.weight, wordPlace.weight};
                float weight = place == null ? 0f : place.weight;
                float valueSize = value.getTextSize();
                float wordSize = word.getTextSize();
                undo.computeIfAbsent(both, made -> () -> {
                    both.setOrientation(own[0]);
                    both.setGravity(own[1]);
                    if (place != null) {
                        place.width = own[2];
                        place.weight = weight;
                    }
                    valuePlace.width = own[9];
                    wordPlace.width = own[10];
                    valuePlace.weight = weights[0];
                    wordPlace.weight = weights[1];
                    wordPlace.setMarginStart(own[3]);
                    valuePlace.setMarginStart(own[4]);
                    both.setPadding(own[7], both.getPaddingTop(), own[8], both.getPaddingBottom());
                    value.setPadding(own[5], value.getPaddingTop(), value.getPaddingRight(), value.getPaddingBottom());
                    word.setPadding(own[6], word.getPaddingTop(), word.getPaddingRight(), word.getPaddingBottom());
                    value.setTextSize(TypedValue.COMPLEX_UNIT_PX, valueSize);
                    word.setTextSize(TypedValue.COMPLEX_UNIT_PX, wordSize);
                    both.requestLayout();
                });
                both.setOrientation(LinearLayout.HORIZONTAL);
                both.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                if (place != null) {
                    place.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                    place.weight = 0f;
                }
                both.setPadding(0, both.getPaddingTop(), 0, both.getPaddingBottom());
                value.setPadding(0, value.getPaddingTop(), 0, value.getPaddingBottom());
                word.setPadding(0, word.getPaddingTop(), 0, word.getPaddingBottom());
                // One as wide as the pair would leave the word beside it nothing.
                valuePlace.width = wordPlace.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                valuePlace.weight = wordPlace.weight = 0f;
                valuePlace.setMarginStart(i == 0 ? 0 : Math.round(between));
                wordPlace.setMarginStart(Math.round(gap));
                // One that sizes itself takes no other size.
                value.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
                word.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
                value.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
                word.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
                both.requestLayout();
            }
            return changed;
        }

        /**
         * A chip drawn under the counts, which takes its room as padding there, would touch the words under it: the
         * counts were made shorter, and it's drawn to its room's end.
         */
        private boolean chip() {
            View counts = in(row, COUNTS);
            if (counts == null || !(counts.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) return false;
            ViewGroup.MarginLayoutParams place = (ViewGroup.MarginLayoutParams) counts.getLayoutParams();
            Runnable back = undo.get("chip");
            boolean has = counts.getPaddingBottom() >= CHIP_LEAST_DP * density;
            if (has == (back != null)) return false;
            if (back != null) {
                undo.remove("chip");
                back.run();
                return true;
            }
            int own = place.bottomMargin;
            undo.put("chip", () -> {
                place.bottomMargin = own;
                counts.requestLayout();
            });
            place.bottomMargin = own + Math.round(CHIP_GAP_DP * density);
            counts.requestLayout();
            return true;
        }

        /** Follow and Message, or Edit and Share, as pills: the first one solid, the rest see-through. */
        private void buttons() {
            View view = in(header, ACTIONS);
            if (!(view instanceof ViewGroup)) return;
            ViewGroup actions = (ViewGroup) view;
            boolean first = true;
            for (int i = 0; i < actions.getChildCount(); i++) {
                View each = actions.getChildAt(i);
                if (each.getVisibility() != View.VISIBLE || each.getWidth() <= 0) continue;
                View button = button(each);
                if (button == null) continue;
                pill(button, first);
                first = false;
            }
            // The Follow that comes up in the top bar once the page's own is gone.
            View ends = in(topBar, BAR_END);
            for (int i = 0; ends instanceof ViewGroup && i < ((ViewGroup) ends).getChildCount(); i++) {
                View button = button(((ViewGroup) ends).getChildAt(i));
                if (button instanceof TextView && !TextUtils.isEmpty(((TextView) button).getText())) {
                    pill(button, true);
                    // Instagram has it a little over the name's middle.
                    // All that holds it moves, which would cut it off at its own edge.
                    View whole = ((ViewGroup) ends).getChildAt(i);
                    float over = topBar.getHeight() / 2f - (topIn(button, topBar) - whole.getTranslationY() + button.getHeight() / 2f);
                    if (button.getHeight() > 0 && Math.abs(over) < 10 * density && whole.getTranslationY() != over) {
                        whole.setTranslationY(over);
                        undo.putIfAbsent("follow", () -> whole.setTranslationY(0f));
                    }
                }
            }
        }

        /** The view of [each] that draws the button: the outermost one with a background, or the one with the words. */
        @Nullable private View button(View each) {
            if (each.getBackground() != null || each instanceof TextView || each.getClass().getName().equals(BUTTON)) return each;
            if (!(each instanceof ViewGroup)) return null;
            ViewGroup group = (ViewGroup) each;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (group.getChildAt(i).getVisibility() != View.VISIBLE) continue;
                View found = button(group.getChildAt(i));
                if (found != null) return found;
            }
            return null;
        }

        private void pill(View button, boolean solid) {
            int ink = solid == night ? Color.BLACK : Color.WHITE;
            if (button.getClass().getName().equals(BUTTON)) {
                // It paints its own box: one that's see-through or white, cut to a pill.
                Object style = own(button, solid ? night ? "ALWAYS_WHITE" : "PRIMARY" : night ? "TRANSPARENT_ON_DARK_COLOR"
                        : "TRANSPARENT_ON_LIGHT_COLOR");
                android.view.ViewOutlineProvider outline = button.getOutlineProvider();
                boolean cut = button.getClipToOutline();
                undo.putIfAbsent(button, () -> {
                    if (style != null) style(button, style);
                    button.setOutlineProvider(outline);
                    button.setClipToOutline(cut);
                });
                if (button.getOutlineProvider() != ROUND) button.setOutlineProvider(ROUND);
                if (!button.getClipToOutline()) button.setClipToOutline(true);
                return;
            }
            if (!(button.getBackground() instanceof Pill) || ((Pill) button.getBackground()).solid != solid) {
                Drawable own = button.getBackground();
                List<Runnable> back = new ArrayList<>();
                back.add(() -> button.setBackground(own));
                ArrayDeque<View> pending = new ArrayDeque<>();
                pending.add(button);
                while (!pending.isEmpty()) {
                    View next = pending.poll();
                    if (next instanceof TextView) {
                        ColorStateList color = ((TextView) next).getTextColors();
                        back.add(() -> ((TextView) next).setTextColor(color));
                    }
                    for (int i = 0; next instanceof ViewGroup && i < ((ViewGroup) next).getChildCount(); i++) {
                        pending.add(((ViewGroup) next).getChildAt(i));
                    }
                }
                undo.putIfAbsent(button, () -> {
                    for (Runnable each : back) each.run();
                });
                button.setBackground(new Pill(solid, night, density));
            }
            ArrayDeque<View> pending = new ArrayDeque<>();
            pending.add(button);
            while (!pending.isEmpty()) {
                View next = pending.poll();
                if (next instanceof TextView && ((TextView) next).getCurrentTextColor() != ink) ((TextView) next).setTextColor(ink);
                for (int i = 0; next instanceof ViewGroup && i < ((ViewGroup) next).getChildCount(); i++) {
                    pending.add(((ViewGroup) next).getChildAt(i));
                }
            }
        }

        /** The cover starts at the screen's top and ends a little under the buttons. */
        private void place() {
            if (photo == null) return;
            View last = in(header, ACTIONS);
            if (last == null || last.getHeight() <= 0) last = row;
            int[] at = new int[2];
            root.getLocationInWindow(at);
            float start = content.getY() + (topBarOver() ? topBar.getHeight() : 0);
            photo.place(at[1] + start, topIn(last, appBar) + last.getHeight() + PAST_BUTTONS_DP * density);
            if (frost != null) frost.above(at[1]);
        }

        /** Whether the page runs under the top bar, as in the Profile tab, or starts under it, as on a pushed one. */
        private boolean topBarOver() {
            return content.getTop() < topBar.getTop() + topBar.getHeight() / 2;
        }

        // ---- the photo

        /**
         * Looks for the grid's first photo until two looks in a row found the same one, then makes it the cover. Until
         * then, or on a profile showing no posts, the profile picture stands in, blurred.
         */
        private void lookForPhoto() {
            try {
                appBar.removeCallbacks(lookAgain);
                if (photo == null || copying || settled || !appBar.isAttachedToWindow()) return;
                long now = android.os.SystemClock.uptimeMillis();
                if (now - lookedAt < SETTLED_MS - 20) {
                    lookLater();
                    return;
                }
                lookedAt = now;
                ImageView tile = firstTile();
                if (lookFrom == 0 || (tile != null && !sawTile)) lookFrom = now;
                sawTile |= tile != null;
                if (tile == null && avatarUsed) {
                    lookLater();
                    return;
                }
                ImageView from = tile != null ? tile : in(row, AVATAR) instanceof ImageView ? (ImageView) in(row, AVATAR) : null;
                if (from == null || from.getWidth() <= 0) return;
                copying = true;
                ProfileCoverPhoto.copy(from, SMALL, Math.round(SMALL * from.getHeight() / (float) from.getWidth()), small -> {
                    copying = false;
                    if (photo != null) looked(from, tile != null, small);
                });
            } catch (Throwable failure) {
                settled = true;
                HookStatus.threw(FamilyNames.CLEAN_LOOK, "profile cover photo", failure);
            }
        }

        private void lookLater() {
            if (android.os.SystemClock.uptimeMillis() - lookFrom < LOOK_MS) appBar.postDelayed(lookAgain, SETTLED_MS);
        }

        private void looked(ImageView from, boolean tile, @Nullable Bitmap small) {
            if (small == null) {
                if (++failures >= MOST_FAILURES) settled = true;
                else lookLater();
                return;
            }
            int[] pixels = new int[small.getWidth() * small.getHeight()];
            small.getPixels(pixels, 0, small.getWidth(), 0, 0, small.getWidth(), small.getHeight());
            boolean loaded = !ProfileCoverPhoto.flat(pixels);
            boolean same = last.length == pixels.length && PhotoGlow.difference(last, pixels) < pixels.length;
            last = pixels;
            if (!loaded || !same) {
                lookLater();
                return;
            }
            if (!tile) {
                if (!avatarUsed) {
                    avatarUsed = true;
                    int[] soft = pixels.clone();
                    for (int i = 0; i < 3; i++) PhotoGlow.blur(soft, small.getWidth(), small.getHeight(), 4);
                    photo.show(Bitmap.createBitmap(soft, small.getWidth(), small.getHeight(), Bitmap.Config.ARGB_8888));
                    appBar.invalidate();
                }
                lookLater();
                return;
            }
            settled = true;
            // As sharp as Instagram loaded it, which a wide screen shows.
            int wide = Math.max(LARGE, Math.min(LARGEST, from.getDrawable() == null ? 0 : from.getDrawable().getIntrinsicWidth()));
            ProfileCoverPhoto.copy(from, wide, Math.round(wide * from.getHeight() / (float) from.getWidth()), large -> {
                if (photo == null || large == null) return;
                photo.show(large);
                appBar.invalidate();
            });
        }

        /** The photo of the grid's first post, while the grid is at its top. */
        @Nullable private ImageView firstTile() {
            View pager = in(root, PAGER);
            if (!(pager instanceof ViewGroup)) return null;
            ViewGroup group = (ViewGroup) pager;
            for (int i = 0; i < group.getChildCount(); i++) {
                View list = group.getChildAt(i);
                if (list.getLeft() != 0 || !(list instanceof ViewGroup) || list.canScrollVertically(-1)) continue;
                View tile = in(list, TILE);
                return tile instanceof ImageView && tile.getWidth() > 0 ? (ImageView) tile : null;
            }
            return null;
        }

        // ---- the tabs

        /** Whether the grid was made taller. */
        private boolean tabs() {
            View tabs = in(appBar, TAB_LAYOUT);
            if (!(tabs instanceof ViewGroup)) return false;
            if (pill == null || pill.getParent() != root) {
                pill = new ProfileTabsPill(root.getContext(), (ViewGroup) tabs, night);
                FrameLayout.LayoutParams place = new FrameLayout.LayoutParams(ProfileTabsPill.wide(root.getWidth(), density),
                        Math.round(ProfileTabsPill.TALL_DP * density), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
                root.addView(pill, place);
                HookStatus.counted(FamilyNames.CLEAN_LOOK, "profile tabs floated");
            } else {
                pill.follow((ViewGroup) tabs);
            }
            // Where Instagram keeps its row under the bar the grid is shorter by it, and would end above the screen's.
            View pager = in(root, PAGER);
            if (pager == null || pager.getHeight() <= 0) return false;
            int tall = content.getHeight() - (topBarOver() ? topBar.getHeight() : 0);
            if (pager.getHeight() >= tall) return false;
            ViewGroup.LayoutParams size = pager.getLayoutParams();
            if (size.height == tall) return false;
            int own = size.height;
            undo.putIfAbsent("tall", () -> {
                size.height = own;
                pager.requestLayout();
            });
            size.height = tall;
            pager.requestLayout();
            return true;
        }

        private void dropPill() {
            if (pill == null) return;
            Runnable dock = undo.remove("dock");
            if (dock != null) dock.run();
            Runnable tall = undo.remove("tall");
            if (tall != null) tall.run();
            root.removeView(pill);
            pill = null;
        }

        /** Before a frame: the frost and the pill follow the page. */
        void frame() {
            if (!appBar.isAttachedToWindow() || !root.isShown()) return;
            float rest = topBarOver() ? topBar.getHeight() : 0f;
            if (frost != null) frost.show((rest - appBar.getTop()) / (FROST_DP * density));
            if (pill != null) dock();
            else if (frost != null) frost.melt(MELT_DP * density);
        }

        /**
         * As the tabs come up to the top bar the grid slides up under them and they turn into the pill, which stays
         * there whether Instagram keeps its own row under the bar or scrolls it away.
         */
        private void dock() {
            View tabs = in(appBar, TABS);
            View pager = in(root, PAGER);
            if (tabs == null || pager == null || tabs.getHeight() <= 0) return;
            float bar = Math.max(barEnd(), 0f);
            float top = topIn(tabs, root);
            float docked = docked(top, bar, tabs.getHeight());
            float left = Math.max(0f, Math.min(tabs.getHeight(), top + tabs.getHeight() - bar));
            float up = -docked * left;
            if (frost != null) frost.melt((MELT_DP + docked * (MELT_PILL_DP - MELT_DP)) * density);
            if (pager.getTranslationY() != up) {
                pager.setTranslationY(up);
                undo.putIfAbsent("dock", () -> {
                    pager.setTranslationY(0f);
                    tabs.setAlpha(1f);
                });
            }
            if (tabs.getAlpha() != 1f - docked) tabs.setAlpha(1f - docked);
            float middle = (tabs.getHeight() - pill.getHeight()) / 2f;
            pill.place(Math.max(bar + ProfileTabsPill.GAP_DP * density, top + middle), docked);
        }

        void takeOff() {
            appBar.removeCallbacks(lookAgain);
            List<Runnable> all = new ArrayList<>(undo.values());
            for (int i = all.size() - 1; i >= 0; i--) all.get(i).run();
            undo.clear();
            if (frost != null) frost.release();
            photo = null;
            frost = null;
            last = new int[0];
            settled = false;
            lookFrom = 0;
            lookedAt = 0;
            sawTile = false;
            failures = 0;
            avatarUsed = false;
            dropPill();
        }
    }

    /** Instagram's button, which paints its own box in one of its named styles. */
    static final String BUTTON = "com.instagram.igds.components.button.IgdsButton";
    private static final android.view.ViewOutlineProvider ROUND = new android.view.ViewOutlineProvider() {
        @Override public void getOutline(View view, android.graphics.Outline outline) {
            outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), view.getHeight() / 2f);
            outline.setAlpha(0f);
        }
    };

    /** Gives [button] the style named [wanted], and answers the one it had, or null when it has that already. */
    @Nullable private static Object own(View button, String wanted) {
        try {
            Object style = button.getClass().getMethod("getStyle").invoke(button);
            if (!(style instanceof Enum) || ((Enum<?>) style).name().equals(wanted)) return null;
            for (Object each : ((Enum<?>) style).getDeclaringClass().getEnumConstants()) {
                if (((Enum<?>) each).name().equals(wanted)) {
                    style(button, each);
                    return style;
                }
            }
        } catch (ReflectiveOperationException other) {
            HookStatus.threw(FamilyNames.CLEAN_LOOK, "profile button style", other);
        }
        return null;
    }

    private static void style(View button, Object style) {
        try {
            button.getClass().getMethod("setStyle", ((Enum<?>) style).getDeclaringClass()).invoke(button, style);
        } catch (ReflectiveOperationException other) {
            HookStatus.threw(FamilyNames.CLEAN_LOOK, "profile button style", other);
        }
    }

    /** A button's own shape here: round ends, solid or see-through. */
    private static final class Pill extends GradientDrawable {
        final boolean solid;

        Pill(boolean solid, boolean night, float density) {
            this.solid = solid;
            setCornerRadius(100 * density);
            if (solid) {
                setColor(night ? Color.WHITE : 0xff0c1014);
            } else {
                setColor(night ? 0x33ffffff : 0x1f000000);
                setStroke(Math.max(1, Math.round(density * 0.7f)), night ? 0x33ffffff : 0x14000000);
            }
        }
    }
}
