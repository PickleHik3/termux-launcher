package com.termux.app.assistant.web;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The chats' hidden browsers, one for each chat that opened a page. It is named in every command, so nothing is ever
 * done in one the user has open. It closes once its chat has left it alone for a while, but not under the user's eyes.
 */
public final class WebBrowser {
    /** What runs the browser's commands. */
    public interface Program {
        /** What the user has to install first, for the model; null when it is there. */
        @Nullable String missing();

        /**
         * Runs one command to its end, or until {@code cancelled}. {@code mine}: in the user's own profile and not the
         * Assistant's. {@code in}: what it reads, or null.
         */
        @NonNull Ran run(boolean mine, @NonNull List<String> words, @Nullable String in, @NonNull BooleanSupplier cancelled) throws IOException;

        /** Whether the chat still writes its answer, or waits for the user in it. */
        boolean isAtWork(long chatId);

        /** Opens the hidden browser {@code id} in a terminal pane of the chat's; false when that did not open. */
        boolean show(long chatId, boolean mine, @NonNull String id);
    }

    /** How a command ended, and what it printed. */
    public static final class Ran {
        /** The {@link #exit} of one that was ended because it took too long. */
        public static final int LATE = -2;
        public final int exit;
        @NonNull public final String out, err;

        public Ran(int exit, @NonNull String out, @NonNull String err) {
            this.exit = exit;
            this.out = out;
            this.err = err;
        }
    }

    /** What could not be done, for the model. */
    static class Failed extends Exception {
        Failed(@NonNull String why) {
            super(why);
        }
    }

    /** The page waits for a server that has not answered: all there is to tell of it, as the browser still has the page before. */
    static final class Silent extends Failed {
        Silent(@NonNull String why) {
            super(why);
        }
    }

    /** What may have been done, but took too long to tell. */
    private static final class Late extends Failed {
        Late(@NonNull String why) {
            super(why);
        }
    }

    /** A box of the page's that waits for an answer; until then nothing else is done there. */
    static final class Question {
        @NonNull final String text;
        /** Whether it takes words. */
        final boolean asksWords;

        Question(@NonNull String text, boolean asksWords) {
            this.text = text;
            this.asksWords = asksWords;
        }
    }

    /** One chat's. */
    static final class Tab {
        @NonNull final String id;
        /** In the user's own profile, with their sign-ins. */
        final boolean mine;
        /** Null until the first look. */
        @Nullable volatile WebPage page;
        @Nullable volatile Question question;
        /** What the model has read last. */
        @Nullable volatile WebPage told;
        /** What was typed, by the field it went in. It stays when the address changes: the same page may go on under another. */
        @NonNull final Map<String, String> typed = new java.util.concurrent.ConcurrentHashMap<>();
        /** The field typed in last, where Enter goes; null where that is not known. */
        @Nullable volatile String cursor;
        /** The browser's names for the tabs that are this chat's, and for all it was asked about. */
        @NonNull volatile Set<String> its = Collections.emptySet(), known = Collections.emptySet();
        volatile boolean shown;
        /** Where a picture or a frame of the page had not come after the whole wait, and may never; null once all of a page came. */
        @Nullable volatile String unfinished;
        /** The host that has not begun to send the page it goes to; nothing can be seen or done until it does. */
        @Nullable volatile String unanswered;
        volatile long usedMs;

        Tab(@NonNull String id, boolean mine) {
            this.id = id;
            this.mine = mine;
        }
    }

