package org.roach.margia.view;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.roach.margia.command.Command;
import org.roach.margia.command.CommandCaretaker;
import org.roach.margia.controller.Musician;
import org.roach.margia.model.*;
import org.roach.margia.storage.Global;
import org.roach.margia.storage.Options;

import javafx.animation.*;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.*;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.*;
import javafx.scene.*;
import javafx.scene.canvas.Canvas;
import javafx.scene.input.*;
import javafx.scene.layout.Background;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.*;
import javafx.scene.text.*;
import javafx.scene.transform.Rotate;
import javafx.util.Duration;

/**
 * 3D GUI element that displays multiple {@link Musician Musicians} in a
 * {@link SubScene} with a 2D HUD overlay.
 */
public class AgentPanel extends Pane {
    int numMusicians;
    private final Map<Integer, MusicianComponent> musicianComponents = new TreeMap<>();
    private final List<Edge> edges = new ArrayList<>();
    private static final double K_REPULSION = 10000; // Repulsion constant
    private static final double K_SPRING = 0.13; // Spring constant
    static final double WORLD_HALF_EXTENT = 450.0; // Half-size of 3D simulation cube
    private int tickLengthMillis;

    private Point2D startSelection;
    private Point2D endSelection;
    private boolean isConnecting;
    private Point2D dragStart;
    private Point2D dragEnd;

    private List<MusicianComponent> copiedComponents;
    private MusicianComponentOptions copiedComponentOptions;
    private MusicianOptions copiedMusicianOptions;
    private static final Random RANDOM = new SecureRandom();

    private static final double SELECTION_LINE_WIDTH = 2.0;
    private static final double[] SELECTION_LINE_DASHES = { 10.0, 10.0 };
    private static final Font LOCK_FONT = Font.font("SansSerif", 14);

    private final ObservableList<Musician> selectedMusicians = FXCollections.observableArrayList();
    private final ObservableList<Musician> readOnlySelectedMusicians = FXCollections
            .unmodifiableObservableList(selectedMusicians);

    private final ObjectProperty<MusicianComponent> lastAddedAgent = new SimpleObjectProperty<>();
    private final ObjectProperty<MusicianComponent> lastRemovedAgent = new SimpleObjectProperty<>();
    private boolean isSyncingSelection = false;
    private final MouseHandler mouseHandler = new MouseHandler();

    private final List<Ripple> ripples = new ArrayList<>();

    // 3D Scene Graph & Camera Rig
    private final Group worldRoot = new Group();
    private final Group edgeLayer = new Group();
    private final Group nodeLayer = new Group();
    private final Group cameraPivot = new Group();
    private final Rotate cameraRotateX = new Rotate(-20, Rotate.X_AXIS);
    private final Rotate cameraRotateY = new Rotate(0, Rotate.Y_AXIS);
    private final PerspectiveCamera camera = new PerspectiveCamera(true);

    @FXML
    private Canvas backgroundCanvas;
    @FXML
    private Rectangle clipRect;
    private Timeline animationTimeline;

    private static final double DEFAULT_CAMERA_Z = CameraOptions.DEFAULT_ZOOM;
    private static final double DEFAULT_CAMERA_PITCH = CameraOptions.DEFAULT_PITCH;
    private static final double DEFAULT_CAMERA_YAW = CameraOptions.DEFAULT_YAW;
    private static final Point3D THREE_D_SWIRL_AXIS = new Point3D(0.35, 0.35, 1.0).normalize();

    private boolean autoOrbit = false;
    private boolean restoringCameraOptions;
    private boolean updatingCameraOptions;
    private Timeline cameraResetTimeline;
    private final Group boundsGuideLayer = new Group();
    private final Group rotationAxisLayer = new Group();

    /**
     * Constructor
     */
    public AgentPanel() {
        FXMLLoader fxmlLoader = new FXMLLoader(getClass().getResource("AgentPanel.fxml"));
        fxmlLoader.setRoot(this);
        fxmlLoader.setController(this);

        try {
            fxmlLoader.load();
        } catch (IOException e) {
            throw new RuntimeException("Failed to load AgentPanel.fxml", e);
        }

        this.backgroundProperty()
                .bind(Bindings.createObjectBinding(
                        () -> Background.fill(Options.getInstance().getUiOptions().backgroundColorProperty().get()),
                        Options.getInstance().getUiOptions().backgroundColorProperty()));
    }

    @FXML
    private void initialize() {
        setup3DScene();
        setupCameraOptionsPersistence();

        backgroundCanvas.widthProperty().bind(widthProperty());
        backgroundCanvas.heightProperty().bind(heightProperty());
        backgroundCanvas.setMouseTransparent(true);
        backgroundCanvas.toFront();

        clipRect.widthProperty().bind(widthProperty());
        clipRect.heightProperty().bind(heightProperty());

        widthProperty().addListener((_, _, newWidth) -> Global.setScreenWidth(newWidth.intValue()));
        heightProperty().addListener((_, _, newHeight) -> Global.setScreenHeight(newHeight.intValue()));

        setupMouseHandlers();

        Options.getInstance().getUiOptions().edgeLengthProperty().addListener((_, _, newVal) -> {
            int len = newVal.intValue();
            edges.forEach(edge -> edge.idealLength = len);
        });
        Options.getInstance().getMusicOptions().tempoProperty().addListener((_, _, newVal) -> {
            var tempo = newVal.intValue();
            if (tempo != 0) {
                this.tickLengthMillis = 60000 / (tempo * 24);
                MusicianComponent.setTickLengthMillis(tickLengthMillis);
            }
        });
        Options.getInstance().getUiOptions().threeDModeProperty().addListener((_, _, is3D) -> {
            Platform.runLater(() -> applyDimensionMode(is3D));
        });
        applyDimensionMode(Options.getInstance().getUiOptions().isThreeDMode());
    }

    private void applyDimensionMode(boolean is3D) {
        if (cameraResetTimeline != null) {
            cameraResetTimeline.stop();
        }
        applyCameraOptions(Options.getInstance().getUiOptions().getCameraOptions());
        if (is3D) {
            for (var mc : musicianComponents.values()) {
                var pos = mc.getPosition();
                if (Math.abs(pos.getZ()) < 0.01) {
                    double zNudge = RANDOM.nextDouble(-35.0, 35.0);
                    mc.getOptions().setPosition(new Point3D(pos.getX(), pos.getY(), zNudge));
                    mc.updateLocation();
                }
            }
        } else {
            autoOrbit = false;

            for (var mc : musicianComponents.values()) {
                var pos = mc.getPosition();
                mc.getOptions().setPosition(new Point3D(pos.getX(), pos.getY(), 0.0));
                mc.setVelocity(mc.getVelocity().getX(), mc.getVelocity().getY(), 0.0);
                mc.updateLocation();
            }
        }
    }

    private void setupCameraOptionsPersistence() {
        var uiOptions = Options.getInstance().getUiOptions();
        cameraPivot.translateXProperty().addListener((_, _, _) -> saveCameraOptions());
        cameraPivot.translateYProperty().addListener((_, _, _) -> saveCameraOptions());
        cameraPivot.translateZProperty().addListener((_, _, _) -> saveCameraOptions());
        cameraRotateX.angleProperty().addListener((_, _, _) -> saveCameraOptions());
        cameraRotateY.angleProperty().addListener((_, _, _) -> saveCameraOptions());
        camera.translateZProperty().addListener((_, _, _) -> saveCameraOptions());
        uiOptions.cameraOptionsProperty().addListener((_, _, newOptions) -> {
            if (!updatingCameraOptions && newOptions != null) {
                applyCameraOptions(newOptions);
            }
        });
    }

    private void saveCameraOptions() {
        var uiOptions = Options.getInstance().getUiOptions();
        if (restoringCameraOptions) {
            return;
        }

        CameraOptions savedOptions = new CameraOptions();
        savedOptions.setPivotPosition(new Point3D(cameraPivot.getTranslateX(), cameraPivot.getTranslateY(),
                uiOptions.isThreeDMode() ? cameraPivot.getTranslateZ()
                        : uiOptions.getCameraOptions().getPivotPosition().getZ()));
        if (uiOptions.isThreeDMode()) {
            savedOptions.setPitch(cameraRotateX.getAngle());
            savedOptions.setYaw(cameraRotateY.getAngle());
            savedOptions.setZoom(camera.getTranslateZ());
        } else {
            savedOptions.setPitch(uiOptions.getCameraOptions().getPitch());
            savedOptions.setYaw(uiOptions.getCameraOptions().getYaw());
            savedOptions.setZoom(camera.getTranslateZ());
        }

        updatingCameraOptions = true;
        try {
            uiOptions.setCameraOptions(savedOptions);
        } finally {
            updatingCameraOptions = false;
        }
    }

    private void applyCameraOptions(CameraOptions options) {
        if (options == null) {
            return;
        }
        restoringCameraOptions = true;
        try {
            Point3D pivot = options.getPivotPosition();
            cameraPivot.setTranslateX(pivot.getX());
            cameraPivot.setTranslateY(pivot.getY());
            if (Options.getInstance().getUiOptions().isThreeDMode()) {
                cameraPivot.setTranslateZ(pivot.getZ());
                cameraRotateX.setAngle(options.getPitch());
                cameraRotateY.setAngle(options.getYaw());
                camera.setTranslateZ(options.getZoom());
            } else {
                cameraPivot.setTranslateZ(0.0);
                cameraRotateX.setAngle(0.0);
                cameraRotateY.setAngle(0.0);
                camera.setTranslateZ(options.getZoom());
            }
        } finally {
            restoringCameraOptions = false;
        }
    }

    private void setup3DScene() {
        SubScene subScene;
        setFocusTraversable(true);

        buildBoundsGuide();
        buildRotationAxis();
        worldRoot.getChildren().addAll(boundsGuideLayer, rotationAxisLayer, edgeLayer, nodeLayer);

        // Lighting for 3D spheres and edges
        AmbientLight ambientLight = new AmbientLight(Color.color(0.32, 0.34, 0.40));
        PointLight keyLight = new PointLight(Color.color(1.0, 0.98, 0.94)); // Warm key
        keyLight.setTranslateX(-450);
        keyLight.setTranslateY(-550);
        keyLight.setTranslateZ(-850);
        PointLight rimLight = new PointLight(Color.color(0.45, 0.65, 1.0)); // Cool rim highlight
        rimLight.setTranslateX(550);
        rimLight.setTranslateY(450);
        rimLight.setTranslateZ(750);
        worldRoot.getChildren().addAll(ambientLight, keyLight, rimLight);

        // Orbital camera rig centered at (0, 0, 0)
        camera.setNearClip(1.0);
        camera.setFarClip(6000.0);
        camera.setTranslateZ(DEFAULT_CAMERA_Z);
        cameraPivot.getTransforms().addAll(cameraRotateY, cameraRotateX);
        cameraPivot.getChildren().add(camera);
        worldRoot.getChildren().add(cameraPivot);

        subScene = new SubScene(worldRoot, 800, 600, true, SceneAntialiasing.BALANCED);
        subScene.setCamera(camera);
        subScene.setFill(Color.TRANSPARENT);
        subScene.widthProperty().bind(widthProperty());
        subScene.heightProperty().bind(heightProperty());

        // Insert 3D SubScene behind the 2D HUD Canvas
        getChildren().add(0, subScene);
    }

