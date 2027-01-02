package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import com.termux.shared.termux.TermuxConstants;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

/** An app update has to carry its tl-repath into a prefix that is already installed. */
public class RepathToolTest {

    private static final String PREFIX = "/data/data/io.trmx.tl/files/usr";

    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private File prefix;

    @Before
    public void stockPrefix() throws IOException {
        prefix = folder.newFolder("usr");
        write("bin/dpkg-deb", "stock dpkg-deb");
        write("etc/termux-login.sh", "stock login hook");
        write("bin/am", "stock am");
        write("var/lib/dpkg/diversions", "");
    }

    @Test
    public void anUpdateReplacesBothCopiesAndKeepsTheStockDpkgDeb() throws IOException {
        RepathTool.place(prefix, name -> bytes("tool 1"));
        RepathTool.divert(prefix, PREFIX, name -> bytes("tool 1"), "installed 1");
        assertTrue(read("etc/termux-login.sh").contains(". " + PREFIX + "/libexec/tl-repath/login.sh"));
        write("etc/termux-login.sh", "edited");

        assertTrue(RepathTool.refresh(prefix, PREFIX, "installed 2", name -> bytes("tool 2")));

        assertEquals("tool 2", read("libexec/tl-repath/tl-repath"));
        assertEquals("tool 2", read("bin/dpkg-deb"));
        assertTrue(new File(prefix, "bin/dpkg-deb").canExecute());
        assertEquals("tool 2", read("bin/as-termux"));
        assertEquals("stock dpkg-deb", read("bin/dpkg-deb.distrib"));
        assertEquals("an edited login hook is the user's", "edited", read("etc/termux-login.sh"));
        assertEquals(PREFIX + "/bin/dpkg-deb\n" + PREFIX + "/bin/dpkg-deb.distrib\n:\n"
            + PREFIX + "/etc/termux-login.sh\n" + PREFIX + "/etc/termux-login.sh.distrib\n:\n"
            + PREFIX + "/bin/am\n" + PREFIX + "/bin/am.distrib\n:\n", read("var/lib/dpkg/diversions"));
        assertEquals("tool 2", read("bin/am"));
        assertEquals("stock am", read("bin/am.distrib"));
        assertFalse("the next start has nothing to do",
            RepathTool.refresh(prefix, PREFIX, "installed 2", name -> { throw new IOException("read again"); }));
    }

    /** com.termux runs its own packages as they are, and has no tool for a 32-bit phone. */
    @Test
    public void termuxItselfIsLeftAsItIs() throws Exception {
        org.junit.Assume.assumeTrue(TermuxConstants.TERMUX_PACKAGE_NAME.equals("com.termux"));
        write("bin/dpkg-deb.distrib", "diverted by the user");
        RepathTool.moveBootstrap(null, prefix, prefix.getPath());
        RepathTool.recordChecksums(prefix.getPath());
        RepathTool.refreshAtStart(null);
        assertEquals("stock dpkg-deb", read("bin/dpkg-deb"));
        assertFalse(new File(prefix, "libexec").exists());
    }

    /** A prefix from before the app stood in for am: its am names com.termux, and Android refuses it. */
    @Test
    public void anUpdateTakesAmOverInAPrefixThatStillHasTheStockOne() throws IOException {
        RepathTool.place(prefix, name -> bytes("tool 1"));
        RepathTool.divert(prefix, PREFIX, name -> bytes("tool 1"), "installed 1");
        String before = PREFIX + "/bin/dpkg-deb\n" + PREFIX + "/bin/dpkg-deb.distrib\n:\n";
        write("var/lib/dpkg/diversions", before);
        write("bin/am", "stock am");
        assertTrue(new File(prefix, "bin/am.distrib").delete());

        assertTrue(RepathTool.refresh(prefix, PREFIX, "installed 2", name -> bytes("tool 2")));
        assertTrue(RepathTool.refresh(prefix, PREFIX, "installed 3", name -> bytes("tool 3")));

        assertEquals("tool 3", read("bin/am"));
        assertEquals("stock am", read("bin/am.distrib"));
        assertEquals(before + PREFIX + "/bin/am\n" + PREFIX + "/bin/am.distrib\n:\n", read("var/lib/dpkg/diversions"));
    }

    /** dpkg refuses every install once a file is diverted twice, and the launcher's am is nobody's stock one. */
    @Test
    public void anUpdateAfterThePackageOfAmWasRemovedDivertsNothingTwice() throws IOException {
        RepathTool.Bundled bundled = name -> bytes(name.equals("am") ? "exec " + PREFIX + "/bin/am.distrib" : "tool");
        RepathTool.place(prefix, bundled);
        RepathTool.divert(prefix, PREFIX, bundled, "installed 1");
        String diversions = read("var/lib/dpkg/diversions");
        assertTrue(new File(prefix, "bin/am.distrib").delete());

        assertTrue(RepathTool.refresh(prefix, PREFIX, "installed 2", bundled));

        assertEquals(diversions, read("var/lib/dpkg/diversions"));
        assertFalse(new File(prefix, "bin/am.distrib").exists());
    }

