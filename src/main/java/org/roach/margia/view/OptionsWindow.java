package org.roach.margia.view;

import java.io.IOException;
import java.util.*;

import org.roach.margia.controller.Musician;
import org.roach.margia.model.MusicianComponentOptions;
import org.roach.margia.model.MusicianList;
import org.roach.margia.storage.Options;

import javafx.application.Platform;
import javafx.collections.*;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.BorderPane;
import javafx.util.StringConverter;

/**
 * Dockable, resizable right-hand sidebar containing global and per-musician
 * options.
 */
class OptionsWindow extends BorderPane {
    static final String OPTIONS_WINDOW_NAME = "optionsWindow";
    static final String MUSICIAN = "Musician ";

    private final ObservableList<Integer> selectedAgentIds = FXCollections.observableArrayList();
    private final Map<Integer, MusicianOptionsPanel> musicianPanels = new TreeMap<>();
    private MusicianOptionsPanel defaultPanel;
    private boolean isSyncingSelection = false;
    private final Runnable onCollapseCallback;

    @FXML
    private TabPane categoryTabs;
    @FXML
    private Tab musicianTab;
    @FXML
    private ComboBox<String> musicianSelector;
    @FXML
    private Button defaultsBtn;
    @FXML
    private ScrollPane musicianScrollPane;

    @FXML
    private UiOptionsPanel uiPanel;
    @FXML
    private MiscPanel miscPanel;
    @FXML
    private MidiPanel midiPanel;
    @FXML
    private MusicPanel globalMusicPanel;

    private static final String DEFAULTS_LABEL = "Default Musician Settings";
    private static final String MULTI_PREFIX = "Multiple Selected (";

    OptionsWindow(Runnable onCollapseCallback) {
        this.onCollapseCallback = onCollapseCallback;

        FXMLLoader loader = new FXMLLoader(getClass().getResource("OptionsWindow.fxml"));
        loader.setRoot(this);
        loader.setController(this);

        try {
            loader.load();
        } catch (IOException e) {
            throw new RuntimeException("Failed to load OptionsWindow.fxml", e);
        }

        updateOptions();
    }

    @FXML
    private void initialize() {
        musicianSelector.getItems().add(DEFAULTS_LABEL);
        musicianSelector.getSelectionModel().select(DEFAULTS_LABEL);

        musicianSelector.valueProperty().addListener((_, _, newVal) -> {
            if (isSyncingSelection || newVal == null) {
                return;
            }
            if (DEFAULTS_LABEL.equals(newVal)) {
                showDefaultMusicianPanel();
                selectedAgentIds.clear();
            } else if (newVal.startsWith(MUSICIAN)) {
                int id = Integer.parseInt(newVal.substring(MUSICIAN.length()));
                var panel = musicianPanels.get(id);
                if (panel != null) {
                    panel.syncSelectedTab();
                    musicianScrollPane.setContent(panel);
                    selectedAgentIds.setAll(id);
                }
            }
        });

        initDefaultOptionsNode();
    }

    private void initDefaultOptionsNode() {
        var defaultMusicianOpts = Options.getInstance().getDefaultMusicianOptions();
        defaultMusicianOpts.setId(-1);
        var defaultCompOpts = Options.getInstance().getDefaultMusicianComponentOptions();

        var ui = new MusicianUiPanel(-1, defaultCompOpts);
        var music = new MusicianMusicalOptionsPanel(defaultMusicianOpts);
        var rule = new MusicianRuleOptionsPanel(-1, defaultMusicianOpts.getRuleOptions());
        this.defaultPanel = new MusicianOptionsPanel(ui, music, rule);

        if (musicianScrollPane.getContent() == null
                || (musicianScrollPane.getContent() instanceof MusicianOptionsPanel cur && cur.isDefaultOptions())) {
            musicianScrollPane.setContent(defaultPanel);
        }
    }

    @FXML
    private void onDefaultsClicked() {
        isSyncingSelection = true;
        try {
            musicianSelector.getSelectionModel().select(DEFAULTS_LABEL);
            showDefaultMusicianPanel();
            selectedAgentIds.clear();
        } finally {
            isSyncingSelection = false;
        }
    }

