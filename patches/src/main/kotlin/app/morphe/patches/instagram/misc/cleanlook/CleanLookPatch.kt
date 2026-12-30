/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.morphe.patches.instagram.misc.cleanlook

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patches.instagram.misc.extension.EXTENSION_PACKAGE
import app.morphe.patches.instagram.misc.extension.enableStatus
import app.morphe.patches.instagram.misc.extension.instagramExtensionPatch
import app.morphe.patches.instagram.misc.extension.requireStatusMethod
import app.morphe.patches.instagram.misc.settings.settingsPatch
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.util.addInstructionsAtControlFlowLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method

private const val PATCH = "Clean look"
internal const val HOME_LAYOUT = "Lcom/instagram/mainfeed/fragment/layoutmanager/MainFeedLinearLayoutManager;"
internal const val PHOTO_POSTS_ROOM = "$EXTENSION_PACKAGE/feed/PhotoPosts;->room([I)V"

private fun refuse(detail: String): Nothing = throw PatchException("$PATCH: $detail")

/**
 * Home's layout manager's own calculateExtraLayoutSpace(State, int[]): its one method taking an object and an int
 * array and returning nothing.
 */
internal fun findExtraRoom(layout: ClassDef): Method {
    val found = layout.methods.filter { method ->
        val parameters = method.parameterTypes.map(CharSequence::toString)
        !AccessFlags.STATIC.isSet(method.accessFlags) && method.returnType == "V" && parameters.size == 2 &&
            parameters[0].startsWith("L") && parameters[1] == "[I" && method.implementation != null
    }
    return found.singleOrNull() ?: refuse("expected one method of $HOME_LAYOUT filling two ints, found ${found.size}")
}

/**
 * A photo-first look: posts in Home with their name and buttons on the photo, glass buttons on reels, and reels
 * whose controls fade away while they play. See PhotoPosts, ReelGlass and BurnInGuard in the extension.
 *
 * One hook: where Home's layout manager answers how far past the screen it lays rows out, last thing, the
 * extension raises both distances while Photo-first posts is on. The rest need none: the application-start hook the settings patch already writes starts watchers that find the views by the
 * names Instagram gives them. The hook's place is found before anything changes.
 */
@Suppress("unused")
val cleanLookPatch = bytecodePatch(
    name = "Clean look",
    description = "Puts photos and reels first. A post's name, buttons and caption sit on its photo in Home. A reel's " +
        "buttons and name can sit in glass, and while you keep watching everything but the progress line fades away " +
        "until you tap. Full blur picks between a richer blur and a lighter everyday one that uses less battery. " +
        "Each has its own switch. Starts off. Turn them on in ModernInsta settings > Clean look.",
) {
    category("Interface")
    dependsOn(settingsPatch, instagramExtensionPatch)
    compatibleWith(*AppCompatibilities.instagram())

    execute {
        requireStatusMethod("cleanLook")
        val room = findExtraRoom(classDefBy(HOME_LAYOUT))
        val method = mutableClassDefBy(HOME_LAYOUT).methods.single {
            it.name == room.name && it.parameterTypes.map(CharSequence::toString) ==
                room.parameterTypes.map(CharSequence::toString) && it.returnType == room.returnType
        }
        val returns = method.implementation!!.instructions.withIndex().filter { it.value.opcode == Opcode.RETURN_VOID }
        if (returns.isEmpty()) refuse("Home's room method never returns")
        returns.reversed().forEach { (at, _) ->
            method.addInstructionsAtControlFlowLabel(at, "invoke-static { p2 }, $PHOTO_POSTS_ROOM")
        }
        enableStatus("cleanLook")
    }
}
