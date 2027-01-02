package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.models.LauncherToolRegistry;
import com.termux.app.terminal.io.ExtraKeyEligibility;
import com.termux.app.terminal.io.TermuxTerminalExtraKeys;
import com.termux.shared.termux.extrakeys.ExtraKeyButton;
import com.termux.shared.termux.extrakeys.ExtraKeysConstants;
import com.termux.shared.termux.extrakeys.ExtraKeysInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Moves a user's old extra keys onto the Dock: each row of
 * the old strip becomes a row of the Terminal layout, shown always, after the rows it has. Rows
 * that do not fit the Dock's row limit, and keys that do not fit the cells, continue on further
 * pages of the same Dock rows. A key the Dock has no act for is left out and listed by the text the
 * old strip drew on it. Pure: the caller shows the notice, guards a second import and stores the
 * answer.
 */
public final class DockExtraKeysImport {

    private static final String[] STYLES = {"default", "arrows-only", "arrows-all", "all", "none"};
    private static final String KEYBOARD_KEY = "KEYBOARD";
    private static final String DRAWER_KEY = "DRAWER";
    private static final String PASTE_KEY = "PASTE";
    private static final String SCROLL_KEY = "SCROLL";
    /** The Dock's action for the old KEYBOARD key (shows or hides the keyboard). */
    private static final String KEYBOARD_ACTION = "keyboard";
    /** The old DRAWER key opened Overview, which is this tool. */
    private static final String DRAWER_ACTION = LauncherToolRegistry.TOOL_OVERVIEW_TOGGLE;

    /** What an import did. Immutable. */
    public static final class Result {
        @NonNull private final DockLayouts mLayouts;
        private final int mAdded;
        @NonNull private final List<String> mLeftOut;
        private final boolean mChanged;
        private final boolean mNoRoom;

        Result(@NonNull DockLayouts layouts, int added, @NonNull List<String> leftOut,
               boolean changed, boolean noRoom) {
            mLayouts = layouts;
            mAdded = added;
            mLeftOut = Collections.unmodifiableList(new ArrayList<>(leftOut));
            mChanged = changed;
            mNoRoom = noRoom;
        }

        /** The layouts to store: the given ones when nothing changed. */
        @NonNull
        public DockLayouts layouts() {
            return mLayouts;
        }

        /** How many buttons were placed. */
        public int added() {
            return mAdded;
        }

        /** The keys and second keys that could not come over, each as the old strip drew it. */
        @NonNull
        public List<String> leftOut() {
            return mLeftOut;
        }

        /** Whether {@link #layouts()} differs from what was given. */
        public boolean changed() {
            return mChanged;
        }

        /** Whether nothing was added because Terminal's layout has no room for even one more row. */
        public boolean noRoom() {
            return mNoRoom;
        }
    }

    private DockExtraKeysImport() {}

    /**
     * Adds the rows of {@code page1}, then of {@code page2}, to Terminal's layout. Null or empty
     * pages, null keys and empty rows add nothing.
     */
    @NonNull
    public static Result apply(@NonNull DockLayouts current, @Nullable ExtraKeysInfo page1,
                               @Nullable ExtraKeysInfo page2) {
        List<String> leftOut = new ArrayList<>();
        Map<String, DockButton> defined = new LinkedHashMap<>(current.buttons());
        int[] added = {0};
        DockLayout terminal = current.of(DockLayoutKind.TERMINAL);

        // Each old page's rows, converted: every row a list of buttons in order.
        List<List<List<DockButton>>> pages = new ArrayList<>();
        pages.add(convert(page1, defined, leftOut, added));
        pages.add(convert(page2, defined, leftOut, added));
        if (pages.get(0).isEmpty() && pages.get(1).isEmpty()) {
            return new Result(current, 0, leftOut, false, false);
        }

        int room = roomLeft(terminal);
        if (room == 0) return new Result(current, 0, leftOut, false, true);

        // The old rows go in chunks of the room left; each chunk takes as many Dock pages as its
        // widest row needs, and the Dock rows' pages count up through the chunks.
        List<List<List<DockItem>>> dockRows = new ArrayList<>();
        for (int i = 0; i < room; i++) dockRows.add(new ArrayList<List<DockItem>>());
        int used = 0;
        for (List<List<DockButton>> page : pages) {
            for (int start = 0; start < page.size(); start += room) {
                int chunk = Math.min(room, page.size() - start);
                List<List<List<DockItem>>> segmented = new ArrayList<>();
                int span = 1;
                for (int i = 0; i < chunk; i++) {
                    List<List<DockItem>> segments = place(page.get(start + i));
                    segmented.add(segments);
                    span = Math.max(span, segments.size());
                }
                for (int i = 0; i < room; i++) {
                    List<List<DockItem>> own = dockRows.get(i);
                    for (int s = 0; s < span; s++) {
                        List<DockItem> items = Collections.emptyList();
                        if (i < chunk && s < segmented.get(i).size()) items = segmented.get(i).get(s);
                        own.add(items);
                    }
                }
                used = Math.max(used, chunk);
            }
        }

        List<DockRow> rows = new ArrayList<>(terminal.rows());
        for (int i = 0; i < used; i++) {
            rows.add(new DockRow(dockRows.get(i), DockRow.Show.ALWAYS, false));
        }
        DockLayouts built = current;
        for (DockButton button : defined.values()) {
            if (!button.equals(current.buttons().get(button.name()))) built = built.withButton(button);
        }
        built = built.with(DockLayoutKind.TERMINAL, terminal.withRows(rows));
        return new Result(built, added[0], leftOut, true, false);
    }

