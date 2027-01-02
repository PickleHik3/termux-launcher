package com.termux.app.terminal;

import android.annotation.SuppressLint;
import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.termux.R;
import com.termux.app.TermuxService;
import com.termux.app.theme.SchemeTone;
import com.termux.app.theme.TermuxThemeManager;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.properties.TermuxAppSharedProperties;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TextStyle;
import com.termux.view.TerminalView;

/**
 * A separate terminal: one shell in an Android activity of its own, with its own card in Recents
 * and its own half of a split screen (ADR 0101). It has nothing of the launcher: the terminal, a
 * row of the keys a phone's keyboard lacks, and Android's keyboard.
 */
public final class SeparateTerminalActivity extends AppCompatActivity implements ServiceConnection {

    /** The handle of the shell to show; absent for a new one. */
    public static final String EXTRA_SHELL = "com.termux.app.extra.SEPARATE_TERMINAL_SHELL";

    /** How far the text stands in from the sides, beyond what a pane's frame keeps. */
    private static final int SIDE_DP = 4;

    private static final String STATE_SHELL = "shell";
    private static final String STATE_ASKED = "asked";
    private static final String STATE_FOLDER = "folder";
    private static final String STATE_TEXT_SIZE = "text_size";

    private TerminalView mView;
    private View mRoot;
    private SeparateTerminalKeys mKeys;
    /** Android's keyboard is up. */
    private boolean mTypingOnScreen;
    private SeparateTerminalScreen mScreen;
    @Nullable private TermuxService mService;
    private boolean mBound;
    @Nullable private String mShell;
    /** Where a new shell starts: the folder of the one a restart of the app took. */
    @Nullable private String mFolder;
    /** It was opened for a shell that was running then. */
    private boolean mAskedForShell;
    private int mTextSize;

    @NonNull
    public static Intent intent(@NonNull Context context, @Nullable String shell) {
        Intent intent = new Intent(context, SeparateTerminalActivity.class);
        if (shell != null) intent.putExtra(EXTRA_SHELL, shell);
        return intent;
    }

    @Override
    protected void attachBaseContext(android.content.Context base) {
        com.termux.shared.activity.media.AppCompatActivityUtils.wearAppNightModeFromTheStart(this);
        super.attachBaseContext(base);
    }

    @Override
    protected void onCreate(@Nullable Bundle state) {
        TermuxThemeManager.wearLauncherTheme(this);
        super.onCreate(state);
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(this, true);
        if (preferences == null) {
            finishAndRemoveTask();
            return;
        }
        mShell = state != null ? state.getString(STATE_SHELL) : getIntent().getStringExtra(EXTRA_SHELL);
        mFolder = state == null ? null : state.getString(STATE_FOLDER);
        mAskedForShell = state == null ? mShell != null : state.getBoolean(STATE_ASKED);
        if (mAskedForShell && SeparateTerminals.shared().show(this, mShell)) {
            finishAndRemoveTask();
            return;
        }
        mTextSize = state == null ? preferences.getFontSize() : state.getInt(STATE_TEXT_SIZE, preferences.getFontSize());
        buildViews(preferences);
        TermuxService.start(this);
        mBound = bindService(new Intent(this, TermuxService.class), this, 0);
        if (!mBound) finishAndRemoveTask();
    }

    private void buildViews(@NonNull TermuxAppSharedPreferences preferences) {
        setContentView(R.layout.activity_separate_terminal);
        mRoot = findViewById(R.id.separate_terminal);
        int side = Math.round(SIDE_DP * getResources().getDisplayMetrics().density);
        this.<PaneContentFrame>findViewById(R.id.separate_terminal_frame).setSideInsets(side, side);
        mView = findViewById(R.id.terminal_view);
        mKeys = findViewById(R.id.separate_terminal_keys);
        mKeys.serve(mView, this::toggleKeyboard);
        // Beside a camera the terminal's colour goes on; what stands in the window stays clear of it.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
            getWindow().getAttributes().layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        ViewCompat.setOnApplyWindowInsetsListener(getWindow().getDecorView(), (decor, insets) -> {
            mTypingOnScreen = insets.isVisible(WindowInsetsCompat.Type.ime());
            showKeys();
            return ViewCompat.onApplyWindowInsets(decor, insets);
        });
        showKeys();

        mScreen = new SeparateTerminalScreen(this, mView, preferences);
        mView.setTerminalViewClient(new SeparateTerminalViewClient(this, mScreen, mKeys.modifiers()));
        mView.setTextSize(mTextSize);
        mView.setKeepScreenOn(preferences.shouldKeepScreenOn());
        mView.requestFocus();
    }

    /** A keyboard with keys of its own has these too, unless the one on screen is what is typed on. */
    private void showKeys() {
        Configuration now = getResources().getConfiguration();
        boolean keyboard = now.keyboard != Configuration.KEYBOARD_NOKEYS
            && now.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO;
        mKeys.setVisibility(keyboard && !mTypingOnScreen ? View.GONE : View.VISIBLE);
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration configuration) {
        super.onConfigurationChanged(configuration);
        if (mKeys != null) showKeys();
    }

    // --- The shell ---