    /**
     * What is asked after each step: how the page stands then. The address is asked for before and after what stands on the
     * page, which may go on to another in between. The tab comes last: it tells whose page all before it was.
     * With a box of the page's open each of these is refused at once; {@code get url} would wait half a minute.
     */
    private static final List<List<String>> LOOK = Arrays.asList(Arrays.asList("wait", "300"), Arrays.asList("wait", "--load", "load", "--timeout", "8000"),
        Arrays.asList("eval", WebPage.URL), Arrays.asList("eval", WebPage.TITLE), Arrays.asList("snapshot"), Arrays.asList("webmcp", "list"),
        Arrays.asList("eval", WebPage.URL_AFTER), Arrays.asList("tab", "list"));
    /** The same where the time for all of the page to come was waited already: its words are enough then, also of one it went on to. */
    private static final List<List<String>> LOOK_ON = new ArrayList<>(LOOK);
    static {
        LOOK_ON.set(1, Arrays.asList("wait", "--load", "load", "--timeout", "1000"));
        LOOK_ON.add(1, Arrays.asList("wait", "--load", "domcontentloaded", "--timeout", "8000"));
    }
    /** The same without waiting for anything to load, and without the actions the page offers: asking for them takes a third of a second. */
    private static final List<List<String>> GLANCE = Arrays.asList(LOOK.get(2), LOOK.get(3), LOOK.get(4), LOOK.get(6), LOOK.get(7));
    /** How often the page is looked at again when what was seen was not where the browser is. */
    private static final int LOOKS_MORE = 2;
    private static final long IDLE_MS = 5 * 60_000L, SOON_MS = 10_000L;
    private static final String ID = "browser id: ", UNSEEN = "does not see terminal browser tab", UNANSWERED = " has not answered yet, and ";
    private static final Pattern SILENT = Pattern.compile("^(https?://\\S+)" + UNANSWERED);
    /**
     * How the browser refuses everything but {@code dialog}: a box of the page's that its helper cannot answer, as it came up before
     * it did; and one in another page of the same site, which the browser runs in one with this. The page's own words follow.
     */
    private static final Pattern ASKS = Pattern.compile("(?m)^terminal-browser: A JavaScript \\w+ dialog is blocking the page"),
        HELD = Pattern.compile("(?m)^terminal-browser: tab \\d+ of browser \\S+ (?:is stopped|does not answer while it loads, perhaps) until a question in tab ");

    private final Program program;
    private final LongSupplier clock;
    private final Map<Long, Tab> tabs = new HashMap<>();
    /** The sites each chat may use with the user's sign-ins. */
    private final Map<Long, Set<String>> opened = new HashMap<>();
    private final Object beginning = new Object();
    private boolean begun;
    @Nullable private ScheduledExecutorService closer;

    public WebBrowser(@NonNull Program program) {
        this(program, () -> System.nanoTime() / 1_000_000L);
    }

    @VisibleForTesting
    WebBrowser(@NonNull Program program, @NonNull LongSupplier clock) {
        this.program = program;
        this.clock = clock;
    }

    @Nullable
    String missing() {
        return program.missing();
    }

    @Nullable
    synchronized Tab tab(long chatId) {
        return tabs.get(chatId);
    }

    synchronized boolean mayUseMine(long chatId, @NonNull String site) {
        Set<String> sites = opened.get(chatId);
        return sites != null && sites.contains(site);
    }

    /** Goes to {@code url}, in the chat's page or a new one. The user has been asked about {@code mine}. */
    void open(long chatId, @NonNull String url, boolean mine, @NonNull BooleanSupplier cancelled) throws IOException, Failed {
        if (mine) {
            synchronized (this) {
                opened.computeIfAbsent(chatId, none -> new HashSet<>()).add(WebAddress.site(url));
            }
        }
        Tab tab = tab(chatId);
        if (tab != null && tab.mine != mine) {
            close(chatId);
            tab = null;
        }
        if (tab == null) {
            leftOver(cancelled);
            Ran ran = program.run(mine, Arrays.asList("--headless", "about:blank"), null, cancelled);
            int at = ran.out.indexOf(ID);
            if (ran.exit != 0 || at < 0) throw new Failed("The browser did not start" + said(ran));
            tab = new Tab(ran.out.substring(at + ID.length()).trim().split("\\s", 2)[0], mine);
            tab.usedMs = clock.getAsLong();
            synchronized (this) {
                tabs.put(chatId, tab);
                if (closer == null) {
                    closer = Executors.newSingleThreadScheduledExecutor(run -> {
                        Thread thread = new Thread(run, "web-closer");
                        thread.setDaemon(true);
                        return thread;
                    });
                    closer.scheduleWithFixedDelay(this::closeIdle, 60, 60, TimeUnit.SECONDS);
                }
            }
        }
        WebPage before = tab.page;
        try {
            step(chatId, Collections.singletonList(Arrays.asList("goto", url)), LOOK_ON, cancelled);
        } catch (Failed e) {
            // An older browser says this also of a page that is open and where only a picture or a frame never comes.
            WebPage now = tab.page;
            if (now == null || now.url.equals("about:blank") || before != null && now.isAt(before.url) || !isLate(String.valueOf(e.getMessage()))) throw e;
        }
    }

