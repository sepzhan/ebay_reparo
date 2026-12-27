package com.ebay.cloud.reparo.ecam;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.commons.codec.binary.Base64;
import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpStatus;
import org.codehaus.jettison.json.JSONObject;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;

public class EcamHealth {
	public enum ATTRIBUTE {
		HEALTH_SUMMARY,
        HEALTH_URL,
        HEALTH_EVENTS_URL,
        TEMPERATURE_UNITS,
        TEMPERATURE_THRESHOLD,
        TEMPERATURE_COLD_AISLE_BOTTOM,
        TEMPERATURE_COLD_AISLE_MIDDLE,
        TEMPERATURE_COLD_AISLE_TOP,
		ALERT_STATUS_CAPACITY_ALERT_COUNT,
		ALERT_STATUS_TEMPERATURE_ALERT_COUNT,
		ALERT_STATUS_POWER_ALERT_COUNT
	}

	private static final String WEB_ID_PREFIX = "P1AbE"; // P=Path, 1=v2, Ab=AF Attribute, E=Element owner
	private static final String SERVICE_ID = "ECBZ-SLC-RMS";
	private static final String DATABASE_ID = "EBAY";
	private static final String ROOT = "EBAY";
	private static final String GEO_REGION = "NA";
	private static final String ISO_COUNTRY = "USA";

	private static final String ecamHealthEventsUrl = PaasContext.getProperty("ecam.health.events.url", "https://ecbz-slc-web.corp.ebay.com/PIVision/#/Displays/120237/Rack-Health-Events");

	private static final Map<String, String> cityBySite = new HashMap<String, String>();
	static {
		cityBySite.put("SLC", "SOUTH JORDAN");
		cityBySite.put("LVS", "LAS VEGAS");
		cityBySite.put("MCC", "MCCARRAN");
	}

    private static final Map<ATTRIBUTE, String> attributes = new HashMap<ATTRIBUTE, String>();
    static {
		attributes.put(ATTRIBUTE.HEALTH_SUMMARY, "SYSTEM HEALTH SUMMARY");
		attributes.put(ATTRIBUTE.HEALTH_URL, "DASHBOARD - EQUIPMENT");
		attributes.put(ATTRIBUTE.TEMPERATURE_COLD_AISLE_BOTTOM, "TEMP COLD AISLE - BOTTOM");
		attributes.put(ATTRIBUTE.TEMPERATURE_COLD_AISLE_MIDDLE, "TEMP COLD AISLE - MIDDLE");
		attributes.put(ATTRIBUTE.TEMPERATURE_COLD_AISLE_TOP, "TEMP COLD AISLE - TOP");
		attributes.put(ATTRIBUTE.TEMPERATURE_THRESHOLD, "ALERT CONFIG|THRESHOLDS|TEMPERATURE - MAJOR");
		attributes.put(ATTRIBUTE.ALERT_STATUS_CAPACITY_ALERT_COUNT, "ALERT STATUS - CAPACITY|ALERT COUNT - 1D");
		attributes.put(ATTRIBUTE.ALERT_STATUS_TEMPERATURE_ALERT_COUNT, "ALERT STATUS - TEMPERATURE|ALERT COUNT - 1D");
		attributes.put(ATTRIBUTE.ALERT_STATUS_POWER_ALERT_COUNT, "ALERT STATUS - POWER|ALERT COUNT - 1D");
	}

	/** AF path pieces derived from a rack name like SLC03-01-0400-0612. */
	private static class RackSegments {
		public final String site;
		public final String building;
		public final String room;
		public final String row;

		RackSegments(String site, String building, String room, String row) {
			this.site = site;
			this.building = building;
			this.room = room;
			this.row = row;
		}
	}

	/** rackSegments derives AF path pieces from a rack name like SLC03-01-0400-0612. */
	private static RackSegments rackSegments(String rack) {
		rack = rack == null ? "" : rack.trim().toUpperCase();
		String[] parts = rack.split("-");
		if (parts.length < 2 || rack.length() < 3) {
			throw new IllegalArgumentException("invalid rack name: \"" + rack + "\"");
		}

		String site = rack.substring(0, 3);
		String building = parts[0]; // SLC03

		StringBuilder roomBuilder = new StringBuilder();
		for (int i = 0; i < parts.length - 1; i++) {
			if (i > 0) {
				roomBuilder.append("-");
			}
			roomBuilder.append(parts[i]);
		}
		String room = roomBuilder.toString(); // SLC03-01-0400

		String slot = parts[parts.length - 1]; // 0612
		if (slot.length() < 2) {
			throw new IllegalArgumentException("invalid rack slot in \"" + rack + "\"");
		}
		String row = room + "-" + slot.substring(0, 2); // SLC03-01-0400-06

		return new RackSegments(site, building, room, row);
	}

