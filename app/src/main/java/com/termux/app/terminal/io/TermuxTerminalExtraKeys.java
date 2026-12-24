package com.termux.app.terminal.io;

import android.annotation.SuppressLint;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.termux.app.TermuxActivity;
import com.termux.app.terminal.TermuxTerminalSessionActivityClient;
import com.termux.app.terminal.TermuxTerminalViewClient;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.extrakeys.ExtraKeysConstants;
import com.termux.shared.termux.terminal.io.TerminalExtraKeys;
import com.termux.view.TerminalView;
import juloo.keyboard2.KeyValue;
import org.json.JSONException;

public class TermuxTerminalExtraKeys extends TerminalExtraKeys {

    final TermuxActivity mActivity;

    final TermuxTerminalViewClient mTermuxTerminalViewClient;

    final TermuxTerminalSessionActivityClient mTermuxTerminalSessionActivityClient;

    private static final String LOG_TAG = "TermuxTerminalExtraKeys";

    /** Sends the Dock's keys to the terminal; it holds no keys of its own. */
    public TermuxTerminalExtraKeys(TermuxActivity activity, TerminalView terminalView,
                                   TermuxTerminalViewClient termuxTerminalViewClient,
                                   TermuxTerminalSessionActivityClient termuxTerminalSessionActivityClient) {
        super(terminalView);
        mActivity = activity;
        mTermuxTerminalViewClient = termuxTerminalViewClient;
        mTermuxTerminalSessionActivityClient = termuxTerminalSessionActivityClient;
    }

    @SuppressLint("RtlHardcoded")
    @Override
    public void onTerminalExtraKeyButtonClick(View view, String key, boolean ctrlDown, boolean altDown, boolean shiftDown, boolean fnDown) {
        if ("KEYBOARD".equals(key)) {
            if (mTermuxTerminalViewClient != null)
                mTermuxTerminalViewClient.onToggleSoftKeyboardRequest();
        } else if ("DRAWER".equals(key)) {
            // The key opens Overview; the name is what existing extra-keys rows already carry,
            // so it stays.
            mActivity.toggleOverview();
        } else if ("PASTE".equals(key)) {
            pasteWhereTheKeyboardPastes(mActivity);
        } else if ("SCROLL".equals(key)) {
            TerminalView terminalView = mActivity.getTerminalView();
            if (terminalView != null && terminalView.mEmulator != null)
                terminalView.mEmulator.toggleAutoScrollDisabled();
        } else if (key != null && key.startsWith(LAUNCHER_TOOL_KEY_PREFIX)) {
            runLauncherToolKey(key.substring(LAUNCHER_TOOL_KEY_PREFIX.length()));
        } else {
            // The column stands beside the display too: Esc, Tab, the arrows and the rest go
            // wherever the keyboard's keys go, and only an unclaimed key types into the terminal.
            KeyValue value = key == null ? null : keyValueFor(key);
            if (value != null && mActivity.offerToInAppKeyboardInterceptor(value, ctrlDown,
                    altDown, shiftDown))
                return;
            super.onTerminalExtraKeyButtonClick(view, key, ctrlDown, altDown, shiftDown, fnDown);
        }
    }

    /**
     * The extra key as the in-app keyboard would have produced it: a named key by its key code,
     * a single character as a character (so a held Ctrl still makes a chord of it), anything
     * longer as text.
     */
    @Nullable
    static KeyValue keyValueFor(@NonNull String key) {
        Integer keyCode = ExtraKeysConstants.PRIMARY_KEY_CODES_FOR_STRINGS.get(key);
        if (keyCode != null) return KeyValue.keyeventKey(key, keyCode, 0);
        if (key.isEmpty()) return null;
        if (key.length() == 1) return KeyValue.makeCharKey(key.charAt(0));
        return KeyValue.makeStringKey(key);
    }

    /**
     * The row's paste key goes wherever the keyboard's paste key goes: into the display while it
     * is showing, into an overlay that has claimed typing, into the terminal otherwise. Pasting
     * straight into the terminal from here wrote behind whatever the user was looking at.
     */
    static void pasteWhereTheKeyboardPastes(@NonNull TermuxActivity activity) {
        if (activity.pasteThroughInAppKeyboard())
            return;
        TermuxTerminalSessionActivityClient client = activity.getTermuxTerminalSessionClient();
        if (client != null)
            client.onPasteTextFromClipboard(null);
    }

    /** Extra-keys entries prefixed with this run a registry tool instead of sending keys. */
    public static final String LAUNCHER_TOOL_KEY_PREFIX = "tool:";

    /**
     * Runs a registry tool named by an extra key. The spec is
     * {@code <tool>[:<arg>=<value>[,<arg>=<value>...]]} so parameterized tools work from the
     * row — e.g. {@code tool:wall.go:place=terminal}. Failures only log: an extra key
     * whose tool is momentarily unavailable (no session yet, splits off) should stay silent
     * like a dead keystroke, not toast.
     */
    private void runLauncherToolKey(@NonNull String spec) {
        // A key stored with a retired id runs its successor (ToolAliases).
        spec = com.termux.shared.termux.tools.ToolAliases.canonicalSpec(LAUNCHER_TOOL_KEY_PREFIX + spec)
            .substring(LAUNCHER_TOOL_KEY_PREFIX.length());
        String toolName = spec;
        org.json.JSONObject arguments = new org.json.JSONObject();
        int colon = spec.indexOf(':');
        if (colon > 0) {
            toolName = spec.substring(0, colon);
            for (String pair : spec.substring(colon + 1).split(",")) {
                int equals = pair.indexOf('=');
                if (equals <= 0) continue;
                try {
                    arguments.put(pair.substring(0, equals).trim(),
                        pair.substring(equals + 1).trim());
                } catch (JSONException ignored) {
                }
            }
        }
        if (com.termux.launcherctl.LauncherToolRegistry.isPaletteOnly(toolName)) {
            Logger.logWarn(LOG_TAG, "Extra key tool '" + toolName + "' is palette-only");
            return;
        }
        org.json.JSONObject result = com.termux.app.terminal.TerminalActionDispatcher
            .getInstance().execute(toolName, arguments);
        if (!result.optBoolean("ok", false)) {
            Logger.logWarn(LOG_TAG, "Extra key tool '" + toolName + "' failed: "
                + result.optString("message", result.toString()));
        }
    }
}
