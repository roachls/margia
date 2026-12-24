package org.roach.margia.actions;

import java.util.Set;
import java.util.TreeSet;

import org.roach.margia.controller.Musician;
import org.roach.margia.model.Chord;

/**
 * Tell the given {@link Musician} to roll the given dice, and if the resulting
 * number is less than or equal to the given <code>num</code>, then a random
 * chord will be selected in the current key and the musician will play it. If
 * the result of the die roll is greater then <code>num</code>, nothing will
 * happen.
 * 
 * @param musician The musician
 * @param numNotes number of notes in chord
 * @param length   duration of the chord in ticks
 * @param velocity velocity of the chord
 */
public record PlayRandomChord(Musician musician, int numNotes, int length, int velocity) implements MusicalAction {

    /**
     * @param musician the {@link Musician} that will play the notes
     * @param numNotes number of notes in chord
     */
    public PlayRandomChord(Musician musician, int numNotes) {
        this(musician, numNotes, 1, Musician.START_VELOCITY);
    }

    @Override
    public void perform() {
        Set<Integer> randomNotes = new TreeSet<>();
        int attempts = 0;
        int maxAttempts = numNotes * 20;
        while (randomNotes.size() < numNotes && attempts < maxAttempts) {
            randomNotes.add(musician.getKey().randomNote());
            attempts++;
        }
        var chord = new Chord(randomNotes, length, velocity);
        musician.getLogger().atDebug().log("{}: playing {} (requested size={})", musician.getId(), chord, numNotes);
        musician.playChord(chord);
    }

}
