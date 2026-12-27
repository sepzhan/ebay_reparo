package com.ebay.cloud.reparo.diagnostics;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport.FAULT;
import com.ebay.cloud.reparo.ipmi.IPMIManager;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.net.RackNetValidator;
import com.ebay.cloud.reparo.net.RackNetValidator.RackNetResult;
import com.ebay.cloud.reparo.network.NetworkManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;

/**
 * RackReport to capture diagnostic inspection
 */
public class RackReport {
	private static final IPMIManager s_ipmiManager = IPMIManager.getInstance();

	private final Entity m_rack;
	private final List<Entity> m_assets;
	private boolean m_isInteractive = false;
	private boolean m_ignoreNetworkValidation = false;
	private final String m_user;
	private String m_sku;

	public RackReport(Entity rack, List<Entity> assets, boolean isInteractive, String user, boolean ignoreNetworkValidation) {
		m_rack = rack;
		m_assets = assets;
		m_isInteractive = isInteractive;
		m_user = user;
		m_sku = "";
		m_ignoreNetworkValidation = ignoreNetworkValidation;
	}
	
	public RackReport(Entity rack, List<Entity> assets, boolean isInteractive, String user) {
		m_rack = rack;
		m_assets = assets;
		m_isInteractive = isInteractive;
		m_user = user;
		m_sku = "";
		m_ignoreNetworkValidation = false;
	}

	public void run() {
		if (m_assets == null || m_assets.size() == 0) {
			return;
		}

		int numThreads = PaasContext.getIntProperty("rack.diagnostics.numThreads", 25);
		ExecutorService executor = PaasContext.newFixedThreadPool(numThreads, 600000);
		try {

			try{
				runRackLevelDiagnostics();
				/*Entity rackDiagnostics = m_rack.getSingleChild("RackLevelDiagnostics");
				if (rackDiagnostics != null) {
				    if (rackDiagnostics.get(FaultReport.FAULT.NETWORKCONFIG.name()) != null) {
				        String rackFaults = rackDiagnostics.get(FaultReport.FAULT.NETWORKCONFIG.name());
		                if (StringUtils.containsIgnoreCase(rackFaults, RackNetValidator.NW_CONFIG_ERROR.MISSING_RACK_PROFILE_PROPS.toString())) {
		                    return;
		                } else {
		                    return; 
		                }
				    } 			
				}*/
			} catch(Exception e){
				LOG.ERROR(this,e, "Failed performing rack level diagnostics");
			}
			
			/*
			 * Asset level diagnostics 
			 */
			for (Entity asset : m_assets) {
				Runnable worker = new RackReport.BuildFaultReport(m_rack,asset);
				executor.execute(worker);
			}
			
			executor.shutdown();
			try {
				executor.awaitTermination(900, TimeUnit.SECONDS);
			} catch (Exception ie) {
				LOG.DEBUG(this, "Error occured while running rack report");
			}
			//write to activity feed
			writeActivityFeed();
		} finally {
			executor.shutdownNow();
		}
	}
	/*
	 * Added for any rack level diagnostics. 
	 * Currently doing network validation - switches/ports/vlans/subnets
	 * Can be enhanced to list jobs/operations that brought rack to this state. 
	 */
	public Entity rackLevelDiagnostics(List<Entity> switches){
		Entity rackDiagnostics = new Entity(Entity.DIAGNOSTICS_SERVICE, 
				"internal", Entity.DIAGNOSTICS_SERVICE);
		
		try {	
			if(!m_ignoreNetworkValidation){
				RackNetValidator rnv = new RackNetValidator();
				if(switches == null || switches.size() == 0){
					rackDiagnostics.set(FaultReport.FAULT.NETWORKCONFIG.name(), "Rack does not have any switches");
				} else {
					RackNetResult result = rnv.validateRackNetConfig(m_rack, m_assets, switches);
					
					String faults = null;
					if (result != null && !result.isValid()){
						faults = result.expand();
						if(faults == null) {
							LOG.DEBUG(this, "RackNetResult is not valid but no fault description");
						} else {
							rackDiagnostics.set(FaultReport.FAULT.NETWORKCONFIG.name(), faults);
						}
					}
					
					if (!m_rack.contains(StateConstants.RACKROOM) || !m_rack.contains(StateConstants.RACKROW)) {
		                rackDiagnostics.set(FaultReport.FAULT.NETWORKCONFIG.name(), "Rack does not have Row/Room associated with it.");
		            }
	
					
					
				}
			}
			
			//TODO: More rack level diagnostics can be run here
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure performing rack level diagnostics: " + e.getMessage());
			rackDiagnostics.set(FaultReport.FAULT.NETWORKCONFIG.name(), 
			"Failure performing rack level dianostics.");
		}

		return rackDiagnostics;
	}


