package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.Racks;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.StatusUpdateData;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.snow.validation.ErrorAssetList;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class TraceUpdateTask {

	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager.TraceUpdate", "Trace Update Task");

	public static Entity describe() {
		return DescribeUtils.describeStage("TraceUpdateTask",
				Entity.ONBOARDING_SERVICE,
		"Update trace with faults found for assets in this rack");
	}
	private TraceAndSnowService traceService = null;
	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		final JobStateData jobStateData = ctx.getJobStateData();
		final JSONObject jsonResult = ctx.getJsonResult();
		final JSONObject jsonInput = ctx.getJsonInput();
		try {
			rt.start();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_TRACE_UPDATE);
			jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);			
			traceService = TraceAndSnowService.getService();
			
			if (traceService == null ) {
				LOG.ERROR(this, "Get Trace instance returned null");
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.TRACE.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "Get Trace instance returned null");
				return false;
			}
			
			final String taskId = jsonInput.getString(JobConstants.TASK_ID);
			final String rackId = jsonInput.getString(JobConstants.PARENT);
			
			if (StringUtils.isBlank(taskId)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "No trace task id found to post");
				return false;
			}
			
			TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
			if (tasks == null || tasks.length == 0) {
				if (jsonResult.containsKey(JobConstants.DETAILS)) {
					String details = jsonResult.getString(JobConstants.DETAILS);
					if (!StringUtils.isBlank(details) && details.contains("Rack assets not found")) {
						ErrorAssetList error = new ErrorAssetList();
						error.setAssetTag(rackId);
						error.setErrorCode("Assets not found");
						error.setErrorMsg("Server type assets not found in CMS");
						ErrorAssetList[] errorList = new ErrorAssetList[1];
						errorList[0] = error;
						postValidationResults(errorList, taskId, "Failure", jsonResult, ctx, details);
						return false;
					}
				}
				jsonResult.put(JobConstants.REASON, 
						FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "TaskStatusData");
				return false;
			}
			
			boolean badRack = false;
			jsonResult.put(JobConstants.JOB_TYPE, "Trace Update" );
			List<ErrorAssetList> faultyAssets = new ArrayList<ErrorAssetList>();
			List<ErrorAssetList> faultySwitches = new ArrayList<ErrorAssetList>();
			JSONArray switches = (JSONArray) jsonResult.get("switchValidation");
			
			for(int i=0; i< switches.size(); i++){
				JSONObject jsonObj = switches.getJSONObject(i);
				ErrorAssetList e = new ErrorAssetList();
				e.setAssetTag(jsonObj.getString("name"));
				e.setErrorCode(jsonObj.getString("faultCode"));
		    	e.setErrorMsg(jsonObj.getString("fault"));
				faultySwitches.add(e);
				badRack = true;
			}
		    
		    
		    //Adding switches to faulyAssets
			faultyAssets.addAll(faultySwitches);
			
			//Adding rack diagnostics to faultyAssets
		    if (jsonResult.containsKey("rackLevelDiagnostics")){
		    	JSONObject jsonObj = jsonResult.getJSONObject("rackLevelDiagnostics");
		    	ErrorAssetList e = new ErrorAssetList();
		    	e.setAssetTag(jsonObj.containsKey("name")?jsonObj.getString("name"):"");
		    	e.setErrorCode(jsonObj.getString("faultCode"));
		    	e.setErrorMsg(jsonObj.getString("fault"));
		    	faultyAssets.add(e);
		    	badRack = true;
		    }
		    
			try {
				int numFaultyAssets = 0;
				for (TaskStatusData task : tasks) {
					String assetId = task.getId();
					StatusUpdateData st = task.getStatusUpdates()[task.getStatusUpdates().length-1];
					
					if (st.getExecutionStatus()== JobStatusEnum.ERROR) {
						String faultMsg = st.getStatusMessage();
						String code = faultMsg.split(":")[0];
						String reason = faultMsg.split(":")[1];
						faultyAssets.add(new ErrorAssetList(assetId, code, reason));
						numFaultyAssets++;
					}
				}
				String errMsg ="";
				for(ErrorAssetList er: faultyAssets) {
					errMsg = errMsg+er.getAssetTag()+"\t"+er.getErrorCode()+"\t"+er.getErrorMsg()+"\n";
				}
				
				ErrorAssetList[] fArray = faultyAssets.toArray(new ErrorAssetList[faultyAssets.size()]);
				
				String status = validationCriteria(tasks.length,numFaultyAssets);
				if (badRack) {
					status = "Failure";
				}
				
				
				//Releasing lock so that Trace can immediately kick off bootstrap job.
	            if (jsonInput != null && jsonInput.containsKey(JobConstants.ID)) {
	                
	                try{
	                	JobUtil.releaseLock(jsonInput.getString(JobConstants.ID));
	                	LOG.INFO(this, "Sleeping 60 secs so that the lock is released and cache updates are propagated");
	                	 Thread.sleep(60*1000);
	                	 Entity e = JobUtil.checkAllLocks(jsonInput.getString(JobConstants.ID));
	                	 String msg = "";
	                	 if(e.contains("Advisory Lock")){
	                		 msg = msg+" Advisory Lock still exists: "+e.get("Advisory Lock");
	                	 }
	                	 if(e.contains("Job Lock")){
	                		 msg = msg+" Job Lock still exists: "+e.get("Job Lock");
	                	 }
	                	 if(StringUtils.isBlank(msg)){
	                		ctx.setResult(jsonResult);
	 	     				ctx.changeJobData(JobStatusEnum.EXECUTING, "Releasing the lock for bootstrap job to proceed. ID: "+jsonInput.getString(JobConstants.ID));
	                	 } else {
	                		ctx.setResult(jsonResult);
	 	     				ctx.changeJobData(JobStatusEnum.EXECUTING, "Releasing the lock failed for ID: "+jsonInput.getString(JobConstants.ID)+" "+msg);
	                	 }
	                	 
	                } catch(Exception e){
	                	LOG.ERROR(this, "Interrupted exception in thread sleep after releasing lock");
	                	ctx.setResult(jsonResult);
	     				ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed releasing the lock for bootstrap job to proceed. - Interrupted.");
	                }
	               
	            } else {
	            	ctx.setResult(jsonResult);
     				ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed releasing the lock for bootstrap job to proceed - no ID.");
	            }

	           
				return postValidationResults(fArray,taskId,status, jsonResult, ctx, errMsg);
				
			} catch (Exception xe) {
				String message = "Failure in posting report to trace for rack " + rackId;
				LOG.ERROR(this, message + xe.getMessage());
				if(StringUtils.isBlank(jsonResult.getString(JobConstants.REASON))){
					jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				}
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, xe, message);
				return false;
			}

		} catch(Exception e){
			LOG.ERROR(this, e, "Failed updating validation report to trace: " + e.getMessage());
			if(StringUtils.isBlank(jsonResult.getString(JobConstants.REASON))){
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
			}
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.ERROR, "Failed updating validation report to trace: " + e.getMessage());
			return false;
		}finally {
			rt.stop();
		}
	}

	private String validationCriteria(int numAssets, int badAssets) {
		final int validateRackThreshold = PaasContext.getIntProperty("diagnostics.validaterack.min", 95);
		if ( ((numAssets-badAssets)*100)/numAssets >= validateRackThreshold) {
			return "Success";
		} else {
			return "Failure";
		}
		
	}
	
	private boolean postValidationResults(ErrorAssetList[] fArray, String taskId,String status, JSONObject jsonResult, JobContext ctx, String errMsg) throws JobException {
		
		boolean traceUpdate = false;
		boolean lombardiUpdate = false;
		//Pushing data to Trace
		if (PaasContext.getBooleanProperty("enable.trace.post", false)) {
			if (traceService.updateTASKS(fArray, taskId, status) && traceService.updateLomCheck(taskId, status)) {
				LOG.INFO(this, "Successfully posted to trace task." +taskId+" Status: "+status);
				ctx.changeJobData(JobStatusEnum.EXECUTING, 
						"Posted lom check results succesfully to trace task - " +taskId+" Status: "+status);
				traceUpdate = true;
			} else {
				LOG.ERROR(this, "Failed to post lom check results to trace task" +taskId+" Status: "+status);
				ctx.changeJobData(JobStatusEnum.EXECUTING, 
						"Failed to post lom check results to trace task -"+taskId+ " Status: "+status);
			}
		}
		
		//Pushing data to Lombardi
		if(PaasContext.getBooleanProperty("enable.lombardi.post", false)){
			if ("SUCCESS".equalsIgnoreCase(traceService.postRackValidationResultsToLombardi(fArray, taskId, status))) {
				LOG.DEBUG(this, "Content posted to Lombardi :\n----------------------------------\n\n" + errMsg);
				ctx.changeJobData(JobStatusEnum.EXECUTING, 
						"Validation Result: " + status + ". Fault Report posted to Lombardi");
				lombardiUpdate = true;
			} else {
				LOG.DEBUG(this, "FAILED posting to Lombardi.:\n----------------------------------\n\n" + errMsg);
				ctx.changeJobData(JobStatusEnum.ERROR, 
						"FAILED posting to Lombardi. ");
			}
		}
		
		
		if(traceUpdate || lombardiUpdate){
			return true;
		} else {
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.TRACE.toString());
			ctx.setResult(jsonResult);
			return false;
		}
	}
}

