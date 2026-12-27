package org.roach.margia.controller;

import java.beans.*;
import java.util.*;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.LinkedBlockingQueue;

import javax.swing.event.ChangeEvent;
import javax.swing.event.ChangeListener;

import org.roach.margia.controller.rules.AbstractMusicianRule;
import org.roach.margia.controller.rules.MusicianRule;
import org.roach.margia.controller.rules.storage.RuleRepository;
import org.roach.margia.model.*;
import org.roach.margia.storage.Options;
import org.roach.margia.view.ChangeEmitter.ChangeSource;
import org.roach.margia.view.PropertyChangeEmitter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A {@link Musician} is the core class of the application. It continuously
 * polls its own message queue and responds to any messages it receives in the
 * order they were received.
 */
public class Musician implements PropertyChangeEmitter, PropertyChangeListener, ChangeListener {
    /**
     * the property to fire when the last note changes
     */
    public static final String LAST_CHORD_PROPERTY = "lastNote";
    /**
     * Property fired when a received note begins playing immediately
     */
    public static final String RECEIVED_NOTE_ON_PROPERTY = "receivedNoteOn";
    /**
     * Property fired when a note is released
     */
    public static final String RECEIVED_NOTE_OFF_PROPERTY = "receivedNoteOff";
    /**
     * Minimum velocity a note may be played at
     */
    public static final int MIN_VELOCITY = 0;
    /**
     * Maximum velocity a note may be played at
     */
    public static final int MAX_VELOCITY = 127;
    /**
     * Medium velocity starting point
     */
    public static final int START_VELOCITY = 64;
    /**
     * a rest of 1 tick
     */
    public static final Chord REST = new Chord(Collections.emptySet(), 1, 0);
    private int id;
    private final MidiController controller;
    private final BlockingQueue<MusicianMessage> messageQueue = new LinkedBlockingQueue<>();
    private final Queue<ScheduledChordMessage> pendingChordMessages = new ConcurrentLinkedQueue<>();
    private final Map<UUID, ActiveChord> activeChords = new ConcurrentHashMap<>();
    private final Queue<CompletedNote> completedNotes = new ConcurrentLinkedQueue<>();
    private final List<Musician> peers = new ArrayList<>();
    private record ScheduledChordMessage(MusicianMessage message, long deliveryTick) {}
    private record ActiveChord(ChordOn chordOn, int outputNote, long recordingPulse) {}
    private record CompletedNote(int note, int length, int velocity) {}
    private record ChordCharacteristics(int length, int velocity) {}
    private AbstractMusicianRule rule;
    private int chordsIvePlayed;
    private Chord myLastChord;
    private final Logger logger = LoggerFactory.getLogger(getClass());
    private volatile long currentTick;
    private long nextPlayableTick;
    private final PropertyChangeSupport propertyChange;
    private MusicianOptions musicianOptions;

    /**
     * private constructor - may only be created with factory methods
     */
    private Musician(final int id) {
        this();
        this.id = id;
        musicianOptions = Options.getInstance().getMusicians().computeIfAbsent(id,
                _ -> Options.getInstance().getDefaultMusicianOptions().copy(id));
        musicianOptions.setId(id);
        musicianOptions.getRuleOptions().addChangeListener(RuleOptions.RULE_NAME_PROPERTY, this);
        musicianOptions.getRuleOptions().addChangeListener(RuleOptions.RULE_SPECIFIC_OPTIONS_PROPERTY, this);

        var initialRuleName = musicianOptions.getRuleOptions().getName();
        if (initialRuleName != null && !initialRuleName.isEmpty()) {
            findRuleFromName(this, this.musicianOptions.getRuleOptions(), initialRuleName);
        }
    }

    private Musician(final MusicianOptions options) {
        this();
        this.musicianOptions = options;
        Options.getInstance().getMusicians().put(options.getId(), options);
        this.id = options.getId();
        musicianOptions.getRuleOptions().addChangeListener(RuleOptions.RULE_NAME_PROPERTY, this);
        musicianOptions.getRuleOptions().addChangeListener(RuleOptions.RULE_SPECIFIC_OPTIONS_PROPERTY, this);
    }

    private Musician() {
        propertyChange = new PropertyChangeSupport(this);
        this.controller = MidiController.getInstance();

    }

