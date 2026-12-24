package com.termux.terminal;

public class ResizeTest extends TerminalTestCase {

	public void testResizeWhenHasHistory() {
		final int cols = 3;
		withTerminalSized(cols, 3).enterString("111222333444555666777888999").assertCursorAt(2, 2).assertLinesAre("777", "888", "999");
		resize(cols, 5).assertCursorAt(4, 2).assertLinesAre("555", "666", "777", "888", "999");
		resize(cols, 3).assertCursorAt(2, 2).assertLinesAre("777", "888", "999");
	}

	public void testResizeWhenInAltBuffer() {
		final int rows = 3, cols = 3;
		withTerminalSized(cols, rows).enterString("a\r\ndef$").assertLinesAre("a  ", "def", "$  ").assertCursorAt(2, 1);

		// Resize and back again while in main buffer:
		resize(cols, 5).assertLinesAre("a  ", "def", "$  ", "   ", "   ").assertCursorAt(2, 1);
		resize(cols, rows).assertLinesAre("a  ", "def", "$  ").assertCursorAt(2, 1);

		// Switch to alt buffer:
		enterString("\033[?1049h").assertLinesAre("   ", "   ", "   ").assertCursorAt(2, 1);
		enterString("h").assertLinesAre("   ", "   ", " h ").assertCursorAt(2, 2);

		resize(cols, 5).resize(cols, rows);

		// Switch from alt buffer:
		enterString("\033[?1049l").assertLinesAre("a  ", "def", "$  ").assertCursorAt(2, 1);
	}

	public void testShrinkingInAltBuffer() {
		final int rows = 5;
		final int cols = 3;
		withTerminalSized(cols, rows).enterString("A\r\nB\r\nC\r\nD\r\nE").assertLinesAre("A  ", "B  ", "C  ", "D  ", "E  ");
		enterString("\033[?1049h").assertLinesAre("   ", "   ", "   ", "   ", "   ");
		resize(3, 3).enterString("\033[?1049lF").assertLinesAre("C  ", "D  ", "EF ");
	}

	public void testResizeAfterNewlineWhenInAltBuffer() {
		final int rows = 3;
		final int cols = 3;
		withTerminalSized(cols, rows);
		enterString("a\r\nb\r\nc\r\nd\r\ne\r\nf\r\n").assertLinesAre("e  ", "f  ", "   ").assertCursorAt(2, 0);
		assertLineWraps(false, false, false);

		// Switch to alt buffer:
		enterString("\033[?1049h").assertLinesAre("   ", "   ", "   ").assertCursorAt(2, 0);
		enterString("h").assertLinesAre("   ", "   ", "h  ").assertCursorAt(2, 1);

		// Grow by two rows:
		resize(cols, 5).assertLinesAre("   ", "   ", "h  ", "   ", "   ").assertCursorAt(2, 1);
		resize(cols, rows).assertLinesAre("   ", "   ", "h  ").assertCursorAt(2, 1);

		// Switch from alt buffer:
		enterString("\033[?1049l").assertLinesAre("e  ", "f  ", "   ").assertCursorAt(2, 0);
	}

	public void testResizeAfterHistoryWraparound() {
		final int rows = 3;
		final int cols = 10;
		withTerminalSized(cols, rows);
		StringBuilder buffer = new StringBuilder();
		for (int i = 0; i < 1000; i++) {
			String s = Integer.toString(i);
			enterString(s);
			buffer.setLength(0);
			buffer.append(s);
			while (buffer.length() < cols)
				buffer.append(' ');
			if (i > rows) {
				assertLineIs(rows - 1, buffer.toString());
			}
			enterString("\r\n");
		}
		assertLinesAre("998       ", "999       ", "          ");
		resize(cols, 2);
		assertLinesAre("999       ", "          ");
		resize(cols, 5);
		assertLinesAre("996       ", "997       ", "998       ", "999       ", "          ");
		resize(cols, rows);
		assertLinesAre("998       ", "999       ", "          ");
	}