	public void runRackLevelDiagnostics() {
		try {
			NetworkManager netmanager = NetworkManager.getInstance();
			EntityResult switchResult = netmanager.getRackSwitchDetails(m_rack, 
					StateServer.getInstance().assets(m_rack.getName(), false, SOURCE.DEFAULT));
			if (switchResult == null || switchResult.getResult() == null || switchResult.getTotalNum() ==0){
				LOG.DEBUG(this, "Failed fetching switches for rack: " + m_rack.getName());
				Entity rackDiagnostics = new Entity(Entity.DIAGNOSTICS_SERVICE, 
						"internal", Entity.DIAGNOSTICS_SERVICE);	
				rackDiagnostics.set(FaultReport.FAULT.NETWORKCONFIG.name(), 
				"Failure performing rack level dianostics - Failed fetching switch details.");
				m_rack.addChild("RackLevelDiagnostics", rackDiagnostics);
			} else {
				Entity rackDiagnostics = rackLevelDiagnostics(switchResult.getResult());
				m_rack.addChild("RackLevelDiagnostics", rackDiagnostics);
				//Just to carry switch information further
				m_rack.addChildren("switches", switchResult.getResult());
			}
		} catch (Exception e) {
			LOG.DEBUG(this, e, "Failure building switch fault report: " + m_rack.getName());
		}
	}
	
	private void writeActivityFeed() {
		 
        String csActivityMessage = "ValidateRackJob";
        Map<String, Integer> faults = new HashMap<String, Integer>();
        int faultyAssetCount = 0;
        String mfg = null;
		for (Entity asset: m_assets) {
			if (mfg == null) {
				mfg = asset.contains(StateConstants.MANUFACTURER) ? asset.get(StateConstants.MANUFACTURER) : null;
			}
			String fault = asset.get(StateConstants.FAULT);
			if (!StringUtils.isBlank(fault)) {
				String[] faultCodeString = asset.get(StateConstants.FAULTCODE).split(",");
				for (String faultCode: faultCodeString) {
					faultCode = faultCode.trim();
					if (faults.containsKey(faultCode)) {
						int count = faults.get(faultCode);
						faults.put(faultCode, ++count);
					} else {
						faults.put(faultCode, 1);
					}
				}
				faultyAssetCount++;
			}
		}
		
		final int validateRackThreshold = PaasContext.getIntProperty("diagnostics.validaterack.min", 90);
		if (((m_assets.size()-faultyAssetCount)*100)/m_assets.size() >= validateRackThreshold) {
			csActivityMessage += " succeeded ";
		} else {
			csActivityMessage += " failed ";
		}
		
		for (String faultCode: faults.keySet()) {
			csActivityMessage += faultCode+":"+faults.get(faultCode)+", ";
		}
		if (faultyAssetCount > 0) {
			csActivityMessage += "FAULTY_ASSETS:"+faultyAssetCount;
		}
		csActivityMessage += " mfg: " +mfg+" ";
		MessagingManager.getInstance().send(MessagingManager.CATEGORY.validate,
                MessagingManager.TYPE.RACK, m_rack.getName(), 
                csActivityMessage, m_user);
		LOG.DEBUG(this, "Validate rack results: "+csActivityMessage);
	}
	
	class BuildFaultReport implements Runnable {
		private final Entity m_rack;
		private final Entity m_asset;

		public BuildFaultReport(final Entity rack, final Entity asset) {
			m_rack = rack;
			m_asset = asset;
		}

