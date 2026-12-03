package com.termux.app.assistant.face;

/**
 * The face's named loops and poses, one to one with {@link FacePoses}. The director picks one and
 * morphs into it; {@link FaceGesture} is the short move played from the ready face.
 */
public enum FaceState {
    READY, LISTENING, THINKING, ANSWERING, PLEASED, UNSURE, ASLEEP
}
