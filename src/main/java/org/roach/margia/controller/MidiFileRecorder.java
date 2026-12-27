package org.roach.margia.controller;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import org.roach.margia.model.Chord;

/** Writes recorded MIDI events directly to a Standard MIDI File. */
public final class MidiFileRecorder {
    private static final int PULSES_PER_QUARTER_NOTE = 24;
    private static final int PULSES_PER_TRANSPORT_TICK = 6;
    private static final long MAX_DELTA_TIME = 0x0fff_ffffL;

    private final Map<OutputChannel, Integer> programsByChannel = new HashMap<>();
    private final PriorityQueue<PendingEvent> pendingEvents = new PriorityQueue<>(
            Comparator.comparingLong(PendingEvent::tick).thenComparingLong(PendingEvent::order));
    private RandomAccessFile output;
    private Path path;
    private boolean recording;
    private long clockPulse;
    private long lastWrittenTick;
    private long nextEventOrder;
    private long trackLengthPosition;
    private long trackDataPosition;

    /**
     * start recording
     * 
     * @param filePath path of MIDI file
     * @param tempo    tempo to set
     * @throws IOException if there is a file error
     */
    public synchronized void start(Path filePath, int tempo) throws IOException {
        if (recording) {
            throw new IllegalStateException("A MIDI recording is already in progress");
        }
        if (tempo <= 0) {
            throw new IllegalArgumentException("Tempo must be positive");
        }
        Path parent = filePath.toAbsolutePath().getParent();
        if (parent == null || !Files.isDirectory(parent)) {
            throw new IOException("MIDI recording directory does not exist: " + parent);
        }

        var file = new RandomAccessFile(filePath.toFile(), "rw");
        try {
            file.setLength(0);
            file.writeBytes("MThd");
            file.writeInt(6);
            file.writeShort(0);
            file.writeShort(1);
            file.writeShort(PULSES_PER_QUARTER_NOTE);
            file.writeBytes("MTrk");
            long trackLengthOffset = file.getFilePointer();
            file.writeInt(0);

            output = file;
            path = filePath;
            trackLengthPosition = trackLengthOffset;
            trackDataPosition = file.getFilePointer();
            clockPulse = 0;
            lastWrittenTick = 0;
            nextEventOrder = 0;
            programsByChannel.clear();
            pendingEvents.clear();
            recording = true;
            addEvent(0, new byte[] { (byte) 0xff, 0x51, 0x03, (byte) ((60_000_000 / tempo) >>> 16),
                    (byte) ((60_000_000 / tempo) >>> 8), (byte) (60_000_000 / tempo) });
        } catch (IOException | RuntimeException exception) {
            recording = false;
            output = null;
            path = null;
            try {
                file.close();
            } catch (IOException closeException) {
                exception.addSuppressed(closeException);
            }
            throw exception;
        }
    }

    /**
     * Stop recording
     * 
     * @throws IOException if there is an error closing the file
     */
    public synchronized void stop() throws IOException {
        if (!recording) {
            return;
        }
        RandomAccessFile file = output;
        try {
            flushPendingEvents();
            long endTick = Math.max(lastWrittenTick, clockPulse);
            writeEvent(endTick, new byte[] { (byte) 0xff, 0x2f, 0x00 });
            long endPosition = file.getFilePointer();
            long trackLength = endPosition - trackDataPosition;
            if (trackLength > Integer.MAX_VALUE) {
                throw new IOException("MIDI recording exceeds the maximum supported file size");
            }
            file.seek(trackLengthPosition);
            file.writeInt((int) trackLength);
        } catch (IOException e) {
            try {
                file.close();
            } catch (IOException closeException) {
                e.addSuppressed(closeException);
            }
            throw e;
        } finally {
            recording = false;
            output = null;
        }
        file.close();
    }

    /**
     * @return {@code true} if recording is active
     */
    public synchronized boolean isRecording() { return recording; }

    /**
     * @return the recording path
     */
    public synchronized Path getPath() { return path; }

    /**
     * @return the current clock pulse number
     */
    public synchronized long getClockPulse() { return clockPulse; }

    /**
     * Advance the recording clock pulse
     * 
     * @throws IOException if there is an error writing to the file
     */
    public synchronized void advanceClockPulse() throws IOException {
        if (recording) {
            clockPulse++;
            flushEventsThrough(clockPulse);
        }
    }

    /**
     * Change the recording tempo
     * 
     * @param tempo new tempo
     * @throws IOException if there is an error writing to the file
     */
    public synchronized void recordTempoChange(int tempo) throws IOException {
        if (recording && tempo > 0) {
            int microsPerQuarter = 60_000_000 / tempo;
            addEvent(clockPulse, new byte[] { (byte) 0xff, 0x51, 0x03, (byte) (microsPerQuarter >>> 16),
                    (byte) (microsPerQuarter >>> 8), (byte) microsPerQuarter });
        }
    }

