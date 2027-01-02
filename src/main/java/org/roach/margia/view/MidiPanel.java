package org.roach.margia.view;

import java.io.IOException;
import java.util.Set;

import javax.sound.midi.ShortMessage;

import org.controlsfx.control.CheckComboBox;
import org.roach.margia.controller.MidiController;
import org.roach.margia.controller.MidiController.MidiReceiver;
import org.roach.margia.storage.Options;

import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;

/**
 * The panel for choosing MIDI options
 */
public class MidiPanel extends VBox implements MidiReceiver {

    @FXML
    CheckBox external;
    @FXML
    CheckBox useExternalTiming;
    @FXML
    ComboBox<String> externalTimingDevice;
    @FXML
    ComboBox<String> tempoControllerDevice;
    @FXML
    Spinner<Integer> tempoController;
    @FXML
    Button learnTempoController;
    @FXML
    Spinner<Integer> tempoMinimum;
    @FXML
    Spinner<Integer> tempoMaximum;
    @FXML
    CheckBox sendMidiTimecode;
    @FXML
    Label timingOutputDevicesLabel;
    @FXML
    CheckComboBox<String> timingOutputDevices;
    @FXML
    CheckBox sendPanMessage;
    @FXML
    Spinner<Integer> panController;
    @FXML
    CheckBox panWithRelativeLocations;
    @FXML
    CheckBox sendVerticalPanMessage;
    @FXML
    Spinner<Integer> verticalPanController;
    @FXML
    CheckBox verticalPanWithRelativeLocations;
    @FXML
    CheckBox sendDepthMessage;
    @FXML
    Spinner<Integer> depthController;
    @FXML
    CheckBox depthWithRelativeLocations;

    @FXML
    private Label externalTimingDeviceLabel;
    @FXML
    private Label tempoControllerDeviceLabel;
    @FXML
    private Label tempoControllerLabel;
    @FXML
    private Label tempoMinimumLabel;
    @FXML
    private Label tempoMaximumLabel;
    @FXML
    private Label panControllerLabel;
    @FXML
    private Label verticalPanControllerLabel;
    @FXML
    private Label depthControllerLabel;
    private volatile boolean learningTempoController;
    private MidiController.ExternalReceiver learningReceiver;

    /**
     * Constructor
     */
    public MidiPanel() {
        FXMLLoader loader = new FXMLLoader(getClass().getResource("MidiPanel.fxml"));
        loader.setRoot(this);
        loader.setController(this);

        try {
            loader.load();
        } catch (IOException e) {
            throw new RuntimeException("Failed to load MidiPanel.fxml", e);
        }
    }

