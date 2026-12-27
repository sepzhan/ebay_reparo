package com.ebay.cloud.reparo.diagnostics;

import java.util.List;

import org.apache.commons.lang3.StringUtils;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.net.NoSManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.util.LOG;


public class CMSRuleValidation {

	private final Entity m_rack;
	private final Entity m_asset;

	public CMSRuleValidation(Entity m_rack, Entity asset) {
		this.m_rack = m_rack;
		this.m_asset = asset;
	}

	public FaultReport.STATUS status(FaultReport report) {

		boolean fault = false;
		try{
			if (m_asset.contains("monitored_interfaces")) {
				JSONArray monitoredInterfaces = null;
				String intfString  = m_asset.get("monitored_interfaces");
				if (StringUtils.isNotBlank(intfString)){
					monitoredInterfaces = JSONArray.fromObject(intfString);
				}
				if (monitoredInterfaces!=null && monitoredInterfaces.size() >= 0) {
					String ethMac = null;
					String lomMac = null;
					for (int i=0; i < monitoredInterfaces.size(); i++) {
						JSONObject assetinterface = monitoredInterfaces.getJSONObject(i);

						if (assetinterface.containsKey(StateConstants.MAC)) {
							lomMac = assetinterface.getString(StateConstants.MAC);
						} else if (assetinterface.containsKey(StateConstants.ETHMAC)) {
							ethMac = assetinterface.getString(StateConstants.ETHMAC);
						}
					}
					String port = NoSManager.getInstance().getPort(lomMac);
					if (port != null){
						List<Entity> ports = StateServer.getInstance().getPort(port, SOURCE.DEFAULT);
						if (ports == null || ports.size() ==0){
							fault = true;
							report.addFault(FaultReport.FAULT.CMS, "CMS", "No port identified in CMS for resource id: "+port, 
									"No port identified in CMS for resource id: "+port);
							LOG.INFO(this,"No port identified in CMS for port id: "+port + " for lom interface: "+lomMac);
							return FaultReport.STATUS.DOWN;
						}
						else if (ports.size() > 1) {
							fault = true;
							report.addFault(FaultReport.FAULT.CMS, "CMS", "Duplicate ports identified with  same resource id: "+port, 
									"Duplicate ports identified with  same resource id: "+port);
							LOG.INFO(this,"Duplicate ports identified with same resource id: " + port + " for lom interface: "+lomMac);
							return FaultReport.STATUS.DOWN;
						}
					}
					port = NoSManager.getInstance().getPort(ethMac);
					if (port != null) {
						List<Entity> ports = StateServer.getInstance().getPort(port, SOURCE.DEFAULT);
						if (ports == null || ports.size() ==0){
							fault = true;
							report.addFault(FaultReport.FAULT.CMS, "CMS", "No port identified in CMS for resource id: "+port, 
									"No port identified in CMS for resource id: "+port);
							LOG.INFO(this,"No port identified in CMS for port id: "+port + " for lom interface: "+lomMac);
							return FaultReport.STATUS.DOWN;
						}
						else if (ports.size() > 1) {
							fault = true;
							report.addFault(FaultReport.FAULT.CMS, "CMS", "Duplicate ports identified with  same resource id: "+port, 
									"Duplicate ports identified with  same resource id: "+port);
							LOG.INFO(this,"Duplicate ports identified with same resource id: " + port + " for eth interface: "+ethMac);
							return FaultReport.STATUS.DOWN;
						}
					}
				}
			}


			if (m_asset.contains(StateConstants.FAULTDOMAIN)){
				String faultDomain = m_asset.get(StateConstants.FAULTDOMAIN);
				String rackLocation  = faultDomain.substring(0, faultDomain.length()-2);
				String rackId = Validator.getRack(rackLocation);
				if (!StringUtils.equalsIgnoreCase(rackId, m_rack.getName())){
					report.addFault(FaultReport.FAULT.STRATUSMODEL, "fault domain", "Assets have not been unbootstrapped properly. " +
							"Still has old fault domain", "Assets have not been unbootstrapped properly. " +
					"Still has old fault domain");
					LOG.INFO(this, "Assets have not been unbootstrapped properly. Still has old fault domain");
					return FaultReport.STATUS.DOWN;
				}
			}

			// If this is not rack owner stratusrack, verify no node servers in CMS
			if (!Validator.isStratusRack(m_rack.get(StateConstants.OWNER)) &&
					StringUtils.isBlank(m_asset.get(StateConstants.FAULTDOMAIN))) {
				EntityResult nresult = StateServer.getInstance().nodeServerLogicalOnAsset(m_asset.getName(), StateServer.SOURCE.DEFAULT);
				if (nresult.getTotalNum() > 0) {
					fault = true;
					report.addFault(FaultReport.FAULT.STRATUSMODEL,
							"node server", "A node server is assocaited with the asset in CMS.",
					"Asset cannot be onboarded to Stratus because a node server exists in CMS.");
				}
				// why none stratus rack can not have have nodelom ?
//				EntityResult nlresult = StateServer.getInstance().lomOnAsset(m_asset.getName(), StateServer.SOURCE.DEFAULT);
//				if (nlresult.getTotalNum() > 0) {
//					fault = true;
//					report.addFault(FaultReport.FAULT.STRATUSMODEL,
//							"model_failure", "A node lom is assocaited with the asset in CMS.",
//					"Asset cannot be onboarded to Stratus because a node lom already exists in CMS.");
//				}
			}
		} catch(Exception e){
			fault = false;
			LOG.INFO(this, "Failed validating against CMS rules");
			report.addFault(FaultReport.FAULT.CMS, "CMS", "Failed validating against CMS rules",
					"Failed validating against CMS rules");
		}
		

		if (fault) {
			return FaultReport.STATUS.DOWN;
		} else {
			return FaultReport.STATUS.OK;
		}
		
	}
}