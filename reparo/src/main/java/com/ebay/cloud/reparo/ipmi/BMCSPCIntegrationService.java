package com.ebay.cloud.reparo.ipmi;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy.ResetType;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

public class BMCSPCIntegrationService extends SPCCommonService {

	private BMCSPCIntegrationService() {
	}
	
	private static class ClassHolder {
		private static final BMCSPCIntegrationService s_instance = new BMCSPCIntegrationService();
	}
	
	public static BMCSPCIntegrationService getInstance() {
		return ClassHolder.s_instance;
	}

	public enum BMCOperation {
		BMCSTATUS, 
		BMCTEST,
		BMCBIOSBOOT, 
		BMCINFO, 
		BMCLOMUSERS, 
		BMCRAWCOMMAND,
		BMCFRUSERIAL,
		// BMCRESET is BMC LOM reset
		BMCRESET,
		BMCPOWERCYCLE, 
		BMCPOWERON, 
		BMCPOWEROFF, 
		BMCPOWERRESET, 
		BMCREBOOT,
		BMCSOLACTIVATE,
		BMCSOLDEACTIVATE,
		PXEBOOT,
		PXEBOOTSKIPREBOOT,
		DISKBOOT,
		RUN
		;
	}
	
	public boolean bmcLomReset(final BMC bmc, ResetType resetType) {
		BMCLogContext.setAssetId(bmc != null ? bmc.getAssetId() : null);
		try {
			String spcendpoint = this.findEndpoint(bmc,null, "bmc_fqdn");
			if (spcendpoint == null || spcendpoint.isEmpty()) {
				return bmc.bmcLOMReset();
			} else {
				if (!spcendpoint.endsWith("bmc") && !spcendpoint.endsWith("bmc/")) {
					spcendpoint = spcendpoint + (spcendpoint.endsWith("/")?"":"/") + "bmc";
				}
				try {
					boolean res = BMCSmartProxy.getInstance().reset(spcendpoint, bmc.getLOMIP(), resetType);
					return res;
				} catch (Exception e) {
					String msg = "CONNERROR SPC API failed.";
					LOG.ERROR(this, e, msg);
					return false;
				}
			}
		} finally {
			BMCLogContext.clear();
		}
	}

	public String bmcApi(final BMC bmc, final BMCOperation operation) {
		BMCLogContext.setAssetId(bmc != null ? bmc.getAssetId() : null);
		try {
			String spcendpoint = null;
			if(null != bmc){
				spcendpoint = bmc.getSpcEndPoint();
				if(StringUtils.isNotBlank(spcendpoint)){
					if (!spcendpoint.startsWith("http")) {
						spcendpoint = "https://" + spcendpoint;
					}
					if (!spcendpoint.endsWith("8443") && !spcendpoint.endsWith("8443/")) {
						spcendpoint = spcendpoint + ":8443";
					}
				} else {
					spcendpoint = this.findEndpoint(bmc,null, "bmc_fqdn");
				}
			}else{
				spcendpoint = this.findEndpoint(bmc,null, "bmc_fqdn");
			}
			LOG.INFO(this, "SPC Endpoint is " + spcendpoint + ".");
			if (spcendpoint == null || spcendpoint.isEmpty()) { // perform DHCP command
				String result = BMCDHCPClient.getInstance().performCmd(bmc, operation, null);
				LOG.INFO(this, "BMC script performed :"+bmc.getAssetId()+" ,result :"+result);
				return result;
			} else { // perform SPC API
				if (!spcendpoint.endsWith("bmc") && !spcendpoint.endsWith("bmc/")) {
					spcendpoint = spcendpoint + (spcendpoint.endsWith("/")?"":"/") + "bmc";
				}
				JSONObject params = new JSONObject();
				params.put("spc_endpoint", spcendpoint);
				String result = SPCBMCApiClient.getInstance().performCmd(bmc, operation, params);
				LOG.INFO(this, "BMC SPC API performed: " + bmc.getAssetId()+" ,result: "+result);
				return result;
			}
		} finally {
			BMCLogContext.clear();
		}
	}
	
