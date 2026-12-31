package com.termux.shared.termux.settings.registry;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * What a change by hand takes with it goes through the registry's one {@link SettingsRegistry#set}, so
 * every door does the same; {@link SettingsRegistry#setAlone}, a settings file and a reset write only
 * what they say.
 */
public class SettingByHandTest {

    private static final String REFRACTION = SettingDeclarations.GLASS_REFRACTION.id;
    private static final String IDLE = SettingDeclarations.REDUCE_IDLE.id;
    private static final String CONTRAST = "terminal.contrast";
    /** One that reloads the styling, of the tests' own: which of the launcher's do changes. */
    private static final String RELOADED = "test.reloaded";

    private final InMemorySettingStore store = new InMemorySettingStore();
    private final List<String> saving = new ArrayList<>();
    /** Refraction on puts Reduce idle activity off, the contrast back and the reloaded one at 5. */
    private final SettingsRegistry registry = new SettingsRegistry(which -> store, declarations(),
        Collections.emptyList(), (declaration, value) -> value.equals("softer")
            ? new SettingsRegistry.Refusal("not here", null) : null, new SettingsRegistry.ByHand() {
        @Nullable @Override
        public Map<String, String> along(@NonNull SettingDeclaration declaration, @NonNull String value) {
            if (!declaration.id.equals(REFRACTION)) return null;
            if (!value.equals("true")) return Collections.emptyMap();
            Map<String, String> along = new java.util.LinkedHashMap<>();
            along.put(CONTRAST, "default");
            along.put(IDLE, "false");
            along.put(RELOADED, "5");
            return along;
        }

        @Override
        public void saving(@NonNull SettingDeclaration declaration, @NonNull String value) {
            saving.add(declaration.id + "=" + value);
        }

        @NonNull @Override
        public String shown(@NonNull SettingDeclaration declaration, @NonNull String held) {
            return declaration.id.equals(REFRACTION) && store.getBoolean("lazy_mode", false) ? "false" : held;
        }

        @Nullable @Override
        public String missing(@NonNull SettingDeclaration declaration, @NonNull String value) {
            return declaration.id.equals(REFRACTION) && value.equals("true") ? "A wallpaper." : null;
        }
    });

    @NonNull
    private static List<SettingDeclaration> declarations() {
        List<SettingDeclaration> all = new ArrayList<>(SettingDeclarations.ALL);
        all.add(SettingDeclaration.integer(RELOADED, SettingDeclaration.Store.APP_PREFERENCES, "reloaded", 0, 10, 1, 5,
            SettingRefresh.RESTYLE));
        return all;
    }

    private void heldOff() {
        assertNull(registry.set(IDLE, "true").refusal());
        assertNull(registry.set(CONTRAST, "harder").refusal());
        saving.clear();
    }

    @Test
    public void setMovesWhatTheChangeNeedsAndTellsIt() {
        heldOff();
        assertEquals("true", registry.get(REFRACTION));
        assertEquals("false", registry.shown(REFRACTION));
        SettingsRegistry.Change change = registry.set(REFRACTION, " True ").change();
        assertNotNull(change);
        assertTrue("it held that value already", !change.changed());
        assertEquals("false", registry.get(IDLE));
        assertEquals("true", registry.shown(REFRACTION));
        assertEquals("[terminal.contrast harder>default, battery.reduce_idle true>false]", said(change.along));
        assertEquals("A wallpaper.", change.missing);
        assertEquals(Collections.singletonList(REFRACTION + "=true"), saving);
        // It shows that already: a row could not be flipped to it, so nothing else moves.
        assertNull(registry.set(CONTRAST, "harder").refusal());
        assertEquals("[]", said(registry.previewAlong(REFRACTION, "true")));
        assertEquals("[]", said(registry.set(REFRACTION, "true").change().along));
        assertEquals("harder", registry.get(CONTRAST));
        assertEquals(1, saving.size());
    }

    @Test
    public void thePreviewSaysTheSameAndWritesNothing() {
        heldOff();
        assertEquals("[terminal.contrast harder>default, battery.reduce_idle true>false]",
            said(registry.previewAlong(REFRACTION, "true")));
        assertEquals("[]", said(registry.previewAlong(REFRACTION, "false")));
        assertEquals("[]", said(registry.previewAlong(REFRACTION, "perhaps")));
        assertEquals("[]", said(registry.previewAlong("nope", "true")));
        assertEquals("true", registry.get(IDLE));
        assertTrue(saving.isEmpty());
    }

    @Test
    public void whatIsNoChangeByHandWritesOnlyWhatItSays() {
        heldOff();
        assertEquals("[]", said(registry.setAlone(REFRACTION, "true").change().along));
        assertNull(registry.set(REFRACTION, SettingsRegistry.DEFAULT).refusal());
        assertTrue(SettingsFile.apply("glass.refraction = false\nglass.refraction = true\n", registry).ok);
        assertEquals("true", registry.get(IDLE));
        assertEquals("harder", registry.get(CONTRAST));
        assertTrue(saving.isEmpty());
    }

    @Test
    public void aRefusedChangeMovesNothing() {
        heldOff();
        assertNotNull(registry.set(REFRACTION, "perhaps").refusal());
        assertNotNull(registry.set(CONTRAST, "softer").refusal());
        assertEquals("true", registry.get(IDLE));
        assertTrue(saving.isEmpty());
    }

    /** Neither Glass refraction nor Reduce idle activity asks for a refresh; what moved along does. */
    @Test
    public void theScreenIsRefreshedForWhatMovedAlong() {
        List<SettingRefresh> ran = new ArrayList<>();
        SettingsApplier applier = new SettingsApplier(new SettingsApplier.Host() {
            @Override public boolean isLauncherResumed() { return true; }

            @Override public void run(@NonNull SettingRefresh refresh) { ran.add(refresh); }
        });
        heldOff();
        assertNull(registry.set(RELOADED, "7").refusal());
        applier.apply(registry.set(REFRACTION, "true").change());
        assertEquals(Collections.singletonList(SettingRefresh.RESTYLE), ran);
    }

    @NonNull
    private static String said(@NonNull List<SettingsRegistry.Change> changes) {
        String[] out = new String[changes.size()];
        for (int i = 0; i < out.length; i++) {
            SettingsRegistry.Change each = changes.get(i);
            out[i] = each.id + " " + each.oldValue + ">" + each.newValue;
        }
        return Arrays.toString(out);
    }
}
