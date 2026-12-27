package com.ebay.cloud.reparo.cms;


import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

import org.apache.commons.lang3.StringUtils;
import org.codehaus.jackson.JsonNode;
import org.codehaus.jackson.map.ObjectMapper;
import org.jsoup.helper.Validate;

import com.ebay.cloud.cms.typsafe.entity.GenericCMSEntity;
import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.cms.typsafe.service.CMSClientConfig.CMSConsistentPolicy;
import com.ebay.cloud.cms.typsafe.service.CMSClientContext;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.cms.cmsmodel.Account;
import com.ebay.cloud.reparo.cms.cmsmodel.AssetServer;
import com.ebay.cloud.reparo.cms.cmsmodel.AssetServer.TypeEnum;
import com.ebay.cloud.reparo.cms.cmsmodel.ComponentConfiguration;
import com.ebay.cloud.reparo.cms.cmsmodel.Compute;
import com.ebay.cloud.reparo.cms.cmsmodel.DNSRecord;
import com.ebay.cloud.reparo.cms.cmsmodel.Dimm;
import com.ebay.cloud.reparo.cms.cmsmodel.FQDN;
import com.ebay.cloud.reparo.cms.cmsmodel.HealthDetail;
import com.ebay.cloud.reparo.cms.cmsmodel.NetworkAddress;
import com.ebay.cloud.reparo.cms.cmsmodel.NetworkAddress.IpVersionEnum;
import com.ebay.cloud.reparo.cms.cmsmodel.NetworkController;
import com.ebay.cloud.reparo.cms.cmsmodel.NodeLom;
import com.ebay.cloud.reparo.cms.cmsmodel.NodeServer;
import com.ebay.cloud.reparo.cms.cmsmodel.PolicyGroup;
import com.ebay.cloud.reparo.cms.cmsmodel.Resource.HealthStateEnum;
import com.ebay.cloud.reparo.cms.cmsmodel.ResourceGroup;
import com.ebay.cloud.reparo.cms.cmsmodel.ServerHWModel;
import com.ebay.cloud.reparo.cms.cmsmodel.ServerSku;
import com.ebay.cloud.reparo.cms.cmsmodel.SkuConfiguration;
import com.ebay.cloud.reparo.cms.cmsmodel.Subnet;
import com.ebay.cloud.reparo.cms.cmsmodel.VRF;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.controlplane.BootTestMetrics;
import com.ebay.cloud.reparo.controlplane.HealthStatus;
import com.ebay.cloud.reparo.ipmi.SPCCommonService;
import com.ebay.cloud.reparo.multisku.InterfaceTags;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateException;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate.Counters;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.log.TrackLOG;
import com.ebay.cloud.reparo.util.log.TrackLogger;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;


public class CMSUpdate {
	public static final String ASSET_SERVER_RESOURCEID_PREFIX = "Serial-"; 
	private static final String NOT_FOUND = "not found";
	private static final TrackLogger trackLogger = TrackLOG.TrackLogger();
	
    public static boolean addAssetServer(String assetid, String user) {
        try {
        	
            CMSClientContext context = buildContext(user, "Adding AssetServer Entity");
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();

            StringBuilder toqueryStr = new StringBuilder();
            toqueryStr.append("Asset[@resourceId=\"");
            toqueryStr.append(StateServerUtil.getCMSId(assetid));
            toqueryStr.append("\"]");
            ICMSEntity assetEntity = cmsClient.getSingleEntity(toqueryStr.toString(), context);
            ICMSEntity assetServerOld = getAssetServer(assetid);
        	if(null != assetServerOld ){
        		if(StringUtils.containsIgnoreCase((String)assetServerOld.getFieldValue("resourceId"), (String)assetEntity.getFieldValue(StateConstants.SERIAL))){
        			LOG.DEBUG(CMSUpdate.class, "assetServer already exists");
            		return true;
        		}else{
        			LOG.DEBUG(CMSUpdate.class, "S/N changed, need to update S/N for old assetServer");
        			String resourceId = ASSET_SERVER_RESOURCEID_PREFIX + (String) assetEntity.getFieldValue(StateConstants.SERIAL);
        			assetServerOld.setFieldValue("resourceId", resourceId);
        			cmsClient.updateEntity(assetServerOld, context);
        			return true;
        		}
        	}
            if (assetEntity != null && assetEntity.hasField(StateConstants.SERIAL)) {
                String resourceId = ASSET_SERVER_RESOURCEID_PREFIX + (String) assetEntity.getFieldValue(StateConstants.SERIAL);
                AssetServer assetServerEntity = new AssetServer();
                assetServerEntity.setType(TypeEnum.EV_bm);
                assetServerEntity.setResourceId(resourceId);
                assetServerEntity.setHealthState(HealthStateEnum.EV_probation);
                try {
                	cmsClient.createRelationship(assetServerEntity, "asset", assetEntity, context);
				} catch (Exception e) {
					LOG.ERROR(CMSUpdate.class, "Exception happpens when AssetServer creation :"+assetid+","+e.getMessage());
				}
                // double check assetServer creation result
                if(null == getAssetServer(assetid)){
                	LOG.DEBUG(CMSUpdate.class, "no linked assetServer for asset after creation:"+assetid);
                	toqueryStr = new StringBuilder();
                    toqueryStr.append("AssetServer[@resourceId=\"").append(resourceId).append("\"]");
                    ICMSEntity assetServer = cmsClient.getSingleEntity(toqueryStr.toString(), context);
                    if(null == assetServer){
                    	LOG.DEBUG(CMSUpdate.class, "assetServer creation failed for :"+assetid);
                    	return false;
                    }else{
                    	toqueryStr = new StringBuilder();
                    	toqueryStr.append("AssetServer[@resourceId=\"").append(resourceId).append("\"].asset{@resourceId}");
                    	ICMSEntity assetEntityTmp = cmsClient.getSingleEntity(toqueryStr.toString(), context);
                    	if(null == assetEntityTmp){
                    		LOG.DEBUG(CMSUpdate.class, "assetServer creation successfully,re-linked to asset :"+assetid);
                        	cmsClient.createRelationship(assetServer, "asset", assetEntity, context);
                        	return true;
                    	}else if(assetEntityTmp.getFieldValue("resourceId").toString().equalsIgnoreCase(assetid)){
                    		return true;
                    	}else{
                    		LOG.DEBUG(CMSUpdate.class, "assetServer creation failed,asset serial has changed ,need to manually verify :"+assetid);
                        	return false;
                    	}
                    	
                    }
                }else{
                	LOG.DEBUG(CMSUpdate.class, "Created AssetServer on asset: " + assetid);
                    Counters.CMSUpdates.increment();
                    return true;
                }
                
                
            } else {
                LOG.ERROR(CMSUpdate.class, "Skipped creating asset entity Asset entity or serial not found: " +
                    assetid);
                Counters.CMSErrors.increment();
            }
        } catch (Exception e) {
            LOG.ERROR(CMSUpdate.class, "Error adding AssetServer:Asset relationship for asset: " + assetid + " : "+e.getMessage());
            Counters.CMSFailures.increment();
        }
        return false;
    }
    
    
    public static boolean sddzAddAssetServer(String assetid, String user) {
        try {
        	
            CMSClientContext context = buildContext(user, "Adding AssetServer Entity");
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();

            StringBuilder toqueryStr = new StringBuilder();
            toqueryStr.append("Asset[@resourceId=\"");
            toqueryStr.append(StateServerUtil.getCMSId(assetid));
            toqueryStr.append("\"]");
            ICMSEntity assetEntity = cmsClient.getSingleEntity(toqueryStr.toString(), context);
            ICMSEntity assetServerOld = sddzGetAssetServer(assetid);
        	if(null != assetServerOld ){
        		if(StringUtils.containsIgnoreCase((String)assetServerOld.getFieldValue("resourceId"), (String)assetEntity.getFieldValue(StateConstants.SERIAL))){
        			LOG.DEBUG(CMSUpdate.class, "sddz assetServer already exists");
            		return true;
        		}else{
        			LOG.DEBUG(CMSUpdate.class, "sddz S/N changed, need to update S/N for old assetServer");
        			String resourceId = ASSET_SERVER_RESOURCEID_PREFIX + (String) assetEntity.getFieldValue(StateConstants.SERIAL);
        			assetServerOld.setFieldValue("resourceId", resourceId);
        			cmsClient.updateEntity(assetServerOld, context);
        			return true;
        		}
        	}
            if (assetEntity != null && assetEntity.hasField(StateConstants.SERIAL)) {
                String resourceId = ASSET_SERVER_RESOURCEID_PREFIX + (String) assetEntity.getFieldValue(StateConstants.SERIAL);
                AssetServer assetServerEntity = new AssetServer();
                assetServerEntity.setType(TypeEnum.EV_bm);
                assetServerEntity.setResourceId(resourceId);
                assetServerEntity.setHealthState(HealthStateEnum.EV_probation);
                try {
                	cmsClient.createRelationship(assetServerEntity, "asset", assetEntity, context);
				} catch (Exception e) {
					LOG.ERROR(CMSUpdate.class, "sddz Exception happpens when AssetServer creation :"+assetid+","+e.getMessage());
				}
                // double check assetServer creation result
                if(null == sddzGetAssetServer(assetid)){
                	LOG.DEBUG(CMSUpdate.class, "sddz no linked assetServer for asset after creation:"+assetid);
                	toqueryStr = new StringBuilder();
                    toqueryStr.append("AssetServer[@resourceId=\"").append(resourceId).append("\"]");
                    ICMSEntity assetServer = cmsClient.getSingleEntity(toqueryStr.toString(), context);
                    if(null == assetServer){
                    	LOG.DEBUG(CMSUpdate.class, "sddz assetServer creation failed for :"+assetid);
                    	return false;
                    }else{
                    	toqueryStr = new StringBuilder();
                    	toqueryStr.append("AssetServer[@resourceId=\"").append(resourceId).append("\"].asset{@resourceId}");
                    	ICMSEntity assetEntityTmp = cmsClient.getSingleEntity(toqueryStr.toString(), context);
                    	if(null == assetEntityTmp){
                    		LOG.DEBUG(CMSUpdate.class, "sddz assetServer creation successfully,re-linked to asset :"+assetid);
                        	cmsClient.createRelationship(assetServer, "asset", assetEntity, context);
                        	return true;
                    	}else if(assetEntityTmp.getFieldValue("resourceId").toString().equalsIgnoreCase(assetid)){
                    		return true;
                    	}else{
                    		LOG.DEBUG(CMSUpdate.class, "sddz assetServer creation failed,asset serial has changed ,need to manually verify :"+assetid);
                        	return false;
                    	}
                    	
                    }
                }else{
                	LOG.DEBUG(CMSUpdate.class, "sddz Created AssetServer on asset: " + assetid);                    
                    return true;
                }
                
                
            } else {
                LOG.ERROR(CMSUpdate.class, "sddz Skipped creating asset entity Asset entity or serial not found: " +
                    assetid);                
            }
        } catch (Exception e) {
            LOG.ERROR(CMSUpdate.class, "sddz Error adding AssetServer:Asset relationship for asset: " + assetid + " : "+e.getMessage());            
        }
        return false;
    }
    
    public static void deleteRackAssetServers(String rackid, String user) 
        throws Exception {
        try {
            EntityResult assets = StateServer.getInstance().assets(rackid,
                true, StateServer.SOURCE.CMS);
            if (assets != null && assets.getResult() != null) {
                for (Entity asset: assets.getResult()) {
                    deleteAssetServerAndRelationship(asset.getName(), user);
                }
            } else {
                LOG.DEBUG(CMSUpdate.class, 
                    "No assets found to delete assetserver in rack: " + rackid);
            }
        } catch (Exception e) {
            final String err = "Error deleting Asset Servers from cms for: " + 
                rackid + " : " + e.getMessage();
            LOG.ERROR(CMSUpdate.class, err);
            Counters.CMSFailures.increment();
            throw new StateException(err, e);
        }
    }

    public static void deleteAssetServerAndRelationship(String assetid, String user) 
        throws Exception {
        try {
            CMSClientContext context = buildContext(user, "Deleting Asset Server Entity");
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
            String assetServerResourceId = null;

            StringBuilder toqueryStr = new StringBuilder();
            toqueryStr.append("Asset[@resourceId=\"");
            toqueryStr.append(StateServerUtil.getCMSId(assetid));
            toqueryStr.append("\"]");
            ICMSEntity assetEntity = cmsClient.getSingleEntity(toqueryStr.toString(), context);

            StringBuilder fromqueryStr = new StringBuilder();
            fromqueryStr.append("Asset[@resourceId=\"");
            fromqueryStr.append(StateServerUtil.getCMSId(assetid));
            fromqueryStr.append("\"]");
            fromqueryStr.append(".asset!AssetServer[@type=\"bm\"]");
            ICMSEntity assetServerEntity = cmsClient.getSingleEntity(fromqueryStr.toString(), context);

            if (assetEntity == null) {
                Counters.CMSErrors.increment();
                throw new Exception("Asset not found: " + assetid);
            } 
            if (assetServerEntity == null) {
                LOG.DEBUG(CMSUpdate.class, "Asset Server entity not found: " + assetid);
            } else {
                assetServerResourceId = null;
                if (assetServerEntity.hasField("resourceId")) {
                    assetServerResourceId = (String) assetServerEntity.getFieldValue("resourceId");
                }
                cmsClient.deleteRelationship(assetServerEntity, "asset", assetEntity, context);
                LOG.DEBUG(CMSUpdate.class,
                    "Successfully deleted Relationship from Asset Server to Asset: " + assetid);
                Counters.CMSUpdates.increment();
            }

            if (assetServerResourceId != null) {
                deleteAssetServerEntity(assetServerResourceId, user);
            }
        } catch (Exception e) {
            final String err = "Error deleting Asset Server entity from cms: " + assetid +
                " : " + e.getMessage();
            LOG.ERROR(CMSUpdate.class, err);
            Counters.CMSFailures.increment();
            throw new StateException(err, e);
        }
    }

    public static void deleteAssetServerEntity(String resourceId, String user) 
        throws Exception {
        try {
            CMSClientContext context = buildContext(user, "Deleting Asset Server Entity");
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();

            StringBuilder queryStr = new StringBuilder();
            queryStr.append("AssetServer[@resourceId=\"");
            queryStr.append(resourceId).append("\"]");
            ICMSEntity assetServerEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
            if (assetServerEntity == null) {
                Counters.CMSErrors.increment();
                throw new Exception("Asset Server not found: " + resourceId);
            }
            cmsClient.deleteEntity(assetServerEntity, context);
            LOG.INFO(CMSUpdate.class,
                "Successfully deleted Asset Server entity from cms with resourceId: " + resourceId);
            Counters.CMSUpdates.increment();
        } catch (Exception e) {
            final String err = "Error deleting Asset Server entity from cms with resourceId: " +
                resourceId + " : " + e.getMessage();
            LOG.ERROR(CMSUpdate.class, err);
            Counters.CMSFailures.increment();
            throw new StateException(err, e);
        }
    }
    
    public static void deleteAssetServer(String assetid, String user) 
        throws Exception {
        try {
            CMSClientContext context = buildContext(user, "Deleting Asset Server Entity");
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();

            StringBuilder queryStr = new StringBuilder();
            queryStr.append("Asset[@resourceId=\"");
            queryStr.append(assetid).append("\"].asset!AssetServer[@type=\"bm\"]");
            ICMSEntity assetServerEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
            if (assetServerEntity != null) {
                cmsClient.deleteEntity(assetServerEntity, context);
                LOG.DEBUG(CMSUpdate.class,
                    "Successfully deleted Asset Server entity from cms for asset: " + assetid);
                Counters.CMSUpdates.increment();
            } else {
                LOG.DEBUG(CMSUpdate.class,
                    "No Asset Server entity found: " + assetid);
            }
        } catch (Exception e) {
            final String err = "Error deleting Asset Server entity from cms for asset: " +
                    assetid + " : " + e.getMessage();
            LOG.ERROR(CMSUpdate.class, err);
            Counters.CMSFailures.increment();
            throw new StateException(err, e);
        }
    }
    
    public static void deleteInterfaces(String assetId, String user) 
        throws Exception {
        try {
            CMSClientContext context = buildContext(user, "Deleting Interfaces");
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
            StringBuilder fromqueryStr = new StringBuilder();
            fromqueryStr.append("Asset[@resourceId=\"");
            fromqueryStr.append(StateServerUtil.getCMSId(assetId));
            fromqueryStr.append("\"]");
            fromqueryStr.append(".asset!AssetServer[@type=\"bm\"]");
            ICMSEntity assetServerEntity = cmsClient.getSingleEntity(fromqueryStr.toString(), context);
                
            if (assetServerEntity != null) {
                StringBuilder toqueryStr = new StringBuilder();
                toqueryStr.append("AssetServer[@_oid=\"");
                toqueryStr.append(assetServerEntity.getFieldValue("_oid"));
                toqueryStr.append("\"]");
                toqueryStr.append(".networkControllers");
                List<GenericCMSEntity> networkControllers = cmsClient.getEntities(toqueryStr.toString(), context);                    
                if (networkControllers != null && networkControllers.size() > 0) {
                    for (GenericCMSEntity nc : networkControllers) {
                        cmsClient.deleteRelationship(assetServerEntity, "networkControllers", nc, context);
                        LOG.DEBUG(CMSUpdate.class, "Successfully deleted interface:"+ nc.get_id() +" for asset: " + assetId);
                        Counters.CMSUpdates.increment();
                    }
                } else {
                    LOG.DEBUG(CMSUpdate.class, "No interfaces found to delete for asset: " + assetId);
                }   
            }
    			
        } catch(Exception e) {
            final String err = "Error deleting interfaces for asset: " + 
                assetId + " : " + e.getMessage();
            LOG.ERROR(CMSUpdate.class, err);
            Counters.CMSFailures.increment();
            throw new StateException(err, e);
    	}
    }

    public static void removeSkuRelationships(String assetid, String user) 
        throws Exception {
        try {
            CMSClientContext context = buildContext(user, "Removing sku relationship from assetserver");
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();

            StringBuilder fromqueryStr = new StringBuilder();
            fromqueryStr.append("Asset[@resourceId=\"");
            fromqueryStr.append(StateServerUtil.getCMSId(assetid));
            fromqueryStr.append("\"]");
            fromqueryStr.append(".asset!AssetServer[@type=\"bm\"]");
            ICMSEntity assetServerEntity = cmsClient.getSingleEntity(fromqueryStr.toString(), context);

            StringBuilder toqueryStr = new StringBuilder();
            toqueryStr.append("Asset[@resourceId=\"");
            toqueryStr.append(StateServerUtil.getCMSId(assetid));
            toqueryStr.append("\"]");
            toqueryStr.append(".asset!AssetServer.configuredTo");
            ICMSEntity skuEntity = cmsClient.getSingleEntity(toqueryStr.toString(), context);

            if (skuEntity == null) {
                LOG.DEBUG(CMSUpdate.class,
                    "Asset sku config entity not found: " + assetid);
            } else if (assetServerEntity == null) {
                LOG.DEBUG(CMSUpdate.class,
                    "Asset server entity not found: " + assetid);
            } else {
                cmsClient.deleteRelationship(assetServerEntity, "configuredTo", skuEntity, context);
                LOG.DEBUG(CMSUpdate.class,
                    "Successfully deleted sku relation from Asset Server: " + assetid);
                Counters.CMSUpdates.increment();
            }
        } catch (Exception e) {
            final String err = "Error removing sku relationship for asset: " + 
                assetid + " : " +e.getMessage();
            LOG.ERROR(CMSUpdate.class, err);
            Counters.CMSFailures.increment();
            throw new StateException(err, e);
        }
    }
    
    
    public static void removeNodeLomRelationship(String assetid, String user) 
        throws Exception {
        try {
            CMSClientContext context = buildContext(user, "Removing nodelom relationship from assetserver");
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();

            StringBuilder fromqueryStr = new StringBuilder();
            fromqueryStr.append("Asset[@resourceId=\"");
            fromqueryStr.append(StateServerUtil.getCMSId(assetid));
            fromqueryStr.append("\"]");
            fromqueryStr.append(".asset!AssetServer[@type = \"bm\"]");
            ICMSEntity fromEntity = cmsClient.getSingleEntity(fromqueryStr.toString(), context);
            
            if (fromEntity == null) {
                Counters.CMSErrors.increment();
                throw new Exception("Asset Server not found: " + assetid);
            }
            
            StringBuilder toqueryStr = new StringBuilder();
            toqueryStr.append("Asset[@resourceId=\"");
            toqueryStr.append(StateServerUtil.getCMSId(assetid));
            toqueryStr.append("\"]");
            toqueryStr.append(".asset!AssetServer.lom");
            ICMSEntity toEntity = cmsClient.getSingleEntity(toqueryStr.toString(), context);

            if (toEntity == null) {
                LOG.DEBUG(CMSUpdate.class,
                    "Asset NodeLom entity not found: " + assetid);
                //deletes the lom field if it references to a null object
                cmsClient.deleteSingleField(fromEntity, "lom", context); 
            } else {
                cmsClient.deleteRelationship(fromEntity, "lom", toEntity, context);
                if (toEntity.hasField("_oid")) {
                    String nodelom_oid = (String) toEntity.getFieldValue("_oid");
                    deleteNodeLom(nodelom_oid, user);
                }
                LOG.DEBUG(CMSUpdate.class,
                    "Successfully deleted nodelom relationship from Asset Server entity from cms: " + assetid);
            }
            Counters.CMSUpdates.increment();
        } catch (Exception e) {
            final String err = "Error removing nodelom relationship for asset: " + 
                assetid + " : " + e.getMessage();
            LOG.ERROR(CMSUpdate.class, err);
            Counters.CMSFailures.increment();
            throw new StateException(err, e);
        }
    }
    
    
    
    public static void sddzRemoveNodeLomRelationship(String assetid, String user) 
            throws Exception {
            try {
                CMSClientContext context = buildContext(user, "Removing nodelom relationship from assetserver");
                CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();

                StringBuilder fromqueryStr = new StringBuilder();
                fromqueryStr.append("Asset[@resourceId=\"");
                fromqueryStr.append(StateServerUtil.getCMSId(assetid));
                fromqueryStr.append("\"]");
                fromqueryStr.append(".asset!AssetServer[@type = \"bm\"]");
                ICMSEntity fromEntity = cmsClient.getSingleEntity(fromqueryStr.toString(), context);
                
                if (fromEntity == null) {                    
                    throw new Exception("sddz Asset Server not found: " + assetid);
                }
                
                StringBuilder toqueryStr = new StringBuilder();
                toqueryStr.append("Asset[@resourceId=\"");
                toqueryStr.append(StateServerUtil.getCMSId(assetid));
                toqueryStr.append("\"]");
                toqueryStr.append(".asset!AssetServer.lom");
                ICMSEntity toEntity = cmsClient.getSingleEntity(toqueryStr.toString(), context);

                if (toEntity == null) {
                    LOG.DEBUG(CMSUpdate.class,
                        "sddz Asset NodeLom entity not found: " + assetid);
                    //deletes the lom field if it references to a null object
                    cmsClient.deleteSingleField(fromEntity, "lom", context); 
                } else {
                    cmsClient.deleteRelationship(fromEntity, "lom", toEntity, context);
                    if (toEntity.hasField("_oid")) {
                        String nodelom_oid = (String) toEntity.getFieldValue("_oid");
                        sddzDeleteNodeLom(nodelom_oid, user);
                    }
                    LOG.DEBUG(CMSUpdate.class,
                        "sddz Successfully deleted nodelom relationship from Asset Server entity from cms: " + assetid);
                }                
            } catch (Exception e) {
                final String err = "sddz Error removing nodelom relationship for asset: " + 
                    assetid + " : " + e.getMessage();
                LOG.ERROR(CMSUpdate.class, err);                
                throw new StateException(err, e);
            }
        }
    
    public static void unregisterAssetModel(final String assetid, boolean removeFD, 
        String user, final String target) throws Exception {
        try {
            CMSClientContext context = buildContext(user, "Unregistering Asset");
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("Asset[@resourceId=\"");
            queryStr.append(StateServerUtil.getCMSId(assetid));
            queryStr.append("\"]");
            queryStr.append(".asset!AssetServer[@type=\"bm\"]");
            ICMSEntity entity = cmsClient.getSingleEntity(queryStr.toString(), context);
            // Ok if asset server is not found during unregistration
            if (entity == null) {
                return;
            }

            if (Validator.isRack(target)){
                cmsClient.deleteSingleField(entity, StateConstants.HEALTH, context);
                entity.setFieldValue(StateConstants.HEALTH_STATE, HealthStateEnum.EV_probation);
            }
            if (removeFD) {
                cmsClient.deleteSingleField(entity, "faultDomain", context);
            }
                
            cmsClient.updateEntity(entity, context);
            cmsClient.deleteSingleField(entity, StateConstants.MEMORY, context);
            cmsClient.deleteSingleField(entity, "rootDiskWwn", context);
            cmsClient.deleteSingleField(entity, "rootDiskSerialNumber", context);
            cmsClient.deleteSingleField(entity, "bios", context);
            cmsClient.deleteSingleField(entity, StateConstants.BMC, context);
            cmsClient.deleteSingleField(entity, "disk", context);
            cmsClient.deleteSingleField(entity, "raidController", context);
            cmsClient.deleteSingleField(entity, "processor", context);
                
            removeNodeLomRelationship(assetid, user);
            removeSkuRelationships(assetid, user);
            deleteInterfaces(assetid, user);
            LOG.DEBUG(CMSUpdate.class, "Successfully updated registered asset attributes to null for asset: " +
                assetid);
            Counters.CMSUpdates.increment();
        } catch (Exception e) {
            final String err = "Error unregistering Asset attributes for asset: " + 
                assetid + " : " + e.getMessage();
            LOG.ERROR(CMSUpdate.class, err);
            Counters.CMSFailures.increment();
            throw new StateException(err, e);
        }
    }
    
	public static void createNode(String ip, String fqdn, String assetid, 
        String user) throws Exception {
        ICMSEntity networkaddress = getNetworkAddress(ip, user);
        if (networkaddress == null) {
            networkaddress = createNetworkAddress(ip, user);
        }
	
        if (!isNodePresent(ip, user) && 
            networkaddress != null && 
            networkaddress.hasField("_oid")) {
            String networkoid = (String) networkaddress.getFieldValue("_oid");
            createNodeLom(ip, user, fqdn, networkoid, assetid);
		}
	}
	
