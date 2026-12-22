package org.roach.margia.view;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

/**
 * Modal dialog for editing type-specific parameters of a rule state (ticks,
 * maxRoll, dice expression, or condition + threshold).
 */
public class StateParametersDialog extends Dialog<StateParametersDialog.Parameters> {

    private static final String DIE_ROLLING = "DIE_ROLLING";
    private static final String DELAYED_TRANSITION = "DELAYED_TRANSITION";
    private static final String TICK_MODULO = "TICK_MODULO";
    private static final String CHORDS_PLAYED_GTE = "CHORDS_PLAYED_GTE";

    public sealed interface Parameters permits ValueParameters, DelayedTransitionParameters {
        /**
         * @return the current value
         */
        String value();
    }

    /**
     * @param value the current value
     */
    public record ValueParameters(String value) implements Parameters {
    }

    /**
     * @param value                   the current value
     * @param onlyCountReceivedChords whether to only count received chords towards
     *                                a state transition
     */
    public record DelayedTransitionParameters(String value, boolean onlyCountReceivedChords) implements Parameters {
    }

    private static final String BOLD_STYLE = "-fx-font-weight: bold;";
    private static final List<String> SUPPORTED_CONDITIONS = List.of(CHORDS_PLAYED_GTE, TICK_MODULO, "IS_MUTED",
            "HAS_LAST_CHORD", "QUEUE_EMPTY");
    private static final Set<String> THRESHOLD_CONDITIONS = Set.of(CHORDS_PLAYED_GTE, TICK_MODULO);

    /**
     * @param owner
     * @param stateName
     * @param stateType
     * @param currentParameters
     * @param availablePropertyKeys
     */
    public StateParametersDialog(Window owner, String stateName, String stateType, Parameters currentParameters,
            List<String> availablePropertyKeys) {
        initOwner(owner);
        setTitle("Configure Parameters — State '" + stateName + "' (" + stateType + ")");
        setResizable(true);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(12));

        String initial = currentParameters != null && currentParameters.value() != null
                ? currentParameters.value().trim()
                : "";
        DelayedTransitionParameters delayedParameters = currentParameters instanceof DelayedTransitionParameters delayed
                ? delayed
                : null;
        CheckBox countReceivedChordsCheckBox = delayedParameters != null ? new CheckBox("Only count received chords")
                : null;
        if (delayedParameters != null) {
            countReceivedChordsCheckBox.setSelected(delayedParameters.onlyCountReceivedChords());
        }

