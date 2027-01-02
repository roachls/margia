package org.roach.margia.controller;

import static javax.sound.midi.ShortMessage.*;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import javax.sound.midi.*;

import org.roach.margia.controller.rules.ReceiverRule;
import org.roach.margia.model.*;
import org.roach.margia.storage.Options;
import org.roach.margia.util.NamedThreadFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sends MIDI messages to external (or internal) MIDI instruments
 */
@SuppressWarnings("java:S6548")
public class MidiController {

    private static final int ALL_NOTES_OFF = 123;
    private static final double NOTE_OFF_LEAD_TICK_FRACTION = 0.05;
    private static final Logger LOGGER = LoggerFactory.getLogger(MidiController.class);
    /*
     * All of the following MIDI devices will cause errors if you try to even open
     * them to look at them, so we exclude them from the list of available devices.
     * 
     * TODO: this is admittedly Windows-specific, and even specific to my device.
     * Need to find a better way.
     */
    private static final Set<String> EXCLUDED_OUTPUT_DEVICES = Set.of("CoolSoft MIDIMapper", "Real Time Sequencer",
            "Microsoft MIDI Mapper", "MidiView");

    /*
     * All devices that are available for output (by name), even if they aren't
     * being used
     */
    private final Map<String, MidiDevice> outputDevices = new ConcurrentSkipListMap<>();
    /*
     * All devices that are available for input (by name), even if they aren't being
     * used
     */
    private final Map<String, MidiDevice> inputDevices = new ConcurrentSkipListMap<>();
    /*
     * Devices that are actually being used for output will have their receivers
     * here by name
     */
    private final Map<String, Receiver> outputReceivers = new ConcurrentHashMap<>();
    private final Map<OutputChannel, Integer> instrumentProgramsByChannel = new HashMap<>();
    private final MidiFileRecorder recording = new MidiFileRecorder();
    private final AtomicReference<Path> configuredRecordingPath = new AtomicReference<>();
    private volatile boolean recordingRequested;
    /*
     * Devices that are actually being used for input will have their
     * ExternalReceivers here by name
     */
    private final Map<String, ExternalReceiver> inputReceivers = new ConcurrentHashMap<>();

    // one executor per available processor
    private final ScheduledExecutorService scheduledExecutor = Executors
            .newScheduledThreadPool(Runtime.getRuntime().availableProcessors(), new NamedThreadFactory("controller"));
    private final ExecutorService immediateExecutor = Executors.newVirtualThreadPerTaskExecutor();
    private final Map<String, Map<Integer, List<QueuedChord>>> chordsToPlayNextPerDevice = new ConcurrentHashMap<>();
    private final ShortMessage timingPulse;
    private final AtomicBoolean sending = new AtomicBoolean();
    private static MidiController instance;

    // @formatter:off
    private static final Map<Integer, String> MIDI_COMMANDS = Map.of(
            NOTE_OFF, "NOTE_OFF",
            NOTE_ON, "NOTE_ON",
            POLY_PRESSURE, "POLY_PRESSURE",
            CONTROL_CHANGE, "CONTROL_CHANGE", 
            PROGRAM_CHANGE, "PROGRAM_CHANGE",
            CHANNEL_PRESSURE, "CHANNEL_PRESSURE",
            PITCH_BEND, "PITCH_BEND",
            240, "CLOCK_PULSE");
    private static final Map<Integer, String> MIDI_STATUSES = Map.ofEntries(
            Map.entry(MIDI_TIME_CODE, "MIDI_TIME_CODE"),
            Map.entry(SONG_POSITION_POINTER, "SONG_POSITION_POINTER"),
            Map.entry(SONG_SELECT, "SONG_SELECT"), 
            Map.entry(TUNE_REQUEST, "TUNE_REQUEST"),
            Map.entry(END_OF_EXCLUSIVE, "END_OF_EXCLUSIVE"),
            Map.entry(TIMING_CLOCK, "TIMING_CLOCK"),
            Map.entry(START, "START"),
            Map.entry(CONTINUE, "CONTINUE"),
            Map.entry(STOP, "STOP"),
            Map.entry(ACTIVE_SENSING, "ACTIVE_SENSING"), 
            Map.entry(SYSTEM_RESET, "SYSTEM_RESET")
    );
    // @formatter:on

    /**
     * @return the singleton MIDI controller
     */
    public static synchronized MidiController getInstance() {
        if (instance == null)
            instance = new MidiController();
        return instance;
    }

