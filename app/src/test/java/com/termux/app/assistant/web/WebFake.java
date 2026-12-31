package com.termux.app.assistant.web;

import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A browser that answers as the real one was seen to, over pages written as it lists them. */
public final class WebFake implements WebBrowser.Program {
    private static final Pattern ELEMENT = Pattern.compile("^ *- (\\w+)(?: \"((?:[^\"\\\\]|\\\\.)*)\")? \\[(?:[^\\]]*, )?ref=(e\\d+)");

    final Map<String, String> pages = new HashMap<>();
    /** What an element of the page now does, by its ref; and fields that hold a password. */
    final Map<String, Runnable> does = new HashMap<>();
    final Set<String> passwords = new HashSet<>();
    final Map<String, String> names = new HashMap<>();
    /** What a page wrote as an element's name, where the list has it without what nobody sees. */
    final Map<String, String> raw = new HashMap<>();
    final Map<String, JSONArray> offers = new HashMap<>();
    /** Every command that did something, and every start of the program. */
    public final List<String> done = new ArrayList<>();
    final List<String> started = new ArrayList<>();
    /** What of the page was waited for, and how long at most. */
    final List<String> waited = new ArrayList<>();
    @Nullable String missing, dialog;
    boolean dies, attached, atWork;
    /** The box came up before the browser's helper did; one in another page of the site stops this one. */
    boolean early, held;
    /** What the page asks while it loads, which holds the next commands up until their time is up. */
    @Nullable String whileLoading;
    boolean slow;
    /** What happens right after the page's box was asked for. */
    @Nullable Runnable afterAsked;
    /** Happens once, after a look has the address and before it has the list. */
    @Nullable Runnable between;
    String url = "about:blank";
    int tabs = 1, browsers;
    /** The tab a call began in: it stays there, also when a link opens another. */
    private int in;
    private String opener = url;
    /** The page before one whose server does not answer. */
    private String came = url;
    /** How often its helper has not heard of the tab yet. */
    int late;
    /** How often a browser of an earlier launcher still answers after it was told to stop. */
    int leftOver;
    /** How many of the next looks end in a tab that another browser opened meanwhile. */
    int astray;

    /** The Assistant's tool with all its rules, over {@link #shop}. */
    public static WebTool tool(@NonNull android.content.Context app, @NonNull WebFake web, @NonNull BooleanSupplier on) {
        return new WebTool(new WebBrowser(web), com.termux.app.assistant.act.Acts.of(app), said(), on, () -> true);
    }

    /** Each line says which it is, and with what. */
    static WebTool.Words said() {
        return (WebTool.Words) java.lang.reflect.Proxy.newProxyInstance(WebFake.class.getClassLoader(), new Class<?>[] {WebTool.Words.class},
            (proxy, method, args) -> method.getName() + (args == null ? "" : " " + java.util.Arrays.toString(args)));
    }

    public static WebFake shop() {
        WebFake web = new WebFake();
        web.pages.put("https://shop.example/", "- banner\n  - searchbox \"Search products\" [ref=e9]\n  - button \"Search\" [ref=e10]\n- main\n  - heading \"Blue mug\" [level=1, ref=e1]\n  - paragraph\n"
            + "    - StaticText \"A mug for 350 ml. 4.500 KD.\"\n  - button \"Add to cart\" [ref=e2]\n  - button \"Buy now\" [ref=e3]\n  - form\n    - LabelText\n      - StaticText \"Your message \"\n"
            + "      - textbox \"Your message \" [ref=e15]\n    - textbox \"Password \" [ref=e16]\n    - combobox \"Colour\" [expanded=false, ref=e13]: Blue\n      - MenuListPopup\n"
            + "        - option \"Blue\" [selected, ref=e17]\n        - option \"Red\" [ref=e18]\n    - button \"Go on\" [ref=e14]\n    - button [ref=e20]\n  - generic [ref=e5] clickable [cursor:pointer, onclick]\n"
            + "    - StaticText \"More details\"\n  - button \"Accept all\" [ref=e21]\n  - button \"Off\" [disabled, ref=e22]\n- dialog \"Sure?\"\n  - paragraph\n    - StaticText \"Send this to everyone?\"\n  - button \"Yes\" [ref=e29]");
        web.passwords.add("e16");
        return web;
    }

    /** Writes {@code text} into a field of the page now, as the browser lists it then: its lines as they are, and under them what is inside the field. */
    void write(String ref, String text) {
        String page = pages.get(url);
        Matcher old = Pattern.compile("(?m)^( *)(- [^\\n]*ref=" + ref + "\\])(?:: [\\s\\S]*?\\n\\1  - StaticText \"in it\")?$").matcher(page);
        if (!old.find()) throw new AssertionError(ref);
        pages.put(url, page.substring(0, old.end(2)) + (text.isEmpty() ? "" : ": " + text + "\n" + old.group(1) + "  - StaticText \"in it\"") + page.substring(old.end()));
    }

