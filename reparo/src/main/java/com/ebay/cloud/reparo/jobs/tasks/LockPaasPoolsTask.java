package com.ebay.cloud.reparo.jobs.tasks;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao;
import com.ebay.cloud.reparo.lbms.LbmsManager;
import com.ebay.cloud.reparo.paas.PaasManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.content.editor.StringUtils;
import java.net.URLDecoder;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

public class LockPaasPoolsTask {
	
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.LockPaasPools", "Check if there is a lock on PaaS pools and apply a lock if not. " +
        		"Stop the job if pool(s) is already locked by some other job.");

    public static Entity describe() {
        return DescribeUtils.describeStage("LockPaasPoolsTask", 
            Entity.PAAS_SERVICE, "Check if there is a lock on PaaS pools and apply a lock if not." +
            		"Stop the job if pool(s) is already locked by some other job.");
    }

    public boolean execute(JobContext ctx) throws Exception {

	if (ctx != null) {
		ctx.changeJobData(com.ebay.cloud.reparo.scheduler.JobStatusEnum.ERROR, "this task is disabled");
		return false;
	}
	RollingTimer rt = Task.copy(); 
        final JSONObject jsonInput = ctx.getJsonInput();
        final JSONObject jsonResult = ctx.getJsonResult();
        HashMap<String, String> lockMap = new HashMap<String, String>();
        try {
            rt.start();
            String target = jsonInput.getString(JobConstants.TARGETS);
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_PAAS_POOL_LOCK);
            
            if (jsonResult.containsKey(JobConstants.PROD_VMS)) {
            	 @SuppressWarnings("unchecked")
     			 List<String> prodVMs = (List<String>) jsonResult.get(JobConstants.PROD_VMS);
                 for (String vmip : prodVMs) {
                 	EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "inst:"+vmip, 1, false);
                 	Entity instanceIndex = result.getSingle();
     	            if (instanceIndex != null) {
     	            	String managedBy = instanceIndex.get(StateConstants.MANAGEDBY);
     	            	if(StringUtils.equals(managedBy, StateConstants.MANAGEDBY_PaaS)) {
     	            		String environment = instanceIndex.get(StateConstants.ENVIRONMENT_ID);
     	            		String app = instanceIndex.get(StateConstants.APPSERVICE_ID);
     	            		String appService = URLDecoder.decode(app, "UTF-8");
     	            		PaasResponse r = new PaasResponse("poolLockStatus", appService, null, null, null);
     	            		//check if already locked
     	            		if(!PaasManager.getInstance().checkPoolLock(r, environment, appService)) {
     	            			String jobid = ctx.getJobId().toString();
     	            			String owner = ctx.getJobStateData().getOwner();
     	            			//apply lock
     	            			String lock = PaasManager.getInstance().applyPoolLock(r, environment, appService, jobid, owner);
     	            			if (lock != null) {
     	            				lockMap.put(environment+"/"+appService+"/"+vmip, lock);
     	            				PatchingDao.updateAppLockStatus(vmip, environment+"/"+appService, "locked", lock);
     	            			} else {
     	            				ctx.changeJobData(JobStatusEnum.EXECUTING, "Pool: " + appService + ". " + r.getStatus().getMessage());
     	            				jsonResult.put(JobConstants.RESCHEDULE_REASON, r.getStatus().getMessage());
     	            				ctx.setResult(jsonResult);
     	            				releaseLocks(lockMap);
     	            				return false;
     	            			}
     	            			
     	            		} else {
     	            			if(r.getStatus().getStatusCode() == PaasStatus.OK) {
     	            				ctx.changeJobData(JobStatusEnum.EXECUTING, "Pool: " + appService + " is locked by another Reparo Patching job.");
     	            				//copy lockid from DB
     	            				String plockid = PatchingDao.getLockid(environment + "/" + appService, "locked");
     	            				String lockid = (plockid != null) ? plockid : PatchingDao.getLockidFromHosts(appService, "locked");
     	            				if (lockid != null) {
     	            					lockMap.put(environment+"/"+appService+"/"+vmip, lockid);
     	            					PatchingDao.updateAppLockStatus(vmip, environment+"/"+appService, "locked", lockid);
     	            				}
     	            				continue;
     	            			} else if(r.getStatus().getStatusCode() == PaasStatus.INPROGRESS) {
     	            				ctx.changeJobData(JobStatusEnum.EXECUTING, "Pool: " + appService + " is locked by _raptor_user. Ignoring.");
     	            				continue;
     	            			}
     	            			ctx.changeJobData(JobStatusEnum.EXECUTING, "Pool: " + appService + " is locked by other resource.");
     	            			jsonResult.put(JobConstants.RESCHEDULE_REASON, "Pool is locked by other resource");
     	            			ctx.setResult(jsonResult);
     	            			releaseLocks(lockMap);
     	            			return false;
     	            		}
     	            	}
     	            }
                 }
                 if(lockMap.size()>0) {
                	 Gson gson = new Gson();
                	 Type hmType = new TypeToken<HashMap<String, String>>(){}.getType();
     				 String lockJson = gson.toJson(lockMap, hmType);
     	        	 jsonResult.put(JobConstants.LOCK_MAP, lockJson);
     	        	 ctx.setResult(jsonResult);
     	        	 LOG.INFO(this, "Locked the following PaaS pools: " + lockMap.toString());
                 	 ctx.changeJobData(JobStatusEnum.EXECUTING, 
                             "Locked the following PaaS pools: " + lockMap.keySet());
                     return true;
                 } 
            } else {
            	ctx.changeJobData(JobStatusEnum.EXECUTING, "There are no production PaaS pools to apply lock.");
            }
            
            return true;
	} catch (Exception ex) {
			String status = "Failed to lock PaaS pools";
			LOG.ERROR(this, "Failed to lock PaaS pools: " + ex.getMessage());
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.PAAS.toString());
			jsonResult.put(JobConstants.RESCHEDULE_REASON, "Exception while locking pool");
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.EXECUTING, status);
			// Release the locked pools before rescheduling
			releaseLocks(lockMap);
			return false;
		} finally {
            rt.stop();
        }
    }
    
	public static void releaseLocks(HashMap<String, String> lockMap) throws Exception {
		if (lockMap.size() > 0) {
			for (Map.Entry<String, String> entry : lockMap.entrySet()) {
				String[] arr = entry.getKey().split("/");
				String environment = arr[0];
				String appService = arr[1];
				String vmip = arr[2];
				String lockId = entry.getValue();
				int count = PatchingDao.LockedCount(environment + "/" + appService, lockId, "locked") +
						PatchingDao.LockedCountFromHosts(appService, lockId, "locked");
				if (count == 1) {
					PaasResponse r = new PaasResponse("releasePoolLock", appService, null, null, null);
					if (!PaasManager.getInstance().releasePoolLock(r, environment, appService, lockId)) {
						continue;
					} else {
						PatchingDao.updateAppLockStatus(vmip, environment + "/" + appService, "released", lockId);
					}
				} else if (count > 1) {
					PatchingDao.updateAppLockStatus(vmip, environment + "/" + appService, "release_skipped", lockId);
				}
			}
		}
	}
}
