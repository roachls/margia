package org.roach.margia.controller.rules;

import java.util.*;
import java.util.function.Function;

import org.roach.margia.actions.*;
import org.roach.margia.controller.Musician;
import org.roach.margia.controller.rules.states.MusicianState;
import org.roach.margia.model.*;

/**
 * Random-note generator
 */
public class RandomRule extends AbstractMusicianRule {
    private static final String CHORD_SIZE = "chordSize";
    private static final String RESTS_BETWEEN_CHORD_STRINGS = "restsBetweenChordStrings";
    private static final String MAX_CHORD_STRING_LENGTH = "maxChordStringLength";

    private int notesPlayed = 0;
    private int restsTaken = 0;
    private MusicianState playingState;
    private MusicianState restingState;

    @Override
    public void initActionsAfterMusicianAssigned() {
        super.initActionsAfterMusicianAssigned();
        playingState = new PlayingState();
        restingState = new RestingState();
        this.startingState = this.state = playingState;
        notesPlayed = 0;
        restsTaken = 0;
    }

    @Override
    public void reset() {
        super.reset();
        notesPlayed = 0;
        restsTaken = 0;
        if (musician != null) {
            musician.resetChordsIvePlayed();
        }
    }

    private int getMaxChordStringLength() {
        return ((Number) musician.getOptions().getRuleOptions().getRuleSpecificOptionOrDefault(MAX_CHORD_STRING_LENGTH,
                5)).intValue();
    }

    private int getRestsBetweenChordStrings() {
        return ((Number) musician.getOptions().getRuleOptions()
                .getRuleSpecificOptionOrDefault(RESTS_BETWEEN_CHORD_STRINGS, 1)).intValue();
    }

    private int getChordSize() {
        return ((Number) musician.getOptions().getRuleOptions().getRuleSpecificOptionOrDefault(CHORD_SIZE, 1))
                .intValue();
    }

    /**
     * Drains all queued messages for this tick.
     *
     * @return true if only silence (empty queue or Musician.REST) was heard
     */
    private boolean heardOnlySilence() {
        boolean onlySilence = true;
        while (musician.getQueueSize() > 0) {
            var heard = musician.getNextMessageReceived(true);
            logger.atDebug().log("{}: heard {}", musician.getId(), heard);
            if (heard != null && !(heard instanceof Chord chord && Musician.REST.equals(chord))) {
                onlySilence = false;
            }
        }
        return onlySilence;
    }

    private class PlayingState implements MusicianState {
        @Override
        public String name() {
            return "playing";
        }

        @Override
        public List<Function<MusicianMessage, List<MusicalAction>>> actions() {
            return List.of(_ -> {
                if (heardOnlySilence()) {
                    notesPlayed++;
                    logger.atDebug().log("{}: heard silence, playing note {}/{}", musician.getId(), notesPlayed,
                            getMaxChordStringLength());
                    return List.of(new PlayPseudoRandomChord(musician, getChordSize()));
                }
                logger.atDebug().log("{}: heard other musician(s), staying silent", musician.getId());
                return Collections.emptyList();
            });
        }

        @Override
        public void doActions(@SuppressWarnings("hiding") Musician musician, AbstractMusicianRule rule, MusicianMessage message) {
            for (var actionFn : actions()) {
                actionFn.apply(message).forEach(rule::addActionToTake);
            }
        }

        @Override
        public MusicianState transition(@SuppressWarnings("hiding") Musician musician) {
            if (notesPlayed >= getMaxChordStringLength()) {
                notesPlayed = 0;
                addActionToTake(new ResetPlayedChords(musician));
                if (getRestsBetweenChordStrings() > 0) {
                    restsTaken = 0;
                    return restingState;
                }
            }
            return this;
        }
    }

    private class RestingState implements MusicianState {
        @Override
        public String name() {
            return "resting";
        }

        @Override
        public List<Function<MusicianMessage, List<MusicalAction>>> actions() {
            return List.of(_ -> {
                heardOnlySilence();
                restsTaken++;
                logger.atDebug().log("{}: resting {}/{}", musician.getId(), restsTaken, getRestsBetweenChordStrings());
                return List.of(new RestOneTick(musician));
            });
        }

        @Override
        public void doActions(@SuppressWarnings("hiding") Musician musician, AbstractMusicianRule rule, MusicianMessage message) {
            for (var actionFn : actions()) {
                actionFn.apply(message).forEach(rule::addActionToTake);
            }
        }

        @Override
        public MusicianState transition(@SuppressWarnings("hiding") Musician musician) {
            if (restsTaken >= getRestsBetweenChordStrings()) {
                restsTaken = 0;
                return playingState;
            }
            return this;
        }
    }

    @Override
    public String getName() { return "random"; }

    @Override
    public RandomRule copy() {
        return new RandomRule();
    }

    @Override
    public List<RulePropertyDescriptor> getPropertyDescriptors() {
        return List.of(
                new RulePropertyDescriptor.IntProperty(MAX_CHORD_STRING_LENGTH, "Max chord-string length", 5, 1, 200),
                new RulePropertyDescriptor.IntProperty(RESTS_BETWEEN_CHORD_STRINGS, "Rests between chord-strings", 0, 0,
                        Integer.MAX_VALUE),
                new RulePropertyDescriptor.IntProperty(CHORD_SIZE, "Chord size", 1, 1, 10));
    }
}
