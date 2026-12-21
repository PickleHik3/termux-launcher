package com.termux.testing;

import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.os.Build;
import android.widget.FrameLayout;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Field;
import java.util.List;

/**
 * A RecyclerView a test leaves attached (its activity never destroyed) is not kept into the next
 * test: without {@link ReleaseLeftoversPlugin} each one held its test's activity for the worker's
 * life, and CI ran out of memory.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class ReleaseLeftoversPluginTest {

    /** The RecyclerViews GapWorker holds for this thread; empty when it holds none. */
    @SuppressWarnings("unchecked")
    private static List<RecyclerView> heldRecyclerViews() throws ReflectiveOperationException {
        Class<?> gapWorker = Class.forName("androidx.recyclerview.widget.GapWorker");
        Field local = gapWorker.getDeclaredField("sGapWorker");
        local.setAccessible(true);
        Object worker = ((ThreadLocal<?>) local.get(null)).get();
        if (worker == null) return java.util.Collections.emptyList();
        Field views = gapWorker.getDeclaredField("mRecyclerViews");
        views.setAccessible(true);
        return (List<RecyclerView>) views.get(worker);
    }

    @Test
    public void a_aTestLeavesAListAttached() throws ReflectiveOperationException {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        RecyclerView list = new RecyclerView(activity);
        list.setLayoutManager(new LinearLayoutManager(activity));
        FrameLayout root = new FrameLayout(activity);
        root.addView(list);
        activity.setContentView(root);
        assertTrue("attached lists are held while their test runs", heldRecyclerViews().contains(list));
    }

    @Test
    public void b_theNextTestHoldsNoneOfThem() throws ReflectiveOperationException {
        assertTrue(heldRecyclerViews().isEmpty());
    }
}