    @Nullable @Override public String missing() {
        return missing;
    }

    @Override public boolean isAtWork(long chatId) {
        return atWork;
    }

    @Override public boolean show(long chatId, boolean mine, @NonNull String id) {
        done.add("show " + id + (mine ? " mine" : ""));
        return attached = true;
    }

    @NonNull @Override public WebBrowser.Ran run(boolean mine, @NonNull List<String> words, @Nullable String in, @NonNull BooleanSupplier cancelled) {
        started.add(String.join(" ", words) + (mine ? " (mine)" : ""));
        if (words.get(0).equals("--headless")) return new WebBrowser.Ran(0, "browser id: 77-" + ++browsers + "\n", "");
        if (words.get(0).equals("ls")) {
            JSONArray its = new JSONArray();
            try {
                for (int i = 1; i <= tabs; i++) its.put(new JSONObject().put("id", i).put("targetId", "T" + i).put("active", i == tabs).put("url", url));
                return new WebBrowser.Ran(0, new JSONObject().put("browsers", new JSONArray().put(new JSONObject().put("key", "12-1").put("tabs", new JSONArray().put(new JSONObject().put("targetId", "OTHER"))))
                    .put(new JSONObject().put("key", "77-" + browsers).put("attached", attached).put("tabs", its))).toString(), "");
            } catch (JSONException e) {
                throw new AssertionError(e);
            }
        }
        if (words.get(0).equals("shutdown")) return new WebBrowser.Ran(0, leftOver-- > 0 ? "daemon stopped, with 1 open\n" : "no daemon running\n", "");
        if (!words.get(0).equals("action")) return new WebBrowser.Ran(0, "", "");
        if (words.contains("close")) {
            tabs--;
            url = opener;
            return new WebBrowser.Ran(0, "{}", "");
        }
        if (dies) return new WebBrowser.Ran(1, "", "no browser 77-1");
        if (in != null && (slow || whileLoading != null)) {
            if (whileLoading != null) dialog = whileLoading;
            whileLoading = null;
            slow = false;
            return new WebBrowser.Ran(WebBrowser.Ran.LATE, "", "it took longer than a minute");
        }
        if (held) return new WebBrowser.Ran(1, "", "terminal-browser: tab 1 of browser 77-1 is stopped until a question in tab 1 of browser 12-1 is answered: \"Delete it, Ann?\"\n"
            + "answer it with: terminal-browser action --browser 12-1 --tab 1 -- dialog accept\n            or: terminal-browser action --browser 12-1 --tab 1 -- dialog dismiss");
        if (in == null && words.contains("status")) {
            try {
                WebBrowser.Ran told = new WebBrowser.Ran(0, new JSONObject().put("success", true).put("data", new JSONObject().put("hasDialog", dialog != null).put("type", "confirm").put("message", dialog == null ? "" : dialog)).toString(), "");
                if (afterAsked != null) afterAsked.run();
                afterAsked = null;
                return told;
            } catch (JSONException e) {
                throw new AssertionError(e);
            }
        }
        if (in == null && words.contains("dialog")) {
            assertTrue("only then on the command line, where other programs can read it", early);
            done.add(String.join(" ", words.subList(words.indexOf("dialog"), words.size())));
            boolean asked = dialog != null;
            dialog = null;
            early = false;
            return new WebBrowser.Ran(asked ? 0 : 1, "", asked ? "" : "No dialog is showing");
        }
        if (in == null) return new WebBrowser.Ran(0, "{}", "");
        if (early) return new WebBrowser.Ran(1, "", "terminal-browser: A JavaScript confirm dialog is blocking the page: \"" + dialog + "\". Resolve it with `dialog accept` or `dialog dismiss`, then retry.");
        if (late > 0) {
            late--;
            return new WebBrowser.Ran(1, "", "terminal-browser: agent-browser does not see terminal browser tab 1 (" + url + ") yet");
        }
        try {
            this.in = tabs;
            String from = url;
            int had = tabs;
            JSONArray all = new JSONArray(in), out = new JSONArray();
            for (int i = 0; i < all.length(); i++) {
                boolean elsewhere = tabs > this.in && all.getJSONArray(i).getString(0).matches("get|eval|snapshot|webmcp");
                String now = url;
                if (elsewhere) url = from;
                out.put(answer(all.getJSONArray(i)));
                if (elsewhere) url = now;
            }
            if (tabs > had) opener = from;
            return new WebBrowser.Ran(0, out.toString(), "");
        } catch (JSONException e) {
            throw new AssertionError(e);
        }
    }

