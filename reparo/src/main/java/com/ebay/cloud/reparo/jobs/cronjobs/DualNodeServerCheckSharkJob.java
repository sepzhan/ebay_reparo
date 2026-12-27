package com.ebay.cloud.reparo.jobs.cronjobs;

import java.net.URLEncoder;
import java.util.Iterator;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.DiagnosticsUtil;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.DuplicateBMCFqdnAudit;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

/**
 * audit dual nodeserver periodical
 *
 */
public class DualNodeServerCheckSharkJob extends CronJob implements SchedulerJob {
	public static final String OWNER = "DualNodeServerSharkJob";

	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(), DescribeUtils.JOB_TYPE_SHARK, null,
				"check whether dual hostname exist");
	}

	@Override
	public void execute(ExecutionContext ctx) throws JobException {
		LOG.INFO(this, "begin to scan dual nodeserver...");
		try {
			String auditResult = DuplicateBMCFqdnAudit.getInstance().retrieveBMCFqdnCollection();
			LOG.INFO(this, "send result\n"+auditResult);
			JSONObject jsonResult = JSONObject.fromObject(auditResult);
			if(null != jsonResult){
				String currentConflict = "";
				String conflictNodeServer = "";
				String errorModel = "";
				String potentialConflict = "";
				String fixNodelomjob= "";
				String invalidLom = "";
				if (jsonResult.containsKey("currentConflict")) {
					JSONObject cur = jsonResult.getJSONObject("currentConflict");
					if (cur.containsKey("dualNodeServerLabel")) {
						currentConflict = cur.getString("dualNodeServerLabel");
					}
					if (cur.containsKey("conflictNodeServer")) {
						conflictNodeServer = cur.getString("conflictNodeServer");
					}
				}
				if (jsonResult.containsKey("errorModel")) {
					errorModel = jsonResult.get("errorModel").toString();
				}
				if (jsonResult.containsKey("potentialConflict")) {
					potentialConflict = jsonResult.get("potentialConflict").toString();
				}
				if(jsonResult.containsKey("invalidLom")){
					invalidLom = jsonResult.get("invalidLom").toString();
				}
				if(StringUtils.isNotBlank(potentialConflict)){
					try {
						JSONObject potentialConflictJsonObject= JSONObject.fromObject(potentialConflict);
						if(null != potentialConflictJsonObject){
							Iterator keys = potentialConflictJsonObject.keys();
							while (keys.hasNext()) {
								String dupKey = (String)keys.next();
								JSONArray dupAssets = potentialConflictJsonObject.getJSONArray(dupKey);
								if(null != dupAssets && !dupAssets.isEmpty()){
									for(int i = 0; i< dupAssets.size() ; i++){
										JSONObject dupAsset = dupAssets.getJSONObject(i);
										String assetid = dupAsset.getString("assetid");
										if(!StringUtils.equalsIgnoreCase(dupAsset.getString("macbubble"), dupAsset.getString("bubbles"))){
											LOG.DEBUG(this, "need to re-generate lom fqdn for dup group "+dupKey);
											EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
													"asset:" + assetid.toLowerCase(), 1, false);
											if (null != result) {
												Entity entity = result.getSingle();
												entity.setName(assetid);
												String url = "/bootstrap/ilom/" + URLEncoder.encode(entity.get(StateConstants.RACKID), "UTF-8") + "/" +
							                            URLEncoder.encode(assetid, "UTF-8") + "?output=json";
							            		String jobId = DiagnosticsUtil.networkCall(url, NetworkUtil.OpType.GET, null); 
							            		if(StringUtils.isNotBlank(jobId)){
							            			fixNodelomjob+=jobId+" ";
							            		}
											}
										}
									}
								}
								
							}
						}
					} catch (Exception e) {
						LOG.ERROR(this, e, "error handling dup fqdn asset");
					}
				}
				EmailNotify.notifyDualServerAudit(currentConflict, conflictNodeServer, errorModel, potentialConflict,invalidLom,fixNodelomjob,
						PaasContext.getProperty("email.notify.dualserver.audit", "lege@ebay.com"), null, null);
			}else{
				EmailNotify.notifyDualServerAudit("", "", "", "","","",
						PaasContext.getProperty("email.notify.dualserver.audit", "lege@ebay.com"), null, null);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, e.getMessage());
		}
	}

}
