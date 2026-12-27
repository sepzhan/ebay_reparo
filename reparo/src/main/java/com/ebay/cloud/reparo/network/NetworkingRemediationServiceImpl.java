package com.ebay.cloud.reparo.network;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.apache.commons.collections.MapUtils;
import org.apache.commons.lang.StringUtils;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Networking Remediation Service Implementation via Networking
 * 
 * @author xingczhang
 *
 */
public class NetworkingRemediationServiceImpl implements NetworkingRemediationService {
	public static enum SCAN_LEVEL {
		SWITCH, PORT
	};

	public enum SCAN_NAME {
		INTERFACE_FILTER("interface_filter"), POWER_USAGE("powerusage"), INTERFACE_VLAN("interfacevlan");

		private String scanName;

		SCAN_NAME(String scanName) {
			this.scanName = scanName;
		}

		public String getScanName() {
			return scanName;
		}
	};

	public static final String PBC_ENDPOINT = PaasContext.getProperty("pbc.api.endpoint",
			"https://pbc-api.net.ebay.com/api/v0.1");

	public static final String AXIOM_ENDPOINT = PaasContext.getProperty("axiom.api.endpoint",
			"https://axiom-stage-api.net.ebay.com/api/v0.1");

	@Override
	public ObjectNode getConnectedDeviceAndPort(
			String target/* hostname or mac */) throws Exception {
		if(!Validator.isMacAddress(target)) {
			String assetId = StateServer.getInstance().findAsset(target);
			String mac = StateServer.getInstance().primaryMacByAsset(assetId, 
	                StateServer.SOURCE.DEFAULT);
			if(Validator.isMacAddress(mac)) {
				target = mac;
			}
		}
		String switchLable = StateServer.getInstance().getSwitchLabelByMac(target, 
                StateServer.SOURCE.DEFAULT);
		if(StringUtils.isBlank(switchLable)) {
			throw new Exception("switch not found for "+target);
		}
//		String url = "https://api.nla.vip.ebay.com/v1/nos/device/"+switchLable+"/interfaces";
		String url = "https://api.nla.vip.ebay.com/v1/nos/device/"+switchLable;

		final StringEntity strEntity = new StringEntity("", "UTF-8");
		strEntity.setContentType("application/json");
		try {
//			NetworkResponse resp = NetworkUtil.performPBC(url, strEntity, NetworkUtil.OpType.GET,
//					NetworkUtil.CHECK_TIMEOUT, true);
			NetworkResponse resp = null;

			if (resp == null) {
				throw new Exception("resp == null");
			} else if (resp.getStatusCode() != 200) {
				throw new Exception(JacksonUtil.toJSon(resp));
			}

			ObjectNode switchInfo = JacksonUtil.readValue(resp.getBody(), ObjectNode.class);
			if (switchInfo != null) {
				ObjectNode data = (ObjectNode) switchInfo.get("result");
				if (data!=null) {
					Iterator it = data.fieldNames();
					while (it.hasNext()) {
						ObjectNode portInfo = (ObjectNode)data.get(it.next().toString());
						if (StringUtils.containsIgnoreCase(portInfo.get("mac_addresses").toString(),target)) {
							portInfo.put("switch", switchLable);
							if(portInfo.has("oper_status")) {
								String oper_status = portInfo.get("oper_status").toString();
								if(StringUtils.equalsIgnoreCase(oper_status, "1")) {
									oper_status = "up";
								}else if(StringUtils.equalsIgnoreCase(oper_status, "2")) {
									oper_status = "down";
								}else if(StringUtils.equalsIgnoreCase(oper_status, "3")) {
									oper_status = "testing";
								}else if(StringUtils.equalsIgnoreCase(oper_status, "4")) {
									oper_status = "unknown";
								}else if(StringUtils.equalsIgnoreCase(oper_status, "5")) {
									oper_status = "dormant";
								}else if(StringUtils.equalsIgnoreCase(oper_status, "6")) {
									oper_status = "notPresent";
								}else if(StringUtils.equalsIgnoreCase(oper_status, "7")) {
									oper_status = "lowerLayerDown";
								}
								if(!StringUtils.equalsIgnoreCase(oper_status, portInfo.get("oper_status").toString())) {
									portInfo.put("oper_status", oper_status);
								}
							}
							if(portInfo.has("admin_status")) {
								String admin_status = portInfo.get("admin_status").toString();
								if(StringUtils.equalsIgnoreCase(admin_status, "1")) {
									admin_status = "up";
								}else if(StringUtils.equalsIgnoreCase(admin_status, "2")) {
									admin_status = "down";
								}else if(StringUtils.equalsIgnoreCase(admin_status, "3")) {
									admin_status = "testing";
								}
								if(!StringUtils.equalsIgnoreCase(admin_status, portInfo.get("admin_status").toString())) {
									portInfo.put("admin_status", admin_status);
								}
							}
							
							return portInfo;
						}
					}
					throw new Exception(
							String.format("Cannot identify the port info for target: %s", target));
				}
			}
			throw new Exception("Invalid resp: " + JacksonUtil.toJSon(resp));
		} catch (Exception e) {
			throw new Exception(String.format("Failed to get the connected switch info by target[%s]", target), e);
		}
	}

	

