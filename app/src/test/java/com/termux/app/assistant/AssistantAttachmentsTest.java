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

/** Files on their way from the picker, or another app, into the field. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AssistantAttachmentsTest {
    @Rule public final TemporaryFolder disk = new TemporaryFolder();
    private final Application app = ApplicationProvider.getApplicationContext();
    private final List<File> picked = new ArrayList<>();
    private final List<String> taken = new ArrayList<>();
    private AssistantAttachments files;

    @Before
    public void setUp() {
        // What the page's reading runs on: were a picture copied there, the page would wait with it.
        files = new AssistantAttachments(app, 40, Runnable::run);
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
        files.take(Arrays.asList(uris), new AssistantAttachments.Listener() {
            @Override public void onPicked(@NonNull List<File> files) { picked.addAll(files); }
            @Override public void onTaken(@NonNull File file, boolean read) { taken.add(picked.indexOf(file) + (read ? " read" : " not read")); }
        });
    }

    private void allTaken(int count) throws InterruptedException {
        come(taken, count);
    }

    private static void come(List<?> what, int count) throws InterruptedException {
        for (int i = 0; i < 500 && what.size() < count; i++) {
            Thread.sleep(10);
            shadowOf(Looper.getMainLooper()).idle();
        }
        assertEquals(count, what.size());
    }

    /** One another app calls {@code name} and says to be of {@code type}. */
    private Uri document(String at, String name, String type) {
        Uri uri = Uri.parse("content://papers/" + at);
        org.robolectric.fakes.RoboCursor row = new org.robolectric.fakes.RoboCursor();
        row.setColumnNames(java.util.Collections.singletonList(android.provider.OpenableColumns.DISPLAY_NAME));
        row.setResults(new Object[][] {{name}});
        shadowOf(app.getContentResolver()).setCursor(uri, row);
        shadowOf(app.getContentResolver()).registerInputStream(uri, new java.io.ByteArrayInputStream(new byte[] {1, 2, 3}));
        org.robolectric.Robolectric.setupContentProvider(Papers.class, "papers").type = type;
        return uri;
    }

    /** Another app's files. */
    public static final class Papers extends android.content.ContentProvider {
        String type;

        @Override public boolean onCreate() { return true; }
        @Override public String getType(@NonNull Uri uri) { return type; }
        @Override public android.database.Cursor query(@NonNull Uri uri, String[] columns, String where, String[] with, String order) { return null; }
        @Override public Uri insert(@NonNull Uri uri, android.content.ContentValues values) { return null; }
        @Override public int delete(@NonNull Uri uri, String where, String[] with) { return 0; }
        @Override public int update(@NonNull Uri uri, android.content.ContentValues values, String where, String[] with) { return 0; }
    }

    @Test
    public void anyFileIsTakenUnderTheNameItsAppGivesIt() throws Exception {
        take(document("1", "report 2026.pdf", "application/pdf"));
        allTaken(1);
        assertEquals("report 2026.pdf", picked.get(0).getName());
        assertEquals(3, picked.get(0).length());
        assertFalse(AssistantAttachments.isPicture(picked.get(0).getPath()));
        shadowOf(android.webkit.MimeTypeMap.getSingleton()).addExtensionMimeTypeMapping("txt", "text/plain");
        take(document("2", "../../databases/x", "text/plain"));
        allTaken(2);
        assertEquals("a name is no path, and has an ending by its kind", "x.txt", picked.get(1).getName());
        take(document("1", "report 2026.pdf", "application/pdf"));
        allTaken(3);
        assertEquals("two of one name are two files", "report 2026.pdf", picked.get(2).getName());
        assertFalse(picked.get(0).equals(picked.get(2)));
    }

    /** Who shares an address may not read what it leads to, so the launcher must not read it for them. */
    @Test
    public void theLaunchersOwnFilesAreNotTakenForAnotherApp() throws Exception {
        File key = new File(app.getDataDir(), "shared_prefs/termux_ai.xml");
        assertTrue(key.getParentFile().isDirectory() || key.getParentFile().mkdirs());
        assertTrue(key.isFile() || key.createNewFile());
        assertFalse(files.isTheirs(Uri.fromFile(key)));
        File link = new File(disk.getRoot(), "holiday.jpg");
        java.nio.file.Files.createSymbolicLink(link.toPath(), key.toPath());
        assertFalse("nor through a link", files.isTheirs(Uri.fromFile(link)));
        assertTrue("one of the phone's", files.isTheirs(Uri.fromFile(disk.newFile("mine.txt"))));
        assertTrue("another app's", files.isTheirs(Uri.parse("content://photos/1")));
        org.robolectric.Robolectric.setupContentProvider(Papers.class, app.getPackageName() + ".files");
        assertFalse("its own, whatever that gives out", files.isTheirs(Uri.parse("content://" + app.getPackageName() + ".files/x")));
        assertFalse(files.isTheirs(Uri.parse("content://0@" + app.getPackageName() + ".files/x")));
        assertFalse(files.isTheirs(Uri.parse("https://example.org/x")));
        take(Uri.fromFile(key));
        allTaken(1);
        assertEquals(Arrays.asList("0 not read"), taken);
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
        assertTrue("a question waits already", files.takes(picked));
        come(picked, 1);
        assertTrue(files.takes(picked));
        ImageView chip = new ImageView(app);
        files.show(chip, picked.get(0).getPath());
        assertNull(chip.getDrawable() == null ? null : ((BitmapDrawable) chip.getDrawable()).getBitmap());

        network.countDown();
        allTaken(1);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Arrays.asList("0 read"), taken);
        assertFalse(files.takes(picked));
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
        assertFalse(files.takes(picked));
    }

    /** Many cameras keep an upright photo lying on its side, and say so beside it. */
    @Test
    public void aPhotoIsShownTheWayItWasHeld() throws Exception {
        take(photo("held", true));
        allTaken(1);
        ImageView chip = new ImageView(app);
        files.show(chip, picked.get(0).getPath());
        shadowOf(Looper.getMainLooper()).idle();
        Bitmap shown = ((BitmapDrawable) chip.getDrawable()).getBitmap();
        assertTrue(shown.getWidth() + " x " + shown.getHeight(), shown.getHeight() > shown.getWidth());
    }
}
