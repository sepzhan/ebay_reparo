package com.ebay.cloud.reparo.jobs.bmmaintenance;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;
import org.jclouds.openstack.nova.v2_0.domain.Server.Status;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao;
import com.ebay.cloud.reparo.nova.NovaManager;
import com.ebay.cloud.reparo.nova.PhantomManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.DiscoveryUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

public class MafCheckVMStatusTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.MafCheckVMStatusTask", "VM status in Nova and ping status");

    public static Entity describe() {
        return DescribeUtils.describeStage("MafCheckVMStatusTask", Entity.NOVA_SERVICE, "Get VM status from Nova and ping the VMs.");
    }

    public boolean execute(JobContext ctx) throws Exception {
    	RollingTimer rt = Task.copy();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        String target = jsonInput.getString(JobConstants.NODE_SERVER);
        String rackid = jsonInput.getString(JobConstants.RACKID);
        String maintId = jsonInput.getString(JobConstants.MAINTENANCE_ID);
        try {
            rt.start();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_CHECK_VM_HEALTH);
            
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no target(s) available for "+target);
                return false;
            }
            
			if (!NetworkUtil.ping(target, 1)) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Server is not pingable. Target fqdn: " + target);
				if (StringUtils.equals(maintId, "4") || StringUtils.equals(maintId, "5") || StringUtils.equals(maintId, "10")) {
					jsonResult.put(JobConstants.JOB_COMPLETE, true);
					ctx.setResult(jsonResult);
					return true;
				}
				return false;
			}
            
            HashMap<String, String> novaStatusMap = new HashMap<String, String>();
            HashMap<String, String> pingStatusMap = new HashMap<String, String>();
            HashMap<String, String> adminStatusMap = new HashMap<String, String>();
            List<String> prodVMs = new ArrayList<String>();
            List<String> prodVMsSacheck = new ArrayList<String>();
            Gson gson = new Gson();
            
            PaasResponse r = new PaasResponse("C3vms", target, null, null, null);
            List<Entity> vms = PhantomManager.getInstance().vmsOnC3Hypervisor(r, target);
            List<Entity> virtualMachines = StateServer.getInstance().virtualMachinesOnServer(target, StateServer.SOURCE.DEFAULT).getResult();
			
            if (vms!=null && vms.size() > 0){
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Checking VM Status from Nova.");
				
				for (Entity vm : virtualMachines) {
					String vip = DiscoveryUtil.getIP(vm);
					adminStatusMap.put(vip, vm.get(StateConstants.ADMINSTATUS));
				}
				
				String hvAz = MafDao.getAz(target);
				jsonResult.put(JobConstants.AVAILABILITY_ZONE, hvAz);
				ctx.setResult(jsonResult);
				HashMap<String, String> novaStatusTempMap = new HashMap<String, String>();
				EntityResult er = NovaManager.getInstance().getHvTenants(StateServerUtil.getRackTLA(rackid), hvAz, target);
				if (er != null && er.getResult() != null) {
					for (Entity tenant : er.getResult()) {
						novaStatusTempMap.put(tenant.get("ipaddress"), tenant.get("status"));
					}
				}
				List<Entity> eslist = new ArrayList<Entity>();
            	
				for (Entity ve:vms){
					String vmfqdn=ve.get("fqdn");
					String projectVPC=ve.get("vpc");
					String vmip=ve.get("ips");
					String uuid=ve.get("uuid");
					String az=ve.get("az");
					if (StringUtils.equalsIgnoreCase(vmfqdn, "n/a") || StringUtils.isBlank(vmip) || StringUtils.equals(vmip, "null") || !PatchingDao.existsInInstances(az, uuid)) {
						continue;
					}
					novaStatusMap.put(vmfqdn, novaStatusTempMap.get(vmip));
				    
					List<String> prodVpcs = PaasContext.getListProperty("patching.prod.vpcs");
					if (prodVpcs.contains(projectVPC.toLowerCase())) {
						String adminStatus = adminStatusMap.containsKey(vmip) ? adminStatusMap.get(vmip) : null;
						if (StringUtils.equals("SACHECK", adminStatus)) {
							prodVMsSacheck.add(vmip);
						}
						prodVMs.add(vmip);
					}
					boolean pingable = NetworkUtil.ping(vmfqdn, 2);
					pingStatusMap.put(vmfqdn, String.valueOf(pingable));
					
					if(MafDao.vmExists(vmip)) {
						MafDao.deleteVM(vmip);
					}
					eslist.add(ve);
					MafDao.addVM(vmfqdn,vmip,uuid,az,target,adminStatusMap.get(vmip),novaStatusTempMap.get(vmip),String.valueOf(pingable));
				}
				
				Type entityType = new TypeToken<List<Entity>>(){}.getType();
				String vmJson = gson.toJson(eslist, entityType); 
				jsonResult.put(JobConstants.VM_ENTITYLIST, vmJson);
            		
				//count of active and pingable VMs
				int count = 0;
				for (Map.Entry<String, String> entry : novaStatusMap.entrySet()) {
				    String key = entry.getKey();
				    String value = entry.getValue();
				    if (StringUtils.equalsIgnoreCase(Status.ACTIVE.toString(), value) &&
				    		StringUtils.equalsIgnoreCase(pingStatusMap.get(key), "true")) {
				    	count++;
				    }
				}
				jsonResult.put(JobConstants.VM_UP_COUNT, count);
				Type hmType = new TypeToken<HashMap<String, String>>(){}.getType();
				String novaJson = gson.toJson(novaStatusMap, hmType);
	        	jsonResult.put(JobConstants.NOVA_MAP, novaJson);
	        	
	        	String pingJson = gson.toJson(pingStatusMap, hmType);
				jsonResult.put(JobConstants.PING_MAP, pingJson);
				
				String adminStatusJson = gson.toJson(adminStatusMap, hmType);
				jsonResult.put(JobConstants.ADMINSTATUS_MAP, adminStatusJson);
				
				if (!prodVMs.isEmpty() && prodVMs.size()>0) {
					jsonResult.put(JobConstants.PROD_VMS, prodVMs);
				}
				if (!prodVMsSacheck.isEmpty() && prodVMsSacheck.size()>0) {
					jsonResult.put(JobConstants.PROD_VMS_SACHECK, prodVMsSacheck);
				}
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Saved Nova status and Ping status of all VMs.");
			} else {
				if (virtualMachines != null && virtualMachines.size() > 0) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Phantom returned no VMs but CMS shows " + virtualMachines.size() + " VMs. Aborting the job.");
					jsonResult.put(JobConstants.REASON, FaultReport.FAULT.PHANTOM.toString());
					jsonResult.put(JobConstants.RESCHEDULE_REASON, "Data discrepancy between Phantom and CMS");
					ctx.setResult(jsonResult);
					return false;
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "There are no VMs on this HV.");
				}
			}
			return true;       
                 
        } catch (Exception xe) {
            String exMsg = "Exception checking VMs status";
            LOG.ERROR(this, xe, exMsg);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.NOVA.toString());
            jsonResult.put(JobConstants.RESCHEDULE_REASON, "Exception while checking VMs status");
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, xe, exMsg);
            return false;
        } finally {
            rt.stop();
        }
    }
}
