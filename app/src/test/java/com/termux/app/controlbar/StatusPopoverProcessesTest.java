package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.model.ReadingKind;
import com.termux.app.statusbar.SystemStatsController;

import org.junit.Test;

import java.lang.reflect.Constructor;
import java.util.List;

/** The More page's list: busiest first by the tab's measure, each with its meter. */
public class StatusPopoverProcessesTest {

    private static SystemStatsController.Proc proc(String name, double cpu, long rssKb) throws Exception {
        Constructor<SystemStatsController.Proc> make = SystemStatsController.Proc.class.getDeclaredConstructor(
            int.class, String.class, double.class, long.class, boolean.class);
        make.setAccessible(true);
        return make.newInstance(1, name, cpu, rssKb, false);
    }

    private static SystemStatsController.Stats stats() throws Exception {
        SystemStatsController.Stats s = new SystemStatsController.Stats();
        s.cpuPercent = 10;
        s.memTotalKb = 8L * 1024 * 1024;
        s.memUsedKb = 5L * 1024 * 1024;
        s.top.add(proc("org.firefox", 1.6, 820L * 1024));
        s.top.add(proc("system_server", 3.2, 480L * 1024));
        s.top.add(proc("com.youtube", 0.8, 1536L * 1024));
        return s;
    }

    @Test public void cpuRanksByShareOfTheProcessor() throws Exception {
        List<StatusPopoverProcesses.Row> rows = StatusPopoverProcesses.rank(stats(), ReadingKind.CPU);
        assertEquals("system_server", rows.get(0).name);
        assertEquals("3.2%", rows.get(0).value);
        assertEquals(1f, rows.get(0).fraction, 0f);
        assertEquals(0.5f, rows.get(1).fraction, 0.001f);
        assertEquals("10%", StatusPopoverProcesses.total(stats(), ReadingKind.CPU));
    }

    @Test public void memoryRanksByResidentSize() throws Exception {
        List<StatusPopoverProcesses.Row> rows = StatusPopoverProcesses.rank(stats(), ReadingKind.RAM);
        assertEquals("com.youtube", rows.get(0).name);
        assertEquals("1.5 GB", rows.get(0).value);
        assertEquals("820 MB", rows.get(1).value);
        assertEquals("5.0 GB", StatusPopoverProcesses.total(stats(), ReadingKind.RAM));
    }

    @Test public void noSampleIsNoList() {
        assertTrue(StatusPopoverProcesses.rank(null, ReadingKind.CPU).isEmpty());
        assertTrue(StatusPopoverProcesses.rank(new SystemStatsController.Stats(), ReadingKind.RAM).isEmpty());
        assertNull(StatusPopoverProcesses.total(null, ReadingKind.CPU));
    }
}
