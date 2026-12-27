package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.net.NoSManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.FilerHelper;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.ProcessPayload;

import net.sf.json.JSONObject;

public class FixFaultDomainTask {

	private static final String desc = "Updates Fault Domains for Assets.";

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.FixFaultDomain", desc);

	public static Entity describe() {
		return DescribeUtils.describeStage("FixFaultDomainTask", Entity.DIAGNOSTICS_SERVICE, desc);
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		 final JobStateData jobStateData = ctx.getJobStateData();
         final JSONObject jsonResult = ctx.getJsonResult();
         final JSONObject jsonInput = ctx.getJsonInput();
		try {
			rt.start();
			final String rack = jsonInput.getString(JobConstants.TARGETS);
			if (StringUtils.isBlank(rack)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "rackId not specified");
				return false;
			}
			final boolean dryRun = jsonInput.containsKey("dryrun")?jsonInput.getBoolean("dryrun"):false;
			 TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
	         if (tasks == null || tasks.length == 0) {
	             jsonResult.put(JobConstants.REASON, 
	                 FaultReport.FAULT.STRATUSERROR.toString());
	             ctx.setResult(jsonResult);
	             ctx.changeJobData(JobStatusEnum.ERROR, "No assets found for update asset details");
	             return false;
	         }
	         if (tasks.length == 1 && tasks[0].getExecutionStatus() == JobStatusEnum.ERROR) {
	             jsonResult.put(JobConstants.REASON, tasks[0].getAction());
	             ctx.changeJobData(JobStatusEnum.ERROR, 
	                     "Register Asset Job Failed.");
	             ctx.setResult(jsonResult);
	             return false;
	         }
	         
	         if(dryRun){
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Dryrun - Calculating Fault Domains. ");
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Updating Fault Domains.");
				}
	         ArrayList<String> faultyAssets = new ArrayList<String>();
	         
	         for (TaskStatusData task : tasks) {
	        	 if (task.getExecutionStatus() == JobStatusEnum.SUBMITTED ||
	        			 task.getExecutionStatus() ==  JobStatusEnum.EXECUTING) {
	        		 try {
	        			 EntityResult eResult = StateServer.getInstance().asset(rack, task.getId(), StateServer.SOURCE.DEFAULT);
	        			 if(eResult == null || eResult.getTotalNum()!=1){
	        				 task.updateStatus(JobStatusEnum.ERROR, "Asset not found.");
	        				 faultyAssets.add(task.getId());
	        				 continue;
	        			 }
	        			 
	        			 Entity ent = eResult.getSingle();
	        				 
	 					Set<String> switches = getAssetSwitches(ent.getName(), ent.get("serial"), rack.substring(0, 3)
	 							.toLowerCase());
	 					if (switches == null || switches.size() == 0) {
	 						throw new Exception("Could not retrieve switch info from netdb or "+StateServer.SOURCE.DEFAULT);
	 					}
	 					
	 					String oldfd = ent.get(StateConstants.FAULTDOMAIN);
	 					if(StringUtils.isBlank(oldfd)){
	 						oldfd = "N/A";
	 					}
	 					
	 					String location = Validator.getRackLocation(rack);
	 					String fd = new UpdateAssetAttrsTask().getFaultDomain(ent.getName(), location, switches);
	 					if (!StringUtils.isEmpty(fd)) {
	 						if(!dryRun){
	 							StateUpdate.setFaultDomain(ent.getName(), fd, "fixFd",
	 							"Updating FD for asset");
	 						}
	 						LOG.DEBUG(this, ent.getName()+" : "+oldfd+" -> "+fd);
	 						task.updateStatus(JobStatusEnum.EXECUTING, ent.getName()+" : "+oldfd+" -> "+fd);
	 					} else {
	 						task.updateStatus(JobStatusEnum.ERROR, "Failed calculating fd for asset: "+ent.getName()+" old fd: "+oldfd);
	 					}
	 				} catch (Throwable t) {
	 					faultyAssets.add(task.getId());
	 					LOG.ERROR(this, t, "Error Occured In fixFd");
	 					task.updateStatus(JobStatusEnum.ERROR, "Failed calculating fault domain");
	 					continue;
	 				}

	        	 }
	         }
	         if(faultyAssets.size() >0){
	        	 ctx.changeJobData(JobStatusEnum.EXECUTING, "Fault Domain operation completed. Failed for - "+faultyAssets.toString());
	         } else {
	        	 ctx.changeJobData(JobStatusEnum.EXECUTING, "Fault Domain operation completed.");
	         }
	         
			ctx.setResult(jsonResult);
			
			return true;
		} catch (Exception e) {
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
			ctx.setResult(jsonResult);
			LOG.ERROR(this, e, "Fault Domain Update Failure: " + ctx.getJobId().toString());
			ctx.changeJobData(JobStatusEnum.ERROR, e, "Fault Domain update failure");
			return false;
		} finally {
			rt.stop();
		}
	}

	public static Set<String> getAssetSwitches(String assetName, String serial, String colo) throws Exception {
		String payload = new FilerHelper().getLatestPayloadFromFiler(serial, colo);
		if (StringUtils.isEmpty(payload)) {
			Set<String> switches = new HashSet<String>();
			LOG.WARN(FixFaultDomainTask.class, "No Payload. Trying StateServer To Get Switches");
			for (String port : StateServer.getInstance().getAssetEth0LinkedPort(assetName, StateServer.SOURCE.DEFAULT)) {
				if (!StringUtils.isEmpty(port)) {
					String s = StateServer.getInstance().getSwitchForPort(port, 
                        StateServer.SOURCE.DEFAULT);
                    if (!StringUtils.isBlank(s)) {
					    switches.add(s);
                    }
				}
			}
			return switches;
		} else {
			ProcessPayload converter = new ProcessPayload(payload);
			return NoSManager.getInstance().getEth0LinkedSwitches(converter.getAssetNetworkInfo());
			
		}
	}

	public Map<String, String> fixFd(String rackId, boolean dryRun, JobContext ctx) throws Exception {
		Map<String, String> fdMap = new HashMap<String, String>();
		
		
         
		EntityResult eResult = StateServer.getInstance().assets(rackId, true, StateServer.SOURCE.DEFAULT);
		for (Entity ent : eResult.getResult()) {
				try {
					Set<String> switches = getAssetSwitches(ent.getName(), ent.get("serial"), rackId.substring(0, 3)
							.toLowerCase());
					if (switches == null || switches.size() == 0) {
						throw new Exception("Could not retrieve switch info from netdb or "+StateServer.SOURCE.DEFAULT);
					}
					
					String oldfd = ent.get(StateConstants.FAULTDOMAIN);
					String fd = new UpdateAssetAttrsTask().getFaultDomain(ent.getName(), ent.get("locationcode"), switches);
					if (!StringUtils.isEmpty(fd)) {
						if(!dryRun){
							StateUpdate.setFaultDomain(ent.getName(), fd, "fixFd",
							"Updating FD for asset");
						}
						fdMap.put(ent.getName(), oldfd+"->"+fd);
						ctx.changeJobData(JobStatusEnum.EXECUTING, ent.getName()+" : "+oldfd+"->"+fd);
					}
				} catch (Throwable t) {
					LOG.ERROR(this, t, "Error Occured In fixFd");
					continue;
				}
			}
		
		return fdMap;
	}
}
