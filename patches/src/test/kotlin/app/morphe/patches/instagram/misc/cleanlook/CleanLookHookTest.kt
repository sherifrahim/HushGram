/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.morphe.patches.instagram.misc.cleanlook

import app.morphe.ExtensionDex
import app.morphe.patcher.patch.PatchException
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction10x
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CleanLookHookTest {
    @Test
    fun theHookIsInTheExtension() {
        val declared = ExtensionDex.classDef(PHOTO_POSTS_ROOM.substringBefore("->")).methods
            .filter { AccessFlags.PUBLIC.isSet(it.accessFlags) && AccessFlags.STATIC.isSet(it.accessFlags) }
            .map { "${it.name}(${it.parameterTypes.joinToString("")})${it.returnType}" }
        assertTrue("$PHOTO_POSTS_ROOM is not in the extension: $declared", PHOTO_POSTS_ROOM.substringAfter("->") in declared)
    }

    @Test
    fun theRoomIsTheMethodFillingTwoInts() {
        val found = findExtraRoom(layout(method("A2K", "LX/00qX;", "[I"), method("A00", "I", "[I"), method("A01", "LX/00qX;", "I")))
        assertEquals("A2K", found.name)
    }

    @Test
    fun aLayoutWithNoneOrTwoFailsThePatch() {
        assertThrows(PatchException::class.java) { findExtraRoom(layout(method("A01", "LX/00qX;", "I"))) }
        assertThrows(PatchException::class.java) {
            findExtraRoom(layout(method("A2K", "LX/00qX;", "[I"), method("A2L", "LX/00qY;", "[I")))
        }
    }

    private fun layout(vararg methods: ImmutableMethod) = ImmutableClassDef(
        HOME_LAYOUT, AccessFlags.PUBLIC.value, "Ljava/lang/Object;", null, null, null, null, methods.toList(),
    )

    private fun method(name: String, vararg parameters: String) = ImmutableMethod(
        HOME_LAYOUT, name, parameters.map { ImmutableMethodParameter(it, null, null) }, "V",
        AccessFlags.PUBLIC.value or AccessFlags.FINAL.value, null, null,
        ImmutableMethodImplementation(4, listOf(ImmutableInstruction10x(Opcode.RETURN_VOID)), null, null),
    )
}
