package com.ebay.cloud.reparo.jobs.vm.down;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.Scanner;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.jclouds.openstack.nova.v2_0.domain.Server;
import org.jclouds.openstack.nova.v2_0.domain.Server.Status;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.nova.NovaManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.SshMgr;
import com.ebay.cloud.reparo.util.StringEncrypter;
import com.jcraft.jsch.Session;
@Deprecated
public class VmRemediationTask {
	
	private static int timeout = 30;
	
	private static int retry = 3;
	
	private static String distpath = "/var/tmp";
	
	private static int sleepTime = 60;
	
	private static String srcpath = PaasContext.getHome() + "/WEB-INF/classes/vmremediation";
	
	private static String username = "cloudmgr";
	
	private final static String SSH_USER = PaasContext.getProperty("puppet.ssh.user", "relmgmt");
	
	private final static String SSH_PW = decrypt(PaasContext.getProperty("puppet.ssh.password", "b1-744C3BA9D0F4EF49"));
	
	private static String decrypt(String encryptedText) {
		try {
			return StringEncrypter.strDecrypt(encryptedText);
		} catch (Exception e) {
			LOG.ERROR(VmRemediationTask.class, "Failed to decrypt string " + encryptedText);
		}
		return null;
	}
	
	public static Entity describe() {
		return DescribeUtils.describeStage("VmRemediationTask", Entity.C3_SERVICE, "Try to remediation vm.");
	}
	
	public boolean needCheckHv(String action) {
		return VmRemediationExecutor.lookup(action).needCheckHv();
	}
	
	public static boolean support(String action){
		VmRemediationExecutor executor = VmRemediationExecutor.lookup(action);
		if(null != executor){
			return VmRemediationExecutor.lookup(action).support();
		}
		return false;
		
	}
	
	public boolean execute(JobContext ctx) throws Exception {
		final JSONObject jsonInput = ctx.getJsonInput();
		final String action = jsonInput.getString(JobConstants.ACTION);
		return VmRemediationExecutor.lookup(action).execute(ctx);
	}
	
	public static boolean checkRemediationResult(JobContext ctx, String fileName, String response) throws JobException {
		final JSONObject jsonResult = ctx.getJsonResult();
		jsonResult.put(JobConstants.RESPONSE, response);
		ctx.setResult(jsonResult);
		if (StringUtils.isBlank(response)) {
			String msg = "Script execution failed and response is null.";
			ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
			return false;
		}
		String cmdRes = response.toLowerCase();
		if (cmdRes.contains("failed")) {
			String msg = "Script execution failed.";
			LOG.ERROR(VmRemediationTask.class, msg + "\n" + cmdRes);
			ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
			return false;
		} 
		if (cmdRes.contains("completed")) {
			String msg = fileName + " script execution successful.";
			LOG.DEBUG(VmRemediationTask.class, msg);
			ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
			ctx.setResult(jsonResult);
			return true;
		} else {
			String msg =  fileName + " script execution failed.";
			ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
			LOG.ERROR(VmRemediationTask.class, msg + "\n" + cmdRes);
			return false;
		}
	}
	
	public static String uploadAndExecuteScript(String hvfqdn, String vmIp, String vmUuid, String region, String scriptName, VmRemediationExecutor executor) throws Exception {
//		String keypath = PaasContext.getHome() + "WEB-INF/classes/config/osp/cloudmgr_" + region.toLowerCase().trim() + ".pkey";
		String credentialType = "password";
		SshMgr sshMgr = new SshMgr();
		/** get session */
		Session session = null;
		try {
			session = SshMgr.getSessionByPwd(SSH_USER, SSH_PW, hvfqdn);
		} catch (Exception e) {
			LOG.ERROR(executor, e, hvfqdn + " connection failed by using" + credentialType + ".");
			throw e;
		}
		LOG.DEBUG(executor, hvfqdn + " connection successful by using " + credentialType + ".");
		if (session==null) {
			String msg = hvfqdn + " connection failed by using " + credentialType + ".";
			LOG.ERROR(executor, msg);
			throw new Exception(msg);
		}
		String dist = distpath + "/" +scriptName;
		/** remove the file if the script is already existing. */
		String res = null;
		String command = "rm " + dist;
		try {
			res = sshMgr.execRemoteCmd(session, command, timeout, SSH_PW);
		} catch(Exception e) {
			String msg = dist + " delete failed.";
			LOG.WARN(executor, e, msg);
		}
		LOG.DEBUG(executor, "Result of [" + command + "]:\n" + res);
		/** upload the script file to the hv of down vm */
		String scriptPath = srcpath + "/" + scriptName;
		File file = new File(scriptPath);
		try {
			sshMgr.uploadFile(file, dist, session);
		} catch(Exception e) {
			String msg = "File upload failed.";
			LOG.ERROR(executor, e, msg);
			throw e;
		}
		/** change mod of the script file. */
		LOG.DEBUG(executor, "Script file upload is finished.");
		String cmd = "chmod 700 " + dist;
		try {
			res = sshMgr.execRemoteCmd(session, cmd, timeout*1000, SSH_PW);
		} catch (Exception e) {
			LOG.ERROR(executor, e, cmd + " execution failed.");
			throw e;
		}
		LOG.DEBUG(executor, "Result of [" + cmd + "]:\n" + res);
		String exeCmd = null;
		if (executor.equals(VmRemediationExecutor.FSCK)) {
			exeCmd = "sudo " + dist + " " + vmUuid;
		} else if (executor.equals(VmRemediationExecutor.NETWORK_INJECT)) {
			exeCmd = "sudo " + dist + " " + vmUuid + " " + vmIp + " " + username;
		}
		if (StringUtils.isBlank(exeCmd))
			throw new Exception(executor + " is not supported.");
		/** run the script for vm remediation. */
		try {
			res = sshMgr.execRemoteCmd(session, exeCmd, timeout*1000, SSH_PW);
		} catch (Exception e) {
			LOG.ERROR(executor, e, cmd + " execution failed.");
			throw new Exception(cmd + " execution failed.");
		}
		session.disconnect();
		LOG.DEBUG(executor, "Result of [" + exeCmd + "]: \n" + res);
		return res;
	}
	
