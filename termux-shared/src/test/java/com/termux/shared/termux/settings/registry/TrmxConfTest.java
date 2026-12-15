package com.termux.shared.termux.settings.registry;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** terl.conf: applied all or nothing, once, with follow and default. */
public class TrmxConfTest {

    private final InMemorySettingStore store = new InMemorySettingStore();
    private final List<SettingRefresh> refreshed = new ArrayList<>();
    private final SettingsApplier applier = new SettingsApplier(new SettingsApplier.Host() {
        @Override public boolean isLauncherResumed() { return true; }
        @Override public void run(@NonNull SettingRefresh refresh) { refreshed.add(refresh); }
    });
    private final MemoryRecord record = new MemoryRecord();

    private static final class MemoryRecord implements TrmxConf.Record {
        @Nullable String held;
        @Nullable @Override public String applied() { return held; }
        @Override public void remember(@NonNull String fingerprint) { held = fingerprint; }
    }

    /** A surface value that can follow Global, and one that refuses 99 only while saving. */
    private static final SettingDeclaration SURFACE = SettingDeclaration.integer("look.dock.opacity",
        SettingDeclaration.Store.APP_PREFERENCES, "x", 0, 100, 1, 50, SettingRefresh.LISTENER);
    private static final SettingDeclaration LATE = SettingDeclaration.integer("late.fail",
        SettingDeclaration.Store.APP_PREFERENCES, "y", 0, 100, 1, 0, SettingRefresh.LISTENER);

    private static final class Surfaces implements SettingAdapter {
        int global = 70;
        @Nullable Integer own;

        @Nullable @Override public SettingDeclaration declaration(@NonNull String id) {
            return id.equals(SURFACE.id) ? SURFACE : id.equals(LATE.id) ? LATE : null;
        }
        @NonNull @Override public List<SettingDeclaration> declarations() {
            return Arrays.asList(SURFACE, LATE);
        }
        @Override public boolean canFollow(@NonNull SettingDeclaration d) { return d == SURFACE; }
        @Override public boolean overrides(@NonNull SettingDeclaration d) {
            return d != SURFACE || own != null;
        }
        @NonNull @Override public String get(@NonNull SettingDeclaration d) {
            return d == SURFACE ? String.valueOf(own != null ? own : global) : "0";
        }
        @Nullable @Override public SettingsRegistry.Refusal check(@NonNull SettingDeclaration d,
                                                                 @NonNull String value) {
            return null; // LATE refuses only when saving
        }
        @NonNull @Override public SettingsRegistry.Outcome set(@NonNull SettingDeclaration d,
                                                              @NonNull String value) {
            if (d == LATE) return new SettingsRegistry.Refusal("late.fail refuses " + value, null);
            String old = get(d);
            own = Integer.parseInt(value);
            return new SettingsRegistry.Change(d, old, value);
        }
        @NonNull @Override public SettingsRegistry.Outcome follow(@NonNull SettingDeclaration d) {
            String old = get(d);
            own = null;
            return new SettingsRegistry.Change(d, old, get(d));
        }
    }

    private final Surfaces surfaces = new Surfaces();
    private final SettingsRegistry registry = new SettingsRegistry(which -> store,
        SettingDeclarations.ALL, Collections.singletonList(surfaces));

    private TrmxConf.Outcome sync(String text) {
        return TrmxConf.sync(text, record, registry, applier);
    }

    @Test
    public void aValidFileAppliesEveryLine() {
        TrmxConf.Outcome out = sync("cutout.inset = 12\nterminal.contrast = harder\n");
        assertEquals(TrmxConf.Kind.APPLIED, out.kind);
        assertEquals("12", registry.get("cutout.inset"));
        assertEquals("harder", registry.get("terminal.contrast"));
        assertNotNull(record.held);
    }

    @Test
    public void oneBadLineAppliesNothingAndNamesTheLine() {
        TrmxConf.Outcome out = sync("cutout.inset = 12\nterminal.sparkle = 1\n");
        assertEquals(TrmxConf.Kind.FAILED, out.kind);
        assertEquals(Arrays.asList("line 2: no setting is called \"terminal.sparkle\""), out.errors);
        assertEquals("4", registry.get("cutout.inset"));
        assertNull(record.held);
    }