    @FXML
    private void onCollapseClicked() {
        if (onCollapseCallback != null) {
            onCollapseCallback.run();
        }
    }

    private void showDefaultMusicianPanel() {
        if (defaultPanel != null) {
            defaultPanel.syncSelectedTab();
            musicianScrollPane.setContent(defaultPanel);
        }
    }

    private void rebuildSelectorItems() {
        String current = musicianSelector.getValue();
        musicianSelector.getItems().clear();
        musicianSelector.getItems().add(DEFAULTS_LABEL);
        for (int id : musicianPanels.keySet()) {
            musicianSelector.getItems().add(MUSICIAN + id);
        }
        if (current != null && musicianSelector.getItems().contains(current)) {
            musicianSelector.getSelectionModel().select(current);
        } else {
            musicianSelector.getSelectionModel().select(DEFAULTS_LABEL);
            showDefaultMusicianPanel();
            selectedAgentIds.clear();
        }
    }

    void syncExistingMusicians() {
        var musicians = MusicianList.getInstance().getMusicians();
        musicianPanels.keySet().retainAll(musicians.keySet());
        for (var musician : musicians.values()) {
            var id = musician.getId();
            if (musicianPanels.containsKey(id)) {
                continue;
            }
            var compOptions = Options.getInstance().getUiOptions().getMusicianComponents().computeIfAbsent(id,
                    _ -> new MusicianComponentOptions());
            var newUiPanel = new MusicianUiPanel(id, compOptions);
            var newMusicianPanel = new MusicianMusicalOptionsPanel(musician.getOptions());
            var newRulePanel = new MusicianRuleOptionsPanel(id, musician.getOptions().getRuleOptions());
            var newOptionsPanel = new MusicianOptionsPanel(newUiPanel, newMusicianPanel, newRulePanel);

            musicianPanels.put(id, newOptionsPanel);
        }
        isSyncingSelection = true;
        try {
            rebuildSelectorItems();
        } finally {
            isSyncingSelection = false;
        }
    }

    void refreshMidiDevices() {
        midiPanel.refreshAvailableInputDevices();
        midiPanel.refreshAvailableOutputDevices();
        defaultPanel.refreshMidiDevices();
        musicianPanels.values().forEach(MusicianOptionsPanel::refreshMidiDevices);
        if (musicianScrollPane.getContent() instanceof MusicianOptionsPanel activePanel
                && activePanel != defaultPanel && !musicianPanels.containsValue(activePanel)) {
            activePanel.refreshMidiDevices();
        }
    }

    public ObservableList<Integer> getSelectedAgentIds() {
        return FXCollections.unmodifiableObservableList(selectedAgentIds);
    }

    void onAgentAdded(MusicianComponent mc) {
        if (mc == null) {
            return;
        }
        Platform.runLater(() -> {
            var id = mc.getMusician().getId();
            if (musicianPanels.containsKey(id)) {
                return;
            }
            var newUiPanel = new MusicianUiPanel(id, mc.getOptions());
            var newMusicianPanel = new MusicianMusicalOptionsPanel(mc.getMusician().getOptions());
            var newRulePanel = new MusicianRuleOptionsPanel(id, mc.getMusician().getOptions().getRuleOptions());
            var newOptionsPanel = new MusicianOptionsPanel(newUiPanel, newMusicianPanel, newRulePanel);

            musicianPanels.put(id, newOptionsPanel);
            isSyncingSelection = true;
            try {
                rebuildSelectorItems();
            } finally {
                isSyncingSelection = false;
            }
        });
    }

    void onAgentRemoved(MusicianComponent mc) {
        if (mc == null) {
            return;
        }
        Platform.runLater(() -> {
            var id = mc.getMusician().getId();
            var removed = musicianPanels.remove(id);
            if (removed != null) {
                isSyncingSelection = true;
                try {
                    selectedAgentIds.remove(Integer.valueOf(id));
                    rebuildSelectorItems();
                } finally {
                    isSyncingSelection = false;
                }
            }
        });
    }

