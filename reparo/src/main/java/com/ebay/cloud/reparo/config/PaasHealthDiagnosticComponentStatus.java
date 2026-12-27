package com.ebay.cloud.reparo.config;

import java.util.ArrayList;
import java.util.List;

import com.ebay.kernel.component.ComponentStatus;

/**
 * Show the reason of the problem if health of application is not good
 * and empty message in another case.
 */
public class PaasHealthDiagnosticComponentStatus implements ComponentStatus 
{
    public static final String NAME = "HealthDiagnostic";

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

        // Put the data we care about in the map
        List result = new ArrayList(1);
        result.add(PaasContext.getProperties());
        return result;
    }
}
