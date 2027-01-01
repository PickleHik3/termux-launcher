package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.slider.Slider;
import com.termux.R;
import com.termux.app.chrome.scene.ScenePreview;
import com.termux.app.chrome.scene.ShaderStore;
import com.termux.app.chrome.scene.ShippedShaders;
import com.termux.app.chrome.scene.WallpaperMotion;
import com.termux.app.editmode.EditRows;
import com.termux.app.journal.EditJournal;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Edit mode's Wallpaper card on a journal, for a test: its real pages over the real settings and
 * shader files, opened on a shader that plays, with two recent photos and two shaders of the user's.
 * Only the photo on the screen and on the phone is a stand-in, and the launcher is not the home app,
 * so the switch for the phone's wallpaper shows.
 */
public final class WallpaperCardRig {

    /** The card's pages; the editor is open on the shader Waves, its text changed. */
    public enum Page { PHOTO, VIDEO, SHADER, EDITOR }

    private final Activity mActivity;
    private final SharedPreferences mStore;
    private final FakeEditEnv mEnv;
    private final FakeWallpaperPort mPort = new FakeWallpaperPort();
    private final EditWallpaper mWallpaper;
    private final WallpaperPickerPage mPicker;
    private final WallpaperLiveHost mHost;
    private final FrameLayout mRoot;
    private final View mAlsoPhone;

    /** The card as edit mode opens it, over settings and shaders of its own; files go in {@code folder}. */
    public WallpaperCardRig(@NonNull Activity activity, @NonNull File folder, @NonNull EditJournal journal)
        throws IOException {
        this(activity, folder, journal, true);
    }

