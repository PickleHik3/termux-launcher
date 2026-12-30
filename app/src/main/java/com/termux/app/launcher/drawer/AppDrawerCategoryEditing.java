package com.termux.app.launcher.drawer;

import android.content.Context;
import android.content.res.Resources;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.PluralsRes;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;
import com.termux.app.launcher.AppShelf;
import com.termux.app.fragments.settings.termux.CategorySortNow;
import com.termux.app.launcher.data.LauncherCategoryAsk;
import com.termux.app.launcher.data.LauncherCategoryEdits;
import com.termux.app.launcher.data.LauncherCategoryFile;
import com.termux.app.launcher.data.LauncherCategoryListStore;
import com.termux.app.launcher.data.LauncherCategoryMoves;
import com.termux.app.launcher.data.LauncherCategoryOverrideStore;
import com.termux.app.launcher.data.LauncherCategoryPendingApps;
import com.termux.app.launcher.data.LauncherCategoryProposal;
import com.termux.app.launcher.data.LauncherCategoryReviewStore;
import com.termux.app.launcher.data.LauncherCategorySortService;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.popup.ConfirmCard;
import com.termux.app.notice.AppNotice;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The drawer's side of making categories your own: the app menu's Category picker (with New
 * category…), and the actions held from an open category's name (Rename, Fill with matching apps,
 * Delete). Each change goes through {@link LauncherCategoryEdits}; a model's answers come back as
 * moves to review ({@link AppDrawerCategoryMovesCard}), never applied unseen.
 */
