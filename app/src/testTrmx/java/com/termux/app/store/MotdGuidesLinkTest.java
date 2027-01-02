package com.termux.app.store;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.R;

import org.junit.Test;
import org.robolectric.RuntimeEnvironment;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/** The welcome as the Trmx edition prints it: everything the other one says, and a link to the page about Termux guides. */
public class MotdGuidesLinkTest extends MotdScriptTest {

    /** It breaks like every other line there. */
    @Test public void theTermuxGuidesLinkIsOnlyWhereAsTermuxIs() throws Exception {
        assertFalse(run(43).contains("Following a Termux guide?"));
        File asTermux = new File(bin, "as-termux");
        Files.write(asTermux.toPath(), "#!/bin/sh\n".getBytes(StandardCharsets.UTF_8));
        assertTrue(asTermux.setExecutable(true));
        for (String language : LANGUAGES) {
            install(language);
            String guides = RuntimeEnvironment.getApplication().getString(R.string.motd_termux_guides);
            for (int columns : new int[] {18, 41, 200}) {
                List<String> rows = lines(run(columns));
                for (String row : rows) assertTrue(columns + ": [" + row + "]", width(row) <= columns);
                assertTrue(language + " at " + columns, String.join(" ", rows).endsWith(guides));
            }
        }
    }
}
