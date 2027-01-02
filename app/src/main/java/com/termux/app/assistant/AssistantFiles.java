package com.termux.app.assistant;

import android.app.Activity;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.webkit.MimeTypeMap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.R;
import com.termux.app.ShareFileProvider;
import com.termux.app.notice.AppNotice;
import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

/** The files that answers made and name, for the user to open and to go to (ADR 0092 §7). Main thread. */
final class AssistantFiles {
    /** "greet.py:12", and the same as a page's link has it. */
    private static final Pattern LINE = Pattern.compile("(?:(?::\\d+)+|#L\\d+(?:-L?\\d+)?)$");
    private static final int PATH_CHARS = 512, LOOK_BYTES = 4096;
    /** Text that an app shows as more than text. */
    private static final Set<String> MORE_THAN_TEXT = new HashSet<>(Arrays.asList("text/html", "text/calendar", "text/vcard", "text/x-vcard", "image/svg+xml",
        "application/pdf", "application/rtf", "application/postscript"));

    private AssistantFiles() {
    }

    /**
     * The file {@code said} names, null for none that is there: one of {@code made}, the paths the answer worked at, else
     * what {@code leads} finds, which knows where the chat works.
     */
    @Nullable
    static File named(@NonNull String said, @NonNull Collection<String> made, @NonNull Function<String, File> leads) {
        String path = said.trim();
        if (path.startsWith("file://")) path = Uri.decode(path.substring(7));
        path = LINE.matcher(path).replaceFirst("");
        while (path.startsWith("./")) path = path.substring(2);
        if (path.isEmpty() || path.length() > PATH_CHARS || path.indexOf('\n') >= 0) return null;
        for (String each : made) {
            if (!each.equals(path) && !each.endsWith("/" + path)) continue;
            File file = new File(each);
            if (file.isFile()) return file;
        }
        // Of a plain word nobody can tell that it is meant as a file's name.
        if (path.startsWith("-") || path.indexOf('/') < 0 && path.indexOf('.') < 0) return null;
        File file = leads.apply(path);
        return file != null && file.isFile() ? file : null;
    }

    /** Whether it is there and lies where another app can be given it: not among Android's own, nor the app's settings. */
    static boolean opens(@NonNull Context context, @NonNull File file) {
        try {
            return file.isFile() && uri(context, file) != null;
        } catch (RuntimeException e) {
            return false;
        }
    }

    @NonNull
    private static Uri uri(@NonNull Context context, @NonNull File file) {
        return androidx.core.content.FileProvider.getUriForFile(context, ShareFileProvider.AUTHORITY, given(context.getFilesDir(), file));
    }

    /** Opens it in the user's app for it, to change it there too, but for a picture the chat keeps; says so where none can. */
    static void open(@NonNull Context context, @NonNull File file) {
        if (!file.isFile()) {
            AppNotice.show(context, context.getString(R.string.assistant_file_gone, file.getName()));
            return;
        }
        try {
            Uri uri = uri(context, file);
            Intent view = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, type(file))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | (isKept(context, file) ? 0 : Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
            view.setClipData(ClipData.newRawUri("", uri));
            Intent opens = elsewhere(context.getPackageManager(), context.getPackageName(), view);
            if (opens != null) {
                if (!(context instanceof Activity)) opens.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(opens);
                return;
            }
        } catch (RuntimeException ignored) {
            // What opens it went away meanwhile.
        }
        AppNotice.show(context, context.getString(R.string.assistant_file_no_app, file.getName()));
    }

    /** What a model saw stays as it saw it. */
    private static boolean isKept(@NonNull Context context, @NonNull File file) {
        return file.getPath().startsWith(new File(context.getFilesDir(), "assistant").getPath() + "/");
    }

    /** {@code file} by the name the provider has for the app's own folder: Android has two, and neither is a link to the other. */
    @NonNull
    private static File given(@NonNull File own, @NonNull File file) {
        String files = TermuxConstants.TERMUX_FILES_DIR_PATH + "/", path = file.getPath();
        return path.startsWith(files) ? new File(own, path.substring(files.length())) : file;
    }

    /** {@code view} for another app than this one, which takes every file only to save it; null where there is none. */
    @Nullable
    private static Intent elsewhere(@NonNull PackageManager packages, @NonNull String own, @NonNull Intent view) {
        List<ComponentName> ours = new ArrayList<>(), others = new ArrayList<>();
        for (ResolveInfo each : packages.queryIntentActivities(view, PackageManager.MATCH_DEFAULT_ONLY)) {
            (each.activityInfo.packageName.equals(own) ? ours : others).add(new ComponentName(each.activityInfo.packageName, each.activityInfo.name));
        }
        if (others.isEmpty()) return null;
        if (others.size() == 1) return view.setComponent(others.get(0));
        // With no app chosen for good that is Android's own question which, where this one would stand among them.
        ResolveInfo usual = packages.resolveActivity(view, PackageManager.MATCH_DEFAULT_ONLY);
        if (ours.isEmpty() || usual != null && others.contains(new ComponentName(usual.activityInfo.packageName, usual.activityInfo.name))) return view;
        return Intent.createChooser(view, null).putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, ours.toArray(new ComponentName[0]));
    }

    /** What the user's apps know it as: a program's source, a list of settings and the like are text to most of them. */
    @VisibleForTesting
    @NonNull
    static String type(@NonNull File file) {
        String name = file.getName(), known = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT));
        if (isText(file)) return known != null && MORE_THAN_TEXT.contains(known) ? known : "text/plain";
        return known == null ? "application/octet-stream" : known;
    }

    private static boolean isText(@NonNull File file) {
        byte[] start = new byte[LOOK_BYTES];
        try (InputStream in = new FileInputStream(file)) {
            int read = in.read(start);
            for (int i = 0; i < read; i++) if (start[i] == 0) return false;
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
