package com.aarchiver.ar.archive;

import java.io.IOException;

/** Thrown when an archive cannot be opened for browsing. {@link #kind} tells the UI why. */
public final class ArchiveBrowseException extends IOException {
    public enum Kind {
        /** The format has no browsing support in this build (for example RAR). */
        UNSUPPORTED,
        /** The archive is encrypted in a way this build cannot open (for example encrypted 7Z). */
        ENCRYPTED_UNSUPPORTED,
        /** The archive is damaged, truncated or not really an archive of the detected format. */
        CORRUPTED,
        /** The archive has too many entries to index with the memory available. */
        TOO_LARGE,
        /** The user cancelled scanning. */
        CANCELLED,
        /** The file could not be read. */
        IO
    }

    public final Kind kind;

    public ArchiveBrowseException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
    }
}
