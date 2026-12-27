package com.ebay.cloud.reparo.bm.management;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.sf.json.JSONObject;

public class DefaultPerfromResponse implements PerformResponse{
	
	private String target;
	private boolean resultStatus;
	private String id;
	private ProvisionType type;
	private JsonObject result;
	
	
	public DefaultPerfromResponse(String target,ProvisionType type) {
		this.target = target;
		this.type = type;
		
	}
	
	@Override
	public void setResponse(String id,boolean status,Object result) {
		this.resultStatus = status;
		this.id = id;
		JsonObject res = new JsonObject();
		res.addProperty("asset", target);
		res.addProperty("status", this.resultStatus);
		res.addProperty("id", id);
		if (result instanceof JsonObject) {
			res.add("response", (JsonObject) result);
		} else if (result instanceof JsonArray) {
			res.add("response", (JsonArray) result);
		} else if (result instanceof String) {
			String resultString = (String) result;
			try {
				JsonElement parsed = new JsonParser().parse(resultString);
				res.add("response", parsed);
			} catch (Exception e) {
				res.addProperty("response", resultString);
			}
		} else {
			res.addProperty("response", result == null ? null : result.toString());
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
		return JSONObject.fromObject(this.result.toString());
	}

	@Override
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