        if ("CONDITIONAL".equals(stateType)) {
            String[] parts = initial.split(":", 2);
            String initialCond = (!parts[0].isBlank() && SUPPORTED_CONDITIONS.contains(parts[0].trim()))
                    ? parts[0].trim()
                    : SUPPORTED_CONDITIONS.getFirst();
            String initialThresh = (parts.length > 1 && !parts[1].isBlank()) ? parts[1].trim() : "0";

            Label condLbl = new Label("Condition:");
            condLbl.setStyle(BOLD_STYLE);
            ComboBox<String> condCombo = new ComboBox<>(FXCollections.observableArrayList(SUPPORTED_CONDITIONS));
            condCombo.setValue(initialCond);
            condCombo.setPrefWidth(220);

            Label threshLbl = new Label("Threshold:");
            threshLbl.setStyle(BOLD_STYLE);
            TextField threshField = new TextField(initialThresh);
            threshField.setPromptText("Integer or $property");
            threshField.setPrefWidth(160);

            Label descLbl = new Label();
            descLbl.setStyle("-fx-text-fill: #555555; -fx-font-size: 11px;");
            descLbl.setWrapText(true);

            Runnable syncConditionUi = () -> {
                String selected = condCombo.getValue();
                boolean needsThreshold = selected != null && THRESHOLD_CONDITIONS.contains(selected);
                threshLbl.setVisible(needsThreshold);
                threshLbl.setManaged(needsThreshold);
                threshField.setVisible(needsThreshold);
                threshField.setManaged(needsThreshold);
                descLbl.setText(describeCondition(selected));
            };

            condCombo.valueProperty().addListener((_, _, _) -> syncConditionUi.run());
            syncConditionUi.run();

            grid.addRow(0, condLbl, condCombo);
            grid.addRow(1, threshLbl, threshField);
            grid.add(descLbl, 0, 2, 2, 1);

            addPropertyHint(grid, 3, availablePropertyKeys);

            setResultConverter(btn -> {
                if (btn != ButtonType.OK) {
                    return null;
                }
                String cond = condCombo.getValue();
                if (THRESHOLD_CONDITIONS.contains(cond)) {
                    String thresh = threshField.getText().trim();
                    return new ValueParameters(cond + ":" + (thresh.isEmpty() ? "0" : thresh));
                }
                return new ValueParameters(cond + ":0");
            });
        } else {
            String fieldLabel = switch (stateType) {
            case DELAYED_TRANSITION -> "Delay (ticks):";
            case "COUNTDOWN" -> "Countdown (ticks):";
            case "PSEUDO_RANDOM" -> "Max Roll:";
            case DIE_ROLLING -> "Dice Expression:";
            default -> "Parameter:";
            };
            String prompt = switch (stateType) {
            case DIE_ROLLING -> "e.g. 1d20, 2d6, or $prop";
            default -> "Integer or $property";
            };
            String helper = switch (stateType) {
            case DELAYED_TRANSITION ->
                "In tick-counting mode, number of ticks after a chord before running the wrapped state's actions.";
            case "COUNTDOWN" -> "Number of ticks/activations before transitioning to the next state.";
            case "PSEUDO_RANDOM" -> "Upper bound for the pseudo-random roll (ranges are matched against 1..maxRoll).";
            case DIE_ROLLING -> "Standard dice notation (e.g., 1d20, 2d6) or a $property placeholder.";
            default -> "";
            };

            Label lbl = new Label(fieldLabel);
            lbl.setStyle(BOLD_STYLE);

            TextField valueField = new TextField(initial);
            valueField.setPromptText(prompt);
            valueField.setPrefWidth(200);

            Label helperLbl = new Label(helper);
            helperLbl.setStyle("-fx-text-fill: #555555; -fx-font-size: 11px;");
            helperLbl.setWrapText(true);

            grid.addRow(0, lbl, valueField);
            grid.add(helperLbl, 0, 1, 2, 1);
            int propertyHintRow = 2;
            if (countReceivedChordsCheckBox != null) {
                grid.add(countReceivedChordsCheckBox, 0, 2, 2, 1);
                propertyHintRow = 3;
            }
            addPropertyHint(grid, propertyHintRow, availablePropertyKeys);

            setResultConverter(btn -> {
                if (btn != ButtonType.OK) {
                    return null;
                }
                String value = valueField.getText().trim();
                return countReceivedChordsCheckBox != null
                        ? new DelayedTransitionParameters(value, countReceivedChordsCheckBox.isSelected())
                        : new ValueParameters(value);
            });
        }

        VBox root = new VBox(8, grid);
        root.setPrefWidth(460);
        getDialogPane().setContent(root);
        getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
    }

    private static void addPropertyHint(GridPane grid, int row, List<String> availablePropertyKeys) {
        if (availablePropertyKeys == null || availablePropertyKeys.isEmpty()) {
            return;
        }
        String refs = availablePropertyKeys.stream().filter(k -> k != null && !k.isBlank()).map(k -> "$" + k)
                .collect(Collectors.joining(", "));
        if (!refs.isEmpty()) {
            Label hint = new Label("Available rule property placeholders: " + refs);
            hint.setStyle("-fx-text-fill: #1565c0; -fx-font-size: 11px;");
            hint.setWrapText(true);
            grid.add(hint, 0, row, 2, 1);
        }
    }

    private static String describeCondition(String condition) {
        if (condition == null) {
            return "";
        }
        return switch (condition) {
        case CHORDS_PLAYED_GTE -> "True when the musician has played at least 'Threshold' chords.";
        case TICK_MODULO -> "True when (currentTick % Threshold == 0).";
        case "IS_MUTED" -> "True when this musician is currently muted (no threshold needed).";
        case "HAS_LAST_CHORD" -> "True when this musician has a recorded last chord (no threshold needed).";
        case "QUEUE_EMPTY" -> "True when this musician's incoming message queue is empty (no threshold needed).";
        default -> "";
        };
    }
}
