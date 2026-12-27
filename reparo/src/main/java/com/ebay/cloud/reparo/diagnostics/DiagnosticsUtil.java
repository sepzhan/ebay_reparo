package com.ebay.cloud.reparo.diagnostics;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// import org.apache.commons.codec.binary.Base64;
import org.apache.commons.lang.StringUtils;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.api.ApplicationServices;
import com.ebay.cloud.reparo.api.Servers;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.XStreamReader;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.diagnostics.FaultReport.FAULT;
import com.ebay.cloud.reparo.heatmap.sensor.PSUBlackList;
import com.ebay.cloud.reparo.helpers.ServiceHealth;
import com.ebay.cloud.reparo.index.BreakfixIndex;
import com.ebay.cloud.reparo.index.DiscoveryIndex;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.SearchIndex;
import com.ebay.cloud.reparo.ironic.IronMan;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.scheduler.JobId;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.EmailClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.PropertyExpander;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;

import java.util.Collections;

public class DiagnosticsUtil {
	private static String REALREMEDACTION="action_taken";
	private static String JOBID="job_id";
	public static String getAssetMemory(Entity asset, Entity server) {
		long maxmem = 0;

		if (server != null) {
			maxmem = PaasContext.getLongProperty("puppet.memory." + server.get(StateConstants.COMPUTETYPE) + ".max", 0L);
		}

		String assetTotalMemory = asset.get(StateConstants.MEMORY);
		if (StringUtils.isBlank(assetTotalMemory)) {
			return ConverterUtils.readableSize(maxmem, true);
		}

		// No size indicator
		assetTotalMemory = assetTotalMemory.trim();
		if ((assetTotalMemory.indexOf(' ') < 0) &&
				(assetTotalMemory.indexOf('G') < 0) &&
				(assetTotalMemory.indexOf('K') < 0) &&
				(assetTotalMemory.indexOf('M') < 0)) {
			assetTotalMemory += "KB";
		}

		long mem = ConverterUtils.sizeFromString(assetTotalMemory);
		if (maxmem > 0 && mem <= 0) {
			return ConverterUtils.readableSize(maxmem, true);
		}
		if (maxmem > 0 &&
				(mem > maxmem ||
						mem < PaasContext.getLongProperty("puppet.memory.slush", 1073741824))) {
			mem = maxmem;
		}
		return ConverterUtils.readableSize(mem, true);
	}