    /**
     * @return a new Musician with a generated ID
     */
    public static Musician newInstance() {
        return new Musician(MusicianOptions.ID_GENERATOR.getAndIncrement());
    }

    /**
     * Repeat the last note that this musician played
     */
    public void repeatLastNote() {
        if (myLastChord != null)
            playChord(myLastChord);
    }

    /**
     * Adjusts a note according to this musician's range policy.
     *
     * @param note the MIDI note to adjust
     * @return the adjusted note, or {@link Note#REST} if it is out of range and
     *         octave adjustment is disabled
     */
    int adjustNoteToRange(int note) {
        if (note == Note.REST) {
            return Note.REST;
        }
        var range = musicianOptions.getRange();
        if (!musicianOptions.isAdjustOutOfRangeNotesByOctaves() && !range.contains(note)) {
            return Note.REST;
        }
        return range.adjustToRangeByOctaves(note);
    }

    /**
     * Takes all the notes in the chord and puts them in this musician's key (might
     * be necessary if the key has changed dynamically), then puts the in-key notes
     * into range
     * 
     * @param chord input chord
     * @return {@link Chord} where all notes are in this musician's range and key
     */
    public Chord adjustChordToRangeAndKey(Chord chord) {
        List<Integer> adjustedNotes = chord.getNotes().stream().map(this.getKey()::adjustNoteToKey)
                .map(this::adjustNoteToRange).toList();
        return chord.withNotes(adjustedNotes);
    }

    /**
     * @return true if the current tick allows another chord to play
     */
    public boolean canPlayChord() {
        return currentTick >= nextPlayableTick;
    }

    /**
     * @param chord the {@link Chord} to play
     */
    public void playChord(Chord chord) {
        if (chord == null || chord.equals(Chord.REST))
            return;
        if (!canPlayChord()) {
            logger.atDebug().setMessage("{}: skipping chord on tick {}; next chord allowed on tick {}").addArgument(id)
                    .addArgument(currentTick).addArgument(nextPlayableTick).log();
            return;
        }
        if (musicianOptions.isMuted()) {
            logger.atDebug().setMessage("{} is muted").addArgument(id).log();
        } else {
            var adjustedChord = adjustChordToRangeAndKey(chord);
            logger.atDebug().setMessage("{}: playing chord {} on channel {}").addArgument(id).addArgument(chord)
                    .addArgument(musicianOptions.getChannel()).log();
            controller.playChord(musicianOptions.getDeviceName(), musicianOptions.getChannel(), adjustedChord,
                    musicianOptions.getInstrumentProgram(), () -> fireNoteOff(chord));
        }
        nextPlayableTick = currentTick + chord.getLength();
        propertyChange.firePropertyChange(LAST_CHORD_PROPERTY, myLastChord, chord);
        myLastChord = chord;
        chordsIvePlayed++;
        // pass on actual note received, not note played
        sendMessageToPeers(chord);
    }

    /**
     * Immediately send a received note to this musician's configured output device.
     *
     * @param note     incoming MIDI note
     * @param velocity incoming MIDI velocity
     * @return the adjusted note sent to the output, or {@link Note#REST} if muted or out of range
     */
    public int playReceivedNoteOn(int note, int velocity) {
        if (musicianOptions.isMuted())
            return Note.REST;
        var adjustedChord = adjustChordToRangeAndKey(new Chord(Set.of(note), 1, velocity));
        int outputNote = adjustedChord.getNotes().iterator().next();
        if (outputNote != Note.REST) {
            controller.playNoteOn(musicianOptions.getDeviceName(), musicianOptions.getChannel(), outputNote,
                    adjustedChord.getVelocity(), musicianOptions.getInstrumentProgram());
            propertyChange.firePropertyChange(RECEIVED_NOTE_ON_PROPERTY, null,
                    new Chord(Set.of(outputNote), 1, adjustedChord.getVelocity()));
        }
        return outputNote;
    }

    /**
     * Immediately release a note previously sent by {@link #playReceivedNoteOn(int, int)}.
     *
     * @param note adjusted MIDI note returned by {@code playReceivedNoteOn}
     */
    public void stopReceivedNote(int note) {
        if (note != Note.REST) {
            controller.playNoteOff(musicianOptions.getDeviceName(), musicianOptions.getChannel(), note);
            fireNoteOff(new Chord(Set.of(note), 1, 0));
        }
    }

