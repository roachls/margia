package org.roach.margia.view;

import java.io.IOException;
import java.util.*;

import org.roach.margia.controller.MidiController;
import org.roach.margia.model.*;
import org.roach.margia.storage.Options;

import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

/**
 * Panel for choosing musician musical options
 */
public class MusicianMusicalOptionsPanel extends VBox {
    private static final String MISMATCH_CONTROL_STYLE = "-fx-base: #ffcccc;";
    private static final String MISMATCH_EDITOR_STYLE = "-fx-control-inner-background: #ffcccc;";

    @FXML
    private Label titleLabel;
    @FXML
    private ComboBox<String> key;
    @FXML
    private Spinner<Integer> rangeLow;
    @FXML
    private Spinner<Integer> rangeHi;
    @FXML
    private CheckBox adjustOutOfRangeNotesByOctaves;
    @FXML
    private ComboBox<String> instrument;
    @FXML
    private Spinner<Integer> channel;
    @FXML
    private ComboBox<String> device;
    @FXML
    private Button addKeyButton;

    final int id;
    private final MusicianOptions options;
    private final Runnable keyRegistryListener = this::refreshKeyItems;
    private boolean refreshingDeviceItems;

    /**
     * @param options {@link MusicianOptions} to initialize the panel with
     */
    public MusicianMusicalOptionsPanel(MusicianOptions options) {
        this.id = options.getId();
        this.options = options;
        loadFxml();

        titleLabel.setText(id < 0 ? "Default musical options" : OptionsWindow.MUSICIAN + id + " musical options");

        // Set initial values
        key.setValue(options.getKeyName());
        rangeLow.getValueFactory().setValue(options.getRange().low());
        rangeHi.getValueFactory().setValue(options.getRange().high());
        adjustOutOfRangeNotesByOctaves.setSelected(options.isAdjustOutOfRangeNotesByOctaves());
        instrument.getSelectionModel().select(options.getInstrumentProgram() + 1);
        channel.getValueFactory().setValue(options.getChannel() + 1);
        device.setValue(options.getDeviceName());

        // Attach model listeners
        key.valueProperty().addListener((_, _, newVal) -> {
            if (newVal != null && (newVal.isEmpty() || Key.allKeys().containsKey(newVal))) {
                options.setKeyName(newVal);
            }
        });

        rangeLow.valueProperty().addListener((_, _, newVal) -> {
            if (newVal != null) {
                options.setRange(options.getRange().withLow(newVal));
            }
        });

        rangeHi.valueProperty().addListener((_, _, newVal) -> {
            if (newVal != null) {
                options.setRange(options.getRange().withHigh(newVal));
            }
        });

        adjustOutOfRangeNotesByOctaves.selectedProperty().addListener((_, _, selected) ->
                options.setAdjustOutOfRangeNotesByOctaves(selected));

        instrument.valueProperty().addListener((_, _, selected) -> {
            if (selected != null) {
                int program = instrument.getSelectionModel().getSelectedIndex() - 1;
                options.setInstrumentProgram(program);
                MidiController.getInstance().selectInstrument(options.getDeviceName(), options.getChannel(), program);
            }
        });

        channel.valueProperty().addListener((_, _, newVal) -> {
            if (newVal != null) {
                options.setChannel(newVal - 1);
            }
        });

        device.valueProperty().addListener((_, _, newVal) -> {
            if (!refreshingDeviceItems) {
                options.setDeviceName(newVal);
            }
        });
    }

