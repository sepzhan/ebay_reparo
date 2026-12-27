package com.ebay.cloud.reparo.util;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

public class CleanupLeakResource {
	
	private static Initializable s_initializable = null;
	private static final String SCRIPT_PATH = "scripts/clean/leak_cleanup.sh";
	
	private CleanupLeakResource() {
		String executableScriptPath = this.getClass().getClassLoader().getResource(SCRIPT_PATH).getPath();
		LOG.INFO(this, "workDirectory " + System.getProperty("user.dir") + " and executable path " + executableScriptPath);
		ProcessBuilder processBuilder = new ProcessBuilder();

		Process process = null;
		try {
			// make it executable
			processBuilder.redirectErrorStream(true);
			processBuilder.command("bash","-c", "chmod u+x "+ executableScriptPath);
			process = processBuilder.start();
			InputStream inputStream = process.getInputStream();
			ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
			int n = -1;
			while((n = inputStream.read()) != -1 ) {
				byteArrayOutputStream.write(n);
			}
			String result = new String(byteArrayOutputStream.toByteArray(),"UTF-8");
			process.waitFor();
			process.destroy();
			// execute the script
			LOG.INFO(this, "chmod result : " + result);
			processBuilder.command(executableScriptPath);
			process = processBuilder.start();
			inputStream = process.getInputStream();
			byteArrayOutputStream = new ByteArrayOutputStream();
			n = -1;
			while((n = inputStream.read()) != -1 ) {
				byteArrayOutputStream.write(n);
			}
			result = new String(byteArrayOutputStream.toByteArray(),"UTF-8");
			process.waitFor();
			LOG.INFO(this, "clean result : " + result);
		} catch (IOException e) {
			LOG.ERROR(this, e,  "exception happens when doing leak cleanup : " + e.getMessage());
		} catch (InterruptedException e) {
			LOG.ERROR(this, e,  "cleanup process interrupted : " + e.getMessage());
		} finally {
			if (null != process) {
				try {
					process.destroy();
				} catch (Exception e2) {
					//ignore
				}
				
			}
		}
	}

	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			s_initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
                    try {
					    new CleanupLeakResource();
                    } catch (Exception e) {
                        throw new RuntimeException("Failure initializing Resource Cleanup", e);
                    }
				}

				protected void shutdown(final InitializationContext context) {
					s_initializable = null;
				}
			};
			return s_initializable;
		}
		return s_initializable;
	}
	
}
