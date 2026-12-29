package com.termux.app.assistant.extensions;

import androidx.annotation.NonNull;

/**
 * Whether JSON nests so deep that reading it could overflow the stack: Android's reader goes one call
 * down for each level and sets no limit of its own.
 */
final class JsonDepth {
    static final int MOST = 200;

    private JsonDepth() {
    }

    static boolean tooDeep(@NonNull String json) {
        int depth = 0;
        boolean quoted = false;
        char quote = 0;
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            if (quoted) {
                if (c == '\\') i++;
                else if (c == quote) quoted = false;
            } else if (c == '"' || c == '\'') {
                // Android's reader takes either quote.
                quoted = true;
                quote = c;
            } else if (c == '{' || c == '[') {
                if (++depth > MOST) return true;
            } else if (c == '}' || c == ']') {
                depth--;
            }
        }
        return false;
    }
}