    private void fireNoteOff(Chord chord) {
        propertyChange.firePropertyChange(RECEIVED_NOTE_OFF_PROPERTY, null, chord);
    }

    /**
     * Update this musician for a chord already output in real time.
     *
     * @param chord completed received chord
     */
    public void completeReceivedChord(Chord chord) {
        myLastChord = chord;
        chordsIvePlayed++;
    }

    /**
     * @param peer another {@link Musician} with which this one may communicate
     */
    public void addPeer(Musician peer) {
        if (!peers.contains(peer)) {
            peers.add(peer);
            var peerOpts = Options.getInstance().getMusicians().computeIfAbsent(id, _ -> new MusicianOptions())
                    .getPeerIds();
            if (!peerOpts.contains(peer.getId()))
                peerOpts.add(peer.getId());
        }
    }

    /**
     * @param peer peer to remove
     * @return true if peer was removed
     */
    public boolean removePeer(Musician peer) {
        var successful = peers.remove(peer);
        var peerOpts = Options.getInstance().getMusicians().computeIfAbsent(id, _ -> new MusicianOptions())
                .getPeerIds();
        // must cast to Integer or the overloaded remove-by-index method will be called
        peerOpts.remove((Integer) peer.getId());
        return successful;
    }

    /**
     * Calculates actions to be performed after receiving a tick from the
     * {@link Transport}
     * 
     * @param tick the tick number
     */
    public void calculateAction(long tick) {
        this.currentTick = tick;
        processPendingChordMessages(tick);
        enqueueCompletedChords();
        logger.atDebug().setMessage("{}: tick={} calculateAction").addArgument(id).addArgument(tick).log();
        if (rule != null)
            rule.calculateAction(tick);
        else
            logger.atTrace().setMessage("{} rule is null").addArgument(id).log();
    }

    /**
     * Actually perform the actions calculated in {@link #calculateAction(long)}
     */
    public void doAction() {
        if (rule != null)
            rule.doAction();
    }

    private void processPendingChordMessages(long tick) {
        ScheduledChordMessage scheduledMessage;
        while ((scheduledMessage = pendingChordMessages.peek()) != null
                && scheduledMessage.deliveryTick() <= tick) {
            pendingChordMessages.poll();
            if (scheduledMessage.message() instanceof ChordOn chordOn) {
                if (!musicianOptions.isListening())
                    continue;
                int outputNote = playReceivedNoteOn(chordOn.note(), chordOn.velocity());
                long recordingPulse = controller.getRecordingClockPulse();
                activeChords.put(chordOn.eventId(), new ActiveChord(chordOn, outputNote, recordingPulse));
                sendMessageToPeers(chordOn);
            } else if (scheduledMessage.message() instanceof ChordOff chordOff) {
                var activeChord = activeChords.remove(chordOff.eventId());
                if (activeChord == null)
                    continue;
                stopReceivedNote(activeChord.outputNote());
                sendMessageToPeers(chordOff);
                int length = Math.toIntExact(Math.max(1, chordOff.tick() - activeChord.chordOn().tick()));
                if (activeChord.outputNote() >= 0) {
                    controller.recordReceivedNote(musicianOptions.getDeviceName(), musicianOptions.getChannel(),
                            activeChord.outputNote(), length, activeChord.chordOn().velocity(),
                            musicianOptions.getInstrumentProgram(), activeChord.recordingPulse());
                }
                completedNotes.add(new CompletedNote(activeChord.chordOn().note(), length,
                        activeChord.chordOn().velocity()));
            }
        }
    }

    private void enqueueCompletedChords() {
        var notesByCharacteristics = new LinkedHashMap<ChordCharacteristics, Set<Integer>>();
        CompletedNote completedNote;
        while ((completedNote = completedNotes.poll()) != null) {
            var characteristics = new ChordCharacteristics(completedNote.length(), completedNote.velocity());
            notesByCharacteristics.computeIfAbsent(characteristics, _ -> new LinkedHashSet<>())
                    .add(completedNote.note());
        }
        for (var entry : notesByCharacteristics.entrySet()) {
            var characteristics = entry.getKey();
            enqueueChord(new Chord(entry.getValue(), characteristics.length(), characteristics.velocity()));
        }
    }

