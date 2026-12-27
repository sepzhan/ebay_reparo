package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;
import org.jclouds.openstack.neutron.v2.domain.Network;
import org.jclouds.openstack.neutron.v2.domain.Subnet;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.ironic.IronMan;
import com.ebay.cloud.reparo.ironic.NsxClient;
import com.ebay.cloud.reparo.ironic.RasClient;
import com.ebay.cloud.reparo.ironic.RasClient.IpBlock;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

public class ReserveIpBlocksTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.reserveIpBlocks",
			"Reserve IP block from RAS");

	public static Entity describe() {
		return DescribeUtils.describeStage(ReserveIpBlocksTask.class.getSimpleName(), Entity.RAS_SERVICE,
				"Reserve IP block from RAS");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		final JSONObject jsonResult = ctx.getJsonResult();
		final JSONObject jsonInput = ctx.getJsonInput();
		String rackid = null, assetid = null;
		if(JobConstants.TYPE_ASSET.equals(jsonInput.get(JobConstants.TYPE))) {
			//asset
			assetid = jsonInput.getString(JobConstants.ID);
			rackid = StateServer.getInstance().rackOnAsset(assetid);
		} else {
			//rack
			rackid = jsonInput.getString(JobConstants.ID);
		}

		String az = jsonInput.getString(StateConstants.C3_AVAILABILITY_ZONE);
		jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_PREPARE_NETWORK);
		jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);

		rt.start();
		List<String> subnets = Arrays.asList(StringUtils.split(jsonInput.getString(StateConstants.SUBNETS), ','));
		if (subnets == null) {
			String cause = "Subnets not found for rack " + rackid;
			LOG.ERROR(this, cause);
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.RAS.toString());
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.ERROR, null, cause);
			return false;
		}
		String vpc = jsonInput.optString(JobConstants.VPC);
		if(StringUtils.isBlank(vpc)) {
			vpc = "mpt-prod";
		}
		try {
			String tenantId = IronMan.getInstance().getVpcAdminTenant(vpc);
			//subnetUuidMapping: cidr => neutron netwk uuid
			Map<String, String> subnetUuidMapping = new HashMap<String, String>();
			if(JobConstants.TYPE_ASSET.equals(jsonInput.get(JobConstants.TYPE))) {
			//fail the job if subnet not found in neutron,
			//cause we don't know how to reserve ip for single asset
			for(String subnetCidr : subnets) {
				Subnet subnet = IronMan.getInstance().getSubnet(az, subnetCidr, tenantId);
				if(subnet == null) {
					String cause = "Subnets not created in neutron: " + subnetCidr;
					LOG.ERROR(this, cause);
					jsonResult.put(JobConstants.REASON, FaultReport.FAULT.C3ERROR.toString());
					ctx.setResult(jsonResult);
					ctx.changeJobData(JobStatusEnum.ERROR, null, cause);
					return false;
				}
				subnetUuidMapping.put(subnetCidr, subnet.getNetworkId());
			}
			jsonResult.put(StateConstants.SUBNET_NEUTRON_MAPPING, subnetUuidMapping);
			ctx.setResult(jsonResult);
			return true;
			}
			Map<String, Integer> assetCounts = this.validateAssetsBySubnet(subnets);
			for (String subnetCidr : subnets) {
				//look up subnet in neutron, if subnet & ip block exist,
				//save network uuid and continue
				Subnet subnet = IronMan.getInstance().getSubnet(az, subnetCidr, tenantId);
				if(subnet != null
						&& subnet.getAllocationPools() != null
						&& subnet.getAllocationPools().size() == assetCounts.size()) {
					subnetUuidMapping.put(subnetCidr, subnet.getNetworkId());
					continue;
				}
				//reserve IP block from RAS, create transport zone and neutron net/subnet
				String netUuid = this.reserveIpBlocks(az, tenantId, vpc, subnetCidr, assetCounts.get(subnetCidr));
				//save subnet -> network uuid map
				subnetUuidMapping.put(subnetCidr, netUuid);
			}
			jsonResult.put(StateConstants.SUBNET_NEUTRON_MAPPING, subnetUuidMapping);
			ctx.setResult(jsonResult);
			return true;
		} catch (Exception x) {
			boolean keystoneDisabled = PaasContext.getBooleanProperty("auth.keystone.disabled", false);
			String msg = keystoneDisabled
					? "Unable to prepare C3 network: " + x.getMessage()
					: "Exception occured while reserving IP block: " + x.getMessage();
			LOG.ERROR(this, x, msg);
			jsonResult.put(JobConstants.REASON, keystoneDisabled
					? FaultReport.FAULT.C3ERROR.toString()
					: FaultReport.FAULT.RAS.toString());
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.ERROR, x, msg);
			return false;
		} finally {
			rt.stop();
		}
	}

	private Map<String, Integer> validateAssetsBySubnet(List<String> subnets) throws Exception {
		Map<String, Integer> assetCounts = new HashMap<String, Integer>();
		for (String subnet : subnets) {
			int count = StateServer.getInstance().countAssetsBySubnet(subnet, StateServer.SOURCE.DEFAULT);
			if (count == 0) {
				throw new Exception("No assets found for subnet " + subnet);
			}
			assetCounts.put(subnet, count);
		}
		return assetCounts;
	}

	/**
	 * reserve ip block from ras, create transport zone in nsx, create network/subnet in neutron
	 * roll back ras reservation if nsx or neutron fails
	 * do not rollback nsx changes even neutron fails
	 * @param az
	 * @param tenantId
	 * @param subnetCidr
	 * @param total
	 * @return
	 * @throws Exception
	 */
	private String reserveIpBlocks(String az, String tenantId, String vpc, String subnetCidr, int total) throws Exception {
		String dnsServers = PaasContext.getProperty("dns." + az);
		if(StringUtils.isBlank(dnsServers)) {
			throw new IllegalArgumentException("DNS servers not configured for " + az);
		}
		String gateway = StateServer.getInstance().gatewayOfSubnet(subnetCidr, StateServer.SOURCE.DEFAULT);
		if(StringUtils.isBlank(gateway)) {
			throw new IllegalArgumentException("Gateway not found for " + subnetCidr);
		}
		RasClient ras = RasClient.newInstance(
				PaasContext.getProperty("ras.rest.uri"),
				PaasContext.getProperty("ras.auth.username"),
				PaasContext.getProperty("ras.auth.password"));
		//reserve IP block from RAS
		IpBlock ipBlock = ras.reserveIpBlocks(subnetCidr, total);
		if(ipBlock == null) {
			throw new Exception("Failed reserving IPs from RAS");
		}
		LOG.INFO(this, "IP block reserved from RAS, reservation " + ipBlock.getReservationId());
		//create transport zone
		NsxClient nsx = NsxClient.newInstance(az);
		String transportZone = null;
		try {
			transportZone = nsx.getTransportZone(vpc, subnetCidr);
			if(transportZone == null || transportZone.length() == 0) {
				transportZone = nsx.createTransportZone(vpc, subnetCidr);
				LOG.INFO(this, "Transport zone created: " + transportZone);
			} else {
				LOG.INFO(this, "Transport zone found: " + transportZone);
			}
		} catch (Exception x) {
			LOG.ERROR(this, x, "Failed creating transport zone for " + subnetCidr);
			//roll back ras reservations
			StateServer.getInstance().deleteNetworkAddres(ipBlock.getIps(), StateServer.SOURCE.DEFAULT);
			throw x;
		}
		
		//create networks
		Network net = null;
		try {
			net = IronMan.getInstance().createSubnet(az, tenantId, transportZone,
					subnetCidr, gateway, StringUtils.split(dnsServers, ','), ipBlock, vpc);
		} catch (Exception x) {
			//roll back ras reservations
			StateServer.getInstance().deleteNetworkAddres(ipBlock.getIps(), StateServer.SOURCE.DEFAULT);
			throw x;
		}
		//transfer NetworkAddress ownership to DL-eBay-C3-Dev
		try {
			StateServer.getInstance().transferNetworkAddressOwnership(ipBlock.getIps(),
					PaasContext.getProperty("netwk.address.owner"), StateServer.SOURCE.DEFAULT);
		} catch (Exception x) {
			LOG.WARN(this, x, "Failed to transfer ownership, ignore");
		}
		return net.getId();
	}
}
