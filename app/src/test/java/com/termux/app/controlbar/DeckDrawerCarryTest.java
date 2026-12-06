package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.graphics.RenderNode;
import android.os.Build;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

/**
 * The deck's icon nodes after a carry: a lifted pin hides its node while it is carried, and once
 * the carry is over every node the deck keeps shows again, also one past the pins shown now (a
 * last pin moved to Home leaves its node there, and the move's Undo pins it back into it).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class DeckDrawerCarryTest {

    private static final int PINS = 3;
    private static final int LAST = PINS - 1;

    @Test public void aLastPinMovedOffTheDeckShowsAgainWhenItComesBack() {
        DeckDrawer drawer = new DeckDrawer(new BarDrawKit(1f));
        RenderNode[] nodes = new RenderNode[PINS];
        for (int i = 0; i < PINS; i++) nodes[i] = new RenderNode("icon" + i);
        ReflectionHelpers.setField(drawer, "mIconNodes", nodes);

        // The last pin is lifted: its node is hidden while it is carried.
        drawer.setCarry(new float[PINS], PINS, LAST);
        place(drawer, PINS);
        assertEquals(0f, nodes[LAST].getAlpha(), 0f);

        // It went to Home: the deck shows one pin fewer, and the carry is over.
        drawer.setCarry(null, 0, -1);
        place(drawer, LAST);

        // The move's Undo pins it back into the same node: it shows.
        assertEquals(1f, nodes[LAST].getAlpha(), 0f);
        for (int i = 0; i < PINS; i++) assertEquals(0f, nodes[i].getTranslationX(), 0f);
    }

    private static void place(DeckDrawer drawer, int count) {
        ReflectionHelpers.callInstanceMethod(drawer, "placeCarried",
            ClassParameter.from(int.class, count));
    }
}
