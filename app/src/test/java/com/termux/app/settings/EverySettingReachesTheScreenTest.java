package com.termux.app.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import com.termux.app.TermuxActivity;
import com.termux.app.controlbar.dock.DockShippedLayouts;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.look.PrefsLookStore;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxLooks;
import com.termux.app.place.layout.LayoutStore;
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
 * reloads the whole styling must stand under {@link #RELOADS}, with its reason beside its declaration; and one that says
 * nothing need happen must stand under {@link #READ_WHEN_USED}. (Glass
 * refraction, Show in recents and the keyboard's sound, vibration and popup said so for months with nobody listening:
 * saved, and nothing changed until something else reloaded.)
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class EverySettingReachesTheScreenTest {
    /** Settings that a listener of their own follows: the class that has it, and how it knows the setting there. */
    private static final Map<String, Owner> OWN_LISTENERS = new LinkedHashMap<>();
    static {
        OWN_LISTENERS.put("bar\\.(home|assistant|terminal)\\..*", new Owner(TermuxActivity.class, "dockLayouts.addListener(mDockLayoutsListener)"));
        OWN_LISTENERS.put("bar\\.show_.*", new Owner(DockShippedLayouts.class, "BarReadingSwitches.isSwitchKey(key)"));
        OWN_LISTENERS.put("home\\.ai_page", new Owner(TermuxActivity.class, "KEY_TRMX_AI_PAGE.equals(key)"));
        OWN_LISTENERS.put("home\\.start_in", new Owner(TermuxActivity.class, "KEY_LAUNCHER_START_IN.equals(key)"));
        OWN_LISTENERS.put("home\\.use_as", new Owner(TermuxActivity.class, "KEY_USE_AS.equals(key)"));
        OWN_LISTENERS.put("home\\.monochrome_icons", new Owner(LauncherAppDataProvider.class, "KEY_APP_LAUNCHER_BW_ICONS.equals(key)"));
        OWN_LISTENERS.put("keyboard\\.layout", new Owner(KeyboardLayoutSetting.class, "TrmxKeyboardLayout.KEY.equals(key)"));
        OWN_LISTENERS.put("keys\\.leader", new Owner(LeaderSetting.class, "LEADER_KEY.equals(key)"));
        OWN_LISTENERS.put("keys\\.leader_chord", new Owner(LeaderSetting.class, "LeaderChordSettingAdapter.KEY.equals(key)"));
        OWN_LISTENERS.put("linux\\.display_server", new Owner(LinuxAppsMissingOffer.class, ".KEY_LINUX_DISPLAY_BACKEND.equals(key)"));
        OWN_LISTENERS.put("sound\\.enabled", new Owner(LauncherSound.class, "KEY_LAUNCHER_SOUND.equals(key)"));
        OWN_LISTENERS.put("sound\\.media_controls", new Owner(LauncherSound.class, "KEY_LAUNCHER_MEDIA_CONTROLS.equals(key)"));
    }

    /** Settings that reload the whole styling on purpose; each says why beside its declaration. */
    private static final List<String> RELOADS = Arrays.asList("battery.effects", "dock.style",
        "glass.live_blur", "keyboard.input_method", "terminal.bell", "terminal.colours", "terminal.scrollback",
        "theme.mode", "windows.corners", "windows.gap");

    /**
     * Settings nothing on screen has to follow: each is read as a motion starts, a terminal, a Linux app or a sheet opens,
     * the bell rings, or a chat goes on; or by nobody any more. What holds a copy of one belongs above instead.
     */
    private static final List<String> READ_WHEN_USED = Arrays.asList("assistant.ask_before", "assistant.context_window",
        "assistant.summarise_at", "assistant.summarise_long_chats", "assistant.temperature",
        "assistant.thinking", "drawer.open_only_match", "drawer.search_on_open", "home.folders", "home.quick_reply_swipe",
        "linux.one_at_a_time", "look.status.blur", "look.status.opacity", "motion.animation_speed", "notifications.badge_style", "search.glance", "status.battery",
        "status.clock_am_pm", "status.media", "status.weather", "terminal.core", "terminal.screen_events");

    private static final class Owner {
        final Class<?> type;
        final String hears;

        Owner(Class<?> type, String hears) {
            this.type = type;
            this.hears = hears;
        }
    }

    private final Context app = ApplicationProvider.getApplicationContext();
    private final ArrayDeque<Runnable> later = new ArrayDeque<>();
    private final EnumSet<Part> parts = EnumSet.noneOf(Part.class);
    /** Whether the Look's store or the layouts' told its listeners, among them the launcher's screen. */
    private boolean told;

    private SettingsRegistry registry() {
        return LauncherSettings.registry(app, context -> LauncherSettingsAdapters.forDevice(context));
    }

    @Test
    public void everySettingLeftToAListenerIsFollowed() {
        SettingsRegistry registry = registry();
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(app, false);
        ScreenRefresh screen = new ScreenRefresh(preferences.getSharedPreferences(), later::add, parts::add);
        StoredTrmxLookStore look = new StoredTrmxLookStore(new PrefsLookStore(preferences.getSharedPreferences()),
            Collections.singletonList(TrmxLooks.shipped()), StoredTrmxLookStore.physicalOver(preferences));
        look.addListener(() -> told = true);
        LayoutStore.Listener layouts = now -> told = true;
        LayoutStore.shared(app).addListener(layouts);
        List<String> notWritten = new ArrayList<>();
        List<String> notFollowed = new ArrayList<>();
        List<String> followedTwice = new ArrayList<>();
        for (SettingsRegistry.Entry entry : registry.list()) {
            SettingDeclaration each = entry.declaration;
            if (each.refresh != SettingRefresh.LISTENER) continue;
            parts.clear();
            told = false;
            if (!write(registry, each)) notWritten.add(each.id);
            while (!later.isEmpty()) later.remove().run();
            parts.remove(Part.EDIT_CARD);
            boolean own = hasOwnListener(each.id);
            if (parts.isEmpty() && !told && !own) notFollowed.add(each.id);
            if (!parts.isEmpty() && own) followedTwice.add(each.id + " " + parts);
        }
        screen.close();
        LayoutStore.shared(app).removeListener(layouts);
        assertEquals("saved, and nothing on screen follows", Collections.emptyList(), notFollowed);
        assertEquals("have a part now, so they leave OWN_LISTENERS", Collections.emptyList(), followedTwice);
        assertEquals("could not be written here, so this test says nothing about them",
            Collections.singletonList("linux.display_server"), notWritten);
    }

    @Test
    public void aReloadOfTheWholeStylingIsOnPurpose() {
        assertEquals("give it a part of ScreenRefresh, or say beside its declaration why it reloads and name it here",
            new TreeSet<>(RELOADS), declared(SettingRefresh.RESTYLE, SettingRefresh.THEME));
    }

    @Test
    public void whatNothingFollowsIsReadWhenItIsUsed() {
        assertEquals("give it a part of ScreenRefresh; or, once you have seen that nothing on screen keeps its value, name it here",
            new TreeSet<>(READ_WHEN_USED), declared(SettingRefresh.NONE));
    }

    private TreeSet<String> declared(SettingRefresh... as) {
        TreeSet<String> ids = new TreeSet<>();
        for (SettingsRegistry.Entry entry : registry().list())
            if (Arrays.asList(as).contains(entry.declaration.refresh)) ids.add(entry.declaration.id);
        return ids;
    }

    @Test
    public void whoeverIsNamedAsAListenerHearsTheSetting() throws IOException {
        for (Map.Entry<String, Owner> each : OWN_LISTENERS.entrySet()) {
            Owner owner = each.getValue();
            Path source = Paths.get("src/main/java/" + owner.type.getName().replace('.', '/') + ".java");
            String java = new String(Files.readAllBytes(source), StandardCharsets.UTF_8);
            assertTrue(owner.type + " registers no listener", java.contains("registerOnSharedPreferenceChangeListener("));
            assertTrue(owner.type + " no longer hears " + each.getKey(), java.contains(owner.hears));
        }
    }

    /** The screen is among the listeners of the two stores that tell of their own changes. */
    @Test
    public void theScreenHearsTheLookAndTheLayouts() throws IOException {
        String screen = new String(Files.readAllBytes(Paths.get("src/main/java/com/termux/app/TermuxActivity.java")),
            StandardCharsets.UTF_8);
        assertTrue(screen.contains("mTrmxLooks.addListener("));
        assertTrue(screen.contains("LayoutStore.shared(this).addListener(mLayoutsListener)"));
    }

    private static boolean hasOwnListener(@NonNull String id) {
        for (String each : OWN_LISTENERS.keySet()) if (id.matches(each)) return true;
        return false;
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
