package com.ebay.cloud.reparo.stateserver;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang.StringUtils;
import org.codehaus.jackson.JsonNode;
import org.codehaus.jackson.node.ObjectNode;

import com.ebay.cloud.cms.typsafe.entity.GenericCMSEntity;
import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.cms.typsafe.service.CMSClientContext;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cms.CMSClient;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.heatmap.util.HeatMapUtil;
import com.ebay.cloud.reparo.jobs.cronjobs.VendorDoneSharkJob;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingCounter;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;


/*
 * Update for all "state" be it StateHub  or CMS as the source.
 */
public class StateUpdate {


	public static final class Counters {
		public static final RollingCounter
		CMSUpdates = RollingCounter.getCounter("CMS.Updates", "CMS updates", false),
		CMSErrors = RollingCounter.getCounter("CMS.Errors", "CMS write errors (object not found)", false),
		CMSFailures = RollingCounter.getCounter("CMS.Failures", "CMS write failures", false);
	}

	public static CMSClientContext buildContext(String user, String msg) {
		CMSClientContext context = new CMSClientContext();
		context.setComment(user + "@ebay.com:reparo - " + msg);
		context.setUser(user);
		return context;
	}

	public static void setAdminstatus(final String nodeServer, final String status, 
			final String user, final String msg) throws Exception {     
		if (!StateServerUtil.isAdminstatus(status)) {
			throw new Exception("Unsupported admin status: " + status);
        }
        //JIRA-3298
        if(LifeCycleManager.AdminStatus.SACHECK.name().equalsIgnoreCase(status)){
            if (!StateServer.getInstance().isVMEgligibleForSACHECKAndSunset(nodeServer)) {
                LOG.INFO(StateUpdate.class,"The node server "+nodeServer+"is not eligible for changing the admin status to SACHECK");
                return;
            }
        }
        CMSUpdate.setAdminStatus(nodeServer, status, user, msg);
	}

    public static void sddzSetAdminstatus(final String nodeServer, final String status,
            final String user, final String msg) throws Exception {
        if (!StateServerUtil.isAdminstatus(status)) {
            throw new Exception("sddz Unsupported admin status: " + status);
        }
        //JIRA-3298
        if(LifeCycleManager.AdminStatus.SACHECK.name().equalsIgnoreCase(status)){
            if (!StateServer.getInstance().isVMEgligibleForSACHECKAndSunset(nodeServer)) {
                LOG.INFO(StateUpdate.class,"The node server "+nodeServer+"is not eligible for changing the admin status to SACHECK");
                return;
            }
        }
        CMSUpdate.sddzSetAdminStatus(nodeServer, status, user, msg);
    }

	// Note: The id of the object can be a VM or a BM when moving to CMS directly.
	public static void setAssetstatus(final String nodeServer, final String status, 
        final String user, final String msg) 
	    throws Exception {
		if (!StateServerUtil.isAssetstatus(status)) {
			throw new Exception("Unsupported asset status: " + status);
        }

        //JIRA-3298
        if(StateServerUtil.ASSETSTATUS.decommed.toString().equalsIgnoreCase(status)){
            if (!StateServer.getInstance().isVMEgligibleForSACHECKAndSunset(nodeServer)) {
                LOG.INFO(StateUpdate.class,"The node server "+nodeServer+"is not eligible for changing the asset status to sunset");
                return;
            }
        }
        CMSUpdate.setAssetStatus(nodeServer, status, user, msg);
	}

    public static void sddzSetAssetstatus(final String nodeServer, final String status,
            final String user, final String msg) throws Exception {
        if (!StateServerUtil.isAssetstatus(status)) {
            throw new Exception("sddz Unsupported asset status: " + status);
        }

        //JIRA-3298
        if(StateServerUtil.ASSETSTATUS.decommed.toString().equalsIgnoreCase(status)){
            if (!StateServer.getInstance().isVMEgligibleForSACHECKAndSunset(nodeServer)) {
                LOG.INFO(StateUpdate.class,"The node server "+nodeServer+"is not eligible for changing the asset status to sunset");
                return;
            }
        }
        CMSUpdate.sddzSetAssetStatus(nodeServer, status, user, msg);
    }