	@Override
	public ObjectNode getPortStatus(String target/* hostname or mac */) throws Exception {
		ObjectNode result = new ObjectNode(JsonNodeFactory.instance);
		ArrayNode resultData = new ArrayNode(JsonNodeFactory.instance);

		/*
		 * { "device_type": "juniper_junos", "device_version":
		 * "17.2x75-d41.7 flex", "created_on": "2018-03-28T20:16:34",
		 * "device_name": "rna03-ra024", "port": "xe-0/0/15:2.0", "device_id":
		 * 3649, "address": "90:e2:ba:f7:b3:40", "last_seen_on":
		 * "2018-08-19T04:21:49" }
		 */
		ObjectNode portInfo = getConnectedDeviceAndPort(target);
		//ObjectNode scanResult = scanPortStatus(portInfo.get("device_name").asText(), portInfo.get("port").asText(),
		//		SCAN_LEVEL.PORT);
//		if (((ArrayNode) scanResult.get("status")).size() > 0) {
//			ObjectNode portStatus = (ObjectNode) ((ArrayNode) scanResult.get("status")).get(0);
//			portStatus.put("Platform", portInfo.get("device_type"));
//			portStatus.put("Software", portInfo.get("device_version"));
//			portStatus.put("SwitchName", portInfo.get("device_name"));
//		}
		resultData.add(portInfo);
		result.put("data", resultData);
		return result;
	}

	@Override
	public ObjectNode getVlans(String target/* hostname or mac */) throws Exception {
		ObjectNode result = new ObjectNode(JsonNodeFactory.instance);
		ArrayNode resultData = new ArrayNode(JsonNodeFactory.instance);
		ObjectNode portInfo = getConnectedDeviceAndPort(target);
		ObjectNode scanResult = scanInterfacevlan(portInfo.get("device_name").asText(), portInfo.get("port").asText());
		resultData.add(scanResult);
		result.put("data", resultData);
		return result;
	}

	private ObjectNode scanInterfacevlan(String device_name, String port) throws Exception {
		ObjectNode result = new ObjectNode(JsonNodeFactory.instance);
		ArrayNode vlanList = new ArrayNode(JsonNodeFactory.instance);

		HashMap<String, String> scanArgs = null;
		if (StringUtils.isNotBlank(port)) {
			scanArgs = new HashMap<>();
			scanArgs.put("interface", StringUtils.split(port, ".")[0]);
		}

		ObjectNode scanResult = deviceScan(device_name, SCAN_NAME.INTERFACE_VLAN, scanArgs);
		if (scanResult.get("worker_data") == null) {
			throw new Exception(String.format("Failed to get the device scan result with device_name[%s], port[%]: ",
					device_name, port));
		}
		ObjectNode worker_data = JacksonUtil.readValue(scanResult.get("worker_data").asText(), ObjectNode.class);
		if (worker_data.has("parsed_result")) {
			if(worker_data.get("parsed_result").isArray()) {
				vlanList = (ArrayNode) worker_data.get("parsed_result");
			} else {
				vlanList.add(worker_data.get("parsed_result"));
			}
		}
		result.put("switch", device_name);
		result.put("vlans", vlanList);
		result.put("errors", worker_data.get("errors"));
		return result;
	}

