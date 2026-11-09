package com.termux.app.terminal.inappkeyboard.places;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Where the places dock's cells stand, in the dock's own pixels. The four place columns share the
 * width evenly; a column's glyph is the bottom cell and its window cells stack upward from it.
 * The dock's height decides how many window cells fit, which is the model's capacity. Pure, so the
 * hit test the finger rides is checked without a view.
 */
public final class PlacesDockLayout {

    public static final int COLUMNS = 4;

    private final float mWidth;
    private final float mHeight;
    private final float mCellHeight;
    private final float mPad;

    public PlacesDockLayout(float width, float height, float cellHeight, float padding) {
        mWidth = width;
        mHeight = height;
        mCellHeight = cellHeight;
        mPad = padding;
    }

    /**
     * How many window cells fit above the glyph row in a dock {@code height} tall: what is left
     * after the padding and the glyph row, in whole cells.
     */
    public static int capacity(float height, float cellHeight, float padding) {
        if (cellHeight <= 0f) return 0;
        return Math.max(0, (int) Math.floor((height - 2f * padding - cellHeight) / cellHeight));
    }

    /** The height a dock needs to show a column of {@code windowCells} above its glyph row. */
    public static float heightFor(int windowCells, float cellHeight, float padding) {
        return 2f * padding + (windowCells + 1) * cellHeight;
    }

    public int capacity() {
        return capacity(mHeight, mCellHeight, mPad);
    }

    public float columnWidth() {
        return (mWidth - 2f * mPad) / COLUMNS;
    }

    public float cellHeight() {
        return mCellHeight;
    }

    /** The cell's left edge: {@code column} 0..3. */
    public float left(int column) {
        return mPad + column * columnWidth();
    }

    /** The cell's top edge: {@code row} 0 is the glyph, 1 the window nearest it, and so on up. */
    public float top(int row) {
        return mHeight - mPad - (row + 1) * mCellHeight;
    }

    /**
     * The cell under a point, or null when it is over no cell (the padding, the empty part of a
     * short column, or outside the dock).
     */
    @Nullable
    public PlacesDockModel.Cell cellAt(@NonNull PlacesDockModel model, float x, float y) {
        if (x < mPad || x >= mWidth - mPad || y >= mHeight - mPad) return null;
        int column = (int) ((x - mPad) / columnWidth());
        if (column < 0 || column >= COLUMNS) return null;
        int row = (int) Math.floor((mHeight - mPad - y) / mCellHeight);
        if (row < 0) return null;
        PlacesDockModel.Column col = model.columns().get(column);
        if (row == 0) return col.glyph;
        return row - 1 < col.cells.size() ? col.cells.get(row - 1) : null;
    }

    /** The column a cell is in, 0..3. */
    public static int columnOf(@NonNull PlacesDockModel.Cell cell) {
        return cell.place.ordinal();
    }

    /** The row of a cell in its column: 0 for the glyph, then 1.. up. */
    public static int rowOf(@NonNull PlacesDockModel model, @NonNull PlacesDockModel.Cell cell) {
        PlacesDockModel.Column col = model.column(cell.place);
        if (cell == col.glyph) return 0;
        int i = col.cells.indexOf(cell);
        return i < 0 ? -1 : i + 1;
    }
}
