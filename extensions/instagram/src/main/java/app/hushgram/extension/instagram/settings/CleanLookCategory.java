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
        clean.addPreference(toggle(context, Settings.CLEAN_REEL_BUTTONS, L10n.t("Glass buttons on reels"),
                L10n.t("Puts the buttons beside a reel in one glass capsule, and the name in a small glass pill.")));
        clean.addPreference(toggle(context, Settings.CLEAN_REELS_FADE, L10n.t("Reels clear themselves"),
                L10n.t("Keep watching and the buttons fade away, then everything else but the progress line. Tap once "
                        + "and it all comes back. That tap doesn't pause the reel.")));
    }
}
