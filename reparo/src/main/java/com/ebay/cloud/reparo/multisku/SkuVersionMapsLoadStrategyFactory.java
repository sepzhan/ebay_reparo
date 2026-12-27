package com.ebay.cloud.reparo.multisku;

import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.locks.Lock;

import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.util.LOG;

/**
 * Creates the SKU-version load coordination strategy supported by the current runtime.
 */
final class SkuVersionMapsLoadStrategyFactory {
    private static final String SKU_VERSION_MAPS_LOCK = "SkuFirmwareVersionCache.skuVersionMaps";

    /**
     * Prevents instantiation because strategy selection is exposed through the static factory
     * method.
     */
    private SkuVersionMapsLoadStrategyFactory() {
    }

    /**
     * Selects Hazelcast coordination if its shared lock is available, otherwise local single-flight.
     * <p>
     * The selected strategy captures only the loader appropriate to each coordination path. The
     * local strategy's in-flight task is static, so per-call strategy instances still join the
     * same JVM-local rebuild. A lock lookup failure is treated as lock unavailability.
     *
     * @param loadWithLock cache-miss loader allowed to publish while holding the Hazelcast lock
     * @param loadWithoutLock cache-miss loader restricted to local cache publication
     * @return a Hazelcast strategy for a non-null lock, or a JVM-local single-flight strategy
     */
    static SkuVersionMapsLoadStrategy create(Callable<SkuFirmwareVersionMaps> loadWithLock,
            Callable<SkuFirmwareVersionMaps> loadWithoutLock) {
        try {
            Lock lock = CacheManager.getInstance().getLock(SKU_VERSION_MAPS_LOCK);
            if (Objects.nonNull(lock)) {
                return new HazelcastSkuVersionMapsLoadStrategy(lock, loadWithLock, loadWithoutLock);
            }
        } catch (Exception e) {
            LOG.WARN(SkuVersionMapsLoadStrategyFactory.class, e,
                    "Unable to obtain Hazelcast SKU firmware version map lock; using local coordination.");
        }
        return createLocalStrategy(loadWithoutLock);
    }

    /**
     * Creates a JVM-local single-flight strategy for a load that cannot use Hazelcast.
     *
     * @param loadWithoutLock cache-miss loader restricted to local cache publication
     * @return a local single-flight strategy; instances share a static in-flight task
     */
    static SkuVersionMapsLoadStrategy createLocalStrategy(Callable<SkuFirmwareVersionMaps> loadWithoutLock) {
        return new LocalFutureTaskSkuVersionMapsLoadStrategy(loadWithoutLock);
    }
}
