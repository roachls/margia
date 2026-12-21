package org.roach.margia.storage;

import java.io.*;
import java.nio.file.Path;
import java.util.*;
import java.util.prefs.BackingStoreException;

import org.roach.margia.controller.MidiController;
import org.roach.margia.controller.Musician;
import org.roach.margia.model.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;

/**
 * Singleton instance where all options are stored
 */
@SuppressWarnings({ "java:S3008", "java:S6548" })
public class Options {
    private static final String SAVE_DIR_PROPERTY = "saveDir";
    private static final Logger LOGGER = LoggerFactory.getLogger(Options.class);

    /**
     * Property fired to notify listeners that something has changed
     */
    public static final String DIRTY_PROPERTY = "dirty";
    private final BooleanProperty dirty = new SimpleBooleanProperty();
    private Path saveDir;
    private Path filename;
    private static Options INSTANCE;
    private final StoredOptions storedOptions;

    private Options() {
        this.storedOptions = new StoredOptions();
        this.saveDir = Path.of(Persistence.getInstance().getString(SAVE_DIR_PROPERTY, System.getProperty("user.home")));
    }

    /**
     * @return the single instance of {@link Options}
     */
    public static Options getInstance() {
        if (INSTANCE == null)
            INSTANCE = new Options();
        return INSTANCE;
    }

    /**
     * Store current options to output stream
     * 
     * @param os output stream to write to
     * @throws IOException if there is an error writing to a file
     */
    public void store(OutputStream os) throws IOException {
        ObjectMapper mapper = new ObjectMapper(new YAMLFactory());
        mapper.registerModule(new JavaFXMapperModule());

        mapper.writeValue(os, storedOptions);
        this.dirty.set(false);
    }

    /**
     * Reset stored options and musicians to a clean default configuration.
     */
    public void resetToDefaults() {
        storedOptions.copyFrom(new StoredOptions());
        syncCustomKeysToRegistry();
        restoreMusicians();
        MusicianOptions.ID_GENERATOR.set(0);
        filename = null;
        dirty.set(false);
        MidiController.getInstance().scanForMidiOutputDevices();
        MidiController.getInstance().scanForMidiInputDevices();
    }

    /**
     * Read options from input stream
     * 
     * @param is input stream to read from
     * @throws IOException if there is an error reading from the stream
     */
    public void load(InputStream is) throws IOException {
        ObjectMapper mapper = new ObjectMapper(new YAMLFactory());
        mapper.registerModule(new JavaFXMapperModule());

        StoredOptions loadedOpts;
        try {
            loadedOpts = mapper.readValue(is, StoredOptions.class);
        } catch (MismatchedInputException e) {
            LOGGER.atError().setCause(e).log("Parameter file was empty or malformed");
            return;
        }
        if (loadedOpts != null) {
            this.storedOptions.copyFrom(loadedOpts);
            syncCustomKeysToRegistry();
        }
        MidiController.getInstance().scanForMidiOutputDevices();
        MidiController.getInstance().scanForMidiInputDevices();
        restoreMusicians();

        MusicianList.getInstance().getMusicians().keySet().stream().max(Integer::compare)
                .ifPresent(maxId -> MusicianOptions.ID_GENERATOR.set(maxId + 1));
        this.dirty.set(false);
    }

    /**
     * @return true if any property has changed since the last save/load
     */
    public boolean isDirty() { return dirty.get(); }

    /**
     * Mark options as dirty indicating that they haven't been saved to file
     */
    public void setDirty() {
        this.dirty.set(true);
    }

    /**
     * @return the dirty property
     */
    public BooleanProperty dirtyProperty() {
        return this.dirty;
    }

    /**
     * @return the current save directory
     */
    public Path getSaveDir() { return saveDir; }

    /**
     * @param saveDir save directory
     * @throws BackingStoreException if there is an error saving the directory to
     *                               preferences
     */
    public void setSaveDir(Path saveDir) throws BackingStoreException {
        this.saveDir = saveDir;
        Persistence.getInstance().saveProperty(SAVE_DIR_PROPERTY, Options.getInstance().getSaveDir().toString());
    }

    /**
     * @return the current filename
     */
    public Path getFilename() { return filename; }

    /**
     * @param filename the current filename
     */
    public void setFilename(Path filename) { this.filename = filename; }

