package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.widget.builtin.NotificationsWidgetData;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "What did I miss?": what stands under such an answer. A summary has a line for each app that sent
 * something; the other kinds are the launcher's own answers, with what the user can do about it. Pure.
 */
final class AssistantMissed {

    enum Kind {
        SUMMARY,
        /** The model is online: may the notifications be sent there? */
        ASKS,
        /** The user said no to that. */
        KEPT,
        /** The launcher may not read notifications. */
        NO_ACCESS
    }

    /** One app that sent something. */
    static final class App {
        @NonNull final String packageName;
        @NonNull final String name;
        /** Its newest notification, which a tap opens, and what that says. */
        @NonNull final String key;
        @NonNull final String newest;
        /** The model's line; null when it wrote none. */
        @Nullable final String line;

        App(@NonNull String packageName, @NonNull String name, @NonNull String key, @NonNull String newest,
            @Nullable String line) {
            this.packageName = packageName;
            this.name = name;
            this.key = key;
            this.newest = newest;
            this.line = line;
        }

        /** What its row says. */
        @NonNull
        String says() {
            return line == null ? newest : line;
        }
    }

    /** The notifications to sum up, newest app first with the people ahead. */
    static final class Picked {
        @NonNull final List<App> apps = new ArrayList<>();
        /** What each app's notifications say, newest first. */
        @NonNull final List<List<String>> said = new ArrayList<>();
        /** Apps past {@link #MAX_APPS}, by name. */
        @NonNull final List<String> others = new ArrayList<>();
        /** Notifications, however many messages one holds. */
        int count;
        long oldestMs;
        /** All that stands in the shade, these and the ones told before ({@link #idOf}). */
        @NonNull final Set<String> seen = new HashSet<>();
    }

    static final int MAX_APPS = 8;
    private static final int MAX_MESSAGES = 5;
    private static final int READ_CHARS = 1000;
    private static final int MESSAGE_CHARS = 140;

    @NonNull final Kind kind;
    @NonNull final List<App> apps;
    @NonNull final List<String> others;

    AssistantMissed(@NonNull Kind kind, @NonNull List<App> apps, @NonNull List<String> others) {
        this.kind = kind;
        this.apps = Collections.unmodifiableList(new ArrayList<>(apps));
        this.others = Collections.unmodifiableList(new ArrayList<>(others));
    }

    @NonNull
    static AssistantMissed own(@NonNull Kind kind) {
        return new AssistantMissed(kind, Collections.emptyList(), Collections.emptyList());
    }

    /** Whether anything stands under the answer. What can be done about it is offered at the chat's end only. */
    boolean shows(boolean newest) {
        return kind == Kind.SUMMARY ? !apps.isEmpty() : newest || kind == Kind.ASKS;
    }

    // ------------------------------------------------------------------------- the question

