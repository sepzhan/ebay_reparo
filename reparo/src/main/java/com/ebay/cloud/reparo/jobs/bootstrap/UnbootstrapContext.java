package com.ebay.cloud.reparo.jobs.bootstrap;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;

import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DeleteAssetServerTask;
import com.ebay.cloud.reparo.jobs.tasks.DeleteReservedResourceGroupTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.FireCloudInfraTikcetTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.RackPXEBootTask;
import com.ebay.cloud.reparo.jobs.tasks.RackScrubTask;
import com.ebay.cloud.reparo.jobs.tasks.UnbootstrapInitTask;
import com.ebay.cloud.reparo.jobs.tasks.UnbootstrapRackTask;
import com.ebay.cloud.reparo.jobs.tasks.UnbootstrapRelnTask;
import com.ebay.cloud.reparo.jobs.tasks.UnregisterAssetsTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateDeleteReservedResourceTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateGroupIAASTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;

public class UnbootstrapContext extends JobContext {
	public UnbootstrapContext(final ExecutionContext ctx,
			final SchedulerManager scheduler) throws Exception {
		super(ctx, scheduler, "UnbootstrapRack");
	}
	
	public void setCurrentStage(Stage unbootstrapRackStage) {
		LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}", getJobId(),
            getJobStatus(), unbootstrapRackStage));
		m_context.getJobStateData().setJobStage(unbootstrapRackStage.code());
	}
	
	public Stage getCurrentStage() {
		Stage unbootstrapRackStage = Stage.lookup(m_context.getJobStateData().getJobStage());
		if (unbootstrapRackStage == null)
			unbootstrapRackStage = Stage.INITIAL;
		LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}", getJobId(),
            getJobStatus(), unbootstrapRackStage));
		return unbootstrapRackStage;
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
	
	public interface UnbootstrapAPI extends JobStage {
		// Process the task
		void process(UnbootstrapContext uctx) throws Exception;
	}
	
	public enum Stage implements UnbootstrapAPI {
		INITIAL(10) {
			public void process(UnbootstrapContext uctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(uctx)) {
                    if (!uctx.isDone()) {
                        uctx.setCurrentStage(Stage.UNBOOTSTRAP_INIT);
                    }
                } else {
                    uctx.setCurrentStage(Stage.ERROR);
                }
			}
            public Entity describe() {
                return InitialTask.describe();
            }
		},

		UNBOOTSTRAP_INIT(20) {
			public void process(UnbootstrapContext uctx) throws Exception {
                UnbootstrapInitTask task = new UnbootstrapInitTask();
                if (task.execute(uctx)) {
                    if (!uctx.isDone()) {
                        uctx.setCurrentStage(Stage.UNBOOTSTRAP_RELN);
                    }
                } else {
                    uctx.setCurrentStage(Stage.ERROR);
                }
			}
            public Entity describe() {
                return UnbootstrapInitTask.describe();
            }
		},

		UNBOOTSTRAP_RELN(30) {
			public void process(UnbootstrapContext uctx) throws Exception {
				UnbootstrapRelnTask task = new UnbootstrapRelnTask();
                if (task.execute(uctx)) {
                    if (!uctx.isDone()) {
                        if (uctx.hasScrub()) {
                            uctx.setCurrentStage(Stage.UNBOOTSTRAP_PXEBOOT);
                        } else {
                            uctx.setCurrentStage(Stage.UNREGISTER_ASSETS);
                        }
                    }
                } else {
                    uctx.setCurrentStage(Stage.ERROR);
                }
			}
            public Entity describe() {
                return UnbootstrapRelnTask.describe();
            }
		},
		
		UNBOOTSTRAP_PXEBOOT(40) {
			public void process(UnbootstrapContext uctx) throws Exception {
				RackPXEBootTask task = new RackPXEBootTask();
				if (task.execute(uctx)) {
					if (!uctx.isDone()) {
						uctx.delayJob(PaasContext.getIntProperty("job.pxe.delay", 500));
						uctx.setCurrentStage(Stage.UNBOOTSTRAP_SCRUB);
					} else {
						uctx.setCurrentStage(Stage.ERROR);
					}
				}
			}
			public Entity describe() {
				return RackPXEBootTask.describe();
			}
		},
		
		UNBOOTSTRAP_SCRUB(45) {
			public void process(UnbootstrapContext uctx) throws Exception {
				RackScrubTask task = new RackScrubTask();
				if (task.execute(uctx)) {
					if (!uctx.isDone()) {
						uctx.setCurrentStage(Stage.UNREGISTER_ASSETS);
					} else {
						uctx.setCurrentStage(Stage.ERROR);
					}
				}
			}
			public Entity describe() {
				return RackScrubTask.describe();
			}
		},

		UNREGISTER_ASSETS(50){
			public void process(UnbootstrapContext uctx) throws Exception {
				UnregisterAssetsTask task = new UnregisterAssetsTask();
                if (task.execute(uctx)) {
                    if (!uctx.isDone()) {
                        final JSONObject jsonInput = uctx.getJsonResult();
                        if (Validator.isRack(jsonInput.getString(JobConstants.TARGETS))) {
                            uctx.setCurrentStage(Stage.DELETE_RESERVED_RESOURCE);
                        } else {
                        	uctx.setCurrentStage(Stage.DELETE_ASSETSERVER);
                        }
                        
                    }
                } else {
                    uctx.setCurrentStage(Stage.ERROR);
                }
			}
            public Entity describe() {
                return UnregisterAssetsTask.describe();
            }
		},
		
		DELETE_RESERVED_RESOURCE(55) {
			public void process(UnbootstrapContext uctx) throws Exception {
				DeleteReservedResourceGroupTask task = new DeleteReservedResourceGroupTask();
				if (task.execute(uctx)) {
					if (!uctx.isDone()) {
						uctx.setCurrentStage(Stage.DELETE_ASSETSERVER);
					} else {
						uctx.setCurrentStage(Stage.ERROR);
					}
				}
			}
			public Entity describe() {
				return DeleteReservedResourceGroupTask.describe();
			}
		},
		
		VALIDATE_DELETE_RESERVED_RESOURCE(58) {
            public void process(UnbootstrapContext uctx) throws Exception {
            	ValidateDeleteReservedResourceTask task = new ValidateDeleteReservedResourceTask();
                JobConstants.TASKSTATUS status = task.execute(uctx);
                switch (status) {
                    case COMPLETED:
                        if (!uctx.isDone()) {
                            uctx.setCurrentStage(Stage.DELETE_ASSETSERVER);
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!uctx.isDone()) {
                            uctx.setCurrentStage(Stage.ERROR);
                        }
                        break;
                    case CANCELLED:
                        if (!uctx.isDone()) {
                            uctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!uctx.isDone()) {
                            uctx.setCurrentStage(Stage.VALIDATE_DELETE_RESERVED_RESOURCE);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                return ValidateGroupIAASTask.describe();
            }
        },
        
        DELETE_ASSETSERVER(59) {
			public void process(UnbootstrapContext uctx) throws Exception {
				DeleteAssetServerTask task = new DeleteAssetServerTask();
				if (task.execute(uctx)) {
					if (!uctx.isDone()) {
						final JSONObject jsonInput = uctx.getJsonResult();
	                    if (Validator.isRack(jsonInput.getString(JobConstants.TARGETS))) {
	                    	uctx.setCurrentStage(Stage.UNBOOTSTRAP_RACK);
	                    } else {
	                        uctx.setCurrentStage(Stage.DONE);
	                    }
					} else {
						uctx.setCurrentStage(Stage.ERROR);
					}
				}
			}
			public Entity describe() {
				return DeleteAssetServerTask.describe();
			}
		},
		
		UNBOOTSTRAP_RACK(60) {
			public void process(UnbootstrapContext uctx) throws Exception {
				UnbootstrapRackTask task = new UnbootstrapRackTask();
                if (task.execute(uctx)) {
                    if (!uctx.isDone()) {
                        uctx.setCurrentStage(Stage.DONE);
                    }
                } else {
                    uctx.setCurrentStage(Stage.ERROR);
                }
			}
            public Entity describe() {
                return UnbootstrapRackTask.describe();
            }
		},

		CANCEL_PENDING(70) {
			public void process(UnbootstrapContext uctx) throws Exception {
				CancelPendingTask task = new CancelPendingTask();
				JobConstants.TASKSTATUS status = task.execute(uctx);
				switch (status) {
				case CANCELLED:
					uctx.setCurrentStage(Stage.CANCELLED);
					break;
				case ERROR:
				case TIMEOUT:
					uctx.setCurrentStage(Stage.ERROR);
					break;
				case COMPLETED:
					// Cancel came too late, job completed
					uctx.setCurrentStage(Stage.DONE);
				default:
					if (!uctx.isDone()) {
						uctx.setCurrentStage(Stage.CANCEL_PENDING);
					}
					break;
				}
			}
            public Entity describe() {
                return null;
            }
		},
		DONE(80) {
			public void process(UnbootstrapContext uctx) throws Exception {
				DoneTask task = new DoneTask();
				task.execute(uctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(uctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.decom,
                    MessagingManager.TYPE.RACK, uctx.getTarget(),
                    uctx.describe(true, null),
                    uctx.getJobStateData().getOwner());
			}
            public Entity describe() {
                return DoneTask.describe();
            }
		},
		ERROR(90) {
			public void process(UnbootstrapContext uctx) throws Exception {
				final JSONObject jsonInput = uctx.getJsonInput();
				String comment = jsonInput.getString(JobConstants.COMMENT);
				if (!StringUtils.isBlank(comment) && comment.equalsIgnoreCase("techrefresh")) {
					FireCloudInfraTikcetTask fireticketTask = new FireCloudInfraTikcetTask();
					fireticketTask.execute(uctx);
				}
				ErrorTask task = new ErrorTask();
				task.execute(uctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(uctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.decom,
                    MessagingManager.TYPE.RACK, uctx.getTarget(),
                    uctx.describe(false, null),
                    uctx.getJobStateData().getOwner());
			}
            public Entity describe() {
                return null;
            }
		},
		CANCELLED(100) {
			public void process(UnbootstrapContext uctx) throws Exception {
				CancelTask task = new CancelTask();
				task.execute(uctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(uctx);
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
