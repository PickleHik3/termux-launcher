package com.termux.app;

import androidx.core.content.FileProvider;

import com.termux.shared.termux.TermuxConstants;

/**
 * Serves the files the launcher hands to the share sheet (Termux AI's diagnostics under
 * {@code files/tai/}, {@code res/xml/share_file_paths.xml}). Its own class, so its manifest entry
 * never merges with another library's {@link FileProvider}.
 */
public final class ShareFileProvider extends FileProvider {

    /** The provider's authority in this edition; the manifest declares the same. */
    public static final String AUTHORITY = TermuxConstants.TERMUX_PACKAGE_NAME + ".share";
}
