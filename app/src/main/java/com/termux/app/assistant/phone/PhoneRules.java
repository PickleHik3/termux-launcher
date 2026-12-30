package com.termux.app.assistant.phone;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.act.ActWords;
import com.termux.app.assistant.act.Acts;
import com.termux.app.assistant.act.Effect;

import java.util.Locale;
import java.util.Set;

/**
 * What Phone control may do without asking, what it asks about each time, and what it never does. No list of words
 * is whole, so the model's own word counts as well: whichever of the two says more is what the user is asked about.
 */
final class PhoneRules {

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
    final Acts acts;
    private final String own;

    /** {@code own}: the launcher's package. */
    PhoneRules(@NonNull Acts acts, @NonNull String own) {
        this.acts = acts;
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
        if (app.pays || app.keepsPasswords || acts.words.in(ActWords.Kind.CLOSED, app.label)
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
        Effect seen = acts.named(node.type.contains("Button") ? label : Acts.shortened(label), node.id);
        // A button without a name beside something written may well be the one that sends it.
        if (seen == Effect.NONE && label.isEmpty() && !written(screen, null).isEmpty()) seen = Effect.SENDS;
        if (seen == Effect.NONE && acts.words.in(ActWords.Kind.YES, Acts.shortened(label))) seen = acts.about(screen.allWords());
        if (seen == Effect.NONE && app.settings && (screen.switchOf(node) != null || node.type.contains("Button") || node.type.contains("SeekBar"))) {
            seen = Effect.SETS;
        }
        return seen != Effect.NONE ? seen : said;
    }

    /** The same for a place in a picture. {@code label}: what the app says stands there, or else the model. */
    @NonNull
    Effect press(@NonNull String label, @NonNull App app, @NonNull Effect said) {
        Effect seen = acts.named(Acts.shortened(label), "");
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
        return acts.looksUp(field.hint + " " + field.says, field.id);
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
        if (node != null && node.slides()) seen = app.settings ? Effect.SETS : acts.named(screen.label(node), node.id);
        else if (!screen.scrolls()) seen = acts.about(screen.texts());
        return seen != Effect.NONE ? seen : said;
    }
}