    /**
     * Record a CC to file
     * 
     * @param channel    the MIDI channel
     * @param controller the CC number
     * @param amount     the amount to record
     * @throws IOException if there is an error writing to the file
     */
    public synchronized void recordControlChange(int channel, int controller, int amount) throws IOException {
        if (recording) {
            addEvent(clockPulse, new byte[] { (byte) (0xb0 | channel), (byte) controller, (byte) amount });
        }
    }

    /**
     * Record a MIDI instrument
     * 
     * @param busName name of output bus
     * @param channel MIDI channel
     * @param program program number to set
     * @param atPulse pulse number to change program at
     * @throws IOException if there is an error writing to file
     */
    public synchronized void recordInstrument(String busName, int channel, int program, long atPulse)
            throws IOException {
        if (!recording || program < 0) {
            return;
        }
        var outputChannel = new OutputChannel(busName, channel);
        Integer previousProgram = programsByChannel.get(outputChannel);
        if (previousProgram != null && previousProgram == program) {
            return;
        }
        programsByChannel.put(outputChannel, program);
        addEvent(atPulse, new byte[] { (byte) (0xc0 | channel), (byte) program });
    }

    /**
     * Record a chord to file
     * 
     * @param busName           name of output bus
     * @param channel           MIDI channel
     * @param chord             chord to record
     * @param instrumentProgram program instrument to use
     * @param atPulse           pulse number
     * @throws IOException if there is an error writing the file
     */
    public synchronized void recordChord(String busName, int channel, Chord chord, int instrumentProgram, long atPulse)
            throws IOException {
        if (!recording) {
            return;
        }
        recordInstrument(busName, channel, instrumentProgram, atPulse);
        for (var note : chord.getNotes()) {
            addEvent(atPulse, new byte[] { (byte) (0x90 | channel), note.byteValue(), (byte) chord.getVelocity() });
            addEvent(atPulse + (long) chord.getLength() * PULSES_PER_TRANSPORT_TICK,
                    new byte[] { (byte) (0x80 | channel), note.byteValue(), 0 });
        }
    }

    private void addEvent(long atTick, byte[] message) throws IOException {
        long eventTick = Math.max(atTick, lastWrittenTick);
        pendingEvents.add(new PendingEvent(eventTick, nextEventOrder++, message));
        flushEventsThrough(clockPulse);
    }

    private void flushEventsThrough(long throughTick) throws IOException {
        while (!pendingEvents.isEmpty() && pendingEvents.peek().tick() <= throughTick) {
            var event = pendingEvents.remove();
            writeEvent(event.tick(), event.message());
        }
    }

    private void flushPendingEvents() throws IOException {
        while (!pendingEvents.isEmpty()) {
            var event = pendingEvents.remove();
            writeEvent(event.tick(), event.message());
        }
    }

    private void writeEvent(long eventTick, byte[] message) throws IOException {
        long delta = eventTick - lastWrittenTick;
        if (delta < 0 || delta > MAX_DELTA_TIME) {
            throw new IOException("MIDI event time is outside the supported range");
        }
        writeVariableLength(delta);
        output.write(message);
        lastWrittenTick = eventTick;
    }

    private void writeVariableLength(final long value) throws IOException {
        long valueLocal = value;
        int buffer = (int) (valueLocal & 0x7f);
        while ((valueLocal >>= 7) > 0) {
            buffer <<= 8;
            buffer |= (int) (valueLocal & 0x7f) | 0x80;
        }
        while (true) {
            output.writeByte(buffer);
            if ((buffer & 0x80) != 0) {
                buffer >>>= 8;
            } else {
                break;
            }
        }
    }

    private record OutputChannel(String busName, int channel) {
    }

    private record PendingEvent(long tick, long order, byte[] message) {

        @Override
        public String toString() {
            return "PendingEvent [tick=" + tick + ", order=" + order + ", message=" + Arrays.toString(message) + "]";
        }

        @Override
        public int hashCode() {
            final int prime = 31;
            int result = 1;
            result = prime * result + Arrays.hashCode(message);
            result = prime * result + Objects.hash(order, tick);
            return result;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj)
                return true;
            if (obj == null)
                return false;
            if (getClass() != obj.getClass())
                return false;
            PendingEvent other = (PendingEvent) obj;
            return Arrays.equals(message, other.message) && order == other.order && tick == other.tick;
        }
    }
}
