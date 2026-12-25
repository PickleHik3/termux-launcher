package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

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
        write("var/lib/dpkg/diversions", "");
    }

    @Test
    public void anUpdateReplacesBothCopiesAndKeepsTheStockDpkgDeb() throws IOException {
        RepathTool.place(prefix, name -> bytes("tool 1"));
        RepathTool.divert(prefix, PREFIX, name -> bytes("tool 1"), "installed 1");
        assertTrue(read("etc/termux-login.sh").contains(". " + PREFIX + "/libexec/tl-repath/login.sh"));
        write("etc/termux-login.sh", "edited");

        assertTrue(RepathTool.refresh(prefix, "installed 2", name -> bytes("tool 2")));

        assertEquals("tool 2", read("libexec/tl-repath/tl-repath"));
        assertEquals("tool 2", read("bin/dpkg-deb"));
        assertTrue(new File(prefix, "bin/dpkg-deb").canExecute());
        assertEquals("tool 2", read("bin/as-termux"));
        assertEquals("stock dpkg-deb", read("bin/dpkg-deb.distrib"));
        assertEquals("an edited login hook is the user's", "edited", read("etc/termux-login.sh"));
        assertEquals(PREFIX + "/bin/dpkg-deb\n" + PREFIX + "/bin/dpkg-deb.distrib\n:\n"
            + PREFIX + "/etc/termux-login.sh\n" + PREFIX + "/etc/termux-login.sh.distrib\n:\n", read("var/lib/dpkg/diversions"));
        assertFalse("the next start has nothing to do",
            RepathTool.refresh(prefix, "installed 2", name -> { throw new IOException("read again"); }));
    }

    @Test
    public void aDpkgDebThatWasNeverDivertedIsLeftAlone() throws IOException {
        assertFalse(RepathTool.refresh(prefix, "installed 2", name -> bytes("tool 2")));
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
        String folder = "/data/data/" + TermuxConstants.TERMUX_PACKAGE_NAME + "/";
        for (String abi : new String[]{"arm64-v8a", "x86_64"}) for (String tool : new String[]{"tl-repath", "libtl-as-termux.so"}) {
            byte[] file = Files.readAllBytes(Paths.get("src/main/assets/repath", abi, tool));
            assertTrue(abi + "/" + tool, new String(file, StandardCharsets.ISO_8859_1).contains(folder));
        }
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
