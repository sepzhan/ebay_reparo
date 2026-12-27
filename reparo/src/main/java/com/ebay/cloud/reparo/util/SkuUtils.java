package com.ebay.cloud.reparo.util;

public class SkuUtils {

    /**
     * Extracts the generation (gen) from the SKU string.
     * @param sku The SKU string.
     * @return The generation (e.g., "9" for "G9"), or null if not found.
     */
    public static String getGenFromSku(String sku) {
        if (sku == null) {
            return null;
        }
        String gen = sku.replaceAll(".*G(\\d+)-.*", "$1");
        return gen.equals(sku) ? null : gen;
    }

    /**
     * Extracts the vendor from the SKU string.
     * @param sku The SKU string.
     * @return The vendor (e.g., "SMC" for "BD2NG7-SMC-SSG-6029P-E1CR24H"), or null if not found.
     */
    public static String getVendorFromSku(String sku) {
        if (sku == null) {
            return null;
        }
        String[] parts = sku.split("-");
        return parts.length > 1 ? parts[1] : null;
    }

    /**
     * Extracts the HA from the SKU string.
     * @param sku The SKU string.
     * @return True if the SKU starts with "HA", false otherwise.
     */
    public static Boolean isHAFromSku(String sku) {
        if (sku == null) {
            return null;
        }
        return sku.startsWith("HA");
    }
}