    private void buildBoundsGuide() {
        boundsGuideLayer.getChildren().clear();
        double size = WORLD_HALF_EXTENT * 2.0;

        // Wireframe bounding cube showing physics limits
        Box cage = new Box(size, size, size);
        cage.setDrawMode(DrawMode.LINE);
        cage.setCullFace(CullFace.NONE);
        PhongMaterial cageMat = new PhongMaterial(Color.color(1.0, 1.0, 1.0, 0.14));
        cage.setMaterial(cageMat);

        // Faint floor grid at the bottom of the bounding cube (Y = +WORLD_HALF_EXTENT)
        Group floorGrid = new Group();
        PhongMaterial gridMat = new PhongMaterial(Color.color(1.0, 1.0, 1.0, 0.10));
        int divisions = 8;
        double step = size / divisions;
        for (int i = 0; i <= divisions; i++) {
            double offset = -WORLD_HALF_EXTENT + i * step;

            Cylinder lineX = new Cylinder(0.6, size);
            lineX.setMaterial(gridMat);
            lineX.setRotationAxis(Rotate.Z_AXIS);
            lineX.setRotate(90);
            lineX.setTranslateY(WORLD_HALF_EXTENT);
            lineX.setTranslateZ(offset);

            Cylinder lineZ = new Cylinder(0.6, size);
            lineZ.setMaterial(gridMat);
            lineZ.setRotationAxis(Rotate.X_AXIS);
            lineZ.setRotate(90);
            lineZ.setTranslateY(WORLD_HALF_EXTENT);
            lineZ.setTranslateX(offset);

            floorGrid.getChildren().addAll(lineX, lineZ);
        }

        boundsGuideLayer.getChildren().addAll(cage, floorGrid);
        boundsGuideLayer.setMouseTransparent(true);
        var uiOpts = Options.getInstance().getUiOptions();
        boundsGuideLayer.visibleProperty().bind(uiOpts.threeDModeProperty().and(uiOpts.showGuidelinesProperty()));
    }

    private void buildRotationAxis() {
        Cylinder axis = new Cylinder(2.0, WORLD_HALF_EXTENT * 2.4);
        axis.setMaterial(new PhongMaterial(Color.color(1.0, 0.68, 0.12, 0.8)));
        Point3D yAxis = new Point3D(0, 1, 0);
        Point3D rotationAxis = yAxis.crossProduct(THREE_D_SWIRL_AXIS);
        double angle = Math.toDegrees(Math.acos(yAxis.dotProduct(THREE_D_SWIRL_AXIS)));
        axis.setRotationAxis(rotationAxis);
        axis.setRotate(angle);
        rotationAxisLayer.getChildren().add(axis);
        rotationAxisLayer.setMouseTransparent(true);
        var uiOpts = Options.getInstance().getUiOptions();
        rotationAxisLayer.visibleProperty().bind(uiOpts.threeDModeProperty().and(uiOpts.showRotationAxisProperty()));
    }

    void init() {
        var defTempo = Options.getInstance().getMusicOptions().getTempo();
        this.tickLengthMillis = 60000 / (defTempo * 24);
        this.numMusicians = MusicianList.getInstance().numMusicians();
        this.musicianComponents.clear();

        nodeLayer.getChildren().clear();
        edgeLayer.getChildren().clear();
    }

    void initMusicians() {
        for (var musician : MusicianList.getInstance().getMusicians().values()) {
            addMusicianComponent(musician);
        }

        calcEdges();

        if (animationTimeline != null) {
            animationTimeline.stop();
        }
        animationTimeline = new Timeline(new KeyFrame(Duration.millis(20), _ -> onAnimationTick()));
        animationTimeline.setCycleCount(Animation.INDEFINITE);
        animationTimeline.play();
    }

    private MusicianComponent addMusicianComponent(Musician musician) {
        return addMusicianComponent(musician, null);
    }

    private MusicianComponent addMusicianComponent(Musician musician, Point3D initialPos) {
        var n = new MusicianComponent(musician);
        n.setOnNotePlayedCallback(this::spawnRipple);
        var compOptions = n.getOptions();

        if (initialPos != null) {
            compOptions.setPosition(initialPos);
            n.updateLocation();
        } else if (compOptions.getPosition().equals(Point3D.ZERO)) {
            boolean is3D = Options.getInstance().getUiOptions().isThreeDMode();
            if (is3D) {
                int spawnSpan = (int) (WORLD_HALF_EXTENT * 0.6);
                compOptions.setPosition(new Point3D(RANDOM.nextInt(-spawnSpan, spawnSpan + 1),
                        RANDOM.nextInt(-spawnSpan, spawnSpan + 1), RANDOM.nextInt(-spawnSpan, spawnSpan + 1)));
            } else {
                compOptions.setPosition(new Point3D(RANDOM.nextInt((int) -getWidth() / 2, (int) getWidth() / 2),
                        RANDOM.nextInt((int) -getHeight() / 2, (int) getHeight() / 2), 0));
            }
            n.updateLocation();
        }

        musicianComponents.put(musician.getId(), n);
        Platform.runLater(() -> {
            if (!nodeLayer.getChildren().contains(n)) {
                nodeLayer.getChildren().add(n);
            }
        });
        numMusicians = musicianComponents.size();
        lastAddedAgent.set(n);
        return n;
    }

    private void onAnimationTick() {
        updatePhysics();
        updateEdges3D();

        if (Options.getInstance().getUiOptions().isAnimateBackground()) {
            ripples.removeIf(ripple -> !ripple.update());
        } else if (!ripples.isEmpty()) {
            ripples.clear();
        }

        drawOverlayHUD();

        if (autoOrbit && Options.getInstance().getUiOptions().isThreeDMode()) {
            cameraRotateY.setAngle((cameraRotateY.getAngle() + 0.25) % 360.0);
        }
    }

    private void spawnRipple(MusicianComponent mc, Color color) {
        if (!Options.getInstance().getUiOptions().isAnimateBackground()) {
            return;
        }
        double screenSpan = Math.max(getWidth(), getHeight());
        if (screenSpan <= 0) {
            return;
        }
        if (ripples.size() >= Options.getInstance().getUiOptions().getMaxActiveRipples()) {
            ripples.remove(0);
        }
        var center = mc.getCenter();
        double startRadius = mc.getRadius() * 0.9;
        double maxRadius = screenSpan * Options.getInstance().getUiOptions().getRippleScreenFraction();
        ripples.add(new Ripple(center, startRadius, maxRadius, color));
    }

    private void updateEdges3D() {
        synchronized (edges) {
            for (Edge edge : edges) {
                edge.updateTransform();
            }
        }
    }

    /**
     * Renders 2D HUD elements (perspective ripples, ID numbers, status badges,
     * selection boxes, and connection drag lines) onto the transparent top Canvas.
     */
    private void drawOverlayHUD() {
        double w = backgroundCanvas.getWidth();
        double h = backgroundCanvas.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        var gc = backgroundCanvas.getGraphicsContext2D();
        gc.clearRect(0, 0, w, h);

        if (!ripples.isEmpty()) {
            gc.save();
            gc.setLineDashes();

            double fovRad = Math.toRadians(camera.getFieldOfView());
            double focalLength = (h / 2.0) / Math.tan(fovRad / 2.0);

            ripples.stream().filter(r -> r.opacity() > 0.005).forEach(ripple -> {
                Point3D camSpace = camera.sceneToLocal(worldRoot.localToScene(ripple.center));
                if (camSpace == null || camSpace.getZ() <= camera.getNearClip()) {
                    return;
                }

                double perspectiveScale = focalLength / camSpace.getZ();
                double screenX = (w / 2.0) + camSpace.getX() * perspectiveScale;
                double screenY = (h / 2.0) + camSpace.getY() * perspectiveScale;
                double screenRadius = ripple.radius * perspectiveScale;

                if (screenRadius <= 0.5) {
                    return;
                }

                gc.setStroke(ripple.color.deriveColor(0, 1.0, 1.0, ripple.opacity()));
                gc.setLineWidth(2.2 * Math.clamp(perspectiveScale, 0.4, 2.5));
                gc.strokeOval(screenX - screenRadius, screenY - screenRadius, screenRadius * 2.0, screenRadius * 2.0);
            });
            gc.restore();
        }

        if (MusicianComponent.isShowNumbers()) {
            gc.save();
            for (var mc : musicianComponents.values()) {
                Point2D screenPos = projectToOverlay(mc);
                if (screenPos == null) {
                    continue;
                }
                double radius = mc.getRadius();
                var font = Font.font("Serif", FontWeight.BOLD, Math.max(10.0, 12.0 * radius / 20.0));
                String idText = Integer.toString(mc.getMusician().getId());

                var textHelper = new Text(idText);
                textHelper.setFont(font);
                var bounds = textHelper.getLayoutBounds();

                double textX = screenPos.getX() - bounds.getWidth() / 2.0;
                double textY = screenPos.getY() + bounds.getHeight() / 4.0;

                gc.setFill(Color.color(0, 0, 0, 0.75));
                gc.fillOval(textX - 2.0, textY - bounds.getHeight() + 2.0, bounds.getWidth() + 4.0,
                        bounds.getHeight() + 2.0);

                gc.setFont(font);
                gc.setFill(Color.WHITE);
                gc.fillText(idText, textX, textY);

                String status = "";
                if (mc.isLocked()) {
                    status += "🔒";
                }
                if (!mc.getMusician().isListening()) {
                    status += "🎤\u033D";
                }
                if (!status.isEmpty()) {
                    gc.setFont(LOCK_FONT);
                    gc.setFill(Color.YELLOW);
                    gc.fillText(status, screenPos.getX() - radius * 0.7, screenPos.getY() + radius * 0.9);
                }
            }
            gc.restore();
        }

        // 3. Draw active connection preview line
        if (startSelection != null && endSelection != null) {
            gc.save();
            gc.setStroke(Color.RED);
            gc.setLineWidth(SELECTION_LINE_WIDTH);
            gc.setLineDashes(SELECTION_LINE_DASHES);
            gc.strokeLine(startSelection.getX(), startSelection.getY(), endSelection.getX(), endSelection.getY());
            gc.restore();
        }

        // 4. Draw multi-select rubber-band rectangle
        if (dragStart != null && dragEnd != null) {
            gc.save();
            gc.setStroke(Color.YELLOW);
            gc.setLineWidth(SELECTION_LINE_WIDTH);
            gc.setLineDashes(SELECTION_LINE_DASHES);
            var rect = makeSelectionRectangle(dragStart, dragEnd);
            gc.strokeRect(rect.getMinX(), rect.getMinY(), rect.getWidth(), rect.getHeight());
            gc.restore();
        }
    }

    private Point2D projectToOverlay(MusicianComponent mc) {
        return projectWorldToCanvas(mc.getCenter());
    }

    /**
     * Projects a 3D point in worldRoot space into exact 2D pixel coordinates on
     * backgroundCanvas, accounting for the PerspectiveCamera's field of view and
     * depth divide.
     */
    private Point2D projectWorldToCanvas(Point3D worldPoint) {
        double w = backgroundCanvas.getWidth();
        double h = backgroundCanvas.getHeight();
        if (w <= 0 || h <= 0) {
            return null;
        }

        // Transform world point into camera-local space (camera looks down +Z from
        // origin)
        Point3D camSpace = camera.sceneToLocal(worldRoot.localToScene(worldPoint));
        if (camSpace == null || camSpace.getZ() <= camera.getNearClip()) {
            return null; // Behind camera or clipped
        }

        // Compute exact focal length from SubScene height and camera vertical FOV
        double fovRad = Math.toRadians(camera.getFieldOfView());
        double focalLength = (h / 2.0) / Math.tan(fovRad / 2.0);
        double scale = focalLength / camSpace.getZ();

        double screenX = (w / 2.0) + camSpace.getX() * scale;
        double screenY = (h / 2.0) + camSpace.getY() * scale;
        return new Point2D(screenX, screenY);
    }

