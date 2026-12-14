package com.termux.app.launcher.items;

import com.termux.app.launcher.model.PinnedFolderItem;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * {@link ItemMigration#plan}: today's Home records and pin store to the one document (spec 8.5, the
 * cases that need no Android), with the mirror's serialisers ({@link OldFormats}) as the check that
 * nothing is lost.
 */
public class ItemMigrationTest {

    private static final List<Integer> PAGES = Arrays.asList(1, 2, 5);

    // ---- a fresh install -------------------------------------------------------------------------

    @Test
    public void freshInstallHasNoItemsAndNothingToMirrorForHome() throws Exception {
        ItemDocument doc = ItemMigration.plan(null, null, Collections.singletonList(1));

        assertTrue(doc.items.isEmpty());
        assertTrue(doc.quarantine.isEmpty());
        assertNull(OldFormats.homeJson(doc, Collections.singletonList(1)));
        JSONObject pins = new JSONObject(OldFormats.pinsJson(doc));
        assertEquals(0, pins.getJSONArray("items").length());
        assertEquals(0, pins.getJSONArray("folders").length());
    }

    // ---- Home --------------------------------------------------------------------------------------

    @Test
    public void everyHomeRecordBecomesAnItemUnderItsOwnId() throws Exception {
        ItemDocument doc = ItemMigration.plan(fixture("home-basic.json"), null, PAGES);
        ItemSnapshot s = doc.snapshot(PAGES);

        LauncherItem widget = s.get(42);
        assertEquals(ItemKind.WIDGET, widget.kind);
        assertEquals(new Place.HomePage(1, 0, 0, 4, 2), widget.place);
        assertEquals(42, widget.widget.appWidgetId);
        assertNull(widget.widget.builtinKind);
        assertEquals("ACTIVE", widget.widget.state);

        LauncherItem missing = s.get(43);
        assertEquals("PROVIDER_MISSING", missing.widget.state);
        assertEquals("\"inflate failed\"", missing.extras.get("home.failure"));

        LauncherItem builtin = s.get(-1);
        assertEquals(ItemKind.WIDGET, builtin.kind);
        assertEquals("clock", builtin.widget.builtinKind);

        LauncherItem app = s.get(-2);
        assertEquals(ItemKind.APP, app.kind);
        assertEquals("com.example.mail/com.example.mail.Main", app.appKey());
        assertEquals("Mail", app.title);
        assertTrue(app.extras.isEmpty());

        LauncherItem work = s.get(-3);
        assertEquals("com.example.mail/com.example.mail.Main#user=10", work.appKey());
        assertEquals(11L, work.profileSerial);

        LauncherItem shortcut = s.get(-4);
        assertEquals(ItemKind.SHORTCUT, shortcut.kind);
        assertEquals("com.example.maps", shortcut.shortcut.packageName);
        assertEquals("nav-home", shortcut.shortcut.shortcutId);
        assertEquals("Home", shortcut.title);

        LauncherItem folder = s.get(-5);
        assertEquals(ItemKind.FOLDER, folder.kind);
        assertEquals("Games", folder.title);
        assertNull("Home's folders are not in the drawer", folder.drawerAnchor);
        assertEquals(new Place.HomePage(2, 0, 0, 1, 1), folder.place);
        List<LauncherItem> members = s.members(-5);
        assertEquals(3, members.size());
        assertEquals("Chess", members.get(0).title);
        assertEquals("Go", members.get(1).title);
        assertEquals("Uninstalled", members.get(2).title);
        for (int i = 0; i < members.size(); i++) {
            assertEquals(new Place.Folder(-5, i), members.get(i).place);
        }

        assertEquals("the Terminal entry on Home is an app", "launcher:entry/terminal",
            s.get(-6).appKey());
        assertTrue(doc.quarantine.isEmpty());
    }

    @Test
    public void recordsOfPagesTheWallNoLongerListsAreKeptButNotPlaced() throws Exception {
        ItemDocument doc = ItemMigration.plan(fixture("home-basic.json"), null, PAGES);

        assertNull(doc.snapshot(PAGES).get(-7));
        assertEquals(1, doc.homeOrphans.size());
        assertEquals(-7, new JSONObject(doc.homeOrphans.get(0)).getInt("id"));
    }