		@Override
		public void run() {
			try {
				
				String rackOwner = m_rack.get(StateConstants.OWNER)!=null?m_rack.get(StateConstants.OWNER):m_rack.get(StateConstants.MANAGEDBY);
				boolean bootstrapped = false;
				if (!StringUtils.isBlank(rackOwner) && Validator.isStratusRack(rackOwner)) {
					bootstrapped = true;
				}
				
				FaultReport report = new FaultReport(m_rack, m_asset, 
						null, 0, true, m_isInteractive, false);
				Entity status = report.getStatus();
				Model model = new Model(m_asset, null, true);
				FaultReport.STATUS mstatus = model.status(report);
				status.set("model", mstatus.toString());
				//update mac and ethmac from payload to cover assets with mbs replaced
				RackNetValidator.fetchModelfromPayload(m_asset, m_rack.getName(), bootstrapped);
				FaultReport.STATUS bmc = FaultReport.STATUS.OK;
				FaultReport.STATUS ipmi = FaultReport.STATUS.OK;

				boolean bmcEnable = PaasContext.getBooleanProperty("bmc.enable", true);
				boolean ipmiEnable = PaasContext.getBooleanProperty("ipmi.enable", true);
				BMCTools bmctools = null;
				if (bmcEnable || ipmiEnable) {
					bmctools = new BMCTools(m_rack.getName(), m_asset.getName(),
							m_asset.get(StateConstants.MANUFACTURER), 
							m_asset.get(StateConstants.MAC), m_asset.get(StateConstants.ETHMAC),
							model.getLomIP(), 
							m_asset.get(StateConstants.BMC_IPADDRESS),
							model.getLomFQDN(), 
							false);
					bmctools.checkLOM(report);
				}
				boolean bmcCheck = bmcEnable;
				if (ipmiEnable) {
					ipmi = s_ipmiManager.status(report, bmctools.getBMC().getLOMIP(), 
							m_asset.get("manufacturer"));
					status.set("ipmi", ipmi.toString());
					if (StringUtils.isBlank(bmctools.getBMC().getLOMIP()) ||
							StringUtils.isBlank(m_asset.get("manufacturer")) ||
							status.contains("ipmi_power")) {
						bmcCheck = false;
					} else if (m_isInteractive) {
						//require use of library when interactive
						bmcCheck = false;
					}
				}
				// If our IPMI not worked, use BMC tools
				if (bmcEnable && bmcCheck) {
					LOG.DEBUG(this, "IPMI check failure,fall back to bmc tools check for asset ["+m_asset.getName()+"]");
					bmc = bmctools.status(report);
					status.set("bmc", bmc.toString());
					if(FaultReport.STATUS.OK.equals(bmc)){
						report.removeFault(FAULT.IPMI);
					}
				}
				
				String ethip = bmctools.getBMC() == null ? "N/A" : bmctools.getBMC().getETHMACIP();
				String lomip = bmctools.getBMC() == null ? null : bmctools.getBMC().getLOMIP();
				m_asset.set("bmc_ethmacip", ethip);
				m_asset.set(StateConstants.BMC_IPADDRESS, lomip);
				RackNetValidator.portVlanValidtion(m_rack.getName(), m_asset, rackOwner);
				// If there is no fault domain validate minios
				if (StringUtils.isBlank(m_asset.get(StateConstants.FAULTDOMAIN))) {
					MiniOS mdiag = new MiniOS(m_rack.getName(),
							m_asset.get("serial"), m_asset.get("classOfService"), 
							false);
					FaultReport.STATUS ostatus = mdiag.status(report);
					status.set("minios", ostatus.toString());
				}

				SKUReport skureport = new SKUReport(m_rack.getName(), m_asset);
				skureport.run("ValidateRackTask_REPARO_ADMIN");	
				if (skureport.getStatus().contains("skuname") && StringUtils.isBlank(m_sku)) {
				    m_sku = skureport.getStatus().get("skuname");
				}
				
				if (!skureport.getStatus().contains("skuname") && StringUtils.isNotBlank(m_sku)) {
				    skureport.addFault(FaultReport.FAULT.PAYLOAD, "payload_failure", 
		                    "No sku matched in the ODB/CMS for the yaml payload. Nearest SKU Found is: "+ m_sku, 
		                    "No sku matched in the ODB/CMS for the yaml payload. Nearest SKU Found is: "+ m_sku);
		        }
		        
				report.addReport(skureport);
				m_asset.addChild("multisku", skureport.getStatus());

				//CMS Validation -3 rules
				CMSRuleValidation cmsvalidation = new CMSRuleValidation(m_rack, m_asset);
				cmsvalidation.status(report);

				status.set("fault", report.getFault().trim());
				status.set("faults", report.getFaults().trim());

				m_asset.addChild("diagnostics", status);
				
				if (status.contains("faults")){
					String faultCode = m_asset.get(StateConstants.FAULTCODE);
					if (report.hasFault(true)){
						if (!StringUtils.isBlank(faultCode)) {
							faultCode = faultCode + ", "+report.getFaults().trim();
						} else {
							faultCode = report.getFaults().trim();
						}
					}
					m_asset.set(StateConstants.FAULTCODE, faultCode);
					String fault = m_asset.get(StateConstants.FAULT);
					if (!StringUtils.isBlank(fault)){
						fault = report.hasFault(true)?report.getFault().trim()+" "+fault:fault;
					} else {
						fault = report.hasFault(true)?report.getFault().trim():"";
					}
                    m_asset.set(StateConstants.FAULT, fault);
                    m_asset.set(StateConstants.HW_FAULT, report.getHWFaults());
                    m_asset.set(StateConstants.HW_FAULT_DETAIL, report.getHWFaultsDetails());
						
				}

			} catch (Exception e) {
				LOG.DEBUG(this, e, "Failure building asset fault report: " + m_asset.getName());
				m_asset.set(StateConstants.FAULTCODE, FaultReport.FAULT.STRATUSERROR.toString());
			}
		}
	}
}
