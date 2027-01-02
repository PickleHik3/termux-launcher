package com.termux.app.store;

import android.app.Application;
import android.os.Build;

import androidx.annotation.NonNull;

import com.termux.terminal.TerminalContent;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalOutput;

import com.termux.app.terminal.WelcomeLogo;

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

    private static final String GUIDE = "https://picklehik3.github.io/termux-launcher-site/guide/";
    private static final String ISSUES = "https://github.com/PickleHik3/termux-launcher/issues";
    private static final String[] LANGUAGES = {"en", "pt", "fr", "ru", "es", "de"};

    /** Enough rows that the whole welcome stays on screen at the narrowest width tried. */
    private static final int ROWS = 120;

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private File script;
    private File home;
    private File bin;
    /** Where the logo's animation is installed. */
    private File motion;
    private boolean welcome;

    private String shell = "sh";
    private String locale = "C.UTF-8";

    @Before public void install() throws IOException {
        Assume.assumeTrue("needs sh", new File("/bin/sh").canExecute());
        script = folder.newFile("motd.sh");
        motion = folder.newFolder("motion");
        for (String name : new String[] {"play-dark", "play-light"}) try (InputStream in = asset(name)) {
            Files.copy(in, new File(motion, name).toPath());
        }
        install("en");
        home = folder.newFolder("home");
        bin = folder.newFolder("bin");
    }

    private void install(@NonNull String language) throws IOException {
        RuntimeEnvironment.setQualifiers(language);
        try (InputStream in = MotdScript.open(RuntimeEnvironment.getApplication(), motion)) {
            Files.copy(in, script.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static InputStream asset(@NonNull String name) throws IOException {
        return RuntimeEnvironment.getApplication().getAssets().open("motd/" + name);
    }

    private static String text(@NonNull String name) throws IOException {
        try (InputStream in = asset(name)) {
            return new String(TlstoreInstaller.readAll(in), StandardCharsets.UTF_8);
        }
    }

    private void background(@NonNull String colour) throws IOException {
        File palette = new File(home, ".termux/material-colors.sh");
        assertTrue(palette.getParentFile().isDirectory() || palette.getParentFile().mkdir());
        Files.write(palette.toPath(), ("TERMUX_MATERIAL_TERMINAL_BACKGROUND='" + colour + "'\n")
            .getBytes(StandardCharsets.UTF_8));
    }

    private static void needsATerminal() {
        Assume.assumeTrue(new File("/usr/bin/script").canExecute()
            && System.getProperty("os.name").equals("Linux"));
    }

    @Test public void quietLogin() throws Exception {
        assertTrue(run(43).contains("tlstore"));
        assertTrue(new File(home, ".hushlogin").createNewFile());
        assertEquals("", run(43));
    }

    @Test public void theLogoFollowsTheTerminalsBackground() throws Exception {
        needsATerminal();
        for (String theme : new String[] {"dark", "light"}) {
            background(theme.equals("dark") ? "#0E1A15" : "#FEFDF1");
            StringBuilder data = new StringBuilder();
            java.util.regex.Matcher chunks = java.util.regex.Pattern
                .compile("m=[01];([A-Za-z0-9+/=]+)").matcher(run(41, true));
            while (chunks.find()) data.append(chunks.group(1));
            try (InputStream png = asset(theme + ".png")) {
                org.junit.Assert.assertArrayEquals(TlstoreInstaller.readAll(png),
                    Base64.getDecoder().decode(data.toString()));
            }
        }
        assertTrue("a narrow pane has room for it too", run(20, true).contains("\033_G"));
        String sliver = run(17, true);
        assertFalse(sliver.contains("\033_G"));
        assertTrue(sliver.contains("Trmx Launcher"));
    }

    /** The welcome is printed once, so a colour in it would stay the light theme's after a switch to dark. */
    @Test public void theWordsCarryNoColourOfTheirOwn() throws Exception {
        needsATerminal();
        background("#0E1A15");
        Files.write(new File(home, ".termux/material-colors.sh").toPath(),
            "TERMUX_MATERIAL_PRIMARY='#9ED0CA'\n".getBytes(StandardCharsets.UTF_8), java.nio.file.StandardOpenOption.APPEND);
        for (int columns : new int[] {41, 17}) {
            String output = run(columns, true);
            assertTrue(output.contains("\033[1mtlstore\033[0m"));
            java.util.regex.Matcher styles = java.util.regex.Pattern.compile("\033\\[([0-9;:]*)m").matcher(output);
            while (styles.find()) assertTrue(styles.group(1), List.of("0", "1", "4:4").contains(styles.group(1)));
        }
    }

    /** Where the launcher asks for it the logo arrives moving, with the frames it later lets go of. */
    @Test public void theLogoArrivesMovingWhereItIsAskedTo() throws Exception {
        needsATerminal();
        background("#0E1A15");
        assertFalse("elsewhere it is still", run(41, true).contains("a=f"));
        welcome = true;
        String output = run(41, true);
        assertTrue(output.contains(text("play-dark")));
        for (String theme : new String[] {"play-dark", "play-light"}) {
            String frame = "a=f,i=" + WelcomeLogo.IMAGE + ",";
            assertEquals("the launcher knows " + theme, WelcomeLogo.FRAMES, text(theme).split(frame, -1).length);
        }
        assertTrue(new File(motion, "play-dark").delete());
        String without = run(41, true);
        assertTrue("without its files the logo is still there", without.contains("\033_G"));
        assertFalse(without.contains("a=f"));
    }

    /** Each language keeps the logo, and its two links in the order the script opens them. */
    @Test public void everyLanguageGetsTheLogoAndTheLinks() throws Exception {
        needsATerminal();
        background("#0E1A15");
        for (String language : LANGUAGES) {
            install(language);
            // Wide enough for a sh that counts bytes: at 80 columns dash breaks a Russian link.
            String output = run(200, true);
            assertTrue(language, output.contains("\033_G"));
            android.content.Context app = RuntimeEnvironment.getApplication();
            assertEquals(language, app.getString(com.termux.R.string.motd_guide), linkText(output, GUIDE));
            assertEquals(language, app.getString(com.termux.R.string.motd_report), linkText(output, ISSUES));
        }
    }

    private static String linkText(@NonNull String output, @NonNull String address) {
        int from = output.indexOf("\033]8;;" + address + "\033\\");
        assertTrue(address, from >= 0);
        String shown = output.substring(from + address.length() + 7, output.indexOf("\033]8;;\033\\", from));
        return shown.replaceAll("\033\\[[0-9;:]*m", "");
    }

    /** Android's sh is mksh, which counts a Cyrillic letter as two unless told otherwise. */
    @Test public void androidsShellMeasuresCyrillicWordsInLetters() throws Exception {
        File mksh = new File("/usr/bin/mksh");
        Assume.assumeTrue("needs mksh", mksh.canExecute());
        install("ru");
        shell = mksh.getPath();
        locale = "C";
        assertTrue(lines(run(41)).contains("Введите tlstore, чтобы добавить"));
    }

    @Test public void everyLineBreaksBetweenWordsInEveryLanguage() throws Exception {
        for (String language : LANGUAGES) {
            install(language);
            String whole = String.join(" ", lines(run(200)));
            for (int columns : new int[] {18, 24, 41, 53}) {
                List<String> rows = lines(run(columns));
                for (String row : rows) assertTrue(columns + ": [" + row + "]", width(row) <= columns);
                assertEquals(language + " at " + columns, whole, String.join(" ", rows));
            }
        }
    }

    @Test public void theWelcomeLeavesThePromptInView() throws Exception {
        assertEquals(List.of("", "Trmx Launcher", "", "Type tlstore to add tools.",
            "Read the guide or report a problem."), lines(run(41)));
    }

    /** The link is for the edition with its own name, and breaks like every other line there. */
    @Test public void theTermuxGuidesLinkIsOnlyWhereAsTermuxIs() throws Exception {
        assertFalse(run(43).contains("Following a Termux guide?"));
        File asTermux = new File(bin, "as-termux");
        Files.write(asTermux.toPath(), "#!/bin/sh\n".getBytes(StandardCharsets.UTF_8));
        assertTrue(asTermux.setExecutable(true));
        for (String language : LANGUAGES) {
            install(language);
            String guides = RuntimeEnvironment.getApplication().getString(com.termux.R.string.motd_termux_guides);
            for (int columns : new int[] {18, 41, 200}) {
                List<String> rows = lines(run(columns));
                for (String row : rows) assertTrue(columns + ": [" + row + "]", width(row) <= columns);
                assertTrue(language + " at " + columns, String.join(" ", rows).endsWith(guides));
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
            ? new ProcessBuilder("/usr/bin/script", "-qefc", "sh ../motd.sh; /bin/sleep " + (welcome ? "0.4" : "0"), "/dev/null")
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
        if (welcome) env.put(com.termux.shared.termux.shell.command.environment.TermuxShellEnvironment
            .ENV_LAUNCHER_WELCOME, "1");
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
