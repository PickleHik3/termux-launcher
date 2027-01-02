package com.termux.app.terminal;

import static com.termux.app.terminal.MadeForTermuxNotice.Offer.NONE;
import static com.termux.app.terminal.MadeForTermuxNotice.Offer.REPORT;
import static com.termux.app.terminal.MadeForTermuxNotice.Offer.RUN_AS_TERMUX;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Only a failure that names the Termux app's folder is worth interrupting for. */
public class MadeForTermuxNoticeTest {

    private static final String BAD_PATH = "$ ./x\nbash: /data/data/com.termux/files/usr/etc/x: No such file or directory\n";

    @Test
    public void aFailureNamingTermuxsFolderIsOfferedAgain() {
        assertEquals(RUN_AS_TERMUX, MadeForTermuxNotice.offerFor(1, BAD_PATH));
        assertEquals(RUN_AS_TERMUX, MadeForTermuxNotice.offerFor(126, "cat: /data/user/0/com.termux/files: Permission denied"));
    }

    @Test
    public void successInterruptionAndOtherFailuresSayNothing() {
        assertEquals(NONE, MadeForTermuxNotice.offerFor(0, BAD_PATH));
        assertEquals(NONE, MadeForTermuxNotice.offerFor(130, BAD_PATH));
        assertEquals(NONE, MadeForTermuxNotice.offerFor(-1, BAD_PATH));
        // A class or package name alone is no path.
        assertEquals(NONE, MadeForTermuxNotice.offerFor(1, "am: com.termux.app.TermuxActivity not started"));
    }

    @Test
    public void aRunAsTermuxThatFailsIsReportedNotRepeated() {
        assertEquals(REPORT, MadeForTermuxNotice.offerFor(1, "$ as-termux\nRunning as Termux\n" + BAD_PATH));
    }
}