    private JSONObject answer(JSONArray command) throws JSONException {
        JSONObject out = new JSONObject().put("command", command).put("success", true).put("error", JSONObject.NULL);
        String verb = command.getString(0), first = command.optString(1);
        if (dialog != null && !verb.matches("dialog|tab")) return out.put("success", false).put("error", "A JavaScript confirm dialog is blocking the page").put("result", JSONObject.NULL);
        if (!url.contains("mute")) came = url;
        if (url.contains("broken") && verb.equals("snapshot")) return out.put("success", false).put("error", "CDP command timed out: Accessibility.getFullAXTree").put("result", JSONObject.NULL);
        if (url.contains("mute") && !verb.matches("wait|tab|goto|dialog"))
            return out.put("success", false).put("error", url + " has not answered yet, and this page cannot be used until it does. Wait and try again, or open another address.").put("result", JSONObject.NULL);
        JSONObject result = new JSONObject();
        if (!verb.equals("wait") && !verb.equals("tab") && !verb.equals("get") && !verb.equals("eval") && !verb.equals("snapshot") && !verb.equals("webmcp") && !(verb.equals("dialog") && first.equals("status"))
            || verb.equals("webmcp") && first.equals("invoke") || verb.equals("wait") && first.matches("\\d{4,}")) done.add(command.join(" ").replace("\"", ""));
        switch (verb) {
            case "wait":
                if (!first.equals("--load")) break;
                waited.add(command.getString(2) + " " + command.getString(4));
                if (command.getString(2).equals("load") && url.contains("unfinished"))
                    return out.put("success", false).put("error", "Operation timed out. The page may still be loading or the element may not exist.").put("result", JSONObject.NULL);
                break;
            case "goto":
                if (first.contains("nowhere")) return out.put("success", false).put("error", "Navigation failed: net::ERR_NAME_NOT_RESOLVED").put("result", JSONObject.NULL);
                if (!first.contains("silent")) url = first;
                if (first.contains("mute"))
                    return out.put("success", false).put("error", url + " has not answered yet, and this page cannot be used until it does. Wait and try again, or open another address.").put("result", JSONObject.NULL);
                if (first.contains("silent") || first.contains("unfinished"))
                    return out.put("success", false).put("error", "Operation timed out. The page may still be loading or the element may not exist.").put("result", JSONObject.NULL);
                break;
            case "eval":
                result.put("result", first.endsWith("location.href") ? url : "Title of " + url.length());
                break;
            case "snapshot":
                Runnable turns = between;
                between = null;
                if (turns != null) turns.run();
                String page = astray > 0 ? "- heading \"Somebody else's\" [ref=e1]" : pages.getOrDefault(url, "- main");
                JSONObject refs = new JSONObject();
                for (String line : page.split("\n")) {
                    Matcher element = ELEMENT.matcher(line);
                    if (element.find()) refs.put(element.group(3), new JSONObject().put("role", element.group(1)).put("name", raw.containsKey(element.group(3)) ? raw.get(element.group(3)) : element.group(2) == null ? "" : new JSONArray("[\"" + element.group(2) + "\"]").getString(0)));
                }
                result.put("snapshot", page).put("refs", refs).put("origin", url);
                break;
            case "get":
                String asks = command.getString(3), of = command.getString(2).substring(1);
                result.put("value", asks.equals("type") && passwords.contains(of) ? "password" : asks.equals("name") ? names.getOrDefault(of, "") : JSONObject.NULL);
                break;
            case "tab":
                JSONArray list = new JSONArray();
                for (int i = 1; i <= tabs; i++) list.put(new JSONObject().put("active", i == in && astray == 0).put("targetId", "T" + i).put("url", url.contains("mute") ? came : url));
                list.put(new JSONObject().put("active", astray > 0).put("targetId", "OTHER"));
                if (astray > 0) astray--;
                result.put("tabs", list);
                break;
            case "webmcp":
                if (first.equals("list")) result.put("tools", offers.getOrDefault(url, new JSONArray()));
                else result.put("output", new JSONObject().put("content", "Added mug"));
                break;
            case "dialog":
                if (dialog == null) return out.put("success", false).put("error", "No dialog is showing").put("result", JSONObject.NULL);
                dialog = null;
                break;
            case "click":
                Runnable does = this.does.get(first.substring(1));
                if (does != null) does.run();
                break;
            case "fill":
                write(first.substring(1), command.getString(2));
                break;
            default:
        }
        return out.put("result", result);
    }
}
