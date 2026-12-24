package dev.titledneon.gearweathering.procedural;

/**
 * Allocation-free deterministic 2D hash, value noise, and Worley cellular noise
 * used for procedural scratches, fracture cracks, frost crystals, mud splatters, and embers.
 */
public final class ProceduralNoise {
    private ProceduralNoise() {
    }

    /** Mixes three 32-bit integers into a well-distributed pseudo-random hash. */
    public static int hash2D(int x, int y, int seed) {
        int h = seed ^ (x * 0x27d4eb2d);
        h = Integer.rotateLeft(h, 13) * 0x165667b1;
        h ^= y * 0x85ebca6b;
        h ^= (h >>> 15);
        h *= 0x2c1b3c6d;
        h ^= (h >>> 12);
        h *= 0x297a2d39;
        h ^= (h >>> 15);
        return h;
    }

    /** Returns a deterministic float in [0, 1). */
    public static float hashFloat(int x, int y, int seed) {
        return (hash2D(x, y, seed) & 0x00FFFFFF) / (float) 0x01000000;
    }

    /** Smooth 2D value noise in [0, 1]. */
    public static float valueNoise(float x, float y, int seed) {
        int x0 = floorInt(x);
        int y0 = floorInt(y);
        float fx = x - x0;
        float fy = y - y0;

        float u = smoothstep(fx);
        float v = smoothstep(fy);

        float n00 = hashFloat(x0, y0, seed);
        float n10 = hashFloat(x0 + 1, y0, seed);
        float n01 = hashFloat(x0, y0 + 1, seed);
        float n11 = hashFloat(x0 + 1, y0 + 1, seed);

        float nx0 = lerp(n00, n10, u);
        float nx1 = lerp(n01, n11, u);
        return lerp(nx0, nx1, v);
    }

    /** Two-octave fractal value noise in [0, 1]. */
    public static float fbm2(float x, float y, int seed) {
        float a = valueNoise(x, y, seed);
        float b = valueNoise(x * 2.07f + 13.1f, y * 2.07f - 7.3f, seed ^ 0x517cc1b7);
        return a * 0.65f + b * 0.35f;
    }

    /**
     * Worley cell edge metric (F2 - F1) in [0, ~1]: values close to 0 lie directly
     * along sharp Voronoi cell boundaries, ideal for organic jagged cracks and frost veins.
     */
    public static float worleyEdge(float x, float y, int seed) {
        int cx = floorInt(x);
        int cy = floorInt(y);

        float f1 = Float.MAX_VALUE;
        float f2 = Float.MAX_VALUE;

        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                int gx = cx + dx;
                int gy = cy + dy;
                float px = gx + hashFloat(gx, gy, seed);
                float py = gy + hashFloat(gx, gy, seed ^ 0x9e3779b9);

                float vx = px - x;
                float vy = py - y;
                float distSq = vx * vx + vy * vy;

                if (distSq < f1) {
                    f2 = f1;
                    f1 = distSq;
                } else if (distSq < f2) {
                    f2 = distSq;
                }
            }
        }

        return (float) (Math.sqrt(f2) - Math.sqrt(f1));
    }

    public static float clamp01(float value) {
        if (value <= 0.0f) {
            return 0.0f;
        }
        return Math.min(value, 1.0f);
    }

    public static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float smoothstep(float t) {
        return t * t * (3.0f - 2.0f * t);
    }

    private static int floorInt(float x) {
        int i = (int) x;
        return x < i ? i - 1 : i;
    }
}
