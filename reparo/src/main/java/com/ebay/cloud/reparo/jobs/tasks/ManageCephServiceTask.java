package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;
import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class ManageCephServiceTask {
	
	public String mService = null;
	public String mType = null;

	public ManageCephServiceTask(String service, String type) {
		mService = service;
		mType = type;
	}

    private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.ManageCephServiceTask", "MANAGE_CEPH_SERVICE");

    public static Entity describe() {
        return DescribeUtils.describeStage("ManageCephServiceTask", Entity.CEPH_SERVICE, "Call Ceph to shutdown/bring up Ceph service.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        String target = jsonInput.getString(JobConstants.TARGETS);
        String fault = FaultReport.FAULT.CEPH.toString();
        String ctype = null;
        if (StringUtils.equalsIgnoreCase(mType, "pre")) {
        	ctype = "shutdown";
        } else {
        	ctype = "bring up";
        }
        
        try {
            rt.start();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_MANAGE_CEPH);
            ctx.setResult(jsonResult);
            
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no target(s) available for "+target);
                return false;
            }
            
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            
            ProctorManager pm = ProctorManager.getInstance();
            String jobid = PatchingDao.getJobId(target);
            int counter = 0;
            boolean failed = false;
            String napjobid = null;
            do {
            	if (counter > 0) {
            		Thread.sleep(5000);
            	}
            	counter++;
            	napjobid = pm.submitCephCall(target, mService, jobid, mType);
            	if (napjobid != null) {
            		ctx.changeJobData(JobStatusEnum.EXECUTING, "Ceph " + ctype + " request returned jobid: " + napjobid);
            		break;
            	} else {
            		failed = true;
            	}
            	if (failed) {
            		LOG.INFO(this, "Attempt: " + counter + ". NAP jobid not received from Ceph api");
            	}
            } while (counter < ProctorManager.ZRETRIES && failed);

            if (napjobid == null) {
            	ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to submit Ceph " + ctype + " request.");
            	return false;
            } else {
            	jsonResult.put(JobConstants.NAPJOBID, napjobid);
            	ctx.setResult(jsonResult);
            }
            return true;
            
        } catch (Exception xe) {
            String exMsg = "Exception submitting Ceph " + ctype + " request for host: " + target;
            LOG.ERROR(this, xe, exMsg);
            jsonResult.put(JobConstants.REASON, fault);
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, xe, exMsg);
            return false;
        } finally {
            rt.stop();
        }
    }
    
}
