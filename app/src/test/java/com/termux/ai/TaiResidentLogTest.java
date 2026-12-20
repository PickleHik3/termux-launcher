package com.termux.ai;

import static org.junit.Assert.assertEquals;

import com.termux.app.memory.LowMemoryKills;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class TaiResidentLogTest {

    @Test
    public void eachStartOpensASpanAndTheNextEndClosesIt() {
        List<String> lines = Arrays.asList("S 100", "E 200", "S 300", "S 400", "garbage", "E 500", "S 600");
        List<LowMemoryKills.Resident> spans = TaiResidentLog.parse(lines);
        assertEquals(4, spans.size());
        assertSpan(spans.get(0), 100, 200);
        assertSpan("a start after a start: the runtime died holding a model", spans.get(1), 300, -1);
        assertSpan(spans.get(2), 400, 500);
        assertSpan("still resident", spans.get(3), 600, -1);
        assertEquals(0, TaiResidentLog.parse(Collections.singletonList("E 5")).size());
    }

    private static void assertSpan(LowMemoryKills.Resident span, long since, long until) {
        assertSpan("", span, since, until);
    }

    private static void assertSpan(String why, LowMemoryKills.Resident span, long since, long until) {
        assertEquals(why, Arrays.asList(since, until), Arrays.asList(span.sinceMs(), span.untilMs()));
    }
}
