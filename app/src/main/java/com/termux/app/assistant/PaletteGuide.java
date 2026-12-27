package com.termux.app.assistant;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The user guide as the command palette reads it: each heading with its "asked as" lines, ordered
 * by {@link GuideSearch} over those two alone, so the guide's text is not held while the palette
 * is open. One section's text is read when its page is opened ({@link #markdown}).
 */
public final class PaletteGuide {

    /** One section a search can name. */
    public static final class Section {
        @NonNull public final String heading;
        /** The headings from the page's title down to this one. */
        @NonNull public final String path;
        /** {@code Page.md#anchor}. */
        @NonNull public final String target;
        @NonNull public final List<String> asked;

        private Section(@NonNull GuideIndex.Section section) {
            heading = section.path.isEmpty() ? section.title
                : section.path.get(section.path.size() - 1);
            path = String.join(" › ", section.path);
            target = target(section);
            asked = section.asked;
        }
    }

    @NonNull private final List<Section> mSections = new ArrayList<>();
    @NonNull private final GuideSearch mSearch;

    private PaletteGuide(@NonNull GuideIndex index) {
        List<GuideIndex.Section> bare = new ArrayList<>(index.sections.size());
        for (GuideIndex.Section s : index.sections) {
            mSections.add(new Section(s));
            bare.add(new GuideIndex.Section(s.page, s.title, s.path, s.anchor, s.asked, ""));
        }
        mSearch = new GuideSearch(GuideIndex.of(bare));
    }

    @NonNull
    public static PaletteGuide load(@NonNull Context context) throws IOException, JSONException {
        return new PaletteGuide(GuideIndex.load(context));
    }

    @NonNull
    public List<Section> sections() {
        return Collections.unmodifiableList(mSections);
    }

    /** The sections {@code query}'s words point at, as places in {@link #sections}, best first. */
    @NonNull
    public List<Integer> order(@NonNull String query) {
        List<Integer> order = new ArrayList<>();
        for (GuideSearch.Hit hit : mSearch.search(query, mSections.size())) order.add(hit.section);
        return order;
    }

    /** One section ready to read. */
    public static final class Page {
        @NonNull public final String heading;
        /** The headings above it. */
        @NonNull public final String above;
        /** Its text and that of the headings under it. */
        @NonNull public final String markdown;

        private Page(@NonNull String heading, @NonNull String above, @NonNull String markdown) {
            this.heading = heading;
            this.above = above;
            this.markdown = markdown;
        }
    }

    /** The section at {@code target} with its subsections, or null when the guide has none. */
    @Nullable
    public static Page markdown(@NonNull Context context, @Nullable String target) {
        try {
            return page(GuideIndex.load(context), target);
        } catch (IOException | JSONException e) {
            return null;
        }
    }

    @Nullable
    static Page page(@NonNull GuideIndex index, @Nullable String target) {
        for (int i = 0; i < index.sections.size(); i++) {
            GuideIndex.Section at = index.sections.get(i);
            if (!target(at).equals(target)) continue;
            StringBuilder markdown = new StringBuilder(at.text);
            for (int j = i + 1; j < index.sections.size(); j++) {
                GuideIndex.Section under = index.sections.get(j);
                if (!under.page.equals(at.page) || under.path.size() <= at.path.size()
                    || !under.path.subList(0, at.path.size()).equals(at.path)) break;
                markdown.append("\n\n## ").append(under.path.get(under.path.size() - 1))
                    .append("\n\n").append(under.text);
            }
            Section section = new Section(at);
            return new Page(section.heading, at.path.isEmpty() ? ""
                : String.join(" › ", at.path.subList(0, at.path.size() - 1)),
                readable(markdown.toString().trim()));
        }
        return null;
    }

    /**
     * The guide's markdown as the reading page can draw it: table rows as list items, a list
     * item's wrapped lines joined to it, and a link to another page as its words.
     */
    @NonNull
    static String readable(@NonNull String markdown) {
        String text = tablesAsLists(markdown)
            .replaceAll("!?\\[([^\\]]*)\\]\\((?!https?://)[^)]*\\)", "$1");
        String[] lines = text.split("\n", -1);
        StringBuilder out = new StringBuilder();
        boolean fence = false;
        boolean item = false;
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.startsWith("```")) fence = !fence;
            boolean marked = trimmed.matches("([-*+]|\\d{1,3}[.)]) .*");
            boolean continues = !fence && item && !marked && line.startsWith("  ")
                && !trimmed.isEmpty() && !trimmed.startsWith("```");
            if (continues) out.append(' ').append(trimmed);
            else out.append(out.length() == 0 ? "" : "\n").append(line);
            item = !fence && (marked || continues);
        }
        return out.toString();
    }

    @NonNull
    private static String target(@NonNull GuideIndex.Section section) {
        return section.page + "#" + section.anchor;
    }

    /**
     * Each table row as a list item, its first cell bold: the reading page draws no tables. The
     * header row and the rule under it are left out. Fenced code is left alone.
     */
    @NonNull
    static String tablesAsLists(@NonNull String markdown) {
        String[] lines = markdown.split("\n", -1);
        StringBuilder out = new StringBuilder();
        boolean fence = false;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.startsWith("```")) fence = !fence;
            if (fence || !line.startsWith("|")) {
                out.append(lines[i]).append('\n');
                continue;
            }
            // The rule, and the header above it.
            if (line.matches("[|:\\- ]+")) continue;
            if (i + 1 < lines.length && lines[i + 1].trim().matches("[|:\\- ]+")) continue;
            String[] cells = line.replaceAll("^\\||\\|$", "").split("(?<!\\\\)\\|", -1);
            StringBuilder item = new StringBuilder();
            for (int c = 0; c < cells.length; c++) {
                String cell = cells[c].trim().replace("\\|", "|");
                if (cell.isEmpty()) continue;
                if (item.length() == 0) item.append("- ").append(c == 0 ? "**" + cell + "**" : cell);
                else item.append(" · ").append(cell);
            }
            if (item.length() > 0) out.append(item).append('\n');
        }
        return out.toString().trim();
    }
}
