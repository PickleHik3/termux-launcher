package com.termux.app.assistant.extensions;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** The host as a test writes it: what it registers, what its hooks say, what its tools do. */
public final class FakeExtensionHost implements ExtensionHost, AssistantExtensions.Hosts {
    /** A handler of one event type, or of a method. */
    public interface Handler {
        JSONObject handle(JSONObject params, Waiting waiting) throws Exception;
    }

    public final JSONArray tools = new JSONArray();
    public final JSONArray commands = new JSONArray();
    /** Event types somebody listens to; a handler in {@link #on} adds its own. */
    public final List<String> events = new ArrayList<>();
    /** By event type, or "execute" and "command". */
    public final Map<String, Handler> on = new HashMap<>();
    /** Every request and note, as "method type". */
    public final List<String> heard = new ArrayList<>();
    public final List<JSONObject> params = new ArrayList<>();
    public final List<JSONObject> sent = new ArrayList<>();
    public int starts;
    public String cannotStart;
    /** Thrown from {@code open}, as a fault of the app's own would be. */
    public RuntimeException fault;
    /** What the host says did not load: {path, error}. */
    public JSONArray errors = new JSONArray();
    /** Of every start, in order. */
    public final List<Listener> listeners = new ArrayList<>();
    private Listener listener;
    private boolean alive;

    public FakeExtensionHost tool(String name, JSONObject annotations) {
        tools.put(object("name", name, "description", name + " things", "parameters", object("type", "object"),
            "annotations", annotations, "exposure", "direct", "defaultActive", true, "path", "/x/" + name + ".ts"));
        return this;
    }

    public FakeExtensionHost on(String event, Handler handler) {
        on.put(event, handler);
        if (!event.equals("execute") && !event.equals("command")) events.add(event);
        return this;
    }

    public static JSONObject object(Object... pairs) {
        return PiMessages.object(pairs);
    }

    public void say(Object... pairs) {
        listener.onMessage(object(pairs));
    }

    public JSONObject paramsOf(String what) {
        for (int i = heard.size() - 1; i >= 0; i--) if (heard.get(i).equals(what)) return params.get(i);
        return null;
    }

    @NonNull
    @Override
    public ExtensionHost start(@NonNull Listener listener, @NonNull BooleanSupplier cancelled) throws IOException {
        if (cannotStart != null) throw new IOException(cannotStart);
        starts++;
        alive = true;
        this.listener = listener;
        listeners.add(listener);
        return this;
    }

    private String heard(String method, JSONObject asked) {
        JSONObject event = asked.optJSONObject("event");
        String what = event == null ? method : method + " " + event.optString("type");
        heard.add(what);
        params.add(asked);
        return event == null ? method : event.optString("type");
    }

    @NonNull
    @Override
    public JSONObject request(@NonNull String method, @NonNull JSONObject asked, @NonNull Waiting waiting) throws IOException {
        if (!alive) throw new IOException("dead");
        try {
            // As over a pipe: what the handler changes is its own copy.
            asked = new JSONObject(asked.toString());
        } catch (JSONException e) {
            throw new IOException(e.getMessage());
        }
        String type = heard(method, asked);
        if (method.equals("open")) {
            if (fault != null) throw fault;
            say("type", "registry", "chat", asked.optLong("chat"), "tools", tools, "commands", commands,
                "events", new JSONArray(events));
            return object("errors", errors);
        }
        Handler handler = on.get(type);
        if (handler == null) return method.equals("event") && type.equals("tool_call")
            ? object("block", false, "input", asked.optJSONObject("event").optJSONObject("input")) : new JSONObject();
        try {
            return handler.handle(asked, waiting);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e.getMessage());
        }
    }

    @Override
    public void note(@NonNull String method, @NonNull JSONObject asked) {
        heard(method, asked);
    }

    @Override
    public void send(@NonNull JSONObject message) {
        try {
            sent.add(new JSONObject(message.toString()));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public boolean alive() {
        return alive;
    }

    @Override
    public void close() {
        alive = false;
        heard.add("shutdown");
        params.add(new JSONObject());
    }

    public void die() {
        alive = false;
    }
}
