package com.ebay.cloud.reparo.jobs.tasks;

import java.lang.reflect.Type;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import net.sf.json.JSONObject;

import org.apache.commons.dbutils.ResultSetHandler;
import org.apache.commons.lang.StringUtils;
import org.jclouds.openstack.nova.v2_0.domain.Server;
import org.jclouds.openstack.nova.v2_0.domain.Server.Status;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.nova.NovaManager;
import com.ebay.cloud.reparo.paas.PaasManager;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

public class ValidateVMPingTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.ValidateVMPingTask", "VM_PING_CHECK");

    public static Entity describe() {
        return DescribeUtils.describeStage("ValidateVMPingTask",
            Entity.NOVA_SERVICE, "Call Nova to start VM or proctor/salt fix_vm api if it is not pingable.");
    }

    public boolean execute(JobContext ctx) throws Exception {		
		RollingTimer rt = Task.copy();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        String target = jsonInput.getString(JobConstants.TARGETS);
        String rackid = jsonInput.getString(JobConstants.RACKID);
        String fault = FaultReport.FAULT.PROCTOR.toString();
        try {
            rt.start();
            jsonResult.put(JobConstants.STAGE, "STAGE_VM_PING_CHECK");
            ctx.setResult(jsonResult);
            
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no target(s) available for "+target);
                return false;
            }
            
            Gson gson = new Gson();
	        Type entityType = new TypeToken<List<Entity>>(){}.getType();
			if (jsonResult.containsKey(JobConstants.VM_ENTITYLIST)) {
				
				//TODO muthuarumugam Get az from rackid
				String az = null;
				try {
					 az = jsonResult.getString(JobConstants.AVAILABILITY_ZONE);
				} catch(Exception ee) {
					LOG.ERROR(this, ee, "Failed to get AZ");
				}
				if(az == null) {
					az = StateServerUtil.extractAvailabilityZone(rackid.trim());
				}


				if(jsonResult.getInt(JobConstants.VM_UP_COUNT) == 0) {
	                ctx.changeJobData(JobStatusEnum.EXECUTING, "There were no active VMs before patching to validate.");
	                return true;
	            }
				
				List<Entity> vmlist = gson.fromJson(jsonResult.getString(JobConstants.VM_ENTITYLIST), entityType);
				Type hmType = new TypeToken<HashMap<String, String>>() {}.getType();
				HashMap<String, String> novaMap = gson.fromJson(jsonResult.getString(JobConstants.NOVA_MAP), hmType);
				HashMap<String, String> pingMap = gson.fromJson(jsonResult.getString(JobConstants.PING_MAP), hmType);
				HashMap<String, Entity> vmEntityMap = new HashMap<String, Entity>();
				List<String> downVms = new ArrayList<String>();
				int maxBootTime = (vmlist.size() * PaasContext.getIntProperty("patching.each.vm.ping.delay", 5)) + PaasContext.getIntProperty("patching.totalvms.ping.delay", 60);
				int windowsVms = 0;
				List<String> windows = new ArrayList<String>();
				for (Entity vm : vmlist) {
					vmEntityMap.put(vm.get("ips"), vm);
					if (StringUtils.equalsIgnoreCase(Status.ACTIVE.toString(), novaMap.get(vm.get("fqdn")))
							&& StringUtils.equalsIgnoreCase("true", pingMap.get(vm.get("fqdn")))) {
						downVms.add(vm.get("ips"));
					}
					EntityResult vresult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "vm:" + vm.get("fqdn"), 1, false);
					if (vresult.getTotalNum() == 1) {
						Entity evm = vresult.getSingle();
						String osprofile = evm.get(StateConstants.OSCOMPUTEPROFILE);
						if (StringUtils.containsIgnoreCase(osprofile, "windows")) {
							windows.add(vm.get("fqdn"));
							windowsVms++;
						}
					}
				}
				if (windowsVms > 0) {
					maxBootTime = maxBootTime + PaasContext.getIntProperty("patching.vm.windows.delay", 60);
				}
				List<String> unpingable = new ArrayList<String>();
				List<String> viDown = new ArrayList<String>();
				List<String> downPostWait = waitForVmsComeUp(maxBootTime, downVms, unpingable, viDown, vmEntityMap);

				if (unpingable.size() == jsonResult.getInt(JobConstants.VM_UP_COUNT)) {
					//considering size=1 as exception and attempt to fix it
					//if(unpingable.size() > 1) { --> changing to pause/don't fix even if there is only 1 VM
					if(unpingable.size() > 0) {
						jsonResult.put(JobConstants.FAULTY_VMS, downPostWait);
						ctx.setResult(jsonResult);
						addFailedVms(target, downPostWait, vmEntityMap, ctx, unpingable, viDown, rackid, az);
						return false;
					}
				}

				// Stop, fix and start vms
				if (downPostWait.size() > 0) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Attempting to fix the down VMs: " + downPostWait.toString());
					//Stop VMs
					List<String> faultyVMs = new ArrayList<String>();
					List<String> downPostStop = stopVms(downPostWait, faultyVMs, rackid, target, vmEntityMap, ctx, az);
					Thread.sleep(60000);
					/*// Fix VMs
					for (String ip : downPostStop) {
						Entity ve = vmEntityMap.get(ip);
						String vmType = windows.contains(ve.get("fqdn")) ? "windows" : "all";
						
						PaasResponse r = null;
			            boolean succeed = false;
			            String tool = "Proctor";
						if (PaasContext.getBooleanProperty("salt.api.hv.paf.enable", false)) {
							tool = "Salt";
							fault = FaultReport.FAULT.SALT.toString();
							SaltManager salt = SaltManager.getInstance();
							int counter = 0;
							boolean failed = false;
							do {
								if (counter > 0) {
									Thread.sleep(SaltManager.RETRY_SEC * 1000);
								}
								counter++;
								String sjid = salt.getJobId(target, PaasContext.getProperty("salt.cmd.fix.vm") + " " + ve.get("uuid"));
								if (sjid != null) {
									Thread.sleep(PaasContext.getIntProperty("salt.fix.vm.delay", 5) * 1000);
									r = new PaasResponse("fixVM", ve.get("uuid"), null, null, null);
									succeed = salt.checkFixVMStatus(r, target, ve.get("uuid"), sjid);
									if(r.getStatus().getStatusCode() == SaltManager.NORESPONSE) {
										failed = true;
									} else {
										break;
									}
								} else {
									failed = true;
								}
								if(failed) {
									LOG.INFO(this, "Fix VM attempt: " + counter + ". No response received from salt job: " + sjid);
								}
							} while (counter<SaltManager.RETRIES && failed);
						} else {
							r = new PaasResponse("fixVM", ve.get("uuid"), null, null, null);
							succeed = ProctorManager.getInstance().fixVM(r, target, ve.get("uuid"), vmType);
						}
						
						if (!succeed) {
							String failureMsg = "Fixing VM through "+ tool + " api failed for " + ve.get("fqdn") + " : " + r.getStatus().getMessage();
							ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
						} else {
							ctx.changeJobData(JobStatusEnum.EXECUTING, tool + " api fixed VM " + ve.get("fqdn"));
						}
					}*/
					//Start VMs
					List<String> unpingableFinal = new ArrayList<String>();
					List<String> viDownFinal = new ArrayList<String>();
					List<String> downPostStart = new ArrayList<String>(); //can be unpingable or viDown
					if (downPostStop.size() > 0) {
						downPostStart = startVms(downPostStop, faultyVMs, vmEntityMap, maxBootTime, ctx, unpingableFinal, viDownFinal);
					}

					if (downPostStart.size() > 0) {
						for (String s : downPostStart) {
							faultyVMs.add(s);
						}
					}
					if (!faultyVMs.isEmpty() && faultyVMs.size() > 0) {
						jsonResult.put(JobConstants.FAULTY_VMS, faultyVMs);
						ctx.setResult(jsonResult);
						addFailedVms(target, faultyVMs, vmEntityMap, ctx, unpingableFinal, viDownFinal, rackid, az);
					} else {
						jsonResult.put(JobConstants.FAULTY_VMS, faultyVMs);
						ctx.setResult(jsonResult);
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Verified all the VMs are pingable.");
					}
				} else {
					List<String> fvms = new ArrayList<String>();
					jsonResult.put(JobConstants.FAULTY_VMS, fvms);
					ctx.setResult(jsonResult);
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Verified all the VMs are pingable.");
				}
		        
	        }
	        return true;
            
        } catch (Exception xe) {
            String exMsg = "Exception validating VMs status.";
            LOG.ERROR(this, xe, exMsg);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.NOVA.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, xe, exMsg);
            return false;
        } finally {
            rt.stop();
        }
    }
    
    private static String getNodeId(String fqdn) throws Exception {
		String findSql="select id from reparo_maintenance_nodes where fqdn=? and enabled=?";
		try {
			String nodeid = DBAccess.query(new ResultSetHandler<String>() {
				@Override
				public String handle(ResultSet rs) throws SQLException {
					String result = null;
					while (rs.next()) {
						result = Integer.toString(rs.getInt("id"));
		        	}
					return result;
				}
			}, findSql, fqdn, "1");
			return nodeid;
			
		} catch(Exception e) {
			LOG.ERROR(ValidateVMPingTask.class, e, "Failure querying node id from DB: "+e.getMessage());
			throw e;
		}
	}
    
    public static void recordVmFailure(String nodeid, String fqdn, String type, String uuid, String az, String msg) throws Exception {
		String insertSql="insert into reparo_maintenance_failures(node_id, hostname, type, message, date_created, date_modified, status) " +
				"values(?,?,?,?,?,?,?)";
		
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		String message = null;
		if(uuid!=null && az!=null) {
			message = "UUID: " + uuid + ", AZ: " + az + ", " + msg;
		} else {
			message = msg;
		}
		try {
			int rowsUpdated = DBAccess.update(insertSql,
					nodeid,
					fqdn,
					type,
					message,
					new java.sql.Timestamp(modifiedDate.getTime()),
					new java.sql.Timestamp(modifiedDate.getTime()),
					"failed");
			if (rowsUpdated <= 0) {
				throw new SQLException("Failure inserting VM failure in DB");
			}
			
		} catch(Exception e) {
			LOG.ERROR(ValidateVMPingTask.class, e, "Failure inserting VM failure in DB: "+e.getMessage());
			throw e;
		}
	}
    
	private void addFailedVms(String target, List<String> faultyVMs, HashMap<String, Entity> vmEntityMap, 
			JobContext ctx, List<String> unpingable, List<String> viDown, String rackid, String az) throws Exception {
		String msg = "";
		if (unpingable.size()>0) {
			msg = msg + "Unpingable: " + unpingable.toString() + ". ";
		}
		if (viDown.size()>0) {
			msg = msg + "Pingable but Validate Internals check failed for: " + viDown.toString() + ".";
		}
		ctx.changeJobData(JobStatusEnum.EXECUTING, faultyVMs.size() + " VMs up before patching but unhealthy now - " +  msg);
		//shutdown VI check failed VMs
		if (viDown.size()>0) {
			List<String> ignore = new ArrayList<String>();
			List<String> viFailStop = stopVms(viDown, ignore, rackid, target, vmEntityMap, ctx, az);
			if (viFailStop.size()>0) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Stopped the VMs that failed VI check: " + viFailStop.toString() + ".");
			}
		}
		//write failed vms to failures table
		if (existsInDB(target)) {
			String nodeid = getNodeId(target);
			for (String vm : faultyVMs) {
				Entity ve = vmEntityMap.get(vm);
				String vmsg = "";
				if (unpingable.contains(vm)) {
					vmsg = "VM is not pingable";
				} else if (viDown.contains(vm)) {
					vmsg = "VM is pingable but VI check failed";
				}
				recordVmFailure(nodeid, ve.get("fqdn"), "C3Vm", ve.get("uuid"), ve.get("az"), vmsg);
			}
		}
		//create CLDINFRA ticket for the vm failures through PAF
		createPafJira(target, faultyVMs.toString(), ctx);
		//send email to CRE-PAF team
		notifyCRE(target, faultyVMs.toString());
	}
    
	public static boolean existsInDB(String fqdn) throws Exception {
		String findSql="select * from reparo_maintenance_nodes where fqdn=? and enabled=?";
		try {
      Boolean exists = DBAccess.query(rs -> rs.next(), findSql, fqdn, "1");
      return Boolean.TRUE.equals(exists);
		} catch(Exception e) {
			LOG.ERROR(ValidateVMPingTask.class, e, "Failure querying host from DB: "+e.getMessage());
			throw e;
		}
	}
	
    public static void notifyCRE(String hv, String vmlist) throws Exception {
    	String emailTo = PaasContext.getProperty("ctx.mail.patch.notify.to");
    	String bcc = PaasContext.getProperty("ctx.mail.patch.notify.cc");
    	String subject = "Unpingable VMs post patching";
    	String description = "The following VM(s) residing on hypervisor: "+ hv + ", are found unpingable/not responding to Validate Internals check after patching.";
    	String title = "Unpingable VM Notification";
    	EmailNotify.notifyUnpingableVM(vmlist, emailTo, null, subject, description, title);
    }
    
	public static void createPafJira(String hv, String vmlist, JobContext ctx) throws Exception {
		String ticketId = "";
		try {
			String title = "VMs residing on hypervisor: " + hv + ", are found unpingable after patching";
			StringBuilder desc = new StringBuilder();
			desc.append("As part of PatchC3HypervisorJob, VMs that failed to start/started but did not respond to Validate Internals check: " + vmlist).append("\n");
			desc.append("Reparo job: ");
			desc.append("https://reparo.stratus.ebay.com/reparo/jobs/details/");
			desc.append(URLEncoder.encode(ctx.getJobId().toString(), "UTF-8"));
			desc.append("\n");
			desc.append("Hypervisor Fqdn: " + hv).append("\n");
			desc.append("Please fix the VMs and the patching shark will automatically enable the pool members(if any) in LB when they come back up.").append("\n");
			String description = desc.toString();

			JiraClient jclient = JiraClient.getJiraClient();
			ticketId = jclient.createPafOpsTicket(JiraClient.TYPES.CLDINFRA, title, description, ctx.getJobStateData().getOwner());
		} catch (Exception e) {
			LOG.ERROR(ValidateVMPingTask.class, e, "Exception occured while creating ticket for vm failure, HV: " + hv);
		}
		if (!StringUtils.isBlank(ticketId)) {
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Created " + ticketId + " to fix the unpingable VMs");
		}
	}
	
	public List<String> waitForVmsComeUp(int maxBootTime, List<String> downVms, List<String> unpingable, List<String> viDown, 
			HashMap<String, Entity> vmEntityMap) throws Exception {
		long wait = System.currentTimeMillis();
		long maxwait = wait + (maxBootTime * 1000);
		while (wait <= maxwait) {
			unpingable.clear();
			viDown.clear();
			Iterator<String> iter = downVms.iterator();
			while (iter.hasNext()) {
				String ip = iter.next();
				boolean viEligible = StateServer.getInstance().isViEligible(ip);
				if (NetworkUtil.ping(ip, 1)) {
					if (!viEligible) {
						iter.remove();
					} else {
						// ----Validate Internals----
						Entity ve = vmEntityMap.get(ip);
						boolean viPassed = ProctorManager.getInstance().checkPaasVmValiateInternals(ve.get("fqdn"));
						if (viPassed) {
							iter.remove();
						} else {
							viDown.add(ip);
						}
					}
				} else {
					unpingable.add(ip);
				}
			}
			if(downVms.size() > 0) {
				wait = System.currentTimeMillis();
			} else {
				break;
			}
		}
		return downVms;
	}

	public List<String> getNotStopped(List<String> downVms, String rackid, String target, String az) throws Exception {
		List<String> notStopped = new ArrayList<String>();
		HashMap<String, String> novaStatusTempMap = new HashMap<String, String>();
		EntityResult er = NovaManager.getInstance().getHvTenants(StateServerUtil.getRackTLA(rackid), az, target);
		if (er != null && er.getResult() != null) {
			for (Entity tenant : er.getResult()) {
				novaStatusTempMap.put(tenant.get("ipaddress"), tenant.get("status"));
			}
		}
		for (String ip : downVms) {
			if (!StringUtils.equals(novaStatusTempMap.get(ip), Status.SHUTOFF.toString())) {
				notStopped.add(ip);
			}
		}
		return notStopped;
	}

	public List<String> stopVms(List<String> downVms, List<String> faultyVMs, String rackid, String target,
			HashMap<String, Entity> vmEntityMap, JobContext ctx, String az) throws Exception {
		boolean stopped = false;
		HashMap<String, String> novaStatusTempMap = new HashMap<String, String>();

		EntityResult er = NovaManager.getInstance().getHvTenants(StateServerUtil.getRackTLA(rackid), az, target);
		if (er != null && er.getResult() != null) {
			for (Entity tenant : er.getResult()) {
				novaStatusTempMap.put(tenant.get("ipaddress"), tenant.get("status"));
			}
		}
		// Stop all down vms in active/error state
		for (String ip : downVms) {
			if (StringUtils.equals(novaStatusTempMap.get(ip), Status.ERROR.toString())
					|| StringUtils.equals(novaStatusTempMap.get(ip), Status.ACTIVE.toString())) {
				Entity ve = vmEntityMap.get(ip);
				try {
					NovaManager.getInstance().stopServerNoWait(ve.get("region"), ve.get("az"), ve.get("uuid"));
					Thread.sleep(1000);
				} catch(Exception e) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, e, "Exception while stopping VM: " + ve.get("fqdn") + ".");
				}
				stopped = true;
			}
		}
		if (stopped) {
			Thread.sleep(10000);
			long stopWait = System.currentTimeMillis();
			List<String> notStopped = new ArrayList<String>();
			long maxstop = stopWait + (PaasContext.getIntProperty("patching.vm.novastop.delay", 90) * 1000);
			while (stopWait <= maxstop) {
				notStopped = getNotStopped(downVms, rackid, target, az);
				if (notStopped.size() > 0) {
					stopWait = System.currentTimeMillis();
				} else {
					break;
				}
			}
			if (notStopped.size() > 0) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Nova stop failed on VMs: " + notStopped.toString());
				for (String vm : notStopped) {
					faultyVMs.add(vm);
				}
				// Remove faulty vms from down vmlist
				Iterator<String> iter = downVms.iterator();
				while (iter.hasNext()) {
					if (faultyVMs.contains(iter.next())) {
						iter.remove();
					}
				}
			}
		}
		return downVms;
	}

	public List<String> startVms(List<String> downVms, List<String> faultyVMs, HashMap<String, Entity> vmEntityMap, int maxBootTime, 
			JobContext ctx, List<String> unpingable, List<String> viDown)
			throws Exception {
		List<String> started = new ArrayList<String>();
		for (String ip : downVms) {
			Entity ve = vmEntityMap.get(ip);
			try {
				NovaManager.getInstance().startServerNoWait(ve.get("region"), ve.get("az"), ve.get("uuid"));
				started.add(ip);
				Thread.sleep(1000);
			} catch(Exception e) {
				faultyVMs.add(ip);
				ctx.changeJobData(JobStatusEnum.EXECUTING, e, "Exception while starting VM: " + ve.get("fqdn") + ".");
			}
		}
		int maxstart = PaasContext.getIntProperty("patching.vm.novastart.delay", 15);
		Thread.sleep(maxstart * 1000);
		List<String> downPostWait = waitForVmsComeUp(maxBootTime, started, unpingable, viDown, vmEntityMap);
		return downPostWait;
	}
}