	public void testVerticalResize() {
		final int rows = 5;
		final int cols = 3;

		withTerminalSized(cols, rows);
		// Foreground color to 119:
		enterString("\033[38;5;119m");
		// Background color to 129:
		enterString("\033[48;5;129m");
		// Clear with ED, Erase in Display:
		enterString("\033[2J");
		for (int r = 0; r < rows; r++) {
			for (int c = 0; c < cols; c++) {
				long style = getStyleAt(r, c);
				assertEquals(119, TextStyle.decodeForeColor(style));
				assertEquals(129, TextStyle.decodeBackColor(style));
			}
		}
		enterString("11\r\n22");
		assertLinesAre("11 ", "22 ", "   ", "   ", "   ").assertLineWraps(false, false, false, false, false);
		resize(cols, rows - 2).assertLinesAre("11 ", "22 ", "   ");

		// After resize, screen should still be same color:
		for (int r = 0; r < rows - 2; r++) {
			for (int c = 0; c < cols; c++) {
				long style = getStyleAt(r, c);
				assertEquals(119, TextStyle.decodeForeColor(style));
				assertEquals(129, TextStyle.decodeBackColor(style));
			}
		}

		// Background color to 200 and grow back size (which should be cleared to the new background color):
		enterString("\033[48;5;200m");
		resize(cols, rows);
		for (int r = 0; r < rows; r++) {
			for (int c = 0; c < cols; c++) {
                long style = getStyleAt(r, c);
				assertEquals(119, TextStyle.decodeForeColor(style));
				assertEquals("wrong at row=" + r, r >= 3 ? 200 : 129, TextStyle.decodeBackColor(style));
			}
		}
	}

	public void testHorizontalResize() {
		final int rows = 5;
		final int cols = 5;

		withTerminalSized(cols, rows);
		// Background color to 129:
		// enterString("\033[48;5;129m").assertLinesAre(" ", " ", " ", " ", " ");
		enterString("1111\r\n2222\r\n3333\r\n4444\r\n5555").assertCursorAt(4, 4);
		// assertEquals(129, TextStyle.decodeBackColor(getStyleAt(2, 2)));
		assertLinesAre("1111 ", "2222 ", "3333 ", "4444 ", "5555 ").assertLineWraps(false, false, false, false, false);
		resize(cols + 2, rows).assertLinesAre("1111   ", "2222   ", "3333   ", "4444   ", "5555   ").assertCursorAt(4, 4);
		assertLineWraps(false, false, false, false, false);
		resize(cols, rows).assertLinesAre("1111 ", "2222 ", "3333 ", "4444 ", "5555 ").assertCursorAt(4, 4);
		assertLineWraps(false, false, false, false, false);
		resize(cols - 1, rows).assertLinesAre("2222", "3333", "4444", "5555", "    ").assertCursorAt(4, 0);
		assertLineWraps(false, false, false, true, false);
		resize(cols - 2, rows).assertLinesAre("3  ", "444", "4  ", "555", "5  ").assertCursorAt(4, 1);
		assertLineWraps(false, true, false, true, false);
		// Back to original size:
		resize(cols, rows).assertLinesAre("1111 ", "2222 ", "3333 ", "4444 ", "5555 ").assertCursorAt(4, 4);
		assertLineWraps(false, false, false, false, false);
	}

	public void testLineWrap() {
		final int rows = 3, cols = 5;
		withTerminalSized(cols, rows).enterString("111111").assertLinesAre("11111", "1    ", "     ");
		assertCursorAt(1, 1).assertLineWraps(true, false, false);

		resize(7, rows).assertCursorAt(0, 6).assertLinesAre("111111 ", "       ", "       ").assertLineWraps(false, false, false);
		resize(cols, rows).assertCursorAt(1, 1).assertLinesAre("11111", "1    ", "     ").assertLineWraps(true, false, false);

		enterString("2").assertLinesAre("11111", "12   ", "     ").assertLineWraps(true, false, false);
		enterString("123").assertLinesAre("11111", "12123", "     ").assertLineWraps(true, false, false);
		enterString("W").assertLinesAre("11111", "12123", "W    ").assertLineWraps(true, true, false);

		withTerminalSized(cols, rows).enterString("1234512345");
		assertLinesAre("12345", "12345", "     ").assertLineWraps(true, false, false);
		enterString("W").assertLinesAre("12345", "12345", "W    ").assertLineWraps(true, true, false);
	}

