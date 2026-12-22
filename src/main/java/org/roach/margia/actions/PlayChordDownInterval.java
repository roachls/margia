package org.roach.margia.actions;

import org.roach.margia.controller.Musician;
import org.roach.margia.model.Chord;
import org.roach.margia.model.MusicianMessage;

/**
 * Command to play the given note down the given interval
 * 
 * @param musician {@link Musician} that will play the note
 * @param message  message to transform (ignored if not a {@link Chord})
 * @param interval number of scale steps to transpose down; zero leaves the chord unchanged
 */
public record PlayChordDownInterval(Musician musician, MusicianMessage message, int interval) implements MusicalAction {

    @Override
    public void perform() {
        if (message instanceof Chord chord) {
            if (Musician.REST.equals(chord))
                return;
            if (interval == 0) {
                musician.playChord(chord);
                return;
            }
            var noteList = chord.getNotes().stream().map(note -> musician.getKey().down(note, interval + 1)).toList();
            musician.playChord(chord.withNotes(noteList));
        }
    }

}
