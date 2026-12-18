package org.roach.margia.view;

import java.util.*;
import java.util.stream.Collectors;

import org.roach.margia.model.CustomKeyDefinition;
import org.roach.margia.model.Key;
import org.roach.margia.model.Note;

import javafx.beans.binding.Bindings;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.util.StringConverter;

/**
 * Dialog allowing the user to design, name, or edit a custom {@link Key}.
 */
public class AddKeyDialog extends Dialog<Key> {

    private final TextField nameField = new TextField();
    private final Spinner<Integer> startNoteSpinner = new Spinner<>(0, 127, 0);
    private final TextField intervalsField = new TextField();
    private final TextArea previewArea = new TextArea();
    private final Label validationLabel = new Label();

    private final String originalName;
    private Key previewKey;

    /**
     * No-args constructor, called to create a new {@link CustomKeyDefinition}
     */
    public AddKeyDialog() {
        this(null);
    }

    /**
     * Edit constructor, called to edit an existing definition
     * 
     * @param existing the existing definition
     */
    public AddKeyDialog(CustomKeyDefinition existing) {
        this.originalName = existing != null ? existing.name() : null;

        setTitle(existing == null ? "Add New Key" : "Edit Custom Key");
        setHeaderText(
                existing == null ? "Define a custom key by specifying a starting note and repeating semitone intervals."
                        : "Modify the name, starting note, or intervals for \"" + existing.name() + "\".");

        ButtonType saveButtonType = new ButtonType(existing == null ? "Create" : "Save", ButtonBar.ButtonData.OK_DONE);
        getDialogPane().getButtonTypes().addAll(saveButtonType, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(15));

        nameField.setPromptText("e.g., All Fourths, Whole Tone, Double Harmonic");

        StringConverter<Integer> noteConverter = MusicianMusicalOptionsPanel.createNoteStringConverter();
        startNoteSpinner.setEditable(true);
        startNoteSpinner.setPrefWidth(150);
        if (startNoteSpinner.getValueFactory() instanceof SpinnerValueFactory.IntegerSpinnerValueFactory factory) {
            factory.setConverter(noteConverter);
            factory.setValue(0);
        }

        // Commit valid typed note names/numbers immediately so live preview stays in
        // sync
        startNoteSpinner.getEditor().textProperty().addListener((_, _, newText) -> {
            Integer parsed = noteConverter.fromString(newText);
            if (parsed != null && !parsed.equals(startNoteSpinner.getValue())) {
                startNoteSpinner.getValueFactory().setValue(parsed);
            }
        });

        intervalsField.setPromptText("e.g., 5  or  2, 2, 1, 2, 2, 2, 1");

        previewArea.setEditable(false);
        previewArea.setWrapText(true);
        previewArea.setPrefRowCount(3);
        previewArea.setPrefWidth(360);

        validationLabel.setStyle("-fx-text-fill: #cc0000;");

        grid.add(new Label("Key Name:"), 0, 0);
        grid.add(nameField, 1, 0);
        GridPane.setHgrow(nameField, Priority.ALWAYS);

        grid.add(new Label("Starting Note:"), 0, 1);
        grid.add(startNoteSpinner, 1, 1);

        grid.add(new Label("Intervals (semitones):"), 0, 2);
        grid.add(intervalsField, 1, 2);
        GridPane.setHgrow(intervalsField, Priority.ALWAYS);

        grid.add(new Label("Generated Notes:"), 0, 3);
        grid.add(previewArea, 1, 3);

        grid.add(validationLabel, 0, 4, 2, 1);

        getDialogPane().setContent(grid);

        // Pre-populate fields when editing an existing custom key
        if (existing != null) {
            nameField.setText(existing.name());
            if (startNoteSpinner.getValueFactory() != null) {
                startNoteSpinner.getValueFactory().setValue(existing.startingNote());
            }
            intervalsField
                    .setText(existing.intervals().stream().map(String::valueOf).collect(Collectors.joining(", ")));
        }

        // Live validation & preview updates
        nameField.textProperty().addListener((_, _, _) -> validateAndPreview());
        startNoteSpinner.valueProperty().addListener((_, _, _) -> validateAndPreview());
        startNoteSpinner.getEditor().textProperty().addListener((_, _, _) -> validateAndPreview());
        intervalsField.textProperty().addListener((_, _, _) -> validateAndPreview());

        Button saveBtn = (Button) getDialogPane().lookupButton(saveButtonType);
        saveBtn.disableProperty()
                .bind(Bindings.createBooleanBinding(() -> previewKey == null, nameField.textProperty(),
                        startNoteSpinner.valueProperty(), startNoteSpinner.getEditor().textProperty(),
                        intervalsField.textProperty()));

        setResultConverter(dialogButton -> dialogButton == saveButtonType ? previewKey : null);

        validateAndPreview();
    }

    private void validateAndPreview() {
        previewKey = null;
        String name = nameField.getText() == null ? "" : nameField.getText().trim();
        if (name.isEmpty()) {
            validationLabel.setText("Enter a unique key name.");
            previewArea.clear();
            return;
        }
        if (!name.equals(originalName) && Key.allKeys().containsKey(name)) {
            validationLabel.setText("A key named \"" + name + "\" already exists.");
            previewArea.clear();
            return;
        }

        // Validate editor text directly in case the user typed an invalid note name
        String rawStartText = startNoteSpinner.getEditor().getText();
        Integer startNote = MusicianMusicalOptionsPanel.createNoteStringConverter().fromString(rawStartText);
        if (startNote == null || startNote < 0 || startNote > 127) {
            validationLabel.setText("Enter a valid starting note (0–127 or note name like C 3).");
            previewArea.clear();
            return;
        }

        List<Integer> intervals;
        try {
            intervals = parseIntervals(intervalsField.getText());
        } catch (IllegalArgumentException e) {
            validationLabel.setText(e.getMessage());
            previewArea.clear();
            return;
        }

        String basisString = intervals.stream().map(String::valueOf).collect(Collectors.joining(","));
        previewKey = Key.generateKey(name, "CUSTOM:" + basisString, intervals, startNote);

        validationLabel.setText("");
        String formattedNotes = previewKey.notes().stream().map(n -> n + " (" + Note.getNoteName(n) + ")")
                .collect(Collectors.joining(", "));
        previewArea.setText(previewKey.notes().size() + " notes: " + formattedNotes);
    }

    private static List<Integer> parseIntervals(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException(
                    "Enter one or more positive semitone intervals (e.g., 5 or 2,2,1,2,2,2,1).");
        }
        String[] tokens = raw.trim().split("[,\\s]+");
        List<Integer> result = new ArrayList<>(tokens.length);
        for (String token : tokens) {
            try {
                int val = Integer.parseInt(token);
                if (val <= 0 || val > 127) {
                    throw new IllegalArgumentException("Intervals must be between 1 and 127: " + token);
                }
                result.add(val);
            } catch (NumberFormatException _) {
                throw new IllegalArgumentException("Invalid integer in intervals: \"" + token + "\"");
            }
        }
        return result;
    }
}
