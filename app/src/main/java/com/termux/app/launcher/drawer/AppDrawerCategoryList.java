package com.termux.app.launcher.drawer;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * The categories one phone has, in their default order, under their current names: the built-ins
 * it kept (renamed or not) and the ones the user made. Immutable; every change returns a new list,
 * which {@code AppDrawerCategoryListStore} keeps.
 *
 * <p>Also holds the built-ins this phone was never given ({@link #pending()}): a default shipped
 * after the phone first sorted its drawer is offered as a suggestion, not slipped into the list,
 * and one the user turned down or deleted is remembered so it is not offered again.
 */
public final class AppDrawerCategoryList {

    @NonNull private final List<AppDrawerCategory> categories;
    @NonNull private final Map<String, String> descriptions;
    @NonNull private final List<String> pending;
    @NonNull private final List<String> removed;

    private AppDrawerCategoryList(@NonNull List<AppDrawerCategory> categories,
                                  @NonNull Map<String, String> descriptions,
                                  @NonNull List<String> pending, @NonNull List<String> removed) {
        this.categories = Collections.unmodifiableList(new ArrayList<>(categories));
        this.descriptions = Collections.unmodifiableMap(new HashMap<>(descriptions));
        this.pending = Collections.unmodifiableList(new ArrayList<>(pending));
        this.removed = Collections.unmodifiableList(new ArrayList<>(removed));
    }

    /** A new install's list: every built-in, in shipped order. */
    @NonNull
    public static AppDrawerCategoryList defaults() {
        return new AppDrawerCategoryList(AppDrawerCategory.builtIns(), Collections.emptyMap(),
            Collections.emptyList(), Collections.emptyList());
    }

    /**
     * A stored list put back together. The fixed built-ins are always present (a store cannot lose
     * the drawer's own groups), and a built-in the store has never heard of, neither listed, pending
     * nor removed, came with a newer build: it is pending, so the phone is asked rather than changed.
     */
    @NonNull
    public static AppDrawerCategoryList restore(@NonNull List<AppDrawerCategory> stored,
                                                @NonNull Map<String, String> descriptions,
                                                @NonNull List<String> pending,
                                                @NonNull List<String> removed) {
        List<AppDrawerCategory> list = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (AppDrawerCategory category : stored) {
            if (category == null || !seen.add(category.slug)) continue;
            AppDrawerCategory builtIn = AppDrawerCategory.builtInFromSlug(category.slug);
            // A stored built-in is this build's. A category the person made under a slug a later
            // built-in took stays theirs ({@code LauncherCategoryListStore.decode} tells them apart).
            list.add(builtIn == null || !category.isBuiltIn() ? category : builtIn.titled(category.title));
        }
        List<String> pendingOut = new ArrayList<>();
        List<String> removedOut = new ArrayList<>();
        for (String slug : removed) if (!seen.contains(slug) && !removedOut.contains(slug)) removedOut.add(slug);
        for (String slug : pending)
            if (!seen.contains(slug) && !removedOut.contains(slug) && !pendingOut.contains(slug)) pendingOut.add(slug);
        for (AppDrawerCategory builtIn : AppDrawerCategory.builtIns()) {
            if (seen.contains(builtIn.slug)) continue;
            if (builtIn.fixed) {
                insertAtShippedPlace(list, builtIn);
                seen.add(builtIn.slug);
            } else if (!removedOut.contains(builtIn.slug) && !pendingOut.contains(builtIn.slug)) {
                pendingOut.add(builtIn.slug);
            }
        }
        Map<String, String> descriptionsOut = new HashMap<>();
        for (Map.Entry<String, String> entry : descriptions.entrySet())
            if (seen.contains(entry.getKey()) && entry.getValue() != null && !entry.getValue().trim().isEmpty())
                descriptionsOut.put(entry.getKey(), entry.getValue().trim());
        return new AppDrawerCategoryList(list, descriptionsOut, pendingOut, removedOut);
    }

    /** Puts a built-in right after its shipped predecessor that the list holds, or first. */
    private static void insertAtShippedPlace(@NonNull List<AppDrawerCategory> list,
                                             @NonNull AppDrawerCategory builtIn) {
        List<AppDrawerCategory> shipped = AppDrawerCategory.builtIns();
        for (int i = shipped.indexOf(builtIn) - 1; i >= 0; i--) {
            int at = list.indexOf(shipped.get(i));
            if (at >= 0) {
                list.add(at + 1, builtIn);
                return;
            }
        }
        list.add(0, builtIn);
    }

    // ------------------------------------------------------------------------ reading

    /** Every category, synthetic ones included, in the default order. */
    @NonNull
    public List<AppDrawerCategory> all() {
        return categories;
    }

    /** The categories an app can be put in: everything but the synthetic views. */
    @NonNull
    public List<AppDrawerCategory> assignable() {
        List<AppDrawerCategory> out = new ArrayList<>();
        for (AppDrawerCategory category : categories) if (!category.synthetic) out.add(category);
        return out;
    }

    /**
     * The categories a model may answer with: everything an app can be put in except the two Linux
     * groups, which hold only what the drawer files by identity. Other stays: it is a model's honest
     * "none of these".
     */
    @NonNull
    public List<AppDrawerCategory> offeredToModel() {
        List<AppDrawerCategory> out = new ArrayList<>();
        for (AppDrawerCategory category : categories)
            if (offered(category)) out.add(category);
        return out;
    }

    public boolean offered(@Nullable AppDrawerCategory category) {
        return category != null && !category.synthetic && contains(category)
            && (!category.fixed || category.equals(AppDrawerCategory.OTHER));
    }

    /** The categories the user can rename, delete and fill: neither synthetic nor fixed. */
    @NonNull
    public List<AppDrawerCategory> editable() {
        List<AppDrawerCategory> out = new ArrayList<>();
        for (AppDrawerCategory category : categories) if (!category.fixed) out.add(category);
        return out;
    }

    public boolean contains(@Nullable AppDrawerCategory category) {
        return category != null && categories.contains(category);
    }

    /**
     * Where this list puts an app that the built-in rules, the known-apps list or a model file under
     * {@code category}: that category as this list names it, or, for a built-in the phone does not
     * have (not taken yet, turned down, deleted), the one that held its apps before. Null when it has
     * neither. A category the person made under a built-in's slug is theirs, not the built-in.
     */
    @Nullable
    public AppDrawerCategory place(@Nullable AppDrawerCategory category) {
        if (category == null) return null;
        AppDrawerCategory here = fromSlug(category.slug);
        if (here != null && (here.isBuiltIn() || !category.isBuiltIn())) return here;
        AppDrawerCategory builtIn = AppDrawerCategory.builtInFromSlug(category.slug);
        return builtIn == null || builtIn.standIn == null ? null : fromSlug(builtIn.standIn.slug);
    }

    /** True when this list holds the built-in itself, under its shipped name or the person's. */
    public boolean has(@NonNull AppDrawerCategory builtIn) {
        AppDrawerCategory here = fromSlug(builtIn.slug);
        return here != null && here.isBuiltIn();
    }

    /**
     * For a name that is a built-in this list does not have: where its apps go instead. Null for
     * any other name.
     */
    @Nullable
    public AppDrawerCategory standInFor(@NonNull String name) {
        AppDrawerCategory builtIn = AppDrawerCategory.builtInFromSlug(meant(name));
        return builtIn == null || builtIn.standIn == null || has(builtIn) ? null : place(builtIn);
    }

    /** True when {@code name} means, in English, a built-in this phone is still to be offered. */
    public boolean pendingNamed(@NonNull String name) {
        return pending.contains(meant(name));
    }

    /** The category with exactly this slug, as this list names it, or null. */
    @Nullable
    public AppDrawerCategory fromSlug(@Nullable String slug) {
        if (slug == null) return null;
        String trimmed = slug.trim();
        for (AppDrawerCategory category : categories) if (category.slug.equals(trimmed)) return category;
        return null;
    }

    /**
     * The shipped English names whose words are not their id ("Work & School" is productivity), so
     * a section typed under the name the drawer shows finds the category it names.
     */
    private static final java.util.Map<String, String> SHOWN_LABEL_SLUGS;

    static {
        java.util.Map<String, String> shown = new java.util.HashMap<>();
        shown.put("communication_social", "social");
        shown.put("work_school", "productivity");
        shown.put("media_entertainment", "entertainment");
        shown.put("health_fitness", "health");
        shown.put("photo_creativity", "photo_video");
        shown.put("travel_local", "travel");
        shown.put("news_reading", "information_reading");
        shown.put("personalization", "personalisation");
        SHOWN_LABEL_SLUGS = java.util.Collections.unmodifiableMap(shown);
    }

    /**
     * What a hand-written name means: a slug, or a name typed the way it reads ("Kuwait services"
     * for {@code kuwait_services}), or the title a category shows. Null when it names none.
     */
    @Nullable
    public AppDrawerCategory resolveName(@Nullable String name) {
        // (Matches, in order: the id, the name's words as an id, a built-in's shown English name,
        // then a title ignoring case.)
        if (name == null || name.trim().isEmpty()) return null;
        AppDrawerCategory exact = fromSlug(name);
        if (exact != null) return exact;
        String words = slugFor(name);
        AppDrawerCategory bySlug = fromSlug(words);
        if (bySlug != null) return bySlug;
        String shown = SHOWN_LABEL_SLUGS.get(words);
        if (shown != null && fromSlug(shown) != null) return fromSlug(shown);
        for (AppDrawerCategory category : categories)
            if (category.title != null && category.title.equalsIgnoreCase(name.trim())) return category;
        return null;
    }

    /** The description a model reads for a category this list made, or null for none. */
    @Nullable
    public String description(@NonNull String slug) {
        return descriptions.get(slug);
    }

    /** Built-ins this phone has not been given yet: each one is offered, not added. */
    @NonNull
    public List<String> pending() {
        return pending;
    }

    /**
     * The pending built-ins to ask about. One whose name a category here already carries, by its id's
     * words, in English or as {@code shownName} gives it in the phone's language, is not asked about:
     * the person has that category.
     */
    @NonNull
    public List<AppDrawerCategory> onOffer(@NonNull Function<AppDrawerCategory, String> shownName) {
        List<AppDrawerCategory> out = new ArrayList<>();
        for (String slug : pending) {
            AppDrawerCategory builtIn = AppDrawerCategory.builtInFromSlug(slug);
            if (builtIn != null && !hasNamed(slug, shownName.apply(builtIn))) out.add(builtIn);
        }
        return out;
    }

    private boolean hasNamed(@NonNull String slug, @Nullable String shownName) {
        for (AppDrawerCategory category : categories)
            if (category.title != null
                && (slug.equals(meant(category.title)) || category.title.equalsIgnoreCase(shownName))) return true;
        return false;
    }

    /** The id {@code name} means, read as an id's words or as a built-in's shown English name. */
    @NonNull
    private static String meant(@NonNull String name) {
        String words = slugFor(name);
        String shown = SHOWN_LABEL_SLUGS.get(words);
        return shown == null ? words : shown;
    }

    /** Built-ins the user deleted or turned down. */
    @NonNull
    public List<String> removed() {
        return removed;
    }

    @NonNull
    public Map<String, String> descriptions() {
        return descriptions;
    }

    /** Every slug in this list, in order. */
    @NonNull
    public List<String> slugs() {
        List<String> out = new ArrayList<>(categories.size());
        for (AppDrawerCategory category : categories) out.add(category.slug);
        return out;
    }

    // ------------------------------------------------------------------------ changes

    /** A list with one category more, and that category as the new list names it. */
    public static final class Added {
        @NonNull public final AppDrawerCategoryList list;
        @Nullable public final AppDrawerCategory category;

        Added(@NonNull AppDrawerCategoryList list, @Nullable AppDrawerCategory category) {
            this.list = list;
            this.category = category;
        }
    }

    /**
     * Adds a category named {@code title}, before {@code beforeSlug} (null: last, above Other). A
     * name that is a removed built-in's slug brings that built-in back. An empty title adds nothing.
     */
    @NonNull
    public Added withCategory(@NonNull String title, @Nullable String description,
                              @Nullable String beforeSlug) {
        String trimmed = title.trim();
        if (trimmed.isEmpty()) return new Added(this, null);
        String base = slugFor(trimmed);
        AppDrawerCategory builtIn = AppDrawerCategory.builtInFromSlug(base);
        AppDrawerCategory added;
        if (builtIn != null && !builtIn.fixed && !contains(builtIn)) {
            added = builtIn.titled(trimmed.equals(base) ? null : trimmed);
        } else {
            String slug = base;
            for (int n = 2; fromSlug(slug) != null || AppDrawerCategory.builtInFromSlug(slug) != null; n++)
                slug = base + "_" + n;
            added = AppDrawerCategory.custom(slug, trimmed);
        }
        List<AppDrawerCategory> list = new ArrayList<>(categories);
        AppDrawerCategory before = beforeSlug == null ? AppDrawerCategory.OTHER : fromSlug(beforeSlug);
        int at = before == null ? -1 : list.indexOf(before);
        if (at < 0) at = list.indexOf(AppDrawerCategory.OTHER);
        if (at < 0) list.add(added);
        else list.add(at, added);
        Map<String, String> nextDescriptions = new HashMap<>(descriptions);
        if (description != null && !description.trim().isEmpty() && !added.isBuiltIn())
            nextDescriptions.put(added.slug, description.trim());
        List<String> nextPending = new ArrayList<>(pending);
        nextPending.remove(added.slug);
        List<String> nextRemoved = new ArrayList<>(removed);
        nextRemoved.remove(added.slug);
        return new Added(new AppDrawerCategoryList(list, nextDescriptions, nextPending, nextRemoved), added);
    }

    /** Gives a pending built-in its place: where it ships, after its shipped predecessor. */
    @NonNull
    public AppDrawerCategoryList adopting(@NonNull String slug) {
        AppDrawerCategory builtIn = AppDrawerCategory.builtInFromSlug(slug);
        if (builtIn == null || contains(builtIn)) return this;
        List<AppDrawerCategory> list = new ArrayList<>(categories);
        insertAtShippedPlace(list, builtIn);
        List<String> nextPending = new ArrayList<>(pending);
        nextPending.remove(slug);
        List<String> nextRemoved = new ArrayList<>(removed);
        nextRemoved.remove(slug);
        return new AppDrawerCategoryList(list, descriptions, nextPending, nextRemoved);
    }

    /** Turns a pending built-in down: it is not offered again. */
    @NonNull
    public AppDrawerCategoryList declining(@NonNull String slug) {
        if (!pending.contains(slug)) return this;
        List<String> nextPending = new ArrayList<>(pending);
        nextPending.remove(slug);
        List<String> nextRemoved = new ArrayList<>(removed);
        if (!nextRemoved.contains(slug)) nextRemoved.add(slug);
        return new AppDrawerCategoryList(categories, descriptions, nextPending, nextRemoved);
    }

    /** Renames a category; an empty title gives a built-in its shipped name back. */
    @NonNull
    public AppDrawerCategoryList renamed(@NonNull String slug, @Nullable String title) {
        AppDrawerCategory current = fromSlug(slug);
        if (current == null || current.fixed) return this;
        List<AppDrawerCategory> list = new ArrayList<>(categories);
        list.set(list.indexOf(current), current.titled(title));
        return new AppDrawerCategoryList(list, descriptions, pending, removed);
    }

    /** Deletes a category; a built-in is remembered as removed, so it is not offered back. */
    @NonNull
    public AppDrawerCategoryList without(@NonNull String slug) {
        AppDrawerCategory current = fromSlug(slug);
        if (current == null || current.fixed) return this;
        List<AppDrawerCategory> list = new ArrayList<>(categories);
        list.remove(current);
        Map<String, String> nextDescriptions = new HashMap<>(descriptions);
        nextDescriptions.remove(slug);
        List<String> nextRemoved = new ArrayList<>(removed);
        if (current.isBuiltIn() && !nextRemoved.contains(slug)) nextRemoved.add(slug);
        return new AppDrawerCategoryList(list, nextDescriptions, pending, nextRemoved);
    }

    /**
     * The slug a name is stored under: lower-case letters and digits in any script, with every run
     * of anything else one underscore. "Kuwait services" is {@code kuwait_services}.
     */
    @NonNull
    public static String slugFor(@NonNull String name) {
        String normal = Normalizer.normalize(name.trim(), Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder();
        boolean gap = false;
        for (int i = 0; i < normal.length(); ) {
            int codePoint = normal.codePointAt(i);
            i += Character.charCount(codePoint);
            if (Character.isLetterOrDigit(codePoint)) {
                if (gap && out.length() > 0) out.append('_');
                gap = false;
                out.appendCodePoint(codePoint);
            } else {
                gap = true;
            }
        }
        return out.length() == 0 ? "category" : out.toString();
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof AppDrawerCategoryList)) return false;
        AppDrawerCategoryList that = (AppDrawerCategoryList) other;
        if (!slugs().equals(that.slugs())) return false;
        for (int i = 0; i < categories.size(); i++) {
            String a = categories.get(i).title;
            String b = that.categories.get(i).title;
            if (a == null ? b != null : !a.equals(b)) return false;
        }
        return descriptions.equals(that.descriptions) && pending.equals(that.pending)
            && removed.equals(that.removed);
    }

    @Override
    public int hashCode() {
        return slugs().hashCode();
    }
}