    void onAgentsUpdated(List<MusicianComponent> updatedComponents) {
        if (updatedComponents == null || updatedComponents.isEmpty()) {
            return;
        }
        Platform.runLater(() -> {
            for (var mc : updatedComponents) {
                musicianPanels.put(mc.getMusician().getId(), createPanelFor(mc));
            }
            var updatedMusicians = updatedComponents.stream().map(MusicianComponent::getMusician).toList();
            onAgentsSelected(updatedMusicians);
        });
    }

    private static MusicianOptionsPanel createPanelFor(MusicianComponent mc) {
        var id = mc.getMusician().getId();
        var newUiPanel = new MusicianUiPanel(id, mc.getOptions());
        var newMusicianPanel = new MusicianMusicalOptionsPanel(mc.getMusician().getOptions());
        var newRulePanel = new MusicianRuleOptionsPanel(id, mc.getMusician().getOptions().getRuleOptions());
        return new MusicianOptionsPanel(newUiPanel, newMusicianPanel, newRulePanel);
    }

    void onAgentsSelected(List<? extends Musician> selectedMusicians) {
        Platform.runLater(() -> {
            isSyncingSelection = true;
            try {
                var panels = selectedMusicians.stream().map(Musician::getId).map(musicianPanels::get)
                        .filter(Objects::nonNull).toList();

                if (panels.isEmpty()) {
                    // Remove any temporary multi-select label and show defaults
                    musicianSelector.getItems().removeIf(s -> s.startsWith(MULTI_PREFIX));
                    musicianSelector.getSelectionModel().select(DEFAULTS_LABEL);
                    showDefaultMusicianPanel();
                } else if (panels.size() == 1) {
                    musicianSelector.getItems().removeIf(s -> s.startsWith(MULTI_PREFIX));
                    int id = selectedMusicians.get(0).getId();
                    var singlePanel = panels.get(0);
                    singlePanel.syncSelectedTab();
                    musicianScrollPane.setContent(singlePanel);
                    musicianSelector.getSelectionModel().select(MUSICIAN + id);
                    categoryTabs.getSelectionModel().select(musicianTab);
                } else {
                    String multiLabel = MULTI_PREFIX + panels.size() + ")";
                    musicianSelector.getItems().removeIf(s -> s.startsWith(MULTI_PREFIX));
                    musicianSelector.getItems().add(0, multiLabel);
                    musicianSelector.getSelectionModel().select(multiLabel);

                    var multipleEditor = new MusicianOptionsPanel(panels);
                    musicianScrollPane.setContent(multipleEditor);
                    categoryTabs.getSelectionModel().select(musicianTab);
                }
            } finally {
                isSyncingSelection = false;
            }
        });
    }

    static Label createLabelFor(String propertyName, Node target) {
        var spinnerLabel = new Label(propertyName.replace('_', ' '));
        spinnerLabel.setLabelFor(target);
        return spinnerLabel;
    }

    static Spinner<Integer> createSpinner(String propertyName, int defValue, int min, int max, int step) {
        var spinner = new Spinner<Integer>(min, max, defValue, step);
        spinner.setId(propertyName);
        spinner.setEditable(true);
        spinner.setMaxWidth(Double.MAX_VALUE);
        return spinner;
    }

    static Spinner<Long> createSpinner(String propertyName, long defValue, long min, long max, long step) {
        var valueFactory = new LongSpinnerValueFactory(min, max, defValue, step);
        var spinner = new Spinner<Long>(valueFactory);
        spinner.setId(propertyName);
        spinner.setEditable(true);
        spinner.setMaxWidth(Double.MAX_VALUE);
        return spinner;
    }

