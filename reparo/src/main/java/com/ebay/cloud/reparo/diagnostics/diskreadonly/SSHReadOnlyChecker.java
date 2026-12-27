package com.ebay.cloud.reparo.diagnostics.diskreadonly;

import java.util.HashMap;
import java.util.Map;

import com.ebay.cloud.reparo.jobs.diskcleanup.SSHManagerUtil;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.SSHManager;
import com.ebay.cloud.reparo.util.SSHManager.SSHResponse;
import com.ebay.cloud.reparo.workflow.tasks.TaskExecutionResult;
import com.ebay.cloud.reparo.workflow.tasks.TaskExecutionStatus;
import com.jcraft.jsch.JSchException;

public class SSHReadOnlyChecker implements IDiskReadOnlyChecker {
	enum ConnectionErrorMapping{
		AuthFailed("Auth fail", true),
		RemoteClose("closed by foreign host", true),
		TimeOut("Timeout", false),
		Unknown("Unknown",false);

		private String message;
		private boolean causedByDiskIssue;
		private ConnectionErrorMapping(String msg, boolean isDiskIssue){
			this.message = msg;
			this.causedByDiskIssue = isDiskIssue;
		}

		public String message(){
			return this.message;
		}

		public boolean countAsDiskIssue(){
			return this.causedByDiskIssue;
		}

		static public ConnectionErrorMapping findErrorFromMessage(String msg){
			for(ConnectionErrorMapping error: ConnectionErrorMapping.values()){
				if (msg.indexOf(error.message) >= 0)
					return error;
			}
			return Unknown;
		}
	}
	@Override
	public Map<String, Boolean> isDiskWritable(String hostname) {
		Map<String, Boolean> result = new HashMap<String, Boolean>();
		result.put(DiskReadOnlyCheckUtil.RootFSMountPoint, doCheck(hostname));
		result.put(DiskReadOnlyCheckUtil.VarFSMountPoint, doCheckVar(hostname));
		return result;
	}

	public Boolean doCheck(String hostname) {
		String az = StateServerUtil.getFQDNTLA(hostname);

		if(az == null){
			LOG.ERROR(this, "invalid fqdn when check ssh connection: " + hostname);
			return false;
		}
		SSHManager shellExe = SSHManagerUtil.getSSHManager(hostname, az);

		if(shellExe == null)
			return false;
		try{
			LOG.INFO(this, String.format("check ssh connection to %s", hostname));
			shellExe.raw_connect(5);//we need to know detail info of failure.
			return true;
		}catch(JSchException e){
			String msg = e.getMessage();
			LOG.INFO(this, String.format("check ssh connection to %s failed: %s", hostname, msg));

			/*
			 *  From discussion, hv can be RO whatever the ssh login error message is.
			 *  So once ssh failed, mark it as RO possbile and continue the diagnose process.
			 */
			return false;
		}catch(Exception e){
			LOG.ERROR(this, "Unexpected Error: " + e.getMessage());
		}finally {
            try {
                if (shellExe != null) {
                    shellExe.disconnect();
                }
            } catch (Exception e) {
                LOG.ERROR(this, "Unexpected Error during disconnect " + e.getMessage());
            }
        }

		return false;
	}
	
    public Boolean doCheckVar(String hostname) {
        LOG.ERROR(this, "enter do check var for " + hostname);
        String az = StateServerUtil.getFQDNTLA(hostname);

        if (az == null) {
            LOG.ERROR(this, "invalid fqdn when check ssh connection: " + hostname);
            return false;
        }
        SSHManager shellExe = SSHManagerUtil.getSSHManager(hostname, az);

        if (shellExe == null)
            return false;
        try {
            LOG.INFO(this, String.format("check ssh connection to %s", hostname));
            SSHResponse resp = shellExe.sendCommand("touch /a", 120, true);
            if (resp == null || resp.getExitStatus() == -1) {
                LOG.ERROR(this, "Failed to touch file under / for fqdn " + hostname);
                return false;
            }
            LOG.INFO(this, String.format("touch file done %s", hostname));
            resp = shellExe.sendCommand("rm /a", 120, true);
            if (resp == null || resp.getExitStatus() == -1) {
                LOG.ERROR(this, "Failed to remove file under / for fqdn " + hostname);
                return false;
            }
            LOG.INFO(this, String.format("remove file done %s", hostname));
            resp = shellExe.sendCommand("touch /var/a", 120, true);
            if (resp == null || resp.getExitStatus() == -1) {
                LOG.ERROR(this, "Failed to touch file under /var for fqdn " + hostname);
                return false;
            }
            LOG.INFO(this, String.format("touch file done %s", hostname));
            resp = shellExe.sendCommand("rm /var/a", 120, true);
            if (resp == null || resp.getExitStatus() == -1) {
                LOG.ERROR(this, "Failed to remove file under /var for fqdn " + hostname);
                return false;
            }
            LOG.INFO(this, String.format("remove file done %s", hostname));
            return true;
        } catch (Exception e) {
            LOG.ERROR(this, "Unexpected Error: " + e.getMessage());
            return false;
        } finally {
            try {
                if (shellExe != null) {
                    shellExe.disconnect();
                }
            } catch (Exception e) {
                LOG.ERROR(this, "Unexpected Error during disconnect " + e.getMessage());
            }
        }
    }
}
