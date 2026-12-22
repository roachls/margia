package org.roach.margia.view;

import java.util.*;

import org.roach.margia.controller.Musician;
import org.roach.margia.model.Chord;
import org.roach.margia.model.Note;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Window;
import javafx.util.StringConverter;

/** Dialog for editing an ordered sequence of chords. */
final class ChordSequenceDialog extends Dialog<List<Chord>> {

    private final ObservableList<Chord> chords = FXCollections.observableArrayList();
    private final ObservableList<Integer> selectedNotes = FXCollections.observableArrayList();
    private final ListView<Chord> chordList = new ListView<>(chords);
    private final ListView<Integer> noteList = new ListView<>(selectedNotes);
    private final Button addNoteButton = new Button("Add Note");
    private final Spinner<Integer> lengthSpinner = new Spinner<>(1, Integer.MAX_VALUE, 1);
    private final Spinner<Integer> velocitySpinner = new Spinner<>(Musician.MIN_VELOCITY, Musician.MAX_VELOCITY, 64);
    private boolean updatingEditor;

    @SuppressWarnings("unused")
    ChordSequenceDialog(Window owner, List<Chord> initialChords) {
        if (owner != null) {
            initOwner(owner);
        }
        setTitle("Edit Chord Sequence");
        setResizable(true);
        chords.setAll(initialChords);

        Label instructions = new Label(
                "Add chords in playback order, then choose the notes, duration, and velocity for each one.");
        instructions.setWrapText(true);

        Button addChordButton = new Button("Add Chord");
        addChordButton.setOnAction(_ -> addChord());
        Button removeChordButton = new Button("Remove Chord");
        removeChordButton.setOnAction(_ -> removeSelectedChord());
        Button moveUpButton = new Button("Move Up");
        moveUpButton.setOnAction(_ -> moveSelectedChord(-1));
        Button moveDownButton = new Button("Move Down");
        moveDownButton.setOnAction(_ -> moveSelectedChord(1));
        HBox sequenceControls = new HBox(8, addChordButton, removeChordButton, moveUpButton, moveDownButton);
        sequenceControls.setAlignment(Pos.CENTER_LEFT);

        chordList.setPlaceholder(new Label("No chords in the sequence. Add a chord to get started."));
        chordList.setPrefHeight(120);
        chordList.setMaxHeight(140);
        chordList.setCellFactory(_ -> new ListCell<>() {
            @Override
            protected void updateItem(Chord chord, boolean empty) {
                super.updateItem(chord, empty);
                setText(empty || chord == null ? null : (getIndex() + 1) + ". " + describeChord(chord));
            }
        });
        chordList.getSelectionModel().selectedItemProperty().addListener((_, _, chord) -> showChord(chord));
        if (!chords.isEmpty()) {
            chordList.getSelectionModel().selectFirst();
        }

        addNoteButton.setOnAction(_ -> addNote());
        HBox noteControls = new HBox(8, addNoteButton);
        noteControls.setAlignment(Pos.CENTER_LEFT);

        noteList.setPlaceholder(new Label("No notes (rest)"));
        noteList.setCellFactory(_ -> new ListCell<>() {
            private final Spinner<Integer> noteSpinner = createNoteSpinner();
            private final Button removeButton = new Button("Remove");
            private final HBox row = new HBox(8, noteSpinner, removeButton);
            private boolean updatingNote;

            {
                noteSpinner.valueProperty().addListener((ignored1, ignored2, newNote) -> {
                    int index = getIndex();
                    if (!updatingNote && newNote != null && index >= 0 && index < selectedNotes.size()) {
                        int existingNote = selectedNotes.get(index);
                        if (newNote != existingNote && selectedNotes.contains(newNote)) {
                            updatingNote = true;
                            noteSpinner.getValueFactory().setValue(existingNote);
                            updatingNote = false;
                            return;
                        }
                        selectedNotes.set(index, newNote);
                        updateSelectedChord();
                        updateAddNoteButton();
                    }
                });
                removeButton.setOnAction(ignored3 -> {
                    int index = getIndex();
                    if (index >= 0 && index < selectedNotes.size()) {
                        selectedNotes.remove(index);
                        updateSelectedChord();
                        updateAddNoteButton();
                    }
                });
            }

            @Override
            protected void updateItem(Integer note, boolean empty) {
                super.updateItem(note, empty);
                setText(null);
                setGraphic(empty || note == null ? null : row);
                if (!empty && note != null) {
                    updatingNote = true;
                    noteSpinner.getValueFactory().setValue(note);
                    updatingNote = false;
                }
            }
        });
        noteList.setPrefHeight(140);

        lengthSpinner.setEditable(true);
        velocitySpinner.setEditable(true);
        lengthSpinner.valueProperty().addListener((_, _, _) -> updateSelectedChord());
        velocitySpinner.valueProperty().addListener((_, _, _) -> updateSelectedChord());
        GridPane properties = new GridPane();
        properties.setHgap(8);
        properties.setVgap(8);
        properties.addRow(0, new Label("Duration (ticks):"), lengthSpinner, new Label("Velocity:"), velocitySpinner);

        VBox editor = new VBox(8, new Label("Notes:"), noteControls, noteList, properties);
        TitledPane chordEditor = new TitledPane("Selected Chord", editor);
        chordEditor.setCollapsible(false);

        VBox content = new VBox(10, instructions, sequenceControls, chordList, chordEditor);
        content.setPadding(new Insets(12));
        content.setPrefSize(650, 520);
        getDialogPane().setContent(content);
        getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        setResultConverter(button -> button == ButtonType.OK ? List.copyOf(chords) : null);
    }

