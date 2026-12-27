package com.termux.app;

import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.assistant.PaletteGuide;
import com.termux.app.fragments.settings.SettingsSearchRank;
import com.termux.app.fragments.settings.trmx.PaletteSettings;
import com.termux.app.help.HelpActivity;
import com.termux.app.terminal.CommandPaletteSources;
import com.termux.shared.logger.Logger;

import java.util.function.ToIntFunction;

/**
 * The command palette's settings and guide rows: Settings' own search and ranking, and the guide
 * the APK carries. It keeps nothing between loads.
 */
public final class PaletteSearchSources implements CommandPaletteSources {

    private static final String LOG_TAG = "PaletteSearchSources";

    @Override
    @WorkerThread
    public void load(@NonNull Context context, @NonNull Sink sink) {
        // A source that cannot be read costs its own rows and nothing else.
        try {
            for (PaletteSettings.Setting setting : PaletteSettings.load(context))
                sink.setting(setting.title, setting.summary, setting.phrases, setting.breadcrumb,
                    setting.target, setting.editMode, setting.identity);
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Settings are left out of search", e);
        }
        try {
            PaletteGuide guide = PaletteGuide.load(context);
            for (PaletteGuide.Section section : guide.sections())
                sink.section(section.heading, section.path, section.target, section.asked);
            sink.guideOrder(guide::order);
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "The guide is left out of search", e);
        }
    }

    @NonNull
    @Override
    public ToIntFunction<String> titleRanks(@NonNull String needle) {
        String singular = SettingsSearchRank.singularOf(needle);
        String[] words = needle.split("\\s+");
        return title -> {
            int rank = SettingsSearchRank.of(title, "", needle, singular, words);
            // A title that only holds the words somewhere is left to the phrase matching.
            return rank <= SettingsSearchRank.WORD_START ? rank : SettingsSearchRank.NONE;
        };
    }

    @Nullable
    @Override
    public Intent settingIntent(@NonNull Context context, @NonNull String target) {
        return PaletteSettings.intent(context, target);
    }

    @Nullable
    @Override
    public Intent guideIntent(@NonNull Context context, @NonNull String target) {
        return HelpActivity.guideIntent(context, target);
    }
}
