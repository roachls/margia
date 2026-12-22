package org.roach.margia.actions;

import org.roach.margia.controller.Musician;
import org.roach.margia.model.Chord;
import org.roach.margia.model.MusicianMessage;

/**
 * Command to play the given chord up the given interval
 * 
 * @param musician {@link Musician} that will play the chord
 * @param message  message to transform
 * @param interval number of scale steps to transpose up; zero leaves the chord unchanged
 */
public record PlayChordUpInterval(Musician musician, MusicianMessage message, int interval) implements MusicalAction {

    @Override
    public void perform() {
        if (message instanceof Chord chord) {
            if (Musician.REST.equals(chord))
                return;
            if (interval == 0) {
                musician.playChord(chord);
                return;
            }
            var newNotes = chord.getNotes().stream().map(note -> musician.getKey().up(note, interval + 1)).toList();
            musician.playChord(chord.withNotes(newNotes));
        }
    }

}