    private void enqueueChord(Chord chord) {
        var offerSuccess = messageQueue.offer(chord);
        if (offerSuccess) {
            logger.atDebug().setMessage("{}: heard {}, queue size = {}").addArgument(id).addArgument(chord)
                    .addArgument(messageQueue::size).log();
            if (messageQueue.size() > Options.getInstance().getMusicOptions().getMaxQueueSize()) {
                logger.atDebug().setMessage("{}: pulling old message to make room for new").addArgument(id);
                messageQueue.poll();
            }
        } else {
            logger.atWarn().setMessage("{}: Unable to add note to queue (out of memory?)").addArgument(id).log();
        }
    }

    /**
     * Receives a chord or paired live note event. Completed live events are adapted
     * to legacy chords before being placed on the rule message queue.
     *
     * @param message message received from another musician
     */
    public void receiveMessage(MusicianMessage message) {
        if (message instanceof ChordOn || message instanceof ChordOff) {
            if (message instanceof ChordOn && !musicianOptions.isListening())
                return;
            pendingChordMessages.add(new ScheduledChordMessage(message, Transport.instance().getNextMusicianTick()));
            return;
        }
        if (!musicianOptions.isListening())
            return;
        if (message instanceof ToggleMuteMessage) {
            this.musicianOptions.toggleMute();
        } else if (message instanceof MuteMessage) {
            this.musicianOptions.setMuted(true);
        } else if (message instanceof UnmuteMessage) {
            this.musicianOptions.setMuted(false);
        } else if (message instanceof ChangeKeyMessage(String keyName)) {
            this.musicianOptions.setKeyName(keyName);
        }
        if (message instanceof Chord chord)
            enqueueChord(chord);
    }

    /**
     * @param myLastChord override the last chord that this musician played
     */
    public void setMyLastChord(Chord myLastChord) { this.myLastChord = myLastChord; }

    /**
     * reset the number of notes this musician has played
     */
    public void resetChordsIvePlayed() {
        this.chordsIvePlayed = 0;
    }

    /**
     * @return the unique ID of this {@link Musician}
     */
    public int getId() { return id; }

    /**
     * @return true if this musician is muted
     */
    public boolean isMuted() { return musicianOptions.isMuted(); }

    /**
     * @return current number of notes in this {@link Musician musician's} queue
     */
    public int getQueueSize() { return this.messageQueue.size(); }

    /**
     * @param skipRepeats {@code true} indicates that messages should continue to be
     *                    pulled until the next one that is different from the
     *                    musician's last played chord
     * @return the next message in this musician's queue of received messages
     */
    public MusicianMessage getNextMessageReceived(boolean skipRepeats) {
        var nextMessage = messageQueue.poll();
        if (skipRepeats) {
            var lastNote = getMyLastChord();
            if (lastNote != null) {
                while (lastNote.equals(nextMessage)) {
                    nextMessage = messageQueue.poll();
                }
            }
        }
        return nextMessage;
    }

    /**
     * @return the number of notes I've played since the last reset
     */
    public int getChordsIvePlayed() { return chordsIvePlayed; }

    /**
     * @return the lowest note that this musician can play
     */
    public int getRangeLow() { return musicianOptions.getRange().low(); }

    /**
     * @return the highest note that this musician can play
     */
    public int getRangeHi() { return musicianOptions.getRange().high(); }

    /**
     * @return this {@link Musician}'s range
     */
    public NoteRange getRange() { return musicianOptions.getRange(); }

    /**
     * @return the key that this musician plays in
     */
    public Key getKey() { return Key.allKeys().get(musicianOptions.getKeyName()); }

