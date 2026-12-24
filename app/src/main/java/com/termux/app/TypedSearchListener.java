package com.termux.app;

/** Told of what is typed in the terminal while it may be an app search after the search prefix. */
public interface TypedSearchListener {
    void onTypedChar(char inputChar);
    void onTypedKey(boolean delete, boolean enter);
}
