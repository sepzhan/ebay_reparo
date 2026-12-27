package com.ebay.cloud.reparo.osisoft;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;

import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.ebay.cloud.reparo.workflow.util.JsonPathService;
import org.apache.commons.codec.binary.Base64;
import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpEntity;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;
import org.springframework.util.CollectionUtils;

public class OsiSoftManager
{
	private static OsiSoftManager s_instance = null;
	private static Initializable s_initializable = null;
	public static int RETRY_SEC = PaasContext.getIntProperty("osi.retry.interval", 15);
	public static int RETRIES = PaasContext.getIntProperty("osi.retries", 3);
	private String authuser = PaasContext.getProperty("windows.account.user");
	private String authpass = PaasContext.getProperty("windows.account.password");
	private String authkey = new String(Base64.encodeBase64((authuser + ":" + authpass).getBytes()));
	public static final int OK = 200;
	public static final int INPROGRESS = 100;
	public static final int ERROR = 500;
	public static final int NORESPONSE = 300;

	private Map<String,String> cachedRackMap;
	private long cachedTime = 0;
	private int expireTimeout = 24*3600*1000;
	private ReentrantLock lock;

	public static OsiSoftManager getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		if (s_instance == null) {
			LOG.FATAL(OsiSoftManager.class, Thread.currentThread().getStackTrace(),
					"OsiSoft manager is not initialized!");
		}
		return s_instance;
	}

	public static void setInstance(OsiSoftManager osiManager) {
		s_instance = osiManager;
	}

	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			BaseInitializable initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
					s_instance = new OsiSoftManager();
				}
				protected void shutdown(final InitializationContext context) {
					s_initializable = null;
				}
			};
			s_initializable = initializable;
			return s_initializable;
		}
		return s_initializable;
	}

	public OsiSoftManager() {
		lock = new ReentrantLock();
		LOG.INFO(this, "OsiSoftManager initialized.");
	}
	
	private String getResp(String query, HttpEntity httpEntity, OpType op) {
		int counter = 0;
		boolean failed = false;
		String response = null;
		do {
			try {
				if (counter > 0) {
					Thread.sleep(RETRY_SEC * 1000);
				}
				counter++;
			
				response = NetworkUtil.perform(query, httpEntity, op, authkey, null,null,null, 
						null, NetworkUtil.DATA_TIMEOUT, false);
			} catch (Exception e) {
				LOG.INFO(this, e, "Exception executing osisoft api: " + e.getMessage());
			}
			failed = StringUtils.isBlank(response);
		} while (counter<RETRIES && failed);
		return response;
	}


	public Map<String,String> getCachedRacks(){
		if(CollectionUtils.isEmpty(cachedRackMap)){
			lock.lock();
			if(CollectionUtils.isEmpty(cachedRackMap)){
				try{
					cachedRackMap = getRacks();
				}catch (Exception e){
					LOG.ERROR(this, e, "Exception while executing the osisoft getracks api.");
				}
				cachedTime = new Date().getTime();
			}
			lock.unlock();
		}
		Long now = new Date().getTime();
		if(now-cachedTime>expireTimeout){
			lock.lock();
			if(now-cachedTime>expireTimeout){
				try{
					cachedRackMap = getRacks();
				}catch (Exception e){
					LOG.ERROR(this, e, "Exception while executing the osisoft getracks api.");
				}
				cachedTime = new Date().getTime();
			}
			lock.unlock();
		}
		return cachedRackMap;
	}

	public String getRackWebId(String rackid){
		Map<String,String> rackMap = getCachedRacks();
		if(rackMap.containsKey(rackid)){
			return rackMap.get(rackid);
		}
		return "";
	}

	public HashMap<String, String> getRacks() {
		HashMap<String, String> racksMap = new HashMap<String, String>();
		String url = PaasContext.getProperty("osisoft.auth.url");
		String last_url = null;
		processRackList(url, last_url, racksMap);
		return racksMap;
	}
	
	public void processRackList(String url, String lastUrl, HashMap<String, String> rmap) {
		LOG.INFO(this, "OSIsoft racklist URL: " + url);
		LOG.INFO(this, "OSIsoft racklist last URL: " + lastUrl);
		try {
			if (StringUtils.equals(url, lastUrl)) {			
				String response = getResp(url, null, NetworkUtil.OpType.GET);
				JSONObject result = null;
				if (!StringUtils.isBlank(response)) {
					result = JSONObject.fromObject(response);
				}
				if (result != null && result.containsKey("Items")) {
					JSONArray arr = result.getJSONArray("Items");
					for (int i=0; i < arr.size(); i++) {
						JSONObject obj = arr.getJSONObject(i);
						String rackLoc = obj.getString("Name");
						String rack = Validator.getRack(rackLoc);
						rmap.put(rack, obj.getString("WebId"));
					}
				}			
				return;
			} else {
				String response = getResp(url, null, NetworkUtil.OpType.GET);
				JSONObject result = null;
				if (!StringUtils.isBlank(response)) {
					result = JSONObject.fromObject(response);
				}
				if (result != null && result.containsKey("Items")) {
					JSONArray arr = result.getJSONArray("Items");
					for (int i=0; i < arr.size(); i++) {
						JSONObject obj = arr.getJSONObject(i);
						String rackLoc = obj.getString("Name");
						String rack = Validator.getRack(rackLoc);
						rmap.put(rack, obj.getString("WebId"));
					}
					JSONObject links = result.getJSONObject("Links");
					url = links.getString("Next");
					lastUrl = links.getString("Last");
					processRackList(url, lastUrl, rmap);
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception while executing the osisoft getracks api.");
		}
	}
	
	public Entity getRackPowerReading(PaasResponse r, String rwebid) {
		String url = PaasContext.getProperty("osisoft.rack.details.url") + rwebid + "/value?selectedFields=items.name;items.value";
		Entity rack = new Entity(Entity.OSISOFT_SERVICE, "power", rwebid);
		try {
			String response = getResp(url, null, NetworkUtil.OpType.GET);
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				result = JSONObject.fromObject(response);
			}
			if (result != null && result.containsKey("Items")) {
					/*
					*
Alert Status - Capacity
Alert Status - Power
Alert Status - Temperature
TSCIF ALT Name
TSCIF Name
TSCIF Row Name
					*
					*
					* */
				String tscifAltName = getValueFromOsiReturnData(result,"TSCIF ALT Name").getString("Value");
				String tscifName = getValueFromOsiReturnData(result,"TSCIF Name").getString("Value");
				String tscifRowName = getValueFromOsiReturnData(result,"TSCIF Row Name").getString("Value");
				String alertStatusCapacity = getValueFromOsiReturnData(result,"Alert Status - Capacity").getJSONObject("Value").getString("Name");
				String alertStatusPower = getValueFromOsiReturnData(result,"Alert Status - Power").getJSONObject("Value").getString("Name");
				String alertStatusTemperature = getValueFromOsiReturnData(result,"Alert Status - Temperature").getJSONObject("Value").getString("Name");
				String alertStatus = getValueFromOsiReturnData(result,"Alert Status").getJSONObject("Value").getString("Name");
				String powerInWatts = getValueFromOsiReturnData(result,"Demand (W)").getString("Value");
				String powerAllocation = getValueFromOsiReturnData(result,"Allocation (W)").getString("Value");
				String capacity = getValueFromOsiReturnData(result,"Capacity (W)").getString("Value");;
				String allocationType = getValueFromOsiReturnData(result,"Allocation - Type").getJSONObject("Value").getString("Name");
				String timesTamp = getValueFromOsiReturnData(result,"Demand (W)").getString("Timestamp");
				String room = getValueFromOsiReturnData(result,"Room").getString("Value");
				String row = getValueFromOsiReturnData(result,"Row").getString("Value");
				String temperatureCold = getValueFromOsiReturnData(result,"Temp Cold Aisle - AVG").getString("Value");
				String temperatureHot = getValueFromOsiReturnData(result,"Temp Hot Aisle - AVG").getString("Value");
				String temperatureDelta = getValueFromOsiReturnData(result,"Temp Delta - AVG").getString("Value");
				String skuType = getValueFromOsiReturnData(result,"SKU Type").getString("Value");
				String sku = getValueFromOsiReturnData(result,"SKU").getString("Value");

				rack.set("status", alertStatus);
				rack.set("power", powerInWatts);
				rack.set("timestamp", timesTamp);
				rack.set("allocationType",allocationType);
				rack.set("powerAllocation",powerAllocation);
				rack.set("capacity",capacity);
				rack.set("alertStatusCapacity",alertStatusCapacity);
				rack.set("alertStatusPower",alertStatusPower);
				rack.set("alertStatusTemperature",alertStatusTemperature);
				rack.set("tscifAltName",tscifAltName);
				rack.set("tscifName",tscifName);
				rack.set("tscifRowName",tscifRowName);

				rack.set("room",room);
				rack.set("row",row);
				rack.set("temperatureCold",temperatureCold);
				rack.set("temperatureHot",temperatureHot);
				rack.set("temperatureDelta",temperatureDelta);
				rack.set("skuType",skuType);
				rack.set("sku",sku);
			} else {
				r.getStatus().setStatusCode(NORESPONSE);
				r.getStatus().setMessage("No response received from osisoft api");
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception while executing the osisoft rack details api.");
			r.getStatus().setMessage("Exception while executing the osisoft rack details api: " + e.getMessage());
		}
		return rack;
	}

	private JSONObject getValueFromOsiReturnData(JSONObject osiResponse, String attribute){
		String osiResultStr = osiResponse.toString();
		String jsonPath = "$.Items[?(@.Name=='"+attribute+"')].Value";
		ArrayList<String> parsedResult = ((ArrayList)JsonPathService.filter(osiResultStr,jsonPath));
		return parsedResult.size()==0?null:JacksonUtil.readValue(parsedResult.get(0),JSONObject.class);
	}
	
}
