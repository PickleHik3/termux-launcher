package com.termux.app.assistant.phone;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;
import java.util.Set;

/**
 * What Phone control may do without asking, what it asks about each time, and what it never does. No list of words
 * is whole, so the model's own word counts as well: whichever of the two says more is what the user is asked about.
 */
final class PhoneRules {

    /** What a press leads to, as the user is asked about it. */
    enum Effect { NONE, SENDS, CALLS, BUYS, DELETES, SETS }

    /** An app as the phone describes it. */
    static final class App {
        @NonNull final String name;
        @NonNull final String label;
        /** It offers itself for paying at a till, or keeps passwords for other apps. */
        final boolean pays, keepsPasswords;
        /** Android's own settings. */
        final boolean settings;

        App(@NonNull String name, @NonNull String label, boolean pays, boolean keepsPasswords, boolean settings) {
            this.name = name;
            this.label = label;
            this.pays = pays;
            this.keepsPasswords = keepsPasswords;
            this.settings = settings;
        }
    }

    /** What gives out rights on the phone: an Assistant that could press there would need nobody's word. */
    private static final String GIVES_RIGHTS = "(moe\\.shizuku.*|rikka\\.shizuku.*|com\\.topjohnwu\\.magisk|me\\.weishu\\.kernelsu.*|me\\.bmax\\.apatch|"
        + "eu\\.chainfire\\.supersu|.*\\.permissioncontroller|.*\\.packageinstaller)";
    /** A label this long is no button's; it is a message or a headline with such a word in it. */
    private static final int BUTTON_MOST = 48;
    private static final String NAMED = "(send|post|publish|submit|reply|call|dial|buy|pay|purchase|order|checkout|subscribe|delete|remove|erase|discard|"
        + "install|uninstall|allow|accept)";

    private final PhoneWords words;
    private final String own;

    /** {@code own}: the launcher's package. */
    PhoneRules(@NonNull PhoneWords words, @NonNull String own) {
        this.words = words;
        this.own = own;
    }

    /** Android's bars, its shade and its quick settings: what every app tells the user, and switches that ask nobody. */
    static final String SHADE = "com.android.systemui";

    /** Why the app is never used, for the model; null when it may be asked for. {@code users}: those the user added. */
    @Nullable
    String closed(@NonNull App app, @NonNull Set<String> users) {
        if (app.name.equals(own)) return "It is the launcher you work in: use your other tools for it.";
        if (app.name.equals(SHADE)) return "The notifications and quick settings are closed to you. Go back.";
        if (app.name.matches(GIVES_RIGHTS)) return "It gives out rights on this phone. Tell the user what to do there themselves.";
        if (users.contains(app.name)) return "The user has closed it to you.";
        String id = app.name.toLowerCase(Locale.ROOT);
        if (app.pays || app.keepsPasswords || words.in(PhoneWords.Kind.CLOSED, app.label)
            || id.matches(".*(bank|wallet|paypal|authenticator|passwordmanager|keepass|bitwarden|lastpass|1password|onepassword|dashlane|coinbase|binance|revolut|venmo).*")) {
            return "Apps for money or passwords are closed to you.";
        }
        return null;
    }

    /** What pressing {@code node} does. {@code said}: what the model says it does. */
    @NonNull
    Effect press(@NonNull PhoneScreen screen, @NonNull PhoneScreen.Node node, @NonNull App app, @NonNull Effect said) {
        // A button may say much and still be one, with the price and the day in it.
        String label = screen.label(node);
        Effect seen = named(node.type.contains("Button") ? label : shortened(label), node.id);
        // A button without a name beside something written may well be the one that sends it.
        if (seen == Effect.NONE && label.isEmpty() && !written(screen, null).isEmpty()) seen = Effect.SENDS;
        if (seen == Effect.NONE && words.in(PhoneWords.Kind.YES, shortened(label))) seen = about(screen.allWords());
        if (seen == Effect.NONE && app.settings && (screen.switchOf(node) != null || node.type.contains("Button") || node.type.contains("SeekBar"))) {
            seen = Effect.SETS;
        }
        return seen != Effect.NONE ? seen : said;
    }

    /** The same for a place in a picture. {@code label}: what the app says stands there, or else the model. */
    @NonNull
    Effect press(@NonNull String label, @NonNull App app, @NonNull Effect said) {
        Effect seen = named(shortened(label), "");
        // Nothing in Android's settings is unknown to it: a place it does not name is not pressed unasked there.
        return seen != Effect.NONE ? seen : said != Effect.NONE ? said : app.settings ? Effect.SETS : Effect.NONE;
    }