final class AppDrawerCategoryEditing {

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "category-edits");
        thread.setDaemon(true);
        return thread;
    });

    /** What the drawer lends the editing. */
    interface Host {
        @Nullable AppShelf shelf();

        /** The view of the drawer its cards stand over. */
        @NonNull View anchor();

        /** The drawer's catalogue as it stands. */
        @NonNull List<LauncherAppEntry> catalogue();

        /** A name field is about to ask for the system keyboard. */
        void beforeTyping();

        /** The categories or a placement changed: classify again and rebind. */
        void reclassify();

        /** What waits for the person changed: read the row above the categories again. */
        void noticeChanged();
    }

    @NonNull private final Context context;
    @NonNull private final Host host;
    @NonNull private final LauncherCategoryListStore list;
    @NonNull private final LauncherCategoryOverrideStore overrides;
    @NonNull private final LauncherCategoryEdits edits;
    @NonNull private final Handler main = new Handler(Looper.getMainLooper());
    @NonNull private final AppDrawerCategoryMovesCard card;
    @NonNull private final ConfirmCard confirm;

    AppDrawerCategoryEditing(@NonNull Context context, @NonNull Host host,
                             @NonNull LauncherCategoryListStore list,
                             @NonNull LauncherCategoryOverrideStore overrides,
                             @NonNull LauncherCategoryEdits edits) {
        this.context = context;
        this.host = host;
        this.list = list;
        this.overrides = overrides;
        this.edits = edits;
        card = new AppDrawerCategoryMovesCard(host.anchor());
        confirm = new ConfirmCard(host.anchor());
    }

    /** The app menu's Category row: pick a category, go back to automatic, or make a new one. */
    void pick(@NonNull LauncherAppEntry entry, @NonNull View anchor) {
        AppShelf shelf = host.shelf();
        if (shelf == null) return;
        AppDrawerCategoryList current = list.current();
        shelf.showCategoryPickerPopup(entry, anchor, current.assignable(),
            current.fromSlug(overrides.get(entry.appRef.packageName)), picked -> {
                if (picked == null) overrides.clear(entry.appRef.packageName);
                else overrides.set(entry.appRef.packageName, picked.slug);
                host.reclassify();
            }, () -> askName(context.getString(R.string.app_drawer_category_new_title), null,
                R.string.app_drawer_category_new_confirm, name -> {
                    AppDrawerCategory made = edits.create(name);
                    if (made == null) return;
                    overrides.set(entry.appRef.packageName, made.slug);
                    host.reclassify();
                    offerFill(made);
                }));
    }

    /** Held from an open category's name: its own actions, for a category the person may change. */
    void hold(@NonNull AppDrawerCategory category, @NonNull View anchor) {
        AppShelf shelf = host.shelf();
        AppDrawerCategory named = list.current().fromSlug(category.slug);
        if (shelf == null || named == null || named.fixed) return;
        String label = named.label(context.getResources());
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        labels.add(context.getString(R.string.app_drawer_category_rename));
        actions.add(() -> askName(context.getString(R.string.app_drawer_category_rename_title, label),
            label, R.string.app_drawer_category_rename_confirm, name -> {
                edits.rename(named.slug, name);
                host.reclassify();
            }));
        labels.add(context.getString(R.string.app_drawer_category_fill));
        actions.add(() -> fill(named));
        labels.add(context.getString(R.string.app_drawer_category_delete));
        actions.add(() -> confirmDelete(named, label));
        shelf.showCategoryActionsPopup(label, anchor, labels, actions);
    }

    /** A new category is offered the apps that belong in it, which then wait as moves to review. */
    private void offerFill(@NonNull AppDrawerCategory category) {
        String label = category.label(context.getResources());
        new MaterialAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.app_drawer_category_fill_offer_title, label))
            .setMessage(R.string.app_drawer_category_fill_offer_body)
            .setPositiveButton(R.string.app_drawer_category_fill_offer_confirm, (d, which) -> fill(category))
            .setNegativeButton(R.string.app_drawer_category_review_later, null)
            .show();
    }

    private void fill(@NonNull AppDrawerCategory category) {
        CategorySortNow.propose(context, LauncherCategoryAsk.fill(category.slug), outcome -> {
            if (outcome == CategorySortNow.Proposed.STARTED)
                AppNotice.show(context, context.getString(R.string.app_drawer_category_fill_started), false);
            else if (outcome == CategorySortNow.Proposed.NO_MODEL)
                com.termux.app.activities.SettingsActivity.openAppDrawerSettings(context);
        });
    }

    private void confirmDelete(@NonNull AppDrawerCategory category, @NonNull String label) {
        new MaterialAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.app_drawer_category_delete_title, label))
            .setMessage(R.string.app_drawer_category_delete_body)
            .setPositiveButton(R.string.app_drawer_category_delete, (d, which) -> delete(category))
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /**
     * Deletes at once, so its apps fall to the drawer's own rules; the model then sorts them again,
     * and what it would change waits as moves to review.
     */
    private void delete(@NonNull AppDrawerCategory category) {
        List<LauncherAppEntry> catalogue = new ArrayList<>(host.catalogue());
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            List<String> were;
            try {
                were = edits.delete(category.slug, catalogue);
            } catch (Exception e) {
                were = null;
            }
            List<String> resort = were;
            main.post(() -> {
                if (resort == null) {
                    AppNotice.show(app, app.getString(R.string.app_drawer_category_delete_failed), false);
                    return;
                }
                host.reclassify();
                if (resort.isEmpty()) return;
                // With no model to ask, the drawer's own rules have already placed the apps.
                CategorySortNow.propose(app, LauncherCategoryAsk.deleted(category.slug, resort), outcome -> {});
            });
        });
    }

    /** A name field titled {@code title}; {@code onName} gets what is typed, trimmed, if not empty. */
    private void askName(@NonNull String title, @Nullable String initial, @StringRes int confirm,
                         @NonNull Consumer<String> onName) {
        float density = context.getResources().getDisplayMetrics().density;
        EditText input = new EditText(context);
        input.setSingleLine();
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setHint(R.string.app_drawer_category_name_hint);
        if (initial != null) {
            input.setText(initial);
            input.setSelection(initial.length());
        }
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        int side = Math.round(24 * density);
        box.setPadding(side, Math.round(8 * density), side, 0);
        box.addView(input);
        Supplier<String> typed = () -> input.getText().toString().trim();
        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setView(box)
            .setPositiveButton(confirm, (d, which) -> {
                if (!typed.get().isEmpty()) onName.accept(typed.get());
            })
            .setNegativeButton(android.R.string.cancel, null)
            .create();
        input.setOnEditorActionListener((v, action, event) -> {
            dialog.dismiss();
            if (!typed.get().isEmpty()) onName.accept(typed.get());
            return true;
        });
        host.beforeTyping();
        dialog.show();
        input.requestFocus();
        if (dialog.getWindow() != null)
            dialog.getWindow().setSoftInputMode(
                android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
    }

    /**
     * Puts what waits for the person in the row above the categories: a sort at work, apps with a better
     * place (a model's moves and newer categories on offer, as one), or a sort to ask again. The row stays
     * until it is answered.
     *
     * @return what the row says now
     */
    @NonNull
    AppDrawerCategoryNotice showNotice(@NonNull AppDrawerCategoryView view) {
        LauncherCategoryAsk ask = new LauncherCategoryReviewStore(context).asked();
        LauncherCategoryProposal proposal = proposed();
        AppDrawerCategoryNotice notice = AppDrawerCategoryNotice.of(LauncherCategorySortService.isProposing(),
            LauncherCategorySortService.isRunning(), proposal != null && proposal.review != null, ask != null,
            proposal != null);
        Resources resources = context.getResources();
        switch (notice) {
            case SORTING:
                view.setNotice(resources.getString(R.string.app_drawer_category_notice_sorting), null, null);
                break;
            case REVIEW:
            case CATEGORY_OFFER:
                int apps = proposal.moves.size();
                view.setNotice(resources.getQuantityString(noticeText(proposal), apps, apps),
                    resources.getString(R.string.app_drawer_category_notice_review), this::review);
                break;
            case UNFINISHED:
                view.setNotice(resources.getString(R.string.app_drawer_category_notice_unfinished),
                    resources.getString(R.string.app_drawer_category_notice_try_again), this::offerAgain);
                break;
            default:
                view.setNotice(null, null, null);
                break;
        }
        return notice;
    }

    /** All that waits for the person's word on where apps go, as one question; null for nothing. */
    @Nullable
    LauncherCategoryProposal proposed() {
        AppDrawerCategoryList current = list.current();
        return LauncherCategoryProposal.of(new LauncherCategoryReviewStore(context).pending(),
            offer != null && offer.stands(current) ? offer : null, current);
    }

    @PluralsRes
    private static int noticeText(@NonNull LauncherCategoryProposal proposal) {
        if (proposal.review != null) return R.plurals.app_drawer_category_review_notice;
        return proposal.newCategories().equals(Collections.singletonList(AppDrawerCategory.AI))
            ? R.plurals.app_drawer_category_ai_notice : R.plurals.app_drawer_category_new_notice;
    }

    /** The sort that did not finish, with its reason: ask it again, or let it go. */
    private void offerAgain() {
        LauncherCategoryReviewStore store = new LauncherCategoryReviewStore(context);
        LauncherCategoryAsk ask = store.asked();
        if (ask == null) return;
        String why = ask.error == null || ask.error.trim().isEmpty()
            ? context.getString(R.string.app_drawer_category_unfinished_body) : ask.error;
        confirm.show(context.getString(R.string.app_drawer_category_unfinished_title), why,
            context.getString(R.string.app_drawer_category_unfinished_dismiss), () -> store.dropAsked(ask),
            context.getString(R.string.app_drawer_category_notice_try_again), null,
            () -> CategorySortNow.propose(context, ask));
    }

    // ------------------------------------------------------------------ newer categories on offer

    /** The apps, list and file state {@link #offer} was worked out for; null to do it again. */
    @Nullable private List<String> offerCheckedIds;
    /** What a phone from before some default is offered, each app from where it is now. */
    @Nullable private LauncherCategoryPendingApps.Offer offer;
    /** {@link #offer} is being worked out. */
    private boolean looking;
    /** What waits until it is known. */
    @NonNull private final List<Runnable> onceKnown = new ArrayList<>();

    /**
     * Runs {@code then} once what is on offer is known: now, or when the search under way ends. Anything that
     * speaks of the categories waits for it, or the offer would come as a second question behind the first.
     */
    void whenOffersKnown(@NonNull Runnable then) {
        if (looking) onceKnown.add(then);
        else then.run();
    }

    private void offersKnown(@Nullable LauncherCategoryPendingApps.Offer found) {
        offer = found;
        looking = false;
        host.noticeChanged();
        List<Runnable> waiting = new ArrayList<>(onceKnown);
        onceKnown.clear();
        for (Runnable then : waiting) then.run();
    }

    /** A category or a placement changed: which apps an offer would take is out of date. */
    void categoriesChanged() {
        offerCheckedIds = null;
        lookForOfferedApps();
    }

    /**
     * Works out what there is to offer, off the main thread, when the phone lacks a default and the
     * apps are not the ones already looked at; the drawer hears when that is known.
     */
    void lookForOfferedApps() {
        if (list.current().pending().isEmpty()) {
            if (looking || offer != null) offersKnown(null);
            return;
        }
        List<LauncherAppEntry> catalogue = new ArrayList<>(host.catalogue());
        // Keyed on the apps, not the catalogue list: the provider hands out a new one when any app is hidden.
        List<String> ids = new ArrayList<>(catalogue.size());
        for (LauncherAppEntry entry : catalogue) ids.add(entry.appRef.stableId());
        // A sort or a review writes the file, from Settings too, and moves where the apps are now.
        java.io.File file = LauncherCategoryFile.defaultFile();
        ids.add(file.lastModified() + ":" + file.length() + ":" + LauncherCategoryListStore.version());
        if (ids.equals(offerCheckedIds)) return;
        offerCheckedIds = ids;
        looking = true;
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            LauncherCategoryPendingApps.Offer found;
            try {
                found = LauncherCategoryPendingApps.offer(app, catalogue);
            } catch (RuntimeException e) {
                found = null;
            }
            LauncherCategoryPendingApps.Offer result = found;
            main.post(() -> {
                if (offerCheckedIds == ids) offersKnown(result);
            });
        });
    }

    // ------------------------------------------------------------------ the one question

    /** The ticks of a card that was left for later, by app and category: it opens again as it was. */
    @NonNull private final Map<String, Boolean> leftTicks = new HashMap<>();

    /** Asks about everything that waits, if anything does; the drawer has gone by itself otherwise. */
    void review() {
        whenOffersKnown(() -> {
            LauncherCategoryProposal proposal = proposed();
            if (proposal == null || !host.anchor().isShown()) return;
            boolean[] ticked = AppDrawerCategoryMovesDialog.firstTicks(proposal.moves);
            for (int i = 0; i < ticked.length; i++) {
                Boolean left = leftTicks.get(tickKey(proposal.moves.get(i)));
                if (left != null) ticked[i] = left;
            }
            card.show(list.current(), proposal, ticked, () -> {
                for (int i = 0; i < ticked.length; i++) leftTicks.put(tickKey(proposal.moves.get(i)), ticked[i]);
            }, () -> accept(proposal, ticked), () -> {
                leftTicks.clear();
                proposal.decline(context.getApplicationContext());
                host.reclassify();
                host.noticeChanged();
            });
        });
    }

    @NonNull
    private static String tickKey(@NonNull LauncherCategoryMoves.Move move) {
        return move.packageName + ">" + move.toSlug;
    }

    /** The drawer is closing: its cards go with it, their questions kept. */
    void dismissCards() {
        card.dismiss();
        confirm.dismiss();
    }

    private void accept(@NonNull LauncherCategoryProposal proposal, @NonNull boolean[] ticked) {
        leftTicks.clear();
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            boolean ok = true;
            try {
                proposal.accept(app, ticked);
            } catch (Exception e) {
                ok = false;
            }
            boolean done = ok;
            main.post(() -> {
                if (!done) {
                    AppNotice.show(app, app.getString(R.string.app_drawer_category_review_failed), false);
                    return;
                }
                host.reclassify();
                host.noticeChanged();
            });
        });
    }
}