    /** What an earlier launcher process of the phone's left open in the Assistant's own profile: nobody knows it any more. */
    private void leftOver(BooleanSupplier cancelled) throws IOException {
        synchronized (beginning) {
            if (begun) return;
            // An older browser says that it stopped before it has: until then it would take the next page, and end with it.
            for (int asked = 0; asked < 10 && !cancelled.getAsBoolean(); asked++)
                if (program.run(false, Collections.singletonList("shutdown"), null, cancelled).out.contains("no daemon running")) break;
            begun = true;
        }
    }

    /** Does {@code commands} in the chat's page and looks at it; the answer of each. One that failed is thrown once the page was looked at. */
    @NonNull
    List<JSONObject> step(long chatId, @NonNull List<List<String>> commands, @NonNull BooleanSupplier cancelled) throws IOException, Failed {
        return step(chatId, commands, look(needed(chatId)), cancelled);
    }

    /** As {@link #step} with {@code asking}, which changes nothing: how the page stands at once, right before something is done. */
    @NonNull
    List<JSONObject> glance(long chatId, @NonNull List<List<String>> asking, @NonNull BooleanSupplier cancelled) throws IOException, Failed {
        return step(chatId, asking, GLANCE, cancelled);
    }

    private List<JSONObject> step(long chatId, List<List<String>> commands, List<List<String>> look, BooleanSupplier cancelled) throws IOException, Failed {
        Tab tab = needed(chatId);
        List<List<String>> all = new ArrayList<>(commands);
        all.addAll(look);
        List<JSONObject> answers;
        try {
            answers = batch(chatId, tab, all, cancelled);
        } catch (Late e) {
            // A box that came up meanwhile can hold all of it up, here or in another page of the site. It may hold this up too, so not for long.
            long until = clock.getAsLong() + SOON_MS;
            try {
                if (question(chatId, tab, () -> cancelled.getAsBoolean() || clock.getAsLong() > until) == null) throw e;
            } catch (Failed why) {
                throw clock.getAsLong() > until ? e : why;
            }
            answers = Collections.emptyList();
        }
        String failed = null;
        for (int i = 0; i < commands.size() && failed == null; i++) failed = problem(answers, i);
        boolean opens = !commands.isEmpty() && commands.get(0).get(0).equals("goto");
        Map<String, JSONObject> told = seen(tab, look, opens || look == LOOK, answers.subList(Math.min(commands.size(), answers.size()), answers.size()));
        for (int more = 0; !isIts(tab, told, cancelled) || !isOne(told); more++) {
            if (more == LOOKS_MORE) throw new Failed("The page did not answer. Wait, then look again.");
            List<List<String>> again = look(tab);
            told = seen(tab, again, again == LOOK, batch(chatId, tab, again, cancelled));
        }
        tab.question = told.containsKey("snapshot") ? null : question(chatId, tab, cancelled);
        // The browser knows the address where its helper is let do nothing.
        JSONObject its = tab.question == null || told.containsKey("tab") ? null : listed(tab, cancelled);
        if (its != null) told.put("tab", its);
        WebPage before = tab.page, now = told.isEmpty() && tab.question == null ? before : new WebPage(told, before, !tab.mine);
        if (now != null && (before == null || !now.isAt(before.url))) tab.cursor = null;
        tab.page = now;
        if (tab.unanswered != null && tab.question == null) {
            String silent = tab.unanswered + UNANSWERED + "nothing can be read or done here until it does. Wait, then look again, or open another address.";
            throw new Silent(failed == null ? silent : failed.contains(UNANSWERED) ? failed : failed + "\n" + silent);
        }
        if (failed != null && tab.question == null) throw new Failed(failed);
        if (tab.question == null && !told.containsKey("snapshot")) throw new Failed("The page did not answer. Wait, then look again.");
        return answers.subList(0, Math.min(commands.size(), answers.size()));
    }

    private static List<List<String>> look(Tab tab) {
        WebPage page = tab.page;
        String unfinished = tab.unfinished;
        return page != null && unfinished != null && page.isAt(unfinished) ? LOOK_ON : LOOK;
    }

