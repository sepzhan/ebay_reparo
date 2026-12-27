package com.ebay.cloud.reparo.test;

import org.apache.commons.lang3.StringUtils;
import org.junit.Test;
import com.ebay.cloud.reparo.ipmi.IPMITool;
import com.ebay.cloud.reparo.util.LOG;

public class IPMITest {
    private static final TestManager s_tm = TestManager.getInstance();

    @Test(timeout=20000)
    public void testIPMIControl() throws Exception {
        String command = "ilom_control -hw Dell -u cloudmgr -p Tr38lD -h 10.122.3.165 -a status";
        s_tm.addStatus("IPMITest: Local ipmi tool. Querying: "+command);
       try{
    	   String resp = IPMITool.exec(command, 15);
    	   if (StringUtils.isBlank(resp)) {
    		   s_tm.addStatus("Failed to get a response from local IPMITool");
    	   } else {
    		   s_tm.addStatus(resp);
        	   LOG.DEBUG(this, resp);
    	   }
       } catch(Exception e){
    	   LOG.DEBUG(this, "Failure in IPMI Test: "+e.getMessage());
    	   s_tm.addStatus("Failed with following exception: "+e.getMessage());
       }
        s_tm.addStatus(" &rarr; DONE");
    }
    
    @Test(timeout=20000)
    public void testIPMIUser() throws Exception {
        String command = "ilom_user -hw Dell -h 10.122.3.165  -u cloudmgr -p Tr38lD -a list";
        s_tm.addStatus("IPMITest: Local ipmi tool. Querying: "+command);
       try{
    	   String resp = IPMITool.exec(command, 15);
    	   if (StringUtils.isBlank(resp)) {
    		   s_tm.addStatus("Failed to get a response from local IPMITool");
    	   } else {
    		   s_tm.addStatus(resp);
        	   LOG.DEBUG(this, resp);
    	   }
       } catch(Exception e){
    	   LOG.DEBUG(this, "Failure in IPMI Test: "+e.getMessage());
    	   s_tm.addStatus("Failed with following exception: "+e.getMessage());
       }
        s_tm.addStatus(" &rarr; DONE");
    }
}