package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;
import org.apache.commons.net.util.SubnetUtils;
import org.apache.commons.net.util.SubnetUtils.SubnetInfo;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.net.NetDBLookupException;
import com.ebay.cloud.reparo.net.NoSManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class NetworkControllerPortSyncTask {
	
	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.NetworkControllerPortSyncTask",
		"update/restore relationship from network controller to networkport");

	public static Entity describe() {
		return DescribeUtils.describeStage("NetworkControllerPortSyncTask",
			Entity.NETDB_SERVICE,
			"update/restore relationship from network controller to networkport");
	}

	public boolean execute(JobContext ctx) throws Exception {
		final JSONObject jsonResult = ctx.getJsonResult();
		final JSONObject jsonInput = ctx.getJsonInput();
		final String user = ctx.getJobStateData().getOwner();
		final String target = jsonInput.getString(JobConstants.TARGETS);
		RollingTimer rt = Task.copy();
		try {
			rt.start();
			if(Validator.isRack(target)){
				boolean mock = true;
				EntityResult assets = StateServer.getInstance().assets(target, true, SOURCE.CMS);
				List<String> restoreNetworkAssets = new ArrayList<>();
				Map<String, Map<String,String>> restoreResult = new HashMap<>();
				if(null != assets && assets.getTotalNum() != 0){
					for(Entity asset : assets.getResult()){
						String assetId = asset.getName();
						EntityResult networkControllers = StateServer.getInstance().getNetworkControllerOfAsset(assetId);
						if(null != networkControllers && networkControllers.getTotalNum() > 0){
							LOG.INFO(this, "num of loaded network controller for asset "+assetId+" : "+ networkControllers.getTotalNum());
							EntityResult networkPorts = StateServer.getInstance().getNetworkPortsofAsset(assetId);
							if(null == networkPorts || networkPorts.getTotalNum() == 0){
								restoreNetworkAssets.add(assetId);
								EntityResult nsEntityResult = StateServer.getInstance().nodeServerLogicalOnAsset(assetId, SOURCE.DEFAULT);
								String ns = nsEntityResult.getTotalNum() == 1 ? nsEntityResult.getFirst().getName() :  null;
								restoreAssetNetworkRelationship(assetId,networkControllers.getResult(),ns,restoreResult,user);
								if(mock){
									break;
								}
							}
						}
					}
					ctx.changeJobData(JobStatusEnum.EXECUTING, "link controller to port result "+restoreResult);
				}
			}
			
		} catch (Exception e) {
			ctx.changeJobData(JobStatusEnum.EXECUTING, e, "NetworkControllerPortSyncTask failure");
			return true;
		} finally {
			ctx.setResult(jsonResult);
			rt.stop();
		}
		return true;
	}
	
	public void restoreAssetNetworkRelationship(String assetid, List<Entity> networkControllers, String nodeServer,
			Map<String, Map<String, String>> restoreResult, String user) {

		if (null == networkControllers || networkControllers.isEmpty()) {
			return;
		}
		NoSManager netdb = NoSManager.getInstance();
		Map<String, String> assetRestoreResult = new HashMap<>();
		for (Entity entity : networkControllers) {
			String macAddress = entity.getName();
			String ifIndex = entity.get(StateConstants.NETWORK_CONTROLLER_IFINDEX);
			String ifLink = entity.get(StateConstants.NETWORK_CONTROLLER_IFLINK);
			LOG.INFO(this, "mac :"+macAddress+" [ifIndex :"+ifIndex+",ifLink :"+ifLink+"], with nodeServer :"+nodeServer);
			try {
				if (!StringUtils.equalsIgnoreCase(ifLink, "false")) {
					String port = netdb.getPort(macAddress);
					List<String> vlans = netdb.getAllVlanByPort(port);
					String vlan = null;
					if (vlans != null && vlans.size() == 1) {
						vlan = vlans.get(0);
					} else if (vlans != null && vlans.size() > 1) {
						if (ifIndex != null && "1".equalsIgnoreCase(ifIndex) && nodeServer != null) {
							boolean isMatch = false;
							mainLoop: for (int j = 0; j < vlans.size(); j++) {
								vlan = vlans.get(j);
								List<Entity> subnets = StateServer.getInstance().getProvisionableSubnetsfromVlan(vlan,
										SOURCE.DEFAULT);
								if (subnets != null && !subnets.isEmpty()) {
									for (Entity subnet : subnets) {
										if (nodeServer != null && subnet != null && subnet.getName() != null) {
											SubnetUtils su = new SubnetUtils(subnet.getName());
											SubnetInfo suInfo = su.getInfo();
											if (suInfo != null && !suInfo.isInRange(nodeServer)) {
												continue;
											} else {
												isMatch = true;
												break mainLoop;
											}
										}
									}
								}
							}
							if (!isMatch) {
								vlan = null;
							}
						} else {
							vlan = null;
						}
					} else {
						vlan = null;
					}
					vlan = vlan == null ? netdb.getVlan(macAddress) : vlan;
					if (ifIndex != null && "1".equalsIgnoreCase(ifIndex) && nodeServer != null) {
						List<Entity> subnets = StateServer.getInstance().getProvisionableSubnetsfromVlan(vlan,
								SOURCE.DEFAULT);
						if (subnets != null && !subnets.isEmpty()) {
							boolean isMatch = false;
							StringBuilder sb = new StringBuilder();
							for (Entity subnet : subnets) {
								if (nodeServer != null && subnet != null && subnet.getName() != null) {
									SubnetUtils su = new SubnetUtils(subnet.getName());
									SubnetInfo suInfo = su.getInfo();
									if (suInfo != null && !suInfo.isInRange(nodeServer)) {
										sb.append(subnet.getName() + " | ");
										continue;
									} else {
										isMatch = true;
										break;
									}
								}
							}
							if (!isMatch) {
								String previousDevice = netdb.getPreviousSwitch(macAddress);
								throw new NetDBLookupException(
										macAddress + " subnets: " + sb.toString() + " and node server " + nodeServer + " do not match. "
												+ "Ethmac is possibly plugged into a different switch than it was originally connected. "
												+ "Original switch: " + previousDevice
												+ ". File a build services ticket to investigate.");
								
							}
						}

					}
					boolean restored = false;
					if (!StringUtils.isEmpty(port) && !StringUtils.isEmpty(vlan)) {
						LOG.INFO(this, "[ mac :"+macAddress+", port :"+port+",vlan :"+vlan+" ]");
						restored = CMSUpdate.connectPortToNetworkController(port, macAddress, assetid, user);
						List<Entity> vlanFromPort = StateServer.getInstance().getAllVlans(port, SOURCE.DEFAULT);
						if (vlanFromPort == null || vlanFromPort.size() == 0) {
							restored = restored && StateUpdate.createPortToVlanRelationship(port, vlan, user);
						}
					} 
					String mString = StringUtils.isNotBlank(port)?port:String.format("not found port for mac %s in netdb", macAddress);
					assetRestoreResult.put(macAddress, restored ? "linked to port "+port: "failure link to port " + mString);
				}

			} catch (Exception e) {
				LOG.ERROR(this, e.getMessage());
				assetRestoreResult.put(macAddress, e.getMessage());
			}
		}
		if(!assetRestoreResult.isEmpty() && null != restoreResult){
			restoreResult.put(assetid, assetRestoreResult);
		}
	}
}