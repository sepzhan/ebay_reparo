package com.ebay.cloud.reparo.jobs.bootstrap;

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

public class UnbootstrapJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            UnbootstrapContext.Stage.values(),
            "Initiate a job to unbootstrap one or all assets in the rack.  Check for existing servers on " +
            "assets on the rack and error if they exist.  If rack, change the lifecycle state of the rack to Sunset.  " +
            "Remove assets from cache.  Unregister asset(s): DHCP Rollback, DNS Rollback, Reset ODB attributes, " +
            "wiri attributes removes the relationships sku, HWModel, FQDN, Node::Lom, Interfaces.  " +
            "Clear the resourcecapability attribute.  If rack, clear the faultdomain attribute.  " +
            "Change the lifecycle state of the rack to Decomm.  Update the rack owner to GFS.");
    }

	@Override
	public void execute(ExecutionContext ctx) throws JobException {
	    UnbootstrapContext ubsContext;
		try {
			ubsContext = new UnbootstrapContext(ctx, SchedulerManager.getInstance());
		} catch (final Exception e) {
			throw new JobException("Failure initializing UnbootstrapContext", e);
		}

        // Force into cancel/error stage with isDone check
		ubsContext.isDone();
        final UnbootstrapContext.UnbootstrapAPI s = ubsContext.getCurrentStage();
        try {
            if (ubsContext.isLongRunning()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("job.maxStages", 30) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(ubsContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "Unbootstrap unexpected exception occurred:");
            final JobStateData jobStateData = ctx.getJobStateData();
            try {
                final JSONObject jsonResult = ubsContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ubsContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "Reparo unexpected exception");
            if (s != UnbootstrapContext.Stage.ERROR) {
            	ubsContext.setCurrentStage(UnbootstrapContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
	}
}
