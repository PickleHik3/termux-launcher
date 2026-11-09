package juloo.keyboard2;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Color;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/** The space bar's hold: the fill, the hand-over of the finger, and every way out of it. */
@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 28)
public class Keyboard2ViewSpaceHoldTest
{
  private final Events handler = new Events();
  private final Hold hold = new Hold();
  private Keyboard2View view;
  private long now = 1000L;

  @Before
  public void setUp() throws Exception
  {
    Context context = RuntimeEnvironment.getApplication();
    Config.Builder builder = new Config.Builder(context.getResources(), handler);
    builder.rowHeightPx = 50f;
    builder.maxKeyboardHeightFraction = 1f;
    builder.horizontalMarginPx = 0f;
    builder.bottomMarginPx = 0f;
    builder.marginTopPx = 0f;
    builder.hapticEnabled = false;
    builder.longPressTimeoutMs = 600L;
    builder.repeatIntervalMs = 40L;
    Theme.Palette palette = new Theme.Palette(
        Color.BLACK, Color.DKGRAY, Color.DKGRAY, Color.DKGRAY,
        Color.GRAY, Color.WHITE, Color.LTGRAY, Color.CYAN, Color.WHITE,
        Color.GREEN, Color.GRAY, false, 0f, 0f, 1f);
    view = new Keyboard2View(context, builder.build(), palette);
    view.setKeyboard(KeyboardData.load_string_exn(
        "<keyboard bottom_row='false'><row>"
        + "<key c='space' width='4' w='cursor_left' e='cursor_right'/></row></keyboard>"));
    view.measure(
        View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.AT_MOST));
    view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
    view.setSpaceHoldListener(hold);
    handler.events.clear();
  }

  @Test
  public void aHeldSpaceBarFillsThenOpensAndTypesNothing()
  {
    touch(MotionEvent.ACTION_DOWN, 150f, 25f);
    idle(700);

    assertEquals(java.util.Arrays.asList("tick0", "tick1", "tick2", "open"), hold.log);
    assertTrue(view.isSpaceHoldHandedOver());
    // No space, and no repeat of one, from the press the dock took over.
    assertTrue(handler.events.toString(), noKeyUps());

    touch(MotionEvent.ACTION_MOVE, 150f, -60f);
    touch(MotionEvent.ACTION_UP, 150f, -60f);
    assertEquals("move", hold.log.get(4).substring(0, 4));
    assertEquals("up", hold.log.get(5).substring(0, 2));
    assertFalse(view.isSpaceHoldHandedOver());
    assertTrue(handler.events.toString(), noKeyUps());
  }

  @Test
  public void theHandedOverPointIsInScreenPixels()
  {
    touch(MotionEvent.ACTION_DOWN, 150f, 25f);
    idle(700);
    touch(MotionEvent.ACTION_MOVE, 120f, 10f);
    int[] at = new int[2];
    view.getLocationOnScreen(at);
    assertEquals(at[0] + 120f, hold.lastX, 0.01f);
    assertEquals(at[1] + 10f, hold.lastY, 0.01f);
  }

  @Test
  public void aTapStillTypesASpace()
  {
    touch(MotionEvent.ACTION_DOWN, 150f, 25f);
    idle(100);
    touch(MotionEvent.ACTION_UP, 150f, 25f);
    idle(700);

    assertTrue(hold.log.isEmpty());
    assertEquals(1, keyUps());
  }

  @Test
  public void releasingDuringTheFillTypesASpaceAndOpensNothing()
  {
    touch(MotionEvent.ACTION_DOWN, 150f, 25f);
    idle(400);
    touch(MotionEvent.ACTION_UP, 150f, 25f);
    idle(700);

    assertFalse(hold.log.contains("open"));
    assertEquals(1, keyUps());
  }

  @Test
  public void movingPastTheSlopRunsTheSwipeAndNeverOpens()
  {
    touch(MotionEvent.ACTION_DOWN, 150f, 25f);
    idle(300);
    // Far to the right: the cursor slider's swipe, as before.
    touch(MotionEvent.ACTION_MOVE, 260f, 25f);
    idle(700);

    assertFalse(hold.log.contains("open"));
    assertFalse(hold.log.contains("tick2"));
    assertFalse(view.isSpaceHoldHandedOver());
  }

  @Test
  public void aHeldSpaceBarNoLongerRepeats()
  {
    touch(MotionEvent.ACTION_DOWN, 150f, 25f);
    hold.refuseToOpen = true;
    idle(900);
    touch(MotionEvent.ACTION_UP, 150f, 25f);

    // The dock was refused, so the press is ordinary: no repeat while held, one space on release.
    assertEquals(1, keyUps());
  }

  @Test
  public void withTheFeatureOffTheSpaceBarRepeatsAsBefore()
  {
    hold.enabled = false;
    touch(MotionEvent.ACTION_DOWN, 150f, 25f);
    idle(900);

    assertTrue(hold.log.isEmpty());
    assertTrue(keyUps() > 1);
  }

  @Test
  public void aSecondFingerEndsTheFillAsTyping()
  {
    touch(MotionEvent.ACTION_DOWN, 150f, 25f);
    idle(300);
    MotionEvent second = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_POINTER_DOWN
        | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, new MotionEvent.PointerProperties[] {
          props(0), props(1)}, new MotionEvent.PointerCoords[] {
          coords(150f, 25f), coords(20f, 25f)}, 0, 0, 1f, 1f, 0, 0, 0, 0);
    view.onTouch(view, second);
    second.recycle();
    idle(700);

    assertFalse(hold.log.contains("open"));
  }

  @Test
  public void anotherFingerIsIgnoredWhileOneIsHandedOver()
  {
    touch(MotionEvent.ACTION_DOWN, 150f, 25f);
    idle(700);
    handler.events.clear();
    MotionEvent second = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_POINTER_DOWN
        | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, new MotionEvent.PointerProperties[] {
          props(0), props(1)}, new MotionEvent.PointerCoords[] {
          coords(150f, 25f), coords(20f, 25f)}, 0, 0, 1f, 1f, 0, 0, 0, 0);
    view.onTouch(view, second);
    second.recycle();

    assertTrue(handler.events.toString(), handler.events.isEmpty());
  }

  @Test
  public void aCancelledTouchDropsTheHandedOverFinger()
  {
    touch(MotionEvent.ACTION_DOWN, 150f, 25f);
    idle(700);
    touch(MotionEvent.ACTION_CANCEL, 150f, 25f);

    assertEquals("cancel", hold.log.get(hold.log.size() - 1));
    assertFalse(view.isSpaceHoldHandedOver());
    assertTrue(handler.events.toString(), noKeyUps());
  }

  @Test
  public void aModifierHeldWithSpaceNeverStartsAHold() throws Exception
  {
    // Ctrl latched through a fake pointer, then space.
    view.setKeyboard(KeyboardData.load_string_exn(
        "<keyboard bottom_row='false'><row><key c='ctrl'/>"
        + "<key c='space' width='4'/></row></keyboard>"));
    view.measure(
        View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.AT_MOST));
    view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
    // Tap Ctrl to latch it, then hold space on the right.
    touch(MotionEvent.ACTION_DOWN, 20f, 25f);
    touch(MotionEvent.ACTION_UP, 20f, 25f);
    touch(MotionEvent.ACTION_DOWN, 200f, 25f);
    idle(700);

    assertFalse(hold.log.contains("open"));
  }

  // ---- the fill, on its own ----

  @Test
  public void fillIsNothingBeforeItStartsThenGrowsToFullAtTheTimeout()
  {
    SpaceHold h = new SpaceHold(new Hold());
    h.arm(0, 100f, 20f, 1000L, 600L, 10f, false);
    assertEquals(0f, h.fill(1000L), 0f);
    assertEquals(0f, h.fill(1149L), 0f);
    assertEquals(0f, h.fill(1150L), 0f);
    assertEquals(0.5f, h.fill(1375L), 0.001f);
    assertEquals(1f, h.fill(1600L), 0f);
    assertEquals(1f, h.fill(2000L), 0f);
    assertFalse(h.isFilling(1100L));
    assertTrue(h.isFilling(1150L));
    h.cancel();
    assertEquals(0f, h.fill(1375L), 0f);
  }

  @Test
  public void theBandGrowsFromTheFingerAndMeetsBothEndsAtTheTimeout()
  {
    float[] out = new float[2];
    SpaceHold h = new SpaceHold(new Hold());
    h.arm(0, 250f, 20f, 1000L, 600L, 10f, false);
    // Key 100..400, finger at 250 (centre): fill 0, 1/3, 2/3, 1 at t = 150, 300, 450, 600.
    float[] ats = {1150L, 1300L, 1450L, 1600L};
    float[] wantHalf = {0f, 150f * 0.7037037f, 150f * 0.962963f, 150f};
    for (int i = 0; i < ats.length; i++)
    {
      SpaceHold.band(h.downX(), 100f, 400f, h.fill((long) ats[i]), out);
      assertEquals("left at " + ats[i], 250f - wantHalf[i], out[0], 0.01f);
      assertEquals("right at " + ats[i], 250f + wantHalf[i], out[1], 0.01f);
    }
    // Off-centre: both edges reach their own end at the same moment.
    SpaceHold.band(150f, 100f, 400f, 0.5f, out);
    float e = 1f - 0.5f * 0.5f * 0.5f;
    assertEquals(150f - e * 50f, out[0], 0.01f);
    assertEquals(150f + e * 250f, out[1], 0.01f);
    SpaceHold.band(150f, 100f, 400f, 1f, out);
    assertEquals(100f, out[0], 0f);
    assertEquals(400f, out[1], 0f);
    // A finger outside the key grows from the nearest end.
    SpaceHold.band(50f, 100f, 400f, 0.5f, out);
    assertEquals(100f, out[0], 0f);
    h.cancel();
  }

  @Test
  public void reducedMotionShowsTheFillWholeAtOnce()
  {
    SpaceHold h = new SpaceHold(new Hold());
    h.arm(0, 100f, 20f, 1000L, 600L, 10f, true);
    assertEquals(0f, h.fill(1100L), 0f);
    assertEquals(1f, h.fill(1150L), 0f);
    h.cancel();
  }

  // ---- helpers ----

  private boolean noKeyUps()
  {
    return keyUps() == 0;
  }

  private int keyUps()
  {
    int n = 0;
    for (String e : handler.events)
      if (e.startsWith("up:"))
        n++;
    return n;
  }

  private void idle(long ms)
  {
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    now += ms;
  }

  private void touch(int action, float x, float y)
  {
    MotionEvent event = MotionEvent.obtain(now, now, action, x, y, 0);
    view.onTouch(view, event);
    event.recycle();
  }

  private static MotionEvent.PointerProperties props(int id)
  {
    MotionEvent.PointerProperties p = new MotionEvent.PointerProperties();
    p.id = id;
    p.toolType = MotionEvent.TOOL_TYPE_FINGER;
    return p;
  }

  private static MotionEvent.PointerCoords coords(float x, float y)
  {
    MotionEvent.PointerCoords c = new MotionEvent.PointerCoords();
    c.x = x;
    c.y = y;
    return c;
  }

  private static final class Hold implements Keyboard2View.SpaceHoldListener, SpaceHold.Callbacks
  {
    final List<String> log = new ArrayList<String>();
    boolean enabled = true;
    boolean refuseToOpen = false;
    float lastX;
    float lastY;

    @Override public boolean isSpaceHoldEnabled() { return enabled; }
    @Override public boolean isSpaceHoldReducedMotion() { return false; }
    @Override public void onSpaceFillTick(int step) { log.add("tick" + step); }
    @Override public boolean onSpaceHoldOpened()
    {
      if (refuseToOpen)
        return false;
      log.add("open");
      return true;
    }
    @Override public void onSpaceHandoffMove(float rawX, float rawY)
    {
      lastX = rawX;
      lastY = rawY;
      log.add("move");
    }
    @Override public void onSpaceHandoffUp(float rawX, float rawY)
    {
      lastX = rawX;
      lastY = rawY;
      log.add("up");
    }
    @Override public void onSpaceHandoffCancel() { log.add("cancel"); }

    // SpaceHold.Callbacks, for the fill tests that drive the machine directly.
    @Override public void onFillTick(int step) {}
    @Override public boolean onOpen() { return true; }
    @Override public void onHandoffMove(float x, float y) {}
    @Override public void onHandoffUp(float x, float y) {}
    @Override public void onHandoffCancel() {}
  }

  private static final class Events implements Config.IKeyEventHandler
  {
    final List<String> events = new ArrayList<String>();

    @Override
    public void key_down(KeyValue value, boolean is_swipe)
    {
      events.add("down:" + value.getString() + ":" + is_swipe);
    }

    @Override
    public void key_up(KeyValue value, Pointers.Modifiers mods)
    {
      events.add("up:" + value.getString() + ":" + mods.size());
    }

    @Override
    public void mods_changed(Pointers.Modifiers mods)
    {
      events.add("mods:" + mods.size());
    }

    @Override
    public void suggestion_entered(String text)
    {
      events.add("suggestion:" + text);
    }
  }
}
