package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.fqdn.FQDNManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.multisku.InterfaceTags;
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

@Deprecated
public class FqdnHandlerTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.fqdnHandler", "FqdnHandlerTask");
    private static final String regX = "[0-9]{1}[a-z]{3}-sp";
    public static Entity describe() {
        return DescribeUtils.describeStage("FqdnHandlerTask",
            Entity.CMS_SERVICE,
            "Creates an fqdn and link it to interfaces.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();
            
            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            final String user = jsonInput.containsKey(JobConstants.SECURITY_USER_ID) ? 
                    jsonInput.getString(JobConstants.SECURITY_USER_ID) : null;
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_FQDN_HANDLER);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            
            TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
            if (tasks == null || tasks.length == 0) {
                jsonResult.put(JobConstants.REASON, 
                    FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "No assets for creating fqdn");
                return false;
            }
            
            ArrayList<String> faultyAssets = new ArrayList<String>();
            Set<String> faults = new HashSet<String>();
            
            for (TaskStatusData task : tasks) {
                if (task.getExecutionStatus() == JobStatusEnum.SUBMITTED ||
                        task.getExecutionStatus() ==  JobStatusEnum.EXECUTING) {
                    String assetid = task.getId();
                    try {  
                        JSONObject result = (JSONObject) task.getResult();
                        checkAndCreateFqdn(assetid, result, user, task);
                        task.setResult(result);
                    } catch (Exception xe) {
                        String createFqdnMsg = "Exception occured while creating fqdn for "+ assetid + " : " + xe.getMessage();
                        LOG.ERROR(this, createFqdnMsg);
                        jsonResult.put(JobConstants.REASON, FaultReport.FAULT.CMS.toString());
                        task.setAction(FaultReport.FAULT.CMS.toString());
                        task.setResult(jsonResult);
                        task.updateStatus(JobStatusEnum.ERROR, 
                                "FQDN Generation failed with exception: "+xe.getMessage());
                        faultyAssets.add(assetid);
                        faults.add(FaultReport.FAULT.CMS.toString());
                        StateServerUtil.changeHealthAndHealthStatus(assetid, ctx, jsonInput, "FQDN handler task Failed");
                    }
                } else if (task.getExecutionStatus() == JobStatusEnum.ERROR) {
                	faultyAssets.add(task.getId());
                } else {
                	continue;
                }    
            }
            
            if (tasks.length == 1 && tasks[0].getExecutionStatus() == JobStatusEnum.ERROR) {
            	StateServerUtil.changeHealthAndHealthStatus(tasks[0].getId(), ctx, jsonInput, "Bootstrap failed");
         		ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "Job Failed in fqdn handler task: "+ faults.toString());
                return false;
            } else {
            	 if (faultyAssets.size() > 0) {
            		 if ( StrategyCheckUtil.bootStrapProceed(ctx, JobStatusEnum.ERROR, "FqdnHandlerTask-Bootstrap") ) {
            			 ctx.setResult(jsonResult);
                         ctx.changeJobData(JobStatusEnum.EXECUTING, "Completed generating FQDN. Failed for the following assets "+ faultyAssets.toString());
            			 return true;
            		 } else {
                 		 ctx.setResult(jsonResult);
                         ctx.changeJobData(JobStatusEnum.ERROR, "Failed in fqdn handler task. List of assets that failed: " + faultyAssets.toString());
                 		return false;
            		 }
                 } else {
                 	 ctx.setResult(jsonResult);
                 	ctx.changeJobData(JobStatusEnum.EXECUTING, 
                    "Completed generating FQDN");
                     return true;
                 }
            }
       } finally {
           rt.stop();
       }
    }
    
    private void checkAndCreateFqdn(final String assetid, JSONObject result, 
        final String user, TaskStatusData task) throws Exception {
        if (result.containsKey(JobConstants.NETWORK_INTERFACES) && 
            (result.get(JobConstants.NETWORK_INTERFACES) instanceof JSONArray)) {
            JSONArray interfaces = result.getJSONArray(JobConstants.NETWORK_INTERFACES);
            if (result.containsKey(JobConstants.NODE_SERVER)) {
                if (result.containsKey(JobConstants.ODB_LOM_FQDN)) {
                    String nodeFqdn = result
                            .getString(JobConstants.ODB_LOM_FQDN);
                    for (int i=0; i< interfaces.size(); i++) {
                        JSONObject assetinterface = interfaces.getJSONObject(i);
                        if (InterfaceTags.sp.name().equalsIgnoreCase(
                                assetinterface.getString(StateConstants.INTERFACE_INDEX))) {
                            assetinterface.put("FQDN", nodeFqdn);
                            result.put(StateConstants.FQDN, nodeFqdn);
                            task.updateStatus(JobStatusEnum.EXECUTING, 
                                    "Node server and Lom ip found. FQDN is "+ nodeFqdn);
                            task.setResult(result);
                        }
                    }
                } else {
                    String nodeserverfqdn = result.getString(JobConstants.NODE_SERVER);
                    int firstDotIndex = nodeserverfqdn.indexOf(".");
                    int nsFqdnLength = nodeserverfqdn.length();
                    String spFqdn = nodeserverfqdn.substring(0, firstDotIndex) + "-sp"
                            + nodeserverfqdn.substring(firstDotIndex, nsFqdnLength);
                    for (int i=0; i< interfaces.size(); i++) {
                        JSONObject assetinterface = interfaces.getJSONObject(i);
                        if (InterfaceTags.sp.name().equalsIgnoreCase(
                                assetinterface.getString(StateConstants.INTERFACE_INDEX))) {
                            assetinterface.put("FQDN", spFqdn);
                            result.put(StateConstants.FQDN, spFqdn);
                            task.updateStatus(JobStatusEnum.EXECUTING, 
                                    "Node server found. FQDN is "+ spFqdn);
                            task.setResult(result);

                        }
                    }
                }
            } else {     
                String lomip = result.containsKey(StateConstants.DHCP_LOM_IP) ?
                        result.getString(StateConstants.DHCP_LOM_IP) : null;
                List<Entity> fqdnEntityList = StateServer.getInstance().fqdnOnLom(lomip,
                    StateServer.SOURCE.DEFAULT);
                if (fqdnEntityList != null && fqdnEntityList.size() == 1) {
                    for(Entity fqdnEntity: fqdnEntityList){
                        String fqdn = fqdnEntity.getName();
                        //TODO: Check if that FQDN is stratus -sp type..
                        //else generate it..
                        task.updateStatus(JobStatusEnum.EXECUTING, 
                            "FQDN already exists  "+ fqdn);
                        result.put(StateConstants.FQDN, fqdn);
                        task.setResult(result);
                    }                   
                } else {
                    for (int i=0; i< interfaces.size(); i++) {
                        JSONObject assetinterface = interfaces.getJSONObject(i);
                        if (InterfaceTags.sp.name().equalsIgnoreCase(
                                assetinterface.getString(StateConstants.INTERFACE_INDEX))) {
                            String bub = result.containsKey(StateConstants.BUBBLE) ? 
                                result.getString(StateConstants.BUBBLE) : "";
                            String domain = result.containsKey(StateConstants.DOMAIN) ? 
                                result.getString(StateConstants.DOMAIN) : "";
                            String fqdn = FQDNManager.getInstance().generateFQDN(bub + "c-" + regX, domain, user, false);
                            StateUpdate.addFqdn(fqdn, user);
                            assetinterface.put("FQDN", fqdn);
                            result.put(StateConstants.FQDN, fqdn);
                            task.updateStatus(JobStatusEnum.EXECUTING, 
                                "Created FQDN  "+ fqdn);
                            task.setResult(result);
                        }
                    }  
                }   
            } 
        }
    }
}
