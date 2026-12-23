package com.termux.app.controlbar;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.statusbar.BatteryChipController;
import com.termux.app.statusbar.BatteryChipState;
import com.termux.app.statusbar.StatusBarStatSmoother;
import com.termux.app.statusbar.SystemStatsController;
import com.termux.app.statusbar.TopPaneFeed;
import com.termux.app.statusbar.WeatherController;

/**
 * The reading slot's brain (#428): which reading the bar shows, what each one reads now, and which
 * sources have to run for that. It builds on v1's sources and starts none of its own: CPU and
 * memory come from the activity's one {@link SystemStatsController} (through {@link #onStats}), the
 * battery from {@link BatteryChipController}'s sticky broadcast, the weather from the activity's
 * {@link WeatherController} (through {@link #onWeather}) and media from {@link TopPaneFeed}'s
 * observers. A source runs only while the slot is on, the launcher is in front, and the reading
 * (or the open card) is one that needs it; nothing here repaints on a timer, and the view is told
 * only when what it draws changes.
 */
public final class ReadingSlot implements TopPaneFeed.Observer {

    /** What the slot reads of and asks of the activity. */
    public interface Host {
        /** Whether the slot stands ({@code bar.reading}). */
        boolean shown();

        /** The reading remembered from the last tap ({@code bar.reading_kind}). */
        @NonNull ReadingKind remembered();

        /** Remembers the reading a tap chose. */
        void remember(@NonNull ReadingKind kind);

        /** Whether the weather is shown in Fahrenheit. */
        boolean fahrenheit();

        /**
         * The system sampler is wanted (or not) at the bar's cadence, with the hardware nodes
         * (temperatures, clock speeds) read when {@code hardware}; {@code card} when the open card
         * wants the faster cadence; {@code processes} when the popover's process list is open.
         */
        void samplerWanted(boolean wanted, boolean hardware, boolean card, boolean processes);

        /** The weather is wanted now: it is fetched when its cache is stale, and answers {@link #onWeather}. */
        void weatherWanted();
    }

    /** Where the slot's answer goes: the view and the open card. */
    public interface Sink {
        /** The slot's visibility and what it shows changed; {@code value} is null while there is none. */
        void onSlot(boolean shown, @Nullable ReadingValue value);

        /** Every reading's value changed, for the open card. */
        void onAll(@NonNull ReadingSet set);

        /**
         * What the glyph cluster draws changed ({@link ReadingGlyphs#update}); {@code glyphs} is the
         * one object the slot keeps current, so the view may hold it. Told only while a glyph reading
         * is the one shown, and only when a fill step, the charging mark or the temperature changed.
         */
        default void onGlyphs(@NonNull ReadingGlyphs glyphs) { }

        /** A sample went onto the history lines while a placed item draws them: the bars move. */
        default void onDetails() { }
    }

    @NonNull private final Host mHost;
    @NonNull private final Sink mSink;
    @NonNull private final ReadingSet mSet = new ReadingSet();
    @NonNull private final BatteryChipController mBattery;
    @NonNull private final StatusBarStatSmoother mCpu = StatusBarStatSmoother.forCpuPercent();
    @NonNull private final StatusBarStatSmoother mMemory = StatusBarStatSmoother.forMemoryPercent();

    /** What the glyph cluster draws, kept current for the view; see {@link #changed}. */
    @NonNull private final ReadingGlyphs mGlyphs = new ReadingGlyphs();
    private boolean mCharging;
    private boolean mGlyphsTold;
    @Nullable private ReadingValue mWeatherValue;
    @NonNull private String mWeatherText = "";
    /** The sky of the last weather answer; null until one is valid. */
    @Nullable private com.termux.app.statusbar.WeatherIcons.Icon mSky;

    /** What the status popover reads beyond the slot's numbers, from the same sources (#494). */
    @NonNull private final ReadingDetails mDetails = new ReadingDetails();