    private MidiController() {
        this.timingPulse = new ShortMessage();
        try {
            timingPulse.setMessage(ShortMessage.TIMING_CLOCK);
        } catch (InvalidMidiDataException e) {
            LOGGER.atError().setCause(e).log("Error setting MIDI timing pulse");
        }
        Options.getInstance().getMidiOptions().usingExternalMidiProperty().addListener((_, oldValue, newValue) -> {
            if (!Objects.equals(oldValue, newValue)) {
                scanForMidiOutputDevices();
            }
        });
        Options.getInstance().getMusicOptions().tempoProperty().addListener((_, _, newTempo) -> {
            try {
                recording.recordTempoChange(newTempo.intValue());
            } catch (IOException e) {
                LOGGER.atError().setCause(e).log("Unable to record tempo change");
            }
        });
    }

    /**
     * Set path to MIDI recording
     * 
     * @param path path to use
     */
    public void setRecordingPath(Path path) {
        if (recording.isRecording()) {
            throw new IllegalStateException("Cannot change the MIDI recording path while recording");
        }
        configuredRecordingPath.set(path);
    }

    /**
     * @return path of MIDI file recording
     */
    public Path getRecordingPath() { return configuredRecordingPath.get(); }

    /**
     * @return default path to use for MIDI recording
     */
    public Path getDefaultRecordingPath() {
        Path projectPath = Options.getInstance().getFilename();
        if (projectPath == null) {
            return null;
        }
        String projectName = projectPath.getFileName().toString();
        int extensionIndex = projectName.lastIndexOf('.');
        String recordingName = (extensionIndex > 0 ? projectName.substring(0, extensionIndex) : projectName) + ".mid";
        return projectPath.resolveSibling(recordingName);
    }

    /**
     * Start recording MIDI file
     * 
     * @param path path to use
     */
    public synchronized void startRecording(Path path) {
        if (path == null) {
            throw new IllegalArgumentException("A MIDI recording path is required");
        }
        if (recordingRequested) {
            throw new IllegalStateException("A MIDI recording is already requested");
        }
        configuredRecordingPath.set(path);
        recordingRequested = true;
    }

    /**
     * Stop MIDI recording
     * 
     * @throws IOException if there is an error stopping
     */
    public synchronized void stopRecording() throws IOException {
        transportStopped();
    }

    /**
     * @return {@code true} if MIDI recording is active
     */
    public boolean isRecording() { return recording.isRecording(); }

    /**
     * @return {@code true} if MIDI recording is armed
     */
    public boolean isRecordingRequested() { return recordingRequested; }

    synchronized void transportStarted() throws IOException {
        if (recordingRequested && !recording.isRecording()) {
            startRecordingFile();
        }
    }

    /**
     * @throws IOException
     */
    synchronized void transportStopped() throws IOException {
        recordingRequested = false;
        recording.stop();
    }

    private void startRecordingFile() throws IOException {
        try {
            recording.start(configuredRecordingPath.get(), Options.getInstance().getMusicOptions().getTempo());
        } catch (IOException | RuntimeException exception) {
            recordingRequested = false;
            throw exception;
        }
    }

    /**
     * Advance the clock pulse for MIDI recording
     * 
     * @throws IOException if there is a file error
     */
    public void advanceRecordingClockPulse() throws IOException {
        recording.advanceClockPulse();
    }

