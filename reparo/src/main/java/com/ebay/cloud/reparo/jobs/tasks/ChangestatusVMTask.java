package com.ebay.cloud.reparo.jobs.tasks;

import java.net.URLDecoder;
import java.util.Date;
import java.util.Iterator;
import java.util.List;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class ChangestatusVMTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.ChangestatusVMTask", "AdminStatus change at vm");

    public static Entity describe() {
        return DescribeUtils.describeStage("ChangestatusVMTask", 
            Entity.CMS_SERVICE,
            "Change the admin status of each VM on the ESX server to SACHECK");
    }

    public boolean execute(JobContext ctx) throws Exception {

        RollingTimer rt = Task.copy();  
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        try {
            rt.start();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_CHANGESTATUSVM);
            String reason = jsonInput.getString(JobConstants.REASON);
            if (StringUtils.isBlank(reason)) {
                reason = "VM SACHECK manual change";
            }

            // Only a single asset is expected for changestatus
            final String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR,
                    "There are no server(s) available to be modified");
                return false;
            }

            EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(target,
                StateServer.SOURCE.DEFAULT);
            Entity nodeServer = noderesult.getSingle();
            if (nodeServer != null) {
                List<Entity> virtualMachines = StateServer.getInstance().virtualMachinesOnServer(nodeServer.getName(), StateServer.SOURCE.DEFAULT).getResult();
                if (virtualMachines != null && virtualMachines.size() > 0) {
                    ctx.changeJobData(JobStatusEnum.EXECUTING, "Changing Admin Status of " +
                        virtualMachines.size() + " VM's to SACHECK and disabling on load balancer"); 
                    for (Entity vm : virtualMachines) {
                        if (!"SACHECK".equals(vm.get(StateConstants.ADMINSTATUS))) {

                            //JIRA-3298 no further actions need after vm moved to FLEXCHECK/sunset status
                            if(StateServer.getInstance().isVMEgligibleForSACHECKAndSunset(vm.getName())){
                                StateUpdate.setAdminstatus(vm.getName(), "SACHECK",
                                        ctx.getJobStateData().getOwner(), reason);
                                ctx.changeJobData(JobStatusEnum.EXECUTING,
                                        "Adminstatus changed to SACHECK for VM " + vm.getName());
                            }else{
                                ctx.changeJobData(JobStatusEnum.EXECUTING,
                                        "VM is not eligible to change the status, Adminstatus stays un changed for VM " + vm.getName());
                            }

                        } else {
                            ctx.changeJobData(JobStatusEnum.EXECUTING,
                                "VM already in SACHECK " + vm.getName());
                        }
                    }
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.EXECUTING,
                        "Change admin status of all VMs on " + target);
                }
            }
            return true;
        } catch (Exception e) {
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            LOG.ERROR(this, e, "Change VM admin status failure: " + ctx.getJobId().toString());
            ctx.changeJobData(JobStatusEnum.ERROR, e,
                "Change VM admin status change failure");
            return false;
        } finally {
            rt.stop();
        }
    }
}
