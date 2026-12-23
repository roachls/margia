package org.roach.margia.actions;

import org.roach.margia.controller.Musician;
import org.roach.margia.model.Chord;
import org.roach.margia.model.MusicianMessage;

/**
 * Command to play the given {@link Chord} down an octave. Note that this is
 * different from {@link PlayChordDownInterval} with an interval of 12 or 8,
 * which may not be octaves depending on the current scale. (If the scale is
 * {@link org.roach.margia.model.Key#Chromatic}, then this is the equivalent of
 * {@link PlayChordDownInterval} with an interval of 12. The Musician's range
 * settings determine whether an out-of-range note is octave-adjusted or
 * omitted.
 * 
 * @param musician {@link Musician} that will play the note
 * @param message  the message being changed, ignored if not a {@link Chord}
 */
public record PlayChordDownOctave(Musician musician, MusicianMessage message) implements MusicalAction {

    @Override
    public void perform() {
        if (Musician.REST.equals(message))
            return;
        if (message instanceof Chord chord) {
            var downOctaveChord = chord.withNotes(chord.notes().stream().map(n -> n - 12).toList());
            musician.playChord(musician.adjustChordToRangeAndKey(downOctaveChord));
        }
    }

}
