package com.ebay.cloud.reparo.multisku;

import java.io.Serializable;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import org.jsoup.helper.Validate;

/**
 * Holds the SKU-to-latest-version maps used for BIOS and BMC firmware matching.
 * <p>
 * The maps are exposed as unmodifiable views so callers can safely share one cache snapshot.
 */
public final class SkuFirmwareVersionMaps implements Serializable {
    private static final long serialVersionUID = 1L;

    private final Map<String, String> bios;
    private final Map<String, String> bmc;

    /**
     * Creates a firmware map pair from the supplied values.
     *
     * @param bios SKU name to latest BIOS version
     * @param bmc SKU name to latest BMC version
     * @throws IllegalArgumentException if either map is null or contains no SKU entries
     */
    SkuFirmwareVersionMaps(Map<String, String> bios, Map<String, String> bmc) {
        Validate.notNull(bios, "BIOS firmware version map must not be null.");
        Validate.notNull(bmc, "BMC firmware version map must not be null.");
        Validate.isTrue(!bios.isEmpty(), "BIOS firmware version map must contain SKU data.");
        Validate.isTrue(!bmc.isEmpty(), "BMC firmware version map must contain SKU data.");
        this.bios = Collections.unmodifiableMap(new HashMap<>(bios));
        this.bmc = Collections.unmodifiableMap(new HashMap<>(bmc));
    }

    /**
     * Returns the latest BIOS version recorded for each SKU.
     *
     * @return an unmodifiable SKU-to-BIOS-version map
     */
    public Map<String, String> getBiosVersions() {
        return bios;
    }

    /**
     * Returns the latest BMC version recorded for each SKU.
     *
     * @return an unmodifiable SKU-to-BMC-version map
     */
    public Map<String, String> getBmcVersions() {
        return bmc;
    }

    /**
     * Checks that a deserialized or newly created snapshot has data for both firmware types.
     * <p>
     * The constructor enforces this invariant for newly created instances. This check also
     * protects cache reads from stale or malformed serialized snapshots.
     *
     * @return {@code true} when both BIOS and BMC maps contain at least one SKU entry
     */
    public boolean hasPopulatedVersions() {
        return Objects.nonNull(bios) && !bios.isEmpty()
                && Objects.nonNull(bmc) && !bmc.isEmpty();
    }
}
