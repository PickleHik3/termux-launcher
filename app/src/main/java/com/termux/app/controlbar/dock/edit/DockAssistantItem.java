package com.termux.app.controlbar.dock.edit;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;

import java.util.List;

/** The Assistant's item, put on the Docks the user has over everything but the Assistant's own page (ADR 0105). */
public final class DockAssistantItem {
    private static final DockLayoutKind[] DOCKS = {DockLayoutKind.HOME, DockLayoutKind.TERMINAL, DockLayoutKind.LINUX_APPS};

    private DockAssistantItem() {}

    /** Whether one of them has it. */
    public static boolean isOn(@NonNull DockLayouts layouts) {
        for (DockLayoutKind each : DOCKS) if (layouts.of(each).holds(DockBlock.ASSISTANT)) return true;
        return false;
    }

    /** {@code layouts} with it on each of them that has room, beside what is there; the same where none has. */
    @NonNull
    public static DockLayouts with(@NonNull DockLayouts layouts) {
        DockLayouts out = layouts;
        for (DockLayoutKind each : DOCKS) if (!out.of(each).holds(DockBlock.ASSISTANT)) out = on(out, each);
        return out;
    }

    @NonNull
    private static DockLayouts on(@NonNull DockLayouts layouts, @NonNull DockLayoutKind kind) {
        List<DockRow> rows = layouts.of(kind).rows();
        // The Apps give up a cell only where no row has one to spare.
        for (boolean beside : new boolean[] {false, true}) {
            for (int i = 0; i < rows.size(); i++) {
                if (rows.get(i).isTop() || !rows.get(i).shows(false)) continue;
                DockEdit.Result made = beside ? DockEdit.addBesideApps(layouts, kind, i, 0, null, DockBlock.ASSISTANT)
                    : DockEdit.add(layouts, kind, i, 0, DockBlock.ASSISTANT);
                if (made.isOk()) return made.layouts();
            }
        }
        return layouts;
    }
}
