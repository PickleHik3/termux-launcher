package com.termux.app.editmode;

/**
 * What a Wallpaper door does. Under the Terl desktop there is one look editor, edit mode: a door
 * meant to pick a picture opens its Wallpaper card and starts the card's Change action; any other
 * Wallpaper door opens the card. With Terl off the door is the Appearance editor's picker.
 */
public final class WallpaperDoorPlan {

    public enum Action { PICKER, CARD, CARD_AND_CHANGE }

    private WallpaperDoorPlan() { }

    public static Action of(boolean terlOn, boolean picksPicture) {
        if (!terlOn) return Action.PICKER;
        return picksPicture ? Action.CARD_AND_CHANGE : Action.CARD;
    }

    /**
     * The shader notification's Edit picks a picture: the picker's live host is what opens the
     * shader editor ({@code ShaderEditorRequest.attach}), so under Terl the door must start Change.
     */
    public static final boolean SHADER_DOOR_PICKS_PICTURE = true;
}
