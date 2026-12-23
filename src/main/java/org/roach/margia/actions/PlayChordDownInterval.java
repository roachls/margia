package org.roach.margia.actions;

import org.roach.margia.controller.Musician;
import org.roach.margia.model.Chord;
import org.roach.margia.model.MusicianMessage;

/**
 * Command to play the given note down the given interval
 * 
 * @param musician {@link Musician} that will play the note
 * @param message  message to transform (ignored if not a {@link Chord})
 * @param interval number of scale steps to transpose down; zero leaves the
 *                 chord unchanged
 */
public record PlayChordDownInterval(Musician musician, MusicianMessage message, int interval) implements MusicalAction {

    @Override
    public void perform() {
        if (Musician.REST.equals(message))
            return;
        if (message instanceof Chord chord) {
            if (interval == 0) {
                musician.playChord(chord);
                return;
            }
            var downIntervalChord = chord
                    .withNotes(chord.notes().stream().map(n -> musician.getKey().down(n, interval + 1)).toList());
            musician.playChord(musician.adjustChordToRangeAndKey(downIntervalChord));
        }
    }

}
