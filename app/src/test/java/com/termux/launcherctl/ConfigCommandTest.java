package com.termux.launcherctl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import com.termux.shared.termux.settings.registry.InMemorySettingStore;
import com.termux.shared.termux.settings.registry.SettingRefresh;
import com.termux.shared.termux.settings.registry.SettingsApplier;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** {@code launcherctl config get|set|list} over the Settings registry on an in-memory store. */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner.class)
public class ConfigCommandTest {

    private final InMemorySettingStore store = new InMemorySettingStore();
    private final SettingsRegistry registry = new SettingsRegistry(which -> store);
    private final List<SettingRefresh> refreshed = new ArrayList<>();
    private final SettingsApplier applier = new SettingsApplier(new SettingsApplier.Host() {
        @Override public boolean isLauncherResumed() { return true; }

        @Override public void run(@NonNull SettingRefresh refresh) { refreshed.add(refresh); }
    });

    @NonNull
    private JSONObject handle(@NonNull String json) throws Exception {
        return ConfigCommand.handle(registry, applier, new JSONObject(json));
    }

    @Test
    public void getAnswersTheValue() throws Exception {
        store.putString("terminal_contrast_level", "softer");
        JSONObject answer = handle("{\"op\":\"get\",\"id\":\"terminal.contrast\"}");
        assertTrue(answer.toString(), answer.getBoolean("ok"));
        assertEquals("terminal.contrast", answer.getString("id"));
        assertEquals("softer", answer.getString("value"));
    }

    @Test
    public void getOfAnUnknownIdIsA400() throws Exception {
        JSONObject answer = handle("{\"op\":\"get\",\"id\":\"terminal.sparkle\"}");
        assertFalse(answer.getBoolean("ok"));
        assertEquals(400, answer.getInt("_statusCode"));
        assertEquals("unknown_setting", answer.getString("error"));
        assertTrue(answer.getString("message"), answer.getString("message").contains("config list"));
    }

    @Test
    public void setSavesAppliesAndAnswersOldAndNew() throws Exception {
        JSONObject answer = handle("{\"op\":\"set\",\"id\":\"theme.mode\",\"value\":\"dark\"}");
        assertTrue(answer.toString(), answer.getBoolean("ok"));
        assertEquals("system", answer.getString("old"));
        assertEquals("dark", answer.getString("value"));
        assertEquals("true", store.getString("night-mode"));
        assertEquals(Collections.singletonList(SettingRefresh.THEME), refreshed);
    }

    @Test
    public void findAnswersTheSettingsTheWordsAreAbout() throws Exception {
        TerminalRoutes.answeredBy(com.termux.app.assistant.NamedTerminals::shared);
        String found = handle("{\"op\":\"find\",\"query\":\"terminal contrast\"}").getString(ConfigCommand.TEXT);
        assertTrue(found, found.contains("terminal.contrast"));
        assertEquals("no_match", handle("{\"op\":\"find\",\"query\":\"zzxxqq\"}").getString("error"));
        assertEquals("bad_request", handle("{\"op\":\"find\"}").getString("error"));
    }

    @Test
    public void setOfABadValueIsA400WithTheAllowedRangeAndWritesNothing() throws Exception {
        JSONObject answer = handle("{\"op\":\"set\",\"id\":\"cutout.inset\",\"value\":\"400\"}");
        assertFalse(answer.getBoolean("ok"));
        assertEquals(400, answer.getInt("_statusCode"));
        assertEquals("invalid_value", answer.getString("error"));
        assertEquals("cutout.inset is 0–24", answer.getString("message"));
        assertEquals("0–24", answer.getString("allowed"));
        assertEquals(-1, store.getInt("status_bar_cutout_margin", -1));
        assertTrue(refreshed.isEmpty());

        JSONObject unknown = handle("{\"op\":\"set\",\"id\":\"nope\",\"value\":\"1\"}");
        assertEquals(400, unknown.getInt("_statusCode"));
        assertEquals("unknown_setting", unknown.getString("error"));
        JSONObject missing = handle("{\"op\":\"set\",\"id\":\"cutout.inset\"}");
        assertEquals(400, missing.getInt("_statusCode"));
    }

