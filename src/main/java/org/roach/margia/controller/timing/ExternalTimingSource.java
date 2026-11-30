package org.roach.margia.controller.timing;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.sound.midi.ShortMessage;

import org.roach.margia.controller.MidiController;
import org.roach.margia.controller.MidiController.MidiReceiver;
import org.roach.margia.controller.Transport;
import org.roach.margia.storage.Options;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javafx.application.Platform;

/**
 * A timing source that receives clock impulses from external MIDI
 */
public class ExternalTimingSource implements TimingSource, MidiReceiver {
    private final Logger logger = LoggerFactory.getLogger(getClass());
    private final Transport transport;

    private final AtomicBoolean active = new AtomicBoolean(false);
    private volatile boolean running;

    private long lastClockTime;
    private final double[] tempo = new double[24];
    private int tempoIndex;
    private int samplesCollected;
    private int lastPublishedTempo = -1;

    private String boundDeviceName;

    /**
     * @param transport the transport to wire up
     */
    public ExternalTimingSource(Transport transport) {
        this.transport = transport;

        var midiOptions = Options.getInstance().getMidiOptions();
        bindToDevice(midiOptions.getExternalTimingDevice());

        // Re-bind automatically if the user picks a different external device at
        // runtime
        midiOptions.externalTimingDeviceProperty().addListener((_, _, newDevice) -> {
            bindToDevice(newDevice);
        });
    }

    @Override
    public void setActive(boolean isActive) {
        this.active.set(isActive);
        resetClockTracking();
        if (!isActive && running) {
            stop();
        }
    }

    /**
     * @param deviceName device to bind to
     */
    public synchronized void bindToDevice(String deviceName) {
        if (boundDeviceName != null) {
            var oldReceiver = MidiController.getInstance().getExternalReceiver(boundDeviceName);
            if (oldReceiver != null) {
                // Assuming MidiReceiver registration supports removal; if not, keep a guard
                oldReceiver.unregisterReceiver(this);
            }
        }

        boundDeviceName = deviceName;
        if (deviceName == null || deviceName.isBlank()) {
            return;
        }

        logger.atInfo().setMessage("Binding external timing source to: {}").addArgument(deviceName).log();
        var externalReceiver = MidiController.getInstance().getExternalReceiver(deviceName);
        if (externalReceiver != null) {
            externalReceiver.registerReceiver(this);
        }
    }

    private void resetClockTracking() {
        lastClockTime = 0;
        tempoIndex = 0;
        samplesCollected = 0;
        lastPublishedTempo = -1;
        Arrays.fill(tempo, 0.0);
    }

    @Override
    public void start() {
        if (!running) {
            transport.start();
            running = true;
        }
    }

    @Override
    public void stop() {
        if (running) {
            transport.stop();
            running = false;
        }
    }

    @Override
    public boolean isRunning() { return running; }

    @Override
    public void receive(ShortMessage message) {
        // Ignore all incoming clock messages if internal timing is currently selected
        if (!active.get() || message.getCommand() != 240) {
            return;
        }

        switch (message.getStatus()) {
        case ShortMessage.TIMING_CLOCK -> {
            long currentTime = System.nanoTime() / 1000;

            if (lastClockTime != 0) {
                long delta = currentTime - lastClockTime;
                if (delta > 0) {
                    tempo[tempoIndex] = 2_500_000.0 / delta;
                    tempoIndex = (tempoIndex + 1) % 24;
                    if (samplesCollected < 24) {
                        samplesCollected++;
                    }

                    int avgTempo = (int) Math.round(calcTempo());
                    if (avgTempo != lastPublishedTempo && avgTempo > 0) {
                        lastPublishedTempo = avgTempo;
                        Platform.runLater(() -> Options.getInstance().getMusicOptions().setTempo(avgTempo));
                    }
                }
            }
            lastClockTime = currentTime;
            transport.receiveClockPulse();
        }
        case ShortMessage.START -> {
            resetClockTracking();
            Platform.runLater(this::start);
        }
        case ShortMessage.CONTINUE -> Platform.runLater(this::start);
        case ShortMessage.STOP -> Platform.runLater(this::stop);
        case ShortMessage.SONG_POSITION_POINTER -> Platform.runLater(() -> {
            stop();
            transport.reset();
        });
        default -> {
            // do nothing
        }
        }
    }

    private double calcTempo() {
        if (samplesCollected == 0)
            return 0;
        double sum = 0;
        for (int i = 0; i < samplesCollected; i++) {
            sum += tempo[i];
        }
        return sum / samplesCollected;
    }

    @Override
    public String toString() {
        return "External Timing Source";
    }
}
