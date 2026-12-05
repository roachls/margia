package org.roach.margia.actions;

import java.util.Set;
import java.util.TreeSet;

import org.roach.margia.controller.Musician;
import org.roach.margia.model.Chord;

/**
 * Generates and plays a random chord of the specified size.
 *
 * @param musician The musician
 * @param numNotes number of notes in chord
 */
public record PlayPseudoRandomChord(Musician musician, int numNotes) implements MusicalAction {

    @Override
    public void perform() {
        Set<Integer> randomNotes = new TreeSet<>();
        int attempts = 0;
        int maxAttempts = numNotes * 20;
        while (randomNotes.size() < numNotes && attempts < maxAttempts) {
            randomNotes.add(musician.getKey().randomNote());
            attempts++;
        }
        var chord = new Chord(randomNotes, 1, Musician.START_VELOCITY);
        musician.getLogger().atDebug().log("{}: playing {} (requested size={})", musician.getId(), chord, numNotes);
        musician.playChord(chord);
    }

}
