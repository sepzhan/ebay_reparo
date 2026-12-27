package com.ebay.cloud.reparo.ipmi;

import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;

import net.sf.json.JSONObject;

public interface BMCClient {

	public String performCmd(BMC bmc, BMCOperation operation, JSONObject params);
	
}