    /**
     * Load/reload MIDI output devices from {@link Options#getMidiOptions()}
     */
    public synchronized void scanForMidiOutputDevices() {
        for (var receiver : outputReceivers.values()) {
            receiver.close();
        }
        this.outputReceivers.clear();
        synchronized (instrumentProgramsByChannel) {
            instrumentProgramsByChannel.clear();
        }

        for (var outputDevice : outputDevices.values()) {
            if (outputDevice.isOpen()) {
                outputDevice.close();
            }
        }
        this.outputDevices.clear();

        List<MidiDevice.Info> infos = Arrays.stream(MidiSystem.getMidiDeviceInfo())
                .filter(i -> !EXCLUDED_OUTPUT_DEVICES.contains(i.getName()))
                .sorted(Comparator.comparing(MidiDevice.Info::getName)).distinct().toList();

        Set<String> registeredOutputDevices = Options.getInstance().getMusicians().values().stream()
                .map(MusicianOptions::getDeviceName).filter(Objects::nonNull)
                .collect(Collectors.toCollection(HashSet::new));
        registeredOutputDevices.addAll(Options.getInstance().getMidiOptions().getDevicesToSendTiming());

        for (var info : infos) {
            LOGGER.atTrace().log("Found '{}' ({}/{} {})", info.getName(), info.getDescription(), info.getVendor(),
                    info.getVersion());
            MidiDevice device;
            try {
                device = MidiSystem.getMidiDevice(info);
            } catch (MidiUnavailableException e) {
                LOGGER.atError().setMessage("Unable to obtain information about device {}").addArgument(info.getName())
                        .log();
                LOGGER.atTrace().setCause(e).log();
                continue;
            }

            if (device instanceof Synthesizer || device.getMaxReceivers() == 0) {
                continue;
            }

            MidiDevice previous = outputDevices.put(info.getName(), device);
            if (previous != null && previous.isOpen()) {
                previous.close();
            }
            LOGGER.atInfo().setMessage("Added potential MIDI output device: {}").addArgument(info::getName).log();

            if (registeredOutputDevices.contains(info.getName()) && !outputReceivers.containsKey(info.getName())) {
                tryToObtainReceiverForBus(info.getName());
            }
        }

        if (outputDevices.isEmpty()) {
            LOGGER.atError().log("No MIDI output devices found");
        }
    }

    /**
     * Scans for all available MIDI input devices
     */
    public synchronized void scanForMidiInputDevices() {
        var oldInputReceivers = new HashMap<>(this.inputReceivers);
        for (var oldReceiver : oldInputReceivers.values()) {
            oldReceiver.closeTransmitter();
        }
        this.inputReceivers.clear();

        for (var inputDevice : inputDevices.values()) {
            if (inputDevice.isOpen()) {
                inputDevice.close();
            }
        }
        this.inputDevices.clear();

        var registeredInputDevices = new HashSet<String>();
        var midiOptions = Options.getInstance().getMidiOptions();
        var externalTimingDevice = midiOptions.getExternalTimingDevice();
        if (externalTimingDevice != null && !externalTimingDevice.isBlank()) {
            registeredInputDevices.add(externalTimingDevice);
        }
        var tempoControllerDevice = midiOptions.getTempoControllerDevice();
        if (tempoControllerDevice != null && !tempoControllerDevice.isBlank()) {
            registeredInputDevices.add(tempoControllerDevice);
        }
        registeredInputDevices.addAll(Options.getInstance().getMusicians().values().stream()
                .map(MusicianOptions::getRuleOptions).filter(ro -> "receiver".equals(ro.getName()))
                .map(ro -> (String) ro.getRuleSpecificOptionOrDefault(ReceiverRule.DEVICE_NAME_PROPERTY, null))
                .filter(Objects::nonNull).collect(Collectors.toSet()));

        LOGGER.atDebug().setMessage("MIDI devices configured for input: {}").addArgument(() -> registeredInputDevices)
                .log();

        for (MidiDevice.Info info : MidiSystem.getMidiDeviceInfo()) {
            MidiDevice device;
            try {
                device = MidiSystem.getMidiDevice(info);
            } catch (MidiUnavailableException e) {
                LOGGER.atError().setCause(e).setMessage("Error obtaining MIDI device '{}'").addArgument(info.getName())
                        .log();
                continue;
            }
            LOGGER.atTrace().setMessage("Examining input device '{}'").addArgument(info::getName).log();
            if (device.getMaxTransmitters() != 0 && !(device instanceof Synthesizer)) {
                if (inputDevices.containsKey(info.getName())) {
                    continue;
                }
                LOGGER.atInfo().setMessage("Adding potential input device '{}' ({}:{})").addArgument(info::getName)
                        .addArgument(info::getVendor).addArgument(info::getVersion).log();
                inputDevices.put(info.getName(), device);
            }
        }

        for (var registeredInputDevice : registeredInputDevices) {
            var externalReceiver = openInputDevice(registeredInputDevice);
            if (externalReceiver != null && oldInputReceivers.containsKey(registeredInputDevice)) {
                for (var listener : oldInputReceivers.get(registeredInputDevice).getRegisteredReceivers()) {
                    externalReceiver.registerReceiver(listener);
                }
            }
        }
    }

