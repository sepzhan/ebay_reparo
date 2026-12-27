package com.ebay.cloud.reparo.network;

import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Networking Remediation Service Interface
 * 
 * @author xingczhang
 *
 */
public interface NetworkingRemediationService {
	ObjectNode getConnectedDeviceAndPort(String target) throws Exception;

	ObjectNode getPortStatus(String target) throws Exception;

	Boolean disablePort(String deviceName, String portId) throws Exception;

	Boolean enablePort(String deviceName, String portId) throws Exception;

	ObjectNode tafficPortBouncing(String portId);

	ObjectNode lomPortBouncing(String portId);

	ObjectNode getPortStatusBySwitch(String switchName) throws Exception;

	ObjectNode scanSwitchPower(String switchName) throws Exception;
	
	ObjectNode getVlans(String target) throws Exception;
}
