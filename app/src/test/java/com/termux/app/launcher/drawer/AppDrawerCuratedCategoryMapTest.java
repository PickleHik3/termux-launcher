package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class AppDrawerCuratedCategoryMapTest {

    @Test public void shippedMapHasExactSchemaSortedUniqueValidTaxonomyRows() throws Exception {
        Path path = shippedPath();
        assertTrue("shipped curated resource is missing", Files.exists(path));
        List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
        assertFalse(lines.isEmpty());
        assertEquals(AppDrawerCuratedCategoryMap.SCHEMA_LINE, lines.get(0));

        String previous = null;
        Set<String> packages = new HashSet<>();
        int rows = 0;
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            rows++;
            assertFalse(line.contains("\""));
            assertFalse(line.contains("*"));
            String[] fields = line.split(",", -1);
            assertEquals("one comma per row: " + line, 2, fields.length);
            String packageName = fields[0];
            assertEquals(packageName.toLowerCase(Locale.US), packageName);
            assertTrue(AppDrawerCuratedCategoryMap.isValidPackage(packageName));
            assertTrue("duplicate package: " + packageName, packages.add(packageName));
            if (previous != null) assertTrue("rows not lexical", previous.compareTo(packageName) < 0);
            previous = packageName;
            AppDrawerCategory category = AppDrawerCategory.builtInFromSlug(fields[1]);
            assertNotNull("unknown category: " + fields[1], category);
            assertFalse("synthetic category in curated map", category.synthetic);
        }
        assertTrue("expected a real curated map, found " + rows + " rows", rows >= 1000);
        // The parser must accept its own shipped file wholesale, and find every row in it.
        AppDrawerCuratedCategoryMap map = shipped();
        assertEquals(rows, map.size());
        for (String packageName : packages) assertNotNull(packageName, map.categoryForPackage(packageName));
    }

    @Test public void onAPhoneThatHasNotTakenTheSplitEveryShippedRowOfItIsAUtility() throws Exception {
        AppDrawerCategoryList before = AppDrawerCategoryList.defaults()
            .without("devices_home").without("personalisation");
        AppDrawerCuratedCategoryMap map = shipped();
        int split = 0;
        for (String line : Files.readAllLines(shippedPath(), StandardCharsets.UTF_8)) {
            if (!line.endsWith(",devices_home") && !line.endsWith(",personalisation")) continue;
            split++;
            String packageName = line.substring(0, line.indexOf(','));
            assertEquals(packageName, AppDrawerCategory.UTILITIES, before.place(map.categoryForPackage(packageName)));
        }
        assertTrue("expected rows in both new categories, found " + split, split > 0);
    }

    private static Path shippedPath() {
        Path path = Path.of("app/src/main/res/raw/app_drawer_category_overrides.csv");
        return Files.exists(path) ? path : Path.of("src/main/res/raw/app_drawer_category_overrides.csv");
    }

    /** The map the app ships. */
    static AppDrawerCuratedCategoryMap shipped() throws Exception {
        try (var reader = Files.newBufferedReader(shippedPath(), StandardCharsets.UTF_8)) {
            return AppDrawerCuratedCategoryMap.parse(reader);
        }
    }

    @Test public void runtimeParserSkipsMalformedRowsWithoutDroppingValidNeighbors() throws Exception {
        AppDrawerCuratedCategoryMap map = AppDrawerCuratedCategoryMap.parse(new StringReader(
            "# schema=3\ncom.example.alpha,finance\nnot-a-package,health\n"
                + "com.example.bad,suggestions\ncom.example.too,many,fields,extra\n"
                + "com.example.nocategory\ncom.example.old,travel,fill\n"
                + "com.example.omega,travel\n"));
        assertEquals(AppDrawerCategory.FINANCE, map.categoryForPackage("COM.EXAMPLE.ALPHA"));
        assertEquals(AppDrawerCategory.TRAVEL, map.categoryForPackage("com.example.omega"));
        assertNull(map.categoryForPackage("com.example.alph"));
        assertNull(map.categoryForPackage("com.example.omegas"));
        assertEquals(2, map.size());
    }

    @Test public void unsupportedOrMissingSchemaRejectsTheWholeFile() throws Exception {
        // Old schema versions are refused rather than misread.
        assertTrue(AppDrawerCuratedCategoryMap.parse(new StringReader(
            "# schema=2\ncom.example.alpha,finance\n")).size() == 0);
        // No directive at all.
        assertTrue(AppDrawerCuratedCategoryMap.parse(new StringReader(
            "com.example.alpha,finance\n")).size() == 0);
        // A data row before the directive means the directive cannot be trusted either.
        assertTrue(AppDrawerCuratedCategoryMap.parse(new StringReader(
            "com.example.alpha,finance\n# schema=3\ncom.example.beta,travel\n")).size() == 0);
        // Comments and blank lines before the directive stay legal.
        assertEquals(1, AppDrawerCuratedCategoryMap.parse(new StringReader(
            "# a comment\n\n# schema=3\ncom.example.alpha,finance\n")).size());
        // An empty-but-versioned file is a valid empty map, not a rejection.
        assertTrue(AppDrawerCuratedCategoryMap.parse(new StringReader("# schema=3\n")).size() == 0);
    }
}
