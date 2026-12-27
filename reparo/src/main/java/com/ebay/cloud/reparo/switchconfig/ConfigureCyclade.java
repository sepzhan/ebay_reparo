package com.ebay.cloud.reparo.switchconfig;

import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;

import net.sf.json.JSONObject;

import org.apache.commons.httpclient.HttpStatus;
import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpEntity;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;

public class ConfigureCyclade {
	private static String FLASK_REST_ENDPOINT = PaasContext.getProperty("nas.flask.endpoint", "http://lvs2b1c-9824.stratus.lvs.ebay.com:5000/flaskapp/cyclade/configure");
	private static int CYCLADE_TIMEOUT = PaasContext.getIntProperty("nas.cyclade.timeout", 600000);
	
	public static boolean confCycladeRest(String port, String device, String traceTicket, String cycladeServer) throws Exception {
		try {
			JSONObject request = buildPostBody(port, device, traceTicket, cycladeServer);
			StringEntity stEntity = new StringEntity(request.toString(), "UTF-8");
			LOG.DEBUG(request.toString(), "Configure cyclade payload");
			stEntity.setContentType("application/json");
			HttpEntity hEntity = stEntity;
			NetworkResponse response = NetworkUtil.call(new URL(FLASK_REST_ENDPOINT), hEntity, 
					NetworkUtil.OpType.POST, null, null, null, null,null, CYCLADE_TIMEOUT);
			if (response != null && response.getStatusCode() == HttpStatus.SC_OK 
					&& StringUtils.containsIgnoreCase(response.getBody(), "success")) {
				LOG.DEBUG(response, "Successfully configured cyclade: "+cycladeServer);
				return true;
			}
			String respBody = response == null? null : response.getBody();
			LOG.ERROR(respBody, "Failed to configure cyclade server: "+cycladeServer);
			return false;
		} catch (Exception e) {
			LOG.ERROR(device, "Failed configure cyclade server: "+cycladeServer);
			return false;
		}
	}
	
	private static JSONObject buildPostBody(String port, String device, String ticketId, String cycladeServer) {
		JSONObject request = new JSONObject();
		request.put("local", "fab");
		request.put("args", String.format("-u root conf_cyclade:%s,\\\"%s\\\",\\\"%s\\\",host=%s",port,device,ticketId, cycladeServer));
		return request;
	}
}
