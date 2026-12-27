package com.termux.app.launcher.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.drawer.AppDrawerCategory;
import com.termux.app.launcher.drawer.AppDrawerCategoryList;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * "Suggest categories for my apps": a model reads the phone's categories and the apps in each, and
 * proposes changes to the list (add, split, rename, merge) that group the apps the way this person
 * would. Each change is its own tick in the review, and nothing changes unticked. Pure: no Android.
 *
 * <p>Not benchmarked and not offered to the on-device model yet: proposing a list from a whole
 * drawer at once is far harder than filing one app, so only an online model or an AI chat is asked
 * until a test on the developer's phone shows the small model's suggestions are sensible.
 */
public final class LauncherCategorySuggestions {

    /** A suggestion stops at this many categories, counting every one a person may change. */
    public static final int MAX_CATEGORIES = 16;
    /** A new category below this many apps is folded into a neighbour instead. */
    public static final int MIN_APPS = 3;

    private LauncherCategorySuggestions() {}

    /** One proposed change. */
    public static final class Change {
        public enum Type { ADD, SPLIT, RENAME, MERGE, ADOPT }

        @NonNull public final Type type;
        /** The category changed (split, rename, merge, adopt); null for an add. */
        @Nullable public final String slug;
        /** The new name (add, rename). */
        @Nullable public final String name;
        /** What belongs in an added category. */
        @Nullable public final String description;
        /** An add's neighbour: the category it goes after. */
        @Nullable public final String after;
        /** A merge's target: a category's id or the name of one added in the same answer. */
        @Nullable public final String into;
        /** A split's parts. */
        @NonNull public final List<Part> parts;

        Change(@NonNull Type type, @Nullable String slug, @Nullable String name,
               @Nullable String description, @Nullable String after, @Nullable String into,
               @NonNull List<Part> parts) {
            this.type = type;
            this.slug = slug;
            this.name = name;
            this.description = description;
            this.after = after;
            this.into = into;
            this.parts = Collections.unmodifiableList(new ArrayList<>(parts));
        }

        @NonNull
        public static Change add(@NonNull String name, @Nullable String description, @Nullable String after) {
            return new Change(Type.ADD, null, name, description, after, null, Collections.emptyList());
        }

        @NonNull
        public static Change split(@NonNull String slug, @NonNull List<Part> parts) {
            return new Change(Type.SPLIT, slug, null, null, null, null, parts);
        }

        @NonNull
        public static Change rename(@NonNull String slug, @NonNull String name) {
            return new Change(Type.RENAME, slug, name, null, null, null, Collections.emptyList());
        }

        @NonNull
        public static Change merge(@NonNull String slug, @NonNull String into) {
            return new Change(Type.MERGE, slug, null, null, null, into, Collections.emptyList());
        }

        /** A shipped default this phone has not taken yet. */
        @NonNull
        public static Change adopt(@NonNull String slug) {
            return new Change(Type.ADOPT, slug, null, null, null, null, Collections.emptyList());
        }
    }

    /** One part of a split: a new category's name and what belongs in it. */
    public static final class Part {
        @NonNull public final String name;
        @Nullable public final String description;

        public Part(@NonNull String name, @Nullable String description) {
            this.name = name;
            this.description = description;
        }
    }

