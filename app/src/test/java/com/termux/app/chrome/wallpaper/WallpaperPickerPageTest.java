package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.view.ContextThemeWrapper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.journal.EditJournal;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/**
 * The picker as edit mode's Wallpaper card holds it: a photo the activity's rebuild carried back
 * from Android's picker or the framing is tried on the live screen when the card's page opens,
 * one Undo step, and nothing is set on the phone.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {android.os.Build.VERSION_CODES.P}, qualifiers = "w411dp-h860dp-mdpi", application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class WallpaperPickerPageTest {

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    /** The phone's slots: counts what would reach the phone directly. */
    private static class PhoneSlots implements WallpaperPickerPage.Slots {
        int applies;

        @NonNull @Override public WallpaperSlots.State read() {
            return new WallpaperSlots.State(WallpaperSlots.Choice.photo(), WallpaperSlots.Choice.sameAsHome());
        }

        @Override public void apply(@NonNull WallpaperSlots.Slot slot, @NonNull WallpaperSlots.Choice choice,
                                    @Nullable WallpaperSlots.Callback cb) {
            applies++;
            if (cb != null) cb.onDone(true, null);
        }
    }

    @Test
    public void restoredCardPhotoPreviewsOnOpen() throws IOException {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ContextThemeWrapper themed = new ContextThemeWrapper(activity, R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        FakeEditEnv env = new FakeEditEnv(tmp.getRoot());
        FakeWallpaperPort port = new FakeWallpaperPort();
        port.requireFiles = true;
        PendingWallpaper engine = new PendingWallpaper(port);
        EditWallpaper wallpaper = new EditWallpaper(engine, env, () -> { });
        EditJournal journal = new EditJournal();
        wallpaper.attach(journal);
        PhoneSlots phone = new PhoneSlots();

        File returned = tmp.newFile("framed.png");
        Files.write(returned.toPath(), "framed".getBytes());
        WallpaperPickerPage.ReturnState restore = new WallpaperPickerPage.ReturnState(WallpaperSlots.Slot.HOME,
            WallpaperSlots.Choice.photo(returned), WallpaperSlots.Choice.sameAsHome());
        WallpaperPickerPage page = new WallpaperPickerPage(themed, wallpaper.slots(phone),
            new WallpaperPickerPage.Listener() {
                @Override public void onPickPhoto(@NonNull WallpaperSlots.Slot slot,
                                                  @NonNull WallpaperPickerPage.ReturnState back) { }
                @Override public void onApplied(@NonNull WallpaperSlots.Slot slot,
                                                @NonNull WallpaperSlots.Choice choice) { }
                @Override public void onOpenLook() { }
                @Override public void onOpenIcons() { }
            }, () -> { }, restore, new WallpaperThumbs());
        page.forCard();
        env.drain();

        assertNotNull("the returned photo is tried", engine.candidate());
        assertEquals(engine.candidate().getName(), port.onScreen);
        assertEquals("one Undo step", 1, journal.size());
        assertEquals("nothing set on the phone", 0, port.phoneSets);
        assertEquals(0, phone.applies);

        // A fresh card page (no return) tries nothing.
        WallpaperPickerPage fresh = new WallpaperPickerPage(themed, wallpaper.slots(phone),
            new WallpaperPickerPage.Listener() {
                @Override public void onPickPhoto(@NonNull WallpaperSlots.Slot slot,
                                                  @NonNull WallpaperPickerPage.ReturnState back) { }
                @Override public void onApplied(@NonNull WallpaperSlots.Slot slot,
                                                @NonNull WallpaperSlots.Choice choice) { }
                @Override public void onOpenLook() { }
                @Override public void onOpenIcons() { }
            }, () -> { }, null, new WallpaperThumbs());
        fresh.forCard();
        env.drain();
        assertEquals(1, journal.size());
        assertTrue(port.phoneSets == 0);
    }

    /**
     * The emulator's "Applying to LOCK failed": a Home try makes the launcher's Home app-only, so
     * a Lock that follows Home reads back as the phone's own picture. The card tries only the slot
     * picked; the Lock slot's stale Same as Home is no pick and is neither set nor kept.
     */
    @Test
    public void cardHomeTryLeavesTheLockSlotAlone() throws IOException {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ContextThemeWrapper themed = new ContextThemeWrapper(activity, R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        FakeEditEnv env = new FakeEditEnv(tmp.getRoot());
        FakeWallpaperPort port = new FakeWallpaperPort();
        port.requireFiles = true;
        PendingWallpaper engine = new PendingWallpaper(port);
        EditWallpaper wallpaper = new EditWallpaper(engine, env, () -> { });
        EditJournal journal = new EditJournal();
        wallpaper.attach(journal);
        final File phoneLock = tmp.newFile("phone-lock.png");
        PhoneSlots phone = new PhoneSlots() {
            int reads;

            @NonNull @Override public WallpaperSlots.State read() {
                // Read once as the page opens, then after the try: Lock no longer reads as Same as Home.
                return ++reads == 1 ? super.read()
                    : new WallpaperSlots.State(WallpaperSlots.Choice.photo(), WallpaperSlots.Choice.photo(phoneLock));
            }
        };
        WallpaperPickerPage page = new WallpaperPickerPage(themed, wallpaper.slots(phone),
            new WallpaperPickerPage.Listener() {
                @Override public void onPickPhoto(@NonNull WallpaperSlots.Slot slot,
                                                  @NonNull WallpaperPickerPage.ReturnState back) { }
                @Override public void onApplied(@NonNull WallpaperSlots.Slot slot,
                                                @NonNull WallpaperSlots.Choice choice) { }
                @Override public void onOpenLook() { }
                @Override public void onOpenIcons() { }
            }, () -> { }, null, new WallpaperThumbs());
        page.forCard();
        File framed = tmp.newFile("framed.png");
        Files.write(framed.toPath(), "framed".getBytes());
        page.takePhoto(WallpaperSlots.Slot.HOME, framed);
        env.drain();

        assertNotNull("the photo is tried", engine.candidate());
        assertEquals("one Undo step: the Home try alone", 1, journal.size());
        assertEquals("nothing reached the phone", 0, phone.applies);
        assertEquals(0, port.phoneSets);
    }
}
