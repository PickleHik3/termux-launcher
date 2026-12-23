package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockBlock;

/**
 * What the reading pill's glyph cluster shows: CPU, RAM and battery as fills, and the weather's
 * temperature. One mutable object the slot keeps current and the bar reads when it draws, so a sample
 * allocates nothing. The exact numbers are always the latest (the spoken description and the card
 * read them); {@link #update} answers whether anything the glyphs <em>draw</em> changed, which is the
 * only time the bar redraws: a level counts in {@link #STEPS} steps, the whole rows a glyph's body
 * has to show, so a number that wobbles inside one step touches nothing.
 */
public final class ReadingGlyphs {

    /** A fill's resolution: the body is drawn in 5 percent steps. */
    public static final int STEPS = 20;

    /** The marker of a reading that is not known (yet). */
    public static final int UNKNOWN = -1;

    private int mCpu = UNKNOWN;
    private int mRam = UNKNOWN;
    private int mBattery = UNKNOWN;
    private boolean mCharging;
    @NonNull private String mWeather = "";
    /** The sky the weather's icon shows; null while the weather is not known. */
    @Nullable private com.termux.app.statusbar.WeatherIcons.Icon mSky;

    /** The values as drawn, written when their number changes (never per frame). */
    @NonNull private String mCpuText = ReadingDetail.text(UNKNOWN);
    @NonNull private String mRamText = ReadingDetail.text(UNKNOWN);
    @NonNull private String mBatteryText = ReadingDetail.text(UNKNOWN);

    private int mCpuStep = UNKNOWN;
    private int mRamStep = UNKNOWN;
    private int mBatteryStep = UNKNOWN;

    /** How often what an item of each block draws has changed. */
    @NonNull private final int[] mMoves = new int[DockBlock.values().length];

    private void moved(@NonNull DockBlock block) {
        mMoves[block.ordinal()]++;
    }

    /**
     * How often what a {@code block} item draws has changed: a bar redraws for the readings its own
     * items show, not for every one that moves.
     */
    public int moves(@NonNull DockBlock block) {
        return mMoves[block.ordinal()];
    }

    /** The step {@code percent} (0 to 100) is drawn at, or {@link #UNKNOWN} for none. */
    public static int stepOf(int percent) {
        if (percent < 0) return UNKNOWN;
        return Math.min(STEPS, Math.round(Math.min(100, percent) * STEPS / 100f));
    }

    /**
     * Takes the latest numbers: percents or {@link #UNKNOWN}, whether the battery is charging, and
     * the weather's temperature text ("21°"; null or empty when there is none).
     *
     * @return whether anything drawn changed: a step, the charging mark or the weather text
     */
    public boolean update(int cpu, int ram, int battery, boolean charging, @Nullable String weather) {
        String text = weather == null ? "" : weather;
        int cpuStep = stepOf(cpu);
        int ramStep = stepOf(ram);
        int batteryStep = stepOf(battery);
        boolean changed = cpuStep != mCpuStep || ramStep != mRamStep || batteryStep != mBatteryStep
            || charging != mCharging || !text.equals(mWeather)
            || (mItems && (cpu != mCpu || ram != mRam || battery != mBattery))
            || toneMoved(cpu, ram, battery, charging);
        if (cpu != mCpu) moved(DockBlock.CPU);
        if (ram != mRam) moved(DockBlock.MEMORY);
        if (battery != mBattery || charging != mCharging) moved(DockBlock.BATTERY);
        if (!text.equals(mWeather)) moved(DockBlock.WEATHER);
        if (cpu != mCpu) mCpuText = ReadingDetail.text(cpu);
        if (ram != mRam) mRamText = ReadingDetail.text(ram);
        if (battery != mBattery) mBatteryText = ReadingDetail.text(battery);
        mCpu = cpu;
        mRam = ram;
        mBattery = battery;
        mCharging = charging;
        mWeather = text;
        mCpuStep = cpuStep;
        mRamStep = ramStep;
        mBatteryStep = batteryStep;
        return changed;
    }

    /**
     * Whether a glyph's colour turns: its tone reads the exact percent (Memory amber at 90, not at
     * the step holding 88), so a move inside a step can cross a threshold.
     */
    private boolean toneMoved(int cpu, int ram, int battery, boolean charging) {
        return ReadingGlyphTone.loadRole(cpu) != ReadingGlyphTone.loadRole(mCpu)
            || ReadingGlyphTone.memoryRole(ram) != ReadingGlyphTone.memoryRole(mRam)
            || ReadingGlyphTone.batteryRole(battery, charging) != ReadingGlyphTone.batteryRole(mBattery, mCharging);
    }

    /** Whether a reading stands as an item of its own, which shows its number where it has room. */
    private boolean mItems;

    /** Readings stand as items or none does: while one does, a whole percent that moved is a change. */
    public void setItems(boolean items) {
        mItems = items;
    }

    /** Which readings are switched on (the Dock card's Readings row), and whether something plays. */
    private boolean mCpuOn = true;
    private boolean mRamOn = true;
    private boolean mBatteryOn = true;
    private boolean mMedia;

