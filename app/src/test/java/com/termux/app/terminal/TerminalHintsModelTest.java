package com.termux.app.terminal;

import android.app.Application;
import android.os.Build;

import com.termux.terminal.TerminalContent;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalOutput;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {Build.VERSION_CODES.P}, application = Application.class)
public class TerminalHintsModelTest {

    @Test
    public void extractsAllSupportedTypesNewestFirst() {
        List<TerminalHintsModel.Hint> hints = hintsOf("See https://example.com/docs.\r\n"
            + "failure at src/main/App.java:42:7 hash deadbeef\r\n"
            + "open ./build/report.json\r\n");
        assertEquals(TerminalHintsModel.Type.PATH, hints.get(0).type);
        assertEquals("./build/report.json", hints.get(0).value);
        assertTrue(hints.stream().anyMatch(h -> h.type == TerminalHintsModel.Type.URL
            && h.value.equals("https://example.com/docs")));
        assertTrue(hints.stream().anyMatch(h -> h.type == TerminalHintsModel.Type.LINE
            && h.value.equals("src/main/App.java:42:7")));
        assertTrue(hints.stream().anyMatch(h -> h.type == TerminalHintsModel.Type.HASH
            && h.value.equals("deadbeef")));
    }

    @Test
    public void nestedPathsInsideUrlsAreNotDuplicated() {
        List<TerminalHintsModel.Hint> hints = hintsOf("https://host/a/b/file.txt https://host/a/b/file.txt");
        assertEquals(1, hints.size());
        assertEquals(TerminalHintsModel.Type.URL, hints.get(0).type);
    }

    @Test
    public void duplicateValuesAndOutputAreBounded() {
        StringBuilder text = new StringBuilder("./same.txt ./same.txt ");
        for (int i = 0; i < 100; i++) text.append("./path").append(i).append(".txt ");
        List<TerminalHintsModel.Hint> hints = hintsOf(text.toString());
        assertEquals(TerminalHintsModel.MAX_HINTS, hints.size());
        assertEquals('a', hints.get(0).label);
        assertEquals('0', hints.get(hints.size() - 1).label);
    }

    /**
     * Few or many, on one row or wrapped over two, near the screen or thousands of rows up: the
     * hints are the last values shown, each once, a repeated one from its last appearance.
     */
    @Test
    public void aLongHistoryOffersTheLastValuesItShowed() {
        Random random = new Random(7);
        for (int round = 0; round < 40; round++) {
            int every = 1 << random.nextInt(9);
            List<String> shown = new ArrayList<>();
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < 1500; i++) {
                if (random.nextInt(every) == 0) {
                    shown.add("https://host/" + random.nextInt(60) + "/page");
                    out.append("see ").append(shown.get(shown.size() - 1)).append(" or ");
                }
                if (random.nextInt(every) == 0) {
                    shown.add("src/dir" + random.nextInt(90) + "/File.java:" + i % 7);
                    out.append(shown.get(shown.size() - 1));
                }
                out.append(random.nextInt(3) == 0 ? " and some more words that make the line wrap over" : " x")
                    .append("\r\n");
            }
            Set<String> last = new LinkedHashSet<>();
            for (int i = shown.size() - 1; i >= 0 && last.size() < TerminalHintsModel.MAX_HINTS; i--) last.add(shown.get(i));
            assertEquals("round " + round, new ArrayList<>(last),
                hintsOf(out.toString()).stream().map(h -> h.value).collect(Collectors.toList()));
        }
    }

    @Test
    public void aLongHistoryIsReadOnlyAsFarBackAsTheLabelsNeed() {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < 4000; i++) out.append("src/File").append(i).append(".java\r\n");
        TerminalContent content = terminal(out.toString());
        int[] oldestRead = {Integer.MAX_VALUE};
        TerminalContent watched = (TerminalContent) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[]{TerminalContent.class}, (proxy, method, args) -> {
                if (method.getName().equals("text")) oldestRead[0] = Math.min(oldestRead[0], (Integer) args[1]);
                return method.invoke(content, args);
            });
        assertEquals(TerminalHintsModel.MAX_HINTS, TerminalHintsModel.extract(watched).size());
        assertTrue("read from row " + oldestRead[0], oldestRead[0] >= -TerminalHintsModel.BLOCK_ROWS);
    }

    private static List<TerminalHintsModel.Hint> hintsOf(String output) {
        return TerminalHintsModel.extract(terminal(output));
    }

    /** A small terminal that has shown {@code output}. */
    static TerminalContent terminal(String output) {
        TerminalEmulator emulator = new TerminalEmulator(new TerminalOutput() {
            @Override public void write(byte[] data, int offset, int count) {}
            @Override public void titleChanged(String oldTitle, String newTitle) {}
            @Override public void onCopyTextToClipboard(String text) {}
            @Override public void onPasteTextFromClipboard() {}
            @Override public String onReadTextFromClipboard() { return null; }
            @Override public void onBell() {}
            @Override public void onColorsChanged() {}
        }, false, 40, 10, 12, 24, 5000, null);
        byte[] bytes = output.getBytes(StandardCharsets.UTF_8);
        emulator.append(bytes, bytes.length);
        return emulator.getContent();
    }
}