    /**
     * The ways to ask it, whole: "how do I turn notifications off" is a question about the app.
     * The languages of the app, and Arabic.
     */
    private static final Pattern ASKS = Pattern.compile(plain("^(?:(?:hey|hi|ok|okay|so|and|please)[, ]+)*(?:"
        + "what(?: did| have|'ve)? i(?:'ve)? miss(?:ed)?"
        + "|(?:did|have) i miss(?:ed)? (?:anything|something|much)"
        + "|catch me up"
        + "|(?:can you |could you )?(?:summari[sz]e|sum up|recap|read|check|go through)(?: me)?(?: all)?(?: my| the| these)?"
        + "(?: new| latest| recent| unread)? notifications?"
        + "|(?:give me )?(?:my |a |the )?notifications? (?:summary|recap)"
        + "|(?:do i have |are there )?any(?: new| unread)? notifications?"
        + "|what(?: are|'s in) my(?: new| latest)? notifications?"
        + "|was (?:habe? ich|ist mir) (?:verpasst|entgangen)"
        + "|habe? ich (?:etwas|was) verpasst"
        + "|fasse? (?:mir )?(?:meine |die )?(?:neuen )?(?:benachrichtigungen|mitteilungen) zusammen"
        + "|(?:meine |neue )?(?:benachrichtigungen|mitteilungen) zusammenfassen"
        + "|qu'est[- ]ce que j'ai (?:manqué|raté|loupé)"
        + "|qu'ai[- ]je (?:manqué|raté|loupé)"
        + "|(?:est[- ]ce que )?j'ai (?:manqué|raté|loupé) quelque chose"
        + "|résume[rz]?(?:[- ]moi)? (?:mes|les) (?:nouvelles )?notifications"
        + "|qué me (?:he perdido|perdí)"
        + "|me (?:he perdido|perdí) algo"
        + "|resum(?:e|ir|eme|a) (?:mis|las) (?:nuevas )?notificaciones"
        + "|o que (?:eu )?perdi"
        + "|(?:eu )?perdi (?:algo|alguma coisa)"
        + "|resum(?:a|e|ir) (?:as )?(?:minhas )?(?:novas )?notificações"
        + "|что я (?:пропустил|пропустила)"
        + "|я (?:что-нибудь|что-то) (?:пропустил|пропустила)"
        + "|что (?:пришло|было)(?: нового)? пока меня не было"
        + "|(?:кратко |вкратце )?(?:перескажи|обобщи|суммируй)(?: мне)?(?: мои| новые)* уведомления"
        + "|(?:ماذا|شنو|وش|ايش|شو) (?:فاتني|فات علي)"
        + "|لخص(?: لي)? (?:الاشعارات|اشعاراتي)"
        + ")(?: please| today| so far| while i was (?:away|out|asleep|gone)| heute| aujourd'hui| hoy| hoje| сегодня| اليوم)*$"));

    /** Lower case, one space between words, no accents, no marks at the end. */
    @NonNull
    private static String plain(@NonNull String text) {
        return Normalizer.normalize(text.toLowerCase(Locale.ROOT).replace('\u2019', '\''), Normalizer.Form.NFD)
            .replaceAll("\\p{M}+", "");
    }

    static boolean asks(@NonNull String question) {
        if (question.length() > 100) return false;
        return ASKS.matcher(plain(question).replaceAll("[?!.,;:…؟¿¡\\s\u00a0\u202f]+", " ").trim()).matches();
    }

    // -------------------------------------------------------------------- what the model gets

    /** One message. Its time alone does not say whether it is new: a message can reach the phone late. */
    @NonNull
    private static String idOf(@NonNull NotificationsWidgetData.Item item) {
        long id = (long) (item.key + item.time).hashCode() << 32 | (item.who + "\n" + item.text).hashCode() & 0xffffffffL;
        return Long.toHexString(id);
    }

    /**
     * Of {@code newestFirst} what is not in {@code told}, by app: those with a message from a person
     * first, then by the newest.
     */
    @NonNull
    static Picked pick(@NonNull List<NotificationsWidgetData.Item> newestFirst, @NonNull String ownPackage,
                       @NonNull Set<String> told) {
        Map<String, List<NotificationsWidgetData.Item>> byApp = new LinkedHashMap<>();
        Set<String> keys = new HashSet<>(), people = new HashSet<>();
        Picked picked = new Picked();
        for (NotificationsWidgetData.Item item : newestFirst) {
            if (item.packageName.equals(ownPackage)) continue;
            String id = idOf(item);
            picked.seen.add(id);
            if (told.contains(id)) continue;
            byApp.computeIfAbsent(item.packageName, p -> new ArrayList<>()).add(item);
            if (item.person) people.add(item.packageName);
            keys.add(item.key);
            picked.oldestMs = picked.oldestMs == 0L ? item.time : Math.min(picked.oldestMs, item.time);
        }
        picked.count = keys.size();
        List<String> order = new ArrayList<>(byApp.keySet());
        order.sort((a, b) -> Boolean.compare(people.contains(b), people.contains(a)));
        for (String app : order) {
            List<NotificationsWidgetData.Item> items = byApp.get(app);
            NotificationsWidgetData.Item newest = items.get(0);
            if (picked.apps.size() == MAX_APPS) {
                picked.others.add(newest.app);
                continue;
            }
            Map<String, Integer> said = new LinkedHashMap<>();
            for (NotificationsWidgetData.Item item : items) said.merge(words(item), 1, Integer::sum);
            List<String> lines = new ArrayList<>();
            for (Map.Entry<String, Integer> each : said.entrySet()) {
                lines.add(each.getValue() == 1 ? each.getKey() : each.getKey() + " (" + each.getValue() + ")");
            }
            picked.apps.add(new App(app, newest.app, newest.key, words(newest), null));
            picked.said.add(lines);
        }
        return picked;
    }

