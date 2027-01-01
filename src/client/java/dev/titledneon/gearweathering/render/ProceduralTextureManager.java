package dev.titledneon.gearweathering.render;

import com.mojang.blaze3d.platform.NativeImage;
import dev.titledneon.gearweathering.GearWeatheringClient;
import dev.titledneon.gearweathering.mixin.SpriteContentsAccessor;
import dev.titledneon.gearweathering.procedural.LruCache;
import dev.titledneon.gearweathering.procedural.ProceduralWearSynthesizer;
import dev.titledneon.gearweathering.procedural.SpriteMask;
import dev.titledneon.gearweathering.procedural.WearParams;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Manages cached procedural GPU dynamic textures for items and real alpha-masked armor overlays.
 * Loads actual armor &amp; item textures from whatever resource pack is active and frees evicted GPU
 * textures cleanly on LRU eviction or resource pack reload (F3+T).
 */
public final class ProceduralTextureManager {
    private static final AtomicInteger TEXTURE_SEQ = new AtomicInteger(1);
    private static final Map<Identifier, PixelSource> SPRITE_SOURCES = new ConcurrentHashMap<>();
    private static final Map<Identifier, PixelSource> ARMOR_SOURCES = new ConcurrentHashMap<>();

    private static LruCache<ItemCacheKey, WeatheredItemAsset> itemCache = createItemCache();
    private static LruCache<ArmorCacheKey, WeatheredArmorAsset> armorCache = createArmorCache();

    private ProceduralTextureManager() {
    }

    private static LruCache<ItemCacheKey, WeatheredItemAsset> createItemCache() {
        int maxEntries = GearWeatheringClient.config().maxOverlayCacheEntries;
        return new LruCache<>(maxEntries, asset -> {
            releaseTexture(asset.textureId());
            if (asset.emberTextureId() != null) {
                releaseTexture(asset.emberTextureId());
            }
        });
    }

    private static LruCache<ArmorCacheKey, WeatheredArmorAsset> createArmorCache() {
        int maxEntries = Math.max(64, GearWeatheringClient.config().maxOverlayCacheEntries / 2);
        return new LruCache<>(maxEntries, asset -> {
            if (asset.overlayTextureId() != null) {
                releaseTexture(asset.overlayTextureId());
            }
            if (asset.emberTextureId() != null) {
                releaseTexture(asset.emberTextureId());
            }
        });
    }

    public static WeatheredItemAsset getOrCreateItemAsset(TextureAtlasSprite sprite, WearParams params) {
        SpriteContents contents = sprite.contents();
        Identifier spriteName = contents.name();
        ItemCacheKey key = new ItemCacheKey(spriteName, params);

        WeatheredItemAsset cached = itemCache.get(key);
        if (cached != null) {
            return cached;
        }

        PixelSource source = getOrExtractSpriteSource(contents);
        if (source == null || source.mask.opaqueCount() == 0) {
            return null;
        }

        int seed = spriteName.hashCode();
        int[] weatheredArgb = ProceduralWearSynthesizer.synthesizeItem(
                source.baseArgb,
                source.mask,
                seed,
                params
        );

        boolean[] chipped = null;
        if (params.allowEdgeChipping()) {
            boolean anyChipped = false;
            boolean[] chipMask = new boolean[weatheredArgb.length];
            for (int i = 0; i < weatheredArgb.length; i++) {
                boolean wasOpaque = ((source.baseArgb[i] >>> 24) & 0xFF) > 24;
                boolean nowTransparent = ((weatheredArgb[i] >>> 24) & 0xFF) <= 4;
                if (wasOpaque && nowTransparent) {
                    chipMask[i] = true;
                    anyChipped = true;
                }
            }
            if (anyChipped) {
                chipped = chipMask;
            }
        }

        Identifier textureId = uploadArgbTexture(
                "dynamic/item_" + TEXTURE_SEQ.getAndIncrement(),
                source.width,
                source.height,
                weatheredArgb
        );

        Identifier emberId = null;
        if (params.ashEmberLevel() > 0.0f) {
            int[] emberArgb = ProceduralWearSynthesizer.synthesizeItemEmbers(source.mask, chipped, seed, params);
            if (hasAnyVisiblePixel(emberArgb)) {
                emberId = uploadArgbTexture(
                        "dynamic/item_ember_" + TEXTURE_SEQ.getAndIncrement(),
                        source.width,
                        source.height,
                        emberArgb
                );
            }
        }

        WeatheredItemAsset asset = new WeatheredItemAsset(textureId, emberId, source.width, source.height, chipped);
        itemCache.put(key, asset);
        return asset;
    }

    public static WeatheredArmorAsset getOrCreateArmorAsset(
            Identifier baseArmorTextureId,
            boolean isLeggingsLayer,
            WearParams params,
            int seed
    ) {
        ArmorCacheKey key = new ArmorCacheKey(baseArmorTextureId, isLeggingsLayer, params, seed);
        WeatheredArmorAsset cached = armorCache.get(key);
        if (cached != null) {
            return cached;
        }

        PixelSource armorSource = getOrLoadArmorSource(baseArmorTextureId);
        if (armorSource == null || armorSource.mask.opaqueCount() == 0) {
            return null;
        }

        int[] overlayArgb = ProceduralWearSynthesizer.synthesizeArmorOverlay(
                armorSource.baseArgb,
                armorSource.mask,
                isLeggingsLayer,
                params,
                seed
        );
        Identifier overlayId = uploadArgbTexture(
                "dynamic/armor_" + TEXTURE_SEQ.getAndIncrement(),
                armorSource.width,
                armorSource.height,
                overlayArgb
        );

        Identifier emberId = null;
        if (params.ashEmberLevel() > 0.0f) {
            int[] emberArgb = ProceduralWearSynthesizer.synthesizeArmorEmbers(armorSource.mask, params, seed);
            if (hasAnyVisiblePixel(emberArgb)) {
                emberId = uploadArgbTexture(
                        "dynamic/armor_ember_" + TEXTURE_SEQ.getAndIncrement(),
                        armorSource.width,
                        armorSource.height,
                        emberArgb
                );
            }
        }

        WeatheredArmorAsset asset = new WeatheredArmorAsset(overlayId, emberId);
        armorCache.put(key, asset);
        return asset;
    }

