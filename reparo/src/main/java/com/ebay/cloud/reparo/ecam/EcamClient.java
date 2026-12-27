package com.ebay.cloud.reparo.ecam;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.net.URLEncoder;

import org.apache.commons.codec.binary.Base64;
import org.apache.http.HttpStatus;
import org.apache.http.HttpResponse;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.entity.StringEntity;
import org.apache.http.util.EntityUtils;
import org.codehaus.jettison.json.JSONArray;
import org.codehaus.jettison.json.JSONObject;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.StringEncrypter;

public class EcamClient {
	public enum POWER_VALUE {
		LOCATION_ID,
		PLATFORM,
		SKU,
		RACK_ONBOARDED,
		AVG_24HR,
		MAX_24HR,
		AVG_WEEKLY,
		MAX_WEEKLY,
		ASSETS_TOTAL,
		ASSETS_USED,
		ASSETS_FREE,
		ASSETS_PROVISIONED,
		ASSETS_ALLOCATED,
		ASSETS_WARM_CACHE,
		ASSETS_COLD_CACHE
	}

	private static final String ATTR_PLATFORM = "Platform";
	private static final String ATTR_SKU = "SKU";
	private static final String ATTR_RACK_ONBOARDED = "Rack Onboarded";
	private static final String ATTR_DEMAND_24H_AVG = "Demand 24hr - AVG (W)";
	private static final String ATTR_DEMAND_24H_MAX = "Demand 24hr - MAX (W)";
	private static final String ATTR_DEMAND_WEEKLY_AVG = "Demand Weekly - AVG (W)";
	private static final String ATTR_DEMAND_WEEKLY_MAX = "Demand Weekly - MAX (W)";
	private static final String ATTR_ASSETS_TOTAL = "Nodes Managed";
	private static final String ATTR_ASSETS_USED = "Nodes Used";
	private static final String ATTR_ASSETS_FREE = "Nodes Free";
	private static final String ATTR_DEMAND = "Demand (W)";
	private static final String REALTIME_RACK_POWER_LOG = "RealtimeRackPower";

	private static final String ecamDatabaseWebId = PaasContext.getProperty("ecam.database.webid", "F1RD0lyB9mfpwU2CBZpdtvHRIw6X1BphCEuUqlMIa2flkX5QRUNCWi1TTEMtUk1TXEVCQV");
	private static final String username = PaasContext.getProperty("ecam.username", "_ecam_nse_pi_access");
	private static String password = null;
	private static final int retry_interval = PaasContext.getIntProperty("ecam.retry.interval", 3);
	private static final int retries = PaasContext.getIntProperty("ecam.retries", 5);

	public static final String ecamUri = PaasContext.getProperty("ecam.uri", "https://ecbz-slc-web.corp.ebay.com/piwebapi/");

	static {
		String encryptedPassword = PaasContext.getProperty("ecam.password", "b1-38B06D59ABEEC5A871305C14AACB9F7C");
		if (encryptedPassword.startsWith("b1-")) {
			try {
				password = StringEncrypter.strDecrypt(encryptedPassword);
			} catch (Exception e) {
				LOG.ERROR(EcamClient.class, "Failed to decrypt password: " + e.getMessage());
			}
		} else {
			password = encryptedPassword;
		}
	}

	private static String extractValue(JSONObject item) {
		try {
			Object value = item.getJSONObject("Value").get("Value");
			if (value == null || value == JSONObject.NULL) {
				return null;
			}
			if (value instanceof String) {
				return (String) value;
			}
			if (value instanceof Number) {
				return Long.toString(((Number) value).longValue());
			}
			return value.toString();
		} catch (Exception e) {
			LOG.ERROR(EcamClient.class, "Failed to extract value for "
					+ item.optString("Name") + ": " + e.getMessage());
			return null;
		}
	}

