package com.ebay.cloud.reparo.ipmi;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy.BmcStatusQuery;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy.Boot;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy.ChassisStatusQuery;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy.FruStatusQuery;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy.PowerCycle;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy.ResetType;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy.SolOperation;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

public class SPCBMCApiClient implements BMCClient {
	private static final Pattern SKU_GENERATION_PATTERN = Pattern.compile("(?i)G(\\d+)");
	
	private SPCBMCApiClient() {
	}
	
	private static class ClassHolder {
		private static final SPCBMCApiClient s_instance = new SPCBMCApiClient();
	}
	
	public static SPCBMCApiClient getInstance() {
		return ClassHolder.s_instance;
	}
	
	@Override
	public String performCmd(BMC bmc, BMCOperation operation, JSONObject params) {
		if(bmc!=null && StringUtils.equalsIgnoreCase("0.0.0.0",bmc.getLOMIP())) {
			String msg = "CONNERROR Invalid lom IP 0.0.0.0";
			return msg;
		}
		String spcendpoint = params.getString("spc_endpoint");
		String command = "";
		try{
			if(params.containsKey("command")) {
				command = params.getString("command");
			}
		}catch(Exception ignore) {}		
		boolean efi = false;
		try{
			String assetId = bmc.getAssetId();
			Boolean cachedEFI = (Boolean)(CacheManager.getInstance().get("efi_"+assetId));
			if(cachedEFI==null) {  
				String res = StateServer.getInstance().getEFIOfAsset(assetId);
				if(StringUtils.isNotBlank(res)) {
					efi = Boolean.parseBoolean(res);
					CacheManager.getInstance().set("efi_"+assetId, efi, 24*3600);
				}
    		}else {
    			efi = cachedEFI;
    		}
			
		}catch(Exception ignore) {}

		String res = null;
		try {
			res = executeCmd(spcendpoint, bmc, operation, command, efi);
		} catch (Exception e) {
			String msg = "CONNERROR SPC API failed.";
			LOG.ERROR(this, e, msg);
			res = msg;
		}
		if(PaasContext.getBooleanProperty("spc.bmc.redfish.enable", false)
				&& isFailedResult(res) && isG9OrGreaterSku(bmc)) {
			String redfishEndpoint = appendRedfishProvider(spcendpoint);
			if(!StringUtils.equals(spcendpoint, redfishEndpoint)) {
				try {
					LOG.INFO(this, "Retry " + operation + " with bmc_provider=redfish for asset " + bmc.getAssetId());
					res = executeCmd(redfishEndpoint, bmc, operation, command, efi);
				} catch (Exception e) {
					String msg = "CONNERROR SPC API failed.";
					LOG.ERROR(this, e, msg);
					res = msg;
				}
			}
		}
		LOG.DEBUG(this, "Result of " + operation + " is " + res + ".");
		return res;
	}

