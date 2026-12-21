package org.roach.margia.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.roach.margia.actions.PlayChordDownOctave;
import org.roach.margia.actions.PlayNoteUpOctave;
import org.roach.margia.model.Chord;
import org.roach.margia.model.MusicianOptions;
import org.roach.margia.model.Note;
import org.roach.margia.model.NoteRange;

class MusicianRangePolicyTest {
	@Test
	void octaveAdjustmentIsEnabledByDefaultAndCanBeDisabled() {
		var options = new MusicianOptions();
		assertTrue(options.isAdjustOutOfRangeNotesByOctaves());

		var musician = Musician.newInstance();
		musician.getOptions().setRange(new NoteRange(60, 71));
		assertEquals(71, musician.adjustNoteToRange(59));

		musician.getOptions().setAdjustOutOfRangeNotesByOctaves(false);
		assertEquals(Note.REST, musician.adjustNoteToRange(59));
		assertEquals(60, musician.adjustNoteToRange(60));
		assertEquals(Note.REST, musician.adjustNoteToRange(72));
		assertEquals(Note.REST, musician.adjustNoteToRange(Note.REST));
	}

	@Test
	void rangePolicyIsPreservedWhenOptionsAreCopied() {
		var options = new MusicianOptions();
		options.setAdjustOutOfRangeNotesByOctaves(false);

		var copy = options.copy(17);
		var target = new MusicianOptions();
		options.copyInto(target);

		assertFalse(copy.isAdjustOutOfRangeNotesByOctaves());
		assertFalse(target.isAdjustOutOfRangeNotesByOctaves());
	}

	@Test
	void octaveActionsApplyRangeAdjustmentBeforeMidiBoundaryClamping() {
		var musician = Musician.newInstance();
		musician.getOptions().setRange(new NoteRange(60, 71));

		musician.calculateAction(1);
		new PlayChordDownOctave(musician, new Chord(Set.of(0), 1, 64)).perform();
		assertEquals(Set.of(60), musician.getMyLastChord().getNotes());

		musician.calculateAction(2);
		new PlayNoteUpOctave(musician, new Chord(Set.of(127), 1, 64)).perform();
		assertEquals(Set.of(67), musician.getMyLastChord().getNotes());
	}
}
