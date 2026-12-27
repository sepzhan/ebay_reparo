package unit.com.ebay.cloud.reparo.util;


import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import net.sf.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.*;

public class TaskUtilsTest {

    @Test
    public void readJsonPathAsJsonPathTest(){
        String jsonPath = "$.test[0].test1";
        JSONObject jsonPathObj =  JacksonUtil.readValue(jsonPath,JSONObject.class);
        assertNull(jsonPathObj);
    }

    @Test
    public void readJsonPathObjAsJsonPathObj(){
        String jsonPath = "{  " +
                "   \"key1\":\"$.test[0].test1\"," +
                "   \"key2\":\"$.test[3].test3\"," +
                "   \"key3\":\"$.test[*].test2\"" +
                "}";
        JSONObject jsonPathObj =  JacksonUtil.readValue(jsonPath,JSONObject.class);
        assertNotNull(jsonPathObj);
        assertEquals("key1",jsonPathObj.keySet().toArray()[0]);
        assertEquals("key2",jsonPathObj.keySet().toArray()[1]);
        assertEquals("key3",jsonPathObj.keySet().toArray()[2]);
    }
}
