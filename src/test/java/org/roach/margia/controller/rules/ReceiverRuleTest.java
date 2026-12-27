package org.roach.margia.controller.rules;

import static org.junit.jupiter.api.Assertions.*;

import java.beans.PropertyChangeEvent;
import java.util.HashMap;
import java.util.concurrent.atomic.AtomicReference;

import javax.sound.midi.ShortMessage;

import org.junit.jupiter.api.Test;
import org.roach.margia.actions.PlayChordHalfLength;
import org.roach.margia.actions.PlayChordTwiceLength;
import org.roach.margia.controller.Musician;
import org.roach.margia.controller.Transport;
import org.roach.margia.model.*;
import org.roach.margia.storage.Options;

class ReceiverRuleTest {

	@Test
	void relaysOnAndOffOneMusicianPerTick() throws Exception {
		var transport = Transport.instance();
		var musicianList = MusicianList.getInstance();
		var previousMusicians = new HashMap<>(musicianList.getMusicians());
		var musicOptions = Options.getInstance().getMusicOptions();
		var midiOptions = Options.getInstance().getMidiOptions();
		var previousTimingModel = musicOptions.getTimingModel();
		var previousTimecodeSetting = midiOptions.isSendingMidiTimecode();
		previousMusicians.values().forEach(musicianList::removeMusician);

		var source = Musician.newInstance();
		var first = Musician.newInstance();
		var second = Musician.newInstance();
		var third = Musician.newInstance();
		var receiverRule = new ReceiverRule();
		source.setRule(receiverRule);
		source.addPeer(first);
		first.addPeer(second);
		second.addPeer(third);
		musicianList.addMusician(source);
		musicianList.addMusician(first);
		musicianList.addMusician(second);
		musicianList.addMusician(third);
		var firstOn = new AtomicReference<PropertyChangeEvent>();
		var secondOn = new AtomicReference<PropertyChangeEvent>();
		var thirdOn = new AtomicReference<PropertyChangeEvent>();
		first.addPropertyChangeListener(event -> {
			if (Musician.RECEIVED_NOTE_ON_PROPERTY.equals(event.getPropertyName()))
				firstOn.set(event);
		});
		second.addPropertyChangeListener(event -> {
			if (Musician.RECEIVED_NOTE_ON_PROPERTY.equals(event.getPropertyName()))
				secondOn.set(event);
		});
		third.addPropertyChangeListener(event -> {
			if (Musician.RECEIVED_NOTE_ON_PROPERTY.equals(event.getPropertyName()))
				thirdOn.set(event);
		});

		try {
			musicOptions.setTimingModel(MusicTimingModel.TICK_DRIVEN);
			midiOptions.setSendingMidiTimecode(false);
			transport.reset();
			source.calculateAction(1);
			receiverRule.receive(new ShortMessage(ShortMessage.NOTE_ON, source.getChannel(), 60, 87));
			assertNull(firstOn.get(), "the first peer waits for the next musician tick");

			transport.receiveClockPulse();
			assertNotNull(firstOn.get());
			assertNull(secondOn.get(), "the second peer waits for the following musician tick");
			assertNull(thirdOn.get());

			receiverRule.receive(new ShortMessage(ShortMessage.NOTE_OFF, source.getChannel(), 60, 0));
			advanceOneMusicianTick(transport);
			assertNotNull(secondOn.get());
			assertNull(thirdOn.get(), "the third peer waits for the following musician tick");
			assertEquals(1, first.getQueueSize(), "the first peer receives a legacy chord when its note ends");

			advanceOneMusicianTick(transport);
			assertNotNull(thirdOn.get());
			assertEquals(1, second.getQueueSize(), "the second peer receives its legacy chord on note-off");

			advanceOneMusicianTick(transport);
			assertEquals(1, third.getQueueSize(), "the third peer receives note-off on its following tick");
		} finally {
			musicOptions.setTimingModel(previousTimingModel);
			midiOptions.setSendingMidiTimecode(previousTimecodeSetting);
			transport.reset();
			musicianList.removeMusician(source);
			musicianList.removeMusician(first);
			musicianList.removeMusician(second);
			musicianList.removeMusician(third);
			previousMusicians.values().forEach(musicianList::addMusician);
		}
	}

	private static void advanceOneMusicianTick(Transport transport) {
		for (int pulse = 0; pulse < 6; pulse++)
			transport.receiveClockPulse();
	}

	@Test
	void createsChordUsingMatchingNoteOnVelocityAndNoteDuration() throws Exception {
		var musician = Musician.newInstance();
		var rule = new ReceiverRule();
		musician.setRule(rule);
		var peer = Musician.newInstance();
		musician.addPeer(peer);

		musician.calculateAction(3);
		rule.receive(new ShortMessage(ShortMessage.NOTE_ON, musician.getChannel(), 60, 87));
		assertEquals(0, peer.getQueueSize(), "the peer should wait for the matching note-off");
		musician.calculateAction(8);
		rule.receive(new ShortMessage(ShortMessage.NOTE_OFF, musician.getChannel(), 60, 0));
		assertEquals(0, peer.getQueueSize(), "legacy chords should be assembled at the peer's next tick");
		peer.calculateAction(8);
		assertEquals(1, peer.getQueueSize());
		musician.calculateAction(8);
		musician.doAction();

		var chord = assertInstanceOf(Chord.class, peer.getNextMessageReceived(false));
		assertEquals(java.util.Set.of(60), chord.notes());
		assertEquals(87, chord.velocity());
		assertEquals(5, chord.length());
	}

