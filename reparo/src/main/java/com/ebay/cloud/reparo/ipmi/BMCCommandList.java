package com.ebay.cloud.reparo.ipmi;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.ipmi.BMC.Counters;
import com.ebay.cloud.reparo.util.LOG;


/**
 * a sequential bmc command  list
 * @author lege
 *
 */
public class BMCCommandList implements Iterator<BMCCommand>{

	private BMCCommand head;
	private BMCCommand tail;
	private ProcessBuilder pb = new ProcessBuilder();
	private Process process  = null;
	private BufferedReader reader = null;
	
	@Override
	public boolean hasNext() {
		return null != head;
	}
	@Override
	public BMCCommand next() {
		BMCCommand next = head;
		head = head.nextCommand;
		return next;
	}
	
	public BMCCommandList add(BMCCommand e) {
		if (null == head) {
			head = e;
			tail = e;
		} else {
			BMCCommand tmpHead =  tail;
			while(tmpHead.nextCommand != null) {
				tmpHead = tmpHead.nextCommand;
			}
			tmpHead.nextCommand = e;
			tail = e;
		}
		return this;
	}
	
	public BufferedReader excute() throws IOException {
		List<String> commandList = new ArrayList<>();
		while(hasNext()) {
			commandList.add(next().buildCommand());
		}
		String scriptsHome = PaasContext.getProperty("ipmitool.scripts");
		File ipmiScripts = new File(PaasContext.getHome()+scriptsHome);
    	if (!ipmiScripts.exists()) {
    		LOG.DEBUG(this, "Scripts could not be found at " + PaasContext.getHome()+scriptsHome);
    		LOG.DEBUG(this, "Looking for scripts at - " + PaasContext.getHome()+"/.."+scriptsHome);
    		ipmiScripts =  new File(PaasContext.getHome()+"/.."+scriptsHome);
    	}
    	String [] commands = {"bash","-c",  StringUtils.join(commandList, ";") };
		pb.directory(ipmiScripts);
		pb.command(commands);
		pb.redirectErrorStream(true);
		process = pb.start();
		try {
			Counters.IPMIRequests.increment();
		}catch(Exception ignore) {}
//		boolean normal = true;
//		String tmp = null;
//		BufferedReader errorResultReader = null;
//		try {
//			errorResultReader = new BufferedReader(new InputStreamReader(process.getErrorStream()));
//			while((tmp = errorResultReader.readLine()) != null) {
//				normal = false;
//				break;
//			}
//		} catch (Exception e) {
//			normal = false;
//		} finally {
//			if (null != errorResultReader) {
//				try {
//					errorResultReader.close();
//					errorResultReader = null;
//				} catch (Exception e) {}
//			}
//		}
//		if (!normal) return null;
		LOG.DEBUG(this, String.format("check command %s", StringUtils.join(commands, ",")));
		reader = new BufferedReader(new InputStreamReader(process.getInputStream()));
		return reader;
	}
	
	public void close() {
		try {
			if (null != process) {
				// need call wait for after consume all the output from the process to terminate all the subprocess
				process.waitFor();
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "destory process error");
		}
		finally {
			if (null != process) {
				try {
					process.destroy();
					process = null;
				} catch (Exception e2) {}
			}
			if (null != reader) {
				try {
					reader.close();
					reader = null;
				} catch (IOException e) {}
			}
		}
	}
	@Override
	public void remove() {
		// do Nothing
	}
	
	
}
