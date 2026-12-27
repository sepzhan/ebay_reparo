package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Executors;

import org.apache.commons.lang.StringUtils;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.FaultReport.FAULT;
import com.ebay.cloud.reparo.dns.CNameRecord;
import com.ebay.cloud.reparo.dns.DnsClient;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.tasks.UpdateDNSTask.UpdateDnsResponse;
import com.ebay.cloud.reparo.jobs.tasks.UnregisterAssetsTask.UnregisterAssetResponse;
import com.ebay.cloud.reparo.jobs.tasks.UpdateDNSTask.UpdateDns;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.StatusUpdateData;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.LOG;

public class UpdateDNSTask {

	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager.UpdateDNSTask", "Create DNS entries for Lom FQDN.");

	public static Entity describe() {
		return DescribeUtils.describeStage("UpdateDNSTask",
            Entity.CMS_SERVICE,
            "Create DNS entries for LOM FQDN. Also delete any CNAME record if it exists with LOM's current FQDN.");
	}
	    
	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();

		try {
			
            rt.start();
            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            final String target = jsonInput.getString(JobConstants.TARGETS);
            ExecutorService taskExecutor = Executors.newFixedThreadPool(32);
            
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_UPDATE_DNS_TASK);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            LOG.INFO(this, "Started UpdateDNSTask for rack/asset : " + target);
            
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.changeJobData(JobStatusEnum.ERROR, "No rack id/asset id found");
                ctx.setResult(jsonResult);
                return false;
            }
            try {
                TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
                if (tasks == null || tasks.length == 0) {
                	jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                	ctx.setResult(jsonResult);
                	ctx.changeJobData(JobStatusEnum.ERROR, "No assets to update DNS");
                	return false;
                }
                
                ArrayList<String> faultyAssets = new ArrayList<String>();
                Set<String> faults = new HashSet<String>();
                String faultMsg = "Bootstrap failed at UpdateDNS task";
                List<Future<UpdateDnsResponse>> futureList = new ArrayList<Future<UpdateDnsResponse>>();
                List<Callable<UpdateDnsResponse>> executableTasks = new ArrayList<Callable<UpdateDnsResponse>>();
                List<String> assets = new ArrayList<String>();
                
                for (TaskStatusData task: tasks) {
                	 if (task.getExecutionStatus() == JobStatusEnum.SUBMITTED ||
                			 task.getExecutionStatus() ==  JobStatusEnum.EXECUTING){
                		Callable temp = new UpdateDns(ctx, task);
                     	executableTasks.add(temp);
                        String assetid = task.getId();
                        assets.add(assetid);
                	 }  else if (task.getExecutionStatus() == JobStatusEnum.ERROR) {
                     	faultyAssets.add(task.getId());
                     } else {
                     	continue;
                     }
                }

                if(tasks.length == 1){
                    LOG.DEBUG(this, "Invoking thread for Asset Level Job.");
                    futureList = taskExecutor.invokeAll(executableTasks);
                } else {
                    LOG.DEBUG(this, "Invoking threads in parallel with 10 min timeout");
                    //Todo: rpunati. Is 5 min time out sufficient? Do I need another property?
                    futureList = taskExecutor.invokeAll(executableTasks, PaasContext.getIntProperty("LomNodeTask.thread.join.timeout", 5), TimeUnit.MINUTES);
                }
                
                LOG.INFO(this, "Future list for UpdateDNS tasks created for target -"+target);

              //If just 1 task wait for its termination.
                if(tasks.length == 1){
                	LOG.DEBUG(this, "Asset level Job - Waiting for thread to finish");
                
                	UpdateDnsResponse response = futureList.get(0).get();
                	if(response == null){
                		faultyAssets.add(tasks[0].getId());
                		faults.add(FAULT.STRATUSERROR.toString());
                	} else if(response != null && !response.isResult()){
                		faultyAssets.add(response.getAsset());
                		faults.add(response.faultCode);
                	} 
                
                	LOG.DEBUG(this, "Asset level Job -"+tasks[0].getId()+" Thread finished with response: "+response==null?"null":response.toString());
                
                } else {
                	LOG.INFO(this, "UpdateDNS task reading responses from future threads"+target);
                	for (int i=0;i<futureList.size();i++) {
                		try{
                			Future<UpdateDnsResponse> future = futureList.get(i);
                			UpdateDnsResponse response = future.get();
                			if(!response.isResult()){
                				faultyAssets.add(response.getAsset());
                				faults.add(response.faultCode);
                			}
                			LOG.DEBUG(this, "Update DNS task - Thread finished with response: "+response.toString());
                		} catch(Exception ex){
                			faultyAssets.add(assets.get(i));
                			faults.add(FAULT.STRATUSERROR.toString());
                		}
                	}
                }
                
                //This is to kill all the threads that could be still running.
                taskExecutor.shutdownNow();
                LOG.INFO(this, "Updatedns task, mutlitasking complete for target - " + target);
                if (tasks.length == 1 && tasks[0].getExecutionStatus() == JobStatusEnum.ERROR) {
                	StateServerUtil.changeHealthAndHealthStatus(tasks[0].getId(), ctx, jsonInput, faultMsg);
            		ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.ERROR, "Job Failed in update DNS task: "+ faults.toString());
                    return false;
                } else {
                	 if (faultyAssets.size() > 0) {
                		 LOG.INFO(this, "FaultyAssets size in updatedns task for target " + target + faultyAssets.size());
                		 if ( StrategyCheckUtil.bootStrapProceed(ctx, JobStatusEnum.ERROR, "UpdateDNSTask-Bootstrap") ) {
                			 ctx.setResult(jsonResult);
                             ctx.changeJobData(JobStatusEnum.EXECUTING, "Updating DNS step completed. Failed for the following assets "+ faultyAssets.toString());
                			 return true;
                		 } else {
                     		 ctx.setResult(jsonResult);
                             ctx.changeJobData(JobStatusEnum.ERROR, "Failed updating DNS records. List of assets that failed: " + faultyAssets.toString());
                     		return false;
                		 }
                     } else {
                     	 ctx.setResult(jsonResult);
                     	ctx.changeJobData(JobStatusEnum.EXECUTING, 
                        "Updating DNS step completed.");
                         return true;
                     }
                }

            } catch (Exception xe) {
            	String message = "Failed to update DNS entries for LOM FQDN for asset(s) of " + target;
            	LOG.ERROR(this, xe, message);
            	jsonResult.put(JobConstants.REASON, FaultReport.FAULT.CMS.toString());
            	ctx.changeJobData(JobStatusEnum.ERROR, xe, message);
            	return false;
            }
            finally {
            	taskExecutor.shutdownNow();
            }
		} catch (Exception e) {
			return false;
		} finally {
        	rt.stop();
        }
	}

	static class UpdateDnsResponse{
		boolean result;
		String faultCode;
		String action;
		String asset;
		String faultMessage;
		
		UpdateDnsResponse(String asset){
			this.asset = asset;
			this.faultCode = "N/A";
			this.faultMessage ="";
			this.action = "N/A";
			this.result = false;
		}
		@Override
		public String toString(){
			return asset+" : Result: "+result+", Fault Code: "+ faultCode+", Fault Message: "+faultMessage+" "; 
		}
		public boolean isResult() {
			return result;
		}
		public void setResult(boolean result) {
			this.result = result;
		}
		public String getFaultCode() {
			return faultCode;
		}
		public void setFaultCode(String faultCode) {
			this.faultCode = faultCode;
		}
		public String getAction() {
			return action;
		}
		public void setAction(String action) {
			this.action = action;
		}
		public String getAsset() {
			return asset;
		}
		public void setAsset(String asset) {
			this.asset = asset;
		}
		public String getFaultMessage() {
			return faultMessage;
		}
		public void setFaultMessage(String faultMessage) {
			this.faultMessage = faultMessage;
		}
	}
	
	static class UpdateDns implements Callable {
        final JobStateData jobStateData;
        final JSONObject jsonResult;
        final JSONObject jsonInput;
        JobContext ctx;
        TaskStatusData task;

        UpdateDns(JobContext ctx, TaskStatusData task){
            this.task = task;
            this.jobStateData = ctx.getJobStateData();
            this.jsonResult = ctx.getJsonResult();
            this.jsonInput = ctx.getJsonInput();
            this.ctx = ctx;
        }
        
        private boolean findDeleteCNameRecord (String fqdn) {
		
        	CNameRecord cnameRec = DnsClient.getInstance().getCNamebyFQDN(fqdn);
		
        	if (cnameRec == null || cnameRec.canonicalName == null) {
        		LOG.ERROR(fqdn, "Unable to find CName for fqdn: "+fqdn+(cnameRec!=null?cnameRec.toString():""));
        		return false;
        	}
		
        	if (!DnsClient.getInstance().deleteCNameRecord(fqdn, cnameRec.canonicalName)) {
        		LOG.ERROR(fqdn, "Failed to delete CName for: "+fqdn+" "+cnameRec.toString());
        		return false;
        	}
		
        	return true;
        }
	
        private void updateTask (String message, boolean failed, TaskStatusData task, String action, JSONObject result) throws JobException {
		
        	if (task == null) {
        		return;
        	}
		
        	task.setEndTime(new Date());
        	StatusUpdateData resp = null;
        	if (failed) {
        		resp = task.updateStatus(JobStatusEnum.ERROR, message);
        		task.setAction(action);
        	} else {
        		resp = task.updateStatus(JobStatusEnum.EXECUTING, message);
        	}
		
        	if(resp != null && message.equalsIgnoreCase(resp.getStatusMessage())){
        		LOG.INFO(this,"Temporary LOG: Task update succesful."+message);
        	} else {
        		LOG.ERROR(this,"Temporary LOG: Task update failed."+message);
        	}
        	task.setResult(result);
        }
        
        @Override
		public UpdateDnsResponse call() throws Exception {
        	UpdateDnsResponse response = new UpdateDnsResponse(task.getId());
            JSONObject result = (JSONObject) task.getResult();
            String assetid = task.getId();
            String fqdn = result.containsKey(StateConstants.FQDN) ? result.getString(StateConstants.FQDN) : null;
            String dhcpLomIp = result.containsKey(JobConstants.DHCP_LOM_IP) ? result.getString(JobConstants.DHCP_LOM_IP) : null ;
            String faultMsg = null;
            
            if (fqdn == null) {
            	String errorMsg = "FQDN not available: " +assetid ;
            	faultMsg = "FQDN not available";
            	LOG.ERROR(null, errorMsg);
            	updateTask(errorMsg, true, task,FaultReport.FAULT.STRATUSERROR.toString(),result);
            	response.setResult(false);
            	response.setFaultMessage(faultMsg);
            	response.setFaultCode(FaultReport.FAULT.STRATUSERROR.toString());
            	StateServerUtil.changeHealthAndHealthStatus(assetid, ctx, jsonInput, faultMsg);
            	return response;
            }

            if (dhcpLomIp == null) {
            	String errorMsg = "DHCP lom ip  not available: " +assetid ;
            	faultMsg = "FQDN or DHCP lom ip not available";
            	LOG.ERROR(null, errorMsg);
            	updateTask(errorMsg, true, task,FaultReport.FAULT.STRATUSERROR.toString(),result);
            	response.setResult(false);
            	response.setFaultMessage(faultMsg);
            	response.setFaultCode(FaultReport.FAULT.STRATUSERROR.toString());
            	StateServerUtil.changeHealthAndHealthStatus(assetid, ctx, jsonInput, faultMsg);
            	return response;
            }

            DnsClient.UpdateARecStatus status = DnsClient.getInstance().updateForwardDnsRecord(fqdn, dhcpLomIp);

            if (status == DnsClient.UpdateARecStatus.SUCCESS) {
            	String msg = "Successfully updated DNS for: "+assetid+" with FQDN: "+fqdn;
            	updateTask(msg,false,task,null,result);
            	LOG.INFO(fqdn, "Successfully updated A Record with: "+dhcpLomIp+" for: "+assetid);
            } else if (status == DnsClient.UpdateARecStatus.CNAME_EXISTS) {
            	task.updateStatus(JobStatusEnum.EXECUTING, "CName record exists for: " + fqdn);
            	if (!findDeleteCNameRecord(fqdn)) {
            		String errorMsg = "CName record exists for: " + fqdn +"; Attempted to delete it but failed.";
            		updateTask(errorMsg, true, task, FaultReport.FAULT.DNS.toString(), result);
            		LOG.ERROR(null, errorMsg);
            		response.setResult(false);
                	response.setFaultMessage(faultMsg);
                	response.setFaultCode(FaultReport.FAULT.DNS.toString());
            		StateServerUtil.changeHealthAndHealthStatus(assetid,ctx,jsonInput,"Failed to delete CNAME record for lom FQDN: "+fqdn);
            		return response;
            	}
            	DnsClient.UpdateARecStatus retryStatus = DnsClient.getInstance().updateForwardDnsRecord(fqdn, dhcpLomIp);

            	if (retryStatus != DnsClient.UpdateARecStatus.SUCCESS) {	
            		String errorMsg = "Failed to create A Record for: " + fqdn;
            		updateTask(errorMsg, true, task, FaultReport.FAULT.DNS.toString(), result);
            		jsonResult.put(JobConstants.REASON, FaultReport.FAULT.DNS.toString());
            		LOG.ERROR(null, errorMsg);
            		response.setResult(false);
                	response.setFaultMessage(faultMsg);
                	response.setFaultCode(FaultReport.FAULT.DNS.toString());
            		StateServerUtil.changeHealthAndHealthStatus(assetid,ctx,jsonInput,"Failed to create A record for lom FQDN: "+fqdn);
            		return response;
            	}
            	
            } else {
            	String errorMsg = "Failed to create A Record for: " + fqdn;
            	updateTask(errorMsg, true, task, FaultReport.FAULT.DNS.toString(), result);
            	jsonResult.put(JobConstants.REASON, FaultReport.FAULT.DNS.toString());
            	LOG.ERROR(null, errorMsg);
            	response.setResult(false);
            	response.setFaultMessage(faultMsg);
            	response.setFaultCode(FaultReport.FAULT.DNS.toString());
            	StateServerUtil.changeHealthAndHealthStatus(assetid,ctx,jsonInput,"Failed to create A record for lom FQDN: "+fqdn);
            	return response;
            }
            response.setResult(true);
            task.updateStatus(JobStatusEnum.EXECUTING, "Update DNS stage completed.");
            return response;
        }
	}
}
