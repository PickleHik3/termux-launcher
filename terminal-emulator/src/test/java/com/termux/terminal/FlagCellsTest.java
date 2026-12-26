package com.termux.terminal;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;

/** Where a flag, two letters that join into one wide character, stands and what editing around it does. */
public class FlagCellsTest extends TerminalTestCase {

	private static final String JP = "\uD83C\uDDEF\uD83C\uDDF5";

	@Override
	protected TerminalTestCase withTerminalSized(int columns, int rows) {
		super.withTerminalSized(columns, rows);
		try {
			// The unit tests' android.jar joins nothing by itself.
			Field field = TerminalEmulator.class.getDeclaredField("mGraphemeClusterer");
			field.setAccessible(true);
			field.set(mTerminal, new GraphemeClusterer(new Icu4jBreakIterator()));
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
		return this;
	}

	/** Only a flag that fills the row holds the wrap back. */
	public void testFlagOneCellBeforeTheEdgeLeavesTheLastCellUsable() {
		withTerminalSized(5, 2).enterString("ab" + JP + "x").assertLinesAre("ab" + JP + "x", "     ");
		withTerminalSized(5, 2).enterString("abc" + JP + "x").assertLinesAre("abc" + JP, "x    ");
	}

	/** Its first letter fits the last cell, the flag does not: it goes to the next line whole. */
	public void testFlagInTheLastCellGoesToTheNextLine() {
		withTerminalSized(5, 2).enterString("abcd" + JP + "x").assertLinesAre("abcd ", JP + "x  ");
		assertTrue(mTerminal.getScreen().getLineWrap(0));
		withTerminalSized(5, 2).enterString("one\r\nabcd" + JP + "x").assertLinesAre("abcd ", JP + "x  ");
		// Without autowrap there is no next line to go to.
		withTerminalSized(5, 2).enterString("\033[?7labcd");
		append(JP);
		assertCursorAt(0, 4);
		assertLineIs(1, "     ");
	}

	/** Its second letter never spills over a right margin. */
	public void testFlagStaysInsideTheRightMargin() {
		withTerminalSized(6, 2).enterString("\033[2;1Habcdef\033[?69h\033[1;4s\033[2;4H" + JP);
		assertEquals("ef", mTerminal.getScreen().getSelectedText(4, 1, 6, 1));
	}

	public void testInsertingAFlagKeepsTheTextAfterIt() {
		withTerminalSized(8, 2).enterString("abc\r\033[4h" + JP).assertLinesAre(JP + "abc   ", "        ");
		withTerminalSized(8, 2).enterString("a\u6f22c\r\033[4h" + JP).assertLinesAre(JP + "a\u6f22c  ", "        ");
	}

	/** Deleting or inserting inside a flag leaves blanks, never one of its letters. */
	public void testEditingInsideAFlagLeavesNoLetterBehind() {
		withTerminalSized(6, 2).enterString(JP + "ab\r\033[P").assertLinesAre(" ab   ", "      ");
		withTerminalSized(6, 2).enterString(JP + "ab\033[1;2H\033[P").assertLinesAre(" ab   ", "      ");
		withTerminalSized(6, 2).enterString(JP + "ab\033[1;2H\033[@").assertLinesAre("   ab ", "      ");
	}

	/** A letter that joins the text of a sized block changes neither its cells nor the cursor. */
	public void testFlagLetterJoiningASizedBlockMovesNothing() {
		withTerminalSized(6, 2).enterString("\033]66;w=3;\uD83C\uDDEF\007").assertCursorAt(0, 3);
		append("\uD83C\uDDF5");
		assertCursorAt(0, 3);
		withTerminalSized(3, 2).enterString("ab\033]66;w=1;\uD83C\uDDEF\007").assertCursorAt(0, 2);
		append("\uD83C\uDDF5");
		assertCursorAt(0, 2);
		assertLineIs(1, "   ");
	}

	/** Without the check of the line's width, which counts a flag as two cells wherever it is. */
	private void append(String text) {
		byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
		mTerminal.append(bytes, bytes.length);
	}
}
