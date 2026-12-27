package unit.com.ebay.cloud.reparo.jobs;

import com.ebay.cloud.reparo.api.data.Entity;
import unit.com.ebay.cloud.reparo.config.PaasContextInit;
import com.ebay.cloud.reparo.jobs.tasks.NovaRegionInfoExtention;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import net.sf.json.JSONObject;
import org.junit.Before;
import org.junit.Ignore;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import static org.junit.Assert.*;

public class FixC3HypervisorContextTest {

    @Before
    public void init() throws Exception {
       // PaasContextInit.init();
    }

    @Test
    public void vmIsVClusterTest() throws Exception{
        List<String> vcludterTargetSet = new ArrayList<>();
        vcludterTargetSet.add("chx03c-2kuh.stratus.phx.ebay.com");
        String fqdn = "chx03c-2kuh.stratus.phx.ebay.com";
        assertTrue(vcludterTargetSet.contains(fqdn));
    }

    @Test
    @Ignore
    public void vmIsNotLinkedToLBTest(){
        String vmIp = "10.148.245.44";
        Entity vm = new Entity("","","");
        vm.set(StateConstants.IPADDRESS,vmIp);
        assertFalse(StateServer.getInstance().vpoolInfo(vm,StateServer.SOURCE.DEFAULT));
    }

    @Test
    public void readTaskStusTest() throws Exception {
        String uuid = "57b76573-8864-4c0d-89d2-ca7717140ab5";
        NovaRegionInfoExtention novaRegion = new NovaRegionInfoExtention("phx01");
        novaRegion.refreshToken();
        JSONObject result = novaRegion.getNovaShowResult(uuid,novaRegion.getToken());
        String vmTaskStatus = novaRegion.getNovaVMTaskStatusFromJSONObject(result);

        assertEquals("scheduling",vmTaskStatus);
    }

    @Test
    public void resetVMToError() throws Exception {
        String uuid = "d274e6a3-73fe-4cd6-81b0-5271d3b2e434";
        NovaRegionInfoExtention novaRegion = new NovaRegionInfoExtention("phx01");
        novaRegion.refreshToken();
        novaRegion.novaResetVMState(uuid,"error",novaRegion.getToken());
        JSONObject result = novaRegion.getNovaShowResult(uuid,novaRegion.getToken());
        String vmStatus = novaRegion.getNovaVMStatusFromJSONObject(result);

        assertEquals("ERROR",vmStatus);
    }

    @Test
    public void startDateTest(){
        Calendar calendar = Calendar.getInstance();
        calendar.add(Calendar.DAY_OF_MONTH, 0);
        calendar.set(Calendar.SECOND,0 );
        calendar.set(Calendar.MINUTE,0 );
        calendar.set(Calendar.HOUR_OF_DAY,0 );
        Date startDate = calendar.getTime();
        System.out.println(startDate.toString());
    }


}
