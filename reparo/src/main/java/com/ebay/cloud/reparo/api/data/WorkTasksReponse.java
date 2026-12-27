package com.ebay.cloud.reparo.api.data;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.UriInfo;

public class WorkTasksReponse extends PaasResponse {

	protected WorkTasksResult result = null;
	
	public WorkTasksReponse(String action,String id,UriInfo uriInfo, HttpHeaders headers, HttpServletRequest hReq){
		super(action, id, uriInfo, headers, hReq);
	}
	
	public WorkTasksResult getResult() {
		return result;
	}
	
	public void setResult(WorkTasksResult result) {
		this.result = result;
	}
	
	
}
