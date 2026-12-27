package com.ebay.cloud.reparo.workflow;

import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.network.ConfigureTORsContext.Stage;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;

/***
 * Workflow Job Context for scheduler
 * 
 * @author xingczhang
 *
 */
public class WorkflowJobContext extends JobContext {
	private WorkflowJobContextService workflowJobContextService;

	public WorkflowJobContext(ExecutionContext ctx, SchedulerManager scheduler) throws Exception {
		super(ctx, scheduler, "WorkflowContext");
	}

	public synchronized WorkflowJobContextService getWorkflowJobContextService() {
		if (workflowJobContextService == null) {
			workflowJobContextService = WorkflowJobContextServiceImpl.createWorkflowJobContextService(this);
		}
		return workflowJobContextService;
	}

	public boolean isDone() {
		if (JobStatusEnum.CANCEL_IN_PROGRESS.equals(getJobStatus())
				&& (m_context.getJobStateData().getJobStage() != Stage.DONE.code())
				&& (m_context.getJobStateData().getJobStage() != Stage.ERROR.code())
				&& (m_context.getJobStateData().getJobStage() != Stage.CANCELLED.code())) {
			return true;
		} else if (JobStatusEnum.ERROR.equals(getJobStatus())) {
			return true;
		} else if (JobStatusEnum.CANCELLED.equals(getJobStatus())) {
			return true;
		}
		return false;
	}
}
