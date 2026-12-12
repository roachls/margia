package org.roach.margia.controller.timing;

import java.util.Objects;

import org.roach.margia.storage.Options;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;

/**
 * Allows the user to select between internal and external timing sources live
 */
public class SwitchableTimingSource implements TimingSource {
    private final TimingSource internalSource;
    private final TimingSource externalSource;

    private TimingSource activeSource;
    private final BooleanProperty usingExternalTiming = new SimpleBooleanProperty(false);

    /**
     * @param internalSource the internal timing source
     * @param externalSource the external timing source
     */
    public SwitchableTimingSource(TimingSource internalSource, TimingSource externalSource) {
        this.internalSource = Objects.requireNonNull(internalSource);
        this.externalSource = Objects.requireNonNull(externalSource);

        boolean startExternal = Options.getInstance().getMidiOptions().isUsingExternalTiming();
        this.activeSource = startExternal ? externalSource : internalSource;
        this.internalSource.setActive(!startExternal);
        this.externalSource.setActive(startExternal);

        this.usingExternalTiming.set(startExternal);
        this.usingExternalTiming.addListener((_, _, useExternal) -> {
            switchTo(useExternal.booleanValue() ? externalSource : internalSource);
        });
    }

    private synchronized void switchTo(TimingSource newSource) {
        if (this.activeSource == newSource) {
            return;
        }

        // 1. Stop whichever clock is currently running
        if (this.activeSource.isRunning()) {
            this.activeSource.stop();
        }

        // 2. Toggle active flags so inactive source ignores MIDI messages
        boolean useExternal = (newSource == externalSource);
        internalSource.setActive(!useExternal);
        externalSource.setActive(useExternal);

        // 3. Swap active reference
        this.activeSource = newSource;
    }

    @Override
    public synchronized void start() {
        activeSource.start();
    }

    @Override
    public synchronized void stop() {
        activeSource.stop();
    }

    @Override
    public synchronized void updateTempo(int tempo) {
        // Update both so internal is ready if switched back
        internalSource.updateTempo(tempo);
        externalSource.updateTempo(tempo);
    }

    @Override
    public synchronized boolean isRunning() { return activeSource.isRunning(); }

    // --- JavaFX Property Accessors for UI & Options Binding ---

    /**
     * @return the JavaFX external timing property
     */
    public BooleanProperty usingExternalTimingProperty() {
        return usingExternalTiming;
    }

    /**
     * @return {@code true} if using external timing, {@code false} if using internal timing
     */
    public boolean isUsingExternalTiming() { return usingExternalTiming.get(); }

    /**
     * @param useExternal {@code true} to use external timing, {@code false} to use internal timing
     */
    public void setUsingExternalTiming(boolean useExternal) {
        this.usingExternalTiming.set(useExternal);
    }
}
