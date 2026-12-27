package com.ebay.cloud.reparo.jobs.bmmaintenance;

import java.text.SimpleDateFormat;
import java.util.Date;
import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.nova.PhantomManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import org.apache.commons.lang.StringUtils;

public class MafPhantomActionHVTask {
	
	public String mAction = null;

	public MafPhantomActionHVTask(String action) {
		mAction = action;
	}

    public final int TIMEOUT = PaasContext.getIntProperty("phantom.disablehypervisor.timeout", 5 * 60);
    private final RollingTimer Task = RollingTimer.getTimer("JobsManager.PhantomActionHV", mAction + " HV");

    public Entity describe() {
        return DescribeUtils.describeStage("PhantomActionHVTask", 
            Entity.PHANTOM_SERVICE, mAction + " HV");
    }

    public boolean execute(JobContext ctx) throws Exception {

        RollingTimer rt = Task.copy();  
        final JSONObject jsonInput = ctx.getJsonInput();
        final JSONObject jsonResult = ctx.getJsonResult();
        try {
            rt.start();
            boolean result = false;
            String target = jsonInput.getString(JobConstants.NODE_SERVER);
            jsonResult.put(JobConstants.VALIDATE_PHANTOM_JOB_TIME, TIMEOUT);
			jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
			
			PaasResponse r = new PaasResponse(mAction+"hypervisor", target, null, null, null);
			boolean disable = false;
			boolean enable = false;
			String disableStatus = MafDao.getDisableStatus(target);
			//if the nova_disable_status value in DB is null, call phantom api again
			if (StringUtils.equals(mAction, "Disable") && StringUtils.isBlank(disableStatus)) {
				if (PhantomManager.getInstance().isHypervisorDisabled(target)) {
					disableStatus = "disabled";
				} else {
					disableStatus = "enabled";
				}
				MafDao.updateDisableStatus(target, disableStatus);
			}
			if (StringUtils.isNotBlank(disableStatus)) {
				if(StringUtils.equals(disableStatus, "enabled")) {
					disable = true;
					enable = true;
				}
			}
			String tstamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
			if (StringUtils.equals(mAction, "Disable")) {
				jsonResult.put(JobConstants.STAGE, JobConstants.DISABLE_C3_HYPERVISOR);
				ctx.setResult(jsonResult);
				result = PhantomManager.getInstance().disableC3Hypervisor(r, target, "Maintenance " + tstamp, PaasContext.getProperty("phantom.offboard.false"), disable);
			} else if (StringUtils.equals(mAction, "Enable")) {
				jsonResult.put(JobConstants.STAGE, JobConstants.ENABLE_C3_HYPERVISOR);
				ctx.setResult(jsonResult);
				if (!enable) {
					LOG.INFO(this, "Skipping enabling in Nova, as the hypervisor was in disabled state/disable status is null prior to maintenance. Removing maintenance window in Zabbix for: " + target);
				}
				result = PhantomManager.getInstance().enableHypervisor(r, "HV maintenance completed " + tstamp, target, false, false, false, false, false, enable);
			}
			if (!result) {
				String message = "Failure excecuting "+ mAction+ " c3 hypervisor : " + r.getStatus().getMessage();
				LOG.ERROR(this, message);
				FaultReport.FAULT fault = FaultReport.FAULT.PHANTOM;
				jsonResult.put(JobConstants.REASON, fault.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.EXECUTING, message);
				return false;
			} else {
                ctx.changeJobData(JobStatusEnum.EXECUTING,
                        mAction +" C3 hypervisor initiated. Phantom Job id:" + r.getId());
                jsonResult.put(JobConstants.PHANTOM_JOBID, r.getId());
                ctx.setResult(jsonResult);
                return true;
			}
        }catch (Exception ex) {
            String status = "Failure executing "+ mAction+ " C3 HV.";
            LOG.ERROR(this, ex, status);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.PHANTOM.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, status);
            return false;
        } finally {
            rt.stop();
        }
    }
    
}