	@Override
	public ObjectNode getPortStatusBySwitch(String switchName) throws Exception {
		ObjectNode result = new ObjectNode(JsonNodeFactory.instance);
		ArrayNode resultData = new ArrayNode(JsonNodeFactory.instance);
		resultData.add(scanPortStatus(switchName, null, SCAN_LEVEL.SWITCH));
		result.put("data", resultData);
		return result;
	}

	@Override
	public ObjectNode scanSwitchPower(String switchName) throws Exception {
		/**
		 * { "is_submitted": true, "is_failed": true, "is_active": false,
		 * "worker_data":
		 * "{\"errors\": [{\"ERROR\": {\"type\": \"ASSERT_SSH_FAILED\", \"data\": {\"exception\": \"SSHCommandFailed()\", \"wiri_val\": \"n/a\", \"wisb_val\": \"n/a\", \"wisb_key\": \"ssh_failed\"}}}]}"
		 * , "is_complete": true }
		 */
		return deviceScan(switchName, SCAN_NAME.POWER_USAGE, null);
	}

	private ObjectNode scanPortStatus(String device_name, String port, SCAN_LEVEL level) throws Exception {
		ObjectNode result = new ObjectNode(JsonNodeFactory.instance);
		ArrayNode portStatusList = new ArrayNode(JsonNodeFactory.instance);

		HashMap<String, String> scanArgs = null;
		if (StringUtils.isNotBlank(port)) {
			scanArgs = new HashMap<>();
			scanArgs.put("interface", StringUtils.split(port, ".")[0]);
			scanArgs.put("client_interface", port);
		}

		ObjectNode scanResult = deviceScan(device_name, SCAN_NAME.INTERFACE_FILTER, scanArgs);
		if (scanResult.get("worker_data") == null) {
			throw new Exception(String.format("Failed to get the device scan result with device_name[%s], port[%]: ",
					device_name, port));
		}
		ObjectNode worker_data = JacksonUtil.readValue(scanResult.get("worker_data").asText(), ObjectNode.class);
		if (worker_data.has("parsed_result")) {
			ArrayNode parsed_results = (ArrayNode) worker_data.get("parsed_result");
			if (parsed_results.size() > 0) {
				for (JsonNode parsed_result_item : parsed_results) {
					ObjectNode parsed_result = (ObjectNode) parsed_result_item;

					// Iterator<String> iterator = parsed_result.fieldNames();
					// while (iterator.hasNext()) {
					// String fieldName = iterator.next();
					// parsed_result.get(fieldName);
					// }

					ObjectNode portStatus = new ObjectNode(JsonNodeFactory.instance);
					portStatus.set("Description", parsed_result.get("description"));
					portStatus.set("AdminStatus", parsed_result.get("admin_status"));
					portStatus.set("LinkStatus", parsed_result.get("oper_status"));
					portStatus.set("LastFlappedOn", parsed_result.get("flapped_on"));
					portStatus.set("Speed", parsed_result.get("speed"));
					portStatus.set("MTU", parsed_result.get("mtu"));
					portStatus.set("BIA", parsed_result.get("bia"));
					portStatus.set("Inbps", parsed_result.get("in_bps"));
					portStatus.set("Outbps", parsed_result.get("out_bps"));
					portStatus.put("Rx / Tx bps",
							String.format("%s / %s", parsed_result.get("in_bps"), parsed_result.get("out_bps")));
					portStatus.put("Rx / Tx %", String.format("%s / %s", parsed_result.get("rx_used_percent"),
							parsed_result.get("tx_used_percent")));
					portStatus.set("Mode", parsed_result.get("mode"));
					portStatus.set("Port", parsed_result.get("port"));
					portStatusList.add(portStatus);
				}
			}
		}
		result.put("switch", device_name);
		if (level == SCAN_LEVEL.PORT) {
			result.put("port", port);
		}
		result.put("status", portStatusList);
		result.put("errors", worker_data.get("errors"));
		return result;
	}