    @Override
    public void onServiceConnected(ComponentName name, IBinder binder) {
        TermuxService service = ((TermuxService.LocalBinder) binder).service;
        TerminalSession shell = mShell == null ? null : service.getTerminalSessionForHandle(mShell);
        if (shell == null && mAskedForShell) {
            Toast.makeText(this, R.string.separate_terminal_closed, Toast.LENGTH_SHORT).show();
            OpenTerminalsWidget.changed(service);
            finishAndRemoveTask();
            return;
        }
        SeparateTerminals terminals = SeparateTerminals.shared();
        // Asked for twice at once: the other one took the shell while this one waited.
        if (mAskedForShell && terminals.show(this, mShell)) {
            finishAndRemoveTask();
            return;
        }
        mService = service;
        boolean isNew = shell == null;
        if (isNew) {
            shell = newShell(service);
            if (shell == null) return;
            mShell = shell.mHandle;
            terminals.hold(mShell, getTaskId());
        } else if (terminals.holds(mShell)) {
            terminals.hold(mShell, getTaskId());
        } else {
            terminals.hold(mShell, getTaskId());
            TermuxTerminalSessionActivityClient launcher = service.launcher();
            terminals.cameFromPane(mShell, launcher == null ? null : launcher.letGoOf(shell));
        }
        service.attachScreen(mScreen);
        mView.attachSession(shell);
        mScreen.onShell(shell);
        mView.onScreenUpdated();
        if (isNew) mView.postDelayed(this::showKeyboard, KEYBOARD_AFTER_MS);
    }

    /** Android gives the keyboard only to a window that has settled. */
    private static final long KEYBOARD_AFTER_MS = 250L;

    /** Null, having said why and closed, when none can start. */
    @Nullable
    private TerminalSession newShell(@NonNull TermuxService service) {
        if (service.getTermuxSessionsSize() >= TermuxTerminalSessionActivityClient.MAX_SESSIONS) {
            Toast.makeText(this, getString(R.string.title_max_terminals_reached) + ". "
                + getString(R.string.msg_max_terminals_reached), Toast.LENGTH_LONG).show();
            finishAndRemoveTask();
            return null;
        }
        String folder = mFolder != null && new java.io.File(mFolder).isDirectory() ? mFolder
            : TermuxAppSharedProperties.getProperties().getDefaultWorkingDirectory();
        TermuxSession session = service.createTermuxSession(null, null, null, folder, false, null);
        if (session != null) return session.getTerminalSession();
        // The terminal is not set up yet: the launcher does it, and says how far it is.
        Intent launcher = getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (launcher != null) startActivity(launcher);
        finishAndRemoveTask();
        return null;
    }

    /** The service stopped, and every shell with it. */
    @Override
    public void onServiceDisconnected(ComponentName name) {
        finishAndRemoveTask();
    }

    /** The shell ended and nothing of it is left to read. */
    void leave() {
        if (mShell != null) SeparateTerminals.shared().forget(mShell);
        if (!isFinishing()) finishAndRemoveTask();
    }

    @Nullable
    TermuxService service() {
        return mService;
    }

    // --- The activity's moments ---

    @Override
    protected void onStart() {
        super.onStart();
        if (mScreen != null) mScreen.onStart();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (mScreen != null) mScreen.onStop();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putString(STATE_SHELL, mShell);
        // Rebuilt before it had its shell, as it is at once where the app is dark and the phone is not.
        state.putBoolean(STATE_ASKED, mAskedForShell && mService == null);
        TerminalSession shell = mView == null ? null : mView.getCurrentSession();
        state.putString(STATE_FOLDER, shell == null ? mFolder : shell.getCwd());
        state.putInt(STATE_TEXT_SIZE, mTextSize);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mScreen != null) mScreen.onDestroy();
        if (mService != null) {
            mService.detachScreen(mScreen);
            if (isFinishing() && mShell != null) SeparateTerminals.shared().close(mService, mShell);
        }
        // With a launcher open the service stays bound, and hears of no unbinding.
        if (isChangingConfigurations() && (mService == null || mService.launcher() == null)) TermuxService.expectActivityBack();
        if (mBound) unbindService(this);
        mBound = false;
    }

    /**
     * Back leaves the terminal as it is, in Recents. Only its card, swiped away, or its shell closes it:
     * super would finish it.
     */
    @SuppressLint("MissingSuperCall")
    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        moveTaskToBack(true);
    }

    // --- What it looks like ---

    /** The colours the shell wears now, on everything around it. */
    void wear(@NonNull int[] colors) {
        int ground = colors[TextStyle.COLOR_INDEX_BACKGROUND];
        int ink = colors[TextStyle.COLOR_INDEX_FOREGROUND];
        mRoot.setBackgroundColor(ground);
        mKeys.wear(ground, ink);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(ground));
        getWindow().setStatusBarColor(ground);
        getWindow().setNavigationBarColor(ground);
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(getWindow(), mRoot);
        boolean light = !SchemeTone.isDark(ground);
        bars.setAppearanceLightStatusBars(light);
        bars.setAppearanceLightNavigationBars(light);
    }

    /** What its card in Recents says. */
    @SuppressWarnings("deprecation")
    void showName(@NonNull String name) {
        setTitle(name);
        setTaskDescription(new ActivityManager.TaskDescription(name));
    }

    void changeTextSize(boolean larger) {
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(this, false);
        if (preferences == null) return;
        mTextSize = preferences.stepFontSize(mTextSize, larger);
        mView.setTextSize(mTextSize);
    }

    // --- Android's keyboard ---

    void showKeyboard() {
        InputMethodManager keyboard = getSystemService(InputMethodManager.class);
        mView.requestFocus();
        if (keyboard != null) keyboard.showSoftInput(mView, 0);
    }

    private void toggleKeyboard() {
        InputMethodManager keyboard = getSystemService(InputMethodManager.class);
        if (mTypingOnScreen && keyboard != null)
            keyboard.hideSoftInputFromWindow(mView.getWindowToken(), 0);
        else showKeyboard();
    }
}
