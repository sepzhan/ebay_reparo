package com.ebay.cloud.reparo.jobs.tasks;

import java.util.List;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.SSH;
import com.ebay.cloud.reparo.diagnostics.Vcenter;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants.DOMAIN;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class RestartVMsTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.RestartVMsTask", "Restart all VMs on a recently restarted hypervisor");

    public static Entity describe() {
        return DescribeUtils.describeStage("RestartVMsTask", 
            Entity.IAAS_SERVICE,
            "Restart each VM on the hypervisor after the server has rebooted.  Pause 10 seconds between each restart to reduce load on the server.");
    }

    public boolean execute(JobContext ctx) throws Exception {

        RollingTimer rt = Task.copy();  
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        try {
            rt.start();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_RESTART_VMS);

            // Only a single asset is expected for changestatus
            final String assetid = jsonInput.getString(JobConstants.ID);
            final String rackid = jsonInput.getString(JobConstants.PARENT);

            if (StringUtils.isBlank(assetid) || StringUtils.isBlank(rackid)) {
                jsonResult.put(JobConstants.REASON, 
                    FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR,
                    "There is no rack/asset associated with the restart VM request");
                return false;
            }

            EntityResponse resp = new EntityResponse("restartVMs", assetid, null, null, null);
            int vmcount = Assets.loadAsset(resp, rackid, assetid, false, false, false);
            EntityResult result = resp.getResult();
            Entity asset = result.getSingle();
            if (asset == null) {
                jsonResult.put(JobConstants.REASON, 
                    FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR,
                    "There is no asset associated with " + rackid + " / " + assetid);
                return false;
            } 

            Entity rack = asset.getSingleChild("rack");
            if (rack == null) {
                jsonResult.put(JobConstants.REASON, 
                    FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR,
                    "There is no rack associated with asset " + assetid);
                return false;
            }

            Entity nodeServer = asset.getSingleChild("phy_server");
            if (nodeServer == null) {
                jsonResult.put(JobConstants.REASON, 
                    FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR,
                    "There is no node server associated with asset " + assetid);
                return false;
            }

            if (DomainConfigManager.getInstance().isDomain(DOMAIN.STRATUSESX,assetid)) {
                // Reconnect the VCenter first
                FaultReport report = new FaultReport(rack, asset, nodeServer,
                    0, false, false, false);
                boolean pingable = NetworkUtil.ping(nodeServer.getName());
                Vcenter vcenter = new Vcenter(asset, nodeServer, 
                    new SSH(asset, nodeServer, pingable), pingable);
                ctx.changeJobData(JobStatusEnum.EXECUTING,
                    "VCenter connection status for hypervisor " + 
                    nodeServer.getName() + " is " + vcenter.status(report));
                if (report.hasStatus("vcenter_failure")) {
                    ctx.changeJobData(JobStatusEnum.EXECUTING,
                        "VCenter Problem: " + report.getStatus("vcenter_failure"));
                }
            }
            
            if (DomainConfigManager.getInstance().isDomain(DOMAIN.STRATUSESX,assetid)) {
                List<Entity> virtualMachines = StateServer.getInstance().virtualMachinesOnServer(nodeServer.getName(), 
                        StateServer.SOURCE.DEFAULT).getResult();
                if (virtualMachines != null && virtualMachines.size() > 0) {
                    ctx.changeJobData(JobStatusEnum.EXECUTING, "Restarting " +
                        virtualMachines.size() + " VM's on hypervisor");
                    for (Entity vm : virtualMachines) {
                        PaasResponse r = new PaasResponse("instanceOperation", 
                            vm.get(StateConstants.FQDN), null, null, null);
                        if (!IaasManager.getInstance().instanceOperation(r, 
                            vm.get(StateConstants.FQDN), "reset")) {
                            ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed resetting VM " +
                                vm.getName() + " [" + r.getStatus().getMessageCode() +
                                "] " + r.getStatus().getMessage());
                        } else {
                            ctx.changeJobData(JobStatusEnum.EXECUTING,
                                "VM reset " + vm.getName() + " succeeded");
                        }

                        // Sleep 10 seconds between restarts
                        try {
                            Thread.sleep(10000);
                        } catch (Exception e) {
                            //ignore
                        }
                    }
                    ctx.changeJobData(JobStatusEnum.EXECUTING,
                            "All VMs restarted on hypervisor " + nodeServer.getName());
                }     
            }
            ctx.setResult(jsonResult);            
            return true;
        } catch (Exception e) {
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            LOG.ERROR(this, e, "Failure restarting VMs: " + ctx.getJobId().toString());
            ctx.changeJobData(JobStatusEnum.ERROR, e, "Failure bringing up VMs");
            return false;
        } finally {
            rt.stop();
        }
    }
}
