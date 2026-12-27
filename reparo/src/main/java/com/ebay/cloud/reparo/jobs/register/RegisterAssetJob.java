package com.ebay.cloud.reparo.jobs.register;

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

public class RegisterAssetJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            RegisterAssetContext.Stage.values(),
            "Initiate a job to register an asset.  Updates the wiri attributes such as bios, bmc, manufacturer, asset memory, " +
            "product name, disk details, root disk details, raid controllers, processors from payload. Then creates the Interface relationships." +
            "It associates ports to Interfaces using NetDB. Calls fqdn service to create fqdn and associates it to the interface. Creates a" +
            "node lom object. Updates dns and dhcp records. At the end, it updates attributes such as max, used, reserved capacity.");
    }

	@Override
	public void execute(ExecutionContext ctx) throws JobException {
	    RegisterAssetContext registerAssetContext;
		try {
		    registerAssetContext = new RegisterAssetContext(ctx, SchedulerManager.getInstance());
		} catch (final Exception e) {
			throw new JobException("Failure initializing RegisterAssetContext", e);
		}

        // Force into cancel/error stage with isDone check
		registerAssetContext.isDone();
        final RegisterAssetContext.UnregisterAssetAPI s = registerAssetContext.getCurrentStage();
        try {
            if (registerAssetContext.isLongRunning()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("job.maxStages", 30) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(registerAssetContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "RegisterAsset unexpected exception occurred:");
            final JobStateData jobStateData = ctx.getJobStateData();
            try {
                final JSONObject jsonResult = registerAssetContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                registerAssetContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "Reparo unexpected exception");
            if (s != RegisterAssetContext.Stage.ERROR) {
                registerAssetContext.setCurrentStage(RegisterAssetContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
	}
}
