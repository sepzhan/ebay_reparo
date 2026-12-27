package com.ebay.cloud.reparo.diagnostics;

import com.ebay.cloud.reparo.salt.SaltManager;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.DHCPSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.network.PortAutomationManager;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.node.ObjectNode;

import net.sf.json.JSONObject;

public class BMCTools {

    private final BMC m_bmc;
    private final boolean m_minios;
    private SSH m_ssh;
    private String m_ethmacip = null;

    public static final String BMC_RESET = PaasContext.getProperty("bmc.reset");
    public static final int RESET_TIMEOUT = PaasContext.getIntProperty("bmc.reset.timeout", 20);

    public BMCTools(final String rackid, final String assetid, 
        final String mfg, final String mac, final String ethmac,
        final String lomip, final String bmcip, String lomfqdn, 
        boolean minios) {
        m_minios = minios;
        m_bmc = new BMC(rackid, assetid, mfg, mac, ethmac, lomip, bmcip, lomfqdn);
    }

    public BMC getBMC() {
        return m_bmc;
    }
    public void setSSH(SSH ssh) {
        m_ssh = ssh;
    }

    public FaultReport.STATUS checkLOM(FaultReport report) {
    	String lomIp = m_bmc.getLOMIP();
    	if (!BMC.isValidIP(lomIp)){
    		try {
    			JSONObject json = DHCPSPCIntegrationService.getInstance().fuzzySearch(m_bmc.getMAC());
    			if (json==null || !json.containsKey("ip") || !BMC.isValidIP(json.getString("ip"))) {
       			 report.addFault(FaultReport.FAULT.LOMIP,
        	                "bmc_failure", "No LOM IP; asset not PXE booted or not stratusrack.",
        	                "No LOM IP addresses found via ODB or OSP lookup by mac: " + m_bmc.getMAC());
        	            return FaultReport.STATUS.WARNING;
       		} else {
       			m_bmc.setLomIp(json.getString("ip"));
       		}
    		} catch (Exception e) {
    			LOG.ERROR(this, e, "Failed to search DHCP record by " + m_bmc.getMAC() + ".");
    			 report.addFault(FaultReport.FAULT.LOMIP,
     	                "bmc_failure", "No LOM IP; asset not PXE booted or not stratusrack.",
     	                "No LOM IP addresses found via ODB or OSP lookup by mac: " + m_bmc.getMAC());
    			 return FaultReport.STATUS.WARNING;
    		}
    	}

        if (StringUtils.isNotBlank(m_bmc.getAltLOMIP()) && 
            !m_bmc.getLOMIP().equals(m_bmc.getAltLOMIP())) {
            report.addStatus("bmc_ipalternate", m_bmc.getAltLOMIP());
            report.addFault(FaultReport.FAULT.LOMIP,
                "bmc_failure", "Multiple LOM IP addresses.",
                "Multiple LOM IP addresses: " + m_bmc.getLOMIP() + 
                " OSP iLom and " + m_bmc.getAltLOMIP() + " in CMS");
            return FaultReport.STATUS.WARNING;
        }
        return FaultReport.STATUS.OK;
    }

    public FaultReport.STATUS status(FaultReport report) {
        String m_mac = m_bmc.getMAC();        
        report.addStatus("bmc_mac", m_mac);
        String portStatus = "down/unknown";
        try {
	        ObjectNode res = PortAutomationManager.instance().getPortStatus(m_mac.toUpperCase());			            			
			String status = JacksonUtil.toJSon(res);
			if(StringUtils.containsIgnoreCase(status, "\"up\"") || StringUtils.containsIgnoreCase(status, "\"connected\"")) {
				portStatus = "up/connected";
			}
        }catch(Exception ignore) {}
		
        
        String lomIp = m_bmc.getLOMIP();
        if (!BMC.isValidIP(lomIp)) {
            report.addStatus("bmc_ping", Boolean.toString(false));            
            report.addStatus("bmc_status", "LOM IP not found");
            report.addFault(FaultReport.FAULT.LOM,
                "bmc_failure", "No BMC IP. PortStatus is "+portStatus,
                "No BMC/iLOM IP address found through dhcp for" + m_mac+". PortStatus is "+portStatus);
            return FaultReport.STATUS.DOWN;
        }

        report.addStatus("bmc_ipaddress", m_bmc.getLOMIP());                      
        boolean ping = NetworkUtil.ping(m_bmc.getLOMIP(),2);
        report.addStatus("bmc_ping", Boolean.toString(ping));               
        report.addStatus("bmc_user", m_bmc.getAuth());
        
        
        if(ping){
	        String response = m_bmc.exeCommonIPMICommand("power status", 15, 2);
	        if(StringUtils.isNotBlank(response) && response.toLowerCase().contains("power is on")){
	        	report.addStatus("bmc_status", "LOM is good");
	        	return FaultReport.STATUS.OK;
	        }else if(StringUtils.isNotBlank(response) && response.toLowerCase().contains("power is off")){
	        	report.addStatus("bmc_status", "LOM is good");
	        	report.addFault(FaultReport.FAULT.POWEROFF,
	                    "bmc_failure", "Chassis is powered off.",
	                    "Chassis is powered off.");
	        	return FaultReport.STATUS.OK;
	        }else{
	        	boolean bmcreset = Boolean.valueOf(BMCSPCIntegrationService.getInstance().bmcApi(m_bmc, BMCOperation.BMCRESET));
	            report.addStatus("bmc_reset", "BMC reset: " + 
	                (bmcreset ? "sent via LAN" : "failed via LAN"));
	            if (bmcreset) { 
	            	try{
	            		Thread.sleep(10000);
	            	}catch(Exception ignore){}
	            }
            	response = m_bmc.exeCommonIPMICommand("power status", 15, 1);
            	if(StringUtils.isNotBlank(response) && response.toLowerCase().contains("power is on")){
            		report.addStatus("bmc_status", "LOM is good");
    	        	return FaultReport.STATUS.OK;
                }else if(StringUtils.isNotBlank(response) && response.toLowerCase().contains("power is off")){
                	report.addStatus("bmc_status", "LOM is good");
    	        	report.addFault(FaultReport.FAULT.POWEROFF,
    	                    "bmc_failure", "Chassis is powered off.",
    	                    "Chassis is powered off.");
    	        	return FaultReport.STATUS.OK;
                }else{                	
                	report.addStatus("bmc_status", "IPMI check failed");
                	report.addFault(FaultReport.FAULT.LOM,
        	                "bmc_failure", "IPMI check failed",
        	                "IPMI operation check failed");
                	return FaultReport.STATUS.DOWN;                	                
                }	            	
            
	        }
        }else{
        	report.addStatus("bmc_status", "LOM IP not pingable");
        	report.addFault(FaultReport.FAULT.LOM,
	                "bmc_failure", "LOM not pingable via LAN. PortStatus is "+portStatus,
	                "LOM not pingable on " + m_bmc.getLOMIP()+". PortStatus is "+portStatus);
        	return FaultReport.STATUS.DOWN;
        	
        }
        
    }
    
