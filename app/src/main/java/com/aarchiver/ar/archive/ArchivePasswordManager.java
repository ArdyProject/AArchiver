package com.aarchiver.ar.archive;

import java.util.Arrays;

/**
 * Keeps the password of the archive that is currently open, in memory only, so that several operations
 * (extract, preview, test) do not ask for it again. It is never written to disk or to the log and is wiped
 * when the archive is closed. Every operation gets its own copy, because Phase 3 operations wipe the array
 * they receive.
 */
public final class ArchivePasswordManager {
    private char[] password;

    public synchronized void set(char[] value) {
        clear();
        password = value == null || value.length == 0 ? null : value.clone();
    }

    public synchronized boolean hasPassword() {
        return password != null;
    }

    /** A fresh copy for one operation, or null when no password is stored. The callee may wipe it. */
    public synchronized char[] copy() {
        return password == null ? null : password.clone();
    }

    public synchronized void clear() {
        if (password != null) {
            Arrays.fill(password, '\0');
            password = null;
        }
    }
}
