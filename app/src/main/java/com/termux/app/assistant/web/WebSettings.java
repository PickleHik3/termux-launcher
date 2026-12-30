package com.termux.app.assistant.web;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

/** Whether chats are offered the browser. In a file of its own and no launcher setting: what can change those must not switch this on. */
public final class WebSettings {
    private static final String FILE = "assistant_web", ON = "on";

    private final SharedPreferences store;

    public WebSettings(@NonNull Context context) {
        store = context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public boolean isOn() {
        return store.getBoolean(ON, false);
    }

    public void setOn(boolean on) {
        store.edit().putBoolean(ON, on).apply();
    }
}
