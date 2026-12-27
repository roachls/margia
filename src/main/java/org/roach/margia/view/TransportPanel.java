package org.roach.margia.view;

import java.beans.PropertyChangeListener;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.roach.margia.controller.MidiController;
import org.roach.margia.controller.Transport;
import org.roach.margia.controller.timing.TimingSource;
import org.roach.margia.storage.Options;

import javafx.application.Platform;
import javafx.beans.binding.BooleanBinding;
import javafx.beans.property.ObjectProperty;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.*;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.stage.FileChooser;

/**
 * JavaFX UI for controlling / viewing the {@link Transport} and
 * {@link TimingSource}
 */
public class TransportPanel extends HBox implements PropertyChangeListener {
    @FXML
    private Label measure;
    @FXML
    private Label beat;
    @FXML
    private Label clockPulse;
    @FXML
    private Label tick;
    @FXML
    private Spinner<Integer> tempo;
    @FXML
    private Button startBtn;
    @FXML
    private Button rewindBtn;
    @FXML
    private ToggleButton recordBtn;
    private final TimingSource timing;
    private final Transport transport;
    private final ImageView startIcon;
    private final ImageView pauseIcon;
    private final ObjectProperty<Integer> tempoObjectProperty;

    /**
     * @param timing    the {@link TimingSource}
     * @param transport the {@link Transport}
     */
    public TransportPanel(TimingSource timing, Transport transport) {
        this.timing = timing;
        this.transport = transport;

        FXMLLoader fxmlLoader = new FXMLLoader(getClass().getResource("TransportPanel.fxml"));
        fxmlLoader.setRoot(this);
        fxmlLoader.setController(this);

        try {
            fxmlLoader.load();
        } catch (IOException exception) {
            throw new RuntimeException("Failed to load TransportPanel.fxml", exception);
        }

        this.transport.addPropertyListener(this);

        tempo.getValueFactory().setValue(Options.getInstance().getMusicOptions().getTempo());
        tempoObjectProperty = Options.getInstance().getMusicOptions().tempoProperty().asObject();
        tempo.getValueFactory().valueProperty().bindBidirectional(tempoObjectProperty);

        startIcon = Icons.getButtonIcon(Icons.START);
        pauseIcon = Icons.getButtonIcon(Icons.PAUSE);
        startBtn.setGraphic(timing.isRunning() ? pauseIcon : startIcon);
        rewindBtn.setGraphic(Icons.getButtonIcon(Icons.REWIND));
        var midiController = MidiController.getInstance();
        recordBtn.setSelected(midiController.isRecordingRequested());
        recordBtn.setText(recordingButtonText(midiController));

        BooleanBinding externalTiming = Options.getInstance().getMidiOptions().usingExternalTimingProperty()
                .and(Options.getInstance().getMidiOptions().usingExternalMidiProperty());

        startBtn.disableProperty().bind(externalTiming);
        rewindBtn.disableProperty().bind(externalTiming);
        tempo.disableProperty().bind(externalTiming);

        // Keep button icon in sync if switching clocks stops the transport
        externalTiming.addListener((_, _, _) -> startBtn.setGraphic(timing.isRunning() ? pauseIcon : startIcon));
    }

    void stopTiming() {
        timing.stop();
        startBtn.setGraphic(startIcon);
    }

    @FXML
    void toggleStartStop() {
        if (timing.isRunning()) {
            timing.stop();
            startBtn.setGraphic(startIcon);
        } else {
            timing.start();
            startBtn.setGraphic(pauseIcon);
        }
    }

    @FXML
    private void handleRewind() {
        timing.stop();
        transport.reset();
        startBtn.setGraphic(startIcon);
    }

    @FXML
    private void toggleRecording() {
        var midiController = MidiController.getInstance();
        if (recordBtn.isSelected()) {
            Path target = chooseRecordingTarget(midiController);
            if (target == null) {
                recordBtn.setSelected(false);
                return;
            }
            try {
                transport.startRecording(target);
                recordBtn.setText(recordingButtonText(midiController));
            } catch (IOException | IllegalArgumentException exception) {
                recordBtn.setSelected(false);
                showRecordingError("Unable to start MIDI recording", exception);
            }
        } else {
            try {
                midiController.stopRecording();
            } catch (IOException exception) {
                showRecordingError("Unable to finalize MIDI recording", exception);
            } finally {
                recordBtn.setText("Record");
            }
        }
    }

