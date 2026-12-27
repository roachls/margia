package org.roach.margia.controller.rules;

import java.util.*;

import javax.sound.midi.ShortMessage;
import javax.swing.event.ChangeEvent;
import javax.swing.event.ChangeListener;

import org.roach.margia.controller.MidiController;
import org.roach.margia.controller.MidiController.MidiReceiver;
import org.roach.margia.model.Chord;
import org.roach.margia.model.ChordOff;
import org.roach.margia.model.ChordOn;
import org.roach.margia.model.RuleOptions;
import org.roach.margia.storage.Options;
import org.roach.margia.view.ChangeEmitter.ChangeSource;

/**
 * Receives external MIDI note events, plays them immediately, and relays their on/off events to peers.
 */
public class ReceiverRule extends AbstractMusicianRule implements MidiReceiver, ChangeListener {
    /**
     * device name property
     */
    public static final String DEVICE_NAME_PROPERTY = "deviceName";

    private String deviceName;

    private final Map<Integer, NoteOn> notesOn = new HashMap<>();
    private final List<ReceivedNote> notesThisTick = new ArrayList<>();

    private record NoteOn(UUID eventId, long tick, int velocity, int outputNote, long recordingPulse) {}
    private record ReceivedNote(int note, int length, int velocity) {}
    private record ChordCharacteristics(int length, int velocity) {}

    @Override
    public synchronized void calculateAction(long tick) {
        if (!notesThisTick.isEmpty()) {
            var notesByCharacteristics = new LinkedHashMap<ChordCharacteristics, Set<Integer>>();
            for (var receivedNote : notesThisTick) {
                var characteristics = new ChordCharacteristics(receivedNote.length(), receivedNote.velocity());
                notesByCharacteristics.computeIfAbsent(characteristics, _ -> new LinkedHashSet<>())
                        .add(receivedNote.note());
            }
            for (var entry : notesByCharacteristics.entrySet()) {
                var characteristics = entry.getKey();
                var chord = new Chord(entry.getValue(), characteristics.length(), characteristics.velocity());
                logger.atTrace().log("{}: Completing received chord {}", musician.getCurrentTick(), chord);
                actionsToTake.add(() -> musician.completeReceivedChord(chord));
            }
        }
        notesThisTick.clear();
    }

    @Override
    public String getName() { return "receiver"; }

    /**
     * @param deviceName the name of the external device from which this object
     *                   should parse messages
     */
    public void setDeviceName(String deviceName) {
        this.deviceName = deviceName;
        Options.getInstance().getMusicians().get(musician.getId()).getRuleOptions()
                .setRuleSpecificOption(DEVICE_NAME_PROPERTY, deviceName);
        registerWithExternalReceiver();
    }

    private void registerWithExternalReceiver() {
        if (this.deviceName != null) {
            var distributor = MidiController.getInstance().getExternalReceiver(this.deviceName);
            if (distributor != null) {
                this.logger.atInfo().log("Registered with bus '{}' on channel {}", deviceName, musician.getChannel());
                distributor.registerReceiver(this);
            } else
                logger.atWarn().log("Bus '{}' is not available, musician {} will not be able to receive", deviceName,
                        musician.getId());
        } else {
            logger.atWarn().log("ReceiverRule has no device name, cannot register for inputs");
        }
    }

    @Override
    public AbstractMusicianRule copy() {
        var copy = new ReceiverRule();
        copy.deviceName = this.deviceName;
        return copy;
    }

    /**
     * This method could be called at any time during a tick because it is dependent
     * on a human musician. Note-on/off events are relayed immediately; completed notes
     * are grouped later by {@link #calculateAction(long)} for local chord state.
     */
    @Override
    public synchronized void receive(ShortMessage message) {
        if (message.getChannel() != musician.getChannel())
            return;
        if (message.getCommand() == ShortMessage.NOTE_ON) {
            var note = message.getData1();
            var velocity = message.getData2();
            logger.atTrace().log("{}: Received NOTE_ON note={}, velocity={}", musician.getCurrentTick(), note,
                    velocity);
            if (velocity == 0) {
                completeNote(note);
            } else {
                long tick = musician.getCurrentTick();
                var eventId = UUID.randomUUID();
                int outputNote = musician.playReceivedNoteOn(note, velocity);
                long recordingPulse = MidiController.getInstance().getRecordingClockPulse();
                notesOn.put(note, new NoteOn(eventId, tick, velocity, outputNote, recordingPulse));
                musician.sendMessageToPeers(new ChordOn(eventId, note, velocity, tick));
            }
        } else if (message.getCommand() == ShortMessage.NOTE_OFF) {
            var note = message.getData1();
            logger.atTrace().log("{}: Received NOTE_OFF note={}, velocity={}", musician.getCurrentTick(), note,
                    message.getData2());
            completeNote(note);
        }
    }

    private void completeNote(int note) {
        var noteOn = notesOn.remove(note);
        if (noteOn != null) {
            long tick = musician.getCurrentTick();
            musician.stopReceivedNote(noteOn.outputNote());
            musician.sendMessageToPeers(new ChordOff(noteOn.eventId(), tick));
            var length = Math.toIntExact(Math.max(1, tick - noteOn.tick()));
            if (noteOn.outputNote() >= 0) {
                var options = musician.getOptions();
                MidiController.getInstance().recordReceivedNote(options.getDeviceName(), musician.getChannel(),
                        noteOn.outputNote(), length, noteOn.velocity(), options.getInstrumentProgram(),
                        noteOn.recordingPulse());
            }
            notesThisTick.add(new ReceivedNote(note, length, noteOn.velocity()));
        }
    }

    @Override
    public void restoreFromStorage(RuleOptions ruleOptions) {
        super.restoreFromStorage(ruleOptions);
        this.deviceName = (String) ruleOptions.getRuleSpecificOptionOrDefault(DEVICE_NAME_PROPERTY, null);
    }

    @Override
    public void initActionsAfterMusicianAssigned() {
        registerWithExternalReceiver();
        Options.getInstance().getMusicians().get(musician.getId()).getRuleOptions()
                .addChangeListener(RuleOptions.RULE_SPECIFIC_OPTIONS_PROPERTY, this);
    }

    @Override
    public void stateChanged(ChangeEvent e) {
        if (e.getSource() instanceof ChangeSource(String prop, Object value)
                && RuleOptions.RULE_SPECIFIC_OPTIONS_PROPERTY.equals(prop)) {
            @SuppressWarnings("unchecked")
            var newOpts = (Map<String, Object>) value;
            var oldDeviceName = this.deviceName;
            this.deviceName = (String) newOpts.get(DEVICE_NAME_PROPERTY);
            if (!this.deviceName.equals(oldDeviceName)) {
                var oldReceiver = MidiController.getInstance().getExternalReceiver(oldDeviceName);
                if (oldReceiver != null)
                    oldReceiver.unregisterReceiver(this);
                var externalReceiver = MidiController.getInstance().getExternalReceiver(this.deviceName);
                if (externalReceiver != null)
                    externalReceiver.registerReceiver(this);
            }
        }
    }

    @Override
    public String toString() {
        return "ReceiverRule [musicianId=" + (musician == null ? -1 : musician.getId()) + ", deviceName=" + deviceName
                + "]";
    }

    @Override
    public List<RulePropertyDescriptor> getPropertyDescriptors() {
        return List.of(new RulePropertyDescriptor.StringListProperty(DEVICE_NAME_PROPERTY, "MIDI Device", "",
                MidiController.getInstance().getAvailableOutputDevices()));
    }
}