    private synchronized ExternalReceiver openInputDevice(String deviceName) {
        if (deviceName == null || deviceName.isBlank()) {
            return null;
        }
        if (inputReceivers.containsKey(deviceName)) {
            return inputReceivers.get(deviceName);
        }
        MidiDevice device = inputDevices.get(deviceName);
        if (device == null) {
            LOGGER.atError().setMessage("No device named '{}' found, are you sure it's connected?")
                    .addArgument(deviceName).log();
            return null;
        }
        try {
            if (!device.isOpen()) {
                device.open();
            }
            Transmitter transmitter = device.getTransmitter();
            var externalReceiver = new ExternalReceiver(deviceName, transmitter);
            transmitter.setReceiver(externalReceiver);
            inputReceivers.put(deviceName, externalReceiver);
            LOGGER.atInfo().setMessage("Registered '{}' as input device").addArgument(deviceName).log();
            if (outputReceivers.containsKey(deviceName)) {
                LOGGER.atError().setMessage("'{}' has been registered for both input and output, loopback will occur!")
                        .addArgument(deviceName).log();
            }
            return externalReceiver;
        } catch (MidiUnavailableException e) {
            LOGGER.atError().setCause(e).setMessage("Error opening MIDI input device '{}'").addArgument(deviceName)
                    .log();
            if (device.isOpen()) {
                device.close();
            }
            return null;
        }
    }

    /**
     * Set the given chord to play next on the given MIDI channel
     * 
     * @param busName     MIDI bus to send to
     * @param midiChannel MIDI channel to send on
     * @param chord       chord to send
     */
    public void playChord(String busName, int midiChannel, Chord chord) {
        playChord(busName, midiChannel, chord, -1);
    }

    /**
     * Set the given chord to play next, optionally selecting a General MIDI
     * instrument first.
     *
     * @param busName           MIDI bus to send to
     * @param midiChannel       MIDI channel to send on
     * @param chord             chord to send
     * @param instrumentProgram General MIDI program number (0-127), or {@code -1}
     *                          to leave it unchanged
     */
    public void playChord(String busName, int midiChannel, Chord chord, int instrumentProgram) {
        playChord(busName, midiChannel, chord, instrumentProgram, null);
    }

    /**
     * Set the given chord to play next and run a callback when its note-off is
     * sent.
     *
     * @param busName           MIDI output device
     * @param midiChannel       MIDI channel
     * @param chord             chord to send
     * @param instrumentProgram General MIDI program number (0-127), or {@code -1}
     *                          to leave it unchanged
     * @param onNoteOff         callback invoked after this chord's note-off
     *                          messages
     */
    public void playChord(String busName, int midiChannel, Chord chord, int instrumentProgram, Runnable onNoteOff) {
        if (busName == null || busName.isBlank()) {
            LOGGER.atWarn().log("Not scheduling chord: no MIDI output bus is configured");
            return;
        }
        if (!outputReceivers.containsKey(busName)) {
            tryToObtainReceiverForBus(busName);
        }
        if (!outputReceivers.containsKey(busName)) {
            LOGGER.atError().log("Not scheduling chord: MIDI output bus '{}' is unavailable", busName);
            return;
        }
        addChordsThisTick(busName, midiChannel, chord, instrumentProgram, onNoteOff);
    }

    /**
     * Immediately send a note-on to the given output device.
     *
     * @param busName           MIDI output device
     * @param midiChannel       MIDI channel
     * @param note              MIDI note
     * @param velocity          note velocity
     * @param instrumentProgram General MIDI program, or {@code -1} to leave it
     *                          unchanged
     */
    public void playNoteOn(String busName, int midiChannel, int note, int velocity, int instrumentProgram) {
        if (busName == null || busName.isBlank()) {
            LOGGER.atWarn().log("Not sending note-on: no MIDI output bus is configured");
            return;
        }
        if (!outputReceivers.containsKey(busName)) {
            tryToObtainReceiverForBus(busName);
        }
        Receiver receiver = outputReceivers.get(busName);
        if (receiver == null) {
            LOGGER.atError().log("Not sending note-on: MIDI output bus '{}' is unavailable", busName);
            return;
        }
        synchronized (instrumentProgramsByChannel) {
            sendProgramChangeIfChanged(receiver, busName, midiChannel, instrumentProgram);
            play(receiver, midiChannel, note, NOTE_ON, velocity);
        }
    }

