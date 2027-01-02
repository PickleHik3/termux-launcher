package com.termux.app.state;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.os.ParcelFileDescriptor;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.chrome.FramedPicture;
import com.termux.app.chrome.WallCanvasRecord;
import com.termux.app.chrome.WallpaperPictureReader;
import com.termux.app.chrome.wallpaper.HomeWallpaper;
import com.termux.app.chrome.wallpaper.WallpaperSlots;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowWallpaperManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The home and the lock screen's pictures, set and put back: which of the phone's two screens shows what. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, shadows = PicturesGoBackTest.Phone.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PicturesGoBackTest {
    private static final int BOTH = WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK;
    private static final int FIRST = 100, SECOND = 120, LOCKED = 140;

    /** Android's two wallpapers. A lock screen that was never set by itself shares Home's picture. */
    @Implements(WallpaperManager.class)
    public static class Phone extends ShadowWallpaperManager {
        /** One phone, whichever context asks for its manager. */
        private static int last, home, lock;
        /** How wide the picture on each is: the part that is cut out of one has no colours here. */
        static int homeShows, lockShows;
        /** Whether Android lets the launcher read them. */
        static boolean readable;

        static void anew() {
            last = 100;
            home = 1;
            lock = -1;
            homeShows = lockShows = 0;
            readable = true;
        }

        @Implementation
        @Override
        protected int setStream(InputStream data, Rect crop, boolean backup, int which) {
            return shows(BitmapFactory.decodeStream(data), which);
        }

        @Implementation
        @Override
        protected int setBitmap(Bitmap picture, Rect crop, boolean backup, int which) {
            return shows(picture, which);
        }

        private int shows(Bitmap picture, int which) {
            last++;
            boolean shared = lock < 0;
            if ((which & WallpaperManager.FLAG_SYSTEM) != 0) {
                // Set for Home alone, a lock screen that shared its picture keeps the old one.
                if (shared && (which & WallpaperManager.FLAG_LOCK) == 0) lock = last++;
                home = last;
                homeShows = picture.getWidth();
            }
            if ((which & WallpaperManager.FLAG_LOCK) != 0) {
                lock = (which & WallpaperManager.FLAG_SYSTEM) != 0 ? -1 : last;
                lockShows = picture.getWidth();
            }
            return last;
        }

        /** The picture a screen has of its own; only its size is in it. */
        @Implementation
        protected ParcelFileDescriptor getWallpaperFile(int which) {
            if (which == WallpaperManager.FLAG_LOCK && lock < 0 || !readable) return null;
            try {
                File file = File.createTempFile("wallpaper", ".png");
                try (FileOutputStream out = new FileOutputStream(file)) {
                    int width = which == WallpaperManager.FLAG_LOCK ? lockShows : homeShows;
                    Bitmap.createBitmap(width, 2 * width, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, out);
                }
                return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
            } catch (java.io.IOException e) {
                throw new AssertionError(e);
            }
        }

        @Implementation
        protected int getWallpaperId(int which) {
            return which == WallpaperManager.FLAG_LOCK ? lock : home;
        }
    }

    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private final Context app = ApplicationProvider.getApplicationContext();
    private KeptFiles kept;

    @Before
    public void setUp() throws Exception {
        Phone.anew();
        kept = new KeptFiles(folder.newFolder("kept"));
        sets(picture("first", FIRST), BOTH, TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME);
    }

    /** As the launcher does it: the main thread is told less. */
    private static <T> T worker(Callable<T> work) throws Exception {
        ExecutorService thread = Executors.newSingleThreadExecutor();
        try {
            return thread.submit(work).get();
        } finally {
            thread.shutdown();
        }
    }

    private File picture(String name, int size) throws Exception {
        Bitmap bitmap = Bitmap.createBitmap(size, 2 * size, Bitmap.Config.ARGB_8888);
        File file = folder.newFile(name + ".png");
        try (FileOutputStream out = new FileOutputStream(file)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        return file;
    }

    private void sets(File picture, int flags, String lock) throws Exception {
        assertNull(worker(() -> WallpaperSlots.applyPhotoNow(app, picture, flags, (flags & WallpaperManager.FLAG_SYSTEM) != 0, lock, HomeWallpaper.SetKind.CHOSEN_PHOTO)));
    }

    private Map<String, String> read() throws Exception {
        return worker(() -> SetupWallpaper.read(app, kept));
    }

    /** What goes back where {@code before} stood. */
    private Map<String, String> back(Map<String, String> before) throws Exception {
        Map<String, String> writes = new TreeMap<>();
        for (Map.Entry<String, Setup.Change> each : new Setup(read()).to(new Setup(before)).entrySet()) writes.put(Setup.name(each.getKey()), each.getValue().after);
        return writes;
    }

    private java.util.Set<String> write(Map<String, String> writes) throws Exception {
        return worker(() -> SetupWallpaper.write(app, kept, writes));
    }

    /** The lock screen reads "same as Home" before and after, so it is no part of what goes back: its picture has to all the same. */
    @Test
    public void onBothScreens_theLockScreenGoesBackAlong() throws Exception {
        int first = Phone.homeShows;
        Map<String, String> before = read();
        assertEquals("same", before.get("wallpaper/lock"));
        sets(picture("second", SECOND), BOTH, TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME);
        assertNotEquals(first, Phone.lockShows);
        Map<String, String> writes = back(before);
        assertEquals(Collections.singleton("home"), writes.keySet());
        assertEquals(Collections.emptySet(), write(writes));
        assertEquals(first, Phone.homeShows);
        assertEquals("and not the newer picture", first, Phone.lockShows);
        assertEquals(before, read());
    }

    /** The launcher still has "same" down for a lock screen that kept its old picture when Home alone was set. */
    @Test
    public void onHomeAloneTwice_theLockScreenKeepsItsOwn() throws Exception {
        for (boolean readable : new boolean[] {true, false}) {
            Phone.readable = readable;
            sets(picture("both" + readable, FIRST), BOTH, TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME);
            int first = Phone.homeShows;
            Map<String, String> start = read();
            sets(picture("second" + readable, SECOND), WallpaperManager.FLAG_SYSTEM, null);
            int second = Phone.homeShows;
            Map<String, String> before = read();
            sets(picture("third" + readable, LOCKED), WallpaperManager.FLAG_SYSTEM, null);
            assertEquals(Collections.emptySet(), write(back(before)));
            assertEquals(second, Phone.homeShows);
            assertEquals("it never showed the second", first, Phone.lockShows);
            assertEquals(before, read());
            assertEquals(Collections.emptySet(), write(back(start)));
            assertEquals(first, Phone.homeShows);
            assertEquals("and is shared again", start, read());
        }
    }

    /** One answer sets both screens and the next Home alone: the first one's picture does not stay on the lock screen. */
    @Test
    public void bothAndThenHomeAlone_allGoesBack() throws Exception {
        int first = Phone.homeShows;
        Map<String, String> start = read();
        sets(picture("second", SECOND), BOTH, TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME);
        sets(picture("third", LOCKED), WallpaperManager.FLAG_SYSTEM, null);
        assertNotEquals(first, Phone.lockShows);
        assertEquals(Collections.emptySet(), write(back(start)));
        assertEquals(first, Phone.homeShows);
        assertEquals(first, Phone.lockShows);
        assertEquals(start, read());
    }

    /** A picture of its own on a lock screen that is to be the same goes back to it, and it still is to be the same. */
    @Test
    public void aLockScreensOwnPictureUnderSameAsHomeGoesBack() throws Exception {
        sets(picture("second", SECOND), WallpaperManager.FLAG_SYSTEM, null);
        int home = Phone.homeShows, lock = Phone.lockShows;
        Map<String, String> before = read();
        assertTrue(before.get("wallpaper/lock"), before.get("wallpaper/lock").endsWith(":same"));
        sets(picture("third", LOCKED), BOTH, TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME);
        assertEquals(Collections.emptySet(), write(back(before)));
        assertEquals(home, Phone.homeShows);
        assertEquals(lock, Phone.lockShows);
        assertTrue(WallpaperSlots.read(app).lock.sameAsHome);
    }

    /** What was there before is another app's and cannot be read: what the chat put on Home does not get to the lock screen by Undo. */
    @Test
    public void withHomesPictureGone_theLockScreenKeepsWhatItHas() throws Exception {
        Phone.readable = false;
        android.app.WallpaperManager.getInstance(app).setBitmap(Bitmap.createBitmap(160, 320, Bitmap.Config.ARGB_8888), null, true, BOTH);
        int first = Phone.lockShows;
        Map<String, String> before = read();
        assertTrue(before.toString(), before.get("wallpaper/home").startsWith("elsewhere"));
        assertEquals("same", before.get("wallpaper/lock"));
        sets(picture("second", SECOND), WallpaperManager.FLAG_SYSTEM, null);
        assertEquals(new java.util.TreeSet<>(java.util.Arrays.asList("home", "lock")), write(back(before)));
        assertEquals(first, Phone.lockShows);
    }

    /** It has a copy of Home's of its own, which cannot be read: the nearest to it is Home's, and that it is not the same one is said. */
    @Test
    public void aCopyThatCannotBeReadGetsHomesPictureAgain() throws Exception {
        Phone.readable = false;
        sets(picture("copy", FIRST), WallpaperManager.FLAG_LOCK, TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME);
        int first = Phone.homeShows, copy = Phone.lockShows;
        Map<String, String> before = read();
        assertTrue(before.toString(), before.get("wallpaper/lock").matches("elsewhere:-:\\d+:same"));
        sets(picture("second", SECOND), BOTH, TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME);
        assertEquals(Collections.singleton("lock"), write(back(before)));
        assertEquals(first, Phone.homeShows);
        assertEquals(copy, Phone.lockShows);
    }

    /** Only the launcher has Home's picture: the lock screen's goes back, and is still to be the same as Home. */
    @Test
    public void underTheLaunchersOwnPictureTheLockChoiceStays() throws Exception {
        assertNull(worker(() -> WallpaperSlots.applyAppOnlyNow(app, picture("own", 160), HomeWallpaper.SetKind.CHOSEN_PHOTO)));
        int lock = Phone.homeShows;
        Map<String, String> before = read();
        assertTrue(before.toString(), before.get("wallpaper/lock").endsWith(":same"));
        sets(picture("second", SECOND), BOTH, TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME);
        assertEquals(Collections.emptySet(), write(back(before)));
        assertEquals(lock, Phone.lockShows);
        assertEquals(before.get("wallpaper/home"), read().get("wallpaper/home"));
        assertEquals(TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME, com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(app, false).getWallpaperLockChoice());
    }

    @Test
    public void onHomeAlone_theLockScreenIsLeftAlone() throws Exception {
        sets(picture("locked", LOCKED), WallpaperManager.FLAG_LOCK, TERMUX_APP.VALUE_WALLPAPER_LOCK_PHOTO);
        int first = Phone.homeShows, locked = Phone.lockShows;
        Map<String, String> before = read();
        sets(picture("second", SECOND), WallpaperManager.FLAG_SYSTEM, null);
        assertEquals(Collections.emptySet(), write(back(before)));
        assertEquals(first, Phone.homeShows);
        assertEquals(locked, Phone.lockShows);
        assertEquals(before, read());
    }

    /** Only the launcher had its picture, and the phone's two were set since: what the lock screen showed then cannot be read, and is said. */
    @Test
    public void whatTheLockScreenShowedUnderTheLaunchersOwnPictureIsSaid() throws Exception {
        Phone.readable = false;
        assertNull(worker(() -> WallpaperSlots.applyAppOnlyNow(app, picture("own", 160), HomeWallpaper.SetKind.CHOSEN_PHOTO)));
        Map<String, String> before = read();
        assertNull(worker(() -> WallpaperSlots.applyAppOnlyNow(app, picture("own2", 180), HomeWallpaper.SetKind.CHOSEN_PHOTO)));
        assertEquals("the phone's were not touched", Collections.emptySet(), write(back(before)));
        assertEquals(before, read());
        sets(picture("second", SECOND), BOTH, TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME);
        assertEquals(Collections.singleton("lock"), write(back(before)));
        assertEquals(before.get("wallpaper/home"), read().get("wallpaper/home"));
    }

    /** The pictures alone, as the launcher has them. */
    private final class Pictures implements LauncherStates.Stores {
        @androidx.annotation.NonNull @Override public LauncherStates.Look read(boolean pictures) {
            return new LauncherStates.Look(new Setup(pictures ? SetupWallpaper.read(app, kept) : Collections.emptyMap()), Collections.emptyMap());
        }

        @androidx.annotation.NonNull @Override public Setup readFiles() {
            return new Setup(Collections.emptyMap());
        }

        @Override public String keep(@androidx.annotation.NonNull File file) {
            return kept.keep(file);
        }

        @androidx.annotation.NonNull @Override public java.util.Collection<String> write(@androidx.annotation.NonNull Map<String, String> writes) {
            Map<String, String> pictures = new TreeMap<>();
            for (Map.Entry<String, String> each : writes.entrySet()) pictures.put(Setup.name(each.getKey()), each.getValue());
            java.util.Collection<String> failed = new java.util.TreeSet<>();
            for (String each : SetupWallpaper.write(app, kept, pictures)) failed.add(Setup.WALLPAPER + "/" + each);
            return failed;
        }
    }

    /** So wide that a part of one, and a part of that, is taken for no other. */
    private static final int[] WIDTHS = {30, 120, 480};

    private static char picture(int width) {
        for (int i = 0; i < WIDTHS.length; i++) if (width <= WIDTHS[i]) return (char) ('a' + i);
        throw new AssertionError(width);
    }

    /** What the user sees on Home and on the lock screen, and what Settings has for that. */
    private String seen() {
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences prefs =
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(app, false);
        WallpaperSlots.State now = WallpaperSlots.read(app);
        int home = Phone.homeShows;
        if (now.appOnly) {
            BitmapFactory.Options size = new BitmapFactory.Options();
            size.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(now.home.photoFile.getPath(), size);
            home = size.outWidth;
        }
        return "" + picture(home) + picture(Phone.lockShows) + " " + prefs.getWallpaperLockChoice() + (now.appOnly ? " launcher only" : "") + part();
    }

    /** Which part of Home's picture the user chose, and the photo Depth effects would be made from. */
    private String part() {
        File exact = WallpaperPictureReader.managedWallpaperExactFile(app), whole = HomeWallpaper.of(app).keptOriginal();
        try {
            String part = FramedPicture.hasFraming(exact) ? new String(java.nio.file.Files.readAllBytes(WallCanvasRecord.fileFor(exact).toPath())).replace('\n', ' ') : "all";
            return " " + part + " of " + (whole == null ? "none" : KeptFiles.nameOf(whole).substring(0, 6));
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }

    /** As the user frames one in the picker: a part of it, at the side. */
    private File framed(File picture, int width, int from) {
        int seen = width / 2;
        assertTrue(WallCanvasRecord.write(picture, new WallCanvasRecord(width, 2 * width, new int[] {from, 0, from + seen, 2 * seen}, 0, 0, null, true)));
        return picture;
    }

    /** The part of a photo that the user chose comes back with it, and so does the whole photo. */
    @Test
    public void thePartTheUserChoseComesBack() throws Exception {
        File photo = framed(picture("photo", 400), 400, 150), whole = picture("whole", 800);
        for (boolean home : new boolean[] {true, false}) {
            sets(photo, BOTH, TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME);
            assertTrue(HomeWallpaper.of(app).adopt(whole));
            String was = worker(this::part), identity = worker(() -> HomeWallpaper.of(app).keptIdentity());
            assertTrue(was, was.contains("home 150 0 350 400"));
            int shown = Phone.homeShows;
            Map<String, String> before = read();
            sets(picture("another" + home, SECOND), home ? BOTH : WallpaperManager.FLAG_LOCK, home ? null : TERMUX_APP.VALUE_WALLPAPER_LOCK_PHOTO);
            assertEquals(Collections.emptySet(), write(back(before)));
            assertEquals(home ? "set on both" : "set on the lock screen alone", was, worker(this::part));
            assertEquals("what was made of it is known to be", identity, worker(() -> HomeWallpaper.of(app).keptIdentity()));
            assertEquals(shown, Phone.homeShows);
            assertEquals(shown, Phone.lockShows);
            assertEquals(before, read());
        }
    }

    /** The lock screen alone goes back, and the whole photo of Home's picture is too large for a state: it is not touched. */
    @Test
    public void aPhotoTooLargeToKeepStays() throws Exception {
        sets(picture("cut", 400), BOTH, TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME);
        File whole = picture("huge", 800);
        try (java.io.RandomAccessFile large = new java.io.RandomAccessFile(whole, "rw")) {
            large.setLength(KeptFiles.MOST_BYTES + 1);
        }
        assertTrue(HomeWallpaper.of(app).adopt(whole));
        String identity = worker(() -> HomeWallpaper.of(app).keptIdentity());
        Map<String, String> before = read();
        sets(picture("locks", LOCKED), WallpaperManager.FLAG_LOCK, TERMUX_APP.VALUE_WALLPAPER_LOCK_PHOTO);
        assertEquals(Collections.emptySet(), write(back(before)));
        assertEquals(before, read());
        assertEquals(identity, worker(() -> HomeWallpaper.of(app).keptIdentity()));
        assertEquals(KeptFiles.MOST_BYTES + 1, HomeWallpaper.of(app).keptOriginal().length());
    }

    /** What Android has is a part of the launcher's picture, packed anew: no file of the one is a file of the other. */
    @Test
    public void theLockScreenIsKnownToHaveKeptItsPicture() throws Exception {
        sets(framed(picture("photo", 400), 400, 150), BOTH, TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME);
        Map<String, String> before = read();
        sets(picture("home", SECOND), WallpaperManager.FLAG_SYSTEM, null);
        Map<String, String> after = read();
        assertTrue(after.toString(), after.get("wallpaper/lock").contains(":same"));
        assertTrue(SetupWallpaper.lockKeptItsPicture(new Setup(before).to(new Setup(after))));
        sets(picture("other", LOCKED), BOTH, TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME);
        sets(picture("last", 300), WallpaperManager.FLAG_SYSTEM, null);
        assertFalse("it has the one that was on both meanwhile", SetupWallpaper.lockKeptItsPicture(new Setup(before).to(new Setup(read()))));
    }

    /**
     * Taken back in any order: a screen gets what it had before that answer or before the chat, or keeps what it has. Where
     * the answer changed the lock screen alone, that may be to show what Home shows now, and one that follows Home does so.
     */
    @Test
    public void anOlderAnswerTakenBackBringsNoNewerPicture() throws Exception {
        File[] pictures = new File[WIDTHS.length];
        for (int i = 0; i < WIDTHS.length; i++) pictures[i] = picture("one" + i, WIDTHS[i]);
        for (int seed = 0; seed < 60; seed++) {
            java.util.Random random = new java.util.Random(seed);
            Phone.anew();
            sets(copy(pictures[0]), BOTH, TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME);
            LauncherStates states = new LauncherStates(new Pictures(), new SavedStates(folder.newFolder(), kept));
            java.util.List<Long> answers = new java.util.ArrayList<>();
            Map<Long, String> before = new TreeMap<>();
            java.util.Set<Long> lockAlone = new java.util.TreeSet<>();
            String first = worker(this::seen);
            StringBuilder did = new StringBuilder("seed " + seed + ":");
            for (long answer = 70; answer < 73 + random.nextInt(2); answer++) {
                // The user does one by hand now and then.
                if (random.nextInt(3) == 0) sets(states, 0, random.nextInt(5), (char) ('a' + random.nextInt(WIDTHS.length)), pictures, did);
                before.put(answer, worker(this::seen));
                answers.add(answer);
                sets(states, answer, random.nextInt(5), (char) ('a' + random.nextInt(WIDTHS.length)), pictures, did);
                SavedStates.State held = states.saved().ofChat(7);
                if (held != null && !held.touched(answer).contains("wallpaper/home")) lockAlone.add(answer);
            }
            java.util.Collections.shuffle(answers, random);
            for (long answer : answers) {
                String now = worker(this::seen);
                boolean follows = "same".equals(read().get("wallpaper/lock"));
                LauncherStates.Back back = worker(() -> states.undo(7, answer));
                String then = worker(this::seen), was = before.get(answer);
                did.append(" undo ").append(answer).append(" -> ").append(then).append(';');
                assertEquals(did.toString(), Collections.emptySet(), back.failed);
                for (int screen = 0; screen < 2; screen++) {
                    String may = "" + now.charAt(screen) + was.charAt(screen) + first.charAt(screen) + (screen == 1 && lockAlone.contains(answer) ? now.charAt(0) : "")
                        + (screen == 1 && follows ? then.charAt(0) : "");
                    assertTrue(did.toString(), may.indexOf(then.charAt(screen)) >= 0);
                }
            }
        }
    }

    /** Home alone was set in two answers, and the first is taken back: the lock screen has the user's own picture all along. */
    @Test
    public void theOlderOfTwoLeavesTheLockScreenAlone() throws Exception {
        LauncherStates states = new LauncherStates(new Pictures(), new SavedStates(folder.newFolder(), kept));
        int first = Phone.lockShows;
        for (long answer = 70; answer < 72; answer++) {
            File picture = picture("home" + answer, answer == 70 ? SECOND : LOCKED);
            worker(() -> states.by(7, 70 + (picture.getName().contains("70") ? 0 : 1), true,
                () -> WallpaperSlots.applyPhotoNow(app, picture, WallpaperManager.FLAG_SYSTEM, true, null, HomeWallpaper.SetKind.CHOSEN_PHOTO)));
        }
        int last = Phone.homeShows;
        LauncherStates.Back back = worker(() -> states.undo(7, 70));
        assertEquals(Collections.singleton("wallpaper/home"), back.kept);
        assertEquals(Collections.emptySet(), back.failed);
        assertEquals(last, Phone.homeShows);
        assertEquals(first, Phone.lockShows);
        SavedStates.State rest = states.saved().ofChat(7);
        assertEquals(Collections.emptySet(), worker(() -> states.backTo(rest, "")).failed);
        assertEquals("all of it is back", first, Phone.homeShows);
        assertEquals(first, Phone.lockShows);
        assertEquals("same", read().get("wallpaper/lock"));
    }

    /** The user gave Home another picture since: the lock screen never had that one, and does not get it. */
    @Test
    public void aPictureSetByHandSinceStaysOffTheLockScreen() throws Exception {
        for (boolean all : new boolean[] {false, true}) {
            sets(picture("users" + all, FIRST), BOTH, TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME);
            LauncherStates states = new LauncherStates(new Pictures(), new SavedStates(folder.newFolder(), kept));
            int shown = Phone.lockShows;
            File chats = picture("chats" + all, SECOND);
            worker(() -> states.by(7, 70, true, () -> WallpaperSlots.applyPhotoNow(app, chats, WallpaperManager.FLAG_SYSTEM, true, null, HomeWallpaper.SetKind.CHOSEN_PHOTO)));
            sets(picture("by hand" + all, LOCKED), WallpaperManager.FLAG_SYSTEM, null);
            int home = Phone.homeShows;
            LauncherStates.Back back = worker(() -> all ? states.backTo(states.saved().ofChat(7), null) : states.undo(7, 70));
            assertEquals("the lock screen is as it was all along", Collections.singleton("wallpaper/home"), back.kept);
            assertEquals(Collections.emptySet(), back.failed);
            assertEquals(home, Phone.homeShows);
            assertEquals(shown, Phone.lockShows);
        }
    }

    /** Nobody knows which picture the lock screen had, and Home's did not come back: what Home has now is none for it. */
    @Test
    public void whereHomeFailsTheLockScreenGetsNoPictureOfIt() throws Exception {
        sets(picture("locks", LOCKED), WallpaperManager.FLAG_LOCK, TERMUX_APP.VALUE_WALLPAPER_LOCK_PHOTO);
        sets(picture("chats", SECOND), WallpaperManager.FLAG_SYSTEM, null);
        int shown = Phone.lockShows;
        Map<String, String> writes = new TreeMap<>();
        writes.put("home", "photo:" + String.format("%064x", 5));
        writes.put("lock", "elsewhere:none:5:same");
        assertEquals(new java.util.TreeSet<>(java.util.Arrays.asList("home", "lock")), write(writes));
        assertEquals(shown, Phone.lockShows);
    }

    private static final String[] WAYS = {"both", "home", "lock", "lock copy", "launcher"};

    private void sets(LauncherStates states, long answer, int way, char which, File[] pictures, StringBuilder did) throws Exception {
        File picture = copy(pictures[which - 'a']);
        // Every other one is framed, at its left or its right side.
        if (did.length() % 2 == 0) framed(picture, WIDTHS[which - 'a'], did.length() % 4 == 0 ? 0 : WIDTHS[which - 'a'] / 3);
        did.append(answer == 0 ? " by hand " : " ").append(WAYS[way]).append(' ').append(which).append(',');
        java.util.concurrent.Callable<String> work = () -> {
            if (way == 4) return WallpaperSlots.applyAppOnlyNow(app, picture, HomeWallpaper.SetKind.CHOSEN_PHOTO);
            return WallpaperSlots.applyPhotoNow(app, picture, way == 0 ? BOTH : way == 1 ? WallpaperManager.FLAG_SYSTEM : WallpaperManager.FLAG_LOCK, way < 2,
                way == 1 ? null : way == 2 ? TERMUX_APP.VALUE_WALLPAPER_LOCK_PHOTO : TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME, HomeWallpaper.SetKind.CHOSEN_PHOTO);
        };
        worker(() -> answer == 0 ? work.call() : states.by(7, answer, true, work));
        did.append(" -> ").append(worker(this::seen)).append(';');
    }

    /** A screen that is not as {@code was} is named as not put back. */
    private void back(String did, String was, LauncherStates.Back back) throws Exception {
        String now = worker(this::seen);
        if (back.failed.isEmpty()) assertEquals(did, was, now);
        if (Phone.readable) assertEquals(did, Collections.emptySet(), back.failed);
        if (!back.failed.contains("wallpaper/home")) assertEquals(did, was.charAt(0), now.charAt(0));
        if (!back.failed.contains("wallpaper/lock")) assertEquals(did, was.charAt(1), now.charAt(1));
    }

    /** Any mix of ways to set a picture, taken back one by one or at once: each time it is what it was before. */
    @Test
    public void whateverTheOrder_itIsAsItWas() throws Exception {
        File[] pictures = new File[WIDTHS.length];
        for (int i = 0; i < WIDTHS.length; i++) pictures[i] = picture("any" + i, WIDTHS[i]);
        for (int seed = 0; seed < 60; seed++) {
            java.util.Random random = new java.util.Random(seed);
            Phone.anew();
            sets(copy(pictures[0]), BOTH, TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME);
            Phone.readable = seed % 2 == 0;
            LauncherStates states = new LauncherStates(new Pictures(), new SavedStates(folder.newFolder(), kept));
            java.util.ArrayDeque<String> was = new java.util.ArrayDeque<>();
            StringBuilder did = new StringBuilder("seed " + seed + (Phone.readable ? ":" : ", not to be read:"));
            int steps = 1 + random.nextInt(6);
            for (int step = 0; step < steps; step++) {
                was.push(worker(this::seen));
                sets(states, 70 + step, random.nextInt(5), (char) ('a' + random.nextInt(WIDTHS.length)), pictures, did);
            }
            int alone = random.nextInt(steps + 1);
            boolean all = true;
            for (int step = steps - 1; all && step >= steps - alone; step--) {
                long answer = 70 + step;
                LauncherStates.Back back = worker(() -> states.undo(7, answer));
                back(did + " undo " + step, was.pop(), back);
                all = back.failed.isEmpty();
            }
            SavedStates.State rest = states.saved().ofChat(7);
            if (rest != null && all) back(did + " all after " + alone, was.getLast(), worker(() -> states.backTo(rest, "")));
        }
    }

    /** What sets one may move it. */
    private File copy(File picture) throws Exception {
        File copy = folder.newFile();
        java.nio.file.Files.copy(picture.toPath(), copy.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        return copy;
    }
}
