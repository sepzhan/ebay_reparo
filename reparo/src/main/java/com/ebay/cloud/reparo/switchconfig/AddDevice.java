package com.ebay.cloud.reparo.switchconfig;

import java.net.URL;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.commons.httpclient.HttpStatus;
import org.apache.commons.lang3.StringUtils;
import org.apache.http.HttpResponse;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;

public class AddDevice {

	
	public static StringBuilder errors ;
	
	public static boolean addDevicetoNetranger (AddDeviceRequest request) {
		errors = new StringBuilder();
		String nrEndpoint = "http://" + request.nrServer +PaasContext.getProperty("nas.adddevice.endpoint", "/cgi-bin/netranger/nr-deviceadd-auto.cgi?");
		//String nrEndpoint = "http://" + "lvsisenets-69737.stratus.lvs.ebay.com" +PaasContext.getProperty("nas.adddevice.endpoint", "/cgi-bin/netranger/nr-deviceadd-auto.cgi?");
		LOG.INFO(AddDevice.class, "nrEndpoint: "+ nrEndpoint);
		String nrUser = PaasContext.getProperty("nas.adddevice.uid");
		String nrPasswd = PaasContext.getProperty("nas.adddevice.password");
		final int errorStringLength = 1024;
		if(request == null || request.device == null)
			return false;

		NetworkResponse response = null;
		try {
			String cgi = nrEndpoint+buildCGI(request);
			LOG.INFO(cgi, "Called nrserver to add switch: "+request.device);
			response = NetworkUtil.call(new URL(cgi), null, OpType.GET , nrPasswd, nrUser, null, null, null, NetworkUtil.PROXY_TIMEOUT);
			LOG.INFO(AddDevice.class, response.getBody());
			
			JSONObject temp = JSONObject.fromObject(response.getBody());
			if (temp != null && temp.containsKey("result")) {
				if (StringUtils.equals(temp.getString("result"), "Success")) {
					if (temp.containsKey("preexisting")) {
						JSONArray preexisting = temp.getJSONArray("preexisting");
						if (preexisting.size() == 1 && preexisting.getJSONObject(0).containsKey("device_id")) {
							request.deviceId = preexisting.getJSONObject(0).getString("device_id");
							LOG.INFO(AddDevice.class,"Switch already exists in netranger: "+request.device);
							LOG.INFO(AddDevice.class, "device id: " + request.deviceId);
							return true;
						}
					} else if (temp.containsKey("added")) {
						JSONArray added = temp.getJSONArray("added");
						if (added.size() == 1 && added.getJSONObject(0).containsKey("device_id")) {
							request.deviceId = added.getJSONObject(0).getString("device_id");
							LOG.INFO(AddDevice.class,"Successfully added switch to netranger: "+request.device);
							LOG.INFO(AddDevice.class, "device id: " + request.deviceId);
							return true;
						}
					}
				} else if (StringUtils.equals(temp.getString("result"), "Fail")) {
					if (temp.containsKey("errors")) {
						String errorarray = temp.getString("errors");
						LOG.INFO(AddDevice.class, "errors: " + errorarray);
						errors.append(errorarray);
					}
				}
			}
			
			LOG.ERROR(response, "Failed to add switch to netranger: "+request.device);
		} catch (Exception e) {
			LOG.ERROR(e, "Caught unhandled exception while adding device to netranger: "+request.device);
		}
		return false;
	}
	
	private static String buildCGI (AddDeviceRequest request) {
		
		return "snmp_profile="+"&device_class="+request.device_class+"&zone="+request.zone+"&pod="+request.pod+"&bbl="+request.bubble+"&bg="+request.device+
		"&text_RO=&text_RW=&nrserver="+request.nrServer+"&prodlevel="+request.production_level+"&iplist="+request.ipList+"&stage=stage1&zone_desc="+request.zone_desc+"&pod_desc="+request.pod_desc+
		"&prod_level_desc=&format=JSON&go=Add+device%28s%29";
		
		
	}
	
}
