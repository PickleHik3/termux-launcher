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

    @Test public void aiIsOfferedFirstAndThenBothSplitCategoriesAsOne() {
        LauncherCategoryPendingApps.Offer first = LauncherCategoryPendingApps.offer(context, catalogue);
        assertEquals(Collections.singletonList(AppDrawerCategory.AI), first.categories);

        LauncherCategoryPendingApps.decline(context, first);
        LauncherCategoryPendingApps.Offer second = LauncherCategoryPendingApps.offer(context, catalogue);

        assertEquals(Arrays.asList(AppDrawerCategory.DEVICES_HOME, AppDrawerCategory.PERSONALISATION),
            second.categories);
        // Not the launcher placed by hand, nor the VPN, which stays where it is.
        assertEquals(Arrays.asList("com.example.buds: utilities -> devices_home",
            "com.example.nova: utilities -> personalisation"), lines(second.moves));
    }

    @Test public void takingThemMovesTheTickedAppsAndHoldsTheRest() throws Exception {
        LauncherCategoryPendingApps.decline(context, LauncherCategoryPendingApps.offer(context, catalogue));
        LauncherCategoryPendingApps.Offer offer = LauncherCategoryPendingApps.offer(context, catalogue);
        File file = folder.newFile("app-categories.conf");

        LauncherCategoryReviewStore.apply(file,
            LauncherCategoryPendingApps.filed(offer.moves, new boolean[] {true, false}));
        LauncherCategoryPendingApps.take(new LauncherCategoryListStore(context), offer);

        LauncherCategoryFile written = LauncherCategoryFile.parse(file);
        assertEquals("devices_home", written.categoryForPackage("com.example.buds"));
        assertEquals("utilities", written.categoryForPackage("com.example.nova"));
        AppDrawerCategoryList list = new LauncherCategoryListStore(context).current();
        assertEquals(true, list.has(AppDrawerCategory.DEVICES_HOME));
        assertEquals(true, list.has(AppDrawerCategory.PERSONALISATION));
        assertNull(LauncherCategoryPendingApps.offer(context, catalogue));
    }

    @Test public void turningThemDownIsRememberedAndMovesNothing() {
        LauncherCategoryPendingApps.decline(context, LauncherCategoryPendingApps.offer(context, catalogue));
        LauncherCategoryPendingApps.decline(context, LauncherCategoryPendingApps.offer(context, catalogue));
        LauncherCategoryListStore.resetForTests();

        assertNull(LauncherCategoryPendingApps.offer(context, catalogue));
        assertEquals("utilities",
            LauncherCategoryPendingApps.categoryNow(context, catalogue).get("com.example.nova"));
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
