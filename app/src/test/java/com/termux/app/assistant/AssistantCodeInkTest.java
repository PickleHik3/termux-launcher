package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;

import com.termux.app.terminal.MaterialTerminalColorScheme;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantCodeInkTest {

    private static final AssistantCodeInk INK = new AssistantCodeInk(1, 2, 3, 4, 5, 6, 7);
    private static final String[] KINDS = {"", "comment", "string", "number", "word", "name", "option", "removed"};

    /** The coloured pieces of {@code code}, in order. */
    private static String read(String lang, String code) {
        CharSequence painted = INK.paint(code, lang);
        assertEquals(code, painted.toString());
        if (!(painted instanceof Spanned)) return "";
        Spanned s = (Spanned) painted;
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            for (ForegroundColorSpan span : s.getSpans(i, i + 1, ForegroundColorSpan.class)) {
                if (s.getSpanStart(span) != i) continue;
                out.append(out.length() == 0 ? "" : " · ").append(KINDS[span.getForegroundColor()]).append(' ')
                    .append(s.subSequence(i, s.getSpanEnd(span)));
            }
        }
        return out.toString();
    }

    @Test
    public void aCommandHasItsProgramsOptionsAndQuotes() {
        assertEquals("name du · option -sh · name sort · option -rh · string \"a b\" · comment # size",
            read("bash", "du -sh ~/* | sort -rh \"a b\" # size"));
        assertEquals("option A · name sudo · name pkg · option ${B}", read("sh", "A=1 sudo pkg i${B}"));
        assertEquals("word if · name test · option -f · word then · name ls · word fi", read("sh", "if test -f a; then ls; fi"));
    }

    @Test
    public void otherLanguages() {
        assertEquals("word def · name f · word return · number 1.5 · comment # no", read("python", "def f(x): return 1.5 # no"));
        assertEquals("string \"a\" · number 1 · word true", read("json", "{\"a\": [1, true]}"));
        assertEquals("comment /* x\ny */ · word int · number 0x1F", read("c", "/* x\ny */ int a = 0x1F;"));
        assertEquals("removed -a · string +b", read("diff", "-a\n+b\n c"));
        assertEquals("", read("", "ls -l"));
        assertEquals("", read("brainfuck", "+-"));
    }

    /** Where commands have prompts, the rest is what came of them: "total 4" is no program called total. */
    @Test
    public void whatCameOfACommandIsNoCommand() {
        assertEquals("comment $ · name echo · comment $ · name ls", read("console", "Here:\n$ echo a \\\n    b\na b\n\n$ ls\ntotal 4"));
    }

    @Test
    public void everyPrefixIsRead() {
        String code = "echo 'it' \"$HOME ${X\" | x \\\n--a=$(b) # `c` '''d''' /* e */ // f -- g\n";
        for (String lang : new String[]{"sh", "python", "js", "sql", "yaml", "diff"}) {
            for (int i = 0; i <= code.length(); i++) INK.paint(code.substring(0, i), lang);
        }
    }

    @Test
    public void theTerminalsColoursReadInDarkAndInLight() {
        for (int ground : new int[]{0xFF343439, 0xFFE6E1E9}) {
            AssistantCodeInk ink = AssistantCodeInk.on(ground, 0xFF000000);
            for (int color : new int[]{ink.string, ink.number, ink.word, ink.name, ink.option, ink.removed}) {
                assertTrue(Integer.toHexString(color) + " on " + Integer.toHexString(ground),
                    MaterialTerminalColorScheme.contrastRatio(color, ground) >= 4.5d);
            }
        }
    }
}
