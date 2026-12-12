package org.roach.margia.view;

import java.util.*;
import java.util.stream.Collectors;

import org.roach.margia.controller.rules.storage.RuleDefinition.NoteTransition;
import org.roach.margia.controller.rules.storage.RuleDefinition.RangeTransition;

import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Window;

/**
 * Modal dialog for editing state transitions using type-appropriate controls
 * (target state dropdowns, true/false branch selectors, roll range tables, or
 * MIDI note tables).
 */
public class StateTransitionsDialog extends Dialog<StateTransitionsDialog.TransitionConfigResult> {

    private static final String BOLD_STYLE = "-fx-font-weight: bold;";
    private static final String STAY_IN_SELF_LABEL = "(Stay in current state)";

    /**
     * Updated transition strings returned when the user clicks OK.
     * 
     * @param targetState The target state
     * @param rangesText  The text for ranges that will transition to the target
     *                    state
     */
    public record TransitionConfigResult(String targetState, String rangesText) {
    }

    private static final class MutableRangeRow {
        int min;
        int max;
        String target;

        MutableRangeRow(int min, int max, String target) {
            this.min = min;
            this.max = max;
            this.target = target;
        }
    }

    private static final class MutableNoteRow {
        String notesCsv;
        String target;

        MutableNoteRow(String notesCsv, String target) {
            this.notesCsv = notesCsv;
            this.target = target;
        }
    }

    /**
     * @param owner               the owner of this dialog
     * @param stateName           name of the state
     * @param stateType           type of state
     * @param currentTargetState  current target state
     * @param currentRangesText   current ranges text
     * @param availableStateNames available target state names
     */
    public StateTransitionsDialog(Window owner, String stateName, String stateType, String currentTargetState,
            String currentRangesText, List<String> availableStateNames) {
        initOwner(owner);
        setTitle("Configure Transitions — State '" + stateName + "' (" + stateType + ")");
        setResizable(true);

        List<String> states = availableStateNames != null ? availableStateNames : List.of();
        String fallbackTarget = states.isEmpty() ? "" : states.getFirst();

        switch (stateType) {
        case "CONDITIONAL" -> buildConditionalUi(states, currentTargetState, currentRangesText);
        case "PSEUDO_RANDOM", "DIE_ROLLING" ->
            buildRangeTableUi(states, fallbackTarget, currentTargetState, currentRangesText);
        case "NOTE_BASED" -> buildNoteTableUi(states, fallbackTarget, currentTargetState, currentRangesText);
        default -> buildSingleTargetUi(stateType, states, currentTargetState, currentRangesText);
        }

        getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
    }

    private void buildSingleTargetUi(String stateType, List<String> states, String currentTargetState,
            String currentRangesText) {
        String labelText = "DELAYED_TRANSITION".equals(stateType) ? "Wrapped / Next State:" : "Next State:";
        Label lbl = new Label(labelText);
        lbl.setStyle(BOLD_STYLE);

        ComboBox<String> targetCombo = new ComboBox<>(FXCollections.observableArrayList(states));
        targetCombo.setEditable(true);
        targetCombo.setPrefWidth(220);
        if (currentTargetState != null && !currentTargetState.isBlank()) {
            targetCombo.setValue(currentTargetState.trim());
        } else if (!states.isEmpty()) {
            targetCombo.setValue(states.getFirst());
        }

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(12));
        grid.addRow(0, lbl, targetCombo);

        VBox root = new VBox(grid);
        root.setPrefWidth(420);
        getDialogPane().setContent(root);

