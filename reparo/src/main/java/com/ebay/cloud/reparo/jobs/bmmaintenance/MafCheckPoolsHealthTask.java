package com.ebay.cloud.reparo.jobs.bmmaintenance;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.script.ScriptEngine;
import javax.script.ScriptEngineManager;
import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.content.editor.StringUtils;
import org.apache.commons.collections.ListUtils;
import org.jclouds.openstack.nova.v2_0.domain.Server.Status;
import org.apache.commons.lang3.math.NumberUtils;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

public class MafCheckPoolsHealthTask {
	
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.MafCheckPoolsHealth", "Check if the PaaS pools and DB clusters vms belong to, are healthy." +
        		"Reschedule the job if pool(s) are found unhealthy.");

    public static Entity describe() {
        return DescribeUtils.describeStage("MafCheckPoolsHealthTask", 
            Entity.PAAS_SERVICE, "Check if the PaaS pools and DB clusters vms belong to, are healthy." +
            		"Reschedule the job if pool(s) are found unhealthy.");
    }

    public boolean execute(JobContext ctx) throws Exception {

        RollingTimer rt = Task.copy(); 
        final JSONObject jsonInput = ctx.getJsonInput();
        final JSONObject jsonResult = ctx.getJsonResult();
        try {
            rt.start();
            String target = jsonInput.getString(JobConstants.NODE_SERVER);
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_POOL_HEALTH);
            
            if (jsonResult.containsKey(JobConstants.PROD_VMS)) {
            	 @SuppressWarnings("unchecked")
     			 List<String> prodVMs = (List<String>) jsonResult.get(JobConstants.PROD_VMS);
            	 Gson gson = new Gson();
     	         Type entityType = new TypeToken<List<Entity>>(){}.getType();
            	 List<Entity> vmlist = gson.fromJson(jsonResult.getString(JobConstants.VM_ENTITYLIST), entityType);
            	 HashMap<String, Entity> vmEntityMap = new HashMap<String, Entity>();
            	 HashMap<String, Entity> vmEntityMapByFqdn = new HashMap<String, Entity>();
            	 for (Entity vm: vmlist) {
 		        	vmEntityMap.put(vm.get("ips"), vm);
 		        	vmEntityMapByFqdn.put(vm.get("fqdn"), vm);
            	 }
            	 Type hmType = new TypeToken<HashMap<String, String>>() {}.getType();
            	 HashMap<String, String> novaMap = gson.fromJson(jsonResult.getString(JobConstants.NOVA_MAP), hmType);
            	 HashMap<String, List<String>> nuggetVmsMap = new HashMap<String, List<String>>();
            	 List<String> dbVms = new ArrayList<String>();
            	 List<String> cassandraVms = new ArrayList<String>();
            	 for (String vmip : prodVMs) {
            		 try {
            			 Entity ve = vmEntityMap.get(vmip);
            			 String az = ve.get("az");
            			 String uuid = ve.get("uuid");
            			 String fqdn = ve.get("fqdn");

            			 Entity nugget = PatchingDao.getNuggetDetails(az, uuid);
            			 if (nugget == null) {
            				 continue;
            			 }
            			 String type = nugget.get("type");
            			 String attribute = nugget.get("attribute");
            			 String nvalue = nugget.get("value");
            			 String pname = nugget.get("pname");

            			 //check if there is a health check defined for this VM type
            			 Entity rule = PatchingDao.getHealthCheckRule(type, attribute, nvalue);
            			 if (rule != null) {
            				 String expUrl = rule.get("url");
            				 String expResp = rule.get("response");
            				 if (!StringUtils.isNullOrEmpty(expUrl) && !StringUtils.isNullOrEmpty(expResp)) {
            					 String url = expUrl.replace("<FQDN>", fqdn);
                				 LOG.INFO(this, "Found health check url from rules table: " + url);
                				 Map<String, Object> resp = ProctorManager.getInstance().genericHealthCheck(url);
                				 if (resp.size() > 0) {
                					 String[] keyValPairs = expResp.split("&&");
                					 for (String pair : keyValPairs) {
                						 String[] kv = pair.split("==|>");
                						 String key = kv[0];
                						 if (resp.containsKey(key)) {
                							 String val = resp.get(key).toString();
                							 if (NumberUtils.isDigits(val)) {
                								 expResp = expResp.replace(key, val);
                							 } else {
                								 expResp = expResp.replace(key, "'" + val + "'");
                							 }
                						 }
                					 }
                					 // evaluate expResp
                					 ScriptEngineManager mgr = new ScriptEngineManager();
                					 ScriptEngine engine = mgr.getEngineByName("JavaScript");
                					 if ((boolean) engine.eval(expResp)) {
                						 LOG.INFO(this, "Health check succeeded for: " + vmip);
                						 continue;
                					 } else {
                						 LOG.INFO(this, "Health check failed for: " + vmip);
                						 jsonResult.put(JobConstants.RESCHEDULE_REASON, "Pool health check failed for: " + vmip);
                    					 ctx.setResult(jsonResult);
                    					 return false;
                					 }
                				 } else {
                					 jsonResult.put(JobConstants.RESCHEDULE_REASON, "Pool health check response is null for: " + vmip);
                					 ctx.setResult(jsonResult);
                					 return false;
                				 }
            				 }		 
            			 }
            			 
            			 String snugget = null;
            			 if (!StringUtils.equals(type, "project")) { // && nvalue.indexOf(":E")>0 for paas apps only
            				 if (StringUtils.equals(type, "cms") && StringUtils.equals(attribute, "resourceId")) {
            					 snugget = type + "/" + nvalue;
            				 } else if (StringUtils.equals(type, "db")) {
            					 snugget = attribute + "/" + nvalue;
            					 dbVms.add(vmip + "/" + fqdn);
            					 if (StringUtils.equals(attribute, "cassandra")) {
            						 cassandraVms.add(vmip + "/" + fqdn);
            					 }
            				 }
            				 List<String> fqdnList = new ArrayList<String>();
            				 if (nuggetVmsMap.containsKey(snugget)) {
            					 fqdnList = nuggetVmsMap.get(snugget);
            				 }
            				 fqdnList.add(fqdn);
            				 nuggetVmsMap.put(snugget, fqdnList);

            				 MafDao.updateNugget(vmip, snugget);

            				 /*// handle pronto VMs
            				 if (StringUtils.equalsIgnoreCase(Status.ACTIVE.toString(), novaMap.get(fqdn))
            						 && StringUtils.equals(type, "cms") && StringUtils.equals(attribute, "resourceId")
            						 && StringUtils.equals(pname, "pronto_production")) {
            					 MafDao.updateAppLockStatus(vmip, nvalue, null, null);
            					 PaasResponse r = new PaasResponse("prontoStatus", vmip, null, null, null);
            					 Entity res = ProctorManager.getInstance().checkProntoVmStatus(r, nvalue, vmip);
            					 if (res != null) {
            						 LOG.INFO(this, "Pronto api response for VM: " + vmip + ", is: " + res.getAll().toString());
            						 if (StringUtils.equals(res.get("isPronto"), "false")) {
            							 continue;
            						 } else {
            							 if (StringUtils.equals(res.get("isReady"), "true")) {
            								 continue;
            							 } else {
            								 String msg = null;
            								 if (StringUtils.equals(res.get("inProgress"), "true")) {
            									 msg = "Pronto VM[" + vmip + "] is not ready for maintenance, evacuation inprogress.";
            								 } else {
            									 msg = "Pronto VM[" + vmip + "] is not ready for maintenance.";
            								 }
            								 ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
            								 jsonResult.put(JobConstants.RESCHEDULE_REASON, msg);
            								 ctx.setResult(jsonResult);
            								 return false;
            							 }
            						 }
            					 } else {
            						 String msg = r.getStatus().getMessage();
            						 ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
            						 jsonResult.put(JobConstants.RESCHEDULE_REASON, msg);
            						 ctx.setResult(jsonResult);
            						 return false;
            					 }
            				 }*/
            			 }
            		 } catch (Exception e) {
            			 LOG.ERROR(this, e, "Failed to collect pool info for VM: " + vmip + " to perform pool health check. Exception: " + e.getMessage());
            			 continue;
            		 }
            	 }

            	 if (!dbVms.isEmpty() && dbVms.size() > 0) {
            		 jsonResult.put(JobConstants.DB_VMS, dbVms);
            		 ctx.setResult(jsonResult);
            	 }
            	 if (!cassandraVms.isEmpty() && cassandraVms.size() > 0) {
            		 jsonResult.put(JobConstants.CASSANDRA_VMS, cassandraVms);
            		 ctx.setResult(jsonResult);
            	 }

            	 String pools = MafDao.getPoolsToSkip(target);
            	 List<String> skiplist = new ArrayList<String>();
            	 if (!StringUtils.isNullOrEmpty(pools)) {
            		 for (String pool : pools.split("[\\s,]+")) {
            			 if (pool.startsWith("db_cluster:")) {
            				 String subpool = pool.substring(pool.indexOf(":")+1, pool.length());
            				 skiplist.add(subpool);
            			 } else {
            				 skiplist.add(pool);
            			 }
            		 }
            	 }
            	 if(nuggetVmsMap.size() > 0) {
            		 for (Map.Entry<String, List<String>> entry : nuggetVmsMap.entrySet()) {
                 		String[] nug = entry.getKey().split("/");
                 		List<String> cur = entry.getValue();
                 		List<String> prev = MafDao.getFqdnPerApp(entry.getKey(), "inprogress");
                 		@SuppressWarnings("unchecked")
     					List<String> all = ListUtils.union(cur, prev);
                 		
                 		if(StringUtils.equals("cms", nug[0])) {
                 			if (skiplist.contains(nug[1])) {
                 				ctx.changeJobData(JobStatusEnum.EXECUTING, "Skipped health check for pool: " + nug[1] + ", as requested by user");
                 				continue;
                 			} else {
                 				if (ProctorManager.getInstance().checkPaasAppHealth(nug[1], all)) {
                     				continue;
                     			} else {
                     				ctx.changeJobData(JobStatusEnum.EXECUTING, "PaaS app health check returned app: " + nug[1] + " is not healthy");
                     				jsonResult.put(JobConstants.RESCHEDULE_REASON, "Unhealthy application service");
                     				ctx.setResult(jsonResult);
                     				return false;
                     			}
                 			}
                 		} else if (StringUtils.equals("couchbase", nug[0]) || StringUtils.equals("mongo", nug[0])
                 				|| StringUtils.equals("mysql", nug[0]) || StringUtils.equals("cassandra", nug[0])) {
                 			if (skiplist.contains(nug[1])) {
                 				ctx.changeJobData(JobStatusEnum.EXECUTING, "Skipped health check for DB cluster: " + nug[1] + ", as requested by user");
                 				continue;
                 			} else {
                 				PaasResponse r = new PaasResponse("dbHealth", nug[1], null, null, null);
                 				String vpc = null;
                 				for (String vfqdn : cur) {
                 					Entity ev = vmEntityMapByFqdn.get(vfqdn);
                 					vpc = ev.get("vpc").toLowerCase();
                 				}
                 				if (ProctorManager.getInstance().checkDbClusterHealth(r, nug[0], nug[1], vpc)) {
                 					continue;
                 				} else {
                 					ctx.changeJobData(JobStatusEnum.EXECUTING, r.getStatus().getMessage());
                 					jsonResult.put(JobConstants.RESCHEDULE_REASON, "Unhealthy DB cluster");
                 					ctx.setResult(jsonResult);
                 					return false;
                 				}
                 			}
                 		}
                 	 }
            		 ctx.changeJobData(JobStatusEnum.EXECUTING, "All pools/DB clusters are healthy");
            	 }
            }
            MafDao.updateVmStatus(target, "inprogress");
            return true;
        }catch (Exception ex) {
            String status = "Pools/DB clusters health check failed";
            LOG.ERROR(this, ex, "Pools/DB clusters health check failed: " + ex.getMessage());
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.PAAS.toString());
            jsonResult.put(JobConstants.RESCHEDULE_REASON, "Exception while performing pool health check");
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, status);
            return false;
        } finally {
            rt.stop();
        }
    }
}
