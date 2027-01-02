package com.termux.app.state;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;

import com.termux.app.launcher.data.LauncherConfigRepository;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.widget.HomeArrangement;
import com.termux.app.launcher.widget.HomeDesk;
import com.termux.app.launcher.widget.HomeOnDesk;
import com.termux.app.launcher.widget.WidgetsInStates;
import com.termux.app.settings.LayoutSettingsAdapter;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Callable;

/** What a chat does to Home's pages and to the pinned apps goes back as its settings do. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class HomeGoesBackTest {
    private static final String ITEMS = "home/items", PINNED = "home/pinned";
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private HomeOnDesk home;
    private LauncherConfigRepository pins;
    private LauncherStates states;
    private final Collection<String> homes = new ArrayList<>();

    @Before
    public void setUp() throws Exception {
        home = new HomeOnDesk();
        pins = LauncherConfigRepository.getInstance(home.activity);
        pin(1);
        KeptFiles kept = new KeptFiles(new File(folder.getRoot(), "kept"));
        SetupStores stores = new SetupStores(home.activity, kept, folder.newFolder("home"), new LayoutSettingsAdapter.Main() {
            @Override public <T> T call(Callable<T> work) throws Exception {
                return work.call();
            }
        });
        stores.read(false);
        states = new LauncherStates(stores, new SavedStates(folder.newFolder("states"), kept, texts -> {
            homes.clear();
            homes.addAll(texts);
        }));
    }

    @After
    public void tearDown() {
        home.end();
    }

    private void pin(int app) {
        pins.replacePinnedItems(Collections.singletonList(new PinnedAppItem(HomeOnDesk.app(app))));
    }

    private static String text() {
        return HomeDesk.open().now().text();
    }

    /** Takes the widget of another app and the clock off Home. */
    private Object clear() {
        HomeArrangement now = HomeDesk.open().now();
        HomeArrangement.Page first = now.pages.get(0);
        assertTrue(HomeDesk.open().put(new HomeArrangement(now.grid, Arrays.asList(new HomeArrangement.Page(first.id, first.name, first.opens, first.items.subList(0, 2)), now.pages.get(1)))));
        return null;
    }

    @Test
    public void undoBringsBackWhatAnAnswerTookOffHome() throws Exception {
        String was = text(), pinned = pins.pinnedText();
        states.by(5, 1, false, () -> {
            pin(2);
            return clear();
        });
        assertEquals(Arrays.asList(ITEMS, PINNED), new ArrayList<>(states.saved().ofChat(5).touched(1)));
        assertEquals("the widget of another app may come back as long as the state is kept", Collections.singletonList(7), new ArrayList<>(HomeArrangement.widgetsIn(homes)));
        LauncherStates.Back back = states.undo(5, 1);
        assertEquals(Arrays.asList(ITEMS, PINNED), new ArrayList<>(back.back));
        assertEquals(was, text());
        assertEquals(pinned, pins.pinnedText());
        assertEquals(Collections.emptyList(), home.givenBack());
    }

    @Test
    public void aWidgetOfAnotherAppIsKeptForAsLongAsAStateNamesIt() throws Exception {
        states.by(5, 1, false, this::clear);
        WidgetsInStates.are(home.activity, HomeArrangement.widgetsIn(homes));
        home.startedAnew();
        assertEquals(Collections.emptyList(), home.givenBack());
        states.undo(5, 1);
        assertTrue(HomeDesk.open().now().items().containsKey(7));
        clear();
        WidgetsInStates.are(home.activity, Collections.emptyList());
        home.startedAnew();
        assertEquals(Collections.singletonList(7), home.givenBack());
    }

    /** The user's own Remove leaves it with the launcher too, while a state names it. */
    @Test
    public void aWidgetRemovedByHandComesBackWithAState() throws Exception {
        SavedStates.State whole = states.save("before");
        WidgetsInStates.are(home.activity, HomeArrangement.widgetsIn(homes));
        home.removeByHand(7);
        home.startedAnew();
        assertEquals(Collections.emptyList(), home.givenBack());
        states.backTo(whole, null);
        assertTrue(HomeDesk.open().now().items().containsKey(7));
        WidgetsInStates.are(home.activity, Collections.emptyList());
        home.removeByHand(7);
        assertEquals(Collections.singletonList(7), home.givenBack());
    }

    @Test
    public void whatTheUserMovedSinceStays() throws Exception {
        states.by(5, 1, false, this::clear);
        home.byHand(-1, 3, 4);
        String moved = text();
        LauncherStates.Back back = states.undo(5, 1);
        assertEquals(Collections.singletonList(ITEMS), new ArrayList<>(back.kept));
        assertEquals(moved, text());
    }

    @Test
    public void aWholeStateHasHomeAndOneOfAnOlderVersionLeavesItAlone() throws Exception {
        String was = text();
        SavedStates.State whole = states.save("before");
        clear();
        String cleared = text();
        Map<String, String> without = new TreeMap<>(whole.whole.entries);
        without.keySet().removeAll(Arrays.asList(ITEMS, PINNED));
        LauncherStates.Back none = states.backTo(states.saved().save("older", new Setup(without)), null);
        assertEquals(cleared + none.failed + none.back, text() + "[][]");
        assertEquals(Collections.emptySet(), states.backTo(whole, null).failed);
        assertEquals(was, text());
    }

    /** Only the open launcher knows its pages: what could not go back stays in the state, and is said. */
    @Test
    public void withoutTheLauncherHomeIsToldNotToBeBack() throws Exception {
        states.by(5, 1, false, this::clear);
        HomeDesk desk = HomeDesk.open();
        Map<String, String> writes = new TreeMap<>();
        writes.put(SetupHome.ITEMS, text());
        HomeDesk.closed(desk);
        List<String> failed = new ArrayList<>();
        SetupHome.write(home.activity, writes, failed);
        assertEquals(Collections.singletonList(ITEMS), failed);
        HomeDesk.opened(desk);
        writes.put(SetupHome.ITEMS, "{}");
        writes.put(SetupHome.PINNED, "no list");
        String before = text() + pins.pinnedText();
        failed.clear();
        SetupHome.write(home.activity, writes, failed);
        assertEquals("a text that cannot be read", Arrays.asList(ITEMS, PINNED), failed);
        assertEquals(before, text() + pins.pinnedText());
    }
}
