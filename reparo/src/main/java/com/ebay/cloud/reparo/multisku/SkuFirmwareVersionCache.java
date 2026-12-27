package com.ebay.cloud.reparo.multisku;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Callable;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;
import org.apache.commons.lang.StringUtils;
import org.jsoup.helper.Validate;

import net.sf.json.JSONObject;

/**
 * Loads and caches each SKU's latest BIOS and BMC firmware versions.
 * <p>
 * This class owns SKU-specific cache keys, TTLs, local fallback state, and cache-miss loading.
 * Concurrent cache misses are coordinated by a strategy selected for the current runtime.
 */
public final class SkuFirmwareVersionCache {
    private static final String SKU_VERSION_MAPS_CACHE_KEY = "skuFirmwareVersionMaps";
    private static final int MEMCACHE_TTL_SECONDS = 1800;
    private static final long LOCAL_CACHE_TTL_MILLIS = 600000L;
    private static volatile LocalCacheEntry localCache;

    /**
     * Prevents instantiation because all state and operations are owned by this static cache
     * service.
     */
    private SkuFirmwareVersionCache() {
    }

    /**
     * Returns both populated firmware maps from memcache, the local fallback, or a coordinated rebuild.
     * <p>
     * Cache misses are rebuilt from SKU data. If neither cache nor the SKU lookup can provide
     * populated BIOS and BMC maps, this method fails rather than returning empty maps that could
     * incorrectly classify assets as compliant.
     *
     * @return non-empty BIOS and BMC version maps
     * @throws IllegalStateException if populated maps cannot be read or built
     */
    public static SkuFirmwareVersionMaps getVersionMaps() {
        try {
            SkuFirmwareVersionMaps cachedMaps = readVersionMaps();
            if (Objects.nonNull(cachedMaps)) {
                return cachedMaps;
            }

            Callable<SkuFirmwareVersionMaps> loadWithLock = loadCacheOrRebuild(
                    SkuFirmwareVersionCache::rebuildAndStoreVersionMaps);
            Callable<SkuFirmwareVersionMaps> loadWithoutLock = loadCacheOrRebuild(
                    SkuFirmwareVersionCache::rebuildAndStoreLocally);
            return SkuVersionMapsLoadStrategyFactory.create(loadWithLock, loadWithoutLock)
                    .load(createCacheReadOperation());
        } catch (Exception e) {
            LOG.WARN(SkuFirmwareVersionCache.class, e,
                    "Unable to load populated SKU firmware version maps.");
            throw new IllegalStateException("Unable to load populated SKU firmware version maps.", e);
        }
    }

    /**
     * Creates a cache-miss operation that rechecks the snapshot before running its rebuild policy.
     * <p>
     * The supplied operation determines whether a successful rebuild may be published to
     * memcache or only retained in the local fallback. Keeping the cache recheck here ensures both
     * policies use identical double-check behavior.
     *
     * @param rebuild operation to run only if the cache still misses
     * @return a callable that returns a populated cached snapshot or runs the supplied rebuild
     */
    private static Callable<SkuFirmwareVersionMaps> loadCacheOrRebuild(
            final Callable<SkuFirmwareVersionMaps> rebuild) {
        return new Callable<SkuFirmwareVersionMaps>() {
            /**
             * Rechecks the latest snapshot and rebuilds only when the second lookup misses.
             *
             * @return a populated cached or rebuilt snapshot
             * @throws Exception if the rebuild operation fails
             */
            @Override
            public SkuFirmwareVersionMaps call() throws Exception {
                SkuFirmwareVersionMaps maps = readVersionMaps();
                return Objects.nonNull(maps) ? maps : rebuild.call();
            }
        };
    }

    /**
     * Creates the cache-only lookup operation supplied to load coordination strategies.
     * <p>
     * A cache miss is represented by {@code null}, allowing the selected strategy to decide when
     * its cache-miss operation should run.
     *
     * @return a callable that reads the current populated snapshot without rebuilding it
     */
    private static Callable<SkuFirmwareVersionMaps> createCacheReadOperation() {
        return new Callable<SkuFirmwareVersionMaps>() {
            /**
             * Reads the current snapshot for the selected load strategy.
             *
             * @return cached maps, or {@code null} when no valid snapshot exists
             */
            @Override
            public SkuFirmwareVersionMaps call() {
                return readVersionMaps();
            }
        };
    }

