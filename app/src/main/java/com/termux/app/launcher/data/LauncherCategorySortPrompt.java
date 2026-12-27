package com.termux.app.launcher.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.TaiFeaturePlan;
import com.termux.app.launcher.drawer.AppDrawerCategory;
import com.termux.app.launcher.drawer.AppDrawerCategoryList;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure prompt construction and reply parsing for app categorization: no Android, no I/O, no
 * threads, so the half of the feature that actually decides things stays unit-testable.
 *
 * <p>The wording here was benchmarked at 78.8% accuracy on-device (Gemma 4 E4B, 113 real apps).
 * Small edits to phrasing measurably move that number, so treat the literal strings as the
 * artefact and re-benchmark before rewording.
 *
 * <p>Category ids come from the phone's {@link AppDrawerCategoryList}, so the taxonomy has exactly
 * one definition: synthetic categories are skipped because they are computed views ("suggestions",
 * "recently added") that no model may assign an app to, and so are the two Linux groups
 * ({@link AppDrawerCategoryList#offeredToModel}). The built-ins' descriptions live here and are
 * deliberately not string resources: they are prompt text, not UI text, and a localized prompt
 * would change model behaviour. A category the user made is described by its own name, and by
 * the description a suggestion gave it.
 *
 * <p>A description that gave some of its apps to a newer default keeps naming them on a phone that
 * has not taken that default: AI assistants under Work &amp; School, personalisation under Utilities.
 * The figure above predates Devices &amp; Home, Personalisation and the words added with them; the
 * old and new words were compared again on 2026-12-27 (decision 22 of
 * {@code project-docs/active/drawer-categories-natural-2026-12-21.md}).
 */
public final class LauncherCategorySortPrompt {

    private static final Map<String, String> DESCRIPTION_BY_SLUG = buildDescriptions();
    /** Work &amp; School once the AI category takes the assistants. */
    private static final String PRODUCTIVITY_BESIDE_AI =
        "work, documents, notes, email, calendar, cloud storage, learning and school";
    /** Utilities once Personalisation takes the look of the phone. */
    private static final String UTILITIES_BESIDE_PERSONALISATION =
        "system tools, browsers, files, security, developer tools";
    /** The reply cap of one app's answer: a category id, with room for a model that prefixes it with filler. */
    public static final int MAX_TOKENS = 24;

    private LauncherCategorySortPrompt() {
    }

    private static Map<String, String> buildDescriptions() {
        Map<String, String> descriptions = new HashMap<>();
        descriptions.put("social", "messaging, chat, calls, contacts and social networks");
        descriptions.put("productivity",
            "work, documents, notes, email, calendar, cloud storage, learning and school, AI assistants");
        descriptions.put("ai", "AI assistants, chatbots and apps that run AI models");
        descriptions.put("utilities",
            "system tools, browsers, files, security, developer tools, personalisation");
        descriptions.put("devices_home", "headphones and audio gear, watches, smart home, TV remotes, printers, "
            + "car and camera companion apps");
        descriptions.put("personalisation", "launchers, icon packs, wallpapers, widgets, themes and keyboards");
        descriptions.put("games", "games and game platforms");
        descriptions.put("entertainment", "music, video and streaming");
        descriptions.put("shopping_food", "shopping, delivery, food and recipes");
        descriptions.put("finance", "banking, payments and investing");
        // "sport, workouts" added 2026-10-05: on pong E2B went from 15/18 to 17/18 on an 18-app set (it fixed
        // Strava and Calm) with no regressions.
        descriptions.put("health", "health, fitness, sport, workouts and medical");
        descriptions.put("photo_video", "camera, gallery and photo or video editing");
        descriptions.put("travel", "maps, navigation, transport, travel booking, government and local services");
        descriptions.put("information_reading", "news, search, reading, books and reference");
        descriptions.put("other", "anything that fits none of the above");
        return Collections.unmodifiableMap(descriptions);
    }

    /**
     * @return the category slugs a model is offered and may answer with, in the list's order:
     *     synthetic categories and the Linux groups excluded.
     */
    @NonNull
    public static List<String> categorySlugs(@NonNull AppDrawerCategoryList list) {
        ArrayList<String> slugs = new ArrayList<>();
        for (AppDrawerCategory category : list.offeredToModel()) slugs.add(category.slug);
        return Collections.unmodifiableList(slugs);
    }

    /**
     * What a model reads about one category: the built-in's benchmarked words, or the user's. A
     * built-in the person renamed is read by its new name, like one they made: the shipped words
     * would keep filing it as what it was.
     */
    @Nullable
    static String description(@NonNull AppDrawerCategoryList list, @NonNull AppDrawerCategory category) {
        if (category.isBuiltIn() && category.title == null) {
            if (category.equals(AppDrawerCategory.PRODUCTIVITY) && list.has(AppDrawerCategory.AI))
                return PRODUCTIVITY_BESIDE_AI;
            if (category.equals(AppDrawerCategory.UTILITIES) && list.has(AppDrawerCategory.PERSONALISATION))
                return UTILITIES_BESIDE_PERSONALISATION;
            return DESCRIPTION_BY_SLUG.get(category.slug);
        }
        String title = category.title == null ? category.slug : category.title;
        String own = list.description(category.slug);
        return own == null ? title : title + " (" + own + ")";
    }

    /** @return "- slug: description" lines for every category a model is offered, in list order. */
    @NonNull
    static String categoryLines(@NonNull AppDrawerCategoryList list) {
        StringBuilder builder = new StringBuilder();
        for (AppDrawerCategory category : list.offeredToModel()) {
            String description = description(list, category);
            builder.append("- ").append(category.slug);
            // A slug with no description still ships: a bare id beats dropping a whole category.
            if (description != null) builder.append(": ").append(description);
            builder.append("\n");
        }
        return builder.toString();
    }

    /** Prompt for the on-device model, one app per inference. */
    @NonNull
    public static String singleAppPrompt(@NonNull AppDrawerCategoryList list, @NonNull String label,
                                         @NonNull String packageName) {
        return "Assign this Android app to exactly one category.\n"
            + "\n"
            + "Categories:\n"
            + categoryLines(list)
            + "\n"
            + "App name: " + label + "\n"
            + "Package: " + packageName + "\n"
            + "\n"
            + "Answer with the category id only, nothing else.";
    }

    /** A character that continues a word, in any script. */
    private static final String WORD_CHARACTER = "[\\p{L}\\p{M}\\p{N}_]";

    /**
     * Extracts a category id from a free-form model reply.
     *
     * <p>A reply naming Devices &amp; Home or Personalisation on a phone without it means Utilities
     * ({@link AppDrawerCategoryList#standInFor}). "ai" is also an ordinary word, so it does not.
     *
     * <p>Matching is whole-word and case-insensitive, and the earliest match in the reply wins,
     * because small models prefix the answer with filler ("The category is social."). A reply that
     * contains no known id — a bare number, a refusal, invented prose — is a miss and returns null
     * rather than being coerced into a category: benchmarking showed silent coercion produces
     * confidently wrong assignments the user then has to hunt down.
     *
     * @return the matched slug, or null when the reply names no known category.
     */
    @Nullable
    public static String parseCategory(@NonNull AppDrawerCategoryList list, @Nullable String reply) {
        if (reply == null || reply.trim().isEmpty()) return null;
        String best = null;
        int bestIndex = Integer.MAX_VALUE;
        for (String slug : categorySlugs(list)) {
            int at = indexOfWord(reply, slug);
            // Small models write the US spelling back, unless a category of the person's has it.
            if (at < 0 && slug.equals(AppDrawerCategory.PERSONALISATION.slug) && list.fromSlug("personalization") == null)
                at = indexOfWord(reply, "personalization");
            if (at >= 0 && at < bestIndex) {
                bestIndex = at;
                best = slug;
            }
        }
        if (best != null) return best;
        for (String slug : new String[] {AppDrawerCategory.DEVICES_HOME.slug,
            AppDrawerCategory.PERSONALISATION.slug, "personalization"}) {
            AppDrawerCategory standIn = list.standInFor(slug);
            if (standIn != null && indexOfWord(reply, slug) >= 0) return standIn.slug;
        }
        return null;
    }

    /** Where {@code word} first stands whole in {@code reply}, ignoring case, or -1. */
    private static int indexOfWord(@NonNull String reply, @NonNull String word) {
        // The edges keep "social" from matching inside "socialize"; '_' counts as a word character,
        // so multi-word ids like "photo_video" are still matched as one unit. Letters of any
        // script count too. Spelled out because Android rejects the flag that makes \b do this
        // on the JDK.
        Matcher matcher = Pattern.compile(
            "(?<!" + WORD_CHARACTER + ")" + Pattern.quote(word) + "(?!" + WORD_CHARACTER + ")",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(reply);
        return matcher.find() ? matcher.start() : -1;
    }

    // ------------------------------------------------------------------ on-device batches

    /** Apps per on-device request: the category list, most of a prompt, goes once for all of them. */
    public static final int BATCH_SIZE = 8;
    /** Labels are cut to this many characters: a label only hints, and a long one only spends the window. */
    static final int LABEL_MAX_CHARS = 32;
    /** Window left free of prompt and reply: the chat template's turn markers and the estimate's error. */
    static final int WINDOW_MARGIN_TOKENS = 64;
    /** Reply room beyond the answer lines, for a model that opens with a line of its own. */
    static final int REPLY_HEADROOM_TOKENS = 16;

    /**
     * Prompt for the on-device model, several apps per inference: {@link #singleAppPrompt}'s category
     * block once, then one line per app, answered one {@code package: category} line per app.
     */
    @NonNull
    public static String batchPrompt(@NonNull AppDrawerCategoryList list, @NonNull List<AppEntry> apps) {
        StringBuilder builder = new StringBuilder();
        builder.append("Assign each Android app below to exactly one category.\n")
            .append("\n")
            .append("Categories:\n")
            .append(categoryLines(list))
            .append("\n")
            .append("Apps (package name, then the app name in brackets):\n");
        for (AppEntry app : apps) {
            builder.append("- ").append(app.packageName).append(" (").append(shortLabel(app.label)).append(")\n");
        }
        builder.append("\n")
            .append("Answer with one line per app, in the same order, in the form package.name: category_id\n")
            .append("Use only the category ids above. Nothing else.");
        return builder.toString();
    }

    /**
     * A deliberately pessimistic token count for the window arithmetic, since no tokenizer runs on
     * this side: printable ASCII at 2.5 characters a token (package names are the worst English-ish
     * text, near 3), anything else at 2 tokens a character (CJK, emoji).
     */
    static int estimateTokens(@NonNull String text) {
        int ascii = 0;
        int other = 0;
        for (int i = 0; i < text.length(); ) {
            int codePoint = text.codePointAt(i);
            if (codePoint < 0x80) ascii++;
            else other++;
            i += Character.charCount(codePoint);
        }
        return (ascii * 2 + 4) / 5 + 2 * other;
    }

    /** The reply cap of a batch: every app's {@code package: longest_category_id} line, plus headroom. */
    public static int batchMaxTokens(@NonNull AppDrawerCategoryList list, @NonNull List<AppEntry> apps) {
        String longest = "";
        for (String slug : categorySlugs(list)) if (slug.length() > longest.length()) longest = slug;
        int tokens = REPLY_HEADROOM_TOKENS;
        for (AppEntry app : apps) tokens += estimateTokens(app.packageName + ": " + longest + "\n");
        return tokens;
    }

    /** True when the batch's prompt and its reply cap fit app sorting's window with the margin to spare. */
    public static boolean fitsWindow(@NonNull AppDrawerCategoryList list, @NonNull List<AppEntry> apps) {
        return estimateTokens(batchPrompt(list, apps)) + batchMaxTokens(list, apps)
            <= TaiFeaturePlan.SORTING_WINDOW - WINDOW_MARGIN_TOKENS;
    }

    /** The label as a prompt line shows it: one line, at most {@link #LABEL_MAX_CHARS} characters. */
    @NonNull
    static String shortLabel(@NonNull String label) {
        String line = label.replaceAll("[\\p{Cntrl}\\s]+", " ").trim();
        if (line.codePointCount(0, line.length()) <= LABEL_MAX_CHARS) return line;
        return line.substring(0, line.offsetByCodePoints(0, LABEL_MAX_CHARS)).trim();
    }

    /**
     * Reads a batch reply back into package → category slug, as tolerant as a small model needs:
     * bullets, numbering, markdown, case and stray prose are ignored; a line is matched to an asked
     * app by its package (or, failing that, by its label as the prompt showed it), and its category
     * is the first known id after the package, brackets skipped. An app the reply misses, names
     * twice (the first answer stands) or files under an unknown id is simply absent, and a package
     * nobody asked about is never returned.
     */
    @NonNull
    public static Map<String, String> parseBatchReply(@NonNull AppDrawerCategoryList list,
                                                      @Nullable String reply, @NonNull List<AppEntry> asked) {
        Map<String, String> slugByPackage = new LinkedHashMap<>();
        if (reply == null) return slugByPackage;
        Map<String, String> packageByLabel = new HashMap<>();
        Set<String> repeatedLabels = new HashSet<>();
        for (AppEntry app : asked) {
            String label = shortLabel(app.label).toLowerCase(Locale.US);
            if (packageByLabel.put(label, app.packageName) != null) repeatedLabels.add(label);
        }
        for (String label : repeatedLabels) packageByLabel.remove(label);

        for (String rawLine : reply.split("\n")) {
            String line = rawLine.replace("`", "").replace("*", "").trim()
                .replaceFirst("^(?:[-+•>]+|\\d+[.)])\\s*", "");
            if (line.isEmpty()) continue;
            String lower = line.toLowerCase(Locale.US);
            String packageName = null;
            int answerFrom = -1;
            for (AppEntry app : asked) {
                int end = tokenEnd(lower, app.packageName.toLowerCase(Locale.US));
                if (end < 0) continue;
                // The longest package that matches wins: "com.foo" never claims a "com.foo.bar" line.
                if (packageName == null || app.packageName.length() > packageName.length()) {
                    packageName = app.packageName;
                    answerFrom = end;
                }
            }
            String answer;
            if (packageName != null) {
                answer = lower.substring(answerFrom);
            } else {
                int colon = line.lastIndexOf(':');
                if (colon < 0) continue;
                String key = line.substring(0, colon).replaceAll("\\([^)]*\\)", " ").replace("\"", "").trim();
                packageName = packageByLabel.get(key.toLowerCase(Locale.US));
                if (packageName == null) continue;
                answer = line.substring(colon + 1);
            }
            if (slugByPackage.containsKey(packageName)) continue;
            // A label echoed in brackets ("(Games Hub)") must not answer for the app.
            String slug = parseCategory(list, answer.replaceAll("\\([^)]*\\)", " "));
            if (slug != null) slugByPackage.put(packageName, slug);
        }
        return slugByPackage;
    }

    /** True when {@code text} holds {@code packageName} as a whole package, not inside a longer one. */
    static boolean containsPackage(@NonNull String text, @NonNull String packageName) {
        return tokenEnd(text, packageName) >= 0;
    }

    /** The end of {@code needle}'s first whole-token occurrence in {@code text}, or -1. */
    private static int tokenEnd(@NonNull String text, @NonNull String needle) {
        if (needle.isEmpty()) return -1;
        for (int at = text.indexOf(needle); at >= 0; at = text.indexOf(needle, at + 1)) {
            int end = at + needle.length();
            if ((at == 0 || !packageChar(text.charAt(at - 1)))
                && (end == text.length() || !packageChar(text.charAt(end)) || endsSentence(text, end))) {
                return end;
            }
        }
        return -1;
    }

    private static boolean packageChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '.';
    }

    /** A full stop after a package that no package character follows ends the sentence, not the name. */
    private static boolean endsSentence(@NonNull String text, int at) {
        return text.charAt(at) == '.' && (at + 1 == text.length() || !packageChar(text.charAt(at + 1)));
    }

    /**
     * Prompt the user copies into an external AI chat when they would rather not run the on-device
     * model. The reply format is the same one {@link LauncherCategoryFile} already parses, so the
     * user can also paste the answer straight into {@code app-categories.conf}.
     */
    @NonNull
    public static String pasteablePrompt(@NonNull AppDrawerCategoryList list, @NonNull List<AppEntry> apps) {
        StringBuilder builder = new StringBuilder();
        builder.append("Assign every Android app below to exactly one category.\n")
            .append("\n")
            .append("Categories:\n")
            .append(categoryLines(list))
            .append("\n")
            .append("Apps (package name, then a tab, then the app name):\n");
        for (AppEntry app : apps) {
            if (app == null) continue;
            builder.append(app.packageName).append("\t").append(app.label).append("\n");
        }
        builder.append("\n")
            .append("Reply ONLY with this block format, nothing before or after it:\n")
            .append("[category_id]\n")
            .append("package.name.one\n")
            .append("package.name.two\n")
            .append("\n")
            .append("Rules:\n")
            .append("- Use only the category ids listed above as section names.\n")
            .append("- Every app above must appear exactly once, under exactly one category.\n")
            .append("- Copy package names character for character; never invent a package name.\n")
            .append("- Do not add comments, explanations, numbering or markdown fences.");
        return builder.toString();
    }

    /**
     * Parses a pasted reply back into package → category slug.
     *
     * <p>Reuses {@link LauncherCategoryFile#parse} — the reply shape is exactly that file's
     * grammar, and that parser already never throws on junk lines, so stray prose around the
     * blocks degrades into ignored lines instead of a failed import.
     *
     * <p>Two filters run on top of it. Sections naming a category the prompt does not offer are dropped, and any
     * package the caller did not list is dropped: fabricated package ids were the dominant failure
     * mode in benchmarking, and an invented id would otherwise land in the config file forever.
     */
    @NonNull
    public static Map<String, String> parsePastedReply(@NonNull AppDrawerCategoryList list,
                                                       @NonNull String reply,
                                                       @NonNull Set<String> knownPackages) {
        Map<String, String> slugByPackage = new LinkedHashMap<>();

        LauncherCategoryFile parsed;
        try {
            parsed = LauncherCategoryFile.parse(new StringReader(withHeadings(list, reply)));
        } catch (IOException ignored) {
            // Unreachable for a StringReader, but the signature declares it.
            return slugByPackage;
        }

        Map<String, String> knownByLowercase = new HashMap<>();
        for (String packageName : knownPackages) {
            if (packageName == null) continue;
            knownByLowercase.put(packageName.trim().toLowerCase(Locale.US), packageName);
        }

        for (Map.Entry<String, List<String>> section : parsed.sections().entrySet()) {
            AppDrawerCategory category = list.resolveName(section.getKey());
            if (category == null) category = list.standInFor(section.getKey());
            if (!list.offered(category)) continue;
            for (String packageName : section.getValue()) {
                String known = knownByLowercase.get(packageName.trim().toLowerCase(Locale.US));
                if (known == null) continue;
                slugByPackage.putIfAbsent(known, category.slug);
            }
        }
        return slugByPackage;
    }

    /**
     * The reply with a line that is only a category id ("utilities", "**utilities**:") made the
     * {@code [utilities]} heading it stands for: small models leave the brackets off.
     */
    @NonNull
    private static String withHeadings(@NonNull AppDrawerCategoryList list, @NonNull String reply) {
        List<String> slugs = new ArrayList<>(categorySlugs(list));
        slugs.add(AppDrawerCategory.DEVICES_HOME.slug);
        slugs.add(AppDrawerCategory.PERSONALISATION.slug);
        StringBuilder out = new StringBuilder(reply.length());
        for (String line : reply.split("\n")) {
            String name = line.replaceAll("[*`#:]", " ").trim().toLowerCase(Locale.ROOT);
            out.append(slugs.contains(name) ? "[" + name + "]" : line).append('\n');
        }
        return out.toString();
    }

    /**
     * Minimal app identity for prompt building, kept separate from {@code LauncherAppEntry} so
     * this class carries no Android types and its tests need no Robolectric.
     */
    public static final class AppEntry {
        @NonNull public final String packageName;
        @NonNull public final String label;

        public AppEntry(@NonNull String packageName, @NonNull String label) {
            this.packageName = packageName;
            this.label = label;
        }
    }
}
