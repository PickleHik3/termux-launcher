package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.preference.Preference;
import androidx.preference.PreferenceDataStore;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceScreen;
import androidx.preference.TwoStatePreference;

import com.termux.R;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.fragments.settings.trmx.TrmxSettings;
import com.termux.app.fragments.settings.trmx.TrmxSettingsTree;
import com.termux.app.settings.LauncherSettings;
import com.termux.app.settings.LiveBlurSettingAdapter;
import com.termux.launcherctl.ConfigCommand;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingDeclarations;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * A setting changed by its row in Settings, by {@code launcherctl} or by the Assistant leaves the same
 * things stored. A row that does more than save has it in the registry ({@code ChangedByHand}), where
 * every door gets it: one that writes something in its own page fails here.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class EveryDoorChangesTheSameTest {

    private static final String IDLE = SettingDeclarations.REDUCE_IDLE.id;
    private static final String REFRACTION = SettingDeclarations.GLASS_REFRACTION.id;
    private static final String LIVE_BLUR = LiveBlurSettingAdapter.ID;

    private Context context;
    private SharedPreferences prefs;
    private SettingsRegistry registry;

    /** The registry lives as long as the app: one left by another test saves into that test's preferences. */
    @Before
    public void aRegistryOfThisTestsOwn() {
        ReflectionHelpers.setStaticField(LauncherSettings.class, "sRegistry", null);
        context = RuntimeEnvironment.getApplication();
        prefs = TermuxAppSharedPreferences.build(context).getSharedPreferences();
        registry = TrmxSettings.registry(context);
    }

    // ------------------------------------------------------------------------------ the doors

    /** A tap on the row, as Android does it: its listeners, then a save unless the value is stored already. */
    private void byRow(@NonNull Preference row, @NonNull SettingDeclaration d, @NonNull String value) {
        Object typed = row instanceof TwoStatePreference ? Boolean.valueOf(value)
            : d.kind == SettingDeclaration.Kind.INTEGER ? Integer.valueOf(value) : value;
        PreferenceDataStore store = row.getPreferenceManager().getPreferenceDataStore();
        assertNotNull(store);
        if (row.callChangeListener(typed) && !value.equals(registry.get(d.id))) {
            if (typed instanceof Boolean) store.putBoolean(row.getKey(), (Boolean) typed);
            else if (typed instanceof Integer) store.putInt(row.getKey(), (Integer) typed);
            else store.putString(row.getKey(), value);
        }
        settle();
    }

    private JSONObject byCommand(@NonNull String id, @NonNull String value) throws Exception {
        JSONObject answer = ConfigCommand.handleInOneHop(registry, LauncherSettings.applier(),
            new JSONObject().put("op", "set").put("id", id).put("value", value), null);
        settle();
        return answer;
    }

    private static void settle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private void start(@NonNull Map<String, ?> from) {
        SharedPreferences.Editor editor = prefs.edit().clear();
        for (Map.Entry<String, ?> each : from.entrySet()) {
            Object value = each.getValue();
            if (value instanceof Boolean) editor.putBoolean(each.getKey(), (Boolean) value);
            else if (value instanceof Integer) editor.putInt(each.getKey(), (Integer) value);
            else if (value instanceof Long) editor.putLong(each.getKey(), (Long) value);
            else if (value instanceof Float) editor.putFloat(each.getKey(), (Float) value);
            else editor.putString(each.getKey(), String.valueOf(value));
        }
        editor.commit();
        settle();
    }

    @NonNull
    private Map<String, Object> stored() {
        return new TreeMap<>(prefs.getAll());
    }

    @NonNull
    private static PreferenceScreen page(@NonNull TrmxSettingsTree.Group group) {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class,
            new Intent(RuntimeEnvironment.getApplication(), SettingsActivity.class).putExtra(
                SettingsActivity.EXTRA_INITIAL_FRAGMENT, TrmxSettingsTree.pageOf(group)))
            .create().start().resume().visible().get();
        activity.getSupportFragmentManager().executePendingTransactions();
        settle();
        PreferenceScreen screen = ((PreferenceFragmentCompat) activity.getSupportFragmentManager()
            .findFragmentById(R.id.settings)).getPreferenceScreen();
        assertNotNull(group.name(), screen);
        return screen;
    }

    @NonNull
    private static Set<String> valuesOf(@NonNull SettingDeclaration d) {
        Set<String> values = new LinkedHashSet<>();
        if (d.kind == SettingDeclaration.Kind.BOOLEAN) values.addAll(Arrays.asList("true", "false"));
        else if (d.kind == SettingDeclaration.Kind.CHOICE) values.addAll(d.choices);
        else if (d.kind == SettingDeclaration.Kind.INTEGER) values.addAll(Arrays.asList(String.valueOf(d.min), String.valueOf(d.max)));
        return values;
    }

    // --------------------------------------------------------------------------------- the tests

    @Test
    public void everyRowStoresWhatItsCommandStores() throws Exception {
        Map<String, Object> held = new TreeMap<>();
        held.put("lazy_mode", true);
        held.put("fancier_glass", true);
        held.put("live_blur", true);
        held.put("low_memory_preset", true);
        List<Map<String, Object>> starts = Arrays.asList(new TreeMap<>(), held);
        int tried = 0;
        List<String> apart = new ArrayList<>();
        for (TrmxSettingsTree.Group group : TrmxSettingsTree.Group.values()) {
            PreferenceScreen screen = page(group);
            for (TrmxSettingsTree.Item item : TrmxSettingsTree.items(group)) {
                SettingDeclaration d = item.kind == TrmxSettingsTree.Item.Kind.SETTING ? registry.declaration(item.id) : null;
                Preference row = d == null ? null : screen.findPreference(item.id);
                if (row == null || d.store != SettingDeclaration.Store.APP_PREFERENCES) continue;
                for (String value : valuesOf(d)) for (Map<String, Object> from : starts) {
                    start(from);
                    // A row can only be moved away from what it shows.
                    if (value.equals(registry.shown(d.id))) continue;
                    byRow(row, d, value);
                    Map<String, Object> row1 = stored();
                    start(from);
                    byCommand(d.id, value);
                    if (!row1.equals(stored())) apart.add(d.id + "=" + value + ": row " + row1 + ", command " + stored());
                    tried++;
                }
            }
        }
        assertEquals(String.join("\n", apart), 0, apart.size());
        assertTrue("only " + tried + " changes tried", tried > 100);
    }

    /** Every way the three switches and Low memory's mark can stand, each switch flipped both ways at each door. */
    @Test
    public void theGlassSwitchesMakeRoomForEachOtherAtEveryDoor() throws Exception {
        PreferenceScreen screen = page(TrmxSettingsTree.Group.SYSTEM);
        String[] ids = {IDLE, REFRACTION, LIVE_BLUR};
        for (int stand = 0; stand < 16; stand++) {
            Map<String, Object> from = new TreeMap<>();
            from.put("lazy_mode", (stand & 1) != 0);
            from.put("fancier_glass", (stand & 2) != 0);
            from.put("live_blur", (stand & 4) != 0);
            from.put("low_memory_preset", (stand & 8) != 0);
            for (String id : ids) for (String value : new String[] {"true", "false"}) {
                String what = from + ", " + id + "=" + value;
                start(from);
                if (value.equals(registry.shown(id))) {
                    // A row can only be flipped away from what it shows; asked for that, a command moves nothing else.
                    byCommand(id, value);
                    for (String key : from.keySet())
                        if (!key.equals(registry.declaration(id).key)) assertEquals(what, from.get(key), stored().get(key));
                    continue;
                }
                byRow(screen.findPreference(id), registry.declaration(id), value);
                Map<String, Object> row = stored();
                assertEquals(what, value, registry.shown(id));

                start(from);
                byCommand(id, value);
                assertEquals(what, row, stored());

                start(from);
                String shown = registry.shown(id);
                Map<String, String> before = values(ids);
                AssistantCards cards = new AssistantCards();
                AssistantCards.Made made = AssistantCards.make(registry, LauncherSettings.applier(), id, value);
                assertEquals(what, row, stored());
                assertEquals(what, shown, made.items.get(0).oldValue);
                assertFalse(what, made.items.get(0).along);
                cards.put(7, SettingsCard.restore(SettingsCard.Kind.CHANGES, SettingsCard.State.APPLIED, made.items, new ArrayList<>()));
                assertTrue(what, cards.undo(7, registry, LauncherSettings.applier()));
                assertEquals(what, before, values(ids));
            }
        }
    }

    @NonNull
    private Map<String, String> values(@NonNull String[] ids) {
        Map<String, String> values = new TreeMap<>();
        for (String id : ids) values.put(id, registry.get(id));
        return values;
    }

    @Test
    public void theCommandSaysWhatMovedWithItAndWhatIsMissing() throws Exception {
        start(new TreeMap<>());
        assertFalse(byCommand(IDLE, "true").has("also"));
        JSONObject on = byCommand(REFRACTION, "true");
        assertEquals("{\"battery.reduce_idle\":\"false\"}", on.getJSONObject("also").toString());
        assertFalse(on.has("note"));
        JSONObject dots = byCommand(SettingDeclarations.NOTIFICATION_DOTS.id, "true");
        assertTrue(dots.toString(), dots.getString("note").contains("notification access"));
        assertFalse(byCommand(SettingDeclarations.NOTIFICATION_DOTS.id, "false").has("note"));
    }

    /** It used to answer that Glass refraction is on already, and nothing moved. */
    @Test
    public void theAssistantTurnsOnASwitchThatIsHeldOffAndItsUndoPutsAllOfItBack() throws Exception {
        Map<String, Object> from = new TreeMap<>();
        from.put("lazy_mode", true);
        from.put("live_blur", true);
        start(from);
        AssistantCards cards = new AssistantCards();
        AssistantLauncherTool tool = new AssistantLauncherTool(() -> registry, LauncherSettings::applier, cards, null);
        ToolContext call = new ToolContext(1, 7, context.getFilesDir(), context.getFilesDir(), () -> false, piece -> { }, new java.util.HashSet<>());
        assertTrue(tool.run(new JSONObject("{\"action\":\"settings_get\",\"id\":\"glass.refraction\"}"), call)
            .text.contains("now: true, but another setting holds it off"));
        JSONObject ask = new JSONObject("{\"action\":\"settings_set\",\"changes\":[{\"id\":\"glass.refraction\",\"value\":\"true\"}]}");
        assertEquals("Glass refraction: Off \u2192 On", tool.summary(ask, call));

        String told = tool.run(ask, call).text;
        assertTrue(told, told.contains("With it: Reduce idle activity (battery.reduce_idle): true \u2192 false"));
        assertFalse("it was held off, and is off: " + told, told.contains("Live blur"));
        assertEquals("true", registry.shown(REFRACTION));
        SettingsCard card = cards.get(7);
        assertEquals("what was asked for stands first", "Glass refraction: Off \u2192 On", card.summary());
        assertTrue("the next request says all of it", card.note().contains("Reduce idle activity: On \u2192 Off"));
        assertFalse(card.note(), card.note().contains("Live blur"));
        assertEquals(card.toJson(), SettingsCard.fromJson(card.toJson()).toJson());

        assertTrue(cards.undo(7, registry, LauncherSettings.applier()));
        assertEquals("{battery.reduce_idle=true, glass.live_blur=true, glass.refraction=true}",
            values(new String[] {IDLE, REFRACTION, LIVE_BLUR}).toString());
        assertEquals("false", registry.shown(REFRACTION));
    }

    /** Of two that were asked for, the first moved it: it stands between them. */
    @Test
    public void whatMovedAlongStandsUnderWhatMovedIt() throws Exception {
        Map<String, Object> from = new TreeMap<>();
        from.put("lazy_mode", true);
        start(from);
        String dots = SettingDeclarations.NOTIFICATION_DOTS.id;
        List<SettingsCard.Item> offered = new ArrayList<>();
        for (String id : new String[] {REFRACTION, dots}) {
            String shown = registry.shown(id);
            offered.add(new SettingsCard.Item(id, registry.declaration(id).title, shown, shown.equals("true") ? "false" : "true", shown, "x"));
        }
        AssistantCards cards = new AssistantCards();
        cards.put(7, SettingsCard.changes(offered, new ArrayList<>()));
        assertTrue(cards.apply(7, registry, LauncherSettings.applier()));
        List<String> order = new ArrayList<>();
        for (SettingsCard.Item item : cards.get(7).items) if (item.moved()) order.add(item.id);
        assertEquals(Arrays.asList(REFRACTION, IDLE, dots), order);
    }

    /** Reduce idle activity saves nothing for the other two: it holds them off, and Settings shows them so. */
    @Test
    public void theCardNamesWhatASwitchHoldsOff() throws Exception {
        Map<String, Object> from = new TreeMap<>();
        from.put("lazy_mode", false);
        from.put("fancier_glass", true);
        from.put("live_blur", true);
        start(from);
        Map<String, String> before = values(new String[] {IDLE, REFRACTION, LIVE_BLUR});
        AssistantCards cards = new AssistantCards();
        List<SettingsCard.Item> offered = new ArrayList<>();
        offered.add(new SettingsCard.Item(IDLE, registry.declaration(IDLE).title, "false", "true", "Off", "On"));
        cards.put(7, SettingsCard.changes(offered, new ArrayList<>()));
        assertTrue(cards.apply(7, registry, LauncherSettings.applier()));

        // As it is once the process has begun anew.
        SettingsCard card = SettingsCard.fromJson(cards.get(7).toJson());
        List<String> lines = new ArrayList<>();
        for (SettingsCard.Item item : card.items) lines.add(item.id + " " + item.oldValue + " to " + item.newValue);
        assertEquals(Arrays.asList(IDLE + " false to true", REFRACTION + " true to false", LIVE_BLUR + " true to false"), lines);
        assertTrue(card.note(), card.note().contains(registry.declaration(LIVE_BLUR).title));

        assertTrue(cards.undo(7, registry, LauncherSettings.applier()));
        assertEquals(before, values(new String[] {IDLE, REFRACTION, LIVE_BLUR}));
        assertEquals("true", registry.shown(REFRACTION));
        assertEquals("true", registry.shown(LIVE_BLUR));
    }

    /** Settings has no row for the two others there. */
    @Test
    @Config(sdk = Build.VERSION_CODES.S)
    public void theCardNamesNoSwitchThePhoneDoesNotHave() throws Exception {
        start(new TreeMap<>());
        List<String> named = new ArrayList<>();
        for (SettingsCard.Item item : AssistantCards.make(registry, LauncherSettings.applier(), IDLE, "true").items) named.add(item.id);
        assertEquals(Arrays.asList(IDLE), named);
    }

    @Test
    public void theCardSaysThatNoDotsShowUntilAndroidAllowsThem() throws Exception {
        start(new TreeMap<>());
        AssistantCards cards = new AssistantCards();
        AssistantCards.Made made = AssistantCards.make(registry, LauncherSettings.applier(), SettingDeclarations.NOTIFICATION_DOTS.id, "true");
        cards.put(7, SettingsCard.restore(SettingsCard.Kind.CHANGES, SettingsCard.State.APPLIED, made.items, new ArrayList<>()));
        cards.refreshAll(registry);
        SettingsCard card = cards.get(7);
        assertTrue(card.isMissing(card.items.get(0)));
        String said = card.signature();

        android.app.NotificationManager manager = context.getSystemService(android.app.NotificationManager.class);
        android.content.ComponentName listener = com.termux.app.launcher.notifications.LauncherNotificationAccess.listenerComponent(context);
        org.robolectric.Shadows.shadowOf(manager).setNotificationListenerAccessGranted(listener, true);
        cards.refreshAll(registry);
        assertFalse(card.isMissing(card.items.get(0)));
        assertFalse("the row is drawn again", said.equals(card.signature()));

        org.robolectric.Shadows.shadowOf(manager).setNotificationListenerAccessGranted(listener, false);
        cards.refreshAll(registry);
        assertTrue(card.isMissing(card.items.get(0)));
        assertTrue(cards.undo(7, registry, LauncherSettings.applier()));
        assertFalse("nothing is on that could show", card.isMissing(card.items.get(0)));
    }

    /**
     * Any mix of changes on one card: an offered card applied whole, or an agent's calls, one or two of them. Undo
     * brings back what stood before the first, and the card lists each change that was asked for and happened.
     */
    @Test
    public void theCardListsASwitchAskedForAfterAnEarlierCallMovedIt() throws Exception {
        Map<String, Object> from = new TreeMap<>();
        from.put("lazy_mode", true);
        start(from);
        String[] ids = {IDLE, REFRACTION, LIVE_BLUR};
        Map<String, String> before = values(ids);
        AssistantCards cards = new AssistantCards();
        for (String[] each : new String[][] {{REFRACTION, "true"}, {IDLE, "false"}}) {
            new AssistantLauncherTool(() -> registry, LauncherSettings::applier, cards, null).run(
                new JSONObject().put("action", "settings_set").put("id", each[0]).put("value", each[1]),
                new ToolContext(1, 7, context.getFilesDir(), context.getFilesDir(), () -> false, piece -> { },
                    new java.util.HashSet<>()));
            assertTrue(cards.get(7).summary().contains(registry.declaration(each[0]).title));
        }
        assertTrue(cards.undo(7, registry, LauncherSettings.applier()));
        assertEquals(before, values(ids));
    }

    @Test
    public void undoOfAnyMixBringsBackWhatStoodBefore() throws Exception {
        String[] ids = {IDLE, REFRACTION, LIVE_BLUR};
        String[] keys = {"lazy_mode", "fancier_glass", "live_blur"};
        for (int seed = 0; seed < 400; seed++) {
            java.util.Random random = new java.util.Random(seed);
            Map<String, Object> from = new TreeMap<>();
            // A switch that was never touched is no value at all.
            for (String key : keys) if (random.nextInt(4) != 0) from.put(key, random.nextBoolean());
            start(from);
            Map<String, String> before = values(ids);
            StringBuilder what = new StringBuilder("seed " + seed + ", " + from);
            Map<String, String> sawBefore = new TreeMap<>();
            for (String id : ids) sawBefore.put(id, registry.shown(id));
            AssistantCards cards = new AssistantCards();
            boolean agent = random.nextBoolean();
            Set<String> asked = new LinkedHashSet<>();
            for (int call = agent ? 1 + random.nextInt(2) : 1; call > 0; call--) {
                List<String> order = new ArrayList<>(Arrays.asList(ids));
                java.util.Collections.shuffle(order, random);
                org.json.JSONArray changes = new org.json.JSONArray();
                List<SettingsCard.Item> items = new ArrayList<>();
                List<String> wanted = new ArrayList<>();
                Map<String, String> atCall = values(ids);
                for (String id : order.subList(0, 1 + random.nextInt(3))) {
                    SettingDeclaration d = registry.declaration(id);
                    String shown = registry.shown(id);
                    String value = shown.equals("true") ? "false" : "true";
                    changes.put(new JSONObject().put("id", id).put("value", value));
                    items.add(new SettingsCard.Item(id, d.title, shown, value, shown, value));
                    wanted.add(id);
                    what.append(", ").append(id).append('=').append(value);
                }
                what.append(';');
                if (agent) {
                    new AssistantLauncherTool(() -> registry, LauncherSettings::applier, cards, null).run(
                        new JSONObject().put("action", "settings_set").put("changes", changes),
                        new ToolContext(1, 7, context.getFilesDir(), context.getFilesDir(), () -> false, piece -> { },
                            new java.util.HashSet<>()));
                } else {
                    cards.put(7, SettingsCard.changes(items, new ArrayList<>()));
                    assertTrue(what.toString(), cards.apply(7, registry, LauncherSettings.applier()));
                }
                for (String id : wanted) {
                    // An agent may not change Live blur by itself; it can still move along, and is not in the summary.
                    SettingDeclaration d = registry.declaration(id);
                    if (d.mayOffer && !registry.get(id).equals(atCall.get(id))) asked.add(d.title);
                }
            }
            SettingsCard card = cards.get(7);
            if (card == null) {
                assertTrue(what + ": nothing was written", asked.isEmpty());
                assertEquals(what.toString(), before, values(ids));
                continue;
            }
            for (String title : asked) assertTrue(what + ": " + title + " is not on " + card.summary(), card.summary().contains(title));
            for (String id : ids) {
                String now = registry.shown(id);
                SettingsCard.Item line = null;
                for (SettingsCard.Item each : card.items) if (each.id.equals(id) && each.moved()) line = each;
                String told = what + ": " + id + ", " + card.summary();
                if (!sawBefore.get(id).equals(now)) assertNotNull("moved and is not named, " + told, line);
                if (line == null) continue;
                if (line.along) assertNotEquals("named and did not move, " + told, sawBefore.get(id), now);
                assertEquals(told, sawBefore.get(id) + " to " + now, line.oldValue + " to " + line.newValue);
            }
            assertTrue(what.toString(), cards.undo(7, registry, LauncherSettings.applier()));
            assertEquals(what.toString(), before, values(ids));
        }
    }
}
