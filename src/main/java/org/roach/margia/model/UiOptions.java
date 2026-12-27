package org.roach.margia.model;

import java.util.*;

import org.roach.margia.storage.Options;

import javafx.beans.property.*;
import javafx.scene.paint.Color;

/**
 * UI-related options
 * 
 * Note to implementers: this class is persisted directly to YAML. Do not add
 * new getters/setters that you don't wanted persisted. If you must add a field
 * that won't be persisted, use non-JavaBean getters/setters for it, i.e., if
 * the field is called {@code foo}, use {@code foo()} for a getter and
 * {@code foo(Foo f)} for a setter.
 */
public class UiOptions {
    private final BooleanProperty showNumbers = new SimpleBooleanProperty(true);
    private final ObjectProperty<Color> backgroundColor = new SimpleObjectProperty<>(Color.BLUE);
    private double gravity = DEFAULT_GRAVITATIONAL_CONSTANT;
    private final IntegerProperty edgeLength = new SimpleIntegerProperty(DEFAULT_EDGE_LENGTH);
    private double windSpeed = DEFAULT_WINDSPEED;
    private boolean animateBackground = false;
    private final Map<Integer, MusicianComponentOptions> musicianComponents = new LinkedHashMap<>();
    private final DoubleProperty rippleExpansionSpeed = new SimpleDoubleProperty(1.0);
    private final IntegerProperty maxActiveRipples = new SimpleIntegerProperty(64);
    private final DoubleProperty rippleScreenFraction = new SimpleDoubleProperty(0.2);
    private final BooleanProperty threeDMode = new SimpleBooleanProperty(false);
    private final BooleanProperty showGuidelines = new SimpleBooleanProperty(false);
    private final BooleanProperty showRotationAxis = new SimpleBooleanProperty(false);
    private final ObjectProperty<CameraOptions> cameraOptions = new SimpleObjectProperty<>(new CameraOptions());

    /**
     * property name of whether to show numbers
     */
    public static final String SHOW_NUMBERS_PROPERTY = "ui.show_numbers";
    /**
     * property name of edge length spinner
     */
    public static final String EDGE_LENGTH_PROPERTY = "ui.edge_length";
    /**
     * default edge length
     */
    public static final int DEFAULT_EDGE_LENGTH = 60;
    private static final double DEFAULT_GRAVITATIONAL_CONSTANT = 0.5;
    private static final double DEFAULT_WINDSPEED = 0.0;

    /**
     * @return the musicianComponents
     */
    public Map<Integer, MusicianComponentOptions> getMusicianComponents() { return musicianComponents; }

    /**
     * @return true if numbers of musicians should be displayed
     */
    public boolean isShowNumbers() { return showNumbers.get(); }

    /**
     * @param showNumbers the showNumbers to set
     */
    public void setShowNumbers(boolean showNumbers) {
        var oldShowNumbers = this.showNumbers.get();
        this.showNumbers.set(showNumbers);
        if (oldShowNumbers != showNumbers) {
            Options.getInstance().setDirty();
        }
    }

    /**
     * @return the current background color
     */
    public Color getBackgroundColor() { return backgroundColor.get(); }

    /**
     * @param backgroundColor the background color to set
     */
    public void setBackgroundColor(Color backgroundColor) {
        var oldBgColor = this.backgroundColor.get();
        this.backgroundColor.set(backgroundColor);
        if (!oldBgColor.equals(backgroundColor)) {
            Options.getInstance().setDirty();
        }
    }

    /**
     * @return the background color JavaFX property
     */
    public ObjectProperty<Color> backgroundColorProperty() {
        return this.backgroundColor;
    }

    /**
     * @return the show numbers property
     */
    public BooleanProperty showNumbersProperty() {
        return this.showNumbers;
    }

    /**
     * @return {@code true} if the background should be animated
     */
    public boolean isAnimateBackground() { return this.animateBackground; }

    /**
     * @param animateBackground {@code true} means that the background should be
     *                          animated
     */
    public void setAnimateBackground(boolean animateBackground) {
        var oldAnim = this.animateBackground;
        this.animateBackground = animateBackground;
        if (oldAnim != this.animateBackground) {
            Options.getInstance().setDirty();
        }
    }

    /**
     * @return the gravity
     */
    public double getGravity() { return gravity; }

    /**
     * @param gravity the gravity to set
     */
    public void setGravity(double gravity) {
        var oldGravity = this.gravity;
        this.gravity = gravity;
        if (oldGravity != this.gravity)
            Options.getInstance().setDirty();
    }

    /**
     * @return the speed (in pixels) at which ripples expand
     */
    public double getRippleExpansionSpeed() { return rippleExpansionSpeed.get(); }