	interface Executor {
		
		public boolean needCheckHv();
		
		public boolean execute(JobContext ctx) throws Exception;
		
		public String val();
		
		public boolean support();
	
	}
	
	public enum VmRemediationExecutor implements Executor {
		
		FSCK("fsck") {
			private String fileName = "fsck.sh";
			@Override
			public boolean needCheckHv() {
				return true;
			}
			@Override
			public String val() {
				return "fasckexecutor";
			}
			public boolean support() {return false;}
			@Override
			public boolean execute(JobContext ctx) throws Exception {
				final JSONObject jsonInput = ctx.getJsonInput();
				final JSONObject jsonResult = ctx.getJsonResult();
				final String uuid = jsonInput.getString(JobConstants.UUID);
				final String ip = jsonInput.getString(JobConstants.IP);
				String region = jsonResult.getString(JobConstants.REGION);
				String resp = null;
				String hv_hostName = jsonResult.getString(JobConstants.HYPERVISOR_FQDN);
				if (StringUtils.isBlank(hv_hostName)) {
					String msg = "Vm remediation failed and fqdn of hv is null.";
					LOG.ERROR(this, msg);
					ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
					jsonResult.put(JobConstants.REASON, msg);
					ctx.setResult(jsonResult);
					return false;
				}
				try {
					resp = VmRemediationTask.uploadAndExecuteScript(hv_hostName, ip, uuid, region, fileName, FSCK);
				} catch (Exception e) {
					String msg = "Vm remediation failed";
					LOG.ERROR(this, e, msg);
					ctx.changeJobData(JobStatusEnum.EXECUTING, e, msg);
					jsonResult.put(JobConstants.REASON, msg);
					ctx.setResult(jsonResult);
					return false;
				}
				LOG.DEBUG(VmRemediationExecutor.NETWORK_INJECT, "Remediation is finished.");
				if (StringUtils.isBlank(resp)) {
					String msg = "Vm remediation failed and response of script is null.";
					LOG.ERROR(this, msg);
					ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
					jsonResult.put(JobConstants.REASON, msg);
					ctx.setResult(jsonResult);
					return false;
				}
				jsonResult.put(JobConstants.RESPONSE, resp);
				ctx.setResult(jsonResult);
				if (StringUtils.isBlank(resp)) {
					String msg = "Script execution failed and response is null.";
					ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
					return false;
				}
				String cmdRes = resp.toLowerCase();
				Scanner scanner = new Scanner(cmdRes);
				while(scanner.hasNextLine()) {
					String line = scanner.nextLine();
					if (line.contains("network injection for vm")) {
						if (line.contains("failed")) {
							String msg = "Script execution failed." + line;
							LOG.ERROR(VmRemediationTask.class, msg + "\n" + cmdRes);
							ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
							return false;
						} else if (line.contains("completed")) {
							String msg = fileName + " script execution successful.";
							LOG.DEBUG(VmRemediationTask.class, msg);
							ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
							ctx.setResult(jsonResult);
							return true;
						}
					}
				}
				if (cmdRes.contains("network injection for vm")) {
					String res = cmdRes.substring(cmdRes.indexOf("network injection for vm"), cmdRes.length());
					if (res.contains("failed")) {
						String msg = "Script execution failed.\n" + res;
						LOG.ERROR(VmRemediationTask.class, msg + "\n" + cmdRes);
						ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
						return false;
					} else if (res.contains("completed")) {
						String msg = fileName + " script execution successful.";
						LOG.DEBUG(VmRemediationTask.class, msg);
						ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
						ctx.setResult(jsonResult);
						return true;
					} else {
						String msg =  fileName + " script execution failed.";
						ctx.changeJobData(JobStatusEnum.EXECUTING, msg + "\n" + cmdRes);
						LOG.ERROR(VmRemediationTask.class, msg + "\n" + cmdRes);
						return false;
					}
				}
				if (cmdRes.endsWith("failed")) {
					String msg = "Script execution failed.";
					LOG.ERROR(VmRemediationTask.class, msg + "\n" + resp);
					ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
					return false;
				} 
				if (cmdRes.endsWith("completed")) {
					String msg = fileName + " script execution successful.";
					LOG.DEBUG(VmRemediationTask.class, msg);
					ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
					ctx.setResult(jsonResult);
					return true;
				} else {
					String msg =  fileName + " script execution failed.";
					ctx.changeJobData(JobStatusEnum.EXECUTING, msg + "\n" + resp);
					LOG.ERROR(VmRemediationTask.class, msg + "\n" + resp);
					return false;
				}
			}
			
		}, // end of FSCK
		
