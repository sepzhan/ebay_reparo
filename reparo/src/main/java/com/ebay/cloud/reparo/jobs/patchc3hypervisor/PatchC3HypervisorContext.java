package com.ebay.cloud.reparo.jobs.patchc3hypervisor;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import org.apache.commons.dbutils.ResultSetHandler;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.cronjobs.PatchingSharkJob;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CheckHVHealthTask;
import com.ebay.cloud.reparo.jobs.tasks.CheckPoolsHealthTask;
import com.ebay.cloud.reparo.jobs.tasks.CheckVMStatusTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.ForceVMShutdownTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.LockPaasPoolsTask;
import com.ebay.cloud.reparo.jobs.tasks.PatchC3HypervisorTask;
import com.ebay.cloud.reparo.jobs.tasks.PauseTask;
import com.ebay.cloud.reparo.jobs.tasks.PowercycleHVTask;
import com.ebay.cloud.reparo.jobs.tasks.ProdVMAdminStatusTask;
import com.ebay.cloud.reparo.jobs.tasks.RebootHypervisorTask;
import com.ebay.cloud.reparo.jobs.tasks.ReleasePaasPoolLocksTask;
import com.ebay.cloud.reparo.jobs.tasks.VMLoadBalanceTask;
import com.ebay.cloud.reparo.jobs.tasks.VMShutdownTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateProctorPatchTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateProctorRebootTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateVMPingTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

/**
 * Patch Context and State Machine
 */