    @FXML
    private void initialize() {
        var midiOpts = Options.getInstance().getMidiOptions();

        // Populate available MIDI input devices for external clock and tempo control
        var inputDeviceNames = MidiController.getInstance().getInputDeviceNames();
        externalTimingDevice.getItems().setAll(inputDeviceNames);
        tempoControllerDevice.getItems().setAll(inputDeviceNames);
        refreshAvailableOutputDevices();

        // Initialize all controls from saved options
        external.selectedProperty().bindBidirectional(midiOpts.usingExternalMidiProperty());
        useExternalTiming.selectedProperty().bindBidirectional(midiOpts.usingExternalTimingProperty());
        externalTimingDevice.valueProperty().bindBidirectional(midiOpts.externalTimingDeviceProperty());
        tempoControllerDevice.valueProperty().bindBidirectional(midiOpts.tempoControllerDeviceProperty());
        tempoController.getValueFactory().setValue(midiOpts.getTempoController());
        tempoController.valueProperty().addListener((_, _, newVal) -> {
            if (newVal != null) {
                midiOpts.setTempoController(newVal);
            }
        });
        var musicOpts = Options.getInstance().getMusicOptions();
        tempoMinimum.getValueFactory().setValue(musicOpts.getTempoMinimum());
        tempoMaximum.getValueFactory().setValue(musicOpts.getTempoMaximum());
        tempoMinimum.valueProperty().addListener((_, _, newVal) -> {
            if (newVal != null) {
                musicOpts.setTempoMinimum(newVal);
            }
        });
        tempoMaximum.valueProperty().addListener((_, _, newVal) -> {
            if (newVal != null) {
                musicOpts.setTempoMaximum(newVal);
            }
        });
        tempoControllerDevice.valueProperty().addListener((_, _, _) -> stopLearningTempoController());
        external.selectedProperty().addListener((_, _, selected) -> {
            if (selected != null && !selected.booleanValue()) {
                stopLearningTempoController();
                sendMidiTimecode.setSelected(false);
            }
        });
        learnTempoController.setOnAction(_ -> toggleTempoControllerLearning());

        sendMidiTimecode.setSelected(midiOpts.isSendingMidiTimecode());
        sendPanMessage.setSelected(midiOpts.isSendPanMessage());
        panController.getValueFactory().setValue(midiOpts.getPanController());
        panWithRelativeLocations.setSelected(midiOpts.isPanWithRelativeLocations());

        sendVerticalPanMessage.setSelected(midiOpts.isSendVerticalPanMessage());
        verticalPanController.getValueFactory().setValue(midiOpts.getVerticalPanController());
        verticalPanWithRelativeLocations.setSelected(midiOpts.isVerticalPanWithRelativeLocations());

        sendDepthMessage.setSelected(midiOpts.isSendDepthMessage());
        depthController.getValueFactory().setValue(midiOpts.getDepthController());
        depthWithRelativeLocations.setSelected(midiOpts.isDepthWithRelativeLocations());

        // Listeners for non-property fields
        sendMidiTimecode.selectedProperty().addListener((_, _, newVal) -> {
            midiOpts.setSendingMidiTimecode(newVal);
            if (newVal != null && newVal.booleanValue()) {
                useExternalTiming.setSelected(false);
            }
        });
        useExternalTiming.selectedProperty().addListener((_, _, selected) -> {
            if (selected != null && selected.booleanValue()) {
                sendMidiTimecode.setSelected(false);
            }
        });
        timingOutputDevices.getCheckModel().getCheckedItems().addListener(
                (ListChangeListener<String>) _ -> updateTimingOutputDevices());
        sendPanMessage.selectedProperty().addListener((_, _, newVal) -> midiOpts.setSendPanMessage(newVal));
        panController.valueProperty().addListener((_, _, newVal) -> {
            if (newVal != null) {
                midiOpts.setPanController(newVal);
            }
        });
        panWithRelativeLocations.selectedProperty()
                .addListener((_, _, newVal) -> midiOpts.setPanWithRelativeLocations(newVal));

        sendVerticalPanMessage.selectedProperty()
                .addListener((_, _, newVal) -> midiOpts.setSendVerticalPanMessage(newVal));
        verticalPanController.valueProperty().addListener((_, _, newVal) -> {
            if (newVal != null) {
                midiOpts.setVerticalPanController(newVal);
            }
        });
        verticalPanWithRelativeLocations.selectedProperty()
                .addListener((_, _, newVal) -> midiOpts.setVerticalPanWithRelativeLocations(newVal));

        sendDepthMessage.selectedProperty().addListener((_, _, newVal) -> midiOpts.setSendDepthMessage(newVal));
        depthController.valueProperty().addListener((_, _, newVal) -> {
            if (newVal != null) {
                midiOpts.setDepthController(newVal);
            }
        });
        depthWithRelativeLocations.selectedProperty()
                .addListener((_, _, newVal) -> midiOpts.setDepthWithRelativeLocations(newVal));

        // Declarative Disable Bindings
        var externalNotSelected = external.selectedProperty().not();
        var externalTimingDisabled = externalNotSelected.or(useExternalTiming.selectedProperty().not());
        var panDisabled = sendPanMessage.selectedProperty().not();
        var verticalPanDisabled = externalNotSelected.or(sendVerticalPanMessage.selectedProperty().not());
        var depthPropertiesDisabled = externalNotSelected.or(sendDepthMessage.selectedProperty().not());

        externalTimingDevice.disableProperty().bind(externalTimingDisabled);
        tempoControllerDevice.disableProperty().bind(externalNotSelected);
        tempoControllerDeviceLabel.disableProperty().bind(externalNotSelected);
        tempoController.disableProperty().bind(externalNotSelected);
        tempoControllerLabel.disableProperty().bind(externalNotSelected);
        learnTempoController.disableProperty()
                .bind(externalNotSelected.or(tempoControllerDevice.valueProperty().isNull()));
        var tempoControllerUnmapped = javafx.beans.binding.Bindings.createBooleanBinding(
                () -> !external.isSelected() || tempoControllerDevice.getValue() == null
                        || tempoControllerDevice.getValue().isBlank() || tempoController.getValue() == null
                        || tempoController.getValue() == 0,
                external.selectedProperty(), tempoControllerDevice.valueProperty(), tempoController.valueProperty());
        tempoMinimum.disableProperty().bind(tempoControllerUnmapped);
        tempoMinimumLabel.disableProperty().bind(tempoControllerUnmapped);
        tempoMaximum.disableProperty().bind(tempoControllerUnmapped);
        tempoMaximumLabel.disableProperty().bind(tempoControllerUnmapped);
        if (externalTimingDeviceLabel != null) {
            externalTimingDeviceLabel.disableProperty().bind(externalTimingDisabled);
        }

        // Prevent sending MIDI clock out while slaved to an external MIDI clock
        sendMidiTimecode.disableProperty().bind(externalNotSelected);
        useExternalTiming.disableProperty().bind(externalNotSelected);
        timingOutputDevices.disableProperty().bind(
                externalNotSelected.or(sendMidiTimecode.selectedProperty().not()));
        timingOutputDevicesLabel.disableProperty().bind(
                externalNotSelected.or(sendMidiTimecode.selectedProperty().not()));
        sendVerticalPanMessage.disableProperty().bind(externalNotSelected);
        sendDepthMessage.disableProperty().bind(externalNotSelected);
        
        panController.disableProperty().bind(panDisabled);
        panWithRelativeLocations.disableProperty().bind(panDisabled);

        verticalPanController.disableProperty().bind(verticalPanDisabled);
        verticalPanControllerLabel.disableProperty().bind(verticalPanDisabled);
        verticalPanWithRelativeLocations.disableProperty().bind(verticalPanDisabled);

        depthController.disableProperty().bind(depthPropertiesDisabled);
        depthControllerLabel.disableProperty().bind(depthPropertiesDisabled);
        depthWithRelativeLocations.disableProperty().bind(depthPropertiesDisabled);
    }

