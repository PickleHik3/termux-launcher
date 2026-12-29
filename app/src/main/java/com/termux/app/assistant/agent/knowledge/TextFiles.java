package com.termux.app.assistant.agent.knowledge;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The start of a text file, read once and kept until the file's time or length changes, so an answer
 * does not read every skill and instruction again. Reads the disk: never on the main thread.
 */
final class TextFiles {
    static final class Text {
        @NonNull final String text;
        /** The file holds more than was read. */
        final boolean cut;
        private final long modified, length;
        private final int most;

        private Text(String text, boolean cut, long modified, long length, int most) {
            this.text = text;
            this.cut = cut;
            this.modified = modified;
            this.length = length;
            this.most = most;
        }
    }

    private final Map<String, Text> read = new ConcurrentHashMap<>();

    /** The first {@code most} characters of {@code file}; null when it is no file that can be read. */
    @Nullable
    Text read(@NonNull File file, int most) {
        if (!file.isFile()) return null;
        String path = file.getPath();
        long modified = file.lastModified(), length = file.length();
        Text kept = read.get(path);
        if (kept != null && kept.modified == modified && kept.length == length && kept.most == most) return kept;
        try (Reader in = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
            char[] buffer = new char[most + 1];
            int n = 0;
            for (int got; n < buffer.length && (got = in.read(buffer, n, buffer.length - n)) > 0; ) n += got;
            Text text = new Text(new String(Arrays.copyOf(buffer, Math.min(n, most))), n > most, modified, length, most);
            // Far more files than any answer reads: one that keeps coming upon new ones starts over.
            if (read.size() > 500) read.clear();
            read.put(path, text);
            return text;
        } catch (IOException e) {
            return null;
        }
    }

    @NonNull
    static String canonical(@NonNull File file) {
        try {
            return file.getCanonicalPath();
        } catch (IOException e) {
            return file.getAbsolutePath();
        }
    }
}