        setResultConverter(btn -> {
            if (btn != ButtonType.OK) {
                return null;
            }
            String chosen = targetCombo.getValue() != null ? targetCombo.getValue().trim() : "";
            return new TransitionConfigResult(chosen, currentRangesText);
        });
    }

    private void buildConditionalUi(List<String> states, String currentTargetState, String currentRangesText) {
        String raw = currentTargetState != null ? currentTargetState : "";
        String[] parts = raw.split(",", 2);
        String initialTrue = parts[0].trim();
        String initialFalse = (parts.length > 1 && !parts[1].trim().isEmpty()) ? parts[1].trim() : STAY_IN_SELF_LABEL;

        Label trueLbl = new Label("If Condition is TRUE ->");
        trueLbl.setStyle(BOLD_STYLE);
        ComboBox<String> trueCombo = new ComboBox<>(FXCollections.observableArrayList(states));
        trueCombo.setEditable(true);
        trueCombo.setPrefWidth(220);
        if (!initialTrue.isEmpty()) {
            trueCombo.setValue(initialTrue);
        } else if (!states.isEmpty()) {
            trueCombo.setValue(states.getFirst());
        }

        List<String> falseChoices = new ArrayList<>();
        falseChoices.add(STAY_IN_SELF_LABEL);
        falseChoices.addAll(states);

        Label falseLbl = new Label("If Condition is FALSE ->");
        falseLbl.setStyle(BOLD_STYLE);
        ComboBox<String> falseCombo = new ComboBox<>(FXCollections.observableArrayList(falseChoices));
        falseCombo.setEditable(true);
        falseCombo.setPrefWidth(220);
        falseCombo.setValue(initialFalse);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(12));
        grid.addRow(0, trueLbl, trueCombo);
        grid.addRow(1, falseLbl, falseCombo);

        VBox root = new VBox(grid);
        root.setPrefWidth(450);
        getDialogPane().setContent(root);

        setResultConverter(btn -> {
            if (btn != ButtonType.OK) {
                return null;
            }
            String onTrue = trueCombo.getValue() != null ? trueCombo.getValue().trim() : "";
            String onFalseRaw = falseCombo.getValue() != null ? falseCombo.getValue().trim() : "";
            String combined = (onFalseRaw.isEmpty() || STAY_IN_SELF_LABEL.equals(onFalseRaw)) ? onTrue
                    : onTrue + "," + onFalseRaw;
            return new TransitionConfigResult(combined, currentRangesText);
        });
    }

    @SuppressWarnings("unused")
    private void buildRangeTableUi(List<String> states, String fallbackTarget, String currentTargetState,
            String currentRangesText) {
        ObservableList<MutableRangeRow> rows = FXCollections.observableArrayList();
        for (RangeTransition rt : RuleEditorDialog.parseRangeTransitions(currentRangesText)) {
            rows.add(new MutableRangeRow(rt.min(), rt.max(), rt.target()));
        }

        Spinner<Integer> minSpinner = new Spinner<>(0, 10000, 1);
        minSpinner.setEditable(true);
        minSpinner.setPrefWidth(80);

        Spinner<Integer> maxSpinner = new Spinner<>(0, 10000, 5);
        maxSpinner.setEditable(true);
        maxSpinner.setPrefWidth(80);

        ComboBox<String> targetCombo = new ComboBox<>(FXCollections.observableArrayList(states));
        targetCombo.setEditable(true);
        targetCombo.setPrefWidth(160);
        targetCombo.setValue(fallbackTarget);

        Button addBtn = new Button("+ Add Range");
        addBtn.setStyle(BOLD_STYLE);
        addBtn.setOnAction(_ -> {
            String target = targetCombo.getValue() != null ? targetCombo.getValue().trim() : "";
            if (!target.isEmpty()) {
                rows.add(new MutableRangeRow(minSpinner.getValue(), maxSpinner.getValue(), target));
            }
        });

        HBox addBar = new HBox(8, new Label("Min:"), minSpinner, new Label("Max:"), maxSpinner, new Label("Target:"),
                targetCombo, addBtn);
        addBar.setAlignment(Pos.CENTER_LEFT);

        TableView<MutableRangeRow> table = new TableView<>(rows);
        TableColumn<MutableRangeRow, String> rangeCol = new TableColumn<>("Roll Range");
        rangeCol.setPrefWidth(160);
        rangeCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().min + " - " + c.getValue().max));

        TableColumn<MutableRangeRow, String> targetCol = new TableColumn<>("Target State");
        targetCol.setPrefWidth(240);
        targetCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().target));

        TableColumn<MutableRangeRow, Void> delCol = new TableColumn<>("");
        delCol.setPrefWidth(80);
        delCol.setCellFactory(_ -> new TableCell<>() {
            private final Button btn = new Button("Remove");
            {
                btn.setOnAction(ignored -> rows.remove(getIndex()));
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                setGraphic(empty ? null : btn);
            }
        });
        table.getColumns().setAll(List.of(rangeCol, targetCol, delCol));
        table.setPlaceholder(new Label("No roll ranges defined yet. Configure Min, Max, and Target above."));

        VBox root = new VBox(10, addBar, table);
        root.setPadding(new Insets(12));
        root.setPrefSize(580, 360);
        VBox.setVgrow(table, Priority.ALWAYS);
        getDialogPane().setContent(root);

        setResultConverter(btn -> {
            if (btn != ButtonType.OK) {
                return null;
            }
            String serialized = rows.stream().map(r -> r.min + "-" + r.max + "->" + r.target)
                    .collect(Collectors.joining("; "));
            return new TransitionConfigResult(currentTargetState, serialized);
        });
    }

    @SuppressWarnings("unused")
    private void buildNoteTableUi(List<String> states, String fallbackTarget, String currentTargetState,
            String currentRangesText) {
        ObservableList<MutableNoteRow> rows = FXCollections.observableArrayList();
        for (NoteTransition nt : RuleEditorDialog.parseNoteTransitions(currentRangesText)) {
            String csv = nt.notes().stream().map(String::valueOf).collect(Collectors.joining(", "));
            rows.add(new MutableNoteRow(csv, nt.target()));
        }

        TextField notesField = new TextField("60, 64, 67");
        notesField.setPromptText("e.g. 60, 64, 67");
        notesField.setPrefWidth(160);

        ComboBox<String> targetCombo = new ComboBox<>(FXCollections.observableArrayList(states));
        targetCombo.setEditable(true);
        targetCombo.setPrefWidth(160);
        targetCombo.setValue(fallbackTarget);

        Button addBtn = new Button("+ Add Trigger");
        addBtn.setStyle(BOLD_STYLE);
        addBtn.setOnAction(_ -> {
            String notes = notesField.getText().trim();
            String target = targetCombo.getValue() != null ? targetCombo.getValue().trim() : "";
            if (!notes.isEmpty() && !target.isEmpty()) {
                rows.add(new MutableNoteRow(notes, target));
            }
        });

        HBox addBar = new HBox(8, new Label("MIDI Notes:"), notesField, new Label("Target:"), targetCombo, addBtn);
        addBar.setAlignment(Pos.CENTER_LEFT);

        TableView<MutableNoteRow> table = new TableView<>(rows);
        TableColumn<MutableNoteRow, String> notesCol = new TableColumn<>("MIDI Notes");
        notesCol.setPrefWidth(200);
        notesCol.setCellValueFactory(c -> new SimpleStringProperty("[" + c.getValue().notesCsv + "]"));

        TableColumn<MutableNoteRow, String> targetCol = new TableColumn<>("Target State");
        targetCol.setPrefWidth(220);
        targetCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().target));

        TableColumn<MutableNoteRow, Void> delCol = new TableColumn<>("");
        delCol.setPrefWidth(80);
        delCol.setCellFactory(_ -> new TableCell<>() {
            private final Button btn = new Button("Remove");
            {
                btn.setOnAction(ignored -> rows.remove(getIndex()));
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                setGraphic(empty ? null : btn);
            }
        });
        table.getColumns().setAll(List.of(notesCol, targetCol, delCol));
        table.setPlaceholder(new Label("No MIDI note triggers defined yet."));

        VBox root = new VBox(10, addBar, table);
        root.setPadding(new Insets(12));
        root.setPrefSize(560, 360);
        VBox.setVgrow(table, Priority.ALWAYS);
        getDialogPane().setContent(root);

        setResultConverter(btn -> {
            if (btn != ButtonType.OK) {
                return null;
            }
            String serialized = rows.stream().map(r -> "[" + r.notesCsv + "]->" + r.target)
                    .collect(Collectors.joining("; "));
            return new TransitionConfigResult(currentTargetState, serialized);
        });
    }
}