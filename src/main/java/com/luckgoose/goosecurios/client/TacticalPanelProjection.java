package com.luckgoose.goosecurios.client;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Pure-math 3D perspective projection and exact homography inverse for tilted tactical UI cards.
 *
 * <p>Maps panel-local coordinates {@code (0..panelW, 0..panelH)} onto a tilted 3D quad in GUI space
 * using the same perspective formula as CSS {@code perspective(D) rotateY(yaw) rotateX(pitch)},
 * and inverts the exact 2D-to-2D homography for pixel-accurate mouse hit-testing.
 */
public final class TacticalPanelProjection {
    public record LocalPoint(double x, double y) {
    }

    private final float guiWidth;
    private final float guiHeight;
    private final float panelWidth;
    private final float panelHeight;
    private final float focalDistance;
    private final Matrix4f perspective;
    private final Matrix4f model;
    private final Matrix4f combined;
    private final Matrix3f inverseHomography;
    private final boolean invertible;

    public TacticalPanelProjection(float guiWidth, float guiHeight,
                                   float panelX, float panelY,
                                   float panelWidth, float panelHeight,
                                   float pivotNormX, float pivotNormY,
                                   float yawDeg, float pitchDeg,
                                   float focalDistance) {
        this.guiWidth = Math.max(1.0F, guiWidth);
        this.guiHeight = Math.max(1.0F, guiHeight);
        this.panelWidth = Math.max(0.0F, panelWidth);
        this.panelHeight = Math.max(0.0F, panelHeight);
        this.focalDistance = Math.max(120.0F, focalDistance);
        this.perspective = buildPerspective(this.guiWidth, this.guiHeight, this.focalDistance);

        float pivotLocalX = this.panelWidth * pivotNormX;
        float pivotLocalY = this.panelHeight * pivotNormY;
        float pivotScreenX = panelX + pivotLocalX;
        float pivotScreenY = panelY + pivotLocalY;

        this.model = new Matrix4f()
                .translate(pivotScreenX, pivotScreenY, 0.0F)
                .rotateX((float) Math.toRadians(pitchDeg))
                .rotateY((float) Math.toRadians(yawDeg))
                .translate(-pivotLocalX, -pivotLocalY, 0.0F);
        this.combined = new Matrix4f(this.perspective).mul(this.model);

        Matrix3f homography = new Matrix3f(
                combined.m00(), combined.m01(), combined.m03(),
                combined.m10(), combined.m11(), combined.m13(),
                combined.m30(), combined.m31(), combined.m33()
        );
        if (Math.abs(homography.determinant()) > 1.0E-8F) {
            this.inverseHomography = homography.invert();
            this.invertible = true;
        } else {
            this.inverseHomography = new Matrix3f();
            this.invertible = false;
        }
    }

    public static Matrix4f buildPerspective(float guiWidth, float guiHeight, float focalDistance) {
        float cx = guiWidth * 0.5F;
        float cy = guiHeight * 0.5F;
        Matrix4f m = new Matrix4f().zero();
        m.m00(focalDistance / cx);
        m.m30(-focalDistance);
        m.m11(-focalDistance / cy);
        m.m31(focalDistance);
        m.m22(-0.001F);
        m.m23(-1.0F);
        m.m33(focalDistance);
        return m;
    }

    public Matrix4f perspectiveMatrix() {
        return new Matrix4f(perspective);
    }

    public Matrix4f modelMatrix() {
        return new Matrix4f(model);
    }

    public float panelWidth() {
        return panelWidth;
    }

    public float panelHeight() {
        return panelHeight;
    }

    /** Forward-projects a panel-local point to 2D GUI screen coordinates. */
    public LocalPoint project(float localX, float localY) {
        Vector4f clip = new Vector4f(localX, localY, 0.0F, 1.0F).mul(combined);
        if (Math.abs(clip.w) < 1.0E-6F) {
            return new LocalPoint(Double.NaN, Double.NaN);
        }
        double ndcX = clip.x / clip.w;
        double ndcY = clip.y / clip.w;
        double sx = (ndcX + 1.0D) * 0.5D * guiWidth;
        double sy = (1.0D - ndcY) * 0.5D * guiHeight;
        return new LocalPoint(sx, sy);
    }

    /** Inverts a 2D GUI screen coordinate back into panel-local coordinates. */
    public LocalPoint unproject(double screenX, double screenY) {
        if (!invertible) {
            return null;
        }
        float ndcX = (float) (2.0D * screenX / guiWidth - 1.0D);
        float ndcY = (float) (1.0D - 2.0D * screenY / guiHeight);
        Vector3f v = new Vector3f(ndcX, ndcY, 1.0F).mul(inverseHomography);
        if (Math.abs(v.z) < 1.0E-6F) {
            return null;
        }
        return new LocalPoint(v.x / v.z, v.y / v.z);
    }

    public boolean containsLocal(LocalPoint point) {
        return point != null
                && point.x() >= 0.0D && point.x() < panelWidth
                && point.y() >= 0.0D && point.y() < panelHeight;
    }

    public LocalPoint hitTest(double screenX, double screenY) {
        LocalPoint local = unproject(screenX, screenY);
        return containsLocal(local) ? local : null;
    }
}
