package com.termux.app.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.core.app.ApplicationProvider;

import com.termux.app.TermuxActivity;
import com.termux.app.controlbar.dock.DockShippedLayouts;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.look.PrefsLookStore;
import com.termux.app.settings.ScreenRefresh.Part;
import com.termux.app.sound.LauncherSound;
import com.termux.app.terminal.inappkeyboard.KeyboardLayoutSetting;
import com.termux.app.terminal.keybind.LeaderSetting;
import com.termux.app.x11.LinuxAppsMissingOffer;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingRefresh;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Writes every setting there is, as {@code launcherctl settings set} does, and asks who follows it. One that says a
 * listener refreshes it must reach a part of {@link ScreenRefresh}, or stand under {@link #OWN_LISTENERS}; one that
 * reloads the whole styling must stand under {@link #RELOADS}, with its reason beside its declaration. (Glass
 * refraction, Show in recents and the keyboard's sound, vibration and popup said so for months with nobody listening:
 * saved, and nothing changed until something else reloaded.)
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class EverySettingReachesTheScreenTest {
    /** Settings that a listener of their own follows, by the class that has it. */
    private static final Map<String, Class<?>> OWN_LISTENERS = new LinkedHashMap<>();
    static {
        OWN_LISTENERS.put("bar\\.(home|assistant|terminal)\\..*", TermuxActivity.class);
        OWN_LISTENERS.put("bar\\.show_.*", DockShippedLayouts.class);
        OWN_LISTENERS.put("home\\.(ai_page|start_in|use_as)", TermuxActivity.class);
        OWN_LISTENERS.put("home\\.monochrome_icons", LauncherAppDataProvider.class);
        OWN_LISTENERS.put("keyboard\\.layout", KeyboardLayoutSetting.class);
        OWN_LISTENERS.put("keys\\..*", LeaderSetting.class);
        OWN_LISTENERS.put("linux\\.display_server", LinuxAppsMissingOffer.class);
        OWN_LISTENERS.put("look(\\..*)?", PrefsLookStore.class);
        OWN_LISTENERS.put("sound\\..*", LauncherSound.class);
    }

    /** Settings that reload the whole styling on purpose; each says why beside its declaration. */
    private static final List<String> RELOADS = Arrays.asList("battery.effects", "dock.style",
        "glass.live_blur", "keyboard.input_method", "terminal.adaptive_legibility", "terminal.bell",
        "terminal.colours", "terminal.contrast", "terminal.scrollback", "theme.mode", "windows.corners", "windows.gap");

    private final Context app = ApplicationProvider.getApplicationContext();
    private final ArrayDeque<Runnable> later = new ArrayDeque<>();
    private final EnumSet<Part> parts = EnumSet.noneOf(Part.class);
    private int redressed;

    private SettingsRegistry registry() {
        return LauncherSettings.registry(app, context -> LauncherSettingsAdapters.forDevice(context, () -> redressed++));
    }

    @Test
    public void everySettingLeftToAListenerIsFollowed() {
        SettingsRegistry registry = registry();
        ScreenRefresh screen = new ScreenRefresh(TermuxAppSharedPreferences.build(app, false).getSharedPreferences(),
            later::add, parts::add);
        List<String> notWritten = new ArrayList<>();
        List<String> notFollowed = new ArrayList<>();
        List<String> followedTwice = new ArrayList<>();
        for (SettingsRegistry.Entry entry : registry.list()) {
            SettingDeclaration each = entry.declaration;
            if (each.refresh != SettingRefresh.LISTENER) continue;
            parts.clear();
            redressed = 0;
            if (!write(registry, each)) notWritten.add(each.id);
            while (!later.isEmpty()) later.remove().run();
            parts.remove(Part.EDIT_CARD);
            boolean own = ownListener(each.id) != null;
            if (parts.isEmpty() && redressed == 0 && !own) notFollowed.add(each.id);
            if (!parts.isEmpty() && own && !each.id.startsWith("look.")) followedTwice.add(each.id + " " + parts);
        }
        screen.close();
        assertEquals("saved, and nothing on screen follows", Collections.emptyList(), notFollowed);
        assertEquals("have a part now, so they leave OWN_LISTENERS", Collections.emptyList(), followedTwice);
        assertEquals("could not be written here, so this test says nothing about them",
            Collections.singletonList("linux.display_server"), notWritten);
    }

    @Test
    public void aReloadOfTheWholeStylingIsOnPurpose() {
        TreeSet<String> reloads = new TreeSet<>();
        for (SettingsRegistry.Entry entry : registry().list()) {
            SettingRefresh refresh = entry.declaration.refresh;
            if (refresh == SettingRefresh.RESTYLE || refresh == SettingRefresh.THEME) reloads.add(entry.declaration.id);
        }
        assertEquals("give it a part of ScreenRefresh, or say beside its declaration why it reloads and name it here",
            new TreeSet<>(RELOADS), reloads);
    }

    @Test
    public void whoeverIsNamedAsAListenerRegistersOne() throws IOException {
        for (Class<?> owner : OWN_LISTENERS.values()) {
            Path source = Paths.get("src/main/java/" + owner.getName().replace('.', '/') + ".java");
            String java = new String(Files.readAllBytes(source), StandardCharsets.UTF_8);
            assertTrue(owner + " registers no listener", java.contains("registerOnSharedPreferenceChangeListener("));
        }
    }

    @Nullable
    private static Class<?> ownListener(@NonNull String id) {
        for (Map.Entry<String, Class<?>> each : OWN_LISTENERS.entrySet()) if (id.matches(each.getKey())) return each.getValue();
        return null;
    }

    /** Whether another value than the one it holds was saved. */
    private static boolean write(@NonNull SettingsRegistry registry, @NonNull SettingDeclaration each) {
        List<String> values = new ArrayList<>(each.choices);
        values.addAll(Arrays.asList("true", "false", String.valueOf(each.max), String.valueOf(each.min)));
        // What only an adapter can judge: a Dock row and when it shows, a leader of one's own, the layout's sizes.
        values.addAll(Arrays.asList("off", "search", "typing", "ctrl+shift", "s", "l", "0.8", "1.2"));
        for (String value : values) {
            SettingsRegistry.Outcome outcome = registry.set(each.id, value);
            if (outcome.refusal() == null && outcome.change().changed()) return true;
        }
        return false;
    }
}
