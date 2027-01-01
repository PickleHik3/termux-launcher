package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.pm.ApplicationInfo;
import android.os.Build;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;

import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.touch.Fingers;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.TreeMap;

/**
 * Up to three fingers on the drawer, each put down, moved, lifted or taken away in any order. Once none is down, an open folder of
 * Categories stands open or closed, never between, and a pull that began to close the drawer has ended, in each of its layouts.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class AppDrawerFingersMixTest {
    private static final int WIDTH = 360;
    private static final int HEIGHT = 300;

    private final StringBuilder said = new StringBuilder();
    private AppDrawerContentView content;
    private AppDrawerCategoryView categories;
    /** Pulls that close the drawer: begun, and not ended yet. */
    private int closing;
    private int begun;

    private void open(AppDrawerViewType type) {
        AppDrawerSearchController search = new AppDrawerSearchController();
        search.setHost(new AppDrawerSearchController.Host() {
            @Override public boolean isSearchActive() { return true; }
            @Override public void onSearchCommitRequested() { }
            @Override public void onSearchDismissRequested() { }
        });
        content = new AppDrawerContentView(RuntimeEnvironment.getApplication());
        content.setCallbacks(new AppDrawerContentView.Callbacks() {
            @Override public void onContentCloseDragBegin(float downRawY) { closing++; begun++; }
            @Override public void onContentCloseDragUpdate(float rawY) { }
            @Override public void onContentCloseDragEnd(float velocityPxPerSec) { closing--; }
            @Override public void onContentCloseDragCancel() { closing--; }
        });
        closing = 0;
        content.setViewType(type);
        content.setCategoryMetrics(AppDrawerCategoryGridMetrics.resolve(WIDTH,
            content.horizontalPagerUsableHeight(HEIGHT), 1, 16, 16, 24, 8 * 1024 * 1024));
        content.setInteractive(true);
        content.bind(null, search);
        search.setCatalogue(AppDrawerContentCategoriesTest.apps());
        layout();
        categories = content.getCategoryView();
    }

    private void expand(int apps) {
        List<LauncherAppEntry> entries = new ArrayList<>();
        for (int i = 0; i < apps; i++)
            entries.add(AppDrawerContentCategoriesTest.app("com.example.app" + i, "app" + i, ApplicationInfo.CATEGORY_SOCIAL));
        categories.onExpandRequested(new AppDrawerCategoryBucket(AppDrawerCategory.SOCIAL, entries),
            (AppDrawerCategoryTileView) categories.getOverview().getChildAt(0));
        layout();
        rest();
        layout();
        assertEquals(said.toString(), AppDrawerCategoryExpansionModel.State.EXPANDED, categories.expansionState());
    }

    private void layout() {
        content.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        content.layout(0, 0, WIDTH, HEIGHT);
    }

    private void frames(int count) {
        for (int i = 0; i < count; i++) content.advanceDrawerFx(i, 1f / 60f, false);
    }

    private void rest() {
        frames(400);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        frames(400);
    }

    /** Where a finger may go: with a folder open its arrow, title, empty band and apps; or anywhere. */
    private float[] spot(Random random) {
        View on;
        boolean folder = categories.expansionState() != AppDrawerCategoryExpansionModel.State.OVERVIEW;
        switch (folder ? random.nextInt(8) : 4) {
            case 0: on = categories.getCollapseChevron(); break;
            case 1: on = categories.getDetailHeader(); break;
            case 2: case 5: case 6: case 7: on = categories.getDetailList(); break;
            case 3: {
                int top = Math.min(categories.getDetailHeader().getTop(), categories.getCollapseChevron().getTop());
                int inset = categories.getTopInsetPx();
                return new float[]{categories.getLeft() + 10f + random.nextInt(WIDTH - 20),
                    categories.getTop() + inset + random.nextInt(Math.max(1, top - inset))};
            }
            default: return new float[]{1f + random.nextInt(WIDTH - 2), 1f + random.nextInt(HEIGHT - 2)};
        }
        return new float[]{categories.getLeft() + on.getLeft() + random.nextInt(Math.max(1, on.getWidth())),
            categories.getTop() + on.getTop() + random.nextInt(Math.max(1, Math.min(HEIGHT, on.getHeight())))};
    }

    private void touches(Random random) {
        Fingers fingers = new Fingers(content);
        TreeMap<Integer, float[]> down = new TreeMap<>();
        int steps = 2 + random.nextInt(14);
        for (int step = 0; step < steps || !down.isEmpty(); step++) {
            int what = step >= steps ? 3 : random.nextInt(9);
            if (down.isEmpty() || (what == 0 || what > 6) && down.size() < 3) {
                int id = 0;
                while (down.containsKey(id)) id++;
                float[] at = spot(random);
                down.put(id, at);
                fingers.down(id, at[0], at[1]);
                said.append(" down").append(id).append('@').append(Math.round(at[0])).append(',').append(Math.round(at[1]));
                continue;
            }
            int id = new ArrayList<>(down.keySet()).get(random.nextInt(down.size()));
            if (what == 1 || what == 3 || what == 6) {
                fingers.up(id);
                down.remove(id);
                said.append(" up").append(id);
            } else if (what == 2 && random.nextInt(3) == 0) {
                fingers.cancel();
                down.clear();
                said.append(" taken");
            } else {
                float[] at = down.get(id);
                float by = (random.nextInt(3) == 0 ? -1 : 1) * random.nextInt(160);
                for (int i = 1; i <= 4; i++) fingers.move(id, at[0], at[1] + by * i / 4f);
                at[1] += by;
                // A finger that rests before it lifts throws nothing.
                if (random.nextInt(4) == 0) for (int i = 0; i < 10; i++) fingers.move(id, at[0], at[1]);
                said.append(" move").append(id).append('+').append(Math.round(by));
            }
            if (random.nextInt(4) == 0) {
                int count = 1 + random.nextInt(12);
                frames(count);
                said.append(" frames").append(count);
            }
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
    }

    @Test
    public void theFolderNeverStandsBetweenOpenAndClosed() {
        for (int seed = 0; seed < 400; seed++) {
            Random random = new Random(seed);
            said.setLength(0);
            said.append("seed ").append(seed).append(':');
            open(AppDrawerViewType.CATEGORIES);
            expand(random.nextBoolean() ? 8 : 60);
            for (int touch = 0; touch < 4; touch++) {
                touches(random);
                rest();
                AppDrawerCategoryExpansionModel.State state = categories.expansionState();
                boolean opened = state == AppDrawerCategoryExpansionModel.State.EXPANDED;
                assertTrue(said + " ends " + state, opened || state == AppDrawerCategoryExpansionModel.State.OVERVIEW);
                assertEquals(said + " the folder is there to see", opened ? View.VISIBLE : View.INVISIBLE, categories.getDetailList().getVisibility());
                assertEquals(said + " the folders are there to see", opened ? View.INVISIBLE : View.VISIBLE, categories.getOverview().getVisibility());
                assertEquals(said + " no pull goes on", 0, closing);
                said.append(" |");
                if (!opened) {
                    layout();
                    expand(random.nextBoolean() ? 8 : 60);
                }
            }
        }
    }

    @Test
    public void noPullThatClosesTheDrawerGoesOnWithoutAFinger() {
        for (AppDrawerViewType type : AppDrawerViewType.values()) {
            begun = 0;
            for (int seed = 0; seed < 250; seed++) {
                Random random = new Random(seed);
                said.setLength(0);
                said.append(type).append(" seed ").append(seed).append(':');
                open(type);
                for (int touch = 0; touch < 4; touch++) {
                    touches(random);
                    rest();
                    assertEquals(said + " no pull goes on", 0, closing);
                    said.append(" |");
                }
            }
            assertTrue(type + " was pulled closed " + begun + " times", begun > 50);
        }
    }

    /** A finger on the apps, one resting on the folder's arrow or title, and the first lifted and put down again to pull. */
    @Test
    public void aSecondPullBesideAHeldFingerLeavesTheFolderWhole() {
        open(AppDrawerViewType.CATEGORIES);
        expand(8);
        // A lift is a click only for a view in a window.
        Robolectric.buildActivity(Activity.class).setup().get().setContentView(content, new ViewGroup.LayoutParams(WIDTH, HEIGHT));
        rest();
        layout();
        float apps = categories.getTop() + categories.getDetailList().getTop() + 40f;
        for (View on : new View[] {categories.getDetailHeader(), categories.getCollapseChevron()}) {
            float x = categories.getLeft() + on.getLeft() + on.getWidth() / 2f;
            float y = categories.getTop() + on.getTop() + on.getHeight() / 2f;
            new Fingers(content).down(0, 60f, apps).down(1, x, y).up(0)
                .down(0, 60f, apps).move(0, 60f, apps + 30f).move(0, 60f, apps + 90f).up(0).up(1);
            rest();
            assertEquals(on == categories.getDetailHeader() ? "title" : "arrow", AppDrawerCategoryExpansionModel.State.EXPANDED, categories.expansionState());
        }
    }
}