    @Test
    public void listGivesEverySettingWithItsKindRangeDefaultAndValue() throws Exception {
        store.putInt("status_bar_cutout_margin", 12);
        JSONObject answer = handle("{\"op\":\"list\"}");
        assertTrue(answer.getBoolean("ok"));
        JSONArray settings = answer.getJSONArray("settings");
        assertEquals(com.termux.shared.termux.settings.registry.SettingDeclarations.ALL.size(),
            settings.length());
        JSONObject theme = settings.getJSONObject(0);
        assertEquals("theme.mode", theme.getString("id"));
        assertEquals("choice", theme.getString("kind"));
        assertEquals("system", theme.getString("default"));
        assertEquals("[\"system\",\"light\",\"dark\",\"black\"]", theme.getJSONArray("choices").toString());
        JSONObject size = null;
        for (int i = 0; i < settings.length(); i++) {
            if ("cutout.inset".equals(settings.getJSONObject(i).getString("id")))
                size = settings.getJSONObject(i);
        }
        assertNotNull(size);
        assertEquals("cutout.inset", size.getString("id"));
        assertEquals("integer", size.getString("kind"));
        assertEquals("12", size.getString("value"));
        assertEquals("4", size.getString("default"));
        assertEquals(0, size.getInt("min"));
        assertEquals(24, size.getInt("max"));
        assertEquals(2, size.getInt("step"));
    }

    @Test
    public void listShowsEveryDeclaredSettingWithItsCurrentValue() throws Exception {
        store.putBoolean("fancier_glass", true);
        store.putString("idle_tear_rate", "often");
        store.putString("animation_speed", "off");
        JSONObject answer = handle("{\"op\":\"list\"}");
        java.util.Map<String, JSONObject> byId = new java.util.HashMap<>();
        JSONArray settings = answer.getJSONArray("settings");
        for (int i = 0; i < settings.length(); i++)
            byId.put(settings.getJSONObject(i).getString("id"), settings.getJSONObject(i));
        for (com.termux.shared.termux.settings.registry.SettingDeclaration each
                : com.termux.shared.termux.settings.registry.SettingDeclarations.ALL) {
            JSONObject listed = byId.get(each.id);
            assertTrue(each.id + " is not listed", listed != null);
            assertEquals(each.id, each.defaultValue(), listed.getString("default"));
        }
        // Live blur answers through the app's adapter (its default follows the phone), not here.
        assertEquals("boolean", byId.get("glass.refraction").getString("kind"));
        assertEquals("[\"false\",\"true\"]",
            byId.get("glass.refraction").getJSONArray("choices").toString());
        assertEquals("true", byId.get("glass.refraction").getString("value"));
        assertEquals("often", byId.get("motion.idle_tear_rate").getString("value"));
        assertEquals("off", byId.get("motion.animation_speed").getString("value"));
    }

    @Test
    public void configGetReadsALegacyDockStyleAsTheLauncherDoes() throws Exception {
        store.putString("app_launcher_dock_style", "rounded");
        assertEquals("floating",
            handle("{\"op\":\"get\",\"id\":\"dock.style\"}").getString("value"));
        store.putString("app_launcher_dock_style", "valarie_capsule");
        assertEquals("floating",
            handle("{\"op\":\"get\",\"id\":\"dock.style\"}").getString("value"));
        store.putString("app_launcher_dock_style", "default");
        assertEquals("docked",
            handle("{\"op\":\"get\",\"id\":\"dock.style\"}").getString("value"));
    }

    @Test
    public void aBooleanSettingIsSetThroughConfigSet() throws Exception {
        JSONObject answer = handle("{\"op\":\"set\",\"id\":\"motion.cursor_trail\",\"value\":\"false\"}");
        assertTrue(answer.getBoolean("ok"));
        assertEquals("true", answer.getString("old"));
        assertEquals("false", answer.getString("value"));
        assertEquals(false, store.getBoolean("terminal_cursor_trail", true));
        JSONObject refused = handle("{\"op\":\"set\",\"id\":\"motion.cursor_trail\",\"value\":\"sometimes\"}");
        assertEquals("invalid_value", refused.getString("error"));
        assertEquals("false, true", refused.getString("allowed"));
    }

    @Test
    public void listAsTextIsOneLinePerSetting() throws Exception {
        JSONObject answer = handle("{\"op\":\"list\",\"format\":\"text\"}");
        // No last newline: the script prints the body with one, as it does a JSON answer.
        String text = answer.getString(ConfigCommand.TEXT);
        assertTrue(text, text.startsWith(
            "theme.mode = system\nterminal.contrast = default\nmotion.animation_speed = normal\n"));
        assertTrue(text, text.contains("\nmotion.animation_speed = normal\n"));
        assertEquals(com.termux.shared.termux.settings.registry.SettingDeclarations.ALL.size(),
            text.split("\n").length);
    }

