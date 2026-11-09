package juloo.keyboard2;

import android.os.Handler;
import android.os.Looper;

/**
 * Tracks one finger holding the space bar toward the host's places dock. Local addition, see
 * UPSTREAM.md.
 *
 * <p>The press is an ordinary press until it has stayed still for {@link #FILL_START_MS}: then a
 * fill grows out of the touch point to both ends of the key, three ticks are reported on the way,
 * and when the keyboard's long-press timeout is reached the hold opens. Moving past the slop
 * before that, a second finger, or a release, ends the hold and the press carries on (or ends)
 * exactly as it would have without this class. Once open the finger is handed over: its moves and
 * its release are reported, and the keyboard no longer treats it as a key.
 *
 * <p>All times come from one handler on the main looper; {@link #fill} is a pure function of the
 * clock so the key can be drawn at any frame.
 */
final class SpaceHold
{
  /** How long the finger must rest before the fill starts. */
  static final long FILL_START_MS = 150L;

  /** Where in the fill the three ticks fall, as shares of its length. */
  static final float[] TICK_AT = {0f, 0.4f, 0.8f};

  interface Callbacks
  {
    /** One of the rising ticks, [step] 0 to 2. */
    void onFillTick(int step);

    /**
     * The hold is full. Returns whether the host took it up; when it did not the press stays an
     * ordinary one.
     */
    boolean onOpen();

    /** The handed-over finger moved or came up, in view coordinates. */
    void onHandoffMove(float x, float y);

    void onHandoffUp(float x, float y);

    void onHandoffCancel();
  }

  private enum State { IDLE, ARMED, HANDOFF }

  private final Callbacks _callbacks;
  private final Handler _handler = new Handler(Looper.getMainLooper());
  private State _state = State.IDLE;
  private int _pointerId = -1;
  private float _downX;
  private float _downY;
  private float _slop;
  private long _downAt;
  private long _fullMs;
  private boolean _reducedMotion;
  private final Runnable[] _tickRuns = new Runnable[TICK_AT.length];
  private final Runnable _openRun = this::open;

  SpaceHold(Callbacks callbacks)
  {
    _callbacks = callbacks;
    for (int i = 0; i < _tickRuns.length; i++)
    {
      final int step = i;
      _tickRuns[i] = () -> {
        android.util.Log.d("TLSPACE", android.os.SystemClock.uptimeMillis() + " tick" + step + " state=" + _state + " elapsed=" + (android.os.SystemClock.uptimeMillis() - _downAt) + " fill=" + fill(android.os.SystemClock.uptimeMillis()));
        if (_state == State.ARMED)
          _callbacks.onFillTick(step);
      };
    }
  }

  /**
   * Starts waiting on a press of the space bar. [fullMs] is when the hold opens, from [now];
   * [slopPx] how far the finger may drift.
   */
  void arm(int pointerId, float x, float y, long now, long fullMs, float slopPx,
      boolean reducedMotion)
  {
    cancel();
    android.util.Log.d("TLSPACE", android.os.SystemClock.uptimeMillis() + " arm pointer=" + pointerId + " x=" + x + " now=" + now + " fullMs=" + fullMs + " slop=" + slopPx + " reduced=" + reducedMotion);
    _state = State.ARMED;
    _pointerId = pointerId;
    _downX = x;
    _downY = y;
    _downAt = now;
    _slop = slopPx;
    _reducedMotion = reducedMotion;
    // A timeout shorter than the rest before the fill leaves the fill nothing to grow in.
    long start = Math.min(FILL_START_MS, Math.max(1L, fullMs / 4));
    _fullMs = Math.max(fullMs, start + 1);
    for (int i = 0; i < _tickRuns.length; i++)
      _handler.postDelayed(_tickRuns[i], start + Math.round((_fullMs - start) * TICK_AT[i]));
    _handler.postDelayed(_openRun, _fullMs);
  }

  boolean isArmed()
  {
    return _state == State.ARMED;
  }

  boolean isHandoff()
  {
    return _state == State.HANDOFF;
  }

  int pointerId()
  {
    return _pointerId;
  }

  float downX()
  {
    return _downX;
  }

  /** Whether the frame at [now] has anything to draw or to wait for. */
  boolean isFilling(long now)
  {
    return _state == State.ARMED && now - _downAt >= Math.min(FILL_START_MS, _fullMs / 4);
  }

