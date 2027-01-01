package com.termux.app.chrome;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.app.page.PageKind;
import com.termux.app.page.PlaceSide;
import com.termux.app.terminal.TerminalSurfacePolicy;
import com.termux.app.wall.PaneWallLayout;
import com.termux.app.wall.PaneWallPolicy;
import com.termux.app.window.FramePipeline;
import com.termux.app.window.FrameStep;

import java.util.List;
import java.util.function.IntSupplier;
import java.util.function.Predicate;

/**
 * What stands behind the windows: each page's ground, the Wallpaper tint round a Workspace's
 * windows, what a bare window runs on to the screen's edges, and the colour under a Linux window
 * that made room for the keyboard. It keeps {@link GroundStripView}, which draws all of it, in step
 * with the wall, the stack and the window in front, and says when what stands on the ground has to
 * be read again. One per window.
 *
 * <p>With Show wallpaper off the strip is hidden and the ground is one colour ({@link #cover}).
 */
public final class ScreenGround {

    /** The window the ground lies in: what it is told by its settings, and who stands on it. */
    public interface Host {
        /** Whether the wallpaper shows behind everything (Show wallpaper). */
        boolean wallpaperShows();

        /** Whether glass is drawn from a Live picture, which sees the ground at any blur. */
        boolean liveBlur();

        /** The Workspaces' Wallpaper tint, percent. */
        int workspaceTintPercent();

        /** Home's Wallpaper tint, percent. */
        int homeTintPercent();

        /** The colour of the window itself, under everything, where no wallpaper shows. */
        @ColorInt int baseColour();

        /** The screen rect the wallpaper's frame covers. */
        @NonNull Rect wallpaperRect();

        /** The kinds of the wall's cells in cell order; null before the wall has its pages. */
        @Nullable List<PageKind> cells();

        /** The cell in front, of {@link #cells}. */
        int cell();

        /** Writes where the control bar stands on screen; false without one. Allocates nothing. */
        boolean barRect(@NonNull Rect into);

        /** How long the Workspaces take to fade in where one is gone to without a slide, ms. */
        long arrivalFadeMs();

        /** The window in front turned bare or got its frame back. */
        void onBareTurned();

        /** The ground at rest is another: every ink measured on it is stale, the bar's own with {@code underBar}. */
        void onGroundChanged(boolean underBar);

        /** The ground was looked at again at rest, changed or not. */
        void onGroundRead();
    }

    /** The glass the panes wear on the stored frame, which a bare window's screen wears too. */
    public interface Glass {
        /** Whether there is a wallpaper picture glass may sample. */
        boolean sampleable();

        /** What a pane wearing {@code ground} has for glass; null before it can be told. */
        @Nullable GlassStack.Spec spec(@NonNull BareGround ground);

        /** The stored frame that glass samples now; null while it bakes. */
        @Nullable Bitmap frame(int blurDp);

        /** That glass built on {@code frame}, aimed at {@code anchor}. */
        @NonNull Drawable build(@NonNull BareGround ground, @NonNull View anchor, @Nullable Bitmap frame);
    }

    private static final int MAX_CELLS = 8;

    @NonNull private final Host mHost;
    @NonNull private final Glass mPaneGlass;
    @NonNull private final FramePipeline mFrames;
    @Nullable private GroundStripView mStrip;
    @Nullable private PaneWallLayout mWall;
    @Nullable private RetroStage mLines;

    /** The Terminal page's canvas tint and whether its panes are glass, as last dressed. */
    private boolean mGlassPanes;
    @ColorInt private int mCanvasTint = Color.TRANSPARENT;
    /** What stands behind the wall with no wallpaper in sight ({@link #cover}). */
    @ColorInt private int mCover = Color.TRANSPARENT;
    private boolean mDressed;
    private final int[] mCellGrounds = new int[MAX_CELLS];

    private float mStackPosition;
    @NonNull private PlaceSide mStackSide = PlaceSide.BELOW;

    /** What a bare window in front wears, run on to the screen's edges; null for none. */
    @Nullable private BareGround mBare;
    /**
     * What the window in front wears, bare or split: the Floating chrome stands on it (the
     * developer, 2026-12-18); null for none.
     */
    @Nullable private BareGround mWindow;
    /** The window's glass, and what it was built from, so it is built again only when that moves. */
    @Nullable private Drawable mGlass;
    @Nullable private GlassStack.Spec mGlassSpec;
    @Nullable private Bitmap mGlassFrame;
    /** The glass's tint as the ink reads it, kept beside the spec: the hue is not in it. */
    private int mGlassInk;
    @Nullable private ValueAnimator mFade;

