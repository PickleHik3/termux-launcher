package com.termux.app.install;

import static org.junit.Assert.assertEquals;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** The prelude's {@code pkg}, run by a real bash against stand-in package managers that print their arguments. */
public class InstallScriptTest {

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private static final String COMMAND =
        "pkg install -y x11-repo && pkg install -y xwayland openbox && pkg update && pkg upgrade -y && pkg list-installed";

    private String run(boolean pacman) throws Exception {
        File bin = tmp.newFolder("bin");
        File prefix = tmp.newFolder("prefix");
        File log = new File(tmp.getRoot(), "calls");
        String record = "#!/bin/sh\necho \"${0##*/} $*\" >> '" + log + "'\n";
        String[] tools = pacman ? new String[] {"pkg", "pacman"} : new String[] {"pkg", "dpkg"};
        for (String tool : tools) {
            File f = new File(bin, tool);
            Files.write(f.toPath(), record.getBytes(StandardCharsets.UTF_8));
            f.setExecutable(true);
        }
        if (pacman) {
            new File(prefix, "etc").mkdirs();
            new File(prefix, "etc/pacman.conf").createNewFile();
        }
        File script = new File(tmp.getRoot(), "run.sh");
        String bash = new File("/usr/bin/bash").canExecute() ? "/usr/bin/bash" : "/bin/bash";
        Files.write(script.toPath(), InstallScript.of(bash, new File(tmp.getRoot(), "pid").getPath(), COMMAND)
            .getBytes(StandardCharsets.UTF_8));
        ProcessBuilder builder = new ProcessBuilder(bash, script.getPath()).redirectErrorStream(true);
        builder.environment().put("PATH", bin.getPath());
        builder.environment().put("PREFIX", prefix.getPath());
        Process p = builder.start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(out, 0, p.waitFor());
        return log.exists() ? new String(Files.readAllBytes(log.toPath()), StandardCharsets.UTF_8) : "";
    }

    @Test public void onAptPkgAnswersYesAndAHalfDoneDpkgIsFinishedFirst() throws Exception {
        assertEquals(String.join("\n",
            "dpkg --configure -a --force-confdef --force-confold",
            "pkg install -y -o Dpkg::Options::=--force-confnew -y x11-repo",
            "pkg install -y -o Dpkg::Options::=--force-confnew -y xwayland openbox",
            "pkg update",
            "pkg upgrade -y -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold",
            "pkg list-installed", ""), run(false));
    }

    @Test public void onPacmanPkgIsPacmanWithoutTheRepoNamesOrQuestions() throws Exception {
        assertEquals(String.join("\n",
            "pacman -S --needed --noconfirm xwayland openbox",
            "pacman -Syu --noconfirm",
            "pacman -Syu --noconfirm",
            "pkg list-installed", ""), run(true));
    }

    @Test public void theScriptRecordsItsPidFirst() {
        String script = InstallScript.of("/bin/bash", "/p/tmp/it's.pid", "true");
        assertEquals("#!/bin/bash\necho $$ > '/p/tmp/it'\\''s.pid'\n", script.substring(0, script.indexOf("export")));
    }
}
