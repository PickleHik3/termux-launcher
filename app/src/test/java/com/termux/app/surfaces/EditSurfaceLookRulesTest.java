package com.termux.app.surfaces;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Every edit surface gets its background from {@link EditSurfaceLook}: under {@code editmode/},
 * {@code controlbar/dock/editor/}, {@code launcher/widget/WidgetEdit*} and
 * {@code WidgetPickerSheetView}, a {@code setBackground} / {@code setBackgroundColor} must take its
 * drawable or colour from the helper (or clear it with null), and no file builds its own
 * {@code GradientDrawable} or {@code ColorDrawable} or reads {@code EditorSheetFill}. What must
 * stay is on {@link #ALLOWED} with the reason; the list may only shrink (a stale count fails too).
 */
public class EditSurfaceLookRulesTest {

    /** Sites that stay: path (under com/termux) to the exact count of offending sites. */
    static final Map<String, Integer> ALLOWED = new TreeMap<>();
    static {
        // The glyph button's round face and badge take colours handed in by their owner (from the
        // theme's roles): a glyph, not a surface.
        ALLOWED.put("app/editmode/EditGlyphButton.java", 4);
        // A colour swatch's dot: its fill is the data (the colour it shows).
        // The carried Dock item's ghost: its fill is the item's own picture, not a surface.
        ALLOWED.put("app/editmode/EditModeController.java", 3);
        // The slider row's marker: the dot's fill is the data and its box takes the touch ripple.
        ALLOWED.put("app/editmode/EditSliderRow.java", 2);
        // The cards' rows: each in its capsule, the Settings pages' group fill from the theme.
        ALLOWED.put("app/editmode/RowCapsules.java", 1);
        // The Dock editor's glyph button takes the theme's borderless ripple (interaction only),
        // resolved inline from the attribute.
        ALLOWED.put("app/controlbar/dock/editor/DockEditorLook.java", 1);
        // A card's row that acts takes the theme's ripple (interaction only), resolved from the attribute.
        ALLOWED.put("app/controlbar/dock/editor/DockThingCards.java", 1);
        // The picker's rows show keyboard focus with a wash: a state of the row, not a surface.
        ALLOWED.put("app/launcher/widget/WidgetPickerAdapter.java", 2);
    }

    private static final Pattern BACKGROUND = Pattern.compile(
        "(?<![\\w$])setBackground(Color|Resource|Drawable)?\\s*\\(");
    /** A resource background that is only a touch ripple (EditModeController.selectableBorderless). */
    private static final String RIPPLE_ONLY = "selectableBorderless(";
    private static final Pattern OWN_FILL = Pattern.compile(
        "\\bnew\\s+(android\\.graphics\\.drawable\\.)?(GradientDrawable|ColorDrawable)\\s*\\("
            + "|\\bEditorSheetFill\\b");

    @Test
    public void everyEditSurfaceTakesItsBackgroundFromTheHelper() throws IOException {
        Map<String, String> sources = new TreeMap<>();
        Path root = root();
        for (Path file : scanned(root)) {
            sources.put(root.relativize(file).toString(), new String(Files.readAllBytes(file), java.nio.charset.StandardCharsets.UTF_8));
        }
        assertTrue(sources.keySet().toString(), sources.size() >= 15);
        List<String> problems = offenders(sources);
        assertEquals(problems.toString(), new ArrayList<String>(), problems);
    }

    @Test
    public void rejectsResourceBackedPanel() {
        Map<String, String> bad = new TreeMap<>();
        bad.put("app/editmode/X.java",
            "class X { void f(View v) { v.setBackgroundResource(R.drawable.panel); } }");
        assertEquals(1, offenders(bad).size());
        bad.put("app/editmode/X.java",
            "class X { void f(View v) { v.setBackgroundDrawable(d); } }");
        assertEquals(1, offenders(bad).size());
        Map<String, String> ripple = new TreeMap<>();
        ripple.put("app/editmode/X.java",
            "class X { void f(View v) { v.setBackgroundResource(selectableBorderless(c)); } }");
        assertEquals(new ArrayList<String>(), offenders(ripple));
    }

    @Test
    public void rejectsAnUnqualifiedSetterInAViewSubclass() {
        Map<String, String> bad = new TreeMap<>();
        bad.put("app/editmode/X.java",
            "class X extends View { void f() { setBackgroundColor(0xFF000000); } }");
        assertEquals(1, offenders(bad).size());
        bad.put("app/editmode/X.java",
            "class X extends View { void f() { setBackground(EditSurfaceLook.solidSheet(c, 1f, false)); } }");
        assertEquals(0, offenders(bad).size());
    }

    @Test
    public void theRuleSeesAnOwnFillAndAcceptsTheHelper() {
        Map<String, String> bad = new TreeMap<>();
        bad.put("app/editmode/X.java",
            "class X { void f(View v) { v.setBackground(new GradientDrawable()); } }");
        assertEquals(1, offenders(bad).size());
        Map<String, String> good = new TreeMap<>();
        good.put("app/editmode/X.java", "class X { void f(View v) {\n"
            + " v.setBackground(EditSurfaceLook.ring(c, true, 3f));\n"
            + " v.setBackground(null); // setBackground(new GradientDrawable())\n"
            + " String s = \"new GradientDrawable(\"; } }");
        assertEquals(new ArrayList<String>(), offenders(good));
    }

    static List<String> offenders(Map<String, String> sources) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, String> e : sources.entrySet()) {
            String code = blank(e.getValue());
            int count = 0;
            Matcher m = BACKGROUND.matcher(code);
            while (m.find()) {
                int end = code.indexOf(';', m.end());
                String statement = code.substring(m.end(), end < 0 ? code.length() : end);
                boolean ripple = m.group().contains("Resource") && statement.contains(RIPPLE_ONLY);
                if (!ripple && !statement.contains("EditSurfaceLook.")
                    && !statement.trim().startsWith("null)")) count++;
            }
            Matcher own = OWN_FILL.matcher(code);
            while (own.find()) count++;
            int allowed = ALLOWED.getOrDefault(e.getKey(), 0);
            if (count != allowed) out.add(e.getKey() + ": " + count + " own background sites, allowed " + allowed);
        }
        return out;
    }

    /** Comments and string literals blanked, so they are not code. */
    static String blank(String source) {
        return source.replaceAll("/\\*[^*]*+\\*++(?:[^/*][^*]*+\\*++)*+/", " ")
            .replaceAll("//[^\\n]*+", " ")
            .replaceAll("\"(?:[^\"\\\\\\n]|\\\\.)*+\"", "\"\"");
    }

    private static List<Path> scanned(Path root) throws IOException {
        List<Path> files = new ArrayList<>();
        for (String dir : Arrays.asList("app/editmode", "app/controlbar/dock/editor")) {
            try (Stream<Path> s = Files.list(root.resolve(dir))) {
                files.addAll(s.filter(p -> p.toString().endsWith(".java")).collect(Collectors.toList()));
            }
        }
        try (Stream<Path> s = Files.list(root.resolve("app/launcher/widget"))) {
            files.addAll(s.filter(p -> {
                String name = p.getFileName().toString();
                return name.endsWith(".java")
                    && (name.startsWith("WidgetEdit") || name.equals("WidgetPickerSheetView.java")
                        || name.equals("WidgetPickerAdapter.java"));
            }).collect(Collectors.toList()));
        }
        return files;
    }

    private static Path root() {
        for (String candidate : new String[] {"src/main/java/com/termux", "app/src/main/java/com/termux"}) {
            Path path = Paths.get(candidate);
            if (Files.isDirectory(path)) return path;
        }
        throw new AssertionError("app sources not found from " + Paths.get("").toAbsolutePath());
    }
}