    /** What the ink's answers were last read from ({@link #read}). */
    private int mReadGround;
    private int mReadChrome;
    private int mReadUnderWindow;
    private int mReadUnderBar;
    private int mReadGlassBlur;
    private boolean mReadLive;
    @NonNull private final Rect mBarRect = new Rect();

    public ScreenGround(@NonNull Host host, @NonNull Glass paneGlass, @NonNull FramePipeline frames) {
        mHost = host;
        mPaneGlass = paneGlass;
        mFrames = frames;
        frames.bind(FrameStep.WORKSPACE_GROUND, this::follow);
    }

    /** The window has its views: the strip, the wall whose pages it lies under, and an effect's lines on it. */
    public void attach(@Nullable GroundStripView strip, @Nullable PaneWallLayout wall, @NonNull RetroStage lines) {
        mStrip = strip;
        mWall = wall;
        mLines = lines;
    }

    /** The Workspaces' view, and where their windows stand (the tint's holes). */
    public void setWorkspaces(@NonNull View stack, @NonNull GroundStripView.Holes windows, float dockCoverPx) {
        if (mStrip == null) return;
        mStrip.setStack(stack);
        mStrip.setDockCover(dockCoverPx);
        mStrip.setStackHoles(windows);
    }

    /** The strip while it shows; null with no wallpaper behind it. */
    @Nullable
    private GroundStripView shown() {
        return mStrip != null && mStrip.getVisibility() == View.VISIBLE ? mStrip : null;
    }

    // ---- what the ground is

    /** The wallpaper shows: the panes are glass or not, and the tint they fold into the ground when not. */
    public void dress(boolean glassPanes, @ColorInt int canvasTint) {
        mDressed = true;
        mGlassPanes = glassPanes;
        mCanvasTint = canvasTint;
        refresh();
    }

    /** No wallpaper shows: {@code surface}, the terminal's, stands over the window's own colour. */
    public void cover(@ColorInt int surface) {
        mDressed = true;
        mCover = ColorUtils.compositeColors(surface, mHost.baseColour());
        refresh();
    }

    /** The Workspaces' Wallpaper tint, black at its slider's own alpha: 0% shows the wallpaper untouched. */
    @ColorInt
    public int workspaceTint() {
        return TerminalSurfacePolicy.dimColor(mHost.workspaceTintPercent());
    }

    /**
     * One wall page's ground: the Assistant page's own, while it lays one; else its and Home's are Home's Wallpaper tint (none by
     * default, ADR 0031 section 4 and ADR 0025 amended 2026-12-06), which the strip lets go as a
     * Workspace arrives; the Terminal page's (and a display window's) is the Workspaces' tint, with
     * the canvas tint folded in when the panes are not glass. With no wallpaper they have one ground.
     */
    @ColorInt
    public int of(@NonNull PageKind page) {
        if (!mHost.wallpaperShows()) return mCover;
        if (page == PageKind.ASSISTANT && mAssistantGround != Color.TRANSPARENT) return mAssistantGround;
        // Framed, the Assistant page is a card like Home's, never the terminal's tint (ADR 0022).
        boolean terminal = PaneWallPolicy.isTerminalPlace(page) && page != PageKind.ASSISTANT;
        int tint = TerminalSurfacePolicy.dimColor(TerminalSurfacePolicy.pageDimPercent(page,
            mHost.workspaceTintPercent(), mHost.homeTintPercent()));
        return TerminalSurfacePolicy.pageGround(terminal, mGlassPanes, mCanvasTint, tint);
    }

    /** What the Assistant page lays over its whole screen ({@link com.termux.app.page.PageHost#ground}); transparent for none. */
    @ColorInt private int mAssistantGround = Color.TRANSPARENT;

    /** See {@link #mAssistantGround}. */
    public void setAssistantGround(@ColorInt int colour) {
        if (mAssistantGround == colour) return;
        mAssistantGround = colour;
        if (mDressed) refresh();
    }

    /** What shows between and round the panes of the page in front. */
    @ColorInt
    public int behindPanes() {
        if (mDressed) return of(mWall == null ? PageKind.TERMINAL : mWall.currentPage());
        return mHost.wallpaperShows() ? workspaceTint() : mHost.baseColour();
    }