    /**
     * Smoothly animates the 3D camera back to its default angle, pan target, and
     * zoom.
     */
    public void resetCamera() {
        if (!Options.getInstance().getUiOptions().isThreeDMode()) {
            return;
        }
        autoOrbit = false;
        if (cameraResetTimeline != null) {
            cameraResetTimeline.stop();
        }
        cameraResetTimeline = new Timeline(new KeyFrame(Duration.millis(350),
                new KeyValue(cameraPivot.translateXProperty(), 0.0, Interpolator.EASE_BOTH),
                new KeyValue(cameraPivot.translateYProperty(), 0.0, Interpolator.EASE_BOTH),
                new KeyValue(cameraPivot.translateZProperty(), 0.0, Interpolator.EASE_BOTH),
                new KeyValue(cameraRotateX.angleProperty(), DEFAULT_CAMERA_PITCH, Interpolator.EASE_BOTH),
                new KeyValue(cameraRotateY.angleProperty(), DEFAULT_CAMERA_YAW, Interpolator.EASE_BOTH),
                new KeyValue(camera.translateZProperty(), DEFAULT_CAMERA_Z, Interpolator.EASE_BOTH)));
        cameraResetTimeline.play();
    }

    /**
     * Toggles gentle continuous Y-axis camera rotation in 3D mode.
     */
    public void toggleAutoOrbit() {
        if (!Options.getInstance().getUiOptions().isThreeDMode()) {
            return;
        }
        autoOrbit = !autoOrbit;
    }

    private void calcEdges() {
        synchronized (edges) {
            edges.forEach(e -> edgeLayer.getChildren().remove(e.group));
            edges.clear();
            for (var musEntry : MusicianList.getInstance().getMusicians().entrySet()) {
                var id = musEntry.getKey();
                var mus = musEntry.getValue();
                for (var peerId : mus.peerIds()) {
                    var sourceComp = musicianComponents.get(id);
                    var targetComp = musicianComponents.get(peerId);
                    if (sourceComp != null && targetComp != null) {
                        addEdgeInternal(sourceComp, targetComp, Options.getInstance().getUiOptions().getEdgeLength());
                    }
                }
            }
        }
    }

    private void addEdgeInternal(MusicianComponent source, MusicianComponent target, double idealLength) {
        var edge = new Edge(source, target, idealLength);
        edges.add(edge);
        edgeLayer.getChildren().add(edge.group);
    }

    private void updatePhysics() {
        musicianComponents.values().forEach(MusicianComponent::resetForce);
        // Repulsive forces between ALL pairs of nodes in 3D (O(N^2))
        var nodes = new ArrayList<>(musicianComponents.values());
        for (int i = 0; i < nodes.size(); i++) {
            var n1 = nodes.get(i);
            for (int j = i + 1; j < nodes.size(); j++) {
                var n2 = nodes.get(j);
                Point3D diff = n1.getCenter().subtract(n2.getCenter());
                double distance = diff.magnitude();
                if (distance < 0.001) {
                    continue;
                }
                Point3D unitVec = diff.normalize();
                double force = K_REPULSION / (distance * distance);
                Point3D forceVec = unitVec.multiply(force);
                n1.setForce(n1.getForce().add(forceVec));
                n2.setForce(n2.getForce().subtract(forceVec));
            }
        }
        // Spring forces along edges in 3D
        synchronized (edges) {
            for (var edge : edges) {
                MusicianComponent n1 = edge.source;
                MusicianComponent n2 = edge.target;
                Point3D diff = n1.getCenter().subtract(n2.getCenter());
                double distance = diff.magnitude();
                if (distance < 0.001) {
                    continue;
                }
                Point3D unitVec = diff.normalize();
                double displacement = distance - edge.idealLength;
                double force = K_SPRING * displacement;
                Point3D forceVec = unitVec.multiply(force);
                n1.setForce(n1.getForce().subtract(forceVec));
                n2.setForce(n2.getForce().add(forceVec));
            }
        }

        // Central gravity toward (0,0,0) and orbital wind around its rotation axis.
        boolean is3D = Options.getInstance().getUiOptions().isThreeDMode();
        Point3D swirlAxis = is3D ? THREE_D_SWIRL_AXIS : new Point3D(0, 0, 1);

        for (var n1 : nodes) {
            Point3D radialVec = n1.getCenter();
            double dist = radialVec.magnitude();
            if (dist < 0.001) {
                continue;
            }

            double gravity = Options.getInstance().getUiOptions().getGravity();
            double force = n1.getMass() * gravity / dist;
            Point3D forceVec = radialVec.multiply(force);
            n1.setForce(n1.getForce().subtract(forceVec));

            // Cross swirlAxis (0,0,1) with radialVec (x,y,z) -> (-y, x, 0) (clockwise in
            // screen XY)
            Point3D tangent = swirlAxis.crossProduct(radialVec);
            if (tangent.magnitude() > 0.001) {
                Point3D windVec = tangent.normalize().multiply(Options.getInstance().getUiOptions().getWindSpeed());
                n1.setForce(n1.getForce().add(windVec));
            }
        }

        // Update velocities and positions
        for (MusicianComponent node : nodes) {
            node.applyForces();
            if (is3D)
                node.clampPosition(WORLD_HALF_EXTENT);
            else {
                var options = node.getOptions();
                var pos = options.getPosition();
                options.setPosition(new Point3D(Math.clamp(pos.getX(), -getWidth() / 2, getWidth() / 2),
                        Math.clamp(pos.getY(), -getHeight() / 2, getHeight() / 2), 0));
                node.updatePosition();
            }
        }
        if (Options.getInstance().getMidiOptions().isSendPanMessage()) {
            Options.getInstance().getUiOptions().getMusicianComponents().values().stream()
                    .map(mc -> mc.getPosition().getX()).min(Double::compare).ifPresent(Global::setMinComponentX);
            Options.getInstance().getUiOptions().getMusicianComponents().values().stream()
                    .map(mc -> mc.getPosition().getX()).max(Double::compare).ifPresent(Global::setMaxComponentX);
        }
        if (Options.getInstance().getMidiOptions().isSendVerticalPanMessage()
                && Options.getInstance().getMidiOptions().isVerticalPanWithRelativeLocations()) {
            Options.getInstance().getUiOptions().getMusicianComponents().values().stream()
                    .map(mc -> mc.getPosition().getY()).min(Double::compare).ifPresent(Global::setMinComponentY);
            Options.getInstance().getUiOptions().getMusicianComponents().values().stream()
                    .map(mc -> mc.getPosition().getY()).max(Double::compare).ifPresent(Global::setMaxComponentY);
        }
        if (Options.getInstance().getUiOptions().isThreeDMode()
                && Options.getInstance().getMidiOptions().isSendDepthMessage()
                && Options.getInstance().getMidiOptions().isDepthWithRelativeLocations()) {
            Options.getInstance().getUiOptions().getMusicianComponents().values().stream()
                    .map(mc -> mc.getPosition().getZ()).min(Double::compare).ifPresent(Global::setMinComponentZ);
            Options.getInstance().getUiOptions().getMusicianComponents().values().stream()
                    .map(mc -> mc.getPosition().getZ()).max(Double::compare).ifPresent(Global::setMaxComponentZ);
        }
    }

    private void setupMouseHandlers() {
        setOnMousePressed(mouseHandler::mousePressed);
        setOnMouseDragged(mouseHandler::mouseDragged);
        setOnMouseReleased(mouseHandler::mouseReleased);
        setOnMouseMoved(mouseHandler::mouseMoved);
        setOnScroll(mouseHandler::mouseScrolled);
        setOnKeyPressed(mouseHandler::keyPressed);
    }

    private class MouseHandler {
        private MusicianComponent source;
        private Point2D lastMousePos;
        private boolean isOrbiting = false;
        private boolean isPanning = false;
        private boolean isSelecting = false;
        private boolean isMoving = false;
        private boolean ignoreLeftAction = false;
        private MusicianComponent pressedComponent;
        private final Map<MusicianComponent, MoveSnapshot> moveSnapshots = new IdentityHashMap<>();

        private record MoveSnapshot(Point3D position, boolean locked) {
        }

        void mousePressed(MouseEvent e) {
            requestFocus();
            lastMousePos = new Point2D(e.getX(), e.getY());
            ignoreLeftAction = false;
            pressedComponent = null;
            isSelecting = false;
            isMoving = false;
            moveSnapshots.clear();
            boolean is3D = Options.getInstance().getUiOptions().isThreeDMode();

            if (e.getButton() == MouseButton.MIDDLE
                    || (e.getButton() == MouseButton.PRIMARY && e.isControlDown() && findMusicianAt(e) == null)) {
                isPanning = true;
                autoOrbit = false;
                setCursor(Cursor.MOVE);
                return;
            }

            if (is3D && (e.getButton() == MouseButton.SECONDARY
                    || (e.getButton() == MouseButton.PRIMARY && e.isAltDown()))) {
                isOrbiting = true;
                autoOrbit = false;
                setCursor(Cursor.CLOSED_HAND);
                return;
            }

            if (e.getButton() == MouseButton.PRIMARY) {
                if (!is3D && e.isAltDown()) {
                    ignoreLeftAction = true;
                } else {
                    leftMouseButtonPressed(e);
                }
            }
        }

        void mouseScrolled(ScrollEvent e) {
            boolean is3D = Options.getInstance().getUiOptions().isThreeDMode();
            double step = e.getDeltaY() > 0 ? 15.0 : -15.0;

            // If Shift + Scroll in 3D mode with selected musicians, nudge all selected
            // nodes along depth
            if (is3D && e.isShiftDown() && !selectedMusicians.isEmpty()) {
                Point3D worldDelta = cameraPivot.localToParent(new Point3D(0, 0, step)).subtract(
                        cameraPivot.getTranslateX(), cameraPivot.getTranslateY(), cameraPivot.getTranslateZ());
                for (var mc : musicianComponents.values()) {
                    if (mc.isSelected()) {
                        var mcOpts = mc.getOptions();
                        mcOpts.setLocked(false);
                        mcOpts.setPosition(mcOpts.getPosition().add(worldDelta));
                        mc.updateLocation();
                        mcOpts.setLocked(true);
                    }
                }
                e.consume();
                return;
            }

            // Otherwise zoom the camera
            double zoomFactor = e.getDeltaY() > 0 ? 0.9 : 1.1;
            double newZ = Math.clamp(camera.getTranslateZ() * zoomFactor, -3500.0, -150.0);
            camera.setTranslateZ(newZ);
        }

        private void leftMouseButtonPressed(MouseEvent e) {
            if (e.isAltDown()) {
                return;
            }

            var mc = findMusicianAt(e);
            if (e.isShiftDown()) {
                if (mc != null) {
                    if (source != null && source != mc) {
                        source.setSelected(false);
                    }
                    source = mc;
                    mc.setSelected(true);
                    isConnecting = true;
                    startSelection = projectToOverlay(mc);
                    setCursor(Cursor.CROSSHAIR);
                }
                return;
            }

            if (mc != null) {
                pressedComponent = mc;
                setCursor(Cursor.MOVE);
                return;
            }

            if (e.isControlDown() || e.isMetaDown()) {
                return;
            }

            isSelecting = true;
            dragStart = new Point2D(e.getX(), e.getY());
            dragEnd = null;
        }

