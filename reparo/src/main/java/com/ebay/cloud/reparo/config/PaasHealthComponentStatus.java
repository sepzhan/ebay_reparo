package com.ebay.cloud.reparo.config;

import com.ebay.kernel.component.ComponentStatus;

import java.util.Collections;
import java.util.List;

/**
 * Shows health status of the system.
 */
public class PaasHealthComponentStatus implements ComponentStatus 
{
    public static final String NAME = "Health";

    public static final String STATUS_OK = "ok";
    public static final String STATUS_ERROR = "UNHEALTHY";

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public String getAlias() {
        return NAME;
    }

    @Override
    public String getStatus() {
        return PaasContext.isHealthy() ? STATUS_OK : STATUS_ERROR;
    }

    @Override
    public List<?> getProperties() {
        return Collections.EMPTY_LIST;
    }
}
