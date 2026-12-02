package com.termux.app.launcher.items;

import androidx.annotation.NonNull;

import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.PinnedFolderItem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What a carry holds when it is let go over an {@link ItemTarget} (spec section 4.1): an app, a
 * folder with its apps, a shortcut or widget (Home only), or a stack of several in pick order.
 */
public abstract class Payload {

    /** What kind of thing is carried. */
    public enum Kind { APP, FOLDER, SHORTCUT, WIDGET, STACK }

    private Payload() {}

    @NonNull
    public abstract Kind kind();

    /** An app: a Home icon, a dock pin or a drawer entry. */
    public static final class App extends Payload {
        @NonNull public final AppRef app;

        public App(@NonNull AppRef app) {
            this.app = app;
        }

        @NonNull @Override public Kind kind() { return Kind.APP; }
    }

    /** A folder with its apps, as the dock holds one (its name, apps, look and id travel with it). */
    public static final class Folder extends Payload {
        @NonNull public final PinnedFolderItem folder;

        public Folder(@NonNull PinnedFolderItem folder) {
            this.folder = folder;
        }

        @NonNull @Override public Kind kind() { return Kind.FOLDER; }
    }

    /** A shortcut on Home, by its Home key. */
    public static final class Shortcut extends Payload {
        public final int key;

        public Shortcut(int key) {
            this.key = key;
        }

        @NonNull @Override public Kind kind() { return Kind.SHORTCUT; }
    }

    /** A widget on Home, by its Home key. */
    public static final class Widget extends Payload {
        public final int key;

        public Widget(int key) {
            this.key = key;
        }

        @NonNull @Override public Kind kind() { return Kind.WIDGET; }
    }

    /** Several picked items, in pick order; a stack inside a stack is laid flat. */
    public static final class Stack extends Payload {
        @NonNull public final List<Payload> items;

        public Stack(@NonNull List<? extends Payload> items) {
            List<Payload> flat = new ArrayList<>(items.size());
            for (Payload item : items) {
                if (item instanceof Stack) flat.addAll(((Stack) item).items);
                else flat.add(item);
            }
            this.items = Collections.unmodifiableList(flat);
        }

        @NonNull @Override public Kind kind() { return Kind.STACK; }

        /** Whether every item is an app. */
        public boolean onlyApps() {
            for (Payload item : items) if (item.kind() != Kind.APP) return false;
            return !items.isEmpty();
        }
    }
}