    /** Login codes are hidden whatever the user chose for the history: this goes to a model, and into the chat. */
    @NonNull
    private static String words(@NonNull NotificationsWidgetData.Item item) {
        String who = start(item.who), text = start(item.text);
        if (AssistantLoginCodes.mayHold(who, text)) {
            text = AssistantLoginCodes.hide(text);
            // A title may be the code. A sender is who it came from, often a number.
            if (!item.person || AssistantLoginCodes.speaks(who)) who = AssistantLoginCodes.hide(who);
        }
        return who.isEmpty() || who.equals(item.app) ? text : text.isEmpty() ? who : who + ": " + text;
    }

    /** As much of a message as anyone is told of it; a mail can be a book. */
    @NonNull
    private static String start(@NonNull String text) {
        return text.length() <= READ_CHARS ? text : text.substring(0, READ_CHARS);
    }

    /** The notifications, a line for each app, in at most about {@code tokens}. */
    @NonNull
    static String body(@NonNull Picked picked, int tokens) {
        String body = "";
        for (int messages = MAX_MESSAGES, chars = MESSAGE_CHARS; messages > 0; messages--, chars -= 20) {
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < picked.apps.size(); i++) {
                if (i > 0) out.append('\n');
                out.append(i + 1).append(" (").append(picked.apps.get(i).name).append(')');
                List<String> said = picked.said.get(i);
                for (int m = 0; m < Math.min(messages, said.size()); m++) {
                    String one = said.get(m).replace('|', '/').replaceAll("\\s+", " ");
                    out.append(m == 0 ? " " : " | ").append(one.length() <= chars ? one : one.substring(0, chars) + "…");
                }
            }
            body = out.toString();
            if (ContextFitter.estimateTokens(body) <= tokens) break;
        }
        return body;
    }

    // ------------------------------------------------------------------------ what it answers

    /** An answer, as far as it has come. */
    static final class Read {
        /** What waits for the user: "" for nothing, null while the model has not said. */
        @Nullable String now;
        /** By app; null where there is no line. */
        @NonNull final String[] lines;

        Read(int apps) {
            lines = new String[apps];
        }
    }

    private static final Pattern NOW = Pattern.compile("^(?:now|jetzt|maintenant|ahora|agora|сейчас|الآن)\\s*[:：]\\s*(.*)$",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern NUMBERED = Pattern.compile("^(\\d{1,2})\\s*(?:\\([^)]*\\)\\s*[:.]?|[:.)])\\s*(.*)$");
    private static final Pattern NOTHING = Pattern.compile(
        "^(?:nothing|none|nichts|rien|nada|ничего|لا شيء|لا يوجد)(?:[ .!].{0,30})?$",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** Reads {@code answer}; until it is {@code whole}, its last line is still being written. */
    @NonNull
    static Read read(@NonNull String answer, @NonNull List<App> apps, boolean whole) {
        Read read = new Read(apps.size());
        int app = 0;
        String[] lines = answer.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            boolean ended = whole || i < lines.length - 1;
            String line = lines[i].replace("**", "").replaceFirst("^[\\s#*•-]+", "").trim();
            if (line.isEmpty()) continue;
            Matcher numbered = NUMBERED.matcher(line);
            if (numbered.matches()) {
                app = Integer.parseInt(numbered.group(1));
                line = numbered.group(2).trim();
            } else {
                Matcher now = NOW.matcher(line);
                if (now.matches()) {
                    String says = now.group(1).trim();
                    // "Nothing" may still become "Nothing from Sara yet".
                    if (read.now == null && (ended || !NOTHING.matcher(says).matches() && !says.isEmpty())) {
                        read.now = NOTHING.matcher(says).matches() ? "" : says;
                    }
                    continue;
                }
                // Without the word it is known for the first line once that has ended.
                if (app == 0) {
                    if (ended && read.now == null) read.now = NOTHING.matcher(line).matches() ? "" : line;
                    continue;
                }
            }
            // A small model may write the app's name on the numbered line and what it says under it.
            if (!ended || app < 1 || app > apps.size() || read.lines[app - 1] != null) continue;
            String name = apps.get(app - 1).name;
            if (line.regionMatches(true, 0, name, 0, name.length())) {
                String rest = line.substring(name.length()).trim();
                if (rest.isEmpty() || rest.startsWith(":")) line = rest.isEmpty() ? "" : rest.substring(1).trim();
            }
            if (!line.isEmpty()) read.lines[app - 1] = line;
        }
        return read;
    }

    /** With what {@code read} says of the apps; before it is {@code whole}, only the apps it has a line for. */
    @NonNull
    AssistantMissed with(@NonNull Read read, boolean whole) {
        List<App> told = new ArrayList<>();
        for (int i = 0; i < apps.size(); i++) {
            App app = apps.get(i);
            if (whole || read.lines[i] != null) told.add(new App(app.packageName, app.name, app.key, app.newest, read.lines[i]));
        }
        return new AssistantMissed(kind, told, whole ? others : Collections.emptyList());
    }

    /** What a later question's model is told it answered; null when it answered nothing from the notifications. */
    @Nullable
    String told(@NonNull String now) {
        if (kind != Kind.SUMMARY) return null;
        StringBuilder out = new StringBuilder(now);
        for (App app : apps) out.append('\n').append(app.name).append(": ").append(app.says());
        return out.toString();
    }

    // ------------------------------------------------------------------------------ stored

    @NonNull
    String toJson() {
        try {
            JSONArray all = new JSONArray();
            for (App app : apps) {
                all.put(new JSONObject().put("package", app.packageName).put("name", app.name).put("key", app.key)
                    .put("newest", app.newest).putOpt("line", app.line));
            }
            return new JSONObject().put("missed", kind.name()).put("apps", all)
                .put("others", new JSONArray(others)).toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Whether {@code card} is of this kind, also one that cannot be read. */
    static boolean isCard(@Nullable String card) {
        return card != null && card.contains("\"missed\":");
    }

    /** What {@code card} holds of this kind; null for a settings card, or none. */
    @Nullable
    static AssistantMissed fromJson(@Nullable String card) {
        if (!isCard(card)) return null;
        try {
            JSONObject o = new JSONObject(card);
            List<App> apps = new ArrayList<>();
            JSONArray all = o.getJSONArray("apps");
            for (int i = 0; i < all.length(); i++) {
                JSONObject app = all.getJSONObject(i);
                apps.add(new App(app.getString("package"), app.getString("name"), app.getString("key"),
                    app.getString("newest"), app.has("line") ? app.getString("line") : null));
            }
            List<String> others = new ArrayList<>();
            JSONArray more = o.getJSONArray("others");
            for (int i = 0; i < more.length(); i++) others.add(more.getString(i));
            return new AssistantMissed(Kind.valueOf(o.getString("missed")), apps, others);
        } catch (JSONException | IllegalArgumentException e) {
            return null;
        }
    }
}