	private ObjectNode deviceScan(String device_name, SCAN_NAME scanName, Map<String, String> scanArgs)
			throws Exception {
		ObjectNode scanArgObj = null;
		if (MapUtils.isNotEmpty(scanArgs)) {
			scanArgObj = new ObjectNode(JsonNodeFactory.instance);
			for (Map.Entry<String, String> arg : scanArgs.entrySet()) {
				scanArgObj.put(arg.getKey(), arg.getValue());
			}
		}
		Integer scanResultId = requestDeviceScan(device_name, scanName, scanArgObj);
		LOG.INFO(this, scanName.getScanName() + " " + device_name + " id :" + scanResultId);
		try {
			Thread.sleep(1000);
		} catch (InterruptedException e) {
			;
		}

		Integer waitAndRetry = 10;
		ObjectNode scanResult = null;
		while (waitAndRetry > 0) {
			scanResult = getDeviceScanResult(scanResultId);
			if (scanResult != null && scanResult.has("is_complete") && scanResult.get("is_complete").asBoolean()) {
				break;
			}

			waitAndRetry--;
			if (waitAndRetry == 0) {
				throw new Exception("Timeout to get the device scan result with scan_result_ids: " + scanResultId);
			}

			try {
				Thread.sleep(2000);
			} catch (InterruptedException e) {
				break;
			}
		}
		return scanResult;
	}

	private ObjectNode getDeviceScanResult(Integer scanResultId) throws Exception {
		if (scanResultId == null || scanResultId <= 0) {
			throw new Exception("Invalid device result id: " + scanResultId);
		}

		String url = PBC_ENDPOINT + "/device/scan/result/data?id=" + scanResultId;

		final StringEntity strEntity = new StringEntity("", "UTF-8");
		strEntity.setContentType("application/json");
		try {
			NetworkResponse resp = NetworkUtil.performPBC(url, strEntity, NetworkUtil.OpType.GET,
					NetworkUtil.CHECK_TIMEOUT, true);

			if (resp == null) {
				throw new Exception("resp == null");
			} else if (resp.getStatusCode() != 200) {
				throw new Exception(JacksonUtil.toJSon(resp));
			}

			ObjectNode respJson = JacksonUtil.readValue(resp.getBody(), ObjectNode.class);
			if (respJson == null) {
				throw new Exception("Invalid resp: " + JacksonUtil.toJSon(resp));
			}

			ArrayNode data = (ArrayNode) respJson.get("data");

			// for some api, such as power reading, it returns only the
			// corresponding data
			if (data.size() == 1) {
				return (ObjectNode) data.get(0);
			}

			for (JsonNode item : data) {
				ObjectNode result = (ObjectNode) item;
				if (result.has("id") && result.get("id").asInt() == scanResultId) {
					return result;
				}
			}
			return null;
		} catch (Exception e) {
			throw new Exception(String.format("Failed to get scan device result by id[%s]: ", scanResultId), e);
		}
	}

