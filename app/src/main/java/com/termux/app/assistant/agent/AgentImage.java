package com.termux.app.assistant.agent;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.media.ExifInterface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * A picture of a chat: a copy of its own in the app's folder, small enough for a service to take. A chat
 * keeps where it lies, never its bytes, which are read for each request that carries it. Any other file a
 * question was sent with is one too ({@link #asFile}): that lies in the chat's folder, and the model is told where.
 */
public final class AgentImage {
    /** The longest side and the most bytes of a picture as it is sent. */
    static final int MOST_SIDE = 2000;
    static final int MOST_BYTES = 3_000_000;
    /** The most pixels held in memory while one is made smaller. */
    private static final int MOST_PIXELS = 16_000_000;
    /**
     * The most of picture files one request carries. Their text is copied several times on its way out, in the
     * launcher's process, and services refuse a request of tens of megabytes.
     */
    static final long REQUEST_MOST_BYTES = 12_000_000;
    /** On a message: its pictures. Never sent: {@link #attach} puts them where a service takes them. */
    static final String IMAGES = "_tai_images";
    static final String UNSEEN = "(image not shown: this model takes no images)";
    static final String GONE = "(an image is no longer there)";
    private static final String FROM_TOOLS = "Attached image(s) from tool result:";

    /** On a stored one that is told by its path. */
    private static final String AS_FILE = "file";

    @NonNull public final String path;
    @NonNull public final String mime;
    /** Its bytes are not sent: the model is told its path ({@link #told}). */
    public final boolean asFile;

    public AgentImage(@NonNull String path, @NonNull String mime) {
        this(path, mime, false);
    }

    private AgentImage(@NonNull String path, @NonNull String mime, boolean asFile) {
        this.path = path;
        this.mime = mime;
        this.asFile = asFile;
    }

    /** {@code file}, which is told by its path. */
    @NonNull
    public static AgentImage file(@NonNull File file) {
        return new AgentImage(file.getPath(), "", true);
    }

    /** Those of {@code all} whose bytes are sent. */
    @NonNull
    static List<AgentImage> sent(@NonNull List<AgentImage> all) {
        List<AgentImage> out = new ArrayList<>();
        for (AgentImage each : all) if (!each.asFile) out.add(each);
        return out;
    }

    /** {@code text}, and after it where the others of {@code all} lie. */
    @NonNull
    static String told(@NonNull String text, @NonNull List<AgentImage> all) {
        StringBuilder out = new StringBuilder(text);
        for (AgentImage each : all) if (each.asFile) out.append("\n\nAttached file: ").append(each.path);
        return out.toString();
    }

    @NonNull
    public static JSONArray toJson(@NonNull List<AgentImage> images) {
        JSONArray out = new JSONArray();
        try {
            for (AgentImage image : images) {
                JSONObject each = new JSONObject().put("path", image.path).put("mime", image.mime);
                out.put(image.asFile ? each.put(AS_FILE, true) : each);
            }
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return out;
    }

    @NonNull
    public static List<AgentImage> read(@Nullable JSONArray images) {
        if (images == null || images.length() == 0) return Collections.emptyList();
        List<AgentImage> out = new ArrayList<>();
        for (int i = 0; i < images.length(); i++) {
            JSONObject each = images.optJSONObject(i);
            if (each != null) out.add(new AgentImage(each.optString("path"), each.optString("mime"), each.optBoolean(AS_FILE)));
        }
        return out;
    }

    /** As stored text; empty or unreadable for none. */
    @NonNull
    public static List<AgentImage> read(@Nullable String json) {
        if (json == null || json.isEmpty()) return Collections.emptyList();
        try {
            return read(new JSONArray(json));
        } catch (JSONException e) {
            return Collections.emptyList();
        }
    }

    /** What kind of picture the file's first bytes make it, among those read here; null for none. */
    @Nullable
    public static String mimeOf(@NonNull File file) throws IOException {
        String said = head(file);
        if (said.startsWith("\u0089PNG\r\n")) return "image/png";
        if (said.startsWith("\u00ff\u00d8\u00ff")) return "image/jpeg";
        if (said.startsWith("GIF87a") || said.startsWith("GIF89a")) return "image/gif";
        if (said.startsWith("RIFF") && said.startsWith("WEBP", 8)) return "image/webp";
        // Two letters begin many a text: a bitmap also has noughts in the place its header keeps free.
        if (said.startsWith("BM") && said.length() >= 10 && said.startsWith("\0\0\0\0", 6)) return "image/bmp";
        return null;
    }

    /** The file's first bytes, a letter each. */
    private static String head(File file) throws IOException {
        byte[] head = new byte[18];
        int n = 0;
        try (InputStream in = new FileInputStream(file)) {
            for (int read; n < head.length && (read = in.read(head, n, head.length - n)) > 0; ) n += read;
        }
        return new String(head, 0, n, java.nio.charset.StandardCharsets.ISO_8859_1);
    }

    /** What a file of the kinds many phones keep their photos in (HEIC, AVIF) says of itself, after "ftyp". */
    private static final List<String> PHONE_KINDS = java.util.Arrays.asList("heic", "heix", "heim", "heis", "hevc", "hevx", "mif1", "msf1", "avif", "avis");

    /** Whether the file is a picture of a kind no service takes but this phone can read, so that {@link #copy} makes a JPEG of it. */
    @androidx.annotation.ChecksSdkIntAtLeast(api = android.os.Build.VERSION_CODES.P)
    private static boolean isPhoneKind(File file) throws IOException {
        String said = head(file);
        return android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P && said.length() >= 12
            && said.startsWith("ftyp", 4) && PHONE_KINDS.contains(said.substring(8, 12));
    }

    /** Whether {@link #copy} can be asked for a copy of {@code file}. */
    public static boolean isPicture(@NonNull File file) throws IOException {
        return file.isFile() && (mimeOf(file) != null || isPhoneKind(file));
    }

    @androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.P)
    private static Bitmap decoded(File file) throws IOException {
        // It turns the picture upright itself.
        return android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(file), (decoder, info, source) -> {
            decoder.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
            int width = info.getSize().getWidth(), height = info.getSize().getHeight(), most = Math.max(width, height);
            if (most > MOST_SIDE) decoder.setTargetSize(Math.max(1, width * MOST_SIDE / most), Math.max(1, height * MOST_SIDE / most));
        });
    }

    /**
     * A copy of {@code source} in {@code folder}, turned upright and within {@link #MOST_SIDE} and
     * {@link #MOST_BYTES}. One at a time: each may take much memory.
     */
    @NonNull
    public static synchronized AgentImage copy(@NonNull File source, @NonNull File folder) throws IOException {
        String mime = source.isFile() ? mimeOf(source) : null;
        if (mime == null && source.isFile() && isPhoneKind(source)) return kept(decoded(source), false, folder);
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        if (mime != null) BitmapFactory.decodeFile(source.getPath(), bounds);
        if (mime == null || bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new IOException(source + " is not an image that can be read.");
        make(folder);
        int turned = mime.equals("image/jpeg") ? turned(source) : ExifInterface.ORIENTATION_NORMAL;
        boolean asItIs = !mime.equals("image/bmp") && turned <= ExifInterface.ORIENTATION_NORMAL && source.length() <= MOST_BYTES
            && Math.max(bounds.outWidth, bounds.outHeight) <= MOST_SIDE;
        if (asItIs) {
            File copy = new File(folder, UUID.randomUUID() + "." + mime.substring("image/".length()));
            try (InputStream in = new FileInputStream(source); OutputStream out = new FileOutputStream(copy)) {
                byte[] buffer = new byte[64 * 1024];
                for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            }
            return new AgentImage(copy.getPath(), mime);
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample(bounds.outWidth, bounds.outHeight);
        Bitmap decoded = BitmapFactory.decodeFile(source.getPath(), options);
        if (decoded == null) throw new IOException(source + " is not an image that can be read.");
        float scale = Math.min(1f, MOST_SIDE / (float) Math.max(decoded.getWidth(), decoded.getHeight()));
        Matrix matrix = upright(turned);
        matrix.preScale(scale, scale);
        Bitmap bitmap = Bitmap.createBitmap(decoded, 0, 0, decoded.getWidth(), decoded.getHeight(), matrix, true);
        return kept(bitmap, !mime.equals("image/jpeg") && bitmap.hasAlpha(), folder);
    }

    private static void make(File folder) throws IOException {
        if (!folder.isDirectory() && !folder.mkdirs() && !folder.isDirectory()) throw new IOException("Cannot make " + folder);
    }

    /** {@code bitmap} in a file of its own in {@code folder}, within {@link #MOST_BYTES}. */
    private static AgentImage kept(Bitmap bitmap, boolean png, File folder) throws IOException {
        make(folder);
        String name = UUID.randomUUID().toString();
        while (true) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            bitmap.compress(png ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, 85, out);
            if (out.size() <= MOST_BYTES) {
                File copy = new File(folder, name + (png ? ".png" : ".jpeg"));
                try (OutputStream to = new FileOutputStream(copy)) {
                    out.writeTo(to);
                }
                return new AgentImage(copy.getPath(), png ? "image/png" : "image/jpeg");
            }
            if (png) {
                // Too much for a picture with holes: the holes are filled.
                png = false;
                Bitmap flat = Bitmap.createBitmap(bitmap.getWidth(), bitmap.getHeight(), Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(flat);
                canvas.drawColor(Color.WHITE);
                canvas.drawBitmap(bitmap, 0, 0, null);
                bitmap = flat;
            } else {
                bitmap = Bitmap.createScaledBitmap(bitmap, Math.max(1, bitmap.getWidth() * 3 / 4), Math.max(1, bitmap.getHeight() * 3 / 4), true);
            }
        }
    }

    /** The power of two to decode by: no smaller than what is sent, and never more pixels than are held. */
    static int sample(int width, int height) {
        int sample = 1;
        while (Math.max(width, height) / (sample * 2) >= MOST_SIDE || (long) (width / sample) * (height / sample) > MOST_PIXELS) sample *= 2;
        return sample;
    }

    private static int turned(@NonNull File jpeg) throws IOException {
        return new ExifInterface(jpeg.getPath()).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
    }

    /** {@code decoded} as {@code file} says it is held: a camera's picture may lie on its side in its file. */
    @NonNull
    public static Bitmap upright(@NonNull Bitmap decoded, @NonNull File file) {
        try {
            int turned = "image/jpeg".equals(mimeOf(file)) ? turned(file) : ExifInterface.ORIENTATION_NORMAL;
            if (turned <= ExifInterface.ORIENTATION_NORMAL) return decoded;
            return Bitmap.createBitmap(decoded, 0, 0, decoded.getWidth(), decoded.getHeight(), upright(turned), true);
        } catch (IOException e) {
            return decoded;
        }
    }

    private static Matrix upright(int orientation) {
        Matrix matrix = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                matrix.setScale(-1, 1);
                break;
            case ExifInterface.ORIENTATION_ROTATE_180:
                matrix.setRotate(180);
                break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                matrix.setScale(1, -1);
                break;
            case ExifInterface.ORIENTATION_TRANSPOSE:
                matrix.setRotate(90);
                matrix.postScale(-1, 1);
                break;
            case ExifInterface.ORIENTATION_ROTATE_90:
                matrix.setRotate(90);
                break;
            case ExifInterface.ORIENTATION_TRANSVERSE:
                matrix.setRotate(270);
                matrix.postScale(-1, 1);
                break;
            case ExifInterface.ORIENTATION_ROTATE_270:
                matrix.setRotate(270);
                break;
            default:
                break;
        }
        return matrix;
    }

    /**
     * The messages of a request with their pictures where chat completions take them, as pi does it: a
     * question carries its own, and those of a step's results follow them in a message of the user's, since a
     * result is text alone. A model that takes none is told one was there.
     */
    @NonNull
    static JSONArray attach(@NonNull JSONArray messages, boolean takes) throws JSONException {
        JSONArray out = new JSONArray();
        List<JSONObject> fromTools = new ArrayList<>();
        int tooMany = takes ? tooMany(messages) : 0;
        for (int i = 0; i < messages.length(); i++) {
            JSONObject message = messages.getJSONObject(i);
            String role = message.optString("role");
            List<AgentImage> images = read(message.optJSONArray(IMAGES));
            if (!images.isEmpty()) {
                JSONObject copy = new JSONObject();
                for (java.util.Iterator<String> keys = message.keys(); keys.hasNext(); ) {
                    String key = keys.next();
                    if (!IMAGES.equals(key)) copy.put(key, message.get(key));
                }
                message = copy;
                if (!takes) message.put("content", message.optString("content") + "\n" + UNSEEN);
                if (tooMany > 0) {
                    int left = Math.min(tooMany, images.size());
                    tooMany -= left;
                    images = images.subList(left, images.size());
                    message.put("content", message.optString("content") + "\n" + AgentTranscript.OLD_IMAGE);
                }
            }
            if ("tool".equals(role)) {
                out.put(message);
                if (takes) for (AgentImage image : images) fromTools.add(part(image));
                continue;
            }
            boolean asks = "user".equals(role);
            if (!fromTools.isEmpty() || asks && takes && !images.isEmpty()) {
                JSONArray content = new JSONArray();
                if (!fromTools.isEmpty()) {
                    content.put(text(FROM_TOOLS));
                    for (JSONObject part : fromTools) content.put(part);
                    fromTools.clear();
                    // Two of the user's in a row are refused by some services: what they said joins these.
                    if (!asks) out.put(new JSONObject().put("role", "user").put("content", content));
                }
                if (asks) {
                    if (!message.optString("content").isEmpty()) content.put(text(message.optString("content")));
                    for (AgentImage image : takes ? images : Collections.<AgentImage>emptyList()) content.put(part(image));
                    message = new JSONObject().put("role", "user").put("content", content);
                }
            }
            out.put(message);
        }
        if (!fromTools.isEmpty()) {
            JSONArray content = new JSONArray().put(text(FROM_TOOLS));
            for (JSONObject part : fromTools) content.put(part);
            out.put(new JSONObject().put("role", "user").put("content", content));
        }
        return out;
    }

    /** How many of the oldest pictures are left out, so that those sent come to no more than a request carries. */
    private static int tooMany(JSONArray messages) throws JSONException {
        List<AgentImage> all = new ArrayList<>();
        for (int i = 0; i < messages.length(); i++) all.addAll(read(messages.getJSONObject(i).optJSONArray(IMAGES)));
        long bytes = 0;
        for (int i = all.size() - 1; i >= 0; i--) {
            bytes += new File(all.get(i).path).length();
            if (bytes > REQUEST_MOST_BYTES) return i + 1;
        }
        return 0;
    }

    private static JSONObject text(String text) throws JSONException {
        return new JSONObject().put("type", "text").put("text", text);
    }

    private static JSONObject part(AgentImage image) throws JSONException {
        File file = new File(image.path);
        if (file.isFile() && file.length() <= MOST_BYTES) {
            try (InputStream in = new FileInputStream(file)) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream((int) file.length());
                byte[] buffer = new byte[64 * 1024];
                for (int n; (n = in.read(buffer)) > 0; ) bytes.write(buffer, 0, n);
                return new JSONObject().put("type", "image_url").put("image_url", new JSONObject()
                    .put("url", "data:" + image.mime + ";base64," + Base64.getEncoder().encodeToString(bytes.toByteArray())));
            } catch (IOException ignored) {
                // Told as gone.
            }
        }
        return text(GONE);
    }
}