	private static String getEcamQuery(String controller, String uri) {
		String authkey = "Basic " + new String(Base64.encodeBase64((username + ":" + password).getBytes()));
		CustomHttpClient client = null;
		int retry_count = retries;
		while (retry_count > 0) {
			retry_count--;
			long startTime = System.currentTimeMillis();
			try {
				client = NetworkUtil.getHttpClient(NetworkUtil.DATA_TIMEOUT, false);
				HttpGet request = new HttpGet(ecamUri + controller + uri);
				request.addHeader("content-type", "application/json");
				request.addHeader("Authorization", authkey);
				HttpResponse response = client.execute(request);
				int statusCode = response.getStatusLine().getStatusCode();
				if (statusCode != HttpStatus.SC_OK) {
					LOG.WARN(EcamClient.class, "ECAM PI GET failed: controller=" + controller
							+ ", status=" + statusCode + ", retriesRemaining=" + retry_count
							+ ", elapsedMs=" + (System.currentTimeMillis() - startTime));
				}
				return EntityUtils.toString(response.getEntity());
			} catch (Exception e) {
				LOG.ERROR(EcamClient.class, e, "Failed to connect to ECAM PI system. Retrying (" + retry_count + "): " + e.getMessage());
				if (client != null) {
					try {
						client.cleanup();
					} catch (Exception ioe) {}
				}
				try {
					Thread.sleep(retry_interval * 1000);
				} catch (InterruptedException ie) {}
			} finally {
				if (client != null) {
					try {
						client.cleanup();
					} catch (Exception ioe) {}
				}
			}
		}
		return null;
	}

	public static String postEcamQuery(String controller, String body) {
		String authkey = "Basic " + new String(Base64.encodeBase64((username + ":" + password).getBytes()));
		CustomHttpClient client = null;
		int retry_count = retries;

		while (retry_count > 0) {
			retry_count--;
			try {
				client = NetworkUtil.getHttpClient(NetworkUtil.DATA_TIMEOUT, false);
				HttpPost request = new HttpPost(ecamUri + controller);
				StringEntity params = new StringEntity(body);
				request.addHeader("content-type", "application/json");
				request.addHeader("X-Requested-With", "XmlHttpRequest");
				request.addHeader("Authorization", authkey);
				request.setEntity(params);

				HttpResponse response = client.execute(request);
				return EntityUtils.toString(response.getEntity());
			} catch (Exception e) {
				LOG.ERROR(EcamClient.class, e, "Failed to connect to ECAM PI system. Retrying (" + retry_count + ")");
				if (client != null) {
					try {
						client.cleanup();
					} catch (Exception ioe) {}
				}
				try {
					Thread.sleep(retry_interval * 1000);
				} catch (InterruptedException ie) {}
			} finally {
				if (client != null) {
					try {
						client.cleanup();
					} catch (Exception ioe) {}
				}
			}
		}
		return null;
	}

	private static POWER_VALUE powerValueForAttributeName(String name) {
		if (ATTR_DEMAND_24H_AVG.equals(name)) {
			return POWER_VALUE.AVG_24HR;
		}
		if (ATTR_DEMAND_24H_MAX.equals(name)) {
			return POWER_VALUE.MAX_24HR;
		}
		if (ATTR_DEMAND_WEEKLY_AVG.equals(name)) {
			return POWER_VALUE.AVG_WEEKLY;
		}
		if (ATTR_DEMAND_WEEKLY_MAX.equals(name)) {
			return POWER_VALUE.MAX_WEEKLY;
		}
		if (ATTR_PLATFORM.equals(name)) {
			return POWER_VALUE.PLATFORM;
		}
		if (ATTR_SKU.equals(name)) {
			return POWER_VALUE.SKU;
		}
		if (ATTR_RACK_ONBOARDED.equals(name)) {
			return POWER_VALUE.RACK_ONBOARDED;
		}
		if (ATTR_ASSETS_TOTAL.equals(name)) {
			return POWER_VALUE.ASSETS_TOTAL;
		}
		if (ATTR_ASSETS_USED.equals(name)) {
			return POWER_VALUE.ASSETS_USED;
		}
		if (ATTR_ASSETS_FREE.equals(name)) {
			return POWER_VALUE.ASSETS_FREE;
		}
		return null;
	}