    /** What the look's answers say, each by its command's name, or by what was asked. {@code whole}: the page had all the time it gets to come. */
    private static Map<String, JSONObject> seen(Tab tab, List<List<String>> look, boolean whole, List<JSONObject> answers) {
        Map<String, JSONObject> told = new HashMap<>();
        boolean late = false;
        tab.unanswered = null;
        for (int i = 0; i < Math.min(look.size(), answers.size()); i++) {
            JSONObject result = answers.get(i).optJSONObject("result");
            boolean done = answers.get(i).optBoolean("success");
            if (done && result != null) told.put(look.get(i).get(look.get(i).get(0).equals("eval") ? 1 : 0), result);
            // What else is asked may carry words of the page's.
            Matcher silent = SILENT.matcher(done || !look.get(i).contains("snapshot") ? "" : answers.get(i).optString("error"));
            if (silent.find()) tab.unanswered = WebAddress.host(silent.group(1));
            if (!look.get(i).contains("load")) continue;
            late = isLate(answers.get(i).optString("error"));
            if (done) tab.unfinished = null;
        }
        JSONObject at = told.get(WebPage.URL);
        if (late && whole && at != null) tab.unfinished = at.optString("result");
        return told;
    }

    /** Whether all that was seen is of one site, and not half of the page before. The address it had last stays in {@code told}. */
    private static boolean isOne(Map<String, JSONObject> told) {
        JSONObject list = told.get("snapshot"), first = told.get(WebPage.URL), last = told.remove(WebPage.URL_AFTER);
        if (list == null) return true;
        if (last == null) {
            // A box of the page's came up meanwhile, and what was seen may be of the page before it.
            told.keySet().retainAll(Collections.singleton("tab"));
            return true;
        }
        String site = WebAddress.site(last.optString("result")), its = list.optString("origin");
        if (first == null || !site.equals(WebAddress.site(first.optString("result"))) || !its.isEmpty() && !site.equals(WebAddress.site(its))) return false;
        told.put(WebPage.URL, last);
        return true;
    }

    /**
     * Whether what was seen is the page this chat's browser is at. Several commands run in the tab they began in: not in one
     * that a link opened meanwhile, and nowhere when the page closed itself. The list has the tabs of all browsers of the
     * profile, also of other chats and the user's own; only the chat's are left in {@code told}.
     */
    private boolean isIts(Tab tab, Map<String, JSONObject> told, BooleanSupplier cancelled) throws IOException {
        JSONObject answer = told.get("tab");
        JSONArray all = answer == null ? null : answer.optJSONArray("tabs");
        // A box of the page's lets nothing be seen.
        if (all == null) return !told.containsKey("snapshot");
        Set<String> open = new HashSet<>();
        String now = null;
        for (int i = 0; i < all.length(); i++) {
            String each = all.optJSONObject(i).optString("targetId");
            open.add(each);
            if (all.optJSONObject(i).optBoolean("active")) now = each;
        }
        boolean goesOn = false;
        if (!tab.known.containsAll(open)) {
            JSONObject browser = listed(tab, cancelled);
            if (browser == null) return false;
            JSONArray tabs = browser.optJSONArray("tabs");
            Set<String> its = new HashSet<>();
            for (int i = 0; tabs != null && i < tabs.length(); i++) its.add(tabs.optJSONObject(i).optString("targetId"));
            goesOn = !tab.its.isEmpty() && !tab.its.containsAll(its);
            tab.its = its;
            tab.known = open;
        }
        if (goesOn || now == null || !tab.its.contains(now)) return false;
        JSONArray kept = new JSONArray();
        for (int i = 0; i < all.length(); i++) if (tab.its.contains(all.optJSONObject(i).optString("targetId"))) kept.put(all.optJSONObject(i));
        told.put("tab", new JSONObject(Collections.singletonMap("tabs", kept)));
        return true;
    }

    /** Whether the page still asks what it was seen to ask. */
    boolean stillAsks(long chatId, @NonNull Question question, @NonNull BooleanSupplier cancelled) throws IOException, Failed {
        Question now = question(chatId, needed(chatId), cancelled);
        return now != null && now.text.equals(question.text) && now.asksWords == question.asksWords;
    }

    /** Closes the tab the chat is in; the browser goes on in the one before. Its helper would close the page and leave the browser with a dead tab. */
    void leaveTab(long chatId, @NonNull BooleanSupplier cancelled) throws IOException, Failed {
        Tab tab = needed(chatId);
        Ran ran = program.run(tab.mine, Arrays.asList("action", "--browser", tab.id, "--", "tab", "close"), null, cancelled);
        if (ran.exit != 0) throw new Failed("The tab did not close" + said(ran));
    }