        /**
         * Uses JavaFX 3D raycasting (PickResult) to find the clicked MusicianComponent.
         */
        private MusicianComponent findMusicianAt(MouseEvent e) {
            PickResult pick = e.getPickResult();
            if (pick == null) {
                return null;
            }
            Node picked = pick.getIntersectedNode();
            while (picked != null) {
                if (picked instanceof MusicianComponent mc) {
                    return mc;
                }
                picked = picked.getParent();
            }
            return null;
        }

        void mouseReleased(MouseEvent e) {
            if (isOrbiting || isPanning) {
                isOrbiting = false;
                isPanning = false;
                setCursor(Cursor.DEFAULT);
                return;
            }
            if (e.getButton() == MouseButton.PRIMARY) {
                leftMouseButtonReleased(e);
            } else {
                resetInteraction();
            }
        }

        private void leftMouseButtonReleased(MouseEvent e) {
            if (ignoreLeftAction) {
                resetInteraction();
                return;
            }

            if (isConnecting) {
                handleMusicianConnection(findMusicianAt(e));
                resetInteraction();
                return;
            }

            if (isSelecting) {
                if (dragStart != null && dragEnd != null) {
                    var rectangle = makeSelectionRectangle(dragStart, dragEnd);
                    var selectedComponents = getComponentsInRectangle(rectangle);
                    deselectAllMusicians();
                    handleMultipleSelection(selectedComponents);
                } else {
                    deselectAllMusicians();
                }
                dragStart = null;
                dragEnd = null;
                isSelecting = false;
                resetInteraction();
                return;
            }

            if (isMoving) {
                finishMove();
                resetInteraction();
                return;
            }

            var mc = findMusicianAt(e);
            if (mc != null) {
                if (e.isControlDown() || e.isMetaDown()) {
                    mc.setSelected(!mc.isSelected());
                } else {
                    deselectAll();
                    mc.setSelected(true);
                }
                notifyListenersOfSelection();
            }
            resetInteraction();
        }

        private void handleMultipleSelection(List<MusicianComponent> currentlySelectedMusicians) {
            currentlySelectedMusicians.forEach(mc -> mc.setSelected(true));
            notifyListenersOfSelection();
        }

        private void prepareMove() {
            if (isMoving) {
                return;
            }
            isMoving = true;

            if (pressedComponent != null && !pressedComponent.isSelected()) {
                musicianComponents.values().forEach(mc -> mc.setSelected(false));
                pressedComponent.setSelected(true);
            }

            for (MusicianComponent mc : musicianComponents.values()) {
                if (mc.isSelected()) {
                    var options = mc.getOptions();
                    moveSnapshots.put(mc, new MoveSnapshot(options.getPosition(), options.isLocked()));
                    mc.setLocked(true);
                }
            }
            notifyListenersOfSelection();
        }

        private void moveSelectedMusicians(double dx, double dy, boolean moveAlongDepth) {
            if (moveSnapshots.isEmpty()) {
                return;
            }

            MusicianComponent reference = moveSnapshots.keySet().iterator().next();
            double h = backgroundCanvas.getHeight();
            double fovRad = Math.toRadians(camera.getFieldOfView());
            double focalLength = (h > 0) ? (h / 2.0) / Math.tan(fovRad / 2.0) : Math.abs(camera.getTranslateZ());
            Point3D nodeInCam = camera.sceneToLocal(worldRoot.localToScene(reference.getCenter()));
            double distanceScale = (nodeInCam != null && nodeInCam.getZ() > camera.getNearClip())
                    ? (nodeInCam.getZ() / focalLength)
                    : (Math.abs(camera.getTranslateZ()) / DEFAULT_CAMERA_Z);

            Point3D camOrigin = worldRoot.sceneToLocal(camera.localToScene(Point3D.ZERO));
            Point3D camRight = worldRoot.sceneToLocal(camera.localToScene(1, 0, 0)).subtract(camOrigin).normalize();
            Point3D camDown = worldRoot.sceneToLocal(camera.localToScene(0, 1, 0)).subtract(camOrigin).normalize();
            Point3D camFwd = worldRoot.sceneToLocal(camera.localToScene(0, 0, 1)).subtract(camOrigin).normalize();

            boolean depthMove = moveAlongDepth && Options.getInstance().getUiOptions().isThreeDMode();
            Point3D worldDelta = depthMove ? camFwd.multiply(-dy * distanceScale)
                    : camRight.multiply(dx * distanceScale).add(camDown.multiply(dy * distanceScale));

            for (var entry : moveSnapshots.entrySet()) {
                var mc = entry.getKey();
                var options = mc.getOptions();
                options.setPosition(options.getPosition().add(worldDelta));
                mc.updateLocation();
            }
        }

        private void finishMove() {
            List<Command> undoCommands = new ArrayList<>();
            boolean moved = false;

            for (var entry : moveSnapshots.entrySet()) {
                var mc = entry.getKey();
                var snapshot = entry.getValue();
                var options = mc.getOptions();
                Point3D endPos = options.getPosition();
                options.setLocked(true);

                if (!snapshot.position().equals(endPos)) {
                    moved = true;
                    undoCommands.add(
                            new MoveMusicianCommand(mc.getMusician().getId(), snapshot.position(), snapshot.locked()));
                }
            }

            if (moved) {
                List<Command> redoCommands = new ArrayList<>();
                for (var entry : moveSnapshots.entrySet()) {
                    var mc = entry.getKey();
                    var snapshot = entry.getValue();
                    var options = mc.getOptions();
                    if (!snapshot.position().equals(options.getPosition())) {
                        redoCommands
                                .add(new MoveMusicianCommand(mc.getMusician().getId(), options.getPosition(), true));
                    }
                }
                Command redoCommand = _ -> {
                    for (var command : redoCommands) {
                        command.execute(true);
                    }
                };
                CommandCaretaker.pushStack(new Memento(redoCommand, undoCommands));
            }
            moveSnapshots.clear();
            setCursor(Cursor.DEFAULT);
        }

        private void resetInteraction() {
            isOrbiting = false;
            isPanning = false;
            isSelecting = false;
            isMoving = false;
            isConnecting = false;
            source = null;
            startSelection = null;
            endSelection = null;
            ignoreLeftAction = false;
            pressedComponent = null;
            moveSnapshots.clear();
            setCursor(Cursor.DEFAULT);
        }

        private void handleMusicianConnection(MusicianComponent target) {
            if (isConnecting && target != null && !target.equals(source)) {
                isConnecting = false;
                new ToggleEdgeCommand(source.getMusician().getId(), target.getMusician().getId(),
                        UiOptions.DEFAULT_EDGE_LENGTH).execute();
                source.setSelected(false);
                this.source = null;
                startSelection = null;
                endSelection = null;
                AgentPanel.this.setCursor(Cursor.DEFAULT);
            } else {
                isConnecting = false;
                if (source != null) {
                    source.setSelected(false);
                }
                this.source = null;
                startSelection = null;
                endSelection = null;
                AgentPanel.this.setCursor(Cursor.DEFAULT);
            }
        }

        void mouseDragged(MouseEvent e) {
            double dx = e.getX() - lastMousePos.getX();
            double dy = e.getY() - lastMousePos.getY();
            lastMousePos = new Point2D(e.getX(), e.getY());

            if (isOrbiting) {
                cameraRotateY.setAngle(cameraRotateY.getAngle() + dx * 0.35);
                cameraRotateX.setAngle(Math.clamp(cameraRotateX.getAngle() - dy * 0.35, -89.0, 89.0));
                return;
            }

            if (isPanning) {
                boolean is3D = Options.getInstance().getUiOptions().isThreeDMode();
                if (is3D) {
                    double distanceScale = Math.abs(camera.getTranslateZ()) / 950.0;
                    Point3D localPan = new Point3D(-dx * distanceScale, -dy * distanceScale, 0);
                    Point3D worldPan = cameraPivot.localToParent(localPan).subtract(cameraPivot.getTranslateX(),
                            cameraPivot.getTranslateY(), cameraPivot.getTranslateZ());
                    cameraPivot.setTranslateX(Math.clamp(cameraPivot.getTranslateX() + worldPan.getX(), -800, 800));
                    cameraPivot.setTranslateY(Math.clamp(cameraPivot.getTranslateY() + worldPan.getY(), -800, 800));
                    cameraPivot.setTranslateZ(Math.clamp(cameraPivot.getTranslateZ() + worldPan.getZ(), -800, 800));
                } else {
                    cameraPivot.setTranslateX(Math.clamp(cameraPivot.getTranslateX() - dx, -800, 800));
                    cameraPivot.setTranslateY(Math.clamp(cameraPivot.getTranslateY() - dy, -800, 800));
                }
                return;
            }

            if (isConnecting) {
                if (source != null) {
                    startSelection = projectToOverlay(source);
                }
                endSelection = new Point2D(e.getX(), e.getY());
                return;
            }

            if (pressedComponent != null) {
                prepareMove();
                moveSelectedMusicians(dx, dy, e.isControlDown() || e.isMetaDown());
                return;
            }

            if (isSelecting) {
                dragEnd = new Point2D(e.getX(), e.getY());
            }
        }

        void mouseMoved(MouseEvent e) {
            if (isConnecting) {
                if (source != null) {
                    startSelection = projectToOverlay(source);
                }
                endSelection = new Point2D(e.getX(), e.getY());
            }
        }

        private List<MusicianComponent> getComponentsInRectangle(Bounds targetRect) {
            List<MusicianComponent> componentsInArea = new ArrayList<>();
            for (MusicianComponent mc : musicianComponents.values()) {
                Point2D screenPos = projectToOverlay(mc);
                if (screenPos != null && targetRect.contains(screenPos)) {
                    componentsInArea.add(mc);
                }
            }
            return componentsInArea;
        }

        private void deselectAllMusicians() {
            musicianComponents.values().forEach(mc -> mc.setSelected(false));
            notifyListenersOfSelection();
        }

        void keyPressed(KeyEvent e) {
            if (e.getCode() == KeyCode.TAB && !e.isControlDown() && !e.isAltDown() && !e.isMetaDown()) {
                selectNextMusician(e.isShiftDown());
                e.consume();
                return;
            }
            if (!Options.getInstance().getUiOptions().isThreeDMode()) {
                return;
            }
            switch (e.getCode()) {
            case KeyCode kc when (kc == KeyCode.HOME || kc == KeyCode.R) && (!e.isControlDown() && !e.isMetaDown()) -> {
                resetCamera();
                e.consume();
            }
            case KeyCode kc when kc == KeyCode.O && (!e.isControlDown() && !e.isMetaDown()) -> {
                toggleAutoOrbit();
                e.consume();
            }
            case EQUALS, PLUS, ADD -> {
                camera.setTranslateZ(Math.clamp(camera.getTranslateZ() * 0.9, -3500.0, -150.0));
                e.consume();
            }
            case MINUS, SUBTRACT -> {
                camera.setTranslateZ(Math.clamp(camera.getTranslateZ() * 1.1, -3500.0, -150.0));
                e.consume();
            }
            case KeyCode kc when kc == KeyCode.LEFT && (e.isAltDown() || selectedMusicians.isEmpty()) -> {
                autoOrbit = false;
                cameraRotateY.setAngle(cameraRotateY.getAngle() - 5.0);
                e.consume();
            }
            case KeyCode kc when kc == KeyCode.RIGHT && (e.isAltDown() || selectedMusicians.isEmpty()) -> {
                autoOrbit = false;
                cameraRotateY.setAngle(cameraRotateY.getAngle() + 5.0);
                e.consume();
            }
            case KeyCode kc when kc == KeyCode.UP && (e.isAltDown() || selectedMusicians.isEmpty()) -> {
                autoOrbit = false;
                cameraRotateX.setAngle(Math.clamp(cameraRotateX.getAngle() + 5.0, -89.0, 89.0));
                e.consume();
            }
            case KeyCode kc when kc == KeyCode.DOWN && (e.isAltDown() || selectedMusicians.isEmpty()) -> {
                autoOrbit = false;
                cameraRotateX.setAngle(Math.clamp(cameraRotateX.getAngle() - 5.0, -89.0, 89.0));
                e.consume();
            }
            default -> {
                // Let other keys bubble up to MargiaWindow shortcuts
            }
            }
        }
    }