    MusicianMusicalOptionsPanel(List<MusicianMusicalOptionsPanel> others) {
        this.id = -1; // unused
        this.options = new MusicianOptions();
        loadFxml();

        var idList = others.stream().map(p -> p.id).toList();
        var optionsList = others.stream().map(p -> p.options).toList();

        var firstKeyName = optionsList.get(0).getKeyName();
        var allKeysSame = optionsList.stream().map(MusicianOptions::getKeyName).allMatch(firstKeyName::equals);
        options.setKeyName(allKeysSame ? firstKeyName : "");

        var firstLow = optionsList.get(0).getRange().low();
        var allLowsSame = optionsList.stream().map(MusicianOptions::getRange).map(NoteRange::low)
                .allMatch(l -> firstLow == l);
        if (allLowsSame) {
            options.setRange(options.getRange().withLow(firstLow));
        }

        var firstHigh = optionsList.get(0).getRange().high();
        var allHighsSame = optionsList.stream().map(MusicianOptions::getRange).map(NoteRange::high)
                .allMatch(h -> firstHigh == h);
        if (allHighsSame) {
            options.setRange(options.getRange().withHigh(firstHigh));
        }

        var firstAdjustOutOfRangeNotesByOctaves = optionsList.get(0).isAdjustOutOfRangeNotesByOctaves();
        var allAdjustmentsSame = optionsList.stream().map(MusicianOptions::isAdjustOutOfRangeNotesByOctaves)
                .allMatch(adjust -> adjust == firstAdjustOutOfRangeNotesByOctaves);
        if (allAdjustmentsSame) {
            options.setAdjustOutOfRangeNotesByOctaves(firstAdjustOutOfRangeNotesByOctaves);
        }

        var firstInstrumentProgram = optionsList.get(0).getInstrumentProgram();
        var allInstrumentsSame = optionsList.stream().map(MusicianOptions::getInstrumentProgram)
                .allMatch(program -> program == firstInstrumentProgram);
        if (allInstrumentsSame) {
            options.setInstrumentProgram(firstInstrumentProgram);
        }

        var firstChannel = optionsList.get(0).getChannel();
        var allChannelsSame = optionsList.stream().map(MusicianOptions::getChannel).allMatch(c -> firstChannel == c);
        if (allChannelsSame) {
            options.setChannel(firstChannel);
        }

        var firstDeviceName = optionsList.get(0).getDeviceName();
        boolean allDevicesNamesSame = true;
        if (firstDeviceName != null) {
            allDevicesNamesSame = optionsList.stream().map(MusicianOptions::getDeviceName)
                    .allMatch(firstDeviceName::equals);
            options.setDeviceName(allDevicesNamesSame ? firstDeviceName : "");
        }

        titleLabel.setText(OptionsWindow.MUSICIAN + idList + " musical options");

        setMismatchHighlight(key, !allKeysSame);
        key.setValue(options.getKeyName());
        key.valueProperty().addListener((_, _, newVal) -> {
            if (newVal == null || newVal.isEmpty()) {
                return;
            }
            options.setKeyName(newVal);
            setMismatchHighlight(key, false);
            others.forEach(o -> o.key.setValue(newVal));
        });

        // Low Note Spinner
        rangeLow.getValueFactory().setValue(options.getRange().low());
        setMismatchHighlight(rangeLow, !allLowsSame);
        rangeLow.valueProperty().addListener((_, _, newVal) -> {
            if (newVal != null) {
                setMismatchHighlight(rangeLow, false);
                options.setRange(options.getRange().withLow(newVal));
                others.forEach(o -> o.rangeLow.getValueFactory().setValue(newVal));
            }
        });

        // High Note Spinner
        rangeHi.getValueFactory().setValue(options.getRange().high());
        setMismatchHighlight(rangeHi, !allHighsSame);
        rangeHi.valueProperty().addListener((_, _, newVal) -> {
            if (newVal != null) {
                setMismatchHighlight(rangeHi, false);
                options.setRange(options.getRange().withHigh(newVal));
                others.forEach(o -> o.rangeHi.getValueFactory().setValue(newVal));
            }
        });

        adjustOutOfRangeNotesByOctaves.setSelected(options.isAdjustOutOfRangeNotesByOctaves());
        setMismatchHighlight(adjustOutOfRangeNotesByOctaves, !allAdjustmentsSame);
        adjustOutOfRangeNotesByOctaves.selectedProperty().addListener((_, _, selected) -> {
            setMismatchHighlight(adjustOutOfRangeNotesByOctaves, false);
            options.setAdjustOutOfRangeNotesByOctaves(selected);
            others.forEach(o -> o.adjustOutOfRangeNotesByOctaves.setSelected(selected));
        });

        if (allInstrumentsSame) {
            instrument.getSelectionModel().select(firstInstrumentProgram + 1);
        } else {
            instrument.setPromptText("Multiple values");
        }
        setMismatchHighlight(instrument, !allInstrumentsSame);
        instrument.valueProperty().addListener((_, _, selected) -> {
            if (selected != null) {
                int program = instrument.getSelectionModel().getSelectedIndex() - 1;
                setMismatchHighlight(instrument, false);
                options.setInstrumentProgram(program);
                others.forEach(o -> o.instrument.getSelectionModel().select(program + 1));
                for (var other : others) {
                    MidiController.getInstance().selectInstrument(other.options.getDeviceName(),
                            other.options.getChannel(), program);
                }
            }
        });

        // MIDI Channel Spinner
        channel.getValueFactory().setValue(options.getChannel() + 1);
        setMismatchHighlight(channel, !allChannelsSame);
        channel.valueProperty().addListener((_, _, newVal) -> {
            if (newVal != null) {
                setMismatchHighlight(channel, false);
                options.setChannel(newVal - 1);
                others.forEach(o -> o.channel.getValueFactory().setValue(newVal));
            }
        });

        // MIDI Device ComboBox
        setMismatchHighlight(device, !allDevicesNamesSame);
        device.setValue(options.getDeviceName());
        device.valueProperty().addListener((_, _, newVal) -> {
            if (refreshingDeviceItems || newVal == null || newVal.isEmpty()) {
                return;
            }
            setMismatchHighlight(device, false);
            options.setDeviceName(newVal);
            others.forEach(o -> o.device.setValue(newVal));
        });
    }

