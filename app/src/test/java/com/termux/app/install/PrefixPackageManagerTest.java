package com.termux.app.install;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.install.PrefixPackageManager.Kind;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * The one apt-or-pacman rule, its shell test run by a real bash and its Java reading of the same
 * files held to the same answer for every prefix.
 */
public class PrefixPackageManagerTest {

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    /** termux-tools' termux-setup-package-manager as a bootstrap built for {@code builtIn} ships it. */
    private static String upstreamResolver(String builtIn) {
        return "#!/bin/bash\n\n"
            + "if [ -z \"${TERMUX_APP_PACKAGE_MANAGER-}\" ]; then\n"
            + "\tif [ -n \"${TERMUX_MAIN_PACKAGE_FORMAT-}\" ]; then\n"
            + "\t\tTERMUX_APP_PACKAGE_MANAGER=\"$([ \"${TERMUX_MAIN_PACKAGE_FORMAT-}\" = \"debian\" ] && echo \"apt\" || echo \"${TERMUX_MAIN_PACKAGE_FORMAT-}\")\"\n"
            + "\telse\n"
            + "\t\tTERMUX_APP_PACKAGE_MANAGER=\"" + builtIn + "\"\n"
            + "\tfi\n"
            + "fi\n\n"
            + "case \"${TERMUX_APP_PACKAGE_MANAGER-}\" in\n"
            + "\tapt|pacman) :;;\n"
            + "\t*) echo \"Unsupported package manager \\\"${TERMUX_APP_PACKAGE_MANAGER-}\\\".\" 1>&2; exit 1;;\n"
            + "esac\n"
            + "export TERMUX_APP_PACKAGE_MANAGER\n";
    }

    private File prefix(String resolver, boolean pacmanPackages, boolean dpkgStatus) throws IOException {
        File prefix = tmp.newFolder();
        if (resolver != null) write(new File(prefix, PrefixPackageManager.RESOLVER), resolver);
        if (pacmanPackages) {
            assertTrue(new File(prefix, PrefixPackageManager.PACMAN_LOCAL + "/bash-5.2-1").mkdirs());
            write(new File(prefix, "etc/pacman.conf"), "[main]\n");
        }
        if (dpkgStatus) write(new File(prefix, "var/lib/dpkg/status"), "Package: dpkg\n");
        return prefix;
    }

    private static void write(File file, String text) throws IOException {
        File dir = file.getParentFile();
        if (!dir.isDirectory()) assertTrue(dir.mkdirs());
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    /** The shell test's answer in {@code prefix}, with {@code env} exported first. */
    private static Kind shell(File prefix, String env) throws Exception {
        ProcessBuilder pb = new ProcessBuilder("bash", "-c",
            env + "if " + PrefixPackageManager.SHELL_PACMAN_TEST + "; then echo pacman; else echo apt; fi");
        pb.environment().put("PREFIX", prefix.getPath());
        pb.environment().remove("TERMUX_APP_PACKAGE_MANAGER");
        pb.environment().remove("TERMUX_MAIN_PACKAGE_FORMAT");
        pb.redirectErrorStream(true);
        Process p = pb.start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        assertEquals(out, 0, p.waitFor());
        return "pacman".equals(out) ? Kind.PACMAN : Kind.APT;
    }

    /** Both readings of {@code prefix} give {@code expected}. */
    private static void assertBoth(String what, Kind expected, File prefix) throws Exception {
        assertEquals(what + " (shell)", expected, shell(prefix, ""));
        assertEquals(what + " (Java)", expected, PrefixPackageManager.of(prefix));
    }

    @Test public void theResolverDecidesWhateverToolsAreInstalled() throws Exception {
        assertBoth("pacman with dpkg pulled in (pong)", Kind.PACMAN,
            prefix(upstreamResolver("pacman"), true, true));
        assertBoth("stock apt", Kind.APT, prefix(upstreamResolver("apt"), false, true));
        assertBoth("apt with the pacman package installed", Kind.APT,
            prefix(upstreamResolver("apt"), true, true));
    }

    @Test public void withoutTheResolverThePackageDatabaseDecides() throws Exception {
        assertBoth("pacman's database holds packages", Kind.PACMAN, prefix(null, true, true));
        assertBoth("pacman's database is empty", Kind.APT, prefix(null, false, true));
        File versionOnly = prefix(null, false, true);
        write(new File(versionOnly, PrefixPackageManager.PACMAN_LOCAL + "/ALPM_DB_VERSION"), "9\n");
        assertBoth("pacman's database holds only its version file", Kind.APT, versionOnly);
        assertBoth("nothing at all", Kind.APT, prefix(null, false, false));
    }

    @Test public void aResolverThatRefusesIsNotPacman() throws Exception {
        assertBoth("pkg fails there too", Kind.APT, prefix("exit 1\n", false, true));
    }

    /** In a shell the app's variable outranks the default, as it does for pkg. */
    @Test public void theShellFollowsTheAppsVariableAsPkgDoes() throws Exception {
        File pacmanBuilt = prefix(upstreamResolver("pacman"), true, true);
        assertEquals(Kind.APT, shell(pacmanBuilt, "export TERMUX_APP_PACKAGE_MANAGER=apt; "));
        assertEquals(Kind.APT, shell(pacmanBuilt, "export TERMUX_MAIN_PACKAGE_FORMAT=debian; "));
        File none = prefix(null, false, false);
        assertEquals(Kind.PACMAN, shell(none, "export TERMUX_APP_PACKAGE_MANAGER=pacman; "));
        assertEquals(Kind.PACMAN, shell(none, "export TERMUX_MAIN_PACKAGE_FORMAT=pacman; "));
    }
}
