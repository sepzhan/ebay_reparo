package com.ebay.cloud.reparo.util;

import java.util.Date;
import java.util.Iterator;
import java.util.List;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpEntity;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;

public class ConsoleLogging {

    public static void enableConsoleLogging(PaasResponse r, final String tla, 
        final String lomip, final String serial) {
        String query = "http://onboard.vip.stratus." + tla + ".ebay.com:8080/ConsoleLoggingWeb-1.0.0/consolelogging/asset/" + lomip + "/start";
        try {
            String request = "{ \"adminMode\": \"true\", \"assetSerial\": \"" + serial + "\" }";

            StringEntity httpEntity = new StringEntity(request);
            httpEntity.setContentType("application/json");

            String resp = NetworkUtil.perform(query, httpEntity,
                NetworkUtil.OpType.POST, null, null, null, null,
                null, NetworkUtil.POST_TIMEOUT, true);
            if (StringUtils.isBlank(resp)) {
                r.getStatus().setMessage("Failure enabling logging. Unexpected response from onboarding service: " + query + ". Contact the reparo team " + PaasContext.getProperty("ctx.email"));
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                return;
            }
            JSONObject json = JSONObject.fromObject(resp);
            if (!json.containsKey("logLocation")) {
                r.getStatus().setMessage("Failure enabling logging. Unexpected response: " + resp);
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                return;
            }

            final String msg = "Console logging enabled; log location http://installsvc.vip." + tla + ".ebay.com" + json.getString("logLocation");
            LOG.INFO(ConsoleLogging.class, msg);
            r.getStatus().setMessage(msg);
            r.getStatus().setStatusCode(PaasStatus.OK);

        } catch (Exception e) {           
            LOG.ERROR(ConsoleLogging.class, e, 
                "Failure enabling console logging: " + query);
            r.getStatus().setMessage("Failure enabling logging. Unexpected response from onboarding service: " + query + ". Contact the reparo team " + PaasContext.getProperty("ctx.email"));
            r.getStatus().setStatusCode(PaasStatus.ERROR);
        }
    }
}