    private static void setMismatchHighlight(Control control, boolean mismatch) {
        String controlStyle = mismatch ? MISMATCH_CONTROL_STYLE : "";
        String editorStyle = mismatch ? MISMATCH_EDITOR_STYLE : "";
        control.setStyle(controlStyle);
        if (control instanceof ComboBox<?> combo && combo.getEditor() != null) {
            combo.getEditor().setStyle(editorStyle);
        } else if (control instanceof Spinner<?> spinner && spinner.getEditor() != null) {
            spinner.getEditor().setStyle(editorStyle);
        }
    }

    private void loadFxml() {
        FXMLLoader loader = new FXMLLoader(getClass().getResource("MusicianMusicalOptionsPanel.fxml"));
        loader.setRoot(this);
        loader.setController(this);

        try {
            loader.load();
        } catch (IOException e) {
            throw new RuntimeException("Failed to load MusicianMusicalOptionsPanel.fxml", e);
        }
    }

    @FXML
    private void initialize() {
        refreshKeyItems();

        // Auto-sync when keys are added elsewhere, and auto-clean when removed from the
        // Scene
        sceneProperty().addListener((_, _, newScene) -> {
            if (newScene != null) {
                Key.addKeyRegistryListener(keyRegistryListener);
                refreshKeyItems();
            } else {
                Key.removeKeyRegistryListener(keyRegistryListener);
            }
        });
        key.getItems().add("");
        key.getItems().addAll(Key.BUILTIN_KEYS.keySet());
        instrument.getItems().add("Use device default");
        instrument.getItems().addAll(GeneralMidiInstrument.NAMES);

        refreshAvailableDevices();

        StringConverter<Integer> noteConverter = createNoteStringConverter();
        if (rangeLow.getValueFactory() instanceof SpinnerValueFactory.IntegerSpinnerValueFactory lowFactory
                && rangeHi.getValueFactory() instanceof SpinnerValueFactory.IntegerSpinnerValueFactory highFactory) {
            lowFactory.setConverter(noteConverter);
            highFactory.setConverter(noteConverter);

            // Prevent low > high and high < low directly in the UI spinners
            lowFactory.maxProperty().bind(rangeHi.valueProperty());
            highFactory.minProperty().bind(rangeLow.valueProperty());
        }
    }

    @FXML
    private void handleAddNewKey() {
        AddKeyDialog dialog = new AddKeyDialog();
        dialog.initOwner(getScene().getWindow());
        dialog.showAndWait().ifPresent(newKey -> {
            Options.getInstance().addCustomKey(CustomKeyDefinition.fromKey(newKey));
            key.setValue(newKey.getName());
        });
    }

    @FXML
    private void handleManageKeys() {
        ManageKeysDialog dialog = new ManageKeysDialog();
        dialog.initOwner(getScene().getWindow());
        dialog.showAndWait();
    }

    private void refreshKeyItems() {
        String modelKey = options.getKeyName();
        var updatedItems = new ArrayList<String>();
        updatedItems.add("");
        updatedItems.addAll(Key.allKeys().keySet());

        key.getItems().setAll(updatedItems);

        if (modelKey != null && updatedItems.contains(modelKey)) {
            key.setValue(modelKey);
        } else {
            key.setValue("");
        }
    }

    void refreshAvailableDevices() {
        String selectedDevice = options.getDeviceName();
        var availableDevices = new TreeSet<String>();
        availableDevices.add("");
        availableDevices.addAll(MidiController.getInstance().getAvailableOutputDevices());

        refreshingDeviceItems = true;
        try {
            device.getSelectionModel().clearSelection();
            device.setValue(null);
            device.getItems().setAll(availableDevices);
            device.setValue(selectedDevice);
        } finally {
            refreshingDeviceItems = false;
        }
    }

    static StringConverter<Integer> createNoteStringConverter() {
        return new StringConverter<>() {
            @Override
            public String toString(Integer noteNumber) {
                if (noteNumber == null) {
                    return "";
                }
                return noteNumber + " (" + Note.getNoteName(noteNumber) + ")";
            }

            @Override
            public Integer fromString(String text) {
                if (text == null || text.isBlank()) {
                    return null;
                }
                String trimmed = text.trim();

                int parenIndex = trimmed.indexOf('(');
                if (parenIndex > 0) {
                    trimmed = trimmed.substring(0, parenIndex).trim();
                }

                try {
                    int numeric = Integer.parseInt(trimmed);
                    if (numeric >= 0 && numeric <= 127) {
                        return numeric;
                    }
                } catch (NumberFormatException _) {
                    // Not a number; fall through to note name lookup
                }

                int byName = Note.getNoteNumber(trimmed);
                return byName == Note.REST ? null : byName;
            }
        };
    }

    @Override
    public String toString() {
        return "Music";
    }
}
