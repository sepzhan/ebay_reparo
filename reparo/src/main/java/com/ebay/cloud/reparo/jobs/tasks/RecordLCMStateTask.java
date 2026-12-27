package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.FaultReport.REMEDIATION;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.lifemanagement.AssetLifeManager;
import com.ebay.cloud.reparo.lifemanagement.LifeStatusDetail.Operation;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

public class RecordLCMStateTask {

	private static final RollingTimer Task = RollingTimer.getTimer(
			"RecordLCMStateTask", "record lcm state");

	public static Entity describe() {
		return DescribeUtils.describeStage("RecordLCMStateTask",
            Entity.CMS_SERVICE,
            "record lcm state of every fixassetjob stage");
	}
	
	public boolean execute(JobContext ctx, boolean fixAssetResult) throws Exception{
		RollingTimer rt = Task.copy();
		
		JSONObject jsonInput = ctx.getJsonInput();
		JSONObject jsonResult = ctx.getJsonResult();
		
		final String assetid = jsonInput.getString(JobConstants.TARGETS);
		final String operation = jsonResult.containsKey(JobConstants.FIXASSET_OPERATION)?jsonResult.getString(JobConstants.FIXASSET_OPERATION):"";
		final String detail = jsonResult.containsKey(JobConstants.FIXASSET_OPERATION_DETAILS)?jsonResult.getString(JobConstants.FIXASSET_OPERATION_DETAILS):"";
		boolean ticketOpen = jsonResult.containsKey(JobConstants.OPEN_TICKET)?jsonResult.getBoolean(JobConstants.OPEN_TICKET):false;
		boolean preserveData = jsonResult.containsKey(JobConstants.PRESERVE_DATA)?jsonResult.getBoolean(JobConstants.PRESERVE_DATA):false;
		boolean liveBfOpen = false;
		boolean failCreateCompute = false;
		
		if(jsonResult.containsKey(JobConstants.CREATE_COMPUTE_PASS) && jsonResult.getBoolean(JobConstants.CREATE_COMPUTE_PASS) == false) {
		    failCreateCompute = true;
		}
		String pendingOn = null;
        try {
            List<Entity> tickets = LifeCycleManager.getInstance().getTicketsFromTraceOrSnow(assetid);
            LOG.DEBUG(this, String.format("%d trace tickets found for %s", tickets.size(), assetid));
            if (tickets != null && tickets.size() > 0) {
                for (Entity ticket : tickets) {// already sorted by date desc
                    if (ticket == null) {
                        continue;
                    }
                    boolean resolved = "TRUE".equalsIgnoreCase(ticket.get("resolved"));
                    if (resolved) {
                        continue;
                    }
                    if (!BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get("tickettype"))
                            && !BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get("type"))) {
                        continue;
                    }
                    
                    if (BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get("type"))) {
                        liveBfOpen = true;
                    }
                    pendingOn = ticket.get("pending_on");
                	if(pendingOn==null){
                		pendingOn = "";
                	}

                }
                
                

            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Error happens during parse ticket");
        }
		
		
		try {
			
			final LCMState initialState = ctx.getLCMStatus();
			
			if(!ticketOpen) {
			    ticketOpen = (pendingOn!=null);
			}
			
			LCMState updateState = initialState;
			String healthState = "Maintenance";
			if("techRefresh".equalsIgnoreCase(pendingOn)){
				healthState = "Seedetail";
			}
			
			rt.start();
			
			if(fixAssetResult && (LCMState.Error.equals(initialState)||(LCMState.Repaired.equals(initialState)))){	
				if((StringUtils.containsIgnoreCase(pendingOn, "VENDOR") && !StringUtils.containsIgnoreCase(pendingOn, "Failed Healthy") && !StringUtils.containsIgnoreCase(pendingOn, "Done"))  || "vendor_healthy".equalsIgnoreCase(pendingOn)){
					LOG.INFO(RecordLCMStateTask.class, "keep lcm state InRepair");
					ctx.changeJobData(JobStatusEnum.EXECUTING, "pending on vendor/vendor_healthy detected. keep in maintenance and InRepair status.");
					updateState = LCMState.InRepair;
					
				}else{
					if (ctx.hasNodeServer()){
						LOG.INFO(RecordLCMStateTask.class, "set lcm state to good");
						ctx.changeJobData(JobStatusEnum.EXECUTING, "set lcm state to good");
						updateState = LCMState.Good;
						healthState = "Healthy";
					}else{
						LOG.INFO(RecordLCMStateTask.class, "set lcm state to registered");
						ctx.changeJobData(JobStatusEnum.EXECUTING, "set lcm state to registered");
						updateState = LCMState.Registered;
						healthState = "Healthy";
					}
				}
				
				
			}else if(fixAssetResult && (LCMState.DownGraded.equals(initialState)|| LCMState.Down.equals(initialState))){
				String msg = "asset:"+assetid+" remedy successfully, set lcm state to Good and healthstate to healthy";
				updateState = LCMState.Good;
				healthState = "Healthy";
				ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
			}else if (fixAssetResult && LCMState.Registered.equals(initialState)) {
			    LOG.INFO(RecordLCMStateTask.class, "set lcm state to registered");
			    ctx.changeJobData(JobStatusEnum.EXECUTING, "set lcm state to registered");
			    updateState = LCMState.Registered;
			    healthState = "Healthy";
			}else if((ticketOpen&&!"RESOLUTION".equalsIgnoreCase(pendingOn)) || (!fixAssetResult&&LCMState.Repaired==initialState)){
			    updateState = LCMState.InRepair;
			    if("techRefresh".equalsIgnoreCase(pendingOn)){
			    	updateState = LCMState.Error;
				}
			}
	
			LOG.INFO(RecordLCMStateTask.class, "set lcm state to "+updateState);
			if((!fixAssetResult&& ticketOpen) ||(fixAssetResult && (LCMState.Registered.equals(initialState) || LCMState.Repaired.equals(initialState) || LCMState.Error.equals(initialState) || LCMState.DownGraded.equals(initialState)|| LCMState.Down.equals(initialState)))){
				//liveBfOpen to protect the case that the ticket is closed manually, we shouldn't mark the lcm as inrepair 
			    if(!LCMState.Unknown.equals(updateState) && !liveBfOpen){
					LOG.INFO(RecordLCMStateTask.class, "set lcm status to "+updateState);
					LifeCycleManager.getInstance().saveState(assetid, updateState, "reparo_admin");
					boolean recordResult = AssetLifeManager.getInstance().addLifeStatusIgnoreExist(assetid, operation, Operation.JOB, updateState, fixAssetResult, detail);
					ctx.changeJobData(JobStatusEnum.EXECUTING, "record lcm state for asset:"+assetid+" to "+updateState);
				}
			    healthState = failCreateCompute ? "OnProbation" : healthState;
				LOG.INFO(RecordLCMStateTask.class, "set healthstate to "+healthState);
				String cmsMsg = "FixAssetJob: Healthy status change based on remediation result.";
				if (ctx.getJobId() != null) {
					cmsMsg = cmsMsg + " JobId: " + ctx.getJobId();
				}
				StateUpdate.setHealthstatus(assetid, healthState, ctx.getJobStateData().getOwner(), cmsMsg);
				try {
					boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE)
							&& jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
					if (needDualWrite) {
						StateUpdate.sddzSetHealthstatus(assetid, healthState, ctx.getJobStateData().getOwner(), cmsMsg);
					}
				} catch (Exception ignore) {
				}
				try {
					String originSubstate = null;
					try {
						List<Entity> entities = SnowClient.getService().queryWCStateById(assetid);
						if(entities!=null && entities.size()>0) {
							originSubstate = entities.get(0).get("x_ebay_dc_asset_u_capacity_substate");
						}
					}catch(Exception ignore) {}
					if(!StringUtils.equalsIgnoreCase(originSubstate, "FailinPlace")) {
						String requester = StringUtils.isNotBlank(ctx.getJobStateData().getOwner()) ? ctx.getJobStateData().getOwner() : "RecordLCMStateTask";
						requester = JobUtil.getRequesterWithJobSource(requester, ctx);
						if(StringUtils.equalsIgnoreCase(healthState, "Healthy")) {
							String updateReason = "requester: " + requester + "; reason: Set capacity substate to Healthy after remediation";
							boolean result = SnowClient.getService().updateWCState(assetid, null, "Healthy", updateReason);
							if(result) {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "SNOW capacity substate updated to Healthy");
							}else {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "failed to update SNOW capacity substate to Healthy");
							}
						}else if(StringUtils.equalsIgnoreCase(healthState, "Maintenance")) {
							String updateReason = "requester: " + requester + "; reason: Set capacity substate to Maintenance after remediation";
							boolean result = SnowClient.getService().updateWCState(assetid, null, "Maintenance", updateReason);
							if(result) {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "SNOW capacity substate set to Maintenance");
							}else {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "failed to set SNOW capacity substate to Maintenance");
							}
						}
					}else {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "skip update SNOW capacity substate as current value is 'FailinPlace'");
					}
				}catch(Exception ignore) {}
			}
			return true;					
			
		} catch (Exception e) {
			 String validateJobMsg =" Job failed with Exception:"+ e.getMessage();
             LOG.ERROR(this, validateJobMsg+":"+assetid);
             jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
             ctx.setResult(jsonResult);
             ctx.changeJobData(JobStatusEnum.EXECUTING, e, 
                 " job exception occured on target:" + assetid);
			return false;
		}finally {
			rt.stop();
		}
		
	}
	
    public String getPendingOn(String assetId) {
    	String pendingOn = null;
        List<Entity> tickets = LifeCycleManager.getInstance().getTickets(assetId);
        LOG.INFO(this, String.format("%d trace tickets found for %s", tickets.size(), assetId));
        for (Entity ticket : tickets) {
            if (ticket == null)
                continue;
            if (!BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get("tickettype"))
                    && !BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get("type")))
                continue;

            boolean resolved = "TRUE".equalsIgnoreCase(ticket.get("resolved"));
            if (!resolved) {
            	pendingOn = ticket.get("pending_on");
            	if(pendingOn==null){
            		pendingOn = "";
            	}
            }
        }
        return pendingOn;
    }
	
	
}