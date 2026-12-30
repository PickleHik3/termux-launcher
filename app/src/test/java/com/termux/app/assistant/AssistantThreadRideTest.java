package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowValueAnimator;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.List;

/** What is seen of the chat's bubbles from frame to frame, after something in it changed. */
@RunWith(RobolectricTestRunner.class)
@Config(application = android.app.Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class AssistantThreadRideTest {
    private static final int W = 400, H = 800;

    /** A bubble: its name and how tall it is. */
    private final List<String> names = new ArrayList<>();
    private final List<Integer> heights = new ArrayList<>();
    private RecyclerView thread;
    private AssistantThreadRide ride;
    private long time = 10_000L;

    @Before
    public void setUp() {
        pace(1f);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        thread = new RecyclerView(activity);
        LinearLayoutManager layout = new LinearLayoutManager(activity);
        layout.setStackFromEnd(true);
        thread.setLayoutManager(layout);
        thread.setItemAnimator(null);
        thread.setAdapter(new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
                return new RecyclerView.ViewHolder(new View(parent.getContext())) { };
            }

            @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int at) {
                AssistantThreadRide.name(holder.itemView, names.get(at));
                holder.itemView.setLayoutParams(new RecyclerView.LayoutParams(W, heights.get(at)));
            }

            @Override public int getItemCount() { return names.size(); }
        });
        ride = new AssistantThreadRide(thread);
        activity.setContentView(thread, new ViewGroup.LayoutParams(W, H));
        put("u0", 50);
        put("tail", 40);
        layOut();
        frame(0);
    }

    @After
    public void tearDown() {
        ShadowValueAnimator.reset();
    }

    private static void pace(float scale) {
        ReflectionHelpers.callStaticMethod(ValueAnimator.class, "setDurationScale", ReflectionHelpers.ClassParameter.from(float.class, scale));
    }

    private void put(String name, int height) {
        names.add(name);
        heights.add(height);
    }

    private void layOut() {
        thread.getAdapter().notifyDataSetChanged();
        thread.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
        thread.layout(0, 0, W, H);
    }

    private void frame(int after) {
        time += after;
        ride.frame(time);
    }

    private View piece(String name) {
        for (int i = 0; i < thread.getChildCount(); i++) {
            if (name.equals(thread.getChildAt(i).getTag(com.termux.R.id.assistant_piece))) return thread.getChildAt(i);
        }
        throw new AssertionError(name + " is not there");
    }

    private float seenTop(String name) {
        return piece(name).getY();
    }

    private void answer(int height) {
        ride.before(false);
        if (names.size() == 2) {
            names.add(1, "a");
            heights.add(1, height);
        } else {
            heights.set(1, height);
        }
        layOut();
    }

    @Test
    public void whatIsNewComesInAtItsPlaceWhileTheRestMakesRoom() {
        float tail = seenTop("tail"), question = seenTop("u0");
        answer(100);
        frame(0);
        assertEquals("nothing has moved yet", question, seenTop("u0"), 1f);
        assertEquals(0f, piece("a").getAlpha(), 0f);
        assertEquals("the end holds", tail, seenTop("tail"), 0f);
        float before = question;
        for (int i = 0; i < 20; i++) {
            frame(16);
            assertTrue("only ever up", seenTop("u0") <= before);
            before = seenTop("u0");
            assertEquals(tail, seenTop("tail"), 0f);
        }
        assertEquals(question - 100, seenTop("u0"), 0f);
        assertEquals(1f, piece("a").getAlpha(), 0f);
    }

    /** Seen on an emulator: each word sent the bubbles on from standstill, and the chat stood till the answer was done. */
    @Test
    public void itMovesOnThoughEveryFrameBringsMoreWords() {
        float question = seenTop("u0");
        int height = 20;
        answer(height);
        frame(16);
        for (int i = 0; i < 60; i++) {
            answer(height += 4);
            frame(16);
            float lag = seenTop("u0") - (question - height);
            assertTrue("frame " + i + " is " + lag + " behind", lag < 30f);
        }
        frame(400);
        assertEquals(question - height, seenTop("u0"), 0f);
    }

    /** Seen on an emulator: what was over the top as an answer grew stayed cut off, and scrolling back showed a hole. */
    @Test
    public void anAnswerTallerThanTheThreadIsWholeOnceItRests() {
        answer(300);
        frame(16);
        answer(2 * H);
        for (int i = 0; i < 30; i++) {
            frame(16);
            android.graphics.Rect clip = piece("a").getClipBounds();
            assertTrue("nothing covers it", clip == null || clip.top == 0);
        }
        assertEquals(null, piece("a").getClipBounds());
        assertTrue(seenTop("a") < 0f);
    }

    /** It stands at its place already; the piece over it is still on its way off. */
    @Test
    public void whatIsNewIsUncoveredAndNotSeenThroughWhatIsOverIt() {
        ride.before(false);
        names.add(1, AssistantThreadRide.OPENS);
        heights.add(1, 200);
        layOut();
        frame(0);
        assertEquals(1f, piece(AssistantThreadRide.OPENS).getAlpha(), 0f);
        for (int i = 0; i < 25; i++) {
            android.graphics.Rect clip = piece(AssistantThreadRide.OPENS).getClipBounds();
            float from = seenTop(AssistantThreadRide.OPENS) + (clip == null ? 0 : clip.top);
            assertEquals("it begins where the other ends", seenTop("u0") + 50, from, 1f);
            frame(16);
        }
        assertEquals(null, piece(AssistantThreadRide.OPENS).getClipBounds());
    }

    @Test
    public void anotherChatStandsWhereItIs() {
        ride.startOver();
        answer(100);
        frame(0);
        assertEquals(0f, piece("u0").getTranslationY(), 0f);
        assertEquals(1f, piece("a").getAlpha(), 0f);
    }

    @Test
    public void withAnimationsOffEverythingIsThereAtOnce() {
        pace(0f);
        assertTrue(!ValueAnimator.areAnimatorsEnabled());
        answer(100);
        frame(0);
        assertEquals(0f, piece("u0").getTranslationY(), 0f);
        assertEquals(1f, piece("a").getAlpha(), 0f);
    }
}