    /**
     * Initialize the list of musicians
     */
    private void restoreMusicians() {
        MusicianList.getInstance().restoreFromStorage(storedOptions.getMusicians());
    }

    /**
     * @return all music-related properties
     */
    public MusicOptions getMusicOptions() { return storedOptions.getMusicOptions(); }

    /**
     * @return all MIDI-related properties
     */
    public MidiOptions getMidiOptions() { return storedOptions.getMidiOptions(); }

    /**
     * @return all UI-related properties
     */
    public UiOptions getUiOptions() { return storedOptions.getUiOptions(); }

    /**
     * @return a map of all {@link Musician}-related properties, indexed by musician
     *         ID
     */
    public Map<Integer, MusicianOptions> getMusicians() { return storedOptions.getMusicians(); }

    /**
     * @return random seed
     */
    public long getRandomSeed() { return storedOptions.getRandomSeed(); }

    /**
     * @param randomSeed the random seed to set
     */
    public void setRandomSeed(long randomSeed) {
        storedOptions.setRandomSeed(randomSeed);
    }

    /**
     * @return the default options that will be applied to any new Musician
     */
    public MusicianOptions getDefaultMusicianOptions() { return storedOptions.getDefaultMusicianOptions(); }

    /**
     * @return the default options that will be applied to any new MusicianComponent
     */
    public MusicianComponentOptions getDefaultMusicianComponentOptions() {
        return storedOptions.getDefaultMusicianComponentOptions();
    }

    /**
     * @return the list of user-defined custom keys
     */
    public List<CustomKeyDefinition> getCustomKeys() { return storedOptions.getCustomKeys(); }

    /**
     * Add or replace a custom key definition, register it in {@link Key}, and mark
     * options dirty
     * 
     * @param def custom key definition
     */
    public void addCustomKey(CustomKeyDefinition def) {
        var list = storedOptions.getCustomKeys();
        list.removeIf(existing -> existing.name().equals(def.name()));
        list.add(def);
        Key.registerCustomKey(def.toKey());
        setDirty();
    }

    /**
     * Update an existing custom key (including renames) and propagate the name
     * change to any musicians currently assigned to it.
     * 
     * @param oldName    old name of {@link Key}
     * @param updatedDef updated definition of key
     */
    public void updateCustomKey(String oldName, CustomKeyDefinition updatedDef) {
        var list = storedOptions.getCustomKeys();
        list.removeIf(existing -> existing.name().equals(oldName) || existing.name().equals(updatedDef.name()));
        list.add(updatedDef);

        if (!oldName.equals(updatedDef.name())) {
            Key.unregisterCustomKey(oldName);
            replaceKeyReferences(oldName, updatedDef.name());
        }
        Key.registerCustomKey(updatedDef.toKey());
        setDirty();
    }

    /**
     * Remove a custom key by name and clear references on any musicians assigned to
     * it.
     * 
     * @param keyName name of the {@link Key} to remove
     */
    public void removeCustomKey(String keyName) {
        boolean removed = storedOptions.getCustomKeys().removeIf(existing -> existing.name().equals(keyName));
        if (removed) {
            replaceKeyReferences(keyName, "");
            Key.unregisterCustomKey(keyName);
            setDirty();
        }
    }

    private void replaceKeyReferences(String oldKeyName, String newKeyName) {
        if (oldKeyName.equals(storedOptions.getDefaultMusicianOptions().getKeyName())) {
            storedOptions.getDefaultMusicianOptions().setKeyName(newKeyName);
        }
        for (MusicianOptions mOpts : storedOptions.getMusicians().values()) {
            if (oldKeyName.equals(mOpts.getKeyName())) {
                mOpts.setKeyName(newKeyName);
            }
        }
    }

    /**
     * Synchronize all persisted custom keys into {@link Key#CUSTOM_KEYS}
     */
    public void syncCustomKeysToRegistry() {
        Key.CUSTOM_KEYS.clear();
        for (CustomKeyDefinition def : storedOptions.getCustomKeys()) {
            Key.registerCustomKey(def.toKey());
        }
        // Notify any open panels even if customKeys was cleared/reloaded
        List.copyOf(Key.KEY_REGISTRY_LISTENERS).forEach(Runnable::run);
    }

}
