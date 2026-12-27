package unit.com.ebay.cloud.reparo.jobs;

import com.ebay.cloud.reparo.jobs.burnin.BurninScriptExecutor;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import org.codehaus.jackson.node.ObjectNode;
import org.junit.Before;
import org.junit.Test;

import java.util.HashMap;

public class BurninTest {

    @Before
    public void init() throws Exception {
        // PaasContextInit.init();
    }


    @Test
    public void contractResponseTest(){
        String response = "Failure\\n\\n\\n***Disk error detected with following details:(no issue if empty)\\n\\n" +
                ">>>smart issue\\n" +
                "Jul 25 03:42:16 ubuntu smartd[4206]: Device: /dev/bus/0 [megaraid_disk_15] [SAT], failed to read SMART Attribute Data\\n" +
                "HW Issue detected>> 1 smart issue detected\\n\\n" +
                ">>>disk issue in kernal log\\n\\n\\n" +
                "***Memory error detected with following details:(no issue if empty)\\n\\n\\n" +
                "***All available drive info & health status details are show here\\n" +
                ">>>drive info & health" +
                "\\nEnclosure Device ID: 8" +
                "\\nSlot Number: 0" +
                "\\nMedia Error...n/dev/sde Serial: Z780A0D9FWWB SMART: OK Errors: 0" +
                "\\n/dev/sdf Serial: Z780A0D6FWWB SMART: OK Errors: 0" +
                "\\n/dev/sdg Serial: Z780A0D1FWWB SMART: OK Errors: 0" +
                "\\n/dev/sdh Serial: Z780A0BVFWWB SMART: OK Errors: 0" +
                "\\n/dev/sdi Serial: Z780A0BUFWWB SMART: OK Errors: 0" +
                "\\n/dev/sdj Serial: Z780A0AAFWWB SMART: OK Errors: 0" +
                "\\n/dev/sdk Serial: Z780A0A9FWWB SMART: OK Errors: 0" +
                "\\n/dev/sdl Serial: Z780A0D8FWWB SMART: OK Errors: 0" +
                "\\n/dev/sdm Serial: Z780A09PFWWB SMART: OK Errors: 0" +
                "\\n/dev/sdn Serial: Z780A0D0FWWB SMART: OK Errors: 0" +
                "\\n";

       String parsedResp =  BurninScriptExecutor.contractResp(response);

       System.out.println(parsedResp);

    }


    @Test
    public void testFixAssetContextContractBurninResult(){
        String result = "{\"exceptionDesc\":\"\\\"Failure\\\\n\\\\n\\\\n***Disk error detected with following details:(no issue if empty)\\\\n\\\\n>>>smart issue\\\\nJul 25 03:42:16 ubuntu smartd[4206]: Device: /dev/bus/0 [megaraid_disk_15] [SAT], failed to read SMART Attribute Data\\\\nHW Issue detected>> 1 smart issue detected\\\\n\\\\n>>>disk issue in kernal log\\\\n\\\\n\\\\n***Memory error detected with following details:(no issue if empty)\\\\n\\\\n\\\\n***All available drive info & health status details are show here\\\\n>>>drive info & health\\\\nEnclosure Device ID: 8\\\\nSlot Number: 0\\\\nMedia Error...n/dev/sde Serial: Z780A0D9FWWB SMART: OK Errors: 0\\\\n/dev/sdf Serial: Z780A0D6FWWB SMART: OK Errors: 0\\\\n/dev/sdg Serial: Z780A0D1FWWB SMART: OK Errors: 0\\\\n/dev/sdh Serial: Z780A0BVFWWB SMART: OK Errors: 0\\\\n/dev/sdi Serial: Z780A0BUFWWB SMART: OK Errors: 0\\\\n/dev/sdj Serial: Z780A0AAFWWB SMART: OK Errors: 0\\\\n/dev/sdk Serial: Z780A0A9FWWB SMART: OK Errors: 0\\\\n/dev/sdl Serial: Z780A0D8FWWB SMART: OK Errors: 0\\\\n/dev/sdm Serial: Z780A09PFWWB SMART: OK Errors: 0\\\\n/dev/sdn Serial: Z780A0D0FWWB SMART: OK Errors: 0\\\\n\\\"\",\"faultCode\":\"HARDWARE\",\"owner\":\"_REPARO_ADMIN\",\"errorCode\":\"99999\"}";
        HashMap<String,String> burninResult = JacksonUtil.readValue(result,HashMap.class);
        if(burninResult.containsKey("exceptionDesc")){
            result = burninResult.get("exceptionDesc");
            result = BurninScriptExecutor.contractResp(result);
        }
        System.out.println(result);
    }
}
