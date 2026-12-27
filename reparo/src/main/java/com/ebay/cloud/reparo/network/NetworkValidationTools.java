package com.ebay.cloud.reparo.network;

import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.net.util.SubnetUtils;
import org.apache.commons.net.util.SubnetUtils.SubnetInfo;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.FaultReport.FAULT;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.util.LOG;

public class NetworkValidationTools {

	private final String m_rackid;
	private final String m_nodeServerip;
	private final String m_ethmac;

	
	public NetworkValidationTools(final String rackid, final Entity assetid, final Entity server) {
		m_rackid = rackid;
		m_ethmac = assetid.get(StateConstants.ETHMAC);
		m_nodeServerip = server.getName();
		
	}
	
	public String getNodeServerip(String assetid) {
		if (assetid == null) {
			return null;
		}
		String nsip = null;
		try {
			nsip = StateServer.getInstance().getNodeServer(assetid, SOURCE.DEFAULT);
		} catch (Exception e) {
			LOG.ERROR(this, "Failure retriving node server ip for asset: "+assetid);
		}
		return nsip;
	}
	
	public FaultReport.STATUS validateNodeServerandSubnet(FaultReport report) {
		
		Entity vlan = StateServer.getInstance().getvLanFromInterface(m_ethmac, 
            SOURCE.DEFAULT);
		if (vlan == null) {
		    report.addFault(FAULT.NETWORKCONFIG, "vlan_status",
			    "No Vlan found on the interface",
                "No VLAN associated with ethmac: " + m_ethmac);
		    LOG.ERROR(this, "No VLAN associated with ethmac: " + m_ethmac);
			return FaultReport.STATUS.DOWN;
		}
		
		List<Entity> subnetList = StateServer.getInstance().getAllSubnetsfromVlan(vlan.getName(), SOURCE.DEFAULT);
		
		
		
		if (subnetList == null || subnetList.size()==0) {
		    report.addFault(FAULT.NETWORKCONFIG, "subnet_status",
			    "No subnet found on the interface",
			    "No subnet found on the interface: " + vlan.getName());
		    LOG.ERROR(this, "No subnet found on the interface: " + vlan.getName());
			return FaultReport.STATUS.DOWN;
		}
		String mismatchNames = "[";
		for(Entity subnet : subnetList) {
			if (subnet != null && subnet.getName() != null) {
				SubnetUtils su = new SubnetUtils(subnet.getName());
				SubnetInfo suInfo = su.getInfo();
				if (suInfo != null && suInfo.isInRange(m_nodeServerip)) {
					report.addStatus("nodeserver_status", "Node Server IP: "+m_nodeServerip+" and Subnet: "+subnet.getName()+" match");
					return FaultReport.STATUS.OK;
				}else {
					mismatchNames+=(subnet.getName()+",");
				}
			}
		}
		if(StringUtils.endsWith(mismatchNames,",")) {
			mismatchNames=(mismatchNames.substring(0,mismatchNames.length()-1)+"]");
		}
		
		report.addFault(FAULT.NETWORKCONFIG, "nodeserver_status",
            "Subnet nodeserver mismatch " + m_nodeServerip + " / " + mismatchNames,
            "Node Server IP: " + m_nodeServerip + 
            " does not belong to the ethmac subnets: "+mismatchNames);
		LOG.ERROR(this, "Node Server IP: " + m_nodeServerip + " does not belong to the ethmac subnet: "+mismatchNames);
		return FaultReport.STATUS.DOWN;
	}
}