    public FaultReport.STATUS bootstrappedLOMStatus(FaultReport report) {
    	if (StringUtils.isBlank(m_bmc.getLOMIP())) {
            report.addStatus("bmc_ping", Boolean.toString(false));
            report.addStatus("bmc_listening", Boolean.toString(false));
            report.addStatus("bmc_status", "LOM IP not found");
            report.addFault(FaultReport.FAULT.LOMIP,
                "bmc_failure", "No BMC IP.",
                "No BMC/iLOM IP address configured.");
            return FaultReport.STATUS.DOWN;
        }

        report.addStatus("bmc_ipaddress", m_bmc.getLOMIP());
        
        StringBuilder fault = new StringBuilder();
        FaultReport.STATUS lomstatus = checkLOM(report);
        if (lomstatus.equals(FaultReport.STATUS.DOWN)) {
        	report.addStatus("bmc_lomcheck", lomstatus.toString());
        }
        
//        boolean ping = NetworkUtil.ping(m_bmc.getLOMIP());
        String bmcresult = BMCSPCIntegrationService.getInstance().bmcApi(m_bmc, BMCOperation.BMCTEST);
        boolean ping = false;
		if (bmcresult!=null && !bmcresult.isEmpty() && (bmcresult.contains("true") || bmcresult.contains("on"))) {
			ping = true;
		}
        if (!ping) {
        	report.addStatus("bmc_ping", Boolean.toString(false));
        	return FaultReport.STATUS.DOWN;
        }
        boolean listening = NetworkUtil.portActive(m_bmc.getLOMIP(), 22, 
            fault, NetworkUtil.CONNECT_TIMEOUT);
        if (!listening) {
        	report.addStatus("bmc_listening", Boolean.toString(false));
        	return FaultReport.STATUS.DOWN;
        }
//        boolean dhcprecordexists = m_bmc.existsDHCP();
        boolean dhcprecordexists = DHCPSPCIntegrationService.getInstance().exist(m_bmc, m_bmc.getLOMIP());
		if (!dhcprecordexists) {
			LOG.ERROR(this, "DHCP exists failed and try the DHCP command.");
			dhcprecordexists = m_bmc.existsDHCP();
		}
        if (!dhcprecordexists) {
        	report.addStatus("bmc_recordexists", Boolean.toString(false));
        	return FaultReport.STATUS.DOWN;
        }
    	boolean validlomusers = m_bmc.verifyLomUser();
    	if (!validlomusers) {
    		report.addStatus("bmc_credentials", "cloudmrg and console credentails failed");
    		report.addStatus("bmc_lomuser", "LOM user credential not working");
    		return FaultReport.STATUS.DOWN;
    	}
    	
    	LOG.DEBUG(this, "BMC status check complete");
        return FaultReport.STATUS.OK;
    }

    // Hard reset of BMC on-box (via SSH or Flask)
    private boolean bmcResetWithFlask(FaultReport report) {
        // Try using Flask first (if MiniOS Running)
        if (m_minios && 
            PaasContext.getBooleanProperty("bmc.flask.enable", false) &&
            !StringUtils.isBlank(m_ethmacip)) {
            if (!StringUtils.isBlank(m_bmc.miniosFlask(m_ethmacip,
                "local", "ipmitool", "bmc reset cold"))) {
                report.addStatus("bmc_reset", "BMC reset sent via minios/Flask");
                return true;
            } else {
                LOG.DEBUG(this, "MiniOS Flask reset not available for ethmac: " + m_bmc.getETHMAC());
            }
        }
//      return m_bmc.bmcLOMReset();
        boolean isReset = Boolean.valueOf(BMCSPCIntegrationService.getInstance().bmcApi(m_bmc, BMCOperation.BMCRESET));
        return isReset;
    }
}
