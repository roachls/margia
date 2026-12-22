package org.roach.margia.controller.rules;

import java.util.*;
import java.util.function.Function;

import org.roach.margia.actions.*;
import org.roach.margia.controller.Musician;
import org.roach.margia.controller.rules.states.MusicianState;
import org.roach.margia.model.Chord;
import org.roach.margia.model.MusicianMessage;

/**
 * Random-note generator
 */
public class PlaySpecificChordsRule extends AbstractMusicianRule {
    private static final String CHORDS_TO_PLAY = "chordsToPlay";
    private static final String NUMBER_OF_RESTS = "numberOfRests";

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

    private int getRestsBetweenChordStrings() {
        return ((Number) musician.getOptions().getRuleOptions().getRuleSpecificOptionOrDefault(NUMBER_OF_RESTS, 0))
                .intValue();
    }

    private class PlayingState implements MusicianState {
        @Override
        public String name() {
            return "playing";
        }

        @Override
        public List<Function<MusicianMessage, List<MusicalAction>>> actions() {
            var chordsToPlay = getChordsToPlay();
            return List.of(_ -> {
                if (getRestsBetweenChordStrings() > 0 && !musician.canPlayChord()) {
                    return Collections.emptyList();
                }
                notesPlayed++;
                if (notesPlayed > chordsToPlay.size())
                    return Collections.emptyList();
                logger.atDebug().setMessage("{}: playing chord {}").addArgument(musician.getId())
                        .addArgument(chordsToPlay.get(notesPlayed - 1)).log();
                return List.of(new PlayChord(musician, chordsToPlay.get(notesPlayed - 1)));
            });
        }

        @Override
        public void doActions(@SuppressWarnings("hiding") Musician musician, AbstractMusicianRule rule,
                MusicianMessage message) {
            for (var actionFn : actions()) {
                actionFn.apply(message).forEach(rule::addActionToTake);
            }
        }

        @Override
        public MusicianState transition(@SuppressWarnings("hiding") Musician musician) {
            var chordsToPlay = getChordsToPlay();
            if (notesPlayed >= chordsToPlay.size()) {
                logger.atDebug().setMessage("{}: played {} notes, transitioning to resting state")
                        .addArgument(musician.getId()).addArgument(notesPlayed).log();
                notesPlayed = 0;
                addActionToTake(new ResetPlayedChords(musician));
                if (getRestsBetweenChordStrings() > 0) {
                    restsTaken = 0;
                    return restingState;
                }
            }
            return this;
        }

        private List<Chord> getChordsToPlay() {
            Object configuredChords = musician.getOptions().getRuleOptions()
                    .getRuleSpecificOptionOrDefault(CHORDS_TO_PLAY, List.of(Chord.REST));
            if (configuredChords instanceof List<?> values) {
                List<Chord> chords = new ArrayList<>();
                for (Object value : values) {
                    switch (value) {
                    case Chord chord -> chords.add(chord);
                    case String chordString -> chords.add(Chord.fromString(chordString));
                    default ->
                        throw new IllegalArgumentException("Invalid chord entry in " + CHORDS_TO_PLAY + ": " + value);
                    }
                }
                return List.copyOf(chords);
            }
            if (configuredChords instanceof String chordList) {
                return Chord.listFromString(chordList);
            }
            throw new IllegalArgumentException("Invalid value for " + CHORDS_TO_PLAY + ": " + configuredChords);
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
                restsTaken++;
                logger.atDebug().log("{}: resting {}/{}", musician.getId(), restsTaken, getRestsBetweenChordStrings());
                return List.of(new RestOneTick(musician));
            });
        }

        @Override
        public void doActions(@SuppressWarnings("hiding") Musician musician, AbstractMusicianRule rule,
                MusicianMessage message) {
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
    public String getName() { return "playSpecificChords"; }

    @Override
    public PlaySpecificChordsRule copy() {
        return new PlaySpecificChordsRule();
    }

    @Override
    public List<RulePropertyDescriptor> getPropertyDescriptors() {
        return List.of(
                new RulePropertyDescriptor.ChordListProperty(CHORDS_TO_PLAY, "The chords to play", List.of(Chord.REST)),
                new RulePropertyDescriptor.IntProperty(NUMBER_OF_RESTS, "Rests between chord-strings", 0, 0,
                        Integer.MAX_VALUE));
    }
}
