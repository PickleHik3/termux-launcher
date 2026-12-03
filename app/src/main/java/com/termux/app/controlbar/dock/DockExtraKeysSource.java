package com.termux.app.controlbar.dock;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.settings.properties.SharedProperties;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.extrakeys.ExtraKeysConstants;
import com.termux.shared.termux.extrakeys.ExtraKeysInfo;
import com.termux.shared.termux.settings.properties.TermuxPropertyConstants;
import com.termux.shared.termux.settings.properties.TermuxSharedProperties;

import java.io.File;
import java.util.Properties;

/**
 * The extra keys a user wrote in {@code termux.properties} for a terminal, as the old strip chose
 * them: the terminal's own pair of lines when written, else the general pair, with the style. A
 * line that is absent or blank is not the user's (the shipped default is what shows then, and it is
 * not theirs to import); a line that does not parse is no line. Never throws, never shows a notice.
 */
public final class DockExtraKeysSource {

    /** Raw property values as stored; null when the line is absent. */
    public interface Lines {
        @Nullable String get(@NonNull String key);
    }

    /** The parsed pages: the first is never null, the second is null when there is no second page. */
    public static final class Pages {
        @NonNull public final ExtraKeysInfo page1;
        @Nullable public final ExtraKeysInfo page2;

        Pages(@NonNull ExtraKeysInfo page1, @Nullable ExtraKeysInfo page2) {
            this.page1 = page1;
            this.page2 = page2;
        }
    }

    private DockExtraKeysSource() {}

    /** The user's keys from the first {@code termux.properties} found, or null when they wrote none. */
    @Nullable
    public static Pages read(@NonNull Context context) {
        try {
            File file = SharedProperties.getPropertiesFileFromList(
                TermuxConstants.TERMUX_PROPERTIES_FILE_PATHS_LIST, TermuxSharedProperties.LOG_TAG);
            // No context: a file that cannot be read is no keys, not a toast.
            final Properties properties = SharedProperties.getPropertiesFromFile(null, file, null);
            if (properties == null) return null;
            return read(new Lines() {
                @Nullable
                @Override
                public String get(@NonNull String key) {
                    return properties.getProperty(key);
                }
            });
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * The keys the old strip showed when the properties were silent: the shipped first page with the
     * default style, and the shipped second page when it holds keys.
     */
    @Nullable
    public static Pages shipped() {
        String style = TermuxPropertyConstants.DEFAULT_IVALUE_EXTRA_KEYS_STYLE;
        ExtraKeysInfo first = parse(TermuxPropertyConstants.DEFAULT_IVALUE_EXTRA_KEYS, style);
        ExtraKeysInfo second = parse(TermuxPropertyConstants.DEFAULT_IVALUE_EXTRA_KEYS2, style);
        if (first == null) {
            first = second;
            second = null;
        }
        return first == null ? null : new Pages(first, second);
    }

    /** The user's keys among {@code lines}, or null when they wrote none that parse. */
    @Nullable
    public static Pages read(@NonNull Lines lines) {
        String style = TermuxSharedProperties.getExtraKeysStyleInternalPropertyValueFromValue(
            lines.get(TermuxPropertyConstants.KEY_EXTRA_KEYS_STYLE));
        String page1 = written(lines.get(TermuxPropertyConstants.KEY_EXTRA_KEYS_TERMINAL));
        String page2;
        if (page1 != null) {
            page2 = written(lines.get(TermuxPropertyConstants.KEY_EXTRA_KEYS_TERMINAL2));
        } else {
            page1 = written(lines.get(TermuxPropertyConstants.KEY_EXTRA_KEYS));
            page2 = written(lines.get(TermuxPropertyConstants.KEY_EXTRA_KEYS2));
        }
        ExtraKeysInfo first = parse(page1, style);
        ExtraKeysInfo second = parse(page2, style);
        if (first == null) {
            first = second;
            second = null;
        }
        return first == null ? null : new Pages(first, second);
    }

    @Nullable
    private static String written(@Nullable String value) {
        return TermuxSharedProperties.getTargetExtraKeysPageFromValue(value);
    }

    @Nullable
    private static ExtraKeysInfo parse(@Nullable String value, @NonNull String style) {
        if (value == null) return null;
        try {
            ExtraKeysInfo info = new ExtraKeysInfo(value, style, ExtraKeysConstants.CONTROL_CHARS_ALIASES);
            return info.getMatrix().length == 0 ? null : info;
        } catch (Exception e) {
            return null;
        }
    }
}
