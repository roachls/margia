package org.roach.margia.model;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import org.roach.margia.controller.Musician;
import org.roach.margia.storage.Options;
import org.roach.margia.util.RangeCheck;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;

/**
 * Options for a specific {@link Musician}
 * 
 * Note to implementers: this class is persisted directly to YAML. Do not add
 * new getters/setters that you don't wanted persisted. If you must add a field
 * that won't be persisted, use non-JavaBean getters/setters for it, i.e., if
 * the field is called {@code foo}, use {@code foo()} for a getter and
 * {@code foo(Foo f)} for a setter.
 */
public class MusicianOptions {
    private String deviceName;
    private int channel;
    private final List<Integer> peerIds = new ArrayList<>();
    private final BooleanProperty muted = new SimpleBooleanProperty(false);
    private boolean listening = true;
    private int id;
    private RuleOptions ruleOptions = new RuleOptions();
    private String keyName = Key.Chromatic.getName();
    private NoteRange range = new NoteRange(48, 92);
    private boolean adjustOutOfRangeNotesByOctaves = true;
    private int instrumentProgram = -1;
    /**
     * property for storing the peer IDs
     */
    public static final String PEER_IDS_PROPERTY = "peerIds";
    /**
     * {@link AtomicInteger} that is used to generate the ID of the next musician
     */
    public static final AtomicInteger ID_GENERATOR = new AtomicInteger(0);

    /**
     * @return the device name
     */
    public String getDeviceName() { return deviceName; }

    /**
     * @param deviceName the name of the device that the musician should send on
     */
    public void setDeviceName(String deviceName) {
        if (deviceName == null)
            return;
        var oldDeviceName = this.deviceName;
        this.deviceName = deviceName;
        if (oldDeviceName != null && !oldDeviceName.equals(this.deviceName)) {
            Options.getInstance().setDirty();
        }
    }

    /**
     * @return the MIDI channel. Note: very confusingly, the MIDI standard uses
     *         channels 1-16, but Java stores it as 0-based. The channel here is
     *         always 0-based (0-15), but we always display the value +1 to make it
     *         look like the MIDI standard and be less confusing when looking at
     *         DAWs that use the 1-based standard.
     */
    public int getChannel() { return channel; }

    /**
     * @param channel the channel to set. Note: very confusingly, the MIDI standard
     *                uses channels 1-16, but Java stores it as 0-based. The channel
     *                here is always 0-based (0-15), but we always display the value
     *                +1 to make it look like the MIDI standard and be less
     *                confusing when looking at DAWs that use the 1-based standard.
     */
    public void setChannel(int channel) {
        var oldChannel = this.channel;
        this.channel = RangeCheck.check("MIDI channel", channel, 0, 15);
        if (oldChannel != this.channel)
            Options.getInstance().setDirty();
    }

    /**
     * @return the peerIds
     */
    public List<Integer> getPeerIds() { return peerIds; }

    /**
     * @return the muted
     */
    public boolean isMuted() { return muted.get(); }

    /**
     * @param muted the muted to set
     */
    public void setMuted(boolean muted) {
        var oldMuted = this.muted.get();
        this.muted.set(muted);
        if (oldMuted != muted)
            Options.getInstance().setDirty();
    }

    /**
     * @return the JavaFX muted property
     */
    public BooleanProperty mutedProperty() {
        return this.muted;
    }

    /**
     * @return the listening
     */
    public boolean isListening() { return listening; }

    /**
     * @param listening the listening to set
     */
    public void setListening(boolean listening) {
        var oldListening = this.listening;
        this.listening = listening;
        if (oldListening != this.listening)
            Options.getInstance().setDirty();
    }

    /**
     * @return the id
     */
    public int getId() { return id; }

    /**
     * @param id the id to set
     */
    public void setId(int id) { this.id = id; }

    /**
     * @return the ruleOptions
     */
    public RuleOptions getRuleOptions() { return ruleOptions; }

    /**
     * @return the keyName
     */
    public String getKeyName() { return keyName; }

    /**
     * @param keyName the keyName to set
     */
    public void setKeyName(String keyName) {
        var oldKeyName = this.keyName;
        this.keyName = keyName;
        if (oldKeyName != null && !oldKeyName.equals(this.keyName))
            Options.getInstance().setDirty();
    }

    /**
     * @return the range
     */
    public NoteRange getRange() { return range; }

