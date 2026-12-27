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
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao;
import com.ebay.cloud.reparo.lbms.LbmsManager;
import com.ebay.cloud.reparo.nova.PhantomManager;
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
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

public class ReleasePaasPoolLocksTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.ReleasePaasPoolLocks", "Release locks applied on PaaS pools as HV patching job finished.");

    public static Entity describe() {
        return DescribeUtils.describeStage("ReleasePaasPoolLocksTask", 
            Entity.PAAS_SERVICE, "Release locks applied on PaaS pools as HV patching job finished.");
    }

    public boolean execute(JobContext ctx) throws Exception {

    if (ctx != null) {
        ctx.changeJobData(com.ebay.cloud.reparo.scheduler.JobStatusEnum.ERROR, "this task is disabled");
        return false;
    }
    RollingTimer rt = Task.copy(); 
        final JSONObject jsonInput = ctx.getJsonInput();
        final JSONObject jsonResult = ctx.getJsonResult();
        try {
            rt.start();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_PAAS_POOL_LOCK_RELEASE);
            ctx.setResult(jsonResult);
            if (jsonResult.containsKey(JobConstants.LOCK_MAP)) {
            	Gson gson = new Gson();
                Type hmType = new TypeToken<HashMap<String, String>>(){}.getType();
    	        HashMap<String, String> lockMap = gson.fromJson(jsonResult.getString(JobConstants.LOCK_MAP), hmType);
    	        List<String> released = new ArrayList<String>();
    	        //release all locked PaaS pools
    	        for (Map.Entry<String, String> entry : lockMap.entrySet()) {
    	        	String[] arr = entry.getKey().split("/");
    	        	String environment = arr[0];
    	        	String appService = arr[1];
    	        	String vmip = arr[2];
    	        	String lockId = entry.getValue();
    	            int count = PatchingDao.LockedCount(environment+"/"+appService, lockId, "locked");
    	            if (count == 1) {
    	            	PaasResponse r = new PaasResponse("releasePoolLock", appService, null, null, null);
        	            if(!PaasManager.getInstance().releasePoolLock(r, environment, appService, lockId)) {
        	            	ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to release lock for: " + appService);
        	            	continue;
        	            } else {
        	            	released.add(environment+"/"+appService);
        	            	PatchingDao.updateAppLockStatus(vmip, environment+"/"+appService, "released", lockId);
        	            }
    	            } else if (count > 1) {
    	            	PatchingDao.updateAppLockStatus(vmip, environment+"/"+appService, "release_skipped", lockId);
    	            }
    	        }
    	        if (!released.isEmpty() && released.size()>0) {
    	        	ctx.changeJobData(JobStatusEnum.EXECUTING, "Released lock for PaaS pools: " + released.toString());
    	        }
            } else {
            	ctx.changeJobData(JobStatusEnum.EXECUTING, "There are no locked PaaS pools to release lock.");
            }
            return true;
        }catch (Exception ex) {
            String status = "Releasing PaaS pool locks failed";
            LOG.ERROR(this, ex, status);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.PAAS.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.ERROR, status);
            return false;
        } finally {
            rt.stop();
        }
    }
}
