package com.ebay.cloud.reparo.jobs.tasks;

import net.sf.json.JSONObject;

import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.lifemanagement.AssetLifeManager;
import com.ebay.cloud.reparo.lifemanagement.LifeStatusDetail;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class ChangestatusTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.Changestatus", "Changestatus change of asset/server");

    public static Entity describe() {
        return DescribeUtils.describeStage("ChangestatusTask",
            Entity.CMS_SERVICE,
            "Change the " +
            "adminstatus of node server, " +
            "assetstatus of node server and/or " +
            "healthstatus of the asset.");
    }

    private boolean needSddzDualWrite(final JobContext ctx, final JSONObject jsonInput,
            final JSONObject jsonResult, final String assetId) {
        try {
            if (jsonInput.containsKey(JobConstants.SDDZ_DUALWRITE)) {
                return jsonInput.getBoolean(JobConstants.SDDZ_DUALWRITE);
            }
            if (jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE)) {
                return jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
            }

            Entity reservedResource = StateServer.getInstance().reservedResourceOnAsset(
                    assetId, StateServer.SOURCE.DEFAULT);
            String rrName = reservedResource == null ? null : reservedResource.getName();
            boolean needDualWrite = PaasContext.getBooleanProperty("cms.sddz.dualwrite", false)
                    && StringUtils.endsWithIgnoreCase(rrName, "-ISO");
            jsonResult.put(JobConstants.SDDZ_DUALWRITE, needDualWrite);
            ctx.setResult(jsonResult);
            LOG.INFO(this, (needDualWrite ? "need do" : "skip")
                    + " cms dualwrite for this asset>>>" + assetId + ">>>" + rrName);
            return needDualWrite;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Error determining SDDZ dualwrite flag for asset: " + assetId);
            return false;
        }
    }

    public boolean execute(JobContext ctx) throws Exception {

        RollingTimer rt = Task.copy();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        try {
            rt.start();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_CHANGESTATUS);
            final String reason = jsonInput.containsKey(JobConstants.REASON) ? jsonInput.getString(JobConstants.REASON) : "Manual action";
            final String healthstatus = jsonInput.containsKey(JobConstants.HEALTHSTATUS) ? jsonInput.getString(JobConstants.HEALTHSTATUS) : null;
            final String adminstatus = jsonInput.containsKey(JobConstants.ADMINSTATUS) ? jsonInput.getString(JobConstants.ADMINSTATUS) : null;
            final String assetstatus = jsonInput.containsKey(JobConstants.ASSETSTATUS) ? jsonInput.getString(JobConstants.ASSETSTATUS) : null;
            final String nodeServer = jsonInput.containsKey(JobConstants.NODE_SERVER_IP) ? jsonInput.getString(JobConstants.NODE_SERVER_IP) : null;

            // Only a single asset is expected for changestatus
            final String target = jsonInput.getString(JobConstants.TARGETS);
            final String parent = jsonInput.getString(JobConstants.PARENT);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no server(s) available to be modified");
                return false;
            }

            if (!StringUtils.isBlank(healthstatus)) {
                StateUpdate.setHealthstatus(target, healthstatus,
                    ctx.getJobStateData().getOwner(), reason);

                try {
                    if (needSddzDualWrite(ctx, jsonInput, jsonResult, target)) {
                        StateUpdate.sddzSetHealthstatus(target, healthstatus,
                            ctx.getJobStateData().getOwner(), reason);
                        jsonResult.put(JobConstants.SDDZ_DUALWRITE, true);
                        ctx.changeJobData(JobStatusEnum.EXECUTING,
                            "sddz Healthstatus changed to " + healthstatus + " for " + target);
                    }
                } catch (Exception e) {
                    String errMsg = "sddz Exception occured while setting health status to "
                        + healthstatus + " for " + target;
                    ctx.changeJobData(JobStatusEnum.EXECUTING, errMsg);
                    LOG.ERROR(this, errMsg + " " + e.getMessage());
                }

                // If marking healthy, clear the health field so no confusion
                // Also need to close the tickets on the asset
                if ("Healthy".equalsIgnoreCase(healthstatus)) {
                    StateUpdate.setHealth(target, null,
                        ctx.getJobStateData().getOwner(), reason);
                    
                }
                
                if ("seedetail".equalsIgnoreCase(healthstatus)) {
                    try {
                        String requester = StringUtils.isNotBlank(ctx.getJobStateData().getOwner()) ? ctx.getJobStateData().getOwner() : "ChangestatusTask";
                        String updateReason = "requester: " + JobUtil.getRequesterWithJobSource(requester, ctx) + "; reason: " + reason;
                        boolean result = SnowClient.getService().updateWCState(target, null, "TechRefresh", updateReason);
                    	if(result) {
	                    	ctx.changeJobData(JobStatusEnum.EXECUTING, 
	                                "CapacitySubState changed to TechRefresh for " + target);
                    	}else {
                    		ctx.changeJobData(JobStatusEnum.EXECUTING, 
	                                "Failed to change CapacitySubState to TechRefresh for " + target);
                    	}
                    }catch(Exception e) {
                    	ctx.changeJobData(JobStatusEnum.EXECUTING, 
                                "Failed to change CapacitySubState to TechRefresh for " + target +": "+e.getMessage());
                    }                    
                }
                
                if ("Healthy".equalsIgnoreCase(healthstatus) || "OnProbation".equalsIgnoreCase(healthstatus)) {
                    Entity ticket = LifeCycleManager.getInstance().checkBreakfixTicket(target, true);
                    if(ticket != null) {
                        String ticketId = ticket.get(StateConstants.ID);
                        String pending_status = ticket.get("pending_on");
                        
                        
                        ctx.changeJobData(JobStatusEnum.EXECUTING,
                                "Ticket found on asset [" + ticketId + "]");
                        if((StringUtils.containsIgnoreCase(pending_status, "VENDOR") && !StringUtils.containsIgnoreCase(pending_status, "Failed Healthy") && !StringUtils.containsIgnoreCase(pending_status, "Done")) || (StringUtils.containsIgnoreCase(pending_status, "L1") && !StringUtils.containsIgnoreCase(pending_status, "Failed Healthy") && !StringUtils.containsIgnoreCase(pending_status, "Done"))){
                            
                        	ctx.changeJobData(JobStatusEnum.EXECUTING,
                                    "L1/Vendor ticket detected. Update tickets [" + ticketId + "] to pending on resolution.");
                        	
                        	String p = "L1 RESOLUTION";
                        	if(StringUtils.containsIgnoreCase(pending_status, "VENDOR")) {
                        		p = "VENDOR RESOLUTION";
                        	}
                    		TraceAndSnowService.getService().updateTicket(ticketId, p, "this ticket need to be cancelled as user marked asset to healthy");
                    		SnowClient.getService().updateTicket(ticketId, SnowClient.UpdateType.WFINC, "\"u_resolution_type\":\"Not Repaired\",\"u_resolution_subtype\":\"Requester asked to resolve / cancel\"");

                    		String l1taskNumber = ticket.get("l1task_number");
                    		if(StringUtils.isNotBlank(l1taskNumber)) {
                    			List<Entity> entities = SnowClient.getService().queryScTaskByIdOrNumber(l1taskNumber);
                        		if(entities!=null && entities.size()>0){
                            		Entity e = entities.get(0);
                            		String status = e.get("sysadminservice_status");
                            		String id = e.get("id");
                            		if(StringUtils.equalsIgnoreCase(status, "open")) {
                            			SnowClient.getService().updateTicket(id, SnowClient.UpdateType.SCTASK, "\"comments\":\""+"this ticket need to be cancelled as user marked asset to healthy");

                            		}
                        		}
                    		}

                        	
                        	
                        	
                        	
                        	
                            //TraceAndSnowService.getService().updateTicket(ticketId, "Probation", "WorkInProgress", "User manually change asset healthy status");
                        } else {
                            ctx.changeJobData(JobStatusEnum.EXECUTING,
                                    "Close tickets [" + ticketId + "]");
                            TraceAndSnowService.getService().closeTicketWithCancelResolution(ticketId, "Manually close ticket by user");
                            TraceAndSnowService.getService().closeAllPendingTickets(target, parent);
                        }
                    }
                }
                
                // Also need to update lcm status
                if (!"Maintenance".equalsIgnoreCase(healthstatus)) {
                    LifeCycleManager.getInstance().saveState(target, LCMState.Good, ctx.getJobStateData().getOwner());
                    AssetLifeManager.getInstance().addLifeStatus(target, "ChangeStatusTask", LifeStatusDetail.Operation.FUNCTION, LCMState.Good, true, "manual change lcm state");
                    
                }
                ctx.changeJobData(JobStatusEnum.EXECUTING, 
                    "Healthstatus changed to " + healthstatus + " for " + target);
            }
            if (!StringUtils.isBlank(adminstatus) && !StringUtils.isBlank(nodeServer)) {
                StateUpdate.setAdminstatus(nodeServer, adminstatus,
                    ctx.getJobStateData().getOwner(), reason);
                ctx.changeJobData(JobStatusEnum.EXECUTING, 
                    "Adminstatus changed to " + adminstatus + " for " + nodeServer);

                try {
                    if (needSddzDualWrite(ctx, jsonInput, jsonResult, target)) {
                        StateUpdate.sddzSetAdminstatus(nodeServer, adminstatus,
                            ctx.getJobStateData().getOwner(), reason);
                        jsonResult.put(JobConstants.SDDZ_DUALWRITE, true);
                        ctx.changeJobData(JobStatusEnum.EXECUTING,
                            "sddz Adminstatus changed to " + adminstatus + " for " + nodeServer);
                    }
                } catch (Exception e) {
                    String errMsg = "sddz Exception occured while setting admin status to "
                        + adminstatus + " for " + nodeServer;
                    ctx.changeJobData(JobStatusEnum.EXECUTING, errMsg);
                    LOG.ERROR(this, errMsg + " " + e.getMessage());
                }
            }
            if (!StringUtils.isBlank(assetstatus) && !StringUtils.isBlank(nodeServer)) {
                StateUpdate.setAssetstatus(nodeServer, assetstatus,
                    ctx.getJobStateData().getOwner(), reason);
                ctx.changeJobData(JobStatusEnum.EXECUTING, 
                    "Assetstatus changed to " + assetstatus + " for " + target);

                try {
                    if (needSddzDualWrite(ctx, jsonInput, jsonResult, target)) {
                        StateUpdate.sddzSetAssetstatus(nodeServer, assetstatus,
                            ctx.getJobStateData().getOwner(), reason);
                        jsonResult.put(JobConstants.SDDZ_DUALWRITE, true);
                        ctx.changeJobData(JobStatusEnum.EXECUTING,
                            "sddz Assetstatus changed to " + assetstatus + " for " + nodeServer);
                    }
                } catch (Exception e) {
                    String errMsg = "sddz Exception occured while setting asset status to "
                        + assetstatus + " for " + nodeServer;
                    ctx.changeJobData(JobStatusEnum.EXECUTING, errMsg);
                    LOG.ERROR(this, errMsg + " " + e.getMessage());
                }
            }
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, 
                "Change status complete for " + target);
            return true;
        } catch (Exception e) {
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            LOG.ERROR(this, e, "Change status failure: " + ctx.getJobId().toString());
            ctx.changeJobData(JobStatusEnum.ERROR, e,
                "Change status change failure");
            return false;
        } finally {
            rt.stop();
        }
    }
}