    /**
     * The prompt: the categories by id and name with their apps' names, the rules, and the JSON
     * shape to answer in.
     *
     * @param appsBySlug app names per category slug, as the drawer files them now
     * @param language the phone's language, in English ("Arabic"): new names are written in it
     */
    @NonNull
    public static String prompt(@NonNull AppDrawerCategoryList list, @NonNull Map<String, List<String>> appsBySlug,
                                @NonNull Map<String, String> labelBySlug, @NonNull String language) {
        StringBuilder builder = new StringBuilder();
        builder.append("An Android phone's app drawer groups its apps into categories. ")
            .append("Here are its categories (id in brackets, then the name) and the apps in each.\n\n");
        for (AppDrawerCategory category : list.offeredToModel()) {
            List<String> apps = appsBySlug.get(category.slug);
            String label = labelBySlug.get(category.slug);
            builder.append('[').append(category.slug).append("] ")
                .append(label == null ? category.slug : label).append('\n');
            builder.append(apps == null || apps.isEmpty() ? "(no apps)" : String.join(", ", apps))
                .append("\n\n");
        }
        // Never fewer than the person has: that would ask for a merge to make room.
        int most = Math.max(list.editable().size(), MAX_CATEGORIES - onOffer(list, labelBySlug));
        builder.append("Suggest changes that group these apps the way this person would think of them, ")
            .append("not the way an app store shelves them. Keep a category that already fits.\n\n")
            .append("Rules:\n")
            .append("- At most ").append(most).append(" categories in total after your changes, ")
            .append("not counting \"other\".\n")
            .append("- A new category must hold at least ").append(MIN_APPS)
            .append(" of these apps; fold smaller groups into a neighbour. List them in \"apps\", ")
            .append("by the names above.\n")
            .append("- Never add a category for apps an existing one already groups well.\n")
            .append("- Rename only a category whose name is wrong for its apps.\n")
            .append("- Never change \"other\", and merge nothing into it.\n")
            .append("- Write every new name in ").append(language)
            .append(", short: one to three words.\n\n")
            .append("Reply ONLY with JSON in this shape, nothing before or after it:\n")
            .append("{\"changes\": [\n")
            .append("  {\"type\": \"add\", \"name\": \"New name\", \"description\": \"what belongs in it\", ")
            .append("\"after\": \"id it follows\", \"apps\": [\"App name\", \"App name\", \"App name\"]},\n")
            .append("  {\"type\": \"split\", \"id\": \"id\", \"into\": [{\"name\": \"Name\", ")
            .append("\"description\": \"what belongs in it\", \"apps\": [\"App name\"]}, ")
            .append("{\"name\": \"Name\", \"description\": \"...\", \"apps\": [\"App name\"]}]},\n")
            .append("  {\"type\": \"rename\", \"id\": \"id\", \"name\": \"New name\"},\n")
            .append("  {\"type\": \"merge\", \"id\": \"id\", \"into\": \"id of the category it joins\"}\n")
            .append("]}\n")
            .append("Use the ids in brackets. Reply {\"changes\": []} if the categories already fit.");
        return builder.toString();
    }

