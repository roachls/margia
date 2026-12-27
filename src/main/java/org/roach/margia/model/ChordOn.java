package org.roach.margia.model;

import java.util.Objects;
import java.util.UUID;

/**
 * A note onset whose release is paired by {@code eventId}.
 * 
 * @param eventId  Unique ID for this event so that it can be paired with the
 *                 corresponding ChordOff
 * @param note     the note being turned on
 * @param velocity the velocity of the note
 * @param tick     the tick number at which this event occurred
 */
public record ChordOn(UUID eventId, int note, int velocity, long tick) implements MusicianMessage {
    /**
     * @throws IllegalArgumentException if the note, velocity, or tick number are
     *                                  invalid
     */
    public ChordOn {
        Objects.requireNonNull(eventId);
        if (note < 0 || note > 127) {
            throw new IllegalArgumentException("MIDI note must be between 0 and 127");
        }
        if (velocity < 1 || velocity > 127) {
            throw new IllegalArgumentException("NOTE_ON velocity must be between 1 and 127");
        }
        if (tick < 0) {
            throw new IllegalArgumentException("Tick cannot be negative");
        }
    }
}
