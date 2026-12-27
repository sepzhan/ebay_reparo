package com.ebay.cloud.reparo.bm.management;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import net.sf.json.JSONObject;

public class GetPodPerfromResponse implements PerformResponse{
	
	private String target;
	private boolean resultStatus;
	private String id;
	private ProvisionType type;
	private JsonObject result;
	
	
	public GetPodPerfromResponse(String target,ProvisionType type) {
		this.target = target;
		this.type = type;
		
	}
	
	@Override
	public void setResponse(String id,boolean status, Object result) {
		this.resultStatus = status;
		this.id = id;
		JsonObject res = new JsonObject();
		res.addProperty("asset", target);
		res.addProperty("status", this.resultStatus);
		res.addProperty("id", id);
		if(result instanceof JsonObject) {
			res.add("response", (JsonObject)result);
		}else if(result instanceof JsonArray) {
			res.add("response", (JsonArray)result);
		}else {
			res.addProperty("response", result.toString());
		}
		this.result = res;
	}

	@Override
	public String getDesc() {
		return this.type.getType();
	}

	@Override
	public String getId() {
		return this.id;
	}

	@Override
	public boolean getStatus() {
		return resultStatus;
	}
	
	@Override
	@Deprecated
	public JSONObject getResult() {		
		//should call getGsonResult instead	
		return JSONObject.fromObject(this.result.toString());		
	}
	
	public JsonObject getGsonResult() {
		return this.result;
	}

	public String getTarget() {
		return target;
	}

	public void setTarget(String target) {
		this.target = target;
	}

	

}
