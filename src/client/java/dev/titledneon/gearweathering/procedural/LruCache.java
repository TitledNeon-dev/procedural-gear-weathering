package dev.titledneon.gearweathering.procedural;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Bounded LRU cache with an eviction callback (used to free OpenGL dynamic textures cleanly).
 */
public final class LruCache<K, V> {
    private final int maxEntries;
    private final Consumer<V> onEvict;
    private final LinkedHashMap<K, V> map;

    public LruCache(int maxEntries, Consumer<V> onEvict) {
        this.maxEntries = Math.max(1, maxEntries);
        this.onEvict = onEvict;
        this.map = new LinkedHashMap<>(Math.min(64, this.maxEntries), 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                if (size() > LruCache.this.maxEntries) {
                    if (LruCache.this.onEvict != null && eldest.getValue() != null) {
                        LruCache.this.onEvict.accept(eldest.getValue());
                    }
                    return true;
                }
                return false;
            }
        };
    }

    public synchronized V get(K key) {
        return map.get(key);
    }

    public synchronized V put(K key, V value) {
        V previous = map.put(key, value);
        if (previous != null && previous != value && onEvict != null) {
            onEvict.accept(previous);
        }
        return previous;
    }

    public synchronized int size() {
        return map.size();
    }

    public synchronized void clear() {
        if (onEvict != null) {
            for (V value : map.values()) {
                if (value != null) {
                    onEvict.accept(value);
                }
            }
        }
        map.clear();
    }
}
