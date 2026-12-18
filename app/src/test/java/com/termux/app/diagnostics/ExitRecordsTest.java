package com.termux.app.diagnostics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.ActivityManager;
import android.app.Application;
import android.app.ApplicationExitInfo;
import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.io.ByteArrayInputStream;
import java.util.TimeZone;

/** The Recent exits section: line format, the main and render threads' blocks of a trace, and the end-to-end read. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class)
public class ExitRecordsTest {
    private static final String ANR_TRACE =
        "----- pid 4242 at 2026-12-15 10:00:00.123456789+0300 -----\n"
        + "Cmd line: com.example.app\n"
        + "Build fingerprint: 'google/x/y'\n"
        + "Subject: Input dispatching timed out (Waiting because no window has focus)\n"
        + "\n"
        + "DALVIK THREADS (3):\n"
        + "\"Signal Catcher\" daemon prio=10 tid=2 Runnable\n"
        + "  native: #00 pc 0001 libc.so\n"
        + "\n"
        + "\"main\" prio=5 tid=1 Blocked\n"
        + "  | group=\"main\" sCount=1 ucsCount=0\n"
        + "  at com.example.Foo.bar(Foo.java:42)\n"
        + "  - waiting to lock <0x0a1b> held by thread 7\n"
        + "  at android.os.Handler.dispatchMessage(Handler.java:106)\n"
        + "\n"
        + "\"RenderThread\" daemon prio=7 tid=9 Native\n"
        + "  at com.example.Render.run(Render.java:1)\n"
        + "\n"
        + "----- end 4242 -----\n";

    @Test
    public void everyReasonHasAName_andAnUnknownOneItsNumber() {
        for (int r = 0; r <= 16; r++) assertFalse(ExitRecords.reasonName(r), Character.isDigit(ExitRecords.reasonName(r).charAt(0)));
        assertEquals("ANR", ExitRecords.reasonName(ApplicationExitInfo.REASON_ANR));
        assertEquals("CRASH_NATIVE", ExitRecords.reasonName(ApplicationExitInfo.REASON_CRASH_NATIVE));
        assertEquals("99", ExitRecords.reasonName(99));
        assertEquals("CACHED", ExitRecords.importanceName(400));
        assertEquals("777", ExitRecords.importanceName(777));
    }

    @Test
    public void aLineIsOneLine_withTheProcessNameOnlyWhenItIsNotTheMainOne() {
        TimeZone utc = TimeZone.getTimeZone("UTC");
        String main = ExitRecords.formatLine(0L, 6, 100, 204800, 307200, "user request\nsecond", "com.x", "com.x", utc);
        assertEquals("1970-01-01T00:00:00+0000  ANR  importance FOREGROUND  pss 200 MB  rss 300 MB  user request second", main);
        String other = ExitRecords.formatLine(0L, 3, 400, 0, 0, null, "com.x:tai_runtime", "com.x", utc);
        assertEquals("1970-01-01T00:00:00+0000  LOW_MEMORY  importance CACHED  pss n/a  rss n/a  process com.x:tai_runtime", other);
        assertFalse(other.contains("\n"));
    }

    @Test
    public void aTraceKeepsItsHeaderAndTheMainBlock_butNoOtherThread() {
        String s = ExitRecords.traceSummary(ANR_TRACE);
        assertTrue(s.contains("----- pid 4242"));
        assertTrue(s.contains("Cmd line: com.example.app"));
        assertTrue(s.contains("Subject: Input dispatching"));
        assertTrue(s.contains("\"main\" prio=5 tid=1 Blocked"));
        assertTrue(s.contains("at com.example.Foo.bar(Foo.java:42)"));
        assertTrue(s.contains("held by thread 7"));
        assertFalse(s.contains("Signal Catcher"));
        assertFalse(s.contains("Build fingerprint"));
    }

    @Test
    public void theRenderThreadBlockFollowsTheMainOne_soAMainThreadWaitingOnItShowsWhy() {
        String s = ExitRecords.traceSummary(ANR_TRACE);
        assertTrue(s, s.contains("\"RenderThread\" daemon prio=7 tid=9 Native\n  at com.example.Render.run(Render.java:1)\n"));
        assertTrue(s, s.indexOf("\"main\"") < s.indexOf("\"RenderThread\""));
    }

    @Test
    public void aRenderThreadListedBeforeMainIsStillKept_afterIt() {
        String trace = "----- pid 7 at x -----\nCmd line: com.example.app\n\n"
            + "\"RenderThread\" daemon prio=7 tid=12 Native\n  native: #00 pc 0001 libhwui.so (DrawFrame)\n\n"
            + "\"main\" prio=5 tid=1 Native\n  at android.graphics.HardwareRenderer.nSyncAndDrawFrame(Native method)\n\n"
            + "----- end 7 -----\n";
        String s = ExitRecords.traceSummary(trace);
        assertTrue(s, s.contains("libhwui.so (DrawFrame)"));
        assertTrue(s, s.indexOf("nSyncAndDrawFrame") < s.indexOf("libhwui.so (DrawFrame)"));
    }

    @Test
    public void aTraceWithNoLeadingPidLineStopsAtTheNextProcess() {
        String trace = "\"main\" prio=5 tid=1 Native\n  at a.B.c(B.java:1)\n\n"
            + "----- pid 11 at x -----\nCmd line: system_server\n"
            + "\"RenderThread\" daemon prio=7 tid=9 Native\n  at other.Process.render(Process.java:9)\n\n";
        String s = ExitRecords.traceSummary(trace);
        assertTrue(s, s.contains("at a.B.c(B.java:1)"));
        assertFalse(s, s.contains("pid 11"));
        assertFalse(s, s.contains("other.Process.render"));
    }

    @Test
    public void anotherProcessesRenderThreadIsNeverTaken() {
        String trace = "----- pid 10 at x -----\nCmd line: com.example.app\n"
            + "\"main\" prio=5 tid=1 Native\n  at a.B.c(B.java:1)\n\n"
            + "----- end 10 -----\n"
            + "----- pid 11 at x -----\nCmd line: system_server\n"
            + "\"RenderThread\" daemon prio=7 tid=9 Native\n  at other.Process.render(Process.java:9)\n\n"
            + "----- end 11 -----\n";
        String s = ExitRecords.traceSummary(trace);
        assertTrue(s, s.contains("at a.B.c(B.java:1)"));
        assertFalse(s, s.contains("other.Process.render"));
    }

    @Test
    public void crlfTraceReadsTheSame() {
        assertEquals(ExitRecords.traceSummary(ANR_TRACE), ExitRecords.traceSummary(ANR_TRACE.replace("\n", "\r\n")));
    }

    @Test
    public void aTraceWithNoMainBlock_saysSo() {
        String s = ExitRecords.traceSummary("----- pid 1 at x -----\nCmd line: a.b\n\n\"Other\" prio=5\n  at a.b(C.java:1)\n");
        assertTrue(s.contains("Cmd line: a.b"));
        assertTrue(s.contains("no main thread block in the trace"));
        assertFalse(s.contains("Other"));
    }

    @Test
    public void emptyAndNullTraces_sayEmpty() {
        assertEquals("trace is empty\n", ExitRecords.traceSummary(""));
        assertEquals("trace is empty\n", ExitRecords.traceSummary(null));
    }

    @Test
    public void aHugeMainBlockIsCut_andSaysSo() {
        StringBuilder t = new StringBuilder("\"main\" prio=5 tid=1 Blocked\n");
        for (int i = 0; i < 5000; i++) t.append("  at com.example.Deep.frame").append(i).append("(Deep.java:1)\n");
        t.append("\n\"Next\" prio=5\n");
        String s = ExitRecords.traceSummary(t.toString());
        assertTrue(s.contains("[main thread block cut at 16 KB]"));
        assertTrue(s.length() <= ExitRecords.MAX_BLOCK_CHARS + 64);
        assertFalse(s.contains("Next"));
    }

    @Test
    public void emptyAndNullStreams_readAsEmpty() throws Exception {
        assertEquals("", ExitRecords.readCapped(null));
        assertEquals("", ExitRecords.readCapped(new ByteArrayInputStream(new byte[0])));
        assertEquals("native crash record present, 12 bytes", ExitRecords.nativeCrashLine(12));
    }

    @Test
    public void theSectionListsTheRecordsOfThisPackage() {
        Context context = ApplicationProvider.getApplicationContext();
        org.robolectric.shadows.ShadowActivityManager shadow = Shadows.shadowOf(
            (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE));
        shadow.addApplicationExitInfo(context.getPackageName(), 11, ApplicationExitInfo.REASON_ANR, 0);
        shadow.addApplicationExitInfo(context.getPackageName() + ":tai_runtime", 12, ApplicationExitInfo.REASON_LOW_MEMORY, 0);
        String s = ExitRecords.section(context);
        assertTrue(s, s.startsWith("## Recent exits\n"));
        assertTrue(s, s.contains("  ANR  "));
        assertTrue(s, s.contains("  LOW_MEMORY  "));
        assertTrue(s, s.contains("process " + context.getPackageName() + ":tai_runtime"));
    }

    @Test
    public void aFreezeBehindManyHelperExitsStillGetsItsLineAndItsTrace() {
        Context context = ApplicationProvider.getApplicationContext();
        org.robolectric.shadows.ShadowActivityManager shadow = Shadows.shadowOf(
            (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE));
        // The freeze first (oldest), then more helper exits than the section lists.
        shadow.addApplicationExitInfo(context.getPackageName(), 11, ApplicationExitInfo.REASON_ANR, 0);
        for (int i = 0; i < ExitRecords.MAX_RECORDS + 3; i++) {
            shadow.addApplicationExitInfo(context.getPackageName() + ":tai_runtime", 20 + i,
                ApplicationExitInfo.REASON_LOW_MEMORY, 0);
        }
        String s = ExitRecords.section(context);
        assertTrue(s, s.contains("  ANR  "));
        assertTrue(s, s.contains("### Not responding at "));
        int lowMemoryLines = s.split("  LOW_MEMORY  ", -1).length - 1;
        assertEquals(s, ExitRecords.MAX_RECORDS, lowMemoryLines);
    }

    @Test
    public void aSleepingTopProcessIsNamed() {
        assertEquals("TOP_SLEEPING", ExitRecords.importanceName(325));
        assertEquals("150", ExitRecords.importanceName(150));
    }

    @Test
    public void aTraceOfSeveralProcessesNeverGivesAnotherProcessesMainThread() {
        String trace = "----- pid 10 at 2026-12-15 10:00:00 -----\nCmd line: com.example.app\n"
            + "\"Signal Catcher\" daemon prio=10 tid=4 Runnable\n  at a.B.c(B.java:1)\n\n"
            + "----- end 10 -----\n"
            + "----- pid 11 at 2026-12-15 10:00:01 -----\nCmd line: system_server\n"
            + "\"main\" prio=5 tid=1 Native\n  at other.Process.frame(Process.java:9)\n\n"
            + "----- end 11 -----\n";
        String s = ExitRecords.traceSummary(trace);
        assertTrue(s, s.contains("no main thread block in the trace"));
        assertTrue(s, !s.contains("other.Process.frame"));
        assertTrue(s, !s.contains("system_server"));
    }

    @Test
    public void aMissingContextStillYieldsASection() {
        assertTrue(ExitRecords.section(null).contains("could not read"));
    }
}
