package com.ebay.cloud.reparo.jobs.tasks;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.sf.json.JSONObject;

import com.ebay.cloud.cms.typsafe.service.CMSClientContext;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.cms.CMSClient;
import com.ebay.cloud.reparo.cmscleanup.CMSCleanupDao;
import com.ebay.cloud.reparo.cmscleanup.UserDays;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.dns.DnsClient;
import com.ebay.cloud.reparo.dns.PtrRecord;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao;
import com.ebay.cloud.reparo.lbms.LbmsManager;
import com.ebay.cloud.reparo.lbms.LbmsRest;
import com.ebay.cloud.reparo.paas.PaasManager;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

import org.apache.commons.lang.StringUtils;

public class CleanupDeleteDnsTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.CleanupDeleteDns",
			"Delete DNS entry for the given compute.");

	public static Entity describe() {
		return DescribeUtils.describeStage("CleanupDeleteDnsTask", Entity.UDNS_SERVICE,
				"Delete DNS entry for the given compute through UDNS APIs.");
	}

	public boolean execute(JobContext ctx) throws Exception {

		RollingTimer rt = Task.copy();
		final JSONObject jsonInput = ctx.getJsonInput();
		final JSONObject jsonResult = ctx.getJsonResult();
		boolean res = false;
		String dnsExist = jsonResult.getString("dns_exist");
		try {
			rt.start();
			if (StringUtils.equalsIgnoreCase(dnsExist, "exist")) {
				String ip = jsonInput.getString(JobConstants.NODE_SERVER_IP);
				jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_DELETE_DNS);
				String user = jsonInput.getString(JobConstants.JOB_OWNER);
				String fqdn = jsonResult.getString("fqdn");
				
				res = DnsClient.getInstance().removeDns(fqdn, ip);
	        	if(res) {
	        		res = res & DnsClient.getInstance().removeDnsPtr(fqdn, ip);
	        	}
	        	try {
	            	EntityResult rNet = StateServer.getInstance().networkAddressExtends(ip, StateServer.SOURCE.DEFAULT);
	            	if(rNet!=null && rNet.getResult()!=null && rNet.getResult().size()>0) {
	            		jsonResult.put("ip_exist", "exist");
	            	}else {
	            		jsonResult.put("ip_exist", "none");
	            	}
	            	ctx.setResult(jsonResult);
	        	}catch(Exception ignore) {}
				
				if(res) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Deleted DNS entry successfully");
					if (jsonResult.containsKey(JobConstants.CR_NOTES)) {
						String notes = jsonResult.getString(JobConstants.CR_NOTES) + "Deleted DNS entry successfully. ";
						jsonResult.put(JobConstants.CR_NOTES, notes);
						ctx.setResult(jsonResult);
					}
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "DNS entry deletion failed");
					if (jsonResult.containsKey(JobConstants.CR_NOTES)) {
						String notes = jsonResult.getString(JobConstants.CR_NOTES) + "DNS entry deletion failed. ";
						jsonResult.put(JobConstants.CR_NOTES, notes);
						ctx.setResult(jsonResult);
					}
					jsonResult.put(JobConstants.REASON, "DNS deletion failed");
	    			ctx.setResult(jsonResult);
				}
				return res;
			} else {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "No DNS entry found.");
				if (jsonResult.containsKey(JobConstants.CR_NOTES)) {
					String notes = jsonResult.getString(JobConstants.CR_NOTES) + "No DNS entry found. ";
					jsonResult.put(JobConstants.CR_NOTES, notes);
					ctx.setResult(jsonResult);
				}
				return true;
			}
			
		} catch (Exception ex) {
			String status = "Exception occurred while deleting DNS: " + ex.getMessage();
			LOG.ERROR(this, ex, "Exception occurred while deleting DNS: " + ex.getMessage());
			jsonResult.put(JobConstants.REASON, "DNS deletion exception");
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.EXECUTING, status);
			if (jsonResult.containsKey(JobConstants.CR_NOTES)) {
				String notes = jsonResult.getString(JobConstants.CR_NOTES) + "Exception occurred while deleting DNS. ";
				jsonResult.put(JobConstants.CR_NOTES, notes);
				ctx.setResult(jsonResult);
			}
			return false;
		} finally {
			rt.stop();
		}
	}
}