    @NonNull private ReadingKind mChosen = ReadingKind.DEFAULT;
    private boolean mOn;
    private boolean mFront = true;
    /** Whether the status group is on screen (the bar shown, not hidden or under a sheet). */
    private boolean mOnScreen = true;
    private boolean mCard;
    private boolean mObservingMedia;
    @Nullable private ReadingValue mDrawn;
    private boolean mDrawnShown;
    private boolean mDrawnOnce;
    private boolean mSamplerWanted;
    private boolean mHardwareWanted;
    /** A placed item draws the last minute's bars or a second fact ({@link #setRich}). */
    private boolean mRichHistory;
    /** A placed item shows the processor's heat. */
    private boolean mRichHardware;
    private boolean mCardWanted;
    /** Whether the popover's process list is open, and whether the sampler was last asked for it. */
    private boolean mProcesses;
    private boolean mProcessesWanted;

    /** For the battery's time until full and its words. */
    @NonNull private final Context mContext;

    public ReadingSlot(@NonNull Context context, @NonNull Host host, @NonNull Sink sink) {
        mContext = context.getApplicationContext() == null ? context : context.getApplicationContext();
        mHost = host;
        mSink = sink;
        mBattery = new BatteryChipController(context, state -> {
            if (!mRunning.contains(ReadingKind.BATTERY)) return;
            mCharging = state.kind() == BatteryChipState.Kind.CHARGING;
            mSet.put(ReadingKind.BATTERY, ReadingFormat.battery(state.text()));
            details(state);
            changed();
        });
    }

    // ---- what the activity tells it --------------------------------------------------------------

    /** The setting or the remembered reading changed, or the slot is new: everything is read again. */
    public void refresh() {
        mOn = mHost.shown();
        // Every placed reading shows at once; nothing is cycled, so the chosen one is the glyphs'.
        mChosen = ReadingKind.DEFAULT;
        mSet.forgetMissing();
        sync();
        changed();
    }

    /** The launcher came to the front or left it; nothing runs while it is not in front. */
    public void setInFront(boolean front) {
        if (mFront == front) return;
        mFront = front;
        if (front) mSet.forgetMissing();
        sync();
        changed();
    }

    /**
     * The status group came on screen or went off it (the bar hidden, or under the drawer's sheet).
     * Off screen it runs no source unless the popover is open, so polling stops when both are gone.
     */
    public void setOnScreen(boolean onScreen) {
        if (mOnScreen == onScreen) return;
        mOnScreen = onScreen;
        sync();
        changed();
    }

    /** The status popover opened or closed; it wants every source while it is open. */
    public void setCardOpen(boolean open) {
        if (mCard == open) return;
        mCard = open;
        if (open) mSet.forgetMissing();
        sync();
        changed();
    }

    /** The popover's process list opened or closed: the sampler lists processes only while it is open. */
    public void setProcessesOpen(boolean open) {
        if (mProcesses == open) return;
        mProcesses = open;
        sync();
    }

    /** One system sample. Whatever the slot does not show is not even looked at. */
    public void onStats(@NonNull SystemStatsController.Stats stats, long nowMs) {
        if (!mOn) return;
        // The battery's current is read only for the open popover's estimate, a sample at a time.
        if (mCard) readBatteryFlow();
        // Only the readings whose source runs for the slot: a sample the status bar asked for must not
        // leave a number here that nothing will keep current.
        if (mRunning.contains(ReadingKind.CPU)) {
            mCpu.offer(stats.cpuPercent, nowMs);
            mSet.put(ReadingKind.CPU, ReadingFormat.percent(ReadingKind.CPU, mCpu.publishedPercent()));
        }
        if (mRunning.contains(ReadingKind.RAM)) {
            int memory = stats.memTotalKb > 0
                ? (int) Math.round(100.0 * stats.memUsedKb / stats.memTotalKb) : -1;
            mMemory.offer(memory, nowMs);
            mSet.put(ReadingKind.RAM, ReadingFormat.percent(ReadingKind.RAM, mMemory.publishedPercent()));
        }
        if (mGpu) mGpuPercent = stats.hardware == null ? ReadingGlyphs.UNKNOWN : stats.hardware.gpuBusyPercent;
        if (mSamplerWanted) mDetails.onStats(stats, nowMs);
        sync();
        changed();
        if (mSamplerWanted && mRichHistory && mFront) mSink.onDetails();
    }

