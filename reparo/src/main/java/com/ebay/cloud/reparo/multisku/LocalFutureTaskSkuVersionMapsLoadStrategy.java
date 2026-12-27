package com.ebay.cloud.reparo.multisku;

import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicReference;

import com.ebay.cloud.reparo.util.LOG;

/**
 * Coordinates SKU version-map loads among threads within one JVM.
 * <p>
 * Concurrent callers share one in-flight {@link FutureTask}; this strategy does not coordinate
 * work across separate JVMs or pods.
 */
final class LocalFutureTaskSkuVersionMapsLoadStrategy implements SkuVersionMapsLoadStrategy {
    private static final AtomicReference<FutureTask<SkuFirmwareVersionMaps>> IN_FLIGHT_LOAD =
            new AtomicReference<>();
    private final Callable<SkuFirmwareVersionMaps> loadWithoutLock;

    /**
     * Creates a JVM-local strategy bound to the cache-miss load operation it coordinates.
     *
     * @param loadWithoutLock operation that rechecks the cache and rebuilds only into local state
     */
    LocalFutureTaskSkuVersionMapsLoadStrategy(Callable<SkuFirmwareVersionMaps> loadWithoutLock) {
        this.loadWithoutLock = loadWithoutLock;
    }

    /**
     * Returns a cached snapshot when available or joins the JVM-local in-flight load.
     * <p>
     * The winning caller runs the task. Other callers wait on that same task. Completed tasks are
     * removed to allow later misses to retry, while an interrupted waiter leaves an active task
     * registered. If the shared load fails, the failure is propagated instead of returning an
     * empty snapshot.
     * <p>
     * The load operation is supplied to the constructor, keeping this strategy's API limited to
     * the local coordination behavior it owns.
     *
     * @param cacheRead reads the current snapshot, returning {@code null} on a miss
     * @return cached or rebuilt maps
     * @throws Exception if the cache read or shared rebuild fails
     */
    @Override
    public SkuFirmwareVersionMaps load(Callable<SkuFirmwareVersionMaps> cacheRead) throws Exception {
        FutureTask<SkuFirmwareVersionMaps> loadTask = null;
        try {
            while (Objects.isNull(loadTask)) {
                loadTask = IN_FLIGHT_LOAD.get();
                if (Objects.nonNull(loadTask)) {
                    break;
                }

                SkuFirmwareVersionMaps cachedMaps = cacheRead.call();
                if (Objects.nonNull(cachedMaps)) {
                    return cachedMaps;
                }

                FutureTask<SkuFirmwareVersionMaps> candidate = new FutureTask<>(loadWithoutLock);
                if (IN_FLIGHT_LOAD.compareAndSet(null, candidate)) {
                    loadTask = candidate;
                }
            }

            loadTask.run();
            try {
                return loadTask.get();
            } catch (ExecutionException e) {
                LOG.WARN(LocalFutureTaskSkuVersionMapsLoadStrategy.class, e,
                        "Local SKU firmware version map load failed.");
                Throwable loadFailure = e.getCause();
                Exception failure = loadFailure instanceof Exception ? (Exception) loadFailure
                        : new IllegalStateException("Local SKU firmware version map load failed.", loadFailure);
                return SkuVersionMapsLoadStrategy.readCacheAfterFailure(cacheRead, failure,
                        LocalFutureTaskSkuVersionMapsLoadStrategy.class,
                        "Failed to recheck SKU firmware version maps after local load failure.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LOG.WARN(LocalFutureTaskSkuVersionMapsLoadStrategy.class, e,
                    "Interrupted while waiting for local SKU firmware version map load.");
            return SkuVersionMapsLoadStrategy.readCacheAfterFailure(cacheRead,
                    new IllegalStateException("Interrupted while waiting for local SKU firmware version map load.", e),
                    LocalFutureTaskSkuVersionMapsLoadStrategy.class,
                    "Failed to recheck SKU firmware version maps after waiter interruption.");
        } finally {
            if (Objects.nonNull(loadTask) && loadTask.isDone()) {
                IN_FLIGHT_LOAD.compareAndSet(loadTask, null);
            }
        }
    }
}