    /**
     * Immediately send a note-off to the given output device.
     *
     * @param busName     MIDI output device
     * @param midiChannel MIDI channel
     * @param note        MIDI note
     */
    public void playNoteOff(String busName, int midiChannel, int note) {
        if (busName == null)
            return;
        Receiver receiver = outputReceivers.get(busName);
        if (receiver != null)
            play(receiver, midiChannel, note, NOTE_OFF, 0);
    }

    /**
     * @return the current recording pulse, or {@code -1} when recording is inactive
     */
    public long getRecordingClockPulse() { return recording.isRecording() ? recording.getClockPulse() : -1; }

    /**
     * Record a note already sent in real time.
     *
     * @param busName           MIDI output device
     * @param midiChannel       MIDI channel
     * @param note              output MIDI note
     * @param length            note length in transport ticks
     * @param velocity          note velocity
     * @param instrumentProgram General MIDI program, or {@code -1} to leave it
     *                          unchanged
     * @param startPulse        recording pulse captured when the note started
     */
    public void recordReceivedNote(String busName, int midiChannel, int note, int length, int velocity,
            int instrumentProgram, long startPulse) {
        if (busName == null || startPulse < 0)
            return;
        try {
            recording.recordChord(busName, midiChannel, new Chord(Set.of(note), length, velocity), instrumentProgram,
                    startPulse);
        } catch (IOException e) {
            LOGGER.atError().setCause(e).log("Unable to record received MIDI note");
        }
    }

    /**
     * Select a General MIDI instrument for the given output channel if it differs
     * from the instrument most recently selected by this controller.
     *
     * @param busName           MIDI output device
     * @param midiChannel       MIDI channel
     * @param instrumentProgram General MIDI program number (0-127)
     */
    public void selectInstrument(String busName, int midiChannel, int instrumentProgram) {
        if (busName == null || instrumentProgram < 0) {
            return;
        }
        if (!outputReceivers.containsKey(busName)) {
            tryToObtainReceiverForBus(busName);
        }
        long recordPulse = recording.getClockPulse();
        try {
            recording.recordInstrument(busName, midiChannel, instrumentProgram, recordPulse);
        } catch (IOException e) {
            LOGGER.atError().setCause(e).log("Unable to record instrument change");
        }
        Receiver receiver = outputReceivers.get(busName);
        if (receiver != null) {
            immediateExecutor
                    .submit(() -> sendProgramChangeIfChanged(receiver, busName, midiChannel, instrumentProgram));
        }
    }

    private synchronized void tryToObtainReceiverForBus(String busName) {
        if (outputReceivers.containsKey(busName)) {
            return;
        }
        var device = outputDevices.get(busName);
        if (device == null) {
            LOGGER.atError().setMessage("No such device: '{}'").addArgument(busName).log();
            return;
        }
        try {
            if (!device.isOpen()) {
                device.open();
            }
            Receiver receiver = device.getReceiver();
            if (receiver != null) {
                outputReceivers.put(busName, receiver);
                LOGGER.atInfo().setMessage("Registered '{}' as output device").addArgument(busName).log();
                if (inputReceivers.containsKey(busName)) {
                    LOGGER.atError().setMessage("'{}' is being used for both input and output! Loopback will occur!")
                            .addArgument(busName).log();
                }
            }
        } catch (MidiUnavailableException e) {
            LOGGER.atDebug().setCause(e).setMessage("No receiver available for MIDI device '{}'").addArgument(busName)
                    .log();
            if (device.isOpen()) {
                device.close();
            }
        }
    }

    /**
     * Sends a control MIDI signal
     * 
     * @param deviceName device to send signal to
     * @param channel    MIDI channel (0-15)
     * @param controller controller number to send (0-127)
     * @param amount     controller value to send (0-127)
     */
    public void sendControlChange(String deviceName, int channel, int controller, int amount) {
        if (deviceName == null)
            return;
        if (amount < 0 || amount > 127 || channel < 0 || channel > 15 || controller < 0 || controller > 127) {
            LOGGER.atDebug().setMessage("out of range; amount: {}, channel: {}, controller: {}").addArgument(amount)
                    .addArgument(channel).addArgument(controller).log();
            return;
        }
        try {
            recording.recordControlChange(channel, controller, amount);
        } catch (IOException e) {
            LOGGER.atError().setCause(e).log("Unable to record MIDI control change");
        }
        Receiver receiver = outputReceivers.get(deviceName);
        if (receiver == null) {
            return;
        }
        try {
            var ccMessage = new ShortMessage(ShortMessage.CONTROL_CHANGE, channel, controller, amount);
            immediateExecutor.submit(() -> receiver.send(ccMessage, -1));
            LOGGER.atTrace().setMessage("Sending control message on {}:{} with controller {}, amount {}")
                    .addArgument(deviceName).addArgument(channel + 1).addArgument(controller).addArgument(amount).log();
        } catch (InvalidMidiDataException e) {
            LOGGER.atError().setCause(e).log("Invalid MIDI data");
        }
    }