    /** Dresses the strip again from the wall, the stack and the settings; hides it with no wallpaper. */
    public void refresh() {
        GroundStripView strip = mStrip;
        if (strip == null) return;
        PaneWallLayout wall = mWall;
        if (wall == null || !mHost.wallpaperShows()) {
            // Hidden, it holds no glass: the blur frame it aims may be dropped meanwhile. A fade
            // under way ends first, as its end would arm the holes again.
            if (mFade != null) mFade.end();
            strip.setVisibility(View.GONE);
            arm();
            dropGlass();
            strip.setBareGlass(null, 0, 0);
            strip.setChromeSeesWindow(false, 0);
            return;
        }
        List<PageKind> cells = mHost.cells();
        int count = cells == null ? 0 : Math.min(cells.size(), MAX_CELLS);
        for (int i = 0; i < count; i++) mCellGrounds[i] = of(cells.get(i));
        if (count == 0) {
            mCellGrounds[0] = of(wall.currentPage());
            count = 1;
        }
        int current = Math.min(count - 1, cell());
        strip.setWall(wall);
        strip.setCover(mHost.wallpaperRect());
        strip.setGrounds(mCellGrounds, count, current);
        strip.setPosition(current, wall.getWidth(), wall.offsetPx());
        // A fade under way sets the window's glass and ground itself, to the same end.
        if (mFade == null) wear(strip);
        strip.setStackPosition(mStackPosition, mStackSide);
        strip.setVisibility(View.VISIBLE);
        arm();
        read();
    }

    /** The front page's cell, within the strip. */
    private int cell() {
        return Math.max(0, Math.min(MAX_CELLS - 1, mHost.cell()));
    }

    // ---- what moves over it

    /** Per frame of a slide between pages: only the wall's place moves, nothing is allocated. */
    public void onWallMoved(float offsetPx) {
        GroundStripView strip = shown();
        if (strip == null || mWall == null) return;
        strip.setPosition(cell(), mWall.getWidth(), offsetPx);
    }

    /** Until when a Workspace gone to without a slide may not have begun its fade yet, in {@link SystemClock#uptimeMillis}. */
    private long mArrivingUntil;

    /**
     * Whether the Workspace in front is still fading in. Its view says so, not the clock alone: on a busy phone the
     * first frame of the fade came later than the whole of it should have taken (Local 2 over a shader, 01-01).
     */
    private boolean arriving(@NonNull GroundStripView strip) {
        return strip.stackAlpha() < 1f || SystemClock.uptimeMillis() < mArrivingUntil;
    }

    /** What is left of that fade, ms. */
    private long arrivalLeftMs(@NonNull GroundStripView strip) {
        float alpha = strip.stackAlpha();
        return alpha < 1f ? Math.round(mHost.arrivalFadeMs() * (1f - alpha)) : mHost.arrivalFadeMs();
    }

    /** Per frame of a stack move: the Wallpaper tint follows the Workspace; nothing is allocated. */
    public void onStackMoved(float position, @NonNull PlaceSide side) {
        mStackPosition = position;
        mStackSide = side;
        GroundStripView strip = shown();
        if (strip != null) {
            boolean away = strip.stackShare() <= 0f;
            strip.setStackPosition(position, side);
            // Gone to without a slide, the Workspace fades in, and what its bare window wears with it.
            if (away && strip.stackShare() >= 1f) {
                mArrivingUntil = SystemClock.uptimeMillis() + mHost.arrivalFadeMs();
                if (mBare != null && ValueAnimator.areAnimatorsEnabled()) {
                    strip.setStackBareAmount(0f);
                    strip.setStackGround(workspaceTint());
                    strip.setBareGlassAlpha(0);
                    strip.setChromeSeesWindow(false, 0);
                    fade(strip, true, mHost.arrivalFadeMs());
                }
            }
        }
        arm();
        if (strip != null) read();
    }

    /** The Dock covers its whole width from {@code coverPx} of the stack down on this frame. */
    public void setDockCover(float coverPx) {
        if (mStrip != null) mStrip.setDockCover(coverPx);
    }

    /** A card of the chrome, and whether it is a hole in the tint ({@link GroundStripView#setChromeCard}). */
    public void setCard(@NonNull View card, float radiusPx, boolean hole) {
        if (mStrip != null) mStrip.setChromeCard(card, radiusPx, hole);
    }

    /**
     * The tint's holes and the effect's lines follow what they stand on, on every drawn frame, only
     * while one of them is in sight.
     */
    public void arm() {
        GroundStripView strip = shown();
        boolean on = (strip != null && strip.followsHoles()) || (mLines != null && mLines.followsBehind());
        if (mFrames.isArmed(FrameStep.WORKSPACE_GROUND) != on) mFrames.arm(FrameStep.WORKSPACE_GROUND, on);
    }

