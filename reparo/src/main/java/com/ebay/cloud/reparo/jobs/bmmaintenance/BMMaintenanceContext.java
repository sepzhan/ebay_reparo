package com.ebay.cloud.reparo.jobs.bmmaintenance;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.commons.dbutils.ResultSetHandler;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.ProdVMAdminStatusTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateReparoJobTask;
import com.ebay.cloud.reparo.jobs.warmcache.health.HardwareTestTask;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.nova.PhantomManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.v1.common.types.ExecutionStatus;
import net.sf.json.JSONObject;

/**
 * BM Maintenance Context and State Machine
 */
public class BMMaintenanceContext extends JobContext {

	public BMMaintenanceContext(final ExecutionContext ctx, final SchedulerManager scheduler) throws Exception {
		super(ctx, scheduler, "BMMaintenance");
	}

	JSONObject jsonInput = this.getJsonInput();
	String maintId = jsonInput.getString(JobConstants.MAINTENANCE_ID);
	String bMStages = jsonInput.getString(JobConstants.MAINTENANCE_TASKS);
	String commands = jsonInput.containsKey(JobConstants.COMMAND) ? jsonInput.getString(JobConstants.COMMAND) : "";
	String type = jsonInput.getString(JobConstants.TYPE);
	String breakfix = jsonInput.containsKey(JobConstants.TICKET_ID) ? jsonInput.getString(JobConstants.TICKET_ID) : "";

