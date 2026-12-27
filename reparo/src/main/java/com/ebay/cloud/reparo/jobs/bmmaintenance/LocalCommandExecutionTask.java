package com.ebay.cloud.reparo.jobs.bmmaintenance;

import net.sf.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.Date;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class LocalCommandExecutionTask {
	
	public String cmnd = null;
	private final String displayCommand;
	private final String[] sensitiveValues;
	private String lastResponse = "";

	public LocalCommandExecutionTask(String command) {
		this(command, command);
	}

	public LocalCommandExecutionTask(String command, String displayCommand, String... sensitiveValues) {
		this.cmnd = command;
		this.displayCommand = displayCommand == null ? command : displayCommand;
		this.sensitiveValues = sensitiveValues == null ? new String[0] : sensitiveValues.clone();
	}

	private String redact(String value) {
		String redacted = value;
		if (redacted == null) {
			return null;
		}
		for (String sensitiveValue : sensitiveValues) {
			if (sensitiveValue != null && !sensitiveValue.isEmpty()) {
				redacted = redacted.replace(sensitiveValue, "********");
			}
		}
		return redacted;
	}

	boolean responseContains(String value) {
		return StringUtils.containsIgnoreCase(lastResponse, value);
	}

    private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.LocalCommandExecutionTask", "Local_Command_Execution");

    public static Entity describe() {
        return DescribeUtils.describeStage("LocalCommandExecutionTask", Entity.SALT_SERVICE, "Execute the user specified command in local OS.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        String target = jsonInput.getString(JobConstants.TARGETS);
        try {
            rt.start();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_COMMAND_EXEC);
                        
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Executing the command through local OS: "+displayCommand);
						
			StringBuilder response = new StringBuilder();
			LOG.INFO(this, "OOB Local command: for " + target + ">>" + displayCommand);
			int exitValue = -1;
			Process process = null;
			try {
				String[] cmd = { "timeout", "3600", "bash", "-c", "cd ..; " + cmnd };
	    		ProcessBuilder pb = new ProcessBuilder(cmd);
	    		String scriptsHome = PaasContext.getProperty("ipmitool.scripts");
	    		File ipmiScripts = new File(PaasContext.getHome()+scriptsHome);
	        	if (!ipmiScripts.exists()) {
	        		ipmiScripts =  new File(PaasContext.getHome()+"/.."+scriptsHome);
	        	}
	    		pb.directory(ipmiScripts);
				pb.redirectErrorStream(true);
	        	process = pb.start();
	            InputStream is = process.getInputStream();
	            InputStreamReader isr = new InputStreamReader(is);
	            BufferedReader br = new BufferedReader(isr);
	            String temp;
	            
	            while ((temp = br.readLine()) != null) {
	                String redactedLine = redact(temp);
	                response.append(redactedLine+"\n");
	                LOG.INFO(this, "Local command response for asset " + target + ">>" + redactedLine);
	            }
	            br.close();
	            lastResponse = response.toString();
	            try {
	                exitValue = process.waitFor();                
	                LOG.INFO(this, "Local command execution: " + displayCommand+" >>> "+exitValue+" >>> "+response.toString());
	            } catch (InterruptedException e) {
	                //ignore
	            }     
	            
			} catch(Exception ignore){}
	    	finally {
				if (null != process) {
					try {
						process.destroy();
					} catch (Exception ignore) {
						// ignore
					}
				}
			}

			if (exitValue!=0) {
				String failureMsg = "Failure executing local command for asset: " + target + " : "
						+ redact(response.toString());
				jsonResult.put(JobConstants.REASON, "Command execution failed");
				ctx.setResult(jsonResult);
				LOG.ERROR(this, failureMsg);
				ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg, Integer.MAX_VALUE);
				return false;
			} else {
				ctx.changeJobData(JobStatusEnum.EXECUTING,
						"command execution completed successfully with resposne: " + redact(response.toString()),
						Integer.MAX_VALUE);
			}
            return true;
                
                 
        } catch (Exception xe) {
            String exMsg = "Exception executing the command for asset: " + target +" : "+xe.getMessage();
            LOG.ERROR(this, xe, exMsg);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, exMsg);
            return false;
        } finally {
            rt.stop();
        }
    }
    
}