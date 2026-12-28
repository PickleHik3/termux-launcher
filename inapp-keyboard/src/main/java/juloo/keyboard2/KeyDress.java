package juloo.keyboard2;

import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Shader;

/**
 * How the host has the keys drawn in place of the theme's flat caps ([Keyboard2View.setKeyDress]).
 * The colours of the caps and their legends stay the palette's; this says how a cap is made.
 * Local addition, see UPSTREAM.md.
 */
public final class KeyDress
{
  public enum Cut
  {
    /** Push-buttons on a dark foot, sunk on it while down. */
    RAISED,
    /** No caps: fine lines between the keys and the rows, Enter outlined. */
    RULED,
    /** Flat cells with a line round each, Enter on a foot. */
    CELLS,
    /** See-through caps with light on their top edge, Enter in a gradient. */
    GLASS
  }

  public final Cut cut;
  /** The line between two keys, round a cell or along a cap's top; 0 for none. */
  public final int line;
  /** Enter's own: its outline, its foot, or the far end of its gradient. */
  public final int accent;
  /** How much of its colour a cap that is neither Enter nor down keeps. */
  public final float solid;
  /** The most a cap's corners are rounded, dp; the theme's own radius under that. */
  public final float cornerDp;
  /** The recess the keys stand in, 0 for none; the shade along its top and the light along its foot, 0 for neither. */
  public final int well;
  public final int wellShade;
  public final int wellLip;
  /** The gradient of Enter's cap over a unit square; made for the fill it starts from. */
  private LinearGradient _light;
  private int _lightFrom;

  public KeyDress(Cut cut, int line, int accent, float solid, float cornerDp, int well, int wellShade,
      int wellLip)
  {
    this.cut = cut;
    this.line = line;
    this.accent = accent;
    this.solid = solid;
    this.cornerDp = cornerDp;
    this.well = well;
    this.wellShade = wellShade;
    this.wellLip = wellLip;
  }

  /** The light along a cap's top edge, gone a unit below it. */
  private LinearGradient _edge;

  Shader edge()
  {
    if (_edge == null)
      _edge = new LinearGradient(0f, 0f, 0f, 1f, line, line & 0x00FFFFFF, Shader.TileMode.CLAMP);
    return _edge;
  }

  Shader light(int from)
  {
    if (_light == null || _lightFrom != from)
    {
      _lightFrom = from;
      _light = new LinearGradient(0f, 0f, 1f, 1f, from | 0xFF000000, accent | 0xFF000000,
          Shader.TileMode.CLAMP);
    }
    return _light;
  }

  /** A cap's fill as this dress lays it. */
  int laid(int fill)
  {
    return Color.argb(Math.round(Color.alpha(fill) * solid), Color.red(fill), Color.green(fill),
        Color.blue(fill));
  }

  @Override
  public boolean equals(Object other)
  {
    if (!(other instanceof KeyDress))
      return false;
    KeyDress that = (KeyDress)other;
    return cut == that.cut && line == that.line && accent == that.accent && solid == that.solid
        && cornerDp == that.cornerDp && well == that.well && wellShade == that.wellShade
        && wellLip == that.wellLip;
  }

  @Override
  public int hashCode()
  {
    return cut.hashCode() + 31 * (line + 31 * (accent + 31 * well));
  }
}
