package com.termux.app.state;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.controlbar.dock.DockLayoutStore;
import com.termux.app.settings.LauncherSettings;
import com.termux.app.settings.LauncherSettingsAdapters;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.Callable;

/** The launcher's own stores, read and put back: every setting there is, the Dock, the layouts and the user's files. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class SetupStoresTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private final Context app = ApplicationProvider.getApplicationContext();
    private File home;
    private SetupStores stores;

    @Before
    public void setUp() throws IOException {
        home = folder.newFolder("home");
        stores = new SetupStores(app, new KeptFiles(new File(folder.getRoot(), "kept")), home, new com.termux.app.settings.LayoutSettingsAdapter.Main() {
            @Override public <T> T call(Callable<T> work) throws Exception {
                return work.call();
            }
        });
        // What a first start writes is written.
        stores.read(false);
    }

    private SharedPreferences prefs() {
        return app.getSharedPreferences(TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION, Context.MODE_PRIVATE);
    }

    private SettingsRegistry registry() {
        return LauncherSettings.registry(app, LauncherSettingsAdapters::forDevice);
    }

    private Map<String, String> read() {
        Map<String, String> read = new TreeMap<>();
        for (SettingsRegistry.Entry each : registry().list()) read.put(each.declaration.id, each.value);
        return read;
    }

    /** Whatever an agent may set by command is found between the two looks, and reads as before once it is put back. */
    @Test
    public void everySettingGoesBack() {
        List<String> unseen = new ArrayList<>(), notBack = new ArrayList<>(), unwritten = new ArrayList<>();
        for (SettingsRegistry.Entry entry : registry().list()) {
            SettingDeclaration each = entry.declaration;
            Map<String, String> was = read();
            Setup before = stores.read(false).setup;
            if (!write(each)) {
                // termux.properties has its one place on a phone, and no folder for it here.
                if (each.store != SettingDeclaration.Store.PROPERTIES) unwritten.add(each.id);
                continue;
            }
            Setup after = stores.read(false).setup;
            Map<String, Setup.Change> changes = before.to(after);
            if (changes.isEmpty()) {
                unseen.add(each.id);
                continue;
            }
            if (!stores.write(after.back(changes).writes).isEmpty() || !was.equals(read()) || !before.to(stores.read(false).setup).isEmpty()) notBack.add(each.id);
        }
        unseen.removeIf(id -> id.startsWith("assistant."));
        assertEquals("changed, and no state holds it", Collections.emptyList(), unseen);
        assertEquals("not as it was", Collections.emptyList(), notBack);
        assertEquals("could not be written here, so this test says nothing about them", Arrays.asList("terminal.core", "linux.display_server"), unwritten);
    }

    /** All of them at once, as an agent that makes the launcher over does. */
    @Test
    public void allSettingsGoBackTogether() {
        Map<String, String> was = read();
        Setup before = stores.read(false).setup;
        for (SettingsRegistry.Entry entry : registry().list()) {
            if (!entry.declaration.id.startsWith("assistant.")) write(entry.declaration);
        }
        Setup after = stores.read(false).setup;
        Map<String, Setup.Change> changes = before.to(after);
        assertTrue(changes.size() > 60);
        assertEquals(Collections.emptySet(), stores.write(after.back(changes).writes));
        assertEquals(Collections.emptyMap(), before.to(stores.read(false).setup));
        Map<String, String> now = read();
        now.entrySet().removeIf(each -> each.getValue().equals(was.get(each.getKey())));
        assertEquals("reads otherwise than before", Collections.emptyMap(), now);
    }

    private boolean write(SettingDeclaration each) {
        List<String> values = new ArrayList<>(each.choices);
        values.addAll(Arrays.asList("true", "false", String.valueOf(each.max), String.valueOf(each.min)));
        values.addAll(Arrays.asList("off", "search", "typing", "ctrl+shift", "s", "l", "0.8", "1.2"));
        for (String value : values) {
            SettingsRegistry.Outcome outcome = registry().set(each.id, value);
            if (outcome.refusal() == null && outcome.change().changed()) return true;
        }
        return false;
    }

    /** What the Assistant may do, and what programs may, is the user's alone. */
    @Test
    public void whatIsTheUsersAloneIsInNoState() {
        for (String key : Arrays.asList("assistant_agent_mode", "launcherctl_root_reboot_enabled", "terminal_osc52_clipboard_read_enabled",
                TERMUX_APP.KEY_WALLPAPER_MOTION, TERMUX_APP.KEY_APP_LAUNCHER_PINNED_ITEMS_V2)) {
            assertFalse(key, SetupStores.carries(key));
        }
        for (String key : Arrays.asList(TERMUX_APP.KEY_WALLPAPER_PARALLAX, TERMUX_APP.KEY_WALLPAPER_BACKDROP_DIM)) {
            assertTrue(key, SetupStores.carries(key));
        }
        prefs().edit().putString("assistant_agent_mode", "ask").commit();
        assertEquals("a state that was edited loosens nothing", Collections.singleton("main/assistant_agent_mode"),
            stores.write(Collections.singletonMap("main/assistant_agent_mode", "{\"t\":\"string\",\"v\":\"never\"}")));
        assertEquals("ask", prefs().getString("assistant_agent_mode", null));
    }

    @Test
    public void filesGoBack_intoTheFileALinkLeadsTo() throws IOException {
        File colours = file(".termux/colors.properties", "background=#000000\n");
        File dotfiles = new File(folder.newFolder("dotfiles"), "trmx.conf");
        Files.write(dotfiles.toPath(), "theme.mode = dark\n".getBytes(StandardCharsets.UTF_8));
        File conf = new File(home, ".config/terl/terl.conf");
        Files.createDirectories(conf.getParentFile().toPath());
        Files.createSymbolicLink(conf.toPath(), dotfiles.toPath());
        Setup before = stores.read(false).setup;
        file(".termux/colors.properties", "background=#FFFFFF\n");
        file(".termux/fonts.d/90-mine.conf", "font_size 12\n");
        file("notes.txt", "not the launcher's");
        Files.write(dotfiles.toPath(), "theme.mode = light\n".getBytes(StandardCharsets.UTF_8));
        Setup after = stores.read(false).setup;
        Map<String, Setup.Change> changes = before.to(after);
        assertEquals(new TreeSet<>(Arrays.asList("file/.termux/colors.properties", "file/.termux/fonts.d/90-mine.conf", "file/.config/terl/terl.conf")), changes.keySet());
        assertEquals(Collections.emptySet(), stores.write(after.back(changes).writes));
        assertEquals("background=#000000\n", text(colours));
        assertFalse(new File(home, ".termux/fonts.d/90-mine.conf").exists());
        assertTrue(Files.isSymbolicLink(conf.toPath()));
        assertEquals("theme.mode = dark\n", text(dotfiles));
        assertEquals("nothing is left beside it", 1, dotfiles.getParentFile().list().length);
        assertEquals("only where the launcher reads", Collections.singleton("file/../evil"),
            stores.write(Collections.singletonMap("file/../evil", changes.get("file/.termux/colors.properties").before)));
    }

    /** One layout of the Dock that does not read any more is said, and the others go back. */
    @Test
    public void aDockLayoutThatCannotGoBackLeavesTheOthersTheirs() {
        DockLayoutStore dock = DockLayoutStore.shared(app);
        Map<String, String> lines = new TreeMap<>(dock.storedLines());
        Map<String, String> writes = new TreeMap<>();
        writes.put("dock/home", "bar.home.row.1 = (((\n");
        writes.put("dock/terminal", null);
        assertEquals(Collections.singleton("dock/home"), stores.write(writes));
        assertEquals(lines, new TreeMap<>(dock.storedLines()));
    }

    private File file(String path, String text) throws IOException {
        File file = new File(home, path);
        Files.createDirectories(file.getParentFile().toPath());
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    private static String text(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }
}
