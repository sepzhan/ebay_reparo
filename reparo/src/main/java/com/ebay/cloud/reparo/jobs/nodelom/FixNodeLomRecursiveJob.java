package com.ebay.cloud.reparo.jobs.nodelom;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

public class FixNodeLomRecursiveJob implements SchedulerJob  {
    private static SchedulerManager s_scheduler = SchedulerManager.getInstance();

	@Override
	public void execute(ExecutionContext ctx) throws JobException {
		FixNodeLomRecursiveContext fnlCtx;
		 try {
			 fnlCtx = new FixNodeLomRecursiveContext(ctx, s_scheduler);
	        } catch (final Exception e) {
	            throw new JobException("Failure initializing Fix Node Lom Recursive Context", e);
	        }
	        
	        fnlCtx.isDone();
	        final FixNodeLomRecursiveContext.FixNodeLomRecursiveAPI s = fnlCtx.getCurrentStage();
	        try {
	            if (fnlCtx.isLongRunning()) {
	                throw new Exception("Reparo max stages (" + 
	                    PaasContext.getIntProperty("job.maxStages", 30) +
	                    ") exceeded. Runaway job terminated.");
	            }
	            s.process(fnlCtx);
	        } catch (final Exception e) {
	            LOG.ERROR(this, e, "Fix Node Lom Recursive Job unexpected exception occurred");
	            final JobStateData jobStateData = ctx.getJobStateData();

	            try {
	                final JSONObject jsonResult = fnlCtx.getJsonResult();
	                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
	                fnlCtx.setResult(jsonResult);
	            } catch (Exception jex) {
	                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
	            }
	            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
	                "Reparo unexpected exception");
	            if (s != FixNodeLomRecursiveContext.Stage.ERROR) {
	                fnlCtx.setCurrentStage(FixNodeLomRecursiveContext.Stage.ERROR);
	            } else {
	                ctx.setError();
	            }
	        }
	}

	@Override
	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(),
	            DescribeUtils.JOB_TYPE_JOB,
	            FixNodeLomRecursiveContext.Stage.values(),
	            "Fix the Node Lom IP to match the one on DHCP Server recursively.");
	}

}