    private void addChordsThisTick(String busName, int midiChannel, Chord chord, int instrumentProgram,
            Runnable onNoteOff) {
        var chordsForBus = chordsToPlayNextPerDevice.computeIfAbsent(busName, _ -> new ConcurrentHashMap<>());
        var listOfChords = chordsForBus.computeIfAbsent(midiChannel,
                _ -> Collections.synchronizedList(new ArrayList<>()));
        listOfChords.add(new QueuedChord(chord, instrumentProgram, onNoteOff));
    }

    /**
     * Actually play notes for this tick to be played
     */
    public void playChordsThisTick() {
        for (var deviceEntry : chordsToPlayNextPerDevice.entrySet()) {
            final String busName = deviceEntry.getKey();
            LOGGER.atTrace().setMessage("Playing chords this tick for '{}'").addArgument(busName).log();
            var chordsToPlayNext = deviceEntry.getValue();
            for (int ch = 0; ch < 16; ch++) {
                var chordList = chordsToPlayNext.remove(ch);
                if (chordList != null && !chordList.isEmpty()) {
                    final int channel = ch;
                    final List<QueuedChord> snapshot = List.copyOf(chordList);
                    long recordPulse = recording.getClockPulse();
                    for (var queuedChord : snapshot) {
                        try {
                            recording.recordChord(busName, channel, queuedChord.chord(),
                                    queuedChord.instrumentProgram(), recordPulse);
                        } catch (IOException e) {
                            LOGGER.atError().setCause(e).log("Unable to record MIDI chord");
                        }
                    }
                    immediateExecutor.submit(() -> {
                        Receiver receiver = outputReceivers.get(busName);
                        synchronized (instrumentProgramsByChannel) {
                            for (var queuedChord : snapshot) {
                                var chord = queuedChord.chord();
                                if (receiver != null && queuedChord.instrumentProgram() >= 0) {
                                    sendProgramChangeIfChanged(receiver, busName, channel,
                                            queuedChord.instrumentProgram());
                                }
                                for (var noteInfo : chord.getNotes()) {
                                    play(receiver, channel, noteInfo, NOTE_ON, chord.getVelocity());
                                }
                            }
                        }
                    });
                    int currentTempo = Options.getInstance().getMusicOptions().getTempo();
                    for (var queuedChord : snapshot) {
                        var chord = queuedChord.chord();
                        var noteOffDelayMillis = getNoteOffDelayMillis(chord.getLength(), currentTempo);
                        scheduledExecutor.schedule(() -> {
                            Receiver receiver = outputReceivers.get(busName);
                            for (var noteInfo : chord.getNotes()) {
                                play(receiver, channel, noteInfo, NOTE_OFF, 0);
                            }
                            if (queuedChord.onNoteOff() != null) {
                                queuedChord.onNoteOff().run();
                            }
                        }, noteOffDelayMillis, TimeUnit.MILLISECONDS);
                    }
                }
            }
        }
        chordsToPlayNextPerDevice.clear();
    }

    static int getNoteOffDelayMillis(int chordLength, int tempo) {
        var noteDurationMillis = Length.getMillisForTempo(chordLength, tempo).getValue().intValue();
        var leadMillis = (int) (Length.getMillisForTempo(1, tempo).getValue().doubleValue()
                * NOTE_OFF_LEAD_TICK_FRACTION);
        return noteDurationMillis - leadMillis;
    }

    /**
     * Send a clock pulse. Pulses should be sent 24 per beat
     */
    public synchronized void prepareTimingOutputs() {
        for (String deviceName : Options.getInstance().getMidiOptions().getDevicesToSendTiming()) {
            tryToObtainReceiverForBus(deviceName);
        }
    }

