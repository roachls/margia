package org.roach.margia.controller;

import java.beans.PropertyChangeListener;
import java.beans.PropertyChangeSupport;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

import org.roach.margia.controller.timing.TimingSource;
import org.roach.margia.model.Length;
import org.roach.margia.model.MusicTimingModel;
import org.roach.margia.model.MusicianList;
import org.roach.margia.storage.Options;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * This is the "clock" that drives everything. It issues a "tick" once every
 * 16th note.
 */
@SuppressWarnings("java:S6548")
public class Transport {
    /**
     * Property fired when tick updates
     */
    public static final String TICK_PROPERTY = "tick";
    /**
     * Property fired when clock pulse updates
     */
    public static final String CLOCK_PULSE_PROPERTY = "clockPulse";
    /**
     * Property fired when measureNum updates
     */
    public static final String MEASURE_PROPERTY = "measure";
    /**
     * Property fired when beatNum updates
     */
    public static final String BEAT_PROPERTY = "beat";
    /**
     * Property fired to notify listeners of a reset
     */
    public static final String RESET_PROPERTY = "reset";
    /**
     * Property fired to notify listeners when the transport is running
     */
    public static final String RUNNING_PROPERTY = "running";

    private volatile long tick = 1;
    private volatile boolean dispatchingMusicianActions;
    private final Logger logger = LoggerFactory.getLogger(getClass());
    private final Map<Long, Runnable> tickActions = new ConcurrentHashMap<>();
    private final Map<Musician, ExecutorService> musicianExecutors = new HashMap<>();
    private int tickLength;
    private int currentClockPulse = 1;
    private int beatNum = 1;
    private int measureNum = 1;
    private boolean running = false;
    private final PropertyChangeSupport propertyChangeSupport;
    private static Transport instance;

    /**
     * no-arg constructor
     */
    private Transport() {
        initFromOptions();
        this.propertyChangeSupport = new PropertyChangeSupport(this);
    }

    /**
     * @return the singleton instance of this class
     */
    public static synchronized Transport instance() {
        if (instance == null)
            instance = new Transport();
        return instance;
    }

    /**
     * (Re)load the tempo from options
     */
    public void initFromOptions() {
        var tempo = Options.getInstance().getMusicOptions().getTempo();
        this.tickLength = Length.getMillisForTempo(1, tempo).getValue().intValue();
    }

    /**
     * @param listener a listener to add
     */
    public void addPropertyListener(PropertyChangeListener listener) {
        propertyChangeSupport.addPropertyChangeListener(listener);
    }

    /**
     * Register a listener for a specific property
     * 
     * @param property property name
     * @param listener listener
     */
    public void addPropertyListener(String property, PropertyChangeListener listener) {
        propertyChangeSupport.addPropertyChangeListener(property, listener);
    }

    /**
     * @return the number of the latest tick
     */
    public long getTick() { return this.tick; }

    /**
     * @return the tick when musicians will next process incoming events
     */
    public long getNextMusicianTick() { return dispatchingMusicianActions ? tick + 1 : tick; }

    /**
     * @return the length of a tick in milliseconds
     */
    public int getTickLength() { return this.tickLength; }

    /**
     * @return {@code true} if the transport is currently running
     */
    public synchronized boolean isRunning() { return this.running; }

    /**
     * Start recording MIDI to the given path
     * 
     * @param path path to use
     * @throws IOException if there is an error writing to file
     */
    public synchronized void startRecording(Path path) throws IOException {
        var midiController = MidiController.getInstance();
        midiController.startRecording(path);
        if (running) {
            midiController.transportStarted();
        }
    }

    /**
     * Start the clock
     */
    public synchronized void start() {
        boolean oldRunning = this.running;
        this.running = true;
        try {
            MidiController.getInstance().transportStarted();
        } catch (java.io.IOException e) {
            logger.atError().setCause(e).log("Unable to start MIDI recording");
        }
        if (Options.getInstance().getMidiOptions().isSendingMidiTimecode()) {
            MidiController.getInstance().sendStart();
        }
        propertyChangeSupport.firePropertyChange(RUNNING_PROPERTY, oldRunning, true);
    }

    /**
     * Fires once every 24th of a beat from the {@link TimingSource}
     */
    public void receiveClockPulse() {
        /*
         * We wrap this whole thing in a try-catch block because typically we'll be
         * running it from inside a scheduled executor (see
         * InternalTimingSource#startClock), in which case any exceptions will get
         * swallowed and the executor would simply stop with no explanation.
         */
        try {
            logger.atTrace()
                    .setMessage(() -> "%03d:%01d.%02d (%03d)".formatted(measureNum, beatNum, currentClockPulse, tick))
                    .log();
            if (Options.getInstance().getMidiOptions().isSendingMidiTimecode()) {
                MidiController.getInstance().sendClockPulse();
            }
            // Once each 16th note (every 6 clock pulses) we kick off musician actions
            if (currentClockPulse == 1 || currentClockPulse == 7 || currentClockPulse == 13
                    || currentClockPulse == 19) {
                Runnable action = tickActions.remove(tick);
                if (action != null) {
                    logger.atDebug().setMessage("Transport playing tick action {}").addArgument(tick).log();
                    action.run();
                }
                dispatchMusicianActions();
                // controller actually play notes from each musician
                MidiController.getInstance().playChordsThisTick();
            }
            if (currentClockPulse % 6 == 0) {
                var oldValue = tick++;
                propertyChangeSupport.firePropertyChange(TICK_PROPERTY, oldValue, tick);
            }
            var oldClockPulse = currentClockPulse++;
            if (currentClockPulse > 24) {
                currentClockPulse = 1;
                var oldBeatNum = beatNum++;
                if (beatNum > 4) {
                    beatNum = 1;
                    var oldMeasure = measureNum++;
                    propertyChangeSupport.firePropertyChange(MEASURE_PROPERTY, oldMeasure, measureNum);
                }
                propertyChangeSupport.firePropertyChange(BEAT_PROPERTY, oldBeatNum, beatNum);
            }
            propertyChangeSupport.firePropertyChange(CLOCK_PULSE_PROPERTY, oldClockPulse, currentClockPulse);
            MidiController.getInstance().advanceRecordingClockPulse();
        } catch (Exception e) {
            logger.atError().setCause(e).setMessage("Error in Transport#receiveClockPulse").log();
        }
    }