	@Test
	void emitsReceivedNoteOnAndNoteOffProperties() throws Exception {
		var musician = Musician.newInstance();
		var rule = new ReceiverRule();
		musician.setRule(rule);
		var events = new java.util.ArrayList<PropertyChangeEvent>();
		musician.addPropertyChangeListener(events::add);

		rule.receive(new ShortMessage(ShortMessage.NOTE_ON, musician.getChannel(), 60, 87));
		rule.receive(new ShortMessage(ShortMessage.NOTE_OFF, musician.getChannel(), 60, 0));

		assertEquals(2, events.size());
		assertEquals(Musician.RECEIVED_NOTE_ON_PROPERTY, events.get(0).getPropertyName());
		var onsetChord = assertInstanceOf(Chord.class, events.get(0).getNewValue());
		assertEquals(java.util.Set.of(60), onsetChord.notes());
		assertEquals(87, onsetChord.velocity());
		assertEquals(Musician.RECEIVED_NOTE_OFF_PROPERTY, events.get(1).getPropertyName());
		var releaseChord = assertInstanceOf(Chord.class, events.get(1).getNewValue());
		assertEquals(java.util.Set.of(60), releaseChord.notes());
	}

	@Test
	void groupsNotesWithMatchingDurationAndVelocityIntoOneLegacyChord() throws Exception {
		var musician = Musician.newInstance();
		var rule = new ReceiverRule();
		musician.setRule(rule);
		var peer = Musician.newInstance();
		musician.addPeer(peer);

		musician.calculateAction(1);
		rule.receive(new ShortMessage(ShortMessage.NOTE_ON, musician.getChannel(), 60, 78));
		rule.receive(new ShortMessage(ShortMessage.NOTE_ON, musician.getChannel(), 64, 78));
		musician.calculateAction(6);
		rule.receive(new ShortMessage(ShortMessage.NOTE_OFF, musician.getChannel(), 60, 0));
		rule.receive(new ShortMessage(ShortMessage.NOTE_OFF, musician.getChannel(), 64, 0));

		peer.calculateAction(6);
		assertEquals(1, peer.getQueueSize());
		var chord = assertInstanceOf(Chord.class, peer.getNextMessageReceived(false));
		assertEquals(java.util.Set.of(60, 64), chord.notes());
		assertEquals(78, chord.velocity());
		assertEquals(5, chord.length());
	}

	@Test
	void legacyLengthActionsTransformTheChordCompletedByNoteOff() throws Exception {
		var musician = Musician.newInstance();
		var rule = new ReceiverRule();
		musician.setRule(rule);
		var twicePeer = Musician.newInstance();
		var halfPeer = Musician.newInstance();
		musician.addPeer(twicePeer);
		musician.addPeer(halfPeer);

		musician.calculateAction(2);
		rule.receive(new ShortMessage(ShortMessage.NOTE_ON, musician.getChannel(), 60, 87));
		musician.calculateAction(10);
		rule.receive(new ShortMessage(ShortMessage.NOTE_OFF, musician.getChannel(), 60, 0));
		musician.calculateAction(10);
		musician.doAction();
		twicePeer.calculateAction(10);
		halfPeer.calculateAction(10);

		var twiceInput = assertInstanceOf(Chord.class, twicePeer.getNextMessageReceived(false));
		var halfInput = assertInstanceOf(Chord.class, halfPeer.getNextMessageReceived(false));
		new PlayChordTwiceLength(twicePeer, twiceInput).perform();
		new PlayChordHalfLength(halfPeer, halfInput).perform();

		assertEquals(16, twicePeer.getMyLastChord().length());
		assertEquals(4, halfPeer.getMyLastChord().length());
	}

	@Test
	void zeroVelocityNoteOnReleasesAnActiveNote() throws Exception {
		var musician = Musician.newInstance();
		var rule = new ReceiverRule();
		musician.setRule(rule);
		var peer = Musician.newInstance();
		musician.addPeer(peer);

		musician.calculateAction(2);
		rule.receive(new ShortMessage(ShortMessage.NOTE_ON, musician.getChannel(), 64, 73));
		assertEquals(0, peer.getQueueSize(), "velocity-zero note-on should not be mistaken for a release yet");
		musician.calculateAction(6);
		rule.receive(new ShortMessage(ShortMessage.NOTE_ON, musician.getChannel(), 64, 0));
		assertEquals(0, peer.getQueueSize(), "the peer should convert chord-off on its next tick");
		peer.calculateAction(6);
		assertEquals(1, peer.getQueueSize());
		musician.calculateAction(6);
		musician.doAction();

		var chord = assertInstanceOf(Chord.class, peer.getNextMessageReceived(false));
		assertEquals(73, chord.velocity());
		assertEquals(4, chord.length());
	}
}
