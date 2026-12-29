package com.termux.app.assistant.extensions;

import static com.termux.app.assistant.extensions.PiMessages.object;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** What extensions want of the screen is held within bounds, whatever they send. */
@RunWith(RobolectricTestRunner.class)
@Config(application = android.app.Application.class)
public class ExtensionUiTest {
    @Test
    public void whatExtensionsShowIsBoundedInCountAndLength() {
        ExtensionUi ui = new ExtensionUi();
        ui.attach(chat -> { });
        char[] chars = new char[200_000];
        java.util.Arrays.fill(chars, 'x');
        String large = new String(chars);
        JSONArray lines = new JSONArray();
        for (int i = 0; i < 5_000; i++) lines.put(i == 0 ? large : "line");
        for (int i = 0; i < 500; i++) {
            ui.receive(object("type", "ui", "chat", 1, "method", "setStatus", "key", "k" + i, "text", large));
            ui.receive(object("type", "ui", "chat", 1, "method", "setWidget", "key", "w" + i, "lines", lines));
            ui.receive(object("type", "ui", "chat", 1, "method", "notify", "message", large, "level", "info"));
            ui.receive(object("type", "ui", "chat", 1, "ui", i + 1, "method", "select", "title", large, "message", large,
                "options", lines, "prefill", large));
        }
        ui.receive(object("type", "ui", "chat", 1, "method", "setTitle", "title", large));
        ui.receive(object("type", "ui", "chat", 1, "method", "setEditorText", "text", large));
        for (int i = 0; i < 100; i++) {
            ui.receive(object("type", "ui", "chat", 1, "ui", 1000 + i, "method", "confirm", "title", large, "message", large));
        }
        ExtensionUi.Shown shown = ui.shown(1);
        assertTrue(shown.status.size() <= 20 && shown.widgets.size() <= 20);
        for (String status : shown.status.values()) assertTrue(status.length() <= 2000);
        for (java.util.List<String> widget : shown.widgets.values()) {
            assertTrue(widget.size() <= 100);
            assertTrue(widget.get(0).length() <= 2000);
        }
        assertTrue(shown.title.length() <= 2000 && shown.editorText.length() <= 64 * 1024);
        for (ExtensionUi.Notice notice : ui.notices()) assertTrue(notice.message.length() <= 2000);
        assertTrue(!ui.dialogs().isEmpty() && ui.dialogs().size() <= 20);
        for (ExtensionUi.Dialog dialog : ui.dialogs()) {
            assertTrue(dialog.title.length() <= 2000 && dialog.message.length() <= 64 * 1024 && dialog.options.size() <= 100);
        }
    }
}
