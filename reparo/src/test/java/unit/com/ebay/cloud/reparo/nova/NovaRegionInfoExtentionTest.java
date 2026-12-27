package unit.com.ebay.cloud.reparo.nova;

import unit.com.ebay.cloud.reparo.config.PaasContextInit;
import com.ebay.cloud.reparo.jobs.tasks.NovaRegionInfoExtention;
import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;
import org.junit.Before;
import org.junit.Ignore;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class NovaRegionInfoExtentionTest {

    @Before
    public void init() throws Exception {
        PaasContextInit.init();
    }



    @Test
    public void getNovaVMTaskStatusFromJSONObjectWhenTaskStatusIsDeletingTest() throws Exception {
        String jsonString = "{\"server\":{\"status\":\"ACTIVE\", \"OS-EXT-STS:task_state\":\"deleting\"}}";
        JSONObject json = JSONObject.fromObject(jsonString);
        NovaRegionInfoExtention novaRegion = new NovaRegionInfoExtention("lvs02");
        novaRegion.setKeystoneURL("https://os-identity.vip.ebayc3.com/v2.0");
        String taskStatus = novaRegion.getNovaVMTaskStatusFromJSONObject(json);
        assertTrue(StringUtils.equalsIgnoreCase(taskStatus,"deleting"));
    }

    @Test
    @Ignore
    public void novaForceDeleteOperationFailsIfUUIDisEmpty() throws Exception {
        NovaRegionInfoExtention novaRegion = new NovaRegionInfoExtention("lvs02");
        novaRegion.refreshToken();
        String result = novaRegion.novaForceDeleteVM(null,novaRegion.getToken());
        assertTrue(result.startsWith("error"));
    }

    @Test
    @Ignore
    public void novaForceDeleteOperationFailsIfUUIDCannotBeFound() throws Exception {
        NovaRegionInfoExtention novaRegion = new NovaRegionInfoExtention("lvs02");
        novaRegion.refreshToken();
        String result = novaRegion.novaForceDeleteVM("unknown-vm-uuid",novaRegion.getToken());
        assertTrue(result.startsWith("error"));
    }

    @Test
    @Ignore
    public void novaResetErrorFailedIfUUIDisEmpty() throws Exception{
        NovaRegionInfoExtention novaRegion = new NovaRegionInfoExtention("lvs02");
        novaRegion.refreshToken();
        String result = novaRegion.novaResetVMState(null,"error",novaRegion.getToken());
        assertTrue(result.startsWith("error"));
    }

    @Test
    public void getNovaVMTaskStatusNullTest() throws Exception {
        String uuid = "b81c5e57-79f8-4641-8b44-47bace44409c";
        NovaRegionInfoExtention novaRegion = new NovaRegionInfoExtention("lvs02");
        novaRegion.refreshToken();
        JSONObject result = novaRegion.getNovaShowResult(uuid,novaRegion.getToken());
        String taskStatus = novaRegion.getNovaVMTaskStatusFromJSONObject(result);
        assertTrue(StringUtils.isBlank(taskStatus));
    }

    @Test
    @Ignore
    public void novaResetErrorFailedIfUUIDCannotBeFound() throws Exception{
        String uuid = "f6b823b3-8f16-4127-a0da-de4c7f1aee0f";
        NovaRegionInfoExtention novaRegion = new NovaRegionInfoExtention("lvs01");
        novaRegion.refreshToken();
        String resetresult = novaRegion.novaResetVMState(uuid,"error",novaRegion.getToken());
        System.out.println(resetresult);
        assertTrue(StringUtils.isBlank(resetresult));
        String deleteResult = novaRegion.novaForceDeleteVM(uuid,novaRegion.getToken());
        assertTrue(StringUtils.isBlank(deleteResult));
        //JSONObject showResult = novaRegion.getNovaShowResult(uuid,novaRegion.getToken());
        //String vmStatus = novaRegion.getNovaVMStatusFromJSONObject(showResult);

        //assertEquals("error",vmStatus);
    }

    @Test
    @Ignore
    public void novaResetErrorSucceedIfUUIDExistAndVMIsOnDeleting() throws Exception{
        NovaRegionInfoExtention novaRegion = new NovaRegionInfoExtention("lvs02");
        novaRegion.refreshToken();
        String result = novaRegion.novaResetVMState("unkown-vm-uuid","",novaRegion.getToken());
        assertTrue(result.startsWith("error"));
    }


    @Test
    @Ignore
    public void getDeletingVMTest() throws Exception {
        String uuid = "bb783fcd-ed07-410d-bf21-a677db9a4a0d";
        NovaRegionInfoExtention novaRegion = new NovaRegionInfoExtention("lvs01");
        novaRegion.refreshToken();
        JSONObject result = novaRegion.getNovaShowResult(uuid,novaRegion.getToken());
        String vmTaskStatus = novaRegion.getNovaVMTaskStatusFromJSONObject(result);

        assertEquals("deleting",vmTaskStatus);
    }


    @Test
    public void novaOperationParseResultTest(){

        ArrayList<String> resultArray = new ArrayList<String>();

        resultArray.add("b81c5e57-79f8-4641-8b44-47bace44409c"+": succeed : VM b81c5e57-79f8-4641-8b44-47bace44409c have been force deleted");
        resultArray.add("b81c5e57-79f8-4641-8b44-47bace44409c : error : "+" error :");
        resultArray.add("b81c5e57-79f8-4641-8b44-47bace44409c"+": error : error : VM b81c5e57-79f8-4641-8b44-47bace44409c failed to reset status");
        resultArray.add("b81c5e57-79f8-4641-8b44-47bace44409c"+": ignore : VM b81c5e57-79f8-4641-8b44-47bace44409c is not in deleting status");
        resultArray.add("b81c5e57-79f8-4641-8b44-47bace44409c"+": ignore : VM b81c5e57-79f8-4641-8b44-47bace44409c cannot be force deleted, as it can still pingable");



        List<String> forceDeletedVMs = new ArrayList<>();
        List<String> ignoredVMs = new ArrayList<>();
        List<String> unDeletedVMs = new ArrayList<>();

        for(String operationResult : resultArray){
            String[] resultData = operationResult.split(":");
            String uuid = resultData[0].trim();
            String status = resultData[1].trim();
            switch (status) {
                case "succeed":
                    forceDeletedVMs.add(uuid);
                    break;
                case "ignore":
                    ignoredVMs.add(uuid);
                    break;
                case "error":
                    unDeletedVMs.add(uuid);
                    break;
            }
        }

        assertEquals(1,forceDeletedVMs.size());
        assertEquals(2,ignoredVMs.size());
        assertEquals(2,unDeletedVMs.size());
    }
}
