package com.ebay.cloud.reparo.multisku;

import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Lock;

import com.ebay.cloud.reparo.util.LOG;

/**
 * Coordinates SKU version-map loads across Reparo instances with a Hazelcast lock.
 */
final class HazelcastSkuVersionMapsLoadStrategy implements SkuVersionMapsLoadStrategy {
    private static final int LOCK_TIMEOUT_SECONDS = 5;
    private final Lock lock;
    private final Callable<SkuFirmwareVersionMaps> loadWithLock;
    private final Callable<SkuFirmwareVersionMaps> loadWithoutLock;

    /**
     * Creates a load strategy using the distributed lock and its two permitted rebuild paths.
     *
     * @param lock Hazelcast lock used to coordinate cache rebuilds across JVM nodes in the cluster
     * @param loadWithLock cache-rechecking rebuild operation that may publish to Memcached
     * @param loadWithoutLock cache-rechecking rebuild operation that writes only local state
     */
    HazelcastSkuVersionMapsLoadStrategy(Lock lock, Callable<SkuFirmwareVersionMaps> loadWithLock,
            Callable<SkuFirmwareVersionMaps> loadWithoutLock) {
        this.lock = lock;
        this.loadWithLock = loadWithLock;
        this.loadWithoutLock = loadWithoutLock;
    }

    /**
     * Acquires the Hazelcast lock, rechecks the cache, and rebuilds only if it still misses.
     * <p>
     * A caller that cannot acquire the lock within the timeout joins a JVM-local single-flight
     * rebuild and publishes its result only to the local fallback. If Hazelcast throws while
     * acquiring the lock, the same local path is used. This avoids returning empty maps when a
     * CMS lookup can still supply useful data, without writing shared cache state without a lock.
     * If neither cache nor CMS can provide populated maps, the load failure is propagated.
     * <p>
     * The rebuild operations are captured when this strategy is created so each selected path
     * can enforce its own cache-publication policy.
     *
     * @param cacheRead reads the current snapshot, returning {@code null} on a miss
     * @return cached or rebuilt maps
     * @throws Exception if coordination or map loading fails without a populated cache snapshot
     */
    @Override
    public SkuFirmwareVersionMaps load(Callable<SkuFirmwareVersionMaps> cacheRead) throws Exception {
        boolean lockAcquired;
        try {
            lockAcquired = lock.tryLock(LOCK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LOG.WARN(HazelcastSkuVersionMapsLoadStrategy.class, e,
                    "Interrupted while acquiring Hazelcast SKU firmware version map lock.");
            return SkuVersionMapsLoadStrategy.readCacheAfterFailure(cacheRead,
                    new IllegalStateException("Interrupted while acquiring Hazelcast SKU firmware version map lock.", e),
                    HazelcastSkuVersionMapsLoadStrategy.class,
                    "Failed to recheck SKU firmware version maps after lock interruption.");
        } catch (RuntimeException e) {
            LOG.WARN(HazelcastSkuVersionMapsLoadStrategy.class, e,
                    "Hazelcast SKU firmware version map lock failed; using local single-flight.");
            return loadLocally(cacheRead);
        }

        if (!lockAcquired) {
            LOG.WARN(HazelcastSkuVersionMapsLoadStrategy.class,
                    "Timed out acquiring Hazelcast SKU firmware version map lock; using local single-flight.");
            return loadLocally(cacheRead);
        }

        try {
            return loadWithLock.call();
        } catch (Exception e) {
            LOG.WARN(HazelcastSkuVersionMapsLoadStrategy.class, e,
                    "Failed while loading SKU firmware version maps under Hazelcast lock.");
            return SkuVersionMapsLoadStrategy.readCacheAfterFailure(cacheRead, e,
                    HazelcastSkuVersionMapsLoadStrategy.class,
                    "Failed to recheck SKU firmware version maps after locked load failure.");
        } finally {
            try {
                lock.unlock();
            } catch (RuntimeException e) {
                LOG.WARN(HazelcastSkuVersionMapsLoadStrategy.class, e,
                        "Failed to release Hazelcast SKU firmware version map lock.");
            }
        }
    }

    /**
     * Coordinates a best-effort rebuild without publishing to the shared cache.
     * <p>
     * The local strategy ensures at most one CMS rebuild per JVM while Hazelcast is contended or
     * unavailable; a successful result is retained in that JVM's fallback cache. If the local
     * rebuild also fails, its exception reaches the caller rather than becoming empty maps.
     *
     * @param cacheRead lookup to retry before rebuilding
     * @return cached or locally rebuilt maps
     * @throws Exception if the cache lookup or local rebuild fails
     */
    private SkuFirmwareVersionMaps loadLocally(Callable<SkuFirmwareVersionMaps> cacheRead) throws Exception {
        return SkuVersionMapsLoadStrategyFactory.createLocalStrategy(loadWithoutLock).load(cacheRead);
    }
}