	public static void autorun() {
		int maxJobs = PaasContext.getIntProperty("diagnostics.autorun.maxJobs", 50);
		int maxSASRVJobs = PaasContext.getIntProperty("diagnostics.autorun.maxSASRVJobs", 25);
		int maxFIXASSETJobs = PaasContext.getIntProperty("diagnostics.autorun.maxFIXASSETJobs", 700);
		int maxSEARCHJobs = PaasContext.getIntProperty("diagnostics.autorun.maxSEARCHJobs", 40);
		int maxHADOOPJobs = PaasContext.getIntProperty("diagnostics.autorun.maxHADOOPJobs", 20);
		int maxMIGRATEJobs = PaasContext.getIntProperty("diagnostics.autorun.maxMIGRATEJobs", 5);
		int maxC3MIGRATEJobs = PaasContext.getIntProperty("diagnostics.autorun.maxC3MIGRATEJobs", 30);
		int maxResetESXJobs = PaasContext.getIntProperty("diagnostics.autorun.maxResetESXJobs", 2);
		int maxFixC3HypervisorJobs = PaasContext.getIntProperty("diagnostics.autorun.maxFixC3HypervisorJobs", 10);
		int maxMarkHealthyJobs = PaasContext.getIntProperty("diagnostics.autorun.maxMarkHealthyJobs", 30);
		String pendingTechrefreshRacks = null;
		/*
		String pendingTechrefreshRacks = PaasContext.getProperty("job.Techrefresh.pending.racks",null);		
    	try {
			String sql = "select value as targets from reparo_properties where name = 'job.Techrefresh.pending.racks'";
			List<PSUBlackList> list = DBAccess.queryNewDB(PSUBlackList.class, sql);
			if(list!=null && list.size()>0){
				for(PSUBlackList ls: list){
					String v = ls.getTargets();
					if(StringUtils.isNotBlank(v)) {
						pendingTechrefreshRacks = v;
						LOG.INFO(DiagnosticsUtil.class, "reparo_properties value get for job.Techrefresh.pending.racks>>>"+v);
						break;
					}
				}
			}
		} catch (Exception ignore) {}*/
		if (maxJobs <= 0) {
			LOG.WARN(DiagnosticsUtil.class, "Max jobs not configured for autorun, skipping.");
			return;
		}

		LOG.INFO(DiagnosticsUtil.class, "Breakfix autorun executing, max jobs: " + maxJobs +
				", max SASRV: " + maxSASRVJobs + ", max FIXASSET: " + maxFIXASSETJobs + ", max SEARCH: " + maxSEARCHJobs + ", max HADOOP Jira: " + maxHADOOPJobs+ 
				", max nonC3MIGRATE: " + maxMIGRATEJobs + ", max C3MIGRATE: " + maxC3MIGRATEJobs);
		IndexManager indexManager = IndexManager.getInstance();
		BreakfixIndex breakfix = (BreakfixIndex)indexManager.getIndex(indexManager.getMaster(), IndexManager.BREAKFIX_INDEX);
		if (breakfix == null) {
			LOG.WARN(DiagnosticsUtil.class, "No breakfix index found, skipping autorun.");
			return;
		}

		String faultactions = PaasContext.getProperty("diagnostics.autorun.faultaction");
		if (StringUtils.isBlank(faultactions)) {
			LOG.WARN(DiagnosticsUtil.class, "No fault actions defined, skipping autorun.");
			return;
		}

		boolean serviceUnhealthy = false;
		if (!PaasContext.isHealthy()) {
			serviceUnhealthy = true;
			LOG.WARN(DiagnosticsUtil.class, 
					"Reparo service is unhealthy, skipping MIGRATE.");
		} else if (PaasContext.isSiteOutage()) {
			serviceUnhealthy = true;
			LOG.WARN(DiagnosticsUtil.class, 
					"Site outage in effect, skipping MIGRATE.");
		}

		int jobs = 0;
		int sasrvJobs = 0;
		int fixassetJobs = 0;
		int searchJobs = 0;
		int hadoopJobs = 0;
		int migrateJobs = 0;
		int c3MigrateJobs = 0;
		int resetESXJobs = 0;
		int fixC3HVJobs = 0;
		int markHealthyJobs = 0;

		// String authuser = PaasContext.getProperty("diagnostics.autorun.username");
		// String authpass = PaasContext.getProperty("diagnostics.autorun.password");
		// String authkey = new String(Base64.encodeBase64((authuser + ":" + authpass).getBytes()));
		Map<String, Integer> ticketsInRackMap = new HashMap<String, Integer>();
		ticketsInRack(breakfix, ticketsInRackMap);

		List<Entity> missedAssets = new ArrayList<Entity>();
		List<Entity> remediateAssets = new ArrayList<Entity>();
		Map<String, Entity> map =  breakfix.getMap();
		List<Map.Entry<String, Entity>> list = new ArrayList<Map.Entry<String,Entity>>(map.entrySet());

		Collections.shuffle(list);
		for (Map.Entry<String, Entity> entry : list) {
			Entity e = entry.getValue();
			String faultcode = e.get(StateConstants.FAULTCODE);
			String faultaction = e.get(StateConstants.FAULTACTION);
			
			// Don't rerun HEALTHY asset against nodes already marked healthy.
			// VM check can trigger these asset healthy reset jobs.
			if ((StringUtils.isBlank(faultcode) || "HEALTHY".equalsIgnoreCase(faultaction)) && 
					"Healthy".equalsIgnoreCase(e.get(StateConstants.HEALTHSTATUS))) {
				e.set(REALREMEDACTION, "Skip: Server already marked as healthy");
				missedAssets.add(e);
				continue;
			}

			// Only ever operate on nodes in Maintenance 
			if (!"Maintenance".equalsIgnoreCase(e.get(StateConstants.HEALTHSTATUS))) {
				e.set(REALREMEDACTION, "Skip: Server healthstatus not in Maintenance");
				missedAssets.add(e);
				continue;
			}

//			String assetstatus = e.get(StateConstants.ASSETSTATUS);
//			if (StateServerUtil.ASSETSTATUS.sunset.toString().equals(assetstatus) && !FaultReport.REMEDIATION.FIXC3HYPERVISOR.toString().equals(faultaction)) {
//				e.set(REALREMEDACTION, "Skip: Server assetstatus is in sunset");
//				missedAssets.add(e);
//				continue;
//			}

			try {
				if (!PaasContext.getBooleanProperty("ironic.autoremediation.enable", false)
						&& IronMan.getInstance().isIronicNode(e.get(StateConstants.ASSETID))) {
					e.set(REALREMEDACTION, "Skip: Server of ironic");
					missedAssets.add(e);
					continue;
				}
			} catch (Exception exception) {
				if (!PaasContext.getBooleanProperty("auth.keystone.disabled", false)) {
					throw exception;
				}
				e.set(REALREMEDACTION, "Skip: " + exception.getMessage());
				missedAssets.add(e);
				continue;
			}

			String url = DiagnosticsUtil.getAutorunURL(e, faultactions, faultcode, faultaction, ticketsInRackMap);
			if (url == null) {
				e.set(REALREMEDACTION, "Skip: Server no remediation action url found");
				missedAssets.add(e);
				continue;
			}

			try {
				if ("SASRVTICKET".equals(faultaction)) {
					//check the asset is in pending techrefresh rack 
					if (isPendingTechrefresh(e,pendingTechrefreshRacks)) {
						e.set(REALREMEDACTION, "Skip: this asset is pending techrefresh, do not submit break fix ticket");
						missedAssets.add(e);
						continue;
					}     
					sasrvJobs++ ;
					if (sasrvJobs > maxSASRVJobs) {
						LOG.DEBUG(DiagnosticsUtil.class, 
								"Max SASRV tickets per day reached (" + maxSASRVJobs + "). Skipping.");
						e.set(REALREMEDACTION, "Skip: Max SASRV tickets per day reached");
						missedAssets.add(e);
						continue;
					}                   
				} else if ("FIXASSET".equals(faultaction)) {
					//check the asset is in pending techrefresh rack 
					if (isPendingTechrefresh(e,pendingTechrefreshRacks)) {
						e.set(REALREMEDACTION, "Skip: this asset is pending techrefresh, do not submit break fix ticket");
						missedAssets.add(e);
						continue;
					}     
					fixassetJobs++ ;
					if (fixassetJobs > maxFIXASSETJobs) {
						LOG.DEBUG(DiagnosticsUtil.class, 
								"Max FIXASSET per day reached (" + maxFIXASSETJobs + "). Skipping.");
						e.set(REALREMEDACTION, "Skip: Max FIXASSET per day reached");
						missedAssets.add(e);
						continue;
					}                   
				} else if ("SEARCHTICKET".equals(faultaction)) {
					searchJobs++ ;
					if (searchJobs > maxSEARCHJobs) {
						LOG.DEBUG(DiagnosticsUtil.class, 
								"Max SEARCH tickets per day reached (" + maxSEARCHJobs + "). Skipping.");
						e.set(REALREMEDACTION, "Skip: Max SEARCH tickets per day reached");
						missedAssets.add(e);
						continue;
					}                   
				} else if ("HADOOPTICKET".equals(faultaction)) {
					hadoopJobs++ ;
					if (hadoopJobs > maxHADOOPJobs) {
						LOG.DEBUG(DiagnosticsUtil.class, 
								"Max HADOOP Jira tickets per day reached (" + maxHADOOPJobs + "). Skipping.");
						e.set(REALREMEDACTION, "Skip: Max hadoop tickets per day reached");
						missedAssets.add(e);
						continue;
					}                   
				} else if ("MIGRATE".equals(faultaction)) {
					if (serviceUnhealthy) {
						e.set(REALREMEDACTION, "Skip: Reparo is not healthy");
						missedAssets.add(e);
						continue;
					}
					String computeType = null;
					try{
						EntityResult sresult = IndexManager.getInstance().find(indexManager.getMaster(), "asset:" + e.getName().toLowerCase(), 1, false);
						if (sresult != null && sresult.getResult() != null && sresult.getResult().size()==1) {
							Entity s = sresult.getResult().get(0);
							computeType = s.get(StateConstants.COMPUTETYPE);
						}
					}catch(Exception ex){
						LOG.ERROR(DiagnosticsUtil.class, "Get compute type failed for asset: " + e.getName());
					}
					
					//CLCM-1716: we need give a stand alone count here for computeType="C3hypervisor" to kick off more migration jobs for this type
					if (computeType!=null && computeType.equalsIgnoreCase(StateConstants.COMPUTETYPE_OPENSTRATUS)){
						c3MigrateJobs++ ;
						if (c3MigrateJobs > maxC3MIGRATEJobs) {
							LOG.DEBUG(DiagnosticsUtil.class, 
									"Max C3 MIGRATE jobs per day reached (" + maxC3MIGRATEJobs + "). Skipping.");
							e.set(REALREMEDACTION, "Skip: Max C3 MIGRATE jobs per day reached");
							missedAssets.add(e);
							continue;
						}                   
						LOG.INFO(DiagnosticsUtil.class, "Faulty C3 MIGRATE being executed: " + url);
					
					}else{
						migrateJobs++ ;
						if (migrateJobs > maxMIGRATEJobs) {
							LOG.DEBUG(DiagnosticsUtil.class, 
									"Max MIGRATE(not C3) jobs per day reached (" + maxMIGRATEJobs + "). Skipping.");
							e.set(REALREMEDACTION, "Skip: Max MIGRATE(not C3) jobs per day reached");
							missedAssets.add(e);
							continue;
						}                   
						LOG.INFO(DiagnosticsUtil.class, "Faulty MIGRATE(not C3) being executed: " + url);
					}
				} else if ("RESETESX".equals(faultaction)) {
					if (serviceUnhealthy) {
						e.set(REALREMEDACTION, "Skip: Reparo is not healthy");
						missedAssets.add(e);
						continue;
					}
					resetESXJobs++ ;
					if (resetESXJobs > maxResetESXJobs) {
						LOG.DEBUG(DiagnosticsUtil.class, 
								"Max ResetESX jobs per day reached (" + maxResetESXJobs + "). Skipping.");
						e.set(REALREMEDACTION, "Skip: Max ResetESX jobs per day reached");
						missedAssets.add(e);
						continue;
					}                   
					LOG.INFO(DiagnosticsUtil.class, "Reset ESX being executed: " + url);
				} else if (FaultReport.REMEDIATION.FIXC3HYPERVISOR.toString().equals(faultaction)) {
					if (serviceUnhealthy) {
						e.set(REALREMEDACTION, "Skip: Reparo is not healthy");
						missedAssets.add(e);
						continue;
					}
					fixC3HVJobs++;
					if (fixC3HVJobs > maxFixC3HypervisorJobs) {
						LOG.DEBUG(DiagnosticsUtil.class, "Max FixC3Hypervisor shark jobs per day reached ("
								+ maxFixC3HypervisorJobs + "). Skipping.");
						e.set(REALREMEDACTION, "Skip: Max FixC3Hypervisor shark jobs per day reached");
						missedAssets.add(e);
						continue;
					}
					LOG.INFO(DiagnosticsUtil.class, "FixC3Hypervisor being executed: " + url);
				}
				else if (FaultReport.REMEDIATION.MARKHEALTHY.toString().equals(faultaction)) {
					if (serviceUnhealthy) {
						e.set(REALREMEDACTION, "Skip: Reparo is not healthy");
						missedAssets.add(e);
						continue;
					}
					markHealthyJobs++;
					if (markHealthyJobs > maxMarkHealthyJobs) {
						LOG.DEBUG(DiagnosticsUtil.class, "Max MarkHealthy shark jobs per day reached ("
								+ maxFixC3HypervisorJobs + "). Skipping.");
						e.set(REALREMEDACTION, "Skip: Max MarkHealthy shark jobs per day reached");
						missedAssets.add(e);
						continue;
					}
					LOG.INFO(DiagnosticsUtil.class, "MarkHealthy being executed: " + url);
				}

				// Kick off jobs via URL back to reparo.  
				jobs++;
				if (!(PaasContext.getBooleanProperty("job.BreakfixShark.dryrun", false))){
					LOG.DEBUG(DiagnosticsUtil.class, e.get(StateConstants.FAULTACTION) +
							" being initiated: " + url);
					String result = null;
					if (StringUtils.equals(faultaction, "REGISTERASSET")) {
						LOG.INFO(DiagnosticsUtil.class, "Initiating RegisterAsset job: " + url);
						networkCall(url, NetworkUtil.OpType.POST, null);
					} else if (FaultReport.REMEDIATION.FIXC3HYPERVISOR.toString().equals(faultaction)) {
						LOG.INFO(DiagnosticsUtil.class, "Initiating FixC3Hypervisor job: " + url);
						networkCall(url, NetworkUtil.OpType.POST, "reason=SharkJob");
					} else {
						String tfToken = getTrustFabricToken();
						// result = NetworkUtil.perform(url, null,
						// 		NetworkUtil.OpType.GET, authkey, authuser, null,
						// 		null, null, NetworkUtil.DATA_TIMEOUT, false);
						result = NetworkUtil.perform(url, null, 
								NetworkUtil.OpType.GET, null, null, null,
								null, tfToken, null, NetworkUtil.DATA_TIMEOUT, false);
					}
					EntityResponse response = (EntityResponse) XStreamReader.fromJSON(EntityResponse.class, result);
					if (response == null) {
						LOG.ERROR(DiagnosticsUtil.class, "Failure initiating autorun job: " + url);
						e.set(REALREMEDACTION,"Error: Failure initiating autorun job: " + url);
						missedAssets.add(e);
					} else {
					    if(StringUtils.isBlank(response.getId())) {
					        LOG.INFO(DiagnosticsUtil.class, "Response id is empty: " + result);
					    }
						LOG.INFO(DiagnosticsUtil.class, 
								"Initiating autorun job: " + response.getId() + " for " + url);
						e.set(REALREMEDACTION,"Initiating autorun job: " + url);
						e.set(JOBID, response.getId());
						remediateAssets.add(e);
					}
				}else{
					e.set(REALREMEDACTION,"Job found but not run (dry run mode): " + url);
					remediateAssets.add(e);
				}
			} catch (Exception je) {
				LOG.ERROR(DiagnosticsUtil.class, je, 
						"Failure initiating autorun job: " + url);
				e.set(REALREMEDACTION,"Error: Failure initiating autorun job: " + url);
				missedAssets.add(e);
			}

			if (jobs >= maxJobs) {
				break;
			}
		}
		LOG.INFO(DiagnosticsUtil.class, "Diagnostics autorun kicked off " + jobs + " jobs");

		try{
			sendAutoRunAuditEmail(remediateAssets,missedAssets);
		}
		catch(Exception ex){
			LOG.ERROR(DiagnosticsUtil.class, ex,"BreakfixSharkJob result audit email send failure.");
		}
	}

