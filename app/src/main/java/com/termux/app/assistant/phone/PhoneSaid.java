package com.termux.app.assistant.phone;

import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.app.assistant.act.Acts;
import com.termux.app.assistant.act.Effect;

/** {@link PhoneTool.Words} in the user's language. */
final class PhoneSaid implements PhoneTool.Words {
    private final Context app;

    PhoneSaid(@NonNull Context app) {
        this.app = app;
    }

    @NonNull @Override public String look() {
        return app.getString(R.string.assistant_phone_look);
    }

    @NonNull @Override public String picture(@NonNull String name) {
        return app.getString(R.string.assistant_phone_picture, name);
    }

    @NonNull @Override public String open(@NonNull String name) {
        return app.getString(R.string.assistant_phone_open, name);
    }

    @NonNull @Override public String opened() {
        return app.getString(R.string.assistant_phone_opened);
    }

    @NonNull @Override public String tap(@NonNull String what) {
        return app.getString(R.string.assistant_phone_tap, what);
    }

    @NonNull @Override public String hold(@NonNull String what) {
        return app.getString(R.string.assistant_phone_hold, what);
    }

    @NonNull @Override public String type(@NonNull String text) {
        return app.getString(R.string.assistant_phone_type, Acts.inOneLine(text));
    }

    @NonNull @Override public String enter() {
        return app.getString(R.string.assistant_phone_enter);
    }

    @NonNull @Override public String scroll() {
        return app.getString(R.string.assistant_phone_scroll);
    }

    @NonNull @Override public String back() {
        return app.getString(R.string.assistant_phone_back);
    }

    @NonNull @Override public String waits() {
        return app.getString(R.string.assistant_phone_wait);
    }

    @NonNull @Override public String does(@NonNull Effect effect, @NonNull String name) {
        switch (effect) {
            case SENDS: return app.getString(R.string.assistant_phone_sends, name);
            case CALLS: return app.getString(R.string.assistant_phone_calls, name);
            case BUYS: return app.getString(R.string.assistant_phone_buys, name);
            case DELETES: return app.getString(R.string.assistant_phone_deletes, name);
            case SETS: return app.getString(R.string.assistant_phone_sets, name);
            default: return "";
        }
    }
}