    @Nullable
    private Question question(long chatId, Tab tab, BooleanSupplier cancelled) throws IOException, Failed {
        Ran ran = act(tab, Arrays.asList("dialog", "status", "--json"), null, cancelled);
        try {
            JSONObject box = new JSONObject(ran.out.trim()).optJSONObject("data");
            return box == null || !box.optBoolean("hasDialog") ? null : new Question(box.optString("message"), "prompt".equals(box.optString("type")));
        } catch (JSONException e) {
            throw silent(chatId, tab, ran);
        }
    }

    /** Answers what the page asks, with {@code text} where it asks for words, and looks at it. */
    void answer(long chatId, boolean yes, @NonNull String text, @NonNull BooleanSupplier cancelled) throws IOException, Failed {
        Tab tab = needed(chatId);
        List<String> words = !yes ? Arrays.asList("dialog", "dismiss") : text.isEmpty() ? Arrays.asList("dialog", "accept") : Arrays.asList("dialog", "accept", text);
        boolean taken = true;
        try {
            List<JSONObject> done = batch(chatId, tab, Collections.singletonList(words), cancelled);
            // A box its helper does not know takes its answer only by itself. Another may have come up by now.
            if (done.isEmpty()) taken = (!yes || tab.question != null && stillAsks(chatId, tab.question, cancelled)) && act(tab, words, null, cancelled).exit == 0;
            else taken = problem(done, 0) == null;
        } catch (Late e) {
            // Never again: another box may be open by now, which nobody has read.
        }
        step(chatId, Collections.emptyList(), cancelled);
        if (!taken && tab.question == null) throw new Failed("The page asks nothing any more, and the answer was not used. Look again.");
    }

    @NonNull
    private Tab needed(long chatId) throws Failed {
        Tab tab = tab(chatId);
        if (tab == null) throw new Failed("No page is open. Open one first.");
        tab.usedMs = clock.getAsLong();
        return tab;
    }

    /** Several commands in one start of the browser's program, which takes a second on a phone. They go in as text it reads: no other program sees them. */
    private List<JSONObject> batch(long chatId, Tab tab, List<List<String>> commands, BooleanSupplier cancelled) throws IOException, Failed {
        JSONArray in = new JSONArray();
        for (List<String> each : commands) in.put(new JSONArray(each));
        Ran ran = act(tab, Arrays.asList("batch", "--json"), in.toString(), cancelled);
        try {
            JSONArray out = new JSONArray(ran.out.trim());
            List<JSONObject> answers = new ArrayList<>();
            for (int i = 0; i < out.length(); i++) answers.add(out.getJSONObject(i));
            return answers;
        } catch (JSONException e) {
            // None of them was done.
            if (ASKS.matcher(ran.err).find()) return Collections.emptyList();
            throw silent(chatId, tab, ran);
        }
    }

    /** Has the browser do {@code words} in the page it shows. */
    private Ran act(Tab tab, List<String> words, @Nullable String in, BooleanSupplier cancelled) throws IOException, Failed {
        List<String> all = new ArrayList<>(Arrays.asList("action", "--browser", tab.id, "--"));
        all.addAll(words);
        Ran ran = program.run(tab.mine, all, in, cancelled);
        // Its helper may hear of a new tab a little late. Nothing was done then.
        for (int more = 0; more < 2 && ran.exit != 0 && ran.err.contains(UNSEEN) && !cancelled.getAsBoolean(); more++) ran = program.run(tab.mine, all, in, cancelled);
        tab.usedMs = clock.getAsLong();
        if (cancelled.getAsBoolean()) throw new Failed("Stopped.");
        return ran;
    }

    /** Why the browser gave no answer that can be read: its time was up, or Android ended it. */
    private Failed silent(long chatId, Tab tab, Ran ran) {
        // It names the command that answers for them, which is not the model's to give.
        if (HELD.matcher(ran.err).find()) {
            return new Failed("Another open page of this site asks something, and this one stands still until that is answered. "
                + "It may be the user's own or another chat's, so it is not yours to answer: tell the user, or call close and go on without this page.");
        }
        if (ran.err.contains("no browser ") || ran.err.contains("no terminal browsers")) {
            synchronized (this) {
                tabs.remove(chatId, tab);
            }
            return new Failed("The page was closed meanwhile. Open it again.");
        }
        String why = "The browser did not answer" + said(ran);
        return ran.exit == Ran.LATE ? new Late(why) : new Failed(why);
    }