    @Test
    public void aRefusalWhileSavingRollsBackEarlierLines() {
        surfaces.own = 10;
        TrmxConf.Outcome out = sync("cutout.inset = 12\nlook.dock.opacity = 40\nlate.fail = 5\n");
        assertEquals(TrmxConf.Kind.FAILED, out.kind);
        assertEquals(Arrays.asList("line 3: late.fail refuses 5"), out.errors);
        assertEquals("4", registry.get("cutout.inset"));
        assertEquals("10", registry.get("look.dock.opacity"));
        assertNull(record.held);
        assertTrue(refreshed.isEmpty());
    }

    @Test
    public void aRollbackPutsAFollowerBackOnFollowing() {
        TrmxConf.Outcome out = sync("look.dock.opacity = 40\nlate.fail = 5\n");
        assertEquals(TrmxConf.Kind.FAILED, out.kind);
        assertNull(surfaces.own);
        assertEquals("70", registry.get("look.dock.opacity"));
    }

    @Test
    public void anUnchangedFileIsNotAppliedAgain() {
        String file = "cutout.inset = 12\n";
        assertEquals(TrmxConf.Kind.APPLIED, sync(file).kind);
        store.putInt("status_bar_cutout_margin", 8); // an edit made in the screens
        assertEquals(TrmxConf.Kind.UNCHANGED, sync(file).kind);
        assertEquals("8", registry.get("cutout.inset"));
        assertEquals(TrmxConf.Kind.APPLIED, sync(file + "# changed\n").kind);
        assertEquals("12", registry.get("cutout.inset"));
    }

    @Test
    public void aFileChangedWhileOffAppliesAtTheNextStart() {
        record.held = TrmxConf.fingerprint("cutout.inset = 12\n");
        assertEquals(TrmxConf.Kind.APPLIED, sync("cutout.inset = 13\n").kind);
        assertEquals("13", registry.get("cutout.inset"));
    }

    @Test
    public void aFailedFileIsReportedAgainWhenSavedAgain() {
        assertEquals(TrmxConf.Kind.FAILED, sync("cutout.inset = 999\n").kind);
        assertEquals(TrmxConf.Kind.FAILED, sync("cutout.inset = 999\n").kind);
    }

    @Test
    public void noFileDoesNothing() {
        assertEquals(TrmxConf.Kind.ABSENT, sync(null).kind);
        assertNull(record.held);
    }

    @Test
    public void omittedIdsKeepTheirValues() {
        store.putInt("status_bar_cutout_margin", 8);
        sync("terminal.contrast = softer\n");
        assertEquals("8", registry.get("cutout.inset"));
    }

    @Test
    public void defaultResetsAndFollowPutsASurfaceBackOnGlobal() {
        store.putInt("status_bar_cutout_margin", 8);
        surfaces.own = 10;
        TrmxConf.Outcome out = sync("cutout.inset = default\nlook.dock.opacity = follow\n");
        assertEquals(TrmxConf.Kind.APPLIED, out.kind);
        assertEquals("4", registry.get("cutout.inset"));
        assertNull(surfaces.own);
        assertTrue(registry.follows("look.dock.opacity"));
    }

    @Test
    public void followAndDefaultAreNotPlainValues() {
        assertEquals("cutout.inset has no Global to follow",
            registry.set("cutout.inset", "follow").refusal().reason);
        assertEquals("late.fail has no Global to follow",
            registry.set("late.fail", "FOLLOW").refusal().reason);
        TrmxConf.Outcome out = sync("cutout.inset = follow\n");
        assertEquals(TrmxConf.Kind.FAILED, out.kind);
        assertEquals(Arrays.asList("line 1: cutout.inset has no Global to follow"), out.errors);
        // default on a choice named default still lands on the default
        store.putString("terminal_contrast_level", "harder");
        sync("terminal.contrast = default\n");
        assertEquals("default", registry.get("terminal.contrast"));
    }

