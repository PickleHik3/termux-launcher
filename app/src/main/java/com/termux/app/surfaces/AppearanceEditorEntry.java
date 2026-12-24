package com.termux.app.surfaces;

import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.TermuxActivity;

/**
 * Every door into edit mode's looks from outside the launcher's window. A door names the object
 * whose card should be up when edit mode opens; null opens it on the Global look.
 *
 * <pre>
 *   // anywhere with a Context:
 *   AppearanceEditorEntry.open(context, EditorCard.DOCK);
 * </pre>
 *
 * <p>The intent is the launcher's own ({@link TermuxActivity#EXTRA_SURFACE_EDITOR} with the card's
 * key as {@link TermuxActivity#EXTRA_SURFACE_EDITOR_SECTION}), so the old Settings deep links that
 * name {@code dock}, {@code keyboard}, {@code status} or {@code canvas} open the same cards.
 * Doors inside the launcher's window open edit mode directly on the page's own object.</p>
 */
public final class AppearanceEditorEntry {

    private AppearanceEditorEntry() {}

    /**
     * The {@link EditorDoor#doorName} of the door that built the intent, so the launcher logs
     * that door's line when edit mode opens; absent is {@link EditorDoor#SECTION_INTENT}.
     */
    public static final String EXTRA_DOOR = "com.termux.app.extra.EDITOR_DOOR";

    /**
     * The intent that brings the launcher forward with edit mode open on {@code card}, naming the
     * {@code door} that sends it.
     */
    @NonNull
    public static Intent intent(@NonNull Context context, @Nullable EditorCard card,
                                @Nullable EditorDoor door) {
        Intent intent = new Intent(context, TermuxActivity.class);
        if (door != null)
            intent.putExtra(EXTRA_DOOR, door.doorName);
        intent.putExtra(TermuxActivity.EXTRA_SURFACE_EDITOR, true);
        if (card != null)
            intent.putExtra(TermuxActivity.EXTRA_SURFACE_EDITOR_SECTION, card.key);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return intent;
    }

    /**
     * The shader the wallpaper picker opens its editor on, as
     * {@link com.termux.app.chrome.wallpaper.ShaderEditorRequest#encode} writes it.
     */
    public static final String EXTRA_SHADER = "com.termux.app.extra.EDITOR_SHADER";

    /**
     * The intent that brings the launcher forward with the wallpaper picker up and its shader
     * editor open on shader {@code id}; {@code photoFlow} opens it as a shader from a photo.
     */
    @NonNull
    public static Intent shaderIntent(@NonNull Context context, @NonNull String id, boolean photoFlow) {
        return intent(context, null, null)
            .putExtra(EXTRA_SHADER, com.termux.app.chrome.wallpaper.ShaderEditorRequest.encode(id, photoFlow));
    }

    /** Opens edit mode on {@code card} from any context. */
    public static void open(@NonNull Context context, @Nullable EditorCard card) {
        Intent intent = intent(context, card, null);
        if (!(context instanceof android.app.Activity))
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }

    /** The card an intent's section names, or null for none. */
    @Nullable
    public static EditorCard cardOf(@Nullable String section) {
        return EditorCard.forKey(section);
    }
}
