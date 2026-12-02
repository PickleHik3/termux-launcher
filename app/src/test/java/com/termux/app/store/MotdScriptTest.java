package com.termux.app.store;

import android.app.Application;
import android.os.Build;

import androidx.annotation.NonNull;

import com.termux.terminal.TerminalContent;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalOutput;

import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The welcome {@code motd.sh} prints, run by the host's {@code sh} at a terminal width: side by
 * side where that fits, else stacked, and no frame on a sliver of a pane; where it is framed, never
 * wider than the terminal.
 *
 * <p>The welcome is printed once, at the width the pane has when the session starts, and every
 * later resize reflows it: a narrower pane wraps each line longer than the new width onto the next
 * row. A frame with a right edge (or rules drawn to the print-time width) tore on any narrowing,
 * the right border and the rules' tails landing at the start of the next row. The frame is only a
 * left edge with short corner stubs, so its glyphs stay in the first two columns at any width,
 * and widening the pane again restores the print. Those resize checks run the printed output
 * through the Standard engine's reflow. Skipped where there is no {@code sh}.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class MotdScriptTest {

    /** The narrowest width the welcome prints side by side, with the rows the script ships. */
    private static final int SIDE_BY_SIDE_FROM = 66;

    /** Enough rows that the whole welcome stays on screen at the narrowest width tried. */
    private static final int ROWS = 120;

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private File script;
    private File home;
    private File bin;

    @Before public void install() throws IOException {
        Assume.assumeTrue("needs sh", new File("/bin/sh").canExecute());
        Path asset = Path.of("src/main/assets/motd.sh");
        if (!Files.exists(asset)) asset = Path.of("app/src/main/assets/motd.sh");
        script = folder.newFile("motd.sh");
        Files.copy(asset, script.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        home = folder.newFolder("home");
        // Every row the Termux edition shows: the commands it asks for are on the path.
        bin = folder.newFolder("bin");
        for (String tool : new String[] {"pkg", "termux-setup-storage", "termux-change-repo"}) {
            File stub = new File(bin, tool);
            Files.write(stub.toPath(), "#!/bin/sh\n".getBytes(StandardCharsets.UTF_8));
            assertTrue(stub.setExecutable(true));
        }
    }

    /** Wherever there is a frame; on a sliver the descriptions wrap as before. */
    @Test public void everyLineFitsTheTerminal() throws Exception {
        for (int columns : new int[] {39, 40, 53, SIDE_BY_SIDE_FROM - 1, SIDE_BY_SIDE_FROM, 80, 200}) {
            for (String line : lines(run(columns))) {
                assertTrue("fits " + columns + " columns: [" + line + "]", width(line) <= columns);
            }
        }
    }

    @Test public void wideEnoughTheRowsSitSideBySide() throws Exception {
        assertTrue(hasLineWith(lines(run(SIDE_BY_SIDE_FROM)), "tlstore display", "set up graphics"));
        assertTrue(hasLineWith(lines(run(200)), "tlstore display", "set up graphics"));
    }

    @Test public void narrowerTheRowsStack() throws Exception {
        for (int columns : new int[] {40, 53, SIDE_BY_SIDE_FROM - 1}) {
            List<String> lines = lines(run(columns));
            assertFalse("stacked at " + columns, hasLineWith(lines, "tlstore display", "set up graphics"));
            assertTrue("framed at " + columns, framed(lines) > 0);
        }
    }

    @Test public void onASliverThereIsNoFrame() throws Exception {
        List<String> lines = lines(run(30));
        assertEquals(0, framed(lines));
        assertTrue(hasLineWith(lines, "set up graphics"));
    }

    /** No right edge and no rule drawn to the print-time width: frame glyphs only at the left. */
    @Test public void theFrameIsOnlyALeftEdge() throws Exception {
        for (int columns : new int[] {40, 53, SIDE_BY_SIDE_FROM, 80}) {
            assertFrameAtTheLeft("printed at " + columns, lines(run(columns)));
        }
    }

    /** The pane gets narrower after the welcome printed: its frame stays whole at every width. */
    @Test public void aNarrowerPaneLeavesTheFrameWhole() throws Exception {
        for (int printedAt : new int[] {40, 53, 80}) {
            String output = run(printedAt);
            int frameRows = framed(lines(output));
            for (int columns = printedAt - 1; columns >= 20; columns--) {
                List<String> rows = reflowed(output, printedAt, columns);
                String at = "printed at " + printedAt + ", shown at " + columns;
                assertFrameAtTheLeft(at, rows);
                assertEquals(at + ": rows led by the frame\n" + String.join("\n", rows),
                    frameRows, framed(rows));
            }
        }
    }

    /** A narrowing and a widening back, step by step as a drag does, or past the print width. */
    @Test public void widerAgainTheWelcomeReadsAsPrinted() throws Exception {
        for (int printedAt : new int[] {40, 53, 80}) {
            String output = run(printedAt);
            List<String> printed = lines(output);
            int[] steps = new int[2 * (printedAt - 20) + 1];
            int i = 0;
            for (int c = printedAt - 1; c >= 20; c--) steps[i++] = c;
            for (int c = 21; c <= printedAt; c++) steps[i++] = c;
            steps[i] = printedAt;
            assertEquals("printed at " + printedAt, printed, reflowed(output, printedAt, steps));
            assertEquals("printed at " + printedAt + ", widened to 200", printed,
                reflowed(output, printedAt, 200));
        }
    }

    private static void assertFrameAtTheLeft(@NonNull String at, @NonNull List<String> lines) {
        for (String line : lines) {
            int column = 0;
            for (int i = 0; i < line.length(); ) {
                int cp = line.codePointAt(i);
                assertFalse(at + ": frame glyph at column " + column + ": [" + line + "]",
                    column >= 2 && isFrame(cp));
                i += Character.charCount(cp);
                column++;
            }
        }
    }

    private static boolean isFrame(int codePoint) {
        return codePoint >= 0x2500 && codePoint <= 0x257F;
    }

    /** Lines whose first glyph is the frame's. */
    private static int framed(@NonNull List<String> lines) {
        int n = 0;
        for (String line : lines) if (!line.isEmpty() && isFrame(line.codePointAt(0))) n++;
        return n;
    }

    private static boolean hasLineWith(@NonNull List<String> lines, @NonNull String... parts) {
        for (String line : lines) {
            boolean all = true;
            for (String part : parts) all &= line.contains(part);
            if (all) return true;
        }
        return false;
    }

    private static int width(@NonNull String line) {
        return line.codePointCount(0, line.length());
    }

    /**
     * The screen after {@code output} was written to a Standard-engine terminal {@code printedAt}
     * columns wide (the tty turning each newline into CR LF) and resized to each of
     * {@code widths} in turn: one string per row, history included, trailing blank rows dropped.
     */
    @NonNull
    private static List<String> reflowed(@NonNull String output, int printedAt, @NonNull int... widths) {
        TerminalEmulator emulator = new TerminalEmulator(new SilentOutput(), false, printedAt, ROWS,
            10, 20, ROWS * 4, null);
        byte[] bytes = output.replace("\n", "\r\n").getBytes(StandardCharsets.UTF_8);
        emulator.append(bytes, bytes.length);
        for (int columns : widths) emulator.resize(columns, ROWS, 10, 20);
        TerminalContent content = emulator.getContent();
        String text = content.text(0, -content.historyRows(), content.columns() - 1,
            content.screenRows() - 1, false, false);
        return trimmed(new ArrayList<>(List.of(text.split("\n", -1))));
    }

    /** The printed lines with the script's escapes (colours, the guide's link) taken out. */
    @NonNull
    private static List<String> lines(@NonNull String output) {
        String text = output
            .replaceAll("\u001b\\]8;;[^\u001b]*\u001b\\\\", "")
            .replaceAll("\u001b\\[[0-9;]*m", "");
        return trimmed(new ArrayList<>(List.of(text.split("\n", -1))));
    }

    @NonNull
    private static List<String> trimmed(@NonNull List<String> lines) {
        while (!lines.isEmpty() && lines.get(lines.size() - 1).isEmpty())
            lines.remove(lines.size() - 1);
        return lines;
    }

    /** What the script writes at {@code columns}, escapes and all. */
    @NonNull private String run(int columns) throws Exception {
        ProcessBuilder builder = new ProcessBuilder("sh", script.getAbsolutePath()).directory(home);
        Map<String, String> env = builder.environment();
        env.clear();
        env.put("PATH", bin.getAbsolutePath() + File.pathSeparator + "/usr/bin:/bin");
        env.put("HOME", home.getAbsolutePath());
        env.put("PREFIX", "/data/data/com.termux/files/usr");
        env.put("COLUMNS", Integer.toString(columns));
        env.put("NO_COLOR", "1");
        env.put("LANG", "C.UTF-8");
        env.put("LC_ALL", "C.UTF-8");
        builder.redirectInput(ProcessBuilder.Redirect.from(new File("/dev/null")));
        builder.redirectErrorStream(true);
        Process process = builder.start();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        copy(process.getInputStream(), out);
        assertTrue("motd.sh hung", process.waitFor(30, TimeUnit.SECONDS));
        assertEquals("motd.sh exit: " + out.toString("UTF-8"), 0, process.exitValue());
        return out.toString("UTF-8");
    }

    private static void copy(InputStream in, ByteArrayOutputStream out) throws IOException {
        byte[] buffer = new byte[4096];
        for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
    }

    private static final class SilentOutput extends TerminalOutput {
        @Override public void write(byte[] data, int offset, int count) {}
        @Override public void titleChanged(String oldTitle, String newTitle) {}
        @Override public void onCopyTextToClipboard(String text) {}
        @Override public void onPasteTextFromClipboard() {}
        @Override public void onBell() {}
        @Override public void onColorsChanged() {}
    }
}