	public void testCursorPositionWhenShrinking() {
		final int rows = 5, cols = 3;
		withTerminalSized(cols, rows).enterString("$ ").assertLinesAre("$  ", "   ", "   ", "   ", "   ").assertCursorAt(0, 2);
		resize(3, 3).assertLinesAre("$  ", "   ", "   ").assertCursorAt(0, 2);
		resize(cols, rows).assertLinesAre("$  ", "   ", "   ", "   ", "   ").assertCursorAt(0, 2);
	}

	public void testResizeWithCombiningCharInLastColumn() {
		withTerminalSized(3, 3).enterString("ABC\u0302DEF").assertLinesAre("ABC\u0302", "DEF", "   ");
		resize(4, 3).assertLinesAre("ABC\u0302D", "EF  ", "    ");

		// Same as above but with colors:
		withTerminalSized(3, 3).enterString("\033[37mA\033[35mB\033[33mC\u0302\033[32mD\033[31mE\033[34mF").assertLinesAre("ABC\u0302",
				"DEF", "   ");
		resize(4, 3).assertLinesAre("ABC\u0302D", "EF  ", "    ");
		assertForegroundIndices(effectLine(7, 5, 3, 2), effectLine(1, 4, 4, 4), effectLine(4, 4, 4, 4));
	}

	public void testResizeWithLineWrappingContinuing() {
		withTerminalSized(5, 3).enterString("\r\nAB DE").assertLinesAre("     ", "AB DE", "     ");
		resize(4, 3).assertLinesAre("AB D", "E   ", "    ");
		resize(3, 3).assertLinesAre("AB ", "DE ", "   ");
		resize(5, 3).assertLinesAre("     ", "AB DE", "     ");
	}

	public void testResizeWithWideChars() {
		final int rows = 3, cols = 4;
		String twoCharsWidthOne = new String(Character.toChars(TerminalRowTest.TWO_JAVA_CHARS_DISPLAY_WIDTH_ONE_1));
		withTerminalSized(cols, rows).enterString(twoCharsWidthOne).enterString("\r\n");
		enterString(twoCharsWidthOne).assertLinesAre(twoCharsWidthOne + "   ", twoCharsWidthOne + "   ", "    ");
		resize(3, 3).assertLinesAre(twoCharsWidthOne + "  ", twoCharsWidthOne + "  ", "   ");
		enterString(twoCharsWidthOne).assertLinesAre(twoCharsWidthOne + "  ", twoCharsWidthOne + twoCharsWidthOne + " ", "   ");
	}

	public void testResizeWithMoreWideChars() {
		final int rows = 4, cols = 5;

		withTerminalSized(cols, rows).enterString("qqrr").assertLinesAre("qqrr ", "     ", "     ", "     ");
		resize(2, rows).assertLinesAre("qq", "rr", "  ", "  ");
		resize(5, rows).assertLinesAre("qqrr ", "     ", "     ", "     ");

		withTerminalSized(cols, rows).enterString("ＱＲ").assertLinesAre("ＱＲ ", "     ", "     ", "     ");
		resize(2, rows).assertLinesAre("Ｑ", "Ｒ", "  ", "  ");
		resize(5, rows).assertLinesAre("ＱＲ ", "     ", "     ", "     ");
	}

	/**
	 * A flag is one cell wide until its second letter arrives and widens it. The cells are written
	 * directly because local tests have no Android ICU to join the letters.
	 */
	public void testResizeKeepsFlagsWholeAndTwoCellsWide() {
		String flag = "\uD83C\uDDEF\uD83C\uDDF5";
		withTerminalSized(6, 4).enterString("a  b\r\n");
		TerminalBuffer screen = mTerminal.getScreen();
		for (int column = 1; column <= 4; column += 3) {
			screen.setChar(column, 0, 0x1F1EF, 0);
			screen.appendCodePointToCell(column, 0, 0x1F1F5);
			assertTrue(screen.widenCell(column, 0));
		}
		assertLinesAre("a" + flag + "b" + flag, "      ", "      ", "      ");
		resize(8, 4).assertLinesAre("a" + flag + "b" + flag + "  ", "        ", "        ", "        ");
		resize(5, 4).assertLinesAre("a" + flag + "b ", flag + "   ", "     ", "     ");
	}

