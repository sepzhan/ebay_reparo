package com.ebay.cloud.reparo.api.data;

import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.config.Health;
import com.ebay.cloud.reparo.config.PaasContext;
import com.thoughtworks.xstream.annotations.XStreamAlias;

@XStreamAlias("outages")
final public class PaasOutage {

    private final int errorCode;
    private final String errorReason;

    public PaasOutage(int errorCode) {
        this.errorCode = errorCode;
        this.errorReason = PaasContext.getProperty("ctx.outage." + errorCode,
            "This service is experiencing an internal failure.  Service outage in effect.");
    }

    public PaasOutage(int errorCode, final String errorReason) {
        this.errorCode = errorCode;
        this.errorReason = errorReason;
    }

    public String getErrorReason() {
        return this.errorReason;
    }
}