    /**
     * 3D Edge composed of a Cylinder shaft and a custom Cone arrowhead.
     */
    static class Edge {
        private static final int NUM_SEGMENTS = 8;
        private static final double SHAFT_RADIUS = 1.2;
        private static final double ARROW_HEIGHT = 11.0;

        private final MusicianComponent source;
        private final MusicianComponent target;
        double idealLength;

        final Group group = new Group();
        private final Cylinder[] segments = new Cylinder[NUM_SEGMENTS];
        private final MeshView arrowHead;
        private final PhongMaterial material = new PhongMaterial();

        Edge(MusicianComponent source, MusicianComponent target, double idealLength) {
            this.source = source;
            this.target = target;
            this.idealLength = idealLength;

            for (int i = 0; i < NUM_SEGMENTS; i++) {
                Cylinder seg = new Cylinder(SHAFT_RADIUS, 10.0);
                seg.setMaterial(material);
                segments[i] = seg;
                group.getChildren().add(seg);
            }

            arrowHead = createConeMesh(4.5f, (float) ARROW_HEIGHT, 8);
            arrowHead.setMaterial(material);

            group.setMouseTransparent(true);
            group.getChildren().add(arrowHead);
            updateTransform();
        }

        void updateTransform() {
            Color edgeColor = source.getColor();
            material.setDiffuseColor(edgeColor);
            material.setSpecularColor(edgeColor.brighter());

            Point3D start = source.getCenter();
            Point3D end = target.getCenter();
            Point3D diff = end.subtract(start);
            double totalDist = diff.magnitude();
            double targetRadius = target.getRadius();

            if (totalDist <= targetRadius + ARROW_HEIGHT + 2.0) {
                group.setVisible(false);
                return;
            }
            group.setVisible(true);

            Point3D dir = diff.normalize();

            // Perpendicular bow vector: opposite directions for A->B vs B->A
            Point3D side = dir.crossProduct(new Point3D(0, 1, 0));
            if (side.magnitude() < 0.01) {
                side = dir.crossProduct(new Point3D(1, 0, 0));
            }
            double bowAmount = Math.min(32.0, totalDist * 0.16);
            Point3D control = start.midpoint(end).add(side.normalize().multiply(bowAmount));

            // Tangent at the end of the Bezier curve (2 * (end - control))
            Point3D endTangent = end.subtract(control);
            if (endTangent.magnitude() < 0.001) {
                endTangent = dir;
            } else {
                endTangent = endTangent.normalize();
            }

            // Place arrowhead tip right on the target sphere's surface
            Point3D tipPos = end.subtract(endTangent.multiply(targetRadius));
            orientNode(arrowHead, tipPos, endTangent);

            // Curve shaft ends at the base of the arrowhead cone
            Point3D curveEnd = tipPos.subtract(endTangent.multiply(ARROW_HEIGHT * 0.85));

            Point3D prevPt = start;
            for (int i = 1; i <= NUM_SEGMENTS; i++) {
                double t = (double) i / NUM_SEGMENTS;
                Point3D currPt = evalQuadraticBezier(start, control, curveEnd, t);

                Point3D segDiff = currPt.subtract(prevPt);
                double segLen = segDiff.magnitude();
                Cylinder seg = segments[i - 1];

                if (segLen > 0.01) {
                    seg.setVisible(true);
                    // Overlap segment length slightly (1.05x) to eliminate tiny gaps at bends
                    seg.setHeight(segLen * 1.05);
                    Point3D mid = prevPt.midpoint(currPt);
                    orientNode(seg, mid, segDiff.normalize());
                } else {
                    seg.setVisible(false);
                }
                prevPt = currPt;
            }
        }

        private static Point3D evalQuadraticBezier(Point3D p0, Point3D p1, Point3D p2, double t) {
            double oneMinusT = 1.0 - t;
            double a = oneMinusT * oneMinusT;
            double b = 2.0 * oneMinusT * t;
            double c = t * t;
            return new Point3D(a * p0.getX() + b * p1.getX() + c * p2.getX(),
                    a * p0.getY() + b * p1.getY() + c * p2.getY(), a * p0.getZ() + b * p1.getZ() + c * p2.getZ());
        }

        private static void orientNode(Node node, Point3D position, Point3D direction) {
            node.setTranslateX(position.getX());
            node.setTranslateY(position.getY());
            node.setTranslateZ(position.getZ());

            Point3D yAxis = new Point3D(0, 1, 0);
            Point3D rotAxis = yAxis.crossProduct(direction);
            double angle = Math.toDegrees(Math.acos(Math.clamp(yAxis.dotProduct(direction), -1.0, 1.0)));

            if (rotAxis.magnitude() > 0.0001) {
                node.getTransforms().setAll(new Rotate(angle, rotAxis));
            } else if (yAxis.dotProduct(direction) < 0) {
                node.getTransforms().setAll(new Rotate(180.0, Rotate.X_AXIS));
            } else {
                node.getTransforms().clear();
            }
        }

        private static MeshView createConeMesh(float radius, float height, int divisions) {
            TriangleMesh mesh = new TriangleMesh();
            mesh.getTexCoords().addAll(0.5f, 0.5f);

            // Vertex 0: Tip at (0, 0, 0); base vertices at y = -height
            mesh.getPoints().addAll(0f, 0f, 0f);
            for (int i = 0; i < divisions; i++) {
                double theta = 2.0 * Math.PI * i / divisions;
                float x = (float) (radius * Math.cos(theta));
                float z = (float) (radius * Math.sin(theta));
                mesh.getPoints().addAll(x, -height, z);
            }
            mesh.getPoints().addAll(0f, -height, 0f);
            int baseCenterIdx = divisions + 1;

            for (int i = 0; i < divisions; i++) {
                int curr = i + 1;
                int next = (i + 1) % divisions + 1;
                mesh.getFaces().addAll(0, 0, next, 0, curr, 0);
                mesh.getFaces().addAll(baseCenterIdx, 0, curr, 0, next, 0);
            }
            return new MeshView(mesh);
        }
    }

    private static Bounds makeSelectionRectangle(Point2D p1, Point2D p2) {
        var x = Math.min(p1.getX(), p2.getX());
        var y = Math.min(p1.getY(), p2.getY());
        var width = Math.abs(p1.getX() - p2.getX());
        var height = Math.abs(p1.getY() - p2.getY());
        return new BoundingBox(x, y, width, height);
    }

    void delete(List<MusicianComponent> selectedMusicianComponents) {
        for (var mc : selectedMusicianComponents) {
            var id = mc.getMusician().getId();
            MusicianList.getInstance().removeMusician(mc.getMusician());
            numMusicians = MusicianList.getInstance().numMusicians();
            musicianComponents.remove(id);
            synchronized (edges) {
                var iter = edges.iterator();
                while (iter.hasNext()) {
                    var edge = iter.next();
                    if (edge.source.equals(mc) || edge.target.equals(mc)) {
                        edgeLayer.getChildren().remove(edge.group);
                        iter.remove();
                    }
                }
            }
            mc.dispose();
            nodeLayer.getChildren().remove(mc);
            Options.getInstance().getMusicians().remove(id);
            Options.getInstance().getUiOptions().getMusicianComponents().remove(id);
            Options.getInstance().getMusicians().values().forEach(m -> m.getPeerIds().remove(Integer.valueOf(id)));
            lastRemovedAgent.set(mc);
        }
        drawOverlayHUD();
    }

    void selectAll() {
        musicianComponents.values().forEach(mc -> mc.setSelected(true));
        notifyListenersOfSelection();
    }

    private void selectNextMusician(boolean reverse) {
        var selectedIds = musicianComponents.values().stream().filter(MusicianComponent::isSelected)
                .map(mc -> mc.getMusician().getId()).toList();
        var nextId = reverse ? findPreviousMusicianId(musicianComponents.keySet(), selectedIds)
                : findNextMusicianId(musicianComponents.keySet(), selectedIds);
        if (nextId.isEmpty()) {
            return;
        }
        int idToSelect = nextId.getAsInt();
        musicianComponents.values().forEach(mc -> mc.setSelected(mc.getMusician().getId() == idToSelect));
        notifyListenersOfSelection();
    }

    static OptionalInt findNextMusicianId(Collection<Integer> musicianIds, Collection<Integer> selectedMusicianIds) {
        var selectedIds = Set.copyOf(selectedMusicianIds);
        if (selectedIds.isEmpty()) {
            return musicianIds.stream().mapToInt(Integer::intValue).min();
        }
        int lastSelectedId = selectedIds.stream().mapToInt(Integer::intValue).max().orElseThrow();
        var nextId = musicianIds.stream().filter(id -> id > lastSelectedId && !selectedIds.contains(id))
                .mapToInt(Integer::intValue).min();
        return nextId.isPresent() ? nextId
                : musicianIds.stream().filter(id -> !selectedIds.contains(id)).mapToInt(Integer::intValue).min();
    }

    static OptionalInt findPreviousMusicianId(Collection<Integer> musicianIds, Collection<Integer> selectedMusicianIds) {
        var selectedIds = Set.copyOf(selectedMusicianIds);
        if (selectedIds.isEmpty()) {
            return musicianIds.stream().mapToInt(Integer::intValue).max();
        }
        int firstSelectedId = selectedIds.stream().mapToInt(Integer::intValue).min().orElseThrow();
        var previousId = musicianIds.stream().filter(id -> id < firstSelectedId && !selectedIds.contains(id))
                .mapToInt(Integer::intValue).max();
        return previousId.isPresent() ? previousId
                : musicianIds.stream().filter(id -> !selectedIds.contains(id)).mapToInt(Integer::intValue).max();
    }

    private void notifyListenersOfSelection() {
        if (isSyncingSelection) {
            return;
        }
        var selected = musicianComponents.values().stream().filter(MusicianComponent::isSelected)
                .map(MusicianComponent::getMusician).toList();
        selectedMusicians.setAll(selected);
    }

    @SuppressWarnings("java:S4968")
    void selectAgentsById(List<? extends Integer> selectedMusicianIds) {
        Platform.runLater(() -> {
            isSyncingSelection = true;
            try {
                musicianComponents.values().forEach(mc -> mc.setSelected(false));
                for (var id : selectedMusicianIds) {
                    var mc = musicianComponents.get(id);
                    if (mc != null) {
                        mc.setSelected(true);
                    }
                }
            } finally {
                isSyncingSelection = false;
            }
        });
    }

    private void setSelectionWithSync(Collection<Integer> idsToSelect) {
        Platform.runLater(() -> {
            var idSet = Set.copyOf(idsToSelect);
            musicianComponents.values().forEach(mc -> mc.setSelected(idSet.contains(mc.getMusician().getId())));
            selectedMusicians.setAll(musicianComponents.values().stream().filter(MusicianComponent::isSelected)
                    .map(MusicianComponent::getMusician).toList());
            drawOverlayHUD();
        });
    }

    void deselectAll() {
        musicianComponents.values().forEach(mc -> mc.setSelected(false));
        notifyListenersOfSelection();
    }

    private record EdgeSnapshot(int sourceId, int targetId, double idealLength) {
    }

