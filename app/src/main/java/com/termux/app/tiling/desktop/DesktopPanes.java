package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.PanePlacementPolicy;
import com.termux.app.terminal.PaneRequest;
import com.termux.app.terminal.TrmxPanes;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingPane;
import com.termux.app.tiling.Windows;
import com.termux.terminal.TerminalSession;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** The tiling desktop as the local API reads and drives it. */
public final class DesktopPanes implements TrmxPanes {

    @NonNull private final TilingDesktop desktop;
    /** The user was taken somewhere: what lies over the desktop goes. */
    @NonNull private final Runnable wentThere;
    /** Whether the Assistant's page is the wall's, which the desktop takes for the Home page beside it. */
    @NonNull private final BooleanSupplier assistantPage;

    public DesktopPanes(@NonNull TilingDesktop desktop, @NonNull BooleanSupplier assistantPage,
                        @NonNull Runnable wentThere) {
        this.desktop = desktop;
        this.assistantPage = assistantPage;
        this.wentThere = wentThere;
    }

    @NonNull
    @Override
    public List<Window> windows() {
        List<Window> out = new ArrayList<>();
        long focused = desktop.focusedPaneId();
        int[] room = desktop.windowCells();
        Set<Long> told = new HashSet<>();
        for (int number = 1; number <= desktop.workspaceCount(); number++) {
            for (Windows.Shape shape : desktop.windowsIn(number)) {
                List<Pane> panes = new ArrayList<>();
                for (int i = 0; i < shape.ids.length; i++) {
                    int[] at = PanePlacementPolicy.cellGeometry(
                        new float[] {shape.panes[i * 4], shape.panes[i * 4 + 1], shape.panes[i * 4 + 2], shape.panes[i * 4 + 3]},
                        room[0], room[1]);
                    // A tab behind stands where the one that shows does.
                    for (long id : desktop.tabsOf(shape.ids[i])) add(panes, id, focused, at);
                }
                for (Pane pane : panes) told.add(pane.id);
                if (!panes.isEmpty()) out.add(window(Place.workspace(number), shape.name, shape.lead, panes));
            }
            for (TilingPane pane : desktop.workspacePanes(number)) {
                if (!told.contains(pane.id())) alone(out, pane, focused);
            }
        }
        for (TilingPane pane : desktop.panes()) {
            Place place = desktop.placeOfPane(pane.id());
            if (place != null && place.isHome()) alone(out, pane, focused);
        }
        return out;
    }

    /** A pane no window holds: a Float, or a minimised one. */
    private void alone(@NonNull List<Window> out, @NonNull TilingPane pane, long focused) {
        Place place = desktop.placeOfPane(pane.id());
        List<Pane> one = new ArrayList<>();
        add(one, pane.id(), focused, null);
        if (place != null && !one.isEmpty()) out.add(window(place, null, pane.id(), one));
    }

    private void add(@NonNull List<Pane> out, long id, long focused, @Nullable int[] at) {
        TilingPane pane = null;
        for (TilingPane each : desktop.panes()) if (each.id() == id) pane = each;
        if (pane == null) return;
        out.add(new Pane(id, desktop.paneName(id), pane.kind().name().toLowerCase(Locale.ROOT), id == focused,
            pane.isFloat(), desktop.paneOnView(id) && (pane.isPinned() || !onAssistant()), desktop.paneShell(id), at));
    }

    @NonNull
    private Window window(@NonNull Place place, @Nullable String name, long lead, @NonNull List<Pane> panes) {
        int shown = place.isHome() ? 0 : desktop.shownNumber(place.workspaceNumber());
        return new Window(shown, placeName(place), name != null ? name : desktop.paneName(lead), lead,
            Collections.unmodifiableList(panes));
    }

    /** Whether the Assistant's page is in front: a Workspace lies over the wall, whichever page that shows. */
    private boolean onAssistant() {
        return desktop.front().isHome() && assistantPage.getAsBoolean();
    }

    /** {@code place} as the user reads it: the Display place takes no number. */
    @NonNull
    private String placeName(@NonNull Place place) {
        if (place.isHome()) return place.toString();
        int shown = desktop.shownNumber(place.workspaceNumber());
        return shown == 0 ? "Display" : "Workspace " + shown;
    }

    @NonNull
    @Override
    public List<Workspace> workspaces() {
        List<Workspace> out = new ArrayList<>();
        Place front = desktop.front();
        for (int number = 1; number <= desktop.lastLevel(); number++) {
            int shown = desktop.shownNumber(number);
            if (shown == 0) continue;
            out.add(new Workspace(desktop.uidOf(number), shown, desktop.workspaceName(number),
                !front.isHome() && front.workspaceNumber() == number));
        }
        return out;
    }

    @NonNull
    @Override
    public String front() {
        return onAssistant() ? "Assistant" : placeName(desktop.front());
    }

    @Nullable
    @Override
    public TerminalSession open(@NonNull PaneRequest request) {
        TerminalSession opened = desktop.open(request);
        if (opened != null && request.focus) wentThere.run();
        return opened;
    }

    @Override
    public boolean focus(long pane) {
        if (!desktop.focusPane(pane)) return false;
        wentThere.run();
        return true;
    }

    @Override
    public boolean close(long pane) {
        return desktop.closeShellPaneNow(pane);
    }

    @NonNull
    @Override
    public Sized size(long pane, float share, int columns, int rows) {
        switch (desktop.sizePane(pane, share, columns, rows)) {
            case DONE: return Sized.DONE;
            case ALONE: return Sized.ALONE;
            default: return Sized.NOT_TILED;
        }
    }

    @Override
    public boolean goTo(long workspace) {
        int number = desktop.numberOf(workspace);
        if (number == 0 || !desktop.goToLevel(number)) return false;
        wentThere.run();
        return true;
    }

    @Override
    public boolean rename(long workspace, @Nullable String name) {
        int number = desktop.numberOf(workspace);
        return number != 0 && desktop.renameWorkspace(number, name);
    }
}
