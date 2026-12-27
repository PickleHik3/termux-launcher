package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Activity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** What a control that needs a permission gets back, and where a refusal for good leads. */
@RunWith(RobolectricTestRunner.class)
public class PermissionAskTest {

    private static final String PERMISSION = Manifest.permission.RECORD_AUDIO;
    private static final int CODE = 7;

    private final Activity mActivity = Robolectric.buildActivity(Activity.class).get();
    private final List<Boolean> mAnswers = new ArrayList<>();
    private int mPages;
    private final PermissionAsk mAsk = new PermissionAsk(mActivity, PERMISSION, CODE, () -> mPages++);

    @Test public void theOneWhoAskedHearsTheAnswerOnce() {
        mAsk.ask(mAnswers::add);
        assertEquals(Collections.emptyList(), mAnswers);
        assertFalse("another's question", mAsk.onResult(CODE + 1));

        shadowOf(mActivity.getApplication()).grantPermissions(PERMISSION);
        assertTrue(mAsk.onResult(CODE));
        mAsk.onResult(CODE);
        assertEquals(Collections.singletonList(true), mAnswers);
    }

    @Test public void refusedForGoodTheAppsPageOpensAndAllowingItThereIsNoticedOnce() {
        mAsk.ask(mAnswers::add);
        mAsk.onResult(CODE);
        mAsk.ask(mAnswers::add);
        assertEquals("no for each, the second without Android's question", Arrays.asList(false, false), mAnswers);
        assertEquals(1, mPages);
        assertFalse(mAsk.takeAllowedElsewhere());

        shadowOf(mActivity.getApplication()).grantPermissions(PERMISSION);
        assertTrue(mAsk.takeAllowedElsewhere());
        assertFalse(mAsk.takeAllowedElsewhere());
    }
}
