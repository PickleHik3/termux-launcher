package com.termux.app.terminal.find;

import android.graphics.Typeface;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.ClipboardText;
import com.termux.app.terminal.inappkeyboard.TerminalKeyEventHandler;
import com.termux.terminal.ClipboardCleanup;
import com.termux.terminal.TerminalContent;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalFindOverlay;
import com.termux.view.TerminalView;

import java.util.ArrayList;
import java.util.List;

/**
 * Runs scrollback search as a strip in the Dock's place with the matches lit in the transcript itself.
 *
 * <p>Search used to open on the sheet plane: a full-screen blurred backdrop with a list of snippets
 * on it, which took the transcript away from the reader at the exact moment they were trying to
 * read it. Here the terminal stays where it is, every hit is highlighted in place, and the strip
 * costs one text line at the bottom. Once a query is committed the session is vim's normal mode
 * over the transcript — n/N between matches, motions, charwise, linewise and block selection, and a
 * yank that ends the session with the text on the clipboard.</p>
 *
 * <p>The strip never takes focus, so the terminal keeps its {@code InputConnection} and no system
 * IME is summoned. Where there is no keyboard at all to type into, the host falls back to the
 * compact sheet surface instead.</p>
 */
public final class TerminalFindCoordinator implements TerminalFindController.Host {

    /** How much transcript to keep around the current match when scrolling it into view. */
    private static final int REVEAL_MARGIN_ROWS = 2;
    private static final long ENTER_DURATION_MS = 160L;
    private static final long EXIT_DURATION_MS = 100L;

    public interface Host {
        /** The container the strip is added to, or null before layout. */
        @Nullable ViewGroup findBarHost();

        /** The pane being searched, or null when there is none. */
        @Nullable TerminalView terminalView();

        /**
         * The strip opens, {@code heightPx} tall: the Dock steps aside for it, and {@code strip}
         * stands in its place wearing the glass of the launcher's own search.
         */
        void placeBar(@NonNull ViewGroup strip, int heightPx);

        /** The search ended: the Dock comes back. The strip may still be fading out. */
        void giveBackDock();

        /** The strip is gone: its glass is let go. */
        void releaseBar(@NonNull ViewGroup strip);

        /** Query, dim and caret colours, in that order. */
        @NonNull int[] barColors();

        /**
         * Make a keyboard available for typing into the strip, and report whether one is. False
         * sends the session to {@link #showFallbackSearch()}.
         */
        boolean ensureTypingKeyboard();

        /** Installs (or with null restores) the in-app keyboard's interceptor slot. */
        void installFindInterceptor(@Nullable TerminalKeyEventHandler.KeyValueInterceptor interceptor);

        /** The compact sheet search, for when no keyboard can be raised to type into the strip. */
        void showFallbackSearch();

        void copyToClipboard(@NonNull String text);

        /** Told what was yanked, so the host can say so however it says things. */
        void onYanked(@NonNull String text);

        /**
         * The legend for the mode the session is in, or {@code null} once it is over. A session
         * changes what every key means twice — typing a query, then vim over the transcript — and
         * the strip has room for three words about it.
         */
        void showModeHint(@Nullable com.termux.app.terminal.TerminalModeHintCard.Mode mode);

        boolean isReducedMotionEnabled();
    }

    @NonNull private final Host host;
    @NonNull private final TerminalFindController controller;
    @NonNull private final TerminalFindOverlay overlay = new TerminalFindOverlay();
    @Nullable private TerminalFindBarView bar;
    /** A Home exit is ending the search: the strip goes at once rather than fading itself. */
    private boolean instantHide;
    @Nullable private TerminalView pane;
    /** The size the pane had when its rows were last asked for. */
    private int readRows, readColumns;

    public TerminalFindCoordinator(@NonNull Host host, @NonNull ClipboardText clipboardSource) {
        this.host = host;
        this.controller = new TerminalFindController(clipboardSource);
    }

    public boolean isActive() {
        return controller.isActive();
    }

    /** Opens a session on the given pane, or falls back when there is nothing to type with. */
    public boolean begin(@Nullable TerminalView terminalView) {
        if (terminalView == null || terminalView.mEmulator == null) return false;
        if (controller.isActive()) {
            controller.cancel();
            return true;
        }
        if (!host.ensureTypingKeyboard()) {
            host.showFallbackSearch();
            return true;
        }
        ViewGroup container = host.findBarHost();
        if (container == null) {
            host.showFallbackSearch();
            return true;
        }
        pane = terminalView;
        // The keys go through the pane; one that was just floated has lost the focus.
        if (!terminalView.isFocused()) terminalView.requestFocus();
        terminalView.addOnLayoutChangeListener(paneRoom);
        showBar(container, terminalView);
        host.installFindInterceptor(controller);
        return controller.begin(rowsOf(terminalView.mEmulator), this);
    }