	public static boolean isEcamSite(String rack) {
		if (StringUtils.isBlank(rack)) {
			return false;
		}
		try {
			return cityBySite.containsKey(rackSegments(rack).site);
		} catch (IllegalArgumentException e) {
			return false;
		}
	}

	private static String buildAttributePath(String rack, String attribute) {
		rack = rack == null ? "" : rack.trim().toUpperCase();
		attribute = attribute == null ? "" : attribute.trim().toUpperCase();

		RackSegments segments = rackSegments(rack);
		String city = cityBySite.get(segments.site);
		if (city == null) {
			throw new IllegalArgumentException("unknown site \"" + segments.site + "\" for rack \"" + rack + "\"");
		}

		// ECBZ-SLC-RMS\EBAY\EBAY\NA\USA\{CITY}\{SITE}\{BUILDING}\{ROOM}\{ROW}\{RACK}|{ATTR}
		String[] pieces = { SERVICE_ID, DATABASE_ID, ROOT, GEO_REGION, ISO_COUNTRY,
				city, segments.site, segments.building, segments.room, segments.row, rack };
		StringBuilder path = new StringBuilder();
		for (int i = 0; i < pieces.length; i++) {
			if (i > 0) {
				path.append("\\");
			}
			path.append(pieces[i]);
		}
		return path.append("|").append(attribute).toString();
	}

	private static String extractTimedValue(JSONObject content) {
		Object value = content.opt("Value");
		if (value == null || value == JSONObject.NULL) {
			return null;
		}
		if (value instanceof Number) {
			double number = ((Number) value).doubleValue();
			// PI returns single-precision floats widened to double, so 89.9 arrives as 89.9000015258789.
			if (number == Math.rint(number)) {
				return Long.toString((long) number);
			}
			return String.format(Locale.US, "%.1f", number);
		}
		return value.toString().trim();
	}

	public static Map<ATTRIBUTE, String> getRackAttributes(String rackLocationId) throws Exception {
		Map<ATTRIBUTE, String> values = new HashMap<ATTRIBUTE, String>();
		List<ATTRIBUTE> attrKeys = new ArrayList<ATTRIBUTE>(attributes.keySet());

		JSONObject body = new JSONObject();
		for (int i = 0; i < attrKeys.size(); i++) {
			String path = buildAttributePath(rackLocationId, attributes.get(attrKeys.get(i)));
			String webID = WEB_ID_PREFIX + Base64.encodeBase64URLSafeString(path.getBytes(Charset.forName("UTF-8")));
			JSONObject request = new JSONObject();
			request.put("Method", "GET");
			request.put("Resource", EcamClient.ecamUri + "streams/" + webID + "/value");
			body.put(Integer.toString(i), request);
		}

		String response = EcamClient.postEcamQuery("batch", body.toString());
		if (response == null) {
			throw new Exception("Failed to read from ECAM PI system for Rack " + rackLocationId);
		}
		JSONObject rsp = new JSONObject(response);

		for (int i = 0; i < attrKeys.size(); i++) {
			ATTRIBUTE key = attrKeys.get(i);
			JSONObject result = rsp.optJSONObject(Integer.toString(i));
			if (result == null) {
				LOG.ERROR(EcamHealth.class, "Missing batch result " + i + " (" + attributes.get(key) + ") for Rack " + rackLocationId);
				continue;
			}

			int status = result.getInt("Status");
			if (status != HttpStatus.SC_OK) {
				LOG.ERROR(EcamHealth.class, "Failed to get " + attributes.get(key)
						+ " from ECAM PI system for Rack " + rackLocationId + ": [" + status + "] " + result);
				continue;
			}

			String value = extractTimedValue(result.getJSONObject("Content"));
			if (value != null) {
				values.put(key, value);
			}
		}

		if (values.isEmpty()) {
			throw new Exception("No attributes found for " + rackLocationId);
		}

		values.put(ATTRIBUTE.HEALTH_EVENTS_URL, ecamHealthEventsUrl);
		values.put(ATTRIBUTE.TEMPERATURE_UNITS, "\u00b0F");
		return values;
	}
}