		REBOOT("reboot") {
			@Override
			public boolean needCheckHv() {
				return false;
			}
			@Override
			public String val() {
				return "rebootexecutor";
			}
			public boolean support(){
				return true;
			}
			@Override
			public boolean execute(JobContext ctx) throws Exception {
				JSONObject jsonResult = ctx.getJsonResult();
				NovaManager mgr = NovaManager.getInstance();
				final JSONObject jsonInput = ctx.getJsonInput();
				final String az = jsonInput.getString(JobConstants.AVAILABILITY_ZONE);
				final String region = jsonResult.getString(JobConstants.REGION);
				final String uuid = jsonInput.getString(JobConstants.UUID);
				int ind = 0;
				Server server =null;
				while (ind<retry) {
					ind++;
					try {
						server = mgr.getServer(region, az, uuid);
						if (server!=null)
							break;
					} catch (Exception e) {
						continue;
					}
					server = mgr.getServer(region, az, uuid);
				}
				if (server==null) {
					String msg = "Vm " + uuid + " missing from nova.";
					LOG.ERROR(this, msg);
					ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
					return false;
				}
				if (server.getStatus().equals(Status.ACTIVE)) {
					String msg = "Vm " + uuid + " is already active before reboot.";
					LOG.INFO(this, msg);
					jsonResult.put(JobConstants.RESPONSE, "Reboot " + uuid + " " + "successfully.");
					ctx.setResult(jsonResult);
					ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
					return true;
				}
				try {
					mgr.rebootServer(region, az, uuid);
				} catch (Exception e) {
					String msg = "Vm " + uuid + " reboot failed." + e.getMessage();
					LOG.ERROR(this, msg);
					ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
					return false;
				}
				Thread.sleep(sleepTime*1000);
				while (ind<retry) {
					ind++;
					try {
						server = mgr.getServer(region, az, uuid);
						if (server!=null)
							break;
					} catch (Exception e) {
						continue;
					}
					server = mgr.getServer(region, az, uuid);
				}
				if (server==null) {
					String msg = "Vm " + uuid + " missing from nova.";
					LOG.ERROR(this, msg);
					ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
					jsonResult.put(JobConstants.REASON, msg);
					ctx.setResult(jsonResult);
					return false;
				}
				boolean isActive = server.getStatus().equals(Status.ACTIVE);
				String msg = "Vm reboot " + uuid + " " + (isActive?"successfully":"failed");
				ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
				jsonResult.put(JobConstants.RESPONSE, msg);
				ctx.setResult(jsonResult);
				if (isActive) {
					msg = "Vm " + uuid + " is active after reboot.";
					LOG.INFO(this, msg);
					ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
					return true;
				} else {
					msg = "Vm " + uuid + " is inactive after reboot.";
					ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
					jsonResult.put(JobConstants.REASON, msg);
					ctx.setResult(jsonResult);
					return false;
				}
			}
		}, // end of REBOOT
		
