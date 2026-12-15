package com.termux.ai;

import androidx.annotation.NonNull;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;

/**
 * What the tap-to-choose encoder found in a photo, kept on disk between taps as
 * {@code objects.bin} in the Layered photo's folder: the encoder runs once per photo (a named step
 * of the make), and each tap reads this file back and runs only the decoder.
 *
 * <p>Three feature maps, in the decoder's input order: the image embedding {@code [1,256,64,64]},
 * the 128 x 128 features {@code [1,64,128,128]} and the 256 x 256 features {@code [1,32,256,256]},
 * 4,194,304 values. They are stored as half floats (the models are half precision themselves):
 * a 60-byte header ({@code SAME}, version, count, four dims each, little endian) then the values,
 * {@value #BYTES} bytes in all. Read and written in fixed 64 KB chunks, so no second copy of the
 * whole file is held.</p>
 */
public final class SamEmbedding {
    /** The file in a Layered photo's folder. */
    public static final String FILE = "objects.bin";
    static final int MAGIC = 0x454D4153; // "SAME" read little endian
    /** 2: made on the CPU only; a version 1 file may hold a GPU run's unusable features. */
    static final int VERSION = 2;

    /** True when {@code file} is a whole features file of this version; anything else is made again. */
    static boolean isCurrent(@androidx.annotation.NonNull java.io.File file) {
        if (!file.isFile() || file.length() != BYTES) return false;
        try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.FileInputStream(file))) {
            byte[] head = new byte[8];
            in.readFully(head);
            java.nio.ByteBuffer buffer = java.nio.ByteBuffer.wrap(head).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            return buffer.getInt() == MAGIC && buffer.getInt() == VERSION;
        } catch (java.io.IOException e) {
            return false;
        }
    }
    /** The three feature maps' shapes, in the decoder's input order. */
    static final int[][] SHAPES = {{1, 256, 64, 64}, {1, 64, 128, 128}, {1, 32, 256, 256}};
    /** Values in all three. */
    public static final int VALUES = 4_194_304;
    /** The file's size: header and half floats. */
    public static final long BYTES = 12L + 16L * 3L + 2L * VALUES;
    private static final int CHUNK = 64 * 1024;

    private SamEmbedding() {}

    /** Elements in {@code shape}. */
    static int elements(@NonNull int[] shape) {
        int n = 1;
        for (int d : shape) n *= d;
        return n;
    }

    /** Writes the encoder's outputs, concatenated in {@link #SHAPES}'s order, to {@code out}. */
    public static void write(@NonNull File out, @NonNull float[] values) throws IOException {
        write(out, values, SHAPES);
    }

    static void write(@NonNull File out, @NonNull float[] values, @NonNull int[][] shapes) throws IOException {
        int total = 0;
        for (int[] shape : shapes) total += elements(shape);
        if (values.length != total) throw new IOException("embedding has " + values.length + " values, not " + total);
        ByteBuffer chunk = ByteBuffer.allocate(CHUNK).order(ByteOrder.LITTLE_ENDIAN);
        try (FileChannel channel = FileChannel.open(out.toPath(), StandardOpenOption.CREATE,
            StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
            chunk.putInt(MAGIC).putInt(VERSION).putInt(shapes.length);
            for (int[] shape : shapes) {
                if (shape.length != 4) throw new IOException("shape is not four dims");
                for (int d : shape) chunk.putInt(d);
            }
            for (float v : values) {
                if (chunk.remaining() < 2) drain(chunk, channel);
                chunk.putShort(SamMath.toHalf(v));
            }
            drain(chunk, channel);
        }
    }

    /** The three feature maps of {@code in}, in {@link #SHAPES}'s order; throws when the file is not one. */
    @NonNull
    public static float[][] read(@NonNull File in) throws IOException {
        return read(in, SHAPES);
    }

    @NonNull
    static float[][] read(@NonNull File in, @NonNull int[][] shapes) throws IOException {
        ByteBuffer chunk = ByteBuffer.allocate(CHUNK).order(ByteOrder.LITTLE_ENDIAN);
        try (FileChannel channel = FileChannel.open(in.toPath(), StandardOpenOption.READ)) {
            long expected = 12L + 16L * shapes.length;
            for (int[] shape : shapes) expected += 2L * elements(shape);
            if (channel.size() != expected) throw new IOException("embedding file is " + channel.size() + " bytes");
            chunk.limit(0);
            fill(chunk, channel);
            if (chunk.getInt() != MAGIC || chunk.getInt() != VERSION || chunk.getInt() != shapes.length) {
                throw new IOException("not an embedding file");
            }
            for (int[] shape : shapes) {
                int[] found = {chunk.getInt(), chunk.getInt(), chunk.getInt(), chunk.getInt()};
                if (!Arrays.equals(found, shape)) throw new IOException("unexpected shape " + Arrays.toString(found));
            }
            float[][] out = new float[shapes.length][];
            for (int t = 0; t < shapes.length; t++) {
                float[] values = new float[elements(shapes[t])];
                for (int i = 0; i < values.length; i++) {
                    if (chunk.remaining() < 2) fill(chunk, channel);
                    values[i] = SamMath.toFloat(chunk.getShort());
                }
                out[t] = values;
            }
            return out;
        }
    }

    /**
     * The three feature maps of {@code in} decoded straight into {@code targets} (one per map, in
     * {@link #SHAPES}'s order, each with room for its map from position 0), so a warm tap holds
     * the features once, in the decoder's own input buffers. Throws when the file is not one.
     */
    public static void readInto(@NonNull File in, @NonNull FloatBuffer[] targets) throws IOException {
        readInto(in, SHAPES, targets);
    }

    static void readInto(@NonNull File in, @NonNull int[][] shapes, @NonNull FloatBuffer[] targets) throws IOException {
        if (targets.length != shapes.length) throw new IOException("expected " + shapes.length + " targets");
        ByteBuffer chunk = ByteBuffer.allocate(CHUNK).order(ByteOrder.LITTLE_ENDIAN);
        try (FileChannel channel = FileChannel.open(in.toPath(), StandardOpenOption.READ)) {
            long expected = 12L + 16L * shapes.length;
            for (int[] shape : shapes) expected += 2L * elements(shape);
            if (channel.size() != expected) throw new IOException("embedding file is " + channel.size() + " bytes");
            chunk.limit(0);
            fill(chunk, channel);
            if (chunk.getInt() != MAGIC || chunk.getInt() != VERSION || chunk.getInt() != shapes.length) {
                throw new IOException("not an embedding file");
            }
            for (int[] shape : shapes) {
                int[] found = {chunk.getInt(), chunk.getInt(), chunk.getInt(), chunk.getInt()};
                if (!Arrays.equals(found, shape)) throw new IOException("unexpected shape " + Arrays.toString(found));
            }
            for (int t = 0; t < shapes.length; t++) {
                FloatBuffer target = targets[t];
                int n = elements(shapes[t]);
                if (target.capacity() < n) throw new IOException("target " + t + " holds " + target.capacity());
                target.clear();
                for (int i = 0; i < n; i++) {
                    if (chunk.remaining() < 2) fill(chunk, channel);
                    target.put(SamMath.toFloat(chunk.getShort()));
                }
                target.rewind();
            }
        }
    }

    private static void drain(@NonNull ByteBuffer chunk, @NonNull FileChannel channel) throws IOException {
        chunk.flip();
        while (chunk.hasRemaining()) channel.write(chunk);
        chunk.clear();
    }

    /** Keeps what is left of {@code chunk} and reads more after it. */
    private static void fill(@NonNull ByteBuffer chunk, @NonNull FileChannel channel) throws IOException {
        chunk.compact();
        while (chunk.hasRemaining()) {
            if (channel.read(chunk) < 0) break;
        }
        chunk.flip();
    }
}
