package com.termux.app.controlbar;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.termux.R;
import com.termux.app.chrome.surface.PhysicalSurface;
import com.termux.app.chrome.surface.PhysicalSurfaceDrawable;
import com.termux.app.chrome.surface.PhysicalSurfaceViews;
import com.termux.app.overview.StackOverviewModel;
import com.termux.app.overview.WindowCard;
import com.termux.app.tiling.Bays;
import com.termux.app.tiling.WindowKind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The navigator's screen (#495, board "Navigator map"): a small map of the launcher floating over
 * the place in front, and the joystick at the thumb when it was held open. Places run up and down
 * as pills, each with its glyph and name (Home, a Workspace's number and its window's glyph, New),
 * the picked one larger with an accent outline. Home's row holds its pages beside its pill (the
 * Assistant left of Home 1, Home 2 onward right); the picked Workspace's row holds its windows,
 * each drawn as the bar's pips draw them ({@link TileMiniature}: its bay's tiling with its own tile
 * filled, or its app glyph when it fills its bay alone). The page or window showing now is filled
 * with the accent; the pick wears an accent outline. Every pill, tile and the joystick stand on the
 * shared {@link PhysicalSurface}, so the screen registers no glass. The view only applies what
 * {@link Switcher} decides ({@link SwitcherMap}); it draws when a step changes it and never at rest.
 */
@SuppressLint("ViewConstructor")
final class SwitcherView extends FrameLayout {

    /** The joystick's knob radius, in dp; it follows the finger, held on the ring. */
    static final float KNOB_R_DP = 18f;
    /** A pill's or tile's glyph, and the gap between a pill's glyph and its name, in dp. */
    static final float GLYPH_DP = 18f;
    static final float GLYPH_GAP_DP = 7f;
    /** The names' size, sp (the board's 13 px). */
    static final float TEXT_SP = 13f;
    /** A window tile's miniature against the bar's pip's (#486): the same shape, this much larger. */
    static final float MINIATURE_SCALE = 2f;
    /** The accent outline of the picked pill or tile, in dp. */
    static final float PICK_RIM_DP = 2f;

    /** What the screen wears beyond the theme's surface. */
    interface Style {
        int accent();

        @Nullable Drawable appIcon(@NonNull String appId);

        /** The bay a window tile stands for (ADR 0048); null for a window alone. */
        @Nullable default Bays.Shape bayOf(long windowId) {
            return null;
        }
    }

    /** What a touch on the screen asks, when it was opened with no finger. */
    interface Listener {
        /** A tap on place {@code place}'s pill (stop -1), or on stop {@code stop} of its row. */
        void onTap(int place, int stop);

        /** A tap outside the pills and tiles. */
        void onDismiss();
    }

    /** A place pill's face: a glyph before the name, the name, a glyph after it. */
    private static final class Face {
        @Nullable final Drawable lead;
        @NonNull final String text;
        @Nullable final Drawable trail;
        float contentPx;

        Face(@Nullable Drawable lead, @NonNull String text, @Nullable Drawable trail) {
            this.lead = lead;
            this.text = text;
            this.trail = trail;
        }
    }

