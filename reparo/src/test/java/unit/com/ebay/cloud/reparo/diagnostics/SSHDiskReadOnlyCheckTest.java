package unit.com.ebay.cloud.reparo.diagnostics;

import java.util.Map;

import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import com.ebay.cloud.reparo.diagnostics.HypervisorAvailabilityUtil;
import com.ebay.cloud.reparo.diagnostics.diskreadonly.SSHReadOnlyChecker;

import unit.com.ebay.cloud.reparo.config.PaasContextInit;

/***
 * The test is env dependent thus no critical assertion is used.
 * 
 * @author xiwhuang
 *
 */
public class SSHDiskReadOnlyCheckTest {
    @Before
    public void init() throws Exception {
        PaasContextInit.init();
    }

	String[] ips = {
			"slc5b02c-8sdm.stratus.slc.ebay.com",
			"slc5b03c-3khx.stratus.slc.ebay.com",
			"phx8b03c-2nna.stratus.phx.ebay.com",
			"chd1b02c-1obi.stratus.phx.ebay.com",
			"slc5b03c-3uht.stratus.slc.ebay.com",
			"slc5b03c-7amn.stratus.slc.ebay.com",
			"127.0.0.1"

	};
	
    @Test
    public void testSSH() throws Exception {
    	SSHReadOnlyChecker checker = new SSHReadOnlyChecker();

    	for(String ip:ips){
    		Map<String, Boolean> result = checker.isDiskWritable(ip);
    		Assert.assertTrue(result != null);
        	Assert.assertTrue(result.size() == 1);
        	Boolean b = result.get("/");
        	System.out.printf("%s fs writable?: %s\n",ip, b== null? "unknown": b);
    	}
    }
    
    @Test
    public void testHVDownUtil() throws Exception{
    	
    	for(String ip:ips){
    		boolean b = HypervisorAvailabilityUtil.isHypervisorDown(ip,ip);
        	System.out.printf("%s down?: %s\n",ip, b);
    	}
    }
}