  /**
   * How full the fill is at [now], 0 to 1: nothing before it starts, then growing evenly to the
   * moment the hold opens; with reduced motion it is full from the moment it starts.
   */
  float fill(long now)
  {
    if (_state != State.ARMED)
      return 0f;
    long start = Math.min(FILL_START_MS, Math.max(1L, _fullMs / 4));
    long into = now - _downAt - start;
    if (into < 0)
      return 0f;
    if (_reducedMotion)
      return 1f;
    return Math.min(1f, into / (float) Math.max(1L, _fullMs - start));
  }

  /** The fill's progress as drawn: [fill] eased out, so the band opens quickly and settles. */
  static float eased(float fill)
  {
    float rest = 1f - Math.max(0f, Math.min(1f, fill));
    return 1f - rest * rest * rest;
  }

  /**
   * Where the band stands on a key spanning [keyLeft] to [keyRight] for a finger down at [downX]
   * and a linear [fill]: written to [out] as {left, right}. It grows from the finger and meets
   * both ends together when the fill is full.
   */
  static void band(float downX, float keyLeft, float keyRight, float fill, float[] out)
  {
    float origin = Math.max(keyLeft, Math.min(keyRight, downX));
    float e = eased(fill);
    out[0] = origin - e * (origin - keyLeft);
    out[1] = origin + e * (keyRight - origin);
  }

  /**
   * A finger moved. While armed, drifting past the slop ends the hold; once handed over the move
   * is reported. Returns whether the move belongs to the handed-over finger.
   */
  boolean onMove(int pointerId, float x, float y)
  {
    if (pointerId != _pointerId)
      return false;
    if (_state == State.ARMED)
    {
      float dx = x - _downX;
      float dy = y - _downY;
      if (dx * dx + dy * dy > _slop * _slop)
      {
        android.util.Log.d("TLSPACE", android.os.SystemClock.uptimeMillis() + " cancel reason=slop dx=" + dx + " dy=" + dy + " elapsed=" + (android.os.SystemClock.uptimeMillis() - _downAt));
        cancel();
      }
      return false;
    }
    if (_state == State.HANDOFF)
    {
      _callbacks.onHandoffMove(x, y);
      return true;
    }
    return false;
  }

  /**
   * A finger came up. Returns whether it was the handed-over one, which the keyboard then does
   * not treat as a key release.
   */
  boolean onUp(int pointerId, float x, float y)
  {
    if (pointerId != _pointerId)
      return false;
    if (_state == State.ARMED)
    {
      android.util.Log.d("TLSPACE", android.os.SystemClock.uptimeMillis() + " cancel reason=up elapsed=" + (android.os.SystemClock.uptimeMillis() - _downAt));
      cancel();
      return false;
    }
    if (_state == State.HANDOFF)
    {
      _state = State.IDLE;
      _pointerId = -1;
      _callbacks.onHandoffUp(x, y);
      return true;
    }
    return false;
  }

  /** The touch stream was taken away, or another finger joined: the hold is over. */
  void cancel()
  {
    android.util.Log.d("TLSPACE", android.os.SystemClock.uptimeMillis() + " cancel() state=" + _state + " elapsed=" + (android.os.SystemClock.uptimeMillis() - _downAt));
    _handler.removeCallbacks(_openRun);
    for (Runnable r : _tickRuns)
      _handler.removeCallbacks(r);
    State was = _state;
    _state = State.IDLE;
    int id = _pointerId;
    _pointerId = -1;
    if (was == State.HANDOFF && id >= 0)
      _callbacks.onHandoffCancel();
  }

  private void open()
  {
    android.util.Log.d("TLSPACE", android.os.SystemClock.uptimeMillis() + " open timer state=" + _state + " elapsed=" + (android.os.SystemClock.uptimeMillis() - _downAt));
    if (_state != State.ARMED)
      return;
    for (Runnable r : _tickRuns)
      _handler.removeCallbacks(r);
    // The host decides while the state is still ARMED, so a host that refuses leaves an
    // ordinary press that this class no longer watches.
    boolean accepted = _callbacks.onOpen();
    android.util.Log.d("TLSPACE", android.os.SystemClock.uptimeMillis() + " open accepted=" + accepted);
    if (accepted)
      _state = State.HANDOFF;
    else
    {
      _state = State.IDLE;
      _pointerId = -1;
    }
  }
}
