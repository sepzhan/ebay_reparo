package com.ebay.cloud.reparo.api;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.timer.RollingCounter;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.jobs.JobsManager;
import java.net.InetAddress;
import java.net.UnknownHostException;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.Produces;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.Response.Status;

import net.sf.json.JSONObject;

import java.lang.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.OperatingSystemMXBean;


/**
 * Monitoring metrics
 */ 
@Path ("/admin/ValidateInternals")
public class ValidateInternals {

    /**
     * INDENT_FACTOR
     */
    private static final int INDENT_FACTOR = 4;

    /**
     * Percentage
     */
    private static final double PERCENT = 100.0;

    /**
     * Return the 'internal' ValidateInternals for use by the monitoring scripts.
     * @return Response
     * @throws Exception due to put
     */
    @GET
    @Produces("application/json")
    public Response getMain(
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context HttpServletResponse response
    ) throws Exception {
        JSONObject result = new JSONObject();
        result.put("machine", PaasContext.getHostname());
        result.put("environment", PaasContext.getEnvironment());
        result.put("app", PaasContext.getAppName());
        result.put("buildid", PaasContext.getBuildId());
        result.put("role", "REPARO");
        result.put("healthstatus", PaasContext.isHealthy() ? "NORMAL" : "ERROR");
        result.put("ebay.kernel.ServeTraffic", PaasContext.isHealthy() ? "TrafficEnabled" : "ServerDown");
        // result.put("config", PaasContext.propsToJSON());
        result.put("health", PaasContext.statusToJSON());

        final JSONObject jsonCounters = new JSONObject();
        for (String name : RollingTimer.getAllTimerNames()) {
            if (name.startsWith("StateServer")) {
                continue;
            }
            try {
                RollingTimer rt = RollingTimer.getTimer(name); 
                RollingCounter rc = rt.getCounter();
                jsonCounters.put(name, new Long(rc.getTotal()));
            } catch (Exception e) {
                //ignore
            }
        }

        result.put("counters", jsonCounters);
        OperatingSystemMXBean o = (OperatingSystemMXBean)ManagementFactory.getOperatingSystemMXBean();
        JSONObject j = new JSONObject();
        j.put("cpu usage", PERCENT * o.getSystemLoadAverage() / o.getAvailableProcessors());
        ThreadMXBean t = ManagementFactory.getThreadMXBean();
        j.put("threadcount", t.getThreadCount());

        double freeMemory = Runtime.getRuntime().freeMemory();
        double totalMemory = Runtime.getRuntime().totalMemory();
        double usedMemory = totalMemory - freeMemory;
        j.put("memory mb", (int)(usedMemory / (1024 * 1024)));

        result.put("systemstatus", j);

        JSONObject status = new JSONObject();
        status.put("statusCode", PaasStatus.OK);
        status.put("status", "OK");
        status.put("message", "ValidateInternals");
        status.put("systemTime", System.currentTimeMillis() / 1000);
        status.put("executionMsec", 100);
        status.put("action", "ValidateInternals");
        try {
            status.put("siteOutage", PaasContext.isSiteOutage() || JobsManager.getInstance().isPaused());
            status.put("reparoHealthy", PaasContext.isHealthy());
        } catch (Exception e) {
            status.put("siteOutage", true);
            status.put("reparoHealthy", false);
        }

        JSONObject json = new JSONObject();
        json.put("status", status);
        json.put("result", result);
        return Response.status(Status.OK).entity(json.toString(INDENT_FACTOR)).build();
    }
}

