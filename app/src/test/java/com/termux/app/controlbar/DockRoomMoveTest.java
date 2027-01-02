package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockItem;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Which way the room of a player that comes or goes opens and closes, and what it gives way to. */
@RunWith(RobolectricTestRunner.class)
public class DockRoomMoveTest {

    private static final RectF NARROW = new RectF(0, 0, 60, 40);
    private static final RectF WIDE = new RectF(0, 0, 100, 40);
    private static final RectF PLAYER = new RectF(62, 0, 100, 40);

    private final DockItem mApps = DockItem.block(DockBlock.PINNED_APPS, 0, 60);
    private final DockItem mMedia = DockItem.block(DockBlock.MEDIA, 60, 40);
    private final DockItem mClock = DockItem.block(DockBlock.CLOCK, 0, 60);

    @NonNull
    private static DockRoomMove.Standing standing(@NonNull DockGlide.Piece... pieces) {
        return new DockRoomMove.Standing(new ArrayList<>(Arrays.asList(pieces)), new ArrayList<>(), new ArrayList<>());
    }

    @NonNull
    private static DockGlide.Piece piece(@NonNull DockItem item, @NonNull RectF cells) {
        return new DockGlide.Piece(item, new RectF(cells));
    }

    @Nullable
    private static DockRoomMove.Part part(@NonNull DockRoomMove move, @NonNull DockBlock block) {
        for (DockRoomMove.Part part : move.parts()) if (part.item.block() == block) return part;
        return null;
    }

    @Test public void thePlayerOpensFromTheRowsEndAsTheAppsNarrow() {
        DockRoomMove move = new DockRoomMove();
        move.begin(new Object(), standing(piece(mApps, WIDE)), standing(piece(mApps, NARROW), piece(mMedia, PLAYER)), null);
        DockRoomMove.Part player = part(move, DockBlock.MEDIA);
        DockRoomMove.Part apps = part(move, DockBlock.PINNED_APPS);
        assertNotNull(player);
        assertNotNull(apps);
        assertEquals("closed at the end", new RectF(100, 0, 100, 40), player.box);
        assertEquals(0f, player.arriving(), 0f);
        move.at(0.5f);
        assertEquals("its near edge goes with the apps'", 80f, apps.box.right, 0.01f);
        assertEquals(81f, player.box.left, 0.01f);
        assertEquals(100f, player.box.right, 0.01f);
        move.at(1f);
        assertEquals(PLAYER, player.box);
        assertEquals(1f, player.arriving(), 0f);
    }

    /** A player at the row's start, whose room what stands on its right takes: it closes to the start. */
    @Test public void thePlayerClosesAwayFromWhatTakesItsRoom() {
        DockRoomMove move = new DockRoomMove();
        move.begin(new Object(), standing(piece(mMedia, new RectF(0, 0, 40, 40)), piece(mClock, new RectF(42, 0, 100, 40))),
            standing(piece(mClock, WIDE)), null);
        DockRoomMove.Part player = part(move, DockBlock.MEDIA);
        assertNotNull(player);
        move.at(1f);
        assertEquals(new RectF(0, 0, 0, 40), player.box);
        assertEquals(0f, player.leaving(), 0f);
        assertFalse("the clock stands in one drawing, which fades", move.movesApps(DockBlock.PINNED_APPS));
    }

    /** With nothing against it the room stays free, and the player fades where it stands. */
    @Test public void aRoomNobodyTakesStaysOpen() {
        DockRoomMove move = new DockRoomMove();
        move.begin(new Object(), standing(piece(mMedia, PLAYER)), standing(), null);
        DockRoomMove.Part player = part(move, DockBlock.MEDIA);
        assertNotNull(player);
        move.at(0.3f);
        assertEquals(PLAYER, player.box);
        assertEquals(0.5f, player.leaving(), 0.01f);
    }

    /** Its plate opens with it, and the neighbour's group stretches from where it stood. */
    @Test public void aPlateGoesWithWhatStandsOnIt() {
        RectF own = new RectF(64, 2, 98, 38);
        RectF group = new RectF(2, 2, 58, 38);
        DockRoomMove.Standing before = new DockRoomMove.Standing(new ArrayList<>(Arrays.asList(piece(mClock, WIDE))),
            new ArrayList<>(Arrays.asList(new DockRoomMove.Plate(new RectF(2, 2, 98, 38), true, false))), new ArrayList<>());
        List<DockRoomMove.Plate> plates = new ArrayList<>(Arrays.asList(new DockRoomMove.Plate(group, true, false),
            new DockRoomMove.Plate(own, true, false)));
        DockRoomMove move = new DockRoomMove();
        move.begin(new Object(), before, new DockRoomMove.Standing(new ArrayList<>(Arrays.asList(piece(mClock, NARROW),
            piece(mMedia, PLAYER))), plates, new ArrayList<>()), null);
        move.at(0.5f);
        assertEquals(new RectF(2, 2, 78, 38), move.plateNow(plates.get(0)));
        assertEquals(new RectF(83, 2, 98, 38), move.plateNow(plates.get(1)));
        assertEquals("placed where it was", new RectF(64, 2, 98, 38), own);
    }

    /** Music that stops while the player still opens: it closes from there, as light as it was. */
    @Test public void aPlayerTurnedBackClosesFromWhereItIs() {
        DockRoomMove opens = new DockRoomMove();
        opens.begin(new Object(), standing(piece(mApps, WIDE)), standing(piece(mApps, NARROW), piece(mMedia, PLAYER)), null);
        opens.at(0.7f);
        DockRoomMove.Part opening = part(opens, DockBlock.MEDIA);
        assertNotNull(opening);
        DockRoomMove closes = new DockRoomMove();
        closes.begin(new Object(), standing(piece(mApps, NARROW), piece(mMedia, PLAYER)), standing(piece(mApps, WIDE)), opens);
        DockRoomMove.Part closing = part(closes, DockBlock.MEDIA);
        DockRoomMove.Part apps = part(closes, DockBlock.PINNED_APPS);
        assertNotNull(closing);
        assertNotNull(apps);
        assertEquals(opening.box, closing.box);
        assertEquals(opening.arriving(), closing.leaving(), 0.01f);
        assertEquals(72f, apps.box.right, 0.01f);
    }
}
