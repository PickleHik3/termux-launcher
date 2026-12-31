package com.termux.app.chrome;

import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;

import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxProperty;
import com.termux.app.look.TrmxSurface;
import com.termux.app.look.Wearer;
import com.termux.app.terminal.PaneRetroStyle;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

/**
 * Which chrome glass is a hole in a Workspace's Wallpaper tint, as the ground strip is told it
 * (the glossary's Base chrome): in the Floating style the Dock and a docked keyboard are, as the
 * windows are; raised glass and the Docked style's chrome never are.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class ChromeGlassHostTest {

    private FakeChromeSurfaces mSurfaces;
    private ChromeGlassHost mHost;
    private Context mContext;

    @Before
    public void setUp() {
        mContext = RuntimeEnvironment.getApplication();
        mSurfaces = new FakeChromeSurfaces(mContext);
        mSurfaces.preferences = TermuxAppSharedPreferences.build(mContext, false);
        mSurfaces.trmxLooks = new StoredTrmxLookStore(new MemoryLookStore());
        mHost = new ChromeGlassHost(new ChromeRenderer(mSurfaces, null));
    }

    @Test
    public void floatingBaseChromeIsAHoleInTheWorkspaceTint() {
        mSurfaces.dockedForm = false;
        assertEquals(Boolean.TRUE, dressed(Wearer.DOCK));
        assertEquals(Boolean.TRUE, dressed(Wearer.DOCKED_KEYBOARD));
    }

    @Test
    public void raisedOrFlooredGlassIsNeverAHole() {
        mSurfaces.dockedForm = false;
        // A floating keyboard and the sheets stand over the windows; edit mode's own glass is floored.
        assertEquals(Boolean.FALSE, dressed(Wearer.FLOATING_KEYBOARD));
        assertEquals(Boolean.FALSE, dressed(Wearer.SHEET));
        assertEquals(Boolean.FALSE, dressed(Wearer.EDIT_MODE));
    }

    @Test
    public void dockedChromeKeepsTheTint() {
        mSurfaces.dockedForm = true;
        assertEquals(Boolean.FALSE, dressed(Wearer.DOCK));
        assertEquals(Boolean.FALSE, dressed(Wearer.DOCKED_KEYBOARD));
    }

    /**
     * Under a CRT the palette's card is plastic as the Dock and the keyboard are; the other sheets keep their glass,
     * and the keyboard's plastic lets some through where its own Opacity says so.
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void underACrtThePaletteIsAPieceOfTheSet() {
        RetroCaseSkin skin = new RetroCaseSkin(1f);
        RetroCase worn = RetroCase.of(PaneRetroStyle.CRT, RetroCase.Finish.INK, 0);
        skin.setCase(worn);
        mSurfaces.retroCase = skin;
        mSurfaces.dockedForm = false;
        for (TrmxSurface bar : new TrmxSurface[] {TrmxSurface.CONTROL_BAR, TrmxSurface.KEYBOARD})
            mSurfaces.trmxLooks.setOwn(bar, TrmxProperty.OPACITY, 100);
        View anchor = new View(mContext);
        Drawable palette = mHost.paletteCard(8f, anchor);
        skin.setShare(1f);
        assertEquals(worn.bed, middleOf(palette));
        assertEquals("the keyboard's", worn.bed, middleOf(mHost.glass(Wearer.DOCKED_KEYBOARD, 8f, anchor)));
        assertNotEquals("a sheet's glass", worn.bed, middleOf(mHost.glass(Wearer.SHEET, 8f, anchor)));
        skin.setShare(0f);
        assertNotEquals("on Home", worn.bed, middleOf(palette));
        skin.setShare(1f);
        mSurfaces.trmxLooks.setOwn(TrmxSurface.KEYBOARD, TrmxProperty.OPACITY, 0);
        assertNotEquals("its own Opacity", worn.bed, middleOf(mHost.glass(Wearer.DOCKED_KEYBOARD, 8f, anchor)));
        assertEquals("the Dock has another", worn.bed, middleOf(mHost.glass(Wearer.DOCK, 8f, anchor)));
    }

    /**
     * A slab held whole for its print, or over a wallpaper that cannot be read, still has a see-through Dock's glass
     * drawn under it: Android empties a picture nothing draws, and the next style would come up with no glass at all.
     */
    @Test
    public void aSlabHeldWholeForItsPrintKeepsItsGlassDrawn() {
        RetroCaseSkin skin = new RetroCaseSkin(1f);
        skin.setCase(RetroCase.of(PaneRetroStyle.CRT, RetroCase.Finish.STONE, 0));
        skin.setShare(1f);
        int[] drawn = {0};
        TrmxGlassWear.SwappingGlass glass = new TrmxGlassWear.SwappingGlass();
        glass.show(new ColorDrawable(Color.RED) {
            @Override
            public void draw(@NonNull Canvas canvas) {
                drawn[0]++;
            }
        });
        glass.setCase(skin, 8f, RetroCaseSkin.Slab.BARS, false);
        // No picture of the wallpaper: it is held nearly whole.
        skin.setGround(100, 0, 0, 4.5);
        middleOf(glass);
        assertEquals("a solid Dock spares it", 0, drawn[0]);

        skin.setOpacity(RetroCaseSkin.Slab.BARS, 0);
        assertEquals("held whole", 1f, skin.solid(RetroCaseSkin.Slab.BARS), 0f);
        middleOf(glass);
        assertEquals("a see-through one keeps it", 1, drawn[0]);
    }

    /** Under a see-through slab the glass gives up its own colour with the slide, and has it back without the case. */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void theGlassGivesUpItsOwnTintAsTheCaseComesIn() {
        ColorDrawable tint = new ColorDrawable(Color.RED);
        TrmxGlassWear.SwappingGlass glass = new TrmxGlassWear.SwappingGlass();
        glass.show(new GlassWash.Layers(new Drawable[] {tint, new ColorDrawable(Color.TRANSPARENT)}));
        RetroCaseSkin skin = new RetroCaseSkin(1f);
        glass.setCase(skin, 8f, RetroCaseSkin.Slab.BARS, false);
        middleOf(glass);
        assertEquals("no case", 255, tint.getAlpha());

        skin.setCase(RetroCase.of(PaneRetroStyle.CRT, RetroCase.Finish.INK, 0));
        skin.setOpacity(RetroCaseSkin.Slab.BARS, 30);
        skin.setShare(0.5f);
        middleOf(glass);
        assertEquals("half way in", 128, tint.getAlpha(), 1);
        skin.setShare(1f);
        middleOf(glass);
        assertEquals("in front", 0, tint.getAlpha());
        skin.setCase(null);
        middleOf(glass);
        assertEquals("taken off", 255, tint.getAlpha());
    }

    /**
     * Under a screen effect the bars and the palette are as see-through as the Dock's glass is without one: a Look's
     * Opacity or its own, every one of them alike, also one dressed before that moved.
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void underAnEffectTheBarsLetThroughWhatTheDocksOpacitySays() {
        RetroCaseSkin skin = new RetroCaseSkin(1f);
        RetroCase worn = RetroCase.of(PaneRetroStyle.CRT, RetroCase.Finish.INK, 0);
        skin.setCase(worn);
        skin.setShare(1f);
        mSurfaces.retroCase = skin;
        View anchor = new View(mContext);
        Drawable before = mHost.glass(Wearer.DOCK, 8f, anchor);
        Drawable palette = mHost.paletteCard(8f, new View(mContext));
        int look = middleOf(before);
        assertNotEquals("the Look's", worn.bed, look);

        mSurfaces.trmxLooks.setOwn(TrmxSurface.CONTROL_BAR, TrmxProperty.OPACITY, 0);
        int thin = middleOf(mHost.glass(Wearer.DOCK, 8f, new View(mContext)));
        assertTrue("less Opacity, more of the white under it", Color.red(thin) > Color.red(look));
        assertEquals("one dressed before", thin, middleOf(before));
        assertNotEquals("the palette", worn.bed, middleOf(palette));

        mSurfaces.trmxLooks.setOwn(TrmxSurface.CONTROL_BAR, TrmxProperty.OPACITY, 100);
        mHost.glass(Wearer.DOCK, 8f, anchor);
        assertEquals("whole", worn.bed, middleOf(before));
    }

    /** The keyboard reads its colours when it is told to: also where a pale wallpaper only has a dark case held solid. */
    @Test
    public void anotherGroundIsToldAlsoWhereTheCaseStaysTheSame() {
        RetroCaseSkin skin = new RetroCaseSkin(1f);
        RetroCase graphite = RetroCase.of(PaneRetroStyle.CRT_GREEN, RetroCase.Finish.GRAPHITE, 0);
        skin.setCase(graphite);
        int[] told = {0};
        skin.setOnPrintChanged(() -> told[0]++);
        skin.setOpacity(RetroCaseSkin.Slab.BARS, 0);
        skin.setGround(0, Color.BLACK, Color.BLACK, 4.5);
        int before = told[0];
        float thin = skin.solid(RetroCaseSkin.Slab.BARS);
        skin.setGround(0, Color.WHITE, Color.WHITE, 4.5);
        assertTrue("held more solid", skin.solid(RetroCaseSkin.Slab.BARS) > thin);
        assertEquals("the case is the same", graphite, skin.worn());
        assertEquals(before + 1, told[0]);
        skin.setGround(0, Color.WHITE, Color.WHITE, 4.5);
        assertEquals("the same again", before + 1, told[0]);
    }

    /** The bars are dressed before the wallpaper is first read, and nothing dresses them again once it is. */
    @Test
    public void aWallpaperReadAfterTheBarsAreDressedIsTakenWhenTheyAreInkedAgain() {
        RetroCaseSkin skin = new RetroCaseSkin(1f);
        skin.setCase(RetroCase.of(PaneRetroStyle.CRT_GREEN, RetroCase.Finish.GRAPHITE, 0));
        mSurfaces.retroCase = skin;
        mSurfaces.bar = new View(mContext);
        mSurfaces.trmxLooks.setOwn(TrmxSurface.CONTROL_BAR, TrmxProperty.OPACITY, 0);
        mHost.glass(Wearer.DOCK, 8f, new View(mContext));
        assertEquals("no bar laid out yet", RetroCase.slab(0), skin.solid(RetroCaseSkin.Slab.BARS), 0f);

        mSurfaces.bar.layout(0, 0, 400, 100);
        mSurfaces.wallpaperSampleable = false;
        skin.readGround();
        assertEquals(RetroCase.slab(94), skin.solid(RetroCaseSkin.Slab.BARS), 0f);
    }

    /** With no picture of the wallpaper to read, the plastic covers it as far as the glass without an effect does. */
    @Test
    public void overAWallpaperThatCannotBeReadTheBarsStayNearlyWhole() {
        RetroCaseSkin skin = new RetroCaseSkin(1f);
        skin.setCase(RetroCase.of(PaneRetroStyle.CRT, RetroCase.Finish.INK, 0));
        mSurfaces.retroCase = skin;
        mSurfaces.bar = new View(mContext);
        mSurfaces.bar.layout(0, 0, 400, 100);
        mSurfaces.trmxLooks.setOwn(TrmxSurface.CONTROL_BAR, TrmxProperty.OPACITY, 0);

        mHost.glass(Wearer.DOCK, 8f, new View(mContext));
        assertEquals(RetroCase.slab(0), skin.solid(RetroCaseSkin.Slab.BARS), 0f);
        mSurfaces.wallpaperSampleable = false;
        mHost.glass(Wearer.DOCK, 8f, new View(mContext));
        assertEquals(RetroCase.slab(94), skin.solid(RetroCaseSkin.Slab.BARS), 0f);
    }

    /**
     * The Docked sheet runs on behind the keyboard, whose see-through bed is the plastic there, so the sheet's own
     * gives way as the keyboard covers it; at full Opacity the sheet is whole.
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void theDocksSheetGivesWayUnderASeeThroughKeyboardOnly() {
        RetroCaseSkin skin = new RetroCaseSkin(1f);
        RetroCase worn = RetroCase.of(PaneRetroStyle.CRT, RetroCase.Finish.INK, 0);
        skin.setCase(worn);
        skin.setShare(1f);
        mSurfaces.retroCase = skin;
        View anchor = new View(mContext);
        mSurfaces.trmxLooks.setOwn(TrmxSurface.CONTROL_BAR, TrmxProperty.OPACITY, 100);
        Drawable whole = mHost.glass(Wearer.DOCK, 0f, anchor);
        GlassFoot.apply(whole, 40, 1f);
        assertEquals("whole behind the keyboard", worn.bed, middleOf(whole));

        mSurfaces.trmxLooks.setOwn(TrmxSurface.CONTROL_BAR, TrmxProperty.OPACITY, 0);
        Drawable sheet = mHost.glass(Wearer.DOCK, 0f, anchor);
        int down = middleOf(sheet);
        assertNotEquals("see-through itself", worn.bed, down);
        GlassFoot.apply(sheet, 40, 1f);
        assertNotEquals("the keyboard is up", down, middleOf(sheet));
        GlassFoot.apply(sheet, 20, 1f);
        assertEquals("the Dock over it stays as it was", down, middleOf(sheet));
    }

    /** The widget picker's glass lays no ground, so its words are judged on the wallpaper under its own fill alone. */
    @Test
    public void editModesWordsAreJudgedWithoutThePagesTint() {
        android.app.Activity activity = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
        View sheet = new View(activity);
        activity.setContentView(sheet);
        sheet.layout(0, 0, 100, 100);
        com.termux.app.glass.GlassService service = new com.termux.app.glass.GlassService(null);
        com.termux.app.glass.GlassService.install(activity.getWindow().getDecorView(), service);
        float[] judgedAt = {-1f};
        service.setInkEngine(new com.termux.app.glass.GlassService.InkEngine() {
            @Override public int ink(android.graphics.Rect rect, float opacity, int tintRgb, boolean overGround,
                                     int themeInk) {
                judgedAt[0] = opacity;
                return overGround ? 0xFFFF0000 : 0xFF00FF00;
            }

            @Override public int face(android.graphics.Rect rect, float opacity, int tintRgb) { return 0; }
        });
        assertEquals(0xFF00FF00, mHost.editSheetGlass().ink(sheet, 0xFF808080));
        assertEquals(mSurfaces.trmxLooks.wear(Wearer.EDIT_MODE).opacityPercent / 100f, judgedAt[0], 0.001f);
    }

    /** The colour {@code drawn} leaves on white in its middle, where the slab's light and shade meet. */
    private static int middleOf(Drawable drawn) {
        Bitmap on = Bitmap.createBitmap(60, 60, Bitmap.Config.ARGB_8888);
        on.eraseColor(0xFFFFFFFF);
        drawn.setBounds(0, 0, 60, 60);
        drawn.draw(new Canvas(on));
        return on.getPixel(30, 30);
    }

    /** What the ground strip is told for a card {@code wearer} wears. */
    private Boolean dressed(Wearer wearer) {
        View anchor = new View(mContext);
        mHost.glass(wearer, 24f, anchor);
        return mSurfaces.chromeCards.get(anchor);
    }
}