    /**
     * @param speed the speed (in pixels) at which ripples expand
     */
    public void setRippleExpansionSpeed(double speed) {
        var oldspeed = rippleExpansionSpeed.get();
        this.rippleExpansionSpeed.set(speed);
        if (oldspeed != this.rippleExpansionSpeed.get())
            Options.getInstance().setDirty();
    }

    /**
     * @return the JavaFX ripple expansion speed property
     */
    public DoubleProperty rippleExpansionSpeedProperty() {
        return this.rippleExpansionSpeed;
    }

    /**
     * @return the maximum number of active ripples to draw
     */
    public int getMaxActiveRipples() { return maxActiveRipples.get(); }

    /**
     * @param max the maximum number of active ripples to draw
     */
    public void setMaxActiveRipples(int max) {
        var oldMax = maxActiveRipples.get();
        this.maxActiveRipples.set(max);
        if (oldMax != this.maxActiveRipples.get())
            Options.getInstance().setDirty();
    }

    /**
     * @return the JavaFX max active ripples property
     */
    public IntegerProperty maxActiveRipplesProperty() {
        return this.maxActiveRipples;
    }

    /**
     * @return the edgeLength
     */
    public int getEdgeLength() { return edgeLength.get(); }

    /**
     * @param edgeLength the edgeLength to set
     */
    public void setEdgeLength(int edgeLength) {
        var oldEdgeLength = this.edgeLength.get();
        this.edgeLength.set(edgeLength);
        if (oldEdgeLength != edgeLength) {
            Options.getInstance().setDirty();
        }
    }

    /**
     * @return the edge length property
     */
    public IntegerProperty edgeLengthProperty() {
        return edgeLength;
    }

    /**
     * @return the windSpeed; positive numbers are clockwise, negative numbers are
     *         counter-clockwise
     */
    public double getWindSpeed() { return windSpeed; }

    /**
     * @param windSpeed the windSpeed to set; positive numbers are clockwise,
     *                  negative numbers are counter-clockwise
     */
    public void setWindSpeed(double windSpeed) {
        var oldWindSpeed = this.windSpeed;
        this.windSpeed = windSpeed;
        if (oldWindSpeed != this.windSpeed) {
            Options.getInstance().setDirty();
        }
    }

    /**
     * @return fraction of the screen that ripples will expand before dissipating
     */
    public double getRippleScreenFraction() { return rippleScreenFraction.get(); }

    /**
     * @param fraction fraction of the screen that ripples will expand before
     *                 dissipating
     */
    public void setRippleScreenFraction(double fraction) {
        var oldFrac = this.rippleScreenFraction.get();
        rippleScreenFraction.set(fraction);
        if (oldFrac != fraction)
            Options.getInstance().setDirty();
    }

    /**
     * @return JavaFX rippleScreenFraction property
     */
    public DoubleProperty rippleScreenFractionProperty() {
        return this.rippleScreenFraction;
    }

    /**
     * @return {@code true} if the visualization is in 3D mode, {@code false} for 2D
     *         mode
     */
    public boolean isThreeDMode() { return threeDMode.get(); }

    /**
     * @param threeDMode {@code true} to enable 3D mode, {@code false} for 2D mode
     */
    public void setThreeDMode(boolean threeDMode) {
        var oldMode = this.threeDMode.get();
        this.threeDMode.set(threeDMode);
        if (oldMode != threeDMode) {
            Options.getInstance().setDirty();
        }
    }

    /**
     * @return JavaFX property controlling 2D vs. 3D visualization mode
     */
    public BooleanProperty threeDModeProperty() {
        return this.threeDMode;
    }

    /**
     * @return {@code true} if 3d guidelines are being shown
     */
    public boolean isShowGuidelines() { return showGuidelines.get(); }

    /**
     * @param showGuidelines {@code true} to enable showing 3D guidelines
     */
    public void setShowGuidelines(boolean showGuidelines) {
        var oldMode = this.showGuidelines.get();
        this.showGuidelines.set(showGuidelines);
        if (oldMode != showGuidelines) {
            Options.getInstance().setDirty();
        }
    }

    /**
     * @return JavaFX property for showing 3d guidelines
     */
    public BooleanProperty showGuidelinesProperty() {
        return this.showGuidelines;
    }

    /**
     * @return {@code true} if the 3D wind rotation axis is shown
     */
    public boolean isShowRotationAxis() { return showRotationAxis.get(); }

    /**
     * @param showRotationAxis {@code true} to show the 3D wind rotation axis
     */
    public void setShowRotationAxis(boolean showRotationAxis) {
        var oldValue = this.showRotationAxis.get();
        this.showRotationAxis.set(showRotationAxis);
        if (oldValue != showRotationAxis) {
            Options.getInstance().setDirty();
        }
    }

