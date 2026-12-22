package org.roach.margia.controller.rules.states;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

import org.roach.margia.actions.MusicalAction;
import org.roach.margia.controller.Musician;
import org.roach.margia.controller.rules.AbstractMusicianRule;
import org.roach.margia.model.Chord;
import org.roach.margia.model.MusicianMessage;

/**
 */
public class DelayedTransitionState extends AbstractMusicianState<DelayedTransitionState> {
    private record PendingChord(Chord chord, long dueTick) {
    }

    private final int startValue;
    private final boolean onlyCountReceivedChords;
    private final Deque<PendingChord> pendingChords = new ArrayDeque<>();
    private int value;
    private MusicianState wrappedState;
    private final BlockingQueue<Chord> delayQueue = new LinkedBlockingQueue<>();
    private final AtomicBoolean hasDoneAction = new AtomicBoolean();

    /**
     * @param name                    name of state
     * @param startValue              value to start at
     * @param onlyCountReceivedChords whether the delay advances only on received
     *                                chords
     */
    public DelayedTransitionState(final String name, final int startValue, boolean onlyCountReceivedChords) {
        super(name);
        this.startValue = value = startValue;
        this.onlyCountReceivedChords = onlyCountReceivedChords;
    }

    /**
     * Create a new {@link DelayedTransitionState} with
     * {@code onlyCountReceivedChords} set to true
     * 
     * @param name       name of state
     * @param startValue value to start at
     */
    public DelayedTransitionState(final String name, final int startValue) {
        this(name, startValue, true);
    }

    @Override
    public List<Function<MusicianMessage, List<MusicalAction>>> actions() {
        var list = new ArrayList<>(this.actions);
        list.addAll(wrappedState.actions());
        return list;
    }

    @Override
    @SuppressWarnings("java:S899")
    public void doActions(Musician musician, AbstractMusicianRule rule, MusicianMessage message) {
        if (!onlyCountReceivedChords) {
            doTickCountedActions(musician, rule, message);
            return;
        }
        if (!(message instanceof Chord))
            return;

        Chord chord = (Chord) message;
        delayQueue.offer(chord);

        // never play the same note twice
        var lastChord = musician.getMyLastChord();
        if (lastChord != null) {
            while (lastChord.equals(chord)) {
                chord = delayQueue.poll();
            }
        }

        if (chord == null) {
            logger.atDebug().setMessage("{}: chord heard was null, returning").addArgument(musician.getId()).log();
            return;
        }

        hasDoneAction.set(true);
        super.doActions(musician, rule, chord);
    }

    private void doTickCountedActions(Musician musician, AbstractMusicianRule rule, MusicianMessage message) {
        if (message instanceof Chord chord) {
            delayQueue.offer(chord);
            var lastChord = musician.getMyLastChord();
            if (lastChord != null) {
                while (lastChord.equals(chord)) {
                    chord = delayQueue.poll();
                }
            }
            if (chord != null) {
                for (var action : super.actions()) {
                    for (var musicianAction : action.apply(chord)) {
                        rule.addActionToTake(musicianAction);
                    }
                }
                pendingChords.addLast(new PendingChord(chord, musician.getCurrentTick() + Math.max(0, startValue - 1)));
            }
        }

        while (!pendingChords.isEmpty() && pendingChords.peekFirst().dueTick() <= musician.getCurrentTick()) {
            Chord dueChord = pendingChords.removeFirst().chord();
            wrappedState.doActions(musician, rule, dueChord);
            hasDoneAction.set(true);
        }
    }

    /**
     * @param wrappedState the state to wrap
     * @return this state
     */
    @SuppressWarnings("hiding")
    public DelayedTransitionState withWrappedState(MusicianState wrappedState) {
        this.wrappedState = wrappedState;
        return this;
    }

    @Override
    public MusicianState transition(Musician musician) {
        boolean completedDelay = hasDoneAction.getAndSet(false);
        if (!onlyCountReceivedChords) {
            return completedDelay ? wrappedState.transition(musician) : this;
        }
        if (!completedDelay) {
            return this;
        }
        value--;
        logger.atDebug().setMessage("Countdown ({}): {}").addArgument(musician.getId()).addArgument(value).log();
        if (value <= 0) {
            logger.atDebug().setMessage("Countdown ({}) at zero, transitioning to {}").addArgument(musician.getId())
                    .addArgument(wrappedState.name()).log();
            value = startValue;
            return wrappedState.transition(musician);
        }
        return this;
    }

    @Override
    public boolean equals(Object obj) {
        return super.equals(obj);
    }

    @Override
    public int hashCode() {
        return super.hashCode();
    }
}
