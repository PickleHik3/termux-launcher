package com.termux.app.assistant;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The user guide as files an agent reads and searches like any others (ADR 0078 §4): one file a
 * page, written from the guide index packed into the app, into the Assistant's own folder. Written
 * again only when the app's guide is another than the one that lies there.
 */
final class AssistantGuideFiles {
    private static final String STAMP = ".written-from";

    private AssistantGuideFiles() {
    }

    @NonNull
    static File folder(@NonNull File home) {
        return new File(home, ".assistant/guide");
    }

    /** The app as it is installed: another one brings another guide. */
    @NonNull
    static String build(@NonNull Context app) {
        String apk = String.valueOf(app.getApplicationInfo().sourceDir);
        return apk + " " + new File(apk).lastModified();
    }

    /** Makes the guide lie where the Assistant and the launcher's skill look for it. */
    @WorkerThread
    static void keep(@NonNull Context app) {
        try {
            File home = new File(TermuxConstants.TERMUX_HOME_DIR_PATH);
            if (!build(app).equals(written(folder(home)))) write(GuideIndex.load(app), folder(home), build(app));
        } catch (IOException | org.json.JSONException e) {
            // Without the guide a model still has its tools.
        }
    }

    /**
     * Makes {@code dir} hold {@code guide}'s pages. {@code version} names the guide (the app's build):
     * with the same one already there nothing is done. False when it could not be written.
     */
    static synchronized boolean write(@NonNull GuideIndex guide, @NonNull File dir, @NonNull String version) {
        File stamp = new File(dir, STAMP);
        try {
            if (version.equals(written(dir))) return true;
            if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) return false;
            Map<String, StringBuilder> pages = new LinkedHashMap<>();
            for (GuideIndex.Section section : guide.sections) {
                StringBuilder page = pages.get(section.page);
                if (page == null) pages.put(section.page, page = new StringBuilder());
                if (!section.path.isEmpty()) {
                    // The heading's depth is its place under the page's title.
                    for (int i = 0; i < section.path.size(); i++) page.append('#');
                    page.append(' ').append(section.path.get(section.path.size() - 1)).append("\n\n");
                }
                if (!section.text.isEmpty()) page.append(section.text).append("\n\n");
            }
            // Pages the guide no longer has go, so nothing stale is read for the truth.
            File[] old = dir.listFiles((d, name) -> name.endsWith(".md"));
            if (old != null) for (File file : old) if (!pages.containsKey(file.getName())) file.delete();
            for (Map.Entry<String, StringBuilder> page : pages.entrySet()) {
                // A page's name is a plain file name; one that is not is left out.
                if (page.getKey().contains("/") || page.getKey().startsWith(".")) continue;
                write(new File(dir, page.getKey()), page.getValue().toString());
            }
            write(stamp, version);
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static void write(File file, String text) throws IOException {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    /** Which guide lies in {@code dir}; "" for none. */
    private static String written(File dir) throws IOException {
        File stamp = new File(dir, STAMP);
        return stamp.isFile() ? new String(java.nio.file.Files.readAllBytes(stamp.toPath()), StandardCharsets.UTF_8) : "";
    }
}