    private void follow() {
        if (mStrip != null) {
            mStrip.followHoles();
            // The window made room for the keyboard: the Dock stands under it only now.
            if (underBar() != mReadUnderBar) read();
        }
        if (mLines != null) mLines.followBehind();
    }

    // ---- the window in front

    /**
     * The window in front wears {@code ground}, and stands {@code bare}; null for no window. Turning
     * bare or framed takes the {@code moveMs} the window's own motion does. One that comes or goes with
     * its Workspace is worn whole: how much of it shows is how far the stack has gone.
     */
    public void setWindow(@Nullable BareGround ground, boolean bare, long moveMs) {
        BareGround nowBare = bare ? ground : null;
        if (BareGround.same(mBare, nowBare) && BareGround.same(mWindow, ground)) return;
        boolean turned = (mBare != null) != (nowBare != null);
        mBare = nowBare;
        mWindow = ground;
        if (turned) mHost.onBareTurned();
        GroundStripView strip = shown();
        if (strip == null) return;
        if (turned && strip.stackShare() >= 1f && ValueAnimator.areAnimatorsEnabled()) {
            // A window whose page was made only as its Workspace came tells what it wears a moment later.
            fade(strip, nowBare != null, arriving(strip) ? arrivalLeftMs(strip) : moveMs);
            return;
        }
        if (!turned && ground != null && mFade != null) {
            // Another ground of the window in front as the fade runs: it goes on, and lands on this one.
            dressGlass(strip);
            if (strip.chromeSeesWindow()) strip.setChromeSeesWindow(true, ground.ground);
            return;
        }
        if (mFade != null) mFade.end();
        wear(strip);
        read();
    }

    /** The bare window's picture is curved ({@link GroundStripView#setBareCurve}). */
    public void setCurve(float bend, @NonNull float[] rect) {
        if (mStrip != null) mStrip.setBareCurve(bend, rect);
    }

    /** Whether the window in front stands bare. */
    public boolean isBare() {
        return mBare != null;
    }

    /** How far it stands bare on this frame, 0 to 1. */
    public float bareAmount() {
        return mStrip == null ? 0f : mStrip.stackBareAmount();
    }

