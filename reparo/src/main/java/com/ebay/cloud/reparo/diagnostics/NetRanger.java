package com.ebay.cloud.reparo.diagnostics;

import java.lang.StringBuilder;
import java.util.List;
import java.util.ArrayList;
import java.util.regex.Pattern;
import java.util.regex.Matcher;
import java.util.regex.PatternSyntaxException;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

/**
 * Check the Input/Output statistics from NetRanger to identify whether the
 * ASSET is taking traffic or not.
 */
public class NetRanger {

    private final Entity m_asset;
    private final Entity m_server;

    private static final StateServer s_stateServer = StateServer.getInstance();

    private static final long NETRANGER_THRESHOLD = PaasContext.getIntProperty("diagnostics.netranger.threshold", 200) * 1024;
    private static final String NETRANGER_URI = PaasContext.getProperty("diagnostics.netranger.uri");
    private static final String NETRANGER_GUI = PaasContext.getProperty("diagnostics.netranger.gui");

    public NetRanger(final Entity asset, final Entity server) {
        m_asset = asset;
        m_server = server;
    }

    public FaultReport.STATUS status(FaultReport report) {

        // Lookup Interface, port, device details
        EntityResult res = s_stateServer.interfacesOnNodeServer(m_server.getName(),
                StateServer.SOURCE.DEFAULT);
        if (res == null || res.getResult() == null) {
            report.addStatus("netranger_status", "No interfaces found on node server.");
            return FaultReport.STATUS.WARNING;
        }

        long threshold = PaasContext.getLongProperty("diagnostics.netranger." +
                m_server.get(StateConstants.COMPUTETYPE) + ".threshold", 0) * 1024;
        if (threshold <= 0) {
            threshold = NETRANGER_THRESHOLD;
        }

        List<String> neturls = new ArrayList<String>();
        List<String> responses = new ArrayList<String>();
        for (Entity iface : res.getResult()) {
            if (iface.getChildren("ports") != null) {
                for (Entity port : iface.getChildren("ports")) {
                    String index = port.get("index");
                    if (!StringUtils.isBlank(index) && port.getChildren("devices") != null) {
                        for (Entity device : port.getChildren("devices")) {
                            if (StringUtils.isBlank(device.get("server"))) {
                                continue;
                            }
                            String neturl = "http://" + device.get("server") + NETRANGER_URI +
                                    "&dev=" + index.replace('!', '_');
                            if (neturls.contains(neturl)) {
                                continue;
                            }
                            neturls.add(neturl);
                            report.addStatus("netranger_url" + neturls.size(),
                                    "http://" + device.get("server") + NETRANGER_GUI + "&dev=" + index);
                            LOG.DEBUG(this, "NetRanger request: " + neturl);
                            try {
                                String response = NetworkUtil.perform(neturl,
                                        NetworkUtil.ODB_TIMEOUT);
                                if (response != null) {
                                    responses.add(response);
                                }
                            } catch (Exception nre) {
                                LOG.DEBUG(this, "Netranger query failure: " + neturl +
                                        " Error: " + nre.getMessage());
                            }
                        }
                    }
                }
            }
        }

        if (checkNetrangerResponses(neturls, responses, report)) return FaultReport.STATUS.WARNING;

        boolean error = false;
        long traffic = 0;
        Pattern p = Pattern.compile("avg=([\\d.]+[ kMGT])", Pattern.CASE_INSENSITIVE);
        for (String response : responses) {
            Matcher matcher = p.matcher(response);
            if (matcher.find()) {
                long t = ConverterUtils.sizeFromString(matcher.group(1));
                if (t < 0) {
                    error = true;
                } else {
                    traffic += t;
                }
            } else {
                error = true;
            }
        }

        report.addStatus("netranger_status",
                (error ? "Failure processing all netranger responses." :
                        ((traffic < threshold) ?
                                "Server appears OUT OF TRAFFIC [" :
                                "Server is IN TRAFFIC [") +
                                ConverterUtils.readableSize(traffic, true) + " in+out avg/10 min]"));
        if (error) {
            report.addStatus("netranger_response",
                    "Parse Failed: " + StringUtils.join(responses, ", "));
        }
        return (error || (traffic < threshold)) ? FaultReport.STATUS.WARNING : FaultReport.STATUS.OK;
    }

