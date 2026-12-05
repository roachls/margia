package org.roach.margia.actions;

import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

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
        Set<Integer> randomNotes = IntStream.range(0, numNotes).map(_ -> musician.getKey().randomNote())
                .mapToObj(Integer::valueOf).sorted().distinct().collect(Collectors.toSet());
        var chord = new Chord(randomNotes, 1, Musician.START_VELOCITY);
        musician.getLogger().atDebug().log("{}: playing {}", musician.getId(), chord);
        musician.playChord(chord);
    }

}
