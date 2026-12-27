package com.ebay.cloud.reparo.test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.ObjectOutputStream;
import java.io.PrintStream;
import java.text.DateFormat;
import java.util.GregorianCalendar;
import java.util.HashMap;
import org.junit.runner.JUnitCore;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.test.SmokeTest.SmokeListener;
import com.ebay.cloud.reparo.util.LOG;

public class CMSSmokeTest extends Thread {
	private static TestManager s_testManager = TestManager.getInstance();
	
	public void run() {
		HashMap<String, Entity> map = s_testManager.get_cmsresults();
		
		Entity skustatus = executetask("skuresult.html", "CMSSkuTest");
		if (skustatus != null) {
			map.put("sku", skustatus);
		}
		s_testManager.clearStatus();
		
		Entity rackstatus = executetask("rackresult.html", "CMSRackTest");
		if (rackstatus != null) {
			map.put("rack", rackstatus);
		}
		s_testManager.clearStatus();
		
		
		Entity nodestatus = executetask("noderesult.html", "CMSNodeServerTest");
		if (nodestatus != null) {
			map.put("node", nodestatus);
		}
		s_testManager.clearStatus();
		
		s_testManager.setRunning(false);
		s_testManager.setHasResults(true);
		serializedata(map);
	}
	
	private Entity executetask(String filename, String test) {
		Entity entity = new Entity(Entity.REPORTS_SERVICE, "Report", test);
		File resultFile = null;
		PrintStream resultWriter = null;
		JUnitCore core = new JUnitCore();
		
		try {
			LOG.INFO(this, "Smkoe Test Suite opening results file ....");
			resultFile = new File(PaasContext.getHome() + "/test/"+filename);
			
			if (resultFile.isFile()) {
				resultFile.delete();
			}
			
			
			if (!resultFile.createNewFile()) {
				LOG.WARN(this, "Failure creating file: " + resultFile.getPath());
			}
			
			resultWriter = new PrintStream(new FileOutputStream(resultFile, false), 
					true, "UTF-8");
			
			SmokeListener listener = new SmokeListener(resultWriter);
			core.addListener(listener);
			LOG.INFO(this, "CMS/ODB " + test + " running...");
			
			resultWriter.println("<html><body>");
			resultWriter.println("<h3>CMS/ODB "+test+" running...</h3>");
			resultWriter.println("<br/><b>Test starter</b>: " +
					System.getProperty("user.name"));
			resultWriter.println("<br/><b>OS</b>: " + System.getProperty("os.name") + " "
		              + System.getProperty("os.version"));
			
			 // get current date and time
            DateFormat dateTime;
            GregorianCalendar cal = new GregorianCalendar();
            StringBuffer time = new StringBuffer(42);
            dateTime = DateFormat.getDateInstance();
            time.append(dateTime.format(cal.getTime()));
            dateTime = DateFormat.getTimeInstance();
            time.append("  ");
            time.append(dateTime.format(cal.getTime()));
            resultWriter.println(time.toString());

            resultWriter.println("<br/><b>Test runs with java version</b>: " +
                System.getProperty("java.version"));
            resultWriter.println("<br/><pre>");

            LOG.INFO(this, "Running SetupTest...");
            core.run(SetupTest.class);
            LOG.DEBUG(this, "Running remainder of smoke tests...");
            entity.set("starttime", time.toString());
			if (!listener.hasFailures()) {
				if (s_testManager.shouldRun(test)) {
					if (test.equalsIgnoreCase("CMSSkuTest")) {
						core.run(CMSSkuTest.class);
					} else if (test.equalsIgnoreCase("CMSRackTest")) {
						core.run(CMSRackTest.class);
					} else if (test.equalsIgnoreCase("CMSNodeServerTest")) {
						core.run(CMSNodeServerTest.class);
					}
				}
			}
			if (listener.hasFailures()) {
				resultWriter.println("<b>Test Suite Failed!</b>");
				s_testManager.addStatus("<br/><b>" + listener.getFailures() +
						" Smoke Test FAILED!</b>");
				entity.set("status", "Failed");
			} else {
				resultWriter.println("<b>Test Suite SUCCEEDED!</b>");
				s_testManager.addStatus("<br/><b>Sku Smoke Test SUCCEEDED!</b>");
				entity.set("status", "Success");
			}
			resultWriter.println("</body></html>");
			LOG.INFO(this, "Test suite done");
			if (s_testManager.getStatus().length() > 0) {
				LOG.INFO(this, s_testManager.getStatus());
				entity.set("result", s_testManager.getStatus());
			}
			DateFormat enddateTime;
            GregorianCalendar endcal = new GregorianCalendar();
            enddateTime = DateFormat.getTimeInstance();
			entity.set("endtime", enddateTime.format(endcal.getTime()));
			entity.set("percentage", s_testManager.getPasspercentage());
			s_testManager.setPasspercentage(null);
		} catch (Exception e) {
			LOG.ERROR(this, "Failure executing ODB/CMS comparison smotetest suite.");
		} finally {
			try {
				if (resultWriter != null) {
					resultWriter.close();
				} 
			} catch (Exception e) {
				//ignore
			}
		}
		return entity;
	}
	
	private void serializedata(HashMap<String, Entity> entity) {
	    try {
	        FileOutputStream fos =
	            new FileOutputStream("/tmp/odbcmshashmap.ser");
	        ObjectOutputStream oos = new ObjectOutputStream(fos);
	        oos.writeObject(entity);
	        oos.close();
	        fos.close();
	    } catch (Exception e) {
	    	LOG.ERROR(this, e, e.getMessage());
	    }
	}
}