    private void dispatchMusicianActions() {
        dispatchingMusicianActions = true;
        try {
            dispatchMusicianActionsForCurrentTick();
        } finally {
            dispatchingMusicianActions = false;
        }
    }

    private void dispatchMusicianActionsForCurrentTick() {
        var musicians = List.copyOf(MusicianList.getInstance().getMusicians().values());
        if (Options.getInstance().getMusicOptions().getTimingModel() == MusicTimingModel.TICK_DRIVEN) {
            shutdownMusicianExecutors();
            for (var musician : musicians) {
                musician.calculateAction(tick);
            }
            for (var musician : musicians) {
                musician.doAction();
            }
            return;
        }

        synchronized (musicianExecutors) {
            musicianExecutors.keySet().removeIf(musician -> {
                if (!musicians.contains(musician)) {
                    musicianExecutors.get(musician).shutdown();
                    return true;
                }
                return false;
            });
            for (var musician : musicians) {
                musicianExecutors.computeIfAbsent(musician, m -> Executors.newSingleThreadExecutor(
                        Thread.ofVirtual().name("Musician-" + m.getId() + "-", 0).factory()));
            }
        }

        runForMusicians(musicians, musician -> musician.calculateAction(tick));
        runForMusicians(musicians, Musician::doAction);
    }

    private void runForMusicians(List<Musician> musicians, Consumer<Musician> action) {
        var futures = new ArrayList<Future<?>>();
        for (var musician : musicians) {
            futures.add(musicianExecutors.get(musician).submit(() -> action.accept(musician)));
        }
        Throwable failure = null;
        boolean interrupted = false;
        for (var future : futures) {
            while (true) {
                try {
                    future.get();
                    break;
                } catch (InterruptedException e) {
                    interrupted = true;
                } catch (ExecutionException e) {
                    if (failure == null) {
                        failure = e.getCause();
                    } else {
                        failure.addSuppressed(e.getCause());
                    }
                    break;
                }
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for musician actions");
        }
        if (failure != null) {
            throw new IllegalStateException("Musician action failed", failure);
        }
    }

    private void shutdownMusicianExecutors() {
        synchronized (musicianExecutors) {
            musicianExecutors.values().forEach(ExecutorService::shutdown);
            musicianExecutors.clear();
        }
    }

    /**
     * Shut down any per-musician workers when the application exits.
     */
    public void close() {
        shutdownMusicianExecutors();
    }

    /**
     * Stop the clock
     */
    public synchronized void stop() {
        boolean oldRunning = this.running;
        this.running = false;
        try {
            MidiController.getInstance().transportStopped();
        } catch (java.io.IOException e) {
            logger.atError().setCause(e).log("Unable to finalize MIDI recording");
        }
        if (Options.getInstance().getMidiOptions().isSendingMidiTimecode()) {
            MidiController.getInstance().sendStop();
        }
        propertyChangeSupport.firePropertyChange(RUNNING_PROPERTY, oldRunning, false);
    }

    /**
     * Register an action to be performed at a certain tick number
     * 
     * @param tickNum the tick in which to perform the action
     * @param action  the action to perform
     */
    public void addTickAction(long tickNum, Runnable action) {
        tickActions.put(tickNum, action);
    }

    /**
     * Reset measure, beat, current clock pulse, and tick to 1
     */
    public synchronized void reset() {
        int oldMeasure = this.measureNum;
        int oldBeat = this.beatNum;
        int oldPulse = this.currentClockPulse;
        long oldTick = this.tick;
        tickActions.clear();

        this.measureNum = 1;
        this.beatNum = 1;
        this.currentClockPulse = 1;
        this.tick = 1;

        propertyChangeSupport.firePropertyChange(MEASURE_PROPERTY, oldMeasure, 1);
        propertyChangeSupport.firePropertyChange(BEAT_PROPERTY, oldBeat, 1);
        propertyChangeSupport.firePropertyChange(CLOCK_PULSE_PROPERTY, oldPulse, 1);
        propertyChangeSupport.firePropertyChange(TICK_PROPERTY, oldTick, 1L);
        propertyChangeSupport.firePropertyChange(RESET_PROPERTY, 0, 1);
    }
}
