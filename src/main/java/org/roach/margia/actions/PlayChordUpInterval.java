package org.roach.margia.actions;

import org.roach.margia.controller.Musician;
import org.roach.margia.model.Chord;
import org.roach.margia.model.MusicianMessage;

/**
 * Command to play the given chord up the given interval
 * 
 * @param musician {@link Musician} that will play the chord
 * @param message  message to transform
 * @param interval number of scale steps to transpose up; zero leaves the chord
 *                 unchanged
 */
public record PlayChordUpInterval(Musician musician, MusicianMessage message, int interval) implements MusicalAction {

    @Override
    public void perform() {
        if (Musician.REST.equals(message))
            return;
        if (message instanceof Chord chord) {
            if (interval == 0) {
                musician.playChord(chord);
                return;
            }
            var upIntervalChord = chord
                    .withNotes(chord.notes().stream().map(n -> musician.getKey().up(n, interval + 1)).toList());
            musician.playChord(musician.adjustChordToRangeAndKey(upIntervalChord));
        }
    }

}
