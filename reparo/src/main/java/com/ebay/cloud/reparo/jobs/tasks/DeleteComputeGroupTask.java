package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants.DOMAIN;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.iaas.FaultMap;
import com.ebay.cloud.reparo.iaas.IaasFaults;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class DeleteComputeGroupTask {

    public static final int TIMEOUT = PaasContext.getIntProperty("iaas.deleteCompute.timeout", 240) * 60;
    private static final RollingTimer Task = RollingTimer.getTimer(
            "JobsManager.DeleteCompute", "IAAS DELETE_COMPUTE");

    public static Entity describe() {
        return DescribeUtils.describeStage("DeleteComputeTask",
            Entity.IAAS_SERVICE,
            "Call IAAS to delete the compute; used for both node servers and VMs.");
    }
    
    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();
            int retries = PaasContext.getIntProperty("iaas.deleteCompute.retries", 3);
            int retryMsec = PaasContext.getIntProperty("iaas.deleteCompute.retrySec", 60) * 60;
            final JSONObject jsonResult = ctx.getJsonResult();
            final JobStateData jobStateData = ctx.getJobStateData();
            
            String assetId = null;
            
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_DELETE_COMPUTE);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            jsonResult.put(JobConstants.VALIDATE_IAAS_JOB_TIME, TIMEOUT);
            jsonResult.put(JobConstants.JOB_TYPE, "DeleteCompute");
            
            TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
            if (tasks == null || tasks.length == 0) {
                jsonResult.put(JobConstants.REASON, 
                    FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "No assets for create relationships");
                return false;
            }
            
            for (TaskStatusData task : tasks) {
                if (task.getExecutionStatus() == JobStatusEnum.SUBMITTED ||
                    task.getExecutionStatus() ==  JobStatusEnum.EXECUTING) {
                    String assetid = task.getId();
                    JSONObject result = (JSONObject) task.getResult();

                    PaasResponse r = new PaasResponse("deleteCompute", assetid, null, null, null);
                    String deleteip = result.containsKey(JobConstants.DELETE_IP) ? result.getString(JobConstants.DELETE_IP) : "";
                    String computeType = result.containsKey(JobConstants.COMPUTETYPE) ? result.getString(JobConstants.COMPUTETYPE) : "";
                    if (StringUtils.isBlank(deleteip)) {
                        task.setEndTime(new Date());
                        task.setAction(FaultReport.FAULT.CMS.toString());
                        task.setResult(result);
                        task.updateStatus(JobStatusEnum.ERROR, 
                                "Node server ip does not exist for this asset.");
                        continue;
                    }
                    try {
                        int tries = 0;
                        boolean ok = false;
                        while (tries < retries && !ok) {
                            tries++;
                            if (DomainConfigManager.getInstance().isDomain(DOMAIN.STRATUSESX,assetId)) {
                            	ok = IaasManager.getInstance().resetESX(r, assetid, deleteip);
                            } else { 
                            	ok = IaasManager.getInstance().deleteCompute(r, assetid, deleteip, true);
                            }
                            if (!ok) {
                                try {
                                    Thread.sleep(retryMsec);
                                } catch (Exception e) {
                                    //ignore
                                }
                            }
                        }
                        
                        if (!ok) {
                            String message = "Failure in delete compute on " + assetId + 
                                " [" + deleteip + "] : " + r.getStatus().getMessage();
    
                            LOG.ERROR(this, message);
                            FaultMap fmap = IaasFaults.find(r.getStatus().getMessageCode());
                            FaultReport.FAULT fault = FaultReport.FAULT.IAAS;
                            if (fmap != null) {
                                fault = fmap.getFault();
                            }
                            result.put(JobConstants.REASON, fault.toString());
                            task.setEndTime(new Date());
                            task.setAction(FaultReport.FAULT.CMS.toString());
                            task.setResult(result);
                            task.updateStatus(JobStatusEnum.ERROR, 
                                    message);
                            continue;
                        } else {
                            task.updateStatus(JobStatusEnum.EXECUTING, 
                                    "DeleteCompute initiated on " + deleteip + 
                                    ". IAAS Job id:" + r.getId());
                            result.put(JobConstants.JOBID, r.getId());
                            task.setResult(result);
                        }
                    } catch (Exception xe) {
                        String message = "Failure in delete compute on " + assetId;
                        LOG.ERROR(this, xe, message);
                        result.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                        task.setEndTime(new Date());
                        task.setAction(FaultReport.FAULT.CMS.toString());
                        task.setResult(result);
                        task.updateStatus(JobStatusEnum.ERROR, message);
                        continue;
                    }         
                }
            }
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING,
                    "DeleteCompute Task Completed");
            return true;
        } finally {
            rt.stop();
        }
    }
}
