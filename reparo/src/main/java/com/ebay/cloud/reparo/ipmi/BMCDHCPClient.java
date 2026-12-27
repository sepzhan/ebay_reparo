package com.ebay.cloud.reparo.ipmi;

import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.util.NetworkUtil;

import net.sf.json.JSONObject;

public class BMCDHCPClient implements BMCClient {

	private BMCDHCPClient() {
	}
	
	private static class ClassHolder {
		private static final BMCDHCPClient s_instance = new BMCDHCPClient();
	}
	
	public static BMCDHCPClient getInstance() {
		return ClassHolder.s_instance;
	}
	
	@Override
	public String performCmd(BMC bmc, BMCOperation operation, JSONObject params) {
		String res = null;
		if (operation.equals(BMCOperation.BMCSTATUS)) {
			res = bmc.getBMCStatus();
			return this.transformBMStatusResult(res);
		}
		if (operation.equals(BMCOperation.BMCBIOSBOOT)) {
			return String.valueOf(bmc.bmcBiosBoot());
		}
		if (operation.equals(BMCOperation.BMCINFO)) {
			return String.valueOf(bmc.bmcInfo());
		}
		if (operation.equals(BMCOperation.BMCLOMUSERS)) {
			return bmc.bmcLOMUsers();
		}
		if (operation.equals(BMCOperation.BMCPOWERCYCLE)) {
			return String.valueOf(bmc.bmcPowerCycle());
		}
		if (operation.equals(BMCOperation.BMCPOWERON)) {
			return String.valueOf(bmc.bmcPowerOn());
		}
		if (operation.equals(BMCOperation.BMCPOWEROFF)) {
			return String.valueOf(bmc.bmcPowerOff());
		}
		if (operation.equals(BMCOperation.BMCPOWERRESET)) {
			return String.valueOf(bmc.bmcPowerReset());
		}
		if (operation.equals(BMCOperation.BMCREBOOT)) {
			return String.valueOf(bmc.bmcReboot());
		}
		if (operation.equals(BMCOperation.PXEBOOT)) {
			return String.valueOf(bmc.bmcPXEBoot());
		}
		if (operation.equals(BMCOperation.PXEBOOTSKIPREBOOT)) {
			return String.valueOf(bmc.bmcPXEBoot());
		}
		if (operation.equals(BMCOperation.BMCRESET)) {
			return String.valueOf(bmc.bmcLOMReset());
		}
		if (operation.equals(BMCOperation.BMCTEST)) {
			return String.valueOf(NetworkUtil.ping(bmc.getLOMIP()));
		}
		if(operation.equals(BMCOperation.BMCRAWCOMMAND)){
			return String.valueOf(bmc.bmcRawCommand());
		}
		
		return null;
	}
	
	private String transformBMStatusResult(String res) {
		if (res==null || res.isEmpty()) {
			return res;
		}
		res = res.trim();
		if (res.isEmpty()) {
			return res;
		}
		try {
			JSONObject json = JSONObject.fromObject(res);
			if (json.containsKey("result")) {
				String result = json.getString("result");
				if (result==null || result.isEmpty()) {
					return res;
				}
				if ((!result.equals("off") && !result.equals("false"))&& (result.contains("off") || result.contains("false") || result.contains("err"))) {
					if (result.contains("false")) {
						json.put("result", "false");
					} else {
						json.put("result", "off");
					}
					return json.toString();
				}
				if ((!result.equals("on")  && !result.equals("true"))&& (result.contains("on") || result.contains("true"))) {
					if (result.contains("true")) {
						json.put("result", "true");
					} else {
						json.put("result", "on");
					}
					return json.toString();
				}
				return res;
			} else {
				return res;
			}
		} catch (Exception e) {
			if ((!res.equals("off")  && !res.equals("false")) && (res.contains("off") || res.contains("false") || res.contains("shutdown") || res.contains("err"))) {
				if (res.contains("false")) {
					return "false";
				} else {
					return "off";
				}
			}
			if (!res.equals("on") && (res.contains("on") || res.contains("true"))) {
				if (res.contains("true")) {
					return "true";
				} else {
					return "on";
				}
			}
			return res;
		}
	}

}
