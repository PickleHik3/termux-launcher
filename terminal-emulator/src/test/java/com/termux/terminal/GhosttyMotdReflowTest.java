package com.termux.terminal;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * The launcher's real welcome ({@code app/src/main/assets/motd.sh}, run by the host's {@code sh}),
 * printed into the Fast engine at a width and then resized narrower and wider again, the way a
 * dragged window does. The Standard engine's counterpart is {@code MotdScriptTest} in the app
 * module. Runs only in builds made with {@code -Pghostty=true}; elsewhere it returns at once.
 */
public class GhosttyMotdReflowTest extends TerminalTestCase {

    private static final int ROWS = 60;

    @Override
    protected void runTest() throws Throwable {
        if (System.getProperty(GhosttyNative.TEST_LIBRARY_DIR_PROPERTY) == null) return;
        super.runTest();
    }

    public void testTheFrameStaysAtTheLeftWhenTheFastPaneNarrows() throws Exception {
        for (int printedAt : new int[] {40, 53, 80}) {
            String output = run(printedAt);
            for (int columns = printedAt - 1; columns >= 20; columns--) {
                List<String> rows = reflowed(output, printedAt, columns);
                for (String row : rows) {
                    for (int i = 2; i < row.length(); i++)
                        assertFalse("printed at " + printedAt + ", shown at " + columns + ": " + rows,
                            isFrame(row.charAt(i)));
                }
            }
        }
    }

    public void testWideningTheFastPaneAgainReadsAsPrinted() throws Exception {
        for (int printedAt : new int[] {40, 53, 80}) {
            String output = run(printedAt);
            List<String> printed = reflowed(output, printedAt);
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

    private List<String> reflowed(String output, int printedAt, int... widths) {
        withTerminalSized(printedAt, ROWS);
        assertTrue("library failed to load: " + GhosttyNative.loadError(), mTerminal.useGhosttyCore());
        enterString(output.replace("\n", "\r\n"));
        for (int columns : widths) mTerminal.resize(columns, ROWS, 13, 15);
        TerminalContent content = mTerminal.getContent();
        String text = content.text(0, -content.historyRows(), content.columns() - 1,
            content.screenRows() - 1, false, false);
        List<String> rows = new ArrayList<>(Arrays.asList(text.split("\n", -1)));
        while (!rows.isEmpty() && rows.get(rows.size() - 1).isEmpty()) rows.remove(rows.size() - 1);
        return rows;
    }

    private static boolean isFrame(char c) {
        return c >= '─' && c <= '╿';
    }

    /** What motd.sh writes at {@code columns}, with the colours off. */
    private static String run(int columns) throws Exception {
        File script = new File("../app/src/main/assets/motd.sh");
        File home = Files.createTempDirectory("motd-home").toFile();
        File bin = Files.createTempDirectory("motd-bin").toFile();
        for (String tool : new String[] {"pkg", "termux-setup-storage", "termux-change-repo"}) {
            File stub = new File(bin, tool);
            Files.write(stub.toPath(), "#!/bin/sh\n".getBytes(StandardCharsets.UTF_8));
            stub.setExecutable(true);
        }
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
        builder.redirectInput(new File("/dev/null"));
        builder.redirectErrorStream(true);
        Process process = builder.start();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        InputStream in = process.getInputStream();
        byte[] buffer = new byte[4096];
        for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        assertTrue("motd.sh hung", process.waitFor(30, TimeUnit.SECONDS));
        assertEquals(0, process.exitValue());
        return out.toString("UTF-8");
    }
}
