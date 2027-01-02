package com.termux.app.assistant.link;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What an agent's sign-in has printed so far, read for the little the launcher needs of it. It may hold secrets: it is kept nowhere. */
public final class SignInScreen {
    /** Colours, titles and moves of the cursor. */
    private static final Pattern UNSEEN = Pattern.compile("\u001b\\][^\u0007\u001b]*(?:\u0007|\u001b\\\\)|\u001b\\[[0-9;?<>=]*[a-zA-Z]");
    private static final Pattern LINK = Pattern.compile("https://[^\\s\"'<>]+");
    private static final Pattern ASKS = Pattern.compile("paste (?:the |your )?(?:authorization )?code", Pattern.CASE_INSENSITIVE);
    private static final String[] HOSTS = {"claude.ai", "claude.com", "anthropic.com", "openai.com"};
    private static final int SAID_CHARS = 300;

    /** The page to sign in on; null for none yet. */
    @Nullable public final String link;
    /** It takes a code that the page may show. */
    public final boolean takesCode;
    /** The last line of words, which tells why it ended; "" for none. */
    @NonNull public final String last;

    public SignInScreen(@NonNull String printed) {
        String seen = UNSEEN.matcher(printed).replaceAll("");
        String found = null;
        for (Matcher each = LINK.matcher(seen); found == null && each.find(); ) if (isSignIn(each.group())) found = each.group();
        link = found;
        takesCode = ASKS.matcher(seen).find();
        String line = "";
        for (String each : seen.split("[\\r\\n]+")) {
            // Of a prompt or a spinner nothing is worth telling, and a link is no reason.
            if (each.trim().length() > 3 && !each.contains("https://") && !ASKS.matcher(each).find() && !each.contains("paste the URL")) line = each.trim();
        }
        last = line.length() > SAID_CHARS ? line.substring(0, SAID_CHARS) : line;
    }

    /** Whether {@code link} is a page of who the accounts are with: a program is not to open any other in the user's browser. */
    public static boolean isSignIn(@NonNull String link) {
        try {
            URI uri = URI.create(link.trim());
            String host = uri.getHost();
            if (host == null || !"https".equalsIgnoreCase(uri.getScheme()) || uri.getUserInfo() != null) return false;
            host = host.toLowerCase(Locale.ROOT);
            for (String each : HOSTS) if (host.equals(each) || host.endsWith("." + each)) return true;
            return false;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * What the user copied, as the code it is to be: a code and, after a #, the long random word that the page was opened with, or the address the browser was sent
     * back to. Null for anything else, such as the password they have just copied to sign in with.
     */
    @Nullable
    public static String code(@Nullable CharSequence copied) {
        String said = copied == null ? "" : copied.toString().trim();
        boolean back = said.matches("http://(?:localhost|127\\.0\\.0\\.1):[0-9]{1,5}/[\\x21-\\x7e]{1,3000}") && said.contains("code=");
        return back || said.matches("[\\x21-\\x22\\x24-\\x7e]{4,2000}#[A-Za-z0-9_-]{16,2000}") ? said : null;
    }
}
