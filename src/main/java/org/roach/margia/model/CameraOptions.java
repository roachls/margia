package org.roach.margia.model;

import java.util.Objects;

import javafx.geometry.Point3D;

/**
 * Saved view state for the camera.
 */
public class CameraOptions {
	public static final double DEFAULT_PITCH = -20.0;
	public static final double DEFAULT_YAW = 15.0;
	public static final double DEFAULT_ZOOM = -950.0;

	private Point3D pivotPosition = Point3D.ZERO;
	private double pitch = DEFAULT_PITCH;
	private double yaw = DEFAULT_YAW;
	private double zoom = DEFAULT_ZOOM;

	public Point3D getPivotPosition() { return pivotPosition; }

	public void setPivotPosition(Point3D pivotPosition) {
		this.pivotPosition = pivotPosition == null ? Point3D.ZERO : pivotPosition;
	}

	public double getPitch() { return pitch; }

	public void setPitch(double pitch) { this.pitch = pitch; }

	public double getYaw() { return yaw; }

	public void setYaw(double yaw) { this.yaw = yaw; }

	public double getZoom() { return zoom; }

	public void setZoom(double zoom) { this.zoom = zoom; }

	@Override
	public int hashCode() {
		return Objects.hash(pivotPosition, Double.valueOf(pitch), Double.valueOf(yaw), Double.valueOf(zoom));
	}

	@Override
	public boolean equals(Object obj) {
		if (this == obj)
			return true;
		if (obj == null || getClass() != obj.getClass())
			return false;
		CameraOptions other = (CameraOptions) obj;
		return Objects.equals(pivotPosition, other.pivotPosition)
				&& Double.doubleToLongBits(pitch) == Double.doubleToLongBits(other.pitch)
				&& Double.doubleToLongBits(yaw) == Double.doubleToLongBits(other.yaw)
				&& Double.doubleToLongBits(zoom) == Double.doubleToLongBits(other.zoom);
	}
}