	public static Map<POWER_VALUE, String> getRackValues(String rackLocationId) throws Exception {
		Map<POWER_VALUE, String> values = new HashMap<POWER_VALUE, String>();

		String query = "Template:=%27LOCN(RACK)%27%20AND%20(Name:" + rackLocationId + ")";
		String body = "{\"1\":{\"Method\":\"GET\",\"Resource\":\"https://localhost/piwebapi/elements/search?databaseWebId=" + ecamDatabaseWebId + "&query=" + query +
							"\"},\"2\":{\"Method\":\"GET\",\"Resource\":\"https://localhost/piwebapi/streamsets/{0}/value?selectedFields=Items.Name;Items.Value.Value\",\"Parameters\":[\"$.1.Content.Items[0].WebId\"],\"ParentIds\":[\"1\"]}}";

		String response = postEcamQuery("batch", body);
		JSONObject rsp = new JSONObject(response);
		int status = rsp.getJSONObject("2").getInt("Status");
		if (status != HttpStatus.SC_OK) {
			throw new Exception("Failed to read from ECAM PI system for " + rackLocationId + ": [" + status + "] " + response);
		}

		JSONArray items = rsp.getJSONObject("2").getJSONObject("Content").getJSONArray("Items");
		for (int i = 0; i < items.length(); i++) {
			JSONObject item = items.getJSONObject(i);
			String name = item.getString("Name");
			POWER_VALUE pv = powerValueForAttributeName(name);
			if (pv != null) {
				values.put(pv, extractValue(item));
			}
		}

		if (values.isEmpty()) {
			throw new Exception("No power values found for " + rackLocationId);
		}
		return values;
	}

