package com.termux.app.assistant;

import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.ProviderInfo;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Outline;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.webkit.MimeTypeMap;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.graphics.ColorUtils;
import androidx.core.widget.ImageViewCompat;

import com.termux.R;
import com.termux.app.assistant.agent.AgentImage;
import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * The files a question is sent with: picked in Android's own picker or shared from another app, copied to a file of
 * the app's while they wait in the field, and shown there and in the thread: a picture small, any other file by its
 * name. All reading is off the main thread.
 */
final class AssistantAttachments {
    /** As many go with one question. */
    static final int MOST = 8;
    private static final long KEPT_MS = 24L * 60 * 60 * 1000;

    private final Context app;
    private final Executor io;
    private final int px;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LruCache<String, Bitmap> held = new LruCache<String, Bitmap>(12 << 20) {
        @Override protected int sizeOf(String path, Bitmap bitmap) { return bitmap.getByteCount(); }
    };
    /** The files on their way, and the view that shows each once it is there; main only. */
    private final Set<String> taking = new HashSet<>();
    private final Map<String, ImageView> waiting = new HashMap<>();
    /** So many times files were picked whose names are still being asked for; main only. */
    private int naming;
    @Nullable private ActivityResultLauncher<String> picker;

    /** {@code px}: the side of the largest it shows. */
    AssistantAttachments(@NonNull Context context, int px, @NonNull Executor io) {
        app = context.getApplicationContext();
        this.px = px;
        this.io = io;
    }

    // ------------------------------------------------------------------------------- picking

    /** Told on main of what was picked. */
    interface Listener {
        /** These come: each is there once {@link #onTaken} says so. */
        void onPicked(@NonNull List<File> files);

        /** The file is there now, or never will be. */
        void onTaken(@NonNull File file, boolean read);
    }

    /** A file picked before a restart of the activity still comes. */
    void listen(@Nullable ComponentActivity activity, @NonNull Consumer<List<Uri>> picked) {
        if (activity == null) return;
        picker = activity.getActivityResultRegistry().register("assistant_files",
            new ActivityResultContracts.GetMultipleContents(), uris -> {
                if (uris != null && !uris.isEmpty()) picked.accept(uris);
            });
    }

    /** Whether one of {@code files} is still on its way, or one more is. */
    boolean takes(@NonNull List<File> files) {
        if (naming > 0) return true;
        for (File file : files) if (taking.contains(file.getPath())) return true;
        return false;
    }

