package juloo.keyboard2;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/** The colours a user picked for single keys, as they are drawn. */
@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 28)
public class Keyboard2ViewOverrideTest
{
  private static final int YELLOW = 0xFFFFE08A;
  private static final int LETTER = 0xFFF0F0F0;
  private static final int ENTER_LETTER = 0xFF101010;

  /** A yellow letter reads on a dark key, not on the light Enter: there Enter keeps its own. */
  @Test
  public void onOtherCapsALetterIsKeptWhereItReads() throws Exception
  {
    Map<String, Keyboard2View.KeyColorOverride> yellow = new HashMap<>();
    yellow.put("0:0", new Keyboard2View.KeyColorOverride(null, YELLOW, null, null, null));
    yellow.put("0:1", new Keyboard2View.KeyColorOverride(null, YELLOW, null, null, null));
    Keyboard2View view = view();
    int enters = drawnLetters(view).get(1);

    view.setKeyColorOverrides(yellow, true);
    assertEquals(Arrays.asList(YELLOW, enters), drawnLetters(view));

    view.setKeyColorOverrides(yellow);
    assertEquals("on the caps they were picked for", Arrays.asList(YELLOW, YELLOW), drawnLetters(view));
  }

  private static Keyboard2View view() throws Exception
  {
    Context context = RuntimeEnvironment.getApplication();
    Config.Builder builder = new Config.Builder(context.getResources(), new NoKeys());
    builder.hapticEnabled = false;
    int dark = 0xFF202020;
    Theme.Palette palette = new Theme.Palette(Color.BLACK, dark, 0xFFE0D0FF, dark, Color.GRAY, LETTER, LETTER,
        Color.CYAN, Color.WHITE, Color.GREEN, Color.GRAY, false, 0f, 0f, 1f, 0.25f, 0.5f,
        ENTER_LETTER, ENTER_LETTER, null);
    Keyboard2View view = new Keyboard2View(context, builder.build(), palette);
    view.setKeyboard(KeyboardData.load_string_exn(
        "<keyboard bottom_row='false'><row><key c='a'/><key c='enter'/></row></keyboard>"));
    view.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.AT_MOST));
    view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
    return view;
  }

  private static List<Integer> drawnLetters(Keyboard2View view)
  {
    List<Integer> inks = new ArrayList<>();
    view.draw(new Canvas(Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888))
    {
      @Override
      public void drawText(String text, float x, float y, Paint paint)
      {
        inks.add(paint.getColor());
      }
    });
    return inks;
  }

  private static final class NoKeys implements Config.IKeyEventHandler
  {
    @Override public void key_down(KeyValue value, boolean is_swipe) {}
    @Override public void key_up(KeyValue value, Pointers.Modifiers mods) {}
    @Override public void mods_changed(Pointers.Modifiers mods) {}
    @Override public void suggestion_entered(String text) {}
  }
}
