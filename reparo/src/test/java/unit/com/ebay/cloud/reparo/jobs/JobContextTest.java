package unit.com.ebay.cloud.reparo.jobs;

import com.ebay.cloud.reparo.workflow.WorkflowEngineTask;
import com.ebay.cloud.reparo.workflow.tasks.TaskContextImpl;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import net.sf.json.JSONObject;
import org.junit.Test;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

public class JobContextTest {

    @Test
    public void addReenterTaskListTest(){
        HashMap<String,Map<String,WorkflowEngineTask>> list =  new HashMap<String,Map<String,WorkflowEngineTask>>();
        list.put("test",new HashMap<String, WorkflowEngineTask>());
        TaskContextImpl testTask =  new TaskContextImpl();
        testTask.setId("test");
        testTask.setTaskDefinitionKey("test123");
        testTask.setTaskFormProperties(new HashMap<String, Object>());
        testTask.getTaskFormProperties().put("testFormProperty","testFormValue");
        list.get("test").put("1",testTask);

        Map<String,Object> jsonResulMap = new HashMap<String,Object>();
        jsonResulMap.put("taskGroup",new HashMap<String,Map<String,WorkflowEngineTask>>());
        JSONObject jsonResultObject = JSONObject.fromObject(jsonResulMap);

        jsonResultObject.remove("taskGroup");
        jsonResultObject.put("taskGroup",list);

        System.out.println(jsonResultObject.toString());


        list = JacksonUtil.readValue(jsonResultObject.get("taskGroup").toString(),HashMap.class);


        JSONObject obj =  jsonResultObject.getJSONObject("taskGroup");

        list =  new HashMap<String,Map<String,WorkflowEngineTask>>();

        Iterator<String> keys = obj.keys();
        while (keys.hasNext()){
            String key = keys.next();
            JSONObject subObj = obj.getJSONObject(key);
            Iterator<String> subKeys = subObj.keys();
            list.put(key,new HashMap<String, WorkflowEngineTask>());
            while(subKeys.hasNext()){
                String subKey = subKeys.next();
                JSONObject task = subObj.getJSONObject(subKey);
                WorkflowEngineTask taskObj = JacksonUtil.readValue(task.toString(),TaskContextImpl.class);
                list.get(key).put(subKey,taskObj);
            }
        }
        System.out.println(list.get("test").get("1").getTaskDefinitionKey());
    }


}