    /** False when there is no picker to open. */
    boolean pick() {
        if (picker == null) return false;
        try {
            picker.launch("*/*");
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    void release() {
        if (picker != null) picker.unregister();
        picker = null;
        waiting.clear();
        held.evictAll();
    }

    /**
     * Takes a copy of each, on a thread of its own: one that lies online comes at the network's speed, and the page's
     * reading does not wait for it. Its app is asked for the names there too, so they come a moment later.
     */
    void take(@NonNull List<Uri> uris, @NonNull Listener listener) {
        naming++;
        Thread thread = new Thread(() -> {
            File folder = new File(app.getCacheDir(), "assistant/attached");
            clearOld(folder);
            List<File> files = new ArrayList<>();
            // Each in a folder of its own: two may have one name.
            for (Uri uri : uris) files.add(new File(new File(folder, UUID.randomUUID().toString()), nameOf(uri)));
            main.post(() -> {
                naming--;
                for (File file : files) taking.add(file.getPath());
                listener.onPicked(files);
            });
            for (int i = 0; i < files.size(); i++) {
                File file = files.get(i);
                boolean read = false;
                try {
                    take(uris.get(i), file);
                    read = true;
                } catch (IOException | RuntimeException e) {
                    //noinspection ResultOfMethodCallIgnored
                    file.delete();
                }
                boolean there = read;
                main.post(() -> {
                    taking.remove(file.getPath());
                    ImageView view = waiting.remove(file.getPath());
                    if (there && view != null && file.getPath().equals(view.getTag())) show(view, file.getPath());
                    listener.onTaken(file, there);
                });
            }
        }, "assistant-files");
        thread.setDaemon(true);
        thread.start();
    }

    /** What its app calls the file, with an ending where that has none and its kind is known. */
    @NonNull
    private String nameOf(@NonNull Uri uri) {
        String name = null, type = null;
        try (Cursor row = app.getContentResolver().query(uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (row != null && row.moveToFirst()) name = row.getString(0);
        } catch (RuntimeException ignored) {
            // Its app says no name: the address has one.
        }
        try {
            type = app.getContentResolver().getType(uri);
        } catch (RuntimeException ignored) {
        }
        if (name == null || name.trim().isEmpty()) name = uri.getLastPathSegment();
        // A document's address ends in a path of its app's.
        if (name != null) name = name.substring(name.lastIndexOf('/') + 1);
        name = AttachedCopies.nameOf(name == null ? "" : name);
        if (type == null || name.indexOf('.', 1) > 0) return name;
        String ending = MimeTypeMap.getSingleton().getExtensionFromMimeType(type);
        if (ending == null && type.startsWith("image/")) ending = "jpg";
        return ending == null ? name : AttachedCopies.nameOf(name + "." + ending);
    }

    private void take(@NonNull Uri uri, @NonNull File file) throws IOException {
        if (!isTheirs(uri)) throw new IOException("Not a file of the user's");
        File folder = file.getParentFile();
        if (!folder.isDirectory() && !folder.mkdirs() && !folder.isDirectory()) throw new IOException("Cannot make " + folder);
        try (InputStream in = app.getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(file)) {
            if (in == null) throw new IOException("Nothing to read");
            byte[] buffer = new byte[64 * 1024];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        }
    }

    /**
     * Whether {@code uri} may be read for who asks. This app reads its own settings, keys and chats, which the app that
     * shared the address may not: of its own files only those in the user's home and in the prefix are taken.
     */
    @VisibleForTesting
    boolean isTheirs(@NonNull Uri uri) {
        String scheme = uri.getScheme(), path;
        if (ContentResolver.SCHEME_FILE.equals(scheme)) {
            path = uri.getPath();
        } else if (ContentResolver.SCHEME_CONTENT.equals(scheme)) {
            String authority = uri.getAuthority();
            // The user another of the phone's belongs to is written before it.
            if (authority != null) authority = authority.substring(authority.lastIndexOf('@') + 1);
            ProviderInfo provider = authority == null ? null : app.getPackageManager().resolveContentProvider(authority, 0);
            if (provider == null || !app.getPackageName().equals(provider.packageName)) return true;
            if (!TermuxConstants.TERMUX_PACKAGE_NAME.concat(".documents").equals(authority) || !DocumentsContract.isDocumentUri(app, uri)) return false;
            // Its documents are told by their paths.
            path = DocumentsContract.getDocumentId(uri);
        } else {
            return false;
        }
        if (path == null) return false;
        try {
            // Asked of the folders themselves, not of their names: Android has two for the app's own, and neither is a link.
            for (File at = new File(path).getCanonicalFile(); at != null; at = at.getParentFile()) {
                if (isSame(at, new File(TermuxConstants.TERMUX_HOME_DIR_PATH)) || isSame(at, new File(TermuxConstants.TERMUX_PREFIX_DIR_PATH))) return true;
                if (isSame(at, app.getDataDir()) || isSame(at, app.createDeviceProtectedStorageContext().getDataDir())) return false;
            }
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean isSame(@NonNull File one, @NonNull File other) {
        try {
            return Files.isSameFile(one.toPath(), other.toPath());
        } catch (IOException e) {
            // One of them is not there.
            return false;
        }
    }

    /** What was picked and never sent; a sent one has a copy in its chat. */
    private static void clearOld(@NonNull File folder) {
        File[] all = folder.listFiles();
        long before = System.currentTimeMillis() - KEPT_MS;
        if (all == null) return;
        for (File each : all) {
            if (each.lastModified() >= before) continue;
            File[] in = each.listFiles();
            //noinspection ResultOfMethodCallIgnored
            if (in != null) for (File file : in) file.delete();
            //noinspection ResultOfMethodCallIgnored
            each.delete();
        }
    }

    // ------------------------------------------------------------------------------- showing

    private static final Set<String> PICTURES = new HashSet<>(Arrays.asList("png", "jpg", "jpeg", "gif", "webp", "bmp", "heic", "heif", "avif"));

    /** Whether the file at {@code path} is shown as a picture, by its name's ending. */
    static boolean isPicture(@NonNull String path) {
        return PICTURES.contains(path.substring(path.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT));
    }

    /** The picture at {@code path} in {@code view}: at once when it is held, else once it is read. */
    void show(@NonNull ImageView view, @NonNull String path) {
        view.setTag(path);
        Bitmap now = held.get(path);
        view.setImageBitmap(now);
        if (now != null) return;
        if (taking.contains(path)) {
            waiting.put(path, view);
            return;
        }
        io.execute(() -> {
            Bitmap read = read(path);
            if (read == null) return;
            main.post(() -> {
                held.put(path, read);
                if (path.equals(view.getTag())) view.setImageBitmap(read);
            });
        });
    }

    @Nullable
    private Bitmap read(@NonNull String path) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, options);
        int least = Math.min(options.outWidth, options.outHeight), sample = 1;
        if (least <= 0) return null;
        while (least / (sample * 2) >= px) sample *= 2;
        options.inJustDecodeBounds = false;
        options.inSampleSize = sample;
        try {
            Bitmap read = BitmapFactory.decodeFile(path, options);
            return read == null ? null : AgentImage.upright(read, new File(path));
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    /** An empty picture of {@code dp} a side with round corners. */
    @NonNull
    static ImageView thumb(@NonNull Context context, float cornerDp) {
        ImageView view = new ImageView(context);
        view.setScaleType(ImageView.ScaleType.CENTER_CROP);
        float corner = AssistantUi.dp(context, cornerDp);
        view.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline outline) { outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), corner); }
        });
        view.setClipToOutline(true);
        return view;
    }

