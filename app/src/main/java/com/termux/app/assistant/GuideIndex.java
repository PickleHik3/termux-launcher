package com.termux.app.assistant;

import android.content.Context;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The user guide as the Assistant reads it: {@link #ASSET}, which the build packs from
 * {@code docs/en} (the {@code bundleGuideIndex} task). One {@link Section} a heading of a page,
 * with the "asked as" lines written under it and its text. Loaded when a help turn or the command
 * palette needs it and dropped after: nothing keeps it.
 */
final class GuideIndex {
    /** Where the build puts the index among the app's assets. */
    static final String ASSET = "help/guides.json";
    /** The index's shape; a build that writes another is refused, not misread. */
    static final int VERSION = 1;

    /** One heading of one guide page. */
    static final class Section {
        /** The page's file, {@code Dock.md}. */
        @NonNull final String page;
        /** The page's name, {@code Dock}. */
        @NonNull final String title;
        /** The headings from the page's title down to this one. */
        @NonNull final List<String> path;
        /** The heading's anchor on the page; empty for text above the first heading. */
        @NonNull final String anchor;
        /** What a person asks when this section is the answer, as written under its heading. */
        @NonNull final List<String> asked;
        /** The section's own text, markdown, without its subsections. */
        @NonNull final String text;

        Section(@NonNull String page, @NonNull String title, @NonNull List<String> path,
                @NonNull String anchor, @NonNull List<String> asked, @NonNull String text) {
            this.page = page;
            this.title = title;
            this.path = path;
            this.anchor = anchor;
            this.asked = asked;
            this.text = text;
        }

        /** The headings joined, {@code Dock > Items > Sizes}: how a list of sections names one. */
        @NonNull
        String label() {
            return String.join(" > ", path);
        }
    }

    @NonNull final List<Section> sections;

    private GuideIndex(@NonNull List<Section> sections) {
        this.sections = sections;
    }

    /** An index over {@code sections} already read. */
    @NonNull
    static GuideIndex of(@NonNull List<Section> sections) {
        return new GuideIndex(Collections.unmodifiableList(sections));
    }

    @NonNull
    static GuideIndex parse(@NonNull String json) throws JSONException {
        JSONObject root = new JSONObject(json);
        int version = root.optInt("version", 0);
        if (version != VERSION) throw new JSONException("guide index version " + version);
        JSONArray items = root.getJSONArray("sections");
        List<Section> sections = new ArrayList<>(items.length());
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.getJSONObject(i);
            sections.add(new Section(item.getString("page"), item.optString("title", ""),
                strings(item.optJSONArray("path")), item.optString("anchor", ""),
                strings(item.optJSONArray("asked")), item.optString("text", "")));
        }
        return new GuideIndex(Collections.unmodifiableList(sections));
    }

    /** Reads the index the build packed into this APK. */
    @NonNull
    static GuideIndex load(@NonNull Context context) throws IOException, JSONException {
        try (InputStream in = context.getAssets().open(ASSET)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
            return parse(new String(out.toByteArray(), StandardCharsets.UTF_8));
        }
    }

    @NonNull
    private static List<String> strings(JSONArray array) {
        if (array == null) return Collections.emptyList();
        List<String> out = new ArrayList<>(array.length());
        for (int i = 0; i < array.length(); i++) {
            String each = array.optString(i, "");
            if (!each.isEmpty()) out.add(each);
        }
        return Collections.unmodifiableList(out);
    }
}
