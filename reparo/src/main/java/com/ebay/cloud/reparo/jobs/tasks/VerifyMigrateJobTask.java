package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;
import java.util.Iterator;
import java.util.List;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.claw.CLAWManager;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class VerifyMigrateJobTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
            "JobsManager.VerifyMigrateJob", "VERIFY_MIGREATE_JOB");

    public static Entity describe() {
        return DescribeUtils.describeStage("VerifyMigrateJobTask",
            Entity.CMS_SERVICE,
            "Verify if all the vm's are migrated.");
    }
    
    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_VERIFY_MIGRATE);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            jsonResult.put(JobConstants.JOB_TYPE, "VerifyMigrateJob");
            
            final String rackid = jsonInput.getString(JobConstants.PARENT);
            final String assetId = jsonInput.getString(JobConstants.ID);
            if (StringUtils.isBlank(assetId)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                return false;
            }

            try {
                EntityResult result = StateServer.getInstance().asset(rackid, 
                        assetId, StateServer.SOURCE.DEFAULT);
                Entity asset = result.getSingle();
                Assets.assetExtensions(IndexManager.getInstance().getMaster(), asset);
                EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(), StateServer.SOURCE.DEFAULT);
                Entity nodeServer = noderesult.getSingle();
                if (nodeServer != null) {
                    if (StateServerUtil.hasVMs(asset)) {

                        List<Entity> virtualMachines = StateServer.getInstance().virtualMachinesOnServer(nodeServer.getName(), StateServer.SOURCE.DEFAULT).getResult();
                        if (virtualMachines == null || virtualMachines.size() < 1) {
                            jsonResult.put(JobConstants.KICKOFFPXEJOB, true);
                            ctx.setResult(jsonResult);
                            ctx.changeJobData(JobStatusEnum.EXECUTING,
                                    "Verified that there are no VM's on the asset");                   
                            return true;
                        }
                        
                        //For c3 vms, we ignore the check
                        Iterator<Entity> it = virtualMachines.iterator();
                        String c3vms = jsonResult.getString(JobConstants.C3VM);
                        if(!StringUtils.isBlank(c3vms)) {
                            LOG.DEBUG(this, "From context, c3vm is " + c3vms);
                            while(it.hasNext()) {
                                Entity entity = it.next();
                                Assets.fqdnExtensions(IndexManager.getInstance().getMaster(), entity);
                                String fqdn = entity.get(StateConstants.FQDN);
                                if(!StringUtils.isBlank(fqdn)) {
                                    LOG.DEBUG(this, "Left vm fqdn " + entity.get(StateConstants.FQDN));
                                    if(c3vms.contains(fqdn)) {
                                        LOG.DEBUG(this, "Remove c3 vm from list " + fqdn);
                                        it.remove();
                                    }
                                }
                            }
                        }
                        
                        LOG.INFO(this, "After remove c3 vms, vm size " + virtualMachines.size());
                        if(virtualMachines.size() < 1) {
                            jsonResult.put(JobConstants.KICKOFFPXEJOB, true);
                            ctx.setResult(jsonResult);
                            ctx.changeJobData(JobStatusEnum.EXECUTING,
                                    "Verified that there are no VM's on the asset");         
                            return true;
                        }

                        Entity vm = virtualMachines.get(0);
                        Assets.fqdnExtensions(IndexManager.getInstance().getMaster(), vm);

                        String fault = FaultReport.FAULT.STRATUSERROR.toString();
                        if (StringUtils.isNotEmpty(vm.get(StateConstants.INSTANCE_ID)) && StateConstants.MANAGEDBY_PaaS.equalsIgnoreCase(vm.get(StateConstants.MANAGEDBY))) {
                            fault = FaultReport.FAULT.PAAS.toString();
                        } else if (StateConstants.MANAGEDBY_CLAW.equalsIgnoreCase(vm.get(StateConstants.MANAGEDBY))) {
                            fault = FaultReport.FAULT.CLAW.toString();
                        } else {
                            fault = FaultReport.FAULT.IAAS.toString();
                        }
                        jsonResult.put(JobConstants.REASON, fault);
                        ctx.setResult(jsonResult);
                        ctx.changeJobData(JobStatusEnum.EXECUTING,
                                "Verified and found that the VM's are still existing on this asset. Erroring the job.");
                    } else {
                        jsonResult.put(JobConstants.KICKOFFPXEJOB, true);
                        ctx.setResult(jsonResult);
                        ctx.changeJobData(JobStatusEnum.EXECUTING,
                                "State server shouldn't have vm. Verified that there are no VM's on the asset");                   
                        return true;
                    }
                } else {
                    jsonResult.put(JobConstants.KICKOFFPXEJOB, true);
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.EXECUTING,
                            "Node server null. Verified that there are no VM's on the asset");                   
                    return true;
                }
            } catch (Exception xe) {
                String message = "Failure in verifying migration job on " + assetId;
                LOG.ERROR(this, xe, message);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, message);
                return false;
            }

        } finally {
            rt.stop();
        }
        return false;
    }
}