	public void setCurrentStage(Stage bmMaintenanceStage) {
		LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}", getJobId(), getJobStatus(), bmMaintenanceStage));
		m_context.getJobStateData().setJobStage(bmMaintenanceStage.code());
	}

	public Stage getCurrentStage() {
		Stage bmMaintenanceStage = Stage.lookup(m_context.getJobStateData().getJobStage());
		if (bmMaintenanceStage == null)
			bmMaintenanceStage = Stage.INITIAL;
		LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}", getJobId(), getJobStatus(), bmMaintenanceStage));
		return bmMaintenanceStage;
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
		} else if (JobStatusEnum.COMPLETED.equals(getJobStatus())) {
			setCurrentStage(Stage.DONE);
			return true;
		}
		return false;
	}

	public String getNextStage() throws Exception {
		String nextStage = null;
		JSONObject jsonResult = this.getJsonResult();
		String stages = jsonResult.containsKey(JobConstants.JOB_STAGES) ? jsonResult.getString(JobConstants.JOB_STAGES) : bMStages;
		
		if (StringUtils.isBlank(stages)) {
			return null;
		} else {
			if (StringUtils.contains(stages, ",")) {
				nextStage = stages.substring(0, stages.indexOf(","));
				String newStages = stages.replaceFirst(nextStage + ",", "");
				jsonResult.put(JobConstants.JOB_STAGES, newStages);
				this.setResult(jsonResult);
			} else {
				nextStage = stages;
				String newStages = stages.replaceFirst(nextStage, "");
				jsonResult.put(JobConstants.JOB_STAGES, newStages);
				this.setResult(jsonResult);
			}
		}
		return nextStage;
	}

	/*
	 ** BMMaintenanceStage State Machine
	 */
	public interface BMMaintenanceAPI extends JobStage {
		void process(BMMaintenanceContext pctx) throws Exception;
	}

	public enum Stage implements BMMaintenanceAPI {
		INITIAL(10) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				InitialTask task = new InitialTask();
				if (task.execute(pctx)) {
					JSONObject input = pctx.getJsonInput();
					if (!pctx.isDone()) {
						EntityResult result = StateServer.getInstance().asset(input.getString(JobConstants.RACKID), 
								input.getString(JobConstants.ASSET), StateServer.SOURCE.DEFAULT);
						Entity asset = result.getSingle();
						
						String target = pctx.getJsonInput().getString(JobConstants.TARGETS);
						Entity job = MafDao.getJobByAsset(target);
						if(job!=null) {
							String jobowner = job.get("owner");
							String jobid = job.get("id");
							String jobname = job.get("name");
							String jobdesc = job.get("description");
							pctx.changeJobData(JobStatusEnum.EXECUTING, "MAF jobid: " + jobid + ", details: " + jobname + " - " +  jobdesc + ", owner: " + jobowner);
							String fqdn = input.containsKey(JobConstants.NODE_SERVER) ? input.getString(JobConstants.NODE_SERVER) : "";
							String owner = null;
							if (StringUtils.isNotBlank(fqdn)) {
								String env = StateServer.getInstance().getEnvLabel(fqdn);
								if (StringUtils.startsWithIgnoreCase(env, "tess")) {
									owner = StateConstants.MANAGEDBY_Tess;
								} else {
									owner = StateConstants.MANAGEDBY_IAAS;
								}
							} else {
								owner = asset.get(StateConstants.OWNER);
							}
							JSONObject res = pctx.getJsonResult();
							res.put(JobConstants.OVERWRITE_OWNER, owner);
							pctx.setResult(res);
							
							String nextStage = pctx.getNextStage();
							if (StringUtils.equalsIgnoreCase(nextStage, "PreMaintenance") && (StringUtils.equalsIgnoreCase(pctx.type, "C3Hypervisor") 
									|| StringUtils.equalsIgnoreCase(pctx.type, "Baremetal") || StringUtils.equalsIgnoreCase(pctx.type, "TessNode"))) {
								String option = MafDao.getShutdownOption(target);
								if (StringUtils.equalsIgnoreCase(option, "skipshutdownall")) {
									if (StringUtils.equalsIgnoreCase(pctx.type, "C3Hypervisor")) {
										pctx.setCurrentStage(Stage.CHECK_VM_STATUS);
									} else if (StringUtils.equalsIgnoreCase(pctx.type, "Baremetal")) {
										pctx.setCurrentStage(Stage.BM_PRE_ACTIONS);
									} else if (StringUtils.equalsIgnoreCase(pctx.type, "TessNode")) {
										if (StringUtils.equals(pctx.maintId, "11")) {
											pctx.setCurrentStage(Stage.CHECK_BM_HEALTH);
										} else {
											pctx.setCurrentStage(Stage.TESS_PRE_ACTIONS);
										}
									}
								} else {
									pctx.setCurrentStage(Stage.CHECK_BM_HEALTH);
								}
							} else if (StringUtils.equalsIgnoreCase(nextStage, "MiniOSCheck") && StringUtils.equalsIgnoreCase(pctx.type, "Warmcache")) {
								pctx.changeJobData(JobStatusEnum.EXECUTING, "Starting to perform power and minios status checks.");
								pctx.setCurrentStage(Stage.MINIOS_CHECK);
							}
						}else {
							pctx.changeJobData(JobStatusEnum.EXECUTING, "No active scheduled MAF job found in DB for "+target+". Fail the job.");
							pctx.setCurrentStage(Stage.ERROR);
						}
						
					}
				} else {
					pctx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return InitialTask.describe();
			}
		},
		MINIOS_CHECK(15) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				MiniosCheckTask task = new MiniosCheckTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.CHECK_BM_HEALTH);
					}
				} else {
					pctx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return MiniosCheckTask.describe();
			}
		},
		CHECK_BM_HEALTH(20) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				CheckBMHealthTask ctask = new CheckBMHealthTask();
				if (ctask.execute(pctx)) {
					if (!pctx.isDone()) {
						JSONObject res = pctx.getJsonResult();
						if (res.containsKey(JobConstants.JOB_COMPLETE) && res.getBoolean(JobConstants.JOB_COMPLETE)) {
							pctx.setCurrentStage(Stage.DONE);
						} else {
							String target = pctx.getJsonInput().getString(JobConstants.TARGETS);
							if (existsInDB(target) && !StringUtils.equalsIgnoreCase(getJobId(target), pctx.getJobId().toString())) {
								MafDao.updateNodeStatus(target, "inprogress", pctx.getJobId().toString());
							}
							if (StringUtils.equalsIgnoreCase(pctx.type, "C3Hypervisor")) {
								pctx.setCurrentStage(Stage.CHECK_VM_STATUS);
							} else if (StringUtils.equalsIgnoreCase(pctx.type, "Baremetal")) {
								pctx.setCurrentStage(Stage.BM_PRE_ACTIONS);
							} else if (StringUtils.equalsIgnoreCase(pctx.type, "TessNode")) {
								if (StringUtils.equals(pctx.maintId, "11")) {
									String nextStage = pctx.getNextStage();
									if (StringUtils.equalsIgnoreCase(nextStage, "VerifyVersions")) {
										pctx.setCurrentStage(Stage.VERIFY_VERSIONS_PRE_UPGRADE);
									}
								} else {
									pctx.setCurrentStage(Stage.TESS_PRE_ACTIONS);
								}
							} else if (StringUtils.equalsIgnoreCase(pctx.type, "Warmcache")) {
								String nextStage = pctx.getNextStage();
								if (StringUtils.isBlank(nextStage)) {
									pctx.setCurrentStage(Stage.DONE);
								} else if (StringUtils.equalsIgnoreCase(nextStage, "Cmd")) {
									pctx.setCurrentStage(Stage.COMMAND_EXEC);
								} else if (StringUtils.equalsIgnoreCase(nextStage, "Shutdown")) {
									pctx.setCurrentStage(Stage.SHUTDOWN);
								}
							}
						}
					}
				} else {
					pctx.setCurrentStage(Stage.RESCHEDULE);
				}
			}

			public Entity describe() {
				return CheckBMHealthTask.describe();
			}
		},
		VERIFY_VERSIONS_PRE_UPGRADE(21) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				MafVerifyVersionsTask task = new MafVerifyVersionsTask(true);
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						String nextStage = pctx.getNextStage();
						if (StringUtils.equalsIgnoreCase(nextStage, "Cmd")) {
							pctx.setCurrentStage(Stage.COMMAND_EXEC_NO_REBOOT);
						}
					}
				} else {
					pctx.setCurrentStage(Stage.DONE);
				}
			}

			public Entity describe() {
				return DescribeUtils.describeStage("VerifyVersionsTask(PreUpgrade)", Entity.CMS_SERVICE, "Compare wiri versions returned from OS with wisb latest version defined in SKU model.");
			}
		},
		COMMAND_EXEC_NO_REBOOT(22) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				RemoteCommandExecutionTask task = new RemoteCommandExecutionTask(pctx.commands);
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.VALIDATE_COMMAND_EXEC_NO_REBOOT);
					}
				} else {
					pctx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return RemoteCommandExecutionTask.describe();
			}
		},
		VALIDATE_COMMAND_EXEC_NO_REBOOT(23) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				ValidateRemoteCommandExecutionTask task = new ValidateRemoteCommandExecutionTask();
				JobConstants.TASKSTATUS status = task.execute(pctx);
				switch (status) {
				case COMPLETED:
				case RETRY:
					if (!pctx.isDone()) {
						String nextStage = pctx.getNextStage();
						if (StringUtils.equalsIgnoreCase(nextStage, "VerifyVersions")) {
							pctx.setCurrentStage(Stage.VERIFY_VERSIONS_POST_UPGRADE);
						}
					}
					break;
				case ERROR:
				case TIMEOUT:
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.ERROR);
					}
					break;
				case CANCELLED:
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.CANCELLED);
					}
					break;
				default: {
					if (!pctx.isDone()) {
						pctx.delayJob(PaasContext.getIntProperty("proctor.hv.patch.delay", 20));
						pctx.setCurrentStage(Stage.VALIDATE_COMMAND_EXEC_NO_REBOOT);
					}
					break;
				}
				}
			}

			public Entity describe() {
				return ValidateRemoteCommandExecutionTask.describe();
			}
		},
		VERIFY_VERSIONS_POST_UPGRADE(24) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				MafVerifyVersionsTask task = new MafVerifyVersionsTask(false);
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						String nextStage = pctx.getNextStage();
						if (StringUtils.equalsIgnoreCase(nextStage, "CmsUpdate")) {
							pctx.setCurrentStage(Stage.CMS_UPDATE_LIVE);
						}
					}
				} else {
					JSONObject res = pctx.getJsonResult();
					if (res.containsKey(JobConstants.JOB_FAILURE) && res.getBoolean(JobConstants.JOB_FAILURE)) {
						pctx.setCurrentStage(Stage.ERROR);
					} else {
						pctx.setCurrentStage(Stage.DONE);
					}
				}
			}

			public Entity describe() {
				return DescribeUtils.describeStage("VerifyVersionsTask(PostUpgrade)", Entity.CMS_SERVICE, "Compare wiri versions returned from OS with wiri versions in assetserver object.");
			}
		},
		CMS_UPDATE_LIVE(25) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				CmsUpdateLiveTask task = new CmsUpdateLiveTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.DONE);
					}
				} else {
					pctx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return CmsUpdateLiveTask.describe();
			}
		},
		BM_PRE_ACTIONS(26) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				BMPreActionsTask task = new BMPreActionsTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						JSONObject res = pctx.getJsonResult();
						if (res.containsKey(JobConstants.JOB_COMPLETE) && res.getBoolean(JobConstants.JOB_COMPLETE)) {
							pctx.setCurrentStage(Stage.DONE);
						} else {
							String nextStage = pctx.getNextStage();
							if (StringUtils.equalsIgnoreCase(nextStage, "Patch")) {
								pctx.setCurrentStage(Stage.PATCH_BM);
							} else if (StringUtils.equalsIgnoreCase(nextStage, "PxeReset")) {
								pctx.setCurrentStage(Stage.START_PXE_RESET);
							} else if (StringUtils.equalsIgnoreCase(nextStage, "PxeReboot")) {
								pctx.setCurrentStage(Stage.PXE_REBOOT);
							} else if (StringUtils.equalsIgnoreCase(nextStage, "Cmd")) {
								pctx.setCurrentStage(Stage.COMMAND_EXEC);
							} else if (StringUtils.equalsIgnoreCase(nextStage, "Shutdown")) {
								pctx.setCurrentStage(Stage.SHUTDOWN);
							} else if (StringUtils.equalsIgnoreCase(nextStage, "Pause")) {
								String ns = pctx.getNextStage();
								if (StringUtils.equalsIgnoreCase(ns, "WorkloadValidation")) {
									pctx.setCurrentStage(Stage.VALIDATE_VM_PING);
									MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_VM_PING_CHECK);
									ptask.execute(pctx);
								}
							}
						}
					}
				} else {
					pctx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return BMPreActionsTask.describe();
			}
		},
		TESS_PRE_ACTIONS(27) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				TessPreActionsTask task = new TessPreActionsTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						JSONObject res = pctx.getJsonResult();
						if (res.containsKey(JobConstants.JOB_COMPLETE) && res.getBoolean(JobConstants.JOB_COMPLETE)) {
							pctx.setCurrentStage(Stage.DONE);
						} else {
							String nextStage = pctx.getNextStage();
							if (StringUtils.equalsIgnoreCase(nextStage, "Patch")) {
								pctx.setCurrentStage(Stage.PATCH_BM);
							} else if (StringUtils.equalsIgnoreCase(nextStage, "PxeReset")) {
								pctx.setCurrentStage(Stage.START_PXE_RESET);
							} else if (StringUtils.equalsIgnoreCase(nextStage, "PxeReboot")) {
								//TESS_SHUTDOWN_PODS
								TessShutdownPodsTask tstask = new TessShutdownPodsTask();
								if (tstask.execute(pctx)) {
									if (!pctx.isDone()) {
										Thread.sleep(900 * 1000);
									}
								}
								pctx.setCurrentStage(Stage.PXE_REBOOT);
							} else if (StringUtils.equalsIgnoreCase(nextStage, "Cmd")) {
								pctx.setCurrentStage(Stage.COMMAND_EXEC);
							} else if (StringUtils.equalsIgnoreCase(nextStage, "Shutdown")) {
								pctx.setCurrentStage(Stage.SHUTDOWN);
							} else if (StringUtils.equalsIgnoreCase(nextStage, "Pause")) {
								//TESS_SHUTDOWN_PODS
								TessShutdownPodsTask tstask = new TessShutdownPodsTask();
								if (tstask.execute(pctx)) {
									if (!pctx.isDone()) {
										Thread.sleep(900 * 1000);
										//pctx.delayJob(PaasContext.getIntProperty("maf.tess.shutdown.pods.delay", 900));
									}
								}
								String ns = pctx.getNextStage();
								if (StringUtils.equalsIgnoreCase(ns, "WorkloadValidation")) {
									pctx.setCurrentStage(Stage.TESS_START_PODS);
									MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_TESS_START_PODS);
									ptask.execute(pctx);
								}
							}
						}
					}
				} else {
					pctx.setCurrentStage(Stage.RESCHEDULE);
				}
			}

			public Entity describe() {
				return TessPreActionsTask.describe();
			}
		},
		TESS_START_PODS(29) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				TessStartPodsTask task = new TessStartPodsTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						Thread.sleep(600 * 1000);
						//pctx.delayJob(PaasContext.getIntProperty("maf.tess.start.pods.delay", 600));
						pctx.setCurrentStage(Stage.VALIDATE_POD_PING);
					}
				} else {
					pctx.setCurrentStage(Stage.VALIDATE_POD_PING);
				}
			}

			public Entity describe() {
				return TessStartPodsTask.describe();
			}
		},
		CHECK_VM_STATUS(30) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				MafCheckVMStatusTask task = new MafCheckVMStatusTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						JSONObject res = pctx.getJsonResult();
						if (res.containsKey(JobConstants.JOB_COMPLETE) && res.getBoolean(JobConstants.JOB_COMPLETE)) {
							pctx.setCurrentStage(Stage.DONE);
						} else {
							pctx.setCurrentStage(Stage.CHECK_POOLS_HEALTH);
						}
					}
				} else {
					pctx.setCurrentStage(Stage.RESCHEDULE);
				}
			}

			public Entity describe() {
				return MafCheckVMStatusTask.describe();
			}
		},
		CHECK_POOLS_HEALTH(32) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				MafCheckPoolsHealthTask task = new MafCheckPoolsHealthTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.VM_ADMIN_STATUS_SACHECK);
					}
				} else {
					pctx.setCurrentStage(Stage.RESCHEDULE);
				}
			}

			public Entity describe() {
				return MafCheckPoolsHealthTask.describe();
			}
		},
		LOCK_PAAS_POOLS(35) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				MafLockPaasPoolsTask task = new MafLockPaasPoolsTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.VM_ADMIN_STATUS_SACHECK);
					}
				} else {
					pctx.setCurrentStage(Stage.RESCHEDULE);
				}
			}

			public Entity describe() {
				return MafLockPaasPoolsTask.describe();
			}
		},
		VM_ADMIN_STATUS_SACHECK(38) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				ProdVMAdminStatusTask task = new ProdVMAdminStatusTask("SACHECK");
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.DISABLE_VMS);
					}
				} else {
					pctx.setCurrentStage(Stage.VM_ADMIN_STATUS_NORMAL);
				}
			}

			public Entity describe() {
				return DescribeUtils.describeStage("ProdVMAdminStatusTask", Entity.CMS_SERVICE, "Reset the admin status to SACHECK for all prod VMs");
			}
		},
		DISABLE_VMS(40) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				MafVMLoadBalanceTask task = new MafVMLoadBalanceTask(false);
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.SHUTDOWN_VMS);
					}
				} else {
					pctx.setCurrentStage(Stage.VM_ADMIN_STATUS_NORMAL);
				}
			}

			public Entity describe() {
				return DescribeUtils.describeStage("VMLoadBalanceTask", Entity.LB_SERVICE, "Disable pooled production VMs in LB.");
			}
		},
		/*DISABLE_HV(50) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				MafPhantomActionHVTask task = new MafPhantomActionHVTask("Disable");
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.delayJob(PaasContext.getIntProperty("phantom.job.delay", 30));
						pctx.setCurrentStage(Stage.VALIDATE_DISABLE_HV);
					}
				} else {
					pctx.setCurrentStage(Stage.ENABLE_VMS);
				}
			}

			public Entity describe() {
				return DescribeUtils.describeStage("PhantomActionHVTask", Entity.PHANTOM_SERVICE, " Disable HV");
			}
		},
		VALIDATE_DISABLE_HV(55) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				MafValidatePhantomActionHVTask task = new MafValidatePhantomActionHVTask();
				JobConstants.TASKSTATUS status = task.execute(pctx);
				switch (status) {
				case COMPLETED:
					if (!pctx.isDone()) {
						String target = pctx.getJsonInput().getString(JobConstants.TARGETS);
						String option = MafDao.getShutdownOption(target);
						if (StringUtils.equalsIgnoreCase(option, "skipshutdownall")) {
							String nextStage = pctx.getNextStage();
							if (StringUtils.equalsIgnoreCase(nextStage, "Pause")) {
								String ns = pctx.getNextStage();
								if (StringUtils.equalsIgnoreCase(ns, "WorkloadValidation")) {
									pctx.setCurrentStage(Stage.VALIDATE_VM_PING);
									MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_VM_PING_CHECK);
									ptask.execute(pctx);
								}
							}
						} else {
							pctx.setCurrentStage(Stage.SHUTDOWN_VMS);
						}
					}
					break;
				case ERROR:
				case TIMEOUT:
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.ENABLE_VMS);
					}
					break;
				case CANCELLED:
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.CANCELLED);
					}
					break;
				default: {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.VALIDATE_DISABLE_HV);
					}
					break;
				}
				}
			}

			public Entity describe() {
				return MafValidatePhantomActionHVTask.describe();
			}
		},*/
		SHUTDOWN_VMS(60) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				MafVMShutdownTask task = new MafVMShutdownTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.delayJob(PaasContext.getIntProperty("maf.vm.statuschangedcheck.delay", 120));
						pctx.setCurrentStage(Stage.FORCE_VM_SHUTDOWN);
					}
				} else {
					String target = pctx.getJsonInput().getString(JobConstants.TARGETS);
					if (existsInDB(target)) {
						MafDao.rescheduleNode(target, "rescheduled", pctx.getJobId().toString(),
								"VM shutdown remote command execution failed");
					}
					pctx.setCurrentStage(Stage.ENABLE_VMS);
				}
			}

			public Entity describe() {
				return MafVMShutdownTask.describe();
			}
		},
		FORCE_VM_SHUTDOWN(62) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				MafForceVMShutdownTask task = new MafForceVMShutdownTask();
				task.execute(pctx);
				String nextStage = pctx.getNextStage();
				if (StringUtils.equalsIgnoreCase(nextStage, "Patch")) {
					pctx.setCurrentStage(PATCH_BM);
				} else if (StringUtils.equalsIgnoreCase(nextStage, "Cmd")) {
					pctx.setCurrentStage(Stage.COMMAND_EXEC);
				} else if (StringUtils.equalsIgnoreCase(nextStage, "PxeReset")) {
					pctx.setCurrentStage(Stage.START_PXE_RESET);
				} else if (StringUtils.equalsIgnoreCase(nextStage, "PxeReboot")) {
					pctx.setCurrentStage(Stage.PXE_REBOOT);
				} else if (StringUtils.equalsIgnoreCase(nextStage, "Shutdown")) {
					pctx.setCurrentStage(Stage.SHUTDOWN);
				} else if (StringUtils.equalsIgnoreCase(nextStage, "Pause")) {
					String ns = pctx.getNextStage();
					if (StringUtils.equalsIgnoreCase(ns, "WorkloadValidation")) {
						pctx.setCurrentStage(Stage.VALIDATE_VM_PING);
						MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_VM_PING_CHECK);
						ptask.execute(pctx);
					}
				}
			}

			public Entity describe() {
				return MafForceVMShutdownTask.describe();

			}
		},
		START_PXE_RESET(63) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				BMShutdownTask task = new BMShutdownTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.PXE_RESET);
					}
				} else {
					pctx.setCurrentStage(Stage.ENABLE_VMS);
				}
			}

			public Entity describe() {
				return DescribeUtils.describeStage("StartPxeResetTask", Entity.SALT_SERVICE,
						"Shutdown BM through salt, to start PxeReset.");
			}
		},
		PXE_RESET(64) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				PxebootTask task = new PxebootTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.VALIDATE_PXE_RESET);
					}
				} else {
					pctx.setCurrentStage(Stage.PXE_RESET);
					MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_PXE_BOOT);
					ptask.execute(pctx);
				}
			}

			public Entity describe() {
				return PxebootTask.describe();
			}
		},
		VALIDATE_PXE_RESET(65) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				ValidatePxeResetTask task = new ValidatePxeResetTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						String nextStage = pctx.getNextStage();
						if (StringUtils.equalsIgnoreCase(nextStage, "Cmd")) {
							pctx.setCurrentStage(Stage.COMMAND_EXEC);
						} else if (StringUtils.equalsIgnoreCase(nextStage, "HWDiagnostics")) {
							pctx.setCurrentStage(Stage.HW_TEST);
						} else if (StringUtils.equalsIgnoreCase(nextStage, "CmsUpdate")) {
							pctx.setCurrentStage(Stage.CMS_UPDATE);
						}
					}
				} else {
					// ---setnextstage to pxereset, loop with retry - count=1?
					String nextStage = pctx.getNextStage();
					if (StringUtils.equalsIgnoreCase(nextStage, "Cmd")) {
						pctx.setCurrentStage(Stage.COMMAND_EXEC);
						MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_COMMAND_EXEC);
						ptask.execute(pctx);
					} else if (StringUtils.equalsIgnoreCase(nextStage, "HWDiagnostics")) {
						pctx.setCurrentStage(Stage.HW_TEST);
						MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_HW_TEST);
						ptask.execute(pctx);
					} else if (StringUtils.equalsIgnoreCase(nextStage, "CmsUpdate")) {
						pctx.setCurrentStage(Stage.CMS_UPDATE);
						MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_CMS_UPDATE);
						ptask.execute(pctx);
					}
				}
			}

			public Entity describe() {
				return ValidatePxeResetTask.describe();
			}
		},
		PXE_REBOOT(67) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				PxeRebootTask task = new PxeRebootTask();
				JSONObject res = pctx.getJsonResult();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						//add 10m wait before verifying the host is in minios for NIC upgrade
						if (StringUtils.equals(pctx.maintId, "9")) {
							Thread.sleep(600 * 1000);
						}
						pctx.setCurrentStage(Stage.VALIDATE_PXE_REBOOT);
					}
				} else {
					if (res.containsKey(JobConstants.CMND_COUNTER)) {
						pctx.setCurrentStage(Stage.CMS_UPDATE);
						MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_CMS_UPDATE);
						ptask.execute(pctx);
					} else {
						String nextStage = pctx.getNextStage();
						if (StringUtils.equalsIgnoreCase(nextStage, "Cmd")) {
							pctx.setCurrentStage(Stage.COMMAND_EXEC);
							MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_COMMAND_EXEC);
							ptask.execute(pctx);
						} else if (StringUtils.equalsIgnoreCase(nextStage, "RAJ")) {
							pctx.setCurrentStage(Stage.REGISTER_ASSET);
							MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_REGISTER_ASSET);
							ptask.execute(pctx);
						} else if (StringUtils.equalsIgnoreCase(nextStage, "HWDiagnostics")) {
							pctx.setCurrentStage(Stage.HW_TEST);
							MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_HW_TEST);
							ptask.execute(pctx);
						}
					}
				}
			}

			public Entity describe() {
				return PxeRebootTask.describe();
			}
		},
		VALIDATE_PXE_REBOOT(68) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				ValidatePxeRebootTask task = new ValidatePxeRebootTask();
				JSONObject res = pctx.getJsonResult();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						if (res.containsKey(JobConstants.CMND_COUNTER)) {
							pctx.setCurrentStage(Stage.CMS_UPDATE);
						} else {
							String nextStage = pctx.getNextStage();
							if (StringUtils.equalsIgnoreCase(nextStage, "Cmd")) {
								pctx.setCurrentStage(Stage.COMMAND_EXEC);
							} else if (StringUtils.equalsIgnoreCase(nextStage, "RAJ")) {
								pctx.setCurrentStage(Stage.REGISTER_ASSET);
							} else if (StringUtils.equalsIgnoreCase(nextStage, "HWDiagnostics")) {
								pctx.setCurrentStage(Stage.HW_TEST);
							}
						}
					}
				} else {
					if (res.containsKey(JobConstants.CMND_COUNTER)) {
						pctx.setCurrentStage(Stage.CMS_UPDATE);
						MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_CMS_UPDATE);
						ptask.execute(pctx);
					} else {
						String nextStage = pctx.getNextStage();
						if (StringUtils.equalsIgnoreCase(nextStage, "Cmd")) {
							pctx.setCurrentStage(Stage.COMMAND_EXEC);
							MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_COMMAND_EXEC);
							ptask.execute(pctx);
						} else if (StringUtils.equalsIgnoreCase(nextStage, "RAJ")) {
							pctx.setCurrentStage(Stage.REGISTER_ASSET);
							//MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_REGISTER_ASSET);
							//ptask.execute(pctx);
						} else if (StringUtils.equalsIgnoreCase(nextStage, "HWDiagnostics")) {
							pctx.setCurrentStage(Stage.HW_TEST);
							MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_HW_TEST);
							ptask.execute(pctx);
						}
					}
				}
			}

			public Entity describe() {
				return ValidatePxeRebootTask.describe();
			}
		},
		REGISTER_ASSET(69) {
			public void process(BMMaintenanceContext ctx) throws Exception {
				RegisterAssetTask task = new RegisterAssetTask();
				if (task.execute(ctx)) {
					if (!ctx.isDone()) {
						ctx.delayJob(PaasContext.getIntProperty("job.hwvalidation.delay", 300));
						ctx.setCurrentStage(Stage.VALIDATE_REGISTER_ASSET);
					}
				} else {
					String nextStage = ctx.getNextStage();
					if (StringUtils.equalsIgnoreCase(nextStage, "Reboot")) {
						ctx.setCurrentStage(Stage.REBOOT);
						//MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_BM_REBOOT);
						//ptask.execute(ctx);
					}
				}
			}

			public Entity describe() {
				return RegisterAssetTask.describe();
			}
		},
		VALIDATE_REGISTER_ASSET(70) {
			public void process(BMMaintenanceContext ctx) throws Exception {
				ValidateReparoJobTask task = new ValidateReparoJobTask();
				ExecutionStatus jobStatus = task.execute(ctx);
				switch (jobStatus) {
				case COMPLETED:
					if (!ctx.isDone()) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Register asset job succeeded.");
						String nextStage = ctx.getNextStage();
						if (StringUtils.equalsIgnoreCase(nextStage, "Reboot")) {
							ctx.setCurrentStage(Stage.REBOOT);
						}
					}
					break;
				case FAILED:
				case UNKNOWN:
				case WARNING:
					if (!ctx.isDone()) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Register asset job failed");
						String nextStage = ctx.getNextStage();
						if (StringUtils.equalsIgnoreCase(nextStage, "Reboot")) {
							ctx.setCurrentStage(Stage.REBOOT);
							//MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_BM_REBOOT);
							//ptask.execute(ctx);
						}
					}
					break;
				case CANCELLED:
					if (!ctx.isDone()) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Register asset job was canceled.");
						ctx.setCurrentStage(Stage.ERROR);
					}
					break;
				default: {
					if (!ctx.isDone()) {
						ctx.delayJob(PaasContext.getIntProperty("job.validation.delay", 60));
						ctx.setCurrentStage(Stage.VALIDATE_REGISTER_ASSET);
					}
					break;
				}
				}
			}

			public Entity describe() {
				return ValidateReparoJobTask.describe();
			}
		},
		PATCH_BM(72) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				PatchBMTask task = new PatchBMTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.delayJob(PaasContext.getIntProperty("proctor.hv.patch.delay", 20));
						pctx.setCurrentStage(VALIDATE_PATCH_BM);
					}
				} else {
					String nextStage = pctx.getNextStage();
					if (StringUtils.equalsIgnoreCase(nextStage, "Reboot")) {
						pctx.setCurrentStage(Stage.REBOOT);
						MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_BM_REBOOT);
						ptask.execute(pctx);
					}
				}
			}

			public Entity describe() {
				return PatchBMTask.describe();

			}
		},
		VALIDATE_PATCH_BM(75) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				ValidatePatchBMTask task = new ValidatePatchBMTask();
				JobConstants.TASKSTATUS status = task.execute(pctx);
				switch (status) {
				case COMPLETED:
					if (!pctx.isDone()) {
						String nextStage = pctx.getNextStage();
						if (StringUtils.equalsIgnoreCase(nextStage, "Reboot")) {
							pctx.setCurrentStage(Stage.REBOOT);
						}
					}
					break;
				case ERROR:
				case TIMEOUT:
					if (!pctx.isDone()) {
						String nextStage = pctx.getNextStage();
						if (StringUtils.equalsIgnoreCase(nextStage, "Reboot")) {
							pctx.setCurrentStage(Stage.REBOOT);
							MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_BM_REBOOT);
							ptask.execute(pctx);
						}
					}
					break;
				case CANCELLED:
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.CANCELLED);
					}
					break;
				default: {
					if (!pctx.isDone()) {
						pctx.delayJob(PaasContext.getIntProperty("proctor.hv.patch.delay", 20));
						pctx.setCurrentStage(Stage.VALIDATE_PATCH_BM);
					}
					break;
				}
				}
			}

			public Entity describe() {
				return ValidatePatchBMTask.describe();
			}
		},
		//cmd is cmd+pxereboot for maintid: 3 and 6
		COMMAND_EXEC(78) {
			public void process(BMMaintenanceContext pctx) throws Exception {				
				JSONObject res = pctx.getJsonResult();
				if (res.containsKey(JobConstants.CMND_COUNTER)) {
					int counter = res.getInt(JobConstants.CMND_COUNTER);
					res.put(JobConstants.CMND_COUNTER, counter+1);
				} else {
					res.put(JobConstants.CMND_COUNTER, 1);
				}
				pctx.setResult(res);
				
				RemoteCommandExecutionTask task = new RemoteCommandExecutionTask(pctx.commands);
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.VALIDATE_COMMAND_EXEC);
					}
				} else {
					if (StringUtils.equals(pctx.maintId, "3") || StringUtils.equals(pctx.maintId, "6")) {
						pctx.setCurrentStage(Stage.PXE_REBOOT);
						MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_PXE_REBOOT);
						ptask.execute(pctx);
					} else {
						String nextStage = pctx.getNextStage();
						if (StringUtils.isBlank(nextStage)) {
							pctx.setCurrentStage(Stage.ERROR);
						} else if (StringUtils.equalsIgnoreCase(nextStage, "PxeReboot")) {
							pctx.setCurrentStage(Stage.PXE_REBOOT);
							MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_PXE_REBOOT);
							ptask.execute(pctx);
						} else if (StringUtils.equalsIgnoreCase(nextStage, "RestorePowerState")) {
							pctx.setCurrentStage(Stage.RESTORE_POWER_STATE);
							MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_RESTORE_POWER_STATE);
							ptask.execute(pctx);
						} else if (StringUtils.equalsIgnoreCase(nextStage, "HWDiagnostics")) {
							pctx.setCurrentStage(Stage.HW_TEST);
							MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_HW_TEST);
							ptask.execute(pctx);
						}
					}
				}
			}

			public Entity describe() {
				return RemoteCommandExecutionTask.describe();
			}
		},
		VALIDATE_COMMAND_EXEC(79) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				ValidateRemoteCommandExecutionTask task = new ValidateRemoteCommandExecutionTask();
				JobConstants.TASKSTATUS status = task.execute(pctx);
				switch (status) {
				case COMPLETED:
				case RETRY:
					if (!pctx.isDone()) {
						if (StringUtils.equals(pctx.maintId, "3") || StringUtils.equals(pctx.maintId, "6")) {
							pctx.setCurrentStage(Stage.PXE_REBOOT);
						} else {
							String nextStage = pctx.getNextStage();
							if (StringUtils.isBlank(nextStage)) {
								pctx.setCurrentStage(Stage.DONE);
							} else if (StringUtils.equalsIgnoreCase(nextStage, "PxeReboot")) {
								pctx.setCurrentStage(Stage.PXE_REBOOT);
							} else if (StringUtils.equalsIgnoreCase(nextStage, "RestorePowerState")) {
								pctx.setCurrentStage(Stage.RESTORE_POWER_STATE);
							} else if (StringUtils.equalsIgnoreCase(nextStage, "HWDiagnostics")) {
								pctx.setCurrentStage(Stage.HW_TEST);
							}
						}
					}
					break;
				case ERROR:
				case TIMEOUT:
					if (!pctx.isDone()) {
						if (StringUtils.equals(pctx.maintId, "3") || StringUtils.equals(pctx.maintId, "6")) {
							pctx.setCurrentStage(Stage.PXE_REBOOT);
							MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_PXE_REBOOT);
							ptask.execute(pctx);
						} else {
							String nextStage = pctx.getNextStage();
							if (StringUtils.isBlank(nextStage)) {
								pctx.setCurrentStage(Stage.ERROR);
							} else if (StringUtils.equalsIgnoreCase(nextStage, "PxeReboot")) {
								pctx.setCurrentStage(Stage.PXE_REBOOT);
								MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_PXE_REBOOT);
								ptask.execute(pctx);
							} else if (StringUtils.equalsIgnoreCase(nextStage, "RestorePowerState")) {
								pctx.setCurrentStage(Stage.RESTORE_POWER_STATE);
								MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_RESTORE_POWER_STATE);
								ptask.execute(pctx);
							} else if (StringUtils.equalsIgnoreCase(nextStage, "HWDiagnostics")) {
								pctx.setCurrentStage(Stage.HW_TEST);
								MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_HW_TEST);
								ptask.execute(pctx);
							}
						}
					}
					break;
				case CANCELLED:
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.CANCELLED);
					}
					break;
				default: {
					if (!pctx.isDone()) {
						pctx.delayJob(PaasContext.getIntProperty("proctor.hv.patch.delay", 20));
						pctx.setCurrentStage(Stage.VALIDATE_COMMAND_EXEC);
					}
					break;
				}
				}
			}

			public Entity describe() {
				return ValidateRemoteCommandExecutionTask.describe();
			}
		},
		SHUTDOWN(80) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				BMShutdownTask task = new BMShutdownTask();
				task.execute(pctx);
				
				//----check if the asset has a breakfix ticket already open
				String tid = null;
				boolean live = false;
				List<Entity> tickets = LifeCycleManager.getInstance().getTicketsFromTraceOrSnow(pctx.getJsonInput().getString(JobConstants.ASSET));
				if(tickets != null && !tickets.isEmpty()) {
					for(Entity ticket : tickets){
						if(BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE)) || BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE))){
							if (BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE))) {
								live = true;
							}
							boolean resolved = "TRUE".equalsIgnoreCase(ticket.get("resolved"));
							if(!resolved) {
								tid = ticket.get(StateConstants.TICKET_ID);
								break;
							}
						}
					}
				}
				if (StringUtils.isNotBlank(tid) && !live) {
					pctx.changeJobData(JobStatusEnum.EXECUTING, "Asset already has a cold breakfix ticket: " + tid + ", aborting the job.");
					pctx.setCurrentStage(Stage.DONE);
				} else {
					//pause even if shutdown is successful/fails
					if (!pctx.isDone()) {
						String nextStage = pctx.getNextStage();
						if (StringUtils.equalsIgnoreCase(nextStage, "Pause")) {
							if (StringUtils.isNotBlank(pctx.breakfix) && (StringUtils.equals(pctx.maintId, "5") || StringUtils.equals(pctx.maintId, "8"))) {
								TraceAndSnowService.getService().updateTicket(pctx.breakfix, "PARTS REPLACEMENT", "WorkInProgress", "Baremetal and its workload are in shutdown state, "
										+ "please replace the parts and update the status to \"Resolved\".\n Maintenance jobid: " + PaasContext.getProperty("reparo.uri") + 
										"/reparo/jobs/details/" + pctx.getJobId().toString());
							}
							String ns = pctx.getNextStage();
							if (StringUtils.equalsIgnoreCase(ns, "ValidateAndPxeReset")) {
								pctx.setCurrentStage(Stage.POWER_RESET);
								MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_POWER_RESET);
								ptask.execute(pctx);
							} else if (StringUtils.equalsIgnoreCase(ns, "HWDiagnostics")) {
								pctx.setCurrentStage(Stage.HW_TEST);
								MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_HW_TEST);
								ptask.execute(pctx);
							} else if (StringUtils.equalsIgnoreCase(ns, "Reboot")) {
								pctx.setCurrentStage(Stage.REBOOT);
								MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_BM_REBOOT);
								ptask.execute(pctx);
							} else if (StringUtils.equalsIgnoreCase(ns, "PowerOn")) {
								pctx.setCurrentStage(Stage.VERIFY_POWER_ON);
								MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_POWERON);
								ptask.execute(pctx);
							} else if (StringUtils.equalsIgnoreCase(ns, "RestorePowerState")) {
								pctx.setCurrentStage(Stage.RESTORE_POWER_STATE);
								MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_RESTORE_POWER_STATE);
								ptask.execute(pctx);
							}
						}
					}
				}
			}

			public Entity describe() {
				return BMShutdownTask.describe();
			}
		},
		POWER_RESET(81) {
			public void process(BMMaintenanceContext ctx) throws Exception {
				PowerResetTask task = new PowerResetTask();
				JobConstants.POWERSTATUS status = task.execute(ctx);
				if (status.equals(JobConstants.POWERSTATUS.OFF)) {
					ctx.setCurrentStage(Stage.PXE_RESET);
				} else if (status.equals(JobConstants.POWERSTATUS.LIVE)) {
					ctx.setCurrentStage(Stage.START_PXE_RESET);
				} else if (status.equals(JobConstants.POWERSTATUS.IN_MINIOS)) {
					String nextStage = ctx.getNextStage();
					if (StringUtils.equalsIgnoreCase(nextStage, "HWDiagnostics")) {
						//JSONObject jsonResult = ctx.getJsonResult();
						//jsonResult.put(JobConstants.PXE_SERVER, true);
						//ctx.setResult(jsonResult);
						ctx.setCurrentStage(Stage.HW_TEST);
					}
				} else if (status.equals(JobConstants.POWERSTATUS.NOT_IN_MINIOS)) {
					ctx.setCurrentStage(Stage.PXE_RESET);
				} else if (status.equals(JobConstants.POWERSTATUS.UNREACHABLE_LOM)) {
					ctx.setCurrentStage(Stage.POWER_RESET);
					MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_POWER_RESET);
					ptask.execute(ctx);
				}
			}

			public Entity describe() {
				return PowerResetTask.describe();
			}
		},
		HW_TEST(84) {
			public void process(BMMaintenanceContext ctx) throws Exception {
				HardwareTestTask task = new HardwareTestTask();
				JSONObject res = ctx.getJsonResult();
				if (res.containsKey(JobConstants.HWTEST_COUNTER)) {
					int counter = res.getInt(JobConstants.HWTEST_COUNTER);
					res.put(JobConstants.HWTEST_COUNTER, counter+1);
				} else {
					res.put(JobConstants.HWTEST_COUNTER, 1);
				}
				ctx.setResult(res);
				if (task.execute(ctx)) {
					if (!ctx.isDone()) {
						ctx.delayJob(PaasContext.getIntProperty("job.hwvalidation.delay", 300));
						ctx.setCurrentStage(Stage.VALIDATE_HW_TEST);
					}
				} else {
					if (res.containsKey(JobConstants.HWTEST_COUNTER) && 
							(res.getInt(JobConstants.HWTEST_COUNTER) <= PaasContext.getIntProperty("maf.hwtest.retries", 2))) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Retrying hardware diagnostics job");
						ctx.setCurrentStage(Stage.HW_TEST);
					} else {
						ctx.setCurrentStage(Stage.ERROR);
					}
				}
			}

			public Entity describe() {
				return HardwareTestTask.describe();
			}
		},
		VALIDATE_HW_TEST(85) {
			public void process(BMMaintenanceContext ctx) throws Exception {
				ValidateReparoJobTask task = new ValidateReparoJobTask();
				ExecutionStatus jobStatus = task.execute(ctx);
				switch (jobStatus) {
				case COMPLETED:
					if (!ctx.isDone()) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Hardware diagnostics job succeeded.");
						String nextStage = ctx.getNextStage();
						if (StringUtils.equalsIgnoreCase(nextStage, "Reboot")) {
							ctx.setCurrentStage(Stage.REBOOT);
						} else if (StringUtils.equalsIgnoreCase(nextStage, "RestorePowerState")) {
							ctx.setCurrentStage(Stage.RESTORE_POWER_STATE);
						}
					}
					break;
				case FAILED:
				case UNKNOWN:
				case WARNING:
					if (!ctx.isDone()) {
						String jobResult = ctx.getJsonResult().getString(JobConstants.CHILD_JOB_JSON_RESULT);
						JSONObject json = JSONObject.fromObject(jobResult);
						if (json.containsKey(JobConstants.HWVALIDATION_SUMMARY)
								|| json.containsKey(JobConstants.SKUVALIDATION_SUMMARY)) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Hardware diagnostics job failed");
						}	
						JSONObject res = ctx.getJsonResult();
						if (res.containsKey(JobConstants.HWTEST_COUNTER) && 
								(res.getInt(JobConstants.HWTEST_COUNTER) <= PaasContext.getIntProperty("maf.hwtest.retries", 2))) {
							res.put(JobConstants.STAGE, JobConstants.STAGE_HW_TEST);
							ctx.setResult(res);
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Please leave the host in minios before resuming the job.");
							ctx.setCurrentStage(Stage.HW_TEST);
							MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_HW_TEST);
							ptask.execute(ctx);
						} else {
							String nextStage = ctx.getNextStage();
							if (StringUtils.equalsIgnoreCase(nextStage, "Reboot")) {
								ctx.setCurrentStage(Stage.REBOOT);
								MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_BM_REBOOT);
								ptask.execute(ctx);
							} else if (StringUtils.equalsIgnoreCase(nextStage, "RestorePowerState")) {
								ctx.setCurrentStage(Stage.RESTORE_POWER_STATE);
								MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_RESTORE_POWER_STATE);
								ptask.execute(ctx);
							}
						}
					}
					break;
				case CANCELLED:
					if (!ctx.isDone()) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Hardware diagnostics job was canceled.");
						ctx.setCurrentStage(Stage.ERROR);
					}
					break;
				default: {
					if (!ctx.isDone()) {
						ctx.delayJob(PaasContext.getIntProperty("job.validation.delay", 60));
						ctx.setCurrentStage(Stage.VALIDATE_HW_TEST);
					}
					break;
				}
				}
			}

			public Entity describe() {
				return ValidateReparoJobTask.describe();
			}
		},
		VERIFY_POWER_ON(86) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				MafVerifyPowerOnTask task = new MafVerifyPowerOnTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						String nextStage = pctx.getNextStage();
						if (StringUtils.equalsIgnoreCase(nextStage, "WorkloadValidation")) {
							if (StringUtils.equalsIgnoreCase(pctx.type, "TessNode")) {
								pctx.setCurrentStage(Stage.VALIDATE_POD_PING);
							} else {
								pctx.setCurrentStage(Stage.VALIDATE_VM_PING);
							}
						}
					}
				} else {
					pctx.setCurrentStage(Stage.VERIFY_POWER_ON);
					MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_POWERON);
					ptask.execute(pctx);
				}
			}

			public Entity describe() {
				return MafVerifyPowerOnTask.describe();
			}
		},
		REBOOT(87) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				BMRebootTask task = new BMRebootTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.delayJob(PaasContext.getIntProperty("job.validation.delay", 60));
						pctx.setCurrentStage(VALIDATE_REBOOT);
					}
				} else {
					pctx.setCurrentStage(Stage.POWERCYCLE);
				}
			}

			public Entity describe() {
				return BMRebootTask.describe();

			}
		},
		VALIDATE_REBOOT(88) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				ValidateBMRebootTask task = new ValidateBMRebootTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.delayJob(PaasContext.getIntProperty("proctor.post.reboot.delay", 30));
						String nextStage = pctx.getNextStage();
						if (StringUtils.isBlank(nextStage)) {
							pctx.setCurrentStage(Stage.DONE);
						} else if (StringUtils.equalsIgnoreCase(nextStage, "PostMaintenance")) {
							if (StringUtils.equalsIgnoreCase(pctx.type, "Baremetal")) {
								pctx.setCurrentStage(Stage.BM_POST_ACTIONS);
							} else if (StringUtils.equalsIgnoreCase(pctx.type, "TessNode")) {
								pctx.setCurrentStage(Stage.TESS_POST_ACTIONS);
							}
						} else if (StringUtils.equalsIgnoreCase(nextStage, "WorkloadValidation")) {
							if (StringUtils.equalsIgnoreCase(pctx.type, "TessNode")) {
								pctx.setCurrentStage(Stage.VALIDATE_POD_PING);
							} else {
								pctx.setCurrentStage(Stage.VALIDATE_VM_PING);
							}
						} else if (StringUtils.equalsIgnoreCase(nextStage, "Cmd")) {
							pctx.setCurrentStage(Stage.COMMAND_EXEC);
						} else if (StringUtils.equalsIgnoreCase(nextStage, "HWDiagnostics")) {
							pctx.setCurrentStage(Stage.HW_TEST);
						} else if (StringUtils.equalsIgnoreCase(nextStage, "CmsUpdate")) {
							pctx.delayJob(PaasContext.getIntProperty("post.reboot.delay", 120));
							pctx.setCurrentStage(Stage.CMS_UPDATE);
						}
					}
				} else {
					pctx.setCurrentStage(Stage.POWERCYCLE); // verify if it is powercycle for C3HV and BM and WC
				}
			}

			public Entity describe() {
				return ValidateBMRebootTask.describe();
			}
		},
		RESTORE_POWER_STATE(89) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				RestorePowerStateTask task = new RestorePowerStateTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						String nextStage = pctx.getNextStage();
						if (StringUtils.isBlank(nextStage)) {
							JSONObject res = pctx.getJsonResult();
							if ((res.containsKey(JobConstants.JOB_FAILURE) && res.getBoolean(JobConstants.JOB_FAILURE))) {
								pctx.setCurrentStage(Stage.ERROR);
							} else {
								pctx.setCurrentStage(Stage.DONE);
							}
						}
					}
				} else {
					pctx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return RestorePowerStateTask.describe();
			}
		},
		POWERCYCLE(90) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				PowercycleBMTask task = new PowercycleBMTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.delayJob(PaasContext.getIntProperty("proctor.post.reboot.delay", 30));
						String nextStage = pctx.getNextStage();
						if (StringUtils.isBlank(nextStage)) {
							pctx.setCurrentStage(Stage.DONE);
						} else if (StringUtils.equalsIgnoreCase(nextStage, "PostMaintenance")) {
							if (StringUtils.equalsIgnoreCase(pctx.type, "Baremetal")) {
								pctx.setCurrentStage(Stage.BM_POST_ACTIONS);
							} else if (StringUtils.equalsIgnoreCase(pctx.type, "TessNode")) {
								pctx.setCurrentStage(Stage.TESS_POST_ACTIONS);
							}
						} else if (StringUtils.equalsIgnoreCase(nextStage, "WorkloadValidation")) {
							if (StringUtils.equalsIgnoreCase(pctx.type, "TessNode")) {
								pctx.setCurrentStage(Stage.VALIDATE_POD_PING);
							} else {
								pctx.setCurrentStage(Stage.VALIDATE_VM_PING);
							}
						} else if (StringUtils.equalsIgnoreCase(nextStage, "Cmd")) {
							pctx.setCurrentStage(Stage.COMMAND_EXEC);
						} else if (StringUtils.equalsIgnoreCase(nextStage, "HWDiagnostics")) {
							pctx.setCurrentStage(Stage.HW_TEST);
						} else if (StringUtils.equalsIgnoreCase(nextStage, "CmsUpdate")) {
							pctx.delayJob(PaasContext.getIntProperty("post.reboot.delay", 120));
							pctx.setCurrentStage(Stage.CMS_UPDATE);
						}
					}
				} else {
					String nextStage = pctx.getNextStage();
					if (StringUtils.isBlank(nextStage)) {
						pctx.setCurrentStage(Stage.ERROR);
					} else if (StringUtils.equalsIgnoreCase(nextStage, "PostMaintenance")) {
						if (StringUtils.equalsIgnoreCase(pctx.type, "Baremetal")) {
							pctx.setCurrentStage(Stage.BM_POST_ACTIONS);
							MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_BM_POST_ACTIONS);
							ptask.execute(pctx);
						} else if (StringUtils.equalsIgnoreCase(pctx.type, "TessNode")) {
							pctx.setCurrentStage(Stage.TESS_POST_ACTIONS);
							MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_TESS_POST_ACTIONS);
							ptask.execute(pctx);
						}
					} else if (StringUtils.equalsIgnoreCase(nextStage, "WorkloadValidation")) {
						if (StringUtils.equalsIgnoreCase(pctx.type, "TessNode")) {
							pctx.setCurrentStage(Stage.VALIDATE_POD_PING);
							MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_POD_PING_CHECK);
							ptask.execute(pctx);
						} else {
							pctx.setCurrentStage(Stage.VALIDATE_VM_PING);
							MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_VM_PING_CHECK);
							ptask.execute(pctx);
						}
					} else if (StringUtils.equalsIgnoreCase(nextStage, "Cmd")) {
						pctx.setCurrentStage(Stage.COMMAND_EXEC);
						MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_COMMAND_EXEC);
						ptask.execute(pctx);
					} else if (StringUtils.equalsIgnoreCase(nextStage, "HWDiagnostics")) {
						pctx.setCurrentStage(Stage.HW_TEST);
						MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_HW_TEST);
						ptask.execute(pctx);
					} else if (StringUtils.equalsIgnoreCase(nextStage, "CmsUpdate")) {
						pctx.delayJob(PaasContext.getIntProperty("post.reboot.delay", 120));
						pctx.setCurrentStage(Stage.CMS_UPDATE);
						MafPauseTask ptask = new MafPauseTask(JobConstants.STAGE_CMS_UPDATE);
						ptask.execute(pctx);
					}
				}
			}

			public Entity describe() {
				return PowercycleBMTask.describe();
			}
		},
		CMS_UPDATE(91) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				CmsUpdateTask task = new CmsUpdateTask();	
				JSONObject res = pctx.getJsonResult();
				String status = null;
				if (res.containsKey(JobConstants.CMND_STATUS)) {
					status = res.getString(JobConstants.CMND_STATUS);
				}
				if (StringUtils.isBlank(status) || StringUtils.equalsIgnoreCase(status, "success")) {
					if (task.execute(pctx)) {
						String nextStage = pctx.getNextStage();
						if (StringUtils.equalsIgnoreCase(nextStage, "HWDiagnostics")) {
							pctx.setCurrentStage(Stage.HW_TEST);
						}
					} else {
						if (res.containsKey(JobConstants.CMND_COUNTER) && (res.getInt(JobConstants.CMND_COUNTER) <= PaasContext.getIntProperty("maf.firmware.cmnd.retries", 2))) {
							pctx.changeJobData(JobStatusEnum.EXECUTING, "Firmware wiri mismatching with wisb. Proceeding with command execution retry.");
							pctx.setCurrentStage(Stage.COMMAND_EXEC);
						} else {
							pctx.changeJobData(JobStatusEnum.EXECUTING, "Firmware wiri mismatching with wisb after retrying twice. Firmware update failed.");
							res.put(JobConstants.JOB_FAILURE, true);
							res.put(JobConstants.REASON, FaultReport.FAULT.TASK_FAILURE.toString());
							pctx.setResult(res);
							String nextStage = pctx.getNextStage();
							if (StringUtils.equalsIgnoreCase(nextStage, "HWDiagnostics")) {
								pctx.setCurrentStage(Stage.HW_TEST);
							}
						}				
					}
				} else if (StringUtils.equalsIgnoreCase(status, "retry")) {
					if (res.containsKey(JobConstants.CMND_COUNTER) && (res.getInt(JobConstants.CMND_COUNTER) <= PaasContext.getIntProperty("maf.firmware.cmnd.retries", 2))) {
						pctx.changeJobData(JobStatusEnum.EXECUTING, "Proceeding with command execution retry.");
						pctx.setCurrentStage(Stage.COMMAND_EXEC);
					} else {
						task.execute(pctx);
						pctx.changeJobData(JobStatusEnum.EXECUTING, "Executed maximum number of retries. Firmware update failed.");
						res.put(JobConstants.JOB_FAILURE, true);
						res.put(JobConstants.REASON, FaultReport.FAULT.TASK_FAILURE.toString());
						pctx.setResult(res);
						String nextStage = pctx.getNextStage();
						if (StringUtils.equalsIgnoreCase(nextStage, "HWDiagnostics")) {
							pctx.setCurrentStage(Stage.HW_TEST);
						}
					}
				}			
			}

			public Entity describe() {
				return CmsUpdateTask.describe();
			}
		},
		VALIDATE_VM_PING(92) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				ValidateVMsTask task = new ValidateVMsTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.delayJob(PaasContext.getIntProperty("nova.vm.statuschangedcheck.delay", 20));
						String nextStage = pctx.getNextStage();
						if (StringUtils.equalsIgnoreCase(pctx.type, "C3Hypervisor") && StringUtils.equalsIgnoreCase(nextStage, "PostMaintenance")) {
							pctx.setCurrentStage(Stage.ENABLE_VMS);
						} else if (StringUtils.equalsIgnoreCase(pctx.type, "Baremetal") && StringUtils.equalsIgnoreCase(nextStage, "PostMaintenance")) {
							pctx.setCurrentStage(Stage.BM_POST_ACTIONS);
						}
					}
				} else {
					JSONObject res = pctx.getJsonResult();
					res.put(JobConstants.JOB_FAILURE, true);
					res.put(JobConstants.REASON, FaultReport.FAULT.TASK_FAILURE.toString());
					pctx.setResult(res);
					String nextStage = pctx.getNextStage();
					if (StringUtils.equalsIgnoreCase(pctx.type, "C3Hypervisor") && StringUtils.equalsIgnoreCase(nextStage, "PostMaintenance")) {
						pctx.setCurrentStage(Stage.ENABLE_VMS);
					} else if (StringUtils.equalsIgnoreCase(pctx.type, "Baremetal") && StringUtils.equalsIgnoreCase(nextStage, "PostMaintenance")) {
						pctx.setCurrentStage(Stage.BM_POST_ACTIONS);
					}
				}
			}

			public Entity describe() {
				return ValidateVMsTask.describe();
			}
		},
		VALIDATE_POD_PING(93) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				ValidatePodsTask task = new ValidatePodsTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.delayJob(PaasContext.getIntProperty("nova.vm.statuschangedcheck.delay", 20));
						String nextStage = pctx.getNextStage();
						if (StringUtils.equalsIgnoreCase(pctx.type, "TessNode") && StringUtils.equalsIgnoreCase(nextStage, "PostMaintenance")) {
							pctx.setCurrentStage(Stage.TESS_POST_ACTIONS);
						}
					}
				} else {
					JSONObject res = pctx.getJsonResult();
					res.put(JobConstants.JOB_FAILURE, true);
					res.put(JobConstants.REASON, FaultReport.FAULT.TASK_FAILURE.toString());
					pctx.setResult(res);
					String nextStage = pctx.getNextStage();
					if (StringUtils.equalsIgnoreCase(pctx.type, "TessNode") && StringUtils.equalsIgnoreCase(nextStage, "PostMaintenance")) {
						pctx.setCurrentStage(Stage.TESS_POST_ACTIONS);
					}
				}
			}

			public Entity describe() {
				return ValidatePodsTask.describe();
			}
		},
		BM_POST_ACTIONS(95) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				BMPostActionsTask task = new BMPostActionsTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						JSONObject res = pctx.getJsonResult();
						if ((res.containsKey(JobConstants.JOB_FAILURE) && res.getBoolean(JobConstants.JOB_FAILURE))) {
							pctx.setCurrentStage(Stage.ERROR);
						} else {
							pctx.setCurrentStage(Stage.DONE);
						}
					}
				} else {
					pctx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return BMPostActionsTask.describe();
			}
		},
		TESS_POST_ACTIONS(97) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				TessPostActionsTask task = new TessPostActionsTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						JSONObject res = pctx.getJsonResult();
						if ((res.containsKey(JobConstants.JOB_FAILURE) && res.getBoolean(JobConstants.JOB_FAILURE))) {
							pctx.setCurrentStage(Stage.ERROR);
						} else {
							pctx.setCurrentStage(Stage.DONE);
						}
					}
				} else {
					pctx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return TessPostActionsTask.describe();
			}
		},
		ENABLE_VMS(100) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				MafVMLoadBalanceTask task = new MafVMLoadBalanceTask(true);
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.VM_ADMIN_STATUS_NORMAL);
					}
				} else {
					pctx.setCurrentStage(Stage.VM_ADMIN_STATUS_NORMAL);
				}
			}

			public Entity describe() {
				return DescribeUtils.describeStage("VMLoadBalanceTask", Entity.LB_SERVICE, "Enable pooled production VMs in LB.");
			}
		},
		RELEASE_PAAS_POOLS(102) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				MafReleasePoolLocksTask task = new MafReleasePoolLocksTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.VM_ADMIN_STATUS_NORMAL);
					}
				} else {
					pctx.setCurrentStage(Stage.VM_ADMIN_STATUS_NORMAL);
				}
			}

			public Entity describe() {
				return MafReleasePoolLocksTask.describe();
			}
		},
		VM_ADMIN_STATUS_NORMAL(103) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				ProdVMAdminStatusTask task = new ProdVMAdminStatusTask("NORMAL");
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						JSONObject res = pctx.getJsonResult();
						if ((res.containsKey(JobConstants.JOB_FAILURE) && res.getBoolean(JobConstants.JOB_FAILURE))) {
							pctx.setCurrentStage(Stage.ERROR);
						} else {
							pctx.setCurrentStage(Stage.DONE);
						}
					}
				} else {
					pctx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return DescribeUtils.describeStage("ProdVMAdminStatusTask", Entity.CMS_SERVICE, "Reset the admin status to NORMAL for all prod VMs");
			}
		},
		/*ENABLE_HV(105) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				MafPhantomActionHVTask task = new MafPhantomActionHVTask("Enable");
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.delayJob(PaasContext.getIntProperty("phantom.job.delay", 30));
						pctx.setCurrentStage(Stage.VALIDATE_ENABLE_HV);
					}
				} else {
					pctx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return DescribeUtils.describeStage("PhantomActionHVTask", Entity.PHANTOM_SERVICE, " Enable HV");
			}
		},
		VALIDATE_ENABLE_HV(110) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				MafValidatePhantomActionHVTask task = new MafValidatePhantomActionHVTask();
				JobConstants.TASKSTATUS status = task.execute(pctx);
				switch (status) {
				case COMPLETED:
					if (!pctx.isDone()) {
						JSONObject res = pctx.getJsonResult();
						if ((res.containsKey(JobConstants.JOB_FAILURE) && res.getBoolean(JobConstants.JOB_FAILURE))) {
							pctx.setCurrentStage(Stage.ERROR);
						} else {
							pctx.setCurrentStage(Stage.DONE);
						}
					}
					break;
				case ERROR:
				case TIMEOUT:
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.ERROR);
					}
					break;
				case CANCELLED:
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.CANCELLED);
					}
					break;
				default: {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.VALIDATE_ENABLE_HV);
					}
					break;
				}
				}
			}

			public Entity describe() {
				return MafValidatePhantomActionHVTask.describe();
			}
		},*/
		CANCEL_PENDING(125) {
			public void process(BMMaintenanceContext pctx) throws Exception {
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
		DONE(130) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				DoneTask task = new DoneTask();
				task.execute(pctx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(pctx);
				String target = pctx.getJsonInput().getString(JobConstants.TARGETS);
				if (existsInDB(target)) {
					String status = MafDao.getStatus(target);
					if (StringUtils.equals(status, "inprogress") || StringUtils.equals(status, "paused")) {
						MafDao.updateNodeStatus(target, "completed", pctx.getJobId().toString());
						MafDao.disableNode(target, "completed");
					}
					if (StringUtils.equalsIgnoreCase(pctx.type, "C3Hypervisor")) {
						MafDao.updateVmStatus(pctx.getJsonInput().getString(JobConstants.NODE_SERVER), "done");
					}
				}
				if (pctx.hasNodeServer()) {
					MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
							MessagingManager.TYPE.SERVER, pctx.getNodeServer(),
							pctx.describe(true, new String[] { JobConstants.COMPUTETYPE, JobConstants.FORCE }),
							pctx.getJobStateData().getOwner());
				}
			}

			public Entity describe() {
				return DoneTask.describe();
			}
		},
		RESCHEDULE(135) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				String target = pctx.getJsonInput().getString(JobConstants.TARGETS);
				JSONObject jsonResult = pctx.getJsonResult();
				String reason = jsonResult.containsKey(JobConstants.RESCHEDULE_REASON)
						? jsonResult.getString(JobConstants.RESCHEDULE_REASON)
						: "";
				if (existsInDB(target)) {
					if (StringUtils.equalsIgnoreCase(pctx.type, "C3Hypervisor")) {
						String fqdn = pctx.getJsonInput().getString(JobConstants.NODE_SERVER);
						MafDao.updateVmStatus(fqdn, "done");
						/*// enable HV in nova
						boolean result = false;
						PaasResponse r = new PaasResponse("enablec3hypervisor", fqdn, null, null, null);
						if (StringUtils.equals(MafDao.getDisableStatus(fqdn), "enabled")) {
							result = PhantomManager.getInstance().enableHypervisor(r, "Rescheduled maintenance", fqdn,
									false, false, false, false, false, true);
						} else {
							result = PhantomManager.getInstance().enableHypervisor(r, "Rescheduled maintenance", fqdn,
									false, false, false, false, false, false);
						}
						if (result) {
							pctx.changeJobData(JobStatusEnum.EXECUTING, "EnableC3Hypervisor job initiated on fqdn: "
									+ fqdn + ". Phantom Job id: " + r.getId());
						}*/
					}

					MafDao.rescheduleNode(target, "rescheduled", pctx.getJobId().toString(), reason);
					pctx.changeJobData(JobStatusEnum.EXECUTING, "Canceled the maintenance, please reschedule it");
				}
				DoneTask task = new DoneTask();
				task.execute(pctx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(pctx);
				if (pctx.hasNodeServer()) {
					MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
							MessagingManager.TYPE.SERVER, pctx.getNodeServer(),
							pctx.describe(true, new String[] { JobConstants.COMPUTETYPE, JobConstants.FORCE }),
							pctx.getJobStateData().getOwner());
				}
			}

			public Entity describe() {
				return DoneTask.describe();
			}
		},
		ERROR(140) {
			public void process(BMMaintenanceContext pctx) throws Exception {
				ErrorTask task = new ErrorTask();
				task.execute(pctx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(pctx);
				String target = pctx.getJsonInput().getString(JobConstants.TARGETS);
				if (existsInDB(target)) {
					MafDao.updateNodeStatus(target, "failed", pctx.getJobId().toString());
					MafDao.disableNode(target, "failed");
					if (StringUtils.equalsIgnoreCase(pctx.type, "C3Hypervisor")) {
						MafDao.updateVmStatus(pctx.getJsonInput().getString(JobConstants.NODE_SERVER), "done");
					}
				}
				if (pctx.hasNodeServer()) {
					MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
							MessagingManager.TYPE.SERVER, pctx.getNodeServer(),
							pctx.describe(false, new String[] { JobConstants.COMPUTETYPE, JobConstants.FORCE }),
							pctx.getJobStateData().getOwner());
				}
			}

			public Entity describe() {
				return null;
			}
		},
		CANCELLED(150) {
			public void process(BMMaintenanceContext pctx) throws Exception {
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

	public static boolean existsInDB(String fqdn) throws Exception {
		String findSql = fqdn.startsWith("ASSET")
				? "select * from reparo_maf_nodes where assetid=? and enabled=?"
				: "select * from reparo_maf_nodes where fqdn=? and enabled=?";
		try {
			Boolean exists = executeQuery(findSql, rs -> {
				while (rs.next()) {
					return true;
				}
				return false;
			}, fqdn, "1");
			return Boolean.TRUE.equals(exists);
		} catch (Exception e) {
			LOG.ERROR(BMMaintenanceContext.class, e, "Failure querying host from DB: " + e.getMessage());
			// throw e;
		}
		return false;
	}

	private static String getJobId(String assetid) throws Exception {
		String findSql = "select reparo_job_id from reparo_maf_nodes where assetid=? and enabled=?";
		try {
			return executeQuery(findSql, rs -> {
				String jobid = null;
				while (rs.next()) {
					jobid = rs.getString("reparo_job_id");
				}
				return jobid;
			}, assetid, "1");

		} catch (Exception e) {
			LOG.ERROR(BMMaintenanceContext.class, e, "Failure querying job id from DB: " + e.getMessage());
			throw e;
		}
	}

	private static <T> T executeQuery(String sql, ResultSetHandler<T> handler, Object... params) {
		return DBAccess.query(handler, sql, params);
	}
}