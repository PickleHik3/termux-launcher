package com.termux.app.chrome;

import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;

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
     * and the keyboard's plastic lets some through where its own Opacity is set.
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void underACrtThePaletteIsAPieceOfTheSet() {
        RetroCaseSkin skin = new RetroCaseSkin(1f);
        RetroCase worn = RetroCase.of(PaneRetroStyle.CRT, RetroCase.Finish.INK, 0);
        skin.setCase(worn);
        mSurfaces.retroCase = skin;
        mSurfaces.dockedForm = false;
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
        assertNotEquals("its own Opacity set", worn.bed, middleOf(mHost.glass(Wearer.DOCKED_KEYBOARD, 8f, anchor)));
        assertEquals("the Dock keeps its own", worn.bed, middleOf(mHost.glass(Wearer.DOCK, 8f, anchor)));
    }

    /**
     * The Docked sheet runs on behind the keyboard. Where its Opacity is set the keyboard's see-through bed is the
     * plastic there, so the sheet's own gives way as the keyboard covers it; not set, the sheet is whole.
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
        Drawable whole = mHost.glass(Wearer.DOCK, 0f, anchor);
        GlassFoot.apply(whole, 40, 1f);
        assertEquals("not set: whole behind the keyboard", worn.bed, middleOf(whole));

        mSurfaces.trmxLooks.setOwn(TrmxSurface.CONTROL_BAR, TrmxProperty.OPACITY, 0);
        Drawable sheet = mHost.glass(Wearer.DOCK, 0f, anchor);
        assertEquals("the keyboard is down", worn.bed, middleOf(sheet));
        GlassFoot.apply(sheet, 40, 1f);
        assertNotEquals("the keyboard is up", worn.bed, middleOf(sheet));
        GlassFoot.apply(sheet, 20, 1f);
        assertEquals("the Dock over it stays whole", worn.bed, middleOf(sheet));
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