    @Test
    public void homeRootFieldsAreKeptForTheMirror() throws Exception {
        ItemDocument doc = ItemMigration.plan(fixture("home-basic.json"), null, PAGES);

        assertTrue(doc.homeRoot.containsKey("grid"));
        assertTrue(doc.homeRoot.containsKey("layouts"));
        assertEquals("\"portrait\"", doc.homeRoot.get("orientation"));
        assertEquals("12", doc.homeRoot.get("revision"));
        assertFalse(doc.homeRoot.containsKey("records"));
    }

    @Test
    public void positionKeyedHomeNamesPagesByTheWallsOrder() throws Exception {
        String home = "{\"version\":4,\"grid\":{\"rows\":5,\"columns\":4},\"records\":["
            + widget(7, 1, 0, 0) + "," + widget(8, 0, 1, 0) + "]}";
        ItemDocument doc = ItemMigration.plan(home, null, Arrays.asList(30, 40));
        ItemSnapshot s = doc.snapshot(Arrays.asList(30, 40));

        assertEquals(40, ((Place.HomePage) s.get(7).place).pageId);
        assertEquals(30, ((Place.HomePage) s.get(8).place).pageId);
    }

    // ---- the pin store -------------------------------------------------------------------------

    @Test
    public void dockPinsKeepTheirOrderAsRanks() throws Exception {
        ItemDocument doc = ItemMigration.plan(null, fixture("pins-basic.json"), PAGES);
        List<LauncherItem> dock = doc.snapshot(PAGES).children(Container.DOCK);

        assertEquals(6, dock.size());
        assertEquals("launcher:entry/terminal", dock.get(0).appKey());
        assertEquals("launcher:entry/drawer", dock.get(1).appKey());
        assertEquals("com.example.mail/com.example.mail.Main", dock.get(2).appKey());
        assertEquals("mail_alt", dock.get(2).look.iconOverride.drawableName);
        assertEquals(ItemKind.FOLDER, dock.get(3).kind);
        assertEquals("com.example.mail/com.example.mail.Main#user=10", dock.get(4).appKey());
        assertEquals("com.example.chess/com.example.chess.Main", dock.get(5).appKey());
        for (int i = 0; i < dock.size(); i++) assertEquals(new Place.Dock(i), dock.get(i).place);
    }

    @Test
    public void eachPinStoreFolderLandsInExactlyOneSet() throws Exception {
        ItemDocument doc = ItemMigration.plan(null, fixture("pins-basic.json"), PAGES);
        ItemSnapshot s = doc.snapshot(PAGES);

        LauncherItem media = s.children(Container.DOCK).get(3);
        assertEquals("Media", media.title);
        assertNull("a dock folder is not in the drawer", media.drawerAnchor);
        assertEquals("the old anchor is kept for the mirror",
            "\"com.example.music/com.example.music.Main\"",
            media.extras.get(ItemMigration.MIG_PIN_DRAWER_ANCHOR));
        assertEquals(Integer.valueOf(4), media.look.rows);
        assertEquals(Integer.valueOf(2), media.look.cols);
        assertEquals(Boolean.TRUE, media.look.tintOverrideEnabled);
        assertEquals(3, s.members(media.id).size());
        assertEquals("video", s.members(media.id).get(1).look.iconOverride.drawableName);
        assertEquals(ItemRules.FolderSet.HOME_AND_DOCK, ItemRules.setOf(media, s));

        List<LauncherItem> drawer = s.children(Container.DRAWER);
        assertEquals(2, drawer.size());
        Set<String> titles = new HashSet<>();
        for (LauncherItem folder : drawer) {
            titles.add(folder.title);
            assertEquals(ItemRules.FolderSet.DRAWER, ItemRules.setOf(folder, s));
            for (LauncherItem member : s.members(folder.id)) {
                assertEquals(ItemRules.FolderSet.DRAWER, ItemRules.setOf(member, s));
            }
        }
        assertEquals(new HashSet<>(Arrays.asList("Tools", "Auto")), titles);
        LauncherItem tools = byTitle(drawer, "Tools");
        LauncherItem auto = byTitle(drawer, "Auto");
        assertEquals("park at the end", PinnedFolderItem.DRAWER_ANCHOR_END, tools.drawerAnchor);
        assertNull("automatic", auto.drawerAnchor);

        int folders = 0;
        for (LauncherItem item : doc.items) if (item.kind == ItemKind.FOLDER) folders++;
        assertEquals("three pin-store folders, three folder items", 3, folders);
    }

