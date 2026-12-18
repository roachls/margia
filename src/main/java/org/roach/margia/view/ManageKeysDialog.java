package org.roach.margia.view;

import java.util.Comparator;
import java.util.stream.Collectors;

import org.roach.margia.model.CustomKeyDefinition;
import org.roach.margia.model.Note;
import org.roach.margia.storage.Options;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.*;

/**
 * Dialog for viewing, editing, and deleting user-defined custom keys.
 */
public class ManageKeysDialog extends Dialog<Void> {

    private final ObservableList<CustomKeyDefinition> items = FXCollections.observableArrayList();
    private final ListView<CustomKeyDefinition> listView = new ListView<>(items);

    /**
     * Constructor
     */
    public ManageKeysDialog() {
        setTitle("Manage Custom Keys");
        setHeaderText("Edit or delete user-defined keys.");
        getDialogPane().getButtonTypes().add(ButtonType.CLOSE);

        listView.setPrefSize(420, 220);
        listView.setCellFactory(_ -> new ListCell<>() {
            @Override
            protected void updateItem(CustomKeyDefinition def, boolean empty) {
                super.updateItem(def, empty);
                if (empty || def == null) {
                    setText(null);
                } else {
                    String startStr = def.startingNote() + " (" + Note.getNoteName(def.startingNote()) + ")";
                    String intervalsStr = def.intervals().stream().map(String::valueOf)
                            .collect(Collectors.joining(", "));
                    setText(def.name() + "  —  Start: " + startStr + "  |  Intervals: [" + intervalsStr + "]");
                }
            }
        });

        Button newButton = new Button("New...");
        Button editButton = new Button("Edit...");
        Button deleteButton = new Button("Delete");

        editButton.disableProperty().bind(listView.getSelectionModel().selectedItemProperty().isNull());
        deleteButton.disableProperty().bind(listView.getSelectionModel().selectedItemProperty().isNull());

        newButton.setOnAction(_ -> handleNew());
        editButton.setOnAction(_ -> handleEdit());
        deleteButton.setOnAction(_ -> handleDelete());

        listView.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2 && listView.getSelectionModel().getSelectedItem() != null) {
                handleEdit();
            }
        });

        HBox buttonBar = new HBox(8, newButton, editButton, deleteButton);
        VBox content = new VBox(10, listView, buttonBar);
        content.setPadding(new Insets(12));
        VBox.setVgrow(listView, Priority.ALWAYS);

        getDialogPane().setContent(content);
        refreshList();
    }

    private void refreshList() {
        var sorted = Options.getInstance().getCustomKeys().stream()
                .sorted(Comparator.comparing(CustomKeyDefinition::name)).toList();
        items.setAll(sorted);
    }

    private void handleNew() {
        AddKeyDialog dialog = new AddKeyDialog();
        dialog.initOwner(getDialogPane().getScene().getWindow());
        dialog.showAndWait().ifPresent(newKey -> {
            Options.getInstance().addCustomKey(CustomKeyDefinition.fromKey(newKey));
            refreshList();
        });
    }

    private void handleEdit() {
        CustomKeyDefinition selected = listView.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        AddKeyDialog dialog = new AddKeyDialog(selected);
        dialog.initOwner(getDialogPane().getScene().getWindow());
        dialog.showAndWait().ifPresent(updatedKey -> {
            Options.getInstance().updateCustomKey(selected.name(), CustomKeyDefinition.fromKey(updatedKey));
            refreshList();
        });
    }

    private void handleDelete() {
        CustomKeyDefinition selected = listView.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }

        long affectedMusicians = Options.getInstance().getMusicians().values().stream()
                .filter(m -> selected.name().equals(m.getKeyName())).count();

        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.initOwner(getDialogPane().getScene().getWindow());
        confirm.setTitle("Delete Custom Key");
        confirm.setHeaderText("Delete \"" + selected.name() + "\"?");
        confirm.setContentText(affectedMusicians > 0
                ? affectedMusicians + " musician(s) currently use this key and will have their key cleared."
                : "This custom key will be permanently removed from your options.");

        confirm.showAndWait().ifPresent(response -> {
            if (response == ButtonType.OK) {
                Options.getInstance().removeCustomKey(selected.name());
                refreshList();
            }
        });
    }
}