	private static boolean isPendingTechrefresh(Entity e,String pendingTechrefreshRacks) {
		String rackId=e.get(StateConstants.RACKID);
		if (pendingTechrefreshRacks==null){
			return false;
		}
		else{
			return pendingTechrefreshRacks.indexOf(rackId)>=0;
		}
	}

	private static void sendAutoRunAuditEmail(List<Entity> remediateAssets,List<Entity> missedAssets ) throws Exception{
		String title = "BreakfixSharkJob result when diagnostics.autorun.enable=true: " + DateUtil.now();
		Map<String, String> properties = new HashMap<String, String>();
		properties.putAll(PaasContext.getProperties());
		properties.put("title", title);
		properties.put("autoRemediateServers", formatAutoRemediateServers(remediateAssets));
		properties.put("autoRemediateServersCount", (remediateAssets==null)?"0":remediateAssets.size()+"");
		properties.put("skippedServers", formatAutoRemediateServers(missedAssets));
		properties.put("skippedServersCount", missedAssets==null?"0":missedAssets.size()+"");
		EmailClient client = EmailClient.getInstance();
		if (client.sendHTML("Remediation diagnostics jobs audit",
				PropertyExpander.expandFile(PaasContext.getHome() + 
						PaasContext.getProperty("ctx.mail.notify.breakfixautorunaudit.template"),
						properties),  PaasContext.getProperty("job.BreakfixShark.email"), null, null)) {
			LOG.DEBUG(DiagnosticsUtil.class, "BreakfixSharkJob result sent to: " + "DL-eBay-Cloud-Remediation@corp.ebay.com");
		} else {
			LOG.ERROR(DiagnosticsUtil.class, "BreakfixSharkJob result audit email send failure.");
		}
	}