    private WallpaperCardRig(@NonNull Activity activity, @NonNull File folder, @NonNull EditJournal journal, boolean anew)
        throws IOException {
        mActivity = activity;
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(activity, false);
        assertNotNull(prefs);
        mStore = prefs.getSharedPreferences();
        if (anew) {
            mStore.edit().clear().commit();
            for (String id : shaders()) ShaderStore.delete(activity, id);
            shader("0waves", "Waves");
            shader("0rain", "Rain");
            ShaderStore.writeVideoRate(mStore, 30);
            ShaderStore.apply(activity, mStore, WallpaperMotion.shader("0waves"));
        }

        // The gallery's list as just read, with nothing in it: the page asks the web for it otherwise.
        ReflectionHelpers.setStaticField(ShaderListPage.class, "sIndex", Collections.emptyList());
        ReflectionHelpers.setStaticField(ShaderListPage.class, "sIndexAt", SystemClock.elapsedRealtime());

        mEnv = new FakeEditEnv(folder);
        mWallpaper = new EditWallpaper(new PendingWallpaper(mPort), mEnv, () -> { });
        mWallpaper.attach(journal);
        File[] recents = {new File(folder, "recent.png"), new File(folder, "older.png")};
        for (File recent : recents) Files.write(recent.toPath(), new byte[] {1});
        ContextThemeWrapper themed =
            new ContextThemeWrapper(activity, R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        mPicker = new WallpaperPickerPage(themed, mWallpaper.slots(new Slots(Arrays.asList(recents))),
            new WallpaperPickerPage.Listener() {
                @Override public void onPickPhoto(@NonNull WallpaperSlots.Slot slot,
                                                  @NonNull WallpaperPickerPage.ReturnState back) { }
                @Override public void onApplied(@NonNull WallpaperSlots.Slot slot,
                                                @NonNull WallpaperSlots.Choice choice) { }
            }, () -> { });
        mHost = new WallpaperLiveHost(themed, mPicker, () -> { });
        mPicker.forCard();
        mHost.forCard(EditRows.KIT, () -> { });
        mHost.setStepRecorder(mWallpaper::recordMotion, mWallpaper::recordOther);
        mWallpaper.setPhotoTries(mHost.photoTries());
        // As the real card does: Done sets the video, shader or Back to Photo tried last. The phone takes it at once.
        mHost.mApplyOverride = (motion, set) -> {
            ShaderStore.apply(mActivity, mStore, motion);
            set.onDone(LiveWallpaperApplier.Result.SET);
        };
        mWallpaper.setMotion(new EditWallpaper.Motion() {
            @Override public boolean pending() {
                return mHost.hasPendingChanges();
            }

            @Override public void commit(@NonNull Runnable over) {
                mHost.commit(over, over);
            }
        });
        mRoot = new FrameLayout(activity);
        mRoot.addView(mHost.root());
        // The card shows this row under the pages.
        mAlsoPhone = mPicker.alsoPhoneRow();
        if (mAlsoPhone != null) mRoot.addView(mAlsoPhone);
    }

    private void shader(@NonNull String id, @NonNull String name) throws IOException {
        ShaderStore.writeSource(mActivity, id, "void mainImage(out vec4 c, in vec2 p) { c = vec4(1.0); } // " + name);
        ShaderStore.writeMeta(mActivity, id, ShaderStore.Meta.defaults(name));
    }

    private final class Slots implements WallpaperPickerPage.Slots {
        private final List<File> mRecents;

        Slots(@NonNull List<File> recents) {
            mRecents = recents;
        }

        @NonNull @Override public WallpaperSlots.State read() {
            return new WallpaperSlots.State(WallpaperSlots.Choice.photo(), WallpaperSlots.Choice.sameAsHome());
        }

        @Override public void apply(@NonNull WallpaperSlots.Slot slot, @NonNull WallpaperSlots.Choice choice,
                                    @Nullable WallpaperSlots.Callback cb) { }

        @NonNull @Override public List<File> recents() {
            return mRecents;
        }

        @Override public boolean isHomeApp() {
            return false;
        }

        @Override public boolean alsoSetPhone() {
            return WallpaperSlots.alsoSetPhone(mActivity);
        }

        @Override public void setAlsoSetPhone(boolean on) {
            WallpaperSlots.setAlsoSetPhone(mActivity, on);
        }
    }

    /** Turns the card, the activity's content from here on, to {@code page}. */
    public void show(@NonNull Page page) throws Exception {
        if (mRoot.getParent() == null) mActivity.setContentView(mRoot);
        if (mAlsoPhone != null) mAlsoPhone.setVisibility(page == Page.PHOTO ? View.VISIBLE : View.GONE);
        MaterialButtonToggleGroup kinds = mHost.root().findViewById(R.id.segmented_pill_track);
        kinds.check(page == Page.PHOTO ? R.id.segmented_pill_default
            : page == Page.VIDEO ? R.id.segmented_pill_capsule : R.id.segmented_pill_third);
        settle();
        if (page == Page.EDITOR) assertTrue("the pencil of Waves: " + controls().keySet(), openEditor("Waves", ""));
    }

    /** Opens the editor of the shader {@code name} with another text, which {@code says} what; false where the list has none. */
    public boolean openEditor(@NonNull String name, @NonNull String says) throws Exception {
        show(Page.SHADER);
        View pencil = controls().get(mActivity.getString(R.string.shader_edit_named, name));
        if (pencil == null) return false;
        pencil.performClick();
        settle();
        // Read by the editor a moment later: a text that brings up every slider and the colours.
        ((EditText) mRoot.findViewById(R.id.shader_code)).setText(
            "uniform float uWarp; // @param \"Warp\" 0 1 0.2\n"
            + "void mainImage(out vec4 c, in vec2 p) { c = vec4(tlColor0 * iTime * tlIntensity * uWarp, 1.0); } //" + says);
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        return true;
    }

    /** Presses {@code control} on the page that shows. */
    void press(@NonNull String control) throws Exception {
        View view = controls().get(control);
        assertNotNull(control + " among " + controls().keySet(), view);
        view.performClick();
        settle();
    }

    /** A photo that says {@code bytes} is picked in the open editor of {@code id}. Every photo here has the same name. */
    void pick(@NonNull String id, int bytes) throws Exception {
        File photo = new File(mActivity.getCacheDir(), "picked-" + bytes);
        Files.write(photo.toPath(), new byte[] {(byte) bytes});
        ReflectionHelpers.setField(mHost, "mTextureTarget", id);
        ReflectionHelpers.callInstanceMethod(mHost, "onTexturePicked",
            ReflectionHelpers.ClassParameter.from(android.net.Uri.class, android.net.Uri.fromFile(photo)));
        settle();
    }

    /** The open editor of a shader goes back to the list, nothing applied. */
    void closeEditor() throws Exception {
        assertTrue(mHost.consumeBack());
        settle();
    }

    /** The text in the open editor; null when the list shows. */
    @Nullable
    String editing() {
        View code = mRoot.findViewById(R.id.shader_code);
        return code == null || !code.isShown() ? null : ((EditText) code).getText().toString();
    }

    /** What is saved of the shader {@code id}, whatever the list says; null when it is gone. */
    @Nullable
    String saved(@NonNull String id) {
        return ShaderStore.readText(ShaderStore.sourceFile(mActivity, id));
    }

    /** The window goes and comes back in the middle of the visit: another card on the same settings, on {@code journal}. */
    @NonNull
    WallpaperCardRig rebuilt(@NonNull File folder, @NonNull EditJournal journal) throws Exception {
        mWallpaper.park();
        mWallpaper.leaving(false);
        mWallpaper.attach(null);
        mHost.release();
        mPicker.release();
        settle();
        WallpaperCardRig next = new WallpaperCardRig(mActivity, folder, journal, false);
        mWallpaper.release();
        next.settle();
        return next;
    }

    /** Edit mode is left: kept, or not. Another app in front leaves it unkept with no Discard before it. */
    void leave(boolean kept) throws Exception {
        mWallpaper.leaving(kept);
        mWallpaper.attach(null);
        mHost.release();
        mPicker.release();
        settle();
    }

    /** Every control on screen by what it says, in reading order; the page's tabs are left out. */
    @NonNull
    public Map<String, View> controls() {
        Map<String, View> out = new LinkedHashMap<>();
        walk(mRoot, out);
        for (int tab : new int[] {R.string.wallpaper_kind_photo, R.string.wallpaper_kind_video,
            R.string.wallpaper_kind_shader}) {
            out.remove(mActivity.getString(tab));
        }
        return out;
    }

    private void walk(@NonNull View view, @NonNull Map<String, View> out) {
        if (!view.isShown()) return;
        // A pill of a group listens to no click of its own: its group hears that it was chosen.
        boolean control = view instanceof Slider || view instanceof CompoundButton || view.hasOnClickListeners()
            || view instanceof MaterialButton && view.getParent() instanceof MaterialButtonToggleGroup;
        CharSequence said = said(view);
        // A switch that says nothing is its row's, which takes the same tap.
        if (view.isEnabled() && control && (said != null || !(view instanceof CompoundButton))) {
            for (View row = view; said == null && row != mRoot; row = (View) row.getParent()) said = said(row);
            String name = String.valueOf(said);
            for (int n = 2; out.containsKey(name); n++) name = said + " " + n;
            out.put(name, view);
        }
        if (!(view instanceof ViewGroup)) return;
        for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) walk(((ViewGroup) view).getChildAt(i), out);
    }

