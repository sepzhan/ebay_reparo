package com.ebay.cloud.reparo.jobs.tasks;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao;
import com.ebay.cloud.reparo.lbms.LbmsManager;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.DiscoveryUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import org.apache.commons.lang.StringUtils;

public class VMLoadBalanceTask {
	
	public boolean lbEnable = false;
    public VMLoadBalanceTask(boolean enable){
    	lbEnable = enable;
	}

    private final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.VMLoadBalance", lbEnable ? "Enable" : "Disable" + " pooled production VMs in LB.");

    public Entity describe() {
        return DescribeUtils.describeStage("VMLoadBalanceTask", 
            Entity.LB_SERVICE, lbEnable ? "Enable" : "Disable" + " pooled production VMs in LB.");
    }

    public boolean execute(JobContext ctx) throws Exception {

	if (ctx != null) {
		ctx.changeJobData(com.ebay.cloud.reparo.scheduler.JobStatusEnum.ERROR, "this task is disabled");
		return false;
	}
	RollingTimer rt = Task.copy(); 
        final JSONObject jsonInput = ctx.getJsonInput();
        final JSONObject jsonResult = ctx.getJsonResult();
        try {
            rt.start();
            String target = jsonInput.getString(JobConstants.TARGETS);
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_LOADBALANCER);
            ctx.setResult(jsonResult);
            List<String> faultyVMsCopy = new ArrayList<String>();
            if (jsonResult.containsKey(JobConstants.FAULTY_VMS)) {
              	@SuppressWarnings("unchecked")
      			List<String> faultyVMs = (List<String>) jsonResult.get(JobConstants.FAULTY_VMS);
              	faultyVMsCopy = faultyVMs;
         	}
			if (jsonResult.containsKey(JobConstants.PROD_VMS)) {
				@SuppressWarnings("unchecked")
				List<String> prodVMs = (List<String>) jsonResult.get(JobConstants.PROD_VMS);
				
				Gson gson = new Gson();
				Type hmType = new TypeToken<HashMap<String, String>>(){}.getType();
				HashMap<String, String> adminStatusMap = gson.fromJson(jsonResult.getString(JobConstants.ADMINSTATUS_MAP), hmType);
				HashMap<String, String> finalAdminStatusMap = new HashMap<String, String>();
				
				Type entityType = new TypeToken<List<Entity>>(){}.getType();
				List<Entity> vmlist = gson.fromJson(jsonResult.getString(JobConstants.VM_ENTITYLIST), entityType);
				HashMap<String, Entity> vmEntityMap = new HashMap<String, Entity>();
				for (Entity vm : vmlist) {
					vmEntityMap.put(vm.get("ips"), vm);
				}

				List<String> failed = new ArrayList<String>();
				List<String> succeeded = new ArrayList<String>();
				HashMap<String, String> faultyMap = new HashMap<String, String>();
				
				//r1 traffic status
				String status = "Disabled";
				if (lbEnable) {
					status = "Enabled";
				}

				if (!lbEnable) {
					for (String vmip : prodVMs) {
						try {
							if (StateServer.getInstance().hasLbMembers(vmip)) {
								HashMap<String, HashMap<String, String>> lbMemMap = new HashMap<String, HashMap<String, String>>();
								StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
								
								Entity emem = stateApp.lbMemberInfo(vmip);
								HashMap<String, String> ps;
								List<Entity> members = emem.getChildren("members");
								for (Entity member : members) {
									String service = member.get("label");
									Entity pools = stateApp.lbPool(service);
									List<Entity> epools = pools.getChildren("pools");
									for (Entity epool : epools) {
										String pool = epool.get("poolname");
										Entity lbs = stateApp.lbService(service,pool);
										String lb = lbs.get("fqdn");
										if (StateServer.getInstance().isLbaasLb(lb)) {
											LOG.INFO(this, "Encountered an LBaaS LB for VM: " + vmip + ", LBMemberOf: " + service + ", LBPool: " + pool + ", LB: " + lb);
											continue;
										}
										if (lbMemMap.containsKey(lb)) {
											ps = lbMemMap.get(lb);
										} else {
											ps = new HashMap<String, String>();
										}
										ps.put(pool, service);
										lbMemMap.put(lb, ps);
									}
								}
								HashMap<String, String> dbLbRecord = new HashMap<String, String>();
								for (Map.Entry<String, HashMap<String,String>> lbEntry : lbMemMap.entrySet()) {
									String elb = lbEntry.getKey();
									HashMap<String, String> eps = lbEntry.getValue();
									HashMap<String, HashMap<String, String>> poolServices = LbmsManager.getInstance().getLBStatusV2(elb);
									StringBuffer pslist = new StringBuffer();
									for (Map.Entry<String, String> entry : eps.entrySet()) {
										String poolName = entry.getKey();
										String serviceName = entry.getValue();
										String enabled = poolServices.get(poolName).get(serviceName);
										pslist.append(poolName).append("/").append(serviceName).append("/").append(enabled).append("&");
									}
									String psliststr = pslist.toString().substring(0, pslist.toString().length() - 1);
									dbLbRecord.put(elb, psliststr);
								}
								LOG.INFO(this, "dbLbRecord map: " + dbLbRecord.toString());
								if (dbLbRecord.size() > 0) {
									PatchingDao.updateLbStatus(vmip, dbLbRecord.toString());
								}
							}
						} catch (Exception e) {
							LOG.ERROR(this, e, "Failed retrieving LB info for VM: " + vmip);
							continue;
						}
					}
				}
				
				//enable traffic for r1 & paas VMs (before enabling on LB)
				if (lbEnable) {
					setTraffic(prodVMs, faultyVMsCopy, vmEntityMap, status, ctx);
				}
				
				if (lbEnable) {
					List<Entity> virtualMachines = StateServer.getInstance().virtualMachinesOnServer(target, StateServer.SOURCE.DEFAULT).getResult();
					for (Entity vm : virtualMachines) {
						String vip = DiscoveryUtil.getIP(vm);
						finalAdminStatusMap.put(vip, vm.get(StateConstants.ADMINSTATUS));
					}
					String adminStatusJson = gson.toJson(finalAdminStatusMap, hmType);
					jsonResult.put(JobConstants.FINAL_ADMINSTATUS_MAP, adminStatusJson);
					ctx.setResult(jsonResult);
				}

				for (String vmip : prodVMs) {
					try {
						if (!faultyVMsCopy.contains(vmip)) {
							if (lbEnable && StringUtils.equals("NORMAL",adminStatusMap.get(vmip)) && !StringUtils.equals("SACHECK",finalAdminStatusMap.get(vmip))) {
								faultyMap.put(vmip, finalAdminStatusMap.get(vmip));
								continue;
							}
							if (StateServer.getInstance().hasLbMembers(vmip)) {
								Entity lbms = PatchingDao.getLbStatus(vmip);
								String pslist = lbms.get("pslist");
								if(StringUtils.isNotBlank(pslist)) {
									String epslist = pslist.substring(1, pslist.length() - 1);
									for (String elb : epslist.split("[\\s,]+")) {
										String[] lbmem = elb.split("=");
										String lb = lbmem[0];
										String[] mem = lbmem[1].split("&");
										HashMap<String, String> poolServiceMap = new HashMap<String, String>();
										for (String s1 : mem) {
											String[] arr = s1.split("/");
											String pool = arr[0];
											String service = arr[1];
											String enabled = arr[2];
											if (StringUtils.equals(enabled, "true")) {
												poolServiceMap.put(pool, service);
											}
										}
										if (poolServiceMap.size() > 0) {
											boolean set = LbmsManager.getInstance().setLBStatusV2(lb, poolServiceMap, lbEnable);
											if (!set) {
												if(!failed.contains(vmip)) {
													failed.add(vmip);
												}
											} else {
												if(!succeeded.contains(vmip)) {
													succeeded.add(vmip);
												}
											}
										}
										
									}
								}
							}
						}
					} catch (Exception e) {
						LOG.INFO(this, "LB status change failed for VM: " + vmip);
						failed.add(vmip);
						continue;
					}
				}
				
				if (faultyMap.size() > 0) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Admin status changed for VMs: " + faultyMap + " . So they will not be enabled in LB and will not be flipped to NORMAL");
					String faultyJson = gson.toJson(faultyMap, hmType);
					jsonResult.put(JobConstants.SKIP_ENABLE, faultyJson);
					ctx.setResult(jsonResult);
				}
				
				if (succeeded.size() > 0) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Load balancer status change succeeded for VMs: "
							+ succeeded.toString() + ". Load balancer " + (lbEnable ? "enabled" : "disabled"));
				}
				if (failed.size() > 0) {
					// ctx.changeJobData(JobStatusEnum.EXECUTING, "Load balancer status change failed for: " + failed.toString());
					LOG.INFO(this, "Load balancer status change failed for: " + failed.toString());
				}
				
				//disable traffic for r1 & paas VMs (after disabling on LB)
				if (!lbEnable) {
					setTraffic(prodVMs, faultyVMsCopy, vmEntityMap, status, ctx);
				}
				
			} else {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "There are no production VMs to " + (lbEnable ? "Enable" : "Disable") + " in LB");
			}
            return true;
            
        }catch (Exception ex) {
            String status = "LB status change for VMs failed";
            LOG.ERROR(this, ex, status);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.IAAS.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, status);
            return false;
        } finally {
            rt.stop();
        }
    }
    
	private void setTraffic(List<String> prodVMs, List<String> faultyVMsCopy, HashMap<String, Entity> vmEntityMap, String status, JobContext ctx) {
		List<String> viSucceed = new ArrayList<String>();
		List<String> viFailed = new ArrayList<String>();
		for (String vmip : prodVMs) {
			try {
				boolean viEligible = StateServer.getInstance().isViEligible(vmip);
				if (viEligible && !faultyVMsCopy.contains(vmip)) {
					Entity ve = vmEntityMap.get(vmip);
					boolean setTraffic = ProctorManager.getInstance().setPaasVmTraffic(ve.get("fqdn"), status);
					if (setTraffic) {
						viSucceed.add(vmip);
					} else {
						viFailed.add(vmip);
					}
				}
			} catch (Exception e) {
				LOG.INFO(this, "Traffic " + (lbEnable ? "enable" : "disable") + " failed for VM: " + vmip);
				viFailed.add(vmip);
				continue;
			}
		}
		if (viSucceed.size() > 0) {
			ctx.changeJobData(JobStatusEnum.EXECUTING, (lbEnable ? "Enabled" : "Disabled") + " traffic successfully for r1 VMs: " + viSucceed.toString());
		}
		if (viFailed.size() > 0) {
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to " + (lbEnable ? "enable" : "disable") + " traffic for r1 VMs: " + viFailed.toString());
		}
	}
}