    @Test
    public void anAppMayStandOnTheDockAndInADockFolder() throws Exception {
        ItemDocument doc = ItemMigration.plan(null, fixture("pins-basic.json"), PAGES);
        ItemSnapshot s = doc.snapshot(PAGES);
        LauncherItem media = s.children(Container.DOCK).get(3);

        assertEquals("com.example.chess/com.example.chess.Main", s.members(media.id).get(2).appKey());
        assertEquals("com.example.chess/com.example.chess.Main", s.children(Container.DOCK).get(5).appKey());
    }

    @Test
    public void theSameAppOnHomeAndOnTheDockAreTwoItems() throws Exception {
        ItemDocument doc = ItemMigration.plan(fixture("home-basic.json"), fixture("pins-basic.json"), PAGES);
        int mail = 0;
        for (LauncherItem item : doc.items) {
            if ("com.example.mail/com.example.mail.Main".equals(item.appKey())) mail++;
        }
        assertEquals("one on Home, one on the dock", 2, mail);
    }

    @Test
    public void legacyPinsWithInlineFoldersBecomeDockFolders() throws Exception {
        String pins = "{\"schemaVersion\":4,\"items\":["
            + "{\"type\":\"app\",\"packageName\":\"p.a\",\"activityName\":\"p.a.M\"},"
            + "{\"type\":\"folder\",\"id\":\"old\",\"title\":\"Old\",\"apps\":["
            + "{\"packageName\":\"p.b\",\"activityName\":\"p.b.M\"},"
            + "{\"packageName\":\"p.c\",\"activityName\":\"p.c.M\"}]}]}";
        ItemDocument doc = ItemMigration.plan(null, pins, PAGES);
        List<LauncherItem> dock = doc.snapshot(PAGES).children(Container.DOCK);

        assertEquals(2, dock.size());
        assertEquals(ItemKind.FOLDER, dock.get(1).kind);
        assertEquals("\"old\"", dock.get(1).extras.get(ItemMigration.MIG_PIN_FOLDER_ID));
        assertEquals(2, doc.snapshot(PAGES).members(dock.get(1).id).size());
        assertTrue(doc.snapshot(PAGES).children(Container.DRAWER).isEmpty());
    }

    // ---- ids ---------------------------------------------------------------------------------------

    @Test
    public void freshIdsAreUniqueAndBelowEveryStoredId() throws Exception {
        ItemDocument doc = ItemMigration.plan(fixture("home-basic.json"), fixture("pins-basic.json"), PAGES);
        Set<Integer> stored = new HashSet<>(Arrays.asList(42, 43, -1, -2, -3, -4, -5, -6));
        Set<Integer> seen = new HashSet<>();
        for (LauncherItem item : doc.items) {
            assertTrue("unique id " + item.id, seen.add(item.id));
            if (!stored.contains(item.id)) {
                assertTrue("fresh id " + item.id + " below the orphan and the shelved layout",
                    item.id < -10);
            }
        }
    }

    // ---- every source item accounted for ------------------------------------------------------------

