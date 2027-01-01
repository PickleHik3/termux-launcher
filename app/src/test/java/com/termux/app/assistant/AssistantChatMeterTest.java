package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import androidx.annotation.NonNull;

import com.termux.app.assistant.usage.ContextUsage;
import com.termux.app.assistant.usage.UsageTotals;

import org.junit.Test;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** How full the open chat is: read off main, never another chat's, and once for however many asked. */
public class AssistantChatMeterTest {
    private final Map<Long, Integer> used = new HashMap<>();
    private final ConversationFakes.Queue io = new ConversationFakes.Queue(), main = new ConversationFakes.Queue();
    private int reads, told;
    private final AssistantChatMeter meter = new AssistantChatMeter(new AssistantChatMeter.Source() {
        @Override public ContextUsage context(long chatId) {
            reads++;
            Integer tokens = used.get(chatId);
            return tokens == null ? null : new ContextUsage(tokens, 200_000, 180_000, true);
        }

        @NonNull @Override public UsageTotals spent(long chatId) { return totals(0.42, 0, 1); }
    }, io, main, () -> told++);

    private static UsageTotals totals(double cost, int unpriced, int requests) {
        return new UsageTotals(requests, 0, 0, 0, 0, 0, cost, unpriced, 0);
    }

    private void settle() {
        for (int i = 0; i < 9; i++) {
            io.runAll();
            main.runAll();
        }
    }

    @Test
    public void anotherChatsNumbersAreNeverShown() {
        used.put(1L, 124_000);
        used.put(2L, 20_000);
        meter.show(1L, "remote:a");
        assertNull(meter.reading());
        settle();
        assertEquals(62, meter.reading().context.percent());
        // The first chat's reading lands after the page went to the second.
        meter.stale(1L);
        io.runAll();
        meter.show(2L, "remote:a");
        assertNull("gone at once", meter.reading());
        main.runAll();
        assertNull(meter.reading());
        settle();
        assertEquals(10, meter.reading().context.percent());
        // A chat of which nothing is known.
        meter.show(3L, "gemma");
        settle();
        assertNull(meter.reading());
        // One that is not begun takes what goes with its first question.
        used.put(-1L, 8_000);
        meter.show(-1L, "remote:a");
        assertNull(meter.reading());
        settle();
        assertEquals(4, meter.reading().context.percent());
    }

    /** The last count of an answer can come before its end is stored. */
    @Test
    public void anAnswerThatEndedIsCountedOnceMore() {
        meter.show(1L, "remote:a");
        meter.writes(1L, 5L);
        meter.writes(1L, 5L);
        settle();
        assertEquals("while it is written the engine tells", 1, reads);
        meter.writes(1L, 0L);
        settle();
        assertEquals(2, reads);
        meter.writes(1L, 6L);
        meter.writes(1L, 7L);
        settle();
        assertEquals("the next one began at once", 3, reads);
        meter.show(2L, "remote:a");
        settle();
        assertEquals("the page went to another chat", 4, reads);
        meter.writes(2L, 0L);
        settle();
        assertEquals("where nothing ended: the answer goes on in its own", 4, reads);
    }

    @Test
    public void manyChangesAreReadOnceMoreAndTheSameChatNotAgain() {
        used.put(1L, 1_000);
        meter.show(1L, "remote:a");
        for (int i = 0; i < 50; i++) meter.stale(1L);
        used.put(1L, 100_000);
        settle();
        assertEquals(2, reads);
        assertEquals(50, meter.reading().context.percent());
        for (int i = 0; i < 50; i++) meter.show(1L, "remote:a");
        meter.stale(7L);
        settle();
        assertEquals(2, reads);
        // Another model has another window; what is shown stays until that is known.
        meter.show(1L, "remote:b");
        assertEquals(50, meter.reading().context.percent());
        settle();
        assertEquals(3, reads);
    }

    @Test
    public void itSaysTokensAndMoneyShort() {
        assertEquals("812", AssistantChatMeter.tokens(812, Locale.US));
        assertEquals("1k", AssistantChatMeter.tokens(1_000, Locale.US));
        assertEquals("124k", AssistantChatMeter.tokens(123_900, Locale.US));
        assertEquals("1M", AssistantChatMeter.tokens(999_900, Locale.US));
        assertEquals("1.2M", AssistantChatMeter.tokens(1_210_000, Locale.US));
        assertEquals("$0.42", AssistantChatMeter.cost(totals(0.4217, 0, 3), Locale.US));
        assertEquals("< $0.01", AssistantChatMeter.cost(totals(0.0004, 0, 3), Locale.US));
        assertEquals("a model that is free", "$0.00", AssistantChatMeter.cost(totals(0, 0, 3), Locale.US));
        assertNull("nobody knows its price", AssistantChatMeter.cost(totals(0, 3, 3), Locale.US));
    }
}
