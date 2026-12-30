package com.termux.app.assistant.phone;

import androidx.annotation.NonNull;

import com.termux.app.assistant.act.ActWords;
import com.termux.app.assistant.act.Acts;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Screens as {@code ScreenDriver} sends them, and the words the app ships. */
final class PhoneFixtures {
    private PhoneFixtures() {
    }

    static Acts acts() throws IOException {
        return new Acts(new ActWords(new InputStreamReader(new FileInputStream("src/main/assets/assistant/act-words.txt"), StandardCharsets.UTF_8)));
    }

    static JSONObject node(@NonNull String type, @NonNull String is, @NonNull String text, Object... more) throws JSONException {
        JSONObject node = new JSONObject().put("type", type).put("is", is).put("text", text).put("at", new JSONArray().put(0).put(0).put(100).put(100));
        for (int i = 0; i < more.length; i += 2) node.put((String) more[i], more[i + 1]);
        return node;
    }

    static JSONArray at(int left, int top, int right, int bottom) {
        return new JSONArray().put(left).put(top).put(right).put(bottom);
    }

    static JSONObject shows(@NonNull String app, @NonNull String title, JSONObject... nodes) throws JSONException {
        JSONArray list = new JSONArray();
        for (JSONObject node : nodes) list.put(node);
        return new JSONObject().put("app", app).put("title", title).put("look", 1).put("stop", true).put("nodes", list);
    }

    static PhoneScreen screen(@NonNull String app, JSONObject... nodes) throws JSONException {
        return new PhoneScreen(shows(app, "", nodes));
    }

    static PhoneRules.App app(@NonNull String name, @NonNull String label) {
        return new PhoneRules.App(name, label, false, false, name.contains(".settings"));
    }
}
