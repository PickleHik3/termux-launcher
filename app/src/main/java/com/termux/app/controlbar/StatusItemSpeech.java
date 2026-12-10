package com.termux.app.controlbar;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.controlbar.dock.DockBlock;

/**
 * What a screen reader says for one status item in the Dock or the top row: its name and the exact
 * value it shows ("Memory 76%"), whatever its size draws of it. Glyph-only items say the number they
 * hide; an item with nothing to show yet says its name alone.
 */
final class StatusItemSpeech {

    private StatusItemSpeech() {}

    @NonNull
    static String of(@NonNull Context context, @NonNull DockBlock block, @Nullable ReadingGlyphs glyphs,
                     @NonNull String clock, int waiting) {
        String name = context.getString(nameOf(block));
        String value = valueOf(context, block, glyphs, clock, waiting);
        return value.isEmpty() ? name : context.getString(R.string.control_bar_reading, name, value);
    }

    @NonNull
    private static String valueOf(@NonNull Context context, @NonNull DockBlock block, @Nullable ReadingGlyphs glyphs,
                                  @NonNull String clock, int waiting) {
        switch (block) {
            case CPU: return glyphs == null ? "" : percent(glyphs.cpu());
            case MEMORY: return glyphs == null ? "" : percent(glyphs.ram());
            case GPU: return glyphs == null ? "" : percent(glyphs.gpu());
            case BATTERY: {
                if (glyphs == null || glyphs.battery() < 0) return "";
                String level = percent(glyphs.battery());
                return glyphs.charging()
                    ? level + ", " + context.getString(R.string.control_bar_reading_charging) : level;
            }
            case WEATHER: return glyphs == null ? "" : glyphs.weather();
            case CLOCK: return clock;
            case NOTIFICATIONS: return waiting > 0 ? Integer.toString(waiting) : "";
            case MEDIA: {
                String title = glyphs == null ? "" : glyphs.mediaTitle();
                return title.isEmpty() ? context.getString(R.string.control_bar_reading_no_media) : title;
            }
            default: return "";
        }
    }

    @NonNull
    private static String percent(int value) {
        return value < 0 ? "" : value + "%";
    }

    private static int nameOf(@NonNull DockBlock block) {
        switch (block) {
            case CPU: return R.string.dock_item_cpu;
            case MEMORY: return R.string.dock_item_memory;
            case GPU: return R.string.dock_item_gpu;
            case BATTERY: return R.string.dock_item_battery;
            case WEATHER: return R.string.dock_item_weather;
            case NOTIFICATIONS: return R.string.dock_item_notifications;
            case TEXT_SIZE: return R.string.dock_item_text_size;
            case CLOCK: return R.string.dock_item_clock;
            case MEDIA: return R.string.dock_item_media;
            default: return R.string.control_bar_reading_none;
        }
    }
}