    private static boolean hasAnyVisiblePixel(int[] argb) {
        for (int p : argb) {
            if (((p >>> 24) & 0xFF) > 10) {
                return true;
            }
        }
        return false;
    }

    private static PixelSource getOrExtractSpriteSource(SpriteContents contents) {
        Identifier name = contents.name();
        PixelSource existing = SPRITE_SOURCES.get(name);
        if (existing != null) {
            return existing;
        }

        NativeImage original = ((SpriteContentsAccessor) contents).gearWeathering$getOriginalImage();
        if (original == null) {
            return null;
        }

        int width = Math.min(contents.width(), original.getWidth());
        int height = Math.min(contents.height(), original.getHeight());
        if (width <= 0 || height <= 0) {
            return null;
        }

        PixelSource source = extractPixelSource(original, width, height);
        SPRITE_SOURCES.put(name, source);
        return source;
    }

    private static PixelSource getOrLoadArmorSource(Identifier textureId) {
        PixelSource existing = ARMOR_SOURCES.get(textureId);
        if (existing != null) {
            return existing;
        }

        Optional<Resource> resourceOpt = Minecraft.getInstance().getResourceManager().getResource(textureId);
        if (resourceOpt.isEmpty()) {
            return null;
        }

        try (InputStream stream = resourceOpt.get().open();
             NativeImage image = NativeImage.read(stream)) {
            int width = image.getWidth();
            int height = image.getHeight();
            if (width <= 0 || height <= 0) {
                return null;
            }
            PixelSource source = extractPixelSource(image, width, height);
            ARMOR_SOURCES.put(textureId, source);
            return source;
        } catch (IOException e) {
            GearWeatheringClient.LOGGER.warn("Failed to read base armor texture {} for alpha masking", textureId, e);
            return null;
        }
    }

    private static PixelSource extractPixelSource(NativeImage image, int width, int height) {
        int[] argb = new int[width * height];
        for (int y = 0; y < height; y++) {
            int row = y * width;
            for (int x = 0; x < width; x++) {
                argb[row + x] = image.getPixel(x, y);
            }
        }
        SpriteMask mask = SpriteMask.analyze(argb, width, height);
        return new PixelSource(width, height, argb, mask);
    }

    private static Identifier uploadArgbTexture(String path, int width, int height, int[] argb) {
        NativeImage image = new NativeImage(width, height, false);
        for (int y = 0; y < height; y++) {
            int row = y * width;
            for (int x = 0; x < width; x++) {
                image.setPixel(x, y, argb[row + x]);
            }
        }

        Identifier id = Identifier.fromNamespaceAndPath(GearWeatheringClient.MOD_ID, path);
        DynamicTexture texture = new DynamicTexture(() -> id.toString(), image);
        texture.upload();

        TextureManager textureManager = Minecraft.getInstance().getTextureManager();
        textureManager.register(id, texture);
        return id;
    }

    private static void releaseTexture(Identifier id) {
        Minecraft client = Minecraft.getInstance();
        if (client == null) {
            return;
        }
        Runnable releaseAction = () -> {
            TextureManager tm = client.getTextureManager();
            if (tm != null) {
                tm.release(id);
            }
        };
        if (client.isSameThread()) {
            releaseAction.run();
        } else {
            client.execute(releaseAction);
        }
    }

    public static void clearAll() {
        SPRITE_SOURCES.clear();
        ARMOR_SOURCES.clear();
        itemCache.clear();
        armorCache.clear();
        itemCache = createItemCache();
        armorCache = createArmorCache();
        WeatheringRenderTypes.onResourceReload();
    }

    public static int cachedItemTextureCount() {
        return itemCache.size();
    }

    public static int cachedArmorTextureCount() {
        return armorCache.size();
    }

    private record PixelSource(int width, int height, int[] baseArgb, SpriteMask mask) {
    }

    private record ItemCacheKey(Identifier spriteName, WearParams params) {
    }

    private record ArmorCacheKey(Identifier baseArmorTexture, boolean isLeggingsLayer, WearParams params, int seed) {
    }

    public record WeatheredItemAsset(
            Identifier textureId,
            Identifier emberTextureId,
            int width,
            int height,
            boolean[] chippedPixels
    ) {
        public boolean hasChippedPixels() {
            return chippedPixels != null;
        }

        public boolean isChippedPixel(int px, int py) {
            if (chippedPixels == null || px < 0 || py < 0 || px >= width || py >= height) {
                return false;
            }
            return chippedPixels[py * width + px];
        }
    }

    public record WeatheredArmorAsset(Identifier overlayTextureId, Identifier emberTextureId) {
    }
}
