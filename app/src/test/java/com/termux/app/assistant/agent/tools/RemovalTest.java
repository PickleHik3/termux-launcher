package com.termux.app.assistant.agent.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.file.Files;

/** What a delete is said to take before it may run. */
public class RemovalTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private String takes(String line) {
        Removal takes = Removal.of(line, path -> path.startsWith("/") ? new File(path) : new File(folder.getRoot(), path));
        return takes == null ? null : takes.files + " " + takes.bytes;
    }

    private void write(String name, int bytes) throws Exception {
        File file = new File(folder.getRoot(), name);
        file.getParentFile().mkdirs();
        Files.write(file.toPath(), new byte[bytes]);
    }

    @Test
    public void aPlainDeleteIsCounted() throws Exception {
        write("a.txt", 10);
        write("b.txt", 20);
        write(".hidden.txt", 5);
        write("site/x/one", 100);
        write("site/two", 1);
        write("two words", 3);
        new File(folder.getRoot(), "empty").mkdir();
        Files.createSymbolicLink(new File(folder.getRoot(), "link").toPath(), new File(folder.getRoot(), "site").toPath());

        assertEquals("1 10", takes("rm a.txt"));
        assertEquals("1 10", takes("rm -f a.txt gone.txt"));
        assertEquals("2 30", takes("rm *.txt"));
        assertEquals("2 101", takes("rm -rf site/"));
        assertEquals("2 101", takes("rm -r site site/x"));
        assertEquals("1 3", takes("rm 'two words'"));
        assertEquals("the link goes, and nothing behind it", "1 0", takes("rm -r link"));
        assertNull("rm leaves a folder alone without -r", takes("rm site"));
        assertNull("nothing goes", takes("rm gone.txt"));
        assertNull(takes("rm -r empty"));
    }

    /** Too little said would be worse than nothing. */
    @Test
    public void whatOnlyTheShellKnowsIsNotCounted() throws Exception {
        write("a", 10);
        write("b", 10);
        for (String line : new String[] {"rm a; rm b", "rm a && ls", "rm $X", "rm \"$X\" a", "rm {a,b}", "rm a b > log", "rm [ab]", "rm */a", "rm '*'",
            "rm a\nrm b", "X=1 rm a", "ls a", "find . -delete", "rm", "rm -r .", "rm -r ..", "rm a\\ b", "sudo rm a", "rm 'a", "rm ~other/a", "# rm a"}) {
            assertNull(line, takes(line));
        }
    }

    @Test
    public void moreThanCanBeCountedAtOnceIsNotSaid() throws Exception {
        for (int i = 0; i < 5_100; i++) write("many/" + i, 0);
        assertNull(takes("rm -r many"));
    }
}
