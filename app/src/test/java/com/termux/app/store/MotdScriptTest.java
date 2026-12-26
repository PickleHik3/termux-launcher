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
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Run the greeting through sh and resize its output in the Standard terminal. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class MotdScriptTest {

    /** The narrowest width the welcome prints side by side, with the rows the script ships. */
    private static final int SIDE_BY_SIDE_FROM = 36;

    /** Enough rows that the whole welcome stays on screen at the narrowest width tried. */
    private static final int ROWS = 120;

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private File script;
    private File home;
    private File bin;

    private String shell = "sh";
    private String locale = "C.UTF-8";

    @Before public void install() throws IOException {
        Assume.assumeTrue("needs sh", new File("/bin/sh").canExecute());
        script = folder.newFile("motd.sh");
        install("en");
        home = folder.newFolder("home");
        bin = folder.newFolder("bin");
        File pkg = new File(bin, "pkg");
        Files.write(pkg.toPath(), "#!/bin/sh\ntouch called\n".getBytes(StandardCharsets.UTF_8));
        assertTrue(pkg.setExecutable(true));
    }

    private void install(@NonNull String language) throws IOException {
        RuntimeEnvironment.setQualifiers(language);
        try (InputStream in = MotdScript.open(RuntimeEnvironment.getApplication())) {
            Files.copy(in, script.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
    }

    @Test public void quietLoginAndMissingPackageManager() throws Exception {
        assertTrue(new File(bin, "pkg").delete());
        String output = run(43);
        assertTrue(output.contains("tlstore"));
        assertFalse(output.contains("pkg search"));
        assertTrue(new File(home, ".hushlogin").createNewFile());
        assertEquals("", run(43));
    }

    /** The link is for the edition with its own name, and fits like every other line there. */
    @Test public void termuxGuidesLinkOnlyWhereAsTermuxIs() throws Exception {
        assertFalse(run(43).contains("Following a Termux guide?"));
        File asTermux = new File(bin, "as-termux");
        Files.write(asTermux.toPath(), "#!/bin/sh\n".getBytes(StandardCharsets.UTF_8));
        assertTrue(asTermux.setExecutable(true));
        for (String language : new String[] {"en", "pt", "fr", "ru", "es", "de"}) {
            install(language);
            for (int columns : new int[] {SIDE_BY_SIDE_FROM, 43}) {
                List<String> rows = lines(run(columns));
                String last = rows.get(rows.size() - 1);
                assertTrue(language + ": " + last, last.contains("Termux"));
                assertTrue(language + " fits: [" + last + "]", width(last) <= columns);
            }
        }
    }

    @Test public void localTerminalChoosesArtworkAndKeepsTextLinks() throws Exception {
        Assume.assumeTrue(new File("/usr/bin/script").canExecute()
            && System.getProperty("os.name").equals("Linux"));
        File palette = new File(home, ".termux/material-colors.sh");
        assertTrue(palette.getParentFile().mkdir());
        for (String theme : new String[] {"dark", "light"}) {
            String background = theme.equals("dark") ? "#0E1A15" : "#FEFDF1";
            Files.write(palette.toPath(), ("TERMUX_MATERIAL_TERMINAL_BACKGROUND='" + background
                + "'\n").getBytes(StandardCharsets.UTF_8));
            String greeting = run(41, true);
            assertTrue(greeting.contains("https://github.com/PickleHik3/termux-launcher/issues"));
            assertTrue(greeting.contains("https://picklehik3.github.io/termux-launcher-site/guide/"));
            assertTrue(greeting.contains("pkg search editor"));
            assertFalse(new File(home, "called").exists());
            StringBuilder data = new StringBuilder();
            java.util.regex.Matcher chunks = java.util.regex.Pattern
                .compile("m=[01];([A-Za-z0-9+/=]+)").matcher(greeting);
            while (chunks.find()) data.append(chunks.group(1));
            try (InputStream png = RuntimeEnvironment.getApplication().getAssets()
                    .open("motd/" + theme + ".png")) {
                org.junit.Assert.assertArrayEquals(TlstoreInstaller.readAll(png),
                    Base64.getDecoder().decode(data.toString()));
            }
        }
        assertTrue("a narrow pane has room for it too", run(20, true).contains("\033_G"));
        String sliver = run(17, true);
        assertFalse(sliver.contains("\033_G"));
        assertTrue(sliver.contains("Trmx Launcher"));
    }

    /** A long caption stacks the rows; it must not cost that language the logo. */
    @Test public void everyLanguageGetsTheArtwork() throws Exception {
        Assume.assumeTrue(new File("/usr/bin/script").canExecute()
            && System.getProperty("os.name").equals("Linux"));
        File palette = new File(home, ".termux/material-colors.sh");
        assertTrue(palette.getParentFile().mkdir());
        Files.write(palette.toPath(), "TERMUX_MATERIAL_TERMINAL_BACKGROUND='#0E1A15'\n"
            .getBytes(StandardCharsets.UTF_8));
        for (String language : new String[] {"en", "pt", "fr", "ru", "es", "de"}) {
            install(language);
            assertTrue(language, run(36, true).contains("\033_G"));
        }
    }

    /** Android's sh is mksh, which counts a Cyrillic letter as two unless told otherwise. */
    @Test public void androidsShellMeasuresCyrillicCaptionsInLetters() throws Exception {
        File mksh = new File("/usr/bin/mksh");
        Assume.assumeTrue("needs mksh", mksh.canExecute());
        install("ru");
        shell = mksh.getPath();
        locale = "C";
        assertTrue(hasLineWith(lines(run(41)), "tlstore", "Инструменты Trmx"));
    }

    /** Wherever there is a frame; on a sliver the descriptions wrap as before. */
    @Test public void everyLineFitsTheTerminal() throws Exception {
        for (int columns : new int[] {39, 40, 53, SIDE_BY_SIDE_FROM - 1, SIDE_BY_SIDE_FROM, 80, 200}) {
            for (String line : lines(run(columns))) {
                assertTrue("fits " + columns + " columns: [" + line + "]", width(line) <= columns);
            }
        }
    }

    @Test public void compactGreetingLeadsWithTheStoreAndLeavesThePromptInView() throws Exception {
        List<String> rows = lines(run(SIDE_BY_SIDE_FROM));
        assertTrue(hasLineWith(rows, "tlstore", "Trmx tools"));
        assertTrue(hasLineWith(rows, "pkg search editor", "Find editors"));
        assertTrue(hasLineWith(rows, "Guide", "Trmx support"));
        assertFalse(rows.toString().contains("tlstore display"));
        assertTrue(rows.toString(), rows.size() <= 8);
    }

    @Test public void narrowPanesStackWithoutTheRule() throws Exception {
        for (int columns : new int[] {20, 30, SIDE_BY_SIDE_FROM - 1}) {
            List<String> rows = lines(run(columns));
            assertEquals(0, framed(rows));
            assertTrue(rows.contains("pkg search editor"));
            assertTrue(rows.contains("Find editors"));
            for (String row : rows) assertTrue(row, width(row) <= columns);
        }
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
                    column > 2 && isFrame(cp));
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
        for (String line : lines) if (line.trim().startsWith("│")) n++;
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
        return run(columns, false);
    }

    private String run(int columns, boolean tty) throws Exception {
        ProcessBuilder builder = tty
            ? new ProcessBuilder("/usr/bin/script", "-qefc", "sh ../motd.sh", "/dev/null")
            : new ProcessBuilder(shell, script.getAbsolutePath());
        builder.directory(home);
        Map<String, String> env = builder.environment();
        env.clear();
        env.put("PATH", bin.getAbsolutePath() + File.pathSeparator + "/usr/bin:/bin");
        env.put("HOME", home.getAbsolutePath());
        env.put("COLUMNS", Integer.toString(columns));
        env.put("TERM", "xterm-256color");
        if (tty) env.put("TERM_PROGRAM", "termux-launcher");
        else env.put("NO_COLOR", "1");
        env.put("LANG", locale);
        env.put("LC_ALL", locale);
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
