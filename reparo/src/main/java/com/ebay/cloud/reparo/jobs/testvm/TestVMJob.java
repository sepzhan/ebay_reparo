package com.ebay.cloud.reparo.jobs.testvm;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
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


public class TestVMJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            TestVMContext.Stage.values(),
            "Create and then delete a test compute on the ESX server.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        ctx.getJobStateData().changeJobData(JobStatusEnum.ERROR, null, "this job is disabled");
        ctx.setError();
        // TestVMContext testVMContext;
        // try {
        //     testVMContext = new TestVMContext(ctx, SchedulerManager.getInstance());
        // } catch (final Exception e) {
        //     throw new JobException("Failure initializing TestVMContext", e);
        // }
        // testVMContext.isDone();
        // final TestVMContext.TestVMAPI s = testVMContext.getCurrentStage();
        // try {
        //     if (testVMContext.isLongRunning()) {
        //         throw new Exception("Reparo max stages (" + 
        //             PaasContext.getIntProperty("job.maxStages", 30) +
        //             ") exceeded. Runaway job terminated.");
        //     }
        //     s.process(testVMContext);
        // } catch (final Exception e) {
        //     LOG.ERROR(this, e, "TestVM job unexpected exception occurred");
        //     final JobStateData jobStateData = ctx.getJobStateData();
        //     try {
        //         final JSONObject jsonResult = testVMContext.getJsonResult();
        //         jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
        //         testVMContext.setResult(jsonResult);
        //     } catch (Exception jex) {
        //         LOG.ERROR(this, jex, "Failure setting reason (internal error)");
        //     }
        //     jobStateData.changeJobData(JobStatusEnum.ERROR, e,
        //         "Reparo unexpected exception");
        //     if (s != TestVMContext.Stage.ERROR) {
        //         testVMContext.setCurrentStage(TestVMContext.Stage.ERROR);
        //     } else {
        //         ctx.setError();
        //     }
        // }
        return;
    }
}
