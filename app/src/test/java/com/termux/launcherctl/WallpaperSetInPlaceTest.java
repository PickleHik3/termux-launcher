package com.termux.launcherctl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.app.WallpaperManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.termux.ai.LayeredStore;
import com.termux.app.TermuxActivity;
import com.termux.app.chrome.scene.ShaderStore;
import com.termux.app.chrome.scene.WallpaperMotion;
import com.termux.app.chrome.wallpaper.PhotoShaderNotification;
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_ACTIVITY;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * {@code launcherctl wallpaper set} re-dresses the launcher the way the picker's Apply does: the
 * same in-place apply on the launcher on screen, and no recreate while wallpaper mode is already
 * on (a recreate there closed an open Look editor).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class WallpaperSetInPlaceTest {

    private Application app;
    private TermuxAppSharedPreferences preferences;
    private BiConsumer<TermuxActivity, Boolean> pickerApply;
    private final List<Object[]> inPlaceCalls = new ArrayList<>();

    @Before
    public void setUp() {
        app = RuntimeEnvironment.getApplication();
        preferences = TermuxAppSharedPreferences.build(app, false);
        assertNotNull(preferences);
        ReflectionHelpers.setStaticField(TermuxActivity.class, "sPendingStyleReloadOnNextResume", false);
        ReflectionHelpers.setStaticField(TermuxActivity.class, "sPendingStyleReloadRecreateActivity", true);
        ReflectionHelpers.setStaticField(TermuxActivity.class, "sLiveActivity", null);
        pickerApply = TermuxActivity.sHomeWallpaperInPlace;
        TermuxActivity.sHomeWallpaperInPlace = (activity, photo) -> inPlaceCalls.add(new Object[]{activity, photo});
    }

    @After
    public void tearDown() {
        TermuxActivity.sHomeWallpaperInPlace = pickerApply;
        ReflectionHelpers.setStaticField(TermuxActivity.class, "sLiveActivity", null);
    }

    @Test
    public void aSetOnTheLauncherOnScreenRunsThePickersInPlaceApply() {
        preferences.setUseSystemWallpaperEnabled(true);
        TermuxActivity live = liveActivity(true);

        DeviceControlRoutes.homeWallpaperLanded(app, WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK);
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertEquals(1, inPlaceCalls.size());
        assertSame(live, inPlaceCalls.get(0)[0]);
        assertEquals(Boolean.TRUE, inPlaceCalls.get(0)[1]);
    }

    @Test
    public void aSetWhileTheModeIsOnAsksForAnInPlaceRestyle() {
        preferences.setUseSystemWallpaperEnabled(true);
        int before = stylingBroadcasts().size();

        DeviceControlRoutes.homeWallpaperLanded(app, WallpaperManager.FLAG_SYSTEM);

        List<Intent> styling = stylingBroadcasts();
        assertEquals(before + 1, styling.size());
        assertFalse("mode already on: no recreate",
            styling.get(styling.size() - 1).getBooleanExtra(TERMUX_ACTIVITY.EXTRA_RECREATE_ACTIVITY, true));
        assertTrue(preferences.isUseSystemWallpaperEnabled());
    }

    @Test
    public void aSetThatSwitchesTheModeOnStillRecreates() {
        preferences.setUseSystemWallpaperEnabled(false);

        DeviceControlRoutes.homeWallpaperLanded(app, WallpaperManager.FLAG_SYSTEM);

        List<Intent> styling = stylingBroadcasts();
        assertTrue(styling.get(styling.size() - 1)
            .getBooleanExtra(TERMUX_ACTIVITY.EXTRA_RECREATE_ACTIVITY, false));
        assertTrue(preferences.isUseSystemWallpaperEnabled());
    }

    @Test
    public void aLauncherOffScreenOnlyRecordsTheRestyle() {
        preferences.setUseSystemWallpaperEnabled(true);
        liveActivity(false);
        int before = stylingBroadcasts().size();

        DeviceControlRoutes.homeWallpaperLanded(app, WallpaperManager.FLAG_SYSTEM);
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertTrue(inPlaceCalls.isEmpty());
        List<Intent> styling = stylingBroadcasts();
        assertEquals(before + 1, styling.size());
        assertFalse(styling.get(styling.size() - 1)
            .getBooleanExtra(TERMUX_ACTIVITY.EXTRA_RECREATE_ACTIVITY, true));
    }

    @Test
    public void aLockOnlySetLeavesTheLauncherAlone() {
        preferences.setUseSystemWallpaperEnabled(true);
        liveActivity(true);
        int before = stylingBroadcasts().size();

        DeviceControlRoutes.homeWallpaperLanded(app, WallpaperManager.FLAG_LOCK);
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertTrue(inPlaceCalls.isEmpty());
        assertEquals(before, stylingBroadcasts().size());
    }

    /** Emulator, 12-31: the command said ok and stored the photo, and the shader played on over it. */
    @Test
    public void aPhotoSetForHomeEndsTheShader() {
        for (int flags : new int[] {WallpaperManager.FLAG_SYSTEM, WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK}) {
            ShaderStore.apply(app, preferences.getSharedPreferences(), WallpaperMotion.shader("one"));

            DeviceControlRoutes.photoLanded(app, flags);
            Shadows.shadowOf(Looper.getMainLooper()).idle();

            assertFalse(ShaderStore.readMotion(preferences.getSharedPreferences()).moves());
        }
    }

    @Test
    public void aLockOnlyPhotoLeavesTheShaderOnHome() {
        ShaderStore.apply(app, preferences.getSharedPreferences(), WallpaperMotion.shader("one"));

        DeviceControlRoutes.photoLanded(app, WallpaperManager.FLAG_LOCK);
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertEquals(WallpaperMotion.shader("one"), ShaderStore.readMotion(preferences.getSharedPreferences()));
    }

    /** Depth effects cleared by command: the photo stays the same one, so a shader over it plays on. */
    @Test
    public void redressingForTheSamePhotoLeavesTheShader() {
        ShaderStore.apply(app, preferences.getSharedPreferences(), WallpaperMotion.shader("one"));

        DeviceControlRoutes.homeWallpaperLanded(app, WallpaperManager.FLAG_SYSTEM);
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertEquals(WallpaperMotion.shader("one"), ShaderStore.readMotion(preferences.getSharedPreferences()));
    }

    /**
     * Emulator, 12-31: edit mode, open on a shader, was not told of the Layered photo {@code tai layered apply} set,
     * and Done put the photo from before the shader back over it.
     */
    @Test
    public void aLayeredPhotoSetByCommandIsToldToAnOpenEditMode() throws Exception {
        String id = "lone";
        File dir = LayeredStore.dir(app, id);
        assertTrue(dir.mkdirs());
        for (String name : new String[] {LayeredStore.DEPTH_FILE, LayeredStore.SUBJECT_FILE, LayeredStore.BACKGROUND_FILE}) {
            Files.write(new File(dir, name).toPath(), new byte[] {1});
        }
        try (FileOutputStream out = new FileOutputStream(new File(dir, LayeredStore.PHOTO_BASE + ".png"))) {
            Bitmap.createBitmap(40, 80, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        LayeredStore.writeChoices(dir, new LayeredStore.Choices(LayeredStore.Front.SUBJECT, "ormbg", Float.NaN, false, true, 1L));
        ShaderStore.apply(app, preferences.getSharedPreferences(), WallpaperMotion.shader("one"));
        List<WallpaperMotion> told = new ArrayList<>();
        PhotoShaderNotification.Watcher editMode = new PhotoShaderNotification.Watcher() {
            @Override public boolean isEditing(@NonNull String shader) { return false; }
            @Override public void onMotionApplied(@NonNull WallpaperMotion motion) { told.add(motion); }
            @Override public void onUndone(@NonNull String shader) {}
            @Override public void onSystemWallpaperChanged() {}
            @NonNull @Override public Context context() { return app; }
        };
        PhotoShaderNotification.watch(editMode);
        try {
            JSONObject answer = layeredApply(id);
            Shadows.shadowOf(Looper.getMainLooper()).idle();

            assertTrue(answer.toString(), answer.getBoolean("applied"));
            assertEquals(Collections.singletonList(WallpaperMotion.photo()), told);
        } finally {
            PhotoShaderNotification.unwatch(editMode);
        }
    }

    /** {@code POST /v1/ai/layered/apply}, past the server's door. */
    private JSONObject layeredApply(String id) throws Exception {
        Class<?> type = Class.forName(LauncherCtlApiServer.class.getName() + "$HttpRequest");
        Constructor<?> make = type.getDeclaredConstructor();
        make.setAccessible(true);
        Object request = make.newInstance();
        ReflectionHelpers.setField(request, "body", new JSONObject().put("id", id).toString());
        Method apply = LauncherCtlApiServer.class.getDeclaredMethod("layeredApply", Context.class, type);
        apply.setAccessible(true);
        return (JSONObject) apply.invoke(LauncherCtlApiServer.getInstance(), app, request);
    }

    private TermuxActivity liveActivity(boolean visible) {
        TermuxActivity activity = Robolectric.buildActivity(TermuxActivity.class).get();
        ReflectionHelpers.setField(activity, "mIsVisible", visible);
        ReflectionHelpers.setStaticField(TermuxActivity.class, "sLiveActivity", new WeakReference<>(activity));
        return activity;
    }

    private List<Intent> stylingBroadcasts() {
        List<Intent> styling = new ArrayList<>();
        for (Intent intent : Shadows.shadowOf(app).getBroadcastIntents())
            if (TERMUX_ACTIVITY.ACTION_RELOAD_STYLE.equals(intent.getAction())) styling.add(intent);
        return styling;
    }
}
