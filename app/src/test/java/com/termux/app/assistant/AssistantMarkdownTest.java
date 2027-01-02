package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Typeface;
import android.text.Spannable;
import android.text.style.StyleSpan;
import android.text.style.URLSpan;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.List;
import android.app.Application;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantMarkdownTest {

    private static final AssistantMarkdown.Style STYLE = new AssistantMarkdown.Style(0x11000000, 0xFF000000, 0xFF0000FF, null);

    @Test
    public void paragraphsAreSeparatedByBlankLines() {
        List<AssistantMarkdown.Block> blocks = AssistantMarkdown.parse("One line\nsame paragraph\n\nSecond");
        assertEquals(2, blocks.size());
        assertEquals("One line\nsame paragraph", blocks.get(0).text);
        assertEquals("Second", blocks.get(1).text);
    }

    @Test
    public void bulletedAndNumberedListsKeepTheirMarkersAndNesting() {
        List<AssistantMarkdown.Block> blocks = AssistantMarkdown.parse("- one\n  - nested\n1. first\n2) second");
        assertEquals(4, blocks.size());
        assertEquals(AssistantMarkdown.Kind.LIST_ITEM, blocks.get(0).kind);
        assertEquals("•", blocks.get(0).marker);
        assertEquals(1, blocks.get(1).level);
        assertEquals("1.", blocks.get(2).marker);
        assertEquals("2.", blocks.get(3).marker);
        assertEquals("second", blocks.get(3).text);
    }

    @Test
    public void fencedCodeKeepsItsLanguageAndLines() {
        List<AssistantMarkdown.Block> blocks = AssistantMarkdown.parse("Run:\n```sh\nls -l\ncd ..\n```\nDone");
        assertEquals(3, blocks.size());
        AssistantMarkdown.Block code = blocks.get(1);
        assertEquals(AssistantMarkdown.Kind.CODE, code.kind);
        assertEquals("sh", code.lang);
        assertEquals("ls -l\ncd ..", code.text);
        assertEquals("Done", blocks.get(2).text);
    }

    @Test
    public void anUnclosedFenceIsACodeBlockOfWhatHasArrived() {
        List<AssistantMarkdown.Block> blocks = AssistantMarkdown.parse("Use this:\n```python\nprint('hi')\nfor x");
        assertEquals(2, blocks.size());
        assertEquals(AssistantMarkdown.Kind.CODE, blocks.get(1).kind);
        assertEquals("print('hi')\nfor x", blocks.get(1).text);
        assertTrue("more may come", blocks.get(1).open);
        assertTrue(!AssistantMarkdown.parse("```sh\nls\n```").get(0).open);
        // A fence just opened, nothing in it yet.
        List<AssistantMarkdown.Block> opened = AssistantMarkdown.parse("```");
        assertEquals(1, opened.size());
        assertEquals("", opened.get(0).text);
    }

    @Test
    public void headingsBecomeHeadingBlocks() {
        List<AssistantMarkdown.Block> blocks = AssistantMarkdown.parse("## Steps\ntext");
        assertEquals(AssistantMarkdown.Kind.HEADING, blocks.get(0).kind);
        assertEquals("Steps", blocks.get(0).text);
    }

    @Test
    public void boldItalicAndCodeAreStyled() {
        Spannable s = AssistantMarkdown.inline("a **bold** and *it* and `code` end", STYLE);
        assertEquals("a bold and it and code end", s.toString());
        StyleSpan[] styles = s.getSpans(0, s.length(), StyleSpan.class);
        assertEquals(2, styles.length);
        boolean bold = false;
        boolean italic = false;
        for (StyleSpan span : styles) {
            bold |= span.getStyle() == Typeface.BOLD;
            italic |= span.getStyle() == Typeface.ITALIC;
        }
        assertTrue(bold && italic);
    }

    @Test
    public void unclosedMarkersStayAsTyped() {
        assertEquals("start **bold never closed", AssistantMarkdown.inline("start **bold never closed", STYLE).toString());
        assertEquals("a `code", AssistantMarkdown.inline("a `code", STYLE).toString());
        assertEquals("2 * 3 = 6", AssistantMarkdown.inline("2 * 3 = 6", STYLE).toString());
        assertEquals("snake_case_name", AssistantMarkdown.inline("snake_case_name", STYLE).toString());
        assertEquals("**", AssistantMarkdown.inline("**", STYLE).toString());
    }

    @Test
    public void everyPrefixOfAnAnswerRendersWithoutThrowing() {
        String answer = "## Title\nUse **exiftool** and `rename`:\n\n1. Install it\n- *item* [link](https://example.com)\n"
            + "> said\n\n| a | `b` |\n|---|:-:|\n| 1 | 2 |\n\n---\n```sh\nexiftool -d '%Y' .\n```\nDone.";
        for (int i = 0; i <= answer.length(); i++) {
            for (AssistantMarkdown.Block block : AssistantMarkdown.parse(answer.substring(0, i))) {
                AssistantMarkdown.inline(block.text, STYLE);
                if (block.kind == AssistantMarkdown.Kind.TABLE) block.rows();
            }
        }
    }

    @Test
    public void linksKeepTheirAddress() {
        Spannable s = AssistantMarkdown.inline("see [docs](https://example.com/a) now", STYLE);
        assertEquals("see docs now", s.toString());
        URLSpan[] links = s.getSpans(0, s.length(), URLSpan.class);
        assertEquals(1, links.length);
        assertEquals("https://example.com/a", links[0].getURL());
    }

    @Test
    public void plainStripsTheMarks() {
        assertEquals("Use exiftool now. Then run it.",
            AssistantMarkdown.plain("Use **exiftool** now.\n\nThen `run` it."));
        assertEquals("one two", AssistantMarkdown.plain("- one\n- two"));
    }

    /** The span that takes a Typeface came with Android 9; the app installs from Android 8. */
    @Test
    @Config(sdk = android.os.Build.VERSION_CODES.O)
    public void inlineCodeReadsAsCodeOnAndroid8() {
        AssistantMarkdown.Style style = new AssistantMarkdown.Style(0x11000000, 0xFF000000, 0xFF0000FF, Typeface.MONOSPACE);
        Spannable text = AssistantMarkdown.inline("Run `ls -l` now", style);
        assertEquals("Run ls -l now", text.toString());
        android.text.style.TypefaceSpan[] code = text.getSpans(0, text.length(), android.text.style.TypefaceSpan.class);
        assertEquals(1, code.length);
        assertEquals("monospace", code[0].getFamily());
    }

    private static AssistantMarkdown.Block only(String source) {
        List<AssistantMarkdown.Block> blocks = AssistantMarkdown.parse(source);
        assertEquals(blocks.toString(), 1, blocks.size());
        return blocks.get(0);
    }

    @Test
    public void aTableHasItsCells() {
        AssistantMarkdown.Block table = only("| Aspect | bash |\n|---|:--:|\n| Pipes | `a | b` \\| c |\n| Short |\n| a | b | more |");
        assertEquals(AssistantMarkdown.Kind.TABLE, table.kind);
        assertEquals("[[Aspect, bash], [Pipes, `a | b` | c], [Short, ], [a, b]]", table.rows().toString());
        // Without the bars at the sides, and with words around it.
        List<AssistantMarkdown.Block> blocks = AssistantMarkdown.parse("Look:\na | b\n--- | ---\n1 | 2\nDone");
        assertEquals("[PARAGRAPH[Look:], TABLE[a | b\n--- | ---\n1 | 2], PARAGRAPH[Done]]", blocks.toString());
    }

    /** From its first bar a table is a table: it does not stand as bars and dashes while it comes. */
    @Test
    public void aTableThatIsStillArrivingIsOneFromItsFirstCell() {
        String table = "| Aspect | bash |\n|---|---|\n| Pipes | yes |";
        for (int i = 3; i <= table.length(); i++) {
            AssistantMarkdown.Block block = only(table.substring(0, i));
            assertEquals(table.substring(0, i), AssistantMarkdown.Kind.TABLE, block.kind);
            for (List<String> row : block.rows()) for (String cell : row) assertTrue(cell, !cell.contains("--"));
        }
    }

    @Test
    public void barsInAPlainLineAreNoTable() {
        assertEquals(AssistantMarkdown.Kind.PARAGRAPH, only("ls | sort | head").kind);
        assertEquals(AssistantMarkdown.Kind.PARAGRAPH, only("ls | sort\nand so on").kind);
    }

    @Test
    public void quotesRulesHeadingsAndTickedItems() {
        AssistantMarkdown.Block quote = only("> [!NOTE]\n> One\n>\n> - two\n> ### Three");
        assertEquals(AssistantMarkdown.Kind.QUOTE, quote.kind);
        assertEquals("**Note**\nOne\n\n• two\n**Three**", quote.text);
        assertEquals(AssistantMarkdown.Kind.RULE, only("---").kind);
        assertEquals(AssistantMarkdown.Kind.RULE, only("* * *").kind);
        assertEquals(AssistantMarkdown.Kind.PARAGRAPH, only("--").kind);
        assertEquals(3, only("### Small").level);
        assertEquals("☑", only("- [x] done").marker);
        assertEquals("☐", only("- [ ] to do").marker);
        assertEquals("to do", only("- [ ] to do").text);
        assertEquals("gone", AssistantMarkdown.inline("~~gone~~", STYLE).toString());
        assertEquals("~~ not", AssistantMarkdown.inline("~~ not", STYLE).toString());
    }

    @Test
    public void aPreviewSaysATablesWordsAndNoRule() {
        assertEquals("One a b 1 2", AssistantMarkdown.plain("One\n\n---\n\n| a | b |\n|---|---|\n| 1 | 2 |"));
    }

    /** ADR 0092 \u00a77: a path that is there is a link to its file, by itself or behind other words. */
    @Test
    public void aPathThatIsThereIsALink() {
        java.util.List<String> opened = new java.util.ArrayList<>(), looked = new java.util.ArrayList<>();
        AssistantMarkdown.Paths paths = new AssistantMarkdown.Paths() {
            @Override public java.io.File file(@androidx.annotation.NonNull String said) {
                looked.add(said);
                return said.startsWith("~/there") ? new java.io.File(said) : null;
            }
            @Override public void open(@androidx.annotation.NonNull java.io.File file) { opened.add(file.getPath()); }
        };
        AssistantMarkdown.Style style = new AssistantMarkdown.Style(0x11000000, 0xFF000000, 0xFF0000FF, null, paths);
        Spannable s = AssistantMarkdown.inline("See `~/there.md`, `~/not.md`, [it `~/there/b`](~/there/a) and [that](~/not) or [web](https://a.b).", style);
        assertEquals("See ~/there.md, ~/not.md, it ~/there/b and [that](~/not) or web.", s.toString());
        android.text.style.ClickableSpan[] links = s.getSpans(0, s.length(), android.text.style.ClickableSpan.class);
        assertEquals(3, links.length);
        for (android.text.style.ClickableSpan each : links) if (each instanceof AssistantMarkdown.FileSpan) each.onClick(new android.view.View(androidx.test.core.app.ApplicationProvider.getApplicationContext()));
        assertEquals(java.util.Arrays.asList("~/there.md", "~/there/a"), opened);
        assertEquals("a page is no file", java.util.Arrays.asList("~/there.md", "~/not.md", "~/there/a", "~/not"), looked);
    }

    private static String pictures(AssistantMarkdown.Block block) {
        StringBuilder out = new StringBuilder();
        for (AssistantMarkdown.Picture each : block.pictures()) out.append(each.words).append('=').append(each.file).append(';');
        return out.toString();
    }

    @Test
    public void picturesThatFollowEachOtherStandInOneRow() {
        List<AssistantMarkdown.Block> blocks = AssistantMarkdown.parse("Two ways:\n![Calm](a.png)\n![Bold [2]](shots/b.jpg) ![](c.webp)\n\n"
            + "![Long name](<my home (2).png>)\n![Titled](d.png \"A title\")\nWhich one?");
        assertEquals(3, blocks.size());
        assertEquals("Two ways:", blocks.get(0).text);
        assertEquals(AssistantMarkdown.Kind.PICTURES, blocks.get(1).kind);
        assertEquals("Calm=a.png;Bold [2]=shots/b.jpg;=c.webp;Long name=my home (2).png;Titled=d.png;", pictures(blocks.get(1)));
        assertEquals("Which one?", blocks.get(2).text);
        assertEquals("words between them part them", 3, AssistantMarkdown.parse("![a](a.png)\n\nor\n\n![b](b.png)").size());
    }

    /** Nothing is read from the web, and what is no picture is no picture. */
    @Test
    public void onlyAPictureInAFileIsShown() {
        for (String line : new String[] {"![Cat](https://example.com/cat.png)", "![Notes](notes.txt)", "![Calm](a.png) is the first", "Look: ![Calm](a.png)",
            "![Calm] is how it starts", "![Calm](a.png) ![Cat](https://example.com/cat.png)"}) {
            List<AssistantMarkdown.Block> blocks = AssistantMarkdown.parse(line);
            assertEquals(line, 1, blocks.size());
            assertEquals(line, AssistantMarkdown.Kind.PARAGRAPH, blocks.get(0).kind);
            assertEquals(line, blocks.get(0).text);
        }
        Spannable cat = AssistantMarkdown.inline("A ![Cat](https://example.com/cat.png) here", STYLE);
        assertEquals("a link to it", "A Cat here", cat.toString());
        assertEquals("https://example.com/cat.png", cat.getSpans(0, cat.length(), URLSpan.class)[0].getURL());
        assertEquals("wow! [x] ![y](z", AssistantMarkdown.inline("wow! [x] ![y](z", STYLE).toString());
    }

    /** As it comes, letter by letter: no half of it is ever words. */
    @Test
    public void aPictureOnItsWayIsNotShownAsWords() {
        String first = "![Calm](a.png)", both = first + "\n![Bold](b.png)";
        for (int i = 2; i < both.length(); i++) {
            List<AssistantMarkdown.Block> blocks = AssistantMarkdown.parse("Two:\n" + both.substring(0, i));
            boolean shows = i >= first.length();
            // The mark alone may be anything.
            if (i == first.length() + 2) continue;
            assertEquals(both.substring(0, i), shows ? 2 : 1, blocks.size());
            if (shows) assertEquals("Calm=a.png;", pictures(blocks.get(1)));
        }
        assertEquals("Calm=a.png;Bold=b.png;", pictures(AssistantMarkdown.parse(both).get(0)));
    }

    @Test
    public void aPreviewHasTheWordsOfThePictures() {
        assertEquals("Two ways: Calm Bold Which?", AssistantMarkdown.plain("Two ways:\n\n![Calm](a.png)\n![Bold](b.png)\n\nWhich?"));
        assertEquals("See Calm here", AssistantMarkdown.plain("See ![Calm](a.png) here"));
    }
}