    /**
     * The changes a reply proposes that this list can take: ids it holds and may change, names that
     * are new to the person, no change twice to one category, and no more categories than
     * {@link #MAX_CATEGORIES} (defaults on offer included; later adds and splits are dropped first). A new group that names its
     * apps needs {@link #MIN_APPS} the phone has, and more than a second name for one category's
     * apps. Junk around the JSON is ignored.
     *
     * @param appsBySlug app names per category slug, as in the prompt
     * @param labelBySlug the name each category shows, in the phone's language, pending defaults included
     * @return null when the reply cannot be read: cut short, or no JSON at all
     */
    @Nullable
    public static List<Change> parse(@Nullable String reply, @NonNull AppDrawerCategoryList list,
                                     @NonNull Map<String, List<String>> appsBySlug,
                                     @NonNull Map<String, String> labelBySlug) {
        if (reply == null) return null;
        int open = reply.indexOf('{');
        int close = reply.lastIndexOf('}');
        if (open < 0 || close <= open) return null;
        JSONArray array;
        try {
            array = new JSONObject(reply.substring(open, close + 1)).optJSONArray("changes");
        } catch (JSONException e) {
            return null;
        }
        if (array == null) return null;
        List<Change> changes = new ArrayList<>();
        Map<String, String> slugByLabel = new HashMap<>();
        for (Map.Entry<String, String> shown : labelBySlug.entrySet()) slugByLabel.put(key(shown.getValue()), shown.getKey());
        List<String> touched = new ArrayList<>();
        List<String> addedNames = new ArrayList<>();
        int count = list.editable().size() + onOffer(list, labelBySlug);
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) continue;
            String type = item.optString("type", "").trim().toLowerCase(Locale.US);
            AppDrawerCategory target = editable(list, item.optString("id", ""));
            switch (type) {
                case "add": {
                    String name = item.optString("name", "").trim();
                    if (name.isEmpty() || taken(list, slugByLabel, name) || addedNames.contains(key(name))
                        || !groups(item, appsBySlug, null)) continue;
                    if (count + 1 > MAX_CATEGORIES) continue;
                    AppDrawerCategory after = list.resolveName(item.optString("after", ""));
                    changes.add(Change.add(name, text(item, "description"), after == null ? null : after.slug));
                    addedNames.add(key(name));
                    count++;
                    break;
                }
                case "split": {
                    if (target == null || touched.contains(target.slug)) continue;
                    JSONArray into = item.optJSONArray("into");
                    List<Part> parts = new ArrayList<>();
                    if (into != null) {
                        for (int j = 0; j < into.length(); j++) {
                            JSONObject part = into.optJSONObject(j);
                            String name = part == null ? into.optString(j, "").trim()
                                : part.optString("name", "").trim();
                            // A part named like a category the phone has is a move, not a new category.
                            if (name.isEmpty() || addedNames.contains(key(name))
                                || taken(list, slugByLabel, name)
                                || part != null && !groups(part, appsBySlug, target.slug)) continue;
                            parts.add(new Part(name, part == null ? null : text(part, "description")));
                        }
                    }
                    if (parts.size() < 2 || count - 1 + parts.size() > MAX_CATEGORIES) continue;
                    changes.add(Change.split(target.slug, parts));
                    for (Part part : parts) addedNames.add(key(part.name));
                    touched.add(target.slug);
                    count += parts.size() - 1;
                    break;
                }
                case "rename": {
                    String name = item.optString("name", "").trim();
                    if (target == null || touched.contains(target.slug) || name.isEmpty()) continue;
                    // The name it has already, or another's, is no change to offer.
                    if (key(name).equals(key(labelBySlug.get(target.slug)))) continue;
                    AppDrawerCategory clash = named(list, slugByLabel, name);
                    if (clash != null ? !clash.equals(target) : taken(list, slugByLabel, name)) continue;
                    if (addedNames.contains(key(name))) continue;
                    changes.add(Change.rename(target.slug, name));
                    touched.add(target.slug);
                    break;
                }
                case "merge": {
                    String into = item.optString("into", "").trim();
                    if (target == null || touched.contains(target.slug) || into.isEmpty()) continue;
                    AppDrawerCategory joined = list.resolveName(into);
                    boolean intoNew = addedNames.contains(key(into));
                    if (joined == null && !intoNew) continue;
                    // Joining Other would only delete a category; its apps would have no place.
                    if (joined != null && (joined.equals(target) || !list.offered(joined)
                        || AppDrawerCategory.OTHER.equals(joined))) continue;
                    changes.add(Change.merge(target.slug, joined != null ? joined.slug : into));
                    touched.add(target.slug);
                    count--;
                    break;
                }
                default:
                    break;
            }
        }
        return changes;
    }

    @NonNull
    private static String key(@Nullable String name) {
        return name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
    }

    /** The category {@code name} already means, by its id, its English name or the name it shows. */
    @Nullable
    private static AppDrawerCategory named(@NonNull AppDrawerCategoryList list,
                                           @NonNull Map<String, String> slugByLabel, @NonNull String name) {
        AppDrawerCategory category = list.resolveName(name);
        if (category != null) return category;
        String slug = slugByLabel.get(key(name));
        return slug == null ? null : list.fromSlug(slug);
    }

    /** How many defaults the review lists beside the suggestion: they count towards the limit. */
    private static int onOffer(@NonNull AppDrawerCategoryList list, @NonNull Map<String, String> labelBySlug) {
        return list.onOffer(category -> labelBySlug.get(category.slug)).size();
    }

    /** Whether a category has {@code name}, or a default still to be offered: the review lists that one itself. */
    private static boolean taken(@NonNull AppDrawerCategoryList list, @NonNull Map<String, String> slugByLabel,
                                 @NonNull String name) {
        return named(list, slugByLabel, name) != null || list.pendingNamed(name)
            || list.pending().contains(slugByLabel.get(key(name)));
    }

    /**
     * Whether a proposed group stands: enough of the phone's apps, and not all of one category's
     * under a second name. A group that lists no apps is taken at its word.
     *
     * @param within the category being split, whose apps a part may hold; null for an add
     */
    private static boolean groups(@NonNull JSONObject group, @NonNull Map<String, List<String>> appsBySlug,
                                  @Nullable String within) {
        JSONArray named = group.optJSONArray("apps");
        if (named == null) return true;
        Set<String> asked = new HashSet<>();
        for (int i = 0; i < named.length(); i++) asked.add(key(named.optString(i, "")));
        int found = 0;
        for (Map.Entry<String, List<String>> category : appsBySlug.entrySet()) {
            int here = 0;
            for (String app : category.getValue()) if (asked.contains(key(app))) here++;
            if (!AppDrawerCategory.OTHER.slug.equals(category.getKey()) && !category.getKey().equals(within)
                && here >= MIN_APPS && here == category.getValue().size()) return false;
            found += here;
        }
        return found >= MIN_APPS;
    }

    @Nullable
    private static AppDrawerCategory editable(@NonNull AppDrawerCategoryList list, @NonNull String id) {
        AppDrawerCategory category = list.resolveName(id);
        return category == null || category.fixed ? null : category;
    }

    @Nullable
    private static String text(@NonNull JSONObject item, @NonNull String key) {
        String value = item.optString(key, "").trim();
        return value.isEmpty() ? null : value;
    }

    /** What accepting some changes did: the new list, and where each removed category's apps go. */
    public static final class Applied {
        @NonNull public final AppDrawerCategoryList list;
        /** A merged category's slug and the slug it joined: drags and file lines follow it there. */
        @NonNull public final Map<String, String> mergedInto;
        /** A split category's slug: its drags and file lines are dropped, its apps sorted again. */
        @NonNull public final List<String> split;

        Applied(@NonNull AppDrawerCategoryList list, @NonNull Map<String, String> mergedInto,
                @NonNull List<String> split) {
            this.list = list;
            this.mergedInto = Collections.unmodifiableMap(mergedInto);
            this.split = Collections.unmodifiableList(split);
        }
    }

    /**
     * Applies the accepted changes in order: adds and splits first, so a merge can join a category
     * made in the same answer, then renames and merges. A change the list can no longer take (its
     * category is gone, its target was not accepted) is skipped.
     */
    @NonNull
    public static Applied apply(@NonNull AppDrawerCategoryList start, @NonNull List<Change> accepted) {
        AppDrawerCategoryList list = start;
        Map<String, String> slugByNewName = new HashMap<>();
        Map<String, String> mergedInto = new LinkedHashMap<>();
        List<String> split = new ArrayList<>();
        for (Change change : accepted) {
            if (change.type == Change.Type.ADOPT && change.slug != null) {
                list = list.adopting(change.slug);
            } else if (change.type == Change.Type.ADD && change.name != null) {
                String before = change.after == null ? null : following(list, change.after);
                AppDrawerCategoryList.Added added = list.withCategory(change.name, change.description, before);
                if (added.category == null) continue;
                list = added.list;
                slugByNewName.put(change.name.toLowerCase(Locale.ROOT), added.category.slug);
            } else if (change.type == Change.Type.SPLIT && change.slug != null && list.fromSlug(change.slug) != null) {
                for (Part part : change.parts) {
                    AppDrawerCategoryList.Added added = list.withCategory(part.name, part.description, change.slug);
                    if (added.category == null) continue;
                    list = added.list;
                    slugByNewName.put(part.name.toLowerCase(Locale.ROOT), added.category.slug);
                }
                list = list.without(change.slug);
                split.add(change.slug);
            }
        }
        for (Change change : accepted) {
            if (change.slug == null || list.fromSlug(change.slug) == null) continue;
            if (change.type == Change.Type.RENAME && change.name != null) {
                list = list.renamed(change.slug, change.name);
            } else if (change.type == Change.Type.MERGE && change.into != null) {
                String into = list.fromSlug(change.into) != null ? change.into
                    : slugByNewName.get(change.into.toLowerCase(Locale.ROOT));
                if (into == null || into.equals(change.slug) || list.fromSlug(into) == null) continue;
                list = list.without(change.slug);
                mergedInto.put(change.slug, into);
            }
        }
        return new Applied(list, mergedInto, split);
    }

    /** The slug after {@code slug} in the list (null: last), so an add lands right after it. */
    @Nullable
    private static String following(@NonNull AppDrawerCategoryList list, @NonNull String slug) {
        List<String> slugs = list.slugs();
        int at = slugs.indexOf(slug);
        return at < 0 || at + 1 >= slugs.size() ? null : slugs.get(at + 1);
    }
}
