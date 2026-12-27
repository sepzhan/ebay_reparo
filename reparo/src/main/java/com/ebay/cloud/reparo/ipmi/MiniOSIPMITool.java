package com.ebay.cloud.reparo.ipmi;

import java.io.BufferedReader;
import java.io.StringReader;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.LoadUtil;
import com.ebay.cloud.reparo.salt.SaltConstants;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.SSHManager;
import com.ebay.cloud.reparo.util.SSHManager.SSHResponse;

public class MiniOSIPMITool {

	final private String m_lomip;
	final private String m_ethmacip;
	private boolean resetUser = false;
	
    public static final int CONNECT_TIMEOUT = PaasContext.getIntProperty("bmc.connect.timeout", 25);
    public static final int SSH_TIMEOUT = PaasContext.getIntProperty("bmc.ssh.timeout", 20);

	public MiniOSIPMITool(String lomip, String ethip) {
		m_lomip = lomip;
		m_ethmacip = ethip;
	}
	
	/*public boolean createLomUserfromMinios(String duser, String dpasswd, String newUser, String newPasswd) {
    	if (m_ethmacip == null) {
    		LOG.ERROR(this,"ERROR: Eth ip not set");
    		return false;
    	}
    	SSHManager ssh = connectMinios();
    	if (ssh == null) {
    		LOG.ERROR(this, "Failed to connect: "+m_ethmacip);
    		return false;
    	}
    	String channel = getChannel(duser, dpasswd, ssh);
		if (channel == null) {
			LOG.ERROR(this, "Unable to get channel for: "+m_lomip);
			return false;
		}
		try {
    		Thread.sleep(10000);
    	} catch (Exception e) {
    		//ignore
    	}
		String[] actions = {"list","name","passwd","priv", "enable","status"};
		String userid = null;
		for (String action : actions) {
			if (resetUser && "name".equals(action)) {
				continue;
			}
			String command = getCreateUserCommand(duser, dpasswd, action, newUser, newPasswd, userid, channel);
	    	if (command == null) {
	    		LOG.ERROR(this, "Failed to construct command for action: "+action);
	    		return false;
	    	}
	    	String response = sshMiniosExec(command, SSH_TIMEOUT, ssh);
	    	
	    	if (response == null || StringUtils.containsIgnoreCase(response, "ERROR") || StringUtils.containsIgnoreCase(response, "Unable")) {
	    		LOG.ERROR(this, "Failed to create lom user: "+command+" on host: "+m_ethmacip);
	    		return false;
	    	}
	    	try {
	    		Thread.sleep(5000);
	    	} catch (Exception e) {
	    		//ignore
	    	}
	    	if ("list".equals(action) && userid == null) {
	    		userid = getNextAvailableUserid(response, newUser);
	    		if (userid == null) {
	        		LOG.ERROR(this, "ERROR: Failed to get next available user id for host: "+m_lomip);
	        		return false;
	    		}
	    	} else if ("list".equals(action)) {
	    		//list again and see if new user shows up
	    		if (response.contains(newUser)){
	    			return true;
	    		}
	    	}
		}	
    	return false;
    }*/
    
    /*private String getCreateUserCommand(String duser, String dpasswd, String action, 
    		 								String newUser, String newPasswd, 
    		 								String userid, String channel) {
    	final String prefix = "/usr/bin/ipmitool -U "+duser+" -P "+dpasswd;
    	if ("list".equals(action)) {
    		return prefix+" user list "+channel;
    	} else if ("name".equals(action)) {
    		return prefix+" user set name "+userid+" "+newUser;	
    	} else if ("passwd".equals(action)) {
    		return prefix+" user set password "+userid+" \'"+newPasswd+"\' 20";
    	} else if ("priv".equals(action)) {
    		return prefix+" user priv "+userid+" 4 "+channel;
    	} else if ("enable".equals(action)) {
    		return prefix+" user enable "+userid;
    	} else if ("status".equals(action)) {
    		return "/usr/bin/ipmitool -U "+newUser+" -P "+newPasswd+ " power status";
    	}
    	
    	return null;
    }*/
    

