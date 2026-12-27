package com.termux.app.assistant;

import androidx.annotation.NonNull;

import java.util.regex.Pattern;

/**
 * Hides login codes in a notification a model is about to read. Unlike the history's mask
 * ({@link com.termux.launcherctl.LauncherCtlNotificationMasker}), which keeps what a person looks up
 * later, this one hides too much rather than too little: once a message speaks of signing in or
 * confirming, its links and longer numbers go, whatever they were. Amounts and times stay. Pure.
 */
final class AssistantLoginCodes {

    static final String HIDDEN = "••••••";

    /** What a message with a code in it says, in the app's languages and Arabic. */
    private static final Pattern SPEAKS = Pattern.compile("(?iu)"
        + "(?<!\\p{L})(?:\\p{L}*codes?|m?tan|otp|pin|2fa|token|tokens|clave|senha|login|entrar|acceso|acesso|вход)(?!\\p{L})"
        + "|(?-i:(?<!\\p{L})\\p{L}*TAN(?!\\p{L}))"
        + "|(?<!\\p{L})(?:pass(?:word|code|phrase)|one[- ]?time|two[- ](?:factor|step)|verif|vérif|authenti|autenti|authori[sz]|autori[sz]"
        + "|confirm|activat|(?:sign|log)(?:ing|ging)?[- ]?(?:in|on)(?!\\p{L})|(?:do not|don['’]?t|never) share"
        + "|anmeld|einmal|bestätig|freigabe|mot de passe|connexion|connecter|identifi|valid"
        + "|c[oó]digo|contrase[nñ]a|inici\\p{L}* (?:de )?sesi[oó]n|acceder|acessar|ingresar"
        + "|код|парол|подтвер|войти|войдите|входа|аутентиф|авториз|одноразов|никому не)"
        + "|\\p{L}(?:passwort|kennwort)|(?<!\\p{L})(?:passwort|kennwort)"
        // Arabic joins its articles and endings on.
        + "|رمز|كود|تحقق|كلمة (?:ال)?(?:مرور|سر)|الرقم السري|تسجيل الدخول|للدخول|تأكيد|لا تشارك");

    private static final Pattern LINK = Pattern.compile("(?i)\\bhttps?://\\S+");

    /**
     * Digits, also in groups, letters with digits, and capitals where a code would stand. Not part of a
     * longer word, an amount or a time. A stranger writes what this reads, so whatever repeats has a bound:
     * without one a long text is slow, or overflows the stack.
     */
    private static final Pattern CODE = Pattern.compile("(?<![\\p{Nd}\\p{L}])(?<!\\p{Nd}[.,:])(?:"
        + "\\p{Nd}{1,12}(?:[ \\u00a0\\u2009\\u202f-]\\p{Nd}{1,12}){1,12}|\\p{Nd}{3,}"
        + "|(?=[A-Z0-9-]{0,16}\\d)[A-Z0-9]{1,8}-[A-Z0-9]{2,8}|[A-Z0-9]{3,4}-[A-Z0-9]{3,4}"
        + "|(?=[a-z]{0,16}\\d)(?=\\d{0,16}[a-z])[A-Za-z0-9]{5,}"
        + "|(?=[A-Z]{0,16}\\d)(?=\\d{0,16}[A-Z])[A-Za-z0-9]{4,}"
        // "[:" would begin a class name on Android.
        + "|(?<=(?:[=:]|\\bis|\\bcode|\\bOTP)[ ]?)[A-Z]{5,10}"
        + ")(?![\\p{Nd}\\p{L}])(?![.,:]\\p{Nd})");

    /** A message that is a code and nothing else: what it is for was said in the one before. */
    private static final Pattern ALONE = Pattern.compile("\\s*(?:\\p{Nd}[ \\u00a0\\u2009\\u202f-]?){3,9}\\p{Nd}\\s*");

    private AssistantLoginCodes() {
    }

    /** Whether a message of {@code who} may hold one. */
    static boolean mayHold(@NonNull String who, @NonNull String text) {
        return speaks(who + "\n" + text) || ALONE.matcher(text).matches();
    }

    static boolean speaks(@NonNull String text) {
        return SPEAKS.matcher(text).find();
    }

    /** {@code text} of a message that {@link #mayHold} a code, without what may be one. */
    @NonNull
    static String hide(@NonNull String text) {
        return CODE.matcher(LINK.matcher(text).replaceAll(HIDDEN)).replaceAll(HIDDEN);
    }
}
