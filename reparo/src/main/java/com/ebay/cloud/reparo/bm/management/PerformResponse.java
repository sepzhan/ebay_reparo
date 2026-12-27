package com.ebay.cloud.reparo.bm.management;

import com.google.gson.JsonObject;

import net.sf.json.JSONObject;

/**
 * implement this to custom provision result
 * @author lege
 *
 */
public interface PerformResponse {
	
	public boolean getStatus(); //indicative of request result, true->successful request;false->falied reqeust
	
	public String getDesc();// createServer|deleteServer|rebootServer|..
	
	public String getId();// serverid|jobid|... sth like this.
	
	public void setResponse(String id, boolean status,Object result);//  details wrapper of provisonResult
	
	public JSONObject getResult();

	public JsonObject getGsonResult();
	
}