    private void restoreAddedComponents(List<MusicianComponent> components) {
        for (var component : components) {
            var musician = component.getMusician();
            int id = musician.getId();
            MusicianList.getInstance().addMusician(musician);
            Options.getInstance().getMusicians().put(id, musician.getOptions());
            Options.getInstance().getUiOptions().getMusicianComponents().put(id, component.getOptions());
            musicianComponents.put(id, component);
            component.reattach();
            if (!nodeLayer.getChildren().contains(component)) {
                nodeLayer.getChildren().add(component);
            }
            component.updateLocation();
            component.updateAppearance();
        }
        numMusicians = MusicianList.getInstance().numMusicians();
        createEdges(components);
        lastAddedAgent.set(null);
        lastAddedAgent.set(components.getLast());
        calcEdges();
        drawOverlayHUD();
        Options.getInstance().setDirty();
    }

    class AddSingleMusicianCommand implements Command {
        private final Point3D worldPos;
        private MusicianComponent addedComponent;

        AddSingleMusicianCommand(Point3D worldPos) {
            this.worldPos = worldPos;
        }

        @Override
        public void execute(boolean undo) {
            if (addedComponent != null) {
                restoreAddedComponents(List.of(addedComponent));
                return;
            }
            var priorSelectionIds = musicianComponents.values().stream().filter(MusicianComponent::isSelected)
                    .map(mc -> mc.getMusician().getId()).toList();

            var musician = Musician.newInstance();
            musician.getOptions().setMuted(true);
            MusicianList.getInstance().addMusician(musician);
            numMusicians = MusicianList.getInstance().numMusicians();
            var mc = addMusicianComponent(musician, worldPos);
            addedComponent = mc;
            Options.getInstance().setDirty();

            if (!undo) {
                CommandCaretaker.pushStack(new Memento(this,
                        List.of(_ -> delete(List.of(mc)), new RestoreSelectedCommand(priorSelectionIds))));
            }
        }
    }

    class MoveMusicianCommand implements Command {
        private final int musicianId;
        private final Point3D toPos;
        private final boolean targetLocked;

        MoveMusicianCommand(int musicianId, Point3D toPos, boolean targetLocked) {
            this.musicianId = musicianId;
            this.toPos = toPos;
            this.targetLocked = targetLocked;
        }

        @Override
        public void execute(boolean undo) {
            var mc = musicianComponents.get(musicianId);
            if (mc == null) {
                return;
            }
            mc.getOptions().setPosition(toPos);
            mc.getOptions().setLocked(targetLocked);
            mc.updateLocation();
            calcEdges();
            drawOverlayHUD();
            Options.getInstance().setDirty();
        }
    }

    class LockAllCommand implements Command {
        private final boolean targetLock;

        LockAllCommand() {
            this(true);
        }

        LockAllCommand(boolean targetLock) {
            this.targetLock = targetLock;
        }

        @Override
        public void execute(boolean undo) {
            Map<Integer, Boolean> previousLockStates = new HashMap<>();
            for (var mc : musicianComponents.values()) {
                previousLockStates.put(mc.getMusician().getId(), mc.isLocked());
            }
            if (previousLockStates.isEmpty()) {
                return;
            }

            for (var mc : musicianComponents.values()) {
                mc.setLocked(targetLock);
            }

            if (!undo) {
                CommandCaretaker
                        .pushStack(new Memento(this, List.of(_ -> previousLockStates.forEach((id, wasLocked) -> {
                            var mc = musicianComponents.get(id);
                            if (mc != null) {
                                mc.setLocked(wasLocked);
                            }
                        }))));
            }
        }
    }

    class UnlockAllCommand extends LockAllCommand {
        UnlockAllCommand() {
            super(false);
        }
    }

    class MuteSelectedCommand implements Command {
        private final boolean targetMute;
        private Map<Integer, Boolean> targetMuteStates;

        MuteSelectedCommand() {
            this(true);
        }

        MuteSelectedCommand(boolean targetMute) {
            this.targetMute = targetMute;
        }

        @Override
        public void execute(boolean undo) {
            if (undo) {
                applyMuteStates(targetMuteStates);
                return;
            }

            Map<Integer, Boolean> previousMuteStates = new HashMap<>();
            for (var mc : musicianComponents.values()) {
                if (mc.isSelected()) {
                    previousMuteStates.put(mc.getMusician().getId(), mc.getMusician().getOptions().isMuted());
                }
            }
            if (previousMuteStates.isEmpty()) {
                return;
            }

            targetMuteStates = previousMuteStates.keySet().stream()
                    .collect(Collectors.toMap(id -> id, _ -> targetMute));
            applyMuteStates(targetMuteStates);
            CommandCaretaker
                    .pushStack(new Memento(this, List.of(new RestoreSelectedCommand(previousMuteStates.keySet()),
                            _ -> previousMuteStates.forEach((id, wasMuted) -> {
                                var mc = musicianComponents.get(id);
                                if (mc != null) {
                                    mc.getMusician().getOptions().setMuted(wasMuted);
                                }
                            }))));
        }
    }

    class UnmuteSelectedCommand extends MuteSelectedCommand {
        UnmuteSelectedCommand() {
            super(false);
        }
    }

    private class RestoreSelectedCommand implements Command {
        private final Set<Integer> selectedAgents;

        public RestoreSelectedCommand(Collection<Integer> selectedAgentIds) {
            this.selectedAgents = Set.copyOf(selectedAgentIds);
        }

        @Override
        public void execute(boolean undo) {
            setSelectionWithSync(selectedAgents);
        }
    }

    class ToggleMuteSelectedCommand implements Command {
        private Map<Integer, Boolean> targetMuteStates;

        @Override
        public void execute(boolean undo) {
            if (undo) {
                applyMuteStates(targetMuteStates);
                return;
            }

            Map<Integer, Boolean> previousMuteStates = new HashMap<>();
            targetMuteStates = new HashMap<>();
            for (var mc : musicianComponents.values()) {
                if (mc.isSelected()) {
                    boolean wasMuted = mc.getMusician().getOptions().isMuted();
                    int id = mc.getMusician().getId();
                    previousMuteStates.put(id, wasMuted);
                    targetMuteStates.put(id, !wasMuted);
                }
            }
            if (previousMuteStates.isEmpty()) {
                targetMuteStates = null;
                return;
            }

            applyMuteStates(targetMuteStates);
            CommandCaretaker
                    .pushStack(new Memento(this, List.of(new RestoreSelectedCommand(previousMuteStates.keySet()),
                            _ -> previousMuteStates.forEach((id, wasMuted) -> {
                                var mc = musicianComponents.get(id);
                                if (mc != null) {
                                    mc.getMusician().getOptions().setMuted(wasMuted);
                                }
                            }))));
        }
    }

    private void applyMuteStates(Map<Integer, Boolean> muteStates) {
        if (muteStates == null) {
            return;
        }
        muteStates.forEach((id, muted) -> {
            var mc = musicianComponents.get(id);
            if (mc != null) {
                mc.getMusician().getOptions().setMuted(muted);
            }
        });
    }

    class LockSelectedCommand implements Command {
        private final boolean targetLock;

        LockSelectedCommand() {
            this(true);
        }

        LockSelectedCommand(boolean targetLock) {
            this.targetLock = targetLock;
        }

        @Override
        public void execute(boolean undo) {
            Map<Integer, Boolean> previousLockStates = new HashMap<>();
            for (var mc : musicianComponents.values()) {
                if (mc.isSelected()) {
                    previousLockStates.put(mc.getMusician().getId(), mc.isLocked());
                }
            }
            if (previousLockStates.isEmpty()) {
                return;
            }

            for (var id : previousLockStates.keySet()) {
                musicianComponents.get(id).setLocked(targetLock);
            }

            if (!undo) {
                CommandCaretaker
                        .pushStack(new Memento(this, List.of(new RestoreSelectedCommand(previousLockStates.keySet()),
                                _ -> previousLockStates.forEach((id, wasLocked) -> {
                                    var mc = musicianComponents.get(id);
                                    if (mc != null) {
                                        mc.setLocked(wasLocked);
                                    }
                                }))));
            }
        }
    }

    class UnlockSelectedCommand extends LockSelectedCommand {
        UnlockSelectedCommand() {
            super(false);
        }
    }

    class ToggleSelectedListeningCommand implements Command {
        @Override
        public void execute(boolean undo) {
            Map<Integer, Boolean> previousListeningStates = new HashMap<>();
            for (var mc : musicianComponents.values()) {
                if (mc.isSelected()) {
                    boolean wasListening = mc.getMusician().isListening();
                    previousListeningStates.put(mc.getMusician().getId(), wasListening);
                    mc.getMusician().setListening(!wasListening);
                }
            }
            if (previousListeningStates.isEmpty()) {
                return;
            }

            if (!undo) {
                CommandCaretaker.pushStack(
                        new Memento(this, List.of(new RestoreSelectedCommand(previousListeningStates.keySet()),
                                _ -> previousListeningStates.forEach((id, wasListening) -> {
                                    var mc = musicianComponents.get(id);
                                    if (mc != null) {
                                        mc.getMusician().setListening(wasListening);
                                    }
                                }))));
            }
        }
    }

    class SetSelectedListeningCommand implements Command {
        private final boolean targetListening;

        SetSelectedListeningCommand() {
            this(true);
        }

        SetSelectedListeningCommand(boolean targetListening) {
            this.targetListening = targetListening;
        }

        @Override
        public void execute(boolean undo) {
            Map<Integer, Boolean> previousListeningStates = new HashMap<>();
            for (var mc : musicianComponents.values()) {
                if (mc.isSelected()) {
                    previousListeningStates.put(mc.getMusician().getId(), mc.getMusician().isListening());
                }
            }
            if (previousListeningStates.isEmpty()) {
                return;
            }

            for (var id : previousListeningStates.keySet()) {
                musicianComponents.get(id).getMusician().setListening(targetListening);
            }

            if (!undo) {
                CommandCaretaker.pushStack(
                        new Memento(this, List.of(new RestoreSelectedCommand(previousListeningStates.keySet()),
                                _ -> previousListeningStates.forEach((id, wasListening) -> {
                                    var mc = musicianComponents.get(id);
                                    if (mc != null) {
                                        mc.getMusician().setListening(wasListening);
                                    }
                                }))));
            }
        }
    }

    class SetSelectedNotListeningCommand extends SetSelectedListeningCommand {
        SetSelectedNotListeningCommand() {
            super(false);
        }
    }

    class DeleteSelectedCommand implements Command {
        private List<Integer> deletedMusicianIds;

        @Override
        public void execute(boolean undo) {
            var selectedMusiciansLocal = undo && deletedMusicianIds != null
                    ? deletedMusicianIds.stream().map(musicianComponents::get).filter(Objects::nonNull).toList()
                    : musicianComponents.values().stream().filter(MusicianComponent::isSelected).toList();
            if (selectedMusiciansLocal.isEmpty()) {
                return;
            }

            var deletedIds = selectedMusiciansLocal.stream().map(m -> m.getMusician().getId())
                    .collect(Collectors.toSet());
            if (!undo) {
                deletedMusicianIds = List.copyOf(deletedIds);
            }

            var deletedMusicianOptions = deletedIds.stream()
                    .collect(Collectors.toMap(id -> id, id -> Options.getInstance().getMusicians().get(id)));
            var deletedMusicianComponentOptions = deletedIds.stream().collect(Collectors.toMap(id -> id,
                    id -> Options.getInstance().getUiOptions().getMusicianComponents().get(id)));

            // Capture ALL edges (incoming, outgoing, and between deleted musicians) with
            // exact idealLength
            List<EdgeSnapshot> savedEdges = new ArrayList<>();
            synchronized (edges) {
                for (var edge : edges) {
                    int srcId = edge.source.getMusician().getId();
                    int tgtId = edge.target.getMusician().getId();
                    if (deletedIds.contains(srcId) || deletedIds.contains(tgtId)) {
                        savedEdges.add(new EdgeSnapshot(srcId, tgtId, edge.idealLength));
                    }
                }
            }

            delete(selectedMusiciansLocal);

            if (!undo) {
                CommandCaretaker
                        .pushStack(new Memento(this, List.of(new RestoreDeletedMusiciansCommand(selectedMusiciansLocal,
                                deletedMusicianOptions, deletedMusicianComponentOptions, savedEdges))));
            }
        }
    }

