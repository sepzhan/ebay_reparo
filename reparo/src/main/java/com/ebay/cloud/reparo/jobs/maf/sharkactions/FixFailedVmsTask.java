package com.ebay.cloud.reparo.jobs.maf.sharkactions;

import net.sf.json.JSONObject;
import java.lang.reflect.Type;
import java.util.HashMap;
import java.util.Map;
import org.apache.commons.lang3.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao;
import com.ebay.cloud.reparo.lbms.LbmsManager;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

public class FixFailedVmsTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.FixFailedVmsTask",
			"Execute MAF FixFailedVmsTask Task");

	public static Entity describe() {
		return DescribeUtils.describeStage("FixFailedVmsTask", Entity.LBMS_SERVICE,
				"Execute MAF FixFailedVmsTask Task.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		JSONObject jsonResult = ctx.getJsonResult();
		JSONObject jsonInput = ctx.getJsonInput();
		
		try {
			rt.start();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_FIX_FAILED_WORKLOAD);
			jsonResult.put(JobConstants.ID, jsonInput.getString(JobConstants.ID));
			ctx.setResult(jsonResult);
			Gson gson = new Gson();
			Type hmType = new TypeToken<HashMap<String, String>>() {}.getType();
			HashMap<String, String> failedVms = gson.fromJson(jsonInput.getString(JobConstants.FAILED_VMS), hmType);
			
			for (Map.Entry<String, String> entry : failedVms.entrySet()) {
				String[] evm = entry.getKey().split("/");
			    String fqdn = evm[0];
			    String etype = evm[1];
			    String dbMsg = entry.getValue();
			    
				try {
					boolean isDB = false;
					boolean isCassandra = false;
					String msg = null;
					
					if (StringUtils.equalsIgnoreCase(etype, "Pod")) {
						if (StringUtils.isNotBlank(dbMsg)) {
							if (dbMsg.contains("db pod")) {
								isDB = true;
							} else if (dbMsg.contains("cassandra pod")) {
								isCassandra = true;
							}
							if (NetworkUtil.ping(fqdn, 1)) {
								if (isCassandra) {
									msg = "Please start Cassandra services";
								}
								MafDao.markVmFixed(fqdn, "fixed");							
							} else {
								if (isDB) {
									msg = "Cannot recover the pod, please replace";
									MafDao.markVmFixed(fqdn, "Pod to be replaced by DBA");
								}
							}
						}
						
					} else if (StringUtils.equalsIgnoreCase(etype, "C3Vm")) {						
						//-----mark vm_adminstatus to normal if VM still exists in CMS
						EntityResult ipResult = StateServer.getInstance().getIPFromFQDN(fqdn);
						if (ipResult == null || ipResult.getTotalNum() == 0) {
							LOG.INFO(this, "Cannot find VM: "+ fqdn + " in CMS.");
							MafDao.markVmFixed(fqdn, "deleted");
							continue;
						} else {
							if (StringUtils.isNotBlank(dbMsg) && dbMsg.contains("UUID") && dbMsg.contains("AZ")) {
								String[] details = dbMsg.split(",");
								String uuid = details[0].substring(details[0].indexOf("UUID") + 6, details[0].length());
								String az = details[1].substring(details[1].indexOf("AZ") + 4, details[1].length()-1);
								Entity nugget = PatchingDao.getNuggetDetails(az, uuid);
								if (nugget != null) {
									String type = nugget.get("type");
									String attribute = nugget.get("attribute");
									if (StringUtils.equals(type, "db")) {
										isDB = true;
										if (StringUtils.equals(attribute, "cassandra")) {
											isCassandra = true;
										}
									}
								}
							}
							if (NetworkUtil.ping(fqdn, 1)) {
								if (isCassandra) {
									msg = "Please start Cassandra services";
								}
								String ip = ipResult.getFirst().getName();
								if (StringUtils.equalsIgnoreCase("NORMAL", MafDao.getAdminStatus(ip))) {
									StateUpdate.setAdminstatus(ip, "NORMAL", ctx.getJobStateData().getOwner(), "MAF maintenance completed");
								}
								// enable VM in LB
								Entity lbms = MafDao.getLbStatus(ip);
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
											boolean set = LbmsManager.getInstance().setLBStatusV2(lb, poolServiceMap, true);
											if (!set) {
												MafDao.markVmFixed(fqdn, "lb_enable_failed");
											} else {
												MafDao.markVmFixed(fqdn, "fixed");
											}
										} else {
											//LB members are in disabled state
											MafDao.markVmFixed(fqdn, "fixed");
										}
									}
								} else {
									MafDao.markVmFixed(fqdn, "fixed");
								}
							} else {
								if (isDB) {
									msg = "Cannot recover the VM, please replace";
									MafDao.markVmFixed(fqdn, "VM to be replaced by DBA");
								}
							}
						}
					}
					
					if (StringUtils.isNotBlank(msg)) {
						if (ProctorManager.getInstance().postAlertaMsg(fqdn, msg)) {
							LOG.INFO(this, "Notified SEC through Alerta for DB host: " + fqdn + ", message: " + msg);
						}
					}
				} catch (Exception e) {
					LOG.INFO(this, "Exception marking VM: " + fqdn + " as fixed");
					continue;
				}
			}
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Completed verifying down VMs health and updated latest status in DB.");
			return true;
            
        } catch (Exception xe) {
            String msg = "Exception validating down VMs post MAF maintenance";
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
