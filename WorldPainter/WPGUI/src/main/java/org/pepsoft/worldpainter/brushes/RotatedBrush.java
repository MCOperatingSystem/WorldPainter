/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package org.pepsoft.worldpainter.brushes;

/**
 * A brush which can rotate another brush an arbitrary angle around its center. Radius and level are propagated to the
 * encapsulated brush.
 * 
 * @author SchmitzP
 */
public final class RotatedBrush extends AbstractBrush {
    private RotatedBrush(Brush brush, int degrees) {
        super(brush.getName());
        this.brush = brush;
        this.degrees = degrees;
        radius = brush.getRadius();
        level = brush.getLevel();
        cacheAllStrengths();
    }

    public Brush getBrush() {
        return brush;
    }

    public int getDegrees() {
        return degrees;
    }
    
    public void setDegrees(int degrees) {
        if (degrees != this.degrees) {
            this.degrees = degrees;
            cacheAllStrengths();
        }
    }
    
    @Override
    public int getRadius() {
        return radius;
    }

    @Override
    public void setRadius(int radius) {
        if (radius != this.radius) {
            this.radius = radius;
            brush.setRadius(radius);
            cacheAllStrengths();
        }
    }

    @Override
    public int getEffectiveRadius() {
        return effectiveRadius;
    }

    @Override
    public float getLevel() {
        return level;
    }

    @Override
    public void setLevel(float level) {
        if (level != this.level) {
            this.level = level;
            brush.setLevel(level);
            if (fullStrengthCache == null) {
                cacheAllStrengths();
            }
        }
    }

    @Override
    public BrushShape getBrushShape() {
        return brush.getBrushShape();
    }

    @Override
    public float getStrength(int dx, int dy) {
        final int x = dx + effectiveRadius, y = dy + effectiveRadius;
        if ((x < 0) || (x >= diameter) || (y < 0) || (y >= diameter)) {
            return 0.0f;
        } else if (level == 1.0f) {
            return fullStrengthCache[x + y * diameter];
        } else {
            return fullStrengthCache[x + y * diameter] * level;
        }
    }

    @Override
    public float getFullStrength(int dx, int dy) {
        final int x = dx + effectiveRadius, y = dy + effectiveRadius;
        if ((x < 0) || (x >= diameter) || (y < 0) || (y >= diameter)) {
            return 0.0f;
        } else {
            return fullStrengthCache[x + y * diameter];
        }
    }

    @Override
    public RotatedBrush clone() {
        RotatedBrush clone = (RotatedBrush) super.clone();
        clone.brush = brush.clone();
        return clone;
    }
    
    /**
     * Rotate the brush mask around its centre. This is done by hand rather than with {@code AffineTransformOp}, because
     * the size and origin of the rasters it creates differ between Java versions (since Java 27 the origin can be
     * -1,-1, which put the edge of the brush outside the raster).
     */
    private void cacheAllStrengths() {
        final int d = radius * 2 + 1;
        final float[] mask = new float[d * d];
        for (int dy = -radius; dy <= radius; dy++) {
            for (int dx = -radius; dx <= radius; dx++) {
                mask[dx + radius + (dy + radius) * d] = brush.getFullStrength(dx, dy);
            }
        }

        final double a = Math.toRadians(degrees), sin = Math.sin(a), cos = Math.cos(a);
        effectiveRadius = (int) Math.ceil((d * (Math.abs(cos) + Math.abs(sin)) - 1) / 2 - EPSILON);
        diameter = effectiveRadius * 2 + 1;
        fullStrengthCache = new float[diameter * diameter];
        final double edge = radius + 0.5 + EPSILON; // The outside edge of the outermost blocks of the original brush
        for (int dy = -effectiveRadius; dy <= effectiveRadius; dy++) {
            for (int dx = -effectiveRadius; dx <= effectiveRadius; dx++) {
                // Rotate back to find the corresponding location on the original brush
                final double x = dx * cos + dy * sin, y = dy * cos - dx * sin;
                if ((Math.abs(x) <= edge) && (Math.abs(y) <= edge)) {
                    fullStrengthCache[dx + effectiveRadius + (dy + effectiveRadius) * diameter] = interpolate(mask, d, x + radius, y + radius);
                }
            }
        }
    }

    private static float interpolate(float[] mask, int d, double x, double y) {
        x = Math.max(0, Math.min(d - 1, x));
        y = Math.max(0, Math.min(d - 1, y));
        final int x1 = (int) x, y1 = (int) y, x2 = Math.min(x1 + 1, d - 1), y2 = Math.min(y1 + 1, d - 1);
        final float fx = (float) (x - x1), fy = (float) (y - y1);
        final float top = mask[x1 + y1 * d] + (mask[x2 + y1 * d] - mask[x1 + y1 * d]) * fx;
        final float bottom = mask[x1 + y2 * d] + (mask[x2 + y2 * d] - mask[x1 + y2 * d]) * fx;
        return top + (bottom - top) * fy;
    }

    /**
     * Rotate a brush in the most efficient way possible. If no rotation is
     * necessary or applicable, this method returns the original brush. If the
     * specified brush is already a rotated brush, a new rotated brush based on
     * the original non-rotated brush is returned, to avoid unnecessary double
     * rotations.
     * 
     * @param brush The brush to rotate.
     * @param degrees The number of degrees to rotate the brush clockwise.
     * @return The specified brush, rotated as specified.
     */
    public static Brush rotate(Brush brush, int degrees) {
        degrees = Math.floorMod(degrees, 360);
        if (degrees == 0) {
            return brush;
        } else if (brush instanceof RotatedBrush) {
            int adjustedDegrees = Math.floorMod(((RotatedBrush) brush).degrees + degrees, 360);
            if (adjustedDegrees == 0) {
                return ((RotatedBrush) brush).brush;
            } else {
                return new RotatedBrush(((RotatedBrush) brush).brush, adjustedDegrees);
            }
        } else if ((brush instanceof SymmetricBrush) && ((SymmetricBrush) brush).isRotationallySymmetric()) {
            return brush;
        } else {
            return new RotatedBrush(brush, degrees);
        }
    }
    
    private Brush brush;
    private int radius, effectiveRadius, degrees, diameter;
    private float level;
    private float[] fullStrengthCache;

    private static final double EPSILON = 1e-6;
}