    void updateOptions() {
        Platform.runLater(() -> {
            var options = Options.getInstance();
            uiPanel.gravity.getValueFactory().setValue(options.getUiOptions().getGravity());
            uiPanel.showIcons.setSelected(options.getUiOptions().isShowNumbers());
            uiPanel.edgeLength.getValueFactory().setValue(options.getUiOptions().getEdgeLength());
            uiPanel.windSpeed.getValueFactory().setValue(options.getUiOptions().getWindSpeed());
            uiPanel.animateBackground.setSelected(options.getUiOptions().isAnimateBackground());
            uiPanel.threeDMode.setSelected(options.getUiOptions().isThreeDMode());
            uiPanel.show3dGuidelines.setSelected(options.getUiOptions().isShowGuidelines());
            uiPanel.showRotationAxis.setSelected(options.getUiOptions().isShowRotationAxis());
            miscPanel.randomSeedSpinner.getValueFactory().setValue(options.getRandomSeed());
            midiPanel.external.setSelected(options.getMidiOptions().isUsingExternalMidi());
            midiPanel.useExternalTiming.setSelected(options.getMidiOptions().isUsingExternalTiming());
            midiPanel.tempoController.getValueFactory().setValue(options.getMidiOptions().getTempoController());
            midiPanel.tempoControllerDevice.setValue(options.getMidiOptions().getTempoControllerDevice());
            midiPanel.tempoMinimum.getValueFactory().setValue(options.getMusicOptions().getTempoMinimum());
            midiPanel.tempoMaximum.getValueFactory().setValue(options.getMusicOptions().getTempoMaximum());
            midiPanel.sendMidiTimecode.setSelected(options.getMidiOptions().isSendingMidiTimecode());
            midiPanel.refreshAvailableOutputDevices();
            midiPanel.sendPanMessage.setSelected(options.getMidiOptions().isSendPanMessage());
            midiPanel.panController.getValueFactory().setValue(options.getMidiOptions().getPanController());
            midiPanel.panWithRelativeLocations.setSelected(options.getMidiOptions().isPanWithRelativeLocations());
            midiPanel.sendVerticalPanMessage.setSelected(options.getMidiOptions().isSendVerticalPanMessage());
            midiPanel.verticalPanController.getValueFactory()
                    .setValue(options.getMidiOptions().getVerticalPanController());
            midiPanel.verticalPanWithRelativeLocations
                    .setSelected(options.getMidiOptions().isVerticalPanWithRelativeLocations());
            midiPanel.sendDepthMessage.setSelected(options.getMidiOptions().isSendDepthMessage());
            midiPanel.depthController.getValueFactory().setValue(options.getMidiOptions().getDepthController());
            midiPanel.depthWithRelativeLocations.setSelected(options.getMidiOptions().isDepthWithRelativeLocations());
            globalMusicPanel.maxQueueSize.getValueFactory().setValue(options.getMusicOptions().getMaxQueueSize());
            globalMusicPanel.timingModel.setValue(options.getMusicOptions().getTimingModel());
            initDefaultOptionsNode();
        });
    }

    private static class LongSpinnerValueFactory extends SpinnerValueFactory<Long> {
        private final long min;
        private final long max;
        private final long amountToStepBy;

        LongSpinnerValueFactory(long min, long max, long initialValue, long amountToStepBy) {
            this.min = min;
            this.max = max;
            this.amountToStepBy = amountToStepBy;

            setConverter(new StringConverter<>() {
                @Override
                public String toString(Long value) {
                    return value == null ? "" : value.toString();
                }

                @Override
                public Long fromString(String text) {
                    if (text == null || text.isBlank()) {
                        return initialValue;
                    }
                    try {
                        return Math.clamp(Long.parseLong(text.trim()), min, max);
                    } catch (NumberFormatException _) {
                        return getValue() != null ? getValue() : initialValue;
                    }
                }
            });

            setValue(Math.clamp(initialValue, min, max));
        }

        @Override
        public void decrement(int steps) {
            long current = getValue() != null ? getValue() : min;
            setValue(Math.clamp(current - (steps * amountToStepBy), min, max));
        }

        @Override
        public void increment(int steps) {
            long current = getValue() != null ? getValue() : min;
            setValue(Math.clamp(current + (steps * amountToStepBy), min, max));
        }
    }

}