    /** The weather controller answered. */
    public void onWeather(@NonNull WeatherController.Weather weather) {
        if (!mRunning.contains(ReadingKind.WEATHER)) return;
        mDetails.weather = weather;
        mSky = weather.valid ? com.termux.app.statusbar.WeatherIcons.forCode(weather.currentCode,
            weather.currentIsDay) : null;
        mSet.put(ReadingKind.WEATHER, ReadingFormat.weather(weather.valid, weather.currentC, mHost.fahrenheit()));
        changed();
    }

    @Override
    public void onTopPaneFeedChanged() {
        if (!mObservingMedia) return;
        if (mRunning.contains(ReadingKind.MEDIA)) {
            mSet.put(ReadingKind.MEDIA, TopPaneFeed.getMedia() != null ? ReadingFormat.media() : null);
        }
        changed();
    }

    /**
     * The readings switched off on the Dock card's Readings row: their sources stop for the bar
     * (the open card still reads them) and a tap passes them by.
     */
    public void setOff(@NonNull java.util.Set<ReadingKind> off) {
        if (mOff.equals(off)) return;
        mOff.clear();
        mOff.addAll(off);
        sync();
        changed();
    }

    /** Whether the graphics item is placed: its number comes with the hardware nodes ({@link #setGpu}). */
    private boolean mGpu;
    private int mGpuPercent = ReadingGlyphs.UNKNOWN;

    /**
     * Whether a placed item draws history bars or a second fact ({@code history}), and whether one
     * shows the processor's heat ({@code hardware}): the sampler runs for them while on screen, and
     * each sample redraws them.
     */
    public void setRich(boolean history, boolean hardware) {
        if (mRichHistory == history && mRichHardware == hardware) return;
        mRichHistory = history;
        mRichHardware = hardware;
        sync();
    }

    /** The graphics item is placed or not: while it is, the sampler reads the hardware nodes too. */
    public void setGpu(boolean placed) {
        if (mGpu == placed) return;
        mGpu = placed;
        if (!placed) mGpuPercent = ReadingGlyphs.UNKNOWN;
        sync();
        changed();
    }

    /** Readings stand as items or none does ({@link ReadingGlyphs#setItems}). */
    public void setItems(boolean items) {
        mGlyphs.setItems(items);
    }

    /** A tap: the next reading is shown and remembered; one switched off is passed by. */
    public void next() {
        ReadingKind next = mSet.next(mChosen);
        for (int i = 0; i < ReadingKind.values().length && mOff.contains(next) && next != mChosen; i++) {
            next = mSet.next(next);
        }
        if (next == mChosen) return;
        mChosen = next;
        mHost.remember(next);
        sync();
        changed();
    }

    /** Whether the slot wants the system sampler now (for the activity's consumer check). */
    public boolean wantsSampler() {
        return mSamplerWanted;
    }

    /** Whether the slot wants the weather now. */
    public boolean wantsWeather() {
        return wants(ReadingKind.WEATHER);
    }

    @NonNull
    public ReadingSet readings() {
        return mSet;
    }

    /** Whether the weather is shown in Fahrenheit. */
    public boolean fahrenheit() {
        return mHost.fahrenheit();
    }

    /** What the status popover reads: the last sample, the battery, the weather and their lines. */
    @NonNull
    public ReadingDetails details() {
        return mDetails;
    }

    private void details(@NonNull BatteryChipState state) {
        mDetails.onBattery(state.percent(), state.temperatureTenths(), state.charging(),
            state.kind() == BatteryChipState.Kind.FULL);
        mDetails.batteryPlugged = state.plugged();
        mDetails.batteryFullInMs = fullInMs(state);
        mDetails.batteryUntilFull = untilFull(mDetails.batteryFullInMs);
    }

    /** How long until the battery is full, in ms, while it charges and the phone says; -1 otherwise. */
    private long fullInMs(@NonNull BatteryChipState state) {
        if (!state.charging() || state.kind() == BatteryChipState.Kind.FULL
                || android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P) return -1L;
        try {
            android.os.BatteryManager manager = mContext.getSystemService(android.os.BatteryManager.class);
            long ms = manager == null ? -1L : manager.computeChargeTimeRemaining();
            return ms > 0L ? ms : -1L;
        } catch (RuntimeException e) {
            return -1L;
        }
    }