    /**
     * Takes which of the processor, memory and battery are switched on, and whether something is
     * playing.
     *
     * @return whether anything drawn changed
     */
    public boolean setShape(boolean cpuOn, boolean ramOn, boolean batteryOn, boolean media) {
        boolean changed = cpuOn != mCpuOn || ramOn != mRamOn || batteryOn != mBatteryOn || media != mMedia;
        mCpuOn = cpuOn;
        mRamOn = ramOn;
        mBatteryOn = batteryOn;
        mMedia = media;
        return changed;
    }

    /** The graphics processor's load as drawn, and what plays; items of their own, never in the cluster. */
    private int mGpu = UNKNOWN;
    private int mGpuStep = UNKNOWN;
    @NonNull private String mGpuText = ReadingDetail.text(UNKNOWN);
    @NonNull private String mMediaTitle = "";
    @Nullable private com.termux.app.statusbar.TopPaneMediaState mMediaState;

    /**
     * Takes the graphics processor's load (a percent or {@link #UNKNOWN}) and what plays (null when
     * nothing does): its title, artist, cover, position and whether it plays.
     *
     * @return whether anything drawn changed
     */
    public boolean updateExtras(int gpu, @Nullable com.termux.app.statusbar.TopPaneMediaState media) {
        String title = media == null || media.title == null ? "" : media.title;
        boolean mediaMoved = !drawnAlike(media, mMediaState, mMediaArt);
        boolean changed = gpu != mGpu || mediaMoved;
        if (gpu != mGpu) moved(DockBlock.GPU);
        if (mediaMoved) moved(DockBlock.MEDIA);
        if (gpu != mGpu) mGpuText = ReadingDetail.text(gpu);
        mGpu = gpu;
        mGpuStep = stepOf(gpu);
        mMediaTitle = title;
        // The cover stays with the feed, which lets it go when the session ends: held here only
        // weakly, to know when it changed.
        mMediaArt = media == null || media.art == null ? null : new java.lang.ref.WeakReference<>(media.art);
        mMediaState = media == null ? null : media.withoutArt();
        return changed;
    }

    @Nullable private java.lang.ref.WeakReference<android.graphics.Bitmap> mMediaArt;

    /**
     * Whether {@code next} draws as {@code was} did: what plays, whether it plays, where it stood
     * and its cover. A report that only restamps the position's time draws nothing new.
     */
    private static boolean drawnAlike(@Nullable com.termux.app.statusbar.TopPaneMediaState next,
                                      @Nullable com.termux.app.statusbar.TopPaneMediaState was,
                                      @Nullable java.lang.ref.WeakReference<android.graphics.Bitmap> wasArt) {
        if (next == null || was == null) return next == was;
        android.graphics.Bitmap art = wasArt == null ? null : wasArt.get();
        return next.playing == was.playing && next.waiting == was.waiting && next.durationMs == was.durationMs
            && next.positionMs == was.positionMs && next.positionKnown == was.positionKnown
            && next.art == art && java.util.Objects.equals(next.title, was.title)
            && java.util.Objects.equals(next.artist, was.artist);
    }

    /** What plays, as the session last told it, without its cover ({@code TopPaneFeed} holds that); null when nothing does. */
    @Nullable public com.termux.app.statusbar.TopPaneMediaState mediaState() { return mMediaState; }

    public int gpu() { return mGpu; }
    public int gpuStep() { return mGpuStep; }
    @NonNull public String gpuText() { return mGpuText; }
    @NonNull public String mediaTitle() { return mMediaTitle; }

    public boolean cpuOn() { return mCpuOn; }
    public boolean ramOn() { return mRamOn; }
    public boolean batteryOn() { return mBatteryOn; }
    /** Something is playing and Now playing is on. */
    public boolean media() { return mMedia; }

    /** The values as drawn ("23%", or a dash while unknown). */
    @NonNull public String cpuText() { return mCpuText; }
    @NonNull public String ramText() { return mRamText; }
    @NonNull public String batteryText() { return mBatteryText; }

    public int cpu() { return mCpu; }
    public int ram() { return mRam; }
    public int battery() { return mBattery; }
    public boolean charging() { return mCharging; }

    /**
     * Takes the sky the weather's icon shows, null when the weather is not known.
     *
     * @return whether the icon drawn changed
     */
    public boolean setSky(@Nullable com.termux.app.statusbar.WeatherIcons.Icon sky) {
        if (sky == mSky) return false;
        moved(DockBlock.WEATHER);
        mSky = sky;
        return true;
    }

    /** The sky the weather's icon shows; null draws the plain cloud. */
    @Nullable public com.termux.app.statusbar.WeatherIcons.Icon sky() { return mSky; }

    /** The temperature as written ("21°"), empty when the weather is not known. */
    @NonNull public String weather() { return mWeather; }

    /** The step each glyph draws at, or {@link #UNKNOWN}. */
    public int cpuStep() { return mCpuStep; }
    public int ramStep() { return mRamStep; }
    public int batteryStep() { return mBatteryStep; }
}
