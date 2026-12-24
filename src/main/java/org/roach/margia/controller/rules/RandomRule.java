package org.roach.margia.controller.rules;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;

import org.roach.margia.actions.*;
import org.roach.margia.controller.Musician;
import org.roach.margia.controller.rules.states.MusicianState;
import org.roach.margia.model.Chord;
import org.roach.margia.model.MusicianMessage;

/**
 * Random-note generator
 */
public class RandomRule extends AbstractMusicianRule {
    private static final String CHORD_SIZE = "chordSize";
    private static final String RESTS_BETWEEN_CHORD_STRINGS = "restsBetweenChordStrings";
    private static final String MAX_CHORD_STRING_LENGTH = "maxChordStringLength";
    private static final String SILENT_WHEN_HEARING = "silentWhenHearing";
    private static final String RANDOMIZE_VELOCITY = "randomizeVelocity";
    private static final String VELOCITY_MIN = "velocityMin";
    private static final String VELOCITY_MAX = "velocityMax";
    private static final String RANDOMIZE_DURATION = "randomizeDuration";
    private static final String DURATION_MIN = "durationMin";
    private static final String DURATION_MAX = "durationMax";
    private static final String DURATION = "duration";
    private static final String VELOCITY = "velocity";

    private int notesPlayed = 0;
    private int restsTaken = 0;
    private boolean hasStartedPlaying;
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
        hasStartedPlaying = false;
    }

    @Override
    public void reset() {
        super.reset();
        notesPlayed = 0;
        restsTaken = 0;
        hasStartedPlaying = false;
        if (musician != null) {
            musician.resetChordsIvePlayed();
        }
    }

    private int getRestsBetweenChordStrings() {
        return ((Number) musician.getOptions().getRuleOptions()
                .getRuleSpecificOptionOrDefault(RESTS_BETWEEN_CHORD_STRINGS, 0)).intValue();
    }

    private static boolean isSilence(MusicianMessage msg) {
        return msg == null || (msg instanceof Chord chord && Musician.REST.equals(chord));
    }

    /**
     * Checks the message already polled by AbstractMusicianRule#calculateAction and
     * drains any remaining queued messages for this tick.
     *
     * @param firstMessage the message passed into the state's action function
     * @return true if only silence (null/empty queue or Musician.REST) was heard
     */
    private boolean heardOnlySilence(MusicianMessage firstMessage) {
        boolean onlySilence = isSilence(firstMessage);
        if (!isSilence(firstMessage)) {
            logger.atDebug().log("{}: heard {}", musician.getId(), firstMessage);
        }
        while (musician.getQueueSize() > 0) {
            var heard = musician.getNextMessageReceived(false);
            logger.atDebug().log("{}: heard {}", musician.getId(), heard);
            if (!isSilence(heard)) {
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
            return List.of(msg -> {
                boolean onlySilence = heardOnlySilence(msg);
                boolean yieldToOthers = isSilentWhenHearing();

                if (!yieldToOthers && !onlySilence) {
                    logger.atDebug().log("{}: heard other musician(s), staying silent", musician.getId());
                    return Collections.emptyList();
                }
                if (!musician.canPlayChord()) {
                    return Collections.emptyList();
                }
                // Break symmetry on initial startup without adding unconfigured rests between
                // strings.
                if (!hasStartedPlaying && !ThreadLocalRandom.current().nextBoolean()) {
                    logger.atDebug().log("{}: backing off randomly before starting chord string", musician.getId());
                    return Collections.emptyList();
                }
                hasStartedPlaying = true;
                notesPlayed++;
                logger.atDebug().log("{}: heard silence, playing note {}/{}", musician.getId(), notesPlayed,
                        getMaxChordStringLength());
                return List.of(new PlayRandomChord(musician, getChordSize(), getChordDuration(), getChordVelocity()));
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

        private int getMaxChordStringLength() {
            return ((Number) musician.getOptions().getRuleOptions()
                    .getRuleSpecificOptionOrDefault(MAX_CHORD_STRING_LENGTH, 5)).intValue();
        }

        private int getChordSize() {
            return ((Number) musician.getOptions().getRuleOptions().getRuleSpecificOptionOrDefault(CHORD_SIZE, 1))
                    .intValue();
        }

        private boolean isSilentWhenHearing() {
            Object val = musician.getOptions().getRuleOptions().getRuleSpecificOptionOrDefault(SILENT_WHEN_HEARING,
                    true);
            if (val instanceof Boolean b) {
                return !b;
            }
            return !Boolean.parseBoolean(String.valueOf(val));
        }

        private int getChordDuration() {
            var ruleOptions = musician.getOptions().getRuleOptions();
            boolean randomize = Boolean.parseBoolean(
                    String.valueOf(ruleOptions.getRuleSpecificOptionOrDefault(RANDOMIZE_DURATION, false)));
            if (!randomize) {
                return intOption(DURATION, 1);
            }
            int min = Math.max(1, intOption(DURATION_MIN, 1));
            int max = Math.max(1, intOption(DURATION_MAX, 4));
            if (min > max) {
                int swap = min;
                min = max;
                max = swap;
            }
            return (int) ThreadLocalRandom.current().nextLong(min, (long) max + 1);
        }

        private int getChordVelocity() {
            var ruleOptions = musician.getOptions().getRuleOptions();
            boolean randomize = Boolean.parseBoolean(
                    String.valueOf(ruleOptions.getRuleSpecificOptionOrDefault(RANDOMIZE_VELOCITY, false)));
            if (!randomize) {
                return intOption(VELOCITY, Musician.START_VELOCITY);
            }
            int min = Math.clamp(intOption(VELOCITY_MIN, 1), Musician.MIN_VELOCITY, Musician.MAX_VELOCITY);
            int max = Math.clamp(intOption(VELOCITY_MAX, Musician.MAX_VELOCITY), Musician.MIN_VELOCITY,
                    Musician.MAX_VELOCITY);
            if (min > max) {
                int swap = min;
                min = max;
                max = swap;
            }
            return (int) ThreadLocalRandom.current().nextLong(min, (long) max + 1);
        }

        private int intOption(String key, int defaultValue) {
            return ((Number) musician.getOptions().getRuleOptions().getRuleSpecificOptionOrDefault(key, defaultValue))
                    .intValue();
        }
    }

    private class RestingState implements MusicianState {
        @Override
        public String name() {
            return "resting";
        }

        @Override
        public List<Function<MusicianMessage, List<MusicalAction>>> actions() {
            return List.of(msg -> {
                heardOnlySilence(msg); // drain any remaining messages while resting
                if (!musician.canPlayChord()) {
                    return Collections.emptyList();
                }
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
    public String getName() { return "random"; }

    @Override
    public RandomRule copy() {
        return new RandomRule();
    }

    @Override
    public List<RulePropertyDescriptor> getPropertyDescriptors() {
        return List.of(
                new RulePropertyDescriptor.IntProperty(MAX_CHORD_STRING_LENGTH, "Max chord-string length", 5, 1, 200),
                new RulePropertyDescriptor.IntProperty(
                        RESTS_BETWEEN_CHORD_STRINGS, "Rests between chord-strings", 0, 0, Integer.MAX_VALUE),
                new RulePropertyDescriptor.IntProperty(CHORD_SIZE, "Chord size", 1, 1, 10),
                new RulePropertyDescriptor.BooleanProperty(SILENT_WHEN_HEARING, "Silent when hearing other musicians",
                        true),
                new RulePropertyDescriptor.BooleanProperty(RANDOMIZE_VELOCITY, "Randomize velocity", false),
                new RulePropertyDescriptor.ConditionalProperty(
                        new RulePropertyDescriptor.IntProperty(VELOCITY_MIN, "Minimum velocity", 1, 0, 127),
                        RANDOMIZE_VELOCITY, true, false),
                new RulePropertyDescriptor.ConditionalProperty(
                        new RulePropertyDescriptor.IntProperty(VELOCITY_MAX, "Maximum velocity", 127, 0, 127),
                        RANDOMIZE_VELOCITY, true, false),
                new RulePropertyDescriptor.ConditionalProperty(
                        new RulePropertyDescriptor.IntProperty(VELOCITY, "Velocity", Musician.START_VELOCITY, 0, 127),
                        RANDOMIZE_VELOCITY, false, false),
                new RulePropertyDescriptor.BooleanProperty(RANDOMIZE_DURATION, "Randomize duration", false),
                new RulePropertyDescriptor.ConditionalProperty(new RulePropertyDescriptor.IntProperty(DURATION_MIN,
                        "Minimum duration", 1, 1, Integer.MAX_VALUE), RANDOMIZE_DURATION, true, false),
                new RulePropertyDescriptor.ConditionalProperty(new RulePropertyDescriptor.IntProperty(DURATION_MAX,
                        "Maximum duration", 4, 1, Integer.MAX_VALUE), RANDOMIZE_DURATION, true, false),
                new RulePropertyDescriptor.ConditionalProperty(
                        new RulePropertyDescriptor.IntProperty(DURATION, "Duration", 1, 1, Integer.MAX_VALUE),
                        RANDOMIZE_DURATION, false, false));
    }
}
