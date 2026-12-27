package com.ebay.cloud.reparo.jobs.tasks;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBManagerNewDB;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.domainconfig.Domain;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.v1.common.types.ExecutionStatus;
import com.ebay.cloud.v1.common.types.JobStatus;

import edu.emory.mathcs.backport.java.util.Collections;
import net.sf.json.JSONObject;

public class RunRegisterAssetJobsTask {
	public static final String TASK_NAME = RunRegisterAssetJobsTask.class.getName();
	public static final int TIMEOUT = PaasContext.getIntProperty("iaas.fixnodelom.timeout", 60) * 60;
	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager." + TASK_NAME, "Schedule RegisterAsset job(s) as child job");

	public static Entity describe() {
		return DescribeUtils.describeStage(TASK_NAME, Entity.INDEX_SERVICE, "Schedule a RegisterAsset job as child job");
	}
	private int getBurninDiskPercentage(Domain domain) {
        Integer percentage = (Integer)domain.getDomainConfig().getValue(DomainConfigConstants.BURNIN_DISK_REGISTERASSET_PERCENTAGE);
        if(percentage != null) {
            return percentage;
        }
        //fallback to previous config if not found
        return PaasContext.getIntProperty("job.burnin.percentage", 0);
    }
	
	private int getHWValidationPercentage(Domain domain) {
        Integer percentage = (Integer)domain.getDomainConfig().getValue(DomainConfigConstants.HWVALIDATION_PERCENTAGE);
        if(percentage != null) {
            return percentage;
        }
        //fallback to previous config if not found
        return PaasContext.getIntProperty("job.hwvalidation.percentage", 0);        
    }
	
	private int getFWUpgradePercentage(Domain domain) {
        Integer percentage = (Integer)domain.getDomainConfig().getValue(DomainConfigConstants.FWUPGRADE_PERCENTAGE);
        if(percentage != null) {
            return percentage;
        }
        return PaasContext.getIntProperty("job.fwupgrade.percentage", 0);        
    }
	