    private Path chooseRecordingTarget(MidiController midiController) {
        Path target = midiController.getRecordingPath();
        if (target == null) {
            target = midiController.getDefaultRecordingPath();
        }
        if (target == null) {
            target = chooseRecordingPath("Select MIDI recording file", null);
            if (target == null) {
                return null;
            }
            midiController.setRecordingPath(target);
        }

        if (Files.exists(target) && !Files.isRegularFile(target)) {
            showRecordingError("Invalid MIDI recording file", "The selected path is not a regular file.");
            return null;
        }
        while (Files.exists(target)) {
            var overwrite = new ButtonType("Overwrite");
            var changeName = new ButtonType("Change Name");
            var cancel = ButtonType.CANCEL;
            var alert = new Alert(Alert.AlertType.CONFIRMATION,
                    "The file already exists:\n" + target, overwrite, changeName, cancel);
            alert.initOwner(getScene().getWindow());
            alert.setTitle("MIDI Recording File Exists");
            alert.setHeaderText("Choose whether to overwrite or use a different name.");
            var choice = alert.showAndWait().orElse(cancel);
            if (choice == overwrite) {
                return target;
            }
            if (choice != changeName) {
                return null;
            }
            target = chooseRecordingPath("Choose a different MIDI recording file", target);
            if (target == null) {
                return null;
            }
            midiController.setRecordingPath(target);
        }
        return target;
    }

    private Path chooseRecordingPath(String title, Path initialPath) {
        var chooser = new FileChooser();
        chooser.setTitle(title);
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("MIDI files (*.mid, *.midi)", "*.mid", "*.midi"));
        Path directory = initialPath == null ? Options.getInstance().getSaveDir() : initialPath.getParent();
        if (directory != null && Files.isDirectory(directory)) {
            chooser.setInitialDirectory(directory.toFile());
        }
        chooser.setInitialFileName(initialPath == null ? "recording.mid" : initialPath.getFileName().toString());
        var file = chooser.showSaveDialog(getScene().getWindow());
        if (file == null) {
            return null;
        }
        Path target = file.toPath();
        String fileName = target.getFileName().toString();
        if (!fileName.toLowerCase(java.util.Locale.ROOT).endsWith(".mid")
                && !fileName.toLowerCase(java.util.Locale.ROOT).endsWith(".midi")) {
            target = target.resolveSibling(fileName + ".mid");
        }
        return target;
    }

    private static String recordingButtonText(MidiController midiController) {
        if (midiController.isRecording()) {
            return "Stop Recording";
        }
        return midiController.isRecordingRequested() ? "Record on Play" : "Record";
    }

    private void showRecordingError(String header, Exception exception) {
        showRecordingError(header, exception.getMessage());
    }

    private void showRecordingError(String header, String message) {
        var alert = new Alert(Alert.AlertType.ERROR);
        alert.initOwner(getScene().getWindow());
        alert.setTitle("MIDI Recording Error");
        alert.setHeaderText(header);
        alert.setContentText(message);
        alert.showAndWait();
    }

    @Override
    public void propertyChange(java.beans.PropertyChangeEvent evt) {
        var propName = evt.getPropertyName();
        Platform.runLater(() -> {
            switch (propName) {
            case Transport.MEASURE_PROPERTY -> measure.setText(String.format("%03d", (int) evt.getNewValue()));
            case Transport.BEAT_PROPERTY -> beat.setText(String.format("%01d", (int) evt.getNewValue()));
            case Transport.CLOCK_PULSE_PROPERTY -> clockPulse.setText(String.format("%02d", (int) evt.getNewValue()));
            case Transport.TICK_PROPERTY -> tick.setText(String.format(" (%03d)", (long) evt.getNewValue()));
            case Transport.RUNNING_PROPERTY -> {
                boolean running = (boolean) evt.getNewValue();
                startBtn.setGraphic(running ? pauseIcon : startIcon);
                var midiController = MidiController.getInstance();
                recordBtn.setSelected(midiController.isRecordingRequested());
                recordBtn.setText(recordingButtonText(midiController));
            }
            default -> {
                // do nothing
            }
            }
        });
    }
}
