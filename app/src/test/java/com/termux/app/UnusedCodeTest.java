package com.termux.app;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Code that a change leaves unused goes in the same change: a class, method or field nothing in the
 * app reaches any more fails here. {@link CodeReach} follows the compiled app from what the manifest,
 * the resources and native code name, so code that only its own test calls counts as unused.
 *
 * <p>What was unused before this check stands in {@code unused-code.txt}, which only shrinks:
 * {@code scripts/contract-tests.sh --regenerate} takes out the lines that no longer hold and adds none.
 */
public class UnusedCodeTest {

    private static final String REGENERATE = "REGENERATE_UNUSED_CODE";
    private static final Pattern CLASS_NAME = Pattern.compile("com[./]termux[./][\\w./$]+");
    private static final Pattern MANIFEST_NAME = Pattern.compile("android:name=\"(\\.[\\w.$]+)\"");
    private static final Pattern QUOTED_CLASS = Pattern.compile("\"(com\\.termux\\.[\\w.$]+)\"");
    private static final Pattern NATIVE_METHOD = Pattern.compile("\\bnative\\s+[\\w.<>\\[\\]]+\\s+\\w+\\(");

    @Test public void nothingNewIsLeftUnused() throws IOException {
        CodeReach code = new CodeReach();
        addClasses(code);
        Set<String> made = new TreeSet<>();
        Set<String> whole = new TreeSet<>();
        entryPoints(made, whole);
        code.follow(made, whole);
        Set<String> ours = sources("src/main/java");
        ours.addAll(sources("src/" + com.termux.BuildConfig.FLAVOR + "/java"));
        Set<String> unused = code.unreached(ours);

        Path list = find("src/test/resources/unused-code.txt");
        List<String> lines = Files.readAllLines(list, StandardCharsets.UTF_8);
        if ("1".equals(System.getenv(REGENERATE))) {
            lines.removeIf(line -> !line.startsWith("#") && !unused.contains(line));
            Files.write(list, lines, StandardCharsets.UTF_8);
        }
        assertFalse("nothing in " + list + " is unused any more: this check follows too much, or the list is done",
            Collections.disjoint(unused, lines));
        unused.removeAll(new HashSet<>(lines));
        assertTrue(unused.size() + " unused:\n  " + String.join("\n  ", unused)
            + "\nNothing in the app reaches these any more. Delete them, and the tests that only watch them."
            + "\n- Needed by a test alone: @VisibleForTesting."
            + "\n- Reached in a way this check cannot see (native code, reflection), or a field that only keeps"
            + " something alive: @Keep on that member."
            + "\n- Unused before your change under another name (you renamed it, or its class came into use):"
            + " its new name goes in app/src/test/resources/unused-code.txt.", unused.isEmpty());
    }

    /** The app's compiled classes, a debug build's own and the generated ones (R, AIDL) among them. */
    private static void addClasses(CodeReach code) throws IOException {
        Path compiled = Paths.get(new File(TermuxActivity.class.getProtectionDomain().getCodeSource()
            .getLocation().getPath()).getPath());
        if (Files.isDirectory(compiled)) {
            addClasses(code, compiled);
        } else try (FileSystem jar = FileSystems.newFileSystem(compiled, (ClassLoader) null)) {
            addClasses(code, jar.getPath("/"));
        }
    }

    private static void addClasses(CodeReach code, Path root) throws IOException {
        List<Path> classes = files(root, ".class");
        for (Path file : classes) try (InputStream in = Files.newInputStream(file)) {
            code.add(in);
        }
        assertTrue("only " + classes.size() + " classes of the app in " + root, classes.size() > 1000);
    }

    /** The Java files under {@code path}, each by the name of its class. */
    private static Set<String> sources(String path) throws IOException {
        Path java = find(path);
        Set<String> names = new HashSet<>();
        for (Path file : files(java, ".java")) names.add(nameOf(java, file));
        return names;
    }

    private static String nameOf(Path java, Path file) {
        return java.relativize(file).toString().replaceAll("[/\\\\]", ".").replaceAll("\\.java$", "");
    }

    /**
     * Where the app is entered from outside its Java code.
     *
     * @param made  gets the classes the manifest, a resource or a string names
     * @param whole gets the source files native code reaches into, and a debug build's own: a bench
     *              there uses the app's code, and nothing uses the bench
     */
    private static void entryPoints(Set<String> made, Set<String> whole) throws IOException {
        String manifest = read(find("src/main/AndroidManifest.xml"));
        collect(MANIFEST_NAME, manifest, made, "com.termux");
        collect(CLASS_NAME, manifest, made, "");
        for (Path file : files(find("src/main/res"), ".xml")) collect(CLASS_NAME, read(file), made, "");
        for (String sources : new String[]{"src/main/jni", "../wayland-host"})
            for (String ending : new String[]{".c", ".cpp", ".h", ".rs"})
                for (Path file : files(find(sources), ending)) collect(CLASS_NAME, read(file), whole, "");
        Path java = find("src/main/java");
        for (Path file : files(java, ".java")) {
            String text = read(file);
            collect(QUOTED_CLASS, text, made, "");
            if (NATIVE_METHOD.matcher(text).find()) whole.add(nameOf(java, file));
        }
        whole.addAll(sources("src/debug/java"));
    }

    private static void collect(Pattern pattern, String text, Set<String> names, String before) {
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) names.add(before
            + matcher.group(matcher.groupCount()).replace('/', '.').replace('$', '.'));
    }

    private static String read(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }

    private static List<Path> files(Path root, String ending) throws IOException {
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(file -> file.toString().endsWith(ending)).collect(Collectors.toCollection(ArrayList::new));
        }
    }

    private static Path find(String path) {
        for (String base : new String[]{"", "app/"}) {
            Path found = Paths.get(base + path);
            if (Files.exists(found)) return found;
        }
        throw new AssertionError(path + " not found");
    }
}
