package com.termux.app.controlbar;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import com.termux.app.launcher.notifications.LauncherNotificationAccess;
import com.termux.app.launcher.widget.builtin.NotificationsWidgetData;
import com.termux.app.launcher.widget.builtin.NotificationsWidgetView;
import com.termux.launcherctl.LauncherCtlNotificationListener;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Reads what the Dock's Notifications item lists, off the main thread, as the Home Notifications
 * widget reads it: the shade's notifications newest first and their apps' icons, drawn once at the
 * item's icon size into a bounded store. Read only while an item shows more than the bell, and
 * again whenever the notifications change.
 */
final class DockNotesFeed {

    /** The most notifications read: the three newest are shown, the rest only counted. */
    static final int LIMIT = 40;
    /** The most app icons kept; each is a small square bitmap. */
    static final int ICONS = 12;

    /** Hears the notes once read, on the main thread. */
    interface Sink {
        @MainThread
        void onNotes(@NonNull DockNotes notes);
    }

    @NonNull private final Context mContext;
    @NonNull private final Sink mSink;
    @NonNull private final Handler mMain = new Handler(Looper.getMainLooper());
    /** One worker that ends when idle, so a Dock without the item keeps no thread. */
    @NonNull private final ThreadPoolExecutor mWorker = new ThreadPoolExecutor(0, 1, 30L, TimeUnit.SECONDS,
        new LinkedBlockingQueue<>(), runnable -> {
            Thread thread = new Thread(runnable, "dock-notes");
            thread.setDaemon(true);
            return thread;
        });
    @NonNull private final LruCache<String, Drawable> mIcons = new LruCache<>(ICONS);
    private int mIconPx;
    private int mTicket;
    private boolean mQueued;
    /** A refresh came while a read was running. */
    private boolean mDirty;

    /** Reads the notes off the main thread; the feed's own {@link #read} outside tests. */
    interface Reader {
        @WorkerThread
        @NonNull
        DockNotes read(int iconPx);
    }

    @NonNull private final Reader mReader;
    @NonNull private final java.util.function.BooleanSupplier mAccess;

    DockNotesFeed(@NonNull Context context, @NonNull Sink sink) {
        mContext = context.getApplicationContext();
        mSink = sink;
        mReader = this::read;
        mAccess = () -> LauncherNotificationAccess.isEnabled(mContext);
    }

    /** A feed reading through {@code reader}, with notification access as {@code access} says. */
    DockNotesFeed(@NonNull Context context, @NonNull Sink sink, @NonNull Reader reader,
                  @NonNull java.util.function.BooleanSupplier access) {
        mContext = context.getApplicationContext();
        mSink = sink;
        mReader = reader;
        mAccess = access;
    }

    /** Reads again, icons drawn {@code iconPx} square; a read already waiting covers this one. */
    @MainThread
    void refresh(int iconPx) {
        if (iconPx != mIconPx) {
            mIcons.evictAll();
            mIconPx = iconPx;
        }
        if (!mAccess.getAsBoolean()) {
            mSink.onNotes(DockNotes.EMPTY);
            return;
        }
        if (mQueued) {
            // A read is running: it may have missed this change, so one more follows it.
            mDirty = true;
            return;
        }
        mQueued = true;
        mDirty = false;
        final int ticket = ++mTicket;
        final int px = iconPx;
        try {
            mWorker.execute(() -> {
                DockNotes notes = DockNotes.EMPTY;
                try {
                    notes = mReader.read(px);
                } catch (Throwable ignored) {
                    // Out of memory drawing an icon, say: the bell stands, and the next change reads again.
                } finally {
                    DockNotes read = notes;
                    mMain.post(() -> landed(ticket, read));
                }
            });
        } catch (RuntimeException e) {
            mQueued = false;
        }
    }

    /** A read came back: told when it is still wanted, and read again when a change came meanwhile. */
    @MainThread
    private void landed(int ticket, @NonNull DockNotes notes) {
        mQueued = false;
        if (ticket != mTicket) return;
        mSink.onNotes(notes);
        if (mDirty) refresh(mIconPx);
    }

    /** Lets what was read go: the item is gone. */
    @MainThread
    void release() {
        mTicket++;
        mDirty = false;
        mIcons.evictAll();
    }

    @WorkerThread
    @NonNull
    private DockNotes read(int iconPx) {
        try {
            NotificationsWidgetData.Snapshot snapshot = NotificationsWidgetData.select(
                NotificationsWidgetView.readRows(mContext), System.currentTimeMillis(), LIMIT,
                LauncherCtlNotificationListener.activeSilentKeys(), LauncherCtlNotificationListener.replyableKeys());
            Map<String, Drawable> icons = new HashMap<>();
            PackageManager pm = mContext.getPackageManager();
            int drawn = 0;
            for (NotificationsWidgetData.Item item : snapshot.items) {
                if (drawn >= ICONS) break;
                if (icons.containsKey(item.packageName)) continue;
                Drawable icon = mIcons.get(item.packageName);
                if (icon == null) {
                    icon = draw(pm, item.packageName, iconPx);
                    if (icon != null) mIcons.put(item.packageName, icon);
                }
                if (icon != null) icons.put(item.packageName, icon);
                drawn++;
            }
            return new DockNotes(snapshot.items, icons);
        } catch (RuntimeException e) {
            return DockNotes.EMPTY;
        }
    }

    /** {@code packageName}'s icon rasterised {@code px} square, or null. */
    @WorkerThread
    private Drawable draw(@NonNull PackageManager pm, @NonNull String packageName, int px) {
        if (px <= 0) return null;
        try {
            Drawable source = pm.getApplicationIcon(packageName);
            Bitmap bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
            source.setBounds(0, 0, px, px);
            source.draw(new Canvas(bitmap));
            return new BitmapDrawable(mContext.getResources(), bitmap);
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return null;
        }
    }
}
