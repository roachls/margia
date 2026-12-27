package org.roach.margia.model;

import java.util.Objects;
import java.util.UUID;

/**
 * A note release, paired with its onset by {@code eventId}.
 * 
 * @param eventId Unique ID to pair ChordOn and ChordOff events together
 * @param tick    tick number of this event
 */
public record ChordOff(UUID eventId, long tick) implements MusicianMessage {
    @SuppressWarnings("javadoc")
    public ChordOff {
        Objects.requireNonNull(eventId);
        if (tick < 0) {
            throw new IllegalArgumentException("Tick cannot be negative");
        }
    }
}
