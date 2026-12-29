package com.termux.app.assistant;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.graphics.Outline;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.assistant.agent.AgentImage;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;

/**
 * The pictures a question is sent with: picked from the phone's own picker, copied to a file of the app's while
 * they wait in the field, and shown small there and in the thread. All reading is off the main thread.
 */
final class AssistantPictures {
    /** As many go with one question. */
    static final int MOST = 8;
    private static final int MOST_SIDE = 2000;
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
    @Nullable private ActivityResultLauncher<PickVisualMediaRequest> picker;

    /** {@code px}: the side of the largest it shows. */
    AssistantPictures(@NonNull Context context, int px, @NonNull Executor io) {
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

    /** A picture picked before a restart of the activity still comes. */
    void listen(@Nullable ComponentActivity activity, @NonNull Listener listener) {
        if (activity == null) return;
        picker = activity.getActivityResultRegistry().register("assistant_pictures",
            new ActivityResultContracts.PickMultipleVisualMedia(MOST), uris -> {
                if (uris != null && !uris.isEmpty()) take(uris, listener);
            });
    }

    /** Whether one of {@code files} is still on its way. */
    boolean takes(@NonNull List<File> files) {
        for (File file : files) if (taking.contains(file.getPath())) return true;
        return false;
    }

    /** False when there is no picker to open. */
    boolean pick() {
        if (picker == null) return false;
        try {
            picker.launch(new PickVisualMediaRequest.Builder().setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE).build());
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

    /** On a thread of its own: one that lies online comes at the network's speed, and the page's reading does not wait for it. */
    @VisibleForTesting
    void take(@NonNull List<Uri> uris, @NonNull Listener listener) {
        File folder = new File(app.getCacheDir(), "assistant/pictures");
        List<File> files = new ArrayList<>();
        for (int i = 0; i < uris.size(); i++) {
            files.add(new File(folder, UUID.randomUUID().toString()));
            taking.add(files.get(i).getPath());
        }
        listener.onPicked(files);
        Thread thread = new Thread(() -> {
            clearOld(folder);
            for (int i = 0; i < files.size(); i++) {
                File file = files.get(i);
                boolean read = false;
                try {
                    take(uris.get(i), file);
                    read = true;
                } catch (IOException | RuntimeException | OutOfMemoryError e) {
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
        }, "assistant-pictures");
        thread.setDaemon(true);
        thread.start();
    }

    private void take(@NonNull Uri uri, @NonNull File file) throws IOException {
        File folder = file.getParentFile();
        if (!folder.isDirectory() && !folder.mkdirs() && !folder.isDirectory()) throw new IOException("Cannot make " + folder);
        try (InputStream in = app.getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(file)) {
            if (in == null) throw new IOException("Nothing to read");
            byte[] buffer = new byte[64 * 1024];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        }
        if (AgentImage.mimeOf(file) != null) return;
        // A kind the agent does not send, as many phones' own photos are (HEIC): it becomes one that it does.
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P) throw new IOException("Not a picture that can be read");
        Bitmap bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file), (decoder, info, source) -> {
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            int most = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
            if (most > MOST_SIDE) decoder.setTargetSize(Math.max(1, info.getSize().getWidth() * MOST_SIDE / most),
                Math.max(1, info.getSize().getHeight() * MOST_SIDE / most));
        });
        try (OutputStream out = new FileOutputStream(file)) {
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)) throw new IOException("Not a picture that can be kept");
        }
    }

    /** What was picked and never sent; a sent one has a copy in its chat. */
    private static void clearOld(@NonNull File folder) {
        File[] all = folder.listFiles();
        long before = System.currentTimeMillis() - KEPT_MS;
        //noinspection ResultOfMethodCallIgnored
        if (all != null) for (File each : all) if (each.lastModified() < before) each.delete();
    }

    // ------------------------------------------------------------------------------- showing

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

    /** A message's pictures, side by side over its words; more than fit are scrolled to. */
    static final class Strip extends HorizontalScrollView {
        static final float SIDE_DP = 112f;
        private final LinearLayout row;
        @NonNull private List<String> paths = Collections.emptyList();

        Strip(@NonNull Context context) {
            super(context);
            setHorizontalScrollBarEnabled(false);
            setVisibility(GONE);
            row = new LinearLayout(context);
            addView(row);
        }

        void bind(@NonNull List<String> paths, @NonNull BiConsumer<ImageView, String> show, int empty) {
            AssistantUi.setVisible(this, !paths.isEmpty());
            if (paths.equals(this.paths)) return;
            this.paths = paths;
            row.removeAllViews();
            int side = AssistantUi.dp(this, SIDE_DP);
            for (int i = 0; i < paths.size(); i++) {
                ImageView thumb = thumb(getContext(), 16f);
                thumb.setBackgroundColor(empty);
                thumb.setContentDescription(getContext().getString(com.termux.R.string.assistant_picture));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(side, side);
                if (i > 0) lp.setMarginStart(AssistantUi.dp(this, 6));
                row.addView(thumb, lp);
                show.accept(thumb, paths.get(i));
            }
        }

        @NonNull
        static LinearLayout.LayoutParams under(@NonNull Context context) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = AssistantUi.dp(context, 6);
            return lp;
        }
    }
}
