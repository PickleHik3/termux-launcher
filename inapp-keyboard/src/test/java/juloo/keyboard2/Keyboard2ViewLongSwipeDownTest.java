package juloo.keyboard2;

import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Color;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/** A swipe down past the key it began on is the host's; one that stays by its key types its corner. */
@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 28)
public class Keyboard2ViewLongSwipeDownTest
{
  private static final float ROW = 100f;
  private static final float TOP = 50f;

  /** What was typed, and what the host was given. */
  private final List<String> calls = new ArrayList<String>();
  private boolean takes = true;
  private Keyboard2View view;

  @Before
  public void setUp() throws Exception
  {
    Context context = RuntimeEnvironment.getApplication();
    Config.Builder builder = new Config.Builder(context.getResources(), new Handler());
    builder.rowHeightPx = ROW;
    builder.maxKeyboardHeightFraction = 1f;
    builder.horizontalMarginPx = 0f;
    builder.bottomMarginPx = 0f;
    builder.marginTopPx = 0f;
    builder.hapticEnabled = false;
    builder.swipeDistancePx = 20f;
    builder.longPressTimeoutMs = 300L;
    builder.repeatIntervalMs = 10_000L;
    Theme.Palette palette = new Theme.Palette(
        Color.BLACK, Color.DKGRAY, Color.DKGRAY, Color.DKGRAY,
        Color.GRAY, Color.WHITE, Color.LTGRAY, Color.CYAN, Color.WHITE,
        Color.GREEN, Color.GRAY, false, 0f, 0f, 1f);
    view = new Keyboard2View(context, builder.build(), palette);
    view.setKeyboard(KeyboardData.load_string_exn("<keyboard bottom_row='false'>"
        + "<row><key c='a' s='1'/><key c='b' s='cursor_down'/></row>"
        + "<row><key c='c'/><key c='d'/></row><row><key c='e'/><key c='f'/></row>"
        + "<row><key c='g'/><key c='h'/></row></keyboard>"));
    view.measure(
        View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.AT_MOST));
    view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
    assertEquals("four rows of " + ROW, 4 * ROW, view.getMeasuredHeight(), 1f);
    view.setSwipeDownHost(new Keyboard2View.SwipeDownHost()
    {
      @Override public boolean takeSwipeDown(MotionEvent event)
      {
        calls.add("asked");
        return takes;
      }

      @Override public void onSwipeDown(MotionEvent event)
      {
        calls.add("host:" + event.getActionMasked());
      }
    });
    calls.clear();
  }

  @Test
  public void aSwipeDownAcrossTheRowsIsTheHostsAndTypesNothing()
  {
    path(100f, TOP, 100f, TOP + 90f, 105f, TOP + 160f, 105f, TOP + 220f);
    assertEquals(Arrays.asList("asked", "host:2", "host:1"), calls);
    // The next press is the keys' again.
    calls.clear();
    path(100f, TOP);
    assertEquals(Arrays.asList("up:a"), calls);
  }

  @Test
  public void aSwipeThatStaysByItsKeyTypesTheCorner()
  {
    path(100f, TOP, 100f, TOP + 50f, 100f, TOP + 140f);
    assertEquals(Arrays.asList("up:1"), calls);
  }

  @Test
  public void aFlickToldOnlyByItsReleaseIsTheHosts()
  {
    touch(MotionEvent.ACTION_DOWN, 100f, TOP);
    touch(MotionEvent.ACTION_UP, 100f, TOP + 210f);
    assertEquals(Arrays.asList("asked", "host:1"), calls);
  }

  @Test
  public void aSlantedSwipeOrACircleStaysTheKeys()
  {
    path(20f, TOP, 60f, TOP + 80f, 120f, TOP + 200f);
    assertEquals(1, calls.size());
    calls.clear();
    // Half a circle from its top: straight under where it began, by way of its side.
    path(100f, TOP, 171f, TOP + 29f, 200f, TOP + 100f, 171f, TOP + 171f, 100f, TOP + 200f);
    assertEquals(false, calls.contains("asked"));
  }

  @Test
  public void aHeldPressASlideAndASecondFingerStayTheKeys()
  {
    touch(MotionEvent.ACTION_DOWN, 100f, TOP);
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
    touch(MotionEvent.ACTION_MOVE, 100f, TOP + 220f);
    touch(MotionEvent.ACTION_UP, 100f, TOP + 220f);
    assertEquals("held", false, calls.contains("asked"));

    calls.clear();
    path(300f, TOP, 300f, TOP + 60f, 300f, TOP + 220f);
    assertEquals("a slide", false, calls.contains("asked"));

    calls.clear();
    touch(MotionEvent.ACTION_DOWN, 100f, TOP);
    twoFingers(MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), TOP);
    twoFingers(MotionEvent.ACTION_MOVE, TOP + 220f);
    assertEquals("two fingers", false, calls.contains("asked"));
    touch(MotionEvent.ACTION_CANCEL, 100f, TOP);
  }

  /** The keyboard rises under a finger held still, which goes down over the keys but not on the screen. */
  @Test
  public void aTapWhileTheKeyboardRisesIsNoSwipe()
  {
    onScreen(MotionEvent.ACTION_DOWN, 900f, 900f - TOP);
    onScreen(MotionEvent.ACTION_MOVE, 900f, 900f - TOP - 100f);
    onScreen(MotionEvent.ACTION_MOVE, 900f, 900f - TOP - 220f);
    onScreen(MotionEvent.ACTION_UP, 900f, 900f - TOP - 220f);
    assertEquals(false, calls.contains("asked"));
  }

  @Test
  public void aHostThatRefusesLeavesTheKeyItsSwipe()
  {
    takes = false;
    path(100f, TOP, 100f, TOP + 90f, 100f, TOP + 200f);
    assertEquals("up:1", calls.get(calls.size() - 1));
  }

  /** A finger down at the first point, along the others, and up at the last. */
  private void path(float... xy)
  {
    touch(MotionEvent.ACTION_DOWN, xy[0], xy[1]);
    for (int i = 2; i < xy.length; i += 2)
      touch(MotionEvent.ACTION_MOVE, xy[i], xy[i + 1]);
    touch(MotionEvent.ACTION_UP, xy[xy.length - 2], xy[xy.length - 1]);
  }

  private void touch(int action, float x, float y)
  {
    MotionEvent event = MotionEvent.obtain(0L, 0L, action, x, y, 0);
    view.onTouch(view, event);
    event.recycle();
  }

  /** A finger at [screenY] on the screen, the keyboard's top at [viewTop]. */
  private void onScreen(int action, float screenY, float viewTop)
  {
    MotionEvent event = MotionEvent.obtain(0L, 0L, action, 100f, screenY, 0);
    event.offsetLocation(0f, -viewTop);
    view.onTouch(view, event);
    event.recycle();
  }

  /** The first finger at ([100], [y]) with a second resting on another key. */
  private void twoFingers(int action, float y)
  {
    MotionEvent.PointerProperties[] ids = new MotionEvent.PointerProperties[2];
    MotionEvent.PointerCoords[] at = new MotionEvent.PointerCoords[2];
    for (int i = 0; i < 2; i++)
    {
      ids[i] = new MotionEvent.PointerProperties();
      ids[i].id = i;
      at[i] = new MotionEvent.PointerCoords();
      at[i].x = i == 0 ? 100f : 300f;
      at[i].y = i == 0 ? y : TOP + ROW;
    }
    MotionEvent event = MotionEvent.obtain(0L, 0L, action, 2, ids, at, 0, 0, 1f, 1f, 0, 0, 0, 0);
    view.onTouch(view, event);
    event.recycle();
  }

  private final class Handler implements Config.IKeyEventHandler
  {
    @Override public void key_down(KeyValue value, boolean is_swipe) {}
    @Override public void key_up(KeyValue value, Pointers.Modifiers mods) { calls.add("up:" + value.getString()); }
    @Override public void mods_changed(Pointers.Modifiers mods) {}
    @Override public void suggestion_entered(String text) {}
  }
}
