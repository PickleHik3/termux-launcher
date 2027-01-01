package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/** The page knows where its card lies, so that the chat's words are not read through the card's glass. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class AssistantPopupCardTest {

    @Nullable private RectF lies;
    private float corner;

    private FrameLayout page;
    private View button;

    private void stand() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
        FrameLayout root = new FrameLayout(activity);
        root.setId(R.id.window_layers_root);
        FrameLayout sheets = new FrameLayout(activity);
        page = new FrameLayout(activity);
        sheets.setId(R.id.window_layer_sheets);
        page.setId(R.id.activity_termux_root_relative_layout);
        root.addView(page);
        root.addView(sheets);
        button = new View(activity);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(48, 48);
        at.topMargin = 700;
        at.leftMargin = 12;
        page.addView(button, at);
        activity.setContentView(root, new ViewGroup.LayoutParams(400, 800));
        ShadowLooper.idleMainLooper();
    }

    private final AssistantPopupCard.Under under = new AssistantPopupCard.Under() {
        @NonNull @Override public AssistantGlass.Body body() { return AssistantGlass.Body.CARD; }
        @Override public void onCard() { }
        @Override public void cardLies(@Nullable RectF place, float cornerPx) {
            lies = place == null ? null : new RectF(place);
            corner = cornerPx;
        }
    };

    private void show(@NonNull AssistantPopupCard card, float widthDp) {
        View content = new View(page.getContext());
        content.setMinimumHeight(200);
        card.show(content, AssistantPopupCard.Anchor.of(button), widthDp, "Models", AssistantUi.Palette.read(page), null);
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS);
    }

    /** The chats' "Later" let the rows under it through, and the page's words came back through the chats. */
    @Test
    public void aCardOverACardIsSolidAndThePageKeepsThePlaceOfTheOneBelow() {
        stand();
        AssistantPopupCard chats = new AssistantPopupCard(page, under);
        AssistantPopupCard.Under over = chats.over(under);
        AssistantPopupCard later = new AssistantPopupCard(page, over);
        assertEquals("over the page it is the page's glass", AssistantGlass.Body.CARD, over.body());
        show(chats, 300f);
        assertEquals(AssistantGlass.Body.SOLID, over.body());
        show(later, 200f);
        assertNotNull(lies);
        assertEquals("the chats' place", 300f, lies.width(), .5f);
        later.dismiss();
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS);
        assertNotNull("still there", lies);
        chats.dismiss();
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS);
        assertNull(lies);
        show(later, 200f);
        assertEquals("with no chats up, its own", 200f, lies.width(), .5f);
    }

    /** Two cards of the chat in the Dock have one place there: "Later" took the chats' with it, which were still open. */
    @Test
    public void onTheDockTheCardBelowIsBackOnceTheOneOverItGoes() {
        stand();
        View[] shown = {null};
        boolean[] covered = {false};
        AssistantPopupCard.Shelf shelf = new AssistantPopupCard.Pile((card, covers, most) -> {
            shown[0] = card;
            covered[0] = covers;
        });
        AssistantPopupCard chats = new AssistantPopupCard(page, under);
        AssistantPopupCard later = new AssistantPopupCard(page, chats.over(under));
        chats.setShelf(shelf);
        later.setShelf(shelf);
        View list = new View(page.getContext());
        chats.show(new AssistantPopupCard.Card(list, AssistantPopupCard.Anchor.of(button), 300f, "Chats", AssistantUi.Palette.read(page))
            .types((x, y) -> false).covers(560f));
        assertSame(list, shown[0]);
        show(later, 200f);
        assertNotSame(list, shown[0]);
        assertFalse(covered[0]);
        later.dismiss();
        assertSame("the chats again", list, shown[0]);
        assertTrue("in the field's place, as before", covered[0]);
        show(later, 200f);
        View over = shown[0];
        chats.dismiss();
        assertSame("the one below goes first", over, shown[0]);
        later.dismiss();
        assertNull(shown[0]);
    }

    @Test
    public void thePageHearsWhereTheCardLiesUntilItIsGone() {
        stand();
        AssistantPopupCard card = new AssistantPopupCard(page, under);
        show(card, 300f);
        assertNotNull(lies);
        assertEquals("grown, it is as wide as it was asked for", 300f, lies.width(), .5f);
        assertTrue("over the button", lies.bottom <= 700f);
        assertEquals(32f, corner, .5f);
        card.dismiss();
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS);
        assertNull(lies);
    }
}