    /** An id whose check passes and whose save is then refused, as a store may. */
    private static final com.termux.shared.termux.settings.registry.SettingAdapter REFUSING =
        new com.termux.shared.termux.settings.registry.SettingAdapter() {
            private final com.termux.shared.termux.settings.registry.SettingDeclaration mDeclaration =
                com.termux.shared.termux.settings.registry.SettingDeclaration.text("late.refuse",
                    "", SettingRefresh.LISTENER);

            @androidx.annotation.Nullable @Override
            public com.termux.shared.termux.settings.registry.SettingDeclaration declaration(
                    @NonNull String id) {
                return id.equals("late.refuse") ? mDeclaration : null;
            }

            @NonNull @Override
            public List<com.termux.shared.termux.settings.registry.SettingDeclaration> declarations() {
                return Collections.singletonList(mDeclaration);
            }

            @NonNull @Override public String get(
                    @NonNull com.termux.shared.termux.settings.registry.SettingDeclaration d) {
                return "";
            }

            @androidx.annotation.Nullable @Override
            public SettingsRegistry.Refusal check(
                    @NonNull com.termux.shared.termux.settings.registry.SettingDeclaration d,
                    @NonNull String value) {
                return null;
            }

            @NonNull @Override
            public SettingsRegistry.Outcome set(
                    @NonNull com.termux.shared.termux.settings.registry.SettingDeclaration d,
                    @NonNull String value) {
                return new SettingsRegistry.Refusal("the store said no", null);
            }
        };

    @Test
    public void aLineRefusedOnSavingAfterTheCheckPassedIsAFailureWithItsLine() throws Exception {
        SettingsRegistry withLate = new SettingsRegistry(which -> store,
            com.termux.shared.termux.settings.registry.SettingDeclarations.ALL,
            Collections.singletonList(REFUSING));
        String file = "cutout.inset = 12\nlate.refuse = 1\n";
        JSONObject answer = ConfigCommand.handle(withLate, applier,
            new JSONObject().put("op", "apply").put("text", file));
        assertFalse(answer.toString(), answer.getBoolean("ok"));
        assertEquals("apply_failed", answer.getString("error"));
        assertEquals("line 2: the store said no", answer.getString("message"));
        assertEquals(0, answer.getInt("changed"));
        assertEquals("4", withLate.get("cutout.inset")); // line 1 was rolled back
    }

    @Test
    public void anUnknownOpIsA400() throws Exception {
        JSONObject answer = handle("{\"op\":\"frobnicate\"}");
        assertEquals(400, answer.getInt("_statusCode"));
        assertEquals("'op' must be get, set, find, list, export or apply", answer.getString("message"));
    }

    @Test
    public void exportAnswersTheFileAsTextAndApplyingItBackChangesNothing() throws Exception {
        store.putInt("status_bar_cutout_margin", 12);
        store.putString("terminal_contrast_level", "harder");
        store.putString("night-mode", "true");
        String file = handle("{\"op\":\"export\"}").getString(ConfigCommand.TEXT);
        assertTrue(file, file.contains("cutout.inset = 12"));

        store.putInt("status_bar_cutout_margin", 9);
        store.putString("terminal_contrast_level", "softer");
        store.putString("night-mode", "false");
        JSONObject applied = handle(new JSONObject().put("op", "apply").put("text", file).toString());
        assertTrue(applied.toString(), applied.getBoolean("ok"));
        assertEquals("12", registry.get("cutout.inset"));
        assertEquals("harder", registry.get("terminal.contrast"));
        assertEquals(3, applied.getInt("changed"));
        assertEquals(Collections.singletonList(SettingRefresh.THEME), refreshed);
    }

    @Test
    public void applyWithOneBadLineChangesNothingAndNamesThatLine() throws Exception {
        String file = "# setup\ncutout.inset = 12\n\nterminal.contrast = harder\ncutout.inset = 400\n";
        JSONObject answer = handle(new JSONObject().put("op", "apply").put("text", file).toString());
        assertFalse(answer.getBoolean("ok"));
        assertEquals(400, answer.getInt("_statusCode"));
        assertEquals("invalid_file", answer.getString("error"));
        assertEquals("line 5: cutout.inset is 0–24", answer.getString("message"));
        assertEquals("4", registry.get("cutout.inset"));
        assertEquals("default", registry.get("terminal.contrast"));
        assertTrue(refreshed.isEmpty());
        assertEquals(400, handle("{\"op\":\"apply\"}").getInt("_statusCode"));
    }
}