    @Test
    public void everyRecordPinFolderAndMemberIsAccountedFor() throws Exception {
        String home = fixture("home-basic.json");
        String pins = fixture("pins-basic.json");
        ItemDocument doc = ItemMigration.plan(home, pins, PAGES);

        int records = new JSONObject(home).getJSONArray("records").length();
        int homeMembers = 3;
        JSONObject pinRoot = new JSONObject(pins);
        int dockEntries = pinRoot.getJSONArray("items").length();
        JSONArray folders = pinRoot.getJSONArray("folders");
        int drawerFolders = 0;
        int pinMembers = 0;
        for (int i = 0; i < folders.length(); i++) {
            pinMembers += folders.getJSONObject(i).getJSONArray("apps").length();
            if (!"f-dock".equals(folders.getJSONObject(i).getString("id"))) drawerFolders++;
        }
        int placed = records - doc.homeOrphans.size();
        assertEquals(placed + homeMembers + dockEntries + drawerFolders + pinMembers,
            doc.items.size());
        assertEquals(records, placed + doc.homeOrphans.size());
        assertTrue(doc.quarantine.isEmpty());
    }

    // ---- lossless: the mirror reads back what was stored ---------------------------------------------

    @Test
    public void homeMirrorsBackToTheSameRecords() throws Exception {
        String home = fixture("home-basic.json");
        ItemDocument doc = ItemMigration.plan(home, null, PAGES);

        assertEquals(canonical(home), OldFormats.homeJson(doc, PAGES));
    }

    @Test
    public void pinsMirrorBackToTheSameStore() throws Exception {
        String pins = fixture("pins-basic.json");
        ItemDocument doc = ItemMigration.plan(null, pins, PAGES);

        assertEquals(canonical(pins), OldFormats.pinsJson(doc));
    }

    @Test
    public void fieldsNoParserKnowsAreKeptAndMirrored() throws Exception {
        String home = "{\"version\":6,\"grid\":{\"rows\":5,\"columns\":4},\"pageKey\":\"id\","
            + "\"pages\":1,\"pageIds\":[1],\"future\":{\"x\":1},\"records\":["
            + "{\"id\":-2,\"kind\":\"APP\",\"provider\":\"p.a/p.a.M\",\"app\":{\"package\":\"p.a\","
            + "\"activity\":\"p.a.M\",\"user\":-1,\"serial\":-1,\"cloned\":false,\"profileLabel\":\"\","
            + "\"hint\":\"x\"},\"profile\":-1,\"state\":\"ACTIVE\",\"cell\":{\"left\":0,\"top\":0,"
            + "\"right\":1,\"bottom\":1},\"page\":1,\"options\":{\"label\":\"A\"},\"badge\":3}]}";
        String pins = "{\"schemaVersion\":5,\"appIconOverrides\":[],\"note\":\"kept\",\"items\":["
            + "{\"type\":\"app\",\"packageName\":\"p.a\",\"activityName\":\"p.a.M\",\"pinnedAt\":5},"
            + "{\"type\":\"folderRef\",\"folderId\":\"f\",\"refNote\":true}],\"folders\":["
            + "{\"id\":\"f\",\"title\":\"F\",\"rows\":3,\"columns\":3,\"tintOverrideEnabled\":false,"
            + "\"tintColor\":-14671840,\"shape\":\"round\",\"apps\":["
            + "{\"packageName\":\"p.b\",\"activityName\":\"p.b.M\",\"seen\":1},"
            + "{\"packageName\":\"p.c\",\"activityName\":\"p.c.M\"}]}]}";
        List<Integer> pages = Collections.singletonList(1);
        ItemDocument doc = ItemMigration.plan(home, pins, pages);

        LauncherItem app = doc.snapshot(pages).get(-2);
        assertEquals("3", app.extras.get("home.badge"));
        assertTrue(app.extras.containsKey("home.app"));
        assertEquals("{\"x\":1}", doc.homeRoot.get("future"));
        assertEquals("\"kept\"", doc.pinsRoot.get("note"));
        LauncherItem folder = doc.snapshot(pages).children(Container.DOCK).get(1);
        assertEquals("\"round\"", folder.extras.get("pin.shape"));
        assertEquals("true", folder.extras.get("pinref.refNote"));

        assertEquals(canonical(home), OldFormats.homeJson(doc, pages));
        assertEquals(canonical(pins), OldFormats.pinsJson(doc));
    }

    // ---- idempotent ----------------------------------------------------------------------------------

