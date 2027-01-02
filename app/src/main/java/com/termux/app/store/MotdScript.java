package com.termux.app.store;

import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.R;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Prepare the editable login script at install time. No image helper or encoder runs at login. */
final class MotdScript {
    private MotdScript() {}

    // Keep the entire graphics payload of each chunk under Kitty's 4096-byte limit.
    private static final int CHUNK = 4000;

    /** The script, looking for the logo's animation ({@code TlstoreInstaller#MOTION_ASSETS}) in {@code motionDir}. */
    @NonNull
    static InputStream open(@NonNull Context context, @NonNull File motionDir) throws IOException {
        String template = new String(asset(context, "motd.sh"), StandardCharsets.UTF_8);
        String labels = assignment("tools", context.getString(R.string.motd_tools, "<tlstore>"))
            + assignment("links", context.getString(R.string.motd_links,
                "<" + context.getString(R.string.motd_guide) + ">",
                "<" + context.getString(R.string.motd_report) + ">"))
            + assignment("motion", motionDir.getPath());
        String script = template.replace(": # @dark@", header(asset(context, "motd/dark.png")))
            .replace(": # @light@", header(asset(context, "motd/light.png")))
            .replace("# @labels@", labels)
            .replace("# @edition@", EditionMotd.lines(context));
        return new ByteArrayInputStream(script.getBytes(StandardCharsets.UTF_8));
    }

    private static String assignment(String key, String value) {
        return key + "=" + quoted(value) + "\n";
    }

    /** {@code text} as one word of a shell script. */
    @NonNull
    static String quoted(@NonNull String text) {
        return "'" + text.replace("'", "'\\''") + "'";
    }

    private static byte[] asset(Context context, String name) throws IOException {
        try (InputStream in = context.getAssets().open(name)) {
            return TlstoreInstaller.readAll(in);
        }
    }

    private static String header(byte[] png) {
        String data = Base64.getEncoder().encodeToString(png);
        StringBuilder out = new StringBuilder(data.length() + 512);
        for (int start = 0; start < data.length(); start += CHUNK) {
            int end = Math.min(start + CHUNK, data.length());
            out.append("printf '\\033_G");
            if (start == 0) out.append("a=T,f=100,c=16,r=3,C=1,q=2,");
            out.append(end == data.length() ? "m=0;" : "m=1;")
                .append(data, start, end).append("\\033\\\\'\n");
        }
        return out.toString();
    }
}
