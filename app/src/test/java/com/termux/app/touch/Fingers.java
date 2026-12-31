package com.termux.app.touch;

import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;

import java.util.Map;
import java.util.TreeMap;

/** Several fingers on a view, each down, moved and lifted on its own, as Android hands them over. */
public final class Fingers {

    @NonNull private final View mView;
    @NonNull private final TreeMap<Integer, float[]> mDown = new TreeMap<>();
    private long mSince;
    private long mAt;

    public Fingers(@NonNull View view) {
        mView = view;
    }

    @NonNull public Fingers down(int id, float x, float y) {
        if (mDown.isEmpty()) mSince = mAt = SystemClock.uptimeMillis();
        mDown.put(id, new float[] {x, y});
        return send(mDown.size() == 1 ? MotionEvent.ACTION_DOWN : MotionEvent.ACTION_POINTER_DOWN, id);
    }

    /** The finger is down already, from touches sent before these. */
    @NonNull public Fingers held(int id, float x, float y) {
        mSince = mAt = SystemClock.uptimeMillis();
        mDown.put(id, new float[] {x, y});
        return this;
    }

    @NonNull public Fingers move(int id, float x, float y) {
        mDown.put(id, new float[] {x, y});
        return send(MotionEvent.ACTION_MOVE, id);
    }

    @NonNull public Fingers up(int id) {
        send(mDown.size() == 1 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_POINTER_UP, id);
        mDown.remove(id);
        return this;
    }

    /** Android takes the whole touch away. */
    @NonNull public Fingers cancel() {
        send(MotionEvent.ACTION_CANCEL, mDown.firstKey());
        mDown.clear();
        return this;
    }

    /** The finger is gone and its lift never came. */
    @NonNull public Fingers lose(int id) {
        mDown.remove(id);
        return this;
    }

    @NonNull private Fingers send(int action, int id) {
        int count = mDown.size();
        MotionEvent.PointerProperties[] who = new MotionEvent.PointerProperties[count];
        MotionEvent.PointerCoords[] where = new MotionEvent.PointerCoords[count];
        int index = 0;
        for (Map.Entry<Integer, float[]> finger : mDown.entrySet()) {
            who[index] = new MotionEvent.PointerProperties();
            who[index].id = finger.getKey();
            who[index].toolType = MotionEvent.TOOL_TYPE_FINGER;
            where[index] = new MotionEvent.PointerCoords();
            where[index].x = finger.getValue()[0];
            where[index].y = finger.getValue()[1];
            index++;
        }
        if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_POINTER_UP)
            action |= mDown.headMap(id).size() << MotionEvent.ACTION_POINTER_INDEX_SHIFT;
        MotionEvent event = MotionEvent.obtain(mSince, mAt += 16L, action, count, who, where, 0, 0, 1f, 1f, 0, 0,
            InputDevice.SOURCE_TOUCHSCREEN, 0);
        mView.dispatchTouchEvent(event);
        event.recycle();
        return this;
    }
}
