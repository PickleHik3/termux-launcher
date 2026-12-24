package com.termux.app.x11;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Every variable the launcher sets for a shell or a Linux app is on the user's page,
 * docs/en/Linux_Environment.md, so a new one cannot ship unexplained. Scans the code (not the
 * comments) of the files that build those environments for {@code "NAME=}, {@code export NAME=},
 * {@code ${NAME:=} and {@code put("NAME"}; a script's own working variables are listed as exempt
 * below.
 */
public class EnvironmentVariablesDocumentedTest {

    private static final List<String> SOURCES = Arrays.asList(
        "x11/ShellEnvironment.java", "wayland/LinuxWindowsEnv.java", "x11/X11GpuProbe.java",
        "x11/X11AppLaunchEnv.java", "wayland/LinuxAppX11Route.java", "x11/X11LinuxAppRunner.java",
        "wayland/LinuxAppBus.java", "wayland/WaylandDesktopServer.java", "sound/SoundFiles.java");

    /** Variables of the scripts these files write, not of an app's environment. */
    private static final Set<String> SCRIPT_ONLY = new HashSet<>(Arrays.asList(
        "GPU_NAME", "ROUTE", "BOOT", "BUILD", "REFRESH", "IN_USE", "ADD_ON", "CANDIDATES", "LUSER", "MANIFEST", "DIR", "PLAN", "PASS", "HAVE", "STOCK", "CONFIG",
        // The launcher's own sound server's environment (SoundFiles.processEnvironment), not a shell's.
        "LD_PRELOAD", "PULSE_CLIENTCONFIG", "PULSE_RUNTIME_PATH", "PULSE_STATE_PATH"));

    private static final Pattern LITERAL = Pattern.compile(
        "(?:\"|export )([A-Z][A-Z0-9_]{2,})=|\\$\\{([A-Z][A-Z0-9_]{2,}):=|put\\(\"([A-Z][A-Z0-9_]{2,})\"");

    @Test public void everyVariableIsOnTheUsersPage() throws IOException {
        String page = read(locate("docs/en/Linux_Environment.md"));
        Set<String> missing = new TreeSet<>();
        for (String source : SOURCES) {
            Matcher m = LITERAL.matcher(code(read(locate("app/src/main/java/com/termux/app/" + source))));
            while (m.find()) {
                String name = m.group(1) != null ? m.group(1) : m.group(2) != null ? m.group(2) : m.group(3);
                if (!SCRIPT_ONLY.contains(name) && !page.contains("`" + name + "`")) missing.add(name + " (" + source + ")");
            }
        }
        for (ShellEnvironment.Variable variable : ShellEnvironment.VARIABLES) {
            if (!page.contains("`" + variable.name + "`")) missing.add(variable.name + " (ShellEnvironment)");
        }
        assertTrue("Not on docs/en/Linux_Environment.md: " + missing, missing.isEmpty());
    }

    /** {@code source} without its comment lines: a javadoc's example is not a variable set. */
    private static String code(String source) {
        StringBuilder out = new StringBuilder();
        for (String line : source.split("\n", -1)) {
            String t = line.trim();
            if (t.startsWith("*") || t.startsWith("/*") || t.startsWith("//")) continue;
            out.append(line).append('\n');
        }
        return out.toString();
    }

    private static File locate(String path) throws IOException {
        for (String prefix : new String[] {"", "../"}) {
            File file = new File(prefix + path);
            if (file.isFile()) return file;
        }
        throw new IOException("no " + path);
    }

    private static String read(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }
}