    @Test
    public void exportWritesFollowForASurfaceOnGlobalAndReappliesCleanly() {
        String onGlobal = SettingsFile.export(registry);
        assertTrue(onGlobal, onGlobal.contains("\nlook.dock.opacity = follow"));
        surfaces.own = 25;
        String detached = SettingsFile.export(registry);
        assertTrue(detached, detached.contains("\nlook.dock.opacity = 25"));
        assertFalse(detached, detached.contains("= follow"));
        // an exported file applies clean, and leaves a follower following
        surfaces.own = null;
        TrmxConf.Outcome out = sync(onGlobal.replace("late.fail = 0\n", "").replace("\nlate.fail = 0", ""));
        assertEquals(out.errors.toString(), TrmxConf.Kind.APPLIED, out.kind);
        assertNull(surfaces.own);
    }

    @Test
    public void changesReachTheApplierOnlyWhenTheWholeFileLands() {
        sync("terminal.contrast = harder\n");
        assertFalse(refreshed.isEmpty());
    }

    @Test
    public void aRollbackAlsoPutsBackInheritanceWhenOwnValueEqualsGlobal() {
        surfaces.global = 70;
        // following Global at 70; the file sets own 70 (a 70 -> 70 change), then a late refusal
        TrmxConf.Outcome out = sync("look.dock.opacity = 70\nlate.fail = 5\n");
        assertEquals(TrmxConf.Kind.FAILED, out.kind);
        assertNull(surfaces.own);
        assertTrue(registry.follows("look.dock.opacity"));
        // and the other way: own 70, the file says follow, a late refusal
        surfaces.own = 70;
        out = sync("look.dock.opacity = follow\nlate.fail = 6\n");
        assertEquals(TrmxConf.Kind.FAILED, out.kind);
        assertEquals(Integer.valueOf(70), surfaces.own);
    }

    @Test
    public void aStoreThatCannotKeepAValueFailsTheWholeFile() {
        InMemorySettingStore properties = new InMemorySettingStore();
        SettingStore deaf = new SettingStore() {
            @Nullable @Override public String getString(@NonNull String key) { return properties.getString(key); }
            @Override public int getInt(@NonNull String key, int d) { return properties.getInt(key, d); }
            @Override public boolean getBoolean(@NonNull String key, boolean d) { return properties.getBoolean(key, d); }
            @Override public void putString(@NonNull String key, @NonNull String value) {}
            @Override public void putInt(@NonNull String key, int value) {}
            @Override public void putBoolean(@NonNull String key, boolean value) {}
        };
        SettingDeclaration prefsSetting = SettingDeclaration.integer("a.one",
            SettingDeclaration.Store.APP_PREFERENCES, "a_one", 0, 9, 1, 0, SettingRefresh.LISTENER);
        SettingDeclaration propsSetting = SettingDeclaration.integer("a.two",
            SettingDeclaration.Store.PROPERTIES, "a_two", 0, 9, 1, 0, SettingRefresh.LISTENER);
        SettingsRegistry mixed = new SettingsRegistry(which ->
            which == SettingDeclaration.Store.PROPERTIES ? deaf : store,
            Arrays.asList(prefsSetting, propsSetting));
        TrmxConf.Outcome out = TrmxConf.sync("a.one = 3\na.two = 4\n", record, mixed, applier);
        assertEquals(TrmxConf.Kind.FAILED, out.kind);
        assertEquals(Arrays.asList("line 2: a.two could not be saved"), out.errors);
        assertEquals("0", mixed.get("a.one"));
        assertNull(record.held);
    }

