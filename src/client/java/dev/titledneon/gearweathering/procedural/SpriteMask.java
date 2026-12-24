package dev.titledneon.gearweathering.procedural;

import java.util.Arrays;

/**
 * Resource-pack-agnostic structural analysis of any item sprite's pixel grid.
 * Works identically on 16x, 32x, 64x, 128x+ textures without hardcoded item masks.
 */
public final class SpriteMask {
    private static final int ALPHA_THRESHOLD = 24;

    private final int width;
    private final int height;
    private final int scaleFactor;
    private final boolean[] opaque;
    private final int[] edgeDistance;
    private final boolean[] woodLike;
    private final int minX;
    private final int maxX;
    private final int minY;
    private final int maxY;
    private final int opaqueCount;

    private SpriteMask(
            int width,
            int height,
            int scaleFactor,
            boolean[] opaque,
            int[] edgeDistance,
            boolean[] woodLike,
            int minX,
            int maxX,
            int minY,
            int maxY,
            int opaqueCount
    ) {
        this.width = width;
        this.height = height;
        this.scaleFactor = scaleFactor;
        this.opaque = opaque;
        this.edgeDistance = edgeDistance;
        this.woodLike = woodLike;
        this.minX = minX;
        this.maxX = maxX;
        this.minY = minY;
        this.maxY = maxY;
        this.opaqueCount = opaqueCount;
    }

    /**
     * Analyzes an ARGB pixel array (standard {@code 0xAARRGGBB} layout) to compute
     * silhouette opacity, inward distance from edges, bounding box, and handle/wood pixels.
     */
    public static SpriteMask analyze(int[] argb, int width, int height) {
        int size = width * height;
        boolean[] opaque = new boolean[size];
        boolean[] woodLike = new boolean[size];
        int[] edgeDist = new int[size];
        Arrays.fill(edgeDist, Integer.MAX_VALUE);

        int minX = width;
        int maxX = -1;
        int minY = height;
        int maxY = -1;
        int opaqueCount = 0;

        for (int y = 0; y < height; y++) {
            int row = y * width;
            for (int x = 0; x < width; x++) {
                int idx = row + x;
                int pixel = argb[idx];
                int alpha = (pixel >>> 24) & 0xFF;
                if (alpha > ALPHA_THRESHOLD) {
                    opaque[idx] = true;
                    opaqueCount++;
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                    woodLike[idx] = isWarmWoodPixel(pixel);
                }
            }
        }

        // Multi-source BFS from silhouette boundary pixels (distance = 0 at outer edge).
        int[] queue = new int[Math.max(1, opaqueCount)];
        int head = 0;
        int tail = 0;

        for (int y = 0; y < height; y++) {
            int row = y * width;
            for (int x = 0; x < width; x++) {
                int idx = row + x;
                if (!opaque[idx]) {
                    continue;
                }
                boolean touchesTransparent =
                        x == 0 || x == width - 1 || y == 0 || y == height - 1
                                || !opaque[idx - 1]
                                || !opaque[idx + 1]
                                || !opaque[idx - width]
                                || !opaque[idx + width];
                if (touchesTransparent) {
                    edgeDist[idx] = 0;
                    queue[tail++] = idx;
                }
            }
        }

        while (head < tail) {
            int cur = queue[head++];
            int cx = cur % width;
            int cy = cur / width;
            int nextDist = edgeDist[cur] + 1;

            if (cx > 0 && opaque[cur - 1] && edgeDist[cur - 1] > nextDist) {
                edgeDist[cur - 1] = nextDist;
                queue[tail++] = cur - 1;
            }
            if (cx + 1 < width && opaque[cur + 1] && edgeDist[cur + 1] > nextDist) {
                edgeDist[cur + 1] = nextDist;
                queue[tail++] = cur + 1;
            }
            if (cy > 0 && opaque[cur - width] && edgeDist[cur - width] > nextDist) {
                edgeDist[cur - width] = nextDist;
                queue[tail++] = cur - width;
            }
            if (cy + 1 < height && opaque[cur + width] && edgeDist[cur + width] > nextDist) {
                edgeDist[cur + width] = nextDist;
                queue[tail++] = cur + width;
            }
        }

        if (opaqueCount == 0) {
            minX = 0;
            maxX = Math.max(0, width - 1);
            minY = 0;
            maxY = Math.max(0, height - 1);
        }

        int scaleFactor = Math.max(1, Math.min(width, height) / 16);
        return new SpriteMask(
                width, height, scaleFactor,
                opaque, edgeDist, woodLike,
                minX, maxX, minY, maxY, opaqueCount
        );
    }

    /**
     * Heuristic to distinguish wooden tool handles from metal/stone/gem blades.
     * Used only to bias scratches/glint toward working surfaces — never blocks effects entirely.
     */
    private static boolean isWarmWoodPixel(int argb) {
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        // Warm brown range: R noticeably > G > B, low blue channel, moderate brightness.
        return r > 55 && r < 175 && g > 30 && g < 130 && b < 80
                && (r - g) >= 12 && (g - b) >= 12;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    /** Resolution multiplier relative to classic 16x16 Minecraft textures (1 for 16x, 2 for 32x, 4 for 64x, etc.). */
    public int scaleFactor() {
        return scaleFactor;
    }

    public boolean isOpaque(int x, int y) {
        return opaque[y * width + x];
    }

    public int edgeDistance(int x, int y) {
        return edgeDistance[y * width + x];
    }

    public boolean isWoodLike(int x, int y) {
        return woodLike[y * width + x];
    }

    /** Normalized vertical position within the item silhouette: 0.0 at top, 1.0 at bottom. */
    public float normalizedY(int y) {
        int span = maxY - minY;
        if (span <= 0) {
            return 0.5f;
        }
        return ProceduralNoise.clamp01((float) (y - minY) / (float) span);
    }

    /** Normalized horizontal position within the item silhouette: 0.0 at left, 1.0 at right. */
    public float normalizedX(int x) {
        int span = maxX - minX;
        if (span <= 0) {
            return 0.5f;
        }
        return ProceduralNoise.clamp01((float) (x - minX) / (float) span);
    }

    public int opaqueCount() {
        return opaqueCount;
    }

    /** Counts opaque 4-neighbors around (x, y) to avoid severing 1-pixel-thin handles/blades during chipping. */
    public int opaqueNeighborCount(int x, int y) {
        int count = 0;
        if (x > 0 && opaque[y * width + (x - 1)]) count++;
        if (x + 1 < width && opaque[y * width + (x + 1)]) count++;
        if (y > 0 && opaque[(y - 1) * width + x]) count++;
        if (y + 1 < height && opaque[(y + 1) * width + x]) count++;
        return count;
    }
}