    private class RestoreDeletedMusiciansCommand implements Command {
        private final List<MusicianComponent> deletedMusicians;
        private final Map<Integer, MusicianOptions> deletedMusicianOptions;
        private final Map<Integer, MusicianComponentOptions> deletedMusicianComponentOptions;
        private final List<EdgeSnapshot> savedEdges;

        RestoreDeletedMusiciansCommand(List<MusicianComponent> deletedMusicians,
                Map<Integer, MusicianOptions> deletedMusicianOptions,
                Map<Integer, MusicianComponentOptions> deletedMusicianComponentOptions, List<EdgeSnapshot> savedEdges) {
            this.deletedMusicians = deletedMusicians;
            this.deletedMusicianOptions = deletedMusicianOptions;
            this.deletedMusicianComponentOptions = deletedMusicianComponentOptions;
            this.savedEdges = savedEdges;
        }

        @Override
        public void execute(boolean undo) {
            List<Integer> restoredIds = new ArrayList<>();
            for (var mc : deletedMusicians) {
                var id = mc.getMusician().getId();
                restoredIds.add(id);
                MusicianList.getInstance().addMusician(mc.getMusician());
                numMusicians = MusicianList.getInstance().numMusicians();
                musicianComponents.put(id, mc);
                mc.reattach();
                nodeLayer.getChildren().add(mc);
                mc.updateLocation();
                mc.updateAppearance();
                Options.getInstance().getMusicians().put(id, deletedMusicianOptions.get(id));
                Options.getInstance().getUiOptions().getMusicianComponents().put(id,
                        deletedMusicianComponentOptions.get(id));

                // Force ObjectProperty change event even if restoring the exact same instance
                lastAddedAgent.set(null);
                lastAddedAgent.set(mc);
            }

            // Restore both peer relationships (model + Options) and visual Edge objects
            synchronized (edges) {
                for (var snap : savedEdges) {
                    var srcMc = musicianComponents.get(snap.sourceId());
                    var tgtMc = musicianComponents.get(snap.targetId());
                    if (srcMc != null && tgtMc != null) {
                        srcMc.getMusician().addPeer(tgtMc.getMusician());
                        var srcOpts = Options.getInstance().getMusicians().get(snap.sourceId());
                        if (srcOpts != null && !srcOpts.getPeerIds().contains(snap.targetId())) {
                            srcOpts.getPeerIds().add(snap.targetId());
                        }
                        addEdgeInternal(srcMc, tgtMc, snap.idealLength());
                    }
                }
            }

            selectAgentsById(restoredIds);
            calcEdges();
            drawOverlayHUD();

            setSelectionWithSync(restoredIds);
            calcEdges();
        }
    }

    class ConnectSelectedCommand implements Command {
        @Override
        public void execute(boolean undo) {
            var selectedMusiciansLocal = musicianComponents.values().stream().filter(MusicianComponent::isSelected)
                    .toList();
            if (selectedMusiciansLocal.size() < 2) {
                return;
            }

            List<EdgeSnapshot> newlyAddedEdges = new ArrayList<>();
            synchronized (edges) {
                for (int i = 0; i < selectedMusiciansLocal.size() - 1; i++) {
                    for (int j = i + 1; j < selectedMusiciansLocal.size(); j++) {
                        var mc1 = selectedMusiciansLocal.get(i);
                        var mus1 = mc1.getMusician();
                        var mc2 = selectedMusiciansLocal.get(j);
                        var mus2 = mc2.getMusician();

                        if (!hasEdgeBetween(mc1, mc2)) {
                            mus1.addPeer(mus2);
                            addEdgeInternal(mc1, mc2, UiOptions.DEFAULT_EDGE_LENGTH);
                            newlyAddedEdges
                                    .add(new EdgeSnapshot(mus1.getId(), mus2.getId(), UiOptions.DEFAULT_EDGE_LENGTH));
                        }
                        if (!hasEdgeBetween(mc2, mc1)) {
                            mus2.addPeer(mus1);
                            addEdgeInternal(mc2, mc1, UiOptions.DEFAULT_EDGE_LENGTH);
                            newlyAddedEdges
                                    .add(new EdgeSnapshot(mus2.getId(), mus1.getId(), UiOptions.DEFAULT_EDGE_LENGTH));
                        }
                    }
                }
            }

            if (newlyAddedEdges.isEmpty()) {
                return;
            }

            calcEdges();
            drawOverlayHUD();

            if (!undo) {
                var selectedIds = selectedMusiciansLocal.stream().map(mc -> mc.getMusician().getId()).toList();
                CommandCaretaker.pushStack(new Memento(this,
                        List.of(new RestoreSelectedCommand(selectedIds), _ -> removeEdgesBySnapshot(newlyAddedEdges))));
            }
        }
    }

    class DisconnectSelectedCommand implements Command {
        @Override
        public void execute(boolean undo) {
            var selectedMusiciansLocal = musicianComponents.values().stream().filter(MusicianComponent::isSelected)
                    .toList();
            if (selectedMusiciansLocal.size() < 2) {
                return;
            }

            var selectedIds = selectedMusiciansLocal.stream().map(mc -> mc.getMusician().getId())
                    .collect(Collectors.toSet());

            List<EdgeSnapshot> removedEdges = new ArrayList<>();
            synchronized (edges) {
                var edgeIter = edges.iterator();
                while (edgeIter.hasNext()) {
                    var edge = edgeIter.next();
                    int srcId = edge.source.getMusician().getId();
                    int tgtId = edge.target.getMusician().getId();
                    if (selectedIds.contains(srcId) && selectedIds.contains(tgtId)) {
                        removedEdges.add(new EdgeSnapshot(srcId, tgtId, edge.idealLength));
                        edge.source.getMusician().removePeer(edge.target.getMusician());
                        edgeLayer.getChildren().remove(edge.group);
                        edgeIter.remove();
                    }
                }
            }

            if (removedEdges.isEmpty()) {
                return;
            }

            calcEdges();
            drawOverlayHUD();

            if (!undo) {
                CommandCaretaker.pushStack(new Memento(this,
                        List.of(new RestoreSelectedCommand(selectedIds), _ -> restoreEdgesBySnapshot(removedEdges))));
            }
        }
    }

    class ToggleEdgeCommand implements Command {
        private final int sourceId;
        private final int targetId;
        private final double idealLength;

        ToggleEdgeCommand(int sourceId, int targetId, double idealLength) {
            this.sourceId = sourceId;
            this.targetId = targetId;
            this.idealLength = idealLength;
        }

        @Override
        public void execute(boolean undo) {
            var srcMc = musicianComponents.get(sourceId);
            var tgtMc = musicianComponents.get(targetId);
            if (srcMc == null || tgtMc == null || srcMc.equals(tgtMc)) {
                return;
            }

            Edge existingEdge = null;
            synchronized (edges) {
                existingEdge = edges.stream().filter(edge -> srcMc.equals(edge.source) && tgtMc.equals(edge.target))
                        .findAny().orElse(null);

                if (existingEdge != null) {
                    double removedLength = existingEdge.idealLength;
                    existingEdge.source.getMusician().removePeer(existingEdge.target.getMusician());
                    removeEdgeInternal(existingEdge);
                    if (!undo) {
                        var snapshot = List.of(new EdgeSnapshot(sourceId, targetId, removedLength));
                        CommandCaretaker.pushStack(new Memento(this, List.of(_ -> restoreEdgesBySnapshot(snapshot))));
                    }
                } else {
                    srcMc.getMusician().addPeer(tgtMc.getMusician());
                    addEdgeInternal(srcMc, tgtMc, idealLength);
                    if (!undo) {
                        var snapshot = List.of(new EdgeSnapshot(sourceId, targetId, idealLength));
                        CommandCaretaker.pushStack(new Memento(this, List.of(_ -> removeEdgesBySnapshot(snapshot))));
                    }
                }
            }

            Options.getInstance().setDirty();
            calcEdges();
            drawOverlayHUD();
        }

        private void removeEdgeInternal(Edge edge) {
            edges.remove(edge);
            edgeLayer.getChildren().remove(edge.group);
        }
    }

    class AddEdgeCommand implements Command {
        private final int sourceId;
        private final int targetId;
        private final double idealLength;

        AddEdgeCommand(int sourceId, int targetId, double idealLength) {
            this.sourceId = sourceId;
            this.targetId = targetId;
            this.idealLength = idealLength;
        }

        @Override
        public void execute(boolean undo) {
            var srcMc = musicianComponents.get(sourceId);
            var tgtMc = musicianComponents.get(targetId);
            if (srcMc == null || tgtMc == null) {
                return;
            }

            synchronized (edges) {
                if (hasEdgeBetween(srcMc, tgtMc)) {
                    return;
                }
                srcMc.getMusician().addPeer(tgtMc.getMusician());
                addEdgeInternal(srcMc, tgtMc, idealLength);
            }

            calcEdges();
            drawOverlayHUD();

            if (!undo) {
                var snapshot = List.of(new EdgeSnapshot(sourceId, targetId, idealLength));
                CommandCaretaker.pushStack(new Memento(this, List.of(_ -> removeEdgesBySnapshot(snapshot))));
            }
        }
    }

    void copySelectedComponents() {
        this.copiedComponents = musicianComponents.values().stream().filter(MusicianComponent::isSelected).toList();
    }

    private boolean hasEdgeBetween(MusicianComponent source, MusicianComponent target) {
        return edges.stream().anyMatch(e -> e.source.equals(source) && e.target.equals(target));
    }

    private void removeEdgesBySnapshot(List<EdgeSnapshot> snapshots) {
        synchronized (edges) {
            for (var snap : snapshots) {
                var edgeIter = edges.iterator();
                while (edgeIter.hasNext()) {
                    var edge = edgeIter.next();
                    if (edge.source.getMusician().getId() == snap.sourceId()
                            && edge.target.getMusician().getId() == snap.targetId()) {
                        edge.source.getMusician().removePeer(edge.target.getMusician());
                        edgeLayer.getChildren().remove(edge.group);
                        edgeIter.remove();
                    }
                }
            }
        }
        calcEdges();
        drawOverlayHUD();
    }

    private void restoreEdgesBySnapshot(List<EdgeSnapshot> snapshots) {
        synchronized (edges) {
            for (var snap : snapshots) {
                var srcMc = musicianComponents.get(snap.sourceId());
                var tgtMc = musicianComponents.get(snap.targetId());
                if (srcMc != null && tgtMc != null && !hasEdgeBetween(srcMc, tgtMc)) {
                    srcMc.getMusician().addPeer(tgtMc.getMusician());
                    addEdgeInternal(srcMc, tgtMc, snap.idealLength());
                }
            }
        }
        calcEdges();
        drawOverlayHUD();
    }

