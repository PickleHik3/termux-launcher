package com.termux.app.launcher.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.drawer.AppDrawerCategory;
import com.termux.app.launcher.drawer.AppDrawerCategoryClassifier;
import com.termux.app.launcher.model.X11Apps;
import com.termux.shared.logger.Logger;

import com.termux.app.launcher.drawer.AppDrawerCategoryList;

import java.io.File;
import java.io.IOException;
import java.util.Collection;

/**
 * The drawer's USER-stage answer, read from two places at once: the in-app override store and the
 * hand-editable {@code app-categories.conf}.
 *
 * <p><b>Precedence.</b> An explicit in-app drag wins over the file, always. Dragging an icon into a
 * category is a stated intent by a person holding the phone; a generated or scripted file may not
 * overrule it. The file only answers for packages the user never placed by hand.
 *
 * <p><b>New sections.</b> A section someone typed that names no category the phone has (say
 * {@code [Audio]}) makes that category, once, when the file is read after it changed: the file and
 * the drawer can say the same things. A name is matched as a slug, as words ("Kuwait services"),
 * or as the title a category shows.
 */
public final class LauncherCategoryAssignmentSource
    implements AppDrawerCategoryClassifier.OverrideLookup {

    private static final String LOG_TAG = "LauncherCategoryAssignmentSource";

    /** The phone's category list, and the way the file's new sections join it. */
    public interface Categories {
        @NonNull AppDrawerCategoryList current();

        /** Makes a category for each name the list cannot resolve; returns the list after. */
        @NonNull AppDrawerCategoryList adoptNames(@NonNull Collection<String> names);
    }

    @NonNull private final LauncherCategoryOverrideStore overrides;
    @NonNull private final Categories categories;
    @NonNull private final File categoryFile;

    @Nullable private LauncherCategoryFile parsed;
    private boolean loaded;
    private long cachedLastModified;
    private long cachedLength;
    private int fileVersion;

    public LauncherCategoryAssignmentSource(@NonNull LauncherCategoryOverrideStore overrides,
                                            @NonNull LauncherCategoryListStore list) {
        this(overrides, of(list), LauncherCategoryFile.defaultFile());
    }

    public LauncherCategoryAssignmentSource(@NonNull LauncherCategoryOverrideStore overrides,
                                            @NonNull Categories categories,
                                            @NonNull File categoryFile) {
        this.overrides = overrides;
        this.categories = categories;
        this.categoryFile = categoryFile;
    }

    @NonNull
    static Categories of(@NonNull LauncherCategoryListStore store) {
        return new Categories() {
            @NonNull @Override public AppDrawerCategoryList current() {
                return store.current();
            }

            @NonNull @Override public AppDrawerCategoryList adoptNames(@NonNull Collection<String> names) {
                return store.adoptNames(names);
            }
        };
    }

    /** The user's choice for {@code packageName}, by the phone's current list. */
    @Nullable
    public AppDrawerCategory categoryForPackage(@NonNull String packageName) {
        beforePass();
        return categoryForPackage(packageName, categories.current());
    }

    /** Reads the file if it changed, so its new sections are categories before the pass reads the list. */
    @Override
    public void beforePass() {
        file();
    }

    @Override
    @Nullable
    public AppDrawerCategory categoryForPackage(@NonNull String packageName,
                                                @NonNull AppDrawerCategoryList list) {
        AppDrawerCategory dragged = resolve(list, overrides.get(packageName));
        if (dragged != null) return dragged;
        // x11:linux (X11Apps.PACKAGE) is the one package every Linux app shares; a bare line for it
        // in the file is never a person's choice, only a categoriser run that had to guess one
        // category for every Linux app at once (or a stale hand edit copying that mistake). The file
        // answers for nothing here so it self-heals with no user action; an explicit drag above still
        // wins, unaffected by this check.
        if (X11Apps.PACKAGE.equals(packageName)) return null;
        LauncherCategoryFile file = file();
        if (file == null) return null;
        return resolve(list, file.categoryForPackage(packageName));
    }

    /** Moves on when the file has changed since it was last asked: a sort, a paste or a hand edit. */
    public synchronized int fileVersion() {
        file();
        return fileVersion;
    }

    /** Forces the next read to hit the disk; call after writing the file. */
    public synchronized void invalidate() {
        loaded = false;
        cachedLastModified = 0L;
        cachedLength = 0L;
    }

    /** @return the parsed file, or null when it is absent or has never parsed cleanly. */
    @Nullable
    private synchronized LauncherCategoryFile file() {
        // Two stats per drawer open, not a parse: the cached copy stays valid until the file's
        // mtime or size moves. A missing file caches as a null parse for the same reason, so an
        // unconfigured device does not stat-storm on every classify pass.
        long lastModified = categoryFile.lastModified();
        long length = categoryFile.length();
        if (loaded && lastModified == cachedLastModified && length == cachedLength) return parsed;
        cachedLastModified = lastModified;
        cachedLength = length;
        loaded = true;
        fileVersion++;
        if (!categoryFile.isFile()) {
            parsed = null;
            return null;
        }
        try {
            parsed = LauncherCategoryFile.parse(categoryFile);
            // Sections someone added since the last read become categories, before any line in
            // them is resolved. Only on a changed file, so a category deleted in the drawer is not
            // brought back by the next read of a file that still names it.
            categories.adoptNames(parsed.sectionOrder());
            // Logged once per file change, not per classify() call: this is read for every Linux
            // app on every drawer rebuild, and the file's own mtime/length cache above already
            // limits how often parsing (and so this check) actually runs.
            if (parsed.categoryForPackage(X11Apps.PACKAGE) != null) {
                Logger.logWarn(LOG_TAG, categoryFile.getAbsolutePath()
                    + " assigns the reserved package " + X11Apps.PACKAGE
                    + " to a category; ignoring it, since it names every Linux app at once, not one.");
            }
        } catch (IOException ignored) {
            // A half-written or unreadable file is not a reason to forget what the user assigned:
            // keep the last good parse and try again once the file changes.
        }
        return parsed;
    }

    @Nullable
    private static AppDrawerCategory resolve(@NonNull AppDrawerCategoryList list, @Nullable String name) {
        AppDrawerCategory category = list.resolveName(name);
        return category == null || category.synthetic ? null : category;
    }
}
