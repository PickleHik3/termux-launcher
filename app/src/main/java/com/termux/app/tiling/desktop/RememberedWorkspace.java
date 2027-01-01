package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;

import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.TilingWorkspace;

/**
 * A Workspace kept in mind by who it is ({@link TilingWorkspace#uid}): its number changes as others come, go and move.
 * Once it has closed, the number it was last asked under stands in for it.
 */
final class RememberedWorkspace {
    private long mUid;
    private int mNumber;

    /** Keeps Workspace {@code number} in mind; none where there is none. */
    void set(@NonNull TilingStack stack, int number) {
        TilingWorkspace workspace = stack.workspace(number);
        mUid = workspace == null ? 0L : workspace.uid();
        mNumber = workspace == null ? 0 : number;
    }

    void forget() {
        mUid = 0L;
        mNumber = 0;
    }

    /** Its number now; where it has closed the last one this gave, which may be past the end; 0 for none in mind. */
    int number(@NonNull TilingStack stack) {
        int now = mUid == 0L ? 0 : stack.numberOfUid(mUid);
        if (now > 0) mNumber = now;
        return mNumber;
    }
}
