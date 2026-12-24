package com.termux.app.store;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** The same launchers and limits as tlstore's own suite (scripts/test.sh, "an item that wants a recent launcher"). */
public final class StoreCatalogueTest {

    private static final String EGL = "mesa-wayland-egl", ARM = "aarch64", X86 = "x86_64";

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private static String row(String name, String version, String options) {
        return name + "\tarchive\t" + version + "\tcom.termux\tbinaries:x\tdigest\t-\t-\t" + options + "\tSummary.\n";
    }

    @Test public void eachLauncherGetsTheBuildItIsNewEnoughFor() {
        String list = "# tlstore catalog\tserial=1\n"
            + row(EGL, "26.4.0+tl.1", "host=launcher;min-launcher=2.0.0-pre.13")
            + row(EGL, "26.3.1+tl.4", "host=launcher")
            + row(EGL + "-extra", "9", "host=launcher");
        String[] newer = {"2.0.0-pre.13", "2.0.0-pre.13.dns", "2.0.0-pre.14", "2.0.0-rc.1", "2.0.0", "2.0.1",
            "2.1.0-pre.1", "2.0.0-pre.1+dev.08eaf5741", "2.0.0-pre.1+rel.08eaf5741"};
        String[] older = {"1.3.0", "2.0.0-pre.2", "2.0.0-pre.12", "2.0.0-beta.99", "2.0.0-pre.1+hotfix1",
            "1.0.6+dev.08eaf5741"};
        for (String launcher : newer)
            assertEquals(launcher, "26.4.0+tl.1", StoreCatalogue.version(list, launcher, ARM, EGL));
        for (String launcher : older)
            assertEquals(launcher, "26.3.1+tl.4", StoreCatalogue.version(list, launcher, ARM, EGL));
        assertNull(StoreCatalogue.version(row(EGL, "26.4.0+tl.1", "min-launcher=2.0.0"), "2.0.0-pre.12", ARM, EGL));
        assertNull(StoreCatalogue.version(list, "2.0.0", ARM, "mesa"));
    }

    @Test public void anItemWithoutABuildForThisProcessorIsNotListed() {
        String list = row(EGL, "26.4.0+tl.1", "host=launcher") + row(EGL, "26.3.1+tl.4", "host=launcher;x86_64:digest=ab");
        assertEquals("26.4.0+tl.1", StoreCatalogue.version(list, "2.0.0", ARM, EGL));
        assertEquals("26.3.1+tl.4", StoreCatalogue.version(list, "2.0.0", X86, EGL));
        assertNull(StoreCatalogue.version(list, "2.0.0", "armv8l", EGL));
    }

    /** After an app update the list that came with it can be newer than the one downloaded before. */
    @Test public void theNewerOfTheTwoListsAnswers() throws IOException {
        File shipped = list("shipped", 2026122402, "26.3.3+tl.7"), older = list("older", 2026122203, "26.3.1+tl.6");
        File newer = list("newer", 2026122500, "26.4.0+tl.1"), none = new File(folder.getRoot(), "none");
        assertEquals("26.3.3+tl.7", version(shipped, older));
        assertEquals("26.4.0+tl.1", version(shipped, newer));
        assertEquals("26.3.3+tl.7", version(shipped, none));
        assertNull(StoreCatalogue.current(none, none));
    }

    private static String version(File shipped, File refreshed) {
        return StoreCatalogue.version(StoreCatalogue.current(shipped, refreshed), "2.0.0", ARM, EGL);
    }

    private File list(String name, long serial, String version) throws IOException {
        File file = folder.newFile(name);
        Files.write(file.toPath(), ("# tlstore catalog\tserial=" + serial + "\n" + row(EGL, version, "-")).getBytes(StandardCharsets.UTF_8));
        return file;
    }
}
