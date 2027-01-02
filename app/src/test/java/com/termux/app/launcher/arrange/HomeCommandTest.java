package com.termux.app.launcher.arrange;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;

import com.termux.app.launcher.data.LauncherConfigRepository;
import com.termux.app.launcher.home.HomeSettings;
import com.termux.app.launcher.model.AppIds;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.widget.HomeArrangement;
import com.termux.app.launcher.widget.HomeDesk;
import com.termux.app.launcher.widget.HomeOnDesk;
import com.termux.app.launcher.widget.LauncherWidgetRecord;
import com.termux.app.launcher.widget.WidgetsInStates;
import com.termux.app.wall.WallPages;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** {@code launcherctl home}: Home and the pinned apps read as one file, and arranged by one. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class HomeCommandTest {
    private static final int APPS = 20;

    private HomeOnDesk home;
    private AppIds apps;
    private LauncherConfigRepository pins;

    @Before
    public void setUp() {
        home = new HomeOnDesk();
        List<LauncherAppEntry> all = new ArrayList<>();
        for (int i = 1; i <= APPS; i++) all.add(new LauncherAppEntry(HomeOnDesk.app(i), "App " + i, null));
        // The same app once more, in the work profile.
        all.add(new LauncherAppEntry(new AppRef("com.app20", "com.app20.Main", 10, 10L, true, "Work"), "App 20", null));
        apps = new AppIds(all);
        pins = LauncherConfigRepository.getInstance(home.activity);
        PinnedFolderItem folder = new PinnedFolderItem("f1", "Social");
        folder.apps.addAll(Arrays.asList(new PinnedAppItem(HomeOnDesk.app(5)), new PinnedAppItem(HomeOnDesk.app(6))));
        folder.dockOnly = true;
        pins.replacePinnedItems(Arrays.asList(new PinnedAppItem(HomeOnDesk.app(1)), folder));
    }

    @After
    public void tearDown() {
        HomeSettings.setLayoutLocked(home.activity, false);
        home.end();
    }

    private JSONObject get() throws JSONException {
        return HomeCommand.answer(home.activity, "get", null, apps);
    }

    private JSONObject set(JSONObject file) throws JSONException {
        return HomeCommand.answer(home.activity, "set", new JSONObject(file.toString()), apps);
    }

    private JSONObject set(String file) throws JSONException {
        return set(new JSONObject(file));
    }

    private static JSONArray items(JSONObject home, int page) throws JSONException {
        return home.getJSONArray("pages").getJSONObject(page).getJSONArray("items");
    }

    private static JSONObject item(JSONObject home, int id) throws JSONException {
        for (int i = 0; i < home.getJSONArray("pages").length(); i++) {
            for (int j = 0; j < items(home, i).length(); j++) if (items(home, i).getJSONObject(j).getInt("id") == id) return items(home, i).getJSONObject(j);
        }
        return null;
    }

    private String refused(String file) throws JSONException {
        String before = get().toString();
        JSONObject answer = set(file);
        assertFalse(answer.toString(), answer.getBoolean("ok"));
        assertEquals("nothing of it is done", before, get().toString());
        return answer.getString("message");
    }

    @Test
    public void whatIsPrintedChangesNothingWhenItIsSetAgain() throws Exception {
        String stored = HomeDesk.open().now().text(), pinned = pins.pinnedText();
        JSONObject answer = set(get());
        assertEquals("{\"ok\":true,\"added\":[],\"removed\":[],\"changed\":[]}", answer.toString());
        assertEquals(stored, HomeDesk.open().now().text());
        assertEquals(pinned, pins.pinnedText());
    }

    @Test
    public void everyKindOfItemIsNamedWithItsPlace() throws Exception {
        JSONObject now = get();
        assertEquals("{\"id\":-1,\"app\":\"com.app1\",\"label\":\"App 1\",\"column\":0,\"row\":0}", item(now, -1).toString());
        assertEquals("{\"id\":-2,\"folder\":\"Work\",\"apps\":[\"com.app2\",\"com.app3\"],\"column\":1,\"row\":0}", item(now, -2).toString());
        JSONObject clock = item(now, -3);
        assertEquals("clock slab false", clock.getString("widget") + " " + clock.getJSONObject("options").getString("face") + " " + clock.getJSONObject("options").getBoolean("h24"));
        assertEquals("provider.pkg/Provider 2 2", item(now, 7).getString("app_widget") + " " + item(now, 7).getInt("columns") + " " + item(now, 7).getInt("rows"));
        assertEquals("[\"com.app1\",{\"id\":\"f1\",\"folder\":\"Social\",\"apps\":[\"com.app5\",\"com.app6\"]}]", now.getJSONArray("pinned").toString());
    }

    @Test
    public void oneFileArrangesItAll() throws Exception {
        JSONObject answer = set("{\"pages\":[{\"id\":" + home.repository.pageIdAt(0) + ",\"items\":["
            + "{\"id\":-3,\"column\":0,\"row\":0,\"columns\":4,\"options\":{\"face\":\"flip\",\"zone1\":\"kuwait\",\"glass\":\"off\",\"glass_opacity\":40}},"
            + "{\"app\":\"com.app8\",\"column\":3,\"row\":3},{\"id\":7},{\"folder\":\"New\",\"apps\":[\"com.app9\",\"com.app1\"]}]},"
            + "{\"items\":[{\"id\":-1},{\"widget\":\"weather\"}]}],"
            + "\"pinned\":[{\"id\":\"f1\",\"apps\":[\"com.app6\",\"com.app7\"]},\"com.app2\"]}");
        assertEquals(answer.toString(), "[\"New\",\"App 8\",\"weather\"] [\"Work\",\"App 4\"]", answer.getJSONArray("added") + " " + answer.getJSONArray("removed"));
        JSONObject now = get();
        assertEquals("the user's second page is gone with what was on it", 2, now.getJSONArray("pages").length());
        JSONObject clock = item(now, -3);
        assertEquals("0 0 4 2", clock.getInt("column") + " " + clock.getInt("row") + " " + clock.getInt("columns") + " " + clock.getInt("rows"));
        JSONObject options = clock.getJSONObject("options");
        assertEquals("flip Asia/Kuwait off 40", options.getString("face") + " " + options.getString("zone1") + " " + options.getString("glass") + " " + options.getInt("glass_opacity"));
        assertEquals("one that is not said to go elsewhere stays", 3, item(now, 7).getInt("row"));
        assertEquals("moved to the other page", -1, items(now, 1).getJSONObject(0).getInt("id"));
        assertEquals("[{\"id\":\"f1\",\"folder\":\"Social\",\"apps\":[\"com.app6\",\"com.app7\"]},\"com.app2\"]", now.getJSONArray("pinned").toString());
        assertTrue("its own look is kept", ((PinnedFolderItem) pins.loadPinnedItems().get(0)).dockOnly);
        assertTrue("" + home.undrawn(), home.undrawn().isEmpty());
        // What was set is a default again with null.
        set("{\"pages\":[{\"id\":" + home.repository.pageIdAt(0) + ",\"items\":[{\"id\":-3,\"options\":{\"face\":null,\"glass\":null,\"glass_opacity\":null,\"zone1\":\"\"}}]}]}");
        options = item(get(), -3).getJSONObject("options");
        assertEquals("slab  page null", options.getString("face") + " " + options.getString("zone1") + " " + options.getString("glass") + " " + options.get("glass_opacity"));
    }

    @Test
    public void withAnythingWrongNothingIsDoneAndAllOfItIsNamed() throws Exception {
        int page = home.repository.pageIdAt(0);
        String why = refused("{\"pages\":[{\"id\":" + page + ",\"items\":[{\"id\":-3,\"options\":{\"face\":\"flop\",\"zone1\":\"atlantis\",\"x\":1,\"h24\":\"maybe\",\"glass\":\"thick\",\"glass_opacity\":140}},"
            + "{\"app\":\"com.nobody\"},{\"id\":77},{\"app_widget\":\"a/b\"},{\"widget\":\"clocks\"},{\"folder\":\"One\",\"apps\":[\"com.app1\"]}]}],\"pinned\":[\"com.app1\",\"com.app1\"],\"more\":1}");
        for (String each : new String[] {"more is not known", "item 1: face is one of", "zone1 is a time zone", "no option x", "h24 is true or false", "glass is one of page", "glass_opacity is 0 to 100",
            "item 2: no app goes by com.nobody", "item 3: nothing on Home has the id 77", "item 4: only the user can add"}) assertTrue(each + " in " + why, why.contains(each));
        for (String[] each : new String[][] {
            {"{\"pages\":[{\"items\":[{\"id\":-1,\"column\":9,\"row\":0}]}]}", "does not fit"},
            {"{\"pages\":[{\"items\":[{\"id\":-1,\"column\":1}]}]}", "column and row go together"},
            {"{\"pages\":[{\"items\":[{\"id\":-1,\"column\":0.5,\"row\":0}]}]}", "a whole number"},
            {"{\"pages\":[{\"items\":[{\"id\":-1,\"column\":0,\"row\":0},{\"id\":-3,\"column\":0,\"row\":0}]}]}", "the same cells as page 1, item 1"},
            {"{\"pages\":[{\"items\":[{\"id\":-1},{\"id\":-1}]}]}", "twice"},
            {"{\"pages\":[{\"items\":[{\"id\":-1,\"columns\":2}]}]}", "one cell"},
            {"{\"pages\":[{\"items\":[{\"app\":\"com.app1\",\"widget\":\"clock\"}]}]}", "both app and widget"},
            {"{\"pages\":[{\"items\":[{\"column\":1,\"row\":1}]}]}", "says what it is"},
            {"{\"pages\":[{\"items\":[{\"app\":\"com.app1\",\"colum\":1}]}]}", "colum is not known for an app"},
            {"{\"pages\":[{\"items\":[{\"widget\":\"clock\",\"columns\":4,\"rows\":5},{\"widget\":\"clock\",\"columns\":4,\"rows\":5}]}]}", "has no room"},
            {"{\"pages\":[]}", "one page at least"}, {"{\"pages\":{}}", "one page at least"}, {"{\"pages\":[{\"items\":[1]}]}", "not an object"}, {"{\"pinned\":{}}", "a list"},
            {"{\"pinned\":[\"com.nobody\"]}", "no app goes by com.nobody"}, {"{\"pinned\":[{\"folder\":\"\",\"apps\":[\"com.app1\",\"com.app2\"]}]}", "has a name"},
            {"{\"pinned\":[{\"id\":\"f1\"},{\"id\":\"f1\"}]}", "twice"},
            {"{\"grid\":{\"columns\":5},\"pinned\":[]}", "set in the layout of Home"}, {"{}", "neither pages nor pinned"}}) {
            String no = refused(each[0]);
            assertTrue(each[0] + " → " + no, no.contains(each[1]));
        }
    }

    @Test
    public void aLockedHomeStaysAndThePinnedAppsAreNotUnderTheLock() throws Exception {
        HomeSettings.setLayoutLocked(home.activity, true);
        assertTrue(get().getBoolean("locked"));
        assertTrue(refused("{\"pages\":[{\"items\":[{\"id\":-1}]}]}").contains("Lock Home layout is on"));
        JSONObject same = get();
        same.put("pinned", new JSONArray("[\"com.app3\"]"));
        assertTrue("its pages are as they were", set(same).getBoolean("ok"));
        assertEquals("[\"com.app3\"]", get().getJSONArray("pinned").toString());
    }

    @Test
    public void aTerminalThatRunsSomethingStays() throws Exception {
        home.runs = -3;
        assertTrue(refused("{\"pages\":[{\"items\":[{\"id\":-1}]}]}").contains("running something"));
        assertTrue("another widget under its id", refused("{\"pages\":[{\"items\":[{\"id\":-3,\"widget\":\"weather\"}]}]}").contains("running something"));
        assertTrue("moved it goes on running", set("{\"pages\":[{\"id\":" + home.repository.pageIdAt(0) + ",\"items\":[{\"id\":-3,\"column\":1,\"row\":3}]}]}").getBoolean("ok"));
    }

    @Test
    public void whatWasPrintedOnceBringsBackWhatIsGoneSince() throws Exception {
        JSONObject first = get();
        for (int page = 0; page < 2; page++) for (int i = items(first, page).length() - 1; i >= 0; i--) if (items(first, page).getJSONObject(i).has("app_widget")) items(first, page).remove(i);
        assertEquals("[\"App 9\"] []", named(set("{\"pages\":[{\"items\":[{\"app\":\"com.app9\"}]}],\"pinned\":[]}")));
        assertEquals(4, set(first).getJSONArray("added").length());
        JSONObject now = get();
        assertEquals(plain(first), plain(now));
        assertTrue(refused("{\"pages\":[{\"items\":[{\"id\":7,\"app_widget\":\"provider.pkg/Provider\"}]}]}").contains("state restore"));
    }

    private static String named(JSONObject answer) throws JSONException {
        assertTrue(answer.toString(), answer.getBoolean("ok"));
        return answer.getJSONArray("added") + " " + answer.getJSONArray("pinned");
    }

    /** The example of the guide's page is a file that Home takes, as far as its apps are there. */
    @Test
    public void theGuidesExampleIsTaken() throws Exception {
        String page = null;
        for (String at : new String[] {"docs/en/Change_The_Launcher.md", "../docs/en/Change_The_Launcher.md"}) {
            java.io.File file = new java.io.File(at);
            if (file.isFile()) page = new String(java.nio.file.Files.readAllBytes(file.toPath()), java.nio.charset.StandardCharsets.UTF_8);
        }
        java.util.regex.Matcher example = java.util.regex.Pattern.compile("```\n(\\{\"pages\".*?)```", java.util.regex.Pattern.DOTALL).matcher(page);
        assertTrue(example.find());
        String file = example.group(1);
        List<LauncherAppEntry> named = new ArrayList<>();
        java.util.regex.Matcher app = java.util.regex.Pattern.compile("\"((?:com|org)\\.[a-zA-Z.]+)\"").matcher(file);
        while (app.find()) named.add(new LauncherAppEntry(new AppRef(app.group(1), "Main"), app.group(1), null));
        assertEquals(6, named.size());
        JSONObject answer = HomeCommand.answer(home.activity, "set", new JSONObject(file), new AppIds(named));
        assertTrue(answer.toString(), answer.getBoolean("ok"));
        assertEquals("[\"clock\",\"Work\",\"org.mozilla.firefox\",\"weather\"]", answer.getJSONArray("added").toString());
        assertEquals("flip", items(get(), 0).getJSONObject(0).getJSONObject("options").getString("face"));
    }

    /** {@code home} without its ids. */
    private static String plain(JSONObject home) {
        return home.toString().replaceAll("\"id\":(-?\\d+|\"[^\"]*\"),", "");
    }

    @Test
    public void everyWidgetOfTheLaunchersOwnTakesEveryValueItOffers() throws Exception {
        JSONObject offered = HomeCommand.answer(home.activity, "widgets", null, apps);
        JSONArray widgets = offered.getJSONArray("widgets");
        assertTrue(widgets.toString(), widgets.length() >= 10);
        for (int i = 0; i < widgets.length(); i++) {
            JSONObject widget = widgets.getJSONObject(i);
            JSONArray options = widget.getJSONArray("options");
            JSONObject defaults = new JSONObject();
            for (int j = 0; j < options.length(); j++) {
                JSONObject option = options.getJSONObject(j);
                defaults.put(option.getString("name"), option.get("default"));
                JSONArray values = option.optJSONArray("takes");
                for (int k = 0; values != null && k < values.length(); k++) {
                    JSONObject said = new JSONObject().put("widget", widget.getString("widget")).put("options", new JSONObject().put(option.getString("name"), values.get(k)));
                    JSONObject answer = set(new JSONObject().put("pages", new JSONArray().put(new JSONObject().put("items", new JSONArray().put(said)))));
                    assertTrue(said + " → " + answer, answer.getBoolean("ok"));
                    assertEquals(said.toString(), values.getString(k), items(get(), 0).getJSONObject(0).getJSONObject("options").getString(option.getString("name")));
                }
            }
            JSONObject least = widget.getJSONObject("least");
            JSONObject small = new JSONObject().put("widget", widget.getString("widget")).put("options", defaults).put("columns", least.getInt("columns")).put("rows", least.getInt("rows"));
            JSONObject answer = set(new JSONObject().put("pages", new JSONArray().put(new JSONObject().put("items", new JSONArray().put(small)))));
            assertTrue(small + " → " + answer, answer.getBoolean("ok"));
        }
    }

    /** Pages moved in Overview are saved only with the next change of an item. */
    @Test
    public void pagesStandAsTheUserPutThem() throws Exception {
        home.overview(1);
        home.overview(0);
        home.overview(2);
        JSONObject now = get();
        assertEquals("the second page came first", -4, items(now, 0).getJSONObject(0).getInt("id"));
        assertEquals("P2", now.getJSONArray("pages").getJSONObject(1).getString("name"));
        String was = HomeDesk.open().now().text();
        items(now, 0).put(new JSONObject().put("app", "com.app9"));
        assertEquals("[\"App 9\"]", set(now).getJSONArray("added").toString());
        assertEquals(-4, items(get(), 0).getJSONObject(0).getInt("id"));
        // The page with a name, on which Home opens, goes and comes back.
        int named = get().getJSONArray("pages").getJSONObject(1).getInt("id");
        assertTrue(set("{\"pages\":[{\"items\":[{\"app\":\"com.app9\"}]}]}").getBoolean("ok"));
        assertNull(home.pages.current().homePage(named));
        assertTrue(HomeDesk.open().put(HomeArrangement.read(was)));
        assertEquals(was, HomeDesk.open().now().text());
        assertEquals("P2 " + named, home.pages.current().homePage(named).name + " " + home.pages.current().homeId());
        // Once the user has chosen another page to open on, that stays.
        set("{\"pages\":[{\"items\":[{\"app\":\"com.app9\"}]}]}");
        assertEquals(1, home.pages.current().homeCount());
        home.pages.edit(pages -> pages.chooseStartIn("workspace"));
        assertTrue(HomeDesk.open().put(HomeArrangement.read(was)));
        assertEquals("workspace", home.pages.current().startIn());
        assertEquals(was, HomeDesk.open().now().text());
        // Under Terminal only the pages are set aside, and keep their names all the same.
        set("{\"pages\":[{\"items\":[{\"app\":\"com.app9\"}]}]}");
        home.pages.edit(WallPages::detachHomes);
        assertTrue(HomeDesk.open().put(HomeArrangement.read(was)));
        assertEquals(was, HomeDesk.open().now().text());
        home.pages.edit(WallPages::attachDetached);
        assertEquals(was, HomeDesk.open().now().text());
        // A new page has the name it was given.
        now = get();
        now.getJSONArray("pages").put(new JSONObject("{\"name\":\"Play\",\"items\":[{\"app\":\"com.app9\"}]}"));
        assertTrue(set(now).getBoolean("ok"));
        assertEquals("Play", get().getJSONArray("pages").getJSONObject(2).getString("name"));
        // A name can be given and taken.
        set("{\"pages\":[{\"id\":" + named + ",\"name\":\"Work\",\"items\":[{\"app\":\"com.app9\"}]}]}");
        assertEquals("Work", home.pages.current().homePage(named).name);
        assertEquals("[{\"id\":" + named + "}]",
            set("{\"pages\":[{\"id\":" + named + ",\"name\":null,\"items\":[{\"app\":\"com.app9\"}]}]}").getJSONArray("pages").toString());
        assertNull(home.pages.current().homePage(named).name);
    }

    @Test
    public void anEmptyHomeHasItsOwnGrid() throws Exception {
        assertTrue(home.repository.setGridDefinition(new com.termux.app.launcher.widget.WidgetGridDefinition(6, 5)));
        assertTrue(set("{\"pages\":[{\"items\":[]}]}").getBoolean("ok"));
        assertEquals("{\"columns\":5,\"rows\":6}", get().getJSONObject("grid").toString());
        assertTrue(set("{\"pages\":[{\"items\":[{\"app\":\"com.app9\",\"column\":4,\"row\":5}]}]}").getBoolean("ok"));
        assertEquals(4, items(get(), 0).getJSONObject(0).getInt("column"));
    }

    /** An app hidden from the drawer stays pinned, and its clone beside it; each has a name of its own. */
    @Test
    public void whatIsHiddenIsNotTakenForWhatIsListed() throws Exception {
        AppRef clone = new AppRef("com.app2", "com.app2.Main", 11, 11L, true, "Clone");
        pins.replacePinnedItems(Arrays.asList(new PinnedAppItem(HomeOnDesk.app(2)), new PinnedAppItem(clone)));
        assertEquals(new JSONArray().put("com.app2").put(clone.stableId()).toString(), get().getJSONArray("pinned").toString());
        sound("a clone that is not listed");
    }

    @Test
    public void anAppInTheWorkProfileIsTheOneThatIsMeant() throws Exception {
        String work = new AppRef("com.app20", "com.app20.Main", 10, 10L, true, "Work").stableId();
        assertTrue(set("{\"pinned\":[\"" + work + "\"]}").getBoolean("ok"));
        assertEquals(10L, ((PinnedAppItem) pins.loadPinnedItems().get(0)).appRef.userSerialNumber);
        assertEquals(new JSONArray().put(work).toString(), get().getJSONArray("pinned").toString());
    }

    /** Arrangements by command, changes by hand and ways back in any order: each way back leads to what stood before it. */
    @Test
    public void anyMixOfArrangementsCanGoBack() throws Exception {
        for (long seed = 1; seed <= 40; seed++) {
            tearDown();
            setUp();
            // Each of what stood before is a saved state, as far as the widget of another app goes.
            WidgetsInStates.are(home.activity, java.util.Collections.singletonList(7));
            Random random = new Random(seed);
            List<String[]> before = new ArrayList<>();
            StringBuilder done = new StringBuilder("seed " + seed + ":");
            for (int step = 0; step < 25; step++) {
                int what = random.nextInt(10);
                if (what < 5) {
                    String[] was = {HomeDesk.open().now().text(), pins.pinnedText()};
                    JSONObject file = some(random);
                    JSONObject answer = set(file);
                    done.append("\n set ").append(file).append(" → ").append(answer);
                    if (answer.getBoolean("ok")) before.add(was);
                    else assertEquals(done.toString(), was[0] + was[1], HomeDesk.open().now().text() + pins.pinnedText());
                } else if (what < 7) {
                    List<Integer> keys = new ArrayList<>(HomeDesk.open().now().items().keySet());
                    int key = keys.isEmpty() ? 0 : keys.get(random.nextInt(keys.size())), column = random.nextInt(4), row = random.nextInt(4);
                    home.byHand(key, column, row);
                    done.append("\n by hand ").append(key).append(" to ").append(column).append(' ').append(row);
                } else if (what == 7) {
                    int in = random.nextInt(5);
                    if (in == 4) home.page(random.nextInt(3));
                    else home.overview(in);
                    done.append("\n overview ").append(in);
                } else if (!before.isEmpty()) {
                    int at = before.size() - 1 - random.nextInt(Math.min(3, before.size()));
                    String[] to = before.get(at);
                    while (before.size() > at) before.remove(before.size() - 1);
                    done.append("\n back to ").append(to[0]);
                    assertTrue(done.toString(), HomeDesk.open().put(HomeArrangement.read(to[0])));
                    assertTrue(done.toString(), pins.replacePinnedItems(pins.readPinned(to[1])));
                    assertEquals(done.toString(), to[0], HomeDesk.open().now().text());
                    assertEquals(done.toString(), to[1], pins.pinnedText());
                }
                sound(done.toString());
            }
            assertTrue(done + "\n a widget of another app is never given back to Android while it can return", home.givenBack().isEmpty());
        }
    }

    /** Nothing stands on another thing, all of the page in front is drawn, and what is printed changes nothing. */
    private void sound(String after) throws JSONException {
        for (HomeArrangement.Page page : HomeDesk.open().now().pages) {
            Set<Integer> cells = new HashSet<>();
            for (LauncherWidgetRecord item : page.items) {
                for (int column = item.cell.left; column < item.cell.right; column++) for (int row = item.cell.top; row < item.cell.bottom; row++) {
                    assertTrue(after + "\n two on a cell", cells.add(100 * column + row));
                }
            }
        }
        assertTrue(after + "\n not drawn: " + home.undrawn(), home.undrawn().isEmpty());
        String stored = HomeDesk.open().now().text() + pins.pinnedText();
        assertEquals(after, "{\"ok\":true,\"added\":[],\"removed\":[],\"changed\":[]}", set(get()).toString());
        assertEquals(after, stored, HomeDesk.open().now().text() + pins.pinnedText());
    }

    /** Home as it stands with a few things moved, changed, added and left out; some of it may not be possible. */
    private JSONObject some(Random random) throws JSONException {
        JSONObject file = get();
        JSONArray pages = file.getJSONArray("pages");
        for (int i = 0; i < pages.length(); i++) {
            JSONArray items = items(file, i);
            for (int j = items.length() - 1; j >= 0; j--) {
                JSONObject item = items.getJSONObject(j);
                int how = random.nextInt(8);
                if (how == 0) items.remove(j);
                else if (how == 1) { item.remove("column"); item.remove("row"); }
                else if (how == 2) item.put("column", random.nextInt(4)).put("row", random.nextInt(5));
                else if (how == 3 && item.has("columns")) item.put("columns", 1 + random.nextInt(4)).put("rows", 1 + random.nextInt(2));
                else if (how == 4 && item.has("folder")) item.put("folder", "F" + random.nextInt(9)).put("apps", someApps(random));
                else if (how == 5 && "clock".equals(item.optString("widget"))) item.put("options", new JSONObject().put("face", random.nextBoolean() ? "flip" : "lcd").put("h24", random.nextBoolean()));
            }
            if (random.nextInt(2) == 0) items.put(new JSONObject().put("app", "com.app" + (1 + random.nextInt(19))));
            if (random.nextInt(4) == 0) items.put(new JSONObject().put("widget", random.nextBoolean() ? "clock" : "weather"));
            if (random.nextInt(5) == 0) items.put(new JSONObject().put("folder", "New").put("apps", someApps(random)));
        }
        if (pages.length() > 1 && random.nextInt(5) == 0) {
            // A page before the other, or what was on it on the other one.
            Object first = pages.remove(0);
            if (random.nextBoolean()) pages.put(first);
        }
        if (random.nextInt(5) == 0) pages.put(new JSONObject().put("items", new JSONArray().put(new JSONObject().put("app", "com.app19"))));
        if (random.nextInt(3) == 0) file.remove("pinned");
        else if (random.nextInt(2) == 0) file.getJSONArray("pinned").put("com.app" + (1 + random.nextInt(19)));
        else if (random.nextInt(3) == 0) file.put("pinned", new JSONArray().put(new JSONObject().put("folder", "Pins").put("apps", someApps(random))));
        return file;
    }

    private static JSONArray someApps(Random random) {
        int from = 1 + random.nextInt(15);
        return new JSONArray(Arrays.asList("com.app" + from, "com.app" + (from + 1), "com.app" + (from + 2)));
    }
}
