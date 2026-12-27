package com.ebay.cloud.reparo.api.data;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.UriInfo;

public class JobsResponse extends PaasResponse {
    protected JobsResult result = null;

    public JobsResponse(String action, String id, UriInfo uriInfo, HttpHeaders headers, HttpServletRequest hReq) {
        super(action, id, uriInfo, headers, hReq);
    }

    public JobsResult getResult() {
        return this.result;
    }
    public void setResult(JobsResult result) {
        this.result = result;
    }
}
