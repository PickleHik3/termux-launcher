package com.termux.app.terminal;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.Looper;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

/**
 * Output arriving at a pane nobody can see must not repaint it.
 *
 * <p>Where the user is is not the activity's visibility: the launcher is fully in the foreground on
 * Home while a shell floods a pane on a Workspace. Everything but the drawing keeps running, the
 * activity is still told about the output, and the pane knows it is owed one draw, which it makes
 * as it comes into sight (TilingDesktopTest).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class TerminalScreenUpdateDeferralTest {

    /**
     * The client with its one painting call counted per view. {@link TerminalView} is final, so a
     * counting view is not an option; the client's own seam is.
     */
    private static final class CountingClient extends TermuxTerminalSessionActivityClient {
        final Map<TerminalView, Integer> updates = new LinkedHashMap<>();

        CountingClient(@NonNull Context context, @NonNull TerminalHost host) {
            super(context, host);
        }

        /** When set, {@link #paneCanBeSeen} answers this instead of asking the view. */
        Boolean paneVisibleOverride;

        @Override
        void drawScreen(@NonNull TerminalView view) {
            updates.merge(view, 1, Integer::sum);
        }

        @Override
        boolean paneCanBeSeen(@NonNull TerminalView view) {
            return paneVisibleOverride != null ? paneVisibleOverride : super.paneCanBeSeen(view);
        }

        int updatesFor(@NonNull TerminalView view) {
            return updates.getOrDefault(view, 0);
        }
    }

    private FakeTerminalHost host;
    private CountingClient client;
    private TerminalView view;
    private TerminalSession session;

    @Before
    public void setUp() throws IOException {
        Context context = FakeTerminalHost.testContext();
        host = new FakeTerminalHost(context, FakeTerminalHost.testProperties());
        view = new TerminalView(context, null);
        session = session();
        host.currentSession = session;
        host.focusedView = view;
        client = new CountingClient(context, host);
    }

    private static TerminalSession session() {
        // Inert: nothing is started until the emulator is initialized, which no test here does.
        return new TerminalSession("/bin/sh", "/", new String[0], new String[0], null, null);
    }

    private void drainMainLooper() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void outputWhileAnotherPlaceIsShowingNeverRedrawsTheTerminal() {
        client.paneVisibleOverride = false;

        for (int i = 0; i < 5; i++) client.onTextChanged(session);
        drainMainLooper();

        assertEquals(0, client.updatesFor(view));
        assertTrue("the view knows it is owed a draw, whoever shows it next", view.isScreenMissed());
        // The activity still hears every burst: monitor-activity, the window chips and the agent
        // rules are not deferred, only the painting is.
        assertEquals(5, host.shellActivity.size());
        assertSame(session, host.shellActivity.get(0));
    }

    /** Only the focused pane is drawn on the way back into the app: the one beside it goes by this. */
    @Test
    public void outputBehindAnotherAppIsOwedToTheTerminalToo() {
        host.visible = false;

        client.onTextChanged(session);
        drainMainLooper();

        assertEquals(0, client.updatesFor(view));
        assertTrue(view.isScreenMissed());
    }

    @Test
    public void outputWhileTheTerminalIsShowingStillCoalescesToOneRedraw() {
        client.paneVisibleOverride = true;

        for (int i = 0; i < 5; i++) client.onTextChanged(session);
        drainMainLooper();

        assertEquals(1, client.updatesFor(view));

        // A later burst is its own coalesced redraw, exactly as before.
        client.onTextChanged(session);
        drainMainLooper();
        assertEquals(2, client.updatesFor(view));
    }

    @Test
    public void aPostedRedrawThatFindsThePaneGoneIsOwedToo() {
        client.paneVisibleOverride = true;
        client.onTextChanged(session);
        // The pane left between the post and the frame it was posted for.
        client.paneVisibleOverride = false;
        drainMainLooper();

        assertEquals(0, client.updatesFor(view));
        assertTrue(view.isScreenMissed());
    }

    @Test
    public void everyPaneIsOwedItsOwnDraw() {
        Context context = FakeTerminalHost.testContext();
        TerminalSession second = session();
        TerminalView secondView = new TerminalView(context, null);
        host.sessionViews.put(session, view);
        host.sessionViews.put(second, secondView);
        client.paneVisibleOverride = false;

        for (int i = 0; i < 4; i++) {
            client.onTextChanged(session);
            client.onTextChanged(second);
        }
        drainMainLooper();
        assertEquals(0, client.updatesFor(view));
        assertEquals(0, client.updatesFor(secondView));
        assertTrue(view.isScreenMissed());
        assertTrue(secondView.isScreenMissed());
    }

    /**
     * A split's new pane slides in from outside its frame. Its first prompt is drawn then: nothing
     * tells the pane when the slide has brought it in, so a draw put off here was never made.
     */
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test
    public void aPaneStillSlidingInDrawsItsFirstOutput() {
        FrameLayout page = showPane();
        view.setTranslationY(page.getHeight());

        client.onTextChanged(session);
        drainMainLooper();

        assertEquals(1, client.updatesFor(view));
    }

    /** A column pulled partly into view and held there: its terminal is told at the next render. */
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test
    public void aPaneHeldPartlyInViewKeepsDrawing() {
        FrameLayout page = showPane();
        view.setPaneHiddenBy(TerminalView.HIDDEN_BY_TRMX_COLUMN, true);
        view.setTranslationX(page.getWidth());
        client.onTextChanged(session);
        drainMainLooper();
        assertEquals("off the screen", 0, client.updatesFor(view));

        view.setTranslationX(page.getWidth() * 0.7f);
        client.onTextChanged(session);
        drainMainLooper();
        assertEquals(1, client.updatesFor(view));
    }

    /** The pane on a window that shows, filling its page. */
    private FrameLayout showPane() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout page = new FrameLayout(activity);
        activity.setContentView(page);
        page.addView(view);
        drainMainLooper();
        page.layout(0, 0, 400, 800);
        view.layout(0, 0, 400, 800);
        return page;
    }

    /**
     * Lazy mode posts the redraw to the pane's frame clock. A view off the window has no frame
     * clock, and the post waits in the view's own queue for an attach that may never come; the
     * session stayed in the coalescing set meanwhile, so every later burst was swallowed and the
     * pane showed nothing new until a resize or a stop jogged it.
     */
    @Test
    public void lazyModeRedrawsAPaneThatIsOffTheWindowWhenItsOutputArrives() {
        host.preferences.setLazyModeEnabled(true);
        client.paneVisibleOverride = true;

        client.onTextChanged(session);
        drainMainLooper();
        assertEquals(1, client.updatesFor(view));

        client.onTextChanged(session);
        drainMainLooper();
        assertEquals("a later burst is not swallowed by the first one's lost post",
            2, client.updatesFor(view));
    }
}