    /**
     * @return the last chord that this musician played
     */
    public Chord getMyLastChord() { return myLastChord; }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj)
            return true;
        if (obj == null)
            return false;
        if (getClass() != obj.getClass())
            return false;
        Musician other = (Musician) obj;
        return Objects.equals(id, other.id);
    }

    /**
     * Rest for one 16th
     */
    @SuppressWarnings("java:S1845")
    public void rest() {
        playChord(REST);
    }

    /**
     * @return this {@link Musician musician's logger}
     */
    public Logger getLogger() { return logger; }

    /**
     * @return the current tick number
     */
    public long getCurrentTick() { return currentTick; }

    /**
     * Pass the given message along to all peers
     * 
     * @param message the message to send
     */
    public void sendMessageToPeers(MusicianMessage message) {
        for (var peer : peers) {
            peer.receiveMessage(message);
        }
    }

    @Override
    public void addPropertyChangeListener(PropertyChangeListener listener) {
        propertyChange.addPropertyChangeListener(listener);
    }

    @Override
    public void removePropertyChangeListener(PropertyChangeListener listener) {
        propertyChange.removePropertyChangeListener(listener);
    }

    /**
     * @return a list of IDs of all peers
     */
    public List<Integer> peerIds() {
        return peers.stream().map(Musician::getId).toList();
    }

    /**
     * @return true if the musician is listening to Chords (may still receive other
     *         types of messages)
     */
    public boolean isListening() { return musicianOptions.isListening(); }

    /**
     * @param listening {@code true} means that the musician is listening to Chords
     *                  (the normal state) from peers; {@code false} means that any
     *                  new Chords will be ignored and not placed in the queue
     *                  (doesn't affect other types of {@link MusicianMessage}
     */
    public void setListening(boolean listening) {
        musicianOptions.setListening(listening);
    }

    @Override
    public String toString() {
        return "Musician [id=" + id + ", options=" + musicianOptions;
    }

    /**
     * @return the rule used by this musician for generating notes
     */
    public MusicianRule getRule() { return rule; }

    /**
     * @param rule the rule this musician will use for generating notes
     */
    public void setRule(AbstractMusicianRule rule) {
        if (rule == null)
            return;
        this.rule = rule;
        this.rule.setMusician(this);
        rule.initActionsAfterMusicianAssigned();
    }

    /**
     * @return the MIDI channel this musician will send notes to
     */
    public int getChannel() { return musicianOptions.getChannel(); }

    /**
     * @param channel the MIDI channel this musician will send notes to
     */
    public void setChannel(int channel) {
        musicianOptions.setChannel(channel);
    }

    /**
     * @return this {@link Musician}'s {@link MusicianOptions}
     */
    public MusicianOptions getOptions() { return musicianOptions; }

    @Override
    public void propertyChange(PropertyChangeEvent evt) {
        if (Transport.RESET_PROPERTY.equals(evt.getPropertyName())) {
            messageQueue.clear();
            pendingChordMessages.clear();
            activeChords.clear();
            completedNotes.clear();
            myLastChord = null;
            nextPlayableTick = Math.max(0, nextPlayableTick - currentTick);
            currentTick = 0;
            chordsIvePlayed = 0;
            musicianOptions.setListening(true);
            if (rule != null) {
                rule.reset();
            }
        }
    }

    /**
     * Create a musician from saved properties
     * 
     * @param props properties loaded from save file
     * @return a new {@link Musician} with the given properties
     */
    public static Musician restoreFromStorage(MusicianOptions props) {
        Musician m = new Musician(props);
        var ruleOpts = props.getRuleOptions();
        var ruleName = ruleOpts.getName();
        findRuleFromName(m, ruleOpts, ruleName);
        return m;
    }

    /**
     * assigns the rule given by a {@link RuleOptions}
     * 
     * @param m        musician to assign rule
     * @param ruleOpts rule options
     * @param ruleName name of rule
     */
    private static void findRuleFromName(Musician m, RuleOptions ruleOpts, String ruleName) {
        if (ruleName != null) {
            RuleRepository.getInstance().createRuleByName(ruleName).ifPresent(realRule -> {
                realRule.restoreFromStorage(ruleOpts);
                m.setRule(realRule);
            });
        }
    }

    @Override
    public void stateChanged(ChangeEvent e) {
        if (e.getSource() instanceof ChangeSource(String propertyName, Object newValue)) {
            if (RuleOptions.RULE_NAME_PROPERTY.equals(propertyName)) {
                var ruleName = (String) newValue;
                findRuleFromName(this, this.musicianOptions.getRuleOptions(), ruleName);
            } else if (RuleOptions.RULE_SPECIFIC_OPTIONS_PROPERTY.equals(propertyName) && rule != null) {
                rule.ruleOptionsChanged();
            }
        }
    }

}