	public static Map<String, String> getRackPowerReading(String rackId) throws Exception {
		long startTime = System.currentTimeMillis();
		String rackLocationId = Validator.getRackLocation(rackId);
		if (rackLocationId == null) {
			LOG.WARN(EcamClient.class, REALTIME_RACK_POWER_LOG + " invalid rackId=" + rackId);
			throw new IllegalArgumentException("The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
		}
		LOG.INFO(EcamClient.class, REALTIME_RACK_POWER_LOG + " start: rackId=" + rackId
				+ ", rackLocationId=" + rackLocationId);

		String stage = "rack-element-discovery";
		try {
			String elementResponse = getEcamQuery("elements/search", buildRackElementSearchUri(rackLocationId));
			JSONObject rackElement = firstItem(elementResponse, "Rack was not found in ECAM PI: " + rackId);
			String elementWebId = rackElement.getString("WebId");
			LOG.INFO(EcamClient.class, REALTIME_RACK_POWER_LOG + " rack element resolved: rackId=" + rackId
					+ ", elementWebId=" + elementWebId);

			stage = "demand-attribute-discovery";
			String attributeUri = "/" + elementWebId + "/attributes?nameFilter="
					+ encode(ATTR_DEMAND) + "&selectedFields=Items.Name;Items.WebId;Items.Path";
			String attributeResponse = getEcamQuery("elements", attributeUri);
			JSONObject demandAttribute = findNamedItem(attributeResponse, ATTR_DEMAND,
					"Demand (W) attribute was not found for rack: " + rackId);
			String attributeWebId = demandAttribute.getString("WebId");
			LOG.INFO(EcamClient.class, REALTIME_RACK_POWER_LOG + " attribute resolved: rackId=" + rackId
					+ ", attributeWebId=" + attributeWebId);

			stage = "stream-value-read";
			String valueResponse = getEcamQuery("streams", "/" + attributeWebId + "/value");
			Map<String, String> reading = parseRackPowerReading(rackId, rackLocationId, attributeWebId, valueResponse);
			LOG.INFO(EcamClient.class, REALTIME_RACK_POWER_LOG + " success: rackId=" + rackId
					+ ", valueWatts=" + reading.get("valueWatts") + ", timestamp=" + reading.get("timestamp")
					+ ", good=" + reading.get("good") + ", questionable=" + reading.get("questionable")
					+ ", substituted=" + reading.get("substituted")
					+ ", elapsedMs=" + (System.currentTimeMillis() - startTime));
			return reading;
		} catch (Exception exception) {
			LOG.ERROR(EcamClient.class, exception, REALTIME_RACK_POWER_LOG + " failed: rackId=" + rackId
					+ ", rackLocationId=" + rackLocationId + ", stage=" + stage
					+ ", elapsedMs=" + (System.currentTimeMillis() - startTime));
			throw exception;
		}
	}

	static String buildRackElementSearchUri(String rackLocationId) throws Exception {
		String query = "Template:='LOCN(RACK)' AND (Name:" + rackLocationId + ")";
		return "?databaseWebId=" + encode(ecamDatabaseWebId) + "&query=" + encode(query)
				+ "&selectedFields=Items.Name;Items.WebId;Items.Path&maxCount=2";
	}

	static Map<String, String> parseRackPowerReading(String rackId, String rackLocationId,
			String attributeWebId, String response) throws Exception {
		if (response == null) {
			throw new Exception("No response received from ECAM PI for rack: " + rackId);
		}
		JSONObject value = new JSONObject(response);
		Object reading = value.opt("Value");
		if (!(reading instanceof Number)) {
			throw new Exception("Demand (W) is not a numeric reading for rack: " + rackId);
		}

		Map<String, String> result = new LinkedHashMap<String, String>();
		result.put("rackid", rackId);
		result.put("rackLocationId", rackLocationId);
		result.put("attribute", ATTR_DEMAND);
		result.put("attributeWebId", attributeWebId);
		result.put("valueWatts", reading.toString());
		putIfPresent(result, "timestamp", value, "Timestamp");
		putIfPresent(result, "units", value, "UnitsAbbreviation");
		putIfPresent(result, "good", value, "Good");
		putIfPresent(result, "questionable", value, "Questionable");
		putIfPresent(result, "substituted", value, "Substituted");
		return result;
	}

	private static JSONObject firstItem(String response, String errorMessage) throws Exception {
		if (response != null) {
			JSONArray items = new JSONObject(response).optJSONArray("Items");
			if (items != null && items.length() > 0) {
				return items.getJSONObject(0);
			}
		}
		throw new Exception(errorMessage);
	}

	private static JSONObject findNamedItem(String response, String name, String errorMessage) throws Exception {
		if (response != null) {
			JSONArray items = new JSONObject(response).optJSONArray("Items");
			if (items != null) {
				for (int index = 0; index < items.length(); index++) {
					JSONObject item = items.getJSONObject(index);
					if (name.equals(item.optString("Name"))) {
						return item;
					}
				}
			}
		}
		throw new Exception(errorMessage);
	}

	private static void putIfPresent(Map<String, String> result, String resultKey,
			JSONObject value, String responseKey) {
		Object field = value.opt(responseKey);
		if (field != null && field != JSONObject.NULL) {
			result.put(resultKey, field.toString());
		}
	}

	private static String encode(String value) throws Exception {
		return URLEncoder.encode(value, "UTF-8");
	}

	public static ArrayList<Map<POWER_VALUE, String>> getIdleRackValues() throws Exception {
		ArrayList<Map<POWER_VALUE, String>> values = new ArrayList<Map<POWER_VALUE, String>>();

		String uri = "?databaseWebId=" + ecamDatabaseWebId +
				"&query=Template:=%27LOCN%28RACK%29%27%20AND%20Value%3A%27%7CRack%20Performance%27%3A%3D1%20As%20Numeric%20AND%20" +
				"Value%3A%27%7CTech%20Refresh%20Status%27%3A%3D0%20As%20Numeric&selectedFields=Items.Name;Items.WebId;Links.Next";

		String response = getEcamQuery("elements/search", uri);
		if (response == null) {
			throw new Exception("Failed to read from ECAM PI system for idle racks");
		}

		JSONObject idleRacks = new JSONObject(response);
		JSONArray items = idleRacks.getJSONArray("Items");
		for (int i = 0; i < items.length(); i++) {
			JSONObject item = items.getJSONObject(i);
			String locationId = item.getString("Name");
			Map<POWER_VALUE, String> rackValues = new HashMap<POWER_VALUE, String>();
			rackValues.put(POWER_VALUE.LOCATION_ID, locationId);

			uri = "/" + item.getString("WebId") + "/value?selectedFields=Items.Name;Items.Value.Value";
			response = getEcamQuery("streamsets", uri);
			if (response == null) {
				LOG.ERROR(EcamClient.class, "Failed to read from ECAM PI system for " + locationId);
				continue;
			}
			JSONObject powerValues = new JSONObject(response);
			JSONArray vals = powerValues.getJSONArray("Items");
			for (int j = 0; j < vals.length(); j++) {
				JSONObject val = vals.getJSONObject(j);
				String attr = val.getString("Name");
				POWER_VALUE pv = powerValueForAttributeName(attr);
				if (pv != null) {
					rackValues.put(pv, extractValue(val));
				}
			}
			values.add(rackValues);
		}
		return values;
	}
}
