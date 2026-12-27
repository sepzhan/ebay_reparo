package com.ebay.cloud.reparo.jobs.maf.sharkactions;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.MAF;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.bm.management.GetPodPerfromResponse;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.tess.TessClusterInfoDBAccess;
import com.ebay.cloud.reparo.bm.management.tess.TessComputeNode;
import com.ebay.cloud.reparo.bm.management.tess.TessGetMetadataRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessGetPodRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.delos.DelosManager;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

public class MafValidateRackTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.MafValidateRack", "MafValidateRack");

    public static Entity describe() {
        return DescribeUtils.describeStage("MafValidateRackTask", 
            Entity.MAF_SERVICE, "Validate rack health proactively to keep it ready for future maintenances.");
    }

    @SuppressWarnings("unchecked")
	public boolean execute(JobContext ctx) throws Exception {

        RollingTimer rt = Task.copy();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        final String target = jsonInput.getString(JobConstants.TARGETS);
        String status = null;
        List<String> unhealthyPools = new ArrayList<String>();
        List<String> cassiniUnhealthyPools = new ArrayList<String>();
        List<String> c3UnhealthyPools = new ArrayList<String>();
        HashMap<String,List<String>> tessUnhealthyPools = new HashMap<String,List<String>>();
        List<String> hmflist = new ArrayList<String>();
        
        Entity erack = MafDao.getRackData(target);
		String rrs = null;
		String prevrun = null;
		String prevstatus = null;
		String prevfpools = null;
		if (erack != null) {
			rrs = erack.get("rr");
			prevrun = erack.get("last_run_end");
			prevstatus = erack.get("last_status");
			prevfpools = erack.get("last_fpools");
		}

        try {
            rt.start();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_MAF_VALIDATE_RACK);
            String cmsquery = "Rack[@resourceId=\"" + target + "\"].assets[@assetType=\"Server\"]{@resourceId}";
            String hosts = StateServer.getInstance().getRackAssets(cmsquery);
            
            HashMap<String,Entity> eList = new HashMap<String,Entity>();
			String sourceRr = null;
			boolean multipleRr = false;
			List<String> totalLive = new ArrayList<String>();
			List<String> totalWarmcache = new ArrayList<String>();
			List<String> zoomFqdns = new ArrayList<String>();
			List<String> zoomLive = new ArrayList<String>();
			List<String> zoomWarmcache = new ArrayList<String>();
			List<String> cassiniFqdns = new ArrayList<String>();
			List<String> cassiniLive = new ArrayList<String>();
			List<String> cassiniWarmcache = new ArrayList<String>();
			List<String> hadoopFqdns = new ArrayList<String>();
			List<String> hadoopLive = new ArrayList<String>();
			List<String> hadoopWarmcache = new ArrayList<String>();
			List<String> c3Fqdns = new ArrayList<String>();
			List<String> c3Live = new ArrayList<String>();
			List<String> c3Warmcache = new ArrayList<String>();
			List<String> tessFqdns = new ArrayList<String>();
			List<String> tessLive = new ArrayList<String>();
			List<String> tessWarmcache = new ArrayList<String>();
			List<String> storageFqdns = new ArrayList<String>();
			List<String> storageLive = new ArrayList<String>();
			List<String> storageWarmcache = new ArrayList<String>();
			HashMap<String,String> fqdnEnvMap = new HashMap<String,String>();
			List<String> faultyLoms = new ArrayList<String>();
			String faultyLomMsg = null;

			String emsg = null;
			List<String> noFqdnList = new ArrayList<String>();
			if (StringUtils.isBlank(hosts)) {
				emsg = "No assets found in CMS for the given rack.";
				ctx.changeJobData(JobStatusEnum.EXECUTING, emsg);
				status = "inconclusive";
				String ostatus = getOverallStatus(rrs, prevstatus, status);
				MafDao.updateJobCompleted(target, prevrun, prevstatus, prevfpools, status, unhealthyPools.toString(), ostatus, hmflist.toString());
				return true;
			} else {
				String[] hlist = hosts.split("[\\s,]+");
				for (String assetid: hlist) {
					String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
					EntityResult result = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
					Entity asset = result.getSingle();
					String rr = asset.get(StateConstants.RESERVED_RESOURCE);
					String owner = asset.get(StateConstants.OWNER);
					
					String lping = "down";
					BMC ebmc = new BMC(rack, assetid, asset.get(StateConstants.MANUFACTURER),
							asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null,
							asset.get(StateConstants.BMC_IPADDRESS), null);
					
					String lomIP = ebmc.getOSPIP();
					if (StringUtils.isBlank(lomIP)) {
						EntityResult lresult = StateServer.getInstance().lomOnAsset(assetid, StateServer.SOURCE.DEFAULT);
						if (lresult != null && lresult.getResult() != null) {
							Entity lom = lresult.getSingle();
							if (lom != null) {
								lomIP = lom.getName();
								ebmc.setLomIp(lomIP);
							}
						}
					}
					if (StringUtils.isNotBlank(lomIP)) {
						if (NetworkUtil.ping(lomIP, 1)) {
							String ipmiresp = ebmc.exeCommonIPMICommand("power status", 5, 1);
							if (StringUtils.isNotBlank(ipmiresp) && ipmiresp.toLowerCase().contains("power is o")) {
								lping = "up";
							} else {
								LOG.INFO(this, "Lom is pingable but ipmi cmd test failed for " + assetid);
								lping = "cmd-failure";
								faultyLoms.add(assetid);
							}
						} else {
							LOG.INFO(this, "Lom is not pingable for " + assetid);
							faultyLoms.add(assetid);
						}
					} else {
						LOG.INFO(this, "Lom is missing for " + assetid);
						lping = "missing-lomip";
						faultyLoms.add(assetid);
					}
					
					EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, StateServer.SOURCE.DEFAULT);
					String fqdn = null;
					String computeType = "Warmcache";
					String az = null;
					if (noderesult != null && noderesult.getTotalNum() == 1) {
						if (!(StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") || StringUtils.equalsIgnoreCase(rr, "RR-Hadoop") 
								|| StringUtils.equalsIgnoreCase(rr, "RR-Cassini") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO")
								|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
								|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS")
								|| StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay")
								|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW") 
								|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
								|| StringUtils.equalsIgnoreCase(rr, "RR-Zoom") || StringUtils.equalsIgnoreCase(rr, "RR-Storage")
								|| StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud") || StringUtils.equalsIgnoreCase(rr, "RR-SLB"))) {
							emsg = rr + " is not currently supported in MAF. Health status is UNKNOWN.";
							ctx.changeJobData(JobStatusEnum.EXECUTING, emsg);
							status = "inconclusive";
							String ostatus = getOverallStatus(rrs, prevstatus, status);
							MafDao.updateJobCompleted(target, prevrun, prevstatus, prevfpools, status, unhealthyPools.toString(), ostatus, hmflist.toString());
							return true;
						} else {
							if (StringUtils.isBlank(sourceRr)) {
								sourceRr = rr;
							} else if (!StringUtils.equalsIgnoreCase(sourceRr, rr)){
								multipleRr = true;
							}
						}
						Entity nodeServer = noderesult.getFirst();
						fqdn = nodeServer.get("fqdn");
						if (StringUtils.isBlank(fqdn)) {
							noFqdnList.add(assetid);
							continue;
						}
						totalLive.add(assetid);
						String env = StateServer.getInstance().getEnvLabel(fqdn);
						fqdnEnvMap.put(fqdn, env);
						if ((StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") 
								|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
								|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS")
								|| StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay")
								|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW") 
								|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
								|| StringUtils.equalsIgnoreCase(rr, "RR-Eval") || StringUtils.equalsIgnoreCase(rr, "RR-Storage")
								|| StringUtils.equalsIgnoreCase(rr, "RR-Hadoop") || StringUtils.equalsIgnoreCase(rr, "RR-Zoom")
								|| StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud") || StringUtils.equalsIgnoreCase(rr, "RR-SLB")) 
								&& StringUtils.startsWithIgnoreCase(env, "tess")) {
							computeType = "TessNode";
						} else {
							computeType = nodeServer.get(StateConstants.COMPUTETYPE);
							if (StringUtils.equals(computeType, "C3hypervisor")) {
								computeType = "C3Hypervisor";
								az = StateServer.getInstance().getHypervisorAZ(fqdn);
							} else {
								computeType = "Baremetal";
							}
						}
						
						if (StringUtils.equalsIgnoreCase(computeType, "TessNode")) {
							String dedicated = null;
							try {
								TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(assetid);
								dedicated = tci.getDedicated();
							} catch (Exception e) {
								LOG.ERROR(MAF.class, e, "Dedicated is null for: " + assetid);
							}
							if (StringUtils.equalsIgnoreCase(dedicated, "hadoop") || StringUtils.equalsIgnoreCase(dedicated, "tokenization")) {
								hadoopLive.add(assetid);
								hadoopFqdns.add(fqdn);
								computeType = "Baremetal";
							} else {
								tessLive.add(assetid);
								tessFqdns.add(fqdn);
							}
						} else if (StringUtils.equalsIgnoreCase(computeType, "C3Hypervisor")) {
							c3Live.add(assetid);
							c3Fqdns.add(fqdn);
						} else if (StringUtils.equalsIgnoreCase(computeType, "Baremetal")) {
							if (StringUtils.equalsIgnoreCase(rr, "RR-Zoom")) {
								zoomLive.add(assetid);
								zoomFqdns.add(fqdn);
							} else if (StringUtils.equalsIgnoreCase(rr, "RR-Storage")) {
								storageLive.add(assetid);
								storageFqdns.add(fqdn);
							} else if (StringUtils.equalsIgnoreCase(rr, "RR-Hadoop")) {
								hadoopLive.add(assetid);
								hadoopFqdns.add(fqdn);
							} else if (StringUtils.equalsIgnoreCase(rr, "RR-Cassini")) {
								cassiniLive.add(assetid);
								cassiniFqdns.add(fqdn);
							} else if (StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO") 
									|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
									|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS")
									|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW") 
									|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
									|| StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay") || StringUtils.equalsIgnoreCase(rr, "RR-Eval")) {
								c3Live.add(assetid);
								c3Fqdns.add(fqdn);
							} else {
								emsg = rr + " of compute-type: " + computeType + " is not currently supported in MAF. Health status is UNKNOWN.";
								ctx.changeJobData(JobStatusEnum.EXECUTING, emsg);
								status = "inconclusive";
								String ostatus = getOverallStatus(rrs, prevstatus, status);
								MafDao.updateJobCompleted(target, prevrun, prevstatus, prevfpools, status, unhealthyPools.toString(), ostatus, hmflist.toString());
								return true;
							}
						}
					} else {
						totalWarmcache.add(assetid);
						if (StringUtils.equalsIgnoreCase(rr, "RR-Zoom")) {
							zoomWarmcache.add(assetid);
						} else if (StringUtils.equalsIgnoreCase(rr, "RR-Storage")) {
							storageWarmcache.add(assetid);
						} else if (StringUtils.equalsIgnoreCase(rr, "RR-Hadoop")) {
							hadoopWarmcache.add(assetid);
						} else if (StringUtils.equalsIgnoreCase(rr, "RR-Cassini")) {
							cassiniWarmcache.add(assetid);
						} else if (StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") && !StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess)) {
							c3Warmcache.add(assetid);
						} else if (StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud") 
								|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
								|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS")
								|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW") 
								|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
								|| StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay") || StringUtils.equalsIgnoreCase(rr, "RR-SLB")) {
							tessWarmcache.add(assetid);
						} else {
							if (StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess)) {
								tessWarmcache.add(assetid);
							} else {
								LOG.INFO(this, "Skipping health check on warmcache asset: " + asset + ", RR: " + rr + ", owner: " + owner);
							}
						}
					}
					Entity easset = new Entity(Entity.MAF_SERVICE, "dbrecord", assetid);
					easset.set("fqdn", fqdn);
					easset.set("rr", rr);
					easset.set("owner", owner);
					easset.set("ctype", computeType);
					easset.set("az", az);
					easset.set("lom_status", lping);
					eList.put(assetid, easset);
				}
				if (faultyLoms.size() > 0) {
					faultyLomMsg = "Assets with faulty LOM: " + faultyLoms.toString() + ". ";
				}
			}
			
			Entity pdetails = new Entity(Entity.MAF_SERVICE, "rack validation", target);			
			String message = null;
			StringBuilder msb = new StringBuilder();	
			
			if (totalLive.size() <= 0) {
				message = "There are no provisioned assets to check health. Considering the rack as healthy.";
				ctx.changeJobData(JobStatusEnum.EXECUTING, message);
				status = "healthy";
				String ostatus = getOverallStatus(rrs, prevstatus, status);
				MafDao.updateJobCompleted(target, prevrun, prevstatus, prevfpools, status, unhealthyPools.toString(), ostatus, hmflist.toString());
				return true;
			}
			if (zoomLive.size() > 0 || zoomWarmcache.size() > 0) {
				String zoomMessage = "Zoom health is UNKNOWN.";
				if (zoomLive.size() > 0) {
					String[] fqdnArr =  zoomFqdns.toArray(new String[zoomFqdns.size()]);
					String zres = ProctorManager.getInstance().checkZstoreHealth(fqdnArr);
					JSONObject zresult = null;
					if (!StringUtils.isBlank(zres)) {
						zresult = JSONObject.fromObject(zres);
						if (zresult != null && zresult.containsKey("check-result")) {
							String zstatus = zresult.getString("check-result");
							if (StringUtils.equalsIgnoreCase(zstatus, "pass")) {
								zoomMessage = "Zoom health check SUCCEEDED.";
							} else if (StringUtils.equalsIgnoreCase(zstatus, "failure")) {
								zoomMessage = "Zoom health check FAILED: " + (zresult.containsKey("error-msg") ? zresult.getString("error-msg") : "") + ".";
							}
						}
					}
				}
				List<Entity> zoomHealthResult = MAF.checkServerHealth(eList, zoomFqdns, zoomWarmcache, "RR-Zoom");
				pdetails.set("zoomHealthMessage", zoomMessage);
				msb.append(zoomMessage);
				pdetails.addChildren("zoomHealthResult", zoomHealthResult);
				
			}
			if (storageLive.size() > 0 || storageWarmcache.size() > 0) {
				String storageMessage = "Storage health check SUCCEEDED";
				List<Entity> storageHealthResult = new ArrayList<Entity>();
				
				if (storageLive.size() > 0) {
					for (String assetid : storageLive) {
						String fqdn = eList.get(assetid).get("fqdn");
						String sping = "down";
						if (NetworkUtil.ping(fqdn, 1)) {
							sping = "up";
						}
						//Ceph cms query
						String arch = StateServer.getInstance().getHostArchitecture(fqdn);
						//Env label from CMS
						String env = fqdnEnvMap.get(fqdn);
						String ctype = eList.get(assetid).get("ctype");
						String dedicated = null;
						
						if (StringUtils.equalsIgnoreCase(ctype, "TessNode")) {
							if (StringUtils.equalsIgnoreCase(arch, "ceph")) {
								dedicated = "Ceph";
							} else {
								try {
									TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(assetid);
									dedicated = tci.getDedicated();
									if (StringUtils.equalsIgnoreCase(dedicated, "sds")) {
										dedicated = "NuBlox";
									}
								} catch (Exception e) {
									LOG.ERROR(MAF.class, e, "Dedicated is null from DB for: " + assetid);
									dedicated = env;
								}
							}
						} else if (StringUtils.equalsIgnoreCase(ctype, "Baremetal")) {
							if (StringUtils.equalsIgnoreCase(arch, "ceph")) {
								dedicated = "Ceph";
							} else {
								dedicated = env;
							}
						}
						Entity ehealth = new Entity(Entity.HEALTH_SERVICE, "status", assetid);
						ehealth.set("assetid", assetid);
						ehealth.set("hostname", fqdn);
						ehealth.set("rr", eList.get(assetid).get("rr"));
						ehealth.set("ping_status", sping);
						ehealth.set("lom_status", eList.get(assetid).get("lom_status"));
						ehealth.set("storage_type", dedicated);
						storageHealthResult.add(ehealth);
						
					}
				}
				if (storageWarmcache.size() > 0) {
					for (String assetid : storageWarmcache) {
						Entity ehealth = new Entity(Entity.HEALTH_SERVICE, "status", assetid);
						ehealth.set("assetid", assetid);
						ehealth.set("hostname", "warmcache");
						ehealth.set("rr", eList.get(assetid).get("rr"));
						ehealth.set("ping_status", null);
						ehealth.set("lom_status", eList.get(assetid).get("lom_status"));
						ehealth.set("storage_type", null);
						storageHealthResult.add(ehealth);
					}
				}		
				pdetails.set("storageHealthMessage", storageMessage);
				msb.append(storageMessage);
				pdetails.addChildren("storageHealthResult", storageHealthResult);
				
			}
			if (hadoopLive.size() > 0 || hadoopWarmcache.size() > 0) {
				String hadoopMessage = "Hadoop health check SUCCEEDED";
				DelosManager delos = DelosManager.getInstance();
				if (hadoopLive.size() > 0) {
					String[] assetArr =  hadoopLive.toArray(new String[hadoopLive.size()]);
					Entity dres = delos.execute("precheck", null, ctx.getJobStateData().getOwner(), "proactive scan", assetArr);
					if (dres.contains("success") && StringUtils.equalsIgnoreCase(dres.get("success"), "true")) {
						hadoopMessage = "Hadoop health check SUCCEEDED";
					} else {
						hadoopMessage = "Hadoop health check FAILED: " + (dres.contains("message") ? dres.get("message") : "");
					}
				}
				List<Entity> hadoopHealthResult = MAF.checkServerHealth(eList, hadoopFqdns, hadoopWarmcache, "RR-Hadoop");
				pdetails.set("hadoopHealthMessage", hadoopMessage);
				msb.append(hadoopMessage);
				pdetails.addChildren("hadoopHealthResult", hadoopHealthResult);
				
			} 
			if (cassiniLive.size() > 0 || cassiniWarmcache.size() > 0) {
				String cassiniMessage = null;
				List<Entity> cassiniHealthResult = new ArrayList<Entity>();				
				StringBuilder sb = new StringBuilder();
				boolean unhealthypool = false;
				boolean noncache = false;
				if (cassiniLive.size() > 0) {
					List<String> columns = new ArrayList<String>();
					HashMap<String, List<String>> poolfqdns = new HashMap<String, List<String>>();
					HashMap<String, String> poolhealth = new HashMap<String, String>();
					List<Entity> assets = new ArrayList<Entity>();
					boolean dupcol = false;					
					for (String assetid : cassiniLive) {
						Entity instance = null;
						Entity si = null;
						EntityResult instanceRes = null;
						if (StringUtils.equalsIgnoreCase(eList.get(assetid).get("owner"), StateConstants.MANAGEDBY_Tess)) {
							instanceRes = StateServer.getInstance().getCompute(assetid, true);
						} else {
							instanceRes = StateServer.getInstance().getCompute(assetid, false);
						}
						if (instanceRes != null && instanceRes.getTotalNum() == 1) {
							instance = instanceRes.getFirst();
						}
						
						String fqdn = eList.get(assetid).get("fqdn");
						String sping = "down";
						if (NetworkUtil.ping(fqdn, 1)) {
							sping = "up";
						}
						String sinst = null;
						String app = null;
						String col = null;
						String computeip = null;
						String vcluster = null;
						if (instance != null) {
							EntityResult res = null;
							if (StringUtils.equalsIgnoreCase(eList.get(assetid).get("owner"), StateConstants.MANAGEDBY_Tess)) {
								res = StateServer.getInstance().getServiceInstance(assetid, true);
							} else {
								res = StateServer.getInstance().getServiceInstance(assetid, false);
							}
							if (res != null && res.getTotalNum() == 1) {
								si = res.getFirst();											
								sinst = si.get("odbMoName");
								app = si.get("appServiceId");
								
								if (poolfqdns.containsKey(app)) {
									List<String> pfqdns = poolfqdns.get(app);
									pfqdns.add(instance.get("label"));
									poolfqdns.put(app, pfqdns);
								} else {
									List<String> pfqdns = new ArrayList<String>();
									pfqdns.add(instance.get("label"));
									poolfqdns.put(app, pfqdns);
								}
								
								col = StateServer.getInstance().getColumn(sinst);
								if (StringUtils.isNotBlank(col)) {
									if (columns.contains(col)) {
										dupcol = true;
									} else {
										columns.add(col);
									}
								}
							} else {
								computeip = instance.get("resourceId");
								vcluster = StateServer.getInstance().getVcluster(computeip);
							}
						}
						
						Entity easset = new Entity(Entity.MAF_SERVICE, "dbrecord", assetid);
						easset.set("assetid", assetid);
						easset.set("hostname", fqdn);
						easset.set("rr", eList.get(assetid).get("rr"));
						easset.set("ping_status", sping);
						easset.set("lom_status", eList.get(assetid).get("lom_status"));
						easset.set("column", col);
						easset.set("pool", app);
						easset.set("vcluster", vcluster);
						assets.add(easset);
					}
					if (dupcol) {
						sb.append("Two or more assets belong to same column. ");
					}
					
					for (Map.Entry<String, List<String>> entry : poolfqdns.entrySet()) {
						String pool = entry.getKey();
						List<String> vms = entry.getValue();
						if (ProctorManager.getInstance().checkPaasAppHealth(pool, vms)) {
							poolhealth.put(pool, "healthy");
						} else {
							poolhealth.put(pool, "unhealthy");
							cassiniUnhealthyPools.add(pool);
						}
					}
					
					for (Entity easset : assets) {
						String cstatus = null;
						if (StringUtils.equals(easset.get("ping_status"), "down")) {
							cstatus = "Node is down, ok to proceed";
						} else {
							String assetid = easset.get("assetid");
							String owner = eList.get(assetid).get("owner");
							boolean tess = false;
							//if managedby=tess, check if cassini pod is up
							boolean nopods = false;
							boolean missingPods = false;
							boolean podup = false;
							if (StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess)) {
								tess = true;
								//get pods from Tess api
								List<String> epods = new ArrayList<String>();
								TessGetPodRequest req = new TessGetPodRequest(assetid);
								GetPodPerfromResponse resp1 = (GetPodPerfromResponse)req.perform();
								if (resp1.getStatus()) {
									JsonObject res = resp1.getGsonResult();
									JsonArray pods = res.getAsJsonArray("response");
									if (pods.size() > 0) {
										for (int i=0; i < pods.size(); i++) {
											try {
												JsonObject pod = pods.get(i).getAsJsonObject();
												JsonObject podMetadata = pod.getAsJsonObject("metadata");
												String namespace = podMetadata.get("namespace").getAsString();
												if (StringUtils.equalsIgnoreCase(namespace, "cassini-system")) {
													JsonObject stat = pod.getAsJsonObject("status");
													String phase = stat.get("phase").getAsString();
													if (StringUtils.equalsIgnoreCase(phase, "Running")) {
														String podip = stat.get("podIP").getAsString();
														epods.add(podip);
													}
												} else {
													continue;
												}
											} catch (Exception e) {
												LOG.ERROR(this, e, "Exception occurred while fetching one of the pods details for " + assetid);
												continue;
											}
										}
									}
									if (epods.size() > 0) {
										for (String pip : epods) {
											if (NetworkUtil.ping(pip, 1)) {
												podup = true;
												break;
											} else {
												continue;
											}
										}
									} else {
										nopods = true;
									}
								} else {
									LOG.INFO(this, "TessGetPods api for Cassini node failed, response: " + resp1.getResult());
									missingPods = true;
								}
							}
							if (tess) {
								if (nopods) {
									cstatus = "No Cassini pods found, ok to proceed";
								} else if (!missingPods && !podup) {
									cstatus = "Cassini pod is down, ok to proceed";
								}
							}
							if (!tess || missingPods || podup) {
								String pool = easset.get("pool");
								String vcluster = easset.get("vcluster");
								if (pool != null) {
									cstatus = poolhealth.get(pool);
									if (StringUtils.equals(cstatus, "unhealthy")) {
										unhealthypool = true;
									}
								} else if (vcluster != null) {
									if (vcluster.startsWith("cassini") && vcluster.contains("cache")) {
										cstatus = "cache vcluster";
									} else if (vcluster.startsWith("cassini") && vcluster.contains("decommed")) {
										cstatus = "decommed vcluster";
									} else if (vcluster.startsWith("cassini-testing")) {
										cstatus = "test vcluster";
									} else {
										cstatus = "not a cache/decommed/test vcluster";
										noncache = true;
									}
								}
							}
						}
						easset.set("health_status", cstatus);
						cassiniHealthResult.add(easset);
					}
				}						
				if (cassiniWarmcache.size() > 0) {
					for (String assetid : cassiniWarmcache) {
						Entity easset = new Entity(Entity.MAF_SERVICE, "dbrecord", assetid);
						easset.set("assetid", assetid);
						easset.set("hostname", "warmcache");
						easset.set("rr", eList.get(assetid).get("rr"));
						easset.set("ping_status", null);
						easset.set("lom_status", eList.get(assetid).get("lom_status"));
						easset.set("column", null);
						easset.set("pool", null);
						easset.set("vcluster", null);
						easset.set("health_status", null);
						cassiniHealthResult.add(easset);
					}
				}
				if (unhealthypool) {
					sb.append("One or more pools are unhealthy. ");
				}
				if (noncache) {
					sb.append("One or more assets don't belong to cache/decommed vcluster. ");
				}
				
				String msg = sb.toString();
				if (StringUtils.isBlank(msg)) {
					sb.append("Cassini health check SUCCEEDED");
				} else if (msg.contains("unhealthy") || msg.contains("column")) {
					sb.append("Cassini health check FAILED.");
				} else if (msg.contains("vcluster")) {
					sb.append("Cassini health is UNKNOWN. Assets cannot be scheduled for maintenance until Cassini team confirms.");
				}
				cassiniMessage = sb.toString();
				pdetails.set("cassiniHealthMessage", cassiniMessage);
				msb.append(cassiniMessage);
				pdetails.addChildren("cassiniHealthResult", cassiniHealthResult);
				
			} 
			if (c3Live.size() > 0 || c3Warmcache.size() > 0) {
				String c3Message = null;
				boolean unhealthy = false;
				String c3hosts = null;
				if (c3Live.size() > 0) {
					String str = c3Fqdns.toString();
					c3hosts = str.substring(1, str.length()-1);
				}
				List<Entity> c3HealthResult = MAF.checkPoolHealthNew(eList, c3hosts, c3Warmcache, c3UnhealthyPools);
				for (Entity ehealth : c3HealthResult) {
					if (!StringUtils.equals(ehealth.get("unhealthy_apps"), "-")) {
						unhealthy = true;
						break;
					}
				}
				if (unhealthy) {
					c3Message = "C3 health check FAILED";
				} else {
					int maxNotice = 0;
					for (Entity ehealth : c3HealthResult) {
						int notice = Integer.parseInt(ehealth.get("advance_notice"));
						if (notice > maxNotice) {
							maxNotice = notice;
						}
					}
					c3Message = "C3 health check SUCCEEDED";
				}
				pdetails.set("c3HealthMessage", c3Message);
				msb.append(c3Message);
				pdetails.addChildren("c3HealthResult", c3HealthResult);
				
			} 
			if (tessLive.size() > 0 || tessWarmcache.size() > 0) {
				String tessMessage = null;
				List<Entity> tessHealthResult = new ArrayList<Entity>();
				String fd = null;
				StringBuilder sb = new StringBuilder();
				boolean newfd = false;
				//boolean invalidpool = false;
				boolean hasbatch = false;
				boolean invalidrole = false;
				boolean invalidnamespace = false;
				boolean missingMetadata = false;
				boolean missingPoddata = false;
				
				List<String> blacklist = MafDao.getTessBlacklist();
				HashMap<String,PerformResponse> assetMetadataMap = new HashMap<String,PerformResponse>();
				HashMap<String,PerformResponse> assetPodsMap = new HashMap<String,PerformResponse>();
				
				for (String assetid : tessLive) {
					String role = null;
					String comments = null;
					String efd = null;
					String pool = null;
					String fqdn = eList.get(assetid).get("fqdn");
					String sping = "down";
					if (NetworkUtil.ping(fqdn, 1)) {
						sping = "up";
					}
					Entity easset = new Entity(Entity.MAF_SERVICE, "tessrecord", assetid);
					try {
						TessGetMetadataRequest req = new TessGetMetadataRequest(assetid);
						PerformResponse resp = req.perform();
						assetMetadataMap.put(assetid, resp);
						if (resp.getStatus()) {
							JSONObject res = resp.getResult();
							JSONObject metadata = res.getJSONObject("response").getJSONObject("labels");
							efd = metadata.getString("failure-domain.tess.io/network-device");
							pool = "-";
							if (metadata.containsKey("nodepool")) {
							        pool = metadata.getString("nodepool");
							}
							if (metadata.containsKey("k8s.tess.io/role")) {
							        role = metadata.getString("k8s.tess.io/role");
							}
							fqdn = metadata.getString("node.tess.io/node_fqdn");									
							easset.set("assetid", assetid);
							easset.set("fqdn", fqdn);
							easset.set("rr", eList.get(assetid).get("rr"));
							easset.set("ping_status", sping);
							easset.set("lom_status", eList.get(assetid).get("lom_status"));
							easset.set("faultdomain", efd);
							easset.set("nodepool", pool);
							easset.set("role", role);
						} else {
							if (MafDao.tessFailureExists(assetid, "GetMetadata")) {
								MafDao.updateTessFailure(assetid, "GetMetadata", resp.getResult().getString("response"), ctx.getJobStateData().getOwner());
							} else {
								MafDao.insertTessFailure(assetid, "GetMetadata", resp.getResult().getString("response"), ctx.getJobStateData().getOwner());
							}
							LOG.ERROR(this, "GetMetadata request failed for " + assetid + ", response: " + resp.getResult());
							comments = "GetMetadata request failed";
							easset.set("assetid", assetid);
							easset.set("fqdn", fqdn);
							easset.set("rr", eList.get(assetid).get("rr"));
							easset.set("ping_status", sping);
							easset.set("lom_status", eList.get(assetid).get("lom_status"));
							easset.set("faultdomain", efd);
							easset.set("nodepool", pool);
							easset.set("role", role);
							easset.set("comments", comments);
							tessHealthResult.add(easset);
							missingMetadata = true;
							continue;
						}
					} catch (Exception e) {
						if (MafDao.tessFailureExists(assetid, "GetMetadata")) {
							MafDao.updateTessFailure(assetid, "GetMetadata", "Exception: " + e.getMessage(), ctx.getJobStateData().getOwner());
						} else {
							MafDao.insertTessFailure(assetid, "GetMetadata", "Exception: " + e.getMessage(), ctx.getJobStateData().getOwner());
						}
						LOG.ERROR(this, e, "Exception occurred while fetching Tess metadata for " + assetid);
						comments = "Exception occurred while fetching Tess metadata: " + e.getMessage();
						easset.set("assetid", assetid);
						easset.set("fqdn", fqdn);
						easset.set("rr", eList.get(assetid).get("rr"));
						easset.set("ping_status", sping);
						easset.set("lom_status", eList.get(assetid).get("lom_status"));
						easset.set("faultdomain", efd);
						easset.set("nodepool", pool);
						easset.set("role", role);
						easset.set("comments", comments);
						tessHealthResult.add(easset);
						missingMetadata = true;
						continue;
					}
												
					if (!(StringUtils.equalsIgnoreCase(role, "master") || StringUtils.equalsIgnoreCase(role, "salt-master"))) {
						try {
							TessGetPodRequest req1 = new TessGetPodRequest(assetid);
							GetPodPerfromResponse resp1 = (GetPodPerfromResponse)req1.perform();
							assetPodsMap.put(assetid, resp1);
							if (resp1.getStatus()) {
								JsonObject res1 = resp1.getGsonResult();
								JsonArray pods = res1.getAsJsonArray("response");
								if (pods.size() > 0) {
									for (int i=0; i < pods.size(); i++) {
										try {
											JsonObject pod = pods.get(i).getAsJsonObject();
											JsonObject podMetadata = pod.getAsJsonObject("metadata");
											String namespace = podMetadata.get("namespace").getAsString();
											
											if (StringUtils.equalsIgnoreCase(namespace, "hub") || StringUtils.equalsIgnoreCase(namespace, "kube-system") || 
													StringUtils.equalsIgnoreCase(namespace, "monitoring")) {
												continue;
											} else {	
												//------verify if namespace is blacklisted
												if (!blacklist.contains("namespace/"+namespace)) {
													JsonObject jstatus = pod.getAsJsonObject("status");
													String phase = jstatus.get("phase").getAsString();
													if (StringUtils.equalsIgnoreCase(phase, "Running")) {
														JsonArray containers = pod.getAsJsonObject("spec").getAsJsonArray("containers");
														if (containers.size() > 0) {
															for (int j=0; j < containers.size(); j++) {
																JsonObject container = containers.get(j).getAsJsonObject();
																String image = container.get("image").getAsString();
																if (StringUtils.startsWith(image, "hub.tess.io/raptorbatch/")) {
																	hasbatch = true;
																	break;
																}
															}
														}
														if (hasbatch) {
															comments = "Contains batch pods";
															break;
														}
													}
												} else {
													invalidnamespace = true;
													comments = "Contains pods from blacklisted namespace (" + namespace + ")";
													break;
												}
											}
										} catch (Exception e) {
											LOG.ERROR(this, e, "Exception occurred while fetching one of the pods details for " + assetid);
											continue;
										}
									}
								}
							} else {
								if (MafDao.tessFailureExists(assetid, "GetPods")) {
									MafDao.updateTessFailure(assetid, "GetPods", resp1.getResult().getString("response"), ctx.getJobStateData().getOwner());
								} else {
									MafDao.insertTessFailure(assetid, "GetPods", resp1.getResult().getString("response"), ctx.getJobStateData().getOwner());
								}
								LOG.ERROR(this, "GetPods request failed for " + assetid + ", response: " + resp1.getResult());
								comments = "GetPods request failed";
								missingPoddata = true;
							}
						} catch (Exception ex) {
							if (MafDao.tessFailureExists(assetid, "GetPods")) {
								MafDao.updateTessFailure(assetid, "GetPods", "Exception: " + ex.getMessage(), ctx.getJobStateData().getOwner());
							} else {
								MafDao.insertTessFailure(assetid, "GetPods", "Exception: " + ex.getMessage(), ctx.getJobStateData().getOwner());
							}
							LOG.ERROR(this, ex, "Exception occurred while fetching pods for " + assetid);
							comments = "Exception occurred while fetching pods: " + ex.getMessage();
							missingPoddata = true;
						}
					}
					easset.set("comments", comments);
					tessHealthResult.add(easset);
					
					if (StringUtils.isBlank(fd)) {
						fd = efd;
					} else {
						if (!StringUtils.equals(efd, fd)) {
							newfd = true;
						}
					}
				}
				if (tessWarmcache.size() > 0) {
					for (String assetid : tessWarmcache) {
						Entity easset = new Entity(Entity.MAF_SERVICE, "dbrecord", assetid);
						easset.set("assetid", assetid);
						easset.set("fqdn", "warmcache");
						easset.set("rr", eList.get(assetid).get("rr"));
						easset.set("ping_status", null);
						easset.set("lom_status", eList.get(assetid).get("lom_status"));
						easset.set("faultdomain", null);
						easset.set("nodepool", null);
						easset.set("role", null);
						easset.set("comments", null);
						tessHealthResult.add(easset);
					}
				}
				if (missingMetadata) {
					sb.append("One or more assets are missing metadata. ");
				}
				if (missingPoddata) {
					sb.append("One or more assets are missing pod information. ");
				}
				if (newfd) {
					sb.append("One or more assets do not belong to same fault domain. ");
				}
				if (invalidrole) {
					sb.append("One or more assets belong to blacklisted roles. ");
				}
				if (hasbatch) {
					sb.append("One or more assets contain batch pods. ");
				}
				if (invalidnamespace) {
					sb.append("One or more assets contain pods from blacklisted namespaces. ");
				}
				if (missingMetadata || missingPoddata || newfd || invalidrole || hasbatch || invalidnamespace) {
					sb.append("Tess filter checks FAILED. ");
				} else {
					sb.append("Tess filter checks SUCCEEDED. ");
				}
				if (PaasContext.getBooleanProperty("maf.tess.health.checks.enable", false)) {
					//done with filtering checks, check if there are any Tess-health violations
					int ufesPodCount = 0;
					boolean hasViolation = MAF.tessHealthCheck(tessLive, sb, tessUnhealthyPools, ufesPodCount, " proactive rack scan", assetMetadataMap, assetPodsMap);
					if (ufesPodCount > 0) {
						sb.append("Rack has " + ufesPodCount + " UFES pods. ");
					}
					if (hasViolation) {
						sb.append("Tess health check FAILED. ");
					} else {
						sb.append("Tess health check SUCCEEDED. ");
					}
				}			
				// RUN HEALTH MONITORS
				if (PaasContext.getBooleanProperty("maf.proactive.tess.health.monitors.enable", false)) {
					LOG.INFO(this, "Starting Tess health monitors check for rack: " + target);
					LOG.INFO(this, "Health monitor check target assets for " + target + " are: " + tessLive.toString());
					if (MAF.tessHealthMonitorsCheckPassed(tessLive, hmflist)) {
						sb.append("Tess health monitors check SUCCEEDED.");
					} else {
						sb.append("Tess health monitors check FAILED.");
					}
					LOG.INFO(this, "Completed Tess health monitors check for rack: " + target);
				}
				tessMessage = sb.toString();
				pdetails.set("tessHealthMessage", tessMessage);
				msb.append(tessMessage);
				pdetails.addChildren("tessHealthResult", tessHealthResult);
			}
			
			String temp = msb.toString();
			String prefix = null;
			String suffix = null;
			if (StringUtils.containsIgnoreCase(temp, "FAILED")) {
				status = "unhealthy";
				suffix = "Overall health check FAILED.";
			} else if (StringUtils.containsIgnoreCase(temp, "UNKNOWN")) {
				status = "inconclusive";
				suffix = "Overall health status is UNKNOWN.";
			} else {
				status = "healthy";
				suffix = "Overall health check SUCCEEDED.";
			}
			if (StringUtils.isNotBlank(faultyLomMsg)) {
				suffix = faultyLomMsg + suffix;
			}
			if (multipleRr) {
				prefix = "Given rack has assets that belong to multiple RR. ";
				message = prefix + suffix;
			} else {
				message = suffix;
			}
			if(noFqdnList.size() > 0) {
				message += " Skipped assets with missing fqdn: " + noFqdnList;
			}
			
			//parse pdetails
			List<Entity> zhosts = pdetails.getChildren("zoomHealthResult");
			List<Entity> shosts = pdetails.getChildren("storageHealthResult");
			List<Entity> hhosts = pdetails.getChildren("hadoopHealthResult");
			List<Entity> chosts = pdetails.getChildren("cassiniHealthResult");
			List<Entity> c3hosts = pdetails.getChildren("c3HealthResult");
			List<Entity> thosts = pdetails.getChildren("tessHealthResult");
			
			//display each RR-status message and all assets per RR
			if (zhosts != null && zhosts.size() > 0) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "---------------------" + pdetails.get("zoomHealthMessage") + "---------------------");
				//table?
				for (Entity host : zhosts) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Asset: " + host.get("assetid") + ", Hostname: " + host.get("hostname") + 
							", Reserved_Resource: " + host.get("rr") + ", Ping_Status: " + host.get("ping_status") + ", Lom_Status: " + host.get("lom_status") + 
							", Salt_Status: " + host.get("salt_status"));				
				}
			}
			if (shosts != null && shosts.size() > 0) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "---------------------" + pdetails.get("storageHealthMessage") + "---------------------");
				//table?
				for (Entity host : shosts) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Asset: " + host.get("assetid") + ", Hostname: " + host.get("hostname") + 
							", Reserved_Resource: " + host.get("rr") + ", Ping_Status: " + host.get("ping_status") + ", Lom_Status: " + host.get("lom_status") +
							", Storage_Type: " + host.get("storage_type"));				
				}
			}
			if (hhosts != null && hhosts.size() > 0) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "---------------------" + pdetails.get("hadoopHealthMessage") + "---------------------");
				for (Entity host : hhosts) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Asset: " + host.get("assetid") + ", Hostname: " + host.get("hostname") + 
							", Reserved_Resource: " + host.get("rr") + ", Ping_Status: " + host.get("ping_status") + ", Lom_Status: " + host.get("lom_status") +
							", Salt_Status: " + host.get("salt_status"));				
				}
			}
			if (c3hosts != null && c3hosts.size() > 0) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "---------------------" + pdetails.get("c3HealthMessage") + "---------------------");
				for (Entity host : c3hosts) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Asset: " + host.get("assetid") + ", Hostname: " + host.get("hostname") + 
							", Reserved_Resource: " + host.get("rr") + ", Ping_Status: " + host.get("ping_status") + ", Lom_Status: " + host.get("lom_status") +
							", Salt_Status: " + host.get("salt_status") + ", App_Status: " + host.get("app_status") + ", Unhealthy_Pools: " + host.get("unhealthy_apps") +
							", Comments: " + host.get("comment"));				
				}
			}
			if (chosts != null && chosts.size() > 0) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "---------------------" + pdetails.get("cassiniHealthMessage") + "---------------------");
				for (Entity host : chosts) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Asset: " + host.get("assetid") + ", Hostname: " + host.get("hostname") + 
							", Reserved_Resource: " + host.get("rr") + ", Ping_Status: " + host.get("ping_status") + ", Lom_Status: " + host.get("lom_status") +
							", Column: " + host.get("column") + ", Pool: " + host.get("pool") + ", Vcluster: " + host.get("vcluster") + ", Health_Status: " + host.get("health_status"));				
				}
			}
			if (thosts != null && thosts.size() > 0) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "---------------------" + pdetails.get("tessHealthMessage") + "---------------------", 50000);	
				for (Entity host : thosts) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Asset: " + host.get("assetid") + ", Hostname: " + host.get("fqdn") + 
							", Reserved_Resource: " + host.get("rr") + ", Ping_Status: " + host.get("ping_status") + ", Lom_Status: " + host.get("lom_status") +
							", Fault_Domain: " + host.get("faultdomain") + ", Pool: " + host.get("nodepool") + ", Role: " + host.get("role") + ", Comments: " + host.get("comments"));				
				}
				if (hmflist.size() > 0) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Health Monitors result: " + hmflist.toString());
				}
			}
			
			//show current status
			ctx.changeJobData(JobStatusEnum.EXECUTING, "---------------------" + message + "---------------------");
			
			//based on status (curstatus) and prev_latest_status (prevstatus), CALCULATE overall_status
			String ostatus = getOverallStatus(rrs, prevstatus, status);
			//unhealthyPools = ListUtils.union(cassiniUnhealthyPools, ListUtils.union(c3UnhealthyPools, tessUnhealthyPools));
			unhealthyPools.addAll(cassiniUnhealthyPools);
			unhealthyPools.addAll(c3UnhealthyPools);
			List<String> tupools = new ArrayList<String>();
			for (Map.Entry<String, List<String>> entry : tessUnhealthyPools.entrySet()) {
				String key = entry.getKey();
				String[] nug = key.split("\\|");
				tupools.add(nug[0]+"|"+nug[1]+"|"+nug[2]+"|"+nug[3]+"|"+nug[4]);
			}
			unhealthyPools.addAll(tupools);
			//write status to DB and move prev_latest to prev_set
			MafDao.updateJobCompleted(target, prevrun, prevstatus, prevfpools, status, unhealthyPools.toString(), ostatus, hmflist.toString());
			//-----record all unhealthy pools per domain
			for (String pool : cassiniUnhealthyPools) {
				String domain = "Cassini";
				if (MafDao.poolExists(pool, domain)) {
					MafDao.updatePoolLastIdentified(pool, domain, null, null);
				} else {
					MafDao.insertUnhealthyPool(pool, domain, null, "App", null, null);
				}
			}
			for (String pool : c3UnhealthyPools) {
				String domain = "C3";
				String type = "App";
				if (StringUtils.startsWith(pool, "db_cluster")) {
					type = "DB_Cluster";
				}
				if (MafDao.poolExists(pool, domain)) {
					MafDao.updatePoolLastIdentified(pool, domain, null, null);
				} else {
					MafDao.insertUnhealthyPool(pool, domain, null, type, null, null);
				}
			}
			for (Map.Entry<String, List<String>> entry : tessUnhealthyPools.entrySet()) {
				String pool = entry.getKey();
				String[] nug = pool.split("\\|");
				String namespace = nug[0];
				String cluster = nug[1];
				String asAttr = nug[2];
				String asValue = nug[3];
				String type = nug[4];
				String targeted = nug[5];
				String threshold = nug[6];
				String domain = "Tess";
				String pkey = namespace+"|"+cluster+"|"+asAttr+"|"+asValue+"|"+type;
				if (MafDao.poolExists(pkey, domain)) {
					MafDao.updatePoolLastIdentified(pkey, domain, targeted, threshold);
				} else {
					MafDao.insertUnhealthyPool(pkey, domain, cluster+"|"+namespace, type, targeted, threshold);
				}
			}
			
			return true;
            
        } catch (Exception e) {
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            LOG.ERROR(this, e, "Exception while validating rack in MAF: " + ctx.getJobId().toString());
            status = "inconclusive";
            String ostatus = getOverallStatus(rrs, prevstatus, status);
            MafDao.updateJobCompleted(target, prevrun, prevstatus, prevfpools, status, unhealthyPools.toString(), ostatus, hmflist.toString());
            ctx.changeJobData(JobStatusEnum.ERROR, e, "Exception while validating rack in MAF: " + e.getMessage());
            return false;
        } finally {
            rt.stop();
        }
    }
    
	public String getOverallStatus(String rrs, String prevStatus, String curStatus) {
		String ostatus = null;
		if (StringUtils.containsIgnoreCase(rrs, "RR-Hadoop")) {
			if (StringUtils.equalsIgnoreCase(prevStatus, "healthy") && StringUtils.equalsIgnoreCase(curStatus, "healthy")) {
				ostatus = "healthy";
			} else if (StringUtils.equalsIgnoreCase(prevStatus, "unhealthy") && StringUtils.equalsIgnoreCase(curStatus, "unhealthy")) {
				ostatus = "unhealthy";
			} else if (StringUtils.equalsIgnoreCase(prevStatus, "unhealthy") && StringUtils.equalsIgnoreCase(curStatus, "healthy")) {
				ostatus = "healthy";
			} else if (StringUtils.equalsIgnoreCase(prevStatus, "healthy") && StringUtils.equalsIgnoreCase(curStatus, "unhealthy")) {
				ostatus = "healthy";
			}
		} else if (StringUtils.containsIgnoreCase(rrs, "RR-Zoom") || StringUtils.containsIgnoreCase(rrs, "RR-Storage")) {
			ostatus = curStatus;
		} else if (StringUtils.containsIgnoreCase(rrs, "RR-OpenStratus") || StringUtils.containsIgnoreCase(rrs, "RR-Cassini") 
				|| StringUtils.containsIgnoreCase(rrs, "RR-TessIO") || StringUtils.containsIgnoreCase(rrs, "RR-TBZCloud") 
				|| StringUtils.containsIgnoreCase(rrs, "RR-NuData") || StringUtils.containsIgnoreCase(rrs, "RR-Pronto") || StringUtils.containsIgnoreCase(rrs, "RR-VectorDB") || StringUtils.containsIgnoreCase(rrs, "RR-NuSQL")
				|| StringUtils.containsIgnoreCase(rrs, "RR-Media") || StringUtils.containsIgnoreCase(rrs, "RR-SDS")
				|| StringUtils.equalsIgnoreCase(rrs, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rrs, "RR-CDTRW") 
				|| StringUtils.equalsIgnoreCase(rrs, "RR-Media-on-Edge")
				|| StringUtils.equalsIgnoreCase(rrs, "RR-AI-eBay") || StringUtils.containsIgnoreCase(rrs, "RR-SLB")) {
			if (StringUtils.isBlank(prevStatus)) {
				ostatus = curStatus;
			} else {			
				if (StringUtils.equalsIgnoreCase(prevStatus, "healthy") && StringUtils.equalsIgnoreCase(curStatus, "healthy")) {
					ostatus = "healthy";
				} else if (StringUtils.equalsIgnoreCase(prevStatus, "unhealthy") && (StringUtils.equalsIgnoreCase(curStatus, "unhealthy") || 
						StringUtils.equalsIgnoreCase(curStatus, "inconclusive"))) {
					ostatus = "unhealthy";
				} else if ((StringUtils.equalsIgnoreCase(prevStatus, "unhealthy") || StringUtils.equalsIgnoreCase(prevStatus, "inconclusive")) && 
						StringUtils.equalsIgnoreCase(curStatus, "healthy")) {
					ostatus = "healthy";
				} else if (StringUtils.equalsIgnoreCase(prevStatus, "healthy") && (StringUtils.equalsIgnoreCase(curStatus, "unhealthy") || 
						StringUtils.equalsIgnoreCase(curStatus, "inconclusive"))) {
					ostatus = "inconclusive";
				} else if (StringUtils.equalsIgnoreCase(prevStatus, "inconclusive") && StringUtils.equalsIgnoreCase(curStatus, "inconclusive")) {
					ostatus = "inconclusive";
				} else if (StringUtils.equalsIgnoreCase(prevStatus, "inconclusive") && StringUtils.equalsIgnoreCase(curStatus, "unhealthy")) {
					ostatus = "unhealthy";
				}
			}
		} else {
			ostatus = curStatus;
		}
		if (StringUtils.isBlank(ostatus)) {
			LOG.INFO(this, "Assigning current status as it did not fit into any defined category.");
			ostatus = curStatus;
		}
		return ostatus;
	}
}