	private static String formatAutoRemediateServers(List<Entity> remediateAssets) {
		if (remediateAssets==null || remediateAssets.size()<=0){
			return "";
		}
		StringBuffer sb = new StringBuffer();
		sb.append("<table border=\"1\" cellpadding=\"0\" cellspacing=\"0\">");
		sb.append("<tr>");
		sb.append("<th>Asset ID</th>");
		sb.append("<th>HealthStatue</th>");
		sb.append("<th>AssetStatus</th>");
		sb.append("<th>Fault Code</th>");
		sb.append("<th>FaultAction</th>");
		sb.append("<th>Action Taken</th>");
		sb.append("<th>Job ID</th>");
		sb.append("</tr>");
		for(Entity e: remediateAssets){
			sb.append("<tr>");
			sb.append("<td>").append(e.getName()).append("</td>");
			sb.append("<td>").append(StringUtils.isBlank(e.get(StateConstants.HEALTHSTATUS))?"":e.get(StateConstants.HEALTHSTATUS)).append("</td>");
			sb.append("<td>").append(StringUtils.isBlank(e.get(StateConstants.ASSETSTATUS))?"":e.get(StateConstants.ASSETSTATUS)).append("</td>");
			sb.append("<td>").append(StringUtils.isBlank(e.get(StateConstants.FAULTCODE))?"":e.get(StateConstants.FAULTCODE)).append("</td>");
			sb.append("<td>").append(StringUtils.isBlank(e.get(StateConstants.FAULTACTION))?"":e.get(StateConstants.FAULTACTION)).append("</td>");
			sb.append("<td>").append(StringUtils.isBlank(e.get(REALREMEDACTION))?"":e.get(REALREMEDACTION)).append("</td>");
			sb.append("<td>").append(StringUtils.isBlank(e.get(JOBID))?"":e.get(JOBID)).append("</td>");
			sb.append("</tr>");
		}
		sb.append("</table>");
		return sb.toString();
	}

	private static void ticketsInRack(BreakfixIndex breakfix, 
			Map<String, Integer> ticketsInRackMap) {
		for (Entity e : breakfix.getMap().values()) {
			String rackid = e.get(StateConstants.RACKID);
			IndexManager indexManager = IndexManager.getInstance();
			if (indexManager == null) {
				return;
			}
			EntityResult sresult = indexManager.find(indexManager.getMaster(),
					"asset:" + e.getName().toLowerCase(), 1, false);
			if (sresult != null && sresult.getResult() != null) {
				for (Entity s : sresult.getResult()) {
					if (s.contains(StateConstants.TICKET)) {
						Integer i = ticketsInRackMap.get(rackid);
						if (i == null) {
							i = new Integer(1);
						} else {
							i++;
						}
						ticketsInRackMap.put(rackid, i);
					}
				}
			}           
		}
	}