    /**
     * @param range the range to set
     */
    public void setRange(NoteRange range) {
        var oldRange = this.range;
        this.range = range;
        if (!oldRange.equals(this.range))
            Options.getInstance().setDirty();
    }

    /**
     * @return whether out-of-range notes are adjusted by octaves to fit the range
     */
    public boolean isAdjustOutOfRangeNotesByOctaves() { return adjustOutOfRangeNotesByOctaves; }

    /**
     * @param adjust whether out-of-range notes should be adjusted by octaves to fit
     *               the range
     */
    public void setAdjustOutOfRangeNotesByOctaves(boolean adjust) {
        if (adjustOutOfRangeNotesByOctaves != adjust) {
            adjustOutOfRangeNotesByOctaves = adjust;
            Options.getInstance().setDirty();
        }
    }

    /**
     * @return the General MIDI program number, or {@code -1} to use the device's
     *         default
     */
    public int getInstrumentProgram() { return instrumentProgram; }

    /**
     * @param instrumentProgram General MIDI program number (0-127), or {@code -1}
     *                          for the device default
     */
    public void setInstrumentProgram(int instrumentProgram) {
        if (instrumentProgram < -1 || instrumentProgram > 127) {
            throw new IllegalArgumentException("Instrument program must be -1 or between 0 and 127");
        }
        if (this.instrumentProgram != instrumentProgram) {
            this.instrumentProgram = instrumentProgram;
            Options.getInstance().setDirty();
        }
    }

    @Override
    public String toString() {
        return "MusicianOptions [id=" + id + ", deviceName=" + deviceName + ", channel=" + channel + ", peerIds="
                + peerIds + ", muted=" + muted + ", listening=" + listening + ", ruleOptions=" + ruleOptions
                + ", keyName=" + keyName + ", range=" + range + ", adjustOutOfRangeNotesByOctaves="
                + adjustOutOfRangeNotesByOctaves + ", instrumentProgram=" + instrumentProgram + "]";
    }

    /**
     * Make a copy of these options but with a different ID. PeerIds are
     * intentionally not copied.
     * 
     * @param newId The ID of the copy
     * @return a new {@link MusicianOptions} instance that is a copy of this one,
     *         <i>except</i> that the ID will be the given ID
     */
    public MusicianOptions copy(int newId) {
        var copy = new MusicianOptions();
        copy.channel = channel;
        copy.setMuted(muted.get());
        copy.listening = listening;
        copy.ruleOptions = ruleOptions.copy();
        copy.keyName = keyName;
        copy.range = range.copy();
        copy.adjustOutOfRangeNotesByOctaves = adjustOutOfRangeNotesByOctaves;
        copy.instrumentProgram = instrumentProgram;
        copy.id = newId;
        copy.deviceName = deviceName;
        return copy;
    }

    /**
     * copies the settings (except ID and peerIds) of this {@link MusicianOptions}
     * into {@code target}
     * 
     * @param target target options
     */
    public void copyInto(MusicianOptions target) {
        target.setChannel(this.channel);
        target.setKeyName(this.keyName);
        target.setListening(this.listening);
        target.setMuted(this.muted.get());
        target.setRange(this.range.copy());
        target.setAdjustOutOfRangeNotesByOctaves(this.adjustOutOfRangeNotesByOctaves);
        target.setInstrumentProgram(this.instrumentProgram);
        target.setDeviceName(this.deviceName);
        this.ruleOptions.copyInto(target.ruleOptions);
        Options.getInstance().setDirty();
    }

    @Override
    public int hashCode() {
        return Objects.hash(deviceName, channel, id, keyName, listening, muted, peerIds, range,
                adjustOutOfRangeNotesByOctaves, instrumentProgram, ruleOptions);
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj)
            return true;
        if (obj == null)
            return false;
        if (getClass() != obj.getClass())
            return false;
        MusicianOptions other = (MusicianOptions) obj;
        return Objects.equals(deviceName, other.deviceName) && channel == other.channel && id == other.id
                && Objects.equals(keyName, other.keyName) && listening == other.listening && muted == other.muted
                && Objects.equals(peerIds, other.peerIds) && Objects.equals(range, other.range)
                && adjustOutOfRangeNotesByOctaves == other.adjustOutOfRangeNotesByOctaves
                && instrumentProgram == other.instrumentProgram && Objects.equals(ruleOptions, other.ruleOptions);
    }

    /**
     * Toggle whether the musician is muted
     */
    public void toggleMute() {
        setMuted(!isMuted());
    }

}