    public String sshMiniosExec(final String command, final String args, int timeout, boolean async) {
    	try {
    		SSHManager ssh = connectMinios();
    		try {
    			if(ssh==null) {
    				return "CONNERROR: SSH connection failed";
    			}
    			String local_exec_folder = PaasContext.getProperty("salt.remote.localExecPath","/var/www/minios/local");
				String job_command = SaltConstants.RUN_NORMAL_COMMAND;
				job_command = job_command.replace(SaltConstants.RUN_LOCAL_SCRIPT_LOCAL_EXEC_FOLDER_PLACEHOLDER,local_exec_folder);
				job_command = job_command.replace(SaltConstants.FILE_NAME_PLACE_HOLDER,command);
				job_command = job_command.replace(SaltConstants.ARGS_PLACE_HOLDER,args);
				if(async) {
					ssh.sendCommand("apt-get --assume-yes install screen", 30);
					job_command = "screen -S test -d -m bash -c '" + local_exec_folder+"/"+command+" "+args + "'";
				}
				
				
                SSHResponse resp = ssh.sendCommand(job_command, timeout);
    			if (resp == null || resp.getExitStatus() != 0) {
    				return "ERROR: No status response: " + job_command;
    			}

    			//set user command and set password command dont return anything
    			return StringUtils.isBlank(resp.getResponse()) ? ("Succesfully executed: "+job_command + " >> " + resp.getErrorMessage()) : resp.getResponse();
    		} catch (Exception ex) {
    			String error = " Error: " + ex.toString();
    			if (error.indexOf("TimeoutException") > 0) {
    				error = " Error: IPMI timed out after " + timeout + " sec (ILOM lan issue!)";
    			} else if (ex.getCause() != null) {
    				error = ex.getCause().getMessage();
    			}
    			LOG.DEBUG(this, "SSH exec failure: " + 
    					" Error: " + 
    					(ex.getCause() != null ? ex.getCause().getMessage() : ex.toString()));
    			return "CONNERROR checking status: " + command +" "+args +" "+ error;
    		} 

    	} catch (Exception ex) {
    		LOG.ERROR(this, "CONNERROR: SSH failed " + m_ethmacip + " Error: " + ex.toString());
    		return "CONNERROR: SSH to minios  failed " + m_ethmacip+
    		" Error: " + ex.toString(); 
    	}

    }
    
	
    public String sshMiniosExec(final String sshCommand, int timeout, SSHManager ssh) {
    	try {
    		if(ssh==null) {
    			ssh = connectMinios();
    		}
    		try {
                SSHResponse resp = ssh.sendCommand(sshCommand, timeout);
    			if (resp == null || resp.getExitStatus() != 0) {
    				return "ERROR: No status response: " + sshCommand;
    			}

    			//set user command and set password command dont return anything
    			return resp.getResponse() == null ? "Succesfully executed: "+sshCommand : resp.getResponse();
    		} catch (Exception ex) {
    			String error = " Error: " + ex.toString();
    			if (error.indexOf("TimeoutException") > 0) {
    				error = " Error: IPMI timed out after " + timeout + " sec (ILOM lan issue!)";
    			} else if (ex.getCause() != null) {
    				error = ex.getCause().getMessage();
    			}
    			LOG.DEBUG(this, "SSH exec failure: " + 
    					" Error: " + 
    					(ex.getCause() != null ? ex.getCause().getMessage() : ex.toString()));
    			return "CONNERROR checking status: " + sshCommand + error;
    		} 

    	} catch (Exception ex) {
    		LOG.ERROR(this, "CONNERROR: SSH failed " + m_ethmacip + " Error: " + ex.toString());
    		return "CONNERROR: SSH to minios  failed " + m_ethmacip+
    		" Error: " + ex.toString(); 
    	}

    }

    private SSHManager connectMinios() {

        try {
            final SSHManager ssh = new SSHManager(PaasContext.getProperty("minios.username"),
            	PaasContext.getMiniOSPassword(), m_ethmacip);
            return (ssh.login(CONNECT_TIMEOUT) ? ssh : null);
        } catch (Exception e) {
            LOG.ERROR(this, "Failure SSHing to server using clcmutils SSH key: " +
                " Error: " + 
                (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
        }
        return null;
    }
}
