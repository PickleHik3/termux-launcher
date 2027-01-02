package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.pm.ApplicationInfo;
import android.os.Build;

import com.termux.app.launcher.data.LauncherCategoryPendingApps;
import com.termux.app.launcher.drawer.AppDrawerCategoryAssignment.Source;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.model.X11Apps;

import org.junit.Test;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class AppDrawerCategoryClassifierTest {
    private static final long DAY = 24L * 60L * 60L * 1000L;
    private static final long NOW = 2_000_000_000_000L;
    private static final Map<String, AppDrawerCategory> NO_ROLES = Collections.emptyMap();

    @Test public void precedenceUserOverrideBeatsCuratedBeatsPlatform() throws Exception {
        Map<String, AppDrawerCategory> overrides = new HashMap<>();
        overrides.put("com.example.bank", AppDrawerCategory.HEALTH);
        AppDrawerCategoryClassifier classifier = new AppDrawerCategoryClassifier(
            AppDrawerCuratedCategoryMap.parse(new StringReader(
                "# schema=3\ncom.example.bank,finance\n")), (pkg, list) -> overrides.get(pkg));
        LauncherAppEntry entry = app("com.example.bank", "Bank",
            ApplicationInfo.CATEGORY_SOCIAL, 0);
        AppDrawerCategoryAssignment user = classifier.assign(entry, 28, NO_ROLES);
        assertEquals(AppDrawerCategory.HEALTH, user.category);
        assertEquals(Source.USER, user.source);

        overrides.clear();
        AppDrawerCategoryAssignment forced = classifier.assign(entry, 28, NO_ROLES);
        assertEquals(AppDrawerCategory.FINANCE, forced.category);
        assertEquals(Source.CURATED, forced.source);
    }

    @Test public void linuxAppGoesToLinuxAppsEvenWhenItsNameScoresElsewhere() {
        AppDrawerCategoryClassifier classifier = new AppDrawerCategoryClassifier(
            AppDrawerCuratedCategoryMap.empty());
        // "Bank" alone is exactly the label the heuristic test below sends to FINANCE; a Linux
        // app must never fall through to the keyword scoring that scatters prefix apps today.
        LauncherAppEntry entry = linuxApp("bank.desktop", "Bank");
        AppDrawerCategoryAssignment assignment = classifier.assign(entry, 28, NO_ROLES);
        assertEquals(AppDrawerCategory.LINUX_APPS, assignment.category);
        assertEquals(Source.LINUX_APP, assignment.source);
    }

    @Test public void aWholeDesktopGoesToItsOwnGroupRatherThanToLinuxApps() {
        AppDrawerCategoryClassifier classifier = new AppDrawerCategoryClassifier(
            AppDrawerCuratedCategoryMap.empty());
        LauncherAppEntry entry = linuxApp(X11Apps.qualifySession("", "xfce"), "Xfce Session");
        AppDrawerCategoryAssignment assignment = classifier.assign(entry, 28, NO_ROLES);
        assertEquals(AppDrawerCategory.DESKTOPS, assignment.category);
        assertEquals(Source.LINUX_APP, assignment.source);
    }

    @Test public void aDesktopInsideAContainerGoesToTheSameGroupAsAPrefixOne() {
        AppDrawerCategoryClassifier classifier = new AppDrawerCategoryClassifier(
            AppDrawerCuratedCategoryMap.empty());
        LauncherAppEntry entry = linuxApp(X11Apps.qualifySession("debian", "xfce"), "Xfce Session");
        AppDrawerCategoryAssignment assignment = classifier.assign(entry, 28, NO_ROLES);
        assertEquals(AppDrawerCategory.DESKTOPS, assignment.category);
        assertEquals(Source.LINUX_APP, assignment.source);
    }

    @Test public void anApplicationNamedLikeASessionStaysInLinuxApps() {
        AppDrawerCategoryClassifier classifier = new AppDrawerCategoryClassifier(
            AppDrawerCuratedCategoryMap.empty());
        // The marker lives in the id, not in the file name: an app whose desktop file merely
        // begins with the word must not be mistaken for a whole desktop.
        assertEquals(AppDrawerCategory.LINUX_APPS,
            classifier.assign(linuxApp("session-viewer", "Session Viewer"), 28, NO_ROLES).category);
        assertEquals(AppDrawerCategory.LINUX_APPS,
            classifier.assign(linuxApp(X11Apps.qualify("debian", "sessionizer"), "Sessionizer"),
                28, NO_ROLES).category);
    }

    @Test public void userOverrideBeatsTheLinuxAppsRule() {
        Map<String, AppDrawerCategory> overrides =
            Collections.singletonMap(X11Apps.PACKAGE, AppDrawerCategory.PRODUCTIVITY);
        AppDrawerCategoryClassifier classifier = new AppDrawerCategoryClassifier(
            AppDrawerCuratedCategoryMap.empty(), (pkg, list) -> overrides.get(pkg));
        LauncherAppEntry entry = linuxApp("typora.desktop", "Typora");
        AppDrawerCategoryAssignment assignment = classifier.assign(entry, 28, NO_ROLES);
        assertEquals(AppDrawerCategory.PRODUCTIVITY, assignment.category);
        assertEquals(Source.USER, assignment.source);
    }

    /** Play declares Productivity for banks and VPNs alike: anything that says more goes first. */
    @Test public void aDeclaredProductivityIsOnlyAGuessWhenNothingSaysMore() {
        AppDrawerCategoryClassifier classifier = new AppDrawerCategoryClassifier(
            AppDrawerCuratedCategoryMap.empty());
        int declared = ApplicationInfo.CATEGORY_PRODUCTIVITY;

        AppDrawerCategoryAssignment bank = classifier.assign(app("kw.example", "Gulf Bank", declared, 0), 28, NO_ROLES);
        assertEquals(AppDrawerCategory.FINANCE, bank.category);
        assertEquals(Source.NAME, bank.source);
        AppDrawerCategoryAssignment tailnet = classifier.assign(app("net.example", "Tailnet", declared, 0), 28,
            Collections.singletonMap("net.example", AppDrawerCategory.UTILITIES));
        assertEquals(AppDrawerCategory.UTILITIES, tailnet.category);
        AppDrawerCategoryAssignment plain = classifier.assign(app("com.example", "Plain", declared, 0), 28, NO_ROLES);
        assertEquals(AppDrawerCategory.PRODUCTIVITY, plain.category);
        assertEquals(Source.PLATFORM_BROAD, plain.source);
    }

    @Test public void aDeclaredCategoryThatSaysSomethingBeatsTheName() {
        assertEquals(AppDrawerCategory.GAMES, new AppDrawerCategoryClassifier(AppDrawerCuratedCategoryMap.empty())
            .taxonomy(app("com.example", "Bank Robbery", ApplicationInfo.CATEGORY_GAME, 0), 28));
    }

    /** The apps on nearly every phone, by the list and the words the app ships. */
    @Test public void everydayAppsLandWhereAPersonLooksForThem() throws Exception {
        AppDrawerCategoryClassifier classifier = new AppDrawerCategoryClassifier(
            AppDrawerCuratedCategoryMapTest.shipped());
        int tool = ApplicationInfo.CATEGORY_PRODUCTIVITY;
        int talk = ApplicationInfo.CATEGORY_SOCIAL;
        int none = ApplicationInfo.CATEGORY_UNDEFINED;
        Object[][] apps = {
            {"com.android.vending", "Play Store", tool, AppDrawerCategory.UTILITIES},
            {"com.android.chrome", "Chrome", talk, AppDrawerCategory.UTILITIES},
            {"org.mozilla.firefox", "Firefox", talk, AppDrawerCategory.UTILITIES},
            {"com.google.android.dialer", "Phone", tool, AppDrawerCategory.SOCIAL},
            {"com.google.android.apps.walletnfcrel", "Wallet", tool, AppDrawerCategory.FINANCE},
            {"com.reddit.frontpage", "Reddit", none, AppDrawerCategory.SOCIAL},
            {"dev.imranr.obtainium", "Obtainium", none, AppDrawerCategory.UTILITIES},
            // Not in the list: the name alone.
            {"com.example.a", "NordVPN", tool, AppDrawerCategory.UTILITIES},
            {"com.example.b", "Mint Browser", talk, AppDrawerCategory.UTILITIES},
            {"com.example.c", "My Files", none, AppDrawerCategory.UTILITIES},
            {"com.example.d", "Калькулятор", none, AppDrawerCategory.UTILITIES},
            {"com.example.e", "Câmera", none, AppDrawerCategory.PHOTO_VIDEO},
        };
        for (Object[] row : apps) {
            AppDrawerCategoryAssignment answer = classifier.assign(
                app((String) row[0], (String) row[1], (Integer) row[2], 0), 28, NO_ROLES);
            assertEquals((String) row[1], row[3], answer.category);
            assertTrue(row[1] + " should not need a model: " + answer,
                LauncherCategoryPendingApps.placedConfidently(answer));
        }
    }

    @Test public void roleBeatsTheNameAndDefaultIsOther() {
        AppDrawerCategoryClassifier classifier = new AppDrawerCategoryClassifier(
            AppDrawerCuratedCategoryMap.empty());
        LauncherAppEntry entry = app("com.example.bank", "Bank",
            ApplicationInfo.CATEGORY_UNDEFINED, 0);
        Map<String, AppDrawerCategory> roles =
            Collections.singletonMap("com.example.bank", AppDrawerCategory.UTILITIES);
        AppDrawerCategoryAssignment role = classifier.assign(entry, 28, roles);
        assertEquals(AppDrawerCategory.UTILITIES, role.category);
        assertEquals(Source.ROLE, role.source);

        AppDrawerCategoryAssignment named = classifier.assign(entry, 28, NO_ROLES);
        assertEquals(AppDrawerCategory.FINANCE, named.category);
        assertEquals(Source.NAME, named.source);

        AppDrawerCategoryAssignment other = classifier.assign(
            app("com.example.plain", "Plain", ApplicationInfo.CATEGORY_UNDEFINED, 0), 28,
            NO_ROLES);
        assertEquals(AppDrawerCategory.OTHER, other.category);
        assertEquals(Source.DEFAULT, other.source);
        assertEquals(0f, other.confidence, 0f);
    }

    @Test public void everyPlatformConstantMapsExactlyIncludingGames() {
        AppDrawerCategoryClassifier classifier = new AppDrawerCategoryClassifier(
            AppDrawerCuratedCategoryMap.empty());
        assertCategory(classifier, ApplicationInfo.CATEGORY_SOCIAL, AppDrawerCategory.SOCIAL);
        assertCategory(classifier, ApplicationInfo.CATEGORY_PRODUCTIVITY,
            AppDrawerCategory.PRODUCTIVITY);
        assertCategory(classifier, ApplicationInfo.CATEGORY_ACCESSIBILITY,
            AppDrawerCategory.UTILITIES);
        assertCategory(classifier, ApplicationInfo.CATEGORY_GAME, AppDrawerCategory.GAMES);
        assertCategory(classifier, ApplicationInfo.CATEGORY_AUDIO,
            AppDrawerCategory.ENTERTAINMENT);
        assertCategory(classifier, ApplicationInfo.CATEGORY_VIDEO,
            AppDrawerCategory.ENTERTAINMENT);
        assertCategory(classifier, ApplicationInfo.CATEGORY_IMAGE,
            AppDrawerCategory.PHOTO_VIDEO);
        assertCategory(classifier, ApplicationInfo.CATEGORY_MAPS, AppDrawerCategory.TRAVEL);
        assertCategory(classifier, ApplicationInfo.CATEGORY_NEWS,
            AppDrawerCategory.INFORMATION_READING);
        assertCategory(classifier, ApplicationInfo.CATEGORY_UNDEFINED, AppDrawerCategory.OTHER);
        assertCategory(classifier, Integer.MAX_VALUE, AppDrawerCategory.OTHER);
        assertEquals(AppDrawerCategory.OTHER, classifier.taxonomy(
            app("com.example.old", "Old", ApplicationInfo.CATEGORY_SOCIAL, 0), 25));
    }

    @Test public void aNameIsSureOnlyWhenItsTellingWordsAgree() {
        // A phrase outweighs its words, and words written together are still words.
        assertName("Photo Editor", AppDrawerCategory.PHOTO_VIDEO, Source.NAME);
        assertName("PhotoRecovery", AppDrawerCategory.UTILITIES, Source.NAME);
        assertName("VideoPlayer", AppDrawerCategory.ENTERTAINMENT, Source.NAME);
        // A hint alone, or two words that tell of different things, is a guess.
        assertName("Pay", AppDrawerCategory.FINANCE, Source.HEURISTIC);
        assertName("Bank Fitness", AppDrawerCategory.HEALTH, Source.HEURISTIC);
        // Whole words only: "bankruptcy" is not "bank".
        assertName("Bankruptcy", AppDrawerCategory.OTHER, Source.DEFAULT);
    }

    private static void assertName(String label, AppDrawerCategory category, Source source) {
        AppDrawerCategoryAssignment answer = new AppDrawerCategoryClassifier(AppDrawerCuratedCategoryMap.empty())
            .assign(app("com.example.app", label, ApplicationInfo.CATEGORY_UNDEFINED, 0), 28, NO_ROLES);
        assertEquals(label, category, answer.category);
        assertEquals(label, source, answer.source);
    }

    @Test public void loneHeuristicSingletonFoldsToOtherButDeliberateSingletonsStay()
        throws Exception {
        AppDrawerCategoryClassifier classifier = new AppDrawerCategoryClassifier(
            AppDrawerCuratedCategoryMap.parse(new StringReader(
                "# schema=3\ncom.example.curated,health\n")));
        List<LauncherAppEntry> catalogue = Arrays.asList(
            app("com.example.alpha", "Alpha", ApplicationInfo.CATEGORY_UNDEFINED, 0),
            app("com.example.pay", "Zeta Pay", ApplicationInfo.CATEGORY_UNDEFINED, 0),
            app("com.example.curated", "Curated", ApplicationInfo.CATEGORY_UNDEFINED, 0));
        List<AppDrawerCategoryBucket> buckets = classifier.classify(catalogue,
            Collections.emptyList(), NOW, 28);
        assertEquals(Arrays.asList(AppDrawerCategory.HEALTH, AppDrawerCategory.OTHER),
            categories(buckets));
        // The folded entry lands in OTHER in label order, not appended.
        assertEquals(Arrays.asList("Alpha", "Zeta Pay"),
            labels(bucket(buckets, AppDrawerCategory.OTHER).entries()));
        assertEquals(1, bucket(buckets, AppDrawerCategory.HEALTH).size());
        // Two heuristic entries in one category are a real bucket, not noise.
        List<AppDrawerCategoryBucket> pair = classifier.classify(Arrays.asList(
            app("com.example.pay", "Pay One", ApplicationInfo.CATEGORY_UNDEFINED, 0),
            app("com.example.cash", "Cash Two", ApplicationInfo.CATEGORY_UNDEFINED, 0)),
            Collections.emptyList(), NOW, 28);
        assertEquals(Collections.singletonList(AppDrawerCategory.FINANCE), categories(pair));
    }

    @Test public void suggestionsCapAtEightAndRecentlyAddedCapAtTwelveNewest() {
        AppDrawerCategoryClassifier classifier = new AppDrawerCategoryClassifier(
            AppDrawerCuratedCategoryMap.empty());
        List<LauncherAppEntry> catalogue = new ArrayList<>();
        for (int i = 0; i < 15; i++) {
            catalogue.add(app("com.example.n" + (char) ('a' + i), "App " + (char) ('a' + i),
                ApplicationInfo.CATEGORY_UNDEFINED, NOW - i * DAY));
        }
        List<AppDrawerCategoryBucket> buckets = classifier.classify(catalogue,
            new ArrayList<>(catalogue), NOW, 28);
        assertEquals(AppDrawerCategoryClassifier.SUGGESTIONS_CAP,
            bucket(buckets, AppDrawerCategory.SUGGESTIONS).size());
        List<LauncherAppEntry> recent =
            bucket(buckets, AppDrawerCategory.RECENTLY_ADDED).entries();
        assertEquals(AppDrawerCategoryClassifier.RECENTLY_ADDED_CAP, recent.size());
        assertEquals("App a", recent.get(0).label);
        assertEquals("App l", recent.get(recent.size() - 1).label);
    }

    @Test public void previewsFloatUsedEntriesWhileTheEntryListStaysAlphabetical() {
        AppDrawerCategoryClassifier classifier = new AppDrawerCategoryClassifier(
            AppDrawerCuratedCategoryMap.empty());
        List<LauncherAppEntry> catalogue = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            catalogue.add(app("com.example.n" + (char) ('a' + i), "App " + (char) ('a' + i),
                ApplicationInfo.CATEGORY_UNDEFINED, 0));
        }
        Map<String, Double> scores = new HashMap<>();
        scores.put(catalogue.get(8).appRef.stableId(), 5.0);
        scores.put(catalogue.get(4).appRef.stableId(), 2.0);
        List<AppDrawerCategoryBucket> buckets = classifier.classify(catalogue,
            Collections.emptyList(), scores, NO_ROLES, NOW, 28);
        AppDrawerCategoryBucket other = bucket(buckets, AppDrawerCategory.OTHER);
        assertEquals(Arrays.asList("App a", "App b", "App c", "App d", "App e", "App f",
            "App g", "App h", "App i"), labels(other.entries()));
        assertEquals(Arrays.asList("App i", "App e", "App a", "App b", "App c", "App d",
            "App f"), labels(other.previews()));
    }

    @Test public void taxonomyIsExclusiveWhileSyntheticOverlapIsDeduplicatedAndOrdered() {
        LauncherAppEntry social = app("com.example.social", "Social",
            ApplicationInfo.CATEGORY_SOCIAL, NOW);
        LauncherAppEntry utility = app("com.example.utility", "Utility",
            ApplicationInfo.CATEGORY_ACCESSIBILITY, NOW - DAY);
        AppDrawerCategoryClassifier classifier = new AppDrawerCategoryClassifier(
            AppDrawerCuratedCategoryMap.empty());
        List<AppDrawerCategoryBucket> buckets = classifier.classify(
            Arrays.asList(social, utility), Arrays.asList(utility, social, social), NOW, 28);

        assertEquals(Arrays.asList(AppDrawerCategory.SUGGESTIONS,
            AppDrawerCategory.RECENTLY_ADDED, AppDrawerCategory.SOCIAL,
            AppDrawerCategory.UTILITIES), categories(buckets));
        assertEquals(2, bucket(buckets, AppDrawerCategory.SUGGESTIONS).size());
        Set<String> taxonomyIds = new HashSet<>();
        for (AppDrawerCategoryBucket value : buckets) {
            Set<String> within = new HashSet<>();
            for (LauncherAppEntry entry : value.entries()) {
                assertTrue(within.add(entry.appRef.stableId()));
                if (!value.category.synthetic) assertTrue(taxonomyIds.add(entry.appRef.stableId()));
            }
        }
        assertEquals(2, taxonomyIds.size());
    }

    @Test public void emptyBucketsAreOmittedAndZeroCatalogueProducesEmptyModel() {
        AppDrawerCategoryClassifier classifier = new AppDrawerCategoryClassifier(
            AppDrawerCuratedCategoryMap.empty());
        assertTrue(classifier.classify(Collections.emptyList(), Collections.emptyList(), NOW, 28)
            .isEmpty());
        List<AppDrawerCategoryBucket> one = classifier.classify(Collections.singletonList(
            app("com.example.other", "Other", ApplicationInfo.CATEGORY_UNDEFINED, 0)),
            Collections.emptyList(), NOW, 28);
        assertEquals(Collections.singletonList(AppDrawerCategory.OTHER), categories(one));
    }

    @Test public void recentWindowAndFutureSkewUseFirstInstallTimeOnly() {
        List<LauncherAppEntry> catalogue = Arrays.asList(
            app("com.example.boundary", "Boundary", 0, NOW - 30L * DAY),
            app("com.example.outside", "Outside", 0, NOW - 30L * DAY - 1L),
            app("com.example.zero", "Zero", 0, 0L),
            app("com.example.future", "Zulu", 0, NOW + DAY),
            app("com.example.now", "Alpha", 0, NOW),
            app("com.example.toofar", "Too far", 0, NOW + DAY + 1L));
        List<AppDrawerCategoryBucket> buckets = new AppDrawerCategoryClassifier(
            AppDrawerCuratedCategoryMap.empty()).classify(catalogue,
            Collections.emptyList(), NOW, Build.VERSION_CODES.P);
        List<LauncherAppEntry> recent = bucket(buckets, AppDrawerCategory.RECENTLY_ADDED).entries();
        assertEquals(Arrays.asList("Alpha", "Zulu", "Boundary"), labels(recent));
        assertFalse(labels(recent).contains("Outside"));
        assertFalse(labels(recent).contains("Zero"));
        assertFalse(labels(recent).contains("Too far"));
    }

    private static void assertCategory(AppDrawerCategoryClassifier classifier, int platform,
                                       AppDrawerCategory expected) {
        assertEquals(expected, classifier.taxonomy(
            app("com.example.p" + platform, "App", platform, 0), 28));
    }

    @Test public void aCategoryThePhoneLacksHasNoOpinionAndTheNextStageDecides() throws Exception {
        AppDrawerCuratedCategoryMap curated = AppDrawerCuratedCategoryMap.parse(new StringReader(
            "# schema=3\ncom.openai.chatgpt,ai\ncom.android.chrome,utilities\n"));
        // "Chat" in its name is no reason to call it social.
        LauncherAppEntry chatGpt = app("com.openai.chatgpt", "ChatGPT", ApplicationInfo.CATEGORY_UNDEFINED, 0);
        AppDrawerCategoryList withoutAi = AppDrawerCategoryList.defaults().without("ai");

        assertEquals(AppDrawerCategory.AI, new AppDrawerCategoryClassifier(curated, null,
            AppDrawerCategoryList::defaults).assign(chatGpt, 28, NO_ROLES).category);
        AppDrawerCategoryAssignment fallen = new AppDrawerCategoryClassifier(curated, null,
            () -> withoutAi).assign(chatGpt, 28, NO_ROLES);
        assertEquals(AppDrawerCategory.PRODUCTIVITY, fallen.category);
        // Second best is not sure: a phone without Utilities asks a model about Chrome.
        AppDrawerCategoryAssignment chrome = new AppDrawerCategoryClassifier(curated, null,
            () -> AppDrawerCategoryList.defaults().without("utilities")).assign(
                app("com.android.chrome", "Chrome", ApplicationInfo.CATEGORY_SOCIAL, 0), 28, NO_ROLES);
        assertFalse(LauncherCategoryPendingApps.placedConfidently(chrome));
        // Whatever else it declares.
        AppDrawerCategoryClassifier withoutUtilities = new AppDrawerCategoryClassifier(curated, null,
            () -> AppDrawerCategoryList.defaults().without("utilities"));
        assertFalse(LauncherCategoryPendingApps.placedConfidently(withoutUtilities.assign(
            app("com.android.chrome", "Chrome", ApplicationInfo.CATEGORY_NEWS, 0), 28, NO_ROLES)));
        assertFalse(LauncherCategoryPendingApps.placedConfidently(withoutUtilities.assign(
            app("com.android.chrome", "Chrome", ApplicationInfo.CATEGORY_UNDEFINED, 0), 28,
            Collections.singletonMap("com.android.chrome", AppDrawerCategory.PRODUCTIVITY))));
    }

    @Test public void theRulesSendGearAndTheLookOfThePhoneToTheirOwnCategories() {
        assertName("Sony Headphones", AppDrawerCategory.DEVICES_HOME, Source.NAME);
        assertName("TV Remote", AppDrawerCategory.DEVICES_HOME, Source.NAME);
        assertName("Zeta Launcher", AppDrawerCategory.PERSONALISATION, Source.NAME);
        assertName("Zeta Keyboard", AppDrawerCategory.PERSONALISATION, Source.NAME);
        assertName("Remote Desktop", AppDrawerCategory.UTILITIES, Source.NAME);
    }

    /** "AI" in a name moves nothing on a phone that has not taken that category. */
    @Test public void withoutTheAiCategoryAnAppNamedAiStaysWhereItsOtherWordsPutIt() {
        AppDrawerCategoryList before = AppDrawerCategoryList.defaults().without("ai");
        AppDrawerCategoryClassifier classifier = new AppDrawerCategoryClassifier(
            AppDrawerCuratedCategoryMap.empty(), null, () -> before);

        assertEquals(AppDrawerCategory.OTHER, classifier.assign(
            app("com.example.nova", "Nova AI", ApplicationInfo.CATEGORY_UNDEFINED, 0), 28, NO_ROLES).category);
        assertEquals(AppDrawerCategory.ENTERTAINMENT, classifier.assign(
            app("com.example.clips", "AI Video", ApplicationInfo.CATEGORY_UNDEFINED, 0), 28, NO_ROLES).category);
    }

    /** Known-apps rows, declared roles and telling names alike, on a phone that has not taken them. */
    @Test public void untilThePhoneTakesThemTheNewCategoriesAppsStayInUtilities() throws Exception {
        AppDrawerCategoryList before = AppDrawerCategoryList.defaults()
            .without("devices_home").without("personalisation");
        AppDrawerCategoryClassifier classifier = new AppDrawerCategoryClassifier(
            AppDrawerCuratedCategoryMap.parse(new StringReader(
                "# schema=3\ncom.example.listed,devices_home\n")), null, () -> before);
        Map<String, AppDrawerCategory> roles =
            Collections.singletonMap("com.example.role", AppDrawerCategory.PERSONALISATION);

        for (LauncherAppEntry entry : Arrays.asList(
            app("com.example.listed", "Listed", ApplicationInfo.CATEGORY_UNDEFINED, 0),
            app("com.example.role", "Role", ApplicationInfo.CATEGORY_UNDEFINED, 0),
            app("com.example.name", "Zeta Launcher", ApplicationInfo.CATEGORY_UNDEFINED, 0),
            // Two words that were both Utilities words still agree.
            app("com.example.both", "Keyboard Battery", ApplicationInfo.CATEGORY_UNDEFINED, 0))) {
            AppDrawerCategoryAssignment answer = classifier.assign(entry, 28, roles);
            assertEquals(entry.label, AppDrawerCategory.UTILITIES, answer.category);
            assertTrue(entry.label, LauncherCategoryPendingApps.placedConfidently(answer));
        }
    }

    @Test public void anAppPutInACategoryTheUserMadeIsShownThereUnderItsName() {
        AppDrawerCategoryList list = AppDrawerCategoryList.defaults()
            .withCategory("Audio", null, null).list;
        AppDrawerCategoryClassifier classifier = new AppDrawerCategoryClassifier(
            AppDrawerCuratedCategoryMap.empty(),
            (pkg, current) -> pkg.equals("com.fiio.control") ? current.fromSlug("audio") : null,
            () -> list);

        List<AppDrawerCategoryBucket> buckets = classifier.classify(
            Collections.singletonList(app("com.fiio.control", "FiiO Control",
                ApplicationInfo.CATEGORY_AUDIO, 0)),
            Collections.emptyList(), NOW, 28);

        AppDrawerCategoryBucket audio = buckets.get(buckets.size() - 1);
        assertEquals("audio", audio.category.slug);
        assertEquals("Audio", audio.category.title);
        assertEquals(Arrays.asList("FiiO Control"), labels(audio.entries()));
    }

    private static LauncherAppEntry app(String pkg, String label, int category, long installed) {
        return new LauncherAppEntry(new AppRef(pkg, "Main"), label, null, false,
            category, installed);
    }

    private static LauncherAppEntry linuxApp(String desktopId, String label) {
        return new LauncherAppEntry(X11Apps.ref(desktopId), label, null, false,
            ApplicationInfo.CATEGORY_UNDEFINED, 0);
    }

    private static List<AppDrawerCategory> categories(List<AppDrawerCategoryBucket> buckets) {
        List<AppDrawerCategory> result = new ArrayList<>();
        for (AppDrawerCategoryBucket value : buckets) result.add(value.category);
        return result;
    }

    private static AppDrawerCategoryBucket bucket(List<AppDrawerCategoryBucket> buckets,
                                                   AppDrawerCategory category) {
        for (AppDrawerCategoryBucket value : buckets) if (value.category == category) return value;
        throw new AssertionError("missing " + category);
    }

    private static List<String> labels(List<LauncherAppEntry> entries) {
        List<String> result = new ArrayList<>();
        for (LauncherAppEntry entry : entries) result.add(entry.label);
        return result;
    }
}
