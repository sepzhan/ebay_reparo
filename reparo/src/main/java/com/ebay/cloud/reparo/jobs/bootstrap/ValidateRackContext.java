package com.ebay.cloud.reparo.jobs.bootstrap;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CheckFlaskTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.TraceUpdateTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateRackTask;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;


/**
 * Validate Rack Context and State Machine
 */
public class ValidateRackContext extends JobContext
{
	public ValidateRackContext(final ExecutionContext ctx, final SchedulerManager scheduler)
	throws Exception {
		super(ctx, scheduler, "ValidateRack");
	}

	public void setCurrentStage(Stage validateRackStage) {
		LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
				getJobId(), getJobStatus(), validateRackStage));
		m_context.getJobStateData().setJobStage(validateRackStage.code());
	}

	public Stage getCurrentStage() {
		Stage validateRackStage = Stage.lookup(m_context.getJobStateData().getJobStage());
		if (validateRackStage == null)
			validateRackStage = Stage.INITIAL;
		LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
				getJobId(), getJobStatus(), validateRackStage));
		return validateRackStage;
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

	/*
	 ** Validate Rack State Machine
	 */
	public interface ValidateRackAPI extends JobStage {
		// Process the task
		void process(ValidateRackContext vctx) throws Exception;
	}

	public enum Stage implements ValidateRackAPI { //NOSONAR
		INITIAL(10) {
			public void process(ValidateRackContext vctx) throws Exception {
				InitialTask task = new InitialTask();
				if (task.execute(vctx)) {
					if (!vctx.isDone()) {
						JSONObject jsonresult = vctx.getJsonResult();
						jsonresult.put(JobConstants.RACK_VALIDATE, true);
						vctx.setResult(jsonresult);
						//vctx.setCurrentStage(Stage.NETDB_SYNC_INIT);
						vctx.setCurrentStage(Stage.VALIDATE_RACK);
					}
				} else {
					final JSONObject jsonInput = vctx.getJsonInput();
					if (jsonInput.containsKey(JobConstants.TASK_ID) && "true".equalsIgnoreCase(PaasContext.getProperty("eo.trace.post.enabled", "false"))) {						
						vctx.setCurrentStage(POST_TO_TRACE);
					} else {
						if(jsonInput.containsKey(JobConstants.TASK_ID) && "false".equalsIgnoreCase(PaasContext.getProperty("eo.trace.post.enabled", "false"))){
							vctx.changeJobData(JobStatusEnum.EXECUTING, "Post back to Trace disabled by EO project");
						}
						vctx.setCurrentStage(Stage.ERROR);
					}
				}
			}
			public Entity describe() {
				return InitialTask.describe();
			}
		},
//		//Disabling on-demand netdb sync until networking team has a solution to prevent controller-port link deletions in CMS
//		NETDB_SYNC_INIT(20) {
//			public void process(ValidateRackContext nctx) throws Exception {
//				LOG.INFO(this, "NETDB_SYNC_INIT begins.");
//				//NetdbSyncInitTask task = new NetdbSyncInitTask();
//				//task.equals(nctx);
//				nctx.setCurrentStage(Stage.VALIDATE_RACK);
////				if (task.execute(nctx)) {
////					if (!nctx.isDone()) {
////						nctx.setCurrentStage(Stage.NETDB_DEVICE_SYNC);
////					}
////				} else {
////					nctx.setCurrentStage(Stage.VALIDATE_RACK);
////				}
//			}
//			public Entity describe() {
//				return NetdbSyncInitTask.describe();
//			}
//		},
		/*
		NETDB_DEVICE_SYNC(30) {
			public void process(ValidateRackContext nctx) throws Exception {
				NetdbDeviceSyncTask task = new NetdbDeviceSyncTask();
				if (task.execute(nctx)) {
					if (!nctx.isDone()) {
						LOG.INFO(this, "NETDB_DEVICE_SYNC move to NETDB_VLAN_SYNC.");
						nctx.setCurrentStage(Stage.NETDB_VLAN_SYNC);
					}
				} else {
					LOG.INFO(this, "NETDB_DEVICE_SYNC move to VALIDATE_RACK.");
					nctx.setCurrentStage(Stage.VALIDATE_RACK);
				}
			}
			public Entity describe() {
				return NetdbDeviceSyncTask.describe();
			}
		},
		
		NETDB_VLAN_SYNC(40) {
			public void process(ValidateRackContext nctx) throws Exception {
				LOG.INFO(this, "NETDB_VLAN_SYNC begins.");
				NetdbVlanSyncTask task = new NetdbVlanSyncTask();
				if (task.execute(nctx)) {
					if (!nctx.isDone()) {
						LOG.INFO(this, "next step is NETDB_PORT_SYNC");
						nctx.setCurrentStage(Stage.NETDB_PORT_SYNC);
					}
				} else {
					LOG.INFO(this, "next step is VALIDATE_RACK");
					nctx.setCurrentStage(Stage.VALIDATE_RACK);
				}
			}
			public Entity describe() {
				return NetdbVlanSyncTask.describe();
			}
		},
		
		NETDB_PORT_SYNC(50) {
			public void process(ValidateRackContext nctx) throws Exception {
				NetdbPortSyncTask task = new NetdbPortSyncTask();
				if (task.execute(nctx)) {
					if (!nctx.isDone()) {
						nctx.setCurrentStage(Stage.VALIDATE_RACK);
					}
				} else {
					nctx.setCurrentStage(Stage.VALIDATE_RACK);
				}
			}
			public Entity describe() {
				return NetdbPortSyncTask.describe();
			}
		},*/
		VALIDATE_RACK(60) {
			public void process(ValidateRackContext vctx) throws Exception {
				ValidateRackTask task = new ValidateRackTask();
				if (task.execute(vctx)) {
					if (!vctx.isDone()) {
						final JSONObject jsonInput = vctx.getJsonInput();
						if (jsonInput.containsKey(JobConstants.TASK_ID) && "true".equalsIgnoreCase(PaasContext.getProperty("eo.trace.post.enabled", "false"))) {
							vctx.setCurrentStage(POST_TO_TRACE);
						} else {
							if(jsonInput.containsKey(JobConstants.TASK_ID) && "false".equalsIgnoreCase(PaasContext.getProperty("eo.trace.post.enabled", "false"))){
								vctx.changeJobData(JobStatusEnum.EXECUTING, "Post back to Trace disabled by EO project");
							}
							LOG.INFO(this, "Task id is empty or null. Could be from UI. Or trace post back is disabled.");
							vctx.setCurrentStage(DONE);
						}
						//vctx.setCurrentStage(FLASK_CHECK);
					}
				} else {
					vctx.setCurrentStage(Stage.ERROR);
				}
			}
			public Entity describe() {
				return ValidateRackTask.describe();
			}
		},
		FLASK_CHECK(70) {
			public void process(ValidateRackContext vctx) throws Exception {
				CheckFlaskTask task = new CheckFlaskTask();
				if (task.execute(vctx)) {
					if (!vctx.isDone()) {
						final JSONObject jsonInput = vctx.getJsonInput();
						final String taskId = jsonInput.getString(JobConstants.TASK_ID);
						if (StringUtils.isBlank(taskId) || "false".equalsIgnoreCase(PaasContext.getProperty("eo.trace.post.enabled", "false"))) {
							if(jsonInput.containsKey(JobConstants.TASK_ID) && "false".equalsIgnoreCase(PaasContext.getProperty("eo.trace.post.enabled", "false"))){
								vctx.changeJobData(JobStatusEnum.EXECUTING, "Post back to Trace disabled by EO project");
							}
							LOG.INFO(this, "Task id is empty or null. Could be from UI. Or trace post back is disabled.");
							vctx.setCurrentStage(DONE);
						} else {
							vctx.setCurrentStage(POST_TO_TRACE);
						}
					}
				} else {
					vctx.setCurrentStage(Stage.ERROR);
				}
			}
			public Entity describe() {
				return CheckFlaskTask.describe();
			}
		},
		POST_TO_TRACE(80) {
			public void process(ValidateRackContext vctx) throws Exception {
				TraceUpdateTask task = new TraceUpdateTask();
				if (task.execute(vctx)) {
					if (!vctx.isDone()) {
						vctx.setCurrentStage(DONE);
					}
				} else {
					vctx.setCurrentStage(Stage.ERROR);
				}
			}
			public Entity describe() {
				return TraceUpdateTask.describe();
			}
		},

		CANCEL_PENDING(90) {
			public void process(ValidateRackContext vctx) throws Exception {
				CancelPendingTask task = new CancelPendingTask();
				JobConstants.TASKSTATUS status = task.execute(vctx);
				switch (status) {
				case CANCELLED:
					vctx.setCurrentStage(Stage.CANCELLED);
					break;
				case ERROR:
				case TIMEOUT: 
					vctx.setCurrentStage(Stage.ERROR);
					break;
				case COMPLETED:
					// Cancel came too late, job completed
					vctx.setCurrentStage(Stage.DONE);
				default:
					if (!vctx.isDone()) {
						vctx.setCurrentStage(Stage.CANCEL_PENDING);
					}
					break;
				}
			}
			public Entity describe() {
				return null;
			}
		},
		DONE(100) {
			public void process(ValidateRackContext vctx) throws Exception {
				DoneTask task = new DoneTask();
				task.execute(vctx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(vctx);
			}
			public Entity describe() {
				return DoneTask.describe();
			}
		},
		ERROR(110) {
			public void process(ValidateRackContext vctx) throws Exception {
				ErrorTask task = new ErrorTask();
				task.execute(vctx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(vctx);
			}
			public Entity describe() {
				return null;
			}
		},
		CANCELLED(120) {
			public void process(ValidateRackContext vctx) throws Exception {
				CancelTask task = new CancelTask();
				task.execute(vctx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(vctx);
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
