/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.feed;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import app.hushgram.extension.instagram.misc.PhoneLayout;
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
 * Photo-first posts (Clean look): a post in Home is its photo, with the name, the buttons and the caption on it
 * over a soft shade, and the next post starts right under it.
 *
 * <p>Instagram lays a post out as rows of Home's list: the name, the photo, then the buttons with the likes, the
 * caption and the time. A reel keeps its name on the video. This gives the name's and the buttons' rows no room of
 * their own, by a margin as tall as the row taken back, and moves each onto the photo it belongs to. They stay
 * Instagram's own views, so every tap does what it did. Within the buttons' row, Repost and Save make way, the
 * rest stand at the right before the three dots, the caption goes above the name and the time under it.
 *
 * <p>A row is told by what it's made of: {@link #kindOf} reads the ids Instagram gives what it shows, once it
 * shows, and remembers the row's own component class for the next one, which is known before it's laid out
 * ({@link #rootOf}). That way a post scrolling in never jumps. A post that isn't these rows, like an ad with a
 * button bar between, is left as Instagram lays it out.
 *
 * <p>With no room of their own the rows would come and go with the photo's far edge, so the list keeps rows laid
 * out a little past the screen while this is on ({@link #room}, called by Home's own layout manager).
 */
public final class PhotoPosts {
    static final String HOME_LIST = "MainFeedRecyclerView";
    static final String LITHO = "com.facebook.litho.LithoView";
    static final String NAME_ROW = "row_feed_profile_header";
    static final String NAME = "row_feed_photo_profile_name";
    static final String UNDER_NAME = "secondary_label";
    static final String AVATAR = "feed_header_avatar_tap_target";
    static final String MENU = "media_option_button";
    static final String BUTTONS = "row_feed_view_group_buttons";
    static final String LIKE = "row_feed_button_like";
    static final String COMMENT = "row_feed_button_comment";
    static final String SHARE = "row_feed_button_share";
    static final String SAVE = "row_feed_button_save";
    static final String REPOST = "reposts_ufi_icon";
    static final String[] PHOTOS = {"media_group", "carousel_video_media_group", "carousel_media_group"};
    static final String CAPTION = "IgTextLayoutView";
    /** The row holding the stories, and the empty one before it that keeps the list clear of the top bar. */
    static final String STORIES = "reels_tray_container";
    static final String GAP = "gap_binder_group";
    static final String TOP_BAR = "main_feed_action_bar";
    static final String TOP_LEFT = "action_bar_buttons_container_left";
    static final String TOP_RIGHT = "action_bar_buttons_container_right";
    static final String TOP_TITLE = "action_bar_title_view";
    static final String LOGO = "title_logo";
    static final String LOGO_ARROW = "logo_chevron";
    static final String PAGER = "ReboundViewPager";

    static final int BOTTOM_DP = 10;
    static final int GAP_DP = 8;
    /** How far over the name's row the frost starts, and over the caption the shade under it. */
    static final int FROST_ABOVE_DP = 14;
    static final int SHADE_ABOVE_DP = 10;
    /** The words' own room inside the name's view. */
    static final int NAME_PAD_DP = 8;
    static final int EDGE_DP = 16;
    static final int SHARE_GAP_DP = 6;
    /** Over how much a name or song too long for its room fades out. */
    static final int FADE_DP = 22;
    /** Posts as cards: how round a post's corners are, and how far apart two posts stand. */
    static final int CARD_DP = 28;
    static final int BETWEEN_DP = 10;
    /** The name's row over the photo, and the buttons' row over the name's: the upper one gets a tap first. */
    static final float NAME_Z = 1f;
    static final float BUTTONS_Z = 2f;
    /** A screen this wide both ways is a tablet's, where a post is kept narrow enough to see whole. */
    static final int TABLET_DP = 600;
    static final int WIDEST_DP = 640;
    /** How much of a tablet's height a post takes at most, clear of the bars, and the shape of the tallest one. */
    static final float TALLEST_SHARE = 0.8f;
    static final float TALLEST_SHAPE = 3 / 4f;
    /** The tallest an empty row between two posts is. */
    static final int SPACER_DP = 16;
    /** How tall what stands in the photo's bottom corners is at most: a sound button, a friend's repost. */
    static final int CORNER_DP = 110;
    /** The room between that and the words under it. */
    static final int CORNER_GAP_DP = 4;
    /** How soft the shadow round a caption is. */
    static final int CAPTION_SHADOW_DP = 5;
    /** How much of the list's width is kept laid out above and below the screen. */
    static final float ROOM_ABOVE = 1.9f;
    static final float ROOM_BELOW = 0.5f;

    enum Kind { NAME, PHOTO, BUTTONS, OTHER }

    private static final String PREFS = "hushgram_photo_posts";
    private static final ResourceIdCache ids = new ResourceIdCache();
    /** Each row component's class, by what it turned out to be. */
    private static final Map<String, Kind> learned = new HashMap<>();
    private static final Map<Activity, Member> members = new WeakHashMap<>();
    private static final Map<View, Listener> lists = new WeakHashMap<>();
    /** Rows left as Instagram lays them out, until they're used for another post. */
    private static final Map<View, Boolean> plain = new WeakHashMap<>();
    /** Everything moved, hidden or cut, so what isn't on a photo any more goes back. */
    private static final Map<View, Integer> touched = new WeakHashMap<>();
    private static int pass;
    /** Backgrounds taken off what lies over the first photo. */
    private static final Map<View, Drawable> cleared = new WeakHashMap<>();
    /** Captions shown without the name they start with: Instagram's own text, then ours. */
    private static final Map<View, android.text.Layout[]> captions = new WeakHashMap<>();
    /** Reels' names on screen, whose lines under them Instagram swaps for a new view between two layouts. */
    private static final List<Riding> riding = new ArrayList<>();
    private static int repeats;
    /** The first post's colors behind the stories, while they show. */
    @Nullable private static PhotoGlow glow;
    private static boolean registered;
    private static boolean loaded;

    private PhotoPosts() {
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
            HookStatus.threw(FamilyNames.CLEAN_LOOK, "photo posts start", failure);
        }
    }

    static boolean wanted() {
        return Utils.settingsReady() && !HushgramPause.isPaused() && Settings.CLEAN_HOME_POSTS.get();
    }

    /** Whether Home's first photo runs up behind the status bar, the top bar and the stories. */
    public static boolean behindTop() {
        return SettingsStatus.cleanLook() && Settings.CLEAN_HOME_TOP.get() && wanted();
    }

    /**
     * Injected last in Home's layout manager's own answer to how far past the screen it lays rows out, with the two
     * distances, before and after. They grow only while the switch is on. Never throws.
     */
    public static void room(int[] extra) {
        try {
            if (extra == null || extra.length < 2 || !wanted()) return;
            int wide = Utils.getContext().getResources().getDisplayMetrics().widthPixels;
            extra[0] = Math.max(extra[0], Math.round(wide * ROOM_ABOVE));
            extra[1] = Math.max(extra[1], Math.round(wide * ROOM_BELOW));
            HookStatus.counted(FamilyNames.CLEAN_LOOK, "Home's list asked to keep more rows");
        } catch (Throwable failure) {
            HookStatus.threw(FamilyNames.CLEAN_LOOK, "photo posts room", failure);
        }
    }

    private static final class Member implements ViewWatcher.Member {
        private int shape;

        @Override public boolean wanted() {
            return true;
        }

        @Override public boolean followsScrolls() {
            return PhotoPosts.wanted();
        }

        @Override public boolean preDraw(Activity owner, boolean laidOut) {
            try {
                if (!PhotoPosts.wanted()) {
                    if (!lists.isEmpty()) putAllBack();
                    return false;
                }
                int shape = ScreenShape.of(owner.getWindow().getDecorView());
                if (this.shape != shape) {
                    // Unfolded, turned or resized: each post is put together again from how Instagram lays it out.
                    if (this.shape != 0 && !lists.isEmpty()) putAllBack();
                    this.shape = shape;
                    laidOut = true;
                }
                if (!laidOut) {
                    for (Riding ride : riding) ride.follow();
                    frames();
                    return false;
                }
                boolean again = false;
                riding.clear();
                for (ViewGroup list : homeLists(owner.getWindow().getDecorView())) again |= look(list);
                // Laid out over and over without settling: shown as it is.
                repeats = again ? repeats + 1 : 0;
                return again && repeats < 4;
            } catch (Throwable failure) {
                HookStatus.threw(FamilyNames.CLEAN_LOOK, "photo posts", failure);
                return false;
            }
        }
    }

    private static final Map<View, java.lang.ref.WeakReference<ViewGroup>> found = new WeakHashMap<>();

    /** Home's list under [root], remembered while it stays there. */
    private static List<ViewGroup> homeLists(View root) {
        List<ViewGroup> all = new ArrayList<>(1);
        java.lang.ref.WeakReference<ViewGroup> kept = found.get(root);
        ViewGroup last = kept == null ? null : kept.get();
        if (last != null && last.isAttachedToWindow()) {
            if (last.isShown()) all.add(last);
            return all;
        }
        ArrayDeque<View> pending = new ArrayDeque<>();
        pending.add(root);
        for (int seen = 0; !pending.isEmpty() && seen < 600; seen++) {
            View view = pending.poll();
            if (!(view instanceof ViewGroup) || view.getVisibility() != View.VISIBLE) continue;
            if (view.getClass().getSimpleName().equals(HOME_LIST)) {
                found.put(root, new java.lang.ref.WeakReference<>((ViewGroup) view));
                all.add((ViewGroup) view);
                return all;
            }
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) pending.add(group.getChildAt(i));
        }
        return all;
    }

    // ---- telling the rows apart

    private static int id(View view, String name) {
        Context context = view.getContext();
        return ids.resolve(context.getResources(), Utils.resourcePackage(context), name, false);
    }

    @Nullable private static View in(View view, String name) {
        int id = id(view, name);
        return id == 0 ? null : view.findViewById(id);
    }

    /** What [row] shows, by the ids in it, or null while it shows nothing yet. */
    @Nullable static Kind kindOf(View row) {
        if (!(row instanceof ViewGroup) || ((ViewGroup) row).getChildCount() == 0) return null;
        for (String photo : PHOTOS) if (in(row, photo) != null) return Kind.PHOTO;
        if (((ViewGroup) row).getChildAt(0).getClass().getSimpleName().equals(PAGER)) return Kind.PHOTO;
        if (in(row, BUTTONS) != null) return Kind.BUTTONS;
        if (in(row, NAME_ROW) != null) return Kind.NAME;
        return Kind.OTHER;
    }

    @Nullable private static Method treeOf;
    @Nullable private static Field rootField;

    /** The class of the component [row] is made from, which it has as soon as it's bound, or null. */
    @Nullable static String rootOf(View row) {
        try {
            if (!row.getClass().getName().equals(LITHO)) return null;
            if (treeOf == null) treeOf = row.getClass().getMethod("getComponentTree");
            Object tree = treeOf.invoke(row);
            if (tree == null) return null;
            if (rootField == null) rootField = rootField(tree.getClass());
            Object root = rootField == null ? null : rootField.get(tree);
            return root == null ? null : root.getClass().getName();
        } catch (ReflectiveOperationException gone) {
            return null;
        }
    }

    /** The tree's root: the one field of its own whose type its empty component, a static, has too. */
    @Nullable static Field rootField(Class<?> tree) {
        for (Field empty : tree.getDeclaredFields()) {
            if (!Modifier.isStatic(empty.getModifiers()) || empty.getType().isPrimitive()
                    || empty.getType().getName().startsWith("java.") || empty.getType().getName().startsWith("android.")) {
                continue;
            }
            for (Field own : tree.getDeclaredFields()) {
                if (Modifier.isStatic(own.getModifiers()) || own.getType() != empty.getType()) continue;
                own.setAccessible(true);
                return own;
            }
        }
        return null;
    }

    private static SharedPreferences prefs() {
        return Utils.getContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The classes an earlier run of the same Instagram learned, so the first post doesn't jump either. */
    private static void load() {
        if (loaded) return;
        loaded = true;
        try {
            SharedPreferences prefs = prefs();
            String build = String.valueOf(Utils.getContext().getPackageManager()
                    .getPackageInfo(Utils.getContext().getPackageName(), 0).getLongVersionCode());
            if (!build.equals(prefs.getString("build", null))) {
                prefs.edit().clear().putString("build", build).apply();
                return;
            }
            for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
                for (Kind kind : Kind.values()) {
                    if (kind.name().equals(entry.getValue())) learned.put(entry.getKey(), kind);
                }
            }
        } catch (Exception unreadable) {
            HookStatus.threw(FamilyNames.CLEAN_LOOK, "photo posts rows", unreadable);
        }
    }

    private static void learn(View row, Kind kind) {
        String root = rootOf(row);
        if (root == null) return;
        Kind known = learned.get(root);
        if (known == kind) return;
        // A class two kinds of row share tells nothing.
        Kind kept = known == null ? kind : Kind.OTHER;
        if (known == Kind.OTHER) return;
        learned.put(root, kept);
        prefs().edit().putString(root, kept.name()).apply();
    }

    @Nullable private static Kind kind(View row) {
        Kind shown = kindOf(row);
        if (shown != null && shown != Kind.OTHER) {
            learn(row, shown);
            return shown;
        }
        String root = rootOf(row);
        Kind known = root == null ? null : learned.get(root);
        return known != null ? known : shown;
    }

    // ---- the room each row takes

    /** Hears each row as the list adds it, before it's measured: the moment its margin can change without a jump. */
    private static final class Listener implements ViewGroup.OnHierarchyChangeListener {
        @Override public void onChildViewAdded(View parent, View row) {
            try {
                plain.remove(row);
                letGo(row);
                if (!wanted()) return;
                // The stories' row keeps what it has: a pull down or a post before it changes nothing about it.
                if (in(row, STORIES) != null) return;
                Kind kind = kind(row);
                collapse((ViewGroup) parent, row, kind == null ? Kind.OTHER : kind);
            } catch (Throwable failure) {
                HookStatus.threw(FamilyNames.CLEAN_LOOK, "photo posts row", failure);
            }
        }

        @Override public void onChildViewRemoved(View parent, View row) {
            plain.remove(row);
            letGo(row);
            still(row);
        }
    }

    /** Takes back the room of a name's or buttons' [row], or gives any other row its own. Says whether it changed. */
    private static boolean collapse(ViewGroup list, View row, Kind kind) {
        int top = 0;
        int bottom = 0;
        int side = kind == Kind.OTHER ? 0 : side(list);
        boolean grown = false;
        if (kind == Kind.NAME || kind == Kind.BUTTONS) {
            grown = hold(row);
            Integer kept = held.get(row);
            int height = kept != null ? kept : row.isLayoutRequested() || row.getHeight() == 0 ? natural(list, row, side) : row.getHeight();
            if (kind == Kind.NAME) bottom = -height;
            else top = -height;
        } else if (kind == Kind.PHOTO) {
            bottom = between(row);
        }
        return margins(row, side, top, bottom) | grown;
    }

    /** Rows given the height of what they show, since they say they have none, and that height. */
    private static final Map<View, Integer> held = new WeakHashMap<>();

    /**
     * Gives [row] the height of what it shows when it has none itself. Instagram measures a row's buttons once and
     * can answer nothing at all from then on, with the buttons still there: they're drawn past the row's edges, and
     * none of them gets a tap. Follows what the row shows from then on. Answers whether the height changed.
     */
    static boolean hold(View row) {
        boolean empty = row.getWidth() == 0 || row.getHeight() == 0;
        if (!empty && !held.containsKey(row)) return false;
        int height = filledTo(row);
        ViewGroup.LayoutParams params = row.getLayoutParams();
        if (height <= 0 || params == null || params.height == height) return false;
        held.put(row, height);
        params.height = height;
        row.requestLayout();
        return true;
    }

    /** Lets [row] say its own height again. */
    static void letGo(View row) {
        if (held.remove(row) == null || row.getLayoutParams() == null) return;
        row.getLayoutParams().height = ViewGroup.LayoutParams.WRAP_CONTENT;
        row.requestLayout();
    }

    /** How far down [row] what's laid out in it reaches. */
    static int filledTo(View row) {
        int down = 0;
        for (int i = 0; row instanceof ViewGroup && i < ((ViewGroup) row).getChildCount(); i++) {
            View child = ((ViewGroup) row).getChildAt(i);
            if (child.getWidth() > 0 && child.getHeight() > 0) down = Math.max(down, child.getBottom());
        }
        return down;
    }

    /** The room at each side of a post in [list], none but on a tablet. */
    private static int side(View list) {
        // An open foldable fills its screen, which is what it's opened for.
        if (PhoneLayout.hinged()) return 0;
        android.content.res.Configuration screen = list.getResources().getConfiguration();
        return side(list.getWidth(), screen.screenWidthDp, screen.screenHeightDp, list.getResources().getDisplayMetrics().density);
    }

    /** {@link #side(View)} for a list [wide] pixels wide on a screen of these sizes. */
    static int side(int wide, int screenWideDp, int screenTallDp, float density) {
        if (Math.min(screenWideDp, screenTallDp) < TABLET_DP) return 0;
        float most = Math.min(WIDEST_DP, screenTallDp * TALLEST_SHARE * TALLEST_SHAPE) * density;
        return Math.max(0, Math.round((wide - most) / 2f));
    }

    private static boolean margins(View row, int side, int top, int bottom) {
        if (!(row.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) return false;
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) row.getLayoutParams();
        if (params.topMargin == top && params.bottomMargin == bottom && params.leftMargin == side
                && params.rightMargin == side) return false;
        params.leftMargin = side;
        params.rightMargin = side;
        params.topMargin = top;
        params.bottomMargin = bottom;
        return true;
    }

    private static int natural(ViewGroup list, View row, int side) {
        row.measure(View.MeasureSpec.makeMeasureSpec(list.getWidth() - list.getPaddingLeft() - list.getPaddingRight() - 2 * side,
                View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        return row.getMeasuredHeight();
    }

    // ---- the look

    /** Before a frame: puts each post on screen together. Answers whether rows have to be laid out again first. */
    static boolean look(ViewGroup list) {
        load();
        if (!lists.containsKey(list)) {
            Listener listener = new Listener();
            lists.put(list, listener);
            list.setOnHierarchyChangeListener(listener);
            list.setClipChildren(false);
        }
        pass++;
        boolean again = false;
        int count = list.getChildCount();
        glow = null;
        for (int i = 0; i < count; i++) {
            View row = list.getChildAt(i);
            if (in(row, STORIES) != null) {
                View next = i + 1 == count ? null : list.getChildAt(i + 1);
                Kind nextKind = next == null || plain.containsKey(next) ? null : kind(next);
                again |= margins(row, 0, 0, 0);
                View photo = nextKind == Kind.PHOTO ? next : nextKind == Kind.NAME && i + 2 < count ? list.getChildAt(i + 2) : null;
                if (!behindTop() || photo == null || kind(photo) != Kind.PHOTO) continue;
                View gap = i == 0 ? null : list.getChildAt(i - 1);
                if (gap == null || gap.getId() == View.NO_ID || gap.getId() != id(list, GAP)) {
                    // Scrolled so far that the row before is gone: it stays as it is.
                    if (row.getBackground() instanceof PhotoGlow) touched.put(row, pass);
                    continue;
                }
                clear(row, row.getWidth());
                if (!(row.getBackground() instanceof PhotoGlow)) row.setBackground(new PhotoGlow(row));
                if (!cleared.containsKey(row)) cleared.put(row, null);
                glow = (PhotoGlow) row.getBackground();
                glow.at(photo, gap.getHeight() + list.getPaddingTop(), night(row),
                        cards() ? Math.round(CARD_DP * row.getResources().getDisplayMetrics().density) : 0);
                continue;
            }
            Kind kind = plain.containsKey(row) ? Kind.OTHER : kind(row);
            if (kind == null) kind = Kind.OTHER;
            if (kind == Kind.PHOTO) {
                View before = i == 0 ? null : list.getChildAt(i - 1);
                View after = i + 1 == count ? null : list.getChildAt(i + 1);
                View name = before != null && kind(before) == Kind.NAME && !plain.containsKey(before) ? before : null;
                View buttons = after != null && kind(after) == Kind.BUTTONS && !plain.containsKey(after) ? after : null;
                // One Instagram shows other than as these rows keeps what's under it close.
                boolean ours = after == null || buttons != null;
                again |= margins(row, ours ? side(list) : 0, 0, ours ? between(row) : 0);
                if (name != null || in(row, NAME_ROW) != null) round(row);
                compose(row, name, buttons);
            } else if (kind == Kind.NAME) {
                View after = i + 1 == count ? null : list.getChildAt(i + 1);
                // The last row's photo isn't laid out yet: it waits, unseen, below the screen.
                if (after != null && kind(after) != Kind.PHOTO && kind(after) != null) {
                    plain.put(row, Boolean.TRUE);
                    kind = Kind.OTHER;
                }
                again |= collapse(list, row, kind);
            } else if (kind == Kind.BUTTONS) {
                View before = i == 0 ? null : list.getChildAt(i - 1);
                if (before != null && kind(before) != Kind.PHOTO && kind(before) != null) {
                    plain.put(row, Boolean.TRUE);
                    kind = Kind.OTHER;
                }
                again |= collapse(list, row, kind);
            } else {
                // The strip Instagram leaves between two posts.
                View before = i == 0 ? null : list.getChildAt(i - 1);
                boolean spacer = kindOf(row) == null && row.getHeight() > 0 && before != null && !plain.containsKey(before)
                        && kind(before) == Kind.BUTTONS
                        && row.getHeight() <= SPACER_DP * row.getResources().getDisplayMetrics().density;
                again |= margins(row, 0, 0, spacer ? -row.getHeight() : 0);
            }
        }
        if (behindTop()) topBar(list);
        clock(list);
        frames();
        // Whatever no post on screen claimed this time goes back to how Instagram drew it.
        for (View view : new ArrayList<>(touched.keySet())) {
            Integer when = view == null ? null : touched.get(view);
            if (when != null && when != pass) reset(view);
        }
        if (again) list.requestLayout();
        return again;
    }

    /** Puts [name] and [buttons], the rows around [photo], on it. */
    private static void compose(View photo, @Nullable View name, @Nullable View buttons) {
        float density = photo.getResources().getDisplayMetrics().density;
        int tall = photo.getHeight();
        int wide = photo.getWidth();
        if (tall <= 0 || wide <= 0) return;
        View embedded = name == null ? in(photo, NAME_ROW) : null;
        View header = name != null ? name : embedded;
        if (header == null) return;
        float bottom = tall - BOTTOM_DP * density;
        float headerTop = bottom - header.getHeight();
        boolean light = !night(photo);
        if (name != null) {
            move(name, 0f, photo.getTop() + headerTop - name.getTop());
            if (name.getTranslationZ() != NAME_Z) name.setTranslationZ(NAME_Z);
            if (light) {
                ink(in(name, NAME));
                ink(in(name, UNDER_NAME));
                ink(in(name, MENU));
            }
        } else {
            move(header, 0f, headerTop - header.getTop());
        }
        View menu = in(header, MENU);
        // Some accounts' posts have it, and the name, in one more view of its own.
        float right = menu != null && menu.getWidth() > 0 ? leftIn(menu, header) : wide - 12 * density;
        float wordsTop = headerTop;
        float buttonsLeft = right;
        if (buttons != null) {
            View row = in(buttons, BUTTONS);
            if (row != null && row.getHeight() > 0) {
                buttonsLeft = lineUp((ViewGroup) row, right);
                // The whole row moves, so the buttons stay where Instagram drew them in it and keep showing to the
                // last of the photo. What stands under them there is moved up from it.
                // Their own middle, since a carousel's row has its dots above them.
                float at = headerTop + header.getHeight() / 2f - middle((ViewGroup) row) - row.getTop();
                move(buttons, 0f, photo.getTop() + at - buttons.getTop());
                // The name's view is as wide as its row, only drawn shorter, so under it no button got its tap.
                if (buttons.getTranslationZ() != BUTTONS_Z) buttons.setTranslationZ(BUTTONS_Z);
                ((ViewGroup) buttons).setClipChildren(false);
                wordsTop = words((ViewGroup) buttons, row, at, header, headerTop, density);
                View dots = dots((ViewGroup) row);
                if (dots != null) {
                    wordsTop -= dots.getHeight() * 0.7f;
                    move(dots, 0f, wordsTop - at - row.getTop() - dots.getTop());
                    whiten(dots, light);
                }
                if (light) {
                    // Each on its own: one layer round them all would cut off the words and dots moved up out of it.
                    inkEach((ViewGroup) buttons, row);
                    inkEach((ViewGroup) row, dots);
                }
            }
        }
        // A Follow button beside the name gives way to the buttons; it's in the post's menu too.
        View named = in(header, NAME);
        if (header instanceof ViewGroup) {
            ViewGroup inside = header.getId() == id(header, NAME_ROW) ? (ViewGroup) header : (ViewGroup) in(header, NAME_ROW);
            for (int i = 0; inside != null && i < inside.getChildCount(); i++) {
                View child = inside.getChildAt(i);
                if (child != menu && child != named && child.getLeft() > wide / 2 && child.getRight() <= right + 1
                        && in(child, MENU) == null) hide(child);
            }
        }
        float end = buttonsLeft - GAP_DP * density;
        cut(named, end);
        cut(in(header, UNDER_NAME), end);
        if (embedded != null && embedded.getParent() instanceof ViewGroup) {
            Riding ride = new Riding((ViewGroup) embedded.getParent(), embedded, headerTop - header.getTop(), end);
            riding.add(ride);
            ride.follow();
            // A reel brings a shade of its own for its name, at the top.
            View own = ownShade((ViewGroup) photo, embedded, wide);
            if (own != null) hide(own);
        }
        cover(photo);
        corners((ViewGroup) photo, embedded, wordsTop - tall - CORNER_GAP_DP * density, tall, density, 0);
        View under = photo;
        if (embedded != null) {
            // Under the name, which the reel holds itself: over the video alone.
            under = ((ViewGroup) photo).getChildAt(0);
            if (under == embedded || under.getHeight() != tall) return;
        }
        shade(under, headerTop - FROST_ABOVE_DP * density, wordsTop - SHADE_ABOVE_DP * density);
    }

    /** Each video drawn bigger to cover its post. */
    private static final Map<View, Boolean> covering = new WeakHashMap<>();

    /**
     * A video smaller than its post is drawn as big as it takes to cover it, the way Instagram crops one itself. As
     * a phone unfolds, the one playing can stay as wide as the folded screen, with the list bare on both sides of it.
     */
    private static void cover(View photo) {
        ViewGroup frame = null;
        for (int i = 0; frame == null && i < 2; i++) {
            View media = in(photo, PHOTOS[i]);
            if (media instanceof ViewGroup) frame = (ViewGroup) media;
        }
        for (int i = 0; frame != null && i < frame.getChildCount(); i++) {
            View video = frame.getChildAt(i);
            if (!(video instanceof TextureView)) continue;
            float scale = covers(frame.getWidth(), frame.getHeight(), video.getWidth(), video.getHeight());
            if (scale == 1f && !covering.containsKey(video)) continue;
            if (scale == 1f) covering.remove(video);
            else covering.put(video, Boolean.TRUE);
            touched.put(video, pass);
            if (video.getScaleX() != scale) {
                video.setScaleX(scale);
                video.setScaleY(scale);
            }
        }
    }

    /** How much bigger a video [wide] by [tall] has to be to cover a post, 1 when it does or isn't laid out. */
    static float covers(int postWide, int postTall, int wide, int tall) {
        // A pixel or two is rounding.
        if (wide <= 0 || tall <= 0 || wide >= postWide - 2 && tall >= postTall - 2) return 1f;
        return Math.max(1f, Math.max(postWide / (float) wide, postTall / (float) tall));
    }

    /** What moves with a reel's name: the line under it, which Instagram keeps beside the name while it swaps it. */
    private static final class Riding {
        final java.lang.ref.WeakReference<ViewGroup> post;
        final java.lang.ref.WeakReference<View> header;
        final float by;
        final float end;

        Riding(ViewGroup post, View header, float by, float end) {
            this.post = new java.lang.ref.WeakReference<>(post);
            this.header = new java.lang.ref.WeakReference<>(header);
            this.by = by;
            this.end = end;
        }

        void follow() {
            ViewGroup post = this.post.get();
            if (post == null) return;
            int line = id(post, UNDER_NAME);
            // Instagram slides the line in from where it was on the screen, which takes the name's move back off it.
            View header = this.header.get();
            View words = header == null || line == 0 ? null : header.findViewById(line);
            for (View step = words; step != null && step != header; step = step.getParent() instanceof View ? (View) step.getParent() : null) {
                if (step.getTranslationY() != 0f) step.setTranslationY(0f);
            }
            if (words != null) cut(words, end);
            for (int i = 0; line != 0 && i < post.getChildCount(); i++) {
                View child = post.getChildAt(i);
                if (child.getId() != line) continue;
                move(child, 0f, by);
                cut(child, end);
            }
        }
    }

    public static boolean night(View view) {
        return (view.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    /** Black drawn white and white black, each color keeping its hue, so a liked post's heart stays red. */
    private static final float[] INK = {
            0.574f, -1.430f, -0.144f, 0, 255, -0.426f, -0.430f, -0.144f, 0, 255, -0.426f, -1.430f, 0.856f, 0, 255, 0, 0, 0, 1, 0};
    private static final Map<View, Boolean> inked = new WeakHashMap<>();

    /** Grey words on a photo, drawn lighter so they still read over a bright one. */
    private static void brighten(View view) {
        recolor(view, LIGHTER);
    }

    private static final float[] LIGHTER = {1.4f, 0, 0, 0, 0, 0, 1.4f, 0, 0, 0, 0, 0, 1.4f, 0, 0, 0, 0, 0, 1, 0};

    /** Draws [view] through [colors]. Instagram takes that off a view it uses again, so it's looked at each time. */
    private static void recolor(View view, float[] colors) {
        touched.put(view, pass);
        if (inked.put(view, Boolean.TRUE) != null && view.getLayerType() == View.LAYER_TYPE_HARDWARE) return;
        Paint paint = new Paint();
        paint.setColorFilter(new android.graphics.ColorMatrixColorFilter(colors));
        view.setLayerType(View.LAYER_TYPE_HARDWARE, paint);
    }

    /** Whether [view] holds a caption in this one's own layout, whose words are white already ({@link Turned}). */
    private static boolean turned(View view) {
        for (int i = 0; view instanceof ViewGroup && i < ((ViewGroup) view).getChildCount(); i++) {
            if (captions.containsKey(((ViewGroup) view).getChildAt(i))) return true;
        }
        return false;
    }

    /** Words in the color {@link #INK} would draw them in, with the emoji among them left as they are. */
    static final class Turned extends android.text.style.CharacterStyle {
        @Override public void updateDrawState(android.text.TextPaint paint) {
            paint.setColor(turn(paint.getColor()));
        }

        static int turn(int color) {
            int[] turned = new int[3];
            for (int i = 0; i < 3; i++) {
                float sum = INK[i * 5] * (color >> 16 & 255) + INK[i * 5 + 1] * (color >> 8 & 255)
                        + INK[i * 5 + 2] * (color & 255) + INK[i * 5 + 4];
                turned[i] = Math.max(0, Math.min(255, Math.round(sum)));
            }
            return color & 0xff000000 | turned[0] << 16 | turned[1] << 8 | turned[2];
        }
    }

    /** {@link #ink} for what [group] shows, but [not]. */
    private static void inkEach(ViewGroup group, @Nullable View not) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child == not || child.getVisibility() != View.VISIBLE) continue;
            if (!turned(child)) {
                ink(child);
            } else if (inked.remove(child) != null) {
                child.setLayerType(View.LAYER_TYPE_NONE, null);
            }
        }
    }

    /** In light mode Instagram writes in black, which the shade would swallow: [view] is drawn in white instead. */
    private static void ink(@Nullable View view) {
        if (view != null) recolor(view, INK);
    }

    /**
     * A carousel's dots in white, the one it's on solid and the rest see-through, since Instagram's blue and grey
     * are lost on a photo.
     */
    private static void whiten(View dots, boolean light) {
        recolor(dots, light ? DOTS_LIGHT : DOTS_DARK);
    }

    /** How much of a dot shows, by its color: the chosen one is blue, the rest dark grey, or light grey by day. */
    static final float[] DOTS_DARK = {0, 0, 0, 0, 255, 0, 0, 0, 0, 255, 0, 0, 0, 0, 255, 0, 0, 0.8f, 1, -204};
    static final float[] DOTS_LIGHT = {0, 0, 0, 0, 255, 0, 0, 0, 0, 255, 0, 0, 0, 0, 255, -0.6f, 0, 0, 1, 0};

    /** Where [view]'s left edge is in [above], one of the views it's in, as Instagram laid it out. */
    static float leftIn(View view, View above) {
        float left = 0f;
        for (View step = view; step != null && step != above; ) {
            left += step.getLeft();
            step = step.getParent() instanceof View ? (View) step.getParent() : null;
        }
        return left;
    }

    /** The dots under a carousel, which its row of buttons holds, or null. */
    @Nullable private static View dots(ViewGroup row) {
        for (int i = 0; i < row.getChildCount(); i++) {
            View child = row.getChildAt(i);
            if (child.getClass().getSimpleName().equals("CirclePageIndicator") && child.getHeight() > 0) return child;
        }
        return null;
    }

    /** How far down [row] the middle of its like button is. */
    private static float middle(ViewGroup row) {
        for (int i = 0; i < row.getChildCount(); i++) {
            View child = row.getChildAt(i);
            if (in(child, LIKE) != null) return child.getTop() + child.getHeight() / 2f;
        }
        return row.getHeight() / 2f;
    }

    /** Stands the like, comment and share buttons with their counts before [right]. Answers where they start. */
    private static float lineUp(ViewGroup row, float right) {
        List<View> kept = new ArrayList<>();
        boolean keep = true;
        List<View> children = new ArrayList<>();
        View dots = dots(row);
        for (int i = 0; i < row.getChildCount(); i++) if (row.getChildAt(i) != dots) children.add(row.getChildAt(i));
        children.sort((a, b) -> Integer.compare(a.getLeft(), b.getLeft()));
        for (View child : children) {
            if (in(child, SAVE) != null && !SettingsStatus.feedSave() && child.getVisibility() == View.VISIBLE) {
                // Without the Save in the post menu patch the button is the only way to save.
                kept.add(child);
                continue;
            }
            if (in(child, SAVE) != null || in(child, REPOST) != null) keep = false;
            else if (in(child, LIKE) != null) keep = true;
            else if (in(child, COMMENT) != null || in(child, SHARE) != null) {
                // Its count follows it, and only the likes keep theirs: a name needs the room.
                keep = false;
                if (child.getWidth() > 0 && child.getVisibility() == View.VISIBLE) kept.add(child);
                continue;
            }
            if (keep && child.getWidth() > 0 && child.getVisibility() == View.VISIBLE) kept.add(child);
            else if (!keep) hide(child);
        }
        // The share button has less room before it than the others.
        float gap = SHARE_GAP_DP * row.getResources().getDisplayMetrics().density;
        float width = 0f;
        for (View child : kept) width += child.getWidth() + (in(child, SHARE) != null ? gap : 0f);
        float at = right - width;
        for (View child : kept) {
            if (in(child, SHARE) != null) at += gap;
            move(child, at - child.getLeft(), 0f);
            at += child.getWidth();
        }
        return right - width;
    }

    /**
     * The words under the buttons: the caption goes above the name, the time under it when nothing's there, and
     * the rest make way. Answers how high on the photo they reach.
     */
    private static float words(ViewGroup buttons, View row, float at, View header, float headerTop, float density) {
        View caption = null;
        View time = null;
        View last = null;
        for (int i = 0; i < buttons.getChildCount(); i++) {
            View child = buttons.getChildAt(i);
            if (child == row || child.getHeight() <= 0) continue;
            if (caption == null && child instanceof ViewGroup && captionIn((ViewGroup) child)) caption = child;
            if (last == null || child.getTop() > last.getTop()) last = child;
        }
        if (last != null && last != caption && last.getClass().getSimpleName().equals("IgTextView")) time = last;
        View under = in(header, UNDER_NAME);
        View name = in(header, NAME);
        boolean room = under == null && name != null && name.getHeight() > header.getHeight() / 2;
        float top = headerTop;
        for (int i = 0; i < buttons.getChildCount(); i++) {
            View child = buttons.getChildAt(i);
            if (child == row) continue;
            if (child == caption) {
                float less = nameless((ViewGroup) child, name, buttons.getWidth() - child.getLeft());
                top = headerTop - child.getHeight() + less;
                move(child, 0f, top - at - child.getTop());
            } else if (child == time && room) {
                float left = leftIn(name, header) + (NAME_PAD_DP - 12) * density;
                move(child, left, headerTop + header.getHeight() * 0.52f - at - child.getTop());
                move(name, 0f, -header.getHeight() * 0.14f);
                if (night(child)) brighten(child);
            } else {
                hide(child);
            }
        }
        return top;
    }

    /**
     * Shows the caption in [row] without the name it starts with, since the name is right under it. Answers how much
     * shorter that made it. The words keep to [room]: Instagram can have laid them out as wide as the whole screen,
     * which on a tablet is past the post's side.
     */
    private static float nameless(ViewGroup row, @Nullable View name, int room) {
        try {
            View words = null;
            for (int i = 0; i < row.getChildCount(); i++) {
                if (row.getChildAt(i).getClass().getSimpleName().equals(CAPTION)) words = row.getChildAt(i);
            }
            if (words == null) return 0f;
            Field field = layoutField(words.getClass());
            if (field == null) return 0f;
            android.text.Layout shown = (android.text.Layout) field.get(words);
            android.text.Layout[] ours = captions.get(words);
            touched.put(words, pass);
            boolean own = ours != null && ours[1] == shown;
            android.text.Layout theirs = own ? ours[0] : shown;
            int width = theirs == null ? 0 : fits(theirs.getWidth(), room - words.getLeft());
            if (!own || shown.getWidth() != width) {
                android.text.Layout made = theirs == null ? null : withoutName(theirs, !night(words), width);
                if (made == null && theirs != null && width < theirs.getWidth()) made = again(theirs, theirs.getText(), width);
                if (made == null) {
                    captions.remove(words);
                    return 0f;
                }
                // The caption stands on the photo itself, over the frost: on a bright one it needs an edge of its own.
                made.getPaint().setShadowLayer(CAPTION_SHADOW_DP * words.getResources().getDisplayMetrics().density, 0f, 0f,
                        0xd9000000);
                ours = new android.text.Layout[]{theirs, made};
                captions.put(words, ours);
                field.set(words, made);
                // Narrower words can take a line more than they had.
                if (width < theirs.getWidth()) row.setClipChildren(false);
                words.invalidate();
            }
            return ours[0].getHeight() - ours[1].getHeight();
        } catch (ReflectiveOperationException closed) {
            return 0f;
        }
    }

    /** How wide words laid out [wide] get to be with [room] for them. */
    static int fits(int wide, int room) {
        return room > 0 ? Math.min(wide, room) : wide;
    }

    /** [text] laid out like [layout], [width] wide. */
    static android.text.Layout again(android.text.Layout layout, CharSequence text, int width) {
        return android.text.StaticLayout.Builder.obtain(text, 0, text.length(), new android.text.TextPaint(layout.getPaint()), width)
                .setLineSpacing(layout.getSpacingAdd(), layout.getSpacingMultiplier())
                .setAlignment(layout.getAlignment()).setIncludePad(false).build();
    }

    @Nullable private static Field captionField;

    @Nullable private static Field layoutField(Class<?> type) {
        if (captionField != null) return captionField;
        for (Field field : type.getDeclaredFields()) {
            if (field.getType() != android.text.Layout.class) continue;
            field.setAccessible(true);
            return captionField = field;
        }
        return null;
    }

    /** [layout] without its first word when that's a name with a span of its own, or null when it's all there is. */
    @Nullable static android.text.Layout withoutName(android.text.Layout layout) {
        return withoutName(layout, false, layout.getWidth());
    }

    /** {@link #withoutName(android.text.Layout)}, [width] wide and its words {@link Turned} with [turn]. */
    @Nullable static android.text.Layout withoutName(android.text.Layout layout, boolean turn, int width) {
        CharSequence text = layout.getText();
        int end = nameEnd(text);
        if (end <= 0 || !(text instanceof android.text.Spanned)) return null;
        // The name is styled as one, up to its end: a caption that only starts with a word isn't.
        boolean styled = false;
        for (Object span : ((android.text.Spanned) text).getSpans(0, end, Object.class)) {
            int from = ((android.text.Spanned) text).getSpanStart(span);
            int to = ((android.text.Spanned) text).getSpanEnd(span);
            if (from == 0 && to >= end - 1 && to <= end + 1) styled = true;
        }
        if (!styled) return null;
        int start = end;
        while (start < text.length() && Character.isWhitespace(text.charAt(start))) start++;
        if (start >= text.length()) return null;
        CharSequence rest = text.subSequence(start, text.length());
        if (turn) {
            // Last, so it turns what a hashtag's or a name's own color made of it.
            android.text.SpannableStringBuilder words = new android.text.SpannableStringBuilder(rest);
            words.setSpan(new Turned(), 0, words.length(), android.text.Spanned.SPAN_INCLUSIVE_INCLUSIVE);
            rest = words;
        }
        return again(layout, rest, width);
    }

    /** Where the account name [text] starts with ends, or 0 when its first word can't be one. */
    static int nameEnd(CharSequence text) {
        int at = 0;
        while (at < text.length()) {
            char letter = text.charAt(at);
            if (!(letter >= 'a' && letter <= 'z' || letter >= '0' && letter <= '9' || letter == '.' || letter == '_')) break;
            at++;
        }
        return at > 0 && at < text.length() && Character.isWhitespace(text.charAt(at)) ? at : 0;
    }

    /** Whether [row] is a caption: text across the post, not the likes beside their pictures or a comment. */
    private static boolean captionIn(ViewGroup row) {
        for (int i = 0; i < row.getChildCount(); i++) {
            View child = row.getChildAt(i);
            if (child.getClass().getSimpleName().equals(CAPTION) && child.getWidth() > row.getWidth() * 0.9f) {
                return true;
            }
        }
        return false;
    }

    /**
     * What stands in the photo's bottom corners, like the tagged people, sound and Use template buttons or a
     * carousel's dots, goes up [by], clear of the words. [group] starts at the photo's top.
     */
    private static void corners(ViewGroup group, @Nullable View header, float by, int tall, float density, int depth) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child == header || child.getVisibility() != View.VISIBLE || child.getHeight() <= 0) continue;
            if (child.getTop() == 0 && child.getHeight() >= tall - 2) {
                if (child instanceof ViewGroup && depth < 6) corners((ViewGroup) child, header, by, tall, density, depth + 1);
            } else if (child.getHeight() <= CORNER_DP * density && child.getBottom() >= Math.min(tall - 32 * density, tall + by)) {
                // The words would cover it: at the very bottom, or a friend's repost over the tagged people.
                move(child, 0f, by);
            }
        }
    }

    /** The view beside a reel's name that shades the video under it: as wide as the post, plain, at its top. */
    @Nullable private static View ownShade(ViewGroup photo, View header, int wide) {
        if (!(header.getParent() instanceof ViewGroup)) return null;
        ViewGroup parent = (ViewGroup) header.getParent();
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child == header || child.getWidth() != wide || child.getTop() != 0) continue;
            if (child.getHeight() < photo.getHeight() / 2 && child.getHeight() > header.getHeight()
                    && (!(child instanceof ViewGroup) || ((ViewGroup) child).getChildCount() == 0)) return child;
        }
        return null;
    }

    private static final Map<View, PhotoFrost> frosts = new WeakHashMap<>();

    private static void shade(View photo, float from, float shade) {
        PhotoFrost frost = frosts.get(photo);
        if (frost == null) {
            frost = new PhotoFrost(photo);
            frosts.put(photo, frost);
        }
        touched.put(photo, pass);
        frost.from(Math.max(0f, from), Math.max(0f, Math.min(from, shade)));
        if (photo.getForeground() != frost) photo.setForeground(frost);
    }

    private static void frames() {
        for (Map.Entry<View, PhotoFrost> entry : frosts.entrySet()) {
            View photo = entry.getKey();
            if (photo != null && photo.getForeground() == entry.getValue()) entry.getValue().frame();
        }
        if (glow != null) glow.frame();
    }

    // ---- posts as cards

    static boolean cards() {
        return Settings.CLEAN_HOME_CARDS.get();
    }

    /** The room between two posts, none unless they're cards. */
    private static int between(View row) {
        return cards() ? Math.round(BETWEEN_DP * row.getResources().getDisplayMetrics().density) : 0;
    }

    private static final Map<View, android.view.ViewOutlineProvider> rounded = new WeakHashMap<>();
    private static final android.view.ViewOutlineProvider CARD = new android.view.ViewOutlineProvider() {
        @Override public void getOutline(View view, android.graphics.Outline outline) {
            outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(),
                    CARD_DP * view.getResources().getDisplayMetrics().density);
            // Only cuts the corners: a card has no shadow of its own on Home's plain ground.
            outline.setAlpha(0f);
        }
    };

    private static void round(View photo) {
        if (!cards()) return;
        touched.put(photo, pass);
        if (photo.getOutlineProvider() == CARD && photo.getClipToOutline()) return;
        rounded.put(photo, photo.getOutlineProvider());
        photo.setOutlineProvider(CARD);
        photo.setClipToOutline(true);
    }

    // ---- the top bar over the photo

    /** The soft shade that keeps the top bar readable over the posts under it, fading out a little below it. */
    private static final class BarShade extends Drawable {
        static final float PAST = 1.25f;
        private final Paint paint = new Paint();
        private int tall;
        private int alpha;
        int base;

        /** [share] of it shows, 0 to 1. */
        void show(float share) {
            int alpha = Math.round(255 * Math.max(0f, Math.min(1f, share)));
            if (this.alpha == alpha) return;
            this.alpha = alpha;
            invalidateSelf();
        }

        @Override public void draw(@NonNull Canvas canvas) {
            Rect bounds = getBounds();
            if (bounds.height() <= 0 || alpha == 0) return;
            if (tall != bounds.height()) {
                tall = bounds.height();
                paint.setDither(true);
                paint.setShader(new LinearGradient(0, 0, 0, tall * PAST,
                        new int[]{0xf0000000 | base, 0xd9000000 | base, 0x80000000 | base, base},
                        new float[]{0f, 0.55f, 0.8f, 1f}, Shader.TileMode.CLAMP));
            }
            paint.setAlpha(alpha);
            canvas.drawRect(bounds.left, 0, bounds.right, tall * PAST, paint);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(@Nullable ColorFilter filter) { }
        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** The soft shade under the clock once posts run up behind it, where Home's own top bar has slid away. */
    private static final class ClockShade extends Drawable {
        static final float PAST = 1.6f;
        private final Paint paint = new Paint();
        private int tall;
        private int base = -1;
        private int alpha;

        void show(int tall, int base, float share) {
            int alpha = Math.round(255 * Math.max(0f, Math.min(1f, share)));
            if (this.tall == tall && this.base == base && this.alpha == alpha) return;
            if (this.tall != tall || this.base != base) {
                paint.setDither(true);
                paint.setShader(new LinearGradient(0, 0, 0, Math.max(1f, tall * PAST),
                        new int[]{0xa6000000 | base, 0x8c000000 | base, 0x40000000 | base, base},
                        new float[]{0f, 0.4f, 0.72f, 1f}, Shader.TileMode.CLAMP));
            }
            this.tall = tall;
            this.base = base;
            this.alpha = alpha;
            invalidateSelf();
        }

        @Override public void draw(@NonNull Canvas canvas) {
            if (tall <= 0 || alpha == 0) return;
            paint.setAlpha(alpha);
            canvas.drawRect(getBounds().left, 0, getBounds().right, tall * PAST, paint);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(@Nullable ColorFilter filter) { }
        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** Keeps the clock and the icons beside it readable over a bright post, in Home's list reaching up behind them. */
    private static void clock(ViewGroup list) {
        android.view.WindowInsets insets = list.getRootWindowInsets();
        int[] at = new int[2];
        list.getLocationInWindow(at);
        int tall = insets == null ? 0 : insets.getSystemWindowInsetTop() - at[1];
        Drawable now = list.getForeground();
        if (tall <= 0) {
            if (now instanceof ClockShade) list.setForeground(null);
            return;
        }
        if (now != null && !(now instanceof ClockShade)) return;
        if (now == null) list.setForeground(now = new ClockShade());
        View first = list.getChildAt(0);
        boolean gap = first != null && first.getId() != View.NO_ID && first.getId() == id(list, GAP);
        float moved = gap ? list.getPaddingTop() - first.getTop() : Float.MAX_VALUE;
        ((ClockShade) now).show(tall, night(list) ? 0 : 0xffffff, moved / (32 * list.getResources().getDisplayMetrics().density));
    }

    /** The name Instagram at the left edge, Create beside the heart, and nothing solid behind them. */
    private static void topBar(ViewGroup list) {
        View bar = in(list.getRootView(), TOP_BAR);
        if (bar == null || bar.getWidth() <= 0) return;
        float density = bar.getResources().getDisplayMetrics().density;
        // See-through top bar puts its own glass there.
        if (!Settings.SEE_THROUGH_HOME_TOP_BAR.get()) {
            if (bar.getParent() instanceof ViewGroup) {
                clear((View) bar.getParent(), bar.getWidth());
                ((ViewGroup) bar.getParent()).setClipChildren(false);
            }
            if (!(bar.getBackground() instanceof BarShade)) {
                if (!cleared.containsKey(bar)) cleared.put(bar, bar.getBackground());
                BarShade shade = new BarShade();
                shade.base = night(bar) ? 0 : 0xffffff;
                bar.setBackground(shade);
            }
            touched.put(bar, pass);
            // With the glow behind it the bar needs none of its own until the stories run under it.
            View first = list.getChildAt(0);
            boolean gap = first != null && first.getId() != View.NO_ID && first.getId() == id(list, GAP);
            float moved = gap ? list.getPaddingTop() - first.getTop() : Float.MAX_VALUE;
            ((BarShade) bar.getBackground()).show(moved / (32 * density));
        }
        View left = in(bar, TOP_LEFT);
        View right = in(bar, TOP_RIGHT);
        View title = in(bar, TOP_TITLE);
        View logo = in(bar, LOGO);
        View arrow = in(bar, LOGO_ARROW);
        if (left == null || right == null || title == null || logo == null || !logo.isShown() || right.getWidth() <= 0) return;
        move(left, right.getLeft() - left.getWidth() - left.getLeft(), 0f);
        float at = 0f;
        for (View step = logo; step != title && step.getParent() instanceof View; step = (View) step.getParent()) at += step.getLeft();
        move(title, EDGE_DP * density - at - title.getLeft(), 0f);
        if (arrow != null) hide(arrow);
    }

    /** Takes the backgrounds off [view] and what fills it, since a photo runs on under it. */
    private static void clear(View view, int wide) {
        ArrayDeque<View> pending = new ArrayDeque<>();
        pending.add(view);
        for (int seen = 0; !pending.isEmpty() && seen < 8; seen++) {
            View next = pending.poll();
            if (next.getWidth() < wide) continue;
            touched.put(next, pass);
            Drawable background = next.getBackground();
            if (background != null && !(background instanceof BarShade) && !(background instanceof PhotoGlow)) {
                cleared.put(next, background);
                next.setBackground(null);
            }
            if (next.getId() != View.NO_ID && next.getId() == id(next, TOP_BAR)) continue;
            for (int i = 0; next instanceof ViewGroup && i < ((ViewGroup) next).getChildCount(); i++) {
                pending.add(((ViewGroup) next).getChildAt(i));
            }
        }
    }

    // ---- moving and putting back

    private static void move(View view, float x, float y) {
        touched.put(view, pass);
        if (view.getTranslationX() != x) view.setTranslationX(x);
        if (view.getTranslationY() != y) view.setTranslationY(y);
    }

    private static void hide(View view) {
        touched.put(view, pass);
        if (view.getVisibility() == View.VISIBLE) view.setVisibility(View.INVISIBLE);
    }

    /** Ends [words] at [right] of its row, so a long name never runs under the buttons. */
    private static void cut(@Nullable View words, float right) {
        if (words == null || words.getWidth() <= 0) return;
        float left = 0f;
        for (View step = words; step != null && !(step.getClass().getName().equals(LITHO)); ) {
            left += step.getLeft();
            step = step.getParent() instanceof View ? (View) step.getParent() : null;
        }
        int keep = Math.max(0, Math.round(right - left));
        touched.put(words, pass);
        if (keep >= words.getWidth()) {
            if (words.getClipBounds() != null) words.setClipBounds(null);
            unfade(words);
            return;
        }
        Rect now = words.getClipBounds();
        if (now == null || now.right != keep) words.setClipBounds(new Rect(0, -words.getHeight(), keep, 2 * words.getHeight()));
        fade(words, keep);
    }

    private static final Map<View, Integer> faded = new WeakHashMap<>();

    /** The end of [words], [keep] along, melts away rather than stopping in the middle of a letter. */
    private static void fade(View words, int keep) {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S) return;
        Integer now = faded.put(words, keep);
        if (now != null && now == keep) return;
        float over = Math.min(keep, FADE_DP * words.getResources().getDisplayMetrics().density);
        LinearGradient gone = new LinearGradient(keep - over, 0, Math.max(keep, 1), 0, 0xff000000, 0, Shader.TileMode.CLAMP);
        words.setRenderEffect(android.graphics.RenderEffect.createBlendModeEffect(
                android.graphics.RenderEffect.createOffsetEffect(0f, 0f),
                android.graphics.RenderEffect.createShaderEffect(gone), android.graphics.BlendMode.DST_IN));
    }

    private static void unfade(View words) {
        if (faded.remove(words) != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            words.setRenderEffect(null);
        }
    }

    private static void reset(View view) {
        touched.remove(view);
        view.setTranslationX(0f);
        view.setTranslationY(0f);
        view.setTranslationZ(0f);
        if (covering.remove(view) != null) {
            view.setScaleX(1f);
            view.setScaleY(1f);
        }
        if (inked.remove(view) != null) view.setLayerType(View.LAYER_TYPE_NONE, null);
        if (cleared.containsKey(view)) {
            Drawable own = cleared.remove(view);
            if (view.getBackground() == null || view.getBackground() instanceof BarShade
                    || view.getBackground() instanceof PhotoGlow) view.setBackground(own);
        }
        android.text.Layout[] caption = captions.remove(view);
        if (caption != null) {
            try {
                Field field = layoutField(view.getClass());
                if (field != null && field.get(view) == caption[1]) {
                    field.set(view, caption[0]);
                    view.invalidate();
                }
            } catch (ReflectiveOperationException closed) {
                // Instagram sets it again with the next post.
            }
        }
        if (view.getVisibility() == View.INVISIBLE) view.setVisibility(View.VISIBLE);
        if (view.getClipBounds() != null) view.setClipBounds(null);
        unfade(view);
        if (view.getForeground() instanceof PhotoFrost) {
            ((PhotoFrost) view.getForeground()).another();
            view.setForeground(null);
        }
        if (rounded.containsKey(view)) {
            android.view.ViewOutlineProvider own = rounded.remove(view);
            if (view.getOutlineProvider() == CARD) {
                view.setClipToOutline(false);
                view.setOutlineProvider(own);
            }
        }
    }

    /** A row leaving the list is used again for another post: everything in it goes back first. */
    private static void still(View row) {
        for (View view : new ArrayList<>(touched.keySet())) {
            if (view == null) continue;
            for (View step = view; step != null; ) {
                if (step == row) {
                    reset(view);
                    break;
                }
                step = step.getParent() instanceof View ? (View) step.getParent() : null;
            }
        }
    }

    private static void putAllBack() {
        for (View view : new ArrayList<>(touched.keySet())) if (view != null) reset(view);
        touched.clear();
        for (View row : new ArrayList<>(held.keySet())) if (row != null) letGo(row);
        for (View list : new ArrayList<>(lists.keySet())) {
            if (!(list instanceof ViewGroup)) continue;
            ViewGroup group = (ViewGroup) list;
            group.setOnHierarchyChangeListener(null);
            if (group.getForeground() instanceof ClockShade) group.setForeground(null);
            boolean changed = false;
            for (int i = 0; i < group.getChildCount(); i++) changed |= margins(group.getChildAt(i), 0, 0, 0);
            if (changed) group.requestLayout();
        }
        lists.clear();
        plain.clear();
        riding.clear();
        glow = null;
    }
}