	public static String getAutorunURL(Entity e, String faultactions, 
			String faultcode, String faultaction, Map<String, Integer> ticketsInRackMap) {
		if (StringUtils.isBlank(faultcode) ||
				StringUtils.isBlank(faultaction) ||
				faultactions.indexOf(faultaction) < 0) {
			return null;
		}

		try {
			String baseurl = SchedulerManager.getInstance().randomSelectOneReparoInstanceUri() + "/reparo";
			if ("REGISTERASSET".equals(faultaction)) {
				return baseurl + "/bootstrap/registerasset/" + 
						URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/" + 
						URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + 
						"?output=json";
			} else if ("BOOTSTRAPASSET".equals(faultaction)) {
				return baseurl + "/remediate/pxeboot/" + 
						URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/" + 
						URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + 
						"?output=json";
			} else if ("PXERESET".equals(faultaction)) {
				return baseurl + "/remediate/pxereset/" + 
						URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/" + 
						URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + 
						"?output=json";
			} else if ("POWERCYCLE".equals(faultaction)) {
				return baseurl + "/remediate/powercycle/" + 
						URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/" + 
						URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + 
						"?output=json";
			} else if ("RESETASSET".equals(faultaction)) {
				return baseurl + "/remediate/reset/" + 
						URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/" + 
						URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + 
						"?output=json";
			} else if ("HEALTHY".equals(faultaction)) {
				return baseurl + "/remediate/healthyasset/" + 
						URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/" + 
						URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + 
						"?output=json";
			} else if ("MARKHEALTHY".equals(faultaction)) {
				return baseurl + "/remediate/healthy/" + 
						URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/" + 
						URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + 
						"?bypassDiagnostics=true&assetStatus=live&output=json";
			}else if ("JIRATICKET".equals(faultaction) || "SEARCHTICKET".equals(faultaction) || "HADOOPTICKET".equals(faultaction)) {
				return baseurl + "/tickets/autoticket/" + 
						URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/" + 
						URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + 
						"?output=json";
			} else if (("REBOOT".equals(faultaction))) {
				return baseurl + "/remediate/reboot/" + 
						URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/" + 
						URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + 
						"?output=json";
			} else if (("FIXLOM".equals(faultaction))) {
				return baseurl + "/bootstrap/ilom/" + 
						URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/" + 
						URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + 
						"?output=json";
			} /*else if (("MIGRATE".equals(faultaction))) {
				return baseurl + "/remediate/faultyesxmigrate/" + 
						URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/" + 
						URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + 
						"?output=json";
			}*/else if (FaultReport.REMEDIATION.FIXC3HYPERVISOR.toString().equals(faultaction)) {

				String host = StateServer.getInstance().getAssetFQDN(e.get(StateConstants.ASSETID));
				if (host == null) {
					LOG.ERROR(DiagnosticsUtil.class,
							"Skip in autorun: Cannot determine FQDN for asset " + e.get(StateConstants.ASSETID));
					return null;
				}
				String type = faultcode.contains(FAULT.DISKREADONLY.toString()) ? "HypervisorReadOnly"
						: "HypervisorDown";

				return baseurl + "/remediate/fixC3Hypervisor/" + URLEncoder.encode(host, "UTF-8")
						+ "?output=json&type=" + URLEncoder.encode(type, "UTF-8");
			} else if (("RESETESX".equals(faultaction))) {
				return baseurl + "/remediate/resetesx/" + 
						URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/" + 
						URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + 
						"?output=json";
			} else if (("FIXASSET".equals(faultaction))) {
				return baseurl + "/remediate/fixasset/" + 
						URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/" + 
						URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + 
						"?output=json";
			} else if ("SASRVTICKET".equals(faultaction)) {
				if ((ticketsInRackMap.get(e.get(StateConstants.RACKID)) == null) || 
						((ticketsInRackMap.get(e.get(StateConstants.RACKID)) < 
								PaasContext.getIntProperty("diagnostics.autorun.ticketsInRack", 20)))) {
					return baseurl + "/tickets/autoticket/" + 
							URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/" + 
							URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + 
							"?output=json"; 
				}
			} else {
				//Tara: Need to get a log of what all are being missed here.
				LOG.WARN(DiagnosticsUtil.class, "Unsupported fault action in autorun: " + faultaction);
			}
		} catch (Exception ee) {
			LOG.ERROR(DiagnosticsUtil.class, ee, "Failure encoding URL for autorun.");
		}
		return null;
	}

	public static void faultyMoveToMaintenance() {
		LOG.INFO(DiagnosticsUtil.class, "Kicking off faulty move to maintenance of SACHECK boxes");
		String authuser = PaasContext.getProperty("diagnostics.autorun.username");
		int maxJobs = PaasContext.getIntProperty("diagnostics.faultymaintenance.autorun.maxJobs", 10);
		IndexManager indexManager = IndexManager.getInstance();
		BreakfixIndex breakfix = (BreakfixIndex)indexManager.getIndex(IndexManager.getInstance().getMaster(), IndexManager.BREAKFIX_INDEX);
		if (breakfix == null) {
			LOG.WARN(DiagnosticsUtil.class, "No breakfix index found, skipping faulty maintenance auto run.");
			return;
		}

		int jobs = 0;
		Map<String, Entity> map =  breakfix.getMap();
		List<Map.Entry<String, Entity>> list = new ArrayList<Map.Entry<String,Entity>>(map.entrySet());

		Collections.shuffle(list);
		for (Map.Entry<String, Entity> entry: list) {
			Entity e = entry.getValue();
			String faultCode = e.get(StateConstants.FAULTCODE);
			String faultAction = e.get(StateConstants.FAULTACTION);

			String sacheckDays = e.get(StateConstants.SACHECK_DAYS);
			int sacDays = 0;
			try {
				if (!StringUtils.isBlank(sacheckDays)) {
					sacDays = Integer.parseInt(sacheckDays);
				}
			} catch (Exception ex) {
				continue;
			}

			// Don't move any external admin boxes to maintenance
			if ("true".equalsIgnoreCase(e.get(StateConstants.IS_EXTERNAL_ADMIN))) {
				continue;
			}

			boolean allowMoveToMaintenance = sacDays >= PaasContext.getIntProperty("diagnostics.faultymaintenance.sacheck.minDays", 3);

			if ("Healthy".equalsIgnoreCase(e.get(StateConstants.HEALTHSTATUS)) && 
					hasHardwareFault(faultCode, faultAction) && allowMoveToMaintenance) {
				try {
					LOG.INFO(DiagnosticsUtil.class, 
							"Kicked off faulty servers (SACHECK servers) to maintenance:"+ e.getName());

					String params = "healthstatus=Maintenance" +
							"&adminstatus=SACHECK" +
							"&assetstatus=prep" +
							"&vmsacheck=true" +
							"&reason="+"Diagnostic faults: "+e.get(StateConstants.FAULTCODE);                    
					String url = "/remediate/status/" + 
							URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/" + 
							URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + 
							"?output=json";                    
					networkCall(url, NetworkUtil.OpType.POST, params);                    
					if (jobs >= maxJobs) {
						break;
					}
				} catch (Exception e1) {
					LOG.ERROR(DiagnosticsUtil.class, "Moving to maintenance failed for the asset:"+e.getName());
				}
			}
		}             
	}