    @Nullable
    private static CharSequence said(@NonNull View view) {
        if (view.getContentDescription() != null) return view.getContentDescription();
        if (view instanceof TextView && ((TextView) view).length() > 0) return ((TextView) view).getText();
        if (!(view instanceof ViewGroup)) return null;
        for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
            CharSequence said = said(((ViewGroup) view).getChildAt(i));
            if (said != null) return said;
        }
        return null;
    }

    /** Lets the card's workers and what they post back run out. */
    public void settle() throws Exception {
        for (int i = 0; i < 4; i++) {
            for (Class<?> owner : new Class<?>[] {WallpaperLiveHost.class, ShaderListPage.class}) {
                ExecutorService io = ReflectionHelpers.getStaticField(owner, "IO");
                io.submit(() -> { }).get();
            }
            CountDownLatch set = new CountDownLatch(1);
            GeneratedWallpaperApplier.onWorker(set::countDown);
            assertTrue(set.await(10, TimeUnit.SECONDS));
            mEnv.drain();
            ShadowLooper.idleMainLooper();
        }
    }

    /** What is stored and what is on screen, each by a name of its own. */
    @NonNull
    public Map<String, String> state() {
        Map<String, String> out = new TreeMap<>();
        for (Map.Entry<String, ?> stored : mStore.getAll().entrySet()) {
            out.put(stored.getKey(), String.valueOf(stored.getValue()));
        }
        for (String id : shaders()) {
            // A bundled shader's own copy, made to play it; it goes again with the visit.
            if (ShippedShaders.isUntouched(mActivity, id)) continue;
            // Deleted for as long as the visit lasts: its files wait for the end.
            if (VisitShaders.isOff(id)) continue;
            String[] files = ShaderStore.shaderDir(mActivity, id).list();
            if (files != null) Arrays.sort(files);
            for (int i = 0; files != null && i < files.length; i++) {
                files[i] += " " + Arrays.hashCode(read(new File(ShaderStore.shaderDir(mActivity, id), files[i])));
            }
            out.put("shader " + id, ShaderStore.readText(ShaderStore.sourceFile(mActivity, id)) + " with "
                + ShaderStore.readText(ShaderStore.metaFile(mActivity, id)) + " in " + Arrays.toString(files));
        }
        WallpaperMotion tried = ScenePreview.motion();
        out.put("plays", String.valueOf(tried != null ? tried : ShaderStore.readMotion(mStore)));
        out.put("photo", mPort.onScreen);
        return out;
    }

    @Nullable
    private static byte[] read(@NonNull File file) {
        try {
            return Files.readAllBytes(file.toPath());
        } catch (IOException e) {
            return null;
        }
    }

    @NonNull
    private List<String> shaders() {
        File[] dirs = ShaderStore.shadersDir(mActivity).listFiles();
        List<String> out = new ArrayList<>();
        if (dirs != null) for (File dir : dirs) out.add(dir.getName());
        Collections.sort(out);
        return out;
    }

    /** Edit mode is left without keeping what was changed, and its window goes. */
    public void close() throws Exception {
        mWallpaper.leaving(false);
        mWallpaper.attach(null);
        mHost.release();
        mPicker.release();
        settle();
        mWallpaper.release();
        settle();
        ReflectionHelpers.setStaticField(ShaderListPage.class, "sIndex", null);
    }
}
