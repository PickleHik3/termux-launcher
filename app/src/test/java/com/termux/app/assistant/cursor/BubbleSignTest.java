package com.termux.app.assistant.cursor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.os.Build;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.app.controlbar.DockAssistant.State;
import com.termux.app.controlbar.DockAssistantSign;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** The bubble's cursor and its stars take turns while the Assistant works, and its still shapes are the icons'. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BubbleSignTest {
    private static final int WHITE = 0xFFFFFFFF, AMBER = 0xFFF5C36C;
    private static final long STEP = BubbleSign.STEP_MS, ROUND = 12L * STEP;
    private static final int SIDE = 240;
    private final BubbleSign sign = new BubbleSign();

    @Test
    public void atWorkOneThingMovesAtATime() {
        sign.show(State.WORKS, WHITE, 0L, false);
        boolean[] moved = new boolean[4];
        for (long t = 0L; t < ROUND; t += 10L) {
            int moving = sign.turnAt(t) % 180f != sign.turnAt(t + 10L) % 180f ? 1 : 0;
            if (moving > 0) moved[3] = true;
            for (int star = 0; star < 3; star++) {
                if (BubbleSign.starAt(star, t) == BubbleSign.starAt(star, t + 10L)) continue;
                moved[star] = true;
                moving++;
            }
            assertTrue(moving + " things move at " + t, moving <= 1);
        }
        for (boolean each : moved) assertTrue("the cursor and each star have their turn", each);
    }

    @Test
    public void whatMovesIsDrawnAndARestIsNot() {
        sign.show(State.WORKS, WHITE, 0L, false);
        long now = BubbleSign.CHANGE_MS;
        int drawn = 0;
        while (now < BubbleSign.CHANGE_MS + ROUND) {
            long wait = sign.waitAt(now);
            assertTrue("it goes on by itself", wait != DockAssistantSign.STILL);
            drawn++;
            if (wait > BubbleSign.TURNS_EVERY_MS) {
                for (int star = 0; star < 3; star++) assertEquals(BubbleSign.starAt(star, now), BubbleSign.starAt(star, now + wait), .01f);
                float moved = Math.abs(sign.turnAt(now + wait) - sign.turnAt(now));
                assertEquals(0f, Math.min(moved, 180f - moved), 1.2f);
            }
            now += Math.max(wait, 33L);
        }
        assertTrue(drawn + " frames in " + ROUND + " ms", drawn > ROUND * 20 / 1000 && drawn < ROUND * 30 / 1000);
    }

    @Test
    public void withMotionOffItStandsAtASlantWithAllItsStars() {
        sign.show(State.WORKS, WHITE, 0L, true);
        Bitmap first = drawn(sign, 0L);
        for (long t = 0L; t < 4 * STEP; t += 350L) {
            assertEquals(45f, sign.turnAt(t), 0f);
            assertEquals(DockAssistantSign.STILL, sign.waitAt(t));
            assertTrue(first.sameAs(drawn(sign, t)));
        }
    }

    /** A star that fades as the job ends comes back with the cursor, and then nothing moves. */
    @Test
    public void afterWorkItIsTheSignAtRest() {
        Bitmap rest = drawn(of(State.REST), 0L);
        sign.show(State.WORKS, WHITE, 0L, false);
        long ends = BubbleSign.TURN_MS + BubbleSign.FADE_MS / 2;
        assertEquals(.2f, BubbleSign.starAt(0, ends), .01f);
        sign.show(State.REST, WHITE, ends, false);
        assertEquals("it does not jump", .2f, alpha(drawn(sign, ends), 18.7f, 5.6f), .02f);
        assertEquals(DockAssistantSign.STILL, sign.waitAt(ends + BubbleSign.CHANGE_MS));
        assertEquals(0f, apart(rest, drawn(sign, ends + BubbleSign.CHANGE_MS)), .001f);
    }

    @Test
    public void aQuestionPutOffTakesTheLargeStarsPlace() {
        for (State state : new State[] {State.REST, State.WORKS, State.DONE, State.FAILED}) {
            BubbleSign each = of(state);
            each.showWaits(AMBER);
            float x = state == State.REST || state == State.WORKS ? 18.4f : 20.9f, y = state == State.REST || state == State.WORKS ? 6.4f : 3.3f;
            assertEquals(state.name(), AMBER, at(drawn(each, 0L), x, y));
            each.showWaits(0);
            assertTrue(state.name(), at(drawn(each, 0L), x, y) != AMBER);
        }
        BubbleSign asks = of(State.ASKS);
        Bitmap alone = drawn(asks, 0L);
        asks.showWaits(AMBER);
        assertTrue("one that asks says it itself", alone.sameAs(drawn(asks, 0L)));
    }

    @Test
    public void underTheDotNothingIsDrawnForTheLargeStar() {
        sign.show(State.WORKS, WHITE, 0L, false);
        sign.showWaits(AMBER);
        long large = BubbleSign.TURN_MS + BubbleSign.FADE_MS / 2;
        assertTrue(sign.waitAt(large) > BubbleSign.TURNS_EVERY_MS);
        assertEquals("the small ones go on", BubbleSign.TURNS_EVERY_MS, sign.waitAt(STEP + large));
    }

    /** The icons are drawn from a list of points, the sign from its parts: they are to be one picture. */
    @Test
    public void theIconsAreTheSignStandingStill() {
        assertIs(R.drawable.ic_rl_assistant, State.REST);
        assertIs(R.drawable.ic_assistant_asks, State.ASKS);
        assertIs(R.drawable.ic_assistant_done, State.DONE);
        assertIs(R.drawable.ic_assistant_failed, State.FAILED);
    }

    private static void assertIs(@DrawableRes int icon, @NonNull State state) {
        Drawable drawable = RuntimeEnvironment.getApplication().getDrawable(icon).mutate();
        Bitmap bitmap = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888);
        drawable.setBounds(0, 0, SIDE, SIDE);
        drawable.draw(new Canvas(bitmap));
        float apart = apart(bitmap, drawn(of(state), 0L));
        assertTrue(state + " is " + apart + " apart", apart < .004f);
    }

    @NonNull
    private static BubbleSign of(@NonNull State state) {
        BubbleSign sign = new BubbleSign();
        sign.show(state, WHITE, 0L, true);
        return sign;
    }

    @NonNull
    private static Bitmap drawn(@NonNull BubbleSign sign, long now) {
        Bitmap bitmap = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888);
        sign.draw(new Canvas(bitmap), SIDE / 2f, SIDE / 2f, SIDE, now);
        return bitmap;
    }

    private static int at(@NonNull Bitmap bitmap, float x, float y) {
        return bitmap.getPixel(Math.round(x * SIDE / 24f), Math.round(y * SIDE / 24f));
    }

    private static float alpha(@NonNull Bitmap bitmap, float x, float y) {
        return Color.alpha(at(bitmap, x, y)) / 255f;
    }

    /** How much of the square is covered in one and not in the other, 0 to 1. */
    private static float apart(@NonNull Bitmap one, @NonNull Bitmap other) {
        long sum = 0L;
        for (int y = 0; y < SIDE; y++) for (int x = 0; x < SIDE; x++) sum += Math.abs(Color.alpha(one.getPixel(x, y)) - Color.alpha(other.getPixel(x, y)));
        return sum / 255f / (SIDE * SIDE);
    }
}
