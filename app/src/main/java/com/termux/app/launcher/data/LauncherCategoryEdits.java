package com.termux.app.launcher.data;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.launcher.drawer.AppDrawerCategory;
import com.termux.app.launcher.drawer.AppDrawerCategoryList;
import com.termux.app.launcher.model.LauncherAppEntry;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The person's own changes to the category list, each kept in every store it touches: the list, the
 * tile order, the drags and {@code app-categories.conf}.
 */
public final class LauncherCategoryEdits {

    private final Context context;
    private final LauncherCategoryListStore list;
    private final LauncherCategoryOrderStore order;
    private final LauncherCategoryOverrideStore overrides;

    public LauncherCategoryEdits(@NonNull Context context, @NonNull LauncherCategoryListStore list,
                                 @NonNull LauncherCategoryOrderStore order,
                                 @NonNull LauncherCategoryOverrideStore overrides) {
        this.context = context.getApplicationContext();
        this.list = list;
        this.order = order;
        this.overrides = overrides;
    }

    /**
     * Makes a category named {@code title}, last above Other in the list and in the tile order.
     *
     * @return the new category, or null for an empty name
     */
    @Nullable
    public AppDrawerCategory create(@NonNull String title) {
        AppDrawerCategoryList.Added added = list.current().withCategory(title, null, null);
        if (added.category == null) return null;
        list.write(added.list);
        List<String> stored = order.read();
        if (!stored.isEmpty() && !stored.contains(added.category.slug)) {
            List<String> next = new ArrayList<>(stored);
            int other = next.indexOf(AppDrawerCategory.OTHER.slug);
            if (other < 0) next.add(added.category.slug);
            else next.add(other, added.category.slug);
            order.write(next);
        }
        return added.category;
    }

    public void rename(@NonNull String slug, @NonNull String title) {
        // A built-in given back its shipped name is the built-in again, shipped words and all.
        com.termux.app.launcher.drawer.AppDrawerCategory category = list.current().fromSlug(slug);
        boolean shipped = category != null && category.isBuiltIn()
            && category.labelRes != 0 && context.getString(category.labelRes).equalsIgnoreCase(title.trim());
        list.write(list.current().renamed(slug, shipped ? null : title));
    }

    /**
     * Deletes a category: it leaves the list and the tile order, its drags are forgotten and its
     * section leaves the config file, so its apps fall to the drawer's own rules at once. Blocking:
     * the package manager and the file.
     *
     * @return the packages that were in it, for the model to sort again
     */
    @WorkerThread
    @NonNull
    public List<String> delete(@NonNull String slug, @NonNull List<LauncherAppEntry> catalogue)
            throws IOException {
        List<String> were = new ArrayList<>();
        for (Map.Entry<String, String> now : LauncherCategoryPendingApps.categoryNow(context, catalogue).entrySet())
            if (slug.equals(now.getValue())) were.add(now.getKey());
        AppDrawerCategoryList before = list.current();
        list.write(before.without(slug));
        List<String> stored = order.read();
        if (stored.remove(slug)) order.write(stored);
        overrides.clearCategory(slug);
        dropSection(LauncherCategoryFile.defaultFile(), slug, before);
        LauncherAppDataProvider.getInstance(context).invalidate();
        return were;
    }

    /**
     * Takes an accepted suggestion: the new list, a merged category's drags and file lines moved to
     * the one it joined, a split category's dropped (its apps are sorted again), and the tile order
     * without the categories that went. Blocking: the file.
     */
    @WorkerThread
    public void apply(@NonNull LauncherCategorySuggestions.Applied applied) throws IOException {
        AppDrawerCategoryList before = list.current();
        list.write(applied.list);
        File file = LauncherCategoryFile.defaultFile();
        for (Map.Entry<String, String> merged : applied.mergedInto.entrySet()) {
            overrides.moveCategory(merged.getKey(), merged.getValue());
            mergeSection(file, merged.getKey(), merged.getValue(), before);
        }
        for (String slug : applied.split) {
            overrides.clearCategory(slug);
            dropSection(file, slug, before);
        }
        List<String> stored = order.read();
        if (!stored.isEmpty() && stored.retainAll(applied.list.slugs())) order.write(stored);
        LauncherAppDataProvider.getInstance(context).invalidate();
    }

    /** Moves the lines of every section naming {@code from} into the section for {@code to}. */
    static void mergeSection(@NonNull File file, @NonNull String from, @NonNull String to,
                             @NonNull AppDrawerCategoryList list) throws IOException {
        if (!file.isFile()) return;
        LauncherCategoryFile existing = LauncherCategoryFile.parse(file);
        LinkedHashMap<String, List<String>> sections = new LinkedHashMap<>();
        List<String> moving = new ArrayList<>();
        for (Map.Entry<String, List<String>> section : existing.sections().entrySet()) {
            AppDrawerCategory named = list.resolveName(section.getKey());
            if (named != null && from.equals(named.slug)) moving.addAll(section.getValue());
            else sections.put(section.getKey(), new ArrayList<>(section.getValue()));
        }
        if (moving.isEmpty()) return;
        List<String> target = sections.get(to);
        if (target == null) {
            target = new ArrayList<>();
            sections.put(to, target);
        }
        target.addAll(moving);
        LauncherCategoryFile.of(sections).write(file);
    }

    /** Removes every section that names {@code slug} in {@code list}, by any name, from the file. */
    static void dropSection(@NonNull File file, @NonNull String slug, @NonNull AppDrawerCategoryList list)
            throws IOException {
        if (!file.isFile()) return;
        LauncherCategoryFile existing = LauncherCategoryFile.parse(file);
        LinkedHashMap<String, List<String>> sections = new LinkedHashMap<>();
        boolean dropped = false;
        for (Map.Entry<String, List<String>> section : existing.sections().entrySet()) {
            AppDrawerCategory named = list.resolveName(section.getKey());
            if (named != null && slug.equals(named.slug)) {
                dropped = true;
                continue;
            }
            sections.put(section.getKey(), section.getValue());
        }
        if (dropped) LauncherCategoryFile.of(sections).write(file);
    }
}
