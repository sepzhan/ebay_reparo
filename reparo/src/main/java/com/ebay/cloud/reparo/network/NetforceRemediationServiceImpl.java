package com.ebay.cloud.reparo.network;

import java.util.List;

import org.apache.commons.lang.StringUtils;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Port Bouncing Service Implementation via Netforce
 * 
 * @author xingczhang
 *
 */
public abstract class NetforceRemediationServiceImpl implements NetworkingRemediationService {
	public static final String NETFORCE_ENDPOINT = PaasContext.getProperty("netforce.endpoint",
			"https://10.135.200.103:9696/v2.0/netforce");

	@Override
	public ObjectNode getConnectedDeviceAndPort(String mac) {
		List<Entity> entities = StateServer.getInstance().getPortAndDeviceFromInterface(mac, SOURCE.DEFAULT);
		if ((entities != null && entities.size() == 1)) {
			LOG.DEBUG(this, JacksonUtil.toJSon(entities.get(0)));

			String portLabel = entities.get(0).get("label");
			String switchLabel = entities.get(0).get("switchLabel");
			String switchFqdn = entities.get(0).get("fqdn");

			ObjectNode res = new ObjectNode(JsonNodeFactory.instance);
			res.put("port", portLabel);
			res.put("device_name", switchLabel);
			res.put("switchFqdn", switchFqdn);
			return res;
		}
		return null;
	}

	@Override
	public ObjectNode getPortStatus(String mac) {
		ObjectNode connectedPortAndSwitch = getConnectedDeviceAndPort(mac);
		if (connectedPortAndSwitch == null) {
			LOG.ERROR(this, "Failed to get the connected port and switch info by interfaceId: " + mac);
			return null;
		}

		String portLabel = connectedPortAndSwitch.get("port").asText();
		String switchLabel = connectedPortAndSwitch.get("device_name").asText();
		String switchFqdn = connectedPortAndSwitch.get("fqdn").asText();

		ObjectNode switchInfo = getSwitchInfo(switchFqdn);
		if (switchInfo == null) {
			switchInfo = getSwitchInfo(switchLabel);
		}

		if (switchInfo != null) {
			String switchId = switchInfo.get("id").asText();
			ArrayNode ports = getSwitchPortsInfo(switchId);
			if (ports != null) {
				for (JsonNode item : ports) {
					ObjectNode portInfo = (ObjectNode) item;
					String description = portInfo.get("description").asText();
					if (StringUtils.equalsIgnoreCase(description, portLabel)) {
						return portInfo;
					}
				}
			}
		}
		return null;
	}

	private ObjectNode getSwitchInfo(String switchName) {
		String url = String.format(NETFORCE_ENDPOINT + "/devices.json?name=%s", switchName);

		final String authToken = AuthManager.getInstance().getAuthToken();
		final StringEntity strEntity = new StringEntity("", "UTF-8");
		strEntity.setContentType("application/json");
		try {
			String resp = NetworkUtil.perform(url, strEntity, NetworkUtil.OpType.GET, null, null, null, authToken, null,
					NetworkUtil.CHECK_TIMEOUT, true);
			ObjectNode respJson = JacksonUtil.readValue(resp, ObjectNode.class);
			ArrayNode devices = (ArrayNode) respJson.get("devices");
			if (devices.size() == 1) {
				return (ObjectNode) devices.get(0);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to get the connected switch info by name[%s]: " + switchName);
		}
		return null;
	}

	private ArrayNode getSwitchPortsInfo(String deviceId) {
		String url = String.format(NETFORCE_ENDPOINT + "/ports.json?device_id=%s", deviceId);

		final String authToken = AuthManager.getInstance().getAuthToken();
		final StringEntity strEntity = new StringEntity("", "UTF-8");
		strEntity.setContentType("application/json");
		try {
			String resp = NetworkUtil.perform(url, strEntity, NetworkUtil.OpType.GET, null, null, null, authToken, null,
					NetworkUtil.CHECK_TIMEOUT, true);
			ObjectNode respJson = JacksonUtil.readValue(resp, ObjectNode.class);
			return (ArrayNode) respJson.get("ports");
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to get the connected ports by device_id[%s]: " + deviceId);
		}
		return null;
	}

	private ObjectNode getSwitchPortInfo(String portId) {
		String url = String.format(NETFORCE_ENDPOINT + "/ports.json?id=%s", portId);

		final String authToken = AuthManager.getInstance().getAuthToken();
		final StringEntity strEntity = new StringEntity("", "UTF-8");
		strEntity.setContentType("application/json");
		try {
			String resp = NetworkUtil.perform(url, strEntity, NetworkUtil.OpType.GET, null, null, null, authToken, null,
					NetworkUtil.CHECK_TIMEOUT, true);
			ObjectNode respJson = JacksonUtil.readValue(resp, ObjectNode.class);
			return (ObjectNode) ((ArrayNode) respJson.get("ports")).get(0);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to get the connected port by port_id[%s]: " + portId);
		}
		return null;
	}

	@Override
	public Boolean disablePort(String deviceName, String portId) {
		ObjectNode switchPortInfo = getSwitchPortInfo(portId);
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public Boolean enablePort(String deviceName, String portId) {
		// TODO Auto-generated method stub
		return null;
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

	@Override
	public ObjectNode getPortStatusBySwitch(String switchName) throws Exception {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public ObjectNode scanSwitchPower(String switchName) throws Exception {
		return null;
	}

}
