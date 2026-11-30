package org.roach.margia.model;

import java.util.Optional;

/**
 * Convenience enumeration of MIDI notes as octaves. Because O8 is incomplete
 * (only 8 notes, C8–G8), it is not included. All octaves span from C to B.
 */
public enum Octave {
    /**
     * -2 octave (MIDI notes 0–11)
     */
    O_NEG2(-2),
    /**
     * -1 octave (MIDI notes 12–23)
     */
    O_NEG1(-1),
    /**
     * Octave 0 (MIDI notes 24–35)
     */
    O0(0),
    /**
     * Octave 1 (MIDI notes 36–47)
     */
    O1(1),
    /**
     * Octave 2 (MIDI notes 48–59)
     */
    O2(2),
    /**
     * Octave 3 (MIDI notes 60–71, middle C octave)
     */
    O3(3),
    /**
     * Octave 4 (MIDI notes 72–83)
     */
    O4(4),
    /**
     * Octave 5 (MIDI notes 84–95)
     */
    O5(5),
    /**
     * Octave 6 (MIDI notes 96–107)
     */
    O6(6),
    /**
     * Octave 7 (MIDI notes 108–119)
     */
    O7(7);

    private final int octaveNumber;
    private final int low;
    private final int high;

    Octave(int octaveNumber) {
        this.octaveNumber = octaveNumber;
        this.low = (octaveNumber + 2) * 12;
        this.high = this.low + 11;
    }

    /**
     * @return the numeric octave index (-2 through 7)
     */
    public int getOctaveNumber() { return octaveNumber; }

    /**
     * @return lowest MIDI note number in the octave (C)
     */
    public int getLow() { return low; }

    /**
     * @return highest MIDI note number in the octave (B)
     */
    public int getHigh() { return high; }

    /**
     * @param noteNumber MIDI note number to test
     * @return {@code true} if {@code noteNumber} lies within {@code [low, high]}
     */
    public boolean contains(int noteNumber) {
        return noteNumber >= low && noteNumber <= high;
    }

    /**
     * @param noteNumber MIDI note number (0–119)
     * @return the {@link Octave} containing the note, or empty if out of range
     *         (e.g., {@link Note#REST} or octave 8)
     */
    public static Optional<Octave> forNote(int noteNumber) {
        for (Octave octave : values()) {
            if (octave.contains(noteNumber)) {
                return Optional.of(octave);
            }
        }
        return Optional.empty();
    }
}