    @Test
    public void planningTwiceGivesEqualDocuments() throws Exception {
        String home = fixture("home-basic.json");
        String pins = fixture("pins-basic.json");
        ItemDocument first = ItemMigration.plan(home, pins, PAGES);
        ItemDocument second = ItemMigration.plan(home, pins, PAGES);

        assertEquals(first, second);
        assertEquals(first.toJson(), second.toJson());
    }

    @Test
    public void planningTheMirrorGivesTheSameItems() throws Exception {
        ItemDocument first = ItemMigration.plan(fixture("home-basic.json"), fixture("pins-basic.json"), PAGES);
        ItemDocument again = ItemMigration.plan(OldFormats.homeJson(first, PAGES),
            OldFormats.pinsJson(first), PAGES);

        assertEquals(first.items, again.items);
        assertEquals(first.homeOrphans, again.homeOrphans);
        assertEquals(first.pinsRoot, again.pinsRoot);
    }

    @Test
    public void theStoredDocumentReadsBackEqual() throws Exception {
        ItemDocument doc = ItemMigration.plan(fixture("home-basic.json"), fixture("pins-basic.json"), PAGES);

        ItemDocument read = ItemDocument.fromJson(doc.toJson());

        assertEquals(doc, read);
        assertEquals(doc.toJson(), read.toJson());
    }

    @Test
    public void migratedFromNamesTheTextsSoAChangeBehindTheMarkerShows() throws Exception {
        String home = fixture("home-basic.json");
        String pins = fixture("pins-basic.json");
        ItemDocument doc = ItemMigration.plan(home, pins, PAGES);

        assertEquals(RawJson.hash(home), doc.homeHash);
        assertEquals(RawJson.hash(pins), doc.pinsHash);
        String restored = pins.replace("\"Media\"", "\"Films\"");
        assertNotEquals(doc.pinsHash, ItemMigration.plan(home, restored, PAGES).pinsHash);
        assertEquals(doc.homeHash, ItemMigration.plan(home, restored, PAGES).homeHash);
    }

    // ---- corrupt and conflicting input ---------------------------------------------------------------

    @Test
    public void anUnreadableHomeLeavesTheDockMigratedAndIsQuarantined() throws Exception {
        ItemDocument doc = ItemMigration.plan("{not json", fixture("pins-basic.json"), PAGES);

        assertEquals(6, doc.snapshot(PAGES).children(Container.DOCK).size());
        assertEquals(1, doc.quarantine.size());
        JSONObject entry = new JSONObject(doc.quarantine.get(0));
        assertEquals("home", entry.getString("from"));
        assertEquals("{not json", entry.getString("raw"));
    }

    @Test
    public void unreadablePinsLeaveHomeMigratedAndAreQuarantined() throws Exception {
        ItemDocument doc = ItemMigration.plan(fixture("home-basic.json"), "[1,2", PAGES);

        assertNotNull(doc.snapshot(PAGES).get(-5));
        assertTrue(doc.snapshot(PAGES).children(Container.DOCK).isEmpty());
        assertEquals(1, doc.quarantine.size());
        assertEquals("pins", new JSONObject(doc.quarantine.get(0)).getString("from"));
    }

    @Test
    public void homeOfALegacyVersionIsLeftToItsRepository() throws Exception {
        ItemDocument doc = ItemMigration.plan("{\"version\":2,\"grid\":{\"rows\":5,\"columns\":4},"
            + "\"records\":[" + widget(7, 0, 0, 0) + "]}", null, PAGES);

        assertTrue(doc.items.isEmpty());
        assertEquals(1, doc.quarantine.size());
    }

