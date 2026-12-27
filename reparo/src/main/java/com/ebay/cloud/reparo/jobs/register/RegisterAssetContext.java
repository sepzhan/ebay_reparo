package com.ebay.cloud.reparo.jobs.register;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.domainconfig.Domain;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.tasks.AssetNetworkingTask;
import com.ebay.cloud.reparo.jobs.tasks.AssetSpcRegisterTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.CreateLomNodeTask;
import com.ebay.cloud.reparo.jobs.tasks.CreateRelationshipsTask;
import com.ebay.cloud.reparo.jobs.tasks.CreateReservedResourceTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.LoadPayloadTask;
import com.ebay.cloud.reparo.jobs.tasks.MarkMaintenanceTask;
import com.ebay.cloud.reparo.jobs.tasks.PXEResetTask;
import com.ebay.cloud.reparo.jobs.tasks.RunBurnInJobTask;
import com.ebay.cloud.reparo.jobs.tasks.RunFAJValidationJobTask;
import com.ebay.cloud.reparo.jobs.tasks.RunFWUpgradeJobTask;
import com.ebay.cloud.reparo.jobs.tasks.RunHWValidationJobTask;
import com.ebay.cloud.reparo.jobs.tasks.UpdateAssetAttrsTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateIAASJobTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidatePXEBootTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateReparoJobTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.v1.common.types.ExecutionStatus;

import net.sf.json.JSONObject;


public class RegisterAssetContext extends JobContext {
	private static final String HW_VALIDATION_PASSED = "RAJ_HW_VALIDATION_PASSED";

	public RegisterAssetContext(final ExecutionContext ctx,
			final SchedulerManager scheduler) throws Exception {
		super(ctx, scheduler, "RegisterAsset");
	}
	