    private void addChord() {
        Chord chord = new Chord(Set.of(60, 64, 67), 1, 64);
        chords.add(chord);
        chordList.getSelectionModel().select(chords.size() - 1);
    }

    private void removeSelectedChord() {
        int selectedIndex = chordList.getSelectionModel().getSelectedIndex();
        if (selectedIndex >= 0) {
            chords.remove(selectedIndex);
            if (!chords.isEmpty()) {
                chordList.getSelectionModel().select(Math.min(selectedIndex, chords.size() - 1));
            }
        }
    }

    private void moveSelectedChord(int direction) {
        int selectedIndex = chordList.getSelectionModel().getSelectedIndex();
        int targetIndex = selectedIndex + direction;
        if (selectedIndex < 0 || targetIndex < 0 || targetIndex >= chords.size()) {
            return;
        }
        Chord chord = chords.remove(selectedIndex);
        chords.add(targetIndex, chord);
        chordList.getSelectionModel().select(targetIndex);
    }

    private void addNote() {
        Integer note = findAvailableNote();
        if (note != null) {
            selectedNotes.add(note);
            updateSelectedChord();
            updateAddNoteButton();
        }
    }

    private Integer findAvailableNote() {
        return java.util.stream.IntStream
                .concat(java.util.stream.IntStream.range(72, 128), java.util.stream.IntStream.range(0, 72))
                .filter(note -> !selectedNotes.contains(note)).boxed().findFirst().orElse(null);
    }

    private void updateAddNoteButton() {
        addNoteButton.setDisable(findAvailableNote() == null);
    }

    private void showChord(Chord chord) {
        updatingEditor = true;
        try {
            boolean hasSelection = chord != null;
            addNoteButton.setDisable(!hasSelection);
            noteList.setDisable(!hasSelection);
            lengthSpinner.setDisable(!hasSelection);
            velocitySpinner.setDisable(!hasSelection);
            if (chord == null) {
                selectedNotes.clear();
                return;
            }
            selectedNotes.setAll(chord.notes().stream().sorted().toList());
            updateAddNoteButton();
            lengthSpinner.getValueFactory().setValue(chord.length());
            velocitySpinner.getValueFactory().setValue(chord.velocity());
        } finally {
            updatingEditor = false;
        }
    }

    private void updateSelectedChord() {
        if (updatingEditor) {
            return;
        }
        int selectedIndex = chordList.getSelectionModel().getSelectedIndex();
        if (selectedIndex < 0 || lengthSpinner.getValue() == null || velocitySpinner.getValue() == null) {
            return;
        }
        Chord current = chords.get(selectedIndex);
        Chord updated = new Chord(new LinkedHashSet<>(selectedNotes), lengthSpinner.getValue(),
                velocitySpinner.getValue());
        if (!current.equals(updated)) {
            chords.set(selectedIndex, updated);
            chordList.getSelectionModel().select(selectedIndex);
        }
    }

    private static Spinner<Integer> createNoteSpinner() {
        var spinner = new Spinner<Integer>(0, 127, 72);
        spinner.setPrefWidth(220);
        spinner.setEditable(false);
        spinner.getValueFactory().setConverter(new StringConverter<>() {
            @Override
            public String toString(Integer note) {
                return note == null ? "" : Note.getNoteName(note);
            }

            @Override
            public Integer fromString(String value) {
                int note = Note.getNoteNumber(value);
                if (note < 0 || note > 127) {
                    throw new IllegalArgumentException("Invalid note: " + value);
                }
                return note;
            }
        });
        return spinner;
    }

    private static String describeChord(Chord chord) {
        String notes = chord.notes().stream().sorted().map(Note::getNoteName).reduce((a, b) -> a + ", " + b)
                .orElse("Rest");
        return notes + " — " + chord.length() + (chord.length() == 1 ? " tick" : " ticks") + " — velocity "
                + chord.velocity();
    }
}
