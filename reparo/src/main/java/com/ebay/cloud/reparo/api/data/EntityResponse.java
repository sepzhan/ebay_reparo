package com.ebay.cloud.reparo.api.data;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.UriInfo;

public class EntityResponse extends PaasResponse {
    private String filter = null;
    protected EntityResult result = null;

    public EntityResponse(String action, String id, 
        UriInfo uriInfo, HttpHeaders headers, HttpServletRequest hReq) {
        super(action, id, uriInfo, headers,hReq);
    }

    
    public EntityResponse() {
		super();
	}


	public EntityResult getResult() {
        return this.result;
    }
    public void setResult(EntityResult result) {
        this.result = result;
    }

    public boolean supportsCSV() {
        return true;
    }

    public String getFilter() {
        return this.filter;
    }
    public void setFilter(String filter) {
        this.filter = filter;
    }
}
