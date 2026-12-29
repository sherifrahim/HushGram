/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.morphe.patches.instagram.misc.cleanlook

import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patches.instagram.misc.extension.enableStatus
import app.morphe.patches.instagram.misc.extension.instagramExtensionPatch
import app.morphe.patches.instagram.misc.extension.requireStatusMethod
import app.morphe.patches.instagram.misc.settings.settingsPatch
import app.morphe.patches.shared.compat.AppCompatibilities

/**
 * A photo-first look: glass buttons on reels, and reels whose controls fade away while they play. See ReelGlass
 * and BurnInGuard in the extension.
 *
 * Writes no hook of its own: the application-start hook the settings patch already writes starts watchers that
 * find the views by the names Instagram gives them. This patch switches the status method on, so the settings
 * screen offers its switches and the extension acts.
 */
@Suppress("unused")
val cleanLookPatch = bytecodePatch(
    name = "Clean look",
    description = "Puts reels first. A reel's buttons sit in one glass capsule and its name in a small glass pill, " +
        "and while you keep watching everything but the progress line fades away until you tap. Full blur picks " +
        "between a richer blur and a lighter everyday one that uses less battery. Each has its own switch. Starts " +
        "off. Turn them on in HushGram settings > Clean look.",
) {
    category("Interface")
    dependsOn(settingsPatch, instagramExtensionPatch)
    compatibleWith(*AppCompatibilities.instagram())

    execute {
        requireStatusMethod("cleanLook")
        enableStatus("cleanLook")
    }
}
