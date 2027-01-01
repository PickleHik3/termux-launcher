package com.termux.x11;

import android.annotation.SuppressLint;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Point;
import android.graphics.PointF;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.opengl.GLES20;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.text.Editable;
import android.text.InputType;
import android.util.AttributeSet;
import android.util.Log;
import android.util.Rational;
import android.view.KeyEvent;
import android.view.Display;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.WindowInsets;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.CursorAnchorInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.SurroundingText;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.math.MathUtils;

import com.termux.x11.input.InputStub;
import com.termux.x11.utils.SamsungDexUtils;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.regex.PatternSyntaxException;

import static java.nio.charset.StandardCharsets.UTF_8;

import dalvik.annotation.optimization.CriticalNative;
import dalvik.annotation.optimization.FastNative;

@Keep @SuppressLint("WrongConstant")
@SuppressWarnings("deprecation")
public class LorieView extends SurfaceView implements InputStub {
    private float rendererZoom = 100f;
    private static final Rect NO_INSETS = new Rect();

    public interface Callback {
        void inputTransformChanged(int screenWidth, int screenHeight, Matrix inputTransform);
    }

    private ClipboardManager clipboard;
    /**
     * The newest Android clip X has been told about, by its clipboard timestamp. It starts at
     * zero, not at the view's creation, so a clip copied before the display window existed —
     * a URL copied in the terminal, then the display started for the browser — is announced
     * when the view is armed and when the paste key refreshes. Upstream starts it at "now",
     * which made every clip older than the view unpasteable into X (2026-10-29).
     */
    private long lastClipboardTimestamp = 0;
    private long mNativeContext;
    private boolean zeroContextWarned = false;
    /** What the native side was last told, kept so a new context can be told again. */
    private boolean stylusEnabled = false;
    private int lockKeysState = 0;
    private boolean clipboardSyncEnabled = false;
    private boolean hardwareKbdScancodesWorkaround = false;
    private final InputMethodManager mIMM = (InputMethodManager)getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
    /**
     * The host. Not final and nullable, unlike upstream's: the launcher inflates this view as a
     * page of the pane wall, which can happen before a host exists and can outlive one, and a
     * null dereference here would be the home screen falling over. See UPSTREAM.md.
     */
    @Nullable LorieHost activity = LorieHost.findActivity(getContext());
    private Callback mCallback;
    private final Point p = new Point();
    private final Rect contentInsets = new Rect();
    private final Rect availableRect = new Rect();
    private final Rect viewport = new Rect();
    private final Rect inputViewport = new Rect();
    private int obscuredBottom = 0;
    private final Matrix inputTransform = new Matrix();
    private float inputSourceLeft = 0.f, inputSourceTop = 0.f;
    private float inputSourceWidth = 0.f, inputSourceHeight = 0.f;
    private boolean dimensionsFrozen = false;
    /** Only a window change unlike the last one sent reaches the server; see UPSTREAM.md. */
    private final WindowChangeGate windowChangeGate = new WindowChangeGate();
    boolean commitedText = false;
    private final InputConnection mConnection = new BaseInputConnection(this, false) {
        private CharSequence currentComposingText = null;

        // We can not inspect X windows and get currently edited text
        // or even check if currently focused element in window is editable.
        @Override public Editable getEditable() {
            return null;
        }
        // Keeps track of nested begin/end batch edit to ensure this connection always has a
        // balanced impact on its associated TextView.
        // A negative value means that this connection has been finished by the InputMethodManager.
        private int mBatchEditNesting = 0;
        @Override
        public boolean beginBatchEdit() {
            synchronized (this) {
                if (mBatchEditNesting >= 0) {
                    mBatchEditNesting++;
                    if (mBatchEditNesting == 1) {
                        resetCursorPosition = false;
                        requestedPos = -1;
                    }
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean endBatchEdit() {
            synchronized (this) {
                if (mBatchEditNesting > 0) {
                    // When the connection is reset by the InputMethodManager and reportFinish
                    // is called, some endBatchEdit calls may still be asynchronously received from the
                    // IME. Do not take these into account, thus ensuring that this IC's final
                    // contribution to mTextView's nested batch edit count is zero.
                    mBatchEditNesting--;
                    if (mBatchEditNesting == 0) {
                        sendCursorPosition();
                        requestedPos = -1;
                    }
                    return mBatchEditNesting > 0;
                }
            }
            return false;
        }

        // Needed to trace current fake cursor position.
        int currentPos = 1, requestedPos;
        boolean resetCursorPosition;
        void sendCursorPosition() {
            if (resetCursorPosition) {
                mIMM.updateSelection(LorieView.this, -1, -1, -1, -1);
                currentPos = 1;
            }
            mIMM.updateSelection(LorieView.this, currentPos, currentPos, -1, -1);
        }

        // Needed to send arrow keys with IME's cursor control feature
        // Also gboard's word suggestions behave weird if there is no whitespace before cursor
        // and it always tries to remove whitespace after word so we put there ASCII letter.
        // Gboard stops suggesting words if it sees period after cursor.
        // Also in the case of whitespace it tries to remove it with `deleteSurroundingText`
        // so we can not use it here.
        @Override public CharSequence getTextBeforeCursor(int length, int flags) { return " "; }
        @Override public CharSequence getTextAfterCursor(int length, int flags) { return " "; }
        @Override public boolean setComposingRegion(int start, int end) { return true; }

        @Override
        public SurroundingText getSurroundingText(int beforeLength, int afterLength, int flags) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                return new SurroundingText(beforeLength == 0 || afterLength == 0 ? " " : "  ", 1, 1, -1);
            else
                return null;
        }

        void sendKey(int k) {
            // A launcher layer open over the display types first, as over a terminal.
            if (activity != null && activity.offerKeyToLauncher(k)) return;
            LorieView.this.sendKeyEvent(0, k, true);
            LorieView.this.sendKeyEvent(0, k, false);
        }

        @Override public boolean deleteSurroundingText(int beforeLength, int afterLength) {
            if (requestedPos != -1 && requestedPos > currentPos && beforeLength > 0) {
                // sometimes gboard sees following whitespace and wants to remove it.
                // but we do not want to send backspace key events
                // because the whitespace is fake, it is required for cursor control
                requestedPos -= beforeLength;
                return true;
            }

            if (beforeLength == 1 && mBatchEditNesting > 0) {
                // in the case if this code was called between beginBatchEdit and endBatchEdit
                // most likely it was triggered by backspace key.
                // In the case of physical backspace we should cancel pending physical release
                keyReleaseHandler.removeMessages(KeyEvent.KEYCODE_DEL);
            }

            for (int i=0; i<beforeLength; i++)
                sendKey(KeyEvent.KEYCODE_DEL);
            for (int i=0; i<afterLength; i++)
                sendKey(KeyEvent.KEYCODE_FORWARD_DEL);

            currentPos -= beforeLength;
            if (currentPos <= 1)
                resetCursorPosition = true;

            return true;
        }

        /**
         * X server itself does not provide any way to compose text.
         * But we can simply send text we want and erase it in the case if user does not need it.
         *
         * @noinspection SameReturnValue*/
        /** Text for X, less whatever a launcher layer open over the display takes. */
        void sendText(CharSequence text) {
            String rest = activity == null ? text.toString() : activity.textLeftForX(text.toString());
            if (!rest.isEmpty()) sendTextEvent(rest.getBytes(UTF_8));
        }

        boolean replaceText(CharSequence newText, boolean reuse) {
            int oldLen = currentComposingText != null ? currentComposingText.length() : 0;
            int newLen = newText != null ? newText.length() : 0;
            if (oldLen > 0 && newLen > 0 && (currentComposingText.toString().startsWith(newText.toString())
                    || newText.toString().startsWith(currentComposingText.toString()))) {
                for (int i=0; i < oldLen - newLen; i++)
                    sendKey(KeyEvent.KEYCODE_DEL);
                for (int i=oldLen; i<newLen; i++)
                    sendText(String.valueOf(newText.charAt(i)));
            } else {
                for (int i = 0; i < oldLen; i++)
                    sendKey(KeyEvent.KEYCODE_DEL);
                if (newText != null)
                    sendText(newText);
            }

            currentComposingText = reuse ? newText : null;

            // Upstream unsets its own additional-keys bar's sticky modifiers here. The launcher
            // types into X through its own keyboard, so there is no second bar to unset.
            commitedText = true;
            return true;
        }

        public boolean setSelection(int start, int end) {
            // Samsung keyboard moves cursor by sending DPAD directional key events.
            // Gboard invokes `setSelection`. We should handle both ways.
            if (mBatchEditNesting == 0) { // outside of batchedit so most likely cursor control
                if (start == end) {
                    if (start < 1)
                        sendKey(KeyEvent.KEYCODE_DPAD_LEFT);
                    else if (start > 1)
                        sendKey(KeyEvent.KEYCODE_DPAD_RIGHT);
                }

                mIMM.updateSelection(LorieView.this, -1, -1, -1, -1);
                mIMM.updateSelection(LorieView.this, 1, 1, -1, -1);
                currentPos = 1;
            } else if (mBatchEditNesting > 0){
                // Most likely gboard following whitespace and wants to remove it
                if (start == end && start > currentPos)
                    requestedPos = start;
            }
            return true;
        }

        @Override public boolean setComposingText(CharSequence text, int newCursorPosition) {
            return replaceText(text, true);
        }

        @Override
        public boolean commitText(CharSequence text, int newPos) {
            if (newPos > 0)
                currentPos = Math.max(1, newPos - 1 + currentPos + text.length());
            else
                resetCursorPosition = true;
            if (mBatchEditNesting == 0)
                // beginBatchEdit was not called so it will not be reported otherwise
                sendCursorPosition();

            return replaceText(text, false);
        }

        @Override
        public boolean finishComposingText() {
            // We do not implement real composing, so no need to finish it.
            currentComposingText = null;
            return true;
        }

        @Override
        public boolean sendKeyEvent(KeyEvent event) {
            return LorieView.this.dispatchKeyEvent(event);
        }

        @Override
        public boolean requestCursorUpdates(int cursorUpdateMode) {
            mIMM.updateCursorAnchorInfo(LorieView.this, new CursorAnchorInfo.Builder()
                    .setComposingText(-1, null)
                    .setSelectionRange(currentPos, currentPos)
                    .build());
            return true;
        }

        @Override
        public boolean requestCursorUpdates(int cursorUpdateMode, int cursorUpdateFilter) {
            return requestCursorUpdates(cursorUpdateMode);
        }
    };
    private final SurfaceHolder.Callback mSurfaceCallback = new SurfaceHolder.Callback() {
        @Override public void surfaceCreated(@NonNull SurfaceHolder holder) {}

        @Override public void surfaceChanged(@NonNull SurfaceHolder holder, int f, int width, int height) {
            if (live("surfaceChanged"))
                LorieView.this.surfaceChanged(mNativeContext, holder.getSurface());
            width = getMeasuredWidth();
            height = getMeasuredHeight();

            Log.d("SurfaceChangedListener", "Surface was changed: " + width + "x" + height);
            updateViewport();
        }

        @Override public void surfaceDestroyed(@NonNull SurfaceHolder holder) {
            if (live("surfaceDestroyed"))
                LorieView.this.surfaceChanged(mNativeContext, null);
        }
    };

    public LorieView(Context context, AttributeSet attrs) { super(context, attrs); }

    {
        getHolder().addCallback(mSurfaceCallback);
        // The application's: Android keeps hold of a manager listened to after the listener is gone,
        // and an activity's own manager keeps the activity.
        clipboard = (ClipboardManager) getContext().getApplicationContext()
            .getSystemService(Context.CLIPBOARD_SERVICE);

        setFocusable(true);
        setFocusableInTouchMode(true);

        setBackground(new ColorDrawable(Color.TRANSPARENT) {
            public boolean isStateful() {
                return true;
            }
            public boolean hasFocusStateSpecified() {
                return true;
            }
        });
    }

    /**
     * The context lives exactly while the view is in a window. Upstream makes it with the view, but
     * only a detach releases it, so a view whose activity was relaunched before its window came kept
     * its renderer thread and the activity for good. The launcher also reuses one view across windows
     * (a closed Display tile parks it, the wall hands it to a tile). The new context holds
     * no connection, no size and no preferences: the controller connects it, and a surface the
     * holder already has is handed over here rather than waiting for a callback that may have run.
     */
    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!NativeContextState.needsNewContext(mNativeContext))
            return;
        mNativeContext = nativeInit();
        zeroContextWarned = false;
        // The new context has heard no size.
        windowChangeGate.forget();
        replayNativeState();
        Surface surface = getHolder().getSurface();
        if (surface != null && surface.isValid()) {
            surfaceChanged(mNativeContext, surface);
            updateViewport();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        // A captured mouse gets no cancel, and the context below is the last that can say its button came up.
        if (activity != null && activity.mInputHandler != null)
            activity.mInputHandler.letGo();
        super.onDetachedFromWindow();
        // The page can go without anyone telling us; a listener left on the clipboard manager
        // would outlive the native context it announces into.
        setClipboardSyncActive(false);
        if (mNativeContext != 0)
            nativeDestroy(mNativeContext);
        mNativeContext = 0;
    }

    /**
     * True when a call into native reaches a live context. A zero context drops the call, so it
     * is said once per detach instead of going silently nowhere.
     */
    private boolean live(String what) {
        if (NativeContextState.canTakeConnection(mNativeContext))
            return true;
        if (!zeroContextWarned) {
            zeroContextWarned = true;
            Log.w("LorieView", what + " dropped: the view has no native context (not attached)");
        }
        return false;
    }

    /**
     * Tells a new native context what the old one had been told. Only values that differ from a
     * fresh context's are sent, so a view that was never zoomed, stylus-enabled or lock-keyed
     * makes no extra calls. Run on attach, and again once connected, because the native side may
     * hold these only for a connected client. What is not replayed needs none: the viewport and
     * its hidden bottom are recomputed by {@link #updateViewport()}, the filtering and clipboard
     * flags by {@link #reloadPreferences}, and a pinch's zoom anchor is a gesture's own and starts
     * cleared in a new context, as it is when a pinch ends.
     */
    private void replayNativeState() {
        if (mNativeContext == 0)
            return;
        // A frozen (floating) window shows 100 whatever the zoom is, as onPictureInPictureModeChanged does.
        int zoom = dimensionsFrozen ? 100 : Math.round(rendererZoom);
        if (zoom != 100)
            setRendererZoom(mNativeContext, zoom);
        if (stylusEnabled)
            requestStylusEnabled(mNativeContext, true);
        if (lockKeysState != 0)
            sendLockKeysState(mNativeContext, lockKeysState);
    }

    /** True when the view can take a connection now: it is attached and holds a native context. */
    public boolean canTakeConnection() {
        return NativeContextState.canTakeConnection(mNativeContext);
    }

    public void setCallback(Callback callback) {
        mCallback = callback;
        triggerCallback();
    }

    public void triggerCallback() {
        takeFocus();
        updateViewport();
    }

    /**
     * The view's own grab for the focus. The launcher can have something typed into open over the
     * display — a layer, a text field — and the focus is then not ours to take back.
     */
    private void takeFocus() {
        if (activity == null || activity.mayTakeFocus()) requestFocus();
    }

    /** Shows or hides the soft keyboard for this view, the same way focusing an editable field would. */
    public void setKeyboardVisible(boolean visible) {
        if (visible) {
            requestFocus();
            mIMM.showSoftInput(this, 0);
        } else
            mIMM.hideSoftInputFromWindow(getWindowToken(), 0);
    }

    public void toggleKeyboardVisible() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsets insets = getRootWindowInsets();
            setKeyboardVisible(insets == null || !insets.isVisible(WindowInsets.Type.ime()));
        } else {
            requestFocus();
            mIMM.toggleSoftInput(InputMethodManager.SHOW_FORCED, 0);
        }
    }

    void getDimensionsFromSettings(int width, int height) {
        Prefs prefs = LorieHost.getPrefs();
        int w = width;
        int h = height;
        switch(prefs.displayResolutionMode.get()) {
            case "scaled": {
                int scale = prefs.displayScale.get();
                w = width * 100 / scale;
                h = height * 100 / scale;
                break;
            }
            case "exact": {
                String[] resolution = prefs.displayResolutionExact.get().split("x");
                w = Integer.parseInt(resolution[0]);
                h = Integer.parseInt(resolution[1]);
                break;
            }
            case "custom": {
                try {
                    String[] resolution = prefs.displayResolutionCustom.get().split("x");
                    w = Integer.parseInt(resolution[0]);
                    h = Integer.parseInt(resolution[1]);
                    if (w <= 0 || h <= 0)
                        throw new NumberFormatException();
                } catch (NumberFormatException | PatternSyntaxException ignored) {
                    w = 1280;
                    h = 1024;
                }
                break;
            }
        }

        if (prefs.adjustResolution.get() && ((width < height && w > h) || (width > height && w < h)))
            setCvtDimensions(h, w);
        else
            setCvtDimensions(w, h);
    }

    // The X screen ends up slightly smaller than requested, libxcvt rounds the mode width down.
    private void setCvtDimensions(int width, int height) {
        int granularity = 8; // horizontal granularity of a cvt mode
        int rounded = Math.max(granularity, width - width % granularity);
        // 1366 is not a multiple of it, and libxcvt makes an exception for exactly this size.
        p.set(rounded == 1360 && height == 768 ? 1366 : rounded, height);
    }

    private Matrix getInputTransform() {
        inputTransform.reset();
        inputTransform.postTranslate(-inputViewport.left, -inputViewport.top);
        inputTransform.postScale(inputSourceWidth / (float) inputViewport.width(), inputSourceHeight / (float) inputViewport.height());
        inputTransform.postTranslate(inputSourceLeft, inputSourceTop);
        return new Matrix(inputTransform);
    }

    private void updateInputTransform() {
        if (mCallback != null)
            mCallback.inputTransformChanged(p.x, p.y, getInputTransform());
    }

    private void sendWindowChange() {
        String name;
        int framerate = (int) (getDisplay() != null ? getDisplay().getRefreshRate() : 30);

        if (getDisplay() == null || getDisplay().getDisplayId() == Display.DEFAULT_DISPLAY)
            name = "builtin";
        else if (SamsungDexUtils.checkDeXEnabled(activity))
            name = "dex";
        else
            name = "external";

        if (!windowChangeGate.shouldSend(p.x, p.y, framerate, name))
            return;
        if (live("sendWindowChange"))
            sendWindowChange(mNativeContext, p.x, p.y, framerate, name);
    }

    @Keep
    @SuppressWarnings("unused")
    private void setRendererViewport(int viewportLeft, int viewportTop, int viewportWidth, int viewportHeight,
                                            float sourceLeft, float sourceTop, float sourceWidth, float sourceHeight) {
        LorieHost.handler.post(() -> {
            inputViewport.set(viewportLeft, viewportTop, viewportLeft + viewportWidth, viewportTop + viewportHeight);
            inputSourceLeft = sourceLeft;
            inputSourceTop = sourceTop;
            inputSourceWidth = sourceWidth;
            inputSourceHeight = sourceHeight;
            updateInputTransform();
        });
    }

    /** Keeps the X screen size while the window is floating, the picture is scaled instead. */
    public void freezeDimensions(boolean freeze) {
        if (dimensionsFrozen == freeze || (freeze && (p.x == 0 || p.y == 0)))
            return;

        dimensionsFrozen = freeze;
        if (!freeze)
            requestLayout(); // measuring is what reapplies the dimensions, and the window may still be resizing
    }

    /** Aspect ratio of the X screen, null if its size is not known yet. */
    public Rational getScreenAspectRatio() {
        return p.x == 0 || p.y == 0 ? null : new Rational(p.x, p.y);
    }

    /** Height of the picture the soft keyboard covers instead of the picture being shrunk for it. */
    public void setObscuredBottom(int height) {
        if (obscuredBottom == height)
            return;

        obscuredBottom = height;
        updateViewport();
    }

    /** Drawable area, in this view's own local coordinates, with insets already excluded. */
    public Rect getAvailableRect() {
        return new Rect(availableRect);
    }

    public void setContentInsets(int left, int top, int right, int bottom) {
        if (contentInsets.left == left && contentInsets.top == top && contentInsets.right == right && contentInsets.bottom == bottom)
            return;

        contentInsets.set(left, top, right, bottom);
        updateViewport();
    }

    private void updateViewport() {
        Prefs prefs = LorieHost.getPrefs();

        int surfaceW = getMeasuredWidth(), surfaceH = getMeasuredHeight();
        // Views the insets reserve room for are hidden while the dimensions are frozen.
        Rect insets = dimensionsFrozen ? NO_INSETS : contentInsets;
        int availableLeft = insets.left, availableTop = insets.top;
        int availableW = Math.max(0, surfaceW - insets.left - insets.right);
        int availableH = Math.max(0, surfaceH - insets.top - insets.bottom);

        availableRect.set(availableLeft, availableTop, availableLeft + availableW, availableTop + availableH);

        if (availableW == 0 || availableH == 0)
            return;

        if (!dimensionsFrozen)
            getDimensionsFromSettings(availableW, availableH);

        int drawW = availableW;
        int drawH = availableH;

        // A floating window is given the aspect ratio of the picture, stretching it there is pointless.
        if (dimensionsFrozen || !prefs.displayStretch.get()) {
            if (drawW > drawH * p.x / p.y)
                drawW = drawH * p.x / p.y;
            else
                drawH = drawW * p.y / p.x;
        }

        // The picture keeps its size when the soft keyboard covers the bottom, it is just centered
        // in what is left visible, and only what still does not fit there is left to be scrolled.
        int visibleH = Math.max(0, availableH - obscuredBottom);
        int left = availableLeft + (availableW - drawW) / 2;
        int top = availableTop + Math.max(0, (visibleH - drawH) / 2);

        viewport.set(left, top, left + drawW, top + drawH);
        int hiddenBottom = Math.max(0, viewport.bottom - (availableTop + visibleH));
        if ((rendererZoom == 100 && hiddenBottom == 0) || inputSourceWidth == 0.f || inputSourceHeight == 0.f) {
            inputViewport.set(viewport);
            inputSourceLeft = inputSourceTop = 0.f;
            inputSourceWidth = p.x;
            inputSourceHeight = p.y;
        }
        if (live("setViewport"))
            setViewport(mNativeContext, viewport.left, viewport.top, viewport.width(), viewport.height(), p.x, p.y, hiddenBottom);

        updateInputTransform();
        if (!dimensionsFrozen)
            sendWindowChange();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        updateViewport();
    }

    @Override
    public void sendMouseWheelEvent(float deltaX, float deltaY) {
        sendMouseEvent(deltaX, deltaY, BUTTON_SCROLL, false, true);
    }

    static final Set<Integer> imeBuggyKeys = Set.of(
            KeyEvent.KEYCODE_DEL,
            KeyEvent.KEYCODE_CTRL_LEFT,
            KeyEvent.KEYCODE_CTRL_RIGHT,
            KeyEvent.KEYCODE_SHIFT_LEFT,
            KeyEvent.KEYCODE_SHIFT_RIGHT
    );

    Handler keyReleaseHandler = new Handler(Looper.getMainLooper()) {
        @Override public void handleMessage(Message msg) {
            if (msg.what != 0)
                sendKeyEvent(0, msg.what, false);
        }
    };

    @Override
    public boolean dispatchKeyEventPreIme(KeyEvent event) {
        if (imeBuggyKeys.contains(event.getKeyCode())) {
            // IME does not handle/send events for some keys correctly correctly.
            // So we should send key release manually in the case if IME will not send it...
            // I.e. in the case of CTRL+Backspace IME does not send Backspace release event.
            int action = event.getAction();
            if (action == KeyEvent.ACTION_UP)
                keyReleaseHandler.sendEmptyMessageDelayed(event.getKeyCode(), 50);
        }

        if (hardwareKbdScancodesWorkaround)
            return false;

        return activity != null && activity.handleKey(event);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (imeBuggyKeys.contains(event.getKeyCode())) {
            // remove messages we posted in dispatchKeyEventPreIme
            int action = event.getAction();
            if (action == KeyEvent.ACTION_UP)
                keyReleaseHandler.removeMessages(event.getKeyCode());
        }

        return super.dispatchKeyEvent(event);
    }

    ClipboardManager.OnPrimaryClipChangedListener clipboardListener = this::handleClipboardChange;

    /**
     * Whether this view is listening for Android clipboard changes. The page owns this, not
     * window focus: the launcher's display is a page of the pane wall, which is attached with
     * {@code requestFocus()} and never changes window focus, so upstream's registration in
     * {@link #onWindowFocusChanged} never ran. See UPSTREAM.md.
     */
    private boolean clipboardSyncActive = false;

    /**
     * Start or stop announcing Android clipboard changes to X. Arming also checks the clipboard
     * once, so text copied while the display was off screen is offered to X the moment the page
     * settles. Idempotent — the listener can never be registered twice.
     */
    public void setClipboardSyncActive(boolean active) {
        if (clipboardSyncActive == active)
            return;
        clipboardSyncActive = active;
        if (active) {
            clipboard.addPrimaryClipChangedListener(clipboardListener);
            checkForClipboardChange();
        } else
            clipboard.removePrimaryClipChangedListener(clipboardListener);
    }

    public void reloadPreferences(Prefs p) {
        String filtering = p.displayFilteringMode.get();
        if (live("reloadPreferences"))
            setFiltering(mNativeContext, "nearest".equals(filtering) ? GLES20.GL_NEAREST : GLES20.GL_LINEAR);
        hardwareKbdScancodesWorkaround = p.hardwareKbdScancodesWorkaround.get();
        clipboardSyncEnabled = p.clipboardEnable.get();
        if (live("reloadPreferences"))
            setClipboardSyncEnabled(mNativeContext, clipboardSyncEnabled, clipboardSyncEnabled);
        if (activity != null && activity.mInputHandler != null)
            activity.mInputHandler.refreshInputDevices();
    }

    // It is used in native code
    void setClipboardText(String text) {
        clipboard.setPrimaryClip(ClipData.newPlainText("X11 clipboard", text));

        // Android does not send PrimaryClipChanged event to the window which posted event
        // But in the case we are owning focus and clipboard is unchanged it will be replaced by the same value on X server side.
        // Not cool in the case if user installed some clipboard manager, clipboard content will be doubled.
        lastClipboardTimestamp = System.currentTimeMillis() + 150;
    }

    /** @noinspection unused*/ // It is used in native code
    void requestClipboard() {
        // Native calls take the context pointer, which is zero once the view has left its window.
        if (!connected())
            return;
        ClipDescription desc = clipboardSyncEnabled ? clipboard.getPrimaryClipDescription() : null;
        boolean isText = desc != null && (desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) || desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML));
        CharSequence clip = isText ? clipboard.getText() : null;
        String text = clip != null ? clip.toString() : "";

        // A requesting X11 client blocks on a SelectionNotify, so this must always answer, even
        // with an empty string, or the request is left unresolved.
        if (mNativeContext != 0)
            sendClipboardEvent(mNativeContext, text.getBytes(UTF_8));
        if (!text.isEmpty())
            Log.d("CLIP", "sending clipboard contents: " + text);
    }

    /**
     * Reads and converts clipboard pictures for X, one at a time. Its thread ends when idle, so
     * a launcher that never pastes a picture into X never keeps one.
     */
    private static final ThreadPoolExecutor CLIPBOARD_IMAGE_EXECUTOR = new ThreadPoolExecutor(
            1, 1, 10, TimeUnit.SECONDS, new LinkedBlockingQueue<>(),
            r -> new Thread(r, "X11ClipboardImage"));
    static { CLIPBOARD_IMAGE_EXECUTOR.allowCoreThreadTimeOut(true); }

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    /**
     * An X client asked for the clipboard picture as {@code target} (called from native, on the
     * main thread); {@code serial} names the clip the server was holding, and goes back with every
     * chunk so the server can drop an answer for a clip that has since changed. The picture is
     * read, and converted to PNG when that is what was asked and it is something else, off the
     * main thread; the bytes are sent and dropped, never kept. The requester blocks on the answer,
     * so every path answers, with no bytes when there is no picture to give.
     */
    @Keep void requestClipboardImage(String target, int serial) {
        if (!connected() || target == null)
            return;
        ClipData clip = clipboardSyncEnabled ? clipboard.getPrimaryClip() : null;
        String imageType = ClipboardImageTargets.imageType(mimeTypesOf(clip == null ? null : clip.getDescription()));
        Uri uri = ClipboardImageTargets.offers(imageType, target) ? firstUriOf(clip) : null;
        ContentResolver resolver = getContext().getContentResolver();
        // A refusal goes through the executor too: answers must reach the server one after
        // another, and one for another target in the middle of a picture would abandon it.
        CLIPBOARD_IMAGE_EXECUTOR.execute(() -> {
            byte[] bytes = uri == null ? new byte[0]
                    : ClipboardImageTargets.bytesFor(resolver, uri, imageType, target);
            sendClipboardImageInChunks(target, serial, bytes);
        });
    }

    /**
     * Sends {@code bytes} as chunks, one per main-thread message, so the main thread never writes
     * more than one chunk at a time and its other events go between them in order. Runs on
     * {@link #CLIPBOARD_IMAGE_EXECUTOR} and waits for the last chunk, so the next picture's chunks
     * never interleave with these and the next picture is not read while these are held. Every
     * step either posts the next one or ends the wait, so the wait always ends.
     */
    private void sendClipboardImageInChunks(String target, int serial, byte[] bytes) {
        CountDownLatch done = new CountDownLatch(1);
        MAIN_HANDLER.post(new Runnable() {
            private int offset = 0;

            @Override
            public void run() {
                boolean more = false;
                try {
                    if (!connected())
                        return;
                    int length = ClipboardImageTargets.chunkLength(bytes.length, offset);
                    boolean last = offset + length >= bytes.length;
                    // False: the chunk was cut short and the connection dropped; send no more.
                    if (sendClipboardImageChunk(mNativeContext, target, serial, bytes, offset, length, last) && !last) {
                        offset += length;
                        more = MAIN_HANDLER.post(this);
                    }
                } finally {
                    if (!more)
                        done.countDown();
                }
            }
        });
        boolean interrupted = false;
        while (true) {
            try {
                done.await();
                break;
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted)
            Thread.currentThread().interrupt();
    }

    @Nullable
    private static String[] mimeTypesOf(@Nullable ClipDescription desc) {
        if (desc == null)
            return null;
        String[] types = new String[desc.getMimeTypeCount()];
        for (int i = 0; i < types.length; i++)
            types[i] = desc.getMimeType(i);
        return types;
    }

    @Nullable
    private static Uri firstUriOf(@Nullable ClipData clip) {
        if (clip == null)
            return null;
        for (int i = 0; i < clip.getItemCount(); i++) {
            Uri uri = clip.getItemAt(i).getUri();
            if (uri != null)
                return uri;
        }
        return null;
    }

    public void handleClipboardChange() {
        checkForClipboardChange();
    }

    public void checkForClipboardChange() {
        // Nothing to announce to, and the announce takes the native context pointer, which is
        // zero once the view has left its window.
        if (!connected())
            return;
        ClipDescription desc = clipboard.getPrimaryClipDescription();
        // Below API 26 the clipboard carries no timestamp, so every change looks like a new one.
        long timestamp = desc == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O ? lastClipboardTimestamp + 1 : desc.getTimestamp();
        // Anything carrying text is offered to X. Upstream demands exactly one MIME type, which
        // silently drops every copy from a browser (text/plain plus text/html). A picture is
        // offered too, as its own type and PNG; text alone keeps upstream's announce.
        if (!clipboardSyncEnabled || desc == null || lastClipboardTimestamp >= timestamp)
            return;
        String[] types = mimeTypesOf(desc);
        boolean hasText = ClipboardImageTargets.hasText(types);
        List<String> imageTargets = ClipboardImageTargets.targetsFor(ClipboardImageTargets.imageType(types));
        if (!hasText && imageTargets.isEmpty())
            return;
        lastClipboardTimestamp = timestamp;
        if (imageTargets.isEmpty())
            sendClipboardAnnounce(mNativeContext);
        else
            sendClipboardAnnounceTargets(mNativeContext, hasText, ClipboardImageTargets.announceList(imageTargets));
        Log.d("CLIP", "sending clipboard announce" + (imageTargets.isEmpty() ? "" : " with " + imageTargets));
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);

        takeFocus();

        // Registration belongs to the page (setClipboardSyncActive), so a window that loses and
        // regains focus — the screen going off, a dialog over the wall — only re-checks what the
        // clipboard holds now; it never arms or disarms the sync behind the page's back.
        if (clipboardSyncActive && hasFocus)
            checkForClipboardChange();

        if (activity != null && activity.mInputHandler != null)
            activity.mInputHandler.refreshInputDevices();
    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        if (LorieHost.getPrefs().enforceCharBasedInput.get())
            outAttrs.inputType = InputType.TYPE_NULL;
        else
            outAttrs.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_NORMAL;
        outAttrs.actionLabel = "↵";
        // Note that IME_ACTION_NONE cannot be used as that makes it impossible to input newlines using the on-screen
        // keyboard on Android TV (see https://github.com/termux/termux-app/issues/221).
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN;
        return mConnection;
    }

    /**
     * Unfortunately there is no direct way to focus inside X windows.
     * As a workaround we will reset IME on X window focus change and any user interaction
     * with LorieView except sending keys, text (Unicode) and mouse movements.
     * We must reset IME to get rid of pending composing, predictive text and other status related stuff.
     * It is called from native code, not from Java.
     * @noinspection unused
     */
    @Keep void resetIme() {
        if (!commitedText)
            return;

        postDelayed(() -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                mIMM.invalidateInput(this);
            else
                mIMM.restartInput(this);
        }, 10);
    }

    /** Told the name of the cursor the X pointer is showing whenever it changes. */
    public interface CursorNameListener { void onCursorNameChanged(String name); }
    private CursorNameListener mCursorNameListener;
    private String cursorName = "";

    /** Notifies {@code listener} of every cursor-name change; pass null to stop. */
    public void setCursorNameListener(@Nullable CursorNameListener listener) {
        mCursorNameListener = listener;
    }

    /** The name of the cursor the X pointer is showing, empty when the cursor has none. */
    public String getCursorName() {
        return cursorName;
    }

    /**
     * The name the window under the pointer asked its cursor to be - "xterm" over a text field,
     * "left_ptr" over most other things. X gives the host nothing else to tell those apart, so
     * the server reports the name over its own socket; see
     * ci/x11-patch/0002-forward-the-cursor-name-to-the-host.patch.
     * It is called from native code, not from Java.
     * @noinspection unused
     */
    @Keep void onCursorNameChanged(String name) {
        cursorName = name == null ? "" : name;
        Log.d("LorieView", "cursor name: " + (cursorName.isEmpty() ? "(none)" : cursorName));
        if (mCursorNameListener != null)
            mCursorNameListener.onCursorNameChanged(cursorName);
    }

    @FastNative private native long nativeInit();
    // Not @FastNative, unlike upstream: both wait for the renderer thread — nativeDestroy joins
    // it, surfaceChanged waits for it to drop the EGL surface. A @FastNative call keeps this
    // thread Runnable, so a GC that asks every thread to stop can never stop it; the renderer,
    // which has to pass a JNI transition to finish (reportViewport, DetachCurrentThread), parks
    // at that transition until the GC gets its stop, and the three wait on each other until ART
    // aborts the process ("SuspendAll timeout; remaining threads: main"). Any recreate() of the
    // activity while the page is attached could reach it — a wallpaper change did.
    private native void nativeDestroy(long ptr);
    private native void surfaceChanged(long ptr, Surface surface);
    @FastNative private native void setFiltering(long ptr, int filtering);
    @FastNative private native void setClipboardSyncEnabled(long ptr, boolean enabled, boolean ignored);
    @FastNative private native void sendClipboardAnnounce(long ptr);
    @FastNative private native void sendClipboardEvent(long ptr, byte[] text);
    // Plain natives: they may wait on a full socket and drop the connection (see UPSTREAM.md).
    private native void sendClipboardAnnounceTargets(long ptr, boolean hasText, String imageTargets);
    private native boolean sendClipboardImageChunk(long ptr, String target, int serial, byte[] data, int offset, int length, boolean last);
    @FastNative private native void sendWindowChange(long ptr, int width, int height, int framerate, String name);
    @FastNative private native void setViewport(long ptr, int x, int y, int width, int height, int expectedWidth, int expectedHeight, int hiddenBottom);
    @FastNative private native void setRendererZoom(long ptr, int percent);
    @FastNative private native void setZoomAnchor(long ptr, float sourceX, float sourceY, float fracX, float fracY);
    @FastNative private native void clearZoomAnchor(long ptr);
    @FastNative private native long getCursorPosition(long ptr);
    @FastNative private native void sendSync(long ptr, int serial);

    // Public API stays free of the native pointer; it's threaded through to an overload below.
    public void connect(int fd) {
        // A new connection (or none) has heard no size yet.
        windowChangeGate.forget();
        if (live("connect")) {
            connect(mNativeContext, fd);
            if (fd >= 0)
                replayNativeState();
        }
    }
    @FastNative private static native void connect(long ptr, int fd);

    // The zero check is the launcher's: a page of the pane wall is asked whether it is connected
    // after it has left its window, where upstream's view would already be gone with its activity.
    public boolean connected() { return mNativeContext != 0 && connected(mNativeContext); }
    @CriticalNative private static native boolean connected(long ptr);

    public void startLogcat(int fd) { if (mNativeContext != 0) startLogcat(mNativeContext, fd); }
    @FastNative private static native void startLogcat(long ptr, int fd);

    public void adjustRendererZoom(int delta) {
        rendererZoom = MathUtils.clamp(rendererZoom + delta, 100, 400);
        if (mNativeContext != 0)
            setRendererZoom(mNativeContext, Math.round(rendererZoom));
    }

    /** Multiplies the current zoom by {@code factor}; returns the resulting percentage (100-400). */
    public int adjustRendererZoomByFactor(float factor) {
        rendererZoom = MathUtils.clamp(rendererZoom * factor, 100f, 400f);
        if (mNativeContext != 0)
            setRendererZoom(mNativeContext, Math.round(rendererZoom));
        return Math.round(rendererZoom);
    }

    /** Pins a source point to a fraction of the viewport, so pan follows a pinch instead of the cursor. */
    public void setPinchZoomFocus(float sourceX, float sourceY, float fracX, float fracY) {
        if (mNativeContext != 0)
            setZoomAnchor(mNativeContext, sourceX, sourceY, fracX, fracY);
    }

    /** Resumes normal cursor-following pan once a pinch ends. */
    public void clearPinchZoomFocus() {
        if (mNativeContext != 0)
            clearZoomAnchor(mNativeContext);
    }

    /**
     * The real X11 pointer position - unlike RenderData's copy, always accurate in trackpad mode.
     * A view with no native context has no pointer: it answers the middle of what it shows, which
     * the pan-edge clamp leaves where it is.
     */
    public PointF getRealCursorPosition() {
        if (mNativeContext == 0)
            return new PointF(inputSourceLeft + inputSourceWidth / 2f, inputSourceTop + inputSourceHeight / 2f);
        long packed = getCursorPosition(mNativeContext);
        return new PointF((float) (packed >>> 32), (float) (packed & 0xFFFFFFFFL));
    }

    public interface SyncListener { void onSyncReply(int serial); }
    private SyncListener mSyncListener;

    /** Notifies {@code listener} once a barrier sent via {@link #sendSync} has been applied server-side. */
    public void setSyncListener(SyncListener listener) {
        mSyncListener = listener;
    }

    /** Asks the X server to echo {@code serial} back once every event sent before this one has actually been applied. */
    public void sendSync(int serial) {
        if (mNativeContext != 0)
            sendSync(mNativeContext, serial);
    }

    @Keep
    @SuppressWarnings("unused")
    private void onSyncReply(int serial) {
        if (mSyncListener != null)
            mSyncListener.onSyncReply(serial);
    }

    /** The portion of the X11 screen currently visible, in X11 screen coordinates. */
    public RectF getInputSourceRect() {
        return new RectF(inputSourceLeft, inputSourceTop, inputSourceLeft + inputSourceWidth, inputSourceTop + inputSourceHeight);
    }

    /** The on-screen rect the picture is drawn into; stable across pan/zoom, unlike getInputSourceRect(). */
    public Rect getInputViewport() {
        return new Rect(inputViewport);
    }

    public void resetRendererZoom() {
        rendererZoom = 100f;
        if (mNativeContext != 0)
            setRendererZoom(mNativeContext, Math.round(rendererZoom));
    }

    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode) {
        freezeDimensions(isInPictureInPictureMode);
        // Zooming a floating window makes no sense, but the zoom is restored along with the size.
        if (mNativeContext != 0)
            setRendererZoom(mNativeContext, isInPictureInPictureMode ? 100 : Math.round(rendererZoom));
    }

    public void sendMouseEvent(float x, float y, int whichButton, boolean buttonDown, boolean relative) { if (mNativeContext != 0) sendMouseEvent(mNativeContext, x, y, whichButton, buttonDown, relative); }
    @FastNative private native void sendMouseEvent(long ptr, float x, float y, int whichButton, boolean buttonDown, boolean relative);

    public void sendTouchEvent(int action, int id, int x, int y) { if (mNativeContext != 0) sendTouchEvent(mNativeContext, action, id, x, y); }
    @FastNative private native void sendTouchEvent(long ptr, int action, int id, int x, int y);

    public void sendStylusEvent(float x, float y, int pressure, int tiltX, int tiltY, int orientation, int buttons, boolean eraser, boolean mouseMode) { if (mNativeContext != 0) sendStylusEvent(mNativeContext, x, y, pressure, tiltX, tiltY, orientation, buttons, eraser, mouseMode); }
    @FastNative private native void sendStylusEvent(long ptr, float x, float y, int pressure, int tiltX, int tiltY, int orientation, int buttons, boolean eraser, boolean mouseMode);

    public void requestStylusEnabled(boolean enabled) { stylusEnabled = enabled; if (mNativeContext != 0) requestStylusEnabled(mNativeContext, enabled); }
    @FastNative private native void requestStylusEnabled(long ptr, boolean enabled);

    public void sendLockKeysState(int state) { lockKeysState = state; if (mNativeContext != 0) sendLockKeysState(mNativeContext, state); }
    @FastNative private native void sendLockKeysState(long ptr, int state);

    public boolean sendKeyEvent(int scanCode, int keyCode, boolean keyDown) { return mNativeContext != 0 && sendKeyEvent(mNativeContext, scanCode, keyCode, keyDown); }
    @FastNative private native boolean sendKeyEvent(long ptr, int scanCode, int keyCode, boolean keyDown);

    public void sendTextEvent(byte[] text) { if (mNativeContext != 0) sendTextEvent(mNativeContext, text); }
    @FastNative private native void sendTextEvent(long ptr, byte[] text);

    public boolean requestConnection() { return mNativeContext != 0 && requestConnection(mNativeContext); }
    @CriticalNative private static native boolean requestConnection(long ptr);

    @CriticalNative public static native long getLastInputTimestamp();
    @CriticalNative public static native void markUserActivity();

    static {
        System.loadLibrary("Xlorie");
    }
}