	public String bmcPowerAPI(final BMC bmc, final BMCOperation operation) {
	    if (operation.equals(BMCOperation.BMCSTATUS)) {
	        String result = spcAPI(bmc, operation);
	        if ("on".equals(result) || "off".equals(result)) {
	            return result;
	        }
	        result = dhcpAPI(bmc, operation);
	        if ("on".equals(result) || "off".equals(result)) {
	            return result;
	        }
	        result = ipmiAPI(bmc, operation);
	        if ("on".equals(result) || "off".equals(result)) {
	            return result;
	        }
	    } else {
	        if (Boolean.valueOf(spcAPI(bmc, operation)) || Boolean.valueOf(dhcpAPI(bmc, operation))
	                || Boolean.valueOf(ipmiAPI(bmc, operation))) {
	            return Boolean.TRUE.toString();
	        } else {
	            return Boolean.FALSE.toString();
	        }
	    }
	    return "";
	}

	public String spcPowerAPI(final BMC bmc, final BMCOperation operation) {
		if (operation.equals(BMCOperation.BMCSTATUS)) {
			String result = spcAPI(bmc, operation);
			if ("on".equals(result) || "off".equals(result)) {
				return result;
			}
		} else {
			if (Boolean.valueOf(spcAPI(bmc, operation))) {
				return Boolean.TRUE.toString();
			} else {
				return Boolean.FALSE.toString();
			}
		}
		return "";
	}


	public String spcAPI(final BMC bmc, final BMCOperation operation) {
	    String spcendpoint = null;
	    if (null != bmc) {
	        spcendpoint = bmc.getSpcEndPoint();
	        if (StringUtils.isNotBlank(spcendpoint)) {
	            if (!spcendpoint.startsWith("http")) {
	                spcendpoint = "https://" + spcendpoint;
	            }
	            if (!spcendpoint.endsWith("8443") && !spcendpoint.endsWith("8443/")) {
	                spcendpoint = spcendpoint + ":8443";
	            }
	        }
	    } else {
	        spcendpoint = this.findEndpoint(bmc, null, "bmc_fqdn");
	    }

	    LOG.DEBUG(this, "SPC Endpoint is " + spcendpoint + ".");
	    if (spcendpoint != null && !spcendpoint.isEmpty()) {
	        if (!spcendpoint.endsWith("bmc") && !spcendpoint.endsWith("bmc/")) {
	            spcendpoint = spcendpoint + (spcendpoint.endsWith("/") ? "" : "/") + "bmc";
	        }
	        JSONObject params = new JSONObject();
	        params.put("spc_endpoint", spcendpoint);
	        String result = SPCBMCApiClient.getInstance().performCmd(bmc, operation, params);
	        LOG.INFO(this, "spcAPI: BMC SPC API performed: " + bmc.getAssetId() + " ,result :" + result);
	        return result;
	    }
	    return "";
	}

	public String dhcpAPI(final BMC bmc, final BMCOperation operation) {
	    if (null != bmc) {
	        String result = BMCDHCPClient.getInstance().performCmd(bmc, operation, null);
	        LOG.INFO(this, "dhcpAPI: BMC script performed :" + bmc.getAssetId() + " ,result :" + result);
	        return result;
	    }
	    return "";
	}

	public String ipmiAPI(final BMC bmc, final BMCOperation operation) {
	    IPMIClient ipmiclient = null;
	    String bmcip = bmc.getM_bmcip();
	    String manufacturer = bmc.getM_mcfg();
	    try {
	       
	        ipmiclient = new IPMIClient(bmcip, manufacturer);
	        LOG.DEBUG(this, "ipmiAPI: operation is " + operation.toString());
	        if (operation.equals(BMCOperation.BMCPOWEROFF)) {
	            if (ipmiclient.poweroff()) {
	                LOG.INFO(this, "impiAPI: power off performed: " + bmc.getAssetId());
	                return "true";
	            }
	        }
	        if (operation.equals(BMCOperation.BMCPOWERON)) {
	            if (ipmiclient.poweron()) {
                    LOG.INFO(this, "impiAPI: power on performed: " + bmc.getAssetId());
	                return "true";
	            }
	        }
	        if (operation.equals(BMCOperation.BMCSTATUS)) {
	            if (ipmiclient.powerstatus()) {
                    LOG.INFO(this, "impiAPI: power status check performed: " + bmc.getAssetId() + ": on");
	                return "on";
	            } else {
                    LOG.INFO(this, "impiAPI: power status check performed: " + bmc.getAssetId() + ": off");
	                return "off";
	            }
	        }
	    } catch (Exception xe) {
	        LOG.ERROR(this, xe, "IPMI " + operation.toString() + " failure");
	    } finally {
	        if (ipmiclient != null) {
	            ipmiclient.close();
	        }
	    }
	    return "";
	}
	
}