    void copySelectedComponentOptions() {
        var firstSelected = musicianComponents.values().stream().filter(MusicianComponent::isSelected).findFirst();
        firstSelected.ifPresent(c -> {
            var compCopy = new MusicianComponentOptions();
            c.getOptions().copyInto(compCopy);
            this.copiedComponentOptions = compCopy;

            var musCopy = new MusicianOptions();
            c.getMusician().getOptions().copyInto(musCopy);
            this.copiedMusicianOptions = musCopy;
        });
    }

    void selectConnected() {
        var selected = musicianComponents.values().stream().filter(MusicianComponent::isSelected).toList();
        var seen = new HashSet<Integer>();
        selected.forEach(s -> seen.add(s.getMusician().getId()));
        for (var comp : selected) {
            _selectConnected(seen, comp);
        }
    }

    @SuppressWarnings("java:S100")
    private void _selectConnected(HashSet<Integer> seen, MusicianComponent comp) {
        var peerIds = comp.getMusician().peerIds().stream().filter(pi -> !seen.contains(pi)).toList();
        for (var peerId : peerIds) {
            seen.add(peerId);
            var peer = musicianComponents.get(peerId);
            peer.setSelected(true);
            _selectConnected(seen, peer);
        }
        notifyListenersOfSelection();
    }

    void paste() {
        if (this.copiedComponents == null) {
            return;
        }
        for (var componentToCopy : copiedComponents) {
            var musicianIdToCopy = componentToCopy.getMusician().getId();
            var musicianToCopyOpts = componentToCopy.getMusician().getOptions()
                    .copy(MusicianOptions.ID_GENERATOR.getAndIncrement());
            var newMusician = Musician.restoreFromStorage(musicianToCopyOpts);
            MusicianList.getInstance().addMusician(newMusician);
            addMusicianComponent(newMusician);
            Options.getInstance().getUiOptions().copyMusicianComponentOptions(musicianIdToCopy, newMusician.getId());
        }
        requestLayout();
        drawOverlayHUD();
        this.copiedComponents = null;
        deselectAll();
    }

    List<MusicianComponent> pasteSettings() {
        if (this.copiedComponentOptions == null || this.copiedMusicianOptions == null) {
            return List.of();
        }
        var selectedComponents = musicianComponents.values().stream().filter(MusicianComponent::isSelected).toList();
        for (var comp : selectedComponents) {
            copiedComponentOptions.copyInto(comp.getOptions());
            copiedMusicianOptions.copyInto(comp.getMusician().getOptions());
        }
        return selectedComponents;
    }

    void reset() {
        this.musicianComponents.values().forEach(mc -> {
            mc.dispose();
            nodeLayer.getChildren().remove(mc);
        });
        this.musicianComponents.clear();
        selectedMusicians.clear();
        synchronized (edges) {
            this.edges.forEach(e -> edgeLayer.getChildren().remove(e.group));
            this.edges.clear();
        }
        this.ripples.clear();
        this.numMusicians = 0;
        drawOverlayHUD();
    }

    class AddCircleCommand implements Command {
        private final int numToAdd;
        private List<MusicianComponent> addedComponents;

        AddCircleCommand(int numToAdd) {
            this.numToAdd = numToAdd;
        }

        @Override
        public void execute(boolean undo) {
            if (numToAdd < 3)
                return;
            if (addedComponents != null) {
                restoreAddedComponents(addedComponents);
                return;
            }
            var priorSelectionIds = musicianComponents.values().stream().filter(MusicianComponent::isSelected)
                    .map(mc -> mc.getMusician().getId()).toList();
            var list = IntStream.range(0, numToAdd).mapToObj(_ -> Musician.newInstance()).toList();
            for (Musician m : list) {
                m.getOptions().setMuted(true);
            }
            list.forEach(MusicianList.getInstance()::addMusician);
            for (int i = 0; i < list.size() - 1; i++) {
                list.get(i).addPeer(list.get(i + 1));
            }
            list.get(list.size() - 1).addPeer(list.get(0));
            var components = list.stream().map(AgentPanel.this::addMusicianComponent).toList();
            addedComponents = components;
            createEdges(components);
            if (!undo) {
                CommandCaretaker.pushStack(new Memento(this,
                        List.of(_ -> delete(components), new RestoreSelectedCommand(priorSelectionIds))));
            }
        }
    }

    private void createEdges(List<MusicianComponent> components) {
        synchronized (edges) {
            for (var component : components) {
                for (var peerId : component.getMusician().peerIds()) {
                    var target = musicianComponents.get(peerId);
                    if (target != null) {
                        addEdgeInternal(component, target, Options.getInstance().getUiOptions().getEdgeLength());
                    }
                }
            }
        }
    }

    class AddGridCommand implements Command {
        final int numRows;
        final int numCols;
        private List<MusicianComponent> addedComponents;

        public AddGridCommand(int numRows, int numCols) {
            if (numRows <= 0)
                throw new IllegalArgumentException("Must have at least 1 row");
            if (numCols <= 0)
                throw new IllegalArgumentException("Must have at least 1 column");
            super();
            this.numRows = numRows;
            this.numCols = numCols;
        }

        @Override
        @SuppressWarnings("java:S3776")
        public void execute(boolean undo) {
            if (addedComponents != null) {
                restoreAddedComponents(addedComponents);
                return;
            }
            var priorSelectionIds = musicianComponents.values().stream().filter(MusicianComponent::isSelected)
                    .map(mc -> mc.getMusician().getId()).toList();
            var list = new ArrayList<Musician>();
            var arr = new Musician[numRows][numCols];
            for (var y = 0; y < numRows; y++) {
                for (var x = 0; x < numCols; x++) {
                    arr[y][x] = Musician.newInstance();
                    arr[y][x].getOptions().setMuted(true);
                    MusicianList.getInstance().addMusician(arr[y][x]);
                    list.add(arr[y][x]);
                }
            }
            for (var y = 0; y < numRows; y++) {
                for (var x = 0; x < numCols; x++) {
                    if (y < numRows - 1) {
                        arr[y][x].addPeer(arr[y + 1][x]);
                        arr[y + 1][x].addPeer(arr[y][x]);
                    }
                    if (y > 0) {
                        arr[y][x].addPeer(arr[y - 1][x]);
                        arr[y - 1][x].addPeer(arr[y][x]);
                    }
                    if (x < numCols - 1) {
                        arr[y][x].addPeer(arr[y][x + 1]);
                        arr[y][x + 1].addPeer(arr[y][x]);
                    }
                    if (x > 0) {
                        arr[y][x].addPeer(arr[y][x - 1]);
                        arr[y][x - 1].addPeer(arr[y][x]);
                    }
                }
            }
            var components = list.stream().map(AgentPanel.this::addMusicianComponent).toList();
            addedComponents = components;
            createEdges(components);
            if (!undo) {
                CommandCaretaker.pushStack(new Memento(this,
                        List.of(_ -> delete(components), new RestoreSelectedCommand(priorSelectionIds))));
            }
        }
    }

    /**
     * Direction in which fan peer relationships should be constructed
     */
    public enum FanDirection {
        /**
         * Connections go from the root of the tree down to the leaves
         */
        DOWN,
        /**
         * Connections go from the leaves up the tree up to the root
         */
        UP,
        /**
         * Connections go from the root of the tree down to the leaves, and from the
         * leaves back up to the root
         */
        BIDIRECTIONAL;
    }

    class AddFanCommand implements Command {
        final int levels;
        final FanDirection direction;
        private List<MusicianComponent> addedComponents;

        AddFanCommand(int levels, FanDirection direction) {
            if (levels < 2 || levels > 10)
                throw new IllegalArgumentException("Levels must be Between 2 and 10 inclusive");
            super();
            this.levels = levels;
            this.direction = direction;
        }

        @Override
        @SuppressWarnings("java:S3776")
        public void execute(boolean undo) {
            if (addedComponents != null) {
                restoreAddedComponents(addedComponents);
                return;
            }
            var priorSelectionIds = musicianComponents.values().stream().filter(MusicianComponent::isSelected)
                    .map(mc -> mc.getMusician().getId()).toList();
            var num = Math.powExact(2, levels) - 1;
            var numWithConnections = Math.powExact(2, levels - 1) - 1;
            var arr = new Musician[num];
            for (var y = 0; y < num; y++) {
                arr[y] = Musician.newInstance();
                arr[y].getOptions().setMuted(true);
                MusicianList.getInstance().addMusician(arr[y]);
            }
            for (var y = 0; y < num; y++) {
                if ((direction == FanDirection.DOWN || direction == FanDirection.BIDIRECTIONAL)
                        && y < numWithConnections) {
                    arr[y].addPeer(arr[y * 2 + 1]);
                    arr[y].addPeer(arr[y * 2 + 2]);
                }
                if ((direction == FanDirection.UP || direction == FanDirection.BIDIRECTIONAL) && y > 0) {
                    arr[y].addPeer(arr[(y - 1) / 2]);
                }
            }
            var components = Arrays.stream(arr).map(AgentPanel.this::addMusicianComponent).toList();
            addedComponents = components;
            createEdges(components);
            if (!undo) {
                CommandCaretaker.pushStack(new Memento(this,
                        List.of(_ -> delete(components), new RestoreSelectedCommand(priorSelectionIds))));
            }
        }
    }

    class AddNMusiciancCommand implements Command {
        final int n;
        private List<MusicianComponent> addedComponents;

        AddNMusiciancCommand(int n) {
            if (n < 1)
                throw new IllegalArgumentException("Number of musicians to add must be at least 1");
            super();
            this.n = n;
        }

        @Override
        public void execute(boolean undo) {
            if (addedComponents != null) {
                restoreAddedComponents(addedComponents);
                return;
            }
            var priorSelectionIds = musicianComponents.values().stream().filter(MusicianComponent::isSelected)
                    .map(mc -> mc.getMusician().getId()).toList();

            var list = new ArrayList<Musician>();
            for (var i = 0; i < n; i++) {
                var m = Musician.newInstance();
                m.getOptions().setMuted(true);
                list.add(m);
                MusicianList.getInstance().addMusician(m);
            }
            var components = list.stream().map(AgentPanel.this::addMusicianComponent).toList();
            addedComponents = components;
            createEdges(components);
            if (!undo) {
                CommandCaretaker.pushStack(new Memento(this,
                        List.of(_ -> delete(components), new RestoreSelectedCommand(priorSelectionIds))));
            }
        }
    }

    /**
     * @return {@link ObservableList} of selected musicians
     */
    @SuppressWarnings("java:S4275")
    public ObservableList<Musician> getSelectedMusicians() { return readOnlySelectedMusicians; }

    /**
     * @return JavaFX property for last agent that was added
     */
    public ReadOnlyObjectProperty<MusicianComponent> lastAddedAgentProperty() {
        return lastAddedAgent;
    }

    /**
     * @return JavaFX property for last agent that was removed
     */
    public ReadOnlyObjectProperty<MusicianComponent> lastRemovedAgentProperty() {
        return lastRemovedAgent;
    }

    private static final class Ripple {
        final Point3D center;
        double radius;
        final double maxRadius;
        final Color color;

        Ripple(Point3D center, double startRadius, double maxRadius, Color color) {
            this.center = center;
            this.radius = startRadius;
            this.maxRadius = maxRadius;
            this.color = color;
        }

        boolean update() {
            radius += Options.getInstance().getUiOptions().getRippleExpansionSpeed();
            return radius < maxRadius;
        }

        double opacity() {
            double progress = Math.clamp(radius / maxRadius, 0.0, 1.0);
            return Math.pow(1.0 - progress, 1.8) * 0.55;
        }
    }
}