    @Test
    public void anAmTheUserDivertedThemselvesIsLeftAlone() throws IOException {
        RepathTool.place(prefix, name -> bytes("tool 1"));
        RepathTool.divert(prefix, PREFIX, name -> bytes("tool 1"), "installed 1");
        String own = PREFIX + "/bin/am\n" + PREFIX + "/bin/am.real\n:\n";
        write("var/lib/dpkg/diversions", own);
        write("bin/am", "the user's am");
        assertTrue(new File(prefix, "bin/am.distrib").delete());

        assertTrue(RepathTool.refresh(prefix, PREFIX, "installed 2", name -> bytes("tool 2")));

        assertEquals("the user's am", read("bin/am"));
        assertEquals(own, read("var/lib/dpkg/diversions"));
    }

    @Test
    public void aDpkgDebThatWasNeverDivertedIsLeftAlone() throws IOException {
        assertFalse(RepathTool.refresh(prefix, PREFIX, "installed 2", name -> bytes("tool 2")));
        assertEquals("stock dpkg-deb", read("bin/dpkg-deb"));
    }

    @Test
    public void noScriptTheAppShipsIsTakenForOneMadeForTermux() throws IOException {
        List<String> taken = new ArrayList<>();
        try (Stream<Path> assets = Files.walk(Paths.get("src/main/assets"))) {
            for (Path asset : (Iterable<Path>) assets.filter(Files::isRegularFile)::iterator) {
                // It is the disguise, so it names the folder it stands in for.
                if (asset.endsWith("repath/as-termux")) continue;
                String text = new String(Files.readAllBytes(asset), StandardCharsets.ISO_8859_1);
                if (text.startsWith("#!") && text.matches("(?s).*/data/(data|user/0)/com\\.termux/.*")) {
                    taken.add(asset.toString());
                }
            }
        }
        assertEquals("these would run in the disguise", Collections.emptyList(), taken);
    }

    /** The id is compiled into them: one changed without repath/build.sh fails every setup and install. */
    @Test
    public void theCompiledToolsAreForThisApp() throws IOException {
        String folder = PREFIX.substring(0, PREFIX.indexOf("files/"));
        for (String abi : new String[]{"arm64-v8a", "x86_64"}) for (String tool : new String[]{"tl-repath", "libtl-as-termux.so"}) {
            byte[] file = Files.readAllBytes(Paths.get("src/main/assets/repath", abi, tool));
            assertTrue(abi + "/" + tool, new String(file, StandardCharsets.ISO_8859_1).contains(folder));
        }
    }

    /**
     * The termux-api command names its add-on inside a compiled library, where nothing but folders was
     * rewritten: it went on calling Termux's own add-on. A class name of the same start stays.
     */
    @Test
    public void aCompiledFileCallsThisEditionsAddOn() throws Exception {
        assumeTrue("the tool built for x86_64 runs only there", System.getProperty("os.name").equals("Linux")
            && System.getProperty("os.arch").matches("amd64|x86_64"));
        String compiled = "\177ELF\0com.termux.api/.TermuxApiReceiver\0\0com.termux.api://listen\0"
            + "com.termux.api.TermuxApiReceiver\0/data/data/com.termux/files/usr/bin/am\0";
        write("lib/libtermux-api.so", compiled);
        File tool = new File(prefix, "tl-repath");
        Files.copy(Paths.get("src/main/assets/repath/x86_64/tl-repath"), tool.toPath());
        assertTrue(tool.setExecutable(true));

        assertEquals(0, new ProcessBuilder(tool.getPath(), "--tree", new File(prefix, "lib").getPath())
            .inheritIO().start().waitFor());

        assertEquals("\177ELF\0io.trmx.tl.api/.TermuxApiReceiver\0\0io.trmx.tl.api://listen\0"
            + "com.termux.api.TermuxApiReceiver\0/data/data/io.trmx.tl/files/usr/bin/am\0", read("lib/libtermux-api.so"));
    }

    private static byte[] bytes(String text) { return text.getBytes(StandardCharsets.UTF_8); }

    private String read(String path) throws IOException {
        return new String(Files.readAllBytes(new File(prefix, path).toPath()), StandardCharsets.UTF_8);
    }

    private void write(String path, String text) throws IOException {
        File file = new File(prefix, path);
        Files.createDirectories(file.getParentFile().toPath());
        Files.write(file.toPath(), bytes(text));
    }
}
