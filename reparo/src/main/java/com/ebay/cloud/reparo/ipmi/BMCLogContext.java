package com.ebay.cloud.reparo.ipmi;

/**
 * Thread-local asset id, set by {@link BMCSPCIntegrationService#bmcApi} /
 * {@link BMCSPCIntegrationService#bmcLomReset} so that
 * {@code com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy}'s low-level SPC logging can
 * attribute its log lines to an asset without {@code BMCSmartProxy}'s public methods
 * (which only ever receive a lomIp/spcEndpoint pair) taking on a new parameter.
 *
 * {@code BMCSmartProxy} and {@code BMCSPCIntegrationService} are both stateless
 * singletons invoked concurrently by many job threads at once, so this is a
 * ThreadLocal rather than an instance field: each calling thread gets its own slot,
 * with no shared mutable state and no synchronization between threads.
 *
 * Every setter here MUST be paired with {@link #clear()} in a {@code finally} block
 * on the same thread, so a value never outlives the call it was set for. Thread pools
 * reuse threads, so a missed {@code clear()} would leak one asset's id onto a later,
 * unrelated operation's log lines on that same thread - a misattribution risk, not a
 * memory leak (the slot is overwritten, not accumulated).
 */
public final class BMCLogContext {

    private static final ThreadLocal<String> ASSET_ID = new ThreadLocal<String>();

    private BMCLogContext() {
    }

    public static void setAssetId(String assetId) {
        ASSET_ID.set(assetId);
    }

    public static String getAssetId() {
        return ASSET_ID.get();
    }

    public static void clear() {
        ASSET_ID.remove();
    }
}