    /** How many more always-shown rows the layout may take: the tighter of the two keyboard states. */
    private static int roomLeft(@NonNull DockLayout layout) {
        int down = 0;
        int typing = 0;
        for (DockRow row : layout.rows()) {
            if (row.holdsOnlyAz()) continue;
            if (row.shows(false)) down++;
            if (row.shows(true)) typing++;
        }
        return Math.max(0, Math.min(DockLimits.MAX_ROWS_KEYBOARD_DOWN - down,
            DockLimits.MAX_ROWS_TYPING - typing));
    }

    /**
     * One old row's buttons placed in pages of at most {@link DockCellLayouts#SHIPPED_CELLS} keys:
     * a row that fits shares the line evenly; a longer row fills pages of keys a shipped key wide.
     */
    @NonNull
    private static List<List<DockItem>> place(@NonNull List<DockButton> buttons) {
        int most = DockCellLayouts.SHIPPED_CELLS;
        List<List<DockItem>> segments = new ArrayList<>();
        for (int start = 0; start < buttons.size(); start += most) {
            int n = Math.min(most, buttons.size() - start);
            int share = buttons.size() <= most ? n : most;
            List<DockItem> items = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                int first = DockLayout.unitOfCell(i, share);
                items.add(DockItem.button(buttons.get(start + i), first, DockLayout.unitOfCell(i + 1, share) - first));
            }
            segments.add(items);
        }
        if (segments.isEmpty()) segments.add(Collections.<DockItem>emptyList());
        return segments;
    }

    // ----------------------------------------------------------------------------------------
    // Keys to buttons
    // ----------------------------------------------------------------------------------------

    @NonNull
    private static List<List<DockButton>> convert(@Nullable ExtraKeysInfo info,
                                                  @NonNull Map<String, DockButton> defined,
                                                  @NonNull List<String> leftOut, @NonNull int[] added) {
        List<List<DockButton>> rows = new ArrayList<>();
        ExtraKeyButton[][] matrix = info == null ? null : info.getMatrix();
        if (matrix == null) return rows;
        for (ExtraKeyButton[] line : matrix) {
            if (line == null) continue;
            List<DockButton> buttons = new ArrayList<>();
            for (ExtraKeyButton key : line) {
                if (key == null) continue;
                DockButton button = convert(key, defined, leftOut);
                if (button == null) continue;
                buttons.add(button);
                added[0]++;
            }
            if (!buttons.isEmpty()) rows.add(buttons);
        }
        return rows;
    }

    @Nullable
    private static DockButton convert(@NonNull ExtraKeyButton key, @NonNull Map<String, DockButton> defined,
                                      @NonNull List<String> leftOut) {
        DockAct tap = actOf(key);
        if (tap == null) {
            leftOut.add(shown(key));
            return null;
        }
        DockAct up = null;
        ExtraKeyButton popup = key.getPopup();
        if (popup != null) {
            up = actOf(popup);
            if (up == null) leftOut.add(shown(popup));
        }
        String label = isCustomDisplay(key) ? key.getDisplay() : null;
        DockButton plain = new DockButton(tap, up, label, null);
        if (!DockButtonNaming.needsName(plain, defined.keySet())) return plain;
        for (DockButton existing : defined.values()) {
            if (existing.withName(null).equals(plain)) return existing;
        }
        DockButton named = plain.withName(DockButtonNaming.freeName(plain, defined.keySet()));
        defined.put(named.name(), named);
        return named;
    }

    @NonNull
    private static String shown(@NonNull ExtraKeyButton key) {
        String display = key.getDisplay();
        return display == null || display.isEmpty() ? String.valueOf(key.getKey()) : display;
    }

    /** Whether the user wrote a {@code display}, as against the one the style gives the key. */
    private static boolean isCustomDisplay(@NonNull ExtraKeyButton key) {
        String display = key.getDisplay();
        if (display == null || display.isEmpty()) return false;
        for (String style : STYLES) {
            if (display.equals(ExtraKeyButton.resolveDisplay(key.getKey(), null,
                ExtraKeysInfo.getCharDisplayMapForStyle(style)))) return false;
        }
        return true;
    }

    /** The one act that does what the old key did, or null when no single act does. */
    @Nullable
    private static DockAct actOf(@NonNull ExtraKeyButton key) {
        String spec = key.getKey();
        if (spec == null) return null;
        if (!key.isMacro()) return single(spec);
        List<String> modifiers = new ArrayList<>();
        List<String> parts = new ArrayList<>();
        for (String word : spec.split(" ")) {
            if (word.isEmpty()) continue;
            if (isModifierName(word)) {
                modifiers.add(word.toLowerCase(Locale.ROOT));
                continue;
            }
            DockAct part = modifiers.isEmpty() ? single(word) : combination(modifiers, word);
            if (part == null || part.kind() != DockAct.Kind.KEY) {
                // Text or an action in a macro has no place in a key sequence; one word alone is kept.
                if (parts.isEmpty() && modifiers.isEmpty() && !hasSecondWord(spec)) return part;
                return null;
            }
            parts.add(part.value());
            modifiers.clear();
        }
        if (parts.isEmpty()) return modifiers.size() == 1 ? DockAct.modifier(modifiers.get(0)) : null;
        if (!modifiers.isEmpty()) return null; // modifiers with nothing after them
        return parts.size() == 1 ? DockAct.key(parts.get(0)) : DockAct.keys(parts);
    }

    private static boolean hasSecondWord(@NonNull String spec) {
        return spec.trim().indexOf(' ') >= 0;
    }

    /** CTRL, ALT, SHIFT or FN as the old strip read them: upper case, after its aliases. */
    private static boolean isModifierName(@NonNull String word) {
        return DockAct.isModifier(word.toLowerCase(Locale.ROOT)) && word.equals(word.toUpperCase(Locale.ROOT));
    }

    /** What one key string did on its own: a special, a modifier, a named key, a character or text. */
    @Nullable
    private static DockAct single(@NonNull String key) {
        if (key.isEmpty()) return null;
        switch (key) {
            case KEYBOARD_KEY: return DockAct.action(KEYBOARD_ACTION);
            case DRAWER_KEY: return DockAct.action(DRAWER_ACTION);
            // The key sender pastes where the keyboard pastes and switches auto scroll.
            case PASTE_KEY: return DockAct.key(DockNames.PASTE);
            case SCROLL_KEY: return DockAct.key(DockNames.SCROLL);
            default: break;
        }
        if (key.startsWith(TermuxTerminalExtraKeys.LAUNCHER_TOOL_KEY_PREFIX)) {
            // A key stored with a retired id imports as its successor (ToolAliases).
            String id = com.termux.shared.termux.tools.ToolAliases.canonicalSpec(key)
                .substring(TermuxTerminalExtraKeys.LAUNCHER_TOOL_KEY_PREFIX.length());
            // A tool with arguments (tool:name:arg=value) is more than an action id says.
            if (id.indexOf(':') >= 0 || !ExtraKeyEligibility.classifies(id)) return null;
            DockAct action = DockAct.action(id);
            return action.isValid() ? action : null;
        }
        if (isModifierName(key)) return DockAct.modifier(key);
        if (ExtraKeysConstants.PRIMARY_KEY_CODES_FOR_STRINGS.containsKey(key) || isTypeableKey(key)) {
            return DockAct.key(key);
        }
        DockAct text = DockAct.text(key, false);
        return text.isValid() ? text : null;
    }

    /** A single character the key grammar says as itself: one word that lower casing leaves alone. */
    private static boolean isTypeableKey(@NonNull String key) {
        return key.codePointCount(0, key.length()) == 1 && DockAct.isWord(key)
            && key.equals(key.toLowerCase(Locale.ROOT));
    }

    @Nullable
    private static DockAct combination(@NonNull List<String> modifiers, @NonNull String target) {
        String key = target;
        if (!ExtraKeysConstants.PRIMARY_KEY_CODES_FOR_STRINGS.containsKey(target)) {
            if (target.codePointCount(0, target.length()) != 1) return null;
            key = target.toLowerCase(Locale.ROOT);
            if (!DockAct.isWord(key) || key.indexOf('+') >= 0) return null;
        }
        StringBuilder combo = new StringBuilder();
        for (String modifier : modifiers) combo.append(modifier).append('+');
        DockAct act = DockAct.key(combo.append(key).toString());
        return act.isValid() ? act : null;
    }

    // ----------------------------------------------------------------------------------------
    // Names
    // ----------------------------------------------------------------------------------------
}
