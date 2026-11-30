package org.roach.margia.view;

import java.io.IOException;

import org.roach.margia.controller.MidiController;
import org.roach.margia.storage.Options;

import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;

/**
 * The panel for choosing MIDI options
 */
public class MidiPanel extends VBox {

    @FXML
    CheckBox external;
    @FXML
    CheckBox useExternalTiming;
    @FXML
    ComboBox<String> externalTimingDevice;
    @FXML
    CheckBox sendMidiTimecode;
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
    private Label panControllerLabel;
    @FXML
    private Label verticalPanControllerLabel;
    @FXML
    private Label depthControllerLabel;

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

        // Populate available MIDI input devices for external clock selection
        externalTimingDevice.getItems().setAll(MidiController.getInstance().getInputDeviceNames());

        // Initialize all controls from saved options
        external.selectedProperty().bindBidirectional(midiOpts.usingExternalMidiProperty());
        useExternalTiming.selectedProperty().bindBidirectional(midiOpts.usingExternalTimingProperty());
        externalTimingDevice.valueProperty().bindBidirectional(midiOpts.externalTimingDeviceProperty());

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
        sendMidiTimecode.selectedProperty().addListener((_, _, newVal) -> midiOpts.setSendingMidiTimecode(newVal));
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
        var panDisabled = externalNotSelected.or(sendPanMessage.selectedProperty().not());
        var verticalPanDisabled = externalNotSelected.or(sendVerticalPanMessage.selectedProperty().not());
        var depthPropertiesDisabled = externalNotSelected.or(sendDepthMessage.selectedProperty().not());

        useExternalTiming.disableProperty().bind(externalNotSelected);
        externalTimingDevice.disableProperty().bind(externalTimingDisabled);
        if (externalTimingDeviceLabel != null) {
            externalTimingDeviceLabel.disableProperty().bind(externalTimingDisabled);
        }

        // Prevent sending MIDI clock out while slaved to an external MIDI clock
        sendMidiTimecode.disableProperty().bind(externalNotSelected.or(useExternalTiming.selectedProperty()));
        sendPanMessage.disableProperty().bind(externalNotSelected);
        sendVerticalPanMessage.disableProperty().bind(externalNotSelected);
        sendDepthMessage.disableProperty().bind(externalNotSelected);

        panController.disableProperty().bind(panDisabled);
        panControllerLabel.disableProperty().bind(panDisabled);
        panWithRelativeLocations.disableProperty().bind(panDisabled);

        verticalPanController.disableProperty().bind(verticalPanDisabled);
        verticalPanControllerLabel.disableProperty().bind(verticalPanDisabled);
        verticalPanWithRelativeLocations.disableProperty().bind(verticalPanDisabled);

        depthController.disableProperty().bind(depthPropertiesDisabled);
        depthControllerLabel.disableProperty().bind(depthPropertiesDisabled);
        depthWithRelativeLocations.disableProperty().bind(depthPropertiesDisabled);
    }

    @Override
    public String toString() {
        return "MIDI";
    }
}
