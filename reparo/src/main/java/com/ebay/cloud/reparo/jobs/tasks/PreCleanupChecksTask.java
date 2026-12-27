package com.ebay.cloud.reparo.jobs.tasks;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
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

public class PreCleanupChecksTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.PreCleanupChecks",
			"Fetch any existing asset and CMS records to be deleted for the given compute.");

	public static Entity describe() {
		return DescribeUtils.describeStage("PreCleanupChecksTask", Entity.CMS_SERVICE,
				"Fetch any existing asset and CMS records to be deleted for the given compute.");
	}

	public boolean execute(JobContext ctx) throws Exception {

		RollingTimer rt = Task.copy();
		final JSONObject jsonInput = ctx.getJsonInput();
		final JSONObject jsonResult = ctx.getJsonResult();
		try {
			rt.start();
			String ip = jsonInput.getString(JobConstants.NODE_SERVER_IP);
			String assetid = jsonInput.getString(JobConstants.ASSET);
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_PRE_CLEANUP_CHECKS);
			
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Started pre-cleanup checks.");
			
			final HashMap<String, Integer> osWipeCountMap = CMSCleanupDao.getOsWipeCountMap();
			
			EntityResult rNet = StateServer.getInstance().networkAddressExtends(ip,
					StateServer.SOURCE.DEFAULT);
			EntityResult rNode = StateServer.getInstance().nodeServerExtends(ip,
					StateServer.SOURCE.DEFAULT);
			EntityResult rComp = StateServer.getInstance().computeExtends(ip,
					StateServer.SOURCE.DEFAULT);
			EntityResult rOsp = StateServer.getInstance().osProfileExtends(ip,
					StateServer.SOURCE.DEFAULT);
			if (rNet != null && rNet.getResult() != null && rNet.getResult().size() > 0) {
				Entity e = rNet.getResult().get(0);
				String lb = e.get("networkAddress!LBMember");
				jsonResult.put("lb_exist", StringUtils.isNotBlank(lb) ? "exist" : "none");
				jsonResult.put("ip_exist", "exist");
				//
			} else {
				jsonResult.put("ip_exist", "none");
				jsonResult.put("lb_exist", "none");
			}

			if (rNode != null && rNode.getResult() != null && rNode.getResult().size() > 0) {
				Entity e = rNode.getResult().get(0);
				String dns = e.get("fqdn!DNSRecord");
				String fqdn = e.get("fqdn");
				String healthstate = e.get("healthState");
//				if (StringUtils.isBlank(dns)) {
//					dns = e.get("type");
//				}
				if (StringUtils.isBlank(dns)) {
					PtrRecord nlARec = DnsClient.getInstance().getReverseDnsRecord(ip);
					if (nlARec != null) {
						if (nlARec.getFullyQualifiedName() != null) {
							fqdn = nlARec.getFullyQualifiedName();
							dns = "exist";
						}
					}
				}
				String node = e.get("adminstatus");

				jsonResult.put("dns_exist", StringUtils.isNotBlank(dns) ? "exist" : "none");
				jsonResult.put("node_exist", StringUtils.isNotBlank(node) ? "exist" : "none");
				jsonResult.put("asset_exist", StringUtils.isNotBlank(healthstate) ? "exist" : "none");
				jsonResult.put("fqdn", StringUtils.isNotBlank(fqdn) ? fqdn : "n/a");
				jsonResult.put("assetid", assetid);
				//
			} else {
				String fqdn = null;
				String dns = null;
				PtrRecord nlARec = DnsClient.getInstance().getReverseDnsRecord(ip);
				if (nlARec != null) {
					if (nlARec.getFullyQualifiedName() != null) {
						fqdn = nlARec.getFullyQualifiedName();
						dns = "exist";
					}
				}
				jsonResult.put("dns_exist", StringUtils.isNotBlank(dns) ? "exist" : "none");
				jsonResult.put("node_exist", "none");
				jsonResult.put("asset_exist", "none");
				jsonResult.put("fqdn", StringUtils.isNotBlank(fqdn) ? fqdn : "n/a");
				jsonResult.put("assetid", assetid);
			}

			if (rComp != null && rComp.getResult() != null && rComp.getResult().size() > 0) {
				Entity e = rComp.getResult().get(0);
				String compute = e.get("computeType");
				jsonResult.put("compute_exist", StringUtils.isNotBlank(compute) ? "exist" : "none");
				jsonResult.put("compute_type", compute);
			} else {
				jsonResult.put("compute_exist", "none");
				jsonResult.put("compute_type", "n/a");
			}

			if (rOsp != null && rOsp.getResult() != null && rOsp.getResult().size() > 0) {
				jsonResult.put("osp_exist", "exist");
			} else {
				jsonResult.put("osp_exist", "none");
			}
			
			boolean pingNow = NetworkUtil.pingUsingBash(ip);
			jsonResult.put("ping", pingNow + "");

			boolean isOsWiped = (osWipeCountMap.containsKey(ip) && osWipeCountMap.get(ip) > 0);
			jsonResult.put("oswiped", isOsWiped + "");
			
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Completed pre-cleanup checks.");
			return true;
			
		} catch (Exception ex) {
			String status = "Failed to execute pre-cleanup checks: " + ex.getMessage();
			LOG.ERROR(this, ex, "Failed to execute pre-cleanup checks: " + ex.getMessage());
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.PAAS.toString());
			jsonResult.put(JobConstants.RESCHEDULE_REASON, "Exception while executing pre-cleanup checks");
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.EXECUTING, status);
			return false;
		} finally {
			rt.stop();
		}
	}
}