	private String executeCmd(String spcendpoint, BMC bmc, BMCOperation operation, String command, boolean efi) throws Exception {
		String res = null;
		if (operation.equals(BMCOperation.BMCSTATUS)) {
			res = BMCSmartProxy.getInstance().chassisStatus(spcendpoint, bmc.getLOMIP(), ChassisStatusQuery.STATUS);
		}
		if (operation.equals(BMCOperation.BMCBIOSBOOT)) {
			res = String.valueOf(BMCSmartProxy.getInstance().boot(spcendpoint, bmc.getLOMIP(), Boot.BIOS, efi));
		}
		if (operation.equals(BMCOperation.BMCINFO)) {
			return BMCSmartProxy.getInstance().bmcStatus(spcendpoint, bmc.getLOMIP(), BmcStatusQuery.INFO);
		}
		if (operation.equals(BMCOperation.BMCLOMUSERS)) {
			// TODO leave for KO's API in the future
		}
		if (operation.equals(BMCOperation.BMCPOWERCYCLE)) {
			return String.valueOf(BMCSmartProxy.getInstance().powercycle(spcendpoint, bmc.getLOMIP(), PowerCycle.CYCLE));
		}
		if (operation.equals(BMCOperation.BMCPOWERON)) {
			return String.valueOf(BMCSmartProxy.getInstance().powercycle(spcendpoint, bmc.getLOMIP(), PowerCycle.ON));
		}
		if (operation.equals(BMCOperation.BMCPOWEROFF)) {
			return String.valueOf(BMCSmartProxy.getInstance().powercycle(spcendpoint, bmc.getLOMIP(), PowerCycle.OFF));
		}
		if (operation.equals(BMCOperation.BMCPOWERRESET)) {
			return String.valueOf(BMCSmartProxy.getInstance().powercycle(spcendpoint, bmc.getLOMIP(), PowerCycle.RESET));
		}
		if (operation.equals(BMCOperation.BMCREBOOT)) {
			return String.valueOf(BMCSmartProxy.getInstance().powercycle(spcendpoint, bmc.getLOMIP(), PowerCycle.SOFT));
		}
		if (operation.equals(BMCOperation.PXEBOOT)) {
			res = String.valueOf(BMCSmartProxy.getInstance().boot(spcendpoint, bmc.getLOMIP(), Boot.PXE, efi));
		}
		if (operation.equals(BMCOperation.PXEBOOTSKIPREBOOT)) {
			res = String.valueOf(BMCSmartProxy.getInstance().bootSkipReboot(spcendpoint, bmc.getLOMIP(), Boot.PXE));
		}
		if (operation.equals(BMCOperation.DISKBOOT)) {
			res = String.valueOf(BMCSmartProxy.getInstance().boot(spcendpoint, bmc.getLOMIP(), Boot.DISK, efi));
		}
		if (operation.equals(BMCOperation.BMCRESET)) {
			res = String.valueOf(BMCSmartProxy.getInstance().reset(spcendpoint, bmc.getLOMIP(), ResetType.COLD));
		}
		if (operation.equals(BMCOperation.BMCTEST)) {
			res = String.valueOf(BMCSmartProxy.getInstance().test(spcendpoint, bmc.getLOMIP()));
		}
		if(operation.equals(BMCOperation.BMCRAWCOMMAND)){
			res = String.valueOf(BMCSmartProxy.getInstance().raw(spcendpoint, bmc.getLOMIP()));
		}
		if(operation.equals(BMCOperation.BMCFRUSERIAL)){
			res = String.valueOf(BMCSmartProxy.getInstance().fruStatus(spcendpoint, bmc.getLOMIP(), FruStatusQuery.SERIAL));
		}
		if(operation.equals(BMCOperation.RUN)){
			res = String.valueOf(BMCSmartProxy.getInstance().run(spcendpoint, bmc.getLOMIP(), command));
		}
		if(operation.equals(BMCOperation.BMCSOLACTIVATE)){
			res = BMCSmartProxy.getInstance().sol(spcendpoint, bmc.getLOMIP(), SolOperation.ACTIVATE);
		}
		if(operation.equals(BMCOperation.BMCSOLDEACTIVATE)){
			res = BMCSmartProxy.getInstance().sol(spcendpoint, bmc.getLOMIP(), SolOperation.DEACTIVATE);
		}
		return res;
	}

	public boolean isG9OrGreaterSku(BMC bmc) {
		String sku = getSku(bmc);
		if(StringUtils.isBlank(sku)) {
			return false;
		}
		Matcher matcher = SKU_GENERATION_PATTERN.matcher(sku);
		if(matcher.find()) {
			try {
				return Integer.parseInt(matcher.group(1)) >= 9;
			} catch (NumberFormatException ignore) {}
		}
		return false;
	}

	private String getSku(BMC bmc) {
		if(bmc == null || StringUtils.isBlank(bmc.getAssetId())) {
			return null;
		}
		try {
			Entity sku = StateServer.getInstance().skuOnAsset(bmc.getAssetId(), StateServer.SOURCE.DEFAULT);
			return sku == null ? null : sku.getName();
		} catch (Exception e) {
			LOG.WARN(this, e, "Failed to get SKU for asset " + bmc.getAssetId());
			return null;
		}
	}

	public String appendRedfishProvider(String spcendpoint) {
		if(StringUtils.isBlank(spcendpoint) || StringUtils.containsIgnoreCase(spcendpoint, "bmc_provider=")) {
			return spcendpoint;
		}
		String separator = spcendpoint.contains("?") ? "&" : "?";
		if(spcendpoint.endsWith("?") || spcendpoint.endsWith("&")) {
			separator = "";
		}
		return spcendpoint + separator + "bmc_provider=redfish";
	}

	private boolean isFailedResult(String res) {
		return StringUtils.isBlank(res) || StringUtils.equalsIgnoreCase("false", res)
				|| StringUtils.startsWithIgnoreCase(res, "CONNERROR");
	}

}
