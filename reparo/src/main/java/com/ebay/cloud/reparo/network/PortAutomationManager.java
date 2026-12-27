package com.ebay.cloud.reparo.network;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Port Automation Manager
 * 
 * @author xingczhang
 *
 */
public class PortAutomationManager {
	private boolean initialized = false;
	private NetworkingRemediationService networkingRemediationService;

	private PortAutomationManager() {
		try {
			initialize();
		} catch (Exception e) {
			LOG.ERROR(this, e, "Initalize Port Bouncing Manager Failue.");
		}
	}

	private static class Instance {
		private static final PortAutomationManager INSTANCE = new PortAutomationManager();
	}

	public static PortAutomationManager instance() {
		return Instance.INSTANCE;
	}

	public synchronized boolean initialize() throws Exception {
		if (!initialized) {
			try {
				if (useNetforce()) {
					// networkingRemediationService = new NetforceRemediationServiceImpl();
					throw new Exception("Not implemented");
				} else {
					networkingRemediationService = new NetworkingRemediationServiceImpl();
				}
				initialized = true;
			} catch (Exception e) {
				throw e;
			}
		}
		return initialized;
	}

	private Boolean useNetforce() {
		return PaasContext.getBooleanProperty("network.port.bouncing.facility.netforce.enabled", false);
	}

	public ObjectNode getConnectedSwitch(String ethMac) throws Exception {
		return networkingRemediationService.getConnectedDeviceAndPort(ethMac);
	}

	public ObjectNode getPortStatus(String ethMac) throws Exception {
		return networkingRemediationService.getPortStatus(ethMac);
	}

	public ObjectNode getPortStatusBySwitch(String switchName) throws Exception {
		return networkingRemediationService.getPortStatusBySwitch(switchName);
	}
	
	public ObjectNode getVlans(String target) throws Exception{
		return networkingRemediationService.getVlans(target);
	}

	public Map<String, Map<String, String>> getRackPortStatus(String rackId) throws Exception {
		EntityResult nodeServerPorts = StateServer.getInstance().nodeServerPorts(rackId, StateServer.SOURCE.DEFAULT);

		Map<String, Map<String, String>> assetServerNetworkInfo = new HashMap<>();
		HashSet<String> switchNames = new HashSet<>();
		for (Entity e : nodeServerPorts.getResult()) {
			Map<String, String> networkInfo = new HashMap<>();
			assetServerNetworkInfo.put(e.getName(), networkInfo);

			if (e.contains(StateConstants.NETWORK_PORT_LABEL)) {
				String portLabel = e.get(StateConstants.NETWORK_PORT_LABEL);
				String switchName = StringUtils.split(portLabel, ":", 2)[0];
				String portId = transformPort(portLabel);
				networkInfo.put("switchName", switchName);
				networkInfo.put("portId", portId);
				if (StringUtils.isNotBlank(switchName)) {
					switchNames.add(switchName);
				}
			}
		}

		Map<String, ObjectNode> portStatusInfos = new HashMap<>();
		for (String switchName : switchNames) {
			ObjectNode portStatus = PortAutomationManager.instance().getPortStatusBySwitch(switchName);
			portStatusInfos.put(switchName, portStatus);
		}

		Pattern portPattern = Pattern.compile("^[A-Za-z]+");
		for (String assetName : assetServerNetworkInfo.keySet()) {
			String switchName = assetServerNetworkInfo.get(assetName).get("switchName");
			String portId = assetServerNetworkInfo.get(assetName).get("portId");
			ArrayNode portStatusArr = (ArrayNode) ((ArrayNode) portStatusInfos.get(switchName).get("data")).get(0)
					.get("status");
			for (JsonNode item : portStatusArr) {
				ObjectNode portStatus = (ObjectNode) item;
				String targetPortId = portId;

				Matcher matcher = portPattern.matcher(portStatus.get("Port").asText());
				if (matcher.find()) {
					targetPortId = matcher.group(0) + portId;
				}
				if (StringUtils.equals(portStatus.get("Port").asText(), targetPortId)) {
					assetServerNetworkInfo.get(assetName).put("AdminStatus",
							portStatus.get("AdminStatus") != null ? portStatus.get("AdminStatus").asText() : "");
					assetServerNetworkInfo.get(assetName).put("LinkStatus",
							portStatus.get("LinkStatus") != null ? portStatus.get("LinkStatus").asText() : "");
					assetServerNetworkInfo.get(assetName).put("details", JacksonUtil.toJSon(portStatus));
					break;
				}
			}
		}
		return assetServerNetworkInfo;
	}

	private static String transformPort(String srcPort) {
		srcPort = StringUtils.split(srcPort, ":", 2)[1];
		srcPort = srcPort.replaceAll("(0)\\1+", "$1").replaceAll("(0)?([1-9])", "$2").replace(":0/", ":");
		if (StringUtils.endsWith(srcPort, "/0")) {
			srcPort = StringUtils.substringBeforeLast(srcPort, "/0");// + ".0";
		}
		return srcPort;
	}

	public Boolean disablePort(String deviceName, String portId) throws Exception {
		try {
			return networkingRemediationService.disablePort(deviceName, portId);
		} catch (Exception e) {
			LOG.ERROR(this, e, String.format("Failed to disable port[%s:%s]: %s", deviceName, portId, e.getMessage()));
			throw e;
		}
	}

	public Boolean enablePort(String deviceName, String portId) throws Exception {
		try {
			return networkingRemediationService.enablePort(deviceName, portId);
		} catch (Exception e) {
			LOG.ERROR(this, e, String.format("Failed to enable port[%s:%s]: %s", deviceName, portId, e.getMessage()));
			throw e;
		}
	}
}