	//if appservice status is not in sunset, then move to sunset which will also email to the user
	//else if appservice is in sunset and status is not changed for 7 days, then poweroff
	//else if appservice is in sunset and status is not changed for 14 days, then decomission app
	public static boolean sunsetAutorun(Entity e, Entity app, String user) throws Exception {

		String status = app.get(StateConstants.STATUS);

		// Application already marked for decom
		if ("decommed".equalsIgnoreCase(status)) {
			return false;
		}

		StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
		if (!"sunset".equalsIgnoreCase(status)) {
			EntityResult instances = stateApp.serviceInstances(app.getName());
			ServiceHealth health = new ServiceHealth(app, instances, true);
			health.marshallHealth();
			ApplicationServices.escalationExtensions(app);
			LOG.INFO(DiagnosticsUtil.class, "Sunsetting app: " + app.getName());
			String params = "serviceid=" + e.get(StateConstants.APPSERVICE_ID)+
					"&reason=Sunset initiated by user "+ user +
					"&userid="+app.get("userid")+
					"&loggedinuser="+PaasContext.getProperty("diagnostics.autorun.username");
			networkCall("/applicationServices/sunset?output=json", 
					NetworkUtil.OpType.POST, params);
			return true;
		} 

		if ("sunset".equalsIgnoreCase(status) && 
				(DateUtil.daysBefore(app.get("status-date")) >= 7) && 
				(DateUtil.daysBefore(app.get("status-date")) < 14)) {
			EntityResult instances = stateApp.serviceInstances(app.getName());
			if (instances.getTotalNum() > 0) {
				LOG.INFO(DiagnosticsUtil.class, "Stopping service instances of app: " + 
						app.getName());
				for (Entity instance : instances.getResult()) {
					networkCall("/serviceInstances/instanceoperation/" +
							instance.get(StateConstants.FQDN) + 
							"?action=stop&type=instance&output=json", NetworkUtil.OpType.GET, null);
				} 
				return true;
			}  
		} else if ("sunset".equalsIgnoreCase(status) && 
				(DateUtil.daysBefore(app.get("status-date")) >= 14)) {
			LOG.INFO(DiagnosticsUtil.class, "Decomming app: " + app.getName());
			networkCall("/applicationServices/decommission/"+
					URLEncoder.encode(app.getName(),"UTF-8")+"?output=json", 
					NetworkUtil.OpType.GET, null);
			return true;
		} else if ("sunset".equalsIgnoreCase(status)) {
			LOG.DEBUG(DiagnosticsUtil.class, "App already in sunset: " + app.getName());
		} else {
			LOG.WARN(DiagnosticsUtil.class, "Unknown/unsupported status for app [" +
					status + "]: " + app.getName());
		}
		return false;
	}

	public static String networkCall(String url, OpType optype, String request) throws Exception{

		java.net.URI uri;
		try{
			uri = new URI(url);
		} catch(NullPointerException | URISyntaxException e){
			LOG.ERROR(DiagnosticsUtil.class, "Failure initiating sunset job: url is not valid");
			return null;
		}
		
		if(!uri.isAbsolute()){
			String baseurl = SchedulerManager.getInstance().randomSelectOneReparoInstanceUri() + "/reparo";
			if(!url.startsWith("/"))
				baseurl = baseurl + "/";
			url = baseurl + url;
		}
		// String authuser = PaasContext.getProperty("diagnostics.autorun.username");
		// String authpass = PaasContext.getProperty("diagnostics.autorun.password");
		// String authkey = new String(Base64.encodeBase64((authuser + ":" + authpass).getBytes()));
		StringEntity httpEntity = null;
		if (request != null){          
			httpEntity = new StringEntity(request, "UTF-8");        
			httpEntity.setContentType("application/x-www-form-urlencoded");
		}
		//network call to invoke the job

		// String networkResult = NetworkUtil.perform(url, httpEntity,
		// 		optype, authkey, authuser, null, null,
		// 		null, NetworkUtil.DATA_TIMEOUT, false);
		String networkResult = NetworkUtil.perform(url, httpEntity,
				optype, null, null, null, null, getTrustFabricToken(),
				null, NetworkUtil.DATA_TIMEOUT, false);
		EntityResponse response = (EntityResponse) XStreamReader.fromJSON(EntityResponse.class, networkResult);
		if (response == null) {
			LOG.ERROR(DiagnosticsUtil.class, "Failure initiating sunset job: " + url);
			return null;
		} else {
			LOG.INFO(DiagnosticsUtil.class,
					"Initiating sunset job: " + response.getId() + " for " + url);
			return response.getId();
		} 
		
	}


