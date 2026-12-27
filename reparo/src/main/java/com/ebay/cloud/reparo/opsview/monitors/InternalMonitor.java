package com.ebay.cloud.reparo.opsview.monitors;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import java.util.regex.Pattern;
import java.util.regex.Matcher;
import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.time.DurationFormatUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.opsview.OpsviewUtil;
import com.ebay.cloud.reparo.opsview.OpsviewMetadata;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

/*
** Internal monitor for infrastructure monitors independent of specific views.
*/
public class InternalMonitor implements Runnable {

    private final static Pattern TRAFFIC_REGEX = Pattern.compile("avg=([\\d.]+[ kMGT])", Pattern.CASE_INSENSITIVE);

    public InternalMonitor() {
        LOG.DEBUG(this, "Internal monitor initialized.");
    }

    @Override
    public void run() {
        try {
            setTraffic(PaasContext.getProperty("netranger.traffic.incoming"),
                "Traffic Incoming");
            setTraffic(PaasContext.getProperty("netranger.traffic.outgoing"),
                "Traffic Outgoing");
        } catch (Exception e) {
            LOG.DEBUG(this, e, "Failure querying and initializing internal monitors.");
        }
    }

    private void setTraffic(final String url, final String metaData) 
        throws Exception {
        String response = NetworkUtil.perform(url, NetworkUtil.ODB_TIMEOUT);
        if (response != null) {
            Matcher matcher = TRAFFIC_REGEX.matcher(response);
            if (matcher.find()) {
                long t = ConverterUtils.sizeFromString(matcher.group(1));
                if (t >= 0) {
                    OpsviewMetadata.setMetadata(metaData,
                        ConverterUtils.readableSize(t, true));
                }
            } 
        }
    }
}
