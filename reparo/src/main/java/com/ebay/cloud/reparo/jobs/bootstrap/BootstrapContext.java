package com.ebay.cloud.reparo.jobs.bootstrap;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.tasks.BootstrapDoneTask;
import com.ebay.cloud.reparo.jobs.tasks.BootstrapInitTask;
import com.ebay.cloud.reparo.jobs.tasks.BootstrapTestComputeInitTask;
import com.ebay.cloud.reparo.jobs.tasks.BootstrapValidateTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.CreateComputeTask;
import com.ebay.cloud.reparo.jobs.tasks.CreateEnvironmentTask;
import com.ebay.cloud.reparo.jobs.tasks.DeleteComputeTask;
import com.ebay.cloud.reparo.jobs.tasks.DeleteEnvironmentTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.RunRegisterAssetJobsTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateIAASJobTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateReparoJobsTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.v1.common.types.ExecutionStatus;

public class BootstrapContext extends JobContext {
	public BootstrapContext(final ExecutionContext ctx, 
			final SchedulerManager scheduler) throws Exception {
		super(ctx, scheduler, "BootstrapRack");
	}
	
	public void setCurrentStage(Stage bootstrapRackStage) {
		LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}", getJobId(),
				getJobStatus(), bootstrapRackStage));
		m_context.getJobStateData().setJobStage(bootstrapRackStage.code());
	}
	
	public Stage getCurrentStage() {
		Stage bootstrapRackStage = Stage.lookup(m_context.getJobStateData().getJobStage());
		if (bootstrapRackStage == null) 
			bootstrapRackStage = Stage.INITIAL;
		LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}", getJobId(),
				getJobStatus(), bootstrapRackStage));
		return bootstrapRackStage;
	}
	
	public boolean isDone() {
		if(JobStatusEnum.CANCEL_IN_PROGRESS.equals(getJobStatus()) && 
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
	
	public interface BootstrapAPI extends JobStage {
		//process the task
		void process(BootstrapContext bctx) throws Exception;
	}
	
	public enum Stage implements BootstrapAPI {
		INITIAL(10) {
			public void process(BootstrapContext bctx) throws Exception {
				InitialTask task = new InitialTask();
				if (task.execute(bctx)) {
					if(!bctx.isDone()) {
						bctx.setCurrentStage(Stage.BOOTSTRAP_INIT);
					} else {
						bctx.setCurrentStage(Stage.ERROR);
					}
				}else {
					bctx.setCurrentStage(Stage.ERROR);
				}
			}
			public Entity describe() {
				return InitialTask.describe();
			}
		},
		BOOTSTRAP_INIT(20) {
			public void process(BootstrapContext bctx) throws Exception {
				BootstrapInitTask task = new BootstrapInitTask();
				if(task.execute(bctx)) {
					if(PaasContext.isStaging() && bctx.getJobStateData().getOwner().equalsIgnoreCase("trace_auto_user")){
						bctx.setCurrentStage(DONE);
					} else if (!bctx.getCurrentStage().equals(Stage.BOOTSTRAP_VALIDATE)) {
						bctx.setCurrentStage(Stage.REGISTER_ASSETS);
					}
				} else {
					bctx.setCurrentStage(Stage.ERROR);
				}
			}

			@Override
			public Entity describe() {
				return BootstrapInitTask.describe();
			}
			
		},
        REGISTER_ASSETS(25) {
            public void process(BootstrapContext bctx) throws Exception {
                RunRegisterAssetJobsTask task = new RunRegisterAssetJobsTask();
                if (task.execute(bctx)) {
                	if (!bctx.isDone()) {
                    	bctx.delayJob(PaasContext.getIntProperty("job.register_asset.delay", 600) / 10);
                        bctx.setCurrentStage(Stage.VALIDATE_REGISTER_ASSETS);
                    }
                } else {
                    bctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return RunRegisterAssetJobsTask.describe();
            }
        },
        VALIDATE_REGISTER_ASSETS(30) {
            public void process(BootstrapContext bctx) throws Exception {
                ValidateReparoJobsTask task = new ValidateReparoJobsTask();
                List<ExecutionStatus> statuses = task.execute(bctx);
                if(ValidateReparoJobsTask.isFinished(statuses)) {
                	if (!bctx.isDone()) {
                		bctx.changeJobData(JobStatusEnum.EXECUTING, "Register asset jobs finished");
                        bctx.setCurrentStage(Stage.BOOTSTRAP_VALIDATE);
                    }
                }
                else {
                	if (!bctx.isDone()) {
                    	int inteval = PaasContext.getIntProperty("job.register_asset.delay", 600)/10;
                    	bctx.changeJobData(JobStatusEnum.EXECUTING, 
                    			"Register assets in progress...");
                    	bctx.delayJob(inteval);
                    	bctx.setCurrentStage(Stage.VALIDATE_REGISTER_ASSETS);
                    }
                }
            }
            public Entity describe() {
                return RunRegisterAssetJobsTask.describe();
            }
        },
		BOOTSTRAP_VALIDATE(90) {
			public void process(BootstrapContext bctx) throws Exception {
				BootstrapValidateTask task = new BootstrapValidateTask();
				if(task.execute(bctx)) {
				    if (bctx.isBypassCreateCompute()) {
				        bctx.setCurrentStage(Stage.BOOTSTRAP_DONE);				        
				    } else {
				        bctx.setCurrentStage(Stage.BOOTSTRAP_TEST_COMPUTE_INIT); 
				    }
				} else {
					bctx.setCurrentStage(Stage.ERROR);
				}
			}
			public Entity describe() {
				return BootstrapValidateTask.describe();
			}
		},
		
		BOOTSTRAP_TEST_COMPUTE_INIT(100) {
			public void process(BootstrapContext bctx) throws Exception {
				BootstrapTestComputeInitTask task = new BootstrapTestComputeInitTask();
				if(task.execute(bctx)) {
					if (bctx.getJsonResult().containsKey(JobConstants.NODE_SERVER_IP)
							|| (bctx.getJsonResult().containsKey(JobConstants.SKIP_CREATE_COMPUTE)
									&& bctx.getJsonResult().getBoolean(JobConstants.SKIP_CREATE_COMPUTE))
							|| (bctx.getJsonInput().containsKey(JobConstants.RESERVED_RESOURCE) && StringUtils.equalsIgnoreCase(bctx.getJsonInput().getString(JobConstants.RESERVED_RESOURCE),
											"RR-TessIO"))) {
						bctx.setCurrentStage(Stage.BOOTSTRAP_DONE);
					} else if(bctx.isIronic()){
						bctx.setCurrentStage(Stage.CREATE_TEST_COMPUTE);
					}else{
						bctx.setCurrentStage(Stage.CREATE_ENVIRONMENT);
					}
				} else {
					bctx.setCurrentStage(Stage.ERROR);
				}
			}
			public Entity describe() {
				return BootstrapTestComputeInitTask.describe();
			}
		},	
		CREATE_ENVIRONMENT(110) {
            public void process(BootstrapContext bctx) throws Exception {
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
            public void process(BootstrapContext bctx) throws Exception {
                CreateComputeTask task = new CreateComputeTask();
                if (task.execute(bctx)) {
                    if (!bctx.isDone()) {
                        bctx.delayJob(PaasContext.getIntProperty("job.compute.delay", 300));
                        bctx.setCurrentStage(VALIDATE_CREATE_TEST_COMPUTE);
                    }
                } else {
                	if(bctx.isIronic()){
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
            public void process(BootstrapContext bctx) throws Exception {
        		ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(bctx);
                if (!bctx.isDone()) {
                    switch (status) {
                        case COMPLETED:
                            bctx.delayJob(PaasContext.getIntProperty("job.compute.delay", 300));
                            bctx.setCurrentStage(Stage.DELETE_TEST_COMPUTE);
                            break;
                        case ERROR: case TIMEOUT:
                            bctx.setCurrentStage(Stage.ERROR_DELETE_ENVIRONMENT);
                            break;
                        case CANCELLED:
                            bctx.setCurrentStage(Stage.CANCELLED);
                            break;
                        default:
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
            public void process(BootstrapContext bctx) throws Exception {
                DeleteComputeTask task = new DeleteComputeTask();
                if (task.execute(bctx)) {
                    if (!bctx.isDone()) {
                        bctx.delayJob(PaasContext.getIntProperty("job.deletecompute.delay", 120));
                        bctx.setCurrentStage(VALIDATE_DELETE_TEST_COMPUTE);
                    }
                } else {
                	if(bctx.isIronic()){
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
            public void process(BootstrapContext bctx) throws Exception {
                DeleteComputeTask task = new DeleteComputeTask();
                task.execute(bctx);
                bctx.setCurrentStage(Stage.ERROR);
            }
            public Entity describe() {
                return DeleteComputeTask.describe();
            }
        },
        VALIDATE_DELETE_TEST_COMPUTE(150) {
            public void process(BootstrapContext bctx) throws Exception {
        		ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(bctx);
                if (!bctx.isDone()) {
                    switch (status) {
                        case COMPLETED:
                            bctx.setCurrentStage(Stage.DELETE_ENVIRONMENT);
                            break;
                        case ERROR: case TIMEOUT:
                            bctx.setCurrentStage(Stage.ERROR_DELETE_ENVIRONMENT);
                            break;
                        case CANCELLED:
                            bctx.setCurrentStage(Stage.CANCELLED);
                            break;
                        default:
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
            public void process(BootstrapContext bctx) throws Exception {
                DeleteEnvironmentTask task = new DeleteEnvironmentTask();
                if (task.execute(bctx, false)) {
                    if (!bctx.isDone()) {                      
                       bctx.setCurrentStage(BOOTSTRAP_DONE);
                    }
                } else {
                    bctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return DeleteEnvironmentTask.describe();
            }
        },
        BOOTSTRAP_DONE(165) {
            public void process(BootstrapContext bctx) throws Exception {
                BootstrapDoneTask task = new BootstrapDoneTask();
                if (task.execute(bctx)) {
                    if (!bctx.isDone()) {
                        bctx.setCurrentStage(DONE);
                    }
                } else {
                    bctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return BootstrapDoneTask.describe();
            }
        },
        ERROR_DELETE_ENVIRONMENT(170) {
            public void process(BootstrapContext bctx) throws Exception {
                DeleteEnvironmentTask task = new DeleteEnvironmentTask();
                task.execute(bctx, true);
                bctx.setCurrentStage(Stage.ERROR);
            }
            public Entity describe() {
                return null;
            }
        },
		
		CANCEL_PENDING(180) {
			public void process(BootstrapContext bctx) throws Exception {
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
			public void process(BootstrapContext bctx) throws Exception {
				DoneTask task = new DoneTask();
				task.execute(bctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(bctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.bootstrap,
                    MessagingManager.TYPE.RACK, bctx.getTarget(),
                    bctx.describe(true, null),
                    bctx.getJobStateData().getOwner());
			}
            public Entity describe() {
                return DoneTask.describe();
            }
		},
		ERROR(200) {
			public void process(BootstrapContext bctx) throws Exception {
				ErrorTask task = new ErrorTask();
				task.execute(bctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(bctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.bootstrap,
                    MessagingManager.TYPE.RACK, bctx.getTarget(),
                    bctx.describe(false, null),
                    bctx.getJobStateData().getOwner());
			}
            public Entity describe() {
                return null;
            }
		},
		CANCELLED(210) {
			public void process(BootstrapContext bctx) throws Exception {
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
