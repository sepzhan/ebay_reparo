package com.ebay.cloud.reparo.multisku;

import java.util.concurrent.Callable;
import java.util.Objects;

import com.ebay.cloud.reparo.util.LOG;

/**
 * Coordinates loading a SKU firmware-version snapshot after the cache has missed.
 * <p>
 * Implementations decide how concurrent callers share or serialize the supplied load operation.
 */
interface SkuVersionMapsLoadStrategy {
    /**
     * Reads the cache and loads populated maps using this strategy's concurrency policy.
     *
     * @param cacheRead reads the current snapshot, returning {@code null} on a miss
     * @return cached or rebuilt maps; failures propagate when no populated snapshot is available
     * @throws Exception if a cache read or rebuild fails
     */
    SkuFirmwareVersionMaps load(Callable<SkuFirmwareVersionMaps> cacheRead) throws Exception;

    /**
     * Performs one final cache read after a coordinated load fails.
     * <p>
     * A populated snapshot published concurrently is returned. If the cache still misses, the
     * original load failure is rethrown; a cache-read failure is attached as a suppressed cause.
     *
     * @param cacheRead cache lookup to retry
     * @param loadFailure original coordination or rebuild failure
     * @param logSource class identifying the strategy that encountered the failure
     * @param warningMessage context logged if the final cache read itself fails
     * @return a populated snapshot if another caller published one
     * @throws Exception the original load failure when no populated snapshot is found
     */
    static SkuFirmwareVersionMaps readCacheAfterFailure(Callable<SkuFirmwareVersionMaps> cacheRead,
            Exception loadFailure, Class<?> logSource, String warningMessage) throws Exception {
        try {
            SkuFirmwareVersionMaps cachedMaps = cacheRead.call();
            if (Objects.nonNull(cachedMaps) && cachedMaps.hasPopulatedVersions()) {
                return cachedMaps;
            }
        } catch (Exception cacheReadFailure) {
            LOG.WARN(logSource, cacheReadFailure, warningMessage);
            loadFailure.addSuppressed(cacheReadFailure);
        }
        throw loadFailure;
    }
}
