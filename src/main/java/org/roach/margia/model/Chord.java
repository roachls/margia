package org.roach.margia.model;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.roach.margia.controller.Musician;

/**
 * @param notes    notes in the chord
 * @param length   length to play the chord (in ticks)
 * @param velocity velocity to play the chord
 * 
 */
public record Chord(Set<Integer> notes, int length, int velocity) implements MusicianMessage {
    private static final Pattern CHORD_PATTERN = Pattern.compile("\\{\\(([^)]*)\\)/(-?\\d+)/(-?\\d+)\\}");

    /**
     * A 1-tick rest
     */
    public static final Chord REST = new Chord(Collections.emptySet(), 1, 0);

    /**
     * Sanity-checking of notes
     */
    public Chord {
        Objects.requireNonNull(notes);
        if (length < 1)
            length = 1;
        notes = notes.stream().map(n -> Math.clamp(n, -1, 127)).collect(Collectors.toSet());
        velocity = Math.clamp(velocity, Musician.MIN_VELOCITY, Musician.MAX_VELOCITY);
    }

    /**
     * @return the set of notes in the cord
     */
    public Set<Integer> getNotes() { return Collections.unmodifiableSet(notes); }

    /**
     * @return duration to play the chord in ticks
     */
    public int getLength() { return length; }

    /**
     * @return velocity to play the chord
     */
    public int getVelocity() { return velocity; }

    /**
     * @param newLength new duration in ticks
     * @return a new {@link Chord} that is a copy of this one but with the new
     *         length
     */
    public Chord withLength(int newLength) {
        return new Chord(this.notes, newLength, this.velocity);
    }

    /**
     * @param newNotes new notes
     * @return a new {@link Chord} with the given notes but the same velocity and
     *         length
     */
    public Chord withNotes(Collection<Integer> newNotes) {
        return new Chord(newNotes.stream().collect(Collectors.toSet()), this.length, this.velocity);
    }

    /**
     * @param newVelocity new velocity
     * @return a new {@link Chord} that is a copy of this one but with the given
     *         velocity
     */
    public Chord withVelocity(int newVelocity) {
        return new Chord(this.notes, this.length, newVelocity);
    }

    /**
     * @return the average note in this chord (used by the UI)
     */
    public float averageNote() {
        return notes.stream().map(Double::valueOf).collect(Collectors.averagingDouble(d -> d)).floatValue();
    }

    /**
     * @return the notes in this chord normalized to the first octave (notes 0-11)
     */
    public Set<Integer> normalizedNotes() {
        return notes.stream().map(i -> i % 12).collect(Collectors.toSet());
    }

    @Override
    public String toString() {
        var sb = new StringBuffer().append("{");
        var notesStr = notes.stream().map(Note::getNoteName).collect(Collectors.joining(";", "(", ")"));
        sb.append(notesStr);
        sb.append('/').append(velocity).append('/').append(length).append('}');
        return sb.toString();
    }

    /**
     * Parses a single chord string such as "{(0;1;2)/64/1}" or "{(0, 1, 2)/64/1}".
     * 
     * @param input the input string
     * @return a {@link Chord}
     */
    public static Chord fromString(String input) {
        if (input == null) {
            throw new IllegalArgumentException("Input cannot be null");
        }
        Matcher matcher = CHORD_PATTERN.matcher(input.trim());
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Invalid Chord format: " + input);
        }
        return parseMatch(matcher);
    }

    /**
     * Parses a list string such as "[{(0, 1, 2)/64/1},{(6,8,9)/23/2}]".
     * 
     * @param input the input string
     * 
     * @return a list of Chords
     */
    public static List<Chord> listFromString(String input) {
        if (input == null) {
            throw new IllegalArgumentException("Input cannot be null");
        }
        String trimmed = input.trim();
        if (trimmed.equals("[]")) {
            return List.of();
        }
        if (!trimmed.startsWith("[") || !trimmed.endsWith("]")) {
            throw new IllegalArgumentException("Invalid Chord list format: " + input);
        }

        List<Chord> chords = new ArrayList<>();
        Matcher matcher = CHORD_PATTERN.matcher(trimmed);
        while (matcher.find()) {
            chords.add(parseMatch(matcher));
        }

        if (chords.isEmpty()) {
            throw new IllegalArgumentException("No valid Chords found in: " + input);
        }
        return Collections.unmodifiableList(chords);
    }

    private static Chord parseMatch(Matcher matcher) {
        String notesPart = matcher.group(1).trim();
        int velocity = Integer.parseInt(matcher.group(2));
        int length = Integer.parseInt(matcher.group(3));

        Set<Integer> notes = notesPart.isEmpty() ? Set.of()
                : Arrays.stream(notesPart.split("[;,]")).map(String::trim).map(Integer::parseInt)
                        .collect(Collectors.toUnmodifiableSet());

        return new Chord(notes, length, velocity);
    }
}
