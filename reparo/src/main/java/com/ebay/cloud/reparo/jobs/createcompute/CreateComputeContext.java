package com.ebay.cloud.reparo.jobs.createcompute;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import org.apache.commons.lang.Validate;
import org.apache.commons.lang3.StringUtils;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.tasks.BootstrapDoneTask;
import com.ebay.cloud.reparo.jobs.tasks.BootstrapTestComputeInitTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.CreateComputeTask;
import com.ebay.cloud.reparo.jobs.tasks.CreateEnvironmentTask;
import com.ebay.cloud.reparo.jobs.tasks.DeleteComputeTask;
import com.ebay.cloud.reparo.jobs.tasks.DeleteEnvironmentTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateIAASJobTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.EmailClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.PropertyExpander;


/**
 * CreateCompute Context and State Machine
 */
public class CreateComputeContext extends JobContext
{
    public CreateComputeContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "CreateCompute");
    }

    public void setCurrentStage(Stage createComputeStage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), createComputeStage));
        m_context.getJobStateData().setJobStage(createComputeStage.code());
    }

    public Stage getCurrentStage() {
        Stage createComputeStage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (createComputeStage == null)
        	createComputeStage = Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), createComputeStage));
        return createComputeStage;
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
    
    public static String getOverwrite(CreateComputeContext bctx) {
        final JSONObject jsonInput = bctx.getJsonInput();
        if(jsonInput.has(JobConstants.OVERWRITE_OWNER)) {
            return jsonInput.getString(JobConstants.OVERWRITE_OWNER);
        } else {
            return null;
        }
    }
    
    public boolean isOwnerIronic() {
        String owner = null;
        final JSONObject jsonInput = getJsonInput();
        String assetId = jsonInput.getString(JobConstants.TARGETS);
        try {
            if (jsonInput.has(JobConstants.OVERWRITE_OWNER)) {
                owner = jsonInput.getString(JobConstants.OVERWRITE_OWNER);
            } else {
                EntityResult result = StateServer.getInstance().asset(null, assetId, StateServer.SOURCE.DEFAULT);
                Entity asset = result.getSingle();
                owner = asset.get(StateConstants.OWNER);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Fail to get owner for " + assetId);
        }
        return "ironic".equalsIgnoreCase(owner);
    }

    /*
    ** createCompute State Machine
    */
    public interface CreateComputeAPI extends JobStage {
        // Process the task
        void process(CreateComputeContext xctx) throws Exception;
    }
    
    //private String owner;	

    public enum Stage implements CreateComputeAPI { //NOSONAR
    	INITIAL(100) {
			public void process(CreateComputeContext bctx) throws Exception {
				final JSONObject jsonInput = bctx.getJsonInput();
				final JSONObject jsonResult = bctx.getJsonResult();
				final String assetId = jsonInput.getString(JobConstants.TARGETS);
				String owner = null;
				Entity asset = null;
            	try{
            		
	            	EntityResult result = StateServer.getInstance().asset(null, assetId, 
	                        StateServer.SOURCE.DEFAULT);
	                asset = result.getSingle();
	                owner = asset.get(StateConstants.OWNER);
	                String rackid =  jsonInput.getString(StateConstants.RACKID);
                    String sku = asset.get(StateConstants.SKU);
                    String accountLabel = asset.get(StateConstants.ACCOUNT_LABEL);
                    String accountOdbId = asset.get(StateConstants.ACCOUNT_ODB_ID);
                    String cos = asset.get(StateConstants.CLASS_OF_SERVICE);
                    String tag = asset.get(StateConstants.TAG);

                    if (StringUtils.isNotBlank(sku) && 
                        StringUtils.isNotBlank(accountLabel) && 
                    	StringUtils.isNotBlank(accountOdbId) && 
                        StringUtils.isNotBlank(cos) &&
                    	StringUtils.isNotBlank(tag)) {
                        jsonResult.put(JobConstants.SKU, sku);
                        jsonResult.put(JobConstants.ACCOUNT_LABEL, accountLabel);
                        jsonResult.put(JobConstants.ACCOUNT_ODB_ID, accountOdbId);
                        jsonResult.put(JobConstants.CLASS_OF_SERVICE, cos);
                        jsonResult.put(JobConstants.ASSET_TAG, tag);
                    }
                    jsonResult.put(JobConstants.TEST_PROVISION_ID, assetId);
                    if(rackid!=null){
                    	jsonResult.put(JobConstants.AVAILABILITY_ZONE, StateServerUtil.extractAvailabilityZone(rackid.trim()));
                    }
                    bctx.setResult(jsonResult);
	                
	                
	                
	                
            	}catch(Exception ignore){}
            	if(asset==null){
            		bctx.changeJobData(JobStatusEnum.EXECUTING, 
                            "Asset not found: "+assetId);
            		bctx.setCurrentStage(Stage.ERROR);
            	}
				EntityResult nresult = StateServer.getInstance().nodeServerLogicalOnAsset(assetId, StateServer.SOURCE.DEFAULT);
                if (nresult != null && nresult.getTotalNum() > 0) {
                	bctx.changeJobData(JobStatusEnum.EXECUTING, 
                            "Node server existing on: "+assetId);
            		bctx.setCurrentStage(Stage.ERROR);
                }
                String overwriteOwner = getOverwrite(bctx);
                if (overwriteOwner != null) {
                    owner = overwriteOwner;
                    jsonResult.put(JobConstants.OVERWRITE_OWNER, overwriteOwner);
                    bctx.setResult(jsonResult);
                } else {
                    jsonResult.put(JobConstants.OVERWRITE_OWNER, owner);
                    bctx.setResult(jsonResult);
                }
                
                
    			if(StateConstants.MANAGEDBY_Tess.equalsIgnoreCase(owner)){    				                   
    				bctx.changeJobData(JobStatusEnum.EXECUTING, 
                            "Using Tess to test create compute on : "+assetId);
    				bctx.setCurrentStage(Stage.CREATE_TEST_COMPUTE);
                } else if("ironic".equalsIgnoreCase(owner)){
                    bctx.changeJobData(JobStatusEnum.EXECUTING, 
                            "Using ironic to test create compute on : "+assetId);
                    bctx.setCurrentStage(Stage.CREATE_TEST_COMPUTE);
                }else{
					bctx.changeJobData(JobStatusEnum.EXECUTING, 
                            "Using Stratus to test create compute on : "+assetId);
					bctx.setCurrentStage(Stage.CREATE_ENVIRONMENT);
				}
			}
			public Entity describe() {
				return BootstrapTestComputeInitTask.describe();
			}
		},	
		CREATE_ENVIRONMENT(110) {
            public void process(CreateComputeContext bctx) throws Exception {
                CreateEnvironmentTask task = new CreateEnvironmentTask();
                if (task.execute(bctx)) {
                    if (!bctx.isDone()) {
                        bctx.setCurrentStage(Stage.CREATE_TEST_COMPUTE);
                    }
                } else {
                    bctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return CreateEnvironmentTask.describe();
            }
        },
        CREATE_TEST_COMPUTE(120) {
            public void process(CreateComputeContext bctx) throws Exception {
                CreateComputeTask task = new CreateComputeTask();
                if (task.execute(bctx)) {
                    if (!bctx.isDone()) {
                        bctx.delayJob(PaasContext.getIntProperty("job.compute.delay", 300));
                        bctx.setCurrentStage(VALIDATE_CREATE_TEST_COMPUTE);
                    }
                } else {
                    final JSONObject jsonResult = bctx.getJsonResult();
                    String owner = jsonResult.containsKey(JobConstants.OVERWRITE_OWNER) ? jsonResult.getString(JobConstants.OVERWRITE_OWNER):null;
                	if(StateConstants.MANAGEDBY_Tess.equalsIgnoreCase(owner) || "ironic".equalsIgnoreCase(owner)){    
                		bctx.setCurrentStage(Stage.ERROR);
                	}else{
                		bctx.setCurrentStage(Stage.ERROR_DELETE_ENVIRONMENT);
                	}
                   
                }
            }
            public Entity describe() {
                Entity e = CreateComputeTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.compute.delay", 300));
                return e;
            }
        },
        VALIDATE_CREATE_TEST_COMPUTE(130) {
            public void process(CreateComputeContext bctx) throws Exception {
                final JSONObject jsonResult = bctx.getJsonResult();
        		ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(bctx);
                if (!bctx.isDone()) {
                    switch (status) {
                        case COMPLETED:
                            bctx.delayJob(PaasContext.getIntProperty("job.compute.delay", 300));
                            JSONObject jsonResultAfter = bctx.getJsonResult();
                            bctx.setCurrentStage(Stage.DELETE_TEST_COMPUTE);
                            jsonResultAfter.put(JobConstants.CREATE_COMPUTE_SUCCESS, true);
                            bctx.setResult(jsonResultAfter);
                            break;
                        case ERROR: case TIMEOUT: case CANCELLED:
                            String owner = jsonResult.containsKey(JobConstants.OVERWRITE_OWNER) ? jsonResult.getString(JobConstants.OVERWRITE_OWNER):null;
                        	if(StateConstants.MANAGEDBY_Tess.equalsIgnoreCase(owner)){
                        		bctx.setCurrentStage(Stage.ERROR_DELETE_TEST_COMPUTE);
                        	}else{
                        		bctx.setCurrentStage(Stage.ERROR_DELETE_ENVIRONMENT);
                        	}
                            break;
                        default:
                        	bctx.delayJob(PaasContext.getIntProperty("job.validate.compute.delay", 30));
                            bctx.setCurrentStage(Stage.VALIDATE_CREATE_TEST_COMPUTE);
                            break;
                    }
                }
            }
            public Entity describe() {
                Entity e = ValidateIAASJobTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.compute.delay", 300));
                return e;
            }
        },
        DELETE_TEST_COMPUTE(140) {
            public void process(CreateComputeContext bctx) throws Exception {
                DeleteComputeTask task = new DeleteComputeTask();
                if (task.execute(bctx)) {
                    if (!bctx.isDone()) {
                        bctx.delayJob(PaasContext.getIntProperty("job.deletecompute.delay", 120));
                        bctx.setCurrentStage(VALIDATE_DELETE_TEST_COMPUTE);
                    }
                } else {
                    final JSONObject jsonResult = bctx.getJsonResult();
                    String owner = jsonResult.containsKey(JobConstants.OVERWRITE_OWNER) ? jsonResult.getString(JobConstants.OVERWRITE_OWNER):null;
                	if(StateConstants.MANAGEDBY_Tess.equalsIgnoreCase(owner) || "ironic".equalsIgnoreCase(owner)){
                		bctx.setCurrentStage(Stage.ERROR);
                	}else{
                		bctx.setCurrentStage(Stage.ERROR_DELETE_ENVIRONMENT);
                	}
                }
            }
            public Entity describe() {
                return DeleteComputeTask.describe();
            }
        },
        ERROR_DELETE_TEST_COMPUTE(141) {
            public void process(CreateComputeContext bctx) throws Exception {
                DeleteComputeTask task = new DeleteComputeTask();
                task.execute(bctx);
                final JSONObject jsonResult = bctx.getJsonResult();
                String owner = jsonResult.containsKey(JobConstants.OVERWRITE_OWNER) ? jsonResult.getString(JobConstants.OVERWRITE_OWNER):null;
                if(StateConstants.MANAGEDBY_Tess.equalsIgnoreCase(owner) || "ironic".equalsIgnoreCase(owner)){    
                    bctx.setCurrentStage(Stage.ERROR);
                }else{
                    bctx.setCurrentStage(Stage.ERROR_DELETE_ENVIRONMENT);
                }
            }
            public Entity describe() {
                return DeleteComputeTask.describe();
            }
        },
        VALIDATE_DELETE_TEST_COMPUTE(150) {
            public void process(CreateComputeContext bctx) throws Exception {
        		ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(bctx);
                final JSONObject jsonResult = bctx.getJsonResult();
                String owner = jsonResult.containsKey(JobConstants.OVERWRITE_OWNER) ? jsonResult.getString(JobConstants.OVERWRITE_OWNER):null;
                if (!bctx.isDone()) {
                    switch (status) {
                        case COMPLETED:
                        	if(StateConstants.MANAGEDBY_Tess.equalsIgnoreCase(owner)){
                        		bctx.setCurrentStage(Stage.DONE);
                        	}else{
                        		bctx.setCurrentStage(Stage.DELETE_ENVIRONMENT);
                        	}                                
                            break;
                        case ERROR: case TIMEOUT: case CANCELLED:
                        	if(StateConstants.MANAGEDBY_Tess.equalsIgnoreCase(owner)){
                        		bctx.setCurrentStage(Stage.ERROR);
                        	}else{
                        		bctx.setCurrentStage(Stage.ERROR_DELETE_ENVIRONMENT);
                        	}                                
                            break;
                        default:
                        	bctx.delayJob(PaasContext.getIntProperty("job.validate.compute.delay", 30));
                            bctx.setCurrentStage(Stage.VALIDATE_DELETE_TEST_COMPUTE);
                            break;
                    }
                }
            }
            public Entity describe() {
                return ValidateIAASJobTask.describe();
            }
        },
        DELETE_ENVIRONMENT(160) {
            public void process(CreateComputeContext bctx) throws Exception {
                DeleteEnvironmentTask task = new DeleteEnvironmentTask();
                if (task.execute(bctx, false)) {
                    if (!bctx.isDone()) {                      
                       bctx.setCurrentStage(Stage.DONE);
                    }
                } else {
                    bctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return DeleteEnvironmentTask.describe();
            }
        },        
        ERROR_DELETE_ENVIRONMENT(170) {
            public void process(CreateComputeContext bctx) throws Exception {
                DeleteEnvironmentTask task = new DeleteEnvironmentTask();
                task.execute(bctx, true);
                bctx.setCurrentStage(Stage.ERROR);
            }
            public Entity describe() {
                return null;
            }
        },
		
		CANCEL_PENDING(180) {
			public void process(CreateComputeContext bctx) throws Exception {
				CancelPendingTask task = new CancelPendingTask();
				JobConstants.TASKSTATUS status = task.execute(bctx);
				switch (status) {
				case CANCELLED:
					bctx.setCurrentStage(Stage.CANCELLED);
					break;
				case ERROR:
				case TIMEOUT:
					bctx.setCurrentStage(Stage.ERROR);
					break;
				case COMPLETED:
					// Cancel came too late, job completed
					bctx.setCurrentStage(Stage.DONE);
				default:
					if (!bctx.isDone()) {
						bctx.setCurrentStage(Stage.CANCEL_PENDING);
					}
					break;
				}
			}
            public Entity describe() {
                return null;
            
            }
		},
		DONE(190) {
			public void process(CreateComputeContext bctx) throws Exception {
				DoneTask task = new DoneTask();
				task.execute(bctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(bctx);                
			}
            public Entity describe() {
                return DoneTask.describe();
            }
		},
		ERROR(200) {
			public void process(CreateComputeContext bctx) throws Exception {
			    final String assetId = bctx.getJsonInput().getString(JobConstants.TARGETS);
			    final JSONObject jsonResult = bctx.getJsonResult();
			    boolean pass = jsonResult.containsKey(JobConstants.CREATE_COMPUTE_SUCCESS) ? jsonResult.getBoolean(JobConstants.CREATE_COMPUTE_SUCCESS):false;
				if(pass) {
				    String title = "Warm cache audit create compute success but delete compute fail " + DateUtil.now();
			        Map<String, String> properties = new HashMap<>();
			        properties.putAll(PaasContext.getProperties());
			        properties.put("title", title);
			        properties.put("autoRemediateServers", "<table border=\"1\" cellpadding=\"0\" cellspacing=\"0\"><tr>Asset ID</th></tr><tr><td>"+assetId+"</td><td>Create compute success but delete failed</td></tr><th></table>");
			        properties.put("autoRemediateServersCount", "1");
			        EmailClient client = EmailClient.getInstance();
//			        try {
//			            if (client.sendHTML("Warm cache audit",
//			                    PropertyExpander.expandFile(
//			                            PaasContext.getHome()
//			                                    + PaasContext.getProperty("ctx.mail.notify.warmcacheautorunaudit.template"),
//			                            properties),
//			                    PaasContext.getProperty("job.WarmCacheAuditShark.email"), null, null)) {
//			                LOG.DEBUG(this, "WarmCacheAuditShark error result sent out");
//			            } else {
//			                LOG.ERROR(this, "WarmCacheAuditShark error result audit email send failure.");
//			            }
//			        } catch (Exception e) {
//			            LOG.ERROR(this, e, "WarmCacheAuditShark error Email send out failed");
//			        }
				}
			    ErrorTask task = new ErrorTask();
				task.execute(bctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(bctx);                
			}
            public Entity describe() {
                return null;
            }
		},
		CANCELLED(210) {
			public void process(CreateComputeContext bctx) throws Exception {
				CancelTask task = new CancelTask();
				task.execute(bctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(bctx);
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
