package com.termux.app.fragments.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceManager;
import androidx.preference.PreferenceScreen;

import com.termux.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/**
 * SettingsTree is the one table behind deep links, saved stacks, search and motion. Every screen it
 * names must exist, every old page name any caller or older build may send must resolve to one of
 * them, and every moved row must be found on the page its old link is sent to.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class SettingsTreeTest {

    private static final String PAGES = "com.termux.app.fragments.settings.termux.";

    /**
     * Every page an Intent has named (TermuxActivity, the palette, widgets, services, the
     * Appearance editor, the display window) or a pre-restructure Back stack can hold.
     */
    private static final String[] OLD_TARGETS = {
        "TermuxStylePreferencesFragment", "LauncherPreferencesFragment", "LauncherDockPreferencesFragment",
        "LauncherSearchPreferencesFragment", "LauncherLockPreferencesFragment", "AppDrawerPreferencesFragment",
        "StatusBarPreferencesFragment", "NotificationsPreferencesFragment", "TerminalPreferencesFragment",
        "TerminalStatusPreferencesFragment", "KeyboardPreferencesFragment", "KeyboardLayoutPreferencesFragment",
        "KeyboardSizePreferencesFragment", "KeyboardTypingPreferencesFragment", "KeyboardVoicePreferencesFragment",
        "KeyboardHardwarePreferencesFragment", "KeyboardColorSchemeFragment",
        "X11DisplayPreferencesFragment", "X11DisplayInputPreferencesFragment",
        "X11DisplayResolutionPreferencesFragment", "X11DisplayLinuxAppsPreferencesFragment",
        "X11DisplayStartupPreferencesFragment", "X11DisplayTroubleshootingPreferencesFragment",
        "GuiAppsSetupPreferencesFragment", "TaiPreferencesFragment", "TaiModelCentreFragment",
        "AppBehaviorPreferencesFragment", "BackupRestorePreferencesFragment",
        "ServicesPermissionsPreferencesFragment", "PrivilegedAccessPreferencesFragment",
        "AdvancedDiagnosticsPreferencesFragment", "TermuxFontsPreferencesFragment",
        "NotificationHistoryFragment", "SpeechModelPreferencesFragment", "DebuggingPreferencesFragment",
    };

    @Test
    public void everyScreenExistsAndIsASettingsFragment() throws Exception {
        for (SettingsTree.Screen screen : SettingsTree.screens()) {
            // The Appearance door is a name only: its row opens the editor, no page is built.
            if (screen.door) continue;
            Class<?> type = Class.forName(screen.className);
            assertTrue(screen.className, Fragment.class.isAssignableFrom(type));
            assertTrue(screen.className, screen.className.startsWith("com.termux.app.fragments.settings."));
            if (screen.parent != null) assertNotNull(SettingsTree.find(screen.parent));
        }
    }

    @Test
    public void everyOldTargetResolvesToAScreenOfTheTree() throws Exception {
        for (String old : OLD_TARGETS) {
            String now = SettingsTree.redirect(PAGES + old, null);
            assertNotNull(old + " -> " + now, SettingsTree.find(now));
            if (!SettingsTree.find(now).door) Class.forName(now);
        }
    }

    @Test
    public void everySectionHasOnePage() {
        for (SettingsTree.Section section : SettingsTree.Section.values()) {
            SettingsTree.Screen page = SettingsTree.sectionPage(section);
            assertTrue(page.isSectionPage());
            assertEquals(1, SettingsTree.path(page.className).size());
        }
    }

    /** Old page, row key, and the row's key must be on the page the link is sent to. */
    private static final String[][] MOVED_ROWS = {
        {"TermuxStylePreferencesFragment", "terminal_fonts"},
        {"TaiPreferencesFragment", "tai_delete_all_chats"},
        {"TaiPreferencesFragment", "tai_benchmark"},
        {"TaiPreferencesFragment", "tai_local_api"},
        {"TaiPreferencesFragment", "assistant_ask_before"},
        {"TaiRemotePreferencesFragment", "tai_remote_notifications"},
        {"TermuxStylePreferencesFragment", "theme_templates_enabled"},
        {"HomePreferencesFragment", "app_launcher_home_icon_scale"},
        {"HomePreferencesFragment", "app_launcher_home_page_indicator"},
        {"StatusBarPreferencesFragment", "status_widget_weather_fahrenheit"},
        {"TerminalTextPreferencesFragment", "terminal_screen_events"},
        {"TerminalWindowsPreferencesFragment", "pane_dwindle_default"},
        {"TermuxFontsPreferencesFragment", "fonts_size"},
        {"KeyboardPreferencesFragment", "in_app_keyboard_floating_width"},
        {"TermuxStylePreferencesFragment", "customize_keyboard_surface"},
        {"TermuxStylePreferencesFragment", "in_app_keyboard_color_scheme_editor"},
        {"TermuxStylePreferencesFragment", "wallpaper_parallax"},
        {"LauncherPreferencesFragment", "app_launcher_home_palette_gesture"},
        {"LauncherPreferencesFragment", "app_launcher_widget_pane_enabled"},
        {"LauncherPreferencesFragment", "app_launcher_builtin_widget_style"},
        {"LauncherPreferencesFragment", "app_launcher_set_home"},
        {"LauncherPreferencesFragment", "app_launcher_help"},
        {"GeneralPreferencesFragment", "app_launcher_help"},
        {"TerminalTextPreferencesFragment", "fullscreen"},
        {"LauncherPreferencesFragment", "app_haptics_enabled"},
        {"LauncherDockPreferencesFragment", "app_launcher_default_buttons"},
        {"LauncherPreferencesFragment", "app_launcher_input_char"},
        {"LauncherPreferencesFragment", "app_launcher_quick_reply_swipe"},
        {"LauncherPreferencesFragment", "app_launcher_sub_lock"},
        {"TerminalWindowsPreferencesFragment", "terminal_body_swipe"},
        {"TerminalPreferencesFragment", "split_pane_controls"},
        {"TerminalPreferencesFragment", "pane_agent_api"},
        {"TerminalPreferencesFragment", "fullscreen"},
        {"TerminalPreferencesFragment", "terminal_retro_effect"},
        {"TerminalPreferencesFragment", "terminal_osc52_clipboard_read_enabled"},
        {"TerminalPreferencesFragment", "terminal_margin_adjustment"},
        {"TerminalStatusPreferencesFragment", "status_widget_cpu"},
        {"TerminalStatusPreferencesFragment", "status_widget_gpu"},
        {"TerminalStatusPreferencesFragment", "status_widget_font_toggle"},
        {"KeyboardPreferencesFragment", "in_app_keyboard_haptics_enabled"},
        {"KeyboardPreferencesFragment", "keyboard_voice_language"},
        {"KeyboardPreferencesFragment", "keyboard_voice_polish"},
        {"KeyboardVoicePreferencesFragment", "keyboard_voice_polish_level"},
        {"KeyboardPreferencesFragment", "keyboard_voice_pause_ms"},
        {"KeyboardVoicePreferencesFragment", "keyboard_voice_mic_sensitivity"},
        {"KeyboardVoicePreferencesFragment", "keyboard_voice_silence_timeout_ms"},
        {"SpeechModelPreferencesFragment", "speech_output_voice"},
        {"SpeechModelPreferencesFragment", "speech_model_idle_unload"},
        {"SpeechModelPreferencesFragment", "speech_model_accelerator"},
        {"X11DisplayPreferencesFragment", "x11_drawer_apps"},
        {"X11DisplayLinuxAppsPreferencesFragment", "x11_window_manager"},
        {"X11DisplayPreferencesFragment", "displayScale"},
        {"NotificationsPreferencesFragment", "app_launcher_notification_access"},
    };

    @Test
    public void everyMovedRowIsOnThePageItsOldLinkOpens() {
        Context context = RuntimeEnvironment.getApplication();
        for (String[] moved : MOVED_ROWS) {
            String page = SettingsTree.redirect(PAGES + moved[0], moved[1]);
            SettingsTree.Screen screen = SettingsTree.find(page);
            assertNotNull(page, screen);
            PreferenceScreen inflated = new PreferenceManager(context)
                .inflateFromResource(context, screen.xmlRes, null);
            assertNotNull(moved[0] + "#" + moved[1] + " -> " + page, inflated.findPreference(moved[1]));
        }
    }

    /** Battery & performance is a section of Trmx's System page now, however an old link names it. */
    @Test
    public void linksToBatteryAndPerformanceOpenSystem() throws Exception {
        String system = com.termux.app.fragments.settings.trmx.TrmxSettingsGroupFragment.className(
            com.termux.app.fragments.settings.trmx.TrmxSettingsTree.Group.SYSTEM);
        assertEquals(system, SettingsTree.redirect(PAGES + "PerformancePreferencesFragment", null));
        assertEquals(system, SettingsTree.redirect(PAGES + "PerformancePreferencesFragment", "live_blur"));
        assertEquals(system, SettingsTree.redirect(PAGES + "GeneralPreferencesFragment", "low_memory_preset"));
        assertEquals(system, SettingsTree.redirect(PAGES + "TerminalStatusPreferencesFragment", "lazy_mode"));
    }

    /** The 10-24 filing (spec §4): the sections in root order, Appearance a door, the lock under Home. */
    @Test
    public void theSectionsFollowTheRefiledRoot() {
        assertTrue(SettingsTree.sectionPage(SettingsTree.Section.APPEARANCE).door);
        assertEquals(PAGES + "X11DisplayPreferencesFragment",
            SettingsTree.sectionPage(SettingsTree.Section.LINUX_APPS).className);
        assertEquals(PAGES + "HomePreferencesFragment",
            SettingsTree.find(PAGES + "LauncherLockPreferencesFragment").parent);
        assertEquals(PAGES + "AdvancedDiagnosticsPreferencesFragment",
            SettingsTree.redirect("com.termux.app.fragments.settings.termux_api.DebuggingPreferencesFragment", null));
        for (SettingsTree.Screen screen : SettingsTree.screens()) {
            if (screen.door) assertTrue("only a section is a door", screen.isSectionPage());
        }
    }

    @Test
    public void startInStandsBesideUseAsOnGeneral() {
        assertEquals(PAGES + "GeneralPreferencesFragment",
            SettingsTree.redirect(SettingsTree.ROOT, "app_launcher_start_in"));
        assertEquals("a link to Start in on Home finds it on General",
            PAGES + "GeneralPreferencesFragment",
            SettingsTree.redirect(PAGES + "HomePreferencesFragment", "app_launcher_start_in"));
        assertEquals(R.xml.home_preferences, SettingsTree.find(PAGES + "HomePreferencesFragment").xmlRes);
    }

    @Test
    public void soundRowsAreOnGeneralNotOnLinuxApps() {
        Context context = RuntimeEnvironment.getApplication();
        PreferenceScreen general = new PreferenceManager(context).inflateFromResource(context,
            SettingsTree.find(PAGES + "GeneralPreferencesFragment").xmlRes, null);
        PreferenceScreen linuxApps = new PreferenceManager(context).inflateFromResource(context,
            SettingsTree.find(PAGES + "X11DisplayPreferencesFragment").xmlRes, null);
        for (String key : new String[] {"launcher_sound", "launcher_media_controls", "launcher_sound_status"}) {
            assertNotNull(key + " on General", general.findPreference(key));
            assertEquals(key + " not on Linux apps", null, linuxApps.findPreference(key));
        }
    }
}
