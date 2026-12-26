package org.mcos.worldpainter;

/** What the engine calls instead of Math.fma (see quickfma.py). */
public final class Quick {
    private Quick() { }

    /** a * b + c. The product of two floats is exact in a double, so at most the last bit differs, and hardly ever. */
    public static float fma(float a, float b, float c) { return (float) ((double) a * b + c); }
}