    @Test
    public void conflictsAreResolvedOnceAndTheLoserQuarantined() throws Exception {
        String pins = "{\"schemaVersion\":5,\"items\":["
            + "{\"type\":\"folderRef\",\"folderId\":\"f\"},"
            + "{\"type\":\"folderRef\",\"folderId\":\"f\"},"
            + "{\"type\":\"folderRef\",\"folderId\":\"nowhere\"},"
            + "{\"type\":\"folderRef\",\"folderId\":\"one\"},"
            + "{\"type\":\"mystery\"}],\"folders\":["
            + "{\"id\":\"f\",\"title\":\"F\",\"apps\":["
            + "{\"packageName\":\"p.a\",\"activityName\":\"p.a.M\"},"
            + "{\"packageName\":\"p.a\",\"activityName\":\"p.a.M\"},"
            + "{\"packageName\":\"p.b\",\"activityName\":\"p.b.M\"}]},"
            + "{\"id\":\"one\",\"title\":\"One\",\"apps\":["
            + "{\"packageName\":\"p.c\",\"activityName\":\"p.c.M\"}]}]}";
        ItemDocument doc = ItemMigration.plan(null, pins, PAGES);
        ItemSnapshot s = doc.snapshot(PAGES);
        List<LauncherItem> dock = s.children(Container.DOCK);

        assertEquals("the folder once, then the dissolved folder's one app", 2, dock.size());
        assertEquals(ItemKind.FOLDER, dock.get(0).kind);
        assertEquals(2, s.members(dock.get(0).id).size());
        assertEquals("p.c/p.c.M", dock.get(1).appKey());
        assertEquals(new Place.Dock(1), dock.get(1).place);
        // second ref, missing folder, unknown type, duplicate member, dissolved folder
        assertEquals(5, doc.quarantine.size());
    }

    @Test
    public void homeConflictsAreQuarantinedNotDropped() throws Exception {
        String home = "{\"version\":7,\"grid\":{\"rows\":5,\"columns\":4},\"pageKey\":\"id\","
            + "\"pageIds\":[1],\"records\":["
            + widget(7, 1, 0, 0) + "," + widget(7, 1, 1, 0) + ",\"text\","
            + "{\"id\":-3,\"kind\":\"FOLDER\",\"provider\":\"com.termux.launcher.folder/folder\","
            + "\"folder\":{\"name\":\"Solo\",\"apps\":[{\"package\":\"p.a\",\"activity\":\"p.a.M\","
            + "\"label\":\"A\"}]},\"profile\":0,\"state\":\"ACTIVE\",\"cell\":{\"left\":2,\"top\":0,"
            + "\"right\":3,\"bottom\":1},\"page\":1,\"options\":{}},"
            + "{\"id\":-4,\"kind\":\"HOLOGRAM\",\"provider\":\"p.h/p.h.H\",\"page\":1,"
            + "\"cell\":{\"left\":3,\"top\":0,\"right\":4,\"bottom\":1}}]}";
        List<Integer> pages = Collections.singletonList(1);
        ItemDocument doc = ItemMigration.plan(home, null, pages);
        ItemSnapshot s = doc.snapshot(pages);

        assertEquals(new Place.HomePage(1, 0, 0, 1, 1), s.get(7).place);
        LauncherItem solo = s.get(-3);
        assertEquals("a folder of one reads as its app, as Home reads it", ItemKind.APP, solo.kind);
        assertEquals("A", solo.title);
        assertNull(s.get(-4));
        // the duplicate id, the text entry, the folder of one, the unknown kind
        assertEquals(4, doc.quarantine.size());
    }

    // ---- helpers -----------------------------------------------------------------------------------

    private static LauncherItem byTitle(List<LauncherItem> items, String title) {
        for (LauncherItem item : items) if (title.equals(item.title)) return item;
        throw new AssertionError("no item titled " + title);
    }

    private static String widget(int id, int page, int x, int y) {
        return "{\"id\":" + id + ",\"provider\":\"p.w/p.w.W\",\"profile\":0,\"state\":\"ACTIVE\","
            + "\"cell\":{\"left\":" + x + ",\"top\":" + y + ",\"right\":" + (x + 1) + ",\"bottom\":"
            + (y + 1) + "},\"page\":" + page + ",\"options\":{}}";
    }

    private static String canonical(String json) throws Exception {
        return RawJson.canonical(RawJson.parse(json));
    }

    static String fixture(String name) throws IOException {
        InputStream in = ItemMigrationTest.class.getClassLoader().getResourceAsStream("items/" + name);
        if (in == null) throw new IOException("missing fixture " + name);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            in.close();
        }
    }
}