    /** The battery's current and remaining charge, onto the popover's estimate. */
    private void readBatteryFlow() {
        android.os.BatteryManager manager;
        try {
            manager = mContext.getSystemService(android.os.BatteryManager.class);
        } catch (RuntimeException e) {
            return;
        }
        if (manager == null) return;
        try {
            mDetails.batteryFlow.offer(
                manager.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CURRENT_NOW),
                manager.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER),
                mDetails.batteryPercent);
        } catch (RuntimeException ignored) {
            // A battery service that will not answer gives no estimate.
        }
    }

    /** "Full in 1 h 20 min" while the battery charges and the phone says how long; empty otherwise. */
    @NonNull
    private String untilFull(long ms) {
        if (ms <= 0L) return "";
        long minutes = Math.max(1L, Math.round(ms / 60000.0));
        return minutes >= 60L
            ? mContext.getString(com.termux.R.string.dock_battery_full_in_hours, minutes / 60L, minutes % 60L)
            : mContext.getString(com.termux.R.string.dock_battery_full_in_minutes, minutes);
    }

    // ---- sources ---------------------------------------------------------------------------------

    /**
     * Whether {@code kind}'s source has to run: the slot is on and in front, and the card is open or
     * {@code kind} is the reading shown (the remembered one, or the next when that is missing).
     * A reading's source is what answers whether it exists, so a tap onto a reading no value has
     * yet starts it.
     */
    private boolean wants(@NonNull ReadingKind kind) {
        if (!mOn || !mFront) return false;
        if (mCard) return true;
        if (!mOnScreen || mOff.contains(kind)) return false;
        // Every reading that is placed shows at once, each in its own item.
        return true;
    }

    /** Whether the cluster of glyphs is what the slot shows now. */
    private boolean glyphsShown() {
        return mOn && mFront;
    }

    /** The kind the slot shows now. */
    @NonNull
    public ReadingKind shownKind() {
        return mSet.effective(mChosen);
    }

    /** The kind a tap would go to. */
    @NonNull
    public ReadingKind nextKind() {
        return mSet.next(mChosen);
    }

    /** Which kinds' sources are running for the slot: a stop forgets the value, which nothing updates now. */
    @NonNull private final java.util.Set<ReadingKind> mRunning = java.util.EnumSet.noneOf(ReadingKind.class);
    /** The readings switched off ({@link #setOff}). */
    @NonNull private final java.util.Set<ReadingKind> mOff = java.util.EnumSet.noneOf(ReadingKind.class);

    private void transition(@NonNull ReadingKind kind, boolean wanted) {
        if (wanted == mRunning.contains(kind)) return;
        if (wanted) mRunning.add(kind);
        else {
            mRunning.remove(kind);
            mSet.drop(kind);
        }
    }

    /** Starts the sources the shown reading and the card need, and stops the rest. */
    private void sync() {
        for (ReadingKind kind : ReadingKind.values()) transition(kind, wants(kind));
        boolean live = mOn && mFront && mOnScreen;
        boolean gpu = mGpu && live;
        boolean rich = mRichHistory && live;
        boolean stats = wants(ReadingKind.CPU) || wants(ReadingKind.RAM) || gpu || rich;
        // The hardware nodes feed the open card's processor page (its temperature and speed), the
        // graphics item while it is placed, and a large processor item's heat.
        boolean hardware = (stats && mCard) || gpu || (mRichHardware && live);
        boolean battery = wants(ReadingKind.BATTERY);
        boolean weather = wants(ReadingKind.WEATHER);
        // The cluster also watches what is playing (the Now playing item reads it) without
        // making it a reading of its own: nothing playing must not mark media missing for a tap.
        boolean media = wants(ReadingKind.MEDIA)
            || (glyphsShown() && mOnScreen && !mOff.contains(ReadingKind.MEDIA));
        // The glyphs are a live gauge: they take the card's faster cadence (every 1.5 s), smoothed by
        // the same steps and holds as the numbers, so they follow the load without flicker.
        boolean fast = mCard || glyphsShown();
        boolean processes = stats && mCard && mProcesses;
        if (stats != mSamplerWanted || hardware != mHardwareWanted || fast != mCardWanted
                || processes != mProcessesWanted) {
            if (stats && !mSamplerWanted) {
                // A sampler turned on shows the real value at once, not a glide out of an old one.
                mCpu.reset();
                mMemory.reset();
            }
            // A stopped sampler's lines end there: a later run starts them afresh, never across a gap.
            if (!stats && mSamplerWanted) mDetails.samplerStopped();
            mSamplerWanted = stats;
            mHardwareWanted = hardware;
            mCardWanted = fast;
            mProcessesWanted = processes;
            mHost.samplerWanted(stats, hardware, fast, processes);
        }
        mBattery.setListening(battery);
        if (battery && mBattery.latest() != BatteryChipState.UNKNOWN) {
            mCharging = mBattery.latest().kind() == BatteryChipState.Kind.CHARGING;
            mSet.put(ReadingKind.BATTERY, ReadingFormat.battery(mBattery.latest().text()));
            details(mBattery.latest());
        }
        if (media != mObservingMedia) {
            mObservingMedia = media;
            if (media) TopPaneFeed.addObserver(this);
            else TopPaneFeed.removeObserver(this);
        }
        if (mRunning.contains(ReadingKind.MEDIA) && mSet.get(ReadingKind.MEDIA) == null) {
            mSet.put(ReadingKind.MEDIA, TopPaneFeed.getMedia() != null ? ReadingFormat.media() : null);
        }
        if (weather) mHost.weatherWanted();
    }

    /** Hands the view and the card what changed since they were last told. */
    private void changed() {
        ReadingValue value = mOn ? mSet.shown(mChosen) : null;
        if (mOn && mFront) {
            ReadingValue weather = mOff.contains(ReadingKind.WEATHER) ? null : mSet.get(ReadingKind.WEATHER);
            if (weather != mWeatherValue) {
                mWeatherValue = weather;
                mWeatherText = weather == null ? "" : weather.full();
            }
            boolean drawn = mGlyphs.update(number(ReadingKind.CPU), number(ReadingKind.RAM),
                number(ReadingKind.BATTERY), mCharging, mWeatherText);
            drawn |= mGlyphs.setSky(mWeatherValue == null ? null : mSky);
            drawn |= mGlyphs.setShape(!mOff.contains(ReadingKind.CPU), !mOff.contains(ReadingKind.RAM),
                !mOff.contains(ReadingKind.BATTERY),
                !mOff.contains(ReadingKind.MEDIA) && TopPaneFeed.getMedia() != null);
            com.termux.app.statusbar.TopPaneMediaState media =
                mOff.contains(ReadingKind.MEDIA) ? null : TopPaneFeed.getMedia();
            drawn |= mGlyphs.updateExtras(mGpu ? mGpuPercent : ReadingGlyphs.UNKNOWN, media);
            if (drawn || !mGlyphsTold) {
                mGlyphsTold = true;
                mSink.onGlyphs(mGlyphs);
            }
        } else {
            mGlyphsTold = false;
        }
        if (!mDrawnOnce || mOn != mDrawnShown || !java.util.Objects.equals(value, mDrawn)) {
            mDrawnOnce = true;
            mDrawnShown = mOn;
            mDrawn = value;
            mSink.onSlot(mOn, value);
        }
        if (mCard) mSink.onAll(mSet);
    }

    /** {@code kind}'s whole-number reading, or {@link ReadingGlyphs#UNKNOWN} while it has none. */
    private int number(@NonNull ReadingKind kind) {
        ReadingValue value = mSet.get(kind);
        if (value == null) return ReadingGlyphs.UNKNOWN;
        try {
            return Integer.parseInt(value.number);
        } catch (NumberFormatException e) {
            return ReadingGlyphs.UNKNOWN;
        }
    }

    /** The pane is going away: no source stays running for a bar that is gone. */
    public void release() {
        mOn = false;
        sync();
    }
}