    /**
     * Reads both version maps from memcache, or the fresh local snapshot when cache is paused.
     *
     * @return both maps when a valid cache entry exists; otherwise {@code null}
     */
    private static SkuFirmwareVersionMaps readVersionMaps() {
        try {
            CacheManager cacheManager = CacheManager.getInstance();
            if (!cacheManager.isPaused()) {
                Object cachedMaps = cacheManager.get(SKU_VERSION_MAPS_CACHE_KEY);
                if (cachedMaps instanceof SkuFirmwareVersionMaps) {
                    SkuFirmwareVersionMaps versionMaps = (SkuFirmwareVersionMaps) cachedMaps;
                    if (versionMaps.hasPopulatedVersions()) {
                        LOG.INFO(SkuFirmwareVersionCache.class, "Successfully read SKU firmware version maps from memcache");
                        return versionMaps;
                    }
                    LOG.WARN(SkuFirmwareVersionCache.class,
                            "Ignoring empty SKU firmware version snapshot in memcache.");
                }
            }
        } catch (Exception e) {
            LOG.WARN(SkuFirmwareVersionCache.class, e,
                    "Failed to read SKU firmware version maps from memcache; checking local fallback.");
        }

        LocalCacheEntry cacheEntry = localCache;
        if (Objects.nonNull(cacheEntry) && System.currentTimeMillis() - cacheEntry.createdAtMillis
                < LOCAL_CACHE_TTL_MILLIS && cacheEntry.maps.hasPopulatedVersions()) {
            return cacheEntry.maps;
        }
        return null;
    }

    /**
     * Loads SKU records, extracts their firmware versions, and publishes the resulting snapshot.
     * <p>
     * Malformed individual firmware fields are logged and skipped so usable entries still load.
     * The snapshot is rejected if either firmware type has no usable entries, because an empty
     * map would make every asset appear compliant to the filter matcher.
     *
     * @return populated maps
     * @throws IllegalStateException if the SKU query fails or produces no populated maps
     */
    private static SkuFirmwareVersionMaps rebuildAndStoreVersionMaps() {
        boolean isSharedCacheWriteAllowed = true;
        return rebuildAndStoreVersionMaps(isSharedCacheWriteAllowed);
    }

    /**
     * Rebuilds the maps and refreshes only this JVM's fallback cache.
     * <p>
     * This path is used when the distributed lock is unavailable or contended, so it does not
     * publish to memcache without holding the lock.
     *
     * @return populated maps
     * @throws IllegalStateException if the SKU query fails or produces no populated maps
     */
    private static SkuFirmwareVersionMaps rebuildAndStoreLocally() {
        boolean isSharedCacheWriteAllowed = false;
        return rebuildAndStoreVersionMaps(isSharedCacheWriteAllowed);
    }

    /**
     * Loads the SKU snapshot and stores it in the permitted cache tiers.
     * <p>
     * A null query result is not cached. Successful snapshots always refresh local state, while
     * memcache is updated only when the caller holds coordination that permits shared publication.
     *
     * @param isSharedCacheWriteAllowed whether publishing the snapshot to memcache is safe
     * @return populated maps
     * @throws IllegalStateException if the SKU query fails or produces no populated maps
     */
    private static SkuFirmwareVersionMaps rebuildAndStoreVersionMaps(boolean isSharedCacheWriteAllowed) {
        SkuFirmwareVersionMaps maps = loadVersionMaps();
        cacheVersionMaps(maps, isSharedCacheWriteAllowed);
        return maps;
    }

