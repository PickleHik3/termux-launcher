package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;

/** The lines of a text file, one at a time. Of each no more is held than asked: a whole database can stand in one line. */
final class Lines implements Closeable {
    private final Reader in;
    private final int most;
    private final char[] buffer = new char[16 * 1024];
    private int at;
    private int end;

    Lines(@NonNull File file, int most) throws IOException {
        in = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8);
        this.most = most;
    }

    /** The next line, or the first {@code most} characters of it; null after the last. */
    @Nullable
    String next() throws IOException {
        StringBuilder line = null;
        while (true) {
            if (at == end) {
                at = 0;
                end = Math.max(0, in.read(buffer));
                if (end == 0) return line == null ? null : line.toString();
            }
            if (line == null) line = new StringBuilder();
            int from = at;
            while (at < end && buffer[at] != '\n') at++;
            line.append(buffer, from, Math.min(at - from, most - line.length()));
            if (at == end) continue;
            at++;
            int last = line.length() - 1;
            if (last >= 0 && line.charAt(last) == '\r') line.setLength(last);
            return line.toString();
        }
    }

    @Override public void close() throws IOException {
        in.close();
    }
}