		NETWORK_INJECT("network_inject") {
			private String fileName = "network_injection.sh";
			@Override
			public boolean needCheckHv() {
				return true;
			}
			@Override
			public String val() {
				return "networkinjectexecutor";
			}
			
			public boolean support(){
				return false;
			}
			@Override
			public boolean execute(JobContext ctx) throws Exception {
				final JSONObject jsonInput = ctx.getJsonInput();
				final JSONObject jsonResult = ctx.getJsonResult();
				final String uuid = jsonInput.getString(JobConstants.UUID);
				final String ip = jsonInput.getString(JobConstants.IP);
				String region = jsonResult.getString(JobConstants.REGION);
				String resp = null;
				String hv_hostName = jsonResult.getString(JobConstants.HYPERVISOR_FQDN);
				if (StringUtils.isBlank(hv_hostName)) {
					String msg = "Vm remediation failed and fqdn of hv is null.";
					LOG.ERROR(this, msg);
					ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
					jsonResult.put(JobConstants.REASON, msg);
					ctx.setResult(jsonResult);
					return false;
				}
				try {
					resp = VmRemediationTask.uploadAndExecuteScript(hv_hostName, ip, uuid, region, fileName, NETWORK_INJECT);
				} catch (Exception e) {
					String msg = "Vm remediation failed caused by the exception:\n" + e.getMessage();
					LOG.ERROR(this, e, msg);
					ctx.changeJobData(JobStatusEnum.EXECUTING, e, msg);
					jsonResult.put(JobConstants.REASON, msg);
					ctx.setResult(jsonResult);
					return false;
				}
				
				LOG.DEBUG(VmRemediationExecutor.NETWORK_INJECT, "Remediation is finished.");
				if (StringUtils.isBlank(resp)) {
					String msg = "Vm remediation failed and response of script is null.";
					LOG.ERROR(this, msg);
					ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
					jsonResult.put(JobConstants.REASON, msg);
					ctx.setResult(jsonResult);
					return false;
				}
				jsonResult.put(JobConstants.RESPONSE, resp);
				ctx.setResult(jsonResult);
				if (StringUtils.isBlank(resp)) {
					String msg = "Script execution failed and response is null.";
					ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
					return false;
				}
				String cmdRes = resp.toLowerCase().trim();
				Scanner scanner = new Scanner(cmdRes);
				while(scanner.hasNextLine()) {
					String line = scanner.nextLine();
					if (line.contains("network injection for vm")) {
						if (line.contains("failed")) {
							String msg = "Script execution failed." + line;
							LOG.ERROR(VmRemediationTask.class, msg + "\n" + cmdRes);
							ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
							return false;
						} else if (line.contains("completed")) {
							String msg = fileName + " script execution successful.";
							LOG.DEBUG(VmRemediationTask.class, msg);
							ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
							ctx.setResult(jsonResult);
							return true;
						}
					}
				}
				if (cmdRes.contains("network injection for vm")) {
					String res = cmdRes.substring(cmdRes.indexOf("network injection for vm"), cmdRes.length());
					if (res.contains("failed")) {
						String msg = "Script execution failed." + res;
						LOG.ERROR(VmRemediationTask.class, msg + "\n" + cmdRes);
						ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
						return false;
					} else if (res.contains("completed")) {
						String msg = fileName + " script execution successful.";
						LOG.DEBUG(VmRemediationTask.class, msg);
						ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
						ctx.setResult(jsonResult);
						return true;
					} else {
						String msg =  fileName + " script execution failed.";
						ctx.changeJobData(JobStatusEnum.EXECUTING, msg + "\n" + cmdRes);
						LOG.ERROR(VmRemediationTask.class, msg + "\n" + cmdRes);
						return false;
					}
				}
				if (cmdRes.endsWith("failed") || cmdRes.endsWith("failed\n") || cmdRes.endsWith("failed\r")) {
					String msg = "Script execution failed.";
					LOG.ERROR(VmRemediationTask.class, msg + "\n" + cmdRes);
					ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
					return false;
				} 
				if (cmdRes.endsWith("completed") || cmdRes.endsWith("completed\n") || cmdRes.endsWith("completed\r")) {
					String msg = fileName + " script execution successful.";
					LOG.DEBUG(VmRemediationTask.class, msg);
					ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
					ctx.setResult(jsonResult);
					return true;
				} else {
					String msg =  fileName + " script execution failed.";
					ctx.changeJobData(JobStatusEnum.EXECUTING, msg + "\n" + cmdRes);
					LOG.ERROR(VmRemediationTask.class, msg + "\n" + cmdRes);
					return false;
				}
			}
			
		}; // end of NETWORK_INJECTION
		
		private String val;
		
		private static Map<String, VmRemediationExecutor> dic = new HashMap<String, VmRemediationExecutor> ();
		
		static {
			for (VmRemediationExecutor e : VmRemediationExecutor.values()) {
				dic.put(e.val, e);
			}
		}
		
		private VmRemediationExecutor(String val) {
			this.val = val;
		}
		
		public String val() {
			return val;
		}
		
		public static VmRemediationExecutor lookup(String val) {
			return dic.get(val);
		}
		
	}
	
}
