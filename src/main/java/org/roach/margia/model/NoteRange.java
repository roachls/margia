package org.roach.margia.model;

import org.roach.margia.controller.Musician;

/**
 * Represents the range of notes that a {@link Musician} is allowed to play
 * 
 * @param low  the lowest note in the range
 * @param high the highest note in the range
 */
public record NoteRange(int low, int high) {

    /**
     * Standard 1-octave drum pad range (C1–B1)
     */
    public static final NoteRange DRUMPAD = new NoteRange(Octave.O1);

    /**
     * @param low  low note
     * @param high high note
     * @throws IllegalArgumentException if low or high are outside of the range
     *                                  0-127, or if low > high
     */
    public NoteRange {
        if (low < 0 || low > 127)
            throw new IllegalArgumentException("Range low must be between 0 and 127 inclusive");
        if (high < 0 || high > 127)
            throw new IllegalArgumentException("Range high must be between 0 and 127 inclusive");
        if (low > high)
            throw new IllegalArgumentException("Range low must be less than or equal to range high");
    }

    /**
     * Constructs a range of the given octave
     * 
     * @param octave the octave
     */
    public NoteRange(Octave octave) {
        this(octave.getLow(), octave.getHigh());
    }

    /**
     * Constructs a range from the lowest note of the start octave to the highest
     * note of the end octave
     * 
     * @param start start {@link Octave}
     * @param end   end {@link Octave}
     */
    public NoteRange(Octave start, Octave end) {
        this(start.getLow(), end.getHigh());
    }

    /**
     * @param newLow new low note
     * @return a new {@link NoteRange} with the given low note
     */
    public NoteRange withLow(int newLow) {
        return new NoteRange(newLow, this.high);
    }

    /**
     * @param newHigh the new high note
     * @return a new {@link NoteRange} with the given high note
     */
    public NoteRange withHigh(int newHigh) {
        return new NoteRange(this.low, newHigh);
    }

    /**
     * @return the span from low to high
     */
    public int span() {
        return high - low;
    }

    /**
     * @param note MIDI note number to test
     * @return {@code true} if {@code note} is within {@code [low, high]}
     */
    public boolean contains(int note) {
        return note >= low && note <= high;
    }

    /**
     * Moves the note by octaves until it is within range
     * 
     * @param originalNote the original note
     * @return a note that is in the range of this {@link NoteRange}, or
     *         {@link Note#REST} if input is a rest
     */
    public int adjustToRangeByOctaves(int originalNote) {
        if (originalNote == Note.REST) {
            return Note.REST;
        }
        int nStart = originalNote;
        while (nStart > high && nStart - 12 >= low) {
            nStart -= 12;
        }
        while (nStart < low && nStart + 12 <= high) {
            nStart += 12;
        }
        return Math.clamp(nStart, low, high);
    }

    /**
     * @return a new {@link NoteRange} instance that is a copy of this one
     */
    public NoteRange copy() {
        return new NoteRange(low, high);
    }

    @Override
    public String toString() {
        return "NoteRange[%s - %s]".formatted(Note.getNoteName(low), Note.getNoteName(high));
    }
}
