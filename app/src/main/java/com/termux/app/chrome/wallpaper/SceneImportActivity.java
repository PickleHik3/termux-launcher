package com.termux.app.chrome.wallpaper;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.BuildConfig;
import com.termux.R;
import com.termux.app.chrome.FramedPicture;
import com.termux.app.chrome.LiveBlurPolicy;
import com.termux.app.chrome.scene.ScenePackage;
import com.termux.app.chrome.scene.ShaderCheck;
import com.termux.app.chrome.scene.ShaderStore;
import com.termux.app.chrome.scene.WallpaperMotion;
import com.termux.app.theme.TermuxThemeManager;
import com.termux.shared.logger.Logger;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The import preview for a scene package (ADR 0066): a card over Home with the scene's poster, name,
 * tagline, credit and licence, and Add or Cancel. Opened with the package's uri as data, from a
 * {@code .tlscene} file the app received, the shader editor's Import, or the gallery; with
 * {@link #EXTRA_SHA256} the bytes must match it. Every check runs before anything is saved, and
 * Add makes the scene the wallpaper as a tile's tap does.
 */
public final class SceneImportActivity extends AppCompatActivity {

    /** The sha256 the gallery's index gives the package; absent for a file from elsewhere. */
    public static final String EXTRA_SHA256 = "com.termux.app.extra.SCENE_SHA256";
    /**
     * Opened from the wallpaper sheet: Add saves the scene and answers with its id
     * ({@link #RESULT_ID}) instead of applying it, so the sheet tries it as it would a tile.
     */
    static final String EXTRA_PICK = "com.termux.app.extra.SCENE_PICK";
    /** The added shader's id, in a pick's result. */
    static final String RESULT_ID = "com.termux.app.extra.SCENE_ID";
    /** In a pick's result: the scene draws over a photo and none was taken, so its editor should open. */
    static final String RESULT_NEEDS_PHOTO = "com.termux.app.extra.SCENE_NEEDS_PHOTO";

    private static final String LOG_TAG = "SceneImport";
    /** A whole package: its three entries' caps and the zip's own overhead. */
    static final int MAX_PACKAGE_BYTES = 4 * 1024 * 1024;
    /** A poster past this many pixels is not decoded (it is a preview, and memory is paid for). */
    static final long MAX_POSTER_PIXELS = 4L * 1024 * 1024;
    private static final int POSTER_WIDTH_PX = 480;

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "scene-import");
        t.setDaemon(true);
        return t;
    });

    private final Handler mMain = new Handler(Looper.getMainLooper());
    @Nullable private android.app.Dialog mDialog;
    /** Add was pressed: the save runs, and the card is past going back. */
    private boolean mAdding;

    /** Opens the preview for {@code uri}, readable by this app. */
    public static void open(@NonNull Context context, @NonNull Uri uri) {
        Intent i = new Intent(context, SceneImportActivity.class).setData(uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (!(context instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(i);
    }

    /** The preview for {@code uri} as a pick: its result names the added shader. */
    @NonNull
    static Intent pickIntent(@NonNull Context context, @NonNull Uri uri) {
        return new Intent(context, SceneImportActivity.class).setData(uri).putExtra(EXTRA_PICK, true)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }

    /** Whether a file named {@code name} is a scene package. */
    public static boolean isScene(@Nullable String name) {
        return name != null && name.toLowerCase(java.util.Locale.ROOT).endsWith(ScenePackage.EXTENSION);
    }

    @Override
    protected void attachBaseContext(android.content.Context base) {
        com.termux.shared.activity.media.AppCompatActivityUtils.wearAppNightModeFromTheStart(this);
        super.attachBaseContext(base);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        // The launcher's own colours and night mode: the card wears them, and the still set on the
        // phone's Home and Lock is drawn from this activity's theme (ShaderLook).
        TermuxThemeManager.wearLauncherTheme(this);
        super.onCreate(savedInstanceState);
        final Uri uri = getIntent().getData();
        if (uri == null) {
            finish();
            return;
        }
        final String sha = getIntent().getStringExtra(EXTRA_SHA256);
        final Context app = getApplicationContext();
        IO.execute(() -> {
            Read read;
            try {
                read = read(app, uri, sha);
            } catch (RuntimeException | StackOverflowError e) {
                // Whatever a file holds, it is refused: a throw here would take Home down.
                Logger.logStackTraceWithMessage(LOG_TAG, "Reading the scene file failed", e);
                read = new Read();
            }
            final Read done = read;
            mMain.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (done.contents == null) refuse(done.message);
                else preview(done.contents, done.poster);
            });
        });
    }

    @Override
    public void onBackPressed() {
        // Once Add is pressed the scene is being saved: it finishes and applies.
        if (!mAdding) super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (mDialog != null) mDialog.dismiss();
        mDialog = null;
        super.onDestroy();
    }

    /** What reading the file gave: the checked contents and poster, or the message to show. */
    static final class Read {
        @Nullable ScenePackage.Contents contents;
        @Nullable Bitmap poster;
        int message = R.string.scene_import_unreadable;
    }

    @WorkerThread
    @NonNull
    static Read read(@NonNull Context app, @NonNull Uri uri, @Nullable String sha) {
        Read out = new Read();
        // Where the wallpaper page offers no Shader, one would be saved that never plays.
        if (!LiveBlurPolicy.offered(Build.VERSION.SDK_INT)) {
            out.message = R.string.scene_import_needs_android_13;
            return out;
        }
        byte[] bytes;
        try (InputStream in = app.getContentResolver().openInputStream(uri)) {
            if (in == null) return out;
            bytes = readCapped(in);
        } catch (IOException | RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Reading the scene file failed", e);
            return out;
        }
        if (bytes == null) {
            out.message = R.string.scene_import_too_large;
            return out;
        }
        try {
            if (sha != null && !sha.equalsIgnoreCase(ScenePackage.sha256(bytes))) {
                throw new ScenePackage.Refused(ScenePackage.Reason.MISMATCH);
            }
            out.contents = ScenePackage.read(new ByteArrayInputStream(bytes), BuildConfig.VERSION_NAME);
        } catch (ScenePackage.Refused e) {
            out.message = message(e.reason);
            return out;
        } catch (IOException e) {
            return out;
        }
        out.poster = poster(out.contents.poster);
        return out;
    }

    @Nullable
    private static byte[] readCapped(@NonNull InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            if (out.size() > MAX_PACKAGE_BYTES) return null;
        }
        return out.toByteArray();
    }

    /** The poster scaled down for the card; null when absent, unreadable or past the pixel cap. */
    @Nullable
    static Bitmap poster(@Nullable byte[] bytes) {
        if (bytes == null) return null;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0
            || (long) bounds.outWidth * bounds.outHeight > MAX_POSTER_PIXELS) {
            return null;
        }
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = 1;
        // Down to the card's width, and never more than four times that on the long side.
        int shorter = Math.min(bounds.outWidth, bounds.outHeight);
        int longer = Math.max(bounds.outWidth, bounds.outHeight);
        while (shorter / (o.inSampleSize * 2) >= POSTER_WIDTH_PX
            || longer / o.inSampleSize > 4 * POSTER_WIDTH_PX) {
            o.inSampleSize *= 2;
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
    }

    static int message(@NonNull ScenePackage.Reason reason) {
        switch (reason) {
            case NOT_A_PACKAGE: return R.string.scene_import_not_a_scene;
            case UNKNOWN_ENTRY: return R.string.scene_import_unknown_entry;
            case TOO_LARGE: return R.string.scene_import_too_large;
            case NEEDS_NEWER: return R.string.scene_import_needs_newer;
            case MISMATCH: return R.string.scene_import_mismatch;
            case BAD_SCENE:
            default: return R.string.scene_import_unreadable;
        }
    }

    private void refuse(int message) {
        mDialog = new MaterialAlertDialogBuilder(this)
            .setTitle(R.string.scene_import_title)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok, null)
            .setOnDismissListener(d -> finish())
            .show();
    }

    private void preview(@NonNull ScenePackage.Contents c, @Nullable Bitmap poster) {
        View body = getLayoutInflater().inflate(R.layout.scene_import_card, null, false);
        ImageView image = body.findViewById(R.id.scene_import_poster);
        if (poster != null) image.setImageBitmap(poster);
        else image.setVisibility(View.GONE);
        line(body.findViewById(R.id.scene_import_tagline), c.scene.tagline);
        List<String> about = new ArrayList<>();
        if (!c.scene.author.isEmpty()) about.add(getString(R.string.scene_import_by, c.scene.author));
        if (!c.scene.credit.isEmpty()) about.add(c.scene.credit);
        if (!c.scene.licence.isEmpty()) about.add(getString(R.string.scene_import_licence, c.scene.licence));
        line(body.findViewById(R.id.scene_import_about), android.text.TextUtils.join("\n", about));
        mDialog = new MaterialAlertDialogBuilder(this)
            .setTitle(c.scene.name)
            .setView(body)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.scene_import_add, (d, w) -> add(c))
            .setOnDismissListener(d -> {
                if (!mAdding) finish();
            })
            .show();
    }

    private static void line(@NonNull TextView view, @NonNull String text) {
        view.setText(text);
        view.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /**
     * Saves the scene as the user's own shader once it builds here. A pick answers with it; else
     * it becomes the wallpaper, or, drawn over a photo with none to take, its editor opens so the
     * Photo row can pick one.
     */
    private void add(@NonNull ScenePackage.Contents c) {
        mAdding = true;
        final Context app = getApplicationContext();
        final boolean pick = getIntent().getBooleanExtra(EXTRA_PICK, false);
        IO.execute(() -> {
            String saved = null;
            try {
                if (ShaderCheck.run(c.source).isEmpty()) saved = store(app, c);
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Adding the scene failed", e);
            }
            final String id = saved;
            final boolean needsPhoto = id != null && c.scene.overPhoto
                && ShaderStore.readMeta(app, id).texture == null;
            final boolean isHome = !pick && WallpaperSlots.launcherIsHomeApp(app);
            final boolean alsoPhone = !pick && WallpaperSlots.alsoSetPhone(app);
            mMain.post(() -> {
                if (id == null) {
                    mAdding = false;
                    if (!isFinishing() && !isDestroyed()) refuse(R.string.scene_import_does_not_build);
                    return;
                }
                if (pick) {
                    setResult(RESULT_OK, new Intent().putExtra(RESULT_ID, id).putExtra(RESULT_NEEDS_PHOTO, needsPhoto));
                    finish();
                } else if (needsPhoto) {
                    startActivity(com.termux.app.surfaces.AppearanceEditorEntry.shaderIntent(this, id, false));
                    finish();
                } else {
                    LiveWallpaperApplier.useMotion(this, WallpaperMotion.shader(id), isHome, alsoPhone, result -> {
                        // Added either way; what the phone refused is said instead of "added".
                        CharSequence said = result == LiveWallpaperApplier.Result.FAILED
                            ? app.getString(R.string.wallpaper_picker_apply_failed)
                            : result == LiveWallpaperApplier.Result.STILL_FAILED
                                ? app.getString(R.string.live_still_failed)
                                : app.getString(R.string.scene_import_added, c.scene.name);
                        Toast.makeText(app, said, Toast.LENGTH_SHORT).show();
                        finish();
                    });
                }
            });
        });
    }

    /**
     * Saves {@code c} as a new shader under a name no other shader has; a scene drawn over the
     * photo takes Home's, with its framing. Null, with nothing left behind, when a write fails.
     */
    @WorkerThread
    @Nullable
    static String store(@NonNull Context app, @NonNull ScenePackage.Contents c) {
        String id = ShaderStore.newId();
        try {
            List<String> names = new ArrayList<>();
            for (ShaderStore.Entry e : ShaderStore.list(app)) names.add(e.name);
            String given = c.scene.name.trim();
            if (given.length() > ShaderEditorLogic.MAX_NAME) given = given.substring(0, ShaderEditorLogic.MAX_NAME).trim();
            String name = ShaderEditorLogic.uniqueName(given, names);
            String photo = null;
            if (c.scene.overPhoto) {
                File home = WallpaperSlots.homePhoto(app);
                if (home != null && home.isFile()) {
                    try {
                        photo = ShaderStore.importTexture(app, id, Uri.fromFile(home), "home-" + home.getName(),
                            null, null);
                        FramedPicture.carryFraming(home, new File(ShaderStore.shaderDir(app, id), photo));
                    } catch (IOException | RuntimeException e) {
                        // Saved without one: its editor opens for the Photo row.
                        Logger.logStackTraceWithMessage(LOG_TAG, "Copying the Home photo failed", e);
                        photo = null;
                    }
                }
            }
            ShaderStore.Meta m = c.scene.meta();
            ShaderStore.writeSource(app, id, c.source);
            ShaderStore.writeMeta(app, id, new ShaderStore.Meta(name, m.quality, m.rateHz, photo, null,
                m.keepMoving, m.knobs, m.about));
            return id;
        } catch (IOException | RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Saving the scene failed", e);
            ShaderStore.delete(app, id);
            return null;
        }
    }
}
