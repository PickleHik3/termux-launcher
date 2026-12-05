package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.core.app.ApplicationProvider;

import com.termux.app.journal.EditJournal;
import com.termux.app.wall.WallFraming;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * The crop on the live screen over hand-run threads: it comes up only over a picture of ours,
 * cuts only a picture that moved and only when asked, recycles its preview, and its cut belongs
 * to the visit it was asked in: a cut a closed visit asked for never reaches the next one.
 */
@RunWith(RobolectricTestRunner.class)
public class WallpaperFramerTest {

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private final class Host implements WallpaperFramer.Host {
        @Nullable File picture;
        @Nullable View mounted;
        final List<EditWallpaper.Cut> cuts = new ArrayList<>();
        int ended;

        @Nullable @Override public File picture() {
            return picture;
        }

        @Override public boolean pageLeftOfHome() {
            return false;
        }

        @Override public void mount(@Nullable View view) {
            mounted = view;
        }

        @Override public void cut(@NonNull EditWallpaper.Cut cut) {
            cuts.add(cut);
        }

        @Override public void ended() {
            ended++;
        }
    }

    private final class Pictures implements WallpaperFramer.Pictures {
        final List<Bitmap> previews = new ArrayList<>();
        final List<WallFraming> rendered = new ArrayList<>();

        @Override public WallpaperFramingPictures.Facts facts(@NonNull File photo) {
            return new WallpaperFramingPictures.Facts(1000, 2000, 0);
        }

        @Override public Bitmap decodePreview(@NonNull File photo, int sample) {
            Bitmap b = Bitmap.createBitmap(50, 100, Bitmap.Config.ARGB_8888);
            previews.add(b);
            return b;
        }

        @Override public boolean render(@NonNull File photo, @NonNull WallpaperFramingPictures.Facts facts,
                                        @NonNull WallFraming framing, @NonNull File out) {
            rendered.add(framing);
            try {
                Files.write(out.toPath(), "cut".getBytes());
            } catch (IOException e) {
                return false;
            }
            return true;
        }
    }

    private Context context;
    private Host host;
    private Pictures pictures;
    private WallpaperFramer framer;

    @Before public void setUp() throws IOException {
        context = ApplicationProvider.getApplicationContext();
        host = new Host();
        pictures = new Pictures();
        framer = new WallpaperFramer(context, host, Runnable::run, Runnable::run, pictures);
        host.picture = photo("photo.png");
    }

    private File photo(String name) throws IOException {
        File f = new File(tmp.getRoot(), name);
        Files.write(f.toPath(), name.getBytes());
        return f;
    }

    @Test public void comesUpOverThePictureAndGoesDownWithoutACutWhenNotMoved() {
        framer.start();
        assertTrue(framer.isOn());
        assertNotNull(host.mounted);
        framer.end(true);
        assertFalse(framer.isOn());
        assertNull(host.mounted);
        assertTrue("an unmoved picture is not cut", host.cuts.isEmpty());
        assertTrue("its preview is let go", pictures.previews.get(0).isRecycled());
    }

    @Test public void withNoPictureOfOursItEndsAtOnce() {
        host.picture = null;
        framer.start();
        assertFalse(framer.isOn());
        assertEquals(1, host.ended);
        assertNull(host.mounted);
    }

    @Test public void aMovedPictureIsCutOnlyWhenAsked() throws IOException {
        framer.start();
        framer.framing().zoomBy(1.5f, 10f, 10f);
        assertTrue(framer.moved());
        framer.end(false);
        assertTrue("Back drops it uncut", host.cuts.isEmpty());

        framer.start();
        framer.framing().zoomBy(1.5f, 10f, 10f);
        framer.end(true);
        assertEquals(1, host.cuts.size());
        File out = new File(tmp.getRoot(), "out.png");
        assertTrue(host.cuts.get(0).render(out));
        assertTrue(out.isFile());
        // The cut keeps its own framing: a framing started since does not move it.
        WallFraming cutWith = pictures.rendered.get(0);
        float unit = cutWith.unit();
        framer.start();
        framer.framing().zoomBy(1.5f, 10f, 10f);
        assertEquals(unit, cutWith.unit(), 0f);
    }

    @Test public void staleCutCannotReachNextVisit() {
        FakeEditEnv env = new FakeEditEnv(tmp.getRoot());
        FakeWallpaperPort port = new FakeWallpaperPort();
        port.requireFiles = true;
        PendingWallpaper engine = new PendingWallpaper(port);
        EditWallpaper wallpaper = new EditWallpaper(engine, env, () -> { });
        // The card hands each cut to the wallpaper, as WallpaperCard does.
        WallpaperFramer framed = new WallpaperFramer(context, new WallpaperFramer.Host() {
            @Nullable @Override public File picture() {
                return host.picture;
            }

            @Override public boolean pageLeftOfHome() {
                return false;
            }

            @Override public void mount(@Nullable View view) {
            }

            @Override public void cut(@NonNull EditWallpaper.Cut cut) {
                wallpaper.tryCut(cut, false);
            }

            @Override public void ended() {
            }
        }, Runnable::run, Runnable::run, pictures);
        wallpaper.attach(new EditJournal());
        framed.start();
        framed.framing().zoomBy(1.5f, 10f, 10f);
        // Another thing is selected (the cut is asked for), then the visit closes with Back and a
        // new one opens before the worker got to the cut.
        framed.end(true);
        wallpaper.leaving(false);
        wallpaper.attach(null);
        EditJournal next = new EditJournal();
        wallpaper.attach(next);
        env.drain();
        assertTrue("the cut was never made", pictures.rendered.isEmpty());
        assertFalse(engine.isPending());
        assertEquals("committed", port.onScreen);
        assertEquals(0, next.size());
        assertEquals(0, env.copies());
        // Done of the new visit sets nothing of it.
        wallpaper.leaving(true);
        env.drain();
        assertEquals(0, port.phoneSets);
    }
}
