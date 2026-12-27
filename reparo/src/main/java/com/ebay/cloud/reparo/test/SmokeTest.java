package com.ebay.cloud.reparo.test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.DateFormat;
import java.util.GregorianCalendar;

import org.apache.commons.lang.time.DurationFormatUtils;
import org.junit.runner.Description;
import org.junit.runner.JUnitCore;
import org.junit.runner.Result;
import org.junit.runner.notification.Failure;
import org.junit.runner.notification.RunListener;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;

public class SmokeTest extends Thread {

    private static TestManager s_testManager = TestManager.getInstance();

    // Fork off a thread and run the smoke tests.
    public void run() {
        // create ouput files references
        File resultFile = null;
        PrintStream resultWriter = null;

        // create new JUnitTestRunner
        JUnitCore core = new JUnitCore();

        try {
            LOG.INFO(this, "Test suite opening results file...");
            resultFile = new File(PaasContext.getHome() + "/test/results.html");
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
            LOG.INFO(this, "Test suite running...");

            resultWriter.println("<html><body>");
            resultWriter.println("<h3>Reparo Test Suite</h3>");
            resultWriter.println("<br/><b>Test starter</b>: " +
                System.getProperty("user.name"));
            resultWriter.println("<br/><b>OS</b>: " + System.getProperty("os.name") + " "
              + System.getProperty("os.version"));

            // get current date and time
            DateFormat dateTime;
            GregorianCalendar cal = new GregorianCalendar();
            StringBuffer time = new StringBuffer(42);
            time.append("<br/><b>Test started at</b> ");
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
            if (!listener.hasFailures()) {
                if (s_testManager.shouldRun("APITest")) {
                    core.run(APITest.class);
                }
                if (s_testManager.shouldRun("NavigatorTest")) {
                    core.run(NavigatorTest.class);
                }
                if (s_testManager.shouldRun("CMSRackTest")) {
                    core.run(CMSRackTest.class);
                }
                if (s_testManager.shouldRun("DHCPTest")) {
                    core.run(DHCPTest.class);
                }
                if (s_testManager.shouldRun("IAASTest")) {
                    core.run(IAASTest.class);
                }
                if (s_testManager.shouldRun("DiscoveryTest")) {
                    core.run(DiscoveryTest.class);
                }
                if (s_testManager.shouldRun("FQDNTest")) {
                    core.run(FQDNTest.class);
                }
                if (s_testManager.shouldRun("UnifiedDnsTest")) {
                	core.run(UnifiedDnsTest.class);
                }
				if (s_testManager.shouldRun("NetDbTest")) {
					core.run(NetDbTest.class);
				}
				if (s_testManager.shouldRun("IPMITest")) {
					core.run(IPMITest.class);
				}
				if (s_testManager.shouldRun("CMSSkuTest")) {
					core.run(CMSSkuTest.class);
				}
				if (s_testManager.shouldRun("CMSNodeServerTest")) {
					core.run(CMSNodeServerTest.class);
				}
            }

            if (listener.hasFailures()) {
                resultWriter.println("<b>Test Suite FAILED!</b>");
                s_testManager.addStatus("<br/><b>" + listener.getFailures() +
                    " Smoke Tests FAILED!</b>");
            } else {
                resultWriter.println("<b>Test Suite SUCCEEDED!</b>");
                s_testManager.addStatus("<br/><b>All Smoke Tests SUCCEEDED!</b>");
            }
            resultWriter.println("</pre></body></html>");
            LOG.INFO(this, "Test Suite done");
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure executing smoketest suite.");
        } finally {
            try {
                if (resultWriter != null) {
                    resultWriter.close();
                }
            } catch (Exception ioe) {
                //ignore
            }
            s_testManager.setRunning(false);
            s_testManager.setHasResults(true);
        }
    }

   /**
    *
    */
   public static class SmokeListener extends RunListener {

      PrintStream m_ps = null;
      long start = -1;
      int m_failures = 0;

      public SmokeListener(PrintStream ps) {
         m_ps = ps;
      }

      public int getFailures() {
        return m_failures;
      }

      public boolean hasFailures() {
        return m_failures > 0;
      }

      @Override
      public void testAssumptionFailure(Failure failure) {
        write("Assumption failure: "+failure.getMessage());
        m_failures++;
      }

      @Override
      public void testFailure(Failure failure) throws Exception {
         m_failures++;
         write(failure.getDescription());
         if (failure.getException() != null)
            write(failure.getException());
      }

      @Override
      public void testStarted(Description description) throws Exception {
         write("Test started: " + description.getDisplayName());
         start=System.currentTimeMillis();
      }

      @Override
      public void testFinished(Description description) throws Exception {
         long et=System.currentTimeMillis() - start;
         start=-1;

         write("Test finished " + et + "ms to execute: " + description.getDisplayName());
      }

      @Override
      public void testIgnored(Description description) throws Exception {
      }

      @Override
      public void testRunFinished(Result result) throws Exception {
         write("Tests: "+result.getRunCount());
         write("Failures: "+result.getFailureCount());
         write("Runtime: "+DurationFormatUtils.formatDurationHMS(result.getRunTime())+"\n");
      }

      @Override
      public void testRunStarted(Description description) throws Exception {
         // write("Test run started: " + description.getDisplayName());
      }

      void write(Object o) {
         if (o != null)
            write(o.toString());
         else
            write("null");
      }

      void write(String s) {
         m_ps.print(s+"\n");
      }

      void write(Throwable ex) {
         StringWriter sw=new StringWriter();
         PrintWriter pw=new PrintWriter(sw);
         ex.printStackTrace(pw);
         write(sw.toString());
      }
   }
}
