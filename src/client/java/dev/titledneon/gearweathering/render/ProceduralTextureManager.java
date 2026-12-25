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

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Manages cached procedural GPU dynamic textures for items and armor overlays.
 * Automatically extracts pixel masks from whatever resource pack is active and frees
 * evicted GPU textures cleanly on LRU eviction or resource pack reload (F3+T).
 */
public final class ProceduralTextureManager {
    private static final AtomicInteger TEXTURE_SEQ = new AtomicInteger(1);
    private static final Map<Identifier, SpriteSource> SPRITE_SOURCES = new ConcurrentHashMap<>();

    private static LruCache<ItemCacheKey, WeatheredItemAsset> itemCache = createItemCache();
    private static LruCache<ArmorCacheKey, WeatheredArmorAsset> armorCache = createArmorCache();

    private ProceduralTextureManager() {
    }

    private static LruCache<ItemCacheKey, WeatheredItemAsset> createItemCache() {
        int maxEntries = GearWeatheringClient.config().maxOverlayCacheEntries;
        return new LruCache<>(maxEntries, asset -> releaseTexture(asset.textureId()));
    }

    private static LruCache<ArmorCacheKey, WeatheredArmorAsset> createArmorCache() {
        int maxEntries = Math.max(64, GearWeatheringClient.config().maxOverlayCacheEntries / 2);
        return new LruCache<>(maxEntries, asset -> {
            if (asset.overlayTextureId() != null) {
                releaseTexture(asset.overlayTextureId());
            }
            if (asset.emissiveTextureId() != null) {
                releaseTexture(asset.emissiveTextureId());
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

        SpriteSource source = getOrExtractSpriteSource(contents);
        if (source == null || source.mask.opaqueCount() == 0) {
            return null;
        }

        int[] weatheredArgb = ProceduralWearSynthesizer.synthesizeItem(
                source.baseArgb,
                source.mask,
                spriteName.hashCode(),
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

        Identifier textureId = uploadArgbTexture("dynamic/item_" + TEXTURE_SEQ.getAndIncrement(), source.width, source.height, weatheredArgb);
        WeatheredItemAsset asset = new WeatheredItemAsset(textureId, source.width, source.height, chipped);
        itemCache.put(key, asset);
        return asset;
    }

    public static WeatheredArmorAsset getOrCreateArmorAsset(boolean isLeggingsLayer, WearParams params, int seed) {
        ArmorCacheKey key = new ArmorCacheKey(isLeggingsLayer, params, seed);
        WeatheredArmorAsset cached = armorCache.get(key);
        if (cached != null) {
            return cached;
        }

        boolean needsBaseOverlay = params.wearSeverity() > 0.0f
                || params.frostLevel() > 0.0f
                || params.bootSnowLevel() > 0.0f
                || params.wetnessLevel() > 0.0f
                || params.mudLevel() > 0.0f
                || params.ashEmberLevel() > 0.0f;

        Identifier overlayId = null;
        if (needsBaseOverlay) {
            int[] overlayArgb = ProceduralWearSynthesizer.synthesizeArmorOverlay(isLeggingsLayer, params, seed);
            overlayId = uploadArgbTexture("dynamic/armor_" + TEXTURE_SEQ.getAndIncrement(), 64, 32, overlayArgb);
        }

        Identifier emissiveId = null;
        if (params.needsEmissiveArmorPass()) {
            int[] emissiveArgb = ProceduralWearSynthesizer.synthesizeArmorEmissive(params, seed);
            emissiveId = uploadArgbTexture("dynamic/armor_emissive_" + TEXTURE_SEQ.getAndIncrement(), 64, 32, emissiveArgb);
        }

        WeatheredArmorAsset asset = new WeatheredArmorAsset(overlayId, emissiveId);
        armorCache.put(key, asset);
        return asset;
    }

    private static SpriteSource getOrExtractSpriteSource(SpriteContents contents) {
        Identifier name = contents.name();
        SpriteSource existing = SPRITE_SOURCES.get(name);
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

        int[] argb = new int[width * height];
        for (int y = 0; y < height; y++) {
            int row = y * width;
            for (int x = 0; x < width; x++) {
                argb[row + x] = original.getPixel(x, y);
            }
        }

        SpriteMask mask = SpriteMask.analyze(argb, width, height);
        SpriteSource source = new SpriteSource(width, height, argb, mask);
        SPRITE_SOURCES.put(name, source);
        return source;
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
        itemCache.clear();
        armorCache.clear();
        itemCache = createItemCache();
        armorCache = createArmorCache();
    }

    public static int cachedItemTextureCount() {
        return itemCache.size();
    }

    public static int cachedArmorTextureCount() {
        return armorCache.size();
    }

    private record SpriteSource(int width, int height, int[] baseArgb, SpriteMask mask) {
    }

    private record ItemCacheKey(Identifier spriteName, WearParams params) {
    }

    private record ArmorCacheKey(boolean isLeggingsLayer, WearParams params, int seed) {
    }

    public record WeatheredItemAsset(Identifier textureId, int width, int height, boolean[] chippedPixels) {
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

    public record WeatheredArmorAsset(Identifier overlayTextureId, Identifier emissiveTextureId) {
    }
}