	// Run through all the vm's that are in SACHECK and see if the asset has 
	// any diagnostic faults. If yes, move the asset
	// to maintenance. 
	public static void faultyVMAutorun() {
		LOG.INFO(DiagnosticsUtil.class, "Kicking off faulty vm autorun");
		final Map<String,String> indexed = new HashMap<String, String>();
		int maxJobs = PaasContext.getIntProperty("diagnostics.autorun.maxJobs", 3);
		String authuser = PaasContext.getProperty("diagnostics.autorun.username");
		IndexManager indexManager = IndexManager.getInstance();
		SearchIndex sindex = (SearchIndex)indexManager.getIndex(indexManager.getMaster(), IndexManager.TYPEAHEAD_INDEX);  
		BreakfixIndex breakfix = (BreakfixIndex)indexManager.getIndex(indexManager.getMaster(), IndexManager.BREAKFIX_INDEX);

		if (breakfix == null) {
			LOG.WARN(DiagnosticsUtil.class, "No breakfix index found, skipping faulty maintenance auto run.");
			return;
		}

		int jobs = 0;
		if (sindex != null && sindex.getList() != null) {
			for (Entity e : sindex.getList()) {
				if (IndexManager.VM.equals(e.getType()) && 
						"SACHECK".equals(e.get(StateConstants.ADMINSTATUS))) {

					for (Entity br : breakfix.getMap().values()) {
						String faultCode = br.get(StateConstants.FAULTCODE);
						String faultAction = e.get(StateConstants.FAULTACTION);
						if (br.getName().equals(e.get(StateConstants.ASSETID)) && 
								hasHardwareFault(faultCode, faultAction)) {

							// Prevent duplicate status change of Asset
							if (indexed.containsKey(br.getName())) {
								continue;
							} else {
								indexed.put(br.getName(), br.getName());
							}
							try {
								// If the asset is in healthy state move it maintenance since 
								// it has faults
								if ("Healthy".equalsIgnoreCase(br.get(StateConstants.HEALTHSTATUS))) {
									jobs++;
									StateUpdate.setHealthstatus(br.getName(), "Maintenance",
											authuser, 
											"VM faulty. Diagnostic faults: " +
													br.get(StateConstants.FAULTCODE));
									LOG.INFO(DiagnosticsUtil.class, 
											"_STRATUS_IAAS kicked off faulty vms(ping failed vms) to maintenance:"+ br.getName());
								}

								if (jobs >= maxJobs) {
									break;
								}
							} catch (Exception e1) {
								LOG.ERROR(DiagnosticsUtil.class, 
										"Moving to maintenance failed for the asset:" + 
												br.getName());
							} 
						}
					}
				}
			}
		}
	}

	private static String getTrustFabricToken() {
		String tfToken = DefaultPerfromRequest.getTrustFabricToken();
		if (StringUtils.isBlank(tfToken)) {
			throw new IllegalStateException("TrustFabric token is unavailable");
		}
		return "Bearer " + tfToken;
	}


	public static boolean hasHardwareFault(String faultCode, String faultAction) {
		if (StringUtils.isNotBlank(faultAction) && faultAction.indexOf("ADMIN") >=0) {
			return false;
		} else if (StringUtils.isNotBlank(faultCode) && 
				(faultCode.indexOf(FAULT.HARDWARE.toString())  >=0 || 
				faultCode.indexOf(FAULT.RAID.toString()) >=0 ||
				faultCode.indexOf(FAULT.DISKFULL.toString()) >=0) || 
				faultCode.indexOf(FAULT.PING.toString()) >=0) {
			return true;
		}       
		return false;
	}

	public static void pingFailedToMaintenance() {
		LOG.INFO(DiagnosticsUtil.class, "Kicking off pingFailedToMaintenance autorun");
		IndexManager indexManager = IndexManager.getInstance();
		String authuser = PaasContext.getProperty("diagnostics.autorun.username");
		int maxJobs = PaasContext.getIntProperty("diagnostics.pingfailed.autorun.maxJobs", 10);
		DiscoveryIndex discoveryIndex = (DiscoveryIndex)indexManager.getIndex(indexManager.getMaster(), IndexManager.DISCOVERY_INDEX);
		if (discoveryIndex == null || discoveryIndex.getMap() == null) {
			LOG.WARN(DiagnosticsUtil.class, "No discovery index found, skipping faulty ping failed to maintenance auto run.");
			return;
		}

		BreakfixIndex breakfix = (BreakfixIndex)IndexManager.getInstance().getIndex(indexManager.getMaster(), IndexManager.BREAKFIX_INDEX);
		if (breakfix == null) {
			LOG.WARN(DiagnosticsUtil.class, "No breakfix index found, skipping faulty ping failed to maintenance auto run.");
			return;
		}

		final List<String> reservedList = PaasContext.getListProperty("diagnostics.pingfailed.reservedResources");
		final List<String> skipcomputeList = PaasContext.getListProperty("diagnostics.pingfailed.skipComputes");
		final List<String> sacheckList = PaasContext.getListProperty("diagnostics.pingfailed.sacheck.reservedResources");
		int jobs = 0;
		int minDays = PaasContext.getIntProperty("diagnostics.pingfailed.minDays", 5);
		for (Entity entity : discoveryIndex.getMap().values()) {
			if (StringUtils.isBlank(entity.get(StateConstants.DAYS_DOWN))) {
				continue;
			}
			int daysDown = 0;
			try {
				daysDown = Integer.parseInt(entity.get(StateConstants.DAYS_DOWN));
			} catch (Exception de) {
				//ignore
			}

			boolean remediate = false;
			final String serverType = entity.get(StateConstants.SERVERTYPE);
			final String reservedResource = entity.get(StateConstants.RESERVED_RESOURCE);
			final String computeType = entity.get(StateConstants.COMPUTETYPE);
			if (StateConstants.SERVERTYPE_ESX.equals(serverType)) {
				remediate = true;
			} else if (reservedList != null &&  
					!StringUtils.isBlank(reservedResource) &&
					reservedList.contains(reservedResource)) {
				remediate = true;
			}

			if (skipcomputeList != null &&  
					!StringUtils.isBlank(computeType) &&
					skipcomputeList.contains(computeType)) {
				remediate = false;
			}


			if (IndexManager.SERVER.equals(entity.getType()) && remediate &&
					"false".equals(entity.get(StateConstants.PINGSTATUS)) && 
					(daysDown > minDays)) {
				for (Entity br : breakfix.getMap().values()) {
					String faultCode = br.get(StateConstants.FAULTCODE);
					String faultAction = entity.get(StateConstants.FAULTACTION);
					if (br.getName().equals(entity.get(StateConstants.ASSETID)) && 
							hasHardwareFault(faultCode, faultAction) 
							&& "Healthy".equalsIgnoreCase(br.get(StateConstants.HEALTHSTATUS))) {
						try {
							LOG.INFO(DiagnosticsUtil.class, 
									"Kicked off ping failed servers to maintenance:"+ br.getName() + " RR: " + reservedResource + " type: " + serverType);

							if (sacheckList != null &&  
									!StringUtils.isBlank(reservedResource) &&
									sacheckList.contains(reservedResource)) {
								if (StateServerUtil.ADMINSTATUS.SACHECK.toString().equalsIgnoreCase(entity.get(StateConstants.ADMINSTATUS))) {
									StateUpdate.setHealthstatus(br.getName(), "Maintenance",
											authuser, "Ping failed " + daysDown + 
											" days and SACHECK. Diagnostic faults: "+br.get(StateConstants.FAULTCODE));
									jobs++;
								}
							} else {
								StateUpdate.setHealthstatus(br.getName(), "Maintenance",
										authuser, "Ping failed " + daysDown + 
										" days. Diagnostic faults: "+br.get(StateConstants.FAULTCODE));
								jobs++;
							}  
							if (jobs >= maxJobs) {
								break;
							}
						} catch (Exception e1) {
							LOG.ERROR(DiagnosticsUtil.class, "Moving to maintenance failed for the asset:"+br.getName());
						}
					}
				}
			}
		}

	}

