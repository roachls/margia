package org.roach.margia.controller.timing;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import javax.measure.Quantity;
import javax.measure.quantity.Time;
import javax.sound.midi.ShortMessage;

import org.roach.margia.controller.MidiController;
import org.roach.margia.controller.MidiController.MidiReceiver;
import org.roach.margia.controller.Transport;
import org.roach.margia.storage.Options;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javafx.application.Platform;
import tech.units.indriya.quantity.Quantities;
import tech.units.indriya.quantity.time.TimeQuantities;

/**
 * Use internal system clock as timing source
 */
public class InternalTimingSource implements TimingSource, MidiReceiver {
    private final Transport transport;
    private Future<?> clockFuture;
    private final AtomicReference<Quantity<Time>> tickLengthMicros = new AtomicReference<>();
    private final ScheduledExecutorService clockExecutor;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean active = new AtomicBoolean(true);
    private final Logger logger = LoggerFactory.getLogger(getClass());
    private final MidiReceiver tempoControllerReceiver = this::receiveTempoController;
    private String boundTempoControllerDevice;

    /**
     * @param transport the transport to control
     */
    public InternalTimingSource(Transport transport) {
        this.transport = transport;
        // Daemon thread ensures the executor won't prevent JVM shutdown
        clockExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "Internal-MIDI-Clock");
            t.setDaemon(true);
            return t;
        });

        Options.getInstance().getMusicOptions().tempoProperty().addListener((_, _, newVal) -> {
            updateTempo(newVal.intValue());
        });
        var midiOptions = Options.getInstance().getMidiOptions();
        bindToTempoControllerDevice(midiOptions.getTempoControllerDevice());
        midiOptions.tempoControllerDeviceProperty().addListener((_, _, newDevice) -> {
            bindToTempoControllerDevice(newDevice);
        });
        updateTempo(Options.getInstance().getMusicOptions().getTempo());
    }

    @Override
    public void setActive(boolean isActive) {
        this.active.set(isActive);
        if (!isActive && running.get()) {
            stop();
        }
    }

    @Override
    public synchronized void updateTempo(int tempo) {
        if (tempo <= 0) {
            return;
        }
        tickLengthMicros.set(Quantities.getQuantity(60_000_000L / (tempo * 24L), TimeQuantities.MICROSECOND));

        if (active.get() && running.get()) {
            stopClock();
            startClock();
        }
    }

    private void startClock() {
        running.set(true);
        clockFuture = clockExecutor.scheduleAtFixedRate(transport::receiveClockPulse, 0,
                tickLengthMicros.get().getValue().longValue(), TimeUnit.MICROSECONDS);
    }

    @Override
    public synchronized void start() {
        if (!active.get() || running.get()) {
            return;
        }
        logger.atTrace().setMessage("Start transport").log();
        transport.start();
        logger.atTrace().setMessage("Start clock").log();
        startClock();
    }

    private void stopClock() {
        if (clockFuture != null) {
            clockFuture.cancel(false);
            clockFuture = null;
        }
    }

    @Override
    public synchronized void stop() {
        if (!running.get()) {
            return;
        }
        logger.atTrace().setMessage("Stop transport").log();
        transport.stop();
        logger.atTrace().setMessage("Stop clock").log();
        stopClock();
        running.set(false);
    }

    @Override
    public boolean isRunning() { return running.get(); }

    private synchronized void bindToTempoControllerDevice(String deviceName) {
        var midiController = MidiController.getInstance();
        if (boundTempoControllerDevice != null) {
            var oldReceiver = midiController.getExternalReceiver(boundTempoControllerDevice);
            if (oldReceiver != null) {
                oldReceiver.unregisterReceiver(tempoControllerReceiver);
            }
        }

        boundTempoControllerDevice = deviceName;
        if (deviceName != null && !deviceName.isBlank()) {
            var externalReceiver = midiController.getExternalReceiver(deviceName);
            if (externalReceiver != null) {
                externalReceiver.registerReceiver(tempoControllerReceiver);
            }
        }
    }

    private void receiveTempoController(ShortMessage message) {
        var midiOptions = Options.getInstance().getMidiOptions();
        if (!active.get() || !midiOptions.isUsingExternalMidi()
                || message.getCommand() != ShortMessage.CONTROL_CHANGE) {
            return;
        }

        int controller = midiOptions.getTempoController();
        if (controller == 0 || message.getData1() != controller) {
            return;
        }

        var musicOptions = Options.getInstance().getMusicOptions();
        var min = musicOptions.getTempoMinimum();
        var max = musicOptions.getTempoMaximum();
        var newTempo = (int) Math.round(message.getData2() / 127d * (max - min) + min);
        Platform.runLater(() -> musicOptions.setTempo(newTempo));
    }

    @Override
    public void receive(ShortMessage message) {
        // Ignore MIDI transport/tempo controls if external clock is currently active
        if (!active.get() || !Options.getInstance().getMidiOptions().isUsingExternalMidi()) {
            return;
        }

        // System Real-Time messages use getStatus()
        switch (message.getStatus()) {
        case ShortMessage.START, ShortMessage.CONTINUE -> {
            Platform.runLater(this::start);
            return;
        }
        case ShortMessage.STOP -> {
            Platform.runLater(this::stop);
            return;
        }
        default -> {
            /* do nothing */}
        }

        // Channel messages use getCommand()
        if (message.getCommand() == ShortMessage.CONTROL_CHANGE) {
            int cc = message.getData1();
            int val = message.getData2();

            if (cc == 117 && val == 0) {
                Platform.runLater(this::start);
            } else if (cc == 116 && val == 0) {
                Platform.runLater(this::stop);
            } else if (cc == 114 && val == 0) {
                Platform.runLater(() -> {
                    stop();
                    transport.reset();
                });
            }
        }
    }

    @Override
    public String toString() {
        return "InternalTimingSource";
    }
}
