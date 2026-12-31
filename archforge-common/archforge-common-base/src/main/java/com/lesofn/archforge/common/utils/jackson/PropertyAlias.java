package com.lesofn.archforge.common.utils.jackson;

import java.io.Serializable;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/** Tracks two input names for one property and rejects conflicting values in either order. */
public final class PropertyAlias implements Serializable {
    private static final long serialVersionUID = 1L;
    private final String canonical;
    private final String legacy;
    private transient boolean canonicalRead;
    private transient boolean legacyRead;

    public PropertyAlias(String canonical, String legacy) {
        this.canonical = canonical;
        this.legacy = legacy;
    }

    public <T> @Nullable T read(String name, @Nullable T current, @Nullable T incoming) {
        boolean canonicalName = canonical.equals(name);
        if (!canonicalName && !legacy.equals(name)) {
            throw new IllegalArgumentException("Unknown property name: " + name);
        }
        if ((canonicalName ? legacyRead : canonicalRead) && !Objects.equals(current, incoming)) {
            throw new IllegalArgumentException(canonical + " conflicts with " + legacy);
        }
        if (canonicalName) {
            canonicalRead = true;
        } else {
            legacyRead = true;
        }
        return incoming;
    }
}
