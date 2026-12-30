package com.termux.app.launcher.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.app.Application;
import android.content.Context;
import android.content.pm.ApplicationInfo;

import com.termux.app.launcher.drawer.AppDrawerCategory;
import com.termux.app.launcher.drawer.AppDrawerCategoryList;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.shared.termux.TermuxConstants;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** What a phone from before some default category is offered, and what each answer does. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class LauncherCategoryOfferTest {

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private final Context context = RuntimeEnvironment.getApplication();
    private final List<LauncherAppEntry> catalogue = Arrays.asList(
        app("com.example.buds", "Zeta Headphones"),
        app("com.example.nova", "Zeta Launcher"),
        app("com.example.dragged", "Other Launcher"),
        app("com.example.gpt", "Zeta GPT"),
        app("com.example.vpn", "Zeta VPN"));

    @Before public void setUp() {
        context.getSharedPreferences(
            TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
            Context.MODE_PRIVATE).edit().clear().commit();
        LauncherCategoryListStore.resetForTests();
        // An install from before the AI category, with one app placed by hand.
        LauncherCategoryListStore.pinForUpgrade(context.getSharedPreferences(
            TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
            Context.MODE_PRIVATE), false);
        new LauncherCategoryOverrideStore(context).set("com.example.dragged", "utilities");
    }

    /** One notice for all of them: an answer must not bring on the next. */
    @Test public void everyDefaultThePhoneLacksIsOneOffer() {
        LauncherCategoryPendingApps.Offer offer = LauncherCategoryPendingApps.offer(context, catalogue);

        assertEquals(Arrays.asList(AppDrawerCategory.AI, AppDrawerCategory.DEVICES_HOME,
            AppDrawerCategory.PERSONALISATION), offer.categories);
        // Not the launcher placed by hand, nor the VPN, which stays where it is.
        assertEquals(Arrays.asList("com.example.gpt: other -> ai", "com.example.buds: utilities -> devices_home",
            "com.example.nova: utilities -> personalisation"), lines(offer.moves));
    }

    @Test public void aDefaultWithNoAppsWaitsUntilThereAreSome() {
        LauncherCategoryPendingApps.Offer offer = LauncherCategoryPendingApps.offer(context, catalogue.subList(0, 1));

        assertEquals(Collections.singletonList(AppDrawerCategory.DEVICES_HOME), offer.categories);
    }

    @Test public void oneAnswerSettlesEveryCategory() {
        LauncherCategoryListStore store = new LauncherCategoryListStore(context);
        LauncherCategoryProposal proposal = proposal(null);
        // GPT and the launcher ticked, the headphones not: Devices & Home is left with nothing.
        boolean[] ticked = {true, false, true};

        AppDrawerCategoryList answered = proposal.answered(store.current(), ticked);
        List<LauncherCategoryMoves.Move> filed = proposal.filed(ticked, answered);
        store.write(answered);

        assertEquals(Arrays.asList("com.example.gpt: other -> ai",
            "com.example.nova: utilities -> personalisation"), lines(filed));
        assertEquals(true, answered.has(AppDrawerCategory.AI));
        assertEquals(false, answered.has(AppDrawerCategory.DEVICES_HOME));
        assertEquals(true, answered.has(AppDrawerCategory.PERSONALISATION));
        assertNull(LauncherCategoryPendingApps.offer(context, catalogue));
    }

    @Test public void anUntickedAppIsHeldWhereItIsWhenItsCategoryIsTaken() throws Exception {
        File file = folder.newFile("app-categories.conf");
        List<LauncherAppEntry> two = Arrays.asList(app("com.example.buds", "Zeta Headphones"),
            app("com.example.pods", "Zeta Headphones Pro"));
        AppDrawerCategoryList current = new LauncherCategoryListStore(context).current();
        LauncherCategoryProposal proposal = LauncherCategoryProposal.of(null,
            LauncherCategoryPendingApps.offer(context, two), current);
        boolean[] ticked = {true, false};

        LauncherCategoryReviewStore.apply(file, proposal.filed(ticked, proposal.answered(current, ticked)));

        LauncherCategoryFile written = LauncherCategoryFile.parse(file);
        assertEquals("devices_home", written.categoryForPackage("com.example.buds"));
        assertEquals("utilities", written.categoryForPackage("com.example.pods"));
    }

    @Test public void turningThemDownIsRememberedAndMovesNothing() {
        proposal(null).decline(context);
        LauncherCategoryListStore.resetForTests();

        assertNull(LauncherCategoryPendingApps.offer(context, catalogue));
        assertEquals("utilities",
            LauncherCategoryPendingApps.categoryNow(context, catalogue).get("com.example.nova"));
    }

    // ------------------------------------------------------------ with a model's moves waiting too

    @Test public void aModelsMovesAndTheOffersAreOneQuestionWithEachAppOnce() {
        LauncherCategoryListStore store = new LauncherCategoryListStore(context);
        store.write(store.current().withCategory("Sound", null, null).list);
        LauncherCategoryProposal proposal = proposal(review(
            move("com.example.gpt", "Zeta GPT", "productivity", "information_reading"),
            move("com.example.buds", "Zeta Headphones", "utilities", "sound"),
            move("com.example.vpn", "Zeta VPN", "utilities", "productivity"),
            move("com.example.gone", "Gone", "other", "deleted_since")));

        // The model answered without AI to choose; Sound is the person's own, so it keeps what it was given.
        assertEquals(Arrays.asList("com.example.gpt: other -> ai", "com.example.buds: utilities -> sound",
            "com.example.nova: utilities -> personalisation", "com.example.vpn: utilities -> productivity"),
            lines(proposal.moves));
    }

    @Test public void turningItDownDropsTheReviewTooButNotANewerOne() {
        LauncherCategoryReviewStore store = new LauncherCategoryReviewStore(context);
        LauncherCategoryMoves.Review shown = review(move("com.example.vpn", "Zeta VPN", "utilities", "productivity"));
        LauncherCategoryMoves.Review newer = review(move("com.example.vpn", "Zeta VPN", "utilities", "travel"));
        store.offer(shown);
        proposal(shown).decline(context);
        assertNull(store.pending());

        store.offer(newer);
        proposal(shown).decline(context);
        assertEquals(newer.moves, store.pending().moves);
    }

    @Test public void nothingWaitingIsNoQuestion() {
        AppDrawerCategoryList current = new LauncherCategoryListStore(context).current();

        assertNull(LauncherCategoryProposal.of(null, null, current));
        assertNull(LauncherCategoryProposal.of(review(move("a", "A", "other", "deleted_since")), null, current));
    }

    private LauncherCategoryProposal proposal(LauncherCategoryMoves.Review review) {
        return LauncherCategoryProposal.of(review, LauncherCategoryPendingApps.offer(context, catalogue),
            new LauncherCategoryListStore(context).current());
    }

    private static LauncherCategoryMoves.Review review(LauncherCategoryMoves.Move... moves) {
        return new LauncherCategoryMoves.Review(LauncherCategoryMoves.Reason.LIST, null, Arrays.asList(moves));
    }

    private static LauncherCategoryMoves.Move move(String packageName, String label, String from, String to) {
        return new LauncherCategoryMoves.Move(packageName, label, from, to);
    }

    @Test public void aDefaultWhoseNameThePersonAlreadyUsesIsNotOffered() {
        LauncherCategoryListStore store = new LauncherCategoryListStore(context);
        store.write(store.current().declining("ai").withCategory("Personalization", null, null).list);

        assertEquals(Collections.singletonList(AppDrawerCategory.DEVICES_HOME),
            LauncherCategoryPendingApps.offer(context, catalogue).categories);
        // The same for the name it shows in the phone's language.
        assertEquals(Collections.singletonList(AppDrawerCategory.PERSONALISATION),
            store.current().without("personalization").withCategory("Geräte & Zuhause", null, null).list
                .onOffer(category -> category.equals(AppDrawerCategory.DEVICES_HOME) ? "Geräte & Zuhause" : null));
    }

    @Test public void anAppFiledInACategoryThePersonMadeIsNotOfferedOutOfIt() {
        AppDrawerCategoryList list = AppDrawerCategoryList.defaults().without("devices_home")
            .withCategory("Audio", null, null).list;
        LauncherCategoryMoves.Move filed =
            new LauncherCategoryMoves.Move("com.example.dac", "DAC", "audio", "devices_home");
        LauncherCategoryMoves.Move shipped =
            new LauncherCategoryMoves.Move("com.example.buds", "Buds", "utilities", "devices_home");

        assertEquals(Collections.singletonList(shipped),
            LauncherCategoryPendingApps.outOfShipped(Arrays.asList(filed, shipped), list));
    }

    private static List<String> lines(List<LauncherCategoryMoves.Move> moves) {
        List<String> out = new ArrayList<>();
        for (LauncherCategoryMoves.Move move : moves) out.add(move.toString());
        return out;
    }

    private static LauncherAppEntry app(String packageName, String label) {
        return new LauncherAppEntry(new AppRef(packageName, "Main"), label, null, false,
            ApplicationInfo.CATEGORY_UNDEFINED, 0);
    }
}
