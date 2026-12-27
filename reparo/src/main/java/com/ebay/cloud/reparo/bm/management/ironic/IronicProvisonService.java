package com.ebay.cloud.reparo.bm.management.ironic;

import java.util.HashMap;
import java.util.Map;

import com.ebay.cloud.reparo.bm.management.PerformRequest;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.ProvisionService;

public class IronicProvisonService implements ProvisionService{
	
	
	public static Map<String, String> profileMapping = new HashMap<String,String>(){{
		put("bm-hardened-centos7-x86_64", "centos7");
		put("bm-hardened-rhel7-x86_64", "rhel7");
		put("bm-hardened-ubuntu16.04-amd64", "ubuntu16.04");
	}};

	@Override
	public void createServer(PerformRequest request,PerformResponse response) {
		IronicCreateServerRequest ironicCreateServerRequest = new IronicCreateServerRequest(request);
		response = ironicCreateServerRequest.perform(response);
	}

	@Override
	public void deleteServer(PerformRequest request,PerformResponse response) {
		IronicDeleteServerRequest ironicDeleteServerRequest = new IronicDeleteServerRequest(request);
		ironicDeleteServerRequest.perform(response);
	}

	@Override
	public void rebootServer(PerformRequest request,PerformResponse response) {
		
	}

	@Override
	public void shrinkPool(PerformRequest request,PerformResponse response) {
		
	}

	@Override
	public void reimageServer(PerformRequest request, PerformResponse response) {
	
	}

	@Override
	public void serverStatus(PerformRequest request, PerformResponse response) {
		IronicServerStatusRequest ironicServerStatusRequest = new IronicServerStatusRequest(request);
		ironicServerStatusRequest.perform(response);
	}

	
}