    /**
     * @return JavaFX property for showing the 3D wind rotation axis
     */
    public BooleanProperty showRotationAxisProperty() {
        return showRotationAxis;
    }

    /**
     * @return the saved camera view state
     */
    public CameraOptions getCameraOptions() { return cameraOptions.get(); }

    /**
     * @param cameraOptions the saved camera view state
     */
    public void setCameraOptions(CameraOptions cameraOptions) {
        CameraOptions nextOptions = cameraOptions == null ? new CameraOptions() : cameraOptions;
        if (!Objects.equals(this.cameraOptions.get(), nextOptions)) {
            this.cameraOptions.set(nextOptions);
            Options.getInstance().setDirty();
        }
    }

    /**
     * @return the camera view state property
     */
    public ObjectProperty<CameraOptions> cameraOptionsProperty() {
        return cameraOptions;
    }

    @Override
    public int hashCode() {
        return Objects.hash(Boolean.valueOf(animateBackground), backgroundColor.get(), cameraOptions.get(),
                edgeLength.get(), Double.valueOf(gravity), maxActiveRipples.get(), musicianComponents,
                rippleExpansionSpeed.get(), rippleScreenFraction.get(), showGuidelines.get(), showNumbers.get(),
                showRotationAxis.get(), threeDMode.get(), Double.valueOf(windSpeed));
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj)
            return true;
        if (obj == null)
            return false;
        if (getClass() != obj.getClass())
            return false;
        UiOptions other = (UiOptions) obj;
        return animateBackground == other.animateBackground
                && Objects.equals(backgroundColor.get(), other.backgroundColor.get())
                && edgeLength.get() == other.edgeLength.get()
                && Double.doubleToLongBits(gravity) == Double.doubleToLongBits(other.gravity)
                && maxActiveRipples.get() == other.maxActiveRipples.get()
                && Objects.equals(musicianComponents, other.musicianComponents)
                && rippleExpansionSpeed.get() == other.rippleExpansionSpeed.get()
                && rippleScreenFraction.get() == other.rippleScreenFraction.get()
                && showGuidelines.get() == other.showGuidelines.get() && showNumbers.get() == other.showNumbers.get()
                && showRotationAxis.get() == other.showRotationAxis.get()
                && Objects.equals(cameraOptions.get(), other.cameraOptions.get())
                && threeDMode.get() == other.threeDMode.get()
                && Double.doubleToLongBits(windSpeed) == Double.doubleToLongBits(other.windSpeed);
    }

    @Override
    public String toString() {
        return "UiOptions [showNumbers=" + showNumbers.get() + ", backgroundColor=" + backgroundColor.get()
                + ", gravity=" + gravity + ", edgeLength=" + edgeLength.get() + ", windSpeed=" + windSpeed
                + ", animateBackground=" + animateBackground + ", rippleExpansionSpeed=" + rippleExpansionSpeed.get()
                + ", maxActiveRipples=" + maxActiveRipples.get() + ", rippleScreenFraction="
                + rippleScreenFraction.get() + ", showRotationAxis=" + showRotationAxis.get() + ", cameraOptions="
                + cameraOptions.get() + "]";
    }

    /**
     * Creates a copy of the {@link MusicianComponentOptions} with id
     * {@code musicianIdToCopy} and stores it with the id {@code id}
     * 
     * @param musicianIdToCopy id of the component to copy
     * @param id               new ID
     */
    public void copyMusicianComponentOptions(int musicianIdToCopy, int id) {
        var orig = musicianComponents.get(musicianIdToCopy);
        if (orig == null)
            throw new IllegalArgumentException(
                    "Somehow tried to make a copy of musician component " + musicianIdToCopy + " which doesn't exist");
        var copy = orig.copy();
        musicianComponents.put(id, copy);
    }

    /**
     * Copy values from another {@link UiOptions}
     * 
     * @param other the other {@link UiOptions}
     */
    public void copyFrom(UiOptions other) {
        this.showNumbers.set(other.showNumbers.get());
        this.gravity = other.gravity;
        this.edgeLength.set(other.edgeLength.get());
        this.windSpeed = other.windSpeed;
        this.animateBackground = other.animateBackground;
        this.musicianComponents.clear();
        this.musicianComponents.putAll(other.musicianComponents);
        this.backgroundColor.set(other.backgroundColor.get());
        this.rippleExpansionSpeed.set(other.rippleExpansionSpeed.get());
        this.maxActiveRipples.set(other.maxActiveRipples.get());
        this.rippleScreenFraction.set(other.rippleScreenFraction.get());
        this.threeDMode.set(other.threeDMode.get());
        this.showGuidelines.set(other.showGuidelines.get());
        this.showRotationAxis.set(other.showRotationAxis.get());
        this.cameraOptions.set(other.cameraOptions.get());
    }

}