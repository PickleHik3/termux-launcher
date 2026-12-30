package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;

/** What runs before an agent's command, in a real bash. */
public class AssistantBashTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private int code;

    private String run(String command) throws Exception {
        File bash = new File("/usr/bin/bash").canExecute() ? new File("/usr/bin/bash") : new File("/bin/bash");
        assumeTrue(bash.canExecute());
        ProcessBuilder builder = new ProcessBuilder(AssistantBash.argv(bash.getPath(), command)).directory(folder.getRoot()).redirectErrorStream(true);
        builder.environment().put("TERM", "dumb");
        builder.environment().put("PREFIX", folder.getRoot().getPath() + "/.usr");
        Process process = builder.start();
        process.getOutputStream().close();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        InputStream in = process.getInputStream();
        for (int b; (b = in.read()) >= 0; ) out.write(b);
        code = process.waitFor();
        return out.toString("UTF-8");
    }

    /** Termux's login sets this for the user's shells; without it neither "hc" of ~/.local/bin nor a script's env was found. */
    @Test
    public void itFindsWhatTheUsersShellsFind() {
        java.util.Map<String, String> sets = AssistantBash.environment(new java.util.HashMap<>(java.util.Map.of("PATH", "/usr/bin", "TERM", "xterm")), folder.getRoot());
        assertEquals(com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR_PATH + "/.local/bin:/usr/bin", sets.get("PATH"));
        assertEquals(AssistantBash.shell(), sets.get("SHELL"));
        assertEquals("dumb", sets.get("TERM"));
    }

    /** On a phone: {@code setsid /system/bin/nice} takes LD_PRELOAD away, and then no script with {@code #!/usr/bin/env} runs. */
    @Test
    public void whatStandsBeforeACommandIsTermuxs() {
        assertTrue(AssistantBash.NICE, AssistantBash.NICE.startsWith(com.termux.shared.termux.TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/"));
    }

    /** Without XDG_RUNTIME_DIR herdr opens a second, empty core. */
    @Test
    public void itHasWhatTheLauncherAndPackagesGiveEveryShell() throws Exception {
        File given = new File(folder.getRoot(), ".usr/etc/profile.d");
        assertTrue(given.mkdirs());
        java.nio.file.Files.write(new File(given, "launcher.sh").toPath(), "echo noise; export RUN_DIR=/run/me\n".getBytes());
        java.nio.file.Files.write(new File(given, "start-services.sh").toPath(), "export SVDIR=/sv\n(service-daemon start >/dev/null 2>&1 & )\n".getBytes());
        assertEquals("/run/me /sv none\n", run("echo $RUN_DIR $SVDIR $(type -t service-daemon || echo none)"));
        assertEquals("+ echo /run/me\n/run/me\n", run("set -x\necho $RUN_DIR"));

        // A chat's own terminal, which starts them as any terminal does; the marks come from the file beside it.
        File home = folder.newFolder("home"), set = new File(home, ".termux/shell-integration");
        assertTrue(set.mkdirs());
        for (String name : new String[] {"assistant.sh", "assistant.bash", "termux-launcher.bash"}) java.nio.file.Files.copy(
            new File("src/main/assets/shell-integration", name).toPath(), new File(set, name).toPath());
        java.nio.file.Files.write(new File(home, ".bashrc").toPath(), "export MINE=yes\n".getBytes());
        ProcessBuilder builder = new ProcessBuilder("bash", "--noprofile", "--rcfile", new File(set, "assistant.bash").getPath(), "-i")
            .directory(home).redirectErrorStream(true);
        builder.environment().put("HOME", home.getPath());
        builder.environment().put("PREFIX", folder.getRoot().getPath() + "/.usr");
        Process process = builder.start();
        process.getOutputStream().write("echo \"<$RUN_DIR $SVDIR $MINE $INPUTRC $(printenv INPUTRC)>\"\nexit\n".getBytes());
        process.getOutputStream().close();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int b; (b = process.getInputStream().read()) >= 0; ) out.write(b);
        String said = out.toString("UTF-8");
        assertTrue(said, said.contains("</run/me /sv  /dev/null >") && !said.contains("noise"));
    }

    @Test
    public void onlyWhatIsWatchedIsColoured() throws Exception {
        folder.newFolder("sub");
        assertTrue(run("ls").contains("\033["));
        assertTrue(run("echo cat | grep a").contains("\033["));
        assertEquals("sub\n", run("ls | cat"));
        assertEquals("sub\n", run("x=$(ls); echo \"$x\""));
        assertFalse(run("ls > out; cat out").contains("\033["));
    }

    /** What the model is told, or a log holds, would have what stands around the command in it. */
    @Test
    public void aCommandThatTracesItselfOrTurnsItsOwnOutputRunsBare() throws Exception {
        folder.newFolder("sub");
        assertEquals("+ ls\nsub\n", run("set -x\nls"));
        assertEquals("+ ls\nsub\n", run("set -ex; ls"));
        assertEquals("+ ls\nsub\n", run("set -euo pipefail -x; ls"));
        assertEquals("cat\n", run("exec > >(tee log.txt) 2>&1; echo cat | grep a"));
    }

    @Test
    public void theCommandRunsAsItWouldAlone() throws Exception {
        assertEquals("bash: line 2: nosuch: command not found\n", run("true\nnosuch"));
        assertEquals(127, code);
        assertEquals("[] 0\n", run("echo \"[$1] $#\""));
        assertEquals("", run("grep -q x /dev/null"));
        assertEquals(1, code);
        run("exit 7");
        assertEquals(7, code);
    }
}