    /**
     * The screen around the window turning bare ({@code in}) or framed cross-fades between the
     * Wallpaper tint and the window's glass and ground; what stands at the end is {@link #wear}'s.
     */
    private void fade(@NonNull GroundStripView strip, boolean in, long ms) {
        // A fade still running is turned back where it stands: the next goes on from there, as
        // the window's frames go on from where the turned-back slide left them.
        ValueAnimator running = mFade;
        mFade = null;
        if (running != null) running.cancel();
        int from = strip.stackGround();
        // Fading in, the window's glass is put on at none; fading out, the one worn now thins away.
        int glassFrom = running != null ? strip.bareGlassAlpha() : (in ? 0 : 255);
        // The window's glass stays dressed through a split, under the chrome; one that goes keeps
        // its glass while the fade thins it, and the end takes it away. The chrome stands on the
        // window throughout only where the far side is a split (or it already did): to or from no
        // window at all it fades with the margins, and lands on the same picture either way.
        BareGround window = mWindow;
        if (window != null) dressGlass(strip);
        boolean onWindow = window != null && (!in || strip.chromeSeesWindow());
        strip.setChromeSeesWindow(onWindow, onWindow ? window.ground : 0);
        strip.setBareGlassAlpha(glassFrom);
        int glassTo = in ? 255 : 0;
        float barsFrom = strip.stackBareAmount();
        float barsTo = in ? 1f : 0f;
        // The window's frame grows or shrinks meanwhile: the holes follow it frame by frame.
        arm();
        ValueAnimator fade = ValueAnimator.ofFloat(0f, 1f);
        fade.setDuration(ms);
        fade.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            // Read now: a terminal's own ground is known only once its shell is dressed, as the fade runs.
            strip.setStackGround(GroundBands.lerp(from, mBare != null ? mBare.ground : workspaceTint(), t));
            strip.setBareGlassAlpha(Math.round(glassFrom + (glassTo - glassFrom) * t));
            // The bars across the top lay the ground whole for a bare window, lighter otherwise.
            strip.setStackBareAmount(barsFrom + (barsTo - barsFrom) * t);
            if (mLines != null) mLines.syncBare();
        });
        fade.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (mFade != animation) return;
                mFade = null;
                wear(strip);
                read();
            }
        });
        mFade = fade;
        fade.start();
    }

    /**
     * The strip wears what the bare window in front wears (spec bare-window-glass 2026-12-17): its
     * ground in the Wallpaper tint's place and its glass under it, so the screen around the window
     * and every glass over it read as the window does. Without one, the Wallpaper tint.
     */
    private void wear(@NonNull GroundStripView strip) {
        BareGround window = mWindow;
        strip.setStackGround(mBare != null ? mBare.ground : workspaceTint());
        strip.setStackBare(mBare != null);
        // The window's glass runs on to the margins only while it stands bare; the Floating
        // chrome stands on it bare or split, so splitting leaves the chrome as it was.
        strip.setBareGlassAlpha(mBare != null ? 255 : 0);
        strip.setChromeSeesWindow(window != null, window != null ? window.ground : 0);
        dressGlass(strip);
        if (mLines != null) mLines.syncBare();
        // The holes follow the windows on every frame while the strip draws around them: a bare
        // window's glass is drawn even at no Wallpaper tint, so a split's frames moving show it.
        arm();
    }

    // ---- the window's glass

    /**
     * The window's glass, as its pane wears it on the stored frame (the same spec and frame, aimed
     * at the strip, edgeless), handed to the strip; built again only when the spec or the frame
     * moved (a Look change, a frame landing). None without a window or a wallpaper.
     */
    private void dressGlass(@NonNull GroundStripView strip) {
        BareGround window = mWindow;
        boolean sampleable = mPaneGlass.sampleable();
        GlassStack.Spec spec = window == null || !window.wearsGlass() || !sampleable ? null : mPaneGlass.spec(window);
        if (spec == null) {
            // With Home in front the glass is kept, for the next Workspace wears it again rather than
            // one built in the first frame of its slide (5 ms on pong). Its panes hold the same frame;
            // a frame changed meanwhile is told by the compare below, and memory running short lets
            // it go (forgetGlass).
            if (window != null || !sampleable) dropGlass();
            strip.setBareGlass(null, 0, 0);
            return;
        }
        Bitmap frame = mPaneGlass.frame(window.blurDp);
        // The tint's hue is not in the spec: its ink, which carries it, keys the glass too.
        if (mGlass == null || !spec.equals(mGlassSpec) || frame != mGlassFrame || window.glassInk != mGlassInk) {
            mGlassSpec = spec;
            mGlassFrame = frame;
            mGlassInk = window.glassInk;
            mGlass = mPaneGlass.build(window, strip, frame);
        }
        strip.setBareGlass(mGlass, window.blurDp, window.glassInk);
    }

    private void dropGlass() {
        mGlassSpec = null;
        mGlassFrame = null;
        mGlassInk = 0;
        mGlass = null;
    }

    /** The stored frame changed, or how glass is worn: the window's glass here wears the new one. */
    public void redressGlass() {
        GroundStripView strip = shown();
        if (strip != null && mFade == null) dressGlass(strip);
    }

    /** The glass kept for the next Workspace goes, with the frame it holds, unless a window wears it now. */
    public void forgetGlass() {
        if (mWindow == null) dropGlass();
    }

    /** {@link #forgetGlass} unless its frame is {@code held} still: a kept glass never outlives that. */
    public void forgetGlassUnless(@NonNull Predicate<Bitmap> held) {
        if (mGlassFrame != null && !held.test(mGlassFrame)) forgetGlass();
    }

    // ---- the colour under a Linux window

    /** The colour under a lone Linux window that made room for the keyboard ({@link GroundStripView#setBelow}). */
    public void setUnderWindow(@ColorInt int colour, @ColorInt int edge, float share, float left, @ColorInt int ink) {
        if (mStrip == null) return;
        boolean before = mStrip.below() != 0;
        mStrip.setBelow(colour, edge, share, left, ink);
        arm();
        if (before != (mStrip.below() != 0)) read();
    }

    /** What that colour leaves of the screen at its sides ({@link GroundStripView#setBelowSides}). */
    public void setUnderWindowSides(int left, int right) {
        if (mStrip != null) mStrip.setBelowSides(left, right);
    }

    /** That colour, as what stands on it reads it; 0 for none. */
    @ColorInt
    public int underWindow() {
        return mStrip == null ? 0 : mStrip.below();
    }

    /** {@link #underWindow} where {@code screenRect} stands. */
    @ColorInt
    public int underWindow(@NonNull Rect screenRect) {
        return mStrip == null ? 0 : mStrip.belowAt(screenRect);
    }

    /** {@code read}'s answer with that colour left out. */
    public int withoutUnderWindow(@NonNull IntSupplier read) {
        return mStrip == null ? read.getAsInt() : mStrip.readWithoutBelow(read);
    }

    /** The colour under a Linux window where the bar stands now; 0 for none. Allocates nothing. */
    private int underBar() {
        return underWindow() == 0 || !mHost.barRect(mBarRect) ? 0 : underWindow(mBarRect);
    }

    // ---- reading it

    /** The ground under a screen rect as a glass shows it. */
    @ColorInt
    public int under(@NonNull Rect screenRect) {
        GroundStripView strip = shown();
        return strip == null ? workspaceTint() : strip.groundUnder(screenRect);
    }

    /** The same as the strip draws it: the windows cut out of the tint. */
    @ColorInt
    public int drawnUnder(@NonNull Rect screenRect) {
        GroundStripView strip = shown();
        return strip == null ? workspaceTint() : strip.groundAsDrawn(screenRect);
    }

    /** The same as a glass at {@code blurDp} of Blur shows it. */
    @ColorInt
    public int under(@NonNull Rect screenRect, int blurDp) {
        GroundStripView strip = shown();
        return strip == null ? workspaceTint() : strip.groundUnder(screenRect, seenThrough(blurDp));
    }

    /** The same under base chrome in the Floating style. */
    @ColorInt
    public int underChrome(@NonNull Rect screenRect, int blurDp) {
        GroundStripView strip = shown();
        return strip == null ? workspaceTint() : strip.chromeGroundUnder(screenRect, seenThrough(blurDp));
    }

    /** The same under the keyboard, as {@code chrome} or not. */
    @ColorInt
    public int underKeyboard(@NonNull Rect screenRect, int blurDp, boolean chrome) {
        GroundStripView strip = shown();
        return strip == null ? workspaceTint() : strip.keyboardGroundUnder(screenRect, seenThrough(blurDp), chrome);
    }

    /**
     * The blur a glass sees the ground through: a Live picture records the strip, a bare window's
     * glass included, at any blur of its own; a stored one is blurred as it is.
     */
    private int seenThrough(int blurDp) {
        return mHost.liveBlur() ? 0 : blurDp;
    }

    /**
     * The Blur a glass at {@code own} is taken at where it stands on the ground: the window's in
     * front where that is blurrier and reaches it (as {@code chromeCard} or not), as the glass sees
     * through it (spec bare-window-glass).
     */
    public int blurUnder(int own, boolean chromeCard) {
        GroundStripView strip = shown();
        if (strip == null || !strip.windowGlassReaches(chromeCard) || strip.stackShare() < 1f) return own;
        return Math.max(own, strip.bareGlassBlurDp());
    }

    /**
     * Looks at the ground again and tells the host when it changed at rest: the page in front's
     * ground, the Wallpaper tint once the stack settles on a Workspace or back on Home, what the
     * window in front lays, or the colour under it. Nothing while the stack is between two places.
     */
    public void read() {
        GroundStripView strip = shown();
        if (strip == null) return;
        float share = strip.stackShare();
        if (share > 0f && share < 1f) return;
        // The tint a bare window's glass lays counts too: its own ground may be none.
        int ground = WorkspaceGround.over(share >= 1f ? strip.inkGround() : 0,
            GlassGround.faded(mCellGrounds[cell()], strip.pageAlpha()));
        // The Floating chrome's ink reads the front window's ground, bare or split.
        int chrome = share >= 1f ? strip.chromeInkGround() : 0;
        // Which glasses see the bare window's tint moves with its Blur and the Live switch (a Live
        // picture sees it at any blur); the bars' and the Dock's blur change in the editor, whose
        // redress drops the ink's answers itself.
        int glassBlur = strip.bareGlassBlurDp();
        boolean live = mHost.liveBlur();
        int underWindow = strip.below();
        int underBar = underBar();
        boolean underMoved = underWindow != mReadUnderWindow || underBar != mReadUnderBar;
        if (ground != mReadGround || chrome != mReadChrome || glassBlur != mReadGlassBlur || underMoved
                || live != mReadLive) {
            mReadGround = ground;
            mReadChrome = chrome;
            mReadUnderWindow = underWindow;
            mReadUnderBar = underBar;
            mReadGlassBlur = glassBlur;
            mReadLive = live;
            mHost.onGroundChanged(underMoved);
        }
        mHost.onGroundRead();
    }
}