    @NonNull private final Style mStyle;
    @NonNull private final Listener mListener;
    private final float mDensity;
    @NonNull private final PhysicalSurface.Spec mSpec;
    @NonNull private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mDashed = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final TextPaint mText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final RectF mRect = new RectF();
    @NonNull private final Path mPath = new Path();
    @NonNull private final float[] mBox = new float[4];
    @NonNull private final float[] mTile = new float[4];
    @Nullable private final Drawable mHome;
    @Nullable private final Drawable mAiGlyph;
    @Nullable private final Drawable mAdd;
    @NonNull private List<StackOverviewModel.Row> mRows = Collections.emptyList();
    @NonNull private SwitcherMap.Row[] mMapRows = new SwitcherMap.Row[0];
    @NonNull private Face[] mFaces = new Face[0];
    /** The place in front and its stop showing now (-1 for none). */
    private int mFrontPlace = -1;
    private int mShowingStop = -1;
    @Nullable private SwitcherMap.Layout mLayout;
    private int mPlace = -1;
    private int mStop = -1;
    @NonNull private JoystickSteps.Dir mKnob = JoystickSteps.Dir.NONE;
    /** The surfaces under the pills, the tiles and the joystick, reused step to step. */
    @NonNull private final List<PhysicalSurfaceDrawable> mSurfaces = new ArrayList<>();
    private int mSurfaceCount;
    /** The window tiles' glyphs and miniatures, by window, built once per opening. */
    @NonNull private final java.util.Map<Long, Drawable> mGlyphs = new java.util.HashMap<>();
    @NonNull private final java.util.Map<Long, TileMiniature> mMiniatures = new java.util.HashMap<>();
    /** The windows whose glyph is their app's own icon, drawn in its own colours. */
    @NonNull private final java.util.Set<Long> mOwnIcons = new java.util.HashSet<>();
    private boolean mHeld;
    /** The knob's offset from the joystick's centre, px: the finger's, held on the ring. */
    private float mKnobDx;
    private float mKnobDy;