    /**
     * A pane took another size. When it is the one being searched its rows lie elsewhere now: the
     * keyboard a search raises to be typed on makes the pane shorter just after the search opened.
     */
    public void onPaneResized() {
        TerminalView view = pane;
        if (!controller.isActive() || view == null || view.mEmulator == null) return;
        if (view.mEmulator.mRows == readRows && view.mEmulator.mColumns == readColumns) return;
        controller.rowsMoved(rowsOf(view.mEmulator));
        // With its new size the view goes back to its newest rows; the match is shown after that.
        view.post(() -> {
            TerminalFindModel model = controller.model();
            if (model != null && pane == view) reveal(view, model);
        });
    }

    @NonNull
    private TerminalFindModel.Rows rowsOf(@NonNull TerminalEmulator emulator) {
        readRows = emulator.mRows;
        readColumns = emulator.mColumns;
        return new PaneRows(emulator);
    }

    /** The searched pane's rows, numbered as they lay when they were first read ({@link #overlay}). */
    private final class PaneRows implements TerminalFindModel.Rows {
        @NonNull private final TerminalEmulator emulator;
        /** The first row that was on the screen at the last read: those above it change no more. */
        private int settled;

        PaneRows(@NonNull TerminalEmulator emulator) { this.emulator = emulator; }

        @NonNull
        @Override
        public List<TerminalFindModel.Line> read() {
            overlay.rowsReadFrom(emulator);
            settled = 0;
            return readFrom(-emulator.getContent().historyRows());
        }

        @Nullable
        @Override
        public TerminalFindModel.Newer newer() {
            if (!overlay.readFromScreenOf(emulator)) {
                // A full-screen program opened or ended: none of the rows read are there.
                List<TerminalFindModel.Line> all = read();
                return new TerminalFindModel.Newer(all.get(0).row, all);
            }
            int oldest = oldest();
            List<TerminalFindModel.Line> lines = readFrom(Math.max(oldest, settled));
            settled = overlay.rowThen(emulator, 0);
            return new TerminalFindModel.Newer(oldest, lines);
        }

        @Override
        public int oldest() {
            return overlay.readFromScreenOf(emulator)
                ? overlay.rowThen(emulator, -emulator.getContent().historyRows()) : Integer.MIN_VALUE;
        }

        @NonNull
        private List<TerminalFindModel.Line> readFrom(int firstRow) {
            TerminalContent content = emulator.getContent();
            int first = overlay.rowNow(emulator, firstRow);
            List<TerminalFindModel.Line> lines = new ArrayList<>(emulator.mRows - first);
            for (int row = first; row < emulator.mRows; row++) {
                lines.add(new TerminalFindModel.Line(overlay.rowThen(emulator, row),
                    content.text(0, row, emulator.mColumns, row, false, false)));
            }
            return lines;
        }
    }

    /** Ends any running session; safe to call from pause, teardown and pane switches. */
    public void cancel() {
        controller.cancel();
    }

    /** The bar's container (the strip's glass) for the Home exit while a search is up, else null. */
    @Nullable
    public View exitView() {
        TerminalFindBarView view = bar;
        if (!controller.isActive() || view == null) return null;
        return view.getParent() instanceof View ? (View) view.getParent() : null;
    }

    /** Ends the search with no fade-out: the Home exit has already faded the strip. */
    public void cancelImmediately() {
        instantHide = true;
        try {
            controller.cancel();
        } finally {
            instantHide = false;
        }
    }

    /** @return true when the stroke belonged to a running session. */
    public boolean handleKeyDown(int keyCode, @NonNull KeyEvent event) {
        return controller.handleKeyDown(keyCode, event);
    }

    /** @return true when the committed code point belonged to a running session. */
    public boolean handleCodePoint(int codePoint, boolean ctrlDown) {
        return controller.handleCodePoint(codePoint, ctrlDown);
    }

    // ------------------------------------------------------------------ TerminalFindController.Host

    @Override
    public void onFindChanged(@NonNull TerminalFindModel model) {
        TerminalFindBarView view = bar;
        if (view != null) {
            view.bind(model.query(), model.counter(), modeTag(model), hint(model),
                model.mode() == TerminalFindModel.Mode.TYPING);
        }
        host.showModeHint(hintFor(model));
        TerminalView terminalView = pane;
        if (terminalView == null) return;
        applyOverlay(model);
        terminalView.setFindOverlay(overlay);
        reveal(terminalView, model);
    }

    private void reveal(@NonNull TerminalView view, @NonNull TerminalFindModel model) {
        Integer focus = model.focusRow();
        if (focus != null && view.mEmulator != null && overlay.readFromScreenOf(view.mEmulator))
            view.revealBufferRow(overlay.rowNow(view.mEmulator, focus), REVEAL_MARGIN_ROWS);
    }

    @Override
    public void onFindEnded(@Nullable String yankedText) {
        host.showModeHint(null);
        host.installFindInterceptor(null);
        TerminalView terminalView = pane;
        if (terminalView != null) {
            terminalView.setFindOverlay(null);
            terminalView.removeOnLayoutChangeListener(paneRoom);
        }
        boolean clipboardCleanupEnabled = terminalView != null && terminalView.mEmulator != null
            && terminalView.mEmulator.isClipboardCleanupEnabled();
        pane = null;
        hideBar();
        if (yankedText != null && !yankedText.isEmpty()) {
            // Each row is already trimmed of trailing spaces (TerminalFindModel#trimTrailing);
            // Clipboard Cleanup additionally drops trailing tabs and any blank rows a LINE or
            // BLOCK yank left at the end of the selection.
            if (clipboardCleanupEnabled) yankedText = ClipboardCleanup.forCopy(yankedText);
            if (!yankedText.isEmpty()) {
                host.copyToClipboard(yankedText);
                host.onYanked(yankedText);
            }
        }
    }