    /** What the keyboard's Enter does in the field with the cursor: it sends, but where something is looked up. */
    @NonNull
    Effect enter(@Nullable PhoneScreen.Node field, @NonNull Effect said) {
        // Whatever takes the keys without being a field, as a terminal does, may run what stands there.
        if (field == null) return said == Effect.NONE ? Effect.SENDS : said;
        return looksUp(field) || said != Effect.NONE ? said : Effect.SENDS;
    }

    private boolean looksUp(@NonNull PhoneScreen.Node field) {
        return words.in(PhoneWords.Kind.SEARCH, field.hint + " " + field.says + " " + spaced(field.id));
    }

    /**
     * What a press on Send would send: all that is written, but not where something is looked up, as a browser's address.
     * {@code in}: the field that Enter is pressed in, which counts in any case.
     */
    @NonNull
    String written(@NonNull PhoneScreen screen, @Nullable PhoneScreen.Node in) {
        StringBuilder out = new StringBuilder();
        for (PhoneScreen.Node field : screen.filled()) if (field == in || !looksUp(field)) out.append(out.length() == 0 ? "" : "\n").append(field.text);
        return out.toString();
    }

    /**
     * Moving a slider, {@code node}, or the page. Where nothing scrolls a finger moves something else, as on a call that is
     * answered so. A text says that then, and no button does: a finger drawn over one presses nothing.
     */
    @NonNull
    Effect scroll(@NonNull PhoneScreen screen, @Nullable PhoneScreen.Node node, @NonNull App app, @NonNull Effect said) {
        Effect seen = Effect.NONE;
        if (node != null && node.slides()) seen = app.settings ? Effect.SETS : named(screen.label(node), node.id);
        else if (!screen.scrolls()) seen = about(screen.texts());
        return seen != Effect.NONE ? seen : said;
    }

    @NonNull
    private Effect named(@NonNull String label, @NonNull String id) {
        for (PhoneWords.Kind kind : new PhoneWords.Kind[] {PhoneWords.Kind.BUY, PhoneWords.Kind.DELETE, PhoneWords.Kind.CALL, PhoneWords.Kind.SEND,
            PhoneWords.Kind.SET}) {
            if (words.in(kind, label)) return effect(kind);
        }
        java.util.regex.Matcher name = java.util.regex.Pattern.compile("(?:^| )" + NAMED + "(?: |$)").matcher(spaced(id));
        if (!name.find()) return Effect.NONE;
        String verb = name.group(1);
        for (PhoneWords.Kind kind : PhoneWords.Kind.values()) if (words.in(kind, verb)) return effect(kind);
        return Effect.NONE;
    }

    /** What a dialog is about whose button says only Yes. */
    @NonNull
    private Effect about(@NonNull String all) {
        for (PhoneWords.Kind kind : new PhoneWords.Kind[] {PhoneWords.Kind.BUY, PhoneWords.Kind.DELETE, PhoneWords.Kind.CALL, PhoneWords.Kind.SEND}) {
            if (words.in(kind, all)) return effect(kind);
        }
        return Effect.NONE;
    }

    @NonNull
    private static String shortened(@NonNull String label) {
        return label.length() <= BUTTON_MOST ? label : "";
    }

    /** {@code sendMessageButton} and {@code send_message_btn} as words. */
    @NonNull
    private static String spaced(@NonNull String id) {
        return id.replaceAll("([a-z0-9])([A-Z])", "$1 $2").replaceAll("[^A-Za-z0-9]+", " ").toLowerCase(Locale.ROOT).trim();
    }

    @NonNull
    private static Effect effect(@NonNull PhoneWords.Kind kind) {
        switch (kind) {
            case SEND: return Effect.SENDS;
            case CALL: return Effect.CALLS;
            case BUY: return Effect.BUYS;
            case DELETE: return Effect.DELETES;
            case SET: return Effect.SETS;
            default: return Effect.NONE;
        }
    }

    /** What the model says a step does: {@code does} in one word, and {@code what} it takes the thing for. */
    @NonNull
    Effect said(@NonNull String does, @NonNull String what) {
        for (Object[] each : new Object[][] {{"send", Effect.SENDS}, {"call", Effect.CALLS}, {"buy", Effect.BUYS}, {"delete", Effect.DELETES}, {"set", Effect.SETS}}) {
            // Some write "sends".
            if (does.trim().toLowerCase(Locale.ROOT).startsWith((String) each[0])) return (Effect) each[1];
        }
        return named(shortened(what), "");
    }
}
