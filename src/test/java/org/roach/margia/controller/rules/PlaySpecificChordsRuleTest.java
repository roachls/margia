package org.roach.margia.controller.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.roach.margia.controller.Musician;
import org.roach.margia.model.Chord;

class PlaySpecificChordsRuleTest {

	@Test
	void playsEveryConfiguredChordAfterItsDurationExpires() {
		var musician = Musician.newInstance();
		var peer = Musician.newInstance();
		var firstChord = new Chord(Set.of(60, 64, 67), 3, 32);
		var secondChord = new Chord(Set.of(62, 65, 70), 3, 64);
		musician.getOptions().getRuleOptions().setRuleSpecificOption("chordsToPlay",
				"[{(60;64;67)/32/3},{(62;65;70)/64/3}]");
		musician.getOptions().getRuleOptions().setRuleSpecificOption("numberOfRests", 1);
		musician.setRule(new PlaySpecificChordsRule());
		musician.addPeer(peer);

		musician.calculateAction(1);
		musician.doAction();
		assertEquals(firstChord, peer.getNextMessageReceived(false));

		musician.calculateAction(2);
		musician.doAction();
		musician.calculateAction(3);
		musician.doAction();
		assertEquals(0, peer.getQueueSize(), "the second chord should wait for the first chord's duration");

		musician.calculateAction(4);
		musician.doAction();
		assertEquals(secondChord, peer.getNextMessageReceived(false));
	}
}