    // ------------------------------------------------------------------------------------ drawing

    private void applyOverlay(@NonNull TerminalFindModel model) {
        overlay.clearSpans();
        List<TerminalFindModel.Match> matches = model.matches();
        for (TerminalFindModel.Match match : matches) {
            overlay.spans.add(new TerminalFindOverlay.Span(match.row, match.startColumn,
                match.endColumn));
        }
        overlay.currentSpan = model.currentIndex();
        boolean navigating = model.mode() != TerminalFindModel.Mode.TYPING;
        overlay.cursorVisible = navigating;
        overlay.cursorRow = model.cursorRow();
        overlay.cursorColumn = model.cursorColumn();
        overlay.anchorRow = model.anchorRow();
        overlay.anchorColumn = model.anchorColumn();
        switch (model.selection()) {
            case CHAR: overlay.selectionMode = TerminalFindOverlay.SELECTION_CHAR; break;
            case LINE: overlay.selectionMode = TerminalFindOverlay.SELECTION_LINE; break;
            case BLOCK: overlay.selectionMode = TerminalFindOverlay.SELECTION_BLOCK; break;
            default: overlay.selectionMode = TerminalFindOverlay.SELECTION_NONE; break;
        }
    }

    /** The shell being searched, or null while no search is open. */
    @Nullable
    public TerminalSession session() {
        return pane == null ? null : pane.getCurrentSession();
    }

    /**
     * A turn of the screen can leave a small pane without height for one pass, and Android takes
     * the focus from it: with its height back it takes the keys again, unless another pane has them.
     */
    private final View.OnLayoutChangeListener paneRoom =
        (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (oldBottom > oldTop || bottom <= top) return;
            view.post(() -> {
                if (pane == view && !(view.getRootView().findFocus() instanceof TerminalView))
                    view.requestFocus();
            });
        };

    private void showBar(@NonNull ViewGroup container, @NonNull TerminalView terminalView) {
        TerminalFindBarView view = bar;
        if (view == null) {
            view = new TerminalFindBarView(container.getContext());
            bar = view;
        }
        if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
        int[] colors = host.barColors();
        view.setColors(colors[0], colors[1], colors[2]);
        Typeface typeface = terminalView.getTerminalTypeface();
        view.setTerminalTextAppearance(typeface, terminalView.getTerminalTextSizePixels());
        view.bind("", "", "", "", true);
        view.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        container.addView(view, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER_VERTICAL));
        container.setVisibility(View.VISIBLE);
        host.placeBar(container, view.getMeasuredHeight());
        if (host.isReducedMotionEnabled()) {
            container.setAlpha(1f);
            return;
        }
        // It fades in as the Dock fades out, in one place: it does not slide.
        container.setAlpha(0f);
        container.animate().alpha(1f).setDuration(ENTER_DURATION_MS).start();
    }

    private void hideBar() {
        TerminalFindBarView view = bar;
        if (view == null) return;
        ViewGroup container = view.getParent() instanceof ViewGroup
            ? (ViewGroup) view.getParent() : null;
        if (container == null) return;
        Runnable detach = () -> {
            container.removeView(view);
            container.setVisibility(View.GONE);
            container.setAlpha(1f);
            host.releaseBar(container);
        };
        host.giveBackDock();
        if (instantHide || host.isReducedMotionEnabled()) {
            container.animate().cancel();
            detach.run();
            return;
        }
        container.animate().alpha(0f).setDuration(EXIT_DURATION_MS).withEndAction(detach).start();
    }

    /** Which legend the session's current state calls for. */
    @NonNull
    private static com.termux.app.terminal.TerminalModeHintCard.Mode hintFor(
            @NonNull TerminalFindModel model) {
        if (model.mode() == TerminalFindModel.Mode.TYPING)
            return com.termux.app.terminal.TerminalModeHintCard.Mode.SEARCH;
        return model.selection() == TerminalFindModel.Selection.NONE
            ? com.termux.app.terminal.TerminalModeHintCard.Mode.COPY
            : com.termux.app.terminal.TerminalModeHintCard.Mode.COPY_SELECTING;
    }

    @NonNull
    private String modeTag(@NonNull TerminalFindModel model) {
        switch (model.selection()) {
            case CHAR: return "VISUAL";
            case LINE: return "V-LINE";
            case BLOCK: return "V-BLOCK";
            default: break;
        }
        return model.mode() == TerminalFindModel.Mode.NAVIGATE ? "NAV" : "";
    }

    @NonNull
    private String hint(@NonNull TerminalFindModel model) {
        return model.mode() == TerminalFindModel.Mode.TYPING ? "search scrollback" : "n/N · v · y";
    }
}