	private Integer requestDeviceScan(String device_name, SCAN_NAME scan_name, ObjectNode scan_args) throws Exception {
		/*
		 * { "device_version": "17.2x75-d41.7 flex", "id": 156230, "device_id":
		 * 3649, "scan_name": "interface_filter", "scan_args": null,
		 * "device_type": "juniper_junos", "device_name": "rna03-ra024",
		 * "scan_result_ids": [ 173109 ], "created_on":
		 * "2018-09-07T09:56:52.055388" }
		 */
		String url = PBC_ENDPOINT + "/device/scan";

		ObjectNode requetBody = new ObjectNode(JsonNodeFactory.instance);
		requetBody.put("device_name", device_name);
		requetBody.put("scan_name", scan_name.getScanName());
		if (scan_args != null) {
			requetBody.put("scan_args", scan_args);
		}
		final StringEntity strEntity = new StringEntity(requetBody.toString(), "UTF-8");
		strEntity.setContentType("application/json");
		try {
			// https://pbc-api.net.ebay.com/api/v0.1/device/scan
			NetworkResponse resp = NetworkUtil.performPBC(url, strEntity, NetworkUtil.OpType.POST,
					NetworkUtil.CHECK_TIMEOUT, true);

			if (resp == null) {
				throw new Exception("resp == null");
			} else if (resp.getStatusCode() != 200) {
				throw new Exception(JacksonUtil.toJSon(resp));
			}

			ObjectNode respJson = JacksonUtil.readValue(resp.getBody(), ObjectNode.class);
			ArrayNode scan_result_ids = (ArrayNode) respJson.get("scan_result_ids");
			for (JsonNode item : scan_result_ids) {
				Integer scan_result_id = item.asInt();
				if (scan_result_id > 0) {
					return scan_result_id;
				}
			}
			throw new Exception("Invalid resp: " + JacksonUtil.toJSon(resp));
		} catch (Exception e) {
			throw new Exception(String.format("Failed to scan device by name[%s], type[%s]: ", device_name, scan_name),
					e);
		}
	}

	@Override
	public Boolean disablePort(String deviceName, String portId) throws Exception {
		ObjectNode resp = enableDisablePort(deviceName, portId, false);
		return resp.get("is_enabled").asBoolean() == false;
	}

	@Override
	public Boolean enablePort(String deviceName, String portId) throws Exception {
		ObjectNode resp = enableDisablePort(deviceName, portId, true);
		return resp.get("is_enabled").asBoolean() == true;
	}