    SwitcherView(@NonNull Context context, @NonNull Style style, @NonNull Listener listener) {
        super(context);
        mStyle = style;
        mListener = listener;
        mDensity = context.getResources().getDisplayMetrics().density;
        mSpec = PhysicalSurfaceViews.spec(context, PhysicalSurface.Level.RAISED);
        setClipChildren(false);
        setWillNotDraw(false);
        mText.setColor(mSpec.ink);
        mText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        mText.setTextAlign(Paint.Align.LEFT);
        mText.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, TEXT_SP,
            context.getResources().getDisplayMetrics()));
        mStroke.setStyle(Paint.Style.STROKE);
        mDashed.setStyle(Paint.Style.STROKE);
        mDashed.setStrokeWidth(1.5f * mDensity);
        mDashed.setColor(withAlpha(mSpec.ink, 0xB3));
        mDashed.setPathEffect(new DashPathEffect(new float[] {4f * mDensity, 3f * mDensity}, 0f));
        mHome = glyph(context, R.drawable.ic_ms_home);
        mAiGlyph = glyph(context, R.drawable.ic_ms_auto_awesome);
        mAdd = glyph(context, R.drawable.ic_symbol_add);
    }

    @Nullable
    private static Drawable glyph(@NonNull Context context, int res) {
        Drawable d = ContextCompat.getDrawable(context, res);
        return d == null ? null : d.mutate();
    }

    /**
     * The places for this opening: {@code rows} as the map reads them ({@code mapRows} carry
     * their stops), place {@code frontPlace} in front with stop {@code showingStop} of it showing
     * (-1 for none). Builds each pill's face once; {@link #contentPx} then gives its width.
     */
    void setPlaces(@NonNull List<StackOverviewModel.Row> rows, @NonNull SwitcherMap.Row[] mapRows,
                   int frontPlace, int showingStop) {
        mRows = rows;
        mMapRows = mapRows;
        mFrontPlace = frontPlace;
        mShowingStop = showingStop;
        Context context = getContext();
        float glyph = GLYPH_DP * mDensity;
        float glyphGap = GLYPH_GAP_DP * mDensity;
        mFaces = new Face[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            StackOverviewModel.Row row = rows.get(i);
            Face face;
            if (row.isHome()) {
                face = new Face(mHome, context.getString(R.string.overview_stack_home), null);
            } else if (row.waiting) {
                face = new Face(mAdd, context.getString(R.string.switcher_new_workspace), null);
            } else {
                Drawable kind = row.frontKind == null ? null
                    : glyph(context, WindowCard.kindIcon(row.frontKind));
                String number = String.valueOf(row.place.workspaceNumber());
                face = new Face(null, row.name == null ? number : number + " " + row.name, kind);
            }
            float glyphs = (face.lead != null ? glyph + glyphGap : 0f) + (face.trail != null ? glyph + glyphGap : 0f);
            float room = Math.max(0f, SwitcherMap.maxContentPx(mDensity) - glyphs);
            String text = TextUtils.ellipsize(face.text, mText, room, TextUtils.TruncateAt.END).toString();
            Face cut = text.equals(face.text) ? face : new Face(face.lead, text, face.trail);
            cut.contentPx = glyphs + mText.measureText(cut.text);
            mFaces[i] = cut;
        }
        mGlyphs.clear();
        mMiniatures.clear();
        mOwnIcons.clear();
    }

    /** Place {@code place}'s pill content at rest, px. */
    float contentPx(int place) {
        return place >= 0 && place < mFaces.length ? mFaces[place].contentPx : 0f;
    }

    /** Shows {@code layout} with place {@code place} and stop {@code stop} of it picked, the knob pushed {@code knob}. */
    void bind(@NonNull SwitcherMap.Layout layout, int place, int stop, @NonNull JoystickSteps.Dir knob) {
        mLayout = layout;
        mPlace = place;
        mStop = stop;
        mKnob = knob;
        mSurfaceCount = 0;
        for (SwitcherMap.Box box : layout.places) surface(box.left, box.top, box.right, box.bottom);
        for (SwitcherMap.Tile tile : layout.tiles) surface(tile.box.left, tile.box.top, tile.box.right, tile.box.bottom);
        if (layout.joyR > 0f) {
            surface(layout.joyX - layout.joyR, layout.joyY - layout.joyR,
                layout.joyX + layout.joyR, layout.joyY + layout.joyR);
        }
        invalidate();
    }

    /** The next pooled surface, standing on ({@code l}, {@code t}, {@code r}, {@code b}). */
    private void surface(float l, float t, float r, float b) {
        if (mSurfaceCount == mSurfaces.size()) {
            // Fully round: the drawable clamps its corner to half the shorter side.
            mSurfaces.add(new PhysicalSurfaceDrawable(mSpec, Float.MAX_VALUE / 4f, mDensity));
        }
        PhysicalSurfaceDrawable surface = mSurfaces.get(mSurfaceCount++);
        int[] insets = PhysicalSurfaceViews.insetsPx(mSpec, mDensity);
        surface.setBounds(Math.round(l) - insets[0], Math.round(t) - insets[1],
            Math.round(r) + insets[2], Math.round(b) + insets[3]);
    }

    /** The knob follows the finger to ({@code dx}, {@code dy}) from the centre, already on the ring; draws only. */
    void setKnobOffset(float dx, float dy) {
        if (dx == mKnobDx && dy == mKnobDy) return;
        mKnobDx = dx;
        mKnobDy = dy;
        invalidate();
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        super.dispatchDraw(canvas);
        SwitcherMap.Layout layout = mLayout;
        if (layout == null) return;
        int ink = mSpec.ink;
        int accent = mStyle.accent();
        int k = 0;
        for (int i = 0; i < layout.places.length; i++) {
            SwitcherMap.Box box = layout.places[i];
            int place = layout.firstPlace + i;
            if (k < mSurfaceCount) mSurfaces.get(k++).draw(canvas);
            drawPill(canvas, box, place, ink, accent);
        }
        for (SwitcherMap.Tile tile : layout.tiles) {
            if (k < mSurfaceCount) mSurfaces.get(k++).draw(canvas);
            drawTile(canvas, tile, ink, accent);
        }
        if (layout.joyR > 0f) {
            if (k < mSurfaceCount) mSurfaces.get(k).draw(canvas);
            drawJoystick(canvas, layout, ink, accent);
        }
    }

    private void drawPill(@NonNull Canvas canvas, @NonNull SwitcherMap.Box box, int place, int ink, int accent) {
        if (place < 0 || place >= mFaces.length) return;
        boolean picked = place == mPlace;
        mRect.set(box.left, box.top, box.right, box.bottom);
        float r = box.height() / 2f;
        StackOverviewModel.Row row = mRows.get(place);
        if (picked) rim(canvas, r, accent, PICK_RIM_DP * mDensity);
        else if (row.waiting) dashed(canvas, r);
        Face face = mFaces[place];
        float scale = picked ? SwitcherMap.PICKED_SCALE : 1f;
        float glyph = GLYPH_DP * mDensity * scale;
        float gap = GLYPH_GAP_DP * mDensity * scale;
        float base = mText.getTextSize();
        mText.setTextSize(base * scale);
        float textW = mText.measureText(face.text);
        float content = (face.lead != null ? glyph + gap : 0f) + textW + (face.trail != null ? gap + glyph : 0f);
        float x = box.centerX() - content / 2f;
        float cy = box.centerY();
        if (face.lead != null) {
            drawGlyph(canvas, face.lead, x, cy, glyph, ink);
            x += glyph + gap;
        }
        mText.setColor(ink);
        canvas.drawText(face.text, x, cy - (mText.ascent() + mText.descent()) / 2f, mText);
        x += textW;
        if (face.trail != null) drawGlyph(canvas, face.trail, x + gap, cy, glyph, ink);
        mText.setTextSize(base);
    }

    private void drawTile(@NonNull Canvas canvas, @NonNull SwitcherMap.Tile tile, int ink, int accent) {
        if (tile.place < 0 || tile.place >= mRows.size()) return;
        SwitcherMap.Box box = tile.box;
        mRect.set(box.left, box.top, box.right, box.bottom);
        float r = box.height() / 2f;
        boolean showing = tile.place == mFrontPlace && tile.stop == mShowingStop;
        boolean picked = tile.place == mPlace && tile.stop == mStop;
        if (showing) {
            mFill.setColor(accent);
            canvas.drawRoundRect(mRect, r, r, mFill);
        }
        if (picked) rim(canvas, r, showing ? mSpec.ink : accent, PICK_RIM_DP * mDensity);
        int faceInk = showing ? WindowPips.onAccent(accent) : ink;
        float glyph = GLYPH_DP * mDensity;
        StackOverviewModel.Row row = mRows.get(tile.place);
        SwitcherMap.Row mapRow = mMapRows[tile.place];
        if (mapRow.home) {
            int page = mapRow.pageOf(tile.stop);
            if (page == ThumbHome.AI) {
                if (mAiGlyph != null) drawGlyph(canvas, mAiGlyph, box.centerX() - glyph / 2f, box.centerY(), glyph, faceInk);
            } else {
                mText.setColor(faceInk);
                String number = String.valueOf(page + 1);
                canvas.drawText(number, box.centerX() - mText.measureText(number) / 2f,
                    box.centerY() - (mText.ascent() + mText.descent()) / 2f, mText);
            }
            return;
        }
        if (tile.stop < 0 || tile.stop >= row.cards.size()) return;
        StackOverviewModel.Card card = row.cards.get(tile.stop);
        TileMiniature tiles = miniatureOf(card.windowId);
        int own = tiles == null ? -1 : tiles.tileOf(card.windowId);
        if (tiles == null || own < 0 || tiles.alone()) {
            Drawable g = glyphOf(card);
            // A Linux app's own icon keeps its colours; a kind's glyph wears the ink.
            if (g != null) drawGlyph(canvas, g, box.centerX() - glyph / 2f, box.centerY(), glyph, faceInk,
                !mOwnIcons.contains(card.windowId));
            return;
        }
        drawMiniature(canvas, tiles, own, box, faceInk);
    }

    /** The bay's tiling small in the tile, as a pip draws it: its own tile filled, the others outlined. */
    private void drawMiniature(@NonNull Canvas canvas, @NonNull TileMiniature tiles, int own,
                               @NonNull SwitcherMap.Box box, int ink) {
        WindowPips.miniatureBox(box.centerX(), box.centerY(), MINIATURE_SCALE, mDensity, mBox);
        float gap = WindowPips.TILE_GAP_DP * mDensity * MINIATURE_SCALE;
        float corner = WindowPips.TILE_CORNER_DP * mDensity * MINIATURE_SCALE;
        mStroke.setStrokeWidth(WindowPips.OUTLINE_DP * mDensity);
        mStroke.setColor(withAlpha(ink, Math.round(255 * WindowPips.OUTLINE_INK)));
        mFill.setColor(ink);
        if (tiles.outlined()) {
            for (int t = 0; t < tiles.count(); t++) {
                tiles.placeTile(t, mBox[0], mBox[1], mBox[2], mBox[3], gap, mTile);
                if (t == own) {
                    canvas.drawRoundRect(mTile[0], mTile[1], mTile[2], mTile[3], corner, corner, mFill);
                } else {
                    float half = mStroke.getStrokeWidth() / 2f;
                    canvas.drawRoundRect(mTile[0] + half, mTile[1] + half, mTile[2] - half, mTile[3] - half,
                        corner, corner, mStroke);
                }
            }
        } else {
            canvas.drawRoundRect(mBox[0], mBox[1], mBox[2], mBox[3], corner, corner, mStroke);
            tiles.placeOwn(own, mBox[0], mBox[1], mBox[2], mBox[3],
                WindowPips.LEAST_TILE_DP * mDensity * MINIATURE_SCALE, mTile);
            canvas.drawRoundRect(mTile[0], mTile[1], mTile[2], mTile[3], corner, corner, mFill);
        }
    }

    /** Window {@code windowId}'s bay miniature, built once; null for a window in no bay. */
    @Nullable
    private TileMiniature miniatureOf(long windowId) {
        if (mMiniatures.containsKey(windowId)) return mMiniatures.get(windowId);
        Bays.Shape bay = mStyle.bayOf(windowId);
        TileMiniature tiles = bay == null ? null : TileMiniature.of(Collections.singletonList(bay));
        mMiniatures.put(windowId, tiles);
        return tiles;
    }

    /** A window's glyph: a Linux app's own icon, else its kind's; built once. */
    @Nullable
    private Drawable glyphOf(@NonNull StackOverviewModel.Card card) {
        if (mGlyphs.containsKey(card.windowId)) return mGlyphs.get(card.windowId);
        Drawable own = card.appId != null && card.kind == WindowKind.LINUX_APP ? mStyle.appIcon(card.appId) : null;
        if (own != null) mOwnIcons.add(card.windowId);
        else own = glyph(getContext(), WindowCard.kindIcon(card.kind));
        mGlyphs.put(card.windowId, own);
        return own;
    }

    private void drawGlyph(@NonNull Canvas canvas, @NonNull Drawable glyph, float left, float cy, float size, int color) {
        drawGlyph(canvas, glyph, left, cy, size, color, true);
    }

    private void drawGlyph(@NonNull Canvas canvas, @NonNull Drawable glyph, float left, float cy, float size,
                           int color, boolean tint) {
        int l = Math.round(left);
        int t = Math.round(cy - size / 2f);
        int s = Math.round(size);
        glyph.setBounds(l, t, l + s, t + s);
        if (tint) glyph.setTint(color);
        glyph.draw(canvas);
    }

    private void rim(@NonNull Canvas canvas, float r, int color, float width) {
        mStroke.setColor(color);
        mStroke.setStrokeWidth(width);
        float half = width / 2f;
        mRect.inset(half, half);
        canvas.drawRoundRect(mRect, r - half, r - half, mStroke);
        mRect.inset(-half, -half);
    }

    private void dashed(@NonNull Canvas canvas, float r) {
        float half = mDashed.getStrokeWidth() / 2f;
        mRect.inset(half, half);
        canvas.drawRoundRect(mRect, r - half, r - half, mDashed);
        mRect.inset(-half, -half);
    }

    /** The ring, its four ways and the knob, pushed the way of the last step. */
    private void drawJoystick(@NonNull Canvas canvas, @NonNull SwitcherMap.Layout layout, int ink, int accent) {
        float cx = layout.joyX;
        float cy = layout.joyY;
        float tip = layout.joyR - 8f * mDensity;
        float half = 4f * mDensity;
        mFill.setColor(withAlpha(ink, 0x80));
        triangle(canvas, cx, cy - tip, 0f, -1f, half);
        triangle(canvas, cx, cy + tip, 0f, 1f, half);
        triangle(canvas, cx - tip, cy, -1f, 0f, half);
        triangle(canvas, cx + tip, cy, 1f, 0f, half);
        float kx = cx + mKnobDx;
        float ky = cy + mKnobDy;
        float kr = KNOB_R_DP * mDensity;
        mFill.setColor(withAlpha(accent, 0x4D));
        canvas.drawCircle(kx, ky, kr, mFill);
        mStroke.setColor(mKnob == JoystickSteps.Dir.NONE ? withAlpha(ink, 0xD9) : accent);
        mStroke.setStrokeWidth(2f * mDensity);
        canvas.drawCircle(kx, ky, kr, mStroke);
    }

    /** A small arrowhead at ({@code x}, {@code y}) pointing ({@code dx}, {@code dy}). */
    private void triangle(@NonNull Canvas canvas, float x, float y, float dx, float dy, float half) {
        mPath.reset();
        mPath.moveTo(x + dx * half, y + dy * half);
        mPath.lineTo(x - dx * half - dy * half, y - dy * half - dx * half);
        mPath.lineTo(x - dx * half + dy * half, y - dy * half + dx * half);
        mPath.close();
        canvas.drawPath(mPath, mFill);
    }

    /** A place's name, as the Overview reads it. */
    @NonNull
    static String label(@NonNull Context context, @NonNull StackOverviewModel.Row row) {
        if (row.isHome()) return context.getString(R.string.overview_stack_home);
        if (row.waiting) return context.getString(R.string.overview_stack_new_workspace);
        int number = row.place.workspaceNumber();
        return row.name != null
            ? context.getString(R.string.overview_stack_workspace_named, number, row.name)
            : context.getString(R.string.overview_stack_workspace, number);
    }

    /** A window's short title, or its kind's name when it has none. */
    @NonNull
    static String windowLabel(@NonNull Context context, @NonNull StackOverviewModel.Card card) {
        return WindowMenuView.windowName(context, card.name, card.kind);
    }

    /** A face behind the ink when there is no glass: the ink's opposite, mostly opaque (the quick reply's card). */
    static int scrim(int ink) {
        int r = (ink >> 16) & 0xFF;
        int g = (ink >> 8) & 0xFF;
        int b = ink & 0xFF;
        boolean light = (r * 299 + g * 587 + b * 114) / 1000 > 128;
        return light ? 0xD9202020 : 0xD9F4F4F4;
    }

    /** Opened with no finger: taps go to pills and tiles, a touch outside dismisses. */
    void holdOpen() {
        mHeld = true;
    }

    boolean held() {
        return mHeld;
    }

    /** The picked place and stop now, for tests: {place, stop}. */
    @NonNull
    int[] pick() {
        return new int[] {mPlace, mStop};
    }

    /** The map shown now, for tests; null before the first bind. */
    @Nullable
    SwitcherMap.Layout layout() {
        return mLayout;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent event) {
        if (event.getActionMasked() != MotionEvent.ACTION_UP) return true;
        SwitcherMap.Layout layout = mLayout;
        int place = layout == null ? -1 : layout.placeAt(event.getX(), event.getY());
        int tile = layout == null || place >= 0 ? -1 : layout.tileAt(event.getX(), event.getY());
        if (place >= 0) mListener.onTap(place, -1);
        else if (tile >= 0) mListener.onTap(layout.tiles[tile].place, layout.tiles[tile].stop);
        else mListener.onDismiss();
        return true;
    }

    @Override
    public boolean onInterceptTouchEvent(@NonNull MotionEvent event) {
        // Held open, the screen takes every touch itself so a tap on a pill picks it.
        return mHeld;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }
}
