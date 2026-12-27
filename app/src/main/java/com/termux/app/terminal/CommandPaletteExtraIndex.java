package com.termux.app.terminal;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.view.ContextThemeWrapper;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import com.termux.R;
import com.termux.shared.logger.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/**
 * Loads {@link CommandPaletteExtras.Index} on a thread of its own. Nothing here is cached: the
 * palette holds the answer while it is open and drops it on closing, since the launcher's process
 * never dies.
 */
final class CommandPaletteExtraIndex {

    private static final String LOG_TAG = "CommandPaletteExtraIndex";

    private CommandPaletteExtraIndex() {}

    /** Builds the index for {@code context}'s language and hands it over on the main thread. */
    static void load(@NonNull Context context, @NonNull CommandPaletteSources sources,
                     @NonNull Consumer<CommandPaletteExtras.Index> done) {
        Configuration configuration =
            new Configuration(context.getResources().getConfiguration());
        Context app = context.getApplicationContext();
        Handler main = new Handler(Looper.getMainLooper());
        // A looper, because Settings' rows are inflated to be read and some make a Handler.
        HandlerThread thread =
            new HandlerThread("palette-index", Process.THREAD_PRIORITY_BACKGROUND);
        thread.start();
        new Handler(thread.getLooper()).post(() -> {
            try {
                CommandPaletteExtras.Index index = build(new ContextThemeWrapper(
                    app.createConfigurationContext(configuration),
                    R.style.Theme_TermuxApp_DayNight_NoActionBar), sources);
                main.post(() -> done.accept(index));
            } catch (RuntimeException e) {
                // The palette goes on with its direct matches.
                Logger.logStackTraceWithMessage(LOG_TAG, "Search index not built", e);
            } finally {
                thread.quitSafely();
            }
        });
    }

    @WorkerThread
    @NonNull
    static CommandPaletteExtras.Index build(@NonNull Context context,
                                            @NonNull CommandPaletteSources sources) {
        List<CommandPaletteExtras.Setting> settings = new ArrayList<>();
        List<CommandPaletteExtras.Section> sections = new ArrayList<>();
        CommandPaletteSources.GuideOrder[] order = {query -> Collections.emptyList()};
        sources.load(context, new CommandPaletteSources.Sink() {
            @Override
            public void setting(@NonNull String title, @NonNull String summary,
                                @NonNull List<String> phrases, @NonNull String breadcrumb,
                                @NonNull String target, boolean editMode,
                                @NonNull String identity) {
                settings.add(new CommandPaletteExtras.Setting(title, summary, phrases, breadcrumb,
                    target, editMode, identity));
            }

            @Override
            public void section(@NonNull String heading, @NonNull String path,
                                @NonNull String target, @NonNull List<String> asked) {
                sections.add(new CommandPaletteExtras.Section(heading, path, target, asked));
            }

            @Override
            public void guideOrder(@NonNull CommandPaletteSources.GuideOrder given) {
                order[0] = given;
            }
        });
        return new CommandPaletteExtras.Index(CommandPaletteSynonyms.load(context), settings,
            sections, sources::titleRanks, order[0]);
    }
}