	/** Text that fills the row holds the wrap back; on a changed width it goes on after that text, not over it. */
	public void testOutputAfterAFullRowIsWidenedGoesOnAfterIt() {
		withTerminalSized(6, 4).enterString("abcdef");
		resize(8, 4).enterString("x").assertLinesAre("abcdefx ", "        ", "        ", "        ");
		withTerminalSized(6, 4).enterString("abcd\u6f22");
		resize(8, 4).enterString("x").assertLinesAre("abcd\u6f22x ", "        ", "        ", "        ");
		// Narrower, it goes on in the middle of a row, or still waits at the end of one.
		withTerminalSized(6, 4).enterString("abcdef");
		resize(4, 4).enterString("x").assertLinesAre("abcd", "efx ", "    ", "    ");
		withTerminalSized(6, 4).enterString("abcdef");
		resize(3, 4).enterString("x").assertLinesAre("abc", "def", "x  ", "   ");
		// A change of height in between forgets nothing.
		withTerminalSized(6, 4).enterString("abcdef");
		resize(8, 4).resize(8, 3).enterString("x").assertLinesAre("abcdefx ", "        ", "        ");
		// A cursor moved since is where the output goes: a tab lands on its stop.
		withTerminalSized(6, 4).enterString("abcdef");
		resize(12, 4).enterString("\tx").assertLinesAre("abcdef  x   ", "            ", "            ", "            ");
		// Back index moves the cursor off the filled cell without ending the wait, before or after. (What is right of
		// the cursor goes on a resize, for the shell to draw again.)
		withTerminalSized(6, 4).enterString("abcdef\0336");
		resize(8, 4).enterString("x").assertLinesAre("abcdx   ", "        ", "        ", "        ");
		withTerminalSized(6, 4).enterString("abcdef");
		resize(8, 4).enterString("\0336x").assertLinesAre("abcdxf  ", "        ", "        ", "        ");
		// The width did not change: nothing moves.
		withTerminalSized(6, 4).enterString("abcdef");
		resize(6, 3).enterString("x").assertLinesAre("abcdef", "x     ", "      ");
	}

	/** A wide character that fills the row leaves the cursor on its second half. */
	public void testResizeKeepsTheCursorOnTheSecondHalfOfAWideCharacter() {
		withTerminalSized(6, 4).enterString("one\r\nabcd\u6f22").assertCursorAt(1, 5);
		resize(8, 4).assertLinesAre("one     ", "abcd\u6f22  ", "        ", "        ").assertCursorAt(1, 5);
		resize(4, 4).assertLinesAre("one ", "abcd", "\u6f22  ", "    ").assertCursorAt(2, 1);
		// With text after it, as when a program moves the cursor there.
		withTerminalSized(6, 4).enterString("one\r\na\u6f22bc\033[2;3H").assertCursorAt(1, 2);
		resize(8, 4).assertCursorAt(1, 2);
	}

	/** The same for a cursor on any cell of an enlarged block, whose text all sits in its first cell. */
	public void testResizeKeepsTheCursorInsideASizedBlock() {
		withTerminalSized(8, 5).enterString("one\r\n\033]66;s=2:w=2;ab\033\\\033[2;3H").assertCursorAt(1, 2);
		resize(10, 5).assertCursorAt(1, 2);
		withTerminalSized(8, 5).enterString("one\r\n\033]66;s=2:w=2;ab\033\\\033[3;3H").assertCursorAt(2, 2);
		resize(10, 5).assertCursorAt(2, 2);
		// Too wide for the new screen even at normal size, so the block itself goes.
		withTerminalSized(8, 5).enterString("one\r\n\033]66;s=1:w=6;ab\033\\\033[2;3H").assertCursorAt(1, 2);
		resize(4, 5).assertCursorAt(1, 2);
	}

