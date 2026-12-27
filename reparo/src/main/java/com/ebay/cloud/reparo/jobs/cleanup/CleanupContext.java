package com.ebay.cloud.reparo.jobs.cleanup;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cmscleanup.CMSCleanupDao;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupDeleteComputeTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupDeleteDnsTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupDeleteLBTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupDeleteNodeServerTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupDeleteOSProfileTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupNetworkAddressTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupPowerOffTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.PreCleanupChecksTask;
import com.ebay.cloud.reparo.jobs.tasks.WipeOSTask;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.SnowClient.Status;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.jobs.tasks.PowerStatusTask;
import com.ebay.cloud.reparo.jobs.tasks.PowerStatusTask.POWERSTATUS;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

/**
 * Cleanup Context and State Machine
 */
public class CleanupContext extends JobContext {
	public CleanupContext(final ExecutionContext ctx, final SchedulerManager scheduler) throws Exception {
		super(ctx, scheduler, "Cleanup");
	}

	public void setCurrentStage(Stage cleanupStage) {
		LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}", getJobId(), getJobStatus(), cleanupStage));
		m_context.getJobStateData().setJobStage(cleanupStage.code());
	}

	public Stage getCurrentStage() {
		Stage cleanupStage = Stage.lookup(m_context.getJobStateData().getJobStage());
		if (cleanupStage == null)
			cleanupStage = Stage.INITIAL;
		LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}", getJobId(), getJobStatus(), cleanupStage));
		return cleanupStage;
	}

	public boolean isDone() {
		if (JobStatusEnum.CANCEL_IN_PROGRESS.equals(getJobStatus())
				&& (m_context.getJobStateData().getJobStage() != Stage.DONE.code())
				&& (m_context.getJobStateData().getJobStage() != Stage.ERROR.code())
				&& (m_context.getJobStateData().getJobStage() != Stage.CANCELLED.code())) {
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
	 ** Cleanup State Machine
	 */
	public interface CleanupAPI extends JobStage {
		void process(CleanupContext pctx) throws Exception;
	}

	public enum Stage implements CleanupAPI {
		INITIAL(10) {
			public void process(CleanupContext pctx) throws Exception {
				InitialTask task = new InitialTask();
				String owner = pctx.getJobStateData().getOwner();
				//for testing
				if(StringUtils.equalsIgnoreCase(owner, "jingzhang1")  || StringUtils.equalsIgnoreCase(owner, "ruhe") || StringUtils.equalsIgnoreCase(owner, "yiwechen") || StringUtils.equalsIgnoreCase(owner, "_REPARO_ADMIN")) {
					pctx.setCurrentStage(Stage.DONE);
				}else {
					if (task.execute(pctx)) {
						if (!pctx.isDone()) {
							pctx.setCurrentStage(Stage.PRE_CLEANUP_CHECKS);
						}
					} else {
						pctx.setCurrentStage(Stage.ERROR);
					}
				}
			}
			public Entity describe() {
				return InitialTask.describe();
			}
		},
		PRE_CLEANUP_CHECKS(20) {
			public void process(CleanupContext pctx) throws Exception {
				PreCleanupChecksTask ctask = new PreCleanupChecksTask();
				if (ctask.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.POWEROFF);
					}
				} else {
					pctx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return PreCleanupChecksTask.describe();
			}
		},
		POWEROFF(30) {
			public void process(CleanupContext pctx) throws Exception {
				JSONObject input = pctx.getJsonInput();
				String assetid = input.getString(JobConstants.ASSET);
				String rackid = StateServer.getInstance().getRack(assetid, StateServer.SOURCE.DEFAULT);
				EntityResult result = StateServer.getInstance().asset(rackid, assetid, StateServer.SOURCE.DEFAULT);
				String reservedResource = result.getSingle().get(StateConstants.RESERVED_RESOURCE);
				if (StringUtils.endsWithIgnoreCase(reservedResource, "-ISO")) {
					pctx.changeJobData(JobStatusEnum.EXECUTING,
							"Cleanup is not allowed for ISO reserved resource asset: " + reservedResource + ". Fail the job.");
					pctx.setCurrentStage(Stage.ERROR);
					return;
				}

				//get prev status, if blank - execute poweroff task
				String prevStatus = null;
				if (input.containsKey(JobConstants.PREVIOUS_STEP)) {
					prevStatus = input.getString(JobConstants.PREVIOUS_STEP);
				}
				if (StringUtils.isBlank(prevStatus)) {
					CleanupPowerOffTask task = new CleanupPowerOffTask();
					if (task.execute(pctx)) {
						if (!pctx.isDone()) {
							pctx.setCurrentStage(Stage.WIPE_OS);
						}
					} else {
						pctx.setCurrentStage(Stage.ERROR);
					}
				} else {
					if (prevStatus.contains("opened breakfix")) {
						//get the ticket and its status
						boolean hasOpenTicket = false;
						List<Entity> tickets = LifeCycleManager.getInstance().getTicketsFromTraceOrSnow(input.getString(JobConstants.ASSET));
						if(tickets != null && !tickets.isEmpty()) {
							for(Entity ticket : tickets){
								if(BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE)) 
										|| BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE))){
									boolean resolved = "TRUE".equalsIgnoreCase(ticket.get("resolved"));
									if(!resolved) {
										hasOpenTicket = true;
										break;
									}
								}
							}
						}
						if (hasOpenTicket) {
							pctx.changeJobData(JobStatusEnum.EXECUTING, "Asset already has an open breakfix ticket to wipe OS and power off. Cannot proceed with LB deletion until the ticket is resolved.");
							pctx.setCurrentStage(Stage.ERROR);
						} else {
							pctx.changeJobData(JobStatusEnum.EXECUTING, "The breakfix ticket opened to wipe OS and power off is resolved. Proceeding with LB deletion.");
							pctx.setCurrentStage(Stage.DELETE_LB);
						}
					} else if (prevStatus.startsWith("LB deletion")) {
						pctx.changeJobData(JobStatusEnum.EXECUTING, "Previous job failed in LB deletion stage, continuing from the same stage");
						pctx.setCurrentStage(Stage.DELETE_LB);
					} else if (prevStatus.startsWith("Compute deletion")) {
						pctx.changeJobData(JobStatusEnum.EXECUTING, "Previous job failed in compute deletion stage, continuing from the same stage");
						pctx.setCurrentStage(Stage.DELETE_COMPUTE);
					} else if (prevStatus.startsWith("Nodeserver deletion")) {
						pctx.changeJobData(JobStatusEnum.EXECUTING, "Previous job failed in nodeserver deletion stage, continuing from the same stage");
						pctx.setCurrentStage(Stage.DELETE_NODESERVER);
					} else if (prevStatus.startsWith("OS profile")) {
						pctx.changeJobData(JobStatusEnum.EXECUTING, "Previous job failed in OS profile instance deletion stage, continuing from the same stage");
						pctx.setCurrentStage(Stage.DELETE_OS_PROFILE_INSTANCE);
					} else if (prevStatus.startsWith("DNS deletion")) {
						pctx.changeJobData(JobStatusEnum.EXECUTING, "Previous job failed in DNS deletion stage, continuing from the same stage");
						pctx.setCurrentStage(Stage.DELETE_DNS);
					} else if (prevStatus.startsWith("Network address")) {
						pctx.changeJobData(JobStatusEnum.EXECUTING, "Previous job failed in network address deletion stage, continuing from the same stage");
						pctx.setCurrentStage(Stage.DELETE_NETWORK_ADDRESS);
					} else {
						CleanupPowerOffTask task = new CleanupPowerOffTask();
						if (task.execute(pctx)) {
							if (!pctx.isDone()) {
								pctx.setCurrentStage(Stage.WIPE_OS);
							}
						} else {
							pctx.setCurrentStage(Stage.ERROR);
						}
						//pctx.setCurrentStage(Stage.DELETE_LB);
					}
				}
			}

			public Entity describe() {
				return CleanupPowerOffTask.describe();
			}
		},
		WIPE_OS(40) {
			public void process(CleanupContext pctx) throws Exception {
				JSONObject input = pctx.getJsonInput();
				if (input.containsKey(JobConstants.WIPE_OS) && StringUtils.equalsIgnoreCase(input.getString(JobConstants.WIPE_OS), "true")) {
					WipeOSTask task = new WipeOSTask();
					if (task.execute(pctx)) {
						if (!pctx.isDone()) {
							pctx.setCurrentStage(Stage.DELETE_LB);
						}
					} else {
						pctx.setCurrentStage(Stage.ERROR);
					}
				}else {
					LOG.INFO(this, "wipeOS skipped per user input");
					pctx.changeJobData(JobStatusEnum.EXECUTING, "wipeOS skipped per user input");
					pctx.setCurrentStage(Stage.DELETE_LB);
				}
				
			}

			public Entity describe() {
				return WipeOSTask.describe();
			}			
		},
		DELETE_LB(50) {
			public void process(CleanupContext pctx) throws Exception {
				CleanupDeleteLBTask task = new CleanupDeleteLBTask();				
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.DELETE_COMPUTE);
					}
				} else {
					pctx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return CleanupDeleteLBTask.describe();
			}
		},
		DELETE_COMPUTE(60) {
			public void process(CleanupContext pctx) throws Exception {
				CleanupDeleteComputeTask task = new CleanupDeleteComputeTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(DELETE_NODESERVER);
					}
				} else {
					pctx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return CleanupDeleteComputeTask.describe();

			}
		},
		DELETE_NODESERVER(70) {
			public void process(CleanupContext pctx) throws Exception {
				CleanupDeleteNodeServerTask task = new CleanupDeleteNodeServerTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(DELETE_OS_PROFILE_INSTANCE);
					}
				} else {
					pctx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return CleanupDeleteNodeServerTask.describe();

			}
		},
		DELETE_OS_PROFILE_INSTANCE(80) {
			public void process(CleanupContext pctx) throws Exception {
				CleanupDeleteOSProfileTask task = new CleanupDeleteOSProfileTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(DELETE_DNS);
					}
				} else {
					pctx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return CleanupDeleteOSProfileTask.describe();

			}
		},
		DELETE_DNS(90) {
			public void process(CleanupContext pctx) throws Exception {
				CleanupDeleteDnsTask task = new CleanupDeleteDnsTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(DELETE_NETWORK_ADDRESS);
					}
				} else {
					pctx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return CleanupDeleteDnsTask.describe();

			}
		},
		DELETE_NETWORK_ADDRESS(100) {
			public void process(CleanupContext pctx) throws Exception {
				CleanupNetworkAddressTask task = new CleanupNetworkAddressTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.DONE);
					}
				} else {
					pctx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return CleanupNetworkAddressTask.describe();
			}
		},
		CANCEL_PENDING(110) {
			public void process(CleanupContext pctx) throws Exception {
				CancelPendingTask task = new CancelPendingTask();
				JobConstants.TASKSTATUS status = task.execute(pctx);
				switch (status) {
				case CANCELLED:
					pctx.setCurrentStage(Stage.CANCELLED);
					break;
				case ERROR:
				case TIMEOUT:
					pctx.setCurrentStage(Stage.ERROR);
					break;
				case COMPLETED:
					// Cancel came too late, job completed
					pctx.setCurrentStage(Stage.DONE);
				default:
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.CANCEL_PENDING);
					}
					break;
				}
			}

			public Entity describe() {
				return null;
			}
		},
		DONE(120) {
			public void process(CleanupContext pctx) throws Exception {
				//close CR
				JSONObject jsonResult = pctx.getJsonResult();
				String assetid = pctx.getJsonInput().getString(JobConstants.ASSET);
				Entity nodeServer = StateServer.getInstance().nodeServerLogicalOnAsset(assetid,
						StateServer.SOURCE.DEFAULT).getFirst();
				if (nodeServer != null) {
					String errorMsg = "Cleanup validation failed: nodeserver still exists on asset " + assetid
							+ ". Skip setting capacity state and mark job as error.";
					LOG.ERROR(this, errorMsg);
					jsonResult.put(JobConstants.REASON, errorMsg);
					pctx.setResult(jsonResult);
					pctx.changeJobData(JobStatusEnum.EXECUTING, errorMsg);
					pctx.setCurrentStage(Stage.ERROR);
					return;
				}
				SnowClient sClient = SnowClient.getService();
				String requester = pctx.getJobStateData() != null && StringUtils.isNotBlank(pctx.getJobStateData().getOwner())
						? pctx.getJobStateData().getOwner() : "CleanupContext";
				requester = JobUtil.getRequesterWithJobSource(requester, pctx);
				POWERSTATUS powerstatus = POWERSTATUS.UNKNOWN;
				try {
					PowerStatusTask status = new PowerStatusTask();
					powerstatus = status.execute(pctx);
					jsonResult.put(JobConstants.INIT_POWER_STATUS, powerstatus.toString());
					pctx.setResult(jsonResult);
					if (!POWERSTATUS.ON.equals(powerstatus)) {
						String updateReason = "requester: " + requester + "; reason: Set ColdCache after cleanup when power is not ON";
						sClient.updateWCState(assetid, "ColdCache", "", updateReason);
						LOG.INFO(this, "updated CR snow ticket with ColdCache state since asset power status is not ON");
						pctx.changeJobData(JobStatusEnum.EXECUTING, "Asset power status is not ON, set capacity state to ColdCache");
					} else {
						String updateReason = "requester: " + requester + "; reason: Set WarmCache after cleanup when power is ON";
						sClient.updateWCState(assetid, "WarmCache", "", updateReason);
						LOG.INFO(this, "updated CR snow ticket with WarmCache state since asset power status is ON");
						pctx.changeJobData(JobStatusEnum.EXECUTING, "Asset power status is ON, set capacity state to WarmCache");
					}
				} catch (Exception e) {
					LOG.ERROR(this, e, "Error happens during get asset power status");
				}
				if (jsonResult.containsKey(JobConstants.CR_TID)) {
					String tid = jsonResult.getString(JobConstants.CR_TID);
					String notes = jsonResult.getString(JobConstants.CR_NOTES) + "Jobid: " + 
							PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + pctx.getJobId().toString();
					LOG.INFO(this, "[start closing cms cleanup CR snow ticket] ");
					sClient.updateCRStatusAndComments(tid, Status.Closed.name, notes, "Successful");
					LOG.INFO(this, "[end closing cms cleanup CR snow ticket] ");
					pctx.changeJobData(JobStatusEnum.EXECUTING, "Closed CR");
				}
				
				DoneTask task = new DoneTask();
				task.execute(pctx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(pctx);
				
				String owner = pctx.getJobStateData().getOwner();
				//for testing
				if(!StringUtils.equalsIgnoreCase(owner, "jingzhang1")) {
					String ip = pctx.getJsonInput().getString(JobConstants.NODE_SERVER_IP);
//					String assetid = pctx.getJsonInput().getString(JobConstants.ASSET);
					if (CMSCleanupDao.ipRecordExists(ip)) {
						CMSCleanupDao.updateJobStatus(ip, pctx.getJobId().toString(), "completed");
					}
					MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
							MessagingManager.TYPE.SERVER, assetid,
							pctx.describe(true, null),
							pctx.getJobStateData().getOwner());
				}
			}

			public Entity describe() {
				return DoneTask.describe();
			}
		},
		ERROR(130) {
			public void process(CleanupContext pctx) throws Exception {			
				//close CR
				JSONObject jsonResult = pctx.getJsonResult();
				if (jsonResult.containsKey(JobConstants.CR_TID)) {
					String tid = jsonResult.getString(JobConstants.CR_TID);
					String notes = jsonResult.getString(JobConstants.CR_NOTES) + "Jobid: " + 
							PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + pctx.getJobId().toString();
					SnowClient sClient = SnowClient.getService();
					LOG.INFO(this, "[start closing cms cleanup CR snow ticket] ");
					sClient.updateCRStatusAndComments(tid, Status.Closed.name, notes, "Unsuccessful");
					LOG.INFO(this, "[end closing cms cleanup CR snow ticket] ");
					pctx.changeJobData(JobStatusEnum.EXECUTING, "Closed CR");
				}
				
				ErrorTask task = new ErrorTask();
				task.execute(pctx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(pctx);
				
				String ip = pctx.getJsonInput().getString(JobConstants.NODE_SERVER_IP);
				String assetid = pctx.getJsonInput().getString(JobConstants.ASSET);
				String reason = jsonResult.containsKey(JobConstants.REASON)
						? jsonResult.getString(JobConstants.REASON) : "Cleanup failed"; 
				//status should be reason job failed
				if (CMSCleanupDao.ipRecordExists(ip)) {
					CMSCleanupDao.updateJobStatus(ip, pctx.getJobId().toString(), reason);
				}
				MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
						MessagingManager.TYPE.SERVER, assetid,
						pctx.describe(false, null),
						pctx.getJobStateData().getOwner());
			}

			public Entity describe() {
				return null;
			}
		},
		CANCELLED(140) {
			public void process(CleanupContext pctx) throws Exception {
				CancelTask task = new CancelTask();
				task.execute(pctx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(pctx);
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
