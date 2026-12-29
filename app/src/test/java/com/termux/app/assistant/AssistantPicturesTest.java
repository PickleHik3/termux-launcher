package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Looper;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;

/** Pictures on their way from the picker into the field. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AssistantPicturesTest {
    @Rule public final TemporaryFolder disk = new TemporaryFolder();
    private final Application app = ApplicationProvider.getApplicationContext();
    private final List<File> picked = new ArrayList<>();
    private final List<String> taken = new ArrayList<>();
    private AssistantPictures pictures;

    @Before
    public void setUp() {
        // What the page's reading runs on: were a picture copied there, the page would wait with it.
        pictures = new AssistantPictures(app, 40, Runnable::run);
    }

    /** A picture 40 wide and 20 high, held upright by the camera when {@code turned}. */
    private Uri photo(String name, boolean turned) throws IOException {
        File file = disk.newFile(name);
        try (FileOutputStream out = new FileOutputStream(file)) {
            Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, out);
        }
        if (turned) {
            ExifInterface exif = new ExifInterface(file.getPath());
            exif.setAttribute(ExifInterface.TAG_ORIENTATION, String.valueOf(ExifInterface.ORIENTATION_ROTATE_90));
            exif.saveAttributes();
        }
        Uri uri = Uri.parse("content://photos/" + name);
        shadowOf(app.getContentResolver()).registerInputStreamSupplier(uri, () -> {
            try {
                return new FileInputStream(file);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        });
        return uri;
    }

    private void take(Uri... uris) {
        pictures.take(Arrays.asList(uris), new AssistantPictures.Listener() {
            @Override public void onPicked(@NonNull List<File> files) { picked.addAll(files); }
            @Override public void onTaken(@NonNull File file, boolean read) { taken.add(picked.indexOf(file) + (read ? " read" : " not read")); }
        });
    }

    private void allTaken(int count) throws InterruptedException {
        for (int i = 0; i < 500 && taken.size() < count; i++) {
            Thread.sleep(10);
            shadowOf(Looper.getMainLooper()).idle();
        }
        assertEquals(count, taken.size());
    }

    @Test
    public void aPictureStandsInTheFieldWhileItComesAndIsShownOnceItIsThere() throws Exception {
        CountDownLatch network = new CountDownLatch(1);
        Uri slow = Uri.parse("content://photos/online");
        Uri near = photo("near", false);
        shadowOf(app.getContentResolver()).registerInputStreamSupplier(slow, () -> {
            try {
                network.await();
                InputStream in = app.getContentResolver().openInputStream(near);
                return in;
            } catch (InterruptedException | IOException e) {
                throw new IllegalStateException(e);
            }
        });
        take(slow);
        assertEquals("at once", 1, picked.size());
        assertTrue(pictures.takes(picked));
        ImageView chip = new ImageView(app);
        pictures.show(chip, picked.get(0).getPath());
        assertNull(chip.getDrawable() == null ? null : ((BitmapDrawable) chip.getDrawable()).getBitmap());

        network.countDown();
        allTaken(1);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Arrays.asList("0 read"), taken);
        assertFalse(pictures.takes(picked));
        assertEquals(40, ((BitmapDrawable) chip.getDrawable()).getBitmap().getWidth());
    }

    @Test
    public void oneThatCannotBeReadIsToldAndTheOthersCome() throws Exception {
        Uri gone = Uri.parse("content://photos/gone");
        shadowOf(app.getContentResolver()).registerInputStreamSupplier(gone, () -> {
            throw new IllegalStateException("gone");
        });
        take(photo("a", false), gone, photo("b", false));
        allTaken(3);
        assertEquals(Arrays.asList("0 read", "1 not read", "2 read"), taken);
        assertTrue(picked.get(0).isFile() && picked.get(2).isFile());
        assertFalse(picked.get(1).exists());
        assertFalse(pictures.takes(picked));
    }

    /** Many cameras keep an upright photo lying on its side, and say so beside it. */
    @Test
    public void aPhotoIsShownTheWayItWasHeld() throws Exception {
        take(photo("held", true));
        allTaken(1);
        ImageView chip = new ImageView(app);
        pictures.show(chip, picked.get(0).getPath());
        shadowOf(Looper.getMainLooper()).idle();
        Bitmap shown = ((BitmapDrawable) chip.getDrawable()).getBitmap();
        assertTrue(shown.getWidth() + " x " + shown.getHeight(), shown.getHeight() > shown.getWidth());
    }
}
