package com.termux.app.launcher.data;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.launcher.data.LauncherCategoryMoves.Move;
import com.termux.app.launcher.data.LauncherCategoryMoves.Review;
import com.termux.app.launcher.data.LauncherCategoryPendingApps.Offer;
import com.termux.app.launcher.drawer.AppDrawerCategory;
import com.termux.app.launcher.drawer.AppDrawerCategoryList;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Everything that waits for the person's word on where apps go, as one question: the moves a model
 * proposed and the newer categories on offer. One row says it, one card asks it and one answer
 * settles all of it, so answering never brings on the next.
 */
public final class LauncherCategoryProposal {

    /** The moves a model proposed; null when none wait. */
    @Nullable public final Review review;
    /** The newer categories on offer; null when none are. */
    @Nullable public final Offer offer;
    /** Both's moves, one per app, by the app's name. */
    @NonNull public final List<Move> moves;

    private LauncherCategoryProposal(@Nullable Review review, @Nullable Offer offer, @NonNull List<Move> moves) {
        this.review = review;
        this.offer = offer;
        this.moves = Collections.unmodifiableList(moves);
    }

    /**
     * What waits now, or null for nothing. An app both would move goes where the offer puts it: the
     * model answered without the new category to choose. A category the person made stays the model's to
     * fill, as an offer never takes an app out of one. Moves into a category deleted since are left out.
     */
    @Nullable
    public static LauncherCategoryProposal of(@Nullable Review review, @Nullable Offer offer,
                                              @NonNull AppDrawerCategoryList current) {
        Map<String, Move> byPackage = new LinkedHashMap<>();
        if (offer != null) for (Move move : offer.moves) byPackage.put(move.packageName, move);
        if (review != null) for (Move move : review.moves) {
            AppDrawerCategory to = current.fromSlug(move.toSlug);
            if (to != null && (!to.isBuiltIn() || !byPackage.containsKey(move.packageName)))
                byPackage.put(move.packageName, move);
        }
        if (byPackage.isEmpty()) return null;
        List<Move> moves = new ArrayList<>(byPackage.values());
        Collections.sort(moves, (a, b) -> a.label.compareToIgnoreCase(b.label));
        return new LauncherCategoryProposal(review, offer, moves);
    }

    /** The categories the phone would get. */
    @NonNull
    public List<AppDrawerCategory> newCategories() {
        return offer == null ? Collections.emptyList() : offer.categories;
    }

    /** {@code current} with every category on offer in its place. */
    @NonNull
    public AppDrawerCategoryList with(@NonNull AppDrawerCategoryList current) {
        AppDrawerCategoryList with = current;
        for (AppDrawerCategory category : newCategories()) with = with.adopting(category.slug);
        return with;
    }

    /**
     * Files the ticked apps and settles the rest. A new category with a ticked app is taken; one with
     * none is turned down for good, as the person saw it and left it empty. Blocking.
     *
     * @throws IOException when the file cannot be written; nothing is settled then
     */
    @WorkerThread
    public void accept(@NonNull Context context, @NonNull boolean[] ticked) throws IOException {
        LauncherCategoryReviewStore store = new LauncherCategoryReviewStore(context);
        LauncherCategoryListStore listStore = new LauncherCategoryListStore(context);
        AppDrawerCategoryList list = answered(listStore.current(), ticked);
        store.file(filed(ticked, list));
        if (offer != null) listStore.write(list);
        if (review != null) store.clear(review);
    }

    /** Moves nothing, and none of it is proposed again. */
    public void decline(@NonNull Context context) {
        if (offer != null) {
            LauncherCategoryListStore store = new LauncherCategoryListStore(context);
            store.write(answered(store.current(), new boolean[moves.size()]));
        }
        if (review != null) new LauncherCategoryReviewStore(context).clear(review);
    }

    /** {@code current} once the ticks are in: each category on offer taken, or turned down. */
    @NonNull
    AppDrawerCategoryList answered(@NonNull AppDrawerCategoryList current, @NonNull boolean[] ticked) {
        Set<String> wanted = new HashSet<>();
        for (int i = 0; i < ticked.length; i++) if (ticked[i]) wanted.add(moves.get(i).toSlug);
        AppDrawerCategoryList list = current;
        for (AppDrawerCategory category : newCategories())
            list = wanted.contains(category.slug) ? list.adopting(category.slug) : list.declining(category.slug);
        return list;
    }

    /**
     * The lines an answer writes: a move for a ticked app whose category {@code list} (the phone's, once
     * answered) still has, and a hold where it is for an unticked one the drawer's rules would now move into a
     * category just taken.
     */
    @NonNull
    List<Move> filed(@NonNull boolean[] ticked, @NonNull AppDrawerCategoryList list) {
        Set<String> ruled = new HashSet<>();
        if (offer != null) for (Move move : offer.moves)
            if (list.fromSlug(move.toSlug) != null) ruled.add(move.packageName);
        List<Move> filed = new ArrayList<>();
        for (int i = 0; i < ticked.length; i++) {
            Move move = moves.get(i);
            // A category deleted since the moves were proposed takes no apps: its section would bring it back.
            if (ticked[i] && list.fromSlug(move.toSlug) != null) filed.add(move);
            else if (ruled.contains(move.packageName))
                filed.add(new Move(move.packageName, move.label, move.fromSlug, move.fromSlug));
        }
        return filed;
    }
}
