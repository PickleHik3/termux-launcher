package com.termux.app.page;

import androidx.annotation.NonNull;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * What the user sees: a Workspace, or the page of Home's row the wall stands on. The one place that puts the two
 * together, as the wall knows nothing of the Workspaces and stays on its page behind them: Home when they were
 * reached from Home, the Assistant's page when they were reached from there. So the wall's page alone never says
 * what is in front; {@link #behind} asks for it by name.
 *
 * <p>It keeps nothing: the wall and the tiling stack are read at each ask. Main thread only.
 */
public final class InFront {

    @NonNull private final Supplier<PageKind> mWall;
    @NonNull private final BooleanSupplier mWorkspace;

    /** {@code wall}: the page the wall has committed to; {@code workspace}: whether a Workspace stands over it. */
    public InFront(@NonNull Supplier<PageKind> wall, @NonNull BooleanSupplier workspace) {
        mWall = wall;
        mWorkspace = workspace;
    }

    /** Whether a Workspace is in front. */
    public boolean workspace() {
        return mWorkspace.getAsBoolean();
    }

    /** Whether one of Home's own pages is in front: no Workspace over it, and not the Assistant's page. */
    public boolean homePage() {
        return shows(PageKind.HOME);
    }

    /** Whether the Assistant's page is in front, with no Workspace over it. */
    public boolean assistant() {
        return shows(PageKind.ASSISTANT);
    }

    private boolean shows(@NonNull PageKind page) {
        return !workspace() && behind() == page;
    }

    /** The page the wall stands on, in front or behind a Workspace: where leaving the Workspace for Home's row leads. */
    @NonNull
    public PageKind behind() {
        return mWall.get();
    }
}
