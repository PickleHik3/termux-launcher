package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** A kb:ime-ask line names the code that asked, not the Hosts the ask travelled through. */
public class KeyboardLogTest {

    private static StackTraceElement frame(String cls, String method, int line) {
        return new StackTraceElement(cls, method, cls + ".java", line);
    }

    @Test
    public void theAskerIsTheFirstFrameAboveEveryDelegate() {
        StackTraceElement[] stack = {
            frame("com.termux.app.chrome.KeyboardLog", "imeAsker", 40),
            frame("com.termux.app.TermuxActivity", "onSystemImeRequested", 12480),
            frame("com.termux.app.TermuxActivity$31", "onSystemImeRequested", 1870),
            frame("com.termux.app.widgets.WidgetPaneController", "lambda$onSystemImeRequested$2", 90),
            frame("com.termux.app.widgets.WidgetPaneController", "relayEditorFocus", 212),
            frame("com.termux.app.widgets.WidgetCellView", "onGlobalFocusChanged", 77),
        };
        assertEquals("WidgetPaneController.relayEditorFocus:212", KeyboardLog.askerOf(stack));
    }

    @Test
    public void aSyntheticLambdaFrameIsSkipped() {
        StackTraceElement[] stack = {
            frame("com.termux.app.chrome.KeyboardLog", "imeAsker", 40),
            frame("com.termux.app.TermuxActivity", "onSystemImeRequested", 12480),
            frame("com.termux.app.TermuxActivity$$ExternalSyntheticLambda412", "run", 0),
            frame("com.termux.app.tiling.SavedWorkspaces", "promptName", 301),
        };
        assertEquals("SavedWorkspaces.promptName:301", KeyboardLog.askerOf(stack));
    }

    @Test
    public void aStackWithoutTheAskNamesNobody() {
        StackTraceElement[] stack = {frame("com.termux.app.chrome.KeyboardLog", "imeAsker", 40)};
        assertEquals("?", KeyboardLog.askerOf(stack));
    }
}
