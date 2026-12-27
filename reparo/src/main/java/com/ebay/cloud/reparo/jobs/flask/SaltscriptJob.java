package com.ebay.cloud.reparo.jobs.flask;

import org.apache.commons.lang.StringUtils;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;


public class SaltscriptJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            FlaskScriptContext.Stage.values(),
            "Execute a flask command against the mini os.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        FlaskScriptContext flaskContext;
        try {
            flaskContext = new FlaskScriptContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing FlaskScriptContext", e);
        }

        // Force into cancel/error stage with isDone check
        flaskContext.isDone();
        final FlaskScriptContext.FlaskScriptAPI s = flaskContext.getCurrentStage();
        boolean skipMaxStageCheck = false;
        try{
        	String targets = flaskContext.getJsonInput().getString(JobConstants.TARGETS);
        	if(targets!=null && StringUtils.split(targets).length>2){
        		skipMaxStageCheck = true;
        	}
        }catch(Exception ignore){}
        try {
            if (flaskContext.isLongRunning() && !skipMaxStageCheck) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("job.maxStages", 30) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(flaskContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "FlaskScriptContext job unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();

            try {
                final JSONObject jsonResult = flaskContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                flaskContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "Reparo unexpected exception");
            if (s != FlaskScriptContext.Stage.ERROR) {
                flaskContext.setCurrentStage(FlaskScriptContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
