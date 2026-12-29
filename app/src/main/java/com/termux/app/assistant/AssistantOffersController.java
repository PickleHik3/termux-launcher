package com.termux.app.assistant;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.format.Formatter;

import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.app.launcher.data.LauncherCategorySortService;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.drawer.AppDrawerLayoutConfig;
import com.termux.app.launcher.drawer.AppDrawerViewType;
import com.termux.app.launcher.data.LauncherCategoryPendingApps;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.shell.TermuxShellUtils;

import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * Runs the app's own offers in the page's field (#383): reads the two values, asks the pure {@link AssistantOffersPolicy}
 * what to show, remembers Not now and does what the buttons say. The pending-apps count is the
 * drawer nudge's own and the tmp size is read at most once an hour, both off the main thread and
 * only while the page is shown. Nothing here touches a chat or the model.
 */
final class AssistantOffersController {

    /** What an offer asks of the page around it. */
    interface Host {
        /** Starts the categorization sort, or opens the drawer's settings when no model can run it. */
        void sortNow();

        /** Tells the user plainly what a button did. */
        void say(@NonNull String message);
    }

    /**
     * One offer kind in one place: its threshold, where Not now is kept, the value it reads, the
     * words and the button. Indexed by {@link AssistantOffersPolicy.Kind#ordinal()}; a new kind
     * adds its entry here and its due rule to the policy.
     */
    private abstract class Entry {
        final String key;
        final long threshold;
        final int icon;
        final int actionRes;
        final Runnable action;
        long dismissed = AssistantOffersPolicy.NONE;

        Entry(String key, long threshold, int icon, int actionRes, Runnable action) {
            this.key = key;
            this.threshold = threshold;
            this.icon = icon;
            this.actionRes = actionRes;
            this.action = action;
        }

        abstract long value();

        abstract String message(long value);
    }

    private final Context context;
    private final Consumer<AssistantNoticeView.Content> field;
    private final SharedPreferences prefs;
    private final Executor io;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Host host;
    private final AssistantTmpHousekeeping.Clearer clearer;
    private final Entry[] entries;

    private long pendingApps = AssistantOffersPolicy.NONE;
    private long tmpBytes = AssistantOffersPolicy.NONE;
    private long measuredAt;
    private boolean measuring;
    private boolean clearing;
    private boolean shown;

    AssistantOffersController(@NonNull Context context, @NonNull Consumer<AssistantNoticeView.Content> field,
                              @NonNull SharedPreferences prefs, @NonNull Executor io, @NonNull Host host) {
        this.context = context.getApplicationContext();
        this.field = field;
        this.prefs = prefs;
        this.io = io;
        this.host = host;
        this.clearer = TermuxShellUtils::clearTermuxTMPDIROlderThan;
        this.entries = new Entry[AssistantOffersPolicy.Kind.values().length];
        entries[AssistantOffersPolicy.Kind.PENDING.ordinal()] = new Entry("offer_dismissed_unsorted",
            AssistantOffersPolicy.PENDING_THRESHOLD, R.drawable.ic_ms_category, R.string.assistant_offer_unsorted_action, this::sortNow) {
            @Override long value() { return pendingApps; }

            @Override String message(long value) {
                int n = (int) value;
                return AssistantOffersController.this.context.getResources()
                    .getQuantityString(R.plurals.assistant_offer_unsorted, n, n);
            }
        };
        entries[AssistantOffersPolicy.Kind.TMP.ordinal()] = new Entry("offer_dismissed_tmp",
            AssistantOffersPolicy.TMP_THRESHOLD_BYTES, R.drawable.ic_ms_cleaning_services, R.string.assistant_offer_tmp_action, this::clearOldFiles) {
            @Override long value() { return tmpBytes; }

            @Override String message(long value) {
                Context c = AssistantOffersController.this.context;
                return c.getString(R.string.assistant_offer_tmp, Formatter.formatFileSize(c, value));
            }
        };
    }

    /** Sort now: the offer is handled until the count is read again, and not offered while a sort runs. */
    private void sortNow() {
        host.sortNow();
        pendingApps = AssistantOffersPolicy.NONE;
        apply();
    }

    /** The page is on screen: count the waiting apps and, if an hour has passed, measure tmp. */
    void onShown() {
        shown = true;
        apply();
        countPending();
        measureTmp(false);
    }

    void onHidden() {
        shown = false;
    }

    // ------------------------------------------------------------------------ measuring

    private void countPending() {
        try {
            LauncherCategoryPendingApps.countWaitingAsync(context,
                LauncherAppDataProvider.getInstance(context).getAllApps(), waiting -> {
                    pendingApps = LauncherCategorySortService.isRunning() ? AssistantOffersPolicy.NONE
                        : AssistantOffersPolicy.pendingValue(waiting, drawerShowsCategories());
                    apply();
                });
        } catch (RuntimeException ignored) {
            // An offer is a nicety; no count says nothing.
        }
    }

    /** The drawer nudge only runs in a drawer that shows categories; a plain list gets no offer either. */
    private boolean drawerShowsCategories() {
        TermuxAppSharedPreferences drawerPrefs = TermuxAppSharedPreferences.build(context);
        if (drawerPrefs == null) return false;
        AppDrawerViewType type = AppDrawerLayoutConfig.from(drawerPrefs).viewType;
        return type == AppDrawerViewType.CATEGORIES || type == AppDrawerViewType.DEFAULT;
    }

    private void measureTmp(boolean force) {
        if (measuring || clearing) return;
        long now = SystemClock.elapsedRealtime();
        if (!force && !AssistantOffersPolicy.measureDue(measuredAt, now)) return;
        measuring = true;
        measuredAt = now;
        try {
            io.execute(() -> {
                long bytes = TermuxShellUtils.getTermuxTMPDIRSize();
                main.post(() -> {
                    measuring = false;
                    tmpBytes = bytes;
                    apply();
                });
            });
        } catch (RuntimeException e) {
            measuring = false;
        }
    }

    // --------------------------------------------------------------------------- strip

    private void apply() {
        for (Entry e : entries) {
            long d = prefs.getLong(e.key, AssistantOffersPolicy.NONE);
            if (AssistantOffersPolicy.forgetDismissal(e.value(), e.threshold, d)) {
                prefs.edit().remove(e.key).apply();
                d = AssistantOffersPolicy.NONE;
            }
            e.dismissed = d;
        }
        // One at a time: the field is part of the Dock, which stands no taller than it must.
        List<AssistantOffersPolicy.Offer> offers = AssistantOffersPolicy.offers(pendingApps, tmpBytes,
            entry(AssistantOffersPolicy.Kind.PENDING).dismissed, entry(AssistantOffersPolicy.Kind.TMP).dismissed);
        field.accept(offers.isEmpty() ? null : contentFor(entry(offers.get(0).kind), offers.get(0).value));
    }

    @NonNull
    private Entry entry(@NonNull AssistantOffersPolicy.Kind kind) {
        return entries[kind.ordinal()];
    }

    @NonNull
    private AssistantNoticeView.Content contentFor(@NonNull Entry e, long value) {
        Runnable dismiss = () -> {
            prefs.edit().putLong(e.key, value).apply();
            apply();
        };
        return new AssistantNoticeView.Content(e.message(value), "", -1, false, null, null,
            context.getString(e.actionRes), e.action, false).closes(dismiss).withIcon(e.icon);
    }

    // ----------------------------------------------------------------------- clearing

    private void clearOldFiles() {
        if (clearing) return;
        clearing = true;
        try {
            io.execute(() -> {
                long freed = AssistantTmpHousekeeping.clearOld(clearer);
                main.post(() -> {
                    clearing = false;
                    host.say(freed > 0
                        ? context.getString(R.string.assistant_offer_freed, Formatter.formatFileSize(context, freed))
                        : context.getString(R.string.assistant_offer_nothing_to_clear));
                    if (shown) measureTmp(true);
                    else measuredAt = 0L;
                });
            });
        } catch (RuntimeException e) {
            clearing = false;
        }
    }
}
