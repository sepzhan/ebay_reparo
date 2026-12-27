package com.ebay.cloud.reparo.snow;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.util.LOG;

public class SnowTools {

	/**
	 * add extra info in the description of SASRV ticket which includes model, type, parent tag and sku.
	 * 
	 */
	public static String addExtraInfoForSASRVTikcet(String assetid, String rackid) {
		
		String descriptionAdd = "";
        try {
            EntityResponse r2 = new EntityResponse("asset", assetid, null, null, null);
            int vmcount = Assets.loadAsset(r2, rackid.trim(), assetid.trim(), false, false, false);
            EntityResult result = r2.getResult();
            Entity asset = result.getSingle();
            FaultReport report = new FaultReport(asset.getSingleChild("rack"), asset, 
                    asset.getSingleChild("phy_server"), vmcount, true, true, false);
            descriptionAdd = report.getSummay();
        
        }catch(Exception ignore) {}
        
        return descriptionAdd;
        
		/*
		Entity asset = null;
		EntityResult cmsRecord = null;
		try {
			cmsRecord = StateServer.getInstance().asset(rackid, assetid, SOURCE.DEFAULT);
		} catch (Exception e) {
			LOG.ERROR(SASRVTools.class, e, "CMS query failed.");
		}
		if (cmsRecord==null || cmsRecord.getTotalNum()!=1) {
			LOG.ERROR(SASRVTools.class, "CMS Query failed for Asset " + assetid + ".");
		} else {
			asset = cmsRecord.getSingle();
		}
		String sku = null;
		Entity skuCmsRecord = StateServer.getInstance().skuOnAsset(assetid, SOURCE.CMS);
		if (skuCmsRecord!=null) {
			sku = skuCmsRecord.get("resourceId");
		}
		if (StringUtils.isBlank(sku) && asset!=null) {
			LOG.DEBUG(SASRVTools.class, "sku informaiton missing from CMS.");
			SKUReport skureport = new SKUReport(rackid, asset);
			skureport.run("addExtraInfoForSASRVTikcet_REPARO_ADMIN");
			if (skureport.getStatus().contains("skuname")) {
				sku = skureport.getStatus().get("skuname");
			}
		}
		EntityResult assetResultIndex = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:"+assetid.toLowerCase(), 1, false);
		String type = null;
		if (assetResultIndex != null && assetResultIndex.getResult() != null) {
			for (Entity temp : assetResultIndex.getResult()) {
				if (temp.contains(StateConstants.COMPUTETYPE)) {
					type = temp.get(StateConstants.COMPUTETYPE);
				}
				if (!StringUtils.isBlank(type)) {
					break;
				}
			}
		}
		StringBuilder sb = new StringBuilder();
		if (!StringUtils.isBlank(sku)) {
			sb.append("SKU: ").append(sku).append("\n");
		}
		LOG.DEBUG(SASRVTools.class, "SKU Info is : " + sku);
		if (!StringUtils.isBlank(type)) {
			sb.append("TYPE: ").append(type).append("\n");
		}
		String model = null;
		
		if (asset != null && asset.contains("model")) {
			model = asset.get("model");
			LOG.DEBUG(SASRVTools.class, "Found Model: " + model + " from CMS.");
		}
		if (!StringUtils.isBlank(model)) {
			sb.append("Model: " + model + "\n");
		}
		String parentTag = null;
		if (asset.contains("parentTag") || asset.contains("parenttag")) {
			parentTag = asset.get("parentTag");
			if (parentTag == null) {
				parentTag = asset.get("parenttag");
			}
			LOG.DEBUG(SASRVTools.class, "Found parentTag: " + parentTag + " from CMS.");
		}
		if (!StringUtils.isBlank(parentTag)) {
			sb.append("parentTag: " + parentTag + "\n");
		}
		return sb.toString();*/
	}
	
}