    void refreshAvailableOutputDevices() {
        var midiOpts = Options.getInstance().getMidiOptions();
        var configuredDevices = Set.copyOf(midiOpts.getDevicesToSendTiming());
        refreshingTimingOutputDevices = true;
        try {
            timingOutputDevices.getCheckModel().clearChecks();
            timingOutputDevices.getItems().setAll(MidiController.getInstance().getAvailableOutputDevices());
            for (String deviceName : configuredDevices) {
                if (timingOutputDevices.getItems().contains(deviceName)) {
                    timingOutputDevices.getCheckModel().check(deviceName);
                }
            }
        } finally {
            refreshingTimingOutputDevices = false;
        }
    }

    private boolean refreshingTimingOutputDevices;

    private void updateTimingOutputDevices() {
        if (refreshingTimingOutputDevices) {
            return;
        }
        var selectedDevices = Set.copyOf(timingOutputDevices.getCheckModel().getCheckedItems());
        Options.getInstance().getMidiOptions().setDevicesToSendTiming(selectedDevices);
        MidiController.getInstance().prepareTimingOutputs();
    }

    void refreshAvailableInputDevices() {
        var midiOpts = Options.getInstance().getMidiOptions();
        String externalTimingDeviceName = midiOpts.getExternalTimingDevice();
        String tempoControllerDeviceName = midiOpts.getTempoControllerDevice();
        var inputDeviceNames = MidiController.getInstance().getInputDeviceNames();

        externalTimingDevice.valueProperty().unbindBidirectional(midiOpts.externalTimingDeviceProperty());
        tempoControllerDevice.valueProperty().unbindBidirectional(midiOpts.tempoControllerDeviceProperty());
        try {
            externalTimingDevice.getSelectionModel().clearSelection();
            externalTimingDevice.setValue(null);
            externalTimingDevice.getItems().setAll(inputDeviceNames);
            externalTimingDevice.setValue(externalTimingDeviceName);

            tempoControllerDevice.getSelectionModel().clearSelection();
            tempoControllerDevice.setValue(null);
            tempoControllerDevice.getItems().setAll(inputDeviceNames);
            tempoControllerDevice.setValue(tempoControllerDeviceName);
        } finally {
            externalTimingDevice.valueProperty().bindBidirectional(midiOpts.externalTimingDeviceProperty());
            tempoControllerDevice.valueProperty().bindBidirectional(midiOpts.tempoControllerDeviceProperty());
        }
    }

    private void toggleTempoControllerLearning() {
        if (learningTempoController) {
            stopLearningTempoController();
            return;
        }

        var deviceName = tempoControllerDevice.getValue();
        learningReceiver = MidiController.getInstance().getExternalReceiver(deviceName);
        if (learningReceiver == null) {
            new Alert(Alert.AlertType.WARNING, "Unable to open the selected MIDI input device.", ButtonType.OK)
                    .showAndWait();
            return;
        }

        learningTempoController = true;
        learnTempoController.setText("Listening...");
        learningReceiver.registerReceiver(this);
    }

    private void stopLearningTempoController() {
        learningTempoController = false;
        if (learningReceiver != null) {
            learningReceiver.unregisterReceiver(this);
            learningReceiver = null;
        }
        if (learnTempoController != null) {
            learnTempoController.setText("Learn");
        }
    }

    @Override
    public void receive(ShortMessage message) {
        if (learningTempoController && message.getCommand() == ShortMessage.CONTROL_CHANGE) {
            int controllerNumber = message.getData1();
            Platform.runLater(() -> {
                if (learningTempoController) {
                    tempoController.getValueFactory().setValue(controllerNumber);
                    stopLearningTempoController();
                }
            });
        }
    }

    @Override
    public String toString() {
        return "MIDI";
    }
}