    /** What stands on the chip of a file: its mark and its name, cut in the middle, as its ending tells its kind. */
    static void name(@NonNull TextView words, @NonNull String path) {
        words.setSingleLine(true);
        words.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        words.setText(new File(path).getName());
    }

    /** A message's files, side by side over its words; more than fit are scrolled to. */
    static final class Strip extends HorizontalScrollView {
        static final float SIDE_DP = 112f;
        private static final float FILE_DP = 48f, FILE_MOST_DP = 200f;
        private final LinearLayout row;
        @NonNull private List<String> paths = Collections.emptyList();
        @Nullable private AssistantUi.Palette worn;

        Strip(@NonNull Context context) {
            super(context);
            setHorizontalScrollBarEnabled(false);
            setVisibility(GONE);
            row = new LinearLayout(context);
            row.setGravity(Gravity.BOTTOM);
            addView(row);
        }

        /** {@code show} puts a picture in its view, {@code open} opens a file. */
        void bind(@NonNull List<String> paths, @NonNull BiConsumer<ImageView, String> show, @NonNull Consumer<File> open, @NonNull AssistantUi.Palette p) {
            AssistantUi.setVisible(this, !paths.isEmpty());
            if (paths.equals(this.paths) && p == worn) return;
            this.paths = paths;
            worn = p;
            row.removeAllViews();
            for (int i = 0; i < paths.size(); i++) {
                String path = paths.get(i);
                View view = isPicture(path) ? picture(p) : file(path, open, p);
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) view.getLayoutParams();
                if (i > 0) lp.setMarginStart(AssistantUi.dp(this, 6));
                row.addView(view, lp);
                if (view instanceof ImageView) show.accept((ImageView) view, path);
            }
        }

        @NonNull
        private ImageView picture(@NonNull AssistantUi.Palette p) {
            ImageView thumb = thumb(getContext(), 16f);
            thumb.setBackgroundColor(p.surfaceHigh);
            thumb.setContentDescription(getContext().getString(R.string.assistant_picture));
            int side = AssistantUi.dp(this, SIDE_DP);
            thumb.setLayoutParams(new LinearLayout.LayoutParams(side, side));
            return thumb;
        }

        @NonNull
        private View file(@NonNull String path, @NonNull Consumer<File> open, @NonNull AssistantUi.Palette p) {
            Context c = getContext();
            LinearLayout chip = new LinearLayout(c);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            float corner = AssistantUi.dp(c, 16);
            chip.setBackground(new RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(p.onSurface, 40)),
                AssistantUi.fill(p.surfaceHigh, corner), null));
            // After the background, which sets one of its own.
            chip.setPadding(AssistantUi.dp(c, 14), 0, AssistantUi.dp(c, 14), 0);
            ImageView mark = new ImageView(c);
            mark.setImageResource(R.drawable.ic_rl_file);
            mark.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            ImageViewCompat.setImageTintList(mark, ColorStateList.valueOf(p.onSurfaceVariant));
            chip.addView(mark, new LinearLayout.LayoutParams(AssistantUi.dp(c, 20), AssistantUi.dp(c, 20)));
            TextView words = AssistantUi.text(c);
            AssistantUi.type(words, 14f, 20f, false, p.onSurface);
            name(words, path);
            words.setMaxWidth(AssistantUi.dp(c, FILE_MOST_DP));
            LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            wp.setMarginStart(AssistantUi.dp(c, 10));
            chip.addView(words, wp);
            chip.setOnClickListener(v -> open.accept(new File(path)));
            chip.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, AssistantUi.dp(c, FILE_DP)));
            return chip;
        }

        @NonNull
        static LinearLayout.LayoutParams under(@NonNull Context context) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = AssistantUi.dp(context, 6);
            return lp;
        }
    }
}