	public static void sddzCreateNode(String ip, String fqdn, String assetid, 
        String user) throws Exception {
        ICMSEntity networkaddress = sddzGetNetworkAddress(ip, user);
        if (networkaddress == null) {
            networkaddress = sddzCreateNetworkAddress(ip, user);
        }
	
        if (!sddzIsNodePresent(ip, user) && 
            networkaddress != null && 
            networkaddress.hasField("_oid")) {
            String networkoid = (String) networkaddress.getFieldValue("_oid");
            sddzCreateNodeLom(ip, user, fqdn, networkoid, assetid);
		}
	}
	
	
	public static void updateNode(String ip,String fqdn,String assetid,String user) throws Exception {
		ICMSEntity networkaddress = getNetworkAddress(ip, user);
        if (networkaddress == null) {
            networkaddress = createNetworkAddress(ip, user);
        }
        if(networkaddress != null && networkaddress.hasField("_oid")){
        	updateNodeLom(ip,user,fqdn, networkaddress,assetid);
        }
	}
	
	public static void sddzUpdateNode(String ip,String fqdn,String assetid,String user) throws Exception {
		ICMSEntity networkaddress = sddzGetNetworkAddress(ip, user);
        if (networkaddress == null) {
            networkaddress = sddzCreateNetworkAddress(ip, user);
        }
        if(networkaddress != null && networkaddress.hasField("_oid")){
        	sddzUpdateNodeLom(ip,user,fqdn, networkaddress,assetid);
        }
	}
	
	
	private static ICMSEntity createNetworkAddress(String ip, String user) 
        throws Exception {
		try {
			CMSClientContext context = buildContext(user,
				"Creating new NetworkAddress Entity");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager()
				.getOnboardAuth();
			NetworkAddress newNetworkadd = new NetworkAddress();
			newNetworkadd.setResourceId(ip);
			newNetworkadd.setIpVersion(IpVersionEnum.EV_IPv4);
			newNetworkadd.setAddress(ip);
			ICMSEntity networkAddressEntity = cmsClient.createEntity(
					newNetworkadd, context);
			return networkAddressEntity;

		} catch (Exception e) {
            final String err = "Error createNetworkAddress entity for ip : " + 
                ip + " user: " + user + " : " + e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);
			Counters.CMSFailures.increment();
            throw new StateException(err, e);
		}
	}
	
	private static ICMSEntity sddzCreateNetworkAddress(String ip, String user) 
	        throws Exception {
		try {
			CMSClientContext context = buildContext(user,
				"Creating new NetworkAddress Entity");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager()
				.getSDDZOnboardAuth();
			NetworkAddress newNetworkadd = new NetworkAddress();
			newNetworkadd.setResourceId(ip);
			newNetworkadd.setIpVersion(IpVersionEnum.EV_IPv4);
			newNetworkadd.setAddress(ip);
			ICMSEntity networkAddressEntity = cmsClient.createEntity(
					newNetworkadd, context);
			return networkAddressEntity;

		} catch (Exception e) {
            final String err = "sddz Error createNetworkAddress entity for ip : " + 
                ip + " user: " + user + " : " + e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);			
            throw new StateException(err, e);
		}
	}
	
	private static void createNodeLom(String ip, String user, String fqdn,
        String network_oid, String assetid) throws Exception {
		try {
			CMSClientContext context = buildContext(user,
                "Creating new NodeLom Entity");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager()
                .getOnboardAuth();
			ICMSEntity fqdnEntity = getFqdnEntity(fqdn, user);
			if (fqdnEntity != null && fqdnEntity.hasField("_oid")) {
				String fqdn_oid = (String) fqdnEntity.getFieldValue("_oid");
				NodeLom nodelom = new NodeLom();
				nodelom.setResourceId(ip);
				NetworkAddress na = new NetworkAddress();
				na.set_id(network_oid);
				nodelom.addNetworkAddress(na);
				FQDN fqdnentity = new FQDN();
				fqdnentity.set_id(fqdn_oid);
				nodelom.setHostName(fqdnentity);
				nodelom.setFieldValue("macAddress", getLomMacAddress(assetid, user));
				ICMSEntity createdEntity = cmsClient.createEntity(nodelom, context);
				if (createdEntity != null && createdEntity.hasField("resourceId")) {
					if (createdEntity.getFieldValue("resourceId").equals(ip)) {
						LOG.DEBUG(CMSUpdate.class,
                            "Successfully createNodeLom for ip: " + ip );
					}
				}
			} else {
				Counters.CMSErrors.increment();
				throw new Exception("FQDN not found " + fqdn);
			}
		} catch (Exception e) {
            final String err = "Error createNodeLom entity for ip: " + 
                ip +" : " + e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);
			Counters.CMSFailures.increment();
            throw new StateException(err, e);
		}
	}
	
	
	private static void sddzCreateNodeLom(String ip, String user, String fqdn,
	        String network_oid, String assetid) throws Exception {
		try {
			CMSClientContext context = buildContext(user,
                "Creating new NodeLom Entity");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager()
                .getSDDZOnboardAuth();
			ICMSEntity fqdnEntity = sddzGetFqdnEntity(fqdn, user);
			if (fqdnEntity != null && fqdnEntity.hasField("_oid")) {
				String fqdn_oid = (String) fqdnEntity.getFieldValue("_oid");
				NodeLom nodelom = new NodeLom();
				nodelom.setResourceId(ip);
				NetworkAddress na = new NetworkAddress();
				na.set_id(network_oid);
				nodelom.addNetworkAddress(na);
				FQDN fqdnentity = new FQDN();
				fqdnentity.set_id(fqdn_oid);
				nodelom.setHostName(fqdnentity);
				nodelom.setFieldValue("macAddress", getLomMacAddress(assetid, user));
				ICMSEntity createdEntity = cmsClient.createEntity(nodelom, context);
				if (createdEntity != null && createdEntity.hasField("resourceId")) {
					if (createdEntity.getFieldValue("resourceId").equals(ip)) {
						LOG.DEBUG(CMSUpdate.class,
                            "Successfully createNodeLom for ip: " + ip );
					}
				}
			} else {
				Counters.CMSErrors.increment();
				throw new Exception("FQDN not found " + fqdn);
			}
		} catch (Exception e) {
            final String err = "Error createNodeLom entity for ip: " + 
                ip +" : " + e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);
			Counters.CMSFailures.increment();
            throw new StateException(err, e);
		}
	}
	
	private static void updateNodeLom(String ip, String user, String fqdn,
			ICMSEntity networkEntity, String assetid) throws Exception {
		try {
			CMSClientContext context = buildContext(user,
	                "updating the existing NodeLom Entity");
				CMSClient cmsClient = StateServer.getInstance().getCMSManager()
	                .getOnboardAuth();
				ICMSEntity nodelom = getNodeLom(ip);
				if(null == nodelom){
					throw new Exception("no node lom found for ip :"+ip+" when update node lom");
				}
				ICMSEntity fqdnEntity = getFqdnEntity(fqdn, user);
				
				List<GenericCMSEntity> networkaddress = getNodeLomNetworkAddress(ip,user);
				boolean addNetworkaddress = true;
				if(null != networkaddress && !networkaddress.isEmpty()){
					for(GenericCMSEntity netEntity : networkaddress){
						if(ip.equals(netEntity.getFieldValue("resourceId").toString())){
							addNetworkaddress = false;
						}
					}
				}
				
				if(null != fqdnEntity){
					nodelom.setFieldValue("hostName", fqdnEntity);
				}
				if(addNetworkaddress){
					nodelom.addFieldValue("networkAddress", networkEntity);
				}
				cmsClient.updateEntity(nodelom, context);
				LOG.DEBUG(CMSUpdate.class, "successfully update nodelom entity :"+nodelom.getFieldValue("_oid"));
		} catch (Exception e) {
			throw new Exception("fail to update node lom :"+ ip + ","+e.getMessage());
		}
	}
	
	
	private static void sddzUpdateNodeLom(String ip, String user, String fqdn,
			ICMSEntity networkEntity, String assetid) throws Exception {
		try {
			CMSClientContext context = buildContext(user, "updating the existing NodeLom Entity");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();				
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("NodeLom[@resourceId=\""+ip+"\"]");
			ICMSEntity nodelom = cmsClient.getSingleEntity(queryStr.toString(), context);
			if(null == nodelom){
				throw new Exception("sddz no node lom found for ip :"+ip+" when update node lom");
			}
			
			StringBuilder toqueryStr = new StringBuilder();
            toqueryStr.append("FQDN[@resourceId=\"");
            toqueryStr.append(StateServerUtil.getCMSId(fqdn));
            toqueryStr.append("\"]");
            ICMSEntity fqdnEntity = cmsClient.getSingleEntity(toqueryStr.toString(), context);
							
			StringBuffer query = new StringBuffer();
			query.append("NodeLom[@resourceId=\"").append(ip).append("\"].networkAddress{@resourceId}");				
            List<GenericCMSEntity> networkaddress = cmsClient.getEntities(query.toString(), context);
            
			boolean addNetworkaddress = true;
			if(null != networkaddress && !networkaddress.isEmpty()){
				for(GenericCMSEntity netEntity : networkaddress){
					if(ip.equals(netEntity.getFieldValue("resourceId").toString())){
						addNetworkaddress = false;
					}
				}
			}
			
			if(null != fqdnEntity){
				nodelom.setFieldValue("hostName", fqdnEntity);
			}
			if(addNetworkaddress){
				nodelom.addFieldValue("networkAddress", networkEntity);
			}
			cmsClient.updateEntity(nodelom, context);
			LOG.DEBUG(CMSUpdate.class, "sddz successfully update nodelom entity :"+nodelom.getFieldValue("_oid"));
		} catch (Exception e) {
			throw new Exception("sddz fail to update node lom :"+ ip + ","+e.getMessage());
		}
	}
	
	private static List<GenericCMSEntity> getNodeLomNetworkAddress(String ip,String user){
		try {
			StringBuffer query = new StringBuffer();
			query.append("NodeLom[@resourceId=\"").append(ip).append("\"].networkAddress{@resourceId}");
			CMSClientContext context = buildContext(user, "get nodelom networkaddress");
            context.setConsistentPolicy(CMSConsistentPolicy.SECONDARY_PREFERRED);
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
            List<GenericCMSEntity> networkaddress = cmsClient.getEntities(query.toString(), context);
            return networkaddress;
		} catch (Exception e) {
			LOG.ERROR(CMSUpdate.class, "get networkaddress of nodelom error");
		}
		return null;
	}
	
	public static boolean deleteSkuConfiguration(final String resourceid, 
        final String user) {
	    boolean success = false;
        try {
            CMSClientContext context = buildContext(user, "Deleting SkuConfiguration Entity");
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();

            StringBuilder queryStr = new StringBuilder();
            queryStr.append("SkuConfiguration[@resourceId=\"");
            queryStr.append(resourceid).append("\"]");
            ICMSEntity skuConfigurationEntity = cmsClient.getSingleEntity(queryStr.toString(), context);

            if (skuConfigurationEntity != null) {
            	String serverHWModel = null;
            	try {
            		serverHWModel = skuConfigurationEntity.getFieldValue("supportedBy").toString();
            	}catch(Exception ignore) {}
            	if(StringUtils.isNotBlank(serverHWModel)) {
            		JsonParser jsonParser = new JsonParser();
					JsonObject obj = jsonParser.parse(serverHWModel).getAsJsonObject();
            		StringBuilder queryStr2 = new StringBuilder();
                    queryStr2.append("ServerHWModel[@_oid=\"");
                    queryStr2.append(obj.get("_oid").getAsString()).append("\"]");
                    ICMSEntity serverHWModelEntity = cmsClient.getSingleEntity(queryStr2.toString(), context);
                    if (serverHWModelEntity != null) {
                    	cmsClient.deleteEntity(serverHWModelEntity, context);
                        LOG.INFO(CMSUpdate.class,
                            "Successfully deleted serverHWModelEntity from cms with resourceId: " + serverHWModel);
                    }
            	}
                cmsClient.deleteEntity(skuConfigurationEntity, context);
                LOG.INFO(CMSUpdate.class,
                    "Successfully deleted skuConfigurationEntity from cms with resourceId: " + resourceid);
                success = true;
                Counters.CMSUpdates.increment();
            } else {
                LOG.ERROR(CMSUpdate.class,
                    "No skuConfigurationEntity found with resourceId: " + resourceid);
                Counters.CMSErrors.increment();
            }
        } catch (Exception e) {
            LOG.ERROR(CMSUpdate.class, 
                "Error deleting SkuConfiguration from cms with resourceId: " +
                resourceid + " : " + e.getMessage());
            Counters.CMSFailures.increment();
        }
        return success;
    }
	
	public static boolean deleteResourceGroup(final String resourceid, 
        final String user) {
	    boolean success = false;
        try {
            CMSClientContext context = buildContext(user, "Deleting resource group Entity");
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getReparoAuth();

            StringBuilder queryStr = new StringBuilder();
            queryStr.append("ResourceGroup[@resourceId=\"");
            queryStr.append(resourceid).append("\"]");
            ICMSEntity resourceGroupEntity = cmsClient.getSingleEntity(queryStr.toString(), context);

            if (resourceGroupEntity != null) {
                cmsClient.deleteEntity(resourceGroupEntity, context);
                LOG.DEBUG(CMSUpdate.class,
                    "Successfully deleted resource group entity from cms with resourceId: " + resourceid);
                success = true;
                Counters.CMSUpdates.increment();
            } else {
                LOG.ERROR(CMSUpdate.class,
                    "No resource group entity found with resourceId: " + resourceid);
                Counters.CMSErrors.increment();
            }
        } catch (Exception e) {
            LOG.ERROR(CMSUpdate.class, 
                "Error deleting resource group entity from cms with resourceId: " +
                resourceid + " : " + e.getMessage());
            Counters.CMSFailures.increment();
        }
        return success;
    }
	
	public static boolean createResourceGroup(final String resourceGroupName, 
        final String managerdl, final String user) {
	    boolean success = false;
	    ICMSEntity accountEntity = null;
        try {
            CMSClientContext context = buildContext(user,
                    "Creating a new resource group");
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getReparoAuth();
            //Get Account Details
            StringBuilder toqueryStr = new StringBuilder();
            toqueryStr.append("Account[@resourceId=\"");
            toqueryStr.append(PaasContext.getProperty("ctx.reparo.account", "265-stratus"));
            toqueryStr.append("\"]");
            accountEntity = cmsClient.getSingleEntity(toqueryStr.toString(), context);
            Validate.isTrue(accountEntity != null, "Unable to find the account in CMS");
            Account account = new Account();
            account.set_id(accountEntity.getFieldValue("_oid").toString());
            
            //Refer Account to Resource Group
            ResourceGroup resourceGroupEntity = new ResourceGroup();
            resourceGroupEntity.setResourceId(resourceGroupName);
            resourceGroupEntity.setManagedBy(managerdl);
            resourceGroupEntity.setType(PaasContext.getProperty("cms.resourcegroup.name", "Portus"));
            resourceGroupEntity.setResourceOwner(PaasContext.getProperty("cms.reparo.username"));
            resourceGroupEntity.setHealthState(HealthStateEnum.EV_healthy);
            resourceGroupEntity.setAccount(account);
           
            cmsClient.createEntity(resourceGroupEntity, context);
            success = true;
            Counters.CMSUpdates.increment();
        } catch (Exception e) {
            LOG.ERROR(CMSUpdate.class,
                "Error creating resource group entity for: " + resourceGroupName);
            Counters.CMSFailures.increment();
        }
        return success;
	}
	
	public static boolean updateNSToRG(final String ipaddress, 
        final String resourceGroup, final String user) {
        ICMSEntity resourceGroupEntity = null;
        try {
            CMSClientContext context = buildContext(user,
                    "Creating a new resource group");
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getReparoAuth();
            
            //Get Resource Group
            StringBuilder toqueryStr = new StringBuilder();
            toqueryStr.append("ResourceGroup[@resourceId=\"");
            toqueryStr.append(resourceGroup);
            toqueryStr.append("\"]");
            resourceGroupEntity = cmsClient.getSingleEntity(toqueryStr.toString(), context);
            if (resourceGroupEntity == null) {
            	 LOG.ERROR(CMSUpdate.class, "Resource group not found " + resourceGroup);
                 Counters.CMSErrors.increment();
                return false;
            }
            ResourceGroup rg = new ResourceGroup();
            rg.set_id(resourceGroupEntity.getFieldValue("_oid").toString());
            
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("NodeServer[@resourceId=\"");
            queryStr.append(ipaddress).append("\"]");
            ICMSEntity serverEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
            Validate.isTrue(serverEntity != null, "Unable to find the ip value in CMS");
            NodeServer nodeServer = new NodeServer();
            nodeServer.set_id(serverEntity.getFieldValue("_oid").toString());
            nodeServer.addParentResourceGroup(rg);
            cmsClient.updateEntity(nodeServer, context);
            Counters.CMSUpdates.increment();
            return true;
        } catch (Exception e) {
            LOG.ERROR(CMSUpdate.class,
                String.format("Error creating node server %s to resource group %s relationship:", ipaddress,  resourceGroup));
            Counters.CMSFailures.increment();
        }
        return false;
    }
	
	public static String getLomMacAddress(String asset, String user) {
		String lomMac = null;
		List<GenericCMSEntity> interfacesList = getNetworkControllersOfAsset(user, asset);
		if ( interfacesList != null) {
			for (GenericCMSEntity entity : interfacesList) {
				if (!entity.hasField("ifIndex")) {
					lomMac = (String) entity.getFieldValue("macAddress");
				}
			}
		}
		return lomMac;
	}
	
	public static String sddzGetLomMacAddress(String asset, String user) {
		String lomMac = null;
		List<GenericCMSEntity> interfacesList = sddzGetNetworkControllersOfAsset(user, asset);
		if ( interfacesList != null) {
			for (GenericCMSEntity entity : interfacesList) {
				if (!entity.hasField("ifIndex")) {
					lomMac = (String) entity.getFieldValue("macAddress");
				}
			}
		}
		return lomMac;
	}
	
	private static ICMSEntity getFqdnEntity(String fqdn, String user) {
	    ICMSEntity fqdnEntity = null;
		try {

		    CMSClientContext context = buildContext(user, "Adding AssetServer Entity");
            context.setConsistentPolicy(CMSConsistentPolicy.PRIMARY);
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();

            StringBuilder toqueryStr = new StringBuilder();
            toqueryStr.append("FQDN[@resourceId=\"");
            toqueryStr.append(StateServerUtil.getCMSId(fqdn));
            toqueryStr.append("\"]");
            fqdnEntity = cmsClient.getSingleEntity(toqueryStr.toString(), context);
            return fqdnEntity;
		} catch (Exception e) {
		    LOG.ERROR(CMSUpdate.class, "Error getFqdnEntity for fqdn: " + fqdn);
		    Counters.CMSFailures.increment();
		}
		return fqdnEntity;
	}
	
	private static ICMSEntity sddzGetFqdnEntity(String fqdn, String user) {
	    ICMSEntity fqdnEntity = null;
		try {

		    CMSClientContext context = buildContext(user, "Adding AssetServer Entity");
            context.setConsistentPolicy(CMSConsistentPolicy.PRIMARY);
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();

            StringBuilder toqueryStr = new StringBuilder();
            toqueryStr.append("FQDN[@resourceId=\"");
            toqueryStr.append(StateServerUtil.getCMSId(fqdn));
            toqueryStr.append("\"]");
            fqdnEntity = cmsClient.getSingleEntity(toqueryStr.toString(), context);
            return fqdnEntity;
		} catch (Exception e) {
		    LOG.ERROR(CMSUpdate.class, "sddz Error getFqdnEntity for fqdn: " + fqdn);		    
		}
		return fqdnEntity;
	}
	
	private static boolean isNodePresent(String ip, String user) {
		boolean isPresent = false;
		try {
			CMSClientContext context = buildContext(user, "Searching for nodelom");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			            
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("NodeLom[@resourceId=\"");
			queryStr.append(StateServerUtil.getCMSId(ip));
			queryStr.append("\"]");
			ICMSEntity nodelomEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (nodelomEntity != null) {
				isPresent = true;
			}
		} catch (Exception oe) {
			LOG.ERROR(CMSUpdate.class, "Error checking isNodePresent for ip: " + ip);
		}
		return isPresent;
	}
	
	private static boolean sddzIsNodePresent(String ip, String user) {
		boolean isPresent = false;
		try {
			CMSClientContext context = buildContext(user, "Searching for nodelom");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();
			            
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("NodeLom[@resourceId=\"");
			queryStr.append(StateServerUtil.getCMSId(ip));
			queryStr.append("\"]");
			ICMSEntity nodelomEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (nodelomEntity != null) {
				isPresent = true;
			}
		} catch (Exception oe) {
			LOG.ERROR(CMSUpdate.class, "sddz Error checking isNodePresent for ip: " + ip);
		}
		return isPresent;
	}
	
	private static ICMSEntity getNetworkAddress(String ip, String user) 
        throws Exception {
		ICMSEntity networkAddressEntity = null;
		try {
			CMSClientContext context = buildContext(user,
					"Searching NetworkAddress");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager()
					.getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("NetworkAddress[@resourceId=\"");
			queryStr.append(StateServerUtil.getCMSId(ip));
			queryStr.append("\"]");
			networkAddressEntity = cmsClient.getSingleEntity(
					queryStr.toString(), context);
		} catch (Exception e) {
            final String err = "Error checking NetworkAddressPresent for ip : " + 
                ip + " : "+e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);
		    Counters.CMSFailures.increment();
            throw new StateException(err, e);
		}
		return networkAddressEntity;
	}
	
	private static ICMSEntity sddzGetNetworkAddress(String ip, String user) 
	        throws Exception {
		ICMSEntity networkAddressEntity = null;
		try {
			CMSClientContext context = buildContext(user,
					"Searching NetworkAddress");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager()
					.getSDDZOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("NetworkAddress[@resourceId=\"");
			queryStr.append(StateServerUtil.getCMSId(ip));
			queryStr.append("\"]");
			networkAddressEntity = cmsClient.getSingleEntity(
					queryStr.toString(), context);
		} catch (Exception e) {
            final String err = "sddz Error checking NetworkAddressPresent for ip : " + 
                ip + " : "+e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);		    
            throw new StateException(err, e);
		}
		return networkAddressEntity;
	}
	
	public static void deleteNodeLom(String nodeLom_oid, String user) 
        throws Exception {
        try {
            CMSClientContext context = buildContext(user,
                "Deleting nodelom entity");
            CMSClient cmsClient = StateServer.getInstance().getCMSManager()
                .getOnboardAuth();

            StringBuilder nodeLomQuery = new StringBuilder();
            nodeLomQuery.append("NodeLom[@_oid=\"");
            nodeLomQuery.append(StateServerUtil.getCMSId(nodeLom_oid));
            nodeLomQuery.append("\"]");

            ICMSEntity nodeLomEntity = cmsClient.getSingleEntity(
                nodeLomQuery.toString(), context);
            if (nodeLomEntity != null) {
                cmsClient.deleteEntity(nodeLomEntity, context);
            } else {
                LOG.DEBUG(CMSUpdate.class, "Nodelom entity not found to delete: " + nodeLom_oid);
            }
        } catch (Exception e) {
            final String err = "Error delete nodelom entity i cms for ip: " + 
                nodeLom_oid + " : " + e.getMessage();
            LOG.ERROR(CMSUpdate.class, err);
            Counters.CMSFailures.increment();
            throw new StateException(err, e);
        }
	}
	
	public static void sddzDeleteNodeLom(String nodeLom_oid, String user) 
	        throws Exception {
	        try {
	            CMSClientContext context = buildContext(user,
	                "Deleting nodelom entity");
	            CMSClient cmsClient = StateServer.getInstance().getCMSManager()
	                .getSDDZOnboardAuth();

	            StringBuilder nodeLomQuery = new StringBuilder();
	            nodeLomQuery.append("NodeLom[@_oid=\"");
	            nodeLomQuery.append(StateServerUtil.getCMSId(nodeLom_oid));
	            nodeLomQuery.append("\"]");

	            ICMSEntity nodeLomEntity = cmsClient.getSingleEntity(
	                nodeLomQuery.toString(), context);
	            if (nodeLomEntity != null) {
	                cmsClient.deleteEntity(nodeLomEntity, context);
	            } else {
	                LOG.DEBUG(CMSUpdate.class, "sddz Nodelom entity not found to delete: " + nodeLom_oid);
	            }
	        } catch (Exception e) {
	            final String err = "sddz Error delete nodelom entity i cms for ip: " + 
	                nodeLom_oid + " : " + e.getMessage();
	            LOG.ERROR(CMSUpdate.class, err);	            
	            throw new StateException(err, e);
	        }
		}
	
	public static void deleteNodeLomById(String resourceId, String user) 
	        throws Exception {
	        try {
	            CMSClientContext context = buildContext(user,
	                "Deleting nodelom entity");
	            CMSClient cmsClient = StateServer.getInstance().getCMSManager()
	                .getOnboardAuth();

	            StringBuilder nodeLomQuery = new StringBuilder();
	            nodeLomQuery.append("NodeLom[@resourceId=\"");
	            nodeLomQuery.append(resourceId);
	            nodeLomQuery.append("\"]");

	            ICMSEntity nodeLomEntity = cmsClient.getSingleEntity(
	                nodeLomQuery.toString(), context);
	            if (nodeLomEntity != null) {
	                cmsClient.deleteEntity(nodeLomEntity, context);
	            } else {
	                LOG.DEBUG(CMSUpdate.class, "Nodelom entity not found to delete: " + resourceId);
	            }
	        } catch (Exception e) {
	            final String err = "Error delete nodelom entity in cms for id: " + 
	            		resourceId + " : " + e.getMessage();
	            LOG.ERROR(CMSUpdate.class, err);
	            Counters.CMSFailures.increment();
	            throw new StateException(err, e);
	        }
		}
		     
	/**
	 * Create node lom to asset server relationship and return old lom ip if exists
	 * 
	 * @param lomip
	 * @param assetid
	 * @param user
	 * @return
	 * @throws Exception
	 */
	public static String createNodeLomtoAssetServerRelationship(String lomip,
        String assetid, String macAddress, String user) throws Exception {
        try {
        	String oldNodeLomIp = null;
            CMSClientContext context = buildContext(user,
                "Adding nodelome and assetserver relationship");
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardPrimaryAuth();
            ICMSEntity nodelomEntity = getNodeLom(lomip);
            StringBuilder fromAssetserverQuery = new StringBuilder();
            fromAssetserverQuery.append("Asset[@resourceId=\"");
            fromAssetserverQuery.append(StateServerUtil.getCMSId(assetid));
            fromAssetserverQuery.append("\"].asset!AssetServer[@type=\"bm\"]");
            ICMSEntity assetserverEntity = cmsClient.getSingleEntity(
                fromAssetserverQuery.toString(), context);
            
            if (nodelomEntity == null) {
                Counters.CMSErrors.increment();
                throw new Exception("Nodelom entity not found for ip: " + lomip);
            } 
            ICMSEntity assetEntity = getAssetFromNodelom(lomip,user);
            if(null != assetEntity){
            	if(!StringUtils.equalsIgnoreCase((String)assetEntity.getFieldValue("resourceId"),assetid)){
            		throw new Exception(String.format("lom %s is not dangling , associated with asset %s", lomip, assetEntity.getFieldValue("resourceId")));
            	}
            }
            if (assetserverEntity == null) {
                Counters.CMSErrors.increment();
                throw new Exception("Asset Server not found: " + assetid);
            }

            StringBuilder oldNodeLomQuery = new StringBuilder();
            oldNodeLomQuery.append("Asset[@resourceId=\"").append(assetid).append("\"].asset!AssetServer[@type=\"bm\"].lom");
            ICMSEntity oldNodeLomEntity = cmsClient.getSingleEntity(oldNodeLomQuery.toString(), context);
            if(oldNodeLomEntity != null) {
            	oldNodeLomIp = (String) oldNodeLomEntity.getFieldValue("resourceId");
            	if(oldNodeLomIp.equals(lomip)) {
            		return null;
            	}
            	else {
            		cmsClient.deleteRelationship(assetserverEntity, "lom", oldNodeLomEntity, context);
            		// after delete old nodelom, should also create relationship with the new nodelom 2017/8/1
            	}
            }
            
            cmsClient.createRelationship(assetserverEntity, "lom",
                nodelomEntity, context);
            if(StringUtils.isNotBlank(macAddress)) {
            	nodelomEntity.setFieldValue("macAddress", macAddress);
            	cmsClient.updateEntity(nodelomEntity, context);
            }
            LOG.DEBUG(CMSUpdate.class,
                "Successfully added Assetserver to nodelom relationship for asset: " + 
                assetid);
            Counters.CMSUpdates.increment();
            return oldNodeLomIp;
        } catch (Exception e) {
            final String err = "Error creating relationship between assetserver and nodelom for asset " + assetid + " : " + e.getMessage();
            LOG.ERROR(CMSUpdate.class, err);
            Counters.CMSFailures.increment();
            throw new StateException(err, e);
		}
       
	}
	
	
	
	public static String sddzCreateNodeLomtoAssetServerRelationship(String lomip,
	        String assetid, String macAddress, String user) throws Exception {
	        try {
	        	String oldNodeLomIp = null;
	            CMSClientContext context = buildContext(user,
	                "Adding nodelome and assetserver relationship");
	            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();
	            ICMSEntity nodelomEntity = sddzGetNodeLom(lomip);
	            StringBuilder fromAssetserverQuery = new StringBuilder();
	            fromAssetserverQuery.append("Asset[@resourceId=\"");
	            fromAssetserverQuery.append(StateServerUtil.getCMSId(assetid));
	            fromAssetserverQuery.append("\"].asset!AssetServer[@type=\"bm\"]");
	            ICMSEntity assetserverEntity = cmsClient.getSingleEntity(
	                fromAssetserverQuery.toString(), context);
	            
	            if (nodelomEntity == null) {	                
	                throw new Exception("sddz Nodelom entity not found for ip: " + lomip);
	            } 
	            ICMSEntity assetEntity = sddzGetAssetFromNodelom(lomip,user);
	            if(null != assetEntity){
	            	if(!StringUtils.equalsIgnoreCase((String)assetEntity.getFieldValue("resourceId"),assetid)){
	            		throw new Exception(String.format("lom %s is not dangling , associated with asset %s", lomip, assetEntity.getFieldValue("resourceId")));
	            	}
	            }
	            if (assetserverEntity == null) {	                
	                throw new Exception("sddz Asset Server not found: " + assetid);
	            }

	            StringBuilder oldNodeLomQuery = new StringBuilder();
	            oldNodeLomQuery.append("Asset[@resourceId=\"").append(assetid).append("\"].asset!AssetServer[@type=\"bm\"].lom");
	            ICMSEntity oldNodeLomEntity = cmsClient.getSingleEntity(oldNodeLomQuery.toString(), context);
	            if(oldNodeLomEntity != null) {
	            	oldNodeLomIp = (String) oldNodeLomEntity.getFieldValue("resourceId");
	            	if(oldNodeLomIp.equals(lomip)) {
	            		return null;
	            	}
	            	else {
	            		cmsClient.deleteRelationship(assetserverEntity, "lom", oldNodeLomEntity, context);
	            		// after delete old nodelom, should also create relationship with the new nodelom 2017/8/1
	            	}
	            }
	            
	            cmsClient.createRelationship(assetserverEntity, "lom",
	                nodelomEntity, context);
	            if(StringUtils.isNotBlank(macAddress)) {
	            	nodelomEntity.setFieldValue("macAddress", macAddress);
	            	cmsClient.updateEntity(nodelomEntity, context);
	            }
	            LOG.DEBUG(CMSUpdate.class,
	                "sddz Successfully added Assetserver to nodelom relationship for asset: " + 
	                assetid);	            
	            return oldNodeLomIp;
	        } catch (Exception e) {
	            final String err = "sddz Error creating relationship between assetserver and nodelom for asset " + assetid + " : " + e.getMessage();
	            LOG.ERROR(CMSUpdate.class, err);	            
	            throw new StateException(err, e);
			}
	       
		}
	
	public static ICMSEntity getAssetFromNodelom(String lomip,String user) throws Exception{
		StringBuilder query = new StringBuilder();
		query.append("NodeLom[@resourceId=\"");
		query.append(lomip);
		query.append("\"].lom!AssetServer.asset{@resourceId}");
		CMSClient cmsClient;
		cmsClient = StateServer.getInstance().getCMSManager().getOnboardPrimarySliceAuth();
		CMSClientContext context = buildContext(user,
                "Adding nodelome and assetserver relationship, check whether lomip :"+lomip+" dangling..");
        ICMSEntity assetEntity = cmsClient.getSingleEntity(
        		query.toString(), context);
        return assetEntity;
		
	}
	
	public static ICMSEntity sddzGetAssetFromNodelom(String lomip,String user) throws Exception{
		StringBuilder query = new StringBuilder();
		query.append("NodeLom[@resourceId=\"");
		query.append(lomip);
		query.append("\"].lom!AssetServer.asset{@resourceId}");
		CMSClient cmsClient;
		cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();
		CMSClientContext context = buildContext(user,
                "Adding nodelome and assetserver relationship, check whether lomip :"+lomip+" dangling..");
        ICMSEntity assetEntity = cmsClient.getSingleEntity(
        		query.toString(), context);
        return assetEntity;
		
	}
	
	public static void createDNSRecordEntity(String fqdn, String ip,
        String user) throws Exception {
        try {
            CMSClientContext context = buildContext(user,
                "Creating new DNSRecord Entity");
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
            if (getDnsrecord(fqdn, ip, context) == null) {
                ICMSEntity networkaddress = getNetworkAddress(ip, user);
                if (networkaddress == null || !networkaddress.hasField("_oid")) {
                    Counters.CMSErrors.increment();
                    throw new Exception("Network Address not found: " + ip);
                }
                ICMSEntity fqdnEntity = getFqdnEntity(fqdn, user);
                if (fqdnEntity != null) {
                    String fqdn_oid = (String) fqdnEntity.getFieldValue("_oid");
                    FQDN fqdnentity = new FQDN();
                    fqdnentity.set_id(fqdn_oid);
						
                    String network_oid = (String) networkaddress.getFieldValue("_oid");
                    NetworkAddress networkentity = new NetworkAddress();
                    networkentity.set_id(network_oid);
						
                    DNSRecord newDnsrecord = new DNSRecord();
                    newDnsrecord.setFqdn(fqdnentity);
                    newDnsrecord.setNetworkAddress(networkentity);
                    newDnsrecord.setType(com.ebay.cloud.reparo.cms.cmsmodel.DNSRecord.TypeEnum.EV_A);
                    if (fqdn.contains(".")) {
                        int indexval = fqdn.indexOf(".");
                        if (indexval > 0) {
                            newDnsrecord.setForwardZone(fqdn.substring(indexval+1));
                        }
                    }
                    newDnsrecord.setResourceId(fqdn + "-" + ip);
						
                    ICMSEntity dnsrecordEntity = cmsClient.createEntity(
                            newDnsrecord, context);
                    if (dnsrecordEntity != null && dnsrecordEntity.hasField("_oid")) {
                        LOG.DEBUG(CMSUpdate.class,
                            "Successfully created dnsrecord entity for fqdn-ip: "
                            + fqdn + "-" + ip);
                        Counters.CMSUpdates.increment();
                    } else {
                        Counters.CMSErrors.increment();
                        throw new Exception("DNSRecord not found for fqdn " + fqdn);
                    }
                } else {
                    LOG.DEBUG(CMSUpdate.class, 
                        "DNSRecord already exists for fqdn: " + fqdn);
                }
            } else {
                LOG.DEBUG(CMSUpdate.class, 
                    "DNSRecord already exists for fqdn-ip: " + fqdn +"-"+ip);
            }
        } catch (Exception e) {
            final String err = "Error creating new DNSRecord entity for fqdn-ip: " +
                fqdn + "-" + ip + " : " + e.getMessage();
            LOG.ERROR(CMSUpdate.class, err);
            Counters.CMSFailures.increment();
            throw new StateException(err, e);
        }
	}
	
	private static ICMSEntity getDnsrecord(String fqdn, String ip, CMSClientContext context) {
		String dnsRecord = fqdn + "-" + ip;
		ICMSEntity dnsrecordEntityList = null;
		try {
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("DNSRecord[@resourceId=\"");
			queryStr.append(StateServerUtil.getCMSId(dnsRecord));
			queryStr.append("\"]");
			dnsrecordEntityList = cmsClient.getSingleEntity(queryStr.toString(), context);
		} catch (Exception oe) {
			LOG.ERROR(CMSUpdate.class, oe, "Error checking dnsrecord: " + dnsRecord);
			Counters.CMSFailures.increment();
		}
		return dnsrecordEntityList;
	}
	
	public static void removeResourceCapability(String assetid, String user) 
        throws Exception {
        try {
            ICMSEntity srvEntity = getAssetServer(assetid);
            if (srvEntity == null) {
                Counters.CMSErrors.increment();
                throw new Exception("AssetServer not found: " + assetid);
            }
            CMSClientContext context = buildContext(user, "Deleting resource capability");
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
            cmsClient.deleteSingleField(srvEntity, "resourceCapabilities", context);
            LOG.DEBUG(CMSUpdate.class, 
                "Successfully removed resource capability for asset server");
            Counters.CMSUpdates.increment();
        } catch (Exception e) {
            final String err = "Error removing resource capability: " + 
                assetid + " : " + e.getMessage();
            LOG.ERROR(CMSUpdate.class, err);
            Counters.CMSFailures.increment();
            throw new StateException(err, e);
		}
	}
	
	public static CMSClientContext buildContext(String user, String msg) {
        CMSClientContext context = new CMSClientContext();
        context.setComment(user + "@ebay.com:reparo - " + msg);
        context.setUser(user);
        return context;
    }
    
	public static boolean connectPortToNetworkController(String port, String ifMac, String assetid, String user)
			throws Exception {
		try {
			CMSClientContext context = buildContext(user, "Register Asset flow-Connecting network controller to port");
			// retry to get port info
			context.setRetryCount(3);
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			ICMSEntity netController = getNetworkControllerOfAsset(assetid, ifMac);
			if (netController == null) {
				Counters.CMSErrors.increment();
				throw new Exception("Netcontroller not found: " + assetid);
			}
			try {
//				LOG.DEBUG(CMSUpdate.class, "NetowrkController json: " + netController);
//				boolean ifLink = true;
//				if (netController.hasField("ifLink")) {
//					ifLink = (Boolean) netController.getFieldValue("ifLink");
//				} else {
//					netController = cmsClient.getSingleEntity("NetworkController[@_oid=\"" + netController.get_id() + "\"]{*}", context);
//					if (netController==null) {
//						ifLink = false;
//					} else {
//						LOG.DEBUG(CMSUpdate.class, "NetowrkController json: " + netController);
//						if (netController.hasField("ifLink"))
//							ifLink = (Boolean) netController.getFieldValue("ifLink");
//					}
//				}
//				if (!ifLink)
//					return false;
			} catch (Exception e) {
				LOG.ERROR(CMSUpdate.class, e, "Failed to get ifLink from NetworkController.");
			}
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("NetworkController[@resourceId=\"" + ifMac + "\"].port{*}");
			ICMSEntity oldPortEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if(oldPortEntity != null) {
				String oldPort = (String) oldPortEntity.getFieldValue("resourceId");
				if(port.equals(oldPort)) {
					return true;
				}
				else {
					cmsClient.deleteRelationship(netController, "port", oldPortEntity, context);
				}
			}
			ICMSEntity portEntity = StateServer.getInstance().getNetworkPort(port);
			if (portEntity == null) {
				Counters.CMSErrors.increment();
				throw new Exception("PortEntity not found: " + port);
			}
			cmsClient.createRelationship(netController, "port", portEntity, context);
			LOG.DEBUG(CMSUpdate.class, "Successfully connected port " + port + " to network controller " + ifMac);
			Counters.CMSUpdates.increment();
			return true;
		} catch (Exception e) {
			final String err = "Error connecting port " + port + " to network controller " + ifMac + " : "
					+ e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);
			Counters.CMSFailures.increment();
			throw new StateException(err, e);
		}
	}
	
	
	public static boolean sddzConnectPortToNetworkController(String port, String ifMac, String assetid, String user)
			throws Exception {
		try {
			CMSClientContext context = buildContext(user, "Register Asset flow-Connecting network controller to port");
			// retry to get port info
			context.setRetryCount(3);
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();
			ICMSEntity netController = sddzGetNetworkControllerOfAsset(assetid, ifMac);
			if (netController == null) {				
				throw new Exception("Netcontroller not found: " + assetid);
			}
			
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("NetworkController[@resourceId=\"" + ifMac + "\"].port{*}");
			ICMSEntity oldPortEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if(oldPortEntity != null) {
				String oldPort = (String) oldPortEntity.getFieldValue("resourceId");
				if(port.equals(oldPort)) {
					return true;
				}
				else {
					cmsClient.deleteRelationship(netController, "port", oldPortEntity, context);
				}
			}
			ICMSEntity portEntity = StateServer.getInstance().sddzGetNetworkPort(port);
			if (portEntity == null) {				
				throw new Exception("sddz PortEntity not found: " + port);
			}
			cmsClient.createRelationship(netController, "port", portEntity, context);
			LOG.DEBUG(CMSUpdate.class, "sddz Successfully connected port " + port + " to network controller " + ifMac);			
			return true;
		} catch (Exception e) {
			final String err = "sddz Error connecting port " + port + " to network controller " + ifMac + " : "
					+ e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);			
			throw new StateException(err, e);
		}
	}
	
    public static boolean connectPortToVlan(String port, String vlan, String user) {
    	try {
            CMSClientContext context = buildContext(user, "Register Asset flow-Connecting port to vlan");
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
            ICMSEntity vlanEntity = getVlan(vlan, user);
            if (vlanEntity == null) {
                Counters.CMSErrors.increment();
                throw new Exception("Vlan not found: " + vlan);
            }
            ICMSEntity portEntity = getPort(port, user, context, cmsClient);
            if (portEntity == null) {
                Counters.CMSErrors.increment();
                throw new Exception("PortEntity not found: " + port);
            }
            cmsClient.createRelationship(vlanEntity, "networkPorts", portEntity, context);
            LOG.DEBUG(CMSUpdate.class, "Successfully connected port " + port + 
                " to vlan " + vlan);
            Counters.CMSUpdates.increment();
            return true;
        } catch (Exception e) {
            final String err = "Error connecting port " + port + " to vlan " +
                    vlan + " : " + e.getMessage();
            LOG.ERROR(CMSUpdate.class, err);
            Counters.CMSFailures.increment();
        }
        return false;
    }

    public static boolean connectPortToVlanbySourceIds(String portSourceId, String vlanSourceId, String user) {
    	try {
            CMSClientContext context = buildContext(user, "Register Asset flow-Connecting port to vlan");
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
            ICMSEntity vlanEntity =getVlanbySourceId(vlanSourceId, user, context, cmsClient) ;
            if (vlanEntity == null) {
                Counters.CMSErrors.increment();
                throw new Exception("Vlan not found: " + vlanSourceId);
            }
            ICMSEntity portEntity = getPortbySourceId(portSourceId, user, context, cmsClient) ;
            if (portEntity == null) {
                Counters.CMSErrors.increment();
                throw new Exception("PortEntity not found: " + portSourceId);
            }
            cmsClient.createRelationship(vlanEntity, "networkPorts", portEntity, context);
            LOG.DEBUG(CMSUpdate.class, "Successfully connected port " + portSourceId + 
                " to vlan " + vlanSourceId);
            Counters.CMSUpdates.increment();
            return true;
        } catch (Exception e) {
            final String err = "Error connecting port " + portSourceId + " to vlan " +
            		vlanSourceId + " : " + e.getMessage();
            LOG.ERROR(CMSUpdate.class, err);
            Counters.CMSFailures.increment();
        }
        return false;
    }
    
    private static ICMSEntity getPort(String port, String user, CMSClientContext context, CMSClient cmsClient) throws Exception {
    	return StateServer.getInstance().getNetworkPort(port);   
    }
    
    private static ICMSEntity getPortbySourceId(String port, String user, CMSClientContext context, CMSClient cmsClient) throws Exception {
    	StringBuilder queryStr = new StringBuilder();
        queryStr.append("NetworkPort[@sourceId=\""+port+"\"]");
        return cmsClient.getSingleEntity(queryStr.toString(), context);
    }
    
    private static ICMSEntity getVlan(String vlan, String user) throws Exception {
    	CMSClientContext context = buildContext(user, "Register Asset flow-Connecting network controller to port");
        CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
    	StringBuilder queryStr = new StringBuilder();
    	queryStr.append("Vlan[@resourceId=\""+vlan+"\"]");
        return cmsClient.getSingleEntity(queryStr.toString(), context);
    }
    
    private static ICMSEntity getVlanbySourceId(String vlanSourceId, String user, CMSClientContext context, CMSClient cmsClient) throws Exception {
    	StringBuilder queryStr = new StringBuilder();
    	queryStr.append("Vlan[@sourceId=\""+vlanSourceId+"\"]");
        return cmsClient.getSingleEntity(queryStr.toString(), context);
    }
    
	public static ICMSEntity getNetworkControllerOfAsset(String assetid, String ifMac) {
		ICMSEntity netController = null;
		try{
			CMSClientContext context = new CMSClientContext();
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\""+assetid+"\"].asset!AssetServer.networkControllers[@resourceId=\""+ifMac+"\"]");
			netController = cmsClient.getSingleEntity(queryStr.toString(), context);
		}catch(Exception e){
			LOG.ERROR(CMSUpdate.class, e, " Failed fetching network controllers for asset server: " + 
					assetid + " : "+e.getMessage());	
			Counters.CMSFailures.increment();
		}
		return netController;
	}
	
	public static ICMSEntity sddzGetNetworkControllerOfAsset(String assetid, String ifMac) {
		ICMSEntity netController = null;
		try{
			CMSClientContext context = new CMSClientContext();
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\""+assetid+"\"].asset!AssetServer.networkControllers[@resourceId=\""+ifMac+"\"]");
			netController = cmsClient.getSingleEntity(queryStr.toString(), context);
		}catch(Exception e){
			LOG.ERROR(CMSUpdate.class, e, "sddz Failed fetching network controllers for asset server: " + 
					assetid + " : "+e.getMessage());				
		}
		return netController;
	}

	public static ICMSEntity getFQDNonLOM(String lomIp){
		ICMSEntity fqdn = null;
		try{
			CMSClientContext context = new CMSClientContext();
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("NodeLom[@resourceId=\""+lomIp+"\"].hostName");
			fqdn = cmsClient.getSingleEntity(queryStr.toString(), context);
		}catch(Exception e){
			LOG.ERROR(CMSUpdate.class, e, " Failed fetching fqdn for lom ip " + lomIp +" : "+e.getMessage());
			Counters.CMSFailures.increment();
		}
		return fqdn;
	}

	public static void addReservedResource(String assetid, String rrName, String user) 
        throws Exception {
		try {
			CMSClientContext context = buildContext(user, "Adding asset server to reserved resource");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\""+assetid+"\"].asset!AssetServer[@type=\"bm\"]");
			ICMSEntity srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (srvEntity == null) {
				Counters.CMSErrors.increment();
				throw new Exception("Asset not found: " + assetid);
			}
			queryStr.setLength(0);
			queryStr.append("ReservedResources[@resourceId=\""+rrName+"\"]{*}");
			ICMSEntity rrEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (rrEntity == null) {
				Counters.CMSErrors.increment();
				throw new Exception("ReservedResource not found: " + rrName);
			}
			
			cmsClient.createRelationship(srvEntity, "reservedResources", rrEntity, context);
			LOG.INFO(CMSUpdate.class, "Successfully added Asset server for " +
                assetid + " to reserved resource: " + rrName);
			Counters.CMSUpdates.increment();
		} catch (Exception e) {
            final String err = "Error adding AssetServer for " + assetid + 
                " to reserved resource: " +rrName + " : " + e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);
			Counters.CMSFailures.increment();
            throw new StateException(err, e);
		}
	}
	
	public static void removeReservedResource(String assetid, String user) 
        throws Exception {
	    try {
	        CMSClientContext context = buildContext(user, "Deleting reserved resource - Decom rack");
	        CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();

	        StringBuilder reservedresourceQuery = new StringBuilder();
	        reservedresourceQuery.append("Asset[@resourceId=\"");
	        reservedresourceQuery.append(StateServerUtil.getCMSId(assetid));
	        reservedresourceQuery.append("\"].asset!AssetServer.reservedResources");
	        ICMSEntity reservedresourceEntity = cmsClient.getSingleEntity(
	            reservedresourceQuery.toString(), context);

	        StringBuilder AssetserverQuery = new StringBuilder();
	        AssetserverQuery.append("Asset[@resourceId=\"");
	        AssetserverQuery.append(StateServerUtil.getCMSId(assetid));
	        AssetserverQuery.append("\"].asset!AssetServer");
	        ICMSEntity assetserverEntity = cmsClient.getSingleEntity(
	            AssetserverQuery.toString(), context);

	        if (reservedresourceEntity == null) {
	            LOG.DEBUG(CMSUpdate.class, 
                    "Skipped removing reserved resources, no reserved resources found for asset :" + assetid);
	        } else if (assetserverEntity == null) {
                Counters.CMSErrors.increment();
	            throw new Exception("Asset Server not found: " + assetid);
	        } else {
	            cmsClient.deleteRelationship(assetserverEntity, 
                    "reservedResources", reservedresourceEntity, context);
	            Counters.CMSUpdates.increment();
	        }
	    } catch (Exception e) {
	        final String err = "Error deleting reserved resources for asset: " + 
                assetid + " : " + e.getMessage();
	        LOG.ERROR(CMSUpdate.class, err);
	        Counters.CMSFailures.increment();
            throw new StateException(err, e);
	    }
	}
	
	
	
	public static boolean updateLomInterfaceMac(String assetid, String oldMac, String newMac, String user){
		try {
			CMSClientContext context = buildContext(user, "update network controller with new macaddress");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\""+assetid+"\"].asset!AssetServer[@type=\"bm\"]");
			ICMSEntity srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			
			if (srvEntity == null) {
				return false;
			}else{
				ICMSEntity assetEntity = getAssetEntity(assetid);				    				    
				assetEntity.setFieldValue("ilomMacAddress", newMac.toUpperCase());
				cmsClient.updateEntity(assetEntity, context);
				LOG.DEBUG(CMSUpdate.class, 
	            	    "Successfully updated lom mac for asset" + assetid);
				Counters.CMSUpdates.increment();
			}

			List<GenericCMSEntity> networkControllers = getNetworkControllersOfAsset(user, assetid);
			GenericCMSEntity found = null;
			if (networkControllers != null) {
				for (GenericCMSEntity nwController : networkControllers) {
					if(nwController.getFieldValue("ifIndex") == null || StringUtils.isBlank(nwController.getFieldValue("ifIndex").toString())){
						if(newMac.equalsIgnoreCase(nwController.getFieldValue("resourceId").toString())){
							return true;
						}else{
							found = nwController;
						}
					}
				}
			}else{
				return false;
			}

			if(found!=null){
				found.setFieldValue("resourceId", newMac.toUpperCase());
				found.setFieldValue("macAddress", newMac.toUpperCase());
				cmsClient.updateEntity(found, context);
				LOG.INFO(CMSUpdate.class, 
                        "Successfully added Network Controllers in Asset server for " +
                        assetid + " in CMS");
				Counters.CMSUpdates.increment();				
			}else{
				return false;
			}				
		} catch (Exception e) {
            final String err = "Error updating network controller with new macaddress for " +
                assetid + " : " + e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);
			return false;
			     
		}
		return true;
	}
	
	public static boolean sddzUpdateLomInterfaceMac(String assetid, String oldMac, String newMac, String user){
		try {
			CMSClientContext context = buildContext(user, "sddz update network controller with new macaddress");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\""+assetid+"\"].asset!AssetServer[@type=\"bm\"]");
			ICMSEntity srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			
			if (srvEntity == null) {
				return false;
			}else{
				ICMSEntity assetEntity = sddzGetAssetEntity(assetid);
				if (assetEntity == null) {
					return false;
				}
				assetEntity.setFieldValue("ilomMacAddress", newMac.toUpperCase());
				cmsClient.updateEntity(assetEntity, context);
				LOG.DEBUG(CMSUpdate.class,
						"sddz Successfully updated lom mac for asset" + assetid);
			}

			List<GenericCMSEntity> networkControllers = sddzGetNetworkControllersOfAsset(user, assetid);
			GenericCMSEntity found = null;
			if (networkControllers != null) {
				for (GenericCMSEntity nwController : networkControllers) {
					if(nwController.getFieldValue("ifIndex") == null || StringUtils.isBlank(nwController.getFieldValue("ifIndex").toString())){
						if(newMac.equalsIgnoreCase(nwController.getFieldValue("resourceId").toString())){
							return true;
						}else{
							found = nwController;
						}
					}
				}
			}else{
				return false;
			}

			if(found!=null){
				found.setFieldValue("resourceId", newMac.toUpperCase());
				found.setFieldValue("macAddress", newMac.toUpperCase());
				cmsClient.updateEntity(found, context);
				LOG.INFO(CMSUpdate.class,
						"sddz Successfully updated Network Controllers in Asset server for " +
								assetid + " in CMS");
			}else{
				return false;
			}
		} catch (Exception e) {
			final String err = "sddz Error updating network controller with new macaddress for " +
					assetid + " : " + e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);
			return false;
		}
		return true;
	}
	
	

	public static void createNonLinkedUpInterfaces(String assetid,
        JSONArray interfaces, String user) throws Exception {
		try {
			CMSClientContext context = buildContext(user, "Adding new network controllers to the asset server");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\""+assetid+"\"].asset!AssetServer[@type=\"bm\"]");
			ICMSEntity srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			
			if (srvEntity == null) {
				Counters.CMSErrors.increment();
				throw new Exception("AssetServer not found: " + assetid);
			}

			Map<String, GenericCMSEntity> networkControllersMap = new HashMap<String, GenericCMSEntity>();
			List<GenericCMSEntity> networkControllers = getNetworkControllersOfAsset(user, assetid);

			if (networkControllers != null) {
				for (GenericCMSEntity nwController : networkControllers) {
					networkControllersMap.put((String) nwController.getFieldValue("resourceId"), nwController);
				}
			}

			if (interfaces!=null) {
				List<String> ifNames = new ArrayList<String>();
				List<GenericCMSEntity> updatedNetworkControllers = new ArrayList<GenericCMSEntity>();
				for (int i=0; i< interfaces.size(); i++) {
					JSONObject assetinterface = interfaces.getJSONObject(i);
					String ifName = assetinterface.getString(StateConstants.MAC).toUpperCase();
					//Sanity check ifName
					if (StringUtils.isBlank(ifName)){
						LOG.DEBUG(CMSUpdate.class, 
                            "JSONObject assetinterface is bad - could not add a network controller");
						continue;
					}

					ifName = corretMac(ifName);
					ifNames.add(ifName);
					GenericCMSEntity networkController;
					boolean addRelation = true;
					if(networkControllersMap.containsKey(ifName)){
						networkController = networkControllersMap.get(ifName);
						addRelation = false;
					} else {
						networkController = new NetworkController();
					}
					networkController.setFieldValue("resourceId", ifName);
					networkController.setFieldValue("macAddress", ifName);
					networkController.setFieldValue("type", "physical");
					
					if (!InterfaceTags.sp.name().equalsIgnoreCase(
							assetinterface.getString(StateConstants.INTERFACE_INDEX))) {
						networkController.setFieldValue("ifIndex" , Long.parseLong(assetinterface.getString(StateConstants.INTERFACE_INDEX)));
					}
					if (assetinterface.containsKey(StateConstants.INTERFACE_SPEED)) {
						networkController.setFieldValue("ifSpeed", assetinterface.getString(StateConstants.INTERFACE_SPEED));
					}
					if (assetinterface.containsKey(StateConstants.INTERFACE_LINK)) { 
						String payloadiflink = assetinterface.getString(StateConstants.INTERFACE_LINK).toLowerCase();
						boolean iflink = false;
						if (payloadiflink.equalsIgnoreCase("yes")) {
							iflink = true;
						}
						networkController.setFieldValue("ifLink",  iflink);
					}
					if (assetinterface.containsKey(StateConstants.INTERFACE_VERSION)) {
						networkController.setFieldValue("ifVersion", 
                            assetinterface.getString(StateConstants.INTERFACE_VERSION));
					}
					
					//Need to test this - can we simply update an embedded entity
					if (addRelation) {
						LOG.INFO(CMSUpdate.class, "ne need to add here, change to update networkcontroller field of assetServer");
//						cmsClient.createRelationship(srvEntity, "networkControllers", networkController, context);
					}
					else {
					    cmsClient.updateEntity(networkController, context);
					}
					updatedNetworkControllers.add(networkController);
					LOG.INFO(CMSUpdate.class, 
                        "Successfully added Network Controllers in Asset server for " +
                        assetid + " in CMS");
					Counters.CMSUpdates.increment();
				}
				
				for(Entry<String, GenericCMSEntity> entry : networkControllersMap.entrySet()) {
					String ifName = entry.getKey();
					if(!ifNames.contains(ifName)) {
						cmsClient.deleteEntity(entry.getValue(), context);
					}
					LOG.INFO(CMSUpdate.class, 
                        "Successfully removed Network Controllers in Asset server for " +
                        assetid + " in CMS");
					Counters.CMSUpdates.increment();
				}
				/**
				 * networkcontroller is an embedded object of assetServer, delete relationship from assetServer to networkcontroller doesn't work, 
				 * so need to update "networkControllers" field of assetserver
				 */
				LOG.INFO(CMSUpdate.class, "update networkcontrollers of assetServer");
				srvEntity.setFieldValue("networkControllers", updatedNetworkControllers);
				cmsClient.updateEntity(srvEntity, context);
			  
			}
		} catch (Exception e) {
            final String err = "Error createNonLinkedUpInterfaces for " +
                assetid + " : " + e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);
			Counters.CMSFailures.increment();
            throw new StateException(err, e);
		}
	}
	
	
	public static void sddzCreateNonLinkedUpInterfaces(String assetid,
        JSONArray interfaces, String user) throws Exception {
		try {
			CMSClientContext context = buildContext(user, "Adding new network controllers to the asset server");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\""+assetid+"\"].asset!AssetServer[@type=\"bm\"]");
			ICMSEntity srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			
			if (srvEntity == null) {				
				throw new Exception("sddz AssetServer not found: " + assetid);
			}

			Map<String, GenericCMSEntity> networkControllersMap = new HashMap<String, GenericCMSEntity>();
			List<GenericCMSEntity> networkControllers = sddzGetNetworkControllersOfAsset(user, assetid);

			if (networkControllers != null) {
				for (GenericCMSEntity nwController : networkControllers) {
					networkControllersMap.put((String) nwController.getFieldValue("resourceId"), nwController);
				}
			}

			if (interfaces!=null) {
				List<String> ifNames = new ArrayList<String>();
				List<GenericCMSEntity> updatedNetworkControllers = new ArrayList<GenericCMSEntity>();
				for (int i=0; i< interfaces.size(); i++) {
					JSONObject assetinterface = interfaces.getJSONObject(i);
					String ifName = assetinterface.getString(StateConstants.MAC).toUpperCase();
					//Sanity check ifName
					if (StringUtils.isBlank(ifName)){
						LOG.DEBUG(CMSUpdate.class, 
                            "sddz JSONObject assetinterface is bad - could not add a network controller");
						continue;
					}

					ifName = corretMac(ifName);
					ifNames.add(ifName);
					GenericCMSEntity networkController;
					boolean addRelation = true;
					if(networkControllersMap.containsKey(ifName)){
						networkController = networkControllersMap.get(ifName);
						addRelation = false;
					} else {
						networkController = new NetworkController();
					}
					networkController.setFieldValue("resourceId", ifName);
					networkController.setFieldValue("macAddress", ifName);
					networkController.setFieldValue("type", "physical");
					
					if (!InterfaceTags.sp.name().equalsIgnoreCase(
							assetinterface.getString(StateConstants.INTERFACE_INDEX))) {
						networkController.setFieldValue("ifIndex" , Long.parseLong(assetinterface.getString(StateConstants.INTERFACE_INDEX)));
					}
					if (assetinterface.containsKey(StateConstants.INTERFACE_SPEED)) {
						networkController.setFieldValue("ifSpeed", assetinterface.getString(StateConstants.INTERFACE_SPEED));
					}
					if (assetinterface.containsKey(StateConstants.INTERFACE_LINK)) { 
						String payloadiflink = assetinterface.getString(StateConstants.INTERFACE_LINK).toLowerCase();
						boolean iflink = false;
						if (payloadiflink.equalsIgnoreCase("yes")) {
							iflink = true;
						}
						networkController.setFieldValue("ifLink",  iflink);
					}
					if (assetinterface.containsKey(StateConstants.INTERFACE_VERSION)) {
						networkController.setFieldValue("ifVersion", 
                            assetinterface.getString(StateConstants.INTERFACE_VERSION));
					}
					
					//Need to test this - can we simply update an embedded entity
					if (addRelation) {
						LOG.INFO(CMSUpdate.class, "ne need to add here, change to update networkcontroller field of assetServer");
						//cmsClient.createRelationship(srvEntity, "networkControllers", networkController, context);
					}else {
					    cmsClient.updateEntity(networkController, context);
					}
					updatedNetworkControllers.add(networkController);
					LOG.INFO(CMSUpdate.class, 
                        "sddz Successfully added Network Controllers in Asset server for " +
                        assetid + " in CMS");					
				}
				
				for(Entry<String, GenericCMSEntity> entry : networkControllersMap.entrySet()) {
					String ifName = entry.getKey();
					if(!ifNames.contains(ifName)) {
						cmsClient.deleteEntity(entry.getValue(), context);
					}
					LOG.INFO(CMSUpdate.class, 
                        "sddz Successfully removed Network Controllers in Asset server for " +
                        assetid + " in CMS");					
				}
				
				/**
				 * networkcontroller is an embedded object of assetServer, delete relationship from assetServer to networkcontroller doesn't work, 
				 * so need to update "networkControllers" field of assetserver
				 */
				LOG.INFO(CMSUpdate.class, "sddz update networkcontrollers of assetServer");
				srvEntity.setFieldValue("networkControllers", updatedNetworkControllers);
				cmsClient.updateEntity(srvEntity, context);
			  
			}
		} catch (Exception e) {
            final String err = "sddz Error createNonLinkedUpInterfaces for " +
                assetid + " : " + e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);			
            throw new StateException(err, e);
		}
	}

	private static List<GenericCMSEntity> getNetworkControllersOfAsset(String user,
			String assetid) {
		List<GenericCMSEntity> netControllers = null;
		try{
			CMSClientContext context = new CMSClientContext();
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\""+assetid+"\"].asset!AssetServer[@type=\"bm\"].networkControllers");
			netControllers = cmsClient.getEntities(queryStr.toString(), context);
		}catch(Exception e){
			LOG.ERROR(CMSUpdate.class, e, " Failed fetching network controllers for asset: "+assetid+" : "+e.getMessage());	
		}
		return netControllers;
	}
	
	private static List<GenericCMSEntity> sddzGetNetworkControllersOfAsset(String user,
			String assetid) {
		List<GenericCMSEntity> netControllers = null;
		try{
			CMSClientContext context = new CMSClientContext();
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\""+assetid+"\"].asset!AssetServer[@type=\"bm\"].networkControllers");
			netControllers = cmsClient.getEntities(queryStr.toString(), context);
		}catch(Exception e){
			LOG.ERROR(CMSUpdate.class, e, "sddz Failed fetching network controllers for asset: "+assetid+" : "+e.getMessage());	
		}
		return netControllers;
	}
	
	
	private static List<GenericCMSEntity> getDimmsOfAsset(String user,
			String assetid) {
		List<GenericCMSEntity> dimms = null;
		try{
			CMSClientContext context = new CMSClientContext();
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\""+assetid+"\"].asset!AssetServer[@type=\"bm\"].dimms");
			dimms = cmsClient.getEntities(queryStr.toString(), context);
		}catch(Exception e){
			LOG.ERROR(CMSUpdate.class, e, " Failed fetching dimms for asset: "+assetid+" : "+e.getMessage());	
		}
		return dimms;
	}
	
	private static GenericCMSEntity getAssetHealthDetail(String user, String assetid) {
		GenericCMSEntity hdetail = null;
		try {
			CMSClientContext context = new CMSClientContext();
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\"" + assetid
					+ "\"].asset!AssetServer[@type=\"bm\"].healthDetail");
			hdetail = (GenericCMSEntity) cmsClient.getSingleEntity(queryStr.toString(), context);
		} catch (Exception e) {
			LOG.ERROR(CMSUpdate.class, e,
					" Failed fetching health detail for asset: " + assetid + " : " + e.getMessage());
		}
		return hdetail;
	}

	public static void createAssetHealthDetail(String assetid, String detail, String user) throws Exception {
		try {
			CMSClientContext context = buildContext(user, "Setting the health detail of the asset server");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\"" + assetid
					+ "\"].asset!AssetServer[@type=\"bm\"]");
			ICMSEntity srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);

			if (srvEntity == null) {
				Counters.CMSErrors.increment();
				throw new Exception("AssetServer not found: " + assetid);
			}

			GenericCMSEntity healthDetail = getAssetHealthDetail(user, assetid);
			boolean addRelation = true;
			if (healthDetail == null) {
				healthDetail = new HealthDetail();
			} else {
				addRelation = false;
			}
			healthDetail.setFieldValue("label", detail);
			if (addRelation) {
				cmsClient.createRelationship(srvEntity, "healthDetail", healthDetail, context);
			} else {
				cmsClient.updateEntity(healthDetail, context);
			}
			LOG.INFO(CMSUpdate.class,
					"Successfully added health detail to the Asset server for " + assetid + " in CMS");

		} catch (Exception e) {
			final String err = "Error adding health deatil to AssetServer for "
					+ assetid + " : " + e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);
			Counters.CMSFailures.increment();
			throw new StateException(err, e);
		}
	}

	private static GenericCMSEntity getRackHealthDetail(String user, String rackid) {
		GenericCMSEntity hdetail = null;
		try {
			CMSClientContext context = new CMSClientContext();
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Rack[@resourceId=\"");
			queryStr.append(rackid).append("\"].healthDetail");
			hdetail = (GenericCMSEntity) cmsClient.getSingleEntity(queryStr.toString(), context);
		} catch (Exception e) {
			LOG.ERROR(CMSUpdate.class, e,
					" Failed fetching health detail for rack: " + rackid + " : " + e.getMessage());
		}
		return hdetail;
	}

	public static void createRackHealthDetail(String rackid, String detail, String user) throws Exception {
		try {
			CMSClientContext context = buildContext(user, "Setting the health detail of the rack");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Rack[@resourceId=\"");
			queryStr.append(rackid).append("\"]");
			ICMSEntity srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);

			if (srvEntity == null) {
				Counters.CMSErrors.increment();
				throw new Exception("Rack not found: " + rackid);
			}

			GenericCMSEntity healthDetail = getRackHealthDetail(user, rackid);
			boolean addRelation = true;
			if (healthDetail == null) {
				healthDetail = new HealthDetail();
			} else {
				addRelation = false;
			}
			healthDetail.setFieldValue("label", detail);

			if (addRelation) {
				cmsClient.createRelationship(srvEntity, "healthDetail", healthDetail, context);
			} else {
				cmsClient.updateEntity(healthDetail, context);
			}
			LOG.INFO(CMSUpdate.class,
					"Successfully added health detail to the rack for " + rackid + " in CMS");

		} catch (Exception e) {
			final String err = "Error adding health deatil to Rack for "
					+ rackid + " : " + e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);
			Counters.CMSFailures.increment();
			throw new StateException(err, e);
		}
	}
	
	
	public static void addOrUpdateReservedResourcesForAssetServer(String assetid,
	        String rr, String user) 
	        throws Exception {
		try {
			CMSClientContext context = buildContext(user, "Checking reservedResources to asset server");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\"");
            queryStr.append(assetid);
            queryStr.append("\"]");
            queryStr.append(".asset!AssetServer[@type=\"bm\"].reservedResources{*}");
			ICMSEntity srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (srvEntity != null) {
				String oldRR = (String) srvEntity.getFieldValue("resourceId");
				if(rr.equals(oldRR)) {
					return;
				}
				else {
					deleteReservedResourcesForAssetServer(assetid, oldRR, user);
				}
			}
			
			addReservedResourcesForAssetServer(assetid, rr, user);
			Counters.CMSUpdates.increment();
		} catch (Exception e) {
            final String err = "Error adding reservedResources relation to AssetServer: "+assetid+" : " + e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);
			Counters.CMSFailures.increment();
            throw new StateException(err, e);
		}
	}
	
	
	public static void sddzAddOrUpdateReservedResourcesForAssetServer(String assetid,
	        String rr, String user) 
	        throws Exception {
		try {
			CMSClientContext context = buildContext(user, "Checking reservedResources to asset server");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\"");
            queryStr.append(assetid);
            queryStr.append("\"]");
            queryStr.append(".asset!AssetServer[@type=\"bm\"].reservedResources{*}");
			ICMSEntity srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (srvEntity != null) {
				String oldRR = (String) srvEntity.getFieldValue("resourceId");
				if(rr.equals(oldRR)) {
					return;
				}else {
					queryStr.setLength(0);
					queryStr.append("Asset[@resourceId=\"");
		            queryStr.append(assetid);
		            queryStr.append("\"]");
		            queryStr.append(".asset!AssetServer[@type=\"bm\"]{*}");			
					srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
					if (srvEntity == null) {						
						throw new Exception("sddz Asset Server not found: " + assetid);
					}
					if(StringUtils.isNotBlank(oldRR) && !StringUtils.equalsIgnoreCase(oldRR, "null")) {
						queryStr.setLength(0);
						queryStr.append("ReservedResources[@resourceId=\""+oldRR+"\"]{*}");
						ICMSEntity rrEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
						if (rrEntity == null) {						
							throw new Exception("sddz old ReservedResources not found: " + oldRR);
						}					
						cmsClient.deleteRelationship(srvEntity, "reservedResources", rrEntity, context);
					}
				}
			}
			
			queryStr.setLength(0);
			queryStr.append("Asset[@resourceId=\"");
            queryStr.append(assetid);
            queryStr.append("\"]");
            queryStr.append(".asset!AssetServer[@type=\"bm\"]{*}");
			srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (srvEntity == null) {				
				throw new Exception("sddz Asset Server not found: " + assetid );
			}
			
			queryStr.setLength(0);
			queryStr.append("ReservedResources[@resourceId=\""+rr+"\"]{*}");
			ICMSEntity rrEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (rrEntity == null) {				
				throw new Exception("sddz ReservedResources not found: " + rr);
			}
			
			cmsClient.createRelationship(srvEntity, "reservedResources", rrEntity, context);
			LOG.INFO(CMSUpdate.class, 
					"sddz Successfully related sddz Asset server: " + 
                    assetid +" with reservedResources: " + rr);			
		} catch (Exception e) {
            final String err = "sddz Error adding sddz reservedResources relation to AssetServer: "+assetid+" : " + e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);			
            throw new StateException(err, e);
		}
	}
	
	public static void deleteReservedResourcesForAssetServer(String assetid,
	        String rr, String user) 
	        throws Exception {
		try {
			CMSClientContext context = buildContext(user, "Deleting rr from asset server");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\"");
            queryStr.append(assetid);
            queryStr.append("\"]");
            queryStr.append(".asset!AssetServer[@type=\"bm\"]{*}");			
			ICMSEntity srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (srvEntity == null) {
				Counters.CMSErrors.increment();
				throw new Exception("Asset Server not found: " + assetid);
			}
			
			queryStr.setLength(0);
			queryStr.append("ReservedResources[@resourceId=\""+rr+"\"]{*}");
			ICMSEntity rrEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (rrEntity == null) {
				Counters.CMSErrors.increment();
				throw new Exception("ReservedResources not found: " + rr);
			}
			
			cmsClient.deleteRelationship(srvEntity, "reservedResources", rrEntity, context);
			LOG.INFO(CMSUpdate.class, 
					"Successfully deleted Asset server: " + 
                    assetid +" with ReservedResources: " + rr);
			Counters.CMSUpdates.increment();
		} catch (Exception e) {
            final String err = "Error deleting reservedResources relation from AssetServer: "+assetid+" : " + e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);
			Counters.CMSFailures.increment();
            throw new StateException(err, e);
		}
	}
	
	public static void addReservedResourcesForAssetServer(String assetid,
	        String rr, String user) 
	        throws Exception {
		try {
			CMSClientContext context = buildContext(user, "Adding reservedResources to asset server");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\"");
            queryStr.append(assetid);
            queryStr.append("\"]");
            queryStr.append(".asset!AssetServer[@type=\"bm\"]{*}");
			ICMSEntity srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (srvEntity == null) {
				Counters.CMSErrors.increment();
				throw new Exception("Asset Server not found: " + assetid );
			}
			
			queryStr.setLength(0);
			queryStr.append("ReservedResources[@resourceId=\""+rr+"\"]{*}");
			ICMSEntity rrEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (rrEntity == null) {
				Counters.CMSErrors.increment();
				throw new Exception("ReservedResources not found: " + rr);
			}
			
			cmsClient.createRelationship(srvEntity, "reservedResources", rrEntity, context);
			LOG.INFO(CMSUpdate.class, 
					"Successfully related Asset server: " + 
                    assetid +" with reservedResources: " + rr);
			Counters.CMSUpdates.increment();
		} catch (Exception e) {
            final String err = "Error adding reservedResources relation to AssetServer: "+assetid+" : " + e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);
			Counters.CMSFailures.increment();
            throw new StateException(err, e);
		}
	}
	
	
	
	public static void addOrUpdateReservedResourcesForAsset(String assetId,
	        String rr, String user) 
	        throws Exception {
		try {
			CMSClientContext context = buildContext(user, "Checking allocatedCache to asset");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\""+assetId+"\"].allocatedCache{*}");
			ICMSEntity srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (srvEntity != null) {
				String oldRR = (String) srvEntity.getFieldValue("resourceId");
				if(rr.equals(oldRR)) {
					return;
				}
				else {
					deleteReservedResourcesForAsset(assetId, oldRR, user);
				}
			}
			
			addReservedResourcesForAsset(assetId, rr, user);
			Counters.CMSUpdates.increment();
		} catch (Exception e) {
            final String err = "Error adding allocatedCache relation to Asset: "+assetId+" : " + e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);
			Counters.CMSFailures.increment();
            throw new StateException(err, e);
		}
	}
	
	
	public static void sddzAddOrUpdateReservedResourcesForAsset(String assetId,
	        String rr, String user) 
	        throws Exception {
		try {
			CMSClientContext context = buildContext(user, "Checking allocatedCache to asset");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\""+assetId+"\"].allocatedCache{*}");
			ICMSEntity srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (srvEntity != null) {
				String oldRR = (String) srvEntity.getFieldValue("resourceId");
				if(rr.equals(oldRR)) {
					return;
				}
				else {
					queryStr.setLength(0);
					queryStr.append("Asset[@resourceId=\""+assetId+"\"]{*}");
					srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
					if (srvEntity == null) {						
						throw new Exception("sddz Asset not found: " + assetId );
					}
					
					queryStr.setLength(0);
					queryStr.append("ReservedResources[@resourceId=\""+oldRR+"\"]{*}");
					ICMSEntity rrEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
					if (rrEntity == null) {						
						throw new Exception("sddz ReservedResources not found: " + oldRR);
					}
					
					cmsClient.deleteRelationship(srvEntity, "allocatedCache", rrEntity, context);
				}
			}
			
			queryStr.setLength(0);
			queryStr.append("Asset[@resourceId=\""+assetId+"\"]{*}");
			srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (srvEntity == null) {				
				throw new Exception("sddz Asset not found: " + assetId );
			}
			
			queryStr.setLength(0);
			queryStr.append("ReservedResources[@resourceId=\""+rr+"\"]{*}");
			ICMSEntity rrEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (rrEntity == null) {				
				throw new Exception("sddz ReservedResources not found: " + rr);
			}
			
			cmsClient.createRelationship(srvEntity, "allocatedCache", rrEntity, context);			
		} catch (Exception e) {
            final String err = "sddz Error adding allocatedCache relation to Asset: "+assetId+" : " + e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);			
            throw new StateException(err, e);
		}
	}
	
	public static void deleteReservedResourcesForAsset(String assetId,
	        String rr, String user) 
	        throws Exception {
		try {
			CMSClientContext context = buildContext(user, "Deleting allocatedCache from asset");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\""+assetId+"\"]{*}");
			ICMSEntity srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (srvEntity == null) {
				Counters.CMSErrors.increment();
				throw new Exception("Asset not found: " + assetId );
			}
			
			queryStr.setLength(0);
			queryStr.append("ReservedResources[@resourceId=\""+rr+"\"]{*}");
			ICMSEntity rrEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (rrEntity == null) {
				Counters.CMSErrors.increment();
				throw new Exception("ReservedResources not found: " + rr);
			}
			
			cmsClient.deleteRelationship(srvEntity, "allocatedCache", rrEntity, context);
			LOG.INFO(CMSUpdate.class, 
					"Successfully deleted Asset: " + 
                    assetId +" with allocatedCache: " + rr);
			Counters.CMSUpdates.increment();
		} catch (Exception e) {
            final String err = "Error deleting allocatedCache relation from Asset: "+assetId+" : " + e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);
			Counters.CMSFailures.increment();
            throw new StateException(err, e);
		}
	}
	
	public static void addReservedResourcesForAsset(String assetId,
	        String rr, String user) 
	        throws Exception {
		try {
			CMSClientContext context = buildContext(user, "Adding allocatedCache to asset");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\""+assetId+"\"]{*}");
			ICMSEntity srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (srvEntity == null) {
				Counters.CMSErrors.increment();
				throw new Exception("Asset not found: " + assetId );
			}
			
			queryStr.setLength(0);
			queryStr.append("ReservedResources[@resourceId=\""+rr+"\"]{*}");
			ICMSEntity rrEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (rrEntity == null) {
				Counters.CMSErrors.increment();
				throw new Exception("ReservedResources not found: " + rr);
			}
			
			cmsClient.createRelationship(srvEntity, "allocatedCache", rrEntity, context);
			LOG.INFO(CMSUpdate.class, 
					"Successfully related Asset: " + 
                    assetId +" with reservedResources: " + rr);
			Counters.CMSUpdates.increment();
		} catch (Exception e) {
            final String err = "Error adding allocatedCache relation to Asset: "+assetId+" : " + e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);
			Counters.CMSFailures.increment();
            throw new StateException(err, e);
		}
	}
	
	
	public static void addOrUpdateConfigurationRelationship(String serial,
	        String hwmodel, String skuconfig, String assetid, String user) 
	        throws Exception {
		try {
			CMSClientContext context = buildContext(user, "Checking SKUConfig to asset server");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("AssetServer[@resourceId=\"Serial-"+serial+"\"].configuredTo{*}");
			ICMSEntity srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (srvEntity != null) {
				String oldSkuConfig = (String) srvEntity.getFieldValue("resourceId");
				if(skuconfig.equals(oldSkuConfig)) {
					return;
				}
				else {
					deleteConfigurationRelationship(serial, hwmodel, oldSkuConfig, assetid, user);
				}
			}
			
			addConfigurationRelationship(serial, hwmodel, skuconfig, assetid, user);
			Counters.CMSUpdates.increment();
		} catch (Exception e) {
            final String err = "Error adding skuconfiguration relation to AssetServer: Serial-"+serial+" : " + e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);
			Counters.CMSFailures.increment();
            throw new StateException(err, e);
		}
	}
	
	
	public static void sddzAddOrUpdateConfigurationRelationship(String serial,
	        String hwmodel, String skuconfig, String assetid, String user) 
	        throws Exception {
		try {
			CMSClientContext context = buildContext(user, "Checking SKUConfig to asset server");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("AssetServer[@resourceId=\"Serial-"+serial+"\"].configuredTo{*}");
			ICMSEntity srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (srvEntity != null) {
				String oldSkuConfig = (String) srvEntity.getFieldValue("resourceId");
				if(skuconfig.equals(oldSkuConfig)) {
					return;
				}
				else {
					sddzDeleteConfigurationRelationship(serial, hwmodel, oldSkuConfig, assetid, user);
				}
			}
			
			sddzAddConfigurationRelationship(serial, hwmodel, skuconfig, assetid, user);			
		} catch (Exception e) {
            final String err = "sddz Error adding skuconfiguration relation to AssetServer: Serial-"+serial+" : " + e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);			
            throw new StateException(err, e);
		}
	}
	
	
	public static void deleteConfigurationRelationship(String serial,
	        String hwmodel, String skuconfig, String assetid, String user) 
	        throws Exception {
			try {
			CMSClientContext context = buildContext(user, "Deleting SKUConfig from asset server");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("AssetServer[@resourceId=\"Serial-"+serial+"\"]{*}");
			ICMSEntity srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (srvEntity == null) {
				Counters.CMSErrors.increment();
				throw new Exception("Asset Server not found: Serial-" + serial );
			}
			
			queryStr.setLength(0);
			queryStr.append("SkuConfiguration[@resourceId=\""+skuconfig+"\"]{*}");
			ICMSEntity skuConfigEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (skuConfigEntity == null) {
				Counters.CMSErrors.increment();
				throw new Exception("SkuConfig not found: " + skuconfig);
			}
			
			cmsClient.deleteRelationship(srvEntity, "configuredTo", skuConfigEntity, context);
			LOG.INFO(CMSUpdate.class, 
					"Successfully deleted Asset server: Serial-" + 
                    serial +" with skuconfiguration: " + skuconfig);
			Counters.CMSUpdates.increment();
		} catch (Exception e) {
            final String err = "Error deleting skuconfiguration relation from AssetServer: Serial-"+serial+" : " + e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);
			Counters.CMSFailures.increment();
            throw new StateException(err, e);
		}
	}
	
	public static void sddzDeleteConfigurationRelationship(String serial,
	        String hwmodel, String skuconfig, String assetid, String user) 
	        throws Exception {
			try {
			CMSClientContext context = buildContext(user, "Deleting SKUConfig from asset server");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("AssetServer[@resourceId=\"Serial-"+serial+"\"]{*}");
			ICMSEntity srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (srvEntity == null) {				
				throw new Exception("sddz Asset Server not found: Serial-" + serial );
			}
			
			queryStr.setLength(0);
			queryStr.append("SkuConfiguration[@resourceId=\""+skuconfig+"\"]{*}");
			ICMSEntity skuConfigEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (skuConfigEntity == null) {				
				throw new Exception("sddz SkuConfig not found: " + skuconfig);
			}
			
			cmsClient.deleteRelationship(srvEntity, "configuredTo", skuConfigEntity, context);
			LOG.INFO(CMSUpdate.class, 
					"sddz Successfully deleted Asset server: Serial-" + 
                    serial +" with skuconfiguration: " + skuconfig);			
		} catch (Exception e) {
            final String err = "sddz Error deleting skuconfiguration relation from AssetServer: Serial-"+serial+" : " + e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);			
            throw new StateException(err, e);
		}
	}

	public static void addConfigurationRelationship(String serial,
        String hwmodel, String skuconfig, String assetid, String user) 
        throws Exception {
		try {
			CMSClientContext context = buildContext(user, "Adding SKUConfig to asset server");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("AssetServer[@resourceId=\"Serial-"+serial+"\"]{*}");
			ICMSEntity srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (srvEntity == null) {
				Counters.CMSErrors.increment();
				throw new Exception("Asset Server not found: Serial-" + serial );
			}
			
			queryStr.setLength(0);
			queryStr.append("SkuConfiguration[@resourceId=\""+skuconfig+"\"]{*}");
			ICMSEntity skuConfigEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (skuConfigEntity == null) {
				Counters.CMSErrors.increment();
				throw new Exception("SkuConfig not found: " + skuconfig);
			}
			
			cmsClient.createRelationship(srvEntity, "configuredTo", skuConfigEntity, context);
			LOG.INFO(CMSUpdate.class, 
					"Successfully related Asset server: Serial-" + 
                    serial +" with skuconfiguration: " + skuconfig);
			Counters.CMSUpdates.increment();
		} catch (Exception e) {
            final String err = "Error adding skuconfiguration relation to AssetServer: Serial-"+serial+" : " + e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);
			Counters.CMSFailures.increment();
            throw new StateException(err, e);
		}
	}
	
	public static void sddzAddConfigurationRelationship(String serial,
	        String hwmodel, String skuconfig, String assetid, String user) 
	        throws Exception {
			try {
				CMSClientContext context = buildContext(user, "Adding SKUConfig to asset server");
				CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("AssetServer[@resourceId=\"Serial-"+serial+"\"]{*}");
				ICMSEntity srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
				if (srvEntity == null) {					
					throw new Exception("sddz Asset Server not found: Serial-" + serial );
				}
				
				queryStr.setLength(0);
				queryStr.append("SkuConfiguration[@resourceId=\""+skuconfig+"\"]{*}");
				ICMSEntity skuConfigEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
				if (skuConfigEntity == null) {					
					throw new Exception("sddz SkuConfig not found: " + skuconfig);
				}
				
				cmsClient.createRelationship(srvEntity, "configuredTo", skuConfigEntity, context);
				LOG.INFO(CMSUpdate.class, 
						"sddz Successfully related Asset server: Serial-" + 
	                    serial +" with skuconfiguration: " + skuconfig);				
			} catch (Exception e) {
	            final String err = "sddz Error adding skuconfiguration relation to AssetServer: Serial-"+serial+" : " + e.getMessage();
				LOG.ERROR(CMSUpdate.class, err);				
	            throw new StateException(err, e);
			}
		}
	
	public static ICMSEntity getNodeServer(String ipAddress){
		try {
			CMSClientContext context = new CMSClientContext();
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("NodeServer[@resourceId=\""+ipAddress+"\"]");
			ICMSEntity srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			return srvEntity;
		} catch (Exception e) {
			LOG.ERROR(CMSUpdate.class, e, "NodeServer not found for ip: "+ipAddress+" : "+e.getMessage());
		}
		return null;
	}
	
	public static String corretMac(String ifMac){
		String correctMac = "";
		int i=0;
		if(StringUtils.isBlank(ifMac)){
			return ifMac;
		}
		if(!ifMac.contains(":")){
			for( ;i<(ifMac.length())-2;){
				correctMac = correctMac + ifMac.substring(i, i+2) + ":";
				i=i+2;
			}
			return (correctMac+ifMac.substring(i,i+2)).toUpperCase();
		} else {
			return ifMac;
		}
	}

	public static ICMSEntity getNodeLom(String lomIp){
		ICMSEntity nodeLom = null;
		try{
			CMSClientContext context = new CMSClientContext();
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardPrimarySliceAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("NodeLom[@resourceId=\""+lomIp+"\"]");
			nodeLom = cmsClient.getSingleEntity(queryStr.toString(), context);
		}catch(Exception e){
			LOG.ERROR(CMSUpdate.class, e, " Failed fetching node lom for lom ip " + lomIp +" : "+e.getMessage());	
		}
		return nodeLom;
	}
	
	public static ICMSEntity sddzGetNodeLom(String lomIp){
		ICMSEntity nodeLom = null;
		try{
			CMSClientContext context = new CMSClientContext();
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("NodeLom[@resourceId=\""+lomIp+"\"]");
			nodeLom = cmsClient.getSingleEntity(queryStr.toString(), context);
		}catch(Exception e){
			LOG.ERROR(CMSUpdate.class, e, "sddz Failed fetching node lom for lom ip " + lomIp +" : "+e.getMessage());	
		}
		return nodeLom;
	}
	
	public static ICMSEntity getNodeLomOnAsset(String assetid){
		ICMSEntity nodeLom = null;
		try{
			CMSClientContext context = new CMSClientContext();
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\""+assetid+"\"].asset!AssetServer.lom");
			nodeLom = cmsClient.getSingleEntity(queryStr.toString(), context);
		}catch(Exception e){
			LOG.ERROR(CMSUpdate.class, e, " Failed fetching node lom for asset:  "+assetid+" : "+e.getMessage());	
		}
		return nodeLom;
	}

	public static ICMSEntity getAssetServer(String assetid) {
		ICMSEntity srvEntity = null;
		try{
			CMSClientContext context = new CMSClientContext();
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\""+assetid+"\"].asset!AssetServer[@type=\"bm\"]");
			srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
		}catch(Exception e){
			LOG.ERROR(CMSUpdate.class, e, " Failed fetching asset server for asset:  "+assetid+" : "+e.getMessage());	
		}
		return srvEntity;
	}
	
	public static ICMSEntity sddzGetAssetServer(String assetid) {
		ICMSEntity srvEntity = null;
		try{
			CMSClientContext context = new CMSClientContext();
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\""+assetid+"\"].asset!AssetServer[@type=\"bm\"]");
			srvEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
		}catch(Exception e){
			LOG.ERROR(CMSUpdate.class, e, "sddz Failed fetching asset server for asset:  "+assetid+" : "+e.getMessage());	
		}
		return srvEntity;
	}
	
	public static ICMSEntity getAvailabilityZone(String cellid) {
		ICMSEntity azEntity = null;
		try{
			CMSClientContext context = new CMSClientContext();
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("AvailabilityZone[@resourceId=\""+cellid+"\"]");
			azEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
		}catch(Exception e){
			LOG.ERROR(CMSUpdate.class, e, " Failed fetching Availability Zone for asset:  "+cellid+" : "+e.getMessage());	
		}
		return azEntity;
	}

	public static void setAdminStatus(String nodeServer, String status,
			String user, String msg) throws Exception {
        long expireTime = System.currentTimeMillis() +
            PaasContext.getIntProperty("cms.retryTimeout", 2000);
        int retries = 0;
        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
        Exception toThrow = null;
        do {
            try {
			    CMSClientContext context = buildContext(user, msg);
			    CMSClient cmsClient = StateServer.getInstance().getCMSManager().getReparoAuth();
			    StringBuilder queryStr = new StringBuilder();
			    queryStr.append("NodeServer[@resourceId=\"");
			    queryStr.append(nodeServer).append("\"]");
			    ICMSEntity entity = cmsClient.getSingleEntity(queryStr.toString(), context);
			    if (entity == null) {
				    Counters.CMSErrors.increment();
				    throw new Exception("Node server not found: " + nodeServer);
                }
                entity.setFieldValue("adminStatus", status);
                cmsClient.updateEntity(entity, context);
                LOG.DEBUG(CMSUpdate.class, 
                    "Successfully updated admin status for node server: " + nodeServer);
                Counters.CMSUpdates.increment();
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "Error updating admin status for node server: " + 
                    nodeServer + " : " + e.getMessage();
                LOG.ERROR(CMSUpdate.class, err);
                Counters.CMSFailures.increment();
                throw new StateException(err, e);
            }
        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "Error updating admin status for node server: " + 
            nodeServer + " : " + toThrow.getMessage();
        LOG.ERROR(CMSUpdate.class, err);
        Counters.CMSFailures.increment();
        throw new StateException(err, toThrow);
	}

	public static void sddzSetAdminStatus(String nodeServer, String status,
			String user, String msg) throws Exception {
		long expireTime = System.currentTimeMillis() +
				PaasContext.getIntProperty("cms.retryTimeout", 2000);
		int retries = 0;
		int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
		Exception toThrow = null;
		do {
			try {
				CMSClientContext context = buildContext(user, msg);
				CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZReparoAuth();
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("NodeServer[@resourceId=\"");
				queryStr.append(nodeServer).append("\"]");
				ICMSEntity entity = cmsClient.getSingleEntity(queryStr.toString(), context);
				if (entity == null) {
					throw new Exception("sddz Node server not found: " + nodeServer);
				}
				entity.setFieldValue("adminStatus", status);
				cmsClient.updateEntity(entity, context);
				LOG.DEBUG(CMSUpdate.class,
						"sddz Successfully updated admin status for node server: " + nodeServer);
				return;
			} catch (Exception ce) {
				toThrow = ce;
			}

			retries++;
			try {
				Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
			} catch (InterruptedException e) {
				final String err = "sddz Error updating admin status for node server: " +
						nodeServer + " : " + e.getMessage();
				LOG.ERROR(CMSUpdate.class, err);
				throw new StateException(err, e);
			}
		} while(retries < maxRetries && System.currentTimeMillis() < expireTime);

		final String err = "sddz Error updating admin status for node server: " +
			nodeServer + " : " + toThrow.getMessage();
		LOG.ERROR(CMSUpdate.class, err);
		throw new StateException(err, toThrow);
	}
	
	public static void setAdminNotes(String nodeServer, String notes, String user, String msg) throws Exception {
        long expireTime = System.currentTimeMillis() +
            PaasContext.getIntProperty("cms.retryTimeout", 2000);
        int retries = 0;
        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
        Exception toThrow = null;
        do {
            try {
			    CMSClientContext context = buildContext(user, msg);
			    CMSClient cmsClient = StateServer.getInstance().getCMSManager().getReparoAuth();
			    StringBuilder queryStr = new StringBuilder();
			    queryStr.append("NodeServer[@resourceId=\"");
			    queryStr.append(nodeServer).append("\"]");
			    ICMSEntity entity = cmsClient.getSingleEntity(queryStr.toString(), context);
			    if (entity == null) {
				    Counters.CMSErrors.increment();
				    throw new Exception("Node server not found: " + nodeServer);
                }
                entity.setFieldValue("adminNotes", notes);
                cmsClient.updateEntity(entity, context);
                LOG.INFO(CMSUpdate.class, "Successfully updated admin notes for node server: " + nodeServer);
                Counters.CMSUpdates.increment();
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "Error updating admin notes for node server: " + 
                    nodeServer + " : " + e.getMessage();
                LOG.ERROR(CMSUpdate.class, err);
                Counters.CMSFailures.increment();
                throw new StateException(err, e);
            }
        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "Error updating admin notes for node server: " + 
            nodeServer + " : " + toThrow.getMessage();
        LOG.ERROR(CMSUpdate.class, err);
        Counters.CMSFailures.increment();
        throw new StateException(err, toThrow);
	}

	public static void setAssetStatus(String nodeServer, String status,
        String user, String msg) throws Exception {
        long expireTime = System.currentTimeMillis() +
            PaasContext.getIntProperty("cms.retryTimeout", 2000);
        int retries = 0;
        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
        Exception toThrow = null;
        do {
            try {
			    CMSClientContext context = buildContext(user, msg);
			    CMSClient cmsClient = StateServer.getInstance().getCMSManager().getReparoAuth();
			    StringBuilder queryStr = new StringBuilder();
			    queryStr.append("NodeServer[@resourceId=\"");
			    queryStr.append(nodeServer).append("\"]");
			    ICMSEntity entity = cmsClient.getSingleEntity(queryStr.toString(), context);
			    if (entity == null) {
				    Counters.CMSErrors.increment();
				    throw new Exception("Node server not found: " + nodeServer);
                }
                entity.setFieldValue("assetStatus", status);
                cmsClient.updateEntity(entity, context);
                LOG.DEBUG(CMSUpdate.class, 
                    "Successfully updated asset status for node server: " + nodeServer);
                Counters.CMSUpdates.increment();
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "Error updating asset status for node server: " + 
                    nodeServer + " : " + e.getMessage();
                LOG.ERROR(CMSUpdate.class, err);
                Counters.CMSFailures.increment();
                throw new StateException(err, e);
            }
        
        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "Error updating asset status for node server: " + 
            nodeServer + " : " + toThrow.getMessage();
        LOG.ERROR(CMSUpdate.class, err);
        Counters.CMSFailures.increment();
        throw new StateException(err, toThrow);
	}

	public static void sddzSetAssetStatus(String nodeServer, String status,
			String user, String msg) throws Exception {
		CMSClientContext context = buildContext(user, msg);
		CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZReparoAuth();
		StringBuilder queryStr = new StringBuilder();
		queryStr.append("NodeServer[@resourceId=\"");
		queryStr.append(nodeServer).append("\"]");
		ICMSEntity entity = cmsClient.getSingleEntity(queryStr.toString(), context);
		if (entity == null) {
			throw new Exception("sddz Node server not found: " + nodeServer);
		}
		entity.setFieldValue("assetStatus", status);
		cmsClient.updateEntity(entity, context);
		LOG.DEBUG(CMSUpdate.class,
				"sddz Successfully updated asset status for node server: " + nodeServer);
	}

	public static void registerAssetUpdateWiri(String assetid,
        Map<String, String> attributes, String mbSerialNumber, JSONArray dimmList, String user) throws Exception {
        long expireTime = System.currentTimeMillis() +
            PaasContext.getIntProperty("cms.retryTimeout", 2000);
        int retries = 0;
        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
        Exception toThrow = null;
        do {
            try {
			    ICMSEntity srvEntity = getAssetServer(assetid);
			    ICMSEntity assetEntity = getAssetEntity(assetid);
			    CMSClientContext context = buildContext(user, "Update asset attributes");
			    CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			    if (assetEntity == null || srvEntity == null || attributes == null) {
				    Counters.CMSErrors.increment();
				    throw new Exception("Assetid or attributes null for: " + assetid);
			    }
    
			    //Set Asset attributes
                if (attributes.containsKey(StateConstants.TAG)) {
                    assetEntity.setFieldValue("assetId", attributes.get(StateConstants.TAG));
                }
                
                
                if (attributes.containsKey(StateConstants.MANUFACTURER)) {
                    assetEntity.setFieldValue(StateConstants.MANUFACTURER, 
                        (attributes.get(StateConstants.MANUFACTURER)==null?null:attributes.get(StateConstants.MANUFACTURER).toUpperCase()));
                }
                context = buildContext(user, "Updating asset tag/manufacturer attributes");
                cmsClient.updateEntity(assetEntity, context);
			
			    //Set AssetServer attributes
			    if (attributes.containsKey(StateConstants.MEMORY)) {
			        srvEntity.setFieldValue(StateConstants.MEMORY, 
                        attributes.get(StateConstants.MEMORY));
                }
			    if (attributes.containsKey(StateConstants.SERIAL)) {
				    srvEntity.setFieldValue(StateConstants.SERIAL, 
                        attributes.get(StateConstants.SERIAL));
                }
			    //Add manufactures and tag to asset, no product name anywhere
			    if (attributes.containsKey("biosdetails")) {
				    srvEntity.setFieldValue("bios", getJSON(attributes.get("biosdetails")));
                }
			    if (attributes.containsKey("diskdetails")) {
				    srvEntity.setFieldValue("disk", getJSON(attributes.get("diskdetails")));
                }
			    if (attributes.containsKey("bmcdetails")) {
				    srvEntity.setFieldValue("bmc", getJSON(attributes.get("bmcdetails")));
                }
			    if (attributes.containsKey("rootdiskwwn")) {
				    srvEntity.setFieldValue("rootDiskWwn", attributes.get("rootdiskwwn"));
                }
			    if (attributes.containsKey("rootdiskserialnumber")) {
				    srvEntity.setFieldValue("rootDiskSerialNumber", 
                        attributes.get("rootdiskserialnumber"));
                }
			    if (attributes.containsKey("raidcontrollers")) {
				    srvEntity.setFieldValue("raidController", 
                        getJSON(attributes.get("raidcontrollers")));
                }
			    if (attributes.containsKey("processors")) {
				    srvEntity.setFieldValue("processor", 
                        getJSON(attributes.get("processors")));
                }
			    if(StringUtils.isNotBlank(mbSerialNumber)) {
			    	srvEntity.setFieldValue("mbSerialNumber", mbSerialNumber);
			    }
			    try {
	                if (attributes.containsKey(StateConstants.EFI)) {
	                	srvEntity.setFieldValue("efi", Boolean.parseBoolean(attributes.get(StateConstants.EFI)));
	                }
	            }catch(Exception ignore) {}
			    try {
				    if(dimmList!=null && dimmList.size()>0) {
				    	
				    	List<GenericCMSEntity> oldDimms = getDimmsOfAsset(user, assetid);
				    	if (oldDimms != null && oldDimms.size()>0) {
							for (GenericCMSEntity dimm : oldDimms) {							
								cmsClient.deleteEntity(dimm, context);															
							}
						}
				    	
				    	List<GenericCMSEntity> newDimms = new ArrayList<GenericCMSEntity>();
				    	
						for (int i=0; i< dimmList.size(); i++) {
							JSONObject dimm = JSONObject.fromObject(dimmList.get(i));						
							GenericCMSEntity dimmNew=new Dimm();
							try {
								String serial = null;
								try {
									serial = dimm.get("serial").toString();
								}catch(Exception ignore) {}
								if(StringUtils.isBlank(serial) || StringUtils.equalsIgnoreCase("null", serial)) {
									serial = "NO DIMM";									
								}
								
								dimmNew.setFieldValue("resourceId", dimm.get("vendor").toString().trim().replaceAll(" ", "-")+"_"+dimm.get("product").toString().trim().replaceAll(" ", "-")+"_"+serial+"_"+assetid+"_"+dimm.get("slot").toString().trim().replaceAll(" ", "-"));
								dimmNew.setFieldValue("slot", dimm.get("slot"));
								dimmNew.setFieldValue("product", dimm.get("product"));
								dimmNew.setFieldValue("vendor", dimm.get("vendor"));
								dimmNew.setFieldValue("serial", dimm.get("serial"));
								if(dimm.containsKey("size")) {
									dimmNew.setFieldValue("bytes", dimm.getLong("size"));
								}
								if(dimm.containsKey("clock")) {
									dimmNew.setFieldValue("clock", dimm.getLong("clock"));
								}
								newDimms.add(dimmNew);
							}catch(Exception ignore) {}
							
						}
											
						LOG.INFO(CMSUpdate.class, "update dimms of assetServer");
						srvEntity.setFieldValue("dimms", newDimms);						
				    }
			    }catch(Exception ignore) {}
			    context = buildContext(user, "Update asset server attributes");
			    cmsClient.updateEntity(srvEntity, context);
			    LOG.DEBUG(CMSUpdate.class, 
	                "Successfully updated attributes for asset server");
			    Counters.CMSUpdates.increment();
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "Error updating attributes for asset server: " + 
                    assetid + " : " + e.getMessage();
                LOG.ERROR(CMSUpdate.class, err);
                Counters.CMSFailures.increment();
                throw new StateException(err, e);
            }

        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "Error updating attributes for asset server: " + 
            assetid + " : " + toThrow.getMessage();
        LOG.ERROR(CMSUpdate.class, err);
        Counters.CMSFailures.increment();
        throw new StateException(err, toThrow);
	}
	
	
	
	public static void assetUpdateWiri(String assetid,
        String biosVersion, String bmcVersion, String reason, String user) throws Exception {
		if (StringUtils.isBlank(reason)) {
			throw new Exception("reason is empty: " + reason);
		}
    	if (!Validator.isAsset(assetid)) {
		    throw new Exception("Asset id is not valid: " + assetid);
	    }
    	if (StringUtils.isBlank(biosVersion) && StringUtils.isBlank(bmcVersion)) {
		    throw new Exception("bios and bmc version are all empty");
	    }

	    ICMSEntity assetEntity = getAssetServer(assetid);
	    if (assetEntity == null) {
		    Counters.CMSFailures.increment();
		    throw new Exception("Asset not found in CMS: " + assetid);
	    }
	    CMSClientContext context = buildContext(user, reason);
	    CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
        
	    if (StringUtils.isNotBlank(biosVersion)) {
	    	String biosInfo = assetEntity.getFieldValue("bios").toString();
			JSONObject biosJson = JSONObject.fromObject(biosInfo);
			String oldBiosVersion = biosJson.getString("bios_version");
			biosJson.put("bios_version", biosVersion);		
			assetEntity.setFieldValue("bios", CMSUpdate.getJSON(biosJson.toString()));
			LOG.INFO(CMSUpdate.class, 
		            "changing bios version for asset: "+assetid+">>>"+oldBiosVersion+">>>"+biosVersion);
        }
	    
	    if (StringUtils.isNotBlank(bmcVersion)) {
	    	String bmcInfo = assetEntity.getFieldValue("bmc").toString();
			JSONObject bmcJson = JSONObject.fromObject(bmcInfo);
			String oldBMCVersion = bmcJson.getString("bmc_version");
			bmcJson.put("bmc_version", bmcVersion);		
			assetEntity.setFieldValue("bmc", CMSUpdate.getJSON(bmcJson.toString()));
			LOG.INFO(CMSUpdate.class, 
		            "changing bmc version for asset: "+assetid+">>>"+oldBMCVersion+">>>"+bmcVersion);
        }
	    
	    cmsClient.updateEntity(assetEntity, context);
	    LOG.INFO(CMSUpdate.class, 
            "Successfully updated attributes for asset: "+assetid);
	    Counters.CMSUpdates.increment();
        return;
	}
	
	
	
	public static void sddzRegisterAssetUpdateWiri(String assetid,
	        Map<String, String> attributes, String mbSerialNumber, JSONArray dimmList, String user) throws Exception {
	        long expireTime = System.currentTimeMillis() +
	            PaasContext.getIntProperty("cms.retryTimeout", 2000);
	        int retries = 0;
	        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
	        Exception toThrow = null;
	        do {
	            try {
				    ICMSEntity srvEntity = sddzGetAssetServer(assetid);
				    ICMSEntity assetEntity = sddzGetAssetEntity(assetid);
				    CMSClientContext context = buildContext(user, "Update asset attributes");
				    CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();
				    if (assetEntity == null || srvEntity == null || attributes == null) {					    
					    throw new Exception("sddz Assetid or attributes null for: " + assetid);
				    }
	    
				    //Set Asset attributes
	                if (attributes.containsKey(StateConstants.TAG)) {
	                    assetEntity.setFieldValue("assetId", attributes.get(StateConstants.TAG));
	                }
	                
	                
	                if (attributes.containsKey(StateConstants.MANUFACTURER)) {
	                    assetEntity.setFieldValue(StateConstants.MANUFACTURER, 
	                        (attributes.get(StateConstants.MANUFACTURER)==null?null:attributes.get(StateConstants.MANUFACTURER).toUpperCase()));
	                }
	                context = buildContext(user, "Updating asset tag/manufacturer attributes");
	                cmsClient.updateEntity(assetEntity, context);
				
				    //Set AssetServer attributes
				    if (attributes.containsKey(StateConstants.MEMORY)) {
				        srvEntity.setFieldValue(StateConstants.MEMORY, 
	                        attributes.get(StateConstants.MEMORY));
	                }
				    if (attributes.containsKey(StateConstants.SERIAL)) {
					    srvEntity.setFieldValue(StateConstants.SERIAL, 
	                        attributes.get(StateConstants.SERIAL));
	                }
				    //Add manufactures and tag to asset, no product name anywhere
				    if (attributes.containsKey("biosdetails")) {
					    srvEntity.setFieldValue("bios", getJSON(attributes.get("biosdetails")));
	                }
				    if (attributes.containsKey("diskdetails")) {
					    srvEntity.setFieldValue("disk", getJSON(attributes.get("diskdetails")));
	                }
				    if (attributes.containsKey("bmcdetails")) {
					    srvEntity.setFieldValue("bmc", getJSON(attributes.get("bmcdetails")));
	                }
				    if (attributes.containsKey("rootdiskwwn")) {
					    srvEntity.setFieldValue("rootDiskWwn", attributes.get("rootdiskwwn"));
	                }
				    if (attributes.containsKey("rootdiskserialnumber")) {
					    srvEntity.setFieldValue("rootDiskSerialNumber", 
	                        attributes.get("rootdiskserialnumber"));
	                }
				    if (attributes.containsKey("raidcontrollers")) {
					    srvEntity.setFieldValue("raidController", 
	                        getJSON(attributes.get("raidcontrollers")));
	                }
				    if (attributes.containsKey("processors")) {
					    srvEntity.setFieldValue("processor", 
	                        getJSON(attributes.get("processors")));
	                }
				    if(StringUtils.isNotBlank(mbSerialNumber)) {
				    	srvEntity.setFieldValue("mbSerialNumber", mbSerialNumber);
				    }
				    try {
		                if (attributes.containsKey(StateConstants.EFI)) {
		                	srvEntity.setFieldValue("efi", Boolean.parseBoolean(attributes.get(StateConstants.EFI)));
		                }
		            }catch(Exception ignore) {}
				    try {
					    if(dimmList!=null && dimmList.size()>0) {
					    	
					    	List<GenericCMSEntity> oldDimms = getDimmsOfAsset(user, assetid);
					    	if (oldDimms != null && oldDimms.size()>0) {
								for (GenericCMSEntity dimm : oldDimms) {							
									cmsClient.deleteEntity(dimm, context);															
								}
							}
					    	
					    	List<GenericCMSEntity> newDimms = new ArrayList<GenericCMSEntity>();
					    	
							for (int i=0; i< dimmList.size(); i++) {
								JSONObject dimm = JSONObject.fromObject(dimmList.get(i));						
								GenericCMSEntity dimmNew=new Dimm();
								try {
									String serial = null;
									try {
										serial = dimm.get("serial").toString();
									}catch(Exception ignore) {}
									if(StringUtils.isBlank(serial) || StringUtils.equalsIgnoreCase("null", serial)) {
										serial = "NO DIMM";									
									}
									
									dimmNew.setFieldValue("resourceId", dimm.get("vendor").toString().trim().replaceAll(" ", "-")+"_"+dimm.get("product").toString().trim().replaceAll(" ", "-")+"_"+serial+"_"+assetid+"_"+dimm.get("slot").toString().trim().replaceAll(" ", "-"));
									dimmNew.setFieldValue("slot", dimm.get("slot"));
									dimmNew.setFieldValue("product", dimm.get("product"));
									dimmNew.setFieldValue("vendor", dimm.get("vendor"));
									dimmNew.setFieldValue("serial", dimm.get("serial"));
									if(dimm.containsKey("size")) {
										dimmNew.setFieldValue("bytes", dimm.getLong("size"));
									}
									if(dimm.containsKey("clock")) {
										dimmNew.setFieldValue("clock", dimm.getLong("clock"));
									}
									newDimms.add(dimmNew);
								}catch(Exception ignore) {}
								
							}
												
							LOG.INFO(CMSUpdate.class, "sddz update dimms of assetServer");
							srvEntity.setFieldValue("dimms", newDimms);						
					    }
				    }catch(Exception ignore) {}
				    context = buildContext(user, "Update asset server attributes");
				    cmsClient.updateEntity(srvEntity, context);
				    LOG.DEBUG(CMSUpdate.class, 
		                "sddz Successfully updated attributes for asset server");				    
	                return;
	            } catch (Exception ce) {
	                toThrow = ce;
	            }

	            retries++;
	            try {
	                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
	            } catch (InterruptedException e) {
	                final String err = "sddz Error updating attributes for asset server: " + 
	                    assetid + " : " + e.getMessage();
	                LOG.ERROR(CMSUpdate.class, err);	                
	                throw new StateException(err, e);
	            }

	        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

	        final String err = "sddz Error updating attributes for asset server: " + 
	            assetid + " : " + toThrow.getMessage();
	        LOG.ERROR(CMSUpdate.class, err);	        
	        throw new StateException(err, toThrow);
		}
	
	public static void availabilityZoneUpdateHealthdetail(BootTestMetrics bootTestMetrics, String user) throws Exception {
    	String cellid = bootTestMetrics.getCell_id();
    	String debug = "cellid is " + cellid;
    	LOG.DEBUG(CMSUpdate.class, debug);
    	ObjectMapper mapper = new ObjectMapper();
		try {
			debug = "begin get " + cellid + " heatlhdetail";
			LOG.DEBUG(CMSUpdate.class, debug);
			GenericCMSEntity hdetail = null;
			CMSClientContext context = buildContext(user, "Updating the health detail of the availabilityzone");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			
			ICMSEntity azEntity = CMSUpdate.getAvailabilityZone(cellid);
			
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("AvailabilityZone[@resourceId=\""+cellid+"\"].healthDetail");
			hdetail = (GenericCMSEntity) cmsClient.getSingleEntity(queryStr.toString(), context);
			
			
			if (azEntity == null) {
				Counters.CMSErrors.increment();
				final String err = "AvailabilityZone not found: " + cellid;
				throw new StateException(err);
			}
			
			boolean addRelation = true;
			if (hdetail == null) {
				LOG.DEBUG(CMSUpdate.class,"hdetail is null");				
				hdetail = new HealthDetail();
				HealthStatus azHealthStatus = new HealthStatus();
				Map<String, HealthStatus> subHealthStatus = new LinkedHashMap<String, HealthStatus>();
				subHealthStatus.put(bootTestMetrics.getVpc_name(), bootTestMetrics.getHealthStatus());
				azHealthStatus.setSub(subHealthStatus);
				String azHealthStatusString = mapper.writeValueAsString(azHealthStatus);
				hdetail.setFieldValue("physicalError", getJSON(azHealthStatusString));
			} 
			else {
				addRelation = false;
				Object physicalError = hdetail.getFieldValue("physicalError");
				String pErrorString = mapper.writeValueAsString(physicalError);
				LOG.DEBUG(CMSUpdate.class, pErrorString);
				HealthStatus controlPlaneHStatus = mapper.readValue(pErrorString, HealthStatus.class);
				HealthStatus newCPlaneHStatus = controlPlaneHStatus.updateAZHealthStatus(controlPlaneHStatus, bootTestMetrics.getHealthStatus(), bootTestMetrics.getVpc_name());
				String newCPHStatusString = mapper.writeValueAsString(newCPlaneHStatus);
				LOG.DEBUG(CMSUpdate.class, newCPHStatusString);
				hdetail.setFieldValue("physicalError", getJSON(newCPHStatusString));
			}
			
			if (addRelation) {
				cmsClient.createRelationship(azEntity, "healthDetail", hdetail, context);
				debug = "success to create " + cellid + "hdtail" + hdetail.getFieldValue("physicalError");
				LOG.DEBUG(CMSUpdate.class, debug);
			} else {
				cmsClient.updateEntity(hdetail, context);
			}
			String info = "Successfully updated health detail to the availabilityzone for " + cellid + " in CMS";
			LOG.INFO(CMSUpdate.class, info);

		} catch (Exception e) {
			final String err = "Error updating health deatil to availabilityzone for "
					+ cellid + " : " + e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);
			Counters.CMSFailures.increment();
			throw new StateException(err, e);
		}
	        
	}

	public static ICMSEntity getAssetEntity(String assetid) {
		try {
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\"");
			queryStr.append(assetid).append("\"]");
			ICMSEntity assetEntity = cmsClient.getSingleEntity(queryStr.toString(), new CMSClientContext());
			return assetEntity;
		} catch(Exception e) {
			LOG.ERROR(CMSUpdate.class, "Error fetching asset for asset id: " + 
                assetid + " : " + e.getMessage());
			Counters.CMSFailures.increment();
		}
		return null;
	}
	
	
	public static ICMSEntity sddzGetAssetEntity(String assetid) {
		try {
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\"");
			queryStr.append(assetid).append("\"]");
			ICMSEntity assetEntity = cmsClient.getSingleEntity(queryStr.toString(), new CMSClientContext());
			return assetEntity;
		} catch(Exception e) {
			LOG.ERROR(CMSUpdate.class, "Error fetching asset for asset id: " + 
                assetid + " : " + e.getMessage());			
		}
		return null;
	}

	public static void registerAssetModel(String assetid, String eth0Mac,
        String spMac, boolean hasNS, String user) throws Exception {
        long expireTime = System.currentTimeMillis() +
            PaasContext.getIntProperty("cms.retryTimeout", 2000);
        int retries = 0;
        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
        Exception toThrow = null;
        do {
            try {
			    CMSClientContext context = buildContext(user, "Updating lom and eth mac in asset");
			    CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth(); 
			    ICMSEntity assetEntity = getAssetEntity(assetid);
			    if (assetEntity == null || eth0Mac == null || spMac == null){
				    throw new Exception("Asset server or other attributes null: " + assetid);
			    }
			    assetEntity.setFieldValue("macAddress", eth0Mac);
			    assetEntity.setFieldValue("ilomMacAddress", spMac);
			    cmsClient.updateEntity(assetEntity, context);			    
			    LOG.DEBUG(CMSUpdate.class, 
            	    "Successfully updated lom mac and eth mac for asset");
			    Counters.CMSUpdates.increment();
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "Error updating registerAssetModel for asset: " + assetid +
                        " : " + e.getMessage();
                LOG.ERROR(CMSUpdate.class, err);
                Counters.CMSFailures.increment();
                throw new StateException(err, e);
            }

        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "Error updating registerAssetModel for asset: " + assetid +
            " : " + toThrow.getMessage();
        LOG.ERROR(CMSUpdate.class, err);
        Counters.CMSFailures.increment();
        throw new StateException(err, toThrow);
	}

	public static void setFaultDomain(String assetid, String faultDomain, 
        String user, String msg) throws Exception {
        long expireTime = System.currentTimeMillis() +
            PaasContext.getIntProperty("cms.retryTimeout", 2000);
        int retries = 0;
        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
        Exception toThrow = null;
        do {
            try {
			    ICMSEntity srvEntity = getAssetServer(assetid);
			    if (srvEntity == null) {
			        Counters.CMSErrors.increment();
				    throw new Exception("AssetServer not found: " + assetid);
			    }
			    srvEntity.setFieldValue("faultDomain", faultDomain);
			    CMSClientContext context = buildContext(user, msg);
			    CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			    cmsClient.updateEntity(srvEntity, context);
			    LOG.DEBUG(CMSUpdate.class, 
	                "Successfully updated fault domain for asset server");
			    Counters.CMSUpdates.increment();
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "Error updating fault domain for asset server: " + 
                    assetid + " : " + e.getMessage();
                LOG.ERROR(CMSUpdate.class, err);
                Counters.CMSFailures.increment();
                throw new StateException(err, e);
            }

        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "Error updating fault domain for asset server: " + 
            assetid + " : " + toThrow.getMessage();
        LOG.ERROR(CMSUpdate.class, err);
        Counters.CMSFailures.increment();
        throw new StateException(err, toThrow);
	}
	
	
	
	public static void sddzSetFaultDomain(String assetid, String faultDomain, 
	        String user, String msg) throws Exception {
        long expireTime = System.currentTimeMillis() +
            PaasContext.getIntProperty("cms.retryTimeout", 2000);
        int retries = 0;
        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
        Exception toThrow = null;
        do {
            try {
			    ICMSEntity srvEntity = sddzGetAssetServer(assetid);
			    if (srvEntity == null) {				        
				    throw new Exception("sddz AssetServer not found: " + assetid);
			    }
			    srvEntity.setFieldValue("faultDomain", faultDomain);
			    CMSClientContext context = buildContext(user, msg);
			    CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();
			    cmsClient.updateEntity(srvEntity, context);
			    LOG.DEBUG(CMSUpdate.class, 
	                "sddz Successfully updated fault domain for asset server");				    
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "Error updating fault domain for asset server: " + 
                    assetid + " : " + e.getMessage();
                LOG.ERROR(CMSUpdate.class, err);	                
                throw new StateException(err, e);
            }

        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "sddz Error updating fault domain for asset server: " + 
            assetid + " : " + toThrow.getMessage();
        LOG.ERROR(CMSUpdate.class, err);	        
        throw new StateException(err, toThrow);
	}
	
	public static JsonNode getJSON(String jsonString) throws Exception {
        if (StringUtils.isBlank(jsonString)) {
            return null;
        }
        ObjectMapper mapper = new ObjectMapper();
        return mapper.readValue(jsonString, JsonNode.class);
    }

	public static void setResourceCapability(String assetid,
        String resourceCapability, String user) throws Exception {
        long expireTime = System.currentTimeMillis() +
            PaasContext.getIntProperty("cms.retryTimeout", 2000);
        int retries = 0;
        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
        Exception toThrow = null;
        do {
            try {
			    ICMSEntity srvEntity = getAssetServer(assetid);
			    if (srvEntity == null) {
				    Counters.CMSErrors.increment();
				    throw new Exception("Asset server not found or more than one found in CMS: " + assetid);
			    }

			    srvEntity.setFieldValue("resourceCapabilities", getJSON(resourceCapability));
			    CMSClientContext context = buildContext(user, "Adding resource capabilities to asset server");
			    CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			    cmsClient.updateEntity(srvEntity, context);
			    LOG.DEBUG(CMSUpdate.class, 
	        	    "Successfully added resource capability for asset server");
			    Counters.CMSUpdates.increment();
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "Error updating resource capabilities for asset server: " + 
                    assetid + " : " + e.getMessage();
                LOG.ERROR(CMSUpdate.class, err);
                Counters.CMSFailures.increment();
                throw new StateException(err, e);
            }

        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "Error updating resource capabilities for asset server: " + 
            assetid + " : " + toThrow.getMessage();
        LOG.ERROR(CMSUpdate.class, err);
        Counters.CMSFailures.increment();
        throw new StateException(err, toThrow);
	}
	
	
	public static void sddzSetResourceCapability(String assetid,
	        String resourceCapability, String user) throws Exception {
        long expireTime = System.currentTimeMillis() +
            PaasContext.getIntProperty("cms.retryTimeout", 2000);
        int retries = 0;
        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
        Exception toThrow = null;
        do {
            try {
			    ICMSEntity srvEntity = sddzGetAssetServer(assetid);
			    if (srvEntity == null) {					    
				    throw new Exception("sddz Asset server not found or more than one found in CMS: " + assetid);
			    }

			    srvEntity.setFieldValue("resourceCapabilities", getJSON(resourceCapability));
			    CMSClientContext context = buildContext(user, "Adding resource capabilities to asset server");
			    CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();
			    cmsClient.updateEntity(srvEntity, context);
			    LOG.DEBUG(CMSUpdate.class, 
	        	    "sddz Successfully added resource capability for asset server");				    
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "sddz Error updating resource capabilities for asset server: " + 
                    assetid + " : " + e.getMessage();
                LOG.ERROR(CMSUpdate.class, err);	                
                throw new StateException(err, e);
            }

        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "sddz Error updating resource capabilities for asset server: " + 
            assetid + " : " + toThrow.getMessage();
        LOG.ERROR(CMSUpdate.class, err);	        
        throw new StateException(err, toThrow);
	}
	
	public static boolean createServersku(Entity serversku, String action, String user, String comments) {
        try {
            CMSClientContext context = buildContext(user, comments);
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();

            ServerSku serverskuEntity = new ServerSku();
            if (serversku.getName() == null) {
                throw new Exception("serversku name cannot be emtpy");
            }
            serverskuEntity.setResourceId(serversku.getName());
            if (serversku.contains(StateConstants.MEMORY_TOTAL)) {
                serverskuEntity.setMemoryTotal(serversku.get(StateConstants.MEMORY_TOTAL));
            }
            if (serversku.contains(StateConstants.NIC_COUNT)) {
                serverskuEntity.setNicCount(Integer.parseInt(serversku.get(StateConstants.NIC_COUNT)));
            }
            if (serversku.contains(StateConstants.PHYSICAL_PROCESSOR_COUNT)) {
                serverskuEntity.setPhyProcessorCount(Integer.parseInt(serversku.get(StateConstants.PHYSICAL_PROCESSOR_COUNT)));
            }
            if (serversku.contains(StateConstants.PHYSICAL_DISCS_COUNT)) {
                serverskuEntity.setPhysicalDiskCount(Integer.parseInt(serversku.get(StateConstants.PHYSICAL_DISCS_COUNT)));
            }
            if (serversku.contains(StateConstants.PROCESSOR_COUNT)) {
                serverskuEntity.setProcessorCount(Integer.parseInt(serversku.get(StateConstants.PROCESSOR_COUNT)));
            }

            ICMSEntity newServersku = cmsClient.createEntity(serverskuEntity, context);
            if (newServersku != null && newServersku.hasField("_oid")) {
                LOG.DEBUG(CMSUpdate.class, "Successfully create new serversku: " + serversku.getName());
                Counters.CMSUpdates.increment();
                return true;
            }
        } catch (Exception e) {
            final String err = "Error creating new serversku: " + 
                serversku.getName() + " : " + e.getMessage();
            LOG.ERROR(CMSUpdate.class, err);
            Counters.CMSFailures.increment();
        }
	    return false;
	}
	
	public static boolean updateServerSku(Entity serversku, String user, String comments) {
        long expireTime = System.currentTimeMillis() +
            PaasContext.getIntProperty("cms.retryTimeout", 2000);
        int retries = 0;
        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
        Exception toThrow = null;
        do {
            try {
			    CMSClientContext context = buildContext(user, comments);
			    CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();

			    ICMSEntity serverskuentity = getServerSku(serversku.getName());
			    if (serverskuentity != null) {
				    if (serversku.contains(StateConstants.MEMORY_TOTAL)) {
					    serverskuentity.setFieldValue("memoryTotal",
						    serversku.get(StateConstants.MEMORY_TOTAL));
				    }
				    if (serversku.contains(StateConstants.PHYSICAL_PROCESSOR_COUNT)) {
					    serverskuentity.setFieldValue("phyProcessorCount",
						    Integer.parseInt(serversku.get(StateConstants.PHYSICAL_PROCESSOR_COUNT)));
				    }
				    if (serversku.contains(StateConstants.PHYSICAL_DISCS_COUNT)) {
					    serverskuentity.setFieldValue("physicalDiskCount",
						    Integer.parseInt(serversku.get(StateConstants.PHYSICAL_DISCS_COUNT)));
				    }
				    if (serversku.contains(StateConstants.NIC_COUNT)) {
					    serverskuentity.setFieldValue("nicCount",
						    Integer.parseInt(serversku.get(StateConstants.NIC_COUNT)));
				    }
				    if (serversku.contains(StateConstants.PROCESSOR_COUNT)) {
					    serverskuentity.setFieldValue("processorCount",
						    Integer.parseInt(serversku.get(StateConstants.PROCESSOR_COUNT)));
				    }

				    cmsClient.updateEntity(serverskuentity, context);
				    LOG.DEBUG(CMSUpdate.class, "Successfully updated serversku attributes : " +
					    serversku.getName());
				    Counters.CMSUpdates.increment();
			    }
                return true;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                LOG.ERROR(CMSUpdate.class, "Error updating serversku : " + serversku.getName() +
                    " : " + e.getMessage());
                Counters.CMSFailures.increment();
                return false;
            }

        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        LOG.ERROR(CMSUpdate.class, "Error updating serversku : " + serversku.getName() +
            " : " + toThrow.getMessage());
        Counters.CMSFailures.increment();
        return false;
	}
	
	public static boolean createServerhwmodel(Entity serverhwmodel, 
        String serversku, String action, String user, String comments) {
        if (action.equalsIgnoreCase("update")) {
            return updateServerhwmodel(serverhwmodel, user, comments);
        }
        try {
            CMSClientContext context = buildContext(user, comments);
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();

            ServerHWModel serverhwEntity = new ServerHWModel();
            if (serverhwmodel.getName() == null) {
                throw new Exception("serverhwmodel name cannot be empty");
            }
            serverhwEntity.setResourceId(serverhwmodel.getName());
            if (serverhwmodel.contains(StateConstants.LOGICAL_DISC_COUNT)) {
                serverhwEntity.setLogicalDiskCount(Integer.parseInt(serverhwmodel.get(StateConstants.LOGICAL_DISC_COUNT)));
            }
            if (serverhwmodel.contains(StateConstants.MANUFACTURER)) {
                serverhwEntity.setManufacturer(serverhwmodel.get(StateConstants.MANUFACTURER));
            }
            if (serverhwmodel.contains(StateConstants.META_DISC_COUNT)) {
                serverhwEntity.setMetaDiskCount(Integer.parseInt(serverhwmodel.get(StateConstants.META_DISC_COUNT)));
            }
            if (serverhwmodel.contains(StateConstants.NIC_SPEEDS)) {
                serverhwEntity.setNicSpeed(getJSON(serverhwmodel.get(StateConstants.NIC_SPEEDS)));
            }
            if (serverhwmodel.contains(StateConstants.RAID_CTRL_DEVICE)) {
                serverhwEntity.setRaidCtrlDevice(serverhwmodel.get(StateConstants.RAID_CTRL_DEVICE));
            }
            if (serverhwmodel.contains(StateConstants.PROCESSORS)) {
                serverhwEntity.setProcessor(serverhwmodel.get(StateConstants.PROCESSORS));
            }
            if (serverhwmodel.contains(StateConstants.PRODUCT_NAME)) {
                serverhwEntity.setProductName(serverhwmodel.get(StateConstants.PRODUCT_NAME));
            }
            if (serverhwmodel.contains(StateConstants.RAID_CTRL_COUNT)) {
                serverhwEntity.setRaidCtrlCount(Integer.parseInt(serverhwmodel.get(StateConstants.RAID_CTRL_COUNT)));
            }
            if (serversku != null) {
                ICMSEntity serverskuentity = getServerSku(serversku);
                if (serverskuentity != null && serverskuentity.hasField("_oid")) {
                ServerSku srvsku = new ServerSku();
                    srvsku.set_id((String) serverskuentity.getFieldValue("_oid"));
                    serverhwEntity.addSupports(srvsku);
                }
            }

            ICMSEntity newServerhwmodel = cmsClient.createEntity(serverhwEntity, context);
            if (newServerhwmodel != null && newServerhwmodel.hasField("_oid")) {
                LOG.DEBUG(CMSUpdate.class, "Successfully create new serversku: " + serverhwmodel.getName());
                Counters.CMSUpdates.increment();
                return true;
            }
        } catch (Exception e) {
            final String err = "Error create serverhwmodel: " + 
                serverhwmodel.getName() + " : " + e.getMessage();
            LOG.ERROR(CMSUpdate.class, err);
            Counters.CMSFailures.increment();
	    }
	    return false;
	}
	
	private static boolean updateServerhwmodel(Entity serverhwmodel, String user,
			String comments) {
        long expireTime = System.currentTimeMillis() +
            PaasContext.getIntProperty("cms.retryTimeout", 2000);
        int retries = 0;
        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
        Exception toThrow = null;
        do {
            try {
	            CMSClientContext context = buildContext(user, comments);
	            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();

	            ICMSEntity serverhwmodelentity = getServerHWModel(serverhwmodel.getName());
	            if (serverhwmodelentity != null) {
	                if (serverhwmodel.contains(StateConstants.LOGICAL_DISC_COUNT)) {
	                    serverhwmodelentity.setFieldValue("logicalDiskCount",
	                        Integer.parseInt(serverhwmodel.get(StateConstants.LOGICAL_DISC_COUNT)));
	                }
	                if (serverhwmodel.contains(StateConstants.MANUFACTURER)) {
	                    serverhwmodelentity.setFieldValue("manufacturer",
	                        serverhwmodel.get(StateConstants.MANUFACTURER));
	                }
	                if (serverhwmodel.contains(StateConstants.META_DISC_COUNT)) {
	                    serverhwmodelentity.setFieldValue("metaDiskCount",
	                        Integer.parseInt(serverhwmodel.get(StateConstants.META_DISC_COUNT)));
	                }
	                if (serverhwmodel.contains(StateConstants.NIC_SPEEDS)) {
	                    serverhwmodelentity.setFieldValue("nicSpeed", (
	                        getJSON(serverhwmodel.get(StateConstants.NIC_SPEEDS))));
	                }
	                if (serverhwmodel.contains(StateConstants.RAID_CTRL_DEVICE)) {
	                    serverhwmodelentity.setFieldValue("raidCtrlDevice",
	                        serverhwmodel.get(StateConstants.RAID_CTRL_DEVICE));
	                }
	                if (serverhwmodel.contains(StateConstants.PROCESSORS)) {
	                    serverhwmodelentity.setFieldValue("processor",
	                        serverhwmodel.get(StateConstants.PROCESSORS));
	                }
	                if (serverhwmodel.contains(StateConstants.PRODUCT_NAME)) {
	                    serverhwmodelentity.setFieldValue("productName",
	                        serverhwmodel.get(StateConstants.PRODUCT_NAME));
	                }
	                if (serverhwmodel.contains(StateConstants.RAID_CTRL_COUNT)) {
	                    serverhwmodelentity.setFieldValue("raidCtrlCount",
	                        Integer.parseInt(serverhwmodel.get(StateConstants.RAID_CTRL_COUNT)));
	                }
	            }

	            cmsClient.updateEntity(serverhwmodelentity, context);
	            LOG.DEBUG(CMSUpdate.class,
	                "Successfully updated attributes for serverhwmodel " +
	                serverhwmodel.getName());
	            Counters.CMSUpdates.increment();
                return true;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                LOG.ERROR(CMSUpdate.class,
                    "Error updating attributes for serverhwmodel: " + serverhwmodel.getName() +
                    " : " + e.getMessage());
                Counters.CMSFailures.increment();
                return false;
            }

        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        LOG.ERROR(CMSUpdate.class,
            "Error updating attributes for serverhwmodel: " + serverhwmodel.getName() +
            " : " + toThrow.getMessage());
        Counters.CMSFailures.increment();
        return false;
	}
	
	private static boolean updateSkuconfiguration(Entity skuconfiguration, String user, String comments) {
        long expireTime = System.currentTimeMillis() +
            PaasContext.getIntProperty("cms.retryTimeout", 2000);
        int retries = 0;
        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
        Exception toThrow = null;
        do {
            try {
	            CMSClientContext context = buildContext(user, comments);
	            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();

	            ICMSEntity skuconfigurationentity = getSkuConfiguration(skuconfiguration.getName());
	            if (skuconfigurationentity != null) {
	        	    if (skuconfiguration.contains(StateConstants.BIOS_VERSIONS)) {
	        		    skuconfigurationentity.setFieldValue("biosVersion", getJSON(skuconfiguration.get(StateConstants.BIOS_VERSIONS)));
	                }
	                if (skuconfiguration.contains(StateConstants.BMC_VERSIONS)) {
	            	    skuconfigurationentity.setFieldValue("bmcVersion", getJSON(skuconfiguration.get(StateConstants.BMC_VERSIONS)));
	                }
	                if (skuconfiguration.contains(StateConstants.RAID_CTRL_RAIDLEVELS)) {
	            	    String raidctrlraidlevel = skuconfiguration.get(StateConstants.RAID_CTRL_RAIDLEVELS);
	            	    if(null != ConverterUtils.convertToJSONObject(raidctrlraidlevel)){
	                    	List<String> raidctrllist = Arrays.asList(getJSON(raidctrlraidlevel).toString());
	                    	skuconfigurationentity.setFieldValue("raidCtrlRaidLevel", raidctrllist);
	                    }else{
	            	    	List<String> raidctrllist = Arrays.asList(raidctrlraidlevel.split("\\s*,\\s*"));
		            	    skuconfigurationentity.setFieldValue("raidCtrlRaidLevel", raidctrllist);
	            	    }
	                }
	                if (skuconfiguration.contains(StateConstants.RAID_CTRL_VERSIONS)) {
	            	    skuconfigurationentity.setFieldValue("raidCtrlVersion", getJSON(skuconfiguration.get(StateConstants.RAID_CTRL_VERSIONS)));
	                } 
                    if(skuconfiguration.contains("operations")){
	                	skuconfigurationentity.setFieldValue("operations", getJSON(skuconfiguration.get("operations")));
	                }
	                List<Entity> componets = skuconfiguration.getChildren("ComponentConfigurations");
	                List<ComponentConfiguration> componentConfigurations = new ArrayList<>();
	                if(null != componets && componets.size() !=0){
	                	for(Entity cp : componets){
	                		ComponentConfiguration componentConfiguration = new ComponentConfiguration();
	                	
	                		if(StringUtils.isNotBlank(cp.getName())){
	                			componentConfiguration.setResourceId(cp.getName());
	                		}else{
	                			componentConfiguration.setResourceId(skuconfiguration.getName()+"-"+cp.get("component"));
	                		}
	                		componentConfiguration.setOperations(getJSON(cp.get("operations")));
	                		componentConfiguration.setConfigurationDetails(getJSON(cp.get("configurationDetails")));
	                		componentConfiguration.setComponent(cp.get("component"));
	                		componentConfigurations.add(componentConfiguration);
	                		
	                	}
	                	skuconfigurationentity.setFieldValue("configurations", componentConfigurations);
	                	
	                }else{
	                	skuconfigurationentity.setFieldValue("configurations", null);
	                }

	            }

	            cmsClient.updateEntity(skuconfigurationentity, context);
	            LOG.DEBUG(CMSUpdate.class,
	                "Successfully updated attributes for serverhwmodel " +
	                skuconfiguration.getName());
	            Counters.CMSUpdates.increment();
                return true;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                LOG.ERROR(CMSUpdate.class,
                    "Error updating attributes for serverhwmodel: " + skuconfiguration.getName() +
                    " : " + e.getMessage());
                Counters.CMSFailures.increment();
                return false;
            }

        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        LOG.ERROR(CMSUpdate.class,
            "Error updating attributes for serverhwmodel: " + skuconfiguration.getName() +
            " : " + toThrow.getMessage());
        Counters.CMSFailures.increment();
        return false;
	}
	
	public static boolean createSkuConfiguration(Entity skuconfig, 
        String serverhwmodel, String action, String user, String comments) {
        if (action.equalsIgnoreCase("update")) {
            return updateSkuconfiguration(skuconfig, user, comments);
        }
        try {
            CMSClientContext context = buildContext(user, comments);
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();

            SkuConfiguration skuconfigEntity = new SkuConfiguration();
            if (skuconfig.getName() == null) {
                throw new Exception("Skuconfiguration name cannot be emtpy");
            }
            skuconfigEntity.setResourceId(skuconfig.getName());
            if (skuconfig.contains(StateConstants.BIOS_VERSIONS)) {
                skuconfigEntity.setBiosVersion(getJSON(skuconfig.get(StateConstants.BIOS_VERSIONS)));
            }
            if (skuconfig.contains(StateConstants.BMC_VERSIONS)) {
                skuconfigEntity.setBmcVersion(getJSON(skuconfig.get(StateConstants.BMC_VERSIONS)));
            }
            if (skuconfig.contains(StateConstants.RAID_CTRL_RAIDLEVELS)) {
                String raidctrlraidlevel = skuconfig.get(StateConstants.RAID_CTRL_RAIDLEVELS);
                if(null != ConverterUtils.convertToJSONObject(raidctrlraidlevel)){
                	List<String> raidctrllist = Arrays.asList(getJSON(raidctrlraidlevel).toString());
                	skuconfigEntity.setRaidCtrlRaidLevel(raidctrllist);
                }
                else{
                	List<String> raidctrllist = Arrays.asList(raidctrlraidlevel.split("\\s*,\\s*"));
                    skuconfigEntity.setRaidCtrlRaidLevel(raidctrllist); 
                }
            }
            if (skuconfig.contains(StateConstants.RAID_CTRL_VERSIONS)) {
                skuconfigEntity.setRaidCtrlVersion(getJSON(skuconfig.get(StateConstants.RAID_CTRL_VERSIONS)));
            }
            
            List<Entity> componets = skuconfig.getChildren("ComponentConfigurations");
            List<ComponentConfiguration> componentConfigurations = new ArrayList<>();
            if(null != componets && componets.size() !=0){
            	for(Entity cp : componets){
            		ComponentConfiguration componentConfiguration = new ComponentConfiguration();
            		componentConfiguration.setResourceId(skuconfig.getName()+"-"+cp.get("component"));
            		componentConfiguration.setOperations(getJSON(cp.get("operations")));
            		componentConfiguration.setConfigurationDetails(getJSON(cp.get("configurationDetails")));
            		componentConfiguration.setComponent(cp.get("component"));
            		componentConfigurations.add(componentConfiguration);
            		
            	}
            	skuconfigEntity.setFieldValue("configurations", componentConfigurations);
            	
            }else{
            	skuconfigEntity.setFieldValue("configurations", null);
            }
            if (serverhwmodel != null) {
                ICMSEntity serverhwmodelEntity = getServerHWModel(serverhwmodel);
                if (serverhwmodelEntity != null && serverhwmodelEntity.hasField("_oid")) {
                    ServerHWModel srvhwmodel = new ServerHWModel();
                    srvhwmodel.set_id((String) serverhwmodelEntity.getFieldValue("_oid"));
                    skuconfigEntity.setSupportedBy(srvhwmodel);
                }
            }

            ICMSEntity newSkuconfiguration = cmsClient.createEntity(skuconfigEntity, context);
            if (newSkuconfiguration != null && newSkuconfiguration.hasField("_oid")) {
                LOG.DEBUG(CMSUpdate.class, "Successfully create new skuconfiguration: " + 
                    skuconfig.getName());
                Counters.CMSUpdates.increment();
                return true;
            }
        } catch (Exception e) {
            final String err = "Error creating new skuconfiguration: " + 
                skuconfig.getName() + " : " + e.getMessage();
            LOG.ERROR(CMSUpdate.class, err);
            Counters.CMSFailures.increment();
        }
	    return false;
	}
	
	
	public static ICMSEntity getServerSku(String serversku) {
	    ICMSEntity serverskuEntity = null;
	    try {
	        CMSClientContext context = new CMSClientContext();
	        CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardPrimarySliceAuth();
	        StringBuilder queryStr = new StringBuilder();
	        queryStr.append("ServerSku[@resourceId=\"" + serversku + "\"]");
	        serverskuEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
	    } catch (Exception e) {
	        LOG.ERROR(CMSUpdate.class, e, " Failed fetching serversku " + serversku + " : " + e.getMessage());
	    }
	    return serverskuEntity;
	}
	
	public static ICMSEntity getServerHWModel(String serverhwmodel) {
		ICMSEntity serverhwmodelEntity = null;
		try {
			CMSClientContext context = new CMSClientContext();
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardPrimarySliceAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("ServerHWModel[@resourceId=\"" +serverhwmodel + "\"]");
			serverhwmodelEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
		} catch (Exception e) {
			LOG.ERROR(CMSUpdate.class, " Failed fetching serverhwmodel " + serverhwmodel + " : " + e.getMessage());
		}
		return serverhwmodelEntity;
	}
	
	public static ICMSEntity getSkuConfiguration(String skuconfiguration) {
		ICMSEntity skuconfigurationEntity = null;
		try {
			CMSClientContext context = new CMSClientContext();
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardPrimarySliceAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("SkuConfiguration[@resourceId=\"" +skuconfiguration + "\"]");
			skuconfigurationEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
		} catch (Exception e) {
			LOG.ERROR(CMSUpdate.class, " Failed fetching serverhwmodel " + skuconfiguration + " : " + e.getMessage());
		}
		return skuconfigurationEntity;
	}
	
    public static boolean removeServerHWModelAndServerSkuRelationship(String serverhwmodel, 
        String serversku, String user) throws Exception {
		try {
	        CMSClientContext context = buildContext(user, "Removing serversku from serverhwmodel");
	        CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();

	        ICMSEntity serverhwmodelentity = getServerHWModel(serverhwmodel);
	        ICMSEntity serverskuentity = getServerSku(serversku);

	        if (serverhwmodelentity == null) {
	            LOG.DEBUG(CMSUpdate.class, 
                    "Skipped removing serversku, no serverhwmodelentity found :" +
	                serverhwmodel);
	        } else if (serverskuentity == null) {
	            LOG.ERROR(CMSUpdate.class, 
                    "Skipped removing serversku, no serverskuentity found : " +
	                serversku);
	        } else {
	            cmsClient.deleteRelationship(serverhwmodelentity, 
                    "supports", serverskuentity, context);
                Counters.CMSUpdates.increment();
	            return true;
	        }
	    } catch (Exception e) {
	        final String err = "Error deleting serversku from serverhwmodel - " +
                serverhwmodel + " serversku - " + serversku + " : " + e.getMessage();
	        LOG.ERROR(CMSUpdate.class, err);
            Counters.CMSFailures.increment();
            throw new StateException(err, e);
	    }
	    return false;
	}
	
	public static boolean addSkuConfigAndServerHWModelRelationship(String skuconfiguration, 
        String serverhwmodel, String user, String comments) {
		try {
	        CMSClientContext context = buildContext(user, comments);
	        CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardPrimarySliceAuth();

	        ICMSEntity serverhwmodelentity = getServerHWModel(serverhwmodel);
	        ICMSEntity skuconfigurationentity = getSkuConfiguration(skuconfiguration);

	        if (serverhwmodelentity == null) {
	            LOG.DEBUG(CMSUpdate.class, 
                    "Skipped adding relationship between skuconfiguration and serverhwmodel, no serverhwmodelentity found :" +
	                serverhwmodel);
	        } else if (skuconfigurationentity == null) {
	            throw new Exception("SKUConfiguration not found: " + skuconfiguration);
	        } else {
	            cmsClient.createRelationship(skuconfigurationentity, "supportedBy", serverhwmodelentity, context);
	        	Counters.CMSUpdates.increment();
	            return true;
	        }
	    } catch (Exception e) {
            final String err = "Error adding relationship between skuconfiguration and serverhwmodel: " +
                serverhwmodel + " skuconfiguration: "+ skuconfiguration + " : " + e.getMessage();
	        LOG.ERROR(CMSUpdate.class, err);
            Counters.CMSFailures.increment();
	    }
	    return false;
	}
	
	public static boolean addServerHWModelAndServerSkuRelationship(String serverhwmodel, 
        String serversku, String user, String comments) { 
		try {
	        CMSClientContext context = buildContext(user, comments);
	        CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardPrimarySliceAuth();

	        ICMSEntity serverhwmodelentity = getServerHWModel(serverhwmodel);
	        ICMSEntity serverskuentity = getServerSku(serversku);

	        if (serverhwmodelentity == null) {
	            LOG.DEBUG(CMSUpdate.class, 
                    "Skipped adding serversku, no serverhwmodelentity found :" + 
                    serverhwmodel);
	        } else if (serverskuentity == null) {
	            throw new Exception("Server sku not found : " + serversku);
	        } else {
	            cmsClient.createRelationship(serverhwmodelentity, "supports", serverskuentity, context);
	        	Counters.CMSUpdates.increment();
	            return true;
	        }
	    } catch (Exception e) {
            final String err = "Error adding serversku from serverhwmodel: "+
                serverhwmodel + " serversku: " + serversku + " : " + e.getMessage();
	        LOG.ERROR(CMSUpdate.class, err);
            Counters.CMSFailures.increment();
	    }
	    return false;
	}
	/**
	 * @param fqdn
	 * @param lomip
	 * @param user
	 * @throws Exception
	 */
	
	public static void removeFqdn(String fqdn, String lomip, String user)
		throws Exception {
		try {
            CMSClientContext context = buildContext(user, "Deleting FQDN");
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();               
            StringBuilder fromqueryStr = new StringBuilder();
            fromqueryStr.append("FQDN[@resourceId=\"");
            fromqueryStr.append(StateServerUtil.getCMSId(fqdn));
            fromqueryStr.append("\"]");
            List<GenericCMSEntity> fqdnEntities = cmsClient.getEntities(fromqueryStr.toString(), context);
            if (fqdnEntities == null || fqdnEntities.size() == 0) {
            	//if not found, do noting
            	LOG.DEBUG(CMSUpdate.class, "FQDN not found in cms: " + fqdn);
            	return;
                //Counters.CMSErrors.increment();
                //throw new Exception("FQDN not found in cms: " + fqdn);
            }
            for (ICMSEntity fqdnEntity : fqdnEntities) {
                if (fqdnEntity == null) {
                    Counters.CMSErrors.increment();
                    throw new Exception("FQDN not found in cms: " + fqdn);
                }

                StringBuilder dnsrecordQueryStr = new StringBuilder();
                dnsrecordQueryStr.append("FQDN[@resourceId=\"");
                dnsrecordQueryStr.append(StateServerUtil.getCMSId(fqdn));
                dnsrecordQueryStr.append("\"].fqdn!DNSRecord");
                List<GenericCMSEntity> dnsrecordEntity = cmsClient.getEntities(dnsrecordQueryStr.toString(), context);
                if (dnsrecordEntity != null) {
                    for (GenericCMSEntity dnsentity : dnsrecordEntity) {
                        cmsClient.deleteEntity(dnsentity, context);
                    }
                }
                
                //Remove networkAddress dns A record 
                if (StringUtils.isNotBlank(lomip)) {
                    StringBuilder dnsArecordQueryStr = new StringBuilder();
                    dnsArecordQueryStr.append("NodeLom[@resourceId=\"");
                    dnsArecordQueryStr.append(StateServerUtil.getCMSId(lomip));
                    dnsArecordQueryStr.append("\"].networkAddress.networkAddress!DNSRecord{@resourceId}");
                    List<GenericCMSEntity> dnsArecordEntity = cmsClient.getEntities(dnsArecordQueryStr.toString(), context);
                    if (dnsArecordEntity != null) {
                        for (GenericCMSEntity dnsAentity : dnsArecordEntity) {
                            cmsClient.deleteEntity(dnsAentity, context);  
                        }
                    }
                    //decompose the relationship with DNSRecord that is associated by "cname" field of DNSRecord
                    StringBuilder dnsCnameRecordQueryStr = new StringBuilder();
                    dnsCnameRecordQueryStr.append("NodeLom[@resourceId=\"")
                            .append(StateServerUtil.getCMSId(lomip))
                            .append("\"].hostName+.cname!DNSRecord{@resourceId}");

                    List<GenericCMSEntity> dnsCnameEntityList = cmsClient.getEntities(dnsCnameRecordQueryStr.toString(), context);
                    if (null != dnsCnameEntityList && !dnsCnameEntityList.isEmpty()) {
                        LOG.INFO(CMSUpdate.class, "decompose the relationship of fqdn entity "+ fqdnEntity.getFieldValue("resourceId") +" that is associated by \"cname\" field of DNSRecord");
                        for (GenericCMSEntity dnsCentity : dnsCnameEntityList) {
                        	LOG.INFO(CMSUpdate.class, "the decompose relationship is :"+dnsCentity.getFieldValue("resourceId"));
                            cmsClient.deleteRelationship(dnsCentity, "cname", fqdnEntity, context);
                        }
                    }
                }

                cmsClient.deleteEntity(fqdnEntity, context);
                LOG.DEBUG(CMSUpdate.class, "Successfully removed FQDN from cms: " + fqdn);
                Counters.CMSUpdates.increment();
            }           
        } catch(Exception e) {
            final String msg = "Error deleting FQDN from cms: " + fqdn + 
                " : " + e.getMessage();
            LOG.ERROR(CMSUpdate.class, msg);
            Counters.CMSFailures.increment();
            throw new StateException(msg, e);
        }
	}
	
	
	public static void sddzRemoveFqdn(String fqdn, String lomip, String user)
		throws Exception {
		try {
            CMSClientContext context = buildContext(user, "Deleting FQDN");
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();               
            StringBuilder fromqueryStr = new StringBuilder();
            fromqueryStr.append("FQDN[@resourceId=\"");
            fromqueryStr.append(StateServerUtil.getCMSId(fqdn));
            fromqueryStr.append("\"]");
            List<GenericCMSEntity> fqdnEntities = cmsClient.getEntities(fromqueryStr.toString(), context);
            if (fqdnEntities == null || fqdnEntities.size() == 0) {
            	//if not found, do noting
            	LOG.DEBUG(CMSUpdate.class, "FQDN not found in cms: " + fqdn);
            	return;
                //Counters.CMSErrors.increment();
                //throw new Exception("FQDN not found in cms: " + fqdn);
            }
            for (ICMSEntity fqdnEntity : fqdnEntities) {
                if (fqdnEntity == null) {                    
                    throw new Exception("FQDN not found in cms: " + fqdn);
                }

                StringBuilder dnsrecordQueryStr = new StringBuilder();
                dnsrecordQueryStr.append("FQDN[@resourceId=\"");
                dnsrecordQueryStr.append(StateServerUtil.getCMSId(fqdn));
                dnsrecordQueryStr.append("\"].fqdn!DNSRecord");
                List<GenericCMSEntity> dnsrecordEntity = cmsClient.getEntities(dnsrecordQueryStr.toString(), context);
                if (dnsrecordEntity != null) {
                    for (GenericCMSEntity dnsentity : dnsrecordEntity) {
                        cmsClient.deleteEntity(dnsentity, context);
                    }
                }
                
                //Remove networkAddress dns A record 
                if (StringUtils.isNotBlank(lomip)) {
                    StringBuilder dnsArecordQueryStr = new StringBuilder();
                    dnsArecordQueryStr.append("NodeLom[@resourceId=\"");
                    dnsArecordQueryStr.append(StateServerUtil.getCMSId(lomip));
                    dnsArecordQueryStr.append("\"].networkAddress.networkAddress!DNSRecord{@resourceId}");
                    List<GenericCMSEntity> dnsArecordEntity = cmsClient.getEntities(dnsArecordQueryStr.toString(), context);
                    if (dnsArecordEntity != null) {
                        for (GenericCMSEntity dnsAentity : dnsArecordEntity) {
                            cmsClient.deleteEntity(dnsAentity, context);  
                        }
                    }
                    //decompose the relationship with DNSRecord that is associated by "cname" field of DNSRecord
                    StringBuilder dnsCnameRecordQueryStr = new StringBuilder();
                    dnsCnameRecordQueryStr.append("NodeLom[@resourceId=\"")
                            .append(StateServerUtil.getCMSId(lomip))
                            .append("\"].hostName+.cname!DNSRecord{@resourceId}");

                    List<GenericCMSEntity> dnsCnameEntityList = cmsClient.getEntities(dnsCnameRecordQueryStr.toString(), context);
                    if (null != dnsCnameEntityList && !dnsCnameEntityList.isEmpty()) {
                        LOG.INFO(CMSUpdate.class, "sddz decompose the relationship of fqdn entity "+ fqdnEntity.getFieldValue("resourceId") +" that is associated by \"cname\" field of DNSRecord");
                        for (GenericCMSEntity dnsCentity : dnsCnameEntityList) {
                        	LOG.INFO(CMSUpdate.class, "sddz the decompose relationship is :"+dnsCentity.getFieldValue("resourceId"));
                            cmsClient.deleteRelationship(dnsCentity, "cname", fqdnEntity, context);
                        }
                    }
                }

                cmsClient.deleteEntity(fqdnEntity, context);
                LOG.DEBUG(CMSUpdate.class, "sddz Successfully removed FQDN from cms: " + fqdn);                
            }           
        } catch(Exception e) {
            final String msg = "sddz Error deleting FQDN from cms: " + fqdn + 
                " : " + e.getMessage();
            LOG.ERROR(CMSUpdate.class, msg);            
            throw new StateException(msg, e);
        }
	}
	
	public static boolean updatePortNodeDeviceRelationship(String networkPort, String networkDevice, String user, String comments) {
		try {
			CMSClientContext context = buildContext(user, comments);
	        CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
	        ICMSEntity networkPortEntity = getNetworkPort(networkPort);
	        ICMSEntity networkDeviceEntity = getNetworkDevice(networkDevice);
	        if (networkPortEntity == null) {
	        	LOG.ERROR(CMSUpdate.class, "Network port not found: "+networkPort);
	        	throw new StateException("Network port not found: "+networkPort);
	        } 
	        if (networkDeviceEntity == null) {
	        	LOG.ERROR(CMSUpdate.class, "Network device not found: "+networkDevice);
	        	throw new StateException("Network device not found: "+networkDevice);
	        }
	        cmsClient.createRelationship(networkDeviceEntity, "networkPorts", networkPortEntity, context);
	        Counters.CMSUpdates.increment();
	        return true;
		} catch (Exception e) {
			final String err = "Error adding network port to network device: "+
			networkDevice + " network port: " + networkPort + " : " + e.getMessage();
			LOG.ERROR(CMSUpdate.class, err);
			Counters.CMSFailures.increment();		
		}
		return false;
	}
	
	public static ICMSEntity getNetworkPort(String port) {
	   return StateServer.getInstance().getNetworkPort(port);
	}
	
	public static ICMSEntity getNetworkDevice(String networkDevice) {
	    ICMSEntity networkPortEntity = null;
	    try {
	        CMSClientContext context = new CMSClientContext();
	        CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
	        StringBuilder queryStr = new StringBuilder();
	        queryStr.append("NetworkDevice[@resourceId=\"" + networkDevice + "\"]");
	        networkPortEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
	    } catch (Exception e) {
	        LOG.ERROR(CMSUpdate.class, e, " Failed fetching Network Port " + networkDevice + " : " + e.getMessage());
	    }
	    return networkPortEntity;
	}
	
	public static Entity getSwitchDetails(Entity asset, SOURCE useSource) throws Exception {
		Entity cmsentity = new Entity(Entity.NETDB_SERVICE, "Switches", asset.getName());
		String swtichName = NOT_FOUND;
		String ip = NOT_FOUND;
		String bubble = NOT_FOUND;
		String bridgegroup = NOT_FOUND;
		List < String > vlan = new ArrayList < String > ();
		List < String > subnet = new ArrayList < String > ();
		String pod = NOT_FOUND;
		String module = NOT_FOUND;
		String portcount = NOT_FOUND;
		String phase = NOT_FOUND;
		String portnames = null;

		swtichName = asset.getName();
		Entity deviceNode = StateServer.getInstance().getNodeDeviceBySwitch(swtichName, useSource);
		if ((deviceNode != null)) {
			ip = deviceNode.getName();
			if (ip != null) {
				Entity bubbleEntity = StateServer.getInstance().getBubblebyNodeDevice(ip, useSource);
				if (bubbleEntity != null) {
					bubble = bubbleEntity.getName();
				}
				Entity bridgeGroupEntity = StateServer.getInstance().getBridgeGroupByNodeDevice(deviceNode.getName(),
					useSource);
				if (bridgeGroupEntity != null) {
					bridgegroup = bridgeGroupEntity.getName();
					EntityResult vLanResult = StateServer.getInstance().getVlanFromBridgeGroup(bridgeGroupEntity.getName(),
						useSource);
					if (vLanResult != null && vLanResult.getTotalNum() > 0) {
						for (Entity vLanEntity: vLanResult.getResult()) {
							vlan.add(vLanEntity.getName());

							EntityResult subnetResult = StateServer.getInstance().getSubnetFromvLan(vLanEntity.getName(),
								useSource);
							if (subnetResult != null && subnetResult.getTotalNum() > 0) {
								for (Entity subnetEntity: subnetResult.getResult()) {
									subnet.add(subnetEntity.getName());
								}
							}
						}
					}
				}
				EntityResult podresult = StateServer.getInstance().Pod(ip);
				if (podresult != null && podresult.getTotalNum() > 0) {
					pod = podresult.getFirst().getName();
				}
				EntityResult moduleresult = StateServer.getInstance().Module(ip);
				if (moduleresult != null && moduleresult.getTotalNum() > 0) {
					module = moduleresult.getFirst().getName();
				}
				EntityResult phaseresult = StateServer.getInstance().Phase(ip);
				if (phaseresult != null && phaseresult.getTotalNum() > 0) {
					phase = phaseresult.getFirst().getName();
				}
				EntityResult networkportresult = StateServer.getInstance().NetworkPort(ip);
				List < String > portnamelist = new ArrayList < String > ();
				if (networkportresult != null && networkportresult.getTotalNum() > 0) {
					portcount = Integer.toString(networkportresult.getTotalNum());
					for (Entity networkport: networkportresult.getResult()) {
						portnamelist.add(networkport.getName());
					}
					portnames = portnamelist.toString();
				}
			}
		}
		cmsentity.set(StateConstants.IP, ip);
		cmsentity.set(StateConstants.BUBBLE, bubble);
		cmsentity.set("bridgegroup", bridgegroup);
		if (vlan != null && vlan.size() > 0) {
			Collections.sort(vlan);
			cmsentity.set("vlan", vlan.toString());
		} else {
			cmsentity.set("vlan", NOT_FOUND);
		}
		if (subnet != null && subnet.size() > 0) {
			Collections.sort(subnet);
			cmsentity.set("subnet", subnet.toString());
		} else {
			cmsentity.set("subnet", NOT_FOUND);
		}
		cmsentity.set("pod", pod);
		cmsentity.set("module", module);
		cmsentity.set("portcount", portcount);
		cmsentity.set("phase", phase);
		//cmsentity.set("portnames", portnames);
		return cmsentity;
	}
	
	public static void setComputeImage(String computeip, String imagename, String user) {
        try {
            CMSClientContext context = buildContext(user, "Upating compute image of "+computeip+" to:"+imagename);
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getPortus();
            StringBuilder computeQry = new StringBuilder();
            computeQry.append("Compute[@resourceId=\"");
            computeQry.append(computeip);
            computeQry.append("\"]");
            ICMSEntity computeEntity = cmsClient.getSingleEntity(computeQry.toString(), context);
            if (computeEntity == null) {
                LOG.ERROR(CMSCreate.class, "Unable to find compute with ip: "+computeip);
                return;
            }

            //Update compute with image name
            Compute ce = new Compute();
            ce.set_id(computeEntity.get_id());
            ce.setImageProfile(imagename);
            cmsClient.updateEntity(ce, context);
            LOG.INFO(CMSCreate.class, "Successfully update compute: "+computeip + " to image:" + imagename);
        } catch (Exception e) {
            LOG.ERROR(CMSCreate.class, "Error updating compute: " + computeip + 
                    " to image:" +imagename + " : " +e.getMessage());
            Counters.CMSFailures.increment();
        }      
    }
	
	@SuppressWarnings("unchecked")
	public static void createupdatevrf(String subnetid, Entity vrfe, String user) throws Exception {
		
			CMSClientContext context = buildContext(user, "syncing vrfs from netdb");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			if (vrfe == null) {
				return;
			}
			List<Subnet> subnets = null;
			StringBuilder vrfquery = new StringBuilder();
			vrfquery.append("VRF[@resourceId=\"");
			vrfquery.append(vrfe.getName());
			vrfquery.append("\"]");
			ICMSEntity vrfEntity = cmsClient.getSingleEntity(vrfquery.toString(), context);
			StringBuilder subnetquery = new StringBuilder();
			subnetquery.append("Subnet[@sourceId=\"");
			subnetquery.append(subnetid);
			subnetquery.append("\"]");
			ICMSEntity subnetEntity = cmsClient.getSingleEntity(subnetquery.toString(), context);
			if (subnetEntity == null) {
				throw new Exception ("Could not find subnet with id:"+subnetid);
			}
			Subnet su = new Subnet();		
			trackLogger.track(CMSUpdate.class, "subnet", String.format("subnet creation %s", subnetid));
			su.set_id(subnetEntity.get_id());
			if (vrfEntity != null) {
				subnets = (List<Subnet>)vrfEntity.getFieldValue("subnets");				
				if (subnets == null || subnets.size() == 0) { 
					subnets = new ArrayList<Subnet>();
				}				
				subnets.add(su);
				cmsClient.updateEntity(vrfEntity, context);
				LOG.INFO(CMSUpdate.class, "Succesfully updated vrf: "+vrfe.getName());
				return;
			}
			VRF vrf = new VRF();
			vrf.setResourceId(vrfe.getName());
			vrf.setSourceId(vrfe.get(StateConstants.VRFID));
			subnets = new ArrayList<Subnet>();
			subnets.add(su);
			vrf.setSubnets(subnets);
			cmsClient.createEntity(vrf, context);
			LOG.INFO(CMSUpdate.class, "Succesfully create vrf: "+vrfe.getName());
		}
	
	/**
	 * 
	 * @param assetId
	 * @param spcEpUrl
	 * @param mainNicSubnetResourceId
	 * @param user
	 * @return
	 * @throws Exception
	 */
	public static String createOrUpdateAssetSpcRelationship(String assetId,String spcEpUrl,String mainNicSubnetResourceId,String user,boolean main) throws Exception{
		
		CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
		CMSClientContext context = buildContext(user, "create or update spc info for asset:"+assetId +" with spc "+spcEpUrl+" for subnet "+mainNicSubnetResourceId);
		StringBuilder queryStr = new StringBuilder();
		queryStr.append("PolicyGroup[@resourceId=\"").append(spcEpUrl).append("\"]");
		ICMSEntity policyGroup = cmsClient.getSingleEntity(queryStr.toString(), context);
		if(null == policyGroup){
			throw new Exception("policyGroup with resourceId:"+spcEpUrl+" not exist, skip register spc");
		}
		
		LOG.DEBUG(CMSUpdate.class, "create or update PolicyGroup->SPC link");
		String addedSubnet = mainNicSubnetResourceId;
		queryStr = new StringBuilder();
		queryStr.append("Subnet[@resourceId=\"").append(mainNicSubnetResourceId).append("\"]");
		ICMSEntity assetSubnet = cmsClient.getSingleEntity(queryStr.toString(), context);

		if(null == assetSubnet){
			LOG.DEBUG(CMSUpdate.class, "no register subnet found for asset:"+assetId);
			String mainNetworkAndMaskSplits[] = mainNicSubnetResourceId.split("/");
			List<Entity> subnets = StateServer.getInstance().subnetsByAssetNativeVlan(assetId, "1");
			if(null != subnets && subnets.size() > 0){
				for(Entity sEntity: subnets){
					String sResourceId = sEntity.getName();
					String networkAndMaskSplits[] = sResourceId.split("/");
					if(networkAndMaskSplits.length == 2){
						//only allow smaller scope subnet in cms to be registered when reported subnet not found.
						if(StringUtils.equalsIgnoreCase(mainNetworkAndMaskSplits[0], networkAndMaskSplits[0]) && Integer.valueOf(mainNetworkAndMaskSplits[1]) < Integer.valueOf(networkAndMaskSplits[1])){
							LOG.INFO(CMSUpdate.class, "a cms subnet "+sResourceId +" under the reported subnet "+mainNicSubnetResourceId+" for asset "+assetId);
							queryStr = new StringBuilder();
							addedSubnet = sResourceId;
							queryStr.append("Subnet[@resourceId=\"").append(sResourceId).append("\"]");
							assetSubnet = cmsClient.getSingleEntity(queryStr.toString(), context);
							break;
						}
					}
				}
			}
		}
		if(null == assetSubnet){
			throw new Exception("payload reported subnet "+mainNicSubnetResourceId+" not found in CMS.");
		}
		queryStr = new StringBuilder();
		queryStr.append("PolicyGroup{@resourceId}.<Subnet>members[@resourceId=\"").append(assetSubnet.getFieldValue("resourceId")).append("\"]");
		ICMSEntity subnetOriginalPolicyGroup = cmsClient.getSingleEntity(queryStr.toString(), context);
		if(null != subnetOriginalPolicyGroup){			
			LOG.DEBUG(CMSUpdate.class, "already exists policyGroup for the subnet:"+assetSubnet.getFieldValue("resourceId"));
			if(!subnetOriginalPolicyGroup.getFieldValue("resourceId").equals(policyGroup.getFieldValue("resourceId"))){
				LOG.DEBUG(CMSUpdate.class, "remove asset subnet from its original policyGroup:"+subnetOriginalPolicyGroup.getFieldValue("resourceId"));
				queryStr = new StringBuilder();
				queryStr.append("PolicyGroup[@resourceId=\"").append(subnetOriginalPolicyGroup.getFieldValue("resourceId")).append("\"].<Subnet>members{@resourceId}");
				List<GenericCMSEntity> subnetMemebersOfOriginalPolicyGroup = cmsClient.getEntities(queryStr.toString(), context);
				List<GenericCMSEntity> updatedMembersOfOriginalPolicyGroup = new ArrayList<>();
				for(GenericCMSEntity subnet: subnetMemebersOfOriginalPolicyGroup){
					if(subnet.getFieldValue("resourceId").equals(assetSubnet.getFieldValue("resourceId"))){
						continue;
					}else{
						updatedMembersOfOriginalPolicyGroup.add(subnet);
					}
				}
				subnetOriginalPolicyGroup.setFieldValue("members", updatedMembersOfOriginalPolicyGroup);
				cmsClient.updateEntity(subnetOriginalPolicyGroup, context);
				LOG.DEBUG(CMSUpdate.class, "add asset subnet to the new policyGroup:"+policyGroup.getFieldValue("resourceId"));
				cmsClient.createRelationship(policyGroup, "members", assetSubnet, context);
			}
			else{
				LOG.DEBUG(CMSUpdate.class, "same policyGroup and no need to change the spc info for asset:"+assetId);
			}
			
		}else{
			LOG.DEBUG(CMSUpdate.class, "no policyGroup found for subnet:"+assetSubnet.getFieldValue("resourceId")+",directly adding to the new policyGroup");
			cmsClient.createRelationship(policyGroup, "members", assetSubnet, context);
		}
		return addedSubnet;
		
	}
	
	
	
	/**
	 * 
	 * @param assetId
	 * @param spcEpUrl
	 * @param mainNicSubnetResourceId
	 * @param user
	 * @return
	 * @throws Exception
	 */
	public static String sddzCreateOrUpdateAssetSpcRelationship(String assetId,String spcEpUrl,String mainNicSubnetResourceId,String user, boolean main) throws Exception{
		
		CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();
		CMSClientContext context = buildContext(user, "create or update spc info for asset:"+assetId +" with spc "+spcEpUrl+" for subnet "+mainNicSubnetResourceId);
		StringBuilder queryStr = new StringBuilder();
		queryStr.append("PolicyGroup[@resourceId=\"").append(spcEpUrl).append("\"]");
		ICMSEntity policyGroup = cmsClient.getSingleEntity(queryStr.toString(), context);
		if(null == policyGroup){
			throw new Exception("sddz policyGroup with resourceId:"+spcEpUrl+" not exist, skip register spc");
		}
		
		LOG.DEBUG(CMSUpdate.class, "create or update PolicyGroup->SPC link");
		String addedSubnet = mainNicSubnetResourceId;
		queryStr = new StringBuilder();
		queryStr.append("Subnet[@resourceId=\"").append(mainNicSubnetResourceId).append("\"]");
		ICMSEntity assetSubnet = cmsClient.getSingleEntity(queryStr.toString(), context);

		if(null == assetSubnet){
			LOG.DEBUG(CMSUpdate.class, "no register subnet found for asset:"+assetId);
			String mainNetworkAndMaskSplits[] = mainNicSubnetResourceId.split("/");
			List<Entity> subnets = StateServer.getInstance().sddzSubnetsByAssetNativeVlan(assetId, "1");
			if(null != subnets && subnets.size() > 0){
				for(Entity sEntity: subnets){
					String sResourceId = sEntity.getName();
					String networkAndMaskSplits[] = sResourceId.split("/");
					if(networkAndMaskSplits.length == 2){
						//only allow smaller scope subnet in cms to be registered when reported subnet not found.
						if(StringUtils.equalsIgnoreCase(mainNetworkAndMaskSplits[0], networkAndMaskSplits[0]) && Integer.valueOf(mainNetworkAndMaskSplits[1]) < Integer.valueOf(networkAndMaskSplits[1])){
							LOG.INFO(CMSUpdate.class, "a cms subnet "+sResourceId +" under the reported subnet "+mainNicSubnetResourceId+" for asset "+assetId);
							queryStr = new StringBuilder();
							addedSubnet = sResourceId;
							queryStr.append("Subnet[@resourceId=\"").append(sResourceId).append("\"]");
							assetSubnet = cmsClient.getSingleEntity(queryStr.toString(), context);
							break;
						}
					}
				}
			}
		}
		if(null == assetSubnet){
			throw new Exception("sddz payload reported subnet "+mainNicSubnetResourceId+" not found in CMS.");
		}
		queryStr = new StringBuilder();
		queryStr.append("PolicyGroup{@resourceId}.<Subnet>members[@resourceId=\"").append(assetSubnet.getFieldValue("resourceId")).append("\"]");
		ICMSEntity subnetOriginalPolicyGroup = cmsClient.getSingleEntity(queryStr.toString(), context);
		if(null != subnetOriginalPolicyGroup){
			if(!main){
				return null;
			}
			LOG.DEBUG(CMSUpdate.class, "sddz already exists policyGroup for the subnet:"+assetSubnet.getFieldValue("resourceId"));
			if(!subnetOriginalPolicyGroup.getFieldValue("resourceId").equals(policyGroup.getFieldValue("resourceId"))){
				LOG.DEBUG(CMSUpdate.class, "remove asset subnet from its original policyGroup:"+subnetOriginalPolicyGroup.getFieldValue("resourceId"));
				queryStr = new StringBuilder();
				queryStr.append("PolicyGroup[@resourceId=\"").append(subnetOriginalPolicyGroup.getFieldValue("resourceId")).append("\"].<Subnet>members{@resourceId}");
				List<GenericCMSEntity> subnetMemebersOfOriginalPolicyGroup = cmsClient.getEntities(queryStr.toString(), context);
				List<GenericCMSEntity> updatedMembersOfOriginalPolicyGroup = new ArrayList<>();
				for(GenericCMSEntity subnet: subnetMemebersOfOriginalPolicyGroup){
					if(subnet.getFieldValue("resourceId").equals(assetSubnet.getFieldValue("resourceId"))){
						continue;
					}else{
						updatedMembersOfOriginalPolicyGroup.add(subnet);
					}
				}
				subnetOriginalPolicyGroup.setFieldValue("members", updatedMembersOfOriginalPolicyGroup);
				cmsClient.updateEntity(subnetOriginalPolicyGroup, context);
				LOG.DEBUG(CMSUpdate.class, "sddz add asset subnet to the new policyGroup:"+policyGroup.getFieldValue("resourceId"));
				cmsClient.createRelationship(policyGroup, "members", assetSubnet, context);
			}
			else{
				LOG.DEBUG(CMSUpdate.class, "sddz same policyGroup and no need to change the spc info for asset:"+assetId);
			}
			
		}else{
			LOG.DEBUG(CMSUpdate.class, "sddz no policyGroup found for subnet:"+assetSubnet.getFieldValue("resourceId")+",directly adding to the new policyGroup");
			cmsClient.createRelationship(policyGroup, "members", assetSubnet, context);
		}
		return addedSubnet;
		
	}
	
	public static boolean removeAssetSpcRelationship(String assetId,String mainNicSubnetResourceId,String user) throws Exception{
		
		String spcEpUrl = SPCCommonService.spcEndpointFromSelectedSubnetOfAsset(assetId, mainNicSubnetResourceId);
		if(StringUtils.isNotBlank(spcEpUrl)){
			try {
				URI uri = new URI(spcEpUrl);
				String spcEp = uri.getHost();
				CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
				CMSClientContext context = buildContext(user, "remove asset "+assetId+" subnet "+mainNicSubnetResourceId+" out from policygroup members "+spcEp);
				LOG.DEBUG(CMSUpdate.class,  "remove asset "+assetId+" subnet "+mainNicSubnetResourceId+" out from policygroup members "+spcEp);
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("PolicyGroup{@resourceId}.<Subnet>members[@resourceId=\"").append(mainNicSubnetResourceId).append("\"]");
				ICMSEntity subnetOriginalPolicyGroup = cmsClient.getSingleEntity(queryStr.toString(), context);
				LOG.DEBUG(CMSUpdate.class, "remove subnet "+mainNicSubnetResourceId+" out from policygroup members");
				queryStr = new StringBuilder();
				queryStr.append("PolicyGroup[@resourceId=\"").append(spcEp).append("\"].<Subnet>members{@resourceId}");
				List<GenericCMSEntity> subnetMemebersOfOriginalPolicyGroup = cmsClient.getEntities(queryStr.toString(), context);
				List<GenericCMSEntity> updatedMembersOfOriginalPolicyGroup = new ArrayList<>();
				for(GenericCMSEntity subnet: subnetMemebersOfOriginalPolicyGroup){
					if(subnet.getFieldValue("resourceId").equals(mainNicSubnetResourceId)){
						continue;
					}else{
						updatedMembersOfOriginalPolicyGroup.add(subnet);
					}
				}
				subnetOriginalPolicyGroup.setFieldValue("members", updatedMembersOfOriginalPolicyGroup);
				cmsClient.updateEntity(subnetOriginalPolicyGroup, context);
				return true;
			} catch (Exception e) {
				LOG.ERROR(CMSUpdate.class, "exception happens when remove spc relationship for asset "+assetId+","+e);
				return false;
			}
			
		}else{
			throw new Exception("no spc relationship exists in CMS for asset "+assetId);
			
		}
		
	}
	
	public static String removeAssetsAllSubnetPolicyGroup(String assetid,String subnetId,String user){
	
		String reString = "";
		try {
			StringBuilder query = new StringBuilder();
			query.append("Asset[@resourceId=\"").append(assetid).append("\"].asset!AssetServer.networkControllers.port.networkPorts!Vlan.subnets");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			CMSClientContext context = buildContext(user, "remove asset "+assetid+" all subnets out from  their policygroup member");
			List<GenericCMSEntity> subnets = cmsClient.getEntities(query.toString(), context);
			List<String> removedSubnets = new ArrayList<>();
			if(null != subnets && !subnets.isEmpty()){
				for(GenericCMSEntity subnet : subnets){
					String resourceId = subnet.getFieldValue("resourceId").toString();
					if(StringUtils.isNotBlank(subnetId)){
						if(!subnetId.equals(resourceId)){
							continue;
						}
					}else{
						if(removedSubnets.contains(resourceId)){
							reString += "already remove policygroup for asset:"+assetid+" subnet "+resourceId+";";
							continue;
						}
					}
					removedSubnets.add(resourceId);
					query = new StringBuilder();
					query.append("PolicyGroup{@resourceId}.<Subnet>members[@resourceId=\"").append(resourceId).append("\"]");
					ICMSEntity subnetOriginalPolicyGroup = cmsClient.getSingleEntity(query.toString(), context);
					if(null != subnetOriginalPolicyGroup){
						query = new StringBuilder();
						query.append("PolicyGroup[@resourceId=\"").append(subnetOriginalPolicyGroup.getFieldValue("resourceId")).append("\"].<Subnet>members{@resourceId}");
						List<GenericCMSEntity> subnetMemebersOfOriginalPolicyGroup = cmsClient.getEntities(query.toString(), context);
						List<GenericCMSEntity> updatedMembersOfOriginalPolicyGroup = new ArrayList<>();
						for(GenericCMSEntity originalSubnet: subnetMemebersOfOriginalPolicyGroup){
							if(originalSubnet.getFieldValue("resourceId").equals(resourceId)){
								continue;
							}else{
								updatedMembersOfOriginalPolicyGroup.add(originalSubnet);
							}
						}
						subnetOriginalPolicyGroup.setFieldValue("members", updatedMembersOfOriginalPolicyGroup);
						cmsClient.updateEntity(subnetOriginalPolicyGroup, context);
						reString += "successfully remove policygroup for asset:"+assetid+" subnet "+resourceId+";";
					}else{
						
						reString += "no policygroup found for asset:"+assetid+" subnet "+resourceId+";";
					}
					
				}
			}else{
				reString = "no subnets found for asset :"+assetid+",no need to remove policyGroups";
			}
			
		} catch (Exception e) {
			reString = "exception happens when remove asset "+assetid +" policyGroups,"+e;
		}
		return reString;
	}
	 
	/**
	 * cms data inconsistence issue leads fail to proceed assetServer creation and linked to asset, 
	 * need manually remove dangling assetServer
	 * 
	 * @param assetid
	 * @throws Exception
	 */
	public static void  cleanupDanglingAssetServer(String assetid,String user) throws Exception{
		
		if(StringUtils.isBlank(assetid)){
			return;
		}
		if(null == getAssetServer(assetid)){
			
			EntityResult assetResult = StateServer.getInstance().asset(null, assetid, SOURCE.DEFAULT);
			if(null != assetResult && assetResult.getTotalNum() == 1){
				Entity assetEntity = assetResult.getSingle();
				String serialNum = assetEntity.get(StateConstants.SERIAL);
				String assetServerResourceId = CMSUpdate.ASSET_SERVER_RESOURCEID_PREFIX+serialNum;
				StringBuilder quBuilder = new StringBuilder();
				quBuilder.append("AssetServer[@resourceId=\"").append(assetServerResourceId).append("\"]");
				
				CMSClientContext context = buildContext(user, "remove dangling assetServer for asset :"+assetid);
	            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
	            ICMSEntity assetServer = cmsClient.getSingleEntity(quBuilder.toString(), context);
	            if(null != assetServer){
	            	quBuilder = new StringBuilder();
	            	quBuilder.append("AssetServer[@resourceId=\"").append(assetServerResourceId).append("\"].asset{@resourceId}");
                	ICMSEntity assetEntityTmp = cmsClient.getSingleEntity(quBuilder.toString(), context);
                	if(null == assetEntityTmp){
                		LOG.DEBUG(CMSUpdate.class, "dangling assetServer found :"+assetServerResourceId);
                		cmsClient.deleteEntity(assetServer, context);
                	}else if(assetEntityTmp.getFieldValue("resourceId").toString().equalsIgnoreCase(assetid)){
                		throw new Exception("cms data inconsistence issue, please contact DL-eBay-Cloud-Remediation <DL-eBay-Cloud-Remediation@ebay.com> for deeper check");
                	}else{
                		throw new Exception("AssetServer "+assetServerResourceId +" still linked to asset "+assetEntityTmp.getFieldValue("resourceId")+" and can not simply removed, please check cms model.");
                	}
	            
	            }
				
			}
		}
		
		
	}
	
	/**
	 * 
	 * @param policyGroup
	 * @throws Exception
	 */
	public static void addOrUpdatePolicyGroup(String spc,String content,String action,String user) throws Exception{
		
		JSONObject spcJSONObject = JSONObject.fromObject(content);
		PolicyGroup policyGroup = new PolicyGroup();
		String resourceId = spcJSONObject.getString("spc_fqdn");

		CMSClientContext context = buildContext(user, action+" policy group "+resourceId);
        CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
        if(StringUtils.equalsIgnoreCase(action, "add") || StringUtils.equalsIgnoreCase(action, "create")){
    		if(StringUtils.isNotBlank(spc)) {
    			resourceId = spc;
    		}
        	policyGroup.setResourceId(resourceId);
        	policyGroup.setPolicyType("iaas");
        	policyGroup.setPolicy(getJSON(content));
        	cmsClient.createEntity(policyGroup, context);
        	try {
				Map<String, Entity> cResult = (Map<String, Entity>)CacheManager.getInstance().getMap("spc.list");
				if(cResult!=null && cResult.size()>0) {
					cResult.put(spc, new Entity(null,null,spc));
					CacheManager.getInstance().set("spc.list", cResult, 3600);
				}
			}catch(Exception ignore) {}
        }else{
    		if(StringUtils.isBlank(spc)) {
    			spc = resourceId;
    		}
        	StringBuffer query = new StringBuffer();
        	query.append("PolicyGroup[@resourceId=\"").append(spc).append("\"]");
        	ICMSEntity entity = cmsClient.getSingleEntity(query.toString(), context);
        	if(null == entity){
        		throw new Exception("update spc "+resourceId+" error , no entity exists in CMS");
        	}
        	entity.setFieldValue("policy", getJSON(content));
        	entity.setFieldValue("resourceId", spc);
        	cmsClient.updateEntity(entity, context);
        }
	}
	
}