    /**
     * Queries SKU records and extracts the latest BIOS and BMC versions.
     * <p>
     * The two firmware fields share the same JSON representation, parsed by
     * {@link #getLatestFirmwareVersion(String)}.
     *
     * @return populated SKU BIOS and BMC version maps
     * @throws IllegalStateException if the SKU query fails or does not produce data for both maps
     */
    private static SkuFirmwareVersionMaps loadVersionMaps() {
        List<Entity> skuEntities;
        try {
            skuEntities = new SKUHelper().getAllSkuList();
        } catch (Exception e) {
            LOG.WARN(SkuFirmwareVersionCache.class, e,
                    "Failed to query SKU firmware versions.");
            throw new IllegalStateException("Failed to query SKU firmware versions.", e);
        }
        if (Objects.isNull(skuEntities)) {
            LOG.WARN(SkuFirmwareVersionCache.class,
                    "SKU firmware version query returned null.");
            throw new IllegalStateException("SKU firmware version query returned null.");
        }

        Map<String, String> biosVersions = new HashMap<>();
        Map<String, String> bmcVersions = new HashMap<>();
        for (Entity sku : skuEntities) {
            if (Objects.isNull(sku)) {
                LOG.WARN(SkuFirmwareVersionCache.class,
                        "SKU firmware version query returned a null SKU; skipping record.");
                continue;
            }
            String skuName = sku.getName();
            if (StringUtils.isBlank(skuName)) {
                LOG.WARN(SkuFirmwareVersionCache.class,
                        "SKU firmware version query returned an unnamed SKU; skipping record.");
                continue;
            }
            addLatestFirmwareVersion(biosVersions, skuName, sku, StateConstants.BIOS_VERSIONS);
            addLatestFirmwareVersion(bmcVersions, skuName, sku, StateConstants.BMC_VERSIONS);
        }
        try {
            return new SkuFirmwareVersionMaps(biosVersions, bmcVersions);
        } catch (IllegalArgumentException e) {
            LOG.WARN(SkuFirmwareVersionCache.class, e,
                    "SKU firmware version query did not produce populated BIOS and BMC maps.");
            throw new IllegalStateException(
                    "SKU firmware version query did not produce populated BIOS and BMC maps.", e);
        }
    }

    /**
     * Adds one SKU's latest firmware version when that field can be parsed.
     * <p>
     * BIOS and BMC fields are handled independently, so one malformed value does not discard a
     * valid value for the other firmware type. A failed field is logged and omitted; the holder
     * constructor later rejects a snapshot if an entire firmware map has no usable entries.
     *
     * @param versionMap destination map for this firmware type
     * @param skuName validated name used as the map key and warning context
     * @param sku SKU configuration containing the version field
     * @param versionAttribute SKU attribute name holding the serialized firmware versions
     */
    private static void addLatestFirmwareVersion(Map<String, String> versionMap, String skuName,
            Entity sku, String versionAttribute) {
        try {
            versionMap.put(skuName, getLatestFirmwareVersion(sku.get(versionAttribute)));
        } catch (Exception e) {
            LOG.WARN(SkuFirmwareVersionCache.class, e,
                    "Failed to parse " + versionAttribute + " for SKU " + skuName + "; skipping entry.");
        }
    }

    /**
     * Extracts the latest firmware version from a SKU's serialized version history.
     *
     * @param versionData serialized firmware-version JSON
     * @return the value of the JSON {@code latestversion} property
     * @throws RuntimeException if the JSON is invalid or has no latest-version property
     */
    private static String getLatestFirmwareVersion(String versionData) {
        String latestVersion = JSONObject.fromObject(versionData).get("latestversion").toString();
        Validate.isTrue(StringUtils.isNotBlank(latestVersion),
                "Firmware version data must contain a populated latestversion value.");
        return latestVersion;
    }

    /**
     * Publishes a successfully loaded snapshot to the permitted cache tiers.
     * <p>
     * Memcache writes require both permission from the active load strategy and an unpaused
     * cache manager. The local fallback is refreshed for every successful load.
     *
     * @param maps successfully loaded BIOS and BMC version maps
     * @param isSharedCacheWriteAllowed whether the active strategy permits a memcache write
     */
    private static void cacheVersionMaps(SkuFirmwareVersionMaps maps, boolean isSharedCacheWriteAllowed) {
        try {
            CacheManager cacheManager = CacheManager.getInstance();
            if (isSharedCacheWriteAllowed && !cacheManager.isPaused()) {
                cacheManager.set(SKU_VERSION_MAPS_CACHE_KEY, maps, MEMCACHE_TTL_SECONDS);
            }
        } catch (Exception e) {
            LOG.WARN(SkuFirmwareVersionCache.class, e,
                    "Failed to write SKU firmware version maps to memcache; retaining local fallback.");
        }
        localCache = new LocalCacheEntry(maps, System.currentTimeMillis());
    }

    /**
     * Stores one version-map snapshot and its creation time as one immutable cache entry.
     * <p>
     * The volatile reference publishes the maps and timestamp together to concurrent readers.
     */
    private static final class LocalCacheEntry {
        private final SkuFirmwareVersionMaps maps;
        private final long createdAtMillis;

        /**
         * Creates a local fallback entry.
         *
         * @param maps firmware version maps
         * @param createdAtMillis snapshot creation time in milliseconds
         */
        private LocalCacheEntry(SkuFirmwareVersionMaps maps, long createdAtMillis) {
            this.maps = maps;
            this.createdAtMillis = createdAtMillis;
        }
    }
}
