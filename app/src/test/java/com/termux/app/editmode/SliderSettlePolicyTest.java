package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** The pause rule of a drag's costly effect, under a fake clock. */
public class SliderSettlePolicyTest {

    private static final int NONE = SliderSettlePolicy.NONE;

    @Test public void aBurstOfTicksAppliesOnceWithTheLastValueAfterThePause() {
        SliderSettlePolicy policy = new SliderSettlePolicy();
        policy.begin();
        for (int i = 0; i < 10; i++) {
            policy.tick(i * 16L, i);
            assertEquals("a tick inside the window applies nothing", NONE, policy.poll(i * 16L + 10));
        }
        long last = 9 * 16L;
        assertEquals(last + SliderSettlePolicy.DELAY_MS, policy.dueAt());
        assertEquals(NONE, policy.poll(last + SliderSettlePolicy.DELAY_MS - 1));
        assertEquals(9, policy.poll(last + SliderSettlePolicy.DELAY_MS));
        assertEquals("applied once", NONE, policy.poll(last + 1000));
        assertEquals(NONE, policy.flush());
        assertFalse(policy.hasPending());
    }

    @Test public void liftFlushesAtOnceWithTheLastValue() {
        SliderSettlePolicy policy = new SliderSettlePolicy();
        policy.begin();
        policy.tick(0, 3);
        policy.tick(10, 7);
        assertEquals(7, policy.pendingValue());
        assertEquals(7, policy.flush());
        assertEquals("no second apply", NONE, policy.flush());
        assertEquals(NONE, policy.poll(10_000));
    }

    @Test public void theSameValueIsNeverAppliedTwiceInOneDrag() {
        SliderSettlePolicy policy = new SliderSettlePolicy();
        policy.begin();
        policy.tick(0, 5);
        assertEquals(5, policy.poll(100));
        policy.tick(200, 5);
        assertEquals("the pause applied 5; the lift has nothing new", NONE, policy.flush());
        policy.tick(300, 6);
        assertEquals(6, policy.flush());
    }

    @Test public void aNewDragSupersedesAndAppliesItsOwnFirstValue() {
        SliderSettlePolicy policy = new SliderSettlePolicy();
        policy.begin();
        policy.tick(0, 5);
        assertEquals(5, policy.flush());
        policy.begin();
        policy.tick(500, 5);
        assertEquals("a new drag may apply the same number again", 5, policy.flush());
    }

    @Test public void cancelDropsWhatIsPending() {
        SliderSettlePolicy policy = new SliderSettlePolicy();
        policy.begin();
        policy.tick(0, 5);
        policy.cancel();
        assertFalse(policy.hasPending());
        assertEquals(NONE, policy.flush());
        assertEquals(NONE, policy.poll(10_000));
        assertEquals(-1, policy.dueAt());
    }

    /** The scheduler over the policy: a fake timer runs what it was handed, when its time comes. */
    private static final class FakeTimer implements SliderSettle.Timer {
        long now;
        Runnable task;
        long at;

        @Override public long now() { return now; }

        @Override public void postDelayed(@NonNull Runnable task, long delayMs) {
            this.task = task;
            this.at = now + delayMs;
        }

        @Override public void remove(@NonNull Runnable task) {
            if (this.task == task) this.task = null;
        }

        void advance(long ms) {
            long target = now + ms;
            while (task != null && at <= target) {
                now = at;
                Runnable run = task;
                task = null;
                run.run();
            }
            now = target;
        }
    }

    private final List<String> applied = new ArrayList<>();
    private final FakeTimer timer = new FakeTimer();
    private final SliderSettle settle = new SliderSettle(timer,
        (owner, value) -> applied.add(owner + "=" + value));

    @Test public void schedulerAppliesOnceAfterTheLastTickEvenAcrossARepost() {
        settle.begin("blur");
        for (int i = 0; i < 6; i++) {
            settle.tick("blur", i);
            timer.advance(30);
        }
        assertTrue("30 ms between ticks never pauses long enough", applied.isEmpty());
        timer.advance(60);
        assertEquals(1, applied.size());
        assertEquals("blur=5", applied.get(0));
        timer.advance(1000);
        settle.flush();
        assertEquals("nothing more", 1, applied.size());
    }

    @Test public void schedulerLiftFlushesAtOnceAndLeavesNothingToFire() {
        settle.begin("margin");
        settle.tick("margin", 12);
        settle.flush();
        assertEquals("margin=12", applied.get(0));
        timer.advance(1000);
        assertEquals(1, applied.size());
    }

    @Test public void aSecondRowSettlesTheFirstBeforeItBegins() {
        settle.begin("a");
        settle.tick("a", 1);
        settle.begin("b");
        assertEquals("a=1", applied.get(0));
        settle.tick("b", 2);
        timer.advance(200);
        assertEquals("b=2", applied.get(1));
        assertEquals(2, applied.size());
    }

    @Test public void cancelAppliesNothingLaterAndNothingFiresIntoACardThatIsGone() {
        settle.begin("a");
        settle.tick("a", 1);
        settle.cancel();
        timer.advance(1000);
        assertTrue(applied.isEmpty());
        assertEquals(null, timer.task);
    }
}