    private static boolean isLate(String error) {
        return error.contains("Operation timed out");
    }

    @Nullable
    private static String problem(@NonNull List<JSONObject> answers, int at) {
        if (at >= answers.size()) return "Not done.";
        JSONObject its = answers.get(at);
        return its.optBoolean("success") ? null : its.isNull("error") ? "Not done." : "Not done: " + its.optString("error");
    }

    private static String said(Ran ran) {
        String all = (ran.err + "\n" + ran.out).trim();
        return all.isEmpty() ? "." : ": " + (all.length() > 600 ? all.substring(0, 600) + "…" : all);
    }

    /** Shows the chat's page to the user, in a pane. */
    void show(long chatId) throws Failed {
        Tab tab = needed(chatId);
        if (!program.show(chatId, tab.mine, tab.id)) throw new Failed("The pane did not open. Tell the user.");
        tab.shown = true;
    }

    /** Closes the chat's page, if it has one. Off the main thread. */
    public void close(long chatId) {
        Tab tab;
        synchronized (this) {
            tab = tabs.remove(chatId);
        }
        if (tab != null) end(tab);
    }

    /** Closes the pages of all chats. Off the main thread. */
    public void closeAll() {
        List<Tab> all;
        synchronized (this) {
            all = new ArrayList<>(tabs.values());
            tabs.clear();
        }
        for (Tab each : all) end(each);
    }

    /** The chat is gone, and what the user allowed it. */
    public void forget(long chatId) {
        synchronized (this) {
            opened.remove(chatId);
        }
        close(chatId);
    }

    private void end(Tab tab) {
        try {
            program.run(tab.mine, Arrays.asList("close", tab.id), null, () -> false);
        } catch (IOException e) {
            // It closes by itself later.
        }
    }

    @VisibleForTesting
    void closeIdle() {
        Map<Long, Tab> idle = new HashMap<>();
        synchronized (this) {
            for (Map.Entry<Long, Tab> each : tabs.entrySet()) if (clock.getAsLong() - each.getValue().usedMs >= IDLE_MS) idle.put(each.getKey(), each.getValue());
        }
        for (Map.Entry<Long, Tab> each : idle.entrySet()) {
            Tab tab = each.getValue();
            // A form that is filled in waits as long as the question about it does.
            if (program.isAtWork(each.getKey()) && staysOpen(tab) || tab.shown && isSeen(tab)) {
                tab.usedMs = clock.getAsLong();
                continue;
            }
            synchronized (this) {
                // It may have been used while this one looked.
                if (clock.getAsLong() - tab.usedMs < IDLE_MS || !tabs.remove(each.getKey(), tab)) continue;
            }
            end(tab);
        }
        synchronized (this) {
            if (!tabs.isEmpty() || closer == null) return;
            closer.shutdown();
            closer = null;
        }
    }

    /** Uses the browser, which closes by itself else; false when it is gone. */
    private boolean staysOpen(Tab tab) {
        try {
            Ran ran = program.run(tab.mine, Arrays.asList("action", "--browser", tab.id, "--", "dialog", "status"), null, () -> false);
            return ran.exit == 0 || HELD.matcher(ran.err).find();
        } catch (IOException e) {
            return false;
        }
    }

    /** Whether a pane shows it now. */
    private boolean isSeen(Tab tab) {
        try {
            JSONObject its = listed(tab, () -> false);
            return its != null && its.optBoolean("attached");
        } catch (IOException e) {
            // Then it is as good as unseen.
            return false;
        }
    }

    /** What the browser tells about the chat's; null when it doesn't. */
    @Nullable
    private JSONObject listed(Tab tab, BooleanSupplier cancelled) throws IOException {
        try {
            JSONArray all = new JSONObject(program.run(tab.mine, Arrays.asList("ls", "--all", "--json"), null, cancelled).out).optJSONArray("browsers");
            for (int i = 0; all != null && i < all.length(); i++) if (tab.id.equals(all.getJSONObject(i).optString("key"))) return all.getJSONObject(i);
        } catch (JSONException e) {
            // It was ended before it could tell.
        }
        return null;
    }
}
