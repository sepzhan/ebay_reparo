package com.ebay.cloud.reparo.jobs.maf.sharkactions;

import net.sf.json.JSONObject;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.delos.DelosManager;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import org.apache.commons.lang.StringUtils;

public class RecomHadoopTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.RecomHadoopTask",
			"Execute MAF RecomHadoopTask Task");

	public static Entity describe() {
		return DescribeUtils.describeStage("RecomHadoopTask", Entity.JOB_SERVICE,
				"Execute MAF RecomHadoopTask Task.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		JSONObject jsonResult = ctx.getJsonResult();
		JSONObject jsonInput = ctx.getJsonInput();
		
		try {
			rt.start();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_RECOM_HADOOP);
			jsonResult.put(JobConstants.ID, jsonInput.getString(JobConstants.ID));
			ctx.setResult(jsonResult);
			
			HashMap<String, List<String>> jobs = MafDao.getCompletedHadoopAssets();
			if (jobs.size() > 0 ) {
				for (Map.Entry<String, List<String>> entry : jobs.entrySet()) {
					String jobid = entry.getKey();
					Entity ejob = MafDao.getJobDetails(jobid);
					String jname = ejob.get("name");
					List<String> recomList = entry.getValue();
					DelosManager delos = DelosManager.getInstance();
					String[] assetArr =  recomList.toArray(new String[recomList.size()]);
					Entity dres = delos.execute("recom", jobid, ctx.getJobStateData().getOwner(), jname + " completed", assetArr);
					if (dres.contains("success") && StringUtils.equalsIgnoreCase(dres.get("success"), "true")) {
						for (String assetid : recomList) {
							MafDao.updateRecomStatus(assetid);
						}
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Triggered hadoop recom request for MAF job " + jobid + ": " + recomList);
					} else {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Hadoop recom request failed for MAF job " + jobid + ": " + recomList + ": " + (dres.contains("message") ? dres.get("message") : ""));
						//notify hadoop team
						String to = PaasContext.getProperty("ctx.mail.maf.hadoop.notify.to", "DL-eBay-Hadoop-Services-Alerts@ebay.com");
						String cc = PaasContext.getProperty("ctx.mail.maf.notify.to");
						String subject = "Hadoop Recom Failure Notification";
						String description = "MAF planned maintenance completed, but recom request failed for MAF job " + jobid + ": " + recomList + ". Reason: " + (dres.contains("message") ? dres.get("message") : "");
						EmailNotify.notifyHadoopRecomFailure(subject, description, to, cc);
					}
				}
			}
			return true;
            
        } catch (Exception xe) {
            String msg = "Exception recommissioning hadoop assets.";
            LOG.ERROR(this, xe, msg);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, xe, msg);
            return false;
        } finally {
            rt.stop();
        }
    }
	
}