	/** The bottom-anchored resize the host surfaces use: it may only anchor an actual bottom prompt. */
	public void testBottomAnchoredResizeAnchorsOnlyAPromptNearTheBottomEdge() {
		final int cols = 3;
		// A prompt parked against the bottom edge, with history to pull down, keeps its distance
		// from that edge as rows arrive.
		withTerminalSized(cols, 3).enterString("000\r\n111\r\n222\r\n333\r\n$ ").assertCursorAt(2, 2);
		mTerminal.resize(cols, 5, INITIAL_CELL_WIDTH_PIXELS, INITIAL_CELL_HEIGHT_PIXELS);
		assertInvariants();
		assertCursorAt(4, 2);

		// A cursor at the top — the screen was just cleared, transcript and all — stays
		// top-anchored like any terminal, rather than floating mid-screen over blank padding.
		withTerminalSized(cols, 3).enterString("x\033[2J\033[3J\033[H$ ").assertCursorAt(0, 2);
		mTerminal.resize(cols, 5, INITIAL_CELL_WIDTH_PIXELS, INITIAL_CELL_HEIGHT_PIXELS);
		assertInvariants();
		assertCursorAt(0, 2);
	}

	/** Anchored growth with history enough for every new row: the transcript fills the top. */
	public void testBottomAnchoredGrowthWithEnoughHistoryKeepsThePromptAtTheBottom() {
		final int cols = 3;
		withTerminalSized(cols, 3).enterString("111\r\n222\r\n333\r\n444\r\n$ ").assertCursorAt(2, 2)
			.assertLinesAre("333", "444", "$  ");
		mTerminal.resize(cols, 5, INITIAL_CELL_WIDTH_PIXELS, INITIAL_CELL_HEIGHT_PIXELS);
		assertInvariants();
		assertCursorAt(4, 2).assertLinesAre("111", "222", "333", "444", "$  ");
	}

	/** Anchored growth with no history: the output stays at the top, the new rows go below. */
	public void testBottomAnchoredGrowthWithoutHistoryKeepsTheOutputAtTheTop() {
		final int cols = 3;
		withTerminalSized(cols, 3).enterString("a\r\nb\r\n$ ").assertCursorAt(2, 2)
			.assertLinesAre("a  ", "b  ", "$  ");
		mTerminal.resize(cols, 5, INITIAL_CELL_WIDTH_PIXELS, INITIAL_CELL_HEIGHT_PIXELS);
		assertInvariants();
		assertCursorAt(2, 2).assertLinesAre("a  ", "b  ", "$  ", "   ", "   ");
		assertEquals(0, mTerminal.getScreen().getActiveTranscriptRows());
	}

	/** Anchored growth with some history: it fills as far as it goes, the rest go below. */
	public void testBottomAnchoredGrowthWithSomeHistoryPullsDownWhatThereIs() {
		final int cols = 3;
		withTerminalSized(cols, 3).enterString("111\r\n222\r\n333\r\n$ ").assertCursorAt(2, 2)
			.assertLinesAre("222", "333", "$  ");
		mTerminal.resize(cols, 6, INITIAL_CELL_WIDTH_PIXELS, INITIAL_CELL_HEIGHT_PIXELS);
		assertInvariants();
		assertCursorAt(3, 2).assertLinesAre("111", "222", "333", "$  ", "   ", "   ");
		assertEquals(0, mTerminal.getScreen().getActiveTranscriptRows());
	}

	/** Anchored shrinking is the plain shrink: blank rows below the cursor go first, then the top. */
	public void testBottomAnchoredShrinkIsUnchanged() {
		final int cols = 3;
		withTerminalSized(cols, 5).enterString("111\r\n222\r\n333\r\n444\r\n$ ").assertCursorAt(4, 2);
		mTerminal.resize(cols, 3, INITIAL_CELL_WIDTH_PIXELS, INITIAL_CELL_HEIGHT_PIXELS);
		assertInvariants();
		assertCursorAt(2, 2).assertLinesAre("333", "444", "$  ");

		withTerminalSized(cols, 5).enterString("111\r\n$ ").assertCursorAt(1, 2);
		mTerminal.resize(cols, 3, INITIAL_CELL_WIDTH_PIXELS, INITIAL_CELL_HEIGHT_PIXELS);
		assertInvariants();
		assertCursorAt(1, 2).assertLinesAre("111", "$  ", "   ");
	}

