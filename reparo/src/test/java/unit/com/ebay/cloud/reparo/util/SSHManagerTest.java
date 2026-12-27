package unit.com.ebay.cloud.reparo.util;

import java.util.HashMap;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.junit.Before;
import org.junit.Test;

import com.ebay.cloud.reparo.util.SSHManager;
import com.ebay.cloud.reparo.workflow.tasks.ShellTask;
import com.ebay.cloud.reparo.workflow.tasks.TaskContext;
import com.ebay.cloud.reparo.workflow.tasks.TaskContextImpl;
import com.ebay.cloud.reparo.workflow.tasks.TaskExecutionResult;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.jcraft.jsch.JSchException;

import unit.com.ebay.cloud.reparo.config.PaasContextInit;

public class SSHManagerTest {

    @Before
    public void init() throws Exception {
        PaasContextInit.init();
    }


    @Test
    public void testErrorHandling() throws JSchException {
        SSHManager sshManager = new SSHManager("*****","*******","10.169.129.149");
        sshManager.raw_connect(60000);
        SSHManager.SSHResponse response = sshManager.sendCommand("/home/jiwyan/test.sh ;",60,true );
        System.out.println(response.getResponse());
        System.out.println(response.getExitStatus());

        String jsonResp = JacksonUtil.toJSon(response);
        System.out.println(jsonResp);


        String result = response.getResponse();
        result += StringUtils.isNotBlank(response.getErrorMessage())?"\n ERROR : "+response.getErrorMessage():"";
        System.out.println(result);


    }


    @Test
    public void testShellTask() throws Exception {
        ShellTask shellTask = new ShellTask();

        TaskContext taskContext = new TaskContextImpl();
        Map<String,Object> taskForm = new HashMap<>();
        taskForm.put("target","10.169.129.149");
        taskForm.put("script","sh /home/jiwyan/test.sh");
        taskForm.put("username","*****");
        taskForm.put("password","*******");
        taskForm.put("includeexitcode","true");

        ((TaskContextImpl) taskContext).setTaskFormProperties(taskForm);

        shellTask.validateInput(taskContext);
        TaskExecutionResult output = shellTask.process(null,null);
        System.out.println(output.getResult());


    }
}
