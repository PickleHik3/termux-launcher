package com.termux.shared.termux.settings.registry;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;

/**
 * An id source the registry consults after its own declarations: a store that already validates
 * its own values (the look grid, the layout documents) answers for a family of ids ({@code
 * look.dock.opacity}, {@code layout.home.search_field}) without re-declaring each one. The adapter
 * validates, saves and refreshes by the same code the store's own door uses, so its refusals are
 * that door's; the registry only routes. {@link SettingsRegistry#list} and later {@code export}
 * iterate {@link #declarations()} beside the registry's own.
 */
public interface SettingAdapter {

    /**
     * The declaration {@code id} names when this adapter answers for it, else null. Cheap and
     * free of I/O: it checks the id's shape, so a refusal for a value is the store's to give.
     */
    @Nullable
    SettingDeclaration declaration(@NonNull String id);

    /** The ids worth listing, with their ranges; may read the store. */
    @NonNull
    List<SettingDeclaration> declarations();

    /** The current value of a declaration this adapter returned, as text. */
    @NonNull
    String get(@NonNull SettingDeclaration declaration);

    /**
     * Whether {@code declaration} holds a value of its own, so a settings file carries it: false
     * for a value that follows another (a surface's opacity that follows Global), so an export
     * then apply leaves it following. Every id overrides unless the adapter says otherwise.
     */
    default boolean overrides(@NonNull SettingDeclaration declaration) {
        return true;
    }

    /**
     * Whether {@code declaration} may follow another value (a surface's own value that can go back
     * to following Global). A settings file's {@code follow} is refused for an id that cannot.
     * Surfaces that hold own values declare it here: {@link #overrides} then says which are
     * detached now, and {@link #follow} puts one back.
     */
    default boolean canFollow(@NonNull SettingDeclaration declaration) {
        return false;
    }

    /**
     * Puts {@code declaration}'s own value back on what it follows: a Change (old value as it
     * read, new value as it reads now) or a Refusal. Called only when {@link #canFollow}; like
     * {@link #set} it carries out the refresh itself.
     */
    @NonNull
    default SettingsRegistry.Outcome follow(@NonNull SettingDeclaration declaration) {
        return new SettingsRegistry.Refusal(declaration.id + " cannot follow", null);
    }

    /**
     * What {@link #follow} would refuse, without saving; null when it would be saved. Called only
     * when {@link #canFollow}. Inside a file ({@link #beginFile}) it is a line of that file like
     * {@link #check}.
     */
    @Nullable
    default SettingsRegistry.Refusal checkFollow(@NonNull SettingDeclaration declaration) {
        return null;
    }

    /**
     * Whether {@code declaration} is listed only so a settings file can take it away (a Dock row
     * the layout no longer has): an export writes {@code default} for it, and a listing of current
     * values leaves it out.
     */
    default boolean removed(@NonNull SettingDeclaration declaration) {
        return false;
    }

    /**
     * A settings file starts on the calling thread. Until {@link #endFile}, this thread's
     * {@link #check}, {@link #checkReset}, {@link #checkFollow}, {@link #set}, {@link #reset} and
     * {@link #follow} may be lines of one batch: an adapter whose lines only make sense together
     * (a row that names a button defined further down) gathers them on a draft, in file order,
     * and judges or saves the result in {@link #finishFile}. The default saves line by line.
     */
    default void beginFile() {}

    /**
     * Every line of the file is in. Null when the batch holds (and, when {@code save}, was
     * saved in one write); else why the whole file is refused, and nothing of it is saved. A
     * reason that begins with an id followed by {@code :} or a space is reported at the last line
     * of the file that names that id.
     */
    @Nullable
    default SettingsRegistry.Refusal finishFile(boolean save) {
        return null;
    }

    /** The file is over on this thread, saved or not: a batch not saved is dropped. */
    default void endFile() {}

    /**
     * Puts {@code declaration} back to its own default: a settings file's {@code default}. The
     * default here is {@code set(declaration, declaration.defaultValue())}, right for a setting
     * whose default is a value it can be set to; an adapter whose default is "nothing stored"
     * (a layout field, whose default value reads empty) overrides it to remove the stored value.
     */
    @NonNull
    default SettingsRegistry.Outcome reset(@NonNull SettingDeclaration declaration) {
        return set(declaration, declaration.defaultValue());
    }

    /**
     * The value one step {@code up} or down from {@code current}, for a setting whose steps are not
     * even (Blur keeps only its stops); null for the declaration's own step.
     */
    @Nullable
    default String nextStep(@NonNull SettingDeclaration declaration, @NonNull String current, boolean up) {
        return null;
    }

    /** What {@link #reset} would refuse without saving; null when it would be saved. */
    @Nullable
    default SettingsRegistry.Refusal checkReset(@NonNull SettingDeclaration declaration) {
        return check(declaration, declaration.defaultValue());
    }

    /**
     * What {@link #set} would refuse for {@code value}, without saving or refreshing: the same
     * Refusal, or null when the value would be saved. {@code config apply} checks a whole file
     * with it before writing any line.
     */
    @Nullable
    SettingsRegistry.Refusal check(@NonNull SettingDeclaration declaration, @NonNull String value);

    /**
     * Validates and saves {@code value}, and carries out the refresh itself, so a caller on any
     * thread need not: a {@link SettingsRegistry.Change} (whose declaration should name
     * {@link SettingRefresh#LISTENER}, so the applier adds nothing) or a Refusal.
     */
    @NonNull
    SettingsRegistry.Outcome set(@NonNull SettingDeclaration declaration, @NonNull String value);
}