	public void setCurrentStage(Stage registerAssetStage) {
		LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}", getJobId(),
            getJobStatus(), registerAssetStage));
		m_context.getJobStateData().setJobStage(registerAssetStage.code());
	}
	
	public Stage getCurrentStage() {
		Stage registerAssetStage = Stage.lookup(m_context.getJobStateData().getJobStage());
		if (registerAssetStage == null)
		    registerAssetStage = Stage.INITIAL;
		LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}", getJobId(),
            getJobStatus(), registerAssetStage));
		return registerAssetStage;
	}
	
	void setTasksStatus(JobStatusEnum status, String msg) {
	    JobStateData jobStateData = this.getJobStateData();
	    TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
	    
	    if(tasks == null)
	        return;
	    
	    for (TaskStatusData task : tasks) {
	        if(task == null)
	            continue;
	        try{
	            task.updateStatus(status,msg);
	        }catch(Exception e){
	            LOG.DEBUG(RegisterAssetContext.class, "update task status failure: task id = " + task.getId());
	        }
	    }
    }
	
	
	public boolean isDone() {
		if (JobStatusEnum.CANCEL_IN_PROGRESS.equals(getJobStatus()) && 
            (m_context.getJobStateData().getJobStage() != Stage.DONE.code()) &&
            (m_context.getJobStateData().getJobStage() != Stage.ERROR.code()) &&
            (m_context.getJobStateData().getJobStage() != Stage.CANCELLED.code())) {
			setCurrentStage(Stage.CANCEL_PENDING);
			return true;
		} else if (JobStatusEnum.ERROR.equals(getJobStatus())) {
			setCurrentStage(Stage.ERROR);
			return true;
		} else if (JobStatusEnum.CANCELLED.equals(getJobStatus())) {
			setCurrentStage(Stage.CANCELLED);
			return true;
		}
		return false;
	}
	
	private boolean isBurninDiskEnabled() {
    	JSONObject input = this.getJsonInput();
    	if(input.containsKey(JobConstants.RUN_BURNIN) && input.getBoolean(JobConstants.RUN_BURNIN)) {
    		return true;
    	}
		return false;
    }
	
	private boolean isHWValidationEnabled() {
    	JSONObject input = this.getJsonInput();
    	if(input.containsKey(JobConstants.RUN_HWVALIDATION) && input.getBoolean(JobConstants.RUN_HWVALIDATION)) {
    		return true;
    	}
		return false;
    }
	
	public boolean isPxeEnabled(){
		JSONObject input = this.getJsonInput();
    	if(input.containsKey(JobConstants.PXE_WHEN_REGISTRATION) && input.getBoolean(JobConstants.PXE_WHEN_REGISTRATION)) {
    		return true;
    	}
		return false;
	}
	private boolean isFWUpgradeEnabled() {
    	JSONObject input = this.getJsonInput();
    	if(input.containsKey(JobConstants.RUN_FWUPGRADE) && input.getBoolean(JobConstants.RUN_FWUPGRADE)) {
    		final String target = input.getString(JobConstants.TARGETS);						
			final String type = PaasContext.getProperty("reparo.fwupgrade.type", "BIOS");
    		
    		Entity skuEntity = StateServer.getInstance().skuConfigDetailOnAsset(target, type);
            if (skuEntity!=null){
	    		String configdetail = skuEntity.getAll().toString();
	    		if (configdetail!=null && (configdetail.indexOf("\"auto_upgrade\":\"true\"")>-1||configdetail.indexOf("\"auto_upgrade\":true")>-1)){
	    			return true;
	    		}
            }            
    	}
		return false;
    }

    private int getBurninDiskDuration() {
        JSONObject input = this.getJsonInput();
        Domain domain;
        if (input.containsKey(JobConstants.RESERVED_RESOURCE)) {
            domain = DomainConfigManager.getInstance().findDomainbyRR(input.getString(StateConstants.RESERVED_RESOURCE));
            Integer duration = (Integer)domain.getDomainConfig().getValue(DomainConfigConstants.BURNIN_DISK_REGISTERASSET_DURATION);
            if(duration != null) {
                return duration;
            }
        }
		//fallback to previous config if not found
    	return PaasContext.getIntProperty("job.burnin.delay", 86400);
    }
    
    private int getBurninDiskCoverage() {
        JSONObject input = this.getJsonInput();
        Domain domain;
        if (input.containsKey(JobConstants.RESERVED_RESOURCE)) {
            domain = DomainConfigManager.getInstance().findDomainbyRR(input.getString(StateConstants.RESERVED_RESOURCE));
            Integer duration = (Integer)domain.getDomainConfig().getValue(DomainConfigConstants.BURNIN_DISK_REGISTERASSET_COVERAGE);
            if(duration != null) {
                return duration;
            }
        }
        //fallback to previous config if not found
        return PaasContext.getIntProperty("job.burnin.coverage.default", 60);
    }
    
    private boolean isSpcRegistration(){
    	JSONObject input = this.getJsonInput();
    	return input.containsKey(JobConstants.REGISTER_SPC)?input.getBoolean(JobConstants.REGISTER_SPC):false;
    }
    
    
	public interface UnregisterAssetAPI extends JobStage {
		// Process the task
		void process(RegisterAssetContext rctx) throws Exception;
	}
	
	public enum Stage implements UnregisterAssetAPI {
		INITIAL(10) {
			public void process(RegisterAssetContext rctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(rctx)) {
                    if (!rctx.isDone()) {
                    	if(rctx.isPxeEnabled()){
                    		rctx.changeJobData(JobStatusEnum.EXECUTING, "asset need to boot into minios and trigger asset registraion with latest payload");
                    		rctx.setCurrentStage(Stage.PXE_BOOT);
                    	}else{
                    		rctx.setCurrentStage(Stage.LOAD_PAYLOAD);
                    	}
                        
                    }
                } else {
                    rctx.setCurrentStage(Stage.ERROR);
                }
			}
            public Entity describe() {
                return InitialTask.describe();
            }
		},
		//Stage numbers intentionally not in order 
		LOAD_PAYLOAD(20) {
		    public void process(RegisterAssetContext rctx) throws Exception {
		        LoadPayloadTask task = new LoadPayloadTask();
                if (task.execute(rctx)) {
                    if (!rctx.isDone()) {
                    	rctx.setCurrentStage(Stage.RESERVED_RESOURCES);
                    }
                } else {
                    rctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return LoadPayloadTask.describe();
            }
		},
		PXE_BOOT(21){
			@Override
			public void process(RegisterAssetContext rctx) throws Exception {
				PXEResetTask task = new PXEResetTask();
				JSONObject jsonResult = rctx.getJsonResult();                
                jsonResult.put(JobConstants.RUN_PXE, true);
                rctx.setResult(jsonResult);
                if (task.execute(rctx)) {
                    if (!rctx.isDone()) {
                        // PXE boot takes some time, pause for the minios to boot
                    	rctx.delayJob(PaasContext.getIntProperty("job.minios.delay", 600));
                    	rctx.setCurrentStage(Stage.VALIDATE_PXE_BOOT);
                    }
                } else {
                	rctx.setCurrentStage(Stage.LOAD_PAYLOAD);
                }
				
			}

			@Override
			public Entity describe() {
				return PXEResetTask.describe();
			}
			
		},
		VALIDATE_PXE_BOOT(22){
			@Override
			public void process(RegisterAssetContext rctx) throws Exception {
				ValidatePXEBootTask task = new ValidatePXEBootTask();
				JobConstants.TASKSTATUS status = task.execute(rctx);
                switch (status) {
                    case COMPLETED: 
                        if (!rctx.isDone()) {
                            final JSONObject jsonResult = rctx.getJsonResult();
                            if (jsonResult.containsKey(JobConstants.JOBID) && 
                                !StringUtils.isEmpty(jsonResult.getString(JobConstants.JOBID))) {
                            	rctx.setCurrentStage(Stage.VALIDATE_IAAS_REGISTER_JOB);                            
                            } else {
                            	rctx.setCurrentStage(Stage.LOAD_PAYLOAD);
                            }                            
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!rctx.isDone()) {
                        	rctx.setCurrentStage(Stage.LOAD_PAYLOAD);
                        }
                        break;
                    case RETRY:
                        if (!rctx.isDone()) {
                        	rctx.setCurrentStage(Stage.PXE_BOOT);
                        }
                        break;
                    case CANCELLED:
                        if (!rctx.isDone()) {
                        	rctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!rctx.isDone()) {
                        	rctx.delayJob(PaasContext.getIntProperty("job.stage.check.interval", 30));
                        	rctx.setCurrentStage(Stage.VALIDATE_PXE_BOOT);
                        }
                        break;
                    }
                }
			}

			@Override
			public Entity describe() {
				
				return ValidatePXEBootTask.describe();
			}
			
		},
		VALIDATE_IAAS_REGISTER_JOB(60) {
			@Override
			public void process(RegisterAssetContext pctx) throws Exception {
				ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(pctx);
                switch (status) {
                    case COMPLETED: 
                        if (!pctx.isDone()) {
                        	boolean doFWUpgrade = pctx.isFWUpgradeEnabled();
                        	boolean doHWValidation = pctx.isHWValidationEnabled();
                        	boolean doBurninDisk = pctx.isBurninDiskEnabled();
                        	if(doFWUpgrade) {
                        		pctx.changeJobData(JobStatusEnum.EXECUTING, "Start to run FW upgrade...");
                        		pctx.setCurrentStage(Stage.FW_UPGRADE);
                        	}else if(doHWValidation) {
                        		pctx.changeJobData(JobStatusEnum.EXECUTING, "FW upgrade skipped and Start to run FAJ/HW validation test...");
                        		pctx.setCurrentStage(Stage.HWVALIDATION_TEST);
                        	}else if(doBurninDisk) {
                        		pctx.changeJobData(JobStatusEnum.EXECUTING, "FW upgrade/HW validation skipped and Start to run burn-in test...");
                        		pctx.setCurrentStage(Stage.BURNIN_TEST);
                        	}else {
                        		pctx.changeJobData(JobStatusEnum.EXECUTING, "Skipped FW upgrade/HW validation/burn-in test...");                        
	                        	final JSONObject jsonResult = pctx.getJsonResult();
	                            if (jsonResult.containsKey(JobConstants.JOBID) && 
	                                !StringUtils.isEmpty(jsonResult.getString(JobConstants.JOBID))) {
	                            	pctx.changeJobData(JobStatusEnum.EXECUTING, "Asset registration Job "+jsonResult.getString(JobConstants.JOBID)+" completed, done the job");
	                            }
	                        	pctx.setCurrentStage(Stage.DONE);
	                        
                        	}
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!pctx.isDone()) {
                            pctx.setCurrentStage(Stage.LOAD_PAYLOAD);
                        }
                        break;
                    case CANCELLED:
                        if (!pctx.isDone()) {
                            pctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!pctx.isDone()) {
                        	pctx.delayJob(PaasContext.getIntProperty("job.stage.check.interval", 30));
                            pctx.setCurrentStage(Stage.VALIDATE_IAAS_REGISTER_JOB);
                        }
                        break;
                    }
                }
				
			}
			public Entity describe() {
                Entity e = ValidateIAASJobTask.describe();
                return e;
            }
        },
		RESERVED_RESOURCES(23) {
            public void process(RegisterAssetContext rctx) throws Exception {
                CreateReservedResourceTask task = new CreateReservedResourceTask();
                if (task.execute(rctx)) {
                    if (!rctx.isDone()) {
                    	JSONObject jsonResult = rctx.getJsonResult();
                		String jobId = jsonResult.containsKey(JobConstants.JOBID) ? jsonResult.getString(JobConstants.JOBID): "";
                		if(StringUtils.isNotBlank(jobId) && Validator.isCreateReservedResourcesJob(jobId)){
                			rctx.setCurrentStage(Stage.VALIDATE_RESERVED_RESOURCE);
                		}else{
                			rctx.setCurrentStage(Stage.CREATE_ASSET_RELATIONSHIPS);	
                		}
                    }
                } else {
                	rctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return CreateReservedResourceTask.describe();
            }
        },
        VALIDATE_RESERVED_RESOURCE(25) {
            public void process(RegisterAssetContext rctx) throws Exception {
                ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(rctx);
                switch (status) {
                    case COMPLETED:
                        if (!rctx.isDone()) {
                        	rctx.setCurrentStage(Stage.CREATE_ASSET_RELATIONSHIPS);
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!rctx.isDone()) {
                        	rctx.setCurrentStage(Stage.ERROR);
                        }
                        break;
                    case CANCELLED:
                        if (!rctx.isDone()) {
                        	rctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!rctx.isDone()) {
                        	rctx.setCurrentStage(Stage.VALIDATE_RESERVED_RESOURCE);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                return ValidateIAASJobTask.describe();
            }
        },
		CREATE_ASSET_RELATIONSHIPS(30) {
            public void process(RegisterAssetContext rctx) throws Exception {
                CreateRelationshipsTask task = new CreateRelationshipsTask();
                if (task.execute(rctx)) {
                    if (!rctx.isDone()) {
                    	boolean isUAJ = false;
                    	try {
                    		isUAJ = StringUtils.containsIgnoreCase(rctx.getJobId().getName(),"UpdateAssetJob");
                    	}catch(Exception ignore) {}
                    	
                    	if(!isUAJ) {
                    		rctx.setCurrentStage(Stage.NETWORK_INTERFACES);
                    	}else {
                    		rctx.setCurrentStage(Stage.UPD_AST_ATTRS);
                    	}
                    }
                } else {
                    rctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return CreateRelationshipsTask.describe();
            }
        },
		
		NETWORK_INTERFACES(50) {
		    public void process(RegisterAssetContext rctx) throws Exception {
				AssetNetworkingTask task = new AssetNetworkingTask();
                if (task.execute(rctx)) {
                    if (!rctx.isDone()) {                    
                    	//Adding delay for CMS updates to propagate
                    	rctx.delayJob(PaasContext.getIntProperty("cms.consistency.delay", 10)*12);  
                    	if(rctx.isSpcRegistration()){
                    		rctx.setCurrentStage(Stage.REGISTER_SPC);
                    	}else{
                    		rctx.setCurrentStage(Stage.CREATE_LOM);
                    	}                      	
                    }
                } else {
                	JSONObject jsonResult = rctx.getJsonResult();
                	if(jsonResult.containsKey(JobConstants.NO_PORT) && jsonResult.getBoolean(JobConstants.NO_PORT)){
                		rctx.setCurrentStage(Stage.PXE_BOOT);
                	}else {
                		rctx.setCurrentStage(Stage.ERROR);
                	}
                }
            }
            public Entity describe() {
				return AssetNetworkingTask.describe();
            }
		},
		REGISTER_SPC(55){

			@Override
			public void process(RegisterAssetContext rctx) throws Exception {
				AssetSpcRegisterTask task = new AssetSpcRegisterTask();
				task.execute(rctx);
				if (!rctx.isDone()) {
                	//Adding delay for CMS updates to propagate
                	rctx.delayJob(PaasContext.getIntProperty("cms.consistency.delay", 10)*12);
                    rctx.setCurrentStage(Stage.CREATE_LOM);
                }else{
                	rctx.setCurrentStage(Stage.ERROR);
                }
			}

			@Override
			public Entity describe() {
				return AssetSpcRegisterTask.describe();
			}
			
		},
		CREATE_LOM(70) {
		    public void process(RegisterAssetContext rctx) throws Exception {
		        CreateLomNodeTask task = new CreateLomNodeTask();
                if (task.execute(rctx)) {
                    if (!rctx.isDone()) {
                    	rctx.setCurrentStage(Stage.UPD_AST_ATTRS);
                    }
                } else {
                    rctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return CreateLomNodeTask.describe();
            }
		},
		/*UPDATE_DNS(75) {
            public void process(RegisterAssetContext nlctx) throws Exception {
            	UpdateDNSTask task = new UpdateDNSTask();
                if (task.execute(nlctx)) {
                    if (!nlctx.isDone()) {
                         nlctx.setCurrentStage(Stage.UPD_AST_ATTRS);
                    }
                } else {
                    nlctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return UpdateDNSTask.describe();

            }
        },*/
		UPD_AST_ATTRS(71) {
		    public void process(RegisterAssetContext rctx) throws Exception {
		        UpdateAssetAttrsTask task = new UpdateAssetAttrsTask();
                if (task.execute(rctx)) {
                    if (!rctx.isDone()) {
                    	boolean doFWUpgrade = rctx.isFWUpgradeEnabled();
                    	boolean doHWValidation = rctx.isHWValidationEnabled();
                    	boolean doBurninDisk = rctx.isBurninDiskEnabled();
                    	if(doFWUpgrade) {
                    		rctx.changeJobData(JobStatusEnum.EXECUTING, "Start to run FW upgrade...");
                    		rctx.setCurrentStage(Stage.FW_UPGRADE);
                    	}else if(doHWValidation) {
                    		rctx.changeJobData(JobStatusEnum.EXECUTING, "FW upgrade skipped and Start to run FAJ/HW validation test...");
                    		rctx.setCurrentStage(Stage.HWVALIDATION_TEST);
                    	}else if(doBurninDisk) {
                    		rctx.changeJobData(JobStatusEnum.EXECUTING, "FW upgrade/HW validation skipped and Start to run burn-in test...");
                    		rctx.setCurrentStage(Stage.BURNIN_TEST);
                    	}else {
                    		rctx.changeJobData(JobStatusEnum.EXECUTING, "Skipped FW upgrade/HW validation/burn-in test...");
                    		rctx.setCurrentStage(Stage.DONE);
                    	}
                    }
                } else {
                    rctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return UpdateAssetAttrsTask.describe();
            } 
		},
		
		
		
		FW_UPGRADE(72) {
            public void process(RegisterAssetContext hctx) throws Exception {            	 
        		RunFWUpgradeJobTask task = new RunFWUpgradeJobTask();
                if (task.execute(hctx)) {
                    if (!hctx.isDone()) {
                    	hctx.delayJob(PaasContext.getIntProperty("job.fwupgrade.delay", 60));
                        hctx.setCurrentStage(Stage.VALIDATE_FW_UPGRADE);
                    }
                } else {
                    hctx.setCurrentStage(Stage.ERROR);
                }                
            }
            public Entity describe() {
                Entity e = RunFWUpgradeJobTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.fwupgrade.delay", 60));
                return e;
            }
	    },
	    
	    
	    VALIDATE_FW_UPGRADE(73) {
	        public void process(RegisterAssetContext hctx) throws Exception {
	        	ValidateReparoJobTask task = new ValidateReparoJobTask();
	        	ExecutionStatus jobStatus = task.execute(hctx);
	        	JSONObject jsonResult = hctx.getJsonResult();
	            switch(jobStatus) {
	            case COMPLETED: 
	                if (!hctx.isDone()) {	                	
                		String jobid = jsonResult.getString(JobConstants.CHILD_JOB_ID);
                		hctx.changeJobData(JobStatusEnum.EXECUTING, "FW upgrade succeeded: " + jobid);
                		hctx.setResult(jsonResult);
                		
                		boolean doBurninDisk = hctx.isBurninDiskEnabled();
                		boolean doHWValidation = hctx.isHWValidationEnabled();
                    	if(doHWValidation) {
                    		hctx.changeJobData(JobStatusEnum.EXECUTING, "Start to run FAJ/HW validation test...");
                    		hctx.setCurrentStage(Stage.HWVALIDATION_TEST);
                    	}else if(doBurninDisk) {
                    		hctx.changeJobData(JobStatusEnum.EXECUTING, "Skipped hw validation and start to run burn-in test...");
                    		hctx.setCurrentStage(Stage.BURNIN_TEST);
                    	}else {
                    		hctx.changeJobData(JobStatusEnum.EXECUTING, "Skipped burn-in test and hw validation test...");
                    		hctx.setCurrentStage(Stage.DONE);
                    	}                		
                			                
	                }
	                
	                break;
	            case FAILED:
	            case UNKNOWN:
	            case WARNING:
	            	if (!hctx.isDone()) {	            		
	            		hctx.changeJobData(JobStatusEnum.EXECUTING, "FW upgrade job failed.");
	            		boolean doBurninDisk = hctx.isBurninDiskEnabled();
                		boolean doHWValidation = hctx.isHWValidationEnabled();
                    	if(doHWValidation) {
                    		hctx.changeJobData(JobStatusEnum.EXECUTING, "Start to run FAJ/HW validation test...");
                    		hctx.setCurrentStage(Stage.HWVALIDATION_TEST);
                    	}else if(doBurninDisk) {
                    		hctx.changeJobData(JobStatusEnum.EXECUTING, "Skipped hw validation and start to run burn-in test...");
                    		hctx.setCurrentStage(Stage.BURNIN_TEST);
                    	}else {
                    		hctx.changeJobData(JobStatusEnum.EXECUTING, "Skipped burn-in test and hw validation test...");
                    		hctx.setCurrentStage(Stage.DONE);
                    	} 
	            	}
	                break;
	            case CANCELLED:  
	                if (!hctx.isDone()) {	                	
	                    hctx.setCurrentStage(Stage.CANCELLED);
	                }
	                break;
	            default: 
	                if (!hctx.isDone()) {
	                	int inteval = PaasContext.getIntProperty("job.fwupgrade.delay", 60);
	                	hctx.changeJobData(JobStatusEnum.EXECUTING, 
	                			"FW upgrade in progress. wait to check: " + Integer.toString(inteval) + " secs.");
	                	hctx.delayJob(inteval);
	                	hctx.setCurrentStage(Stage.VALIDATE_FW_UPGRADE);
	                }
	                break;
	            }
	            
	        }
	        public Entity describe() {
	            Entity e = ValidateReparoJobTask.describe();
	            return e;
	        }
	    },
	    
	    
		
		HWVALIDATION_TEST(81) {
            public void process(RegisterAssetContext hctx) throws Exception {            	 
            	//RunHWValidationJobTask task = new RunHWValidationJobTask();
            	RunFAJValidationJobTask task = new RunFAJValidationJobTask();
            	boolean runHW = true;
                try {
                    JSONObject jsonResult = hctx.getJsonResult();
                    runHW = hctx.isHWValidationEnabled();
                    jsonResult.put(JobConstants.RUN_HWVALIDATION, runHW);
                    hctx.setResult(jsonResult);
                } catch (Exception e) {
                    LOG.ERROR(this, "Fail to get HWVALIDATION status");
                }
                if(!runHW) {
                	hctx.changeJobData(JobStatusEnum.EXECUTING, "domain not configured to run hw diagnostic check, skip");
                	boolean doBurninDisk = hctx.isBurninDiskEnabled();
                	if(doBurninDisk) {
                		hctx.changeJobData(JobStatusEnum.EXECUTING, "Start to run burn-in test...");
                		hctx.setCurrentStage(Stage.BURNIN_TEST);
                	}else {
                		hctx.changeJobData(JobStatusEnum.EXECUTING, "Skipped burn-in test...");
                		hctx.setCurrentStage(Stage.DONE);
                	}    
                }else {
	                if (task.execute(hctx, true, false, "false")) {
	                    if (!hctx.isDone()) {
	                    	hctx.delayJob(PaasContext.getIntProperty("job.hwvalidation.delay", 60));
	                        hctx.setCurrentStage(Stage.VALIDATE_HWVALIDATION_TEST);
	                    }
	                } else {
	                    hctx.setCurrentStage(Stage.ERROR);
	                }      
                }
            }
            public Entity describe() {
                Entity e = RunHWValidationJobTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.hwvalidation.delay", 60));
                return e;
            }
	    },
	    
	    
	    VALIDATE_HWVALIDATION_TEST(82) {
	        public void process(RegisterAssetContext hctx) throws Exception {
	        	ValidateReparoJobTask task = new ValidateReparoJobTask();
	        	ExecutionStatus jobStatus = task.execute(hctx);
	        	JSONObject jsonResult = hctx.getJsonResult();
	            switch(jobStatus) {
	            case COMPLETED: 
	                if (!hctx.isDone()) {	                	
                		String jobid = jsonResult.getString(JobConstants.CHILD_JOB_ID);
						jsonResult.put(HW_VALIDATION_PASSED, true);
                		hctx.changeJobData(JobStatusEnum.EXECUTING, "FAJ/HW validation test succeeded: " + jobid);
                		hctx.setResult(jsonResult);                		
                		boolean doBurninDisk = hctx.isBurninDiskEnabled();
                    	if(doBurninDisk) {
                    		hctx.changeJobData(JobStatusEnum.EXECUTING, "Start to run burn-in test...");
                    		hctx.setCurrentStage(Stage.BURNIN_TEST);
                    	}else {
                    		hctx.changeJobData(JobStatusEnum.EXECUTING, "Skipped burn-in test...");
                    		hctx.setCurrentStage(Stage.DONE);
                    	}                		
                			                
	                }
	                
	                break;
	            case FAILED:
	            case UNKNOWN:
	            case WARNING:
	            	if (!hctx.isDone()) {
	            		String reason = "";
	            		if(jsonResult.containsKey(JobConstants.CHILD_JOB_JSON_RESULT)){
	            			String jobResult = jsonResult.getString(JobConstants.CHILD_JOB_JSON_RESULT);
	            			JSONObject json = JSONObject.fromObject(jobResult);
	            			if(json.containsKey(JobConstants.REASON)){
	            				reason = json.getString(JobConstants.REASON);
	            			}
	                	}
	            		jsonResult.put(JobConstants.HEALTH, reason);
	            		jsonResult.put(JobConstants.REASON, "FAJ/HW validation test job failed. " + reason);
            			hctx.setResult(jsonResult);            			
	            		hctx.changeJobData(JobStatusEnum.EXECUTING, "FAJ/HW validation test job failed. " + reason);
	                	hctx.setCurrentStage(Stage.ERROR_MOVE_TO_MAINTENANCE);
	            	}
	                break;
	            case CANCELLED: //Cancel this job if hwvalidation job is cancelled. 
	                if (!hctx.isDone()) {	                	
	                    hctx.setCurrentStage(Stage.CANCELLED);
	                }
	                break;
	            default: 
	                if (!hctx.isDone()) {
	                	int inteval = PaasContext.getIntProperty("job.hwvalidation.delay", 60);
	                	hctx.changeJobData(JobStatusEnum.EXECUTING, 
	                			"FAJ/HW validation test in progress. wait to check: " + Integer.toString(inteval) + " secs.");
	                	hctx.delayJob(inteval);
	                	hctx.setCurrentStage(Stage.VALIDATE_HWVALIDATION_TEST);
	                }
	                break;
	            }
	            
	        }
	        public Entity describe() {
	            Entity e = ValidateReparoJobTask.describe();
	            return e;
	        }
	    },
	    
	    
		BURNIN_TEST(83) {
            public void process(RegisterAssetContext rctx) throws Exception {
                int duration = rctx.getBurninDiskDuration();
                int coverage = rctx.getBurninDiskCoverage();
                rctx.setInResult(JobConstants.DURATION, duration);
                rctx.setInResult(JobConstants.COVERAGE, coverage);

                RunBurnInJobTask task = new RunBurnInJobTask();
            	
            	rctx.setTasksStatus(JobStatusEnum.EXECUTING, "Start Burn-in Job");
            	
                if (task.execute(rctx)) {
                    if (!rctx.isDone()) {
                    	rctx.delayJob(30);// a 30 sec short delay for job scheduling
                        rctx.setCurrentStage(Stage.VALIDATE_BURNIN_TEST);
                    }
                } else {
                    rctx.setCurrentStage(Stage.ERROR);
                }
            }
            
            public Entity describe() {
                Entity e = RunBurnInJobTask.describe();
                return e;
            }
        },
        VALIDATE_BURNIN_TEST(84) {
            public void process(RegisterAssetContext rctx) throws Exception {
            	ValidateReparoJobTask task = new ValidateReparoJobTask();
            	ExecutionStatus jobStatus = task.execute(rctx);
                switch(jobStatus) {
                case COMPLETED: 
                    if (!rctx.isDone()) {
                    	JSONObject jsonResult = rctx.getJsonResult();
                    	if(!jsonResult.containsKey(JobConstants.CHILD_JOB_JSON_RESULT)){
                    		rctx.changeJobData(JobStatusEnum.EXECUTING, "Burn-in test has no result. Check your config.");
                    		rctx.setCurrentStage(Stage.ERROR_MOVE_TO_MAINTENANCE);
                    		return;
                    	}
                    	
                    	String jobResult = jsonResult.getString(JobConstants.CHILD_JOB_JSON_RESULT);
                    	
                    	try{
    	                	JSONObject json = JSONObject.fromObject(jobResult);
    	                	if(json.containsKey(JobConstants.BURNIN_PASS) &&
    	                			json.getBoolean(JobConstants.BURNIN_PASS)){
    	                		String jobid = jsonResult.getString(JobConstants.CHILD_JOB_ID);
    	                		rctx.changeJobData(JobStatusEnum.EXECUTING, "Burn-in test succeeded: job " + jobid);
    	                		rctx.setTasksStatus(JobStatusEnum.EXECUTING,"Burn-in test succeeded: job " + jobid);
    	                		rctx.setCurrentStage(Stage.DONE);
    	                	}else{
    	                		String jobid = jsonResult.getString(JobConstants.CHILD_JOB_ID);
    	                		String result = null;
    	                		if(json.containsKey(JobConstants.BURNIN_RESULT)){
    	                		    result = json.getString(JobConstants.BURNIN_RESULT);
    	                			jsonResult.put(JobConstants.HEALTH, result);
    	                			rctx.setResult(jsonResult);
    	                		}
    	                		rctx.changeJobData(JobStatusEnum.EXECUTING, "Burn-in test failed: job " + jobid);
    	                		rctx.setTasksStatus(JobStatusEnum.EXECUTING,"Burn-in test failed: job " + jobid);
    	                		rctx.setCurrentStage(Stage.ERROR_MOVE_TO_MAINTENANCE);
    	                	}
                    	}catch (Exception e) {
                    		LOG.DEBUG(this, e,"Encountered error in parsing burnin job result");
                    		rctx.setCurrentStage(Stage.ERROR_MOVE_TO_MAINTENANCE);
    					}
                    }
                    
                    break;
                case FAILED:
                case UNKNOWN:
                case WARNING:
                	if (!rctx.isDone()) {
                    	JSONObject jsonResult = rctx.getJsonResult();
                    	String jobid = jsonResult.getString(JobConstants.CHILD_JOB_ID);
                		rctx.changeJobData(JobStatusEnum.EXECUTING, "Burn-in test job failed: job " + jobid);
                		rctx.setCurrentStage(Stage.ERROR_MOVE_TO_MAINTENANCE);
                	}
                    break;
                case CANCELLED: //Cancel this job if burnin job is cancelled. 
                    if (!rctx.isDone()) {
                        rctx.setCurrentStage(Stage.CANCELLED);
                    }
                    break;
                default: 
                    if (!rctx.isDone()) {
                    	int inteval = rctx.getBurninDiskDuration()/10;
                    	rctx.changeJobData(JobStatusEnum.EXECUTING, 
                    			"Burn-in test in progress. wait to check: " + Integer.toString(inteval) + " secs.");
                    	rctx.delayJob(inteval);
                    	rctx.setCurrentStage(Stage.VALIDATE_BURNIN_TEST);
                    }
                    break;
                }
                
            }
            public Entity describe() {
                Entity e = ValidateReparoJobTask.describe();
                return e;
            }
        },
		ERROR_MOVE_TO_MAINTENANCE(87) {
            public void process(RegisterAssetContext hctx) throws Exception {
                MarkMaintenanceTask task = new MarkMaintenanceTask();
                task.execute(hctx, true);
                hctx.setCurrentStage(Stage.ERROR);
            }
            public Entity describe() {
                return MarkMaintenanceTask.describe();
            }
        },
		CANCEL_PENDING(90) {
			public void process(RegisterAssetContext rctx) throws Exception {
				CancelPendingTask task = new CancelPendingTask();
				JobConstants.TASKSTATUS status = task.execute(rctx);
				switch (status) {
				case CANCELLED:
					rctx.setCurrentStage(Stage.CANCELLED);
					break;
				case ERROR:
				case TIMEOUT:
					rctx.setCurrentStage(Stage.ERROR);
					break;
				case COMPLETED:
					// Cancel came too late, job completed
					rctx.setCurrentStage(Stage.DONE);
				default:
					if (!rctx.isDone()) {
						rctx.setCurrentStage(Stage.CANCEL_PENDING);
					}
					break;
				}
			}
            public Entity describe() {
                return null;
            }
		},
		DONE(100) {
			public void process(RegisterAssetContext rctx) throws Exception {
				//NSE-9015 - Move "update capacityState" logic from rack-Bootstrap Job to individual asset-RAJ
				try {
					if (rctx.getJobStatus() != JobStatusEnum.ERROR) {
						JSONObject jsonInput = rctx.getJsonInput();
						if(jsonInput.containsKey(JobConstants.TARGET_HEALTH_STATUS)) {
			            	String targetHealthStatus = jsonInput.getString(JobConstants.TARGET_HEALTH_STATUS);
			            	if("OnProbation".equalsIgnoreCase(targetHealthStatus)) {
				            	String assetId = jsonInput.getString(JobConstants.TARGETS);						                
			            		String requester = StringUtils.isNotBlank(rctx.getJobStateData().getOwner())
			            				? rctx.getJobStateData().getOwner() : "RegisterAssetContext";
								requester = JobUtil.getRequesterWithJobSource(requester, rctx);
								JSONObject jsonResult = rctx.getJsonResult();
								String capacitySubstate = jsonResult.containsKey(HW_VALIDATION_PASSED)
										&& jsonResult.getBoolean(HW_VALIDATION_PASSED) ? "Healthy" : "";
				                try {         	                	
				                    boolean skip = false;
				                    Entity reservedResourceEn = StateServer.getInstance().reservedResourceOnAsset(assetId, SOURCE.CMS);
				            	    if (reservedResourceEn != null) {
				            	    	String reservedResource = reservedResourceEn.get("resourceId");
				            	    	if(StringUtils.equalsIgnoreCase("RR-ControlPlane",reservedResource) || StringUtils.equalsIgnoreCase("RR-Hadoop",reservedResource) || StringUtils.equalsIgnoreCase("RR-Cassini",reservedResource) || StringUtils.containsIgnoreCase(reservedResource, "-ISO")) {
				                			skip = true;
											String updateReason = "requester: " + requester + "; reason: Set Allocated for OnProbation RR skip poweroff";
											SnowClient.getService().updateWCState(assetId, "Allocated", capacitySubstate, updateReason);
				                			rctx.changeJobData(JobStatusEnum.EXECUTING,
				                                    "CapacityState updated to 'Allocated' and skip power off the asset for " + reservedResource);
				                		}
				            	    }	
				            	    if(!skip) {
				            	    	String poweroffresponse = "Failed";
				            	    	boolean poweredOff = false;
				            	    	EntityResult aresult = StateServer.getInstance().lomOnAsset(assetId, StateServer.SOURCE.DEFAULT);
							            if (aresult != null && aresult.getResult() != null) {
							                Entity lom = aresult.getSingle();
							                if (lom != null) {
							                    String lomip = lom.getName();
							                    if(StringUtils.isNotBlank(lomip)) {
							                    	poweroffresponse = BMC.exeCommonIPMICommand(lomip, "power off", 10, 2);
							                    	if(StringUtils.containsIgnoreCase(poweroffresponse, "off")) {
							                    		poweredOff = true;
														String updateReason = "requester: " + requester + "; reason: Set ColdCache after successful poweroff for OnProbation asset";
														SnowClient.getService().updateWCState(assetId, "ColdCache", capacitySubstate, updateReason);
							                    	}				                    					                    	
							                    }else {
							                    	LOG.INFO(this, "no lomip found to power off asset "+assetId);
							                    }
							                }else {
							                	LOG.INFO(this, "no lomip found to power off asset "+assetId);
							                }
							            }else {
							            	LOG.INFO(this, "no lomip found to power off asset "+assetId);
							            }
							            rctx.changeJobData(JobStatusEnum.EXECUTING, "Power the asset off - "+poweroffresponse);
							            if(!poweredOff) {
							            	try {
												String updateReason = "requester: " + requester + "; reason: Revert to WarmCache when poweroff fails for OnProbation asset";
												SnowClient.getService().updateWCState(assetId, "WarmCache", capacitySubstate, updateReason);
							                }catch(Exception ignore) {}
							            	rctx.changeJobData(JobStatusEnum.EXECUTING,
				                                    "CapacityState updated to 'WarmCache'");
							            }else {
							            	rctx.changeJobData(JobStatusEnum.EXECUTING,
				                                    "CapacityState updated to 'ColdCache'");
							            }
				            	    }
				                }catch(Exception e) {
				                	rctx.changeJobData(JobStatusEnum.EXECUTING,
		                                    "CapacityState update failed with "+e.getMessage());
				                }
				            }
			            }
			            
					}
				}catch(Exception ignore) {}
				DoneTask task = new DoneTask();
				task.execute(rctx);
				rctx.setTasksStatus(JobStatusEnum.COMPLETED,"Done with tasks");
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(rctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.bootstrap,
                    MessagingManager.TYPE.ASSET, rctx.getTarget(),
                    rctx.describe(true, null),
                    rctx.getJobStateData().getOwner());
			}
            public Entity describe() {
                return DoneTask.describe();
            }
		},
		ERROR(110) {
			public void process(RegisterAssetContext rctx) throws Exception {				
				ErrorTask task = new ErrorTask();
				task.execute(rctx);
				rctx.setTasksStatus(JobStatusEnum.ERROR,"Error with tasks");
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(rctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.bootstrap,
                    MessagingManager.TYPE.ASSET, rctx.getTarget(),
                    rctx.describe(false, null),
                    rctx.getJobStateData().getOwner());
                try {
                	JSONObject jsonInput = rctx.getJsonInput();
                	JSONObject jsonResult = rctx.getJsonResult();
                	final String assetid = jsonInput.getString(JobConstants.TARGETS);                
                	if (Validator.isAsset(assetid)) {
                		String healthState = StateServer.getInstance().getAssetHealthState(assetid);
	        			if(StringUtils.equalsIgnoreCase(StateServerUtil.HEALTHSTATUS.Healthy.name(),healthState)){
	        				String rackid = "";
	        		        if(jsonInput.containsKey(JobConstants.PARENT)) {
	        		            rackid = jsonInput.getString(JobConstants.PARENT);
	        		        } else if(jsonResult.containsKey(JobConstants.PARENT)){
	        		            rackid = jsonResult.getString(JobConstants.PARENT);
	        		        }
	        				List<Entity> entities = SnowClient.getService().queryActiveOnboardTicketsByLocation(Validator.getRackLocation(rackid));
	                    	if(entities!=null && entities.size()>0){
	                			String number = entities.get(0).get("number");
	                			String newStatus = StateServerUtil.HEALTHSTATUS.OnProbation.toString();
	                			StateUpdate.setHealthstatus(assetid, newStatus,
	                                    rctx.getJobStateData().getOwner(), newStatus + " RAJ auto flip");
		            			rctx.changeJobData(JobStatusEnum.EXECUTING, "the rack " +rackid+ " has an active onboard ticket " +number+ ". Flip health status to onprobation as RAJ failed");
		            			
		            			//dual write for sddz cms - update healthstatus
		                        try {
		                        	boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE) && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
		                        	if(needDualWrite) {
		                        		StateUpdate.sddzSetHealthstatus(assetid, newStatus, rctx.getJobStateData().getOwner(), newStatus + " RAJ auto flip");
		                        		rctx.changeJobData(JobStatusEnum.EXECUTING, 
			                                    "sddz setting the asset healthstatus to "+newStatus);
		                        	}		                        	
		                        }catch(Exception e) {
		                        	String errMsg = "sddz Exception occured while setting health status to " + newStatus;
		                        	rctx.changeJobData(JobStatusEnum.EXECUTING, errMsg);
		                            LOG.ERROR(this, errMsg+ " "+ e.getMessage());
		                        }
	                    	}else {	                    		
                            	IndexManager indexManager = IndexManager.getInstance();
    							EntityResult tresult = indexManager.tickets(indexManager.getMaster(), assetid, true);
    							if (tresult != null && tresult.getTotalNum() > 0) {
    								for (Entity ticket : tresult.getResult()) {
    									if (BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TYPE)) || BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE)) || BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE)) || BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TYPE))) {
    										String number = ticket.get(StateConstants.ID);    								
    										String ns = null;
    										try {
    											ns = StateServer.getInstance().getNodeServer(assetid, StateServer.SOURCE.DEFAULT);
    										} catch (Exception e) {}
    										if(StringUtils.isBlank(ns)) {
	    										String newStatus = StateServerUtil.HEALTHSTATUS.Maintenance.toString();
	    			                			StateUpdate.setHealthstatus(assetid, newStatus,
	    			                                    rctx.getJobStateData().getOwner(), newStatus + " RAJ auto flip");
	    				            			rctx.changeJobData(JobStatusEnum.EXECUTING, assetid+" is warmcache and already has a breakfix ticket opening " +number+ ". Flip health status to maintenance as RAJ failed");
	    				            			
	    				            			//dual write for sddz cms - update healthstatus
	    				                        try {
	    				                        	boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE) && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
	    				                        	if(needDualWrite) {
	    				                        		StateUpdate.sddzSetHealthstatus(assetid, newStatus, rctx.getJobStateData().getOwner(), newStatus + " RAJ auto flip");
	    				                        		rctx.changeJobData(JobStatusEnum.EXECUTING, 
		    				                                    "sddz setting the asset healthstatus to "+newStatus);
	    				                        	}	    				                        	
	    				                        }catch(Exception e) {
	    				                        	String errMsg = "sddz Exception occured while setting health status to " + newStatus;
	    				                        	rctx.changeJobData(JobStatusEnum.EXECUTING, errMsg);
	    				                            LOG.ERROR(this, errMsg+ " "+ e.getMessage());
	    				                        }
    										}
    									}
    								}
    							}
	                    	}
	        			}
                	}
                }catch(Exception ignore) {}
			}
            public Entity describe() {
                return null;
            }
		},
		CANCELLED(120) {
			public void process(RegisterAssetContext rctx) throws Exception {
				CancelTask task = new CancelTask();
				task.execute(rctx);
				rctx.setTasksStatus(JobStatusEnum.CANCELLED,"Cancelled with tasks");
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(rctx);
			}
            public Entity describe() {
                return null;
            }
		};

		private final int m_code;

		public int code() {
			return m_code;
		}

		private Stage(final int code) {
			this.m_code = code;
		}

		static Map<Integer, Stage> m_slookup = new HashMap<Integer, Stage>();
		static {
			for (Stage state : EnumSet.allOf(Stage.class)) {
				m_slookup.put(state.code(), state);
			}
		}

		public static Stage lookup(final int code) {
			return m_slookup.get(code);
		}

		public static int lookup(final Stage stage) {
			for (Stage state : EnumSet.allOf(Stage.class)) {
				if (state == stage) {
					return state.code();
				}
			}
			return 0;
		}
	}
}