	/** Blank lines between text scroll the cursor's line up like any others when they run out of room. */
	public void testBlankLinesPushedOffTheTopTakeTheCursorAlong() {
		withTerminalSized(6, 4).enterString("abcdef\033[4;1Hz\033[1;6H");
		resize(2, 4).assertLinesAre("ef", "  ", "  ", "z ").assertCursorAt(0, 1);
	}

	/** A held back wrap belongs to the row it filled, and goes with it when that row leaves the screen. */
	public void testAFilledRowThatLeftTheScreenHoldsNoWrap() {
		withTerminalSized(4, 3).enterString("\033[2;1Hbbbb\033[3;1Hcccc\033[1;1Haaaa");
		resize(2, 3).assertLinesAre("bb", "cc", "cc").assertCursorAt(0, 0)
			.enterString("x").assertLinesAre("xb", "cc", "cc");
	}

	/** On the alternate screen too, for a program that does not draw again. */
	public void testOutputAfterAFullRowIsWidenedOnTheAlternateScreen() {
		withTerminalSized(6, 2).enterString("\033[?1049h\033[Habcdef");
		resize(8, 2).enterString("x").assertLinesAre("abcdefx ", "        ");
	}

	/** A block too wide for the new screen goes, and the cursor inside it stays on that row. */
	public void testCursorInADroppedBlockStaysOnItsRow() {
		withTerminalSized(20, 4).enterString("\033]66;w=6;ab\007\033[1;2H");
		resize(4, 4).assertCursorAt(0, 1);
	}

	/** Text printed over part of a block survives when the cursor stands on the rest of it. */
	public void testTextOverABlockIsKeptWithTheCursorInTheBlock() {
		withTerminalSized(10, 4).enterString("\033]66;s=2:w=2;ab\007\033[1;2HXY");
		String before = mTerminal.getScreen().getTranscriptText();
		resize(12, 4);
		assertEquals(before.contains("XY"), mTerminal.getScreen().getTranscriptText().contains("XY"));
	}

	/** History nothing has scrolled into takes no memory, after a change of columns as before it. */
	public void testAColumnResizeMakesRowsForTheScreenOnly() {
		withTerminalSized(6, 4).enterString("one\r\ntwo");
		resize(5, 4);
		int rows = 0;
		for (TerminalRow row : mTerminal.getScreen().mLines) if (row != null) rows++;
		assertEquals(4, rows);
		enterString("\r\n3\r\n4\r\n5").assertLinesAre("two  ", "3    ", "4    ", "5    ").assertHistoryStartsWith("one  ");
	}

	/** A short scrollback setting counts the screen's rows too, and a tiny font fits more rows than that. */
	public void testAScreenWithMoreRowsThanTheHistorySettingCanBeResized() {
		TerminalBuffer screen = new TerminalBuffer(10, 100, 80);
		screen.setChar(0, 0, 'a', TextStyle.NORMAL);
		int[] cursor = {0, 0};
		screen.resize(9, 120, 100, cursor, TextStyle.NORMAL, false);
		screen.setChar(0, 105, 'b', TextStyle.NORMAL);
		assertEquals("a", screen.getSelectedText(0, 0, 9, 5).trim());
		screen.resize(9, 130, screen.mTotalRows, cursor, TextStyle.NORMAL, false);
		assertEquals("b", screen.getSelectedText(0, 105, 9, 105));

		screen = new TerminalBuffer(10, 100, 120);
		screen.setChar(0, 105, 'b', TextStyle.NORMAL);
		assertEquals("", screen.getSelectedText(0, 0, 9, 5).trim());
	}
}