    /**
     * Sends out a clock pulse to configured external devices
     */
    public void sendClockPulse() {
        var devices = Options.getInstance().getMidiOptions().getDevicesToSendTiming();
        if (devices.isEmpty()) {
            LOGGER.atError().setMessage(
                    "Configured to send MIDI timecode, but no external devices have been configured with the 'midiOptions:devicesToSendTiming' parameter")
                    .log();
        } else {
            for (var deviceName : devices) {
                var outputDevice = outputReceivers.get(deviceName);
                if (outputDevice != null) {
                    LOGGER.atTrace().setMessage("Sending timecode to '{}'").addArgument(deviceName).log();
                    outputDevice.send(timingPulse, -1);
                }
            }
        }
    }

    /**
     * Send a MIDI clock start message
     */
    public void sendStart() {
        prepareTimingOutputs();
        sending.set(true);
        try {
            var startMsg = new ShortMessage(ShortMessage.START);
            for (var deviceName : Options.getInstance().getMidiOptions().getDevicesToSendTiming()) {
                var receiver = outputReceivers.get(deviceName);
                if (receiver != null) {
                    receiver.send(startMsg, -1);
                }
            }
        } catch (InvalidMidiDataException e) {
            LOGGER.atError().setCause(e).log("Error sending MIDI clock start message");
        }
    }

    /**
     * Send a MIDI clock stop message
     */
    public void sendStop() {
        prepareTimingOutputs();
        sending.set(false);
        try {
            var stopMsg = new ShortMessage(ShortMessage.STOP);
            for (var deviceName : Options.getInstance().getMidiOptions().getDevicesToSendTiming()) {
                var receiver = outputReceivers.get(deviceName);
                if (receiver != null) {
                    receiver.send(stopMsg, -1);
                }
            }
        } catch (InvalidMidiDataException e) {
            LOGGER.atError().setCause(e).log("Error sending MIDI clock stop message");
        }
    }

    void sendProgramChangeIfChanged(Receiver receiver, String busName, int midiChannel, int instrumentProgram) {
        if (receiver == null || instrumentProgram < 0) {
            return;
        }
        var outputChannel = new OutputChannel(busName, midiChannel);
        synchronized (instrumentProgramsByChannel) {
            if (Objects.equals(instrumentProgramsByChannel.get(outputChannel), instrumentProgram)) {
                return;
            }
            sendProgramChange(receiver, midiChannel, instrumentProgram);
            instrumentProgramsByChannel.put(outputChannel, instrumentProgram);
        }
    }

    private static void sendProgramChange(Receiver receiver, int midiChannel, int instrumentProgram) {
        try {
            receiver.send(new ShortMessage(PROGRAM_CHANGE, midiChannel, instrumentProgram, 0), -1);
        } catch (InvalidMidiDataException e) {
            LOGGER.atError().setCause(e).log("Invalid MIDI program change");
        }
    }

    private record OutputChannel(String busName, int midiChannel) {
    }

    private record QueuedChord(Chord chord, int instrumentProgram, Runnable onNoteOff) {
    }

    private static void play(Receiver primaryReceiver, int midiChannel, Integer note, int eventType, int velocity) {
        if (primaryReceiver == null || note == null)
            return;
        try {
            switch (eventType) {
            case NOTE_ON -> primaryReceiver.send(new ShortMessage(NOTE_ON, midiChannel, note, velocity), -1);
            case NOTE_OFF -> primaryReceiver.send(new ShortMessage(NOTE_OFF, midiChannel, note, 0), -1);
            default -> {
                // do nothing
            }
            }
        } catch (InvalidMidiDataException e) {
            LOGGER.atError().setCause(e).log("invalid MIDI data");
        }
    }