    public static void setReparoUserData(final String assetid, final JSONObject userData,
                                       final String user, final String msg) throws Exception {
        if (userData == null) {
            return;
        }

        long expireTime = System.currentTimeMillis() +
                PaasContext.getIntProperty("cms.retryTimeout", 2000);
        int retries = 0;
        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
        Exception toThrow = null;
        do {
            try {
                CMSClientContext context = buildContext(user, msg);
                //use onboard auth as a workaround. In the future this will be replaced by reparo auth.
                CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("AssetServer[@type=\"bm\"]{*}.asset[@resourceId=\"");
                queryStr.append(assetid).append("\"]");
                ICMSEntity entity = cmsClient.getSingleEntity(queryStr.toString(), context);
                if (entity == null) {
                    Counters.CMSErrors.increment();
                    throw new Exception("Asset not found: " + assetid);
                }

                JsonNode userDataNode = (JsonNode) entity.getFieldValue("userData");
                if (userDataNode == null) {
                    userDataNode = CMSUpdate.getJSON("{}");
                }

                JsonNode reparoUserData = CMSUpdate.getJSON(userData.toString());
                ((ObjectNode)userDataNode).put("reparo", reparoUserData);

                entity.setFieldValue("userData", userDataNode);
                cmsClient.updateEntity(entity, context);
                LOG.DEBUG(StateUpdate.class,
                        "Successfully updated reparo user data in CMS for asset: " + assetid);
                Counters.CMSUpdates.increment();
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "Error updating reparo user data in CMS for asset: " + assetid +
                        " : " + e.getMessage();
                LOG.ERROR(StateUpdate.class, err);
                Counters.CMSFailures.increment();
                throw new StateException(err, e);
            }
        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "Error updating reparo user data in CMS for asset: " + assetid +
                " : " + toThrow.getMessage();
        LOG.ERROR(StateUpdate.class, err);
        Counters.CMSFailures.increment();
        throw new StateException(err, toThrow);
    }

    public static void sddzSetReparoUserData(final String assetid, final JSONObject userData,
            final String user, final String msg) throws Exception {
        if (userData == null) {
            return;
        }

        long expireTime = System.currentTimeMillis() +
                PaasContext.getIntProperty("cms.retryTimeout", 2000);
        int retries = 0;
        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
        Exception toThrow = null;
        do {
            try {
                CMSClientContext context = buildContext(user, msg);
                CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("AssetServer[@type=\"bm\"]{*}.asset[@resourceId=\"");
                queryStr.append(assetid).append("\"]");
                ICMSEntity entity = cmsClient.getSingleEntity(queryStr.toString(), context);
                if (entity == null) {
                    throw new Exception("sddz Asset not found: " + assetid);
                }

                JsonNode userDataNode = (JsonNode) entity.getFieldValue("userData");
                if (userDataNode == null) {
                    userDataNode = CMSUpdate.getJSON("{}");
                }

                JsonNode reparoUserData = CMSUpdate.getJSON(userData.toString());
                ((ObjectNode)userDataNode).put("reparo", reparoUserData);

                entity.setFieldValue("userData", userDataNode);
                cmsClient.updateEntity(entity, context);
                LOG.DEBUG(StateUpdate.class,
                        "sddz Successfully updated reparo user data in CMS for asset: " + assetid);
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "sddz Error updating reparo user data in CMS for asset: " + assetid +
                        " : " + e.getMessage();
                LOG.ERROR(StateUpdate.class, err);
                throw new StateException(err, e);
            }
        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "sddz Error updating reparo user data in CMS for asset: " + assetid +
                " : " + toThrow.getMessage();
        LOG.ERROR(StateUpdate.class, err);
        throw new StateException(err, toThrow);
    }

	public static void setHealthstatus(final String assetid, final String status, 
			final String user, final String msg) throws Exception {
		if (!StateServerUtil.isHealthstatus(status)) {
			throw new Exception("Unsupported health status: " + status);
		}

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
                queryStr.append("AssetServer[@type=\"bm\"]{*}.asset[@resourceId=\"");
                queryStr.append(assetid).append("\"]");
                ICMSEntity entity = cmsClient.getSingleEntity(queryStr.toString(), context);
                if (entity == null) {
                    Counters.CMSErrors.increment();
                    throw new Exception("Asset not found: " + assetid);
                }
                entity.setFieldValue("healthState", StateServerUtil.getCMSHealthState(status));
                cmsClient.updateEntity(entity, context);
                LOG.DEBUG(StateUpdate.class, 
                    "Successfully updated health status in CMS for asset: " + assetid);
                Counters.CMSUpdates.increment();
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "Error updating health status in CMS for asset: " + assetid +
                    " : " + e.getMessage();
                LOG.ERROR(StateUpdate.class, err);
                Counters.CMSFailures.increment();
                throw new StateException(err, e);
            }
        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "Error updating health status in CMS for asset: " + assetid +
            " : " + toThrow.getMessage();
        LOG.ERROR(StateUpdate.class, err);
        Counters.CMSFailures.increment();
        throw new StateException(err, toThrow);
	}
	
	
	public static void sddzSetHealthstatus(final String assetid, final String status, 
			final String user, final String msg) throws Exception {
		if (!StateServerUtil.isHealthstatus(status)) {
			throw new Exception("sddz Unsupported health status: " + status);
		}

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
                queryStr.append("AssetServer[@type=\"bm\"]{*}.asset[@resourceId=\"");
                queryStr.append(assetid).append("\"]");
                ICMSEntity entity = cmsClient.getSingleEntity(queryStr.toString(), context);
                if (entity == null) {                    
                    throw new Exception("sddz Asset not found: " + assetid);
                }
                entity.setFieldValue("healthState", StateServerUtil.getCMSHealthState(status));
                cmsClient.updateEntity(entity, context);
                LOG.INFO(StateUpdate.class, 
                    "sddz Successfully updated health status in CMS for asset: " + assetid);                
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "sddz Error updating health status in CMS for asset: " + assetid +
                    " : " + e.getMessage();
                LOG.ERROR(StateUpdate.class, err);                
                throw new StateException(err, e);
            }
        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "sddz Error updating health status in CMS for asset: " + assetid +
            " : " + toThrow.getMessage();
        LOG.ERROR(StateUpdate.class, err);        
        throw new StateException(err, toThrow);
	}
	
