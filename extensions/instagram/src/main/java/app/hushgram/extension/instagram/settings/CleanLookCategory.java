/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.settings;

import static app.hushgram.extension.instagram.settings.HushgramPreferenceFragment.category;
import static app.hushgram.extension.instagram.settings.HushgramPreferenceFragment.toggle;

import android.content.Context;
import android.preference.PreferenceCategory;
import android.preference.PreferenceScreen;

import java.util.Set;

import app.hushgram.extension.shared.L10n;

/** Builds the Clean look category of HushGram settings: one switch per part of the look, and how strong its blur is. */
final class CleanLookCategory {
    private CleanLookCategory() { }

    static void add(PreferenceScreen screen, Context context, Set<PatchFamily> build) {
        if (!build.contains(PatchFamily.CLEAN_LOOK)) return;
        PreferenceCategory clean = category(screen, L10n.t("Clean look"), SettingsIcons.APPEARANCE,
                L10n.t("Puts photos and reels first and gets the buttons out of the way."));
        clean.addPreference(toggle(context, Settings.GLASS_FULL_BLUR, L10n.t("Full blur"),
                L10n.t("Every glass bar and button blurs in finer detail, in every frame. It uses more battery. Off, a "
                        + "lighter blur made for everyday use. Your phone's battery saver always picks the lighter one.")));
        clean.addPreference(toggle(context, Settings.CLEAN_CLEAR_GLASS, L10n.t("Clear glass"),
                L10n.t("The tab bar and the other glass bars let more of the photo through, with a rim that catches "
                        + "the light.")));
        clean.addPreference(toggle(context, Settings.CLEAN_HOME_POSTS, L10n.t("Photo-first posts"),
                L10n.t("In Home, a post's name, buttons and caption sit on the photo, and the next post starts right under "
                        + "it. Save moves to the post's three-dot menu, and Repost is left out.")));
        clean.addPreference(toggle(context, Settings.CLEAN_HOME_CARDS, L10n.t("Posts as cards"),
                L10n.t("Rounds the corners of each post in Home and leaves a gap before the next one. Works with "
                        + "Photo-first posts on.")));
        clean.addPreference(toggle(context, Settings.CLEAN_HOME_TOP, L10n.t("Photo behind the top of Home"),
                L10n.t("The first post's colors run on, softly blurred, behind the stories, the top bar and the clock. "
                        + "Nothing covers the photo. Works with Photo-first posts on.")));
        if (build.contains(PatchFamily.LONG_PRESS_ZOOM)) {
            clean.addPreference(toggle(context, Settings.CLEAN_HOME_PREVIEW, L10n.t("Hold a post to preview it"),
                    L10n.t("Hold a post in a feed to see only its photo or video, larger, with the feed blurred behind it. "
                            + "Let go and it's back in its place. It goes before the other long presses on a post. With "
                            + "Hold for 2x on feed videos on, hold the middle of a video.")));
        }
        clean.addPreference(toggle(context, Settings.CLEAN_REEL_BUTTONS, L10n.t("Glass behind the reel buttons"),
                L10n.t("Puts the buttons beside a reel in one glass capsule. Off, they're Instagram's own with nothing "
                        + "behind them, and they still fade with Reels clear themselves.")));
        clean.addPreference(toggle(context, Settings.CLEAN_REEL_NAME, L10n.t("Glass behind the name on reels"),
                L10n.t("Puts the name, the song and Follow on a reel in a small glass pill.")));
        clean.addPreference(toggle(context, Settings.CLEAN_REELS_TITLE, L10n.t("Big Reels title"),
                L10n.t("Makes the title of the Reels tab larger and starts it at the left edge. The Create button there "
                        + "gives way to it.")));
        clean.addPreference(toggle(context, Settings.CLEAN_REELS_FADE, L10n.t("Reels clear themselves"),
                L10n.t("Keep watching and the buttons fade away, then everything else but the progress line. Tap once "
                        + "and it all comes back. That tap doesn't pause the reel.")));
        if (build.contains(PatchFamily.REEL_BLUR_BARS)) {
            clean.addPreference(toggle(context, Settings.CLEAN_REELS_EDGES, L10n.t("Reels to the edges"),
                    L10n.t("Above and below a reel, behind the clock and the tab bar too, you see the reel itself, blurred, "
                            + "instead of black. Open Reels again after a change.")));
        }
        clean.addPreference(toggle(context, Settings.CLEAN_PROFILE_COVER, L10n.t("Cover photo on profiles"),
                L10n.t("A profile opens on its first post's photo, with a big name, the counts on one line and pill "
                        + "buttons. Only you see it.")));
        clean.addPreference(toggle(context, Settings.CLEAN_PROFILE_TABS, L10n.t("Floating profile tabs"),
                L10n.t("As you scroll a profile, its tabs stay under the top bar in a glass pill.")));
        clean.addPreference(toggle(context, Settings.CLEAN_CHATS, L10n.t("Simpler chats"),
                L10n.t("A chat's picture sits over the name in the middle, and the message box is a plain outline. With "
                        + "Glass in chats on, the box keeps its glass.")));
        if (build.contains(PatchFamily.GLASS_CHAT)) {
            clean.addPreference(toggle(context, Settings.CLEAN_CHAT_TOP, L10n.t("Frosted top in chats"),
                    L10n.t("As you scroll a chat, its messages blur up behind the top bar and the clock. It shows the next "
                            + "time you open a chat.")));
        }
    }
}