public class PatchC3HypervisorContext extends JobContext
{
    public PatchC3HypervisorContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "PatchC3Hypervisor");
    }

    public void setCurrentStage(Stage patchc3Stage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), patchc3Stage));
        m_context.getJobStateData().setJobStage(patchc3Stage.code());
    }

    public Stage getCurrentStage() {
        Stage patchc3Stage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (patchc3Stage == null)
        	patchc3Stage = Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), patchc3Stage));
        return patchc3Stage;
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
    ** PatchC3Hypervisor State Machine
    */
    public interface PatchC3HypervisorAPI extends JobStage {
        void process(PatchC3HypervisorContext pctx) throws Exception;
    }

    public enum Stage implements PatchC3HypervisorAPI {
        INITIAL(10) {
            public void process(PatchC3HypervisorContext pctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {
                        pctx.setCurrentStage(Stage.CHECK_HV_HEALTH);
                    }
                } else {
                    pctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
        },
        CHECK_HV_HEALTH(20) {
            public void process(PatchC3HypervisorContext pctx) throws Exception {
                CheckHVHealthTask ctask= new CheckHVHealthTask();
                if (ctask.execute(pctx)) {
                    if (!pctx.isDone()) {
                    	String target = pctx.getJsonInput().getString(JobConstants.TARGETS);
                        if(existsInDB(target) && !StringUtils.equalsIgnoreCase(getJobId(target), pctx.getJobId().toString())) {
                        	PatchingSharkJob.updateNodeStatus(target, "inprogress", pctx.getJobId().toString());
                        }
                        pctx.setCurrentStage(Stage.CHECK_VM_STATUS);
                    }
                } else {
                    pctx.setCurrentStage(Stage.RESCHEDULE);
                }
            }
            public Entity describe() {
                return CheckHVHealthTask.describe();
            }
        },
        CHECK_VM_STATUS(30) {
        	public void process(PatchC3HypervisorContext pctx) throws Exception {
                CheckVMStatusTask task = new CheckVMStatusTask();
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {
                        pctx.setCurrentStage(Stage.CHECK_POOLS_HEALTH);
                    }
                } else {
                    pctx.setCurrentStage(Stage.RESCHEDULE);
                }
            }
            public Entity describe() {
                return CheckVMStatusTask.describe();
            }
        },
        CHECK_POOLS_HEALTH(32) {
        	public void process(PatchC3HypervisorContext pctx) throws Exception {
                CheckPoolsHealthTask task = new CheckPoolsHealthTask();
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {
                        pctx.setCurrentStage(Stage.LOCK_PAAS_POOLS);
                    }
                } else {
                    pctx.setCurrentStage(Stage.RESCHEDULE);
                }
            }
            public Entity describe() {
                return CheckPoolsHealthTask.describe();
            }
        },
        LOCK_PAAS_POOLS(35) {
        	public void process(PatchC3HypervisorContext pctx) throws Exception {
                LockPaasPoolsTask task = new LockPaasPoolsTask();
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {
                        pctx.setCurrentStage(Stage.VM_ADMIN_STATUS_SACHECK);
                    }
                } else {
                    pctx.setCurrentStage(Stage.RESCHEDULE);
                }
            }
            public Entity describe() {
                return LockPaasPoolsTask.describe();
            }
        },
        VM_ADMIN_STATUS_SACHECK(38) {
        	public void process(PatchC3HypervisorContext pctx) throws Exception {
                ProdVMAdminStatusTask task = new ProdVMAdminStatusTask("SACHECK");
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {
                        pctx.setCurrentStage(Stage.DISABLE_VMS);
                    }
                } else {
                    pctx.setCurrentStage(Stage.RELEASE_PAAS_POOLS);
                }
            }
            public Entity describe() {
            		return DescribeUtils.describeStage("ProdVMAdminStatusTask", Entity.CMS_SERVICE, "Reset the admin status to SACHECK for all prod VMs");
            }
        },
        DISABLE_VMS(40) {
        	public void process(PatchC3HypervisorContext pctx) throws Exception {
                VMLoadBalanceTask task = new VMLoadBalanceTask(false);
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {
                        pctx.setCurrentStage(Stage.SHUTDOWN_VMS);
                    }
                } else {
                	pctx.setCurrentStage(Stage.RELEASE_PAAS_POOLS);
                }
            }
            public Entity describe() {
                return DescribeUtils.describeStage("VMLoadBalanceTask", Entity.LB_SERVICE, "Disable pooled production VMs in LB.");
            }
        },
        /*DISABLE_HV(50) {
        	public void process(PatchC3HypervisorContext pctx) throws Exception {
                PhantomActionHVTask task = new PhantomActionHVTask("Disable");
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
                return DescribeUtils.describeStage("PhantomActionHVTask", Entity.PHANTOM_SERVICE, "Disable HV");
            }
        }, 
        VALIDATE_DISABLE_HV(55) {
        	public void process(PatchC3HypervisorContext pctx) throws Exception {
                ValidatePhantomActionHVTask task = new ValidatePhantomActionHVTask();
                JobConstants.TASKSTATUS status = task.execute(pctx);
                switch (status) {
                    case COMPLETED:
                        if (!pctx.isDone()) {
                            pctx.setCurrentStage(Stage.SHUTDOWN_VMS);
                        }
                        break;
                    case ERROR: case TIMEOUT:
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
                return ValidatePhantomActionHVTask.describe();
            }
        },*/
        SHUTDOWN_VMS(60) {
        	public void process(PatchC3HypervisorContext pctx) throws Exception {
                VMShutdownTask task = new VMShutdownTask();
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {
                    	pctx.delayJob(PaasContext.getIntProperty("vm.statuschangedcheck.delay", 20));
                        pctx.setCurrentStage(PATCH_C3_HYPERVISOR);
                    }
                } else {
                	String target = pctx.getJsonInput().getString(JobConstants.TARGETS);
                    if(existsInDB(target)) {
                    	PatchingDao.rescheduleNode(target, "rescheduled", pctx.getJobId().toString(), "VM shutdown remote command execution failed");
                    }
                    pctx.setCurrentStage(Stage.ENABLE_VMS);
                }
            }
            public Entity describe() {
                return VMShutdownTask.describe();
            }
        },
        PATCH_C3_HYPERVISOR(70) {
            public void process(PatchC3HypervisorContext pctx) throws Exception {
                PatchC3HypervisorTask task = new PatchC3HypervisorTask();
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {
                    	pctx.delayJob(PaasContext.getIntProperty("proctor.hv.patch.delay", 20));
                        pctx.setCurrentStage(VALIDATE_PATCH_C3_HYPERVISOR);
                    }
                } else {
                	pctx.setCurrentStage(Stage.REBOOT_HYPERVISOR);
                	PauseTask ptask = new PauseTask(JobConstants.STAGE_HV_REBOOT);
                    ptask.execute(pctx);
                }
            }
            public Entity describe() {
                return PatchC3HypervisorTask.describe();
               
            }
        },
        VALIDATE_PATCH_C3_HYPERVISOR(75) {
            public void process(PatchC3HypervisorContext pctx) throws Exception {
                ValidateProctorPatchTask task = new ValidateProctorPatchTask("C3Hypervisor");
                JobConstants.TASKSTATUS status = task.execute(pctx);
                switch (status) {
                    case COMPLETED:
                        if (!pctx.isDone()) {
                            pctx.setCurrentStage(Stage.FORCE_VM_SHUTDOWN);
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!pctx.isDone()) {
                        	pctx.setCurrentStage(Stage.FORCE_VM_SHUTDOWN);
                        	PauseTask ptask = new PauseTask(JobConstants.STAGE_FORCE_VM_SHUTDOWN);
                            ptask.execute(pctx);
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
                            pctx.setCurrentStage(Stage.VALIDATE_PATCH_C3_HYPERVISOR);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                return ValidateProctorPatchTask.describe();
            }
        },
		FORCE_VM_SHUTDOWN(78) {
			public void process(PatchC3HypervisorContext pctx) throws Exception {
				ForceVMShutdownTask task = new ForceVMShutdownTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(REBOOT_HYPERVISOR);
					}
				} else {
					pctx.setCurrentStage(Stage.REBOOT_HYPERVISOR);
					PauseTask ptask = new PauseTask(JobConstants.STAGE_HV_REBOOT);
					ptask.execute(pctx);
				}
			}
			public Entity describe() {
				return ForceVMShutdownTask.describe();

			}
		},
        REBOOT_HYPERVISOR(80) {
            public void process(PatchC3HypervisorContext pctx) throws Exception {
                RebootHypervisorTask task = new RebootHypervisorTask();
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {
                    	pctx.setCurrentStage(VALIDATE_REBOOT_HYPERVISOR);
                    }
                } else {
                    pctx.setCurrentStage(Stage.POWERCYCLE);
                }
            }
            public Entity describe() {
                return RebootHypervisorTask.describe();
               
            }
        },
        VALIDATE_REBOOT_HYPERVISOR(85) {
            public void process(PatchC3HypervisorContext pctx) throws Exception {
                ValidateProctorRebootTask task = new ValidateProctorRebootTask();
                if(task.execute(pctx)) {
                	if (!pctx.isDone()) {
                		pctx.delayJob(PaasContext.getIntProperty("proctor.post.reboot.delay", 30));
                        pctx.setCurrentStage(Stage.VALIDATE_VM_PING);
                    }
                } else {
                    pctx.setCurrentStage(Stage.POWERCYCLE);
                } 
            }
            public Entity describe() {
                return ValidateProctorRebootTask.describe();
            }
        },
        POWERCYCLE(90) {
        	public void process(PatchC3HypervisorContext pctx) throws Exception {
            	PowercycleHVTask task = new PowercycleHVTask();
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {
                    	pctx.delayJob(PaasContext.getIntProperty("proctor.post.reboot.delay", 30));
                        pctx.setCurrentStage(Stage.VALIDATE_VM_PING);
                    }
                } else {
                	pctx.setCurrentStage(Stage.VALIDATE_VM_PING);
                	PauseTask ptask = new PauseTask("STAGE_VM_PING_CHECK");
                    ptask.execute(pctx);
                }
            }
            public Entity describe() {
                return PowercycleHVTask.describe();
            }
        },
        VALIDATE_VM_PING(95) {
        	public void process(PatchC3HypervisorContext pctx) throws Exception {
            	ValidateVMPingTask task = new ValidateVMPingTask();
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {
                    	pctx.delayJob(PaasContext.getIntProperty("nova.vm.statuschangedcheck.delay", 20));
                        pctx.setCurrentStage(Stage.ENABLE_VMS);
                    }
                } else {
                	pctx.setCurrentStage(Stage.VALIDATE_VM_PING);
                	PauseTask ptask = new PauseTask("STAGE_VM_PING_CHECK");
                    ptask.execute(pctx);
                }
            }
            public Entity describe() {
                return ValidateVMPingTask.describe();
            }
        },
        ENABLE_VMS(100) {
        	public void process(PatchC3HypervisorContext pctx) throws Exception {
                VMLoadBalanceTask task = new VMLoadBalanceTask(true);
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {
                        pctx.setCurrentStage(Stage.RELEASE_PAAS_POOLS);
                    }
                } else {
                	pctx.setCurrentStage(Stage.RELEASE_PAAS_POOLS);
                }
            }
            public Entity describe() {
                return DescribeUtils.describeStage("VMLoadBalanceTask", Entity.LB_SERVICE, "Enable pooled production VMs in LB.");
            }
        },
        RELEASE_PAAS_POOLS(102) {
        	public void process(PatchC3HypervisorContext pctx) throws Exception {
                ReleasePaasPoolLocksTask task = new ReleasePaasPoolLocksTask();
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {
                        pctx.setCurrentStage(Stage.VM_ADMIN_STATUS_NORMAL);
                    }
                } else {
                    pctx.setCurrentStage(Stage.VM_ADMIN_STATUS_NORMAL);
                }
            }
            public Entity describe() {
                return ReleasePaasPoolLocksTask.describe();
            }
        },
        VM_ADMIN_STATUS_NORMAL(103) {
        	public void process(PatchC3HypervisorContext pctx) throws Exception {
            	ProdVMAdminStatusTask task = new ProdVMAdminStatusTask("NORMAL");
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {
                        pctx.setCurrentStage(Stage.DONE);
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
        	public void process(PatchC3HypervisorContext pctx) throws Exception {
                PhantomActionHVTask task = new PhantomActionHVTask("Enable");
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {
                    	pctx.delayJob(PaasContext.getIntProperty("phantom.job.delay", 30));
						pctx.setCurrentStage(Stage.VALIDATE_ENABLE_HV);
                    }
                } else {
                	pctx.setCurrentStage(Stage.ENABLE_HV);
                	PauseTask ptask = new PauseTask(JobConstants.ENABLE_C3_HYPERVISOR);
                    ptask.execute(pctx);
                }
            }
            public Entity describe() {
                return DescribeUtils.describeStage("PhantomActionHVTask", Entity.PHANTOM_SERVICE, "Enable HV");
            }
        }, 
        VALIDATE_ENABLE_HV(110) {
        	public void process(PatchC3HypervisorContext pctx) throws Exception {
                ValidatePhantomActionHVTask task = new ValidatePhantomActionHVTask();
                JobConstants.TASKSTATUS status = task.execute(pctx);
                switch (status) {
                    case COMPLETED:
                        if (!pctx.isDone()) {
                            pctx.setCurrentStage(Stage.DONE);
                        }
                        break;
                    case ERROR: case TIMEOUT:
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
                return ValidatePhantomActionHVTask.describe();
            }
        },*/
        CANCEL_PENDING(125) {
            public void process(PatchC3HypervisorContext pctx) throws Exception {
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
            public void process(PatchC3HypervisorContext pctx) throws Exception {
                DoneTask task = new DoneTask();
                task.execute(pctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(pctx);
                String target = pctx.getJsonInput().getString(JobConstants.TARGETS);
                if (existsInDB(target)) {
                	String status = PatchingDao.getStatus(target);
                	if (StringUtils.equals(status, "inprogress") || StringUtils.equals(status, "paused")) {
                		PatchingSharkJob.updateNodeStatus(target, "completed", pctx.getJobId().toString());
                		PatchingDao.disableNode(target, "completed");
                	}
                	PatchingDao.updateVmStatus(target, "done");
                }
                if (pctx.hasNodeServer()) {
                    MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                        MessagingManager.TYPE.SERVER, pctx.getNodeServer(),
                        pctx.describe(true, new String[]{JobConstants.COMPUTETYPE,
                            JobConstants.FORCE}),
                        pctx.getJobStateData().getOwner());
                }
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        RESCHEDULE(135) {
            public void process(PatchC3HypervisorContext pctx) throws Exception {
            	String target = pctx.getJsonInput().getString(JobConstants.TARGETS);
            	JSONObject jsonResult = pctx.getJsonResult();
            	String reason = jsonResult.containsKey(JobConstants.RESCHEDULE_REASON) ? jsonResult.getString(JobConstants.RESCHEDULE_REASON) : "";
                if(existsInDB(target)) {
                	PatchingDao.updateVmStatus(target, "done");
                	/*// enable HV in nova
                	boolean result = false;
                	PaasResponse r = new PaasResponse("enablec3hypervisor", target, null, null, null);
                	if (StringUtils.equals(PatchingDao.getDisableStatus(target), "enabled")) {
                		result = PhantomManager.getInstance().enableHypervisor(r, "Rescheduled patching", target, false, false, false, false, false, true);
                	} else {
                		result = PhantomManager.getInstance().enableHypervisor(r, "Rescheduled patching", target, false, false, false, false, false, false);
                	}
                	if (result) {
                		pctx.changeJobData(JobStatusEnum.EXECUTING, "EnableC3Hypervisor job initiated on fqdn: " + target + ". Phantom Job id: " + r.getId());
                	}*/
                	
                	String status = "rescheduled";
                /*	if(StringUtils.startsWith(reason, "Pronto")) {
                		status = "rescheduled_first";
                	}*/
                	PatchingDao.rescheduleNode(target, status, pctx.getJobId().toString(), reason);
                	pctx.changeJobData(JobStatusEnum.EXECUTING, "Rescheduled the hypervisor maintenance");
                }
                DoneTask task = new DoneTask();
                task.execute(pctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(pctx);
                if (pctx.hasNodeServer()) {
                    MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                        MessagingManager.TYPE.SERVER, pctx.getNodeServer(),
                        pctx.describe(true, new String[]{JobConstants.COMPUTETYPE,
                            JobConstants.FORCE}),
                        pctx.getJobStateData().getOwner());
                }
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(140) {
            public void process(PatchC3HypervisorContext pctx) throws Exception {
                ErrorTask task = new ErrorTask();
                task.execute(pctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(pctx);
                String target = pctx.getJsonInput().getString(JobConstants.TARGETS);
                if(existsInDB(target)) {
                	PatchingSharkJob.updateNodeStatus(target, "failed", pctx.getJobId().toString());
                	//PatchingDao.disableNode(target, "failed");
                	PatchingDao.updateVmStatus(target, "done");
                }
                if (pctx.hasNodeServer()) {
                    MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                        MessagingManager.TYPE.SERVER, pctx.getNodeServer(),
                        pctx.describe(false, new String[]{JobConstants.COMPUTETYPE, 
                            JobConstants.FORCE}),
                        pctx.getJobStateData().getOwner());
                }
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(150) {
            public void process(PatchC3HypervisorContext pctx) throws Exception {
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
		String findSql="select * from reparo_maintenance_nodes where fqdn=? and enabled=?";
		try {
      Boolean exists = DBAccess.query(rs -> rs.next(), findSql, fqdn, "1");
      return Boolean.TRUE.equals(exists);
		} catch(Exception e) {
			LOG.ERROR(PatchC3HypervisorContext.class, e, "Failure querying host from DB: "+e.getMessage());
			throw e;
		}
	}
    
    private static String getJobId(String fqdn) throws Exception {
		String findSql="select job_id from reparo_maintenance_nodes where fqdn=? and enabled=?";
		try {
      return DBAccess.query(lastString("job_id"), findSql, fqdn, "1");
			
		} catch(Exception e) {
			LOG.ERROR(PatchC3HypervisorContext.class, e, "Failure querying job id from DB: "+e.getMessage());
			throw e;
		}
	}

  private static ResultSetHandler<String> lastString(String columnName) {
    return rs -> {
      String value = null;
      while (rs.next()) {
        value = rs.getString(columnName);
      }
      return value;
    };
  }
}
