package com.ebay.cloud.reparo.jobs.tasks;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.nova.NovaRegionInfoExtention;
import com.ebay.cloud.reparo.nova.PhantomManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import net.sf.json.JSONObject;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

public class VMDeleteRequestCheckTask {
    private static final RollingTimer Task = RollingTimer.getTimer(
            "JobsManager.VMDeleteRequestCheckTask", "Call nova to check if there is any pending vm delete request.");
    private final int aWaitTime = 600000;

    public static Entity describe(){
        return DescribeUtils.describeStage("VMDeleteRequestCheckTask",
                Entity.JOB_SERVICE,
                "Call nova to check if there is any pending vm delete request.");
    }


    /**
     * Use the given context to prepare evacuate vms.
     *
     * @param ctx
     * @return success/failure?
     */
    public boolean execute(JobContext ctx) {
        RollingTimer rt = Task.copy();
        try {
            rt.start();
            return process(ctx);
        } catch (Exception e) {
            ctx.changeJobData(JobStatusEnum.WARNING,"process(): error = " + e.getMessage());
            return false;
        } finally {
            rt.stop();
        }
    }


    private boolean process(JobContext jctx) throws Exception {
        final JSONObject jsonInput = jctx.getJsonInput();
        final JSONObject jsonResult = jctx.getJsonResult();
        String region ;

        jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_CHECK_PENDING_DELETE_REQUEST);
        jsonResult.put(JobConstants.ID, jsonInput.getString(JobConstants.ID));
        jsonResult.put(JobConstants.NAME, jsonInput.getString(JobConstants.NAME));

        String assetId = jsonInput.getString(JobConstants.ID);
        String rackId = jsonInput.getString(JobConstants.PARENT);
        String fqdn = jsonInput.getString(JobConstants.NODE_SERVER);

        //get vms on asset
        List<Entity> vmsOnAsset = getVMsOnAsset(jsonInput);
        if(vmsOnAsset==null||vmsOnAsset.size()==0){
            jctx.changeJobData(JobStatusEnum.EXECUTING,
                    "VMDeleteRequestCheckTask : no vm on "+jsonInput.getString(JobConstants.ID)+ ", so nothing to force delete.");
            LOG.INFO(this,"VMDeleteRequestCheckTask : no vm on "+jsonInput.getString(JobConstants.ID)+ ", so nothing to force delete.");
            jctx.setResult(jsonResult);
            return false;
        }

        //get region
        region = PhantomManager.getInstance().hypervisorInfo(fqdn).getAz();
        if (org.apache.commons.lang.StringUtils.isBlank(region)) {
            region = StateServer.getInstance().getAZThroughVCluster(assetId);
        }
        region = region.toLowerCase();
        jctx.changeJobData(JobStatusEnum.EXECUTING,"VMDeleteRequestCheckTask : "+fqdn+" is found in region "+region);

        NovaRegionInfoExtention regionInfo = new NovaRegionInfoExtention(region);
        regionInfo.refreshToken();

        String token = regionInfo.getToken();

        if (org.apache.commons.lang.StringUtils.isBlank(token)) {
            jctx.changeJobData(JobStatusEnum.WARNING,"getKeystoneToken(): token is empty.");
            jctx.setResult(jsonResult);
            return false;
        }

        //check if any vm is on deleting request
        ExecutorService executor = PaasContext.newBlockingThreadPool(vmsOnAsset.size(), 300000);
        List<Future<String>> vmTaskStatusList = new ArrayList<>();
        for(Entity entity : vmsOnAsset){
            String uuid = entity.get("uuid");
            Future<String> result = executor.submit(new VMTaskStatusCheckThread(uuid, regionInfo));
            vmTaskStatusList.add(result);
        }

        // wait job done
        waitJobDone(vmTaskStatusList, aWaitTime);

        for(Future<String> taskStatusResult : vmTaskStatusList){
            if(!taskStatusResult.isDone()) {
                LOG.DEBUG(this, "The thread is still running");
            }else{
                String result = taskStatusResult.get();
                String[] data =  result.split(":");
                String uuid = data[0].trim();
                String taskStatus =data.length>1 ? data[1].trim():"";
                LOG.INFO(this,uuid+" task status : "+taskStatus);
                if(StringUtils.equalsIgnoreCase("deleting",taskStatus)){
                    //if there is at least one vm on deleting status, return true
                    jctx.changeJobData(JobStatusEnum.EXECUTING,"Pending delete request is found, trigger powercycle and force delete the pending vms");
                    LOG.INFO(this,fqdn+" Pending delete request is found, trigger powercycle and force delete the pending vms");
                    jctx.setResult(jsonResult);
                    return true;
                }
            }
        }
        jctx.changeJobData(JobStatusEnum.EXECUTING,"No pending delete request has been found");
        LOG.INFO(this,fqdn+"No pending delete request has been found");
        jctx.setResult(jsonResult);
        return false;
    }

    private List<Entity> getVMsOnAsset(JSONObject jsonInput){
        String fqdn = jsonInput.getString(JobConstants.NODE_SERVER);

        if(StringUtils.isBlank(fqdn)){
            final String rackId = jsonInput.getString(JobConstants.PARENT);
            final String assetId = jsonInput.getString(JobConstants.ID);
            if(Validator.isAsset(assetId)&&Validator.isRack(rackId)){
                fqdn = StateServer.getInstance().getAssetFQDN(assetId);
            }
        }
        if(Validator.isFQDN(fqdn)){
            List vms = StateServer.getInstance().virtualMachinesOnServer(fqdn,StateServer.SOURCE.DEFAULT).getResult();
            return vms;
        }

        return null;
    }

    private boolean waitJobDone(List<Future<String> > fsList, final int waitTimeinMS) throws Exception {
        final int checkTimes = 10;
        final int everySleepTime = waitTimeinMS / checkTimes;
        for (int i = 0; i < checkTimes; ++i) {
            Thread.sleep(everySleepTime);
            int notDoneThreadNumber = 0;
            for (Future<String> fs : fsList) {
                if (!fs.isDone()) {
                    notDoneThreadNumber ++;
                }
            }

            if (notDoneThreadNumber == 0) return true;
        }

        return false;
    }
}

class VMTaskStatusCheckThread implements Callable<String>{

    private String uuid;
    private NovaRegionInfoExtention regionInfo;

    VMTaskStatusCheckThread(String uuid,
                            NovaRegionInfoExtention regionInfo){
        this.uuid = uuid;
        this.regionInfo = regionInfo;
    }

    @Override
    public String call() throws Exception {
        JSONObject showResult = regionInfo.getNovaShowResult(this.uuid,this.regionInfo.getToken());
        if(showResult==null){
            return uuid+": ";
        }
        String taskStatus = regionInfo.getNovaVMTaskStatusFromJSONObject(showResult);
        return uuid+" : "+taskStatus;
    }
}