	public boolean execute(JobContext ctx) throws Exception{

		RollingTimer rt = Task.copy();
		final JSONObject jsonInput = ctx.getJsonInput();
		final JSONObject jsonResult = ctx.getJsonResult();
		
		
		try {
			rt.start();
			
			final String rackId = jsonInput.containsKey(JobConstants.TARGETS)? 
					jsonInput.getString(JobConstants.TARGETS):"";
			if (StringUtils.isBlank(rackId)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "Rack id not found");
				return false;
			}
			
			JobStateData jobStateData = ctx.getJobStateData();
			TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
			
			final String reservedResource = jsonInput.containsKey(JobConstants.RESERVED_RESOURCE)? 
					jsonInput.getString(JobConstants.RESERVED_RESOURCE): null;
			final String resourceCapability = jsonInput.containsKey(JobConstants.RESOURCE_CAPABILITY) ? 
					jsonInput.getString(JobConstants.RESOURCE_CAPABILITY) : "";
			
			ctx.changeJobData(JobStatusEnum.EXECUTING, String.format("Started register asset jobs for rack: %s", rackId));
			int burninDiskPercetnage = 0;
			
  			Domain domain = DomainConfigManager.getInstance().findDomainbyRR(reservedResource);

  			ctx.changeJobData(JobStatusEnum.EXECUTING, String.format("Rack domain is set to %s ", domain == null? "Unknown" :domain.getName()));
    		
  			
  			Boolean burnInEnabledForRack=false;
  			try{
  			    //burnInEnabledForRack = (Boolean) domain.getDomainConfig().getValue(DomainConfigConstants.BURNIN_DISK_ENABLED_REGISTERASSET);
  			}catch(Exception e){
  			    burnInEnabledForRack = false;
  			}
  			if(burnInEnabledForRack==null){
  				burnInEnabledForRack=false;
  			}
  			
  			if(burnInEnabledForRack!=null && burnInEnabledForRack){
  			    burninDiskPercetnage = this.getBurninDiskPercentage(domain);
    			ctx.changeJobData(JobStatusEnum.EXECUTING, String.format("Burn-in enabled, percentage set to %d%%", burninDiskPercetnage));
  			}
  			
  			int hwValidationPercetnage = 0;
  			Boolean hwValidationEnabledForRack=false;
  			try{
  				hwValidationEnabledForRack = (Boolean) domain.getDomainConfig().getValue(DomainConfigConstants.HWVALIDATION_ENABLED_REGISTERASSET);
  			}catch(Exception e){
  				hwValidationEnabledForRack = false;
  			}
  			if(hwValidationEnabledForRack==null){
  				hwValidationEnabledForRack=false;
  			}
  			if(hwValidationEnabledForRack!=null && hwValidationEnabledForRack){
  				hwValidationPercetnage = this.getHWValidationPercentage(domain);
    			ctx.changeJobData(JobStatusEnum.EXECUTING, String.format("HW-validation enabled, percentage set to %d%%", hwValidationPercetnage));
  			}
  			
  			
  			int fwUpgradePercetnage = 0;
  			Boolean fwUpgradeEnabledForRack=false;
  			try{
  				//fwUpgradeEnabledForRack = (Boolean) domain.getDomainConfig().getValue(DomainConfigConstants.FWUPGRADE_ENABLED_REGISTERASSET);
  			}catch(Exception e){
  				fwUpgradeEnabledForRack = false;
  			}
  			if(fwUpgradeEnabledForRack==null){
  				fwUpgradeEnabledForRack=false;
  			}
  			if(fwUpgradeEnabledForRack!=null && fwUpgradeEnabledForRack){
  				fwUpgradePercetnage = this.getFWUpgradePercentage(domain);
    			ctx.changeJobData(JobStatusEnum.EXECUTING, String.format("FW-upgrade enabled, percentage set to %d%%", fwUpgradePercetnage));
  			}
  			
  			final boolean moveToIronic = ctx.isIronic();
  		    if(moveToIronic){
  		    	ctx.changeJobData(JobStatusEnum.EXECUTING, "move all assets to ironic");
  		    }
  		    
  			if(tasks != null && tasks.length > 0){
      			List<Boolean> doBurn = calcBurnInStrategy(tasks.length, burninDiskPercetnage);
      			List<Boolean> doHWV = calcBurnInStrategy(tasks.length, hwValidationPercetnage);
      			List<Boolean> doFWUp = calcBurnInStrategy(tasks.length, fwUpgradePercetnage);
      			int limit = PaasContext.getIntProperty("onboarding.raj.concurrency.number", (int)Math.ceil(tasks.length*0.15));
      			try {
	      			String rr = StateServer.getInstance().getRRByRack(rackId);
	      			if(StringUtils.endsWithIgnoreCase(rr, "-ISO") || StringUtils.equalsIgnoreCase(rackId, "LVS:LVS05:01-0310:48:05") || StringUtils.equalsIgnoreCase(rackId, "LVS:LVS05:01-0310:48:06")) {
	      				limit = tasks.length+1;
	      				hwValidationEnabledForRack = false;
	      			}
  				}catch(Exception ignore) {}
      			ExecutorService executor = PaasContext.newFixedThreadPool(limit, 30000);
				List<Future<Void>> futures = new ArrayList<Future<Void>>();
				List<AtomicInteger> taskStates = new ArrayList<AtomicInteger>();
				Set<String> submittedAssets = new HashSet<String>();
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Set max concurrency number for triggering register asset job: "+limit);
				
    			for(int i = 0;i< tasks.length; i++) {
					if (ctx.getJobStatus() == JobStatusEnum.CANCEL_IN_PROGRESS) {
						cancelQueuedTasks(futures, taskStates);
						break;
					}
    				
    				final TaskStatusData task = tasks[i];
    				if(JobStatusEnum.COMPLETED == task.getExecutionStatus()
    						|| JobStatusEnum.CANCELLED == task.getExecutionStatus()
    						|| JobStatusEnum.ERROR == task.getExecutionStatus()) {
    					continue;
    				}
    				final boolean doBurnInForAsset = burnInEnabledForRack && doBurn.get(i);
    				final boolean doHWValidation = hwValidationEnabledForRack && doHWV.get(i);
    				final boolean doFWUpgrade = fwUpgradeEnabledForRack && doFWUp.get(i);
    				final String assetId = task.getId();
					if (!submittedAssets.add(assetId)) {
						task.updateStatus(JobStatusEnum.ERROR,
								String.format("Skipped duplicate register asset job for asset: %s", assetId));
						continue;
					}
    				final String owner = ctx.getJobStateData().getOwner();
					final AtomicInteger taskState = new AtomicInteger(0);
					taskStates.add(taskState);
    				futures.add(executor.submit(new Callable<Void>() {
						public Void call() throws Exception {
							if (!taskState.compareAndSet(0, 1)) {
								return null;
							}
							try {
								String jobid = null;
								try {
									JSONObject taskResult = (JSONObject) task.getResult();
									if (taskResult != null && taskResult.containsKey(JobConstants.CHILD_JOB_ID)) {
										jobid = taskResult.getString(JobConstants.CHILD_JOB_ID);
									}
								}catch(Exception ignore) {}
								if (StringUtils.isBlank(jobid)) {
									EntityResponse r = new EntityResponse("register_asset_" + assetId,
											assetId, null, null, null);
									r.setUser(owner);
									int retry = 6;
									while (retry > 0){
										try {
											boolean triggerPXE = false;
											if(StringUtils.equalsIgnoreCase(owner, "_trace-service") || StringUtils.equalsIgnoreCase(owner, "_cms_snuser")){
												//triggerPXE = true;
											}										
											JobsManager.getInstance().registerAsset(r, rackId, assetId, reservedResource, resourceCapability, null, moveToIronic, "OnProbation", doBurnInForAsset, doHWValidation, doFWUpgrade, false,triggerPXE);										
											jobid = r.getId();
											if (StringUtils.isNotBlank(jobid)){
												try {
													JSONObject taskResult = (JSONObject) task.getResult();
													if (taskResult == null) {
														taskResult = new JSONObject();
													}
													taskResult.put(JobConstants.CHILD_JOB_ID, jobid);
													task.setResult(taskResult);
												}catch(Exception ignore) {}
												break;        					
											}else{
												task.updateStatus(JobStatusEnum.EXECUTING, 
														String.format("Another register asset job is running on this asset. Need wait it to complete before kicking off this one."));
												retry--;										
												Thread.sleep(30*1000);											
											}
										}catch(Exception ignore) {}
									}
								}
								
								
								task.updateStatus(JobStatusEnum.EXECUTING, 
										String.format("Started the register asset Job id:%s, asset: %s",  
												jobid, assetId));
								if(doBurnInForAsset){
								    task.updateStatus(JobStatusEnum.EXECUTING, 
						                    String.format("The asset is arranged to take burn-in test"));
								}
								else{
								    task.updateStatus(JobStatusEnum.EXECUTING, 
						                    String.format("The asset is arranged to skip burn-in test"));
								}
								if(doHWValidation){
								    task.updateStatus(JobStatusEnum.EXECUTING, 
						                    String.format("The asset is arranged to take FAJ/hw-valiation test"));
								}
								else{
								    task.updateStatus(JobStatusEnum.EXECUTING, 
						                    String.format("The asset is arranged to skip FAJ/hw-valiation test"));
								}
								////////////
								if (Validator.isReparoJob(jobid)) {
									int c = 120;
									while(c>0) {
										c--;
										Thread.sleep(60000);
										JobStatus jobStatus = JobsManager.getInstance().details(jobid, SchedulerManager.StatusDetailLevel.ALL, 0, 0);
					                    if (jobStatus != null) {
					                    	ExecutionStatus executionStatus = jobStatus.getExecutionStatus();
					                    	if(ExecutionStatus.COMPLETED == executionStatus || ExecutionStatus.CANCELLED == executionStatus || ExecutionStatus.FAILED == executionStatus) {
					                    		task.updateStatus(JobStatusEnum.EXECUTING, 
														String.format("Register asset Job id:%s, asset: %s finished with status: %s",  
																jobid, assetId, executionStatus.toString()));
					                    		break;
					                    	}					                    
					                    }else {
					                    	task.updateStatus(JobStatusEnum.EXECUTING, 
													String.format("Register asset Job id:%s, asset: %s skipped as job query failed.",  
															jobid, assetId));
					                    	break;
					                    }					                    
									}
									if(c<=0) {
										task.updateStatus(JobStatusEnum.EXECUTING, 
												String.format("Register asset Job id:%s, asset: %s skipped as execution timeout.",  
														jobid, assetId));
									}
								}
			                    
							} catch (Exception e) {
								LOG.ERROR(this, e, "Failed to trigger/validate RegisterAsset job(s): " + assetId);
							}
							return null;
						}
					}));
    				
    			}
    			
    			executor.shutdown();
				try {
					long waitDeadline = System.nanoTime() + TimeUnit.HOURS.toNanos(10);
					while (System.nanoTime() < waitDeadline && !executor.awaitTermination(1, TimeUnit.MINUTES)) {
						if (ctx.getJobStatus() == JobStatusEnum.CANCEL_IN_PROGRESS) {
							cancelQueuedTasks(futures, taskStates);
							break;
						}
					}
					if (System.nanoTime() >= waitDeadline && !executor.isTerminated()) {
						cancelQueuedTasks(futures, taskStates);
					}
				} catch (Exception e) {
					LOG.ERROR(this, e, "trigger/validate RegisterAsset job(s) timeout");
				}
  			}
			return true;

		} catch (Exception e) {
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
			ctx.setResult(jsonResult);
			LOG.ERROR(this, e, "Failed launching RegisterAsset job(s): " + ctx.getJobId().toString());
			ctx.changeJobData(JobStatusEnum.ERROR, e, "Failed launching RegisterAsset job(s)");
			return false;
		} finally {
			rt.stop();
		}

	}

	private static void cancelQueuedTasks(List<? extends Future<?>> futures, List<AtomicInteger> taskStates) {
		for (int i = 0; i < futures.size(); i++) {
			if (taskStates.get(i).compareAndSet(0, 2)) {
				futures.get(i).cancel(false);
			}
		}
	}
	
    private List<Boolean> calcBurnInStrategy(int length, int burninDiskPercentage) {
        ArrayList<Boolean> result = new ArrayList<>(length);
        int splitPoint = length*burninDiskPercentage/100;
        for (int i =0; i< splitPoint; i++){
           result.add(true);
        }
        for (int i =splitPoint; i< length; i++){
            result.add(false);
        }
        Collections.shuffle(result);
        return result;
    }
	

}