	@Override
	public ObjectNode tafficPortBouncing(String portId) {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public ObjectNode lomPortBouncing(String portId) {
		// TODO Auto-generated method stub
		return null;
	}

	public ObjectNode enableDisablePort(String deviceName, String portId, Boolean operation) throws Exception {
		List<String> devices = PaasContext.getListProperty("networking.remediation.port.operation.devices.allowed");
		if (devices == null) {
			devices = new ArrayList<>();
		}
		if (devices.isEmpty()) {
			devices.add("lab1-lc201");
		}
		if (!devices.contains(deviceName)) {
			throw new Exception(String.format("Port operations on device %s is not allowed", deviceName));
		}

		ObjectNode deviceInfo = getDeviceInfo(deviceName);
		Integer deviceId = deviceInfo.get("id").asInt();
		ObjectNode interfaceInfo = getDeviceInterface(deviceId, portId);
		Integer deviceInterfaceId = interfaceInfo.get("id").asInt();
		String url = AXIOM_ENDPOINT + String.format("/device/%s/interface/%s", deviceId, deviceInterfaceId);
		String requestBody = String.format(
				"{\"device_id\":%s,\"interface_id\":%s,\"description\":null,\"is_enabled\":%s}", deviceId,
				deviceInterfaceId, operation);
		/*
		 * curl -X PUT \
		 * https://axiom-stage-api.net.ebay.com/api/v0.1/device/92/interface/
		 * 5648 \ -H 'content-type: application/json' \ -d
		 * '{"device_id":92,"interface_id":5651,"description":null,"is_enabled":
		 * false}'
		 */
		/*
		 * { "id": 5648, "is_imported": true, "vrf": null, "port": "et-0/0/12",
		 * "device_id": 92, "mtu": 9216, "media_type": "import", "modified_on":
		 * "2018-11-01T04:04:14", "is_logical": false, "is_allocated": true,
		 * "description": "test-LB-integration3", "created_on":
		 * "2018-10-09T15:32:00", "role": "host", "is_enabled": true, "speed":
		 * "40", "is_topology": false, "has_optic": true, "xact_ids": [
		 * "9c04a359-594c-42af-9e40-7376a0ce4b9f" ] }
		 */
		return updateAxiom(url, NetworkUtil.OpType.PUT, requestBody);
	}

	/*
	 * { "data": [ { "bgp_id": null, "is_allocated": true, "modified_on":
	 * "2018-10-09T15:15:26", "cluster_name": null, "type": "juniper",
	 * "is_imported": true, "deployment_id": 24, "version": null, "is_enabled":
	 * true, "created_on": "2018-10-09T15:15:26", "allocation_id": null, "id":
	 * 92, "name": "lab1-lc201", "product_id": null } ] }
	 */
	private ObjectNode getDeviceInfo(String deviceName) throws Exception {
		if (StringUtils.isBlank(deviceName)) {
			throw new Exception("Invalid device name: " + deviceName);
		}
		ObjectNode respJson = getFromAxiom(AXIOM_ENDPOINT + "/device?name=" + deviceName);
		ArrayNode data = (ArrayNode) respJson.get("data");
		if (data.size() == 0) {
			throw new Exception("No related data found: " + respJson.toString());
		}
		ObjectNode deviceInfo = (ObjectNode) data.get(0);
		if (!StringUtils.equalsIgnoreCase(deviceInfo.get("name").asText(), deviceName)) {
			throw new Exception("Invalid resp, device not matched: " + deviceInfo.toString());
		}
		return deviceInfo;
	}

	private ArrayNode getDeviceInterfaces(Integer deviceId) throws Exception {
		ObjectNode respJson = getFromAxiom(AXIOM_ENDPOINT + String.format("/device/%s/interface", deviceId));
		ArrayNode data = (ArrayNode) respJson.get("data");
		if (data.size() == 0) {
			throw new Exception("No related data found: " + respJson.toString());
		}
		return data;
	}

	private ObjectNode getDeviceInterface(Integer deviceId, String portId) throws Exception {
		ArrayNode data = getDeviceInterfaces(deviceId);
		ObjectNode target = null;
		for (JsonNode item : data) {
			ObjectNode interfaceInfo = (ObjectNode) item;
			if (StringUtils.equalsIgnoreCase(interfaceInfo.get("port").asText(), portId)) {
				target = interfaceInfo;
				break;
			}
		}
		if (target == null) {
			throw new Exception("No related interface found by: " + data.toString());
		}
		return target;
	}

	private ObjectNode getFromAxiom(String url) throws Exception {
		try {
			NetworkResponse resp = NetworkUtil.performAxiom(url, null, NetworkUtil.OpType.GET,
					NetworkUtil.CHECK_TIMEOUT, true);

			if (resp == null) {
				throw new Exception("resp == null");
			} else if (resp.getStatusCode() != 200) {
				throw new Exception(JacksonUtil.toJSon(resp));
			}

			ObjectNode respJson = JacksonUtil.readValue(resp.getBody(), ObjectNode.class);
			if (respJson == null) {
				throw new Exception("Invalid resp: " + JacksonUtil.toJSon(resp));
			}

			return respJson;
		} catch (Exception e) {
			throw new Exception(String.format("Failed to get device info by url[%s]: ", url), e);
		}
	}

	private ObjectNode updateAxiom(String url, OpType op, String requestBody) throws Exception {
		return updateAxiom(url, op, requestBody, NetworkUtil.AXIOM_UPDATE_TIMEOUT_MILLI_SECONDS);
	}

	private ObjectNode updateAxiom(String url, OpType op, String requestBody, Integer timeout) throws Exception {
		final StringEntity strEntity = new StringEntity(StringUtils.defaultString(requestBody), "UTF-8");
		strEntity.setContentType("application/json");
		try {
			NetworkResponse resp = NetworkUtil.performAxiom(url, strEntity, op, timeout, true);
			if (resp == null) {
				throw new Exception("resp == null");
			} else if (resp.getStatusCode() != 200) {
				throw new Exception(JacksonUtil.toJSon(resp));
			}
			return JacksonUtil.readValue(resp.getBody(), ObjectNode.class);
		} catch (Exception e) {
			throw new Exception(String.format("Failed to update axiom by url[%s], typope[%s], body[%s]: ", url,
					op.toString(), requestBody), e);
		}
	}
}