	public static void discoveryReport() {
		IndexManager indexManager = IndexManager.getInstance();
		if (!indexManager.hasIndex(indexManager.getMaster(), IndexManager.DISCOVERY_INDEX)) {
			return;
		}

		DiscoveryIndex index = (DiscoveryIndex)indexManager.getIndex(indexManager.getMaster(),
				IndexManager.DISCOVERY_INDEX);
		if (index == null || index.getMap() == null) {
			return;
		}

		LOG.INFO(DiagnosticsUtil.class, "Kicking off discoveryReport autorun");
		StringBuilder emailBody = new StringBuilder();
		emailBody.append("<table>");
		int count = 0;
		emailBody.append("<tr><td></td><td><b>FQDN</b></td><td><b>Asset ID</b>" +
				"</td><td><b>Compute Type</b></td><td><b>COS</b></td><td><b>Fault Code</b></td></tr>");
		for (Entity entity : index.getMap().values()) {
			if (IndexManager.SERVER.equals(entity.getType())) {                    
				if ("false".equals(entity.get(StateConstants.PINGSTATUS))) {
					Servers.serverExtensions(indexManager.getMaster(), entity);
					if (entity.contains(StateConstants.FAULTCODE) && 
							!"SACHECK".equalsIgnoreCase(entity.get(StateConstants.ADMINSTATUS)) && 
							!"Maintenance".equalsIgnoreCase(entity.get(StateConstants.HEALTHSTATUS))) {
						count++;
						emailBody.append("<tr>");
						emailBody.append("<td>" + count + ". " + "</td>");
						emailBody.append("<td>" + entity.get(StateConstants.HOSTNAME) + "</td>");
						emailBody.append("<td>" + entity.get(StateConstants.ASSETID) + "</td>");
						emailBody.append("<td>" + entity.get(StateConstants.COMPUTETYPE) + "</td>");
						emailBody.append("<td>" + entity.get(StateConstants.CLASS_OF_SERVICE) + "</td>");
						emailBody.append("<td>" + entity.get(StateConstants.FAULTCODE) + "</td>");
						emailBody.append("</tr>");
					}
				}
			}
		}
		emailBody.append("</table>");
		//EmailNotify.notifyDiscovery(emailBody.toString(), 
		//		PaasContext.getProperty("ctx.mail.discovery.notify"), count);
	}

	public static void notifyExcessMaintenance() {
		IndexManager indexManager = IndexManager.getInstance();
		SearchIndex sindex = (SearchIndex)indexManager.getIndex(indexManager.getMaster(), IndexManager.TYPEAHEAD_INDEX);  

		if (sindex == null) {
			LOG.WARN(DiagnosticsUtil.class, "No typeahead index found, skipping mail notification about excess maintenance boxes per day");
			return;
		}

		int maintenancecount = 0;
		if (sindex != null && sindex.getList() != null) {
			for (Entity e : sindex.getList()) {
				if (IndexManager.ASSET.equals(e.getType()) && 
						"Maintenance".equalsIgnoreCase(e.get(StateConstants.HEALTHSTATUS))) {
					String faultDays = e.get(StateConstants.FAULTDAYS);
					if (StringUtils.isNotBlank(faultDays)) {
						int maintDays = Integer.parseInt(faultDays);
						if (maintDays == 1) {
							maintenancecount++;
						} else {
							continue;
						}

					} 
				}      
			}
		}
		LOG.DEBUG(DiagnosticsUtil.class, "Maintenance Count:"+maintenancecount);
		if (maintenancecount > PaasContext.getIntProperty("indexer.maintenance.maxcountnotify", 100)) {
			String email = PaasContext.getProperty("indexer.maintenance.emailnotify", "kchitta@ebay.com");
			StringBuilder emailBody = new StringBuilder();
			emailBody.append("<table>");
			emailBody.append("<tr>");
			emailBody.append("<td> Number of assets moved to maintenance last day is: </td>");
			emailBody.append("<td>" + maintenancecount + "</td>");
			emailBody.append("</tr>");
			emailBody.append("<tr>");
			emailBody.append("<td> Please look into <a href='https://reparo.stratus.ebay.com/reparo/search/assets/Faulty'>Reparo Faulty Assets</a> page to verify</td>");
			emailBody.append("</tr>");
			emailBody.append("</table>");
			if (StringUtils.isNotBlank(email)) {
				EmailNotify.notifyExcessMaintenance(emailBody.toString(), 
						email, maintenancecount);
			} 
		}

	}
}
