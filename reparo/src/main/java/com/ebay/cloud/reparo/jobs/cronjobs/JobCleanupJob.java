package com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.Calendar;
import java.util.List;

import org.apache.commons.lang3.StringUtils;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.JobsResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.BaseJobDo;
import com.ebay.cloud.reparo.db.mongo.MongoBaseJobDAO;
import com.ebay.cloud.reparo.db.mongo.MongoReparoJobDAO;
import com.ebay.cloud.reparo.db.mongo.ReparoJobDo;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.v1.common.types.ExecutionStatus;

/**
 * Job Cleanup:  Cancel jobs older than 4 days.
 */
public class JobCleanupJob extends CronJob implements SchedulerJob {
    private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
    private static JobsManager s_jobsManager = JobsManager.getInstance();

    private final static int LIMIT = 10000;
    private final static JobStatusEnum[] CLEANUP_STATUS = { JobStatusEnum.SUBMITTED,
        JobStatusEnum.EXECUTING, JobStatusEnum.PAUSED };
    public static final String OWNER = "JobCleanupShark";


    // Used with unit tests only!
    public static void setScheduler(SchedulerManager scheduler) {
        s_scheduler = scheduler;
    }

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_SHARK,
            null,
            "Kill all jobs that are still found to be running after " +
            PaasContext.getProperty("job.JobCleanup.maxSec") + " seconds. " +
            PaasContext.getProperty("job.JobCleanup.describe"));
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        CronContext cronContext;
        try {
            cronContext = new CronContext(ctx, s_scheduler);
        } catch (final Exception e) {
            throw new JobException("Failure initializing CronContext", e);
        }

        if (!isValid(ctx, cronContext, JobsCronManager.JOB_CLEANUP)) {
            return;
        }


        Calendar c = Calendar.getInstance();
        c.add(Calendar.SECOND, -PaasContext.getIntProperty("job.JobCleanup.maxSec", 345600));
        long beforeTime = c.getTime().getTime();

        int cancelled = 0;
        StringBuffer buf = new StringBuffer();
        for (JobStatusEnum status : CLEANUP_STATUS) {
            try {
                int skip = 0;
                boolean done = false;
                do {
                    final SchedulerManager.JobsListFilter filter = new SchedulerManager.JobsListFilter();
                    filter.level = SchedulerManager.StatusDetailLevel.JOB_SUMMARY;
                    filter.skip = skip;
                    filter.limit = LIMIT;
                    filter.jobStatus = status;
                    //filter.postLimit = true;
                    List<JobStatusDetails> jobDetails = s_scheduler.listJobs(filter);
                    if (jobDetails == null || jobDetails.size() < LIMIT) {
                        done = true;
                    }

                    if (jobDetails != null) {
                        skip += LIMIT;
                        for (JobStatusDetails jobDetail : jobDetails) {
                        	try {
                        		ReparoJobDo reparoJobDo = MongoReparoJobDAO.getInstance().findByJobId(jobDetail.getId().toString());
            					String jobStatus = reparoJobDo.getJobStatus();					
            					if (StringUtils.equalsIgnoreCase(jobStatus, JobStatusEnum.COMPLETED.name()) || StringUtils.equalsIgnoreCase(jobStatus, JobStatusEnum.ERROR.name()) || StringUtils.equalsIgnoreCase(jobStatus, JobStatusEnum.CANCELLED.name()) || StringUtils.equalsIgnoreCase(jobStatus, JobStatusEnum.CANCEL_IN_PROGRESS.name())) {
            						LOG.INFO(this, "base job status mismatch found>>>"+reparoJobDo.getJobId()+">>>"+jobStatus);
            						BaseJobDo result = MongoBaseJobDAO.getInstance().findJobAndModify(reparoJobDo.getJobId(), "jobStatus",
            								jobStatus);
            						if(result!=null && StringUtils.equalsIgnoreCase(result.getJobStatus(), jobStatus)) {
            							LOG.INFO(this, "clean shark base job status modification succeed>>>"+reparoJobDo.getJobId()+">>>"+jobStatus);
            						}else {
            							LOG.INFO(this, "clean shark base job status modification failed>>>"+reparoJobDo.getJobId()+">>>"+jobStatus);
            						}
            					}
//            					else if (!JobsCronManager.OWNER.equals(jobDetail.getOwner()) && !StringUtils.equalsIgnoreCase(jobDetail.getOwner(),"_REPARO_SHARK") && (jobDetail.getCreated().getTime() < beforeTime)) {
//	                                cancelled++;
//	                                LOG.INFO(this, "Cancelling old job from " +
//	                                    jobDetail.getOwner() + " created: " +
//	                                    jobDetail.getCreated() + " status: " +
//	                                    jobDetail.getStatus() + " jobId: " +
//	                                    jobDetail.getId().toString());
//	                                JobsResponse r = new JobsResponse("JobCleanup", 
//	                                    jobDetail.getId().toString(), null, null, null);
//	                                r.setUser(OWNER);
//	                                s_jobsManager.cancel(r);
//	                                if (buf.length() < 900) {
//	                                    buf.append(" ").append(jobDetail.getId().toString());
//	                                }
//	                            }
                        	}catch(Exception ignore) {}
                        }
                    }
                } while (!done);
            } catch (final Exception e) {
                LOG.ERROR(this, e, "Job Cleanup unexpected exception occurred");
            }
        }

        final JSONObject jsonResult = cronContext.getJsonResult();
        jsonResult.put("numCancelled", Integer.toString(cancelled));
        if (buf.length() > 0) {
            jsonResult.put("lastCancelled", buf.toString());
        }
        cronContext.setResult(jsonResult);
        LOG.INFO(this, "JobCleanupJob fired, cancelled: " + cancelled);
    }
}