    /**
     * Close this controller
     */
    public synchronized void close() {
        try {
            recording.stop();
        } catch (IOException e) {
            LOGGER.atError().setCause(e).log("Unable to finalize MIDI recording during shutdown");
        }
        try {
            scheduledExecutor.shutdownNow();
            scheduledExecutor.awaitTermination(1, TimeUnit.SECONDS);
            immediateExecutor.shutdownNow();
            immediateExecutor.awaitTermination(1, TimeUnit.SECONDS);
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
        allNotesOff();
        for (var receiver : outputReceivers.values()) {
            receiver.close();
        }
        outputReceivers.clear();
        for (var outputDevice : outputDevices.values()) {
            if (outputDevice.isOpen()) {
                outputDevice.close();
            }
        }
        for (var extReceiver : inputReceivers.values()) {
            extReceiver.close();
        }
        inputReceivers.clear();
        for (var inputDevice : inputDevices.values()) {
            if (inputDevice.isOpen()) {
                inputDevice.close();
            }
        }
    }

    /**
     * Send MIDI ALL_NOTES_OFF command
     */
    public synchronized void allNotesOff() {
        LOGGER.atInfo().log("**** All notes off");
        for (String deviceName : outputDevices.keySet()) {
            tryToObtainReceiverForBus(deviceName);
        }
        for (int ch = 0; ch < 16; ch++) {
            try {
                recording.recordControlChange(ch, ALL_NOTES_OFF, 0);
            } catch (IOException e) {
                LOGGER.atError().setCause(e).log("Unable to record All Notes Off control change");
            }
        }
        sendAllNotesOff(outputReceivers.values());
    }

    static void sendAllNotesOff(Collection<Receiver> receivers) {
        try {
            for (var receiver : receivers) {
                for (int ch = 0; ch < 16; ch++) {
                    receiver.send(new ShortMessage(ShortMessage.CONTROL_CHANGE, ch, ALL_NOTES_OFF, 0), -1);
                }
            }
        } catch (InvalidMidiDataException e) {
            LOGGER.atError().setMessage("Error turning all notes off: {}").addArgument(e.getMessage()).log();
        }
    }

    /**
     * @param receiverName device name
     * @return the {@link ExternalReceiver} with the given device name, opening the
     *         input device if needed
     */
    public ExternalReceiver getExternalReceiver(String receiverName) {
        if (receiverName == null || receiverName.isBlank())
            return null;
        ExternalReceiver receiver = inputReceivers.get(receiverName);
        if (receiver == null) {
            receiver = openInputDevice(receiverName);
        }
        return receiver;
    }

    /**
     * @return all available input device names
     */
    public List<String> getInputDeviceNames() { return List.copyOf(inputDevices.keySet()); }

    /**
     * Interested classes may register with an instance of this class to receive
     * incoming MIDI signals
     */
    public class ExternalReceiver implements Receiver {
        private final List<MidiReceiver> receivers = new CopyOnWriteArrayList<>();
        private final String name;
        private final Transmitter transmitter;

        /**
         * @param name        name of the BUS that this receiver is listening to
         * @param transmitter The {@link Transmitter} that this will use
         */
        public ExternalReceiver(String name, Transmitter transmitter) {
            this.name = name;
            this.transmitter = transmitter;
        }

        Iterable<MidiReceiver> getRegisteredReceivers() { return List.copyOf(receivers); }

        @Override
        public void send(MidiMessage message, long timeStamp) {
            if (message instanceof ShortMessage sm) {
                var channel = sm.getChannel();
                LOGGER.atTrace().log("Received a {} command on channel {}: {}/{}, status={}",
                        MIDI_COMMANDS.getOrDefault(sm.getCommand(), Integer.toString(sm.getCommand())), channel + 1,
                        sm.getData1(), sm.getData2(),
                        MIDI_STATUSES.getOrDefault(sm.getStatus(), Integer.toString(message.getStatus())));
                for (var receiver : receivers) {
                    receiver.receive(sm);
                }
            }
        }

        /**
         * Registers the given {@code receiver} to receive incoming messages
         * 
         * @param receiver the receiver of ShortMessages
         */
        public void registerReceiver(MidiReceiver receiver) {
            if (receiver != null && !receivers.contains(receiver)) {
                this.receivers.add(receiver);
                LOGGER.atDebug().log("Registered {} to receive messages from '{}'", receiver, name);
            }
        }

        /**
         * Unregisters the given receiver from getting messages
         * 
         * @param receiver receiver to remove
         */
        public void unregisterReceiver(MidiReceiver receiver) {
            this.receivers.remove(receiver);
        }

        void closeTransmitter() {
            if (transmitter != null) {
                transmitter.close();
            }
        }

        @Override
        public void close() {
            closeTransmitter();
            receivers.clear();
        }
    }

    /**
     * A class that can register itself with an {@link ExternalReceiver} to receive
     * messages
     */
    public interface MidiReceiver {
        /**
         * @param message an incoming MIDI {@link ShortMessage}
         */
        void receive(ShortMessage message);
    }

    /**
     * @return a set of names of all available output devices
     */
    public Set<String> getAvailableOutputDevices() { return Collections.unmodifiableSet(outputDevices.keySet()); }
}