    /***
     * Used for the Host Live Check API
     * DCTS team requires that traffic threshold be under 30 KB/s to be determined out of traffic
     * @param result
     * @return
     */
    public FaultReport.STATUS statusFull(List<Entity> result) {

        // Lookup port, device details
        EntityResult res = s_stateServer.portsOnNodeServer(m_server.getName(), StateServer.SOURCE.DEFAULT);

        if (res == null || res.getResult() == null) {
            FaultReport report = new FaultReport();
            report.addStatus("netranger_status", "No interfaces found on node server.");
            return FaultReport.STATUS.WARNING;
        }

        // Must be under 30 KB/s to be considered not serving traffic
        long threshold = 30L * 1024;

        List<String> neturls = new ArrayList<>();
        List<String> responses = new ArrayList<>();


        for (Entity port : res.getResult()) {
            Entity device = port.getSingleChild("devices");

            String index = port.get("index");
            if (!StringUtils.isBlank(index) && port.getChildren("devices") != null) {
                FaultReport report = new FaultReport();

                if (StringUtils.isBlank(device.get("server"))) {
                    continue;
                }

                String neturl = "http://" + device.get("server") + NETRANGER_URI +
                        "&dev=" + index.replace('!', '_');

                if (neturls.contains(neturl)) {
                    continue;
                }

                neturls.add(neturl);

                report.addStatus("netranger_url",
                        "http://" + device.get("server") + NETRANGER_GUI + "&dev=" + index);

                report.addStatus("label", device.get("label"));

                String response = "";
                try {
                    response = NetworkUtil.perform(neturl,
                            NetworkUtil.ODB_TIMEOUT);
                    if (response != null && !StringUtils.isEmpty(response)) {
                        responses.add(response);
                    }
                } catch (Exception nre) {
                    LOG.DEBUG(this, "Netranger query failure: " + neturl +
                            " Error: " + nre.getMessage());
                }

                if (checkNetrangerResponses(neturls, responses, report)) return FaultReport.STATUS.WARNING;

                boolean error = false;
                long traffic = 0;

                try {
                    Pattern p = Pattern.compile("avg=([\\d.]+[ kMGT])", Pattern.CASE_INSENSITIVE);

                    LOG.DEBUG(this, "RESPONSE: " + response);
                    Matcher matcher = p.matcher(response);
                    if (matcher.find()) {
                        long t = ConverterUtils.sizeFromString(matcher.group(1));
                        if (t < 0) {
                            error = true;
                        } else {
                            LOG.DEBUG(this, "TRAFFIC TRAFFIC: " + t);
                            traffic += t;
                        }
                    } else {
                        error = true;
                    }
                } catch (PatternSyntaxException e) {
                    LOG.ERROR(this, e, "Expression's syntax is invalid");
                } catch (IllegalArgumentException e) {
                    LOG.ERROR(this, e, "Invalid bit values set in flag");
                }

                report.addStatus("netranger_status",
                        (error ? "Failure processing all netranger responses." :
                                ((traffic < threshold) ?
                                        "Server appears OUT OF TRAFFIC [" :
                                        "Server is IN TRAFFIC [") +
                                        ConverterUtils.readableSize(traffic, true) + " in+out avg/10 min]"));

                report.addStatus("netranger_serving_traffic",
                        error ? "Failure processing all netranger responses." :
                                (traffic < threshold ? "false" : "true"));
                if (error) {
                    report.addStatus("netranger_response",
                            "Parse Failed: " + StringUtils.join(responses, ", "));
                }

                result.add(report.getStatus());
            }

        }


        return FaultReport.STATUS.OK;
    }

    private boolean checkNetrangerResponses(List<String> neturls, List<String> responses, FaultReport report) {
        if (responses.size() == 0) {
            if (neturls.size() > 0) {
                report.addStatus("netranger_status", "NetRanger queries timed out for devices.");
                report.addStatus("netranger_response",
                        "URL Failed: " + StringUtils.join(neturls, ", "));
            } else {
                report.addStatus("netranger_status", "No interfaces/ports/devices detected.");
            }
            return true;
        }
        return false;
    }

    public Long getTrafficFromNetRanger(String neturl) {
        String response = "";
        try {
            response = NetworkUtil.perform(neturl,
                    NetworkUtil.ODB_TIMEOUT);
        } catch (Exception nre) {
            LOG.ERROR(this, nre,"Netranger query failure: " + neturl +
                    " Error: " + nre.getMessage());
        }

        long traffic = 0;

        try {
            Pattern p = Pattern.compile("avg=([\\d.]+[ kMGT])", Pattern.CASE_INSENSITIVE);

            Matcher matcher = p.matcher(response);
            if (matcher.find()) {
                long t = ConverterUtils.sizeFromString(matcher.group(1));
                if (t >= 0) {
                    traffic += t;
                }
            }
        } catch (PatternSyntaxException e) {
            LOG.ERROR(this, e, "Expression's syntax is invalid");
        } catch (IllegalArgumentException e) {
            LOG.ERROR(this, e, "Invalid bit values set in flag");
        }

        return traffic;
    }
}
