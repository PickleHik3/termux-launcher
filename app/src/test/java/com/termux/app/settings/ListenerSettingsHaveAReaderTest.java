package com.termux.app.settings;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.fragments.settings.trmx.TrmxSettingsTree;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingDeclarations;
import com.termux.shared.termux.settings.registry.SettingRefresh;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * No setting may outlive what it controls. Each row of Settings is read by the launcher itself, so
 * removing the last reader of one turns this red until its row goes too.
 *
 * <p>The applier refreshes nothing for a setting that declares {@link SettingRefresh#LISTENER} or
 * {@link SettingRefresh#NONE}, so somebody else must read it. The check is a source scan: the stored key, or its
 * declaration's, must appear in a launcher or preferences source outside the registry and the
 * Settings rows, the reader that picks the value up. That a listener is there for the first kind is
 * {@link EverySettingReachesTheScreenTest}'s.
 */
public class ListenerSettingsHaveAReaderTest {

    /** Switches of the old status bar and the old menu: their ids stay for a settings file that names one. */
    private static final Set<String> READ_BY_NOBODY = new HashSet<>(Arrays.asList("status.battery", "status.media",
        "status.weather", "notifications.badge_style", "home.quick_reply_swipe"));

    @Test
    public void everySettingTheApplierLeavesAloneIsReadByTheLauncher() throws IOException {
        List<String> texts = new ArrayList<>();
        for (Path source : sources()) texts.add(read(source));
        Map<String, String> names = declarationNames();
        List<String> problems = new ArrayList<>();
        for (SettingDeclaration declaration : SettingDeclarations.ALL) {
            if (declaration.refresh != SettingRefresh.LISTENER && declaration.refresh != SettingRefresh.NONE) continue;
            if (READ_BY_NOBODY.contains(declaration.id)) {
                assertFalse(declaration.id + " changes nothing, so nobody may offer it", declaration.mayOffer);
                continue;
            }
            boolean read = false;
            String byName = "SettingDeclarations." + names.get(declaration.id) + ".key";
            for (String text : texts) read |= text.contains("\"" + declaration.key + "\"") || text.contains(byName);
            if (!read) problems.add(declaration.id + " declares " + declaration.refresh + " but nothing reads "
                + declaration.key);
        }
        assertTrue(String.join("\n", problems), problems.isEmpty());
    }

    /**
     * Every launcher preference with a row in Settings is read outside Settings: by its key, its
     * constant, its declaration, or an accessor of the preferences that reads it. A constant or an
     * accessor nothing calls does not count, nor does a comment that names one. (Live windows while swiping kept its row, its constant
     * and its accessor for ten days after the code that read it was deleted.)
     */
    @Test
    public void everySettingWithARowIsReadOutsideSettings() throws IOException {
        String constants = "";
        String accessors = "";
        StringBuilder launcher = new StringBuilder();
        for (Path source : sources()) {
            String path = source.toString();
            String text = withoutComments(read(source));
            if (path.endsWith("/TermuxPreferenceConstants.java")) constants = text;
            else if (path.endsWith("/TermuxAppSharedPreferences.java")) accessors = text;
            else if (!path.contains("/upgrade/")) launcher.append(text).append('\n');
        }
        Set<String> words = words(launcher);
        Map<String, Set<String>> namesOfKey = new HashMap<>();
        Matcher constant = Pattern.compile("String (KEY_\\w+)\\s*=\\s*\"([^\"]+)\"").matcher(constants);
        while (constant.find())
            namesOfKey.computeIfAbsent(constant.group(2), key -> new HashSet<>()).add(constant.group(1));
        Map<String, Set<String>> wordsOfAccessor = new HashMap<>();
        Matcher accessor = Pattern.compile("\n    (?:public|private|static)[^;{=]*? (\\w+)\\([^;{]*\\{(.*?)\n    \\}",
            Pattern.DOTALL).matcher(accessors);
        while (accessor.find()) {
            if (!accessor.group(1).startsWith("set")) wordsOfAccessor
                .computeIfAbsent(accessor.group(1), name -> new HashSet<>()).addAll(words(accessor.group(2)));
        }

        Map<String, String> declarationNames = declarationNames();
        Set<String> shown = new HashSet<>(TrmxSettingsTree.settingIds());
        List<String> problems = new ArrayList<>();
        int checked = 0;
        for (SettingDeclaration declaration : SettingDeclarations.ALL) {
            if (!shown.contains(declaration.id)
                || declaration.store != SettingDeclaration.Store.APP_PREFERENCES) continue;
            checked++;
            Set<String> reads = new HashSet<>(namesOfKey.getOrDefault(declaration.key, new HashSet<>()));
            // An accessor may read through another one.
            boolean grew = true;
            while (grew) {
                grew = false;
                for (Map.Entry<String, Set<String>> each : wordsOfAccessor.entrySet()) {
                    if (reads.contains(each.getKey())) continue;
                    for (String word : each.getValue()) {
                        if (!reads.contains(word)) continue;
                        reads.add(each.getKey());
                        grew = true;
                        break;
                    }
                }
            }
            boolean read = launcher.indexOf("\"" + declaration.key + "\"") >= 0
                || words.contains(declarationNames.get(declaration.id));
            for (String word : reads) read |= words.contains(word);
            if (!read) problems.add(declaration.id + " has a row in Settings, but nothing outside Settings reads "
                + declaration.key);
        }
        assertTrue("no rows checked", checked > 0);
        assertTrue(String.join("\n", problems), problems.isEmpty());
    }

    /** Each setting's constant in {@link SettingDeclarations}, by its id. */
    private static Map<String, String> declarationNames() {
        Map<String, String> names = new HashMap<>();
        for (java.lang.reflect.Field field : SettingDeclarations.class.getFields()) {
            try {
                Object value = field.get(null);
                if (value instanceof SettingDeclaration) names.put(((SettingDeclaration) value).id, field.getName());
            } catch (IllegalAccessException e) {
                throw new AssertionError(e);
            }
        }
        return names;
    }

    /** {@code java} with its comments gone and its strings, which may hold "//", kept. */
    private static String withoutComments(String java) {
        return Pattern.compile("(\"(?:[^\"\\\\\n]|\\\\.)*+\"|'(?:[^'\\\\\n]|\\\\.)*+')|/\\*.*?\\*/|//[^\n]*",
            Pattern.DOTALL).matcher(java).replaceAll("$1");
    }

    private static Set<String> words(CharSequence text) {
        Set<String> words = new HashSet<>();
        Matcher word = Pattern.compile("\\w+").matcher(text);
        while (word.find()) words.add(word.group());
        return words;
    }

    private static String read(Path source) throws IOException {
        return new String(Files.readAllBytes(source), StandardCharsets.UTF_8);
    }

    /**
     * The launcher's and the preferences' sources, without the registry and the Settings rows, and without ScreenRefresh,
     * which says which part follows a setting and reads none.
     */
    private static List<Path> sources() throws IOException {
        List<Path> sources = new ArrayList<>();
        for (String root : new String[] {"src/main/java", "app/src/main/java",
                "../termux-shared/src/main/java", "termux-shared/src/main/java"}) {
            Path path = Paths.get(root);
            if (!Files.isDirectory(path)) continue;
            try (Stream<Path> walk = Files.walk(path)) {
                walk.filter(p -> p.toString().endsWith(".java")
                    && !p.toString().contains("/settings/registry/") && !p.endsWith("ScreenRefresh.java")
                    && !p.toString().contains("/fragments/settings/")).forEach(sources::add);
            }
        }
        assertTrue("no sources found from " + Paths.get("").toAbsolutePath(), !sources.isEmpty());
        return sources;
    }
}