	public static void setPowerStatus(final String assetid, final String status, final String user, final String msg) throws Exception {
		if (!StateServerUtil.isPowerStatus(status)) {
			throw new Exception("Unsupported power status: " + status);
		}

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
                queryStr.append("AssetServer[@type=\"bm\"]{*}.asset[@resourceId=\"");
                queryStr.append(assetid).append("\"]");
                ICMSEntity entity = cmsClient.getSingleEntity(queryStr.toString(), context);
                if (entity == null) {
                    Counters.CMSErrors.increment();
                    throw new Exception("Asset not found: " + assetid);
                }
                entity.setFieldValue("managedPowerState", status);
                cmsClient.updateEntity(entity, context);
                LOG.DEBUG(StateUpdate.class, 
                    "Successfully updated power status in CMS for asset: " + assetid);
                Counters.CMSUpdates.increment();
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "Error updating power status in CMS for asset: " + assetid +
                    " : " + e.getMessage();
                LOG.ERROR(StateUpdate.class, err);
                Counters.CMSFailures.increment();
                throw new StateException(err, e);
            }
        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "Error updating power status in CMS for asset: " + assetid +
            " : " + toThrow.getMessage();
        LOG.ERROR(StateUpdate.class, err);
        Counters.CMSFailures.increment();
        throw new StateException(err, toThrow);
	}
	
    public static void sddzSetPowerStatus(final String assetid, final String status, final String user, final String msg)
            throws Exception {
        if (!StateServerUtil.isPowerStatus(status)) {
            throw new Exception("sddz Unsupported power status: " + status);
        }

        long expireTime = System.currentTimeMillis() + PaasContext.getIntProperty("cms.retryTimeout", 2000);
        int retries = 0;
        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
        Exception toThrow = null;
        do {
            try {
                CMSClientContext context = buildContext(user, msg);
                CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZReparoAuth();
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("AssetServer[@type=\"bm\"]{*}.asset[@resourceId=\"");
                queryStr.append(assetid).append("\"]");
                ICMSEntity entity = cmsClient.getSingleEntity(queryStr.toString(), context);
                if (entity == null) {
                    throw new Exception("sddz Asset not found: " + assetid);
                }
                entity.setFieldValue("managedPowerState", status);
                cmsClient.updateEntity(entity, context);
                LOG.INFO(StateUpdate.class, "sddz Successfully updated power status in CMS for asset: " + assetid);
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "sddz Error updating power status in CMS for asset: " + assetid + " : " + e.getMessage();
                LOG.ERROR(StateUpdate.class, err);
                throw new StateException(err, e);
            }
        } while (retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "sddz Error updating power status in CMS for asset: " + assetid + " : " + toThrow.getMessage();
        LOG.ERROR(StateUpdate.class, err);
        throw new StateException(err, toThrow);
    }
	
	public static void setAssetHealthDetail(String assetid,
        String detail, String user) throws Exception {
        CMSUpdate.createAssetHealthDetail(assetid, detail, user);
    }
	
	public static void setRackHealthDetail(String rackid,
        String detail, String user) throws Exception {
        CMSUpdate.createRackHealthDetail(rackid, detail, user);
    }
	
	public static void setIsAllocated(final String assetid, final boolean status, 
            final String user, final String msg) throws Exception {

        long expireTime = System.currentTimeMillis() +
            PaasContext.getIntProperty("cms.retryTimeout", 2000);
        int retries = 0;
        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
        Exception toThrow = null;
        do {
            try {
                CMSClientContext context = buildContext(user, msg);
                CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("AssetServer[@type=\"bm\"]{*}.asset[@resourceId=\"");
                queryStr.append(assetid).append("\"]");
                ICMSEntity entity = cmsClient.getSingleEntity(queryStr.toString(), context);
                if (entity == null) {
                    Counters.CMSErrors.increment();
                    throw new Exception("Asset not found: " + assetid);
                }
                entity.setFieldValue("isAllocated", status);
                cmsClient.updateEntity(entity, context);
                LOG.DEBUG(StateUpdate.class, 
                    "Successfully updated isAllocated in CMS for asset: " + assetid);
                Counters.CMSUpdates.increment();
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "Error updating isAllocated in CMS for asset: " + assetid +
                    " : " + e.getMessage();
                LOG.ERROR(StateUpdate.class, err);
                Counters.CMSFailures.increment();
                throw new StateException(err, e);
            }
        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "Error updating isAllocated in CMS for asset: " + assetid +
            " : " + toThrow.getMessage();
        LOG.ERROR(StateUpdate.class, err);
        Counters.CMSFailures.increment();
        throw new StateException(err, toThrow);
    }
	
	public static void setAssetServerManagedBy(final String assetid, final String owner, 
            final String user, final String msg) throws Exception {

        long expireTime = System.currentTimeMillis() +
            PaasContext.getIntProperty("cms.retryTimeout", 2000);
        int retries = 0;
        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
        Exception toThrow = null;
        do {
            try {
                CMSClientContext context = buildContext(user, msg);
                CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("AssetServer[@type=\"bm\"]{*}.asset[@resourceId=\"");
                queryStr.append(assetid).append("\"]");
                ICMSEntity entity = cmsClient.getSingleEntity(queryStr.toString(), context);
                if (entity == null) {
                    Counters.CMSErrors.increment();
                    throw new Exception("Asset not found: " + assetid);
                }
                entity.setFieldValue("managedBy", owner);
                cmsClient.updateEntity(entity, context);
                LOG.DEBUG(StateUpdate.class, 
                    "Successfully updated managedBy in CMS for asset: " + assetid);
                Counters.CMSUpdates.increment();
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "Error updating managedBy in CMS for asset: " + assetid +
                    " : " + e.getMessage();
                LOG.ERROR(StateUpdate.class, err);
                Counters.CMSFailures.increment();
                throw new StateException(err, e);
            }
        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "Error updating managedBy in CMS for asset: " + assetid +
            " : " + toThrow.getMessage();
        LOG.ERROR(StateUpdate.class, err);
        Counters.CMSFailures.increment();
        throw new StateException(err, toThrow);
    }

    public static void sddzSetAssetServerManagedBy(final String assetid, final String owner,
                                               final String user, final String msg) throws Exception {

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
                queryStr.append("AssetServer[@type=\"bm\"]{*}.asset[@resourceId=\"");
                queryStr.append(assetid).append("\"]");
                ICMSEntity entity = cmsClient.getSingleEntity(queryStr.toString(), context);
                if (entity == null) {
                    Counters.CMSErrors.increment();
                    throw new Exception("sddz Asset not found: " + assetid);
                }
                entity.setFieldValue("managedBy", owner);
                cmsClient.updateEntity(entity, context);
                LOG.DEBUG(StateUpdate.class,
                        "sddz Successfully updated managedBy in CMS for asset: " + assetid);
                Counters.CMSUpdates.increment();
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "sddz Error updating managedBy in CMS for asset: " + assetid +
                        " : " + e.getMessage();
                LOG.ERROR(StateUpdate.class, err);
                Counters.CMSFailures.increment();
                throw new StateException(err, e);
            }
        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "sddz Error updating managedBy in CMS for asset: " + assetid +
                " : " + toThrow.getMessage();
        LOG.ERROR(StateUpdate.class, err);
        Counters.CMSFailures.increment();
        throw new StateException(err, toThrow);
    }

	public static void setHealth(final String assetid, final String health, 
        final String user, final String msg) throws Exception {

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
                queryStr.append("AssetServer[@type=\"bm\"]{*}.asset[@resourceId=\"");
                queryStr.append(assetid).append("\"]");
                ICMSEntity entity = cmsClient.getSingleEntity(queryStr.toString(), context);
                if (entity == null) {
                    Counters.CMSErrors.increment();
                    throw new Exception("Asset not found: " + assetid);
                }
                if (StringUtils.isBlank(health)) {
                    cmsClient.deleteSingleField(entity, "health", context);
                } else {
                    entity.setFieldValue("health", health);
                    cmsClient.updateEntity(entity, context);
                }
                LOG.DEBUG(StateUpdate.class, 
                    "Successfully updated health in CMS for asset: " + assetid);
                Counters.CMSUpdates.increment();
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "Error updating health in CMS for asset: " + assetid +
                    " : " + e.getMessage();
                LOG.ERROR(StateUpdate.class, err);
                Counters.CMSFailures.increment();
                throw new StateException(err, e);
            }
        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "Error updating health in CMS for asset: " + assetid +
            " : " + toThrow.getMessage();
        LOG.ERROR(StateUpdate.class, err);
        Counters.CMSFailures.increment();
        throw new StateException(err, toThrow);
	}
	
	
	public static void sddzSetHealth(final String assetid, final String health, 
	        final String user, final String msg) throws Exception {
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
                queryStr.append("AssetServer[@type=\"bm\"]{*}.asset[@resourceId=\"");
                queryStr.append(assetid).append("\"]");
                ICMSEntity entity = cmsClient.getSingleEntity(queryStr.toString(), context);
                if (entity == null) {	                    
                    throw new Exception("sddz Asset not found: " + assetid);
                }
                if (StringUtils.isBlank(health)) {
                    cmsClient.deleteSingleField(entity, "health", context);
                } else {
                    entity.setFieldValue("health", health);
                    cmsClient.updateEntity(entity, context);
                }
                LOG.INFO(StateUpdate.class, 
                    "sddz Successfully updated health in CMS for asset: " + assetid);	                
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "sddz Error updating health in CMS for asset: " + assetid +
                    " : " + e.getMessage();
                LOG.ERROR(StateUpdate.class, err);	                
                throw new StateException(err, e);
            }
        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "sddz Error updating health in CMS for asset: " + assetid +
            " : " + toThrow.getMessage();
        LOG.ERROR(StateUpdate.class, err);	        
        throw new StateException(err, toThrow);
	}
	
	
	public static String getHealth(final String assetid){
		String health = null;
        try {                
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getReparoAuth();
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("AssetServer[@type=\"bm\"]{@health}.asset[@resourceId=\"");
            queryStr.append(assetid).append("\"]");
            ICMSEntity entity = cmsClient.getSingleEntity(queryStr.toString(),null);
            if (entity == null) {
                Counters.CMSErrors.increment();
                throw new Exception("Asset not found: " + assetid);
            }
            health = entity.getFieldValue("health").toString();
            LOG.DEBUG(StateUpdate.class, 
                "Successfully get health in CMS for asset: " + assetid);	                
            
        } catch (Exception e) {
        	LOG.ERROR(StateUpdate.class, e.getMessage());
        }
        return health;

	}

	public static void setAppStatus(final String appid, final String status, 
        final String user, final String msg) throws Exception {

        long expireTime = System.currentTimeMillis() +
            PaasContext.getIntProperty("cms.retryTimeout", 2000);
        int retries = 0;
        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
        Exception toThrow = null;
        do {
            try {
                CMSClientContext context = buildContext(user, msg);
                CMSClient cmsClient = StateServer.getInstance().getCMSManager().getReparoAuth();
                ICMSEntity entity = cmsClient.getSingleEntity("ApplicationService[@resourceId=\"" + appid + "\"]", context);
                if (entity == null) {
                    Counters.CMSErrors.increment();
                    throw new Exception("Application not found: " + appid);
                }
                entity.setFieldValue("lifeCycleState", status.toUpperCase());
                cmsClient.updateEntity(entity, context);
                LOG.DEBUG(StateUpdate.class, 
                    "Successfully updated application status in CMS for application: " + appid);
                Counters.CMSUpdates.increment();
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "Error updating application status in CMS for application: " + 
                    appid + " : " + e.getMessage();
                LOG.ERROR(StateUpdate.class, err);
                Counters.CMSFailures.increment();
                throw new StateException(err, e);
            }
        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "Error updating application status in CMS for application: " + 
            appid + " : " + toThrow.getMessage();
        LOG.ERROR(StateUpdate.class, err);
        Counters.CMSFailures.increment();
        throw new StateException(err, toThrow);
	}

    // bmcDetails is expected to be a JSON string
	public static void updateBMCDetails(String assetid, String bmcDetails, 
        String user, String msg) throws Exception{
		
        long expireTime = System.currentTimeMillis() +
            PaasContext.getIntProperty("cms.retryTimeout", 2000);
        int retries = 0;
        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
        Exception toThrow = null;
        do {
            try {
                CMSClientContext context = buildContext(user, msg);
                CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("AssetServer[@type=\"bm\"]{*}.asset[@resourceId=\"");
                queryStr.append(assetid).append("\"]");
                ICMSEntity entity = cmsClient.getSingleEntity(queryStr.toString(), context);
                if (entity == null) {
                    Counters.CMSErrors.increment();
                    throw new Exception("Asset not found: " + assetid);
                }
                entity.setFieldValue("bmc", CMSUpdate.getJSON(bmcDetails));
                cmsClient.updateEntity(entity, context);
                LOG.DEBUG(StateUpdate.class, 
                    "Successfully updated bmc in CMS for asset: " + assetid);
                Counters.CMSUpdates.increment();
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "Error updating bmc in CMS for asset: " + assetid +
                    " : " + e.getMessage();
                LOG.ERROR(StateUpdate.class, err);
                Counters.CMSFailures.increment();
                throw new StateException(err, e);
            }
        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "Error updating bmc in CMS for asset: " + assetid +
            " : " + toThrow.getMessage();
        LOG.ERROR(StateUpdate.class, err);
        Counters.CMSFailures.increment();
        throw new StateException(err, toThrow);
	}
	
	
	public static void sddzUpdateBMCDetails(String assetid, String bmcDetails, 
        String user, String msg) throws Exception{
		
        long expireTime = System.currentTimeMillis() +
            PaasContext.getIntProperty("cms.retryTimeout", 2000);
        int retries = 0;
        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
        Exception toThrow = null;
        do {
            try {
                CMSClientContext context = buildContext(user, msg);
                CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("AssetServer[@type=\"bm\"]{*}.asset[@resourceId=\"");
                queryStr.append(assetid).append("\"]");
                ICMSEntity entity = cmsClient.getSingleEntity(queryStr.toString(), context);
                if (entity == null) {                    
                    throw new Exception("sddz Asset not found: " + assetid);
                }
                entity.setFieldValue("bmc", CMSUpdate.getJSON(bmcDetails));
                cmsClient.updateEntity(entity, context);
                LOG.DEBUG(StateUpdate.class, 
                    "sddz Successfully updated bmc in CMS for asset: " + assetid);                
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "sddz Error updating bmc in CMS for asset: " + assetid +
                    " : " + e.getMessage();
                LOG.ERROR(StateUpdate.class, err);                
                throw new StateException(err, e);
            }
        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "sddz Error updating bmc in CMS for asset: " + assetid +
            " : " + toThrow.getMessage();
        LOG.ERROR(StateUpdate.class, err);        
        throw new StateException(err, toThrow);
	}
	
	public static void setRackStatus(final String rackid, final String status, 
			final String user, final String msg) throws Exception {
		if (!StateServerUtil.isRackstatus(status)) {
			throw new Exception("Unsupported rack status: " + status);
		}

        long expireTime = System.currentTimeMillis() +
            PaasContext.getIntProperty("cms.retryTimeout", 2000);
        int retries = 0;
        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
        Exception toThrow = null;
        do {
            try {
                CMSClientContext context = buildContext(user, msg);
                CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("Rack[@resourceId=\"");
                queryStr.append(rackid).append("\"]");
                ICMSEntity entity = cmsClient.getSingleEntity(queryStr.toString(), context);
                if (entity == null) {
                    Counters.CMSErrors.increment();
                    throw new Exception("Rack not found: " + rackid);
                }
                entity.setFieldValue("healthState", StateServerUtil.getCMSHealthState(status));
                cmsClient.updateEntity(entity, context);
                LOG.DEBUG(StateUpdate.class, 
                    "Successfully updated status in CMS for rack: " + rackid);
                Counters.CMSUpdates.increment();
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "Error updating status to '" + status + 
                    "' for CMS rack: " + rackid + " : " + e.getMessage();
                LOG.ERROR(StateUpdate.class, err);
                Counters.CMSFailures.increment();
                throw new StateException(err, e);
            }
        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "Error updating status to '" + status + 
            "' for CMS rack: " + rackid + " : " + toThrow.getMessage();
        LOG.ERROR(StateUpdate.class, err);
        Counters.CMSFailures.increment();
        throw new StateException(err, toThrow);
	}
	
	
	public static void setRackManagedBy(final String rackid, final String managedBy, 
			final String user, final String msg) throws Exception {
		if (!StringUtils.equalsIgnoreCase(managedBy, "stratusrack") && !StringUtils.equalsIgnoreCase(managedBy, "ironic") && !StringUtils.equalsIgnoreCase(managedBy, "stratus") && !StringUtils.equalsIgnoreCase(managedBy, "tess")) {
			throw new Exception("Unsupported rack status: " + managedBy);
		}

        long expireTime = System.currentTimeMillis() +
            PaasContext.getIntProperty("cms.retryTimeout", 2000);
        int retries = 0;
        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
        Exception toThrow = null;
        do {
            try {
                CMSClientContext context = buildContext(user, msg);
                CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("Rack[@resourceId=\"");
                queryStr.append(rackid).append("\"]");
                ICMSEntity entity = cmsClient.getSingleEntity(queryStr.toString(), context);
                if (entity == null) {
                    Counters.CMSErrors.increment();
                    throw new Exception("Rack not found: " + rackid);
                }
                entity.setFieldValue("managedBy", managedBy.toLowerCase());
                cmsClient.updateEntity(entity, context);
                LOG.DEBUG(StateUpdate.class, 
                    "Successfully updated managedby managedBy in CMS for rack: " + rackid);
                Counters.CMSUpdates.increment();
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "Error updating managedBy to '" + managedBy + 
                    "' for CMS rack: " + rackid + " : " + e.getMessage();
                LOG.ERROR(StateUpdate.class, err);
                Counters.CMSFailures.increment();
                throw new StateException(err, e);
            }
        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "Error updating managedBy to '" + managedBy + 
            "' for CMS rack: " + rackid + " : " + toThrow.getMessage();
        LOG.ERROR(StateUpdate.class, err);
        Counters.CMSFailures.increment();
        throw new StateException(err, toThrow);
	}


	public static void createLomInterfaceConfiguredOnNodeRelationship(String lomIp,
			String lomInterface) throws Exception {
		EntityResult lomInterfaceObj = StateServer.getInstance().interfaceOnLom(lomIp);
		if(lomInterfaceObj.getTotalNum() > 0){
			StateDelete.removeLomConfiguredOnInterfaceRelationship(lomIp);
		}
		
	}

	public static void createFQDNReferstoNodeLomRelationship(String fqdn, 
        String lomip) throws Exception{
		if (StringUtils.isBlank(fqdn) || StringUtils.isBlank(lomip)) {
			return;
        }
	}
	
	public static void upgradeNodetoNodeLom(String lomip) throws Exception{
		if (!StringUtils.isBlank(lomip)) {
        }
	}
	
	public static void updateFQDNType(String fqdn, String type, 
        String ip, String user) throws Exception {
		if (!StringUtils.isBlank(fqdn) && !StringUtils.isBlank(type)) {
            CMSUpdate.createDNSRecordEntity(fqdn, ip, user);
		}
	}

	public static void updateResourceCapability(String assetid, 
        String resourceCapability, String user) throws Exception{
		if (!StringUtils.isBlank(resourceCapability)) {
			CMSUpdate.setResourceCapability(assetid, resourceCapability, user);
		}
	}
	
	public static void updateComputeImage(String computeip, 
        String imagename, String user) throws Exception{
        if (StringUtils.isNotBlank(computeip) && StringUtils.isNotBlank(imagename)) {
            CMSUpdate.setComputeImage(computeip, imagename, user);
        }
	 }

	public static String createNodeLomtoAssetRelationship(String lomip, String assetid, String macAddress,
        String user) throws Exception {
        return CMSUpdate.createNodeLomtoAssetServerRelationship(lomip, assetid, macAddress, user);
	}

	public static void createNode(final String ip, String fqdn, String assetid, 
        String user) throws Exception {
        CMSUpdate.createNode(ip, fqdn, assetid, user);
	}

	public static void updateNode(final String ip, String fqdn, String assetid, 
	        String user) throws Exception {
	        CMSUpdate.updateNode(ip, fqdn, assetid, user);
		}
	public static void setRackLifecycle(final String rackid, final String status, 
			final String user, final String msg) throws Exception {
		if (!StateServerUtil.isLifecyclestatus(status)) {
			throw new Exception("Unsupported lifecycle status: " + status);
		}

        long expireTime = System.currentTimeMillis() +
            PaasContext.getIntProperty("cms.retryTimeout", 2000);
        int retries = 0;
        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
        Exception toThrow = null;
        do {
            try {
                CMSClientContext context = buildContext(user, msg);
                CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("Rack[@resourceId=\"");
                queryStr.append(rackid).append("\"]");
                ICMSEntity entity = cmsClient.getSingleEntity(queryStr.toString(), context);
                if (entity == null) {
                    Counters.CMSErrors.increment();
                    throw new Exception("Rack not found: " + rackid);
                }
                entity.setFieldValue("lifeCycleState", status);
                cmsClient.updateEntity(entity, context);
                LOG.DEBUG(StateUpdate.class, 
                    "Successfully updated lifeCycleState in CMS for rack: " + rackid);
                Counters.CMSUpdates.increment();
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "Error updating lifeCycleState to '" + 
                    status + "' for CMS rack: " + rackid + " : " + e.getMessage();
                LOG.ERROR(StateUpdate.class, err);
                Counters.CMSFailures.increment();
                throw new StateException(err, e);
            }
        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "Error updating lifeCycleState to '" + 
            status + "' for CMS rack: " + rackid + " : " + toThrow.getMessage();
        LOG.ERROR(StateUpdate.class, err);
        Counters.CMSFailures.increment();
        throw new StateException(err, toThrow);
	}

	public static void setRackOwner(final String rackid, final String owner, 
        final String user, final String msg) throws Exception {

        long expireTime = System.currentTimeMillis() +
            PaasContext.getIntProperty("cms.retryTimeout", 2000);
        int retries = 0;
        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
        Exception toThrow = null;
        do {
            try {
                CMSClientContext context = buildContext(user, msg);
                CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("Rack[@resourceId=\"");
                queryStr.append(rackid).append("\"]");
                ICMSEntity entity = cmsClient.getSingleEntity(queryStr.toString(), context);
                if (entity == null) {
                    Counters.CMSErrors.increment();
                    throw new Exception("Rack not found: " + rackid);
                }
                entity.setFieldValue("managedBy", owner);
                cmsClient.updateEntity(entity, context);
                LOG.DEBUG(StateUpdate.class, 
                    "Successfully updated owner(managed by) in CMS for rack: " + rackid);
                Counters.CMSUpdates.increment();
                return;
            } catch (Exception ce) {
                toThrow = ce;
            }

            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                final String err = "Error updating owner(managed by) to '" + 
                    owner + "' for CMS rack: " + rackid + " : " + e.getMessage();
                LOG.ERROR(StateUpdate.class, err);
                Counters.CMSFailures.increment();
                throw new StateException(err, e);
            }
        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);

        final String err = "Error updating owner(managed by) to '" + 
            owner + "' for CMS rack: " + rackid + " : " + toThrow.getMessage();
        LOG.ERROR(StateUpdate.class, err);
        Counters.CMSFailures.increment();
        throw new StateException(err, toThrow);
	}
	
	/**
	 * @deprecated
	 * should not add fqdn in cms directly, dns api will take care of it
	 * @param fqdn
	 * @param user
	 * @throws Exception
	 */
	public static void addFqdn(final String fqdn, final String user)
	    throws Exception {

        try {
            List<Entity> fqdnList = StateServer.getInstance().searchFqdn(fqdn, 
                StateServer.SOURCE.CMS);
            if ((fqdnList != null) && (fqdnList.size() > 0)) {
                LOG.DEBUG(StateUpdate.class, "FQDN Already exists in CMS: " + fqdn);
            } else {
                CMSClientContext context = buildContext(user, "Adding FQDN");
                CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
                GenericCMSEntity fromEntity = new GenericCMSEntity();
                fromEntity.setFieldValue("_type", "FQDN");
                fromEntity.setFieldValue("resourceId", fqdn);
                fromEntity.setFieldValue("fqdn", fqdn);
                cmsClient.createEntity(fromEntity, context);
                LOG.DEBUG(StateUpdate.class, "Successfully added FQDN CMS: " + fqdn);
                Counters.CMSUpdates.increment();
            }	            
        } catch (Exception e) {
            final String err = "Error Adding FQDN entity : " + fqdn +
                " : " + e.getMessage();
            LOG.ERROR(StateUpdate.class, err);
            Counters.CMSFailures.increment();
            throw new StateException(err, e);
	    }
	}
	
	public static void updateFQDNAttributeonNodeLom(String fqdn, String lomip) throws Exception{
        //Todo: Ravi Punati. Why there is no call into CMS?
	}
	
	public static void registerAssetUpdateWiri(final String assetid, 
        Map<String, String> attributes, String mbSerialNumber, JSONArray dimmList, String user) throws Exception {
        CMSUpdate.registerAssetUpdateWiri(assetid, attributes, mbSerialNumber, dimmList, user);
    }

    // FIX THIS sambar - This mixes ODB and CMS changes in the same call so we will
    // always throw an exception for now, but we should try to clean this up into separate
    // blocks (ODB/CMS).
	public static void registerAssetModel(final String assetid, 
        final String eth0Mac, final String spMac, final boolean hasNS, 
        String user, TaskStatusData task) throws Exception {
		try {
	        CMSUpdate.registerAssetModel(assetid, eth0Mac, spMac, hasNS, user);
	        try{
	            TraceAndSnowService trace = TraceAndSnowService.getService();
	            long startTime = System.currentTimeMillis();
	            String asset_tag = StateServer.getInstance().getAssetTag(assetid, SOURCE.DEFAULT);
	            String status = trace.createCloudTMAUpdate(assetid, spMac, eth0Mac, null, asset_tag);
	            if (StringUtils.isBlank(status)) {
	            	task.updateStatus(JobStatusEnum.EXECUTING, 
	    	                "Updating TMA with asset tag, ethmac and lom mac empty return status.");
	                LOG.ERROR(StateUpdate.class, "Failed performing TMA Update for lom/ethmac of asset: " + assetid);
	            } else if ("success".equalsIgnoreCase(status)){
	            	task.updateStatus(JobStatusEnum.EXECUTING, 
	                "Succesfully updated TMA with asset tag, ethmac and lom mac from the payload");
	                LOG.DEBUG(StateUpdate.class, "Succesfully performed TMA Update for lom/ethmac of asset: " + assetid);
	            } else {
	            	task.updateStatus(JobStatusEnum.EXECUTING, 
	                "Updating TMA with asset tag, ethmac and lom mac return status: "+status);
	                LOG.DEBUG(StateUpdate.class, "TMA Update for lom/ethmac of asset: " + assetid + " returns: " + status);
	            }
	            long endTime = System.currentTimeMillis();
	            long timeTaken = (endTime-startTime)/1000;
	            LOG.DEBUG(StateUpdate.class, "Time for TMA update in secs: "+ Long.toString(timeTaken));
	        }catch(Exception e){
	        	task.updateStatus(JobStatusEnum.EXECUTING, 
                "Failed updating TMA with asset tag, ethmac and lom mac");
	            LOG.ERROR(StateUpdate.class, e, "TMA update failure: "+e.getMessage());
	        }
		} catch (Exception e) {
			final String err = "Error registering asset model for assetid: " + assetid +
				" : " + e.getMessage();
			LOG.ERROR(StateUpdate.class, err);
            throw new StateException(err, e);
		}
	}
	
	public static void fetchOrCreateInterface(final String interfaceMoName) 
        throws Exception {
        //Todo: Ravi Punati. Why is this empty?
    }
	
	public static void addConfigurationRelationship(final String serial, 
        final String hwmodel, final String skuconfig, final String assetid, 
        String user) throws Exception {
        CMSUpdate.addConfigurationRelationship(serial, hwmodel, skuconfig, assetid, user);
    }
	
	public static void addOrUpdateConfigurationRelationship(String serial, String hwmodel, String skuconfig, String assetid, String user) throws Exception {
		CMSUpdate.addOrUpdateConfigurationRelationship(serial, hwmodel, skuconfig, assetid, user);
	}
	
	public static Map<String, String> addOrUpdateReservedResource(List<String> assetList, String rr, String user){
		try {
			ExecutorService executorService = PaasContext.newFixedThreadPool(30, 3000);		
			Map<String, String> resultMap = new HashMap<String, String>();	
			Collections.synchronizedMap(resultMap);
			for (String assetid : assetList) {				
				if (StringUtils.isNotBlank(assetid)) {	
					executorService.submit(new Callable<Void>() {
						@Override
						public Void call() throws Exception {															
							try {
								try {
									CMSUpdate.addOrUpdateReservedResourcesForAssetServer(assetid, rr, user);
								}catch(Exception ignore) {}
								CMSUpdate.addOrUpdateReservedResourcesForAsset(assetid, rr, user);
								resultMap.put(assetid, "success");
								try {
					            	SnowClient.getService().updateRRState(assetid, rr);
					            }catch(Exception e) {
					            	LOG.ERROR(this, e, "ReservedResource modification failure for snow on "+assetid+": " + e.getMessage());
					            }
							} catch (Exception e) {
								resultMap.put(assetid, "failed. "+e.getMessage());
								LOG.ERROR(HeatMapUtil.class, e, "error update rr for " + assetid);
							}
							return null;
						}			
					});
				}
			}
			executorService.shutdown();
            try {
            	executorService.awaitTermination(5, TimeUnit.MINUTES);
            } catch (Exception ex) {
            	LOG.ERROR(VendorDoneSharkJob.class, "update rr executor timed out");
            }
			
			return resultMap;
		}catch(Exception e) {
			return null;
		}
		
	}

    public static Map<String, String> sddzAddOrUpdateReservedResource(List<String> assetList, String rr, String user){
        try {
            ExecutorService executorService = PaasContext.newFixedThreadPool(30, 3000);
            Map<String, String> resultMap = new HashMap<String, String>();
            Collections.synchronizedMap(resultMap);
            for (String assetid : assetList) {
                if (StringUtils.isNotBlank(assetid)) {
                    executorService.submit(new Callable<Void>() {
                        @Override
                        public Void call() throws Exception {
                            try {
                                try {
                                    CMSUpdate.sddzAddOrUpdateReservedResourcesForAssetServer(assetid, rr, user);
                                }catch(Exception ignore) {}
                                CMSUpdate.sddzAddOrUpdateReservedResourcesForAsset(assetid, rr, user);
                                resultMap.put(assetid, "success");
//                                try {
//                                    SnowClient.getService().updateRRState(assetid, rr);
//                                }catch(Exception e) {
//                                    LOG.ERROR(this, e, "SDDZ ReservedResource modification failure for snow on "+assetid+": " + e.getMessage());
//                                }
                            } catch (Exception e) {
                                resultMap.put(assetid, "failed. "+e.getMessage());
                                LOG.ERROR(HeatMapUtil.class, e, "error update rr for " + assetid);
                            }
                            return null;
                        }
                    });
                }
            }
            executorService.shutdown();
            try {
                executorService.awaitTermination(5, TimeUnit.MINUTES);
            } catch (Exception ex) {
                LOG.ERROR(VendorDoneSharkJob.class, "update sddz rr executor timed out");
            }

            return resultMap;
        }catch(Exception e) {
            return null;
        }

    }
	
	public static void addReservedResource(final String assetid, 
        final String rrName, String user) throws Exception {
        CMSUpdate.addReservedResource(assetid, rrName, user);
    }

    public static void addNonLinkedUpInterfaces(String assetid,
        JSONArray interfaces, String user) throws Exception {
        CMSUpdate.createNonLinkedUpInterfaces(assetid, interfaces, user);
    }
    
    public static boolean updateLomInterfaceMac(String assetid,
        String oldMac, String newMac, String user) throws Exception {
        return CMSUpdate.updateLomInterfaceMac(assetid, oldMac, newMac, user);
    }
    
    public static void linkNodeServerToInterface(String ipAddress, String ifName) throws Exception {
        //Todo: Ravi Punati. Why is this empty?
    }
    
    public static void linkNodeInterface(String ipAddress, String ifName) throws Exception {
        //Todo: Ravi Punati. Why is this empty?
    }
    
	public static void setFaultDomain(final String moId, final String faultDomain, 
        final String user, final String msg) throws Exception {
		CMSUpdate.setFaultDomain(moId, faultDomain, user, msg);
	}
	
	public static boolean createResourceGroup(final String resourceGroup, 
        final String managerdl, final String user) {
        return CMSUpdate.createResourceGroup(resourceGroup, managerdl, user);
	}
	
	public static boolean deleteResourceGroup(final String resourceGroup, 
            final String user) {
        return CMSUpdate.deleteResourceGroup(resourceGroup, user);             
    }
	
	public static boolean deleteSkuConfiguration(final String resourceId, 
            final String user) {
        return CMSUpdate.deleteSkuConfiguration(resourceId, user);             
    }
	
	public static boolean updateNSToRG(final String ipaddress, 
        final String resourceGroup, final String user) {
        return CMSUpdate.updateNSToRG(ipaddress, resourceGroup, user);             
    }
	
	// CMS method - connectPortToNetworkController().
	public static void addRelationship(String relationshipType, String toObjectName, 
        String fromObjectName, String comment) throws Exception {
        //Todo: Ravi Punati. Why is this empty?
	}
	
	public static boolean createOrUpdateSkuConfiguration(Entity skuconfiguration, 
        String action, String user, String comments) {
        boolean cmsupdate = CMSUpdate.createSkuConfiguration(skuconfiguration, null, action, user, comments);
        return cmsupdate;
	}
	
	public static boolean createOrUpdateServerhwmodel(Entity serverhwmodel, 
        String action, String user, String comments) {
        boolean cmsupdate = CMSUpdate.createServerhwmodel(serverhwmodel, null, action, user, comments);
        return cmsupdate;
	}
	
	public static boolean createServerSku(Entity serversku, String action, 
        String user, String comments) {
        boolean cmsupdate = CMSUpdate.createServersku(serversku, action, user, comments);
        return cmsupdate;
	}
	
	public static boolean updateServerSku(Entity serversku, String user, String ticketId) {
		String comments = StateConstants.UPDATED + " " + "SKU change CR ticket " + ticketId;
		boolean cmsupdate = CMSUpdate.updateServerSku(serversku, user, comments);
        return cmsupdate;
	}
	
	public static boolean addSkuconfigAndServerHWModelRelationship(String skuconfiguration, 
        String serverhwmodel, String user, String comments) {
        boolean cmsupdate = CMSUpdate.addSkuConfigAndServerHWModelRelationship(skuconfiguration, serverhwmodel, user, comments);
        return cmsupdate;
	}
	
	public static boolean addServerHWModelAndServerSkuRelationship(String serverhwmodel, 
        String serversku, String user, String comments) {
        boolean cmsupdate = CMSUpdate.addServerHWModelAndServerSkuRelationship(serverhwmodel, serversku, user, comments);
        return cmsupdate;
	}
	
	public static boolean addPortNodeDeviceRelationship(String networkPort, String networkDevice, String user, String comments) {
		boolean cmsupdate = CMSUpdate.updatePortNodeDeviceRelationship(networkPort, networkDevice, user, comments);
        return cmsupdate;
	}
	
	public static boolean createPortToVlanRelationship(String port, String vlan, String user) {
		boolean cmsupdate = CMSUpdate.connectPortToVlan(port, vlan, user);
        return cmsupdate;
	}
	
	public static boolean createupdatevrf(String subnetid, Entity vrfe, String user) {
		try {
			CMSUpdate.createupdatevrf(subnetid, vrfe, user);
			Counters.CMSUpdates.increment();
			return true;
		} catch (Exception e) {
			LOG.ERROR(StateUpdate.class, "Failed to sync vrf; "+e.getMessage());
			Counters.CMSFailures.increment();
		}
		return false;
	}

	public static void setAssetForTechrefresh(String assetid, String owner) throws Exception{
		StateUpdate.setHealthstatus(assetid, StateServerUtil.HEALTHSTATUS.SeeDetail.toString(), 
				owner, "Marking the asset for Tech Refresh project");
		StateUpdate.setAssetHealthDetail(assetid, "TechRefresh", owner);
	}
	
	public static void setRackForTechrefresh(String rackId, String owner) throws Exception{
		StateUpdate.setRackStatus(rackId, StateServerUtil.RACKSTATUS.SeeDetail.toString(), 
				owner, "Marking the rack for Tech Refresh project");
		StateUpdate.setRackHealthDetail(rackId, "TechRefresh", owner);
	}
	
	public static void setAssetFromTechrefreshToHealthy(String assetid, String owner) throws Exception{
		StateUpdate.setHealthstatus(assetid, StateServerUtil.HEALTHSTATUS.Healthy.toString(), 
				owner, "Marking the asset from Tech Refresh to Healthy due to capacity crunch");
		StateUpdate.setAssetHealthDetail(assetid, null, owner);
	}
	
	public static void setRackFromTechrefreshToHealthy(String rackId, String owner) throws Exception{
		StateUpdate.setRackStatus(rackId, StateServerUtil.RACKSTATUS.Healthy.toString(), 
				owner, "Marking the rack from Tech Refresh to Healthy due to capacity crunch");
		StateUpdate.setRackHealthDetail(rackId, null, owner);
	}
	
	/**
	 * get sku linking to asset first and compare it to the data storing in the userData of Asset. 
	 * If there is not matching, add the sku name and date into userData,other wise, update the date.
	 * @param assetId
	 * @param user
	 * @throws Exception
	 */
	public static String addSKUChangeHistory(String assetId, String user) {
		Entity skuEntity = StateServer.getInstance().skuOnAsset(assetId, SOURCE.CMS);
		String skuName = skuEntity.getName();
		CMSClient cmsClient;
		try {
			cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
		} catch (Exception e) {
			String msg = "CMS client instantiation failed.";
			LOG.ERROR(StateUpdate.class, e, msg);
			return msg;
		}
		CMSClientContext context = buildContext(user, "Setting the SKU change history of the asset.");
		StringBuilder sb = new StringBuilder();
		sb.append("Asset[@resourceId=\"" + assetId + "\"]{@userData, @resourceId}");
		// query asset
		GenericCMSEntity asset = (GenericCMSEntity) cmsClient.getSingleEntity(sb.toString(), context);
		
		// transform user data from asset and build a JSONObject to store it
		JSONObject userDataJson = null;
		if (asset.hasField("userData") && asset.getFieldValue("userData")!=null) {
			Object userDataObject = asset.getFieldValue("userData");
			try {
				userDataJson = JSONObject.fromObject(userDataObject.toString());
			} catch (Exception e) {
				String msg = userDataObject.toString() + " is not valid Json.";
				LOG.ERROR(StateUpdate.class, msg);
				return msg;
			}
		} else {
			userDataJson = new JSONObject();
		}
		
		// get sku history data from the JSONObejct and store it as a JSONArray
		String field = PaasContext.getProperty("asset.userdata.sku", "sku_history");
		JSONArray skuhistory = null;
		if (userDataJson.containsKey(field) && userDataJson.get(field)!=null) {
			try {
				skuhistory = userDataJson.getJSONArray(field);
			} catch (Exception e) {
				String msg = userDataJson + " doesn't contains " + field + " as a JsonArray.";
				LOG.ERROR(StateUpdate.class, msg);
				return msg;
			}
			if (skuhistory == null) {
				skuhistory = new JSONArray();
			} else {
				return insertAndUpdateSKU(cmsClient, context, skuName, asset, skuhistory, userDataJson);
			}
		} else {
			skuhistory = new JSONArray();
		}
		return insertAndUpdateSKU(cmsClient, context, skuName, asset, skuhistory, userDataJson);
	}
	
	private static String insertAndUpdateSKU(CMSClient cmsClient, CMSClientContext context, String skuName, GenericCMSEntity asset, JSONArray skuhistory, JSONObject userDataJson ) {
		String field = PaasContext.getProperty("asset.userdata.sku", "sku_history");
		if (skuhistory.isEmpty()) {
			skuhistory.add(newSKURecordJson(skuName));
		} else {
			int size = skuhistory.size();
			JSONObject latestSku = skuhistory.getJSONObject(size-1);
			String lastsku = (String) latestSku.get("sku");
			// update the date if the sku is the last one of contained sku
			if (!StringUtils.isBlank(lastsku) && lastsku.equals(skuName)) {
				skuhistory.getJSONObject(size-1).put("date", new SimpleDateFormat("MM/dd/yyyy HH:mm:ss").format(new Date()));
				JSONObject updated = JSONObject.fromObject(asset.getFieldValue("userData").toString());
				updated.put(field, skuhistory);
				try {
					updateAsset(cmsClient, asset, updated, context);
				} catch (Exception e) {
					String msg = "Data transform failed.";
					LOG.ERROR(StateUpdate.class, e, msg);
					return msg;
				}
				return "Date update of last SKU.";
			} else {
				skuhistory.add(newSKURecordJson(skuName));
			}
		}
		userDataJson.put(field, skuhistory);
		try {
			updateAsset(cmsClient, asset, userDataJson, context);
		} catch (Exception e) {
			String msg = "Data transform failed.";
			LOG.ERROR(StateUpdate.class, e, msg);
			return msg;
		}
		return "SKU added.";
	}
	
	private static void updateAsset(CMSClient cmsClient, GenericCMSEntity asset, JSONObject userDataJson, CMSClientContext context) throws Exception {
		JsonNode userDataJsonNode = CMSUpdate.getJSON(userDataJson.toString());
		asset.setFieldValue("userData", userDataJsonNode);
		cmsClient.updateEntity(asset, context);
	}
	
	private static JSONObject newSKURecordJson(String skuName) {
		JSONObject json = new JSONObject();
		json.put("sku", skuName);
		String date = new SimpleDateFormat("MM/dd/yyyy HH:mm:ss").format(new Date());
		json.put("date", date);
		return json;
	}
	
}
