package com.termux.app.assistant.web;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.ToolContext;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

/** Where a page may be opened from: the web, this phone's own servers, and files of the chat. */
final class WebAddress {
    /** The whole address, or null with {@link #why} for the model. */
    @Nullable final String url;
    @NonNull final String why;

    private WebAddress(@Nullable String url, @NonNull String why) {
        this.url = url;
        this.why = why;
    }

    @NonNull
    static WebAddress of(@NonNull String said, @NonNull ToolContext context) {
        String text = said.trim();
        if (text.isEmpty()) return new WebAddress(null, "Missing argument: url");
        if (text.startsWith("file:") || text.startsWith("/") || text.startsWith("~") || text.startsWith("./") || text.startsWith("../")) return file(text, context);
        String url = text;
        if (!text.matches("(?i)https?://.*")) {
            if (text.matches("(?i)[a-z][a-z0-9+.-]*:(?!\\d).*")) return new WebAddress(null, "Only http and https addresses, and files of this chat, are opened.");
            url = (text.matches("(?i)(localhost|[\\d.]+|\\[[0-9a-f:]+\\])([:/?#].*)?") ? "http://" : "https://") + text;
        }
        // Such a one shows the user another site than it opens.
        if (url.replaceFirst("(?i)^https?://", "").split("[/?#]", 2)[0].contains("@")) return new WebAddress(null, "An address with a name or password in it is not opened.");
        return new WebAddress(url.replace(" ", "%20"), "");
    }

    private static WebAddress file(String text, ToolContext context) {
        String path = text;
        if (path.startsWith("file:")) {
            try {
                path = String.valueOf(new URI(path.replace(" ", "%20")).getPath());
            } catch (URISyntaxException e) {
                return new WebAddress(null, "That is no address: " + text);
            }
        }
        File file = path.startsWith("~") ? new File(context.home, path.substring(1)) : path.startsWith("/") ? new File(path) : new File(context.workDir, path);
        try {
            String its = file.getCanonicalPath();
            for (File folder : new File[] {context.workDir, context.ownDir}) {
                if (its.startsWith(folder.getCanonicalPath() + "/")) return file.isFile() ? new WebAddress(new File(its).toURI().toString().replaceFirst("^file:/+", "file:///"), "")
                    : new WebAddress(null, "There is no file " + its);
            }
        } catch (IOException e) {
            return new WebAddress(null, "There is no file " + path);
        }
        return new WebAddress(null, "Only files in the folder this chat works in are opened. Use the read tool for others.");
    }

    /** Whose it is, for the user: the site, or the file's name. */
    @NonNull
    static String host(@NonNull String url) {
        try {
            URI its = new URI(url);
            if ("file".equalsIgnoreCase(its.getScheme())) return new File(String.valueOf(its.getPath())).getName();
            if (its.getHost() != null) return its.getHost().toLowerCase(Locale.ROOT).replaceFirst("^www\\.", "");
        } catch (URISyntaxException e) {
            // Below.
        }
        return url.replaceFirst("(?i)^https?://", "").split("[/?#]", 2)[0];
    }

    /** The site {@code url} belongs to, over all its hosts: a sign-in goes from one of them to another. */
    @NonNull
    static String site(@NonNull String url) {
        String host = host(url);
        String[] parts = host.split("\\.");
        if (parts.length < 3 || host.matches("[\\d.]+") || host.contains(":")) return host;
        // As in co.uk and com.kw.
        int keep = parts[parts.length - 1].length() == 2 && parts[parts.length - 2].length() <= 3 ? 3 : 2;
        return String.join(".", java.util.Arrays.asList(parts).subList(parts.length - Math.min(keep, parts.length), parts.length));
    }
}
