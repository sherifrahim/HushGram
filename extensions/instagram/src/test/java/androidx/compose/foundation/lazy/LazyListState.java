/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package androidx.compose.foundation.lazy;

/** Compose's scroll state as Instagram's build has it: its own name kept, its yes or no methods renamed. */
public final class LazyListState {
    public boolean forward;
    public boolean back;
    public boolean moving;

    public boolean BKz() {
        return back;
    }

    public boolean BL0() {
        return forward;
    }

    public boolean Eaf() {
        return moving;
    }

    public int A01() {
        return 0;
    }
}
