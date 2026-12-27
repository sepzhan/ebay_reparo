package com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.Date;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobMap;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;

/**
 * TestComputeCleanup:  Cleans up all the test computes that Reparo created.
 */
public class TestComputeCleanupSharkJob extends CronJob implements SchedulerJob {

    private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
    public static final String OWNER = "TestComputeCleanupSharkJob";
    
    // Used with unit tests only!
    public static void setScheduler(SchedulerManager scheduler) {
        s_scheduler = scheduler;
    }

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_SHARK,
            null,
            "Go through all the test environments that reparo created and see if any compute is not cleanedup. " +
            "If any compute remains after 24 hours, this job cleanup. Max jobs run by this shark is " +
            PaasContext.getProperty("job.TestComputeCleanup.maxJobs") +
            ". " + PaasContext.getProperty("job.TestComputeCleanup.describe"));
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        CronContext cronContext;
        try {
            cronContext = new CronContext(ctx, s_scheduler);
        } catch (final Exception e) {
            throw new JobException("Failure initializing CronContext", e);
        }

        if (!isValid(ctx, cronContext, JobsCronManager.JOB_TESTCOMPUTECLEANUP)) {
            return;
        }

        if (!PaasContext.isHealthy() || PaasContext.isSiteOutage()) {
             LOG.WARN(this,
                "TestComputeCleanup Shark NOT PERFORMING tasks.  Reparo is not healthy or a site outage is in effect.");
            return;
        }

        final JSONObject jsonResult = cronContext.getJsonResult();
        final long curTime = (new Date()).getTime() / 1000;
        jsonResult.put(JobConstants.START_TIME, curTime);

        int totalCleanup = 0;
        JobMap jmap = new JobMap(JobMap.FILTER.JOBNAME, "DeletecomputeJob");
        int maxJobs = PaasContext.getIntProperty("job.TestComputeCleanup.maxJobs", 6);
        try {
            StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
            EntityResult result = stateApp.environmentCleanup("@label=~\"^test-reparo\" or @label=\"reparo-validate-prod\"");
            for (Entity entity : result.getResult()) {
                String created = entity.get(StateConstants.CREATED);
                int duration = DateUtil.daysBefore(created);
                if (duration > PaasContext.getIntProperty("job.TestComputeCleanup.duration", 2)) {   
                    int tries = jmap.getJobAttempts(entity.getName());
                    if (tries > 0) {
                        LOG.DEBUG(this, "Skipping VM: " + entity.getName() + " " + 
                            tries + " delete operations attempted in past week");
                        continue;
                    }
                    
                    LOG.DEBUG(this, "TestComputeCleanup VM [" + duration + "]: " + entity.getName());
                    EntityResponse r = new EntityResponse("TestComputeCleanupShark", entity.getName(), null, null, null);
                    r.setUser(OWNER);
                    EntityResult computeResult = stateApp.computesOnEnvironment(entity.getName());
                    if (computeResult != null && computeResult.getTotalNum() > 0) {
                        for (Entity computeEntity : computeResult.getResult()) {
                            totalCleanup++;                            
                            JobsManager.getInstance().deletecompute(r, 
                                computeEntity.get(StateConstants.ASSETID), 
                                computeEntity.get(StateConstants.RACKID), 
                                computeEntity.get(StateConstants.IPADDRESS), 
                                null, null, null, false, false, null, null, null, 
                                "Cleanup of test compute created by reparo", false, false, null); 
                            if (r.getStatus().getStatusCode() == PaasStatus.OK) {
                                LOG.INFO(this, "Cleanup Compute " + computeEntity.getName() + 
                                    " scheduled: " + r.getId());
                            } else {
                                LOG.INFO(this, "Cleanup Compute " + computeEntity.getName() + 
                                    " failed: " + r.getStatus().getMessage());
                            }
                        }
                    } else {
                        String enviLbl = entity.get(StateConstants.LABEL);
                        String[] enviArr = enviLbl.split("-");
                        if (enviArr.length == 3 && enviArr[2].contains("ASSET")) {
                            totalCleanup++;
                            if (IaasManager.getInstance().deleteEnvironment(r, enviArr[2], enviLbl)) {
                                LOG.INFO(this, "Cleanup Compute " + entity.getName() + 
                                        " scheduled: " + r.getId());
                            }
                        }                       
                    }
                    if (totalCleanup >= maxJobs) {
                        break;
                    }
                    continue;
                }
            }
        } catch (Exception je) {
            LOG.ERROR(this, je, "Cleanup compute failed: " + je.getMessage());
        }
        
        cronContext.setResult(jsonResult);
        LOG.INFO(this, "TestComputeCleanupShark fired, " + totalCleanup + " computes cleanup. ");
	}
}