    /** A layout-like text setting whose default reads empty and whose reset removes the value. */
    @Test
    public void defaultResetsThroughTheAdapterNotTheDisplayString() {
        final boolean[] removed = {false};
        SettingDeclaration layout = SettingDeclaration.text("layout.x.dock_height", "",
            SettingRefresh.LISTENER);
        SettingAdapter adapter = new SettingAdapter() {
            @Nullable @Override public SettingDeclaration declaration(@NonNull String id) {
                return id.equals(layout.id) ? layout : null;
            }
            @NonNull @Override public List<SettingDeclaration> declarations() {
                return Collections.singletonList(layout);
            }
            @NonNull @Override public String get(@NonNull SettingDeclaration d) { return "40"; }
            @Nullable @Override public SettingsRegistry.Refusal check(@NonNull SettingDeclaration d,
                                                                     @NonNull String v) {
                return v.matches("\\d+") ? null : new SettingsRegistry.Refusal("number", null);
            }
            @NonNull @Override public SettingsRegistry.Outcome set(@NonNull SettingDeclaration d,
                                                                  @NonNull String v) {
                return new SettingsRegistry.Change(d, "40", v);
            }
            @Nullable @Override public SettingsRegistry.Refusal checkReset(@NonNull SettingDeclaration d) {
                return null;
            }
            @NonNull @Override public SettingsRegistry.Outcome reset(@NonNull SettingDeclaration d) {
                removed[0] = true;
                return new SettingsRegistry.Change(d, "40", "");
            }
        };
        SettingsRegistry reg = new SettingsRegistry(which -> store, SettingDeclarations.ALL,
            Collections.singletonList(adapter));
        TrmxConf.Outcome out = TrmxConf.sync("layout.x.dock_height = default\n", record, reg, applier);
        assertEquals(out.errors.toString(), TrmxConf.Kind.APPLIED, out.kind);
        assertTrue(removed[0]);
    }

    /** An adapter that tells an absent field from an empty one, as a layout document does. */
    @Test
    public void rollbackRestoresAnAbsentFieldByRemovingIt() {
        final String[] held = {null}; // null = absent
        SettingDeclaration field = SettingDeclaration.text("layout.x.icon_size", "",
            SettingRefresh.LISTENER);
        SettingAdapter adapter = new SettingAdapter() {
            @Nullable @Override public SettingDeclaration declaration(@NonNull String id) {
                return id.equals(field.id) ? field : id.equals(LATE.id) ? LATE : null;
            }
            @NonNull @Override public List<SettingDeclaration> declarations() {
                return Arrays.asList(field, LATE);
            }
            @NonNull @Override public String get(@NonNull SettingDeclaration d) {
                return held[0] == null ? "" : held[0];
            }
            @Nullable @Override public SettingsRegistry.Refusal check(@NonNull SettingDeclaration d,
                                                                     @NonNull String v) {
                return null;
            }
            @NonNull @Override public SettingsRegistry.Outcome set(@NonNull SettingDeclaration d,
                                                                  @NonNull String v) {
                if (d == LATE) return new SettingsRegistry.Refusal("late.fail refuses", null);
                if (v.isEmpty()) return new SettingsRegistry.Refusal("icon_size is not empty", null);
                String old = get(d);
                held[0] = v;
                return new SettingsRegistry.Change(d, old, v);
            }
            @NonNull @Override public SettingsRegistry.Outcome reset(@NonNull SettingDeclaration d) {
                String old = get(d);
                held[0] = null;
                return new SettingsRegistry.Change(d, old, "");
            }
            @Nullable @Override public SettingsRegistry.Refusal checkReset(@NonNull SettingDeclaration d) {
                return null;
            }
        };
        SettingsRegistry reg = new SettingsRegistry(which -> store, SettingDeclarations.ALL,
            Collections.singletonList(adapter));
        TrmxConf.Outcome out = TrmxConf.sync("layout.x.icon_size = l\nlate.fail = 1\n", record,
            reg, applier);
        assertEquals(TrmxConf.Kind.FAILED, out.kind);
        assertNull(held[0]);
        assertEquals(Arrays.asList("line 2: late.fail refuses"), out.errors);
    }

    @Test
    public void prepareChecksOffTheSavingStep() {
        TrmxConf.Prepared bad = TrmxConf.prepare("cutout.inset = 999\n", record, registry);
        assertEquals(TrmxConf.Kind.FAILED, bad.early().kind);
        TrmxConf.Prepared good = TrmxConf.prepare("cutout.inset = 12\n", record, registry);
        assertNull(good.early());
        assertEquals("4", registry.get("cutout.inset")); // nothing saved until commit
        assertEquals(TrmxConf.Kind.APPLIED, good.commit(record, registry, applier).kind);
        assertEquals("12", registry.get("cutout.inset"));
        assertEquals(TrmxConf.Kind.UNCHANGED,
            TrmxConf.prepare("cutout.inset = 12\n", record, registry).early().kind);
    }
}
