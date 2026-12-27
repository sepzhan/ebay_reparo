package unit.com.ebay.cloud.reparo.jobs;

import unit.com.ebay.cloud.reparo.config.PaasContextInit;
import com.ebay.cloud.reparo.workflow.tasks.entity.SaltEndpoint;
import com.ebay.cloud.reparo.salt.SaltLookupType;
import com.ebay.cloud.reparo.workflow.tasks.SaltTask;
import com.ebay.cloud.reparo.workflow.tasks.TaskContextImpl;
import com.ebay.cloud.reparo.workflow.tasks.TaskExecutionResult;
import com.ebay.cloud.reparo.workflow.tasks.TaskExecutionStatus;
import org.junit.Before;
import org.junit.Test;

import java.util.HashMap;

import static org.junit.Assert.*;

public class SaltTaskTest {
    @Before
    public void init() throws Exception {
        PaasContextInit.init();
        //StateServer stateServer = Mockito.spy(new StateServer());
        //StateServer.setInstance(stateServer);
    }

    @Test
    public void testConvertToSaltEndpointTest(){
        String endpoint = "run";
        SaltEndpoint saltEndpoint = SaltEndpoint.convertToEnum(endpoint);
        assertEquals(saltEndpoint,SaltEndpoint.run);
    }

    @Test
    public void testConvertLookupTypeTest(){
        String lookupType = "Raw";
        SaltLookupType saltEndpoint = SaltLookupType.convertToEnum(lookupType);
        assertEquals(saltEndpoint,SaltLookupType.raw);
    }

    @Test
    public void testValidateInputForRunAndLookupTypeRawWithEmptyBody() throws Exception {
        TaskContextImpl taskContext = new TaskContextImpl();

        HashMap<String,Object> formInput = new HashMap<>();
        formInput.put("lookuptype","raw");
        formInput.put("action","run");
        formInput.put("auth","testUser:1234556");
        formInput.put("body","");
        formInput.put("enrollerrormessage","false");
        formInput.put("cmsquery","testCmsQuery.test[@resourceId]");


        taskContext.setTaskFormProperties(formInput);

        SaltTask task = new SaltTask();
        Boolean validate = task.validateInput(taskContext);
        assertTrue(validate);
    }

    @Test
    public void testValidateInputForRunAndLookupTypeRawWithEmptyCmsQuery() throws Exception {
        TaskContextImpl taskContext = new TaskContextImpl();

        HashMap<String,Object> formInput = new HashMap<>();
        formInput.put("action","run");
        formInput.put("lookuptype","raw");
        formInput.put("auth","testUser:1234556");
        formInput.put("body","");
        formInput.put("enrollerrormessage","false");
        formInput.put("cmsquery","");


        taskContext.setTaskFormProperties(formInput);

        SaltTask task = new SaltTask();
        Boolean validate = task.validateInput(taskContext);
        assertFalse(validate);
    }

    @Test
    public void testValidateInputForRunAndLookupTypeRawWithBody() throws Exception {
        TaskContextImpl taskContext = new TaskContextImpl();

        HashMap<String,Object> formInput = new HashMap<>();
        formInput.put("action","run");
        formInput.put("lookuptype","raw");
        formInput.put("auth","testUser:1234556");
        formInput.put("body","[{\"test\":\"test_data\"}]");
        formInput.put("enrollerrormessage","false");
        formInput.put("cmsquery","testCmsQuery.test[@resourceId]");

        taskContext.setTaskFormProperties(formInput);

        SaltTask task = new SaltTask();
        Boolean validate = task.validateInput(taskContext);
        assertTrue(validate);
    }

    @Test
    public void testValidateInputForRunAndLookupTypeHostWithEmptyBody() throws Exception {
        TaskContextImpl taskContext = new TaskContextImpl();

        HashMap<String,Object> formInput = new HashMap<>();
        formInput.put("action","run");
        formInput.put("lookuptype","hosts");
        formInput.put("auth","testUser:1234556");
        formInput.put("body","");
        formInput.put("enrollerrormessage","false");
        formInput.put("hosts","minios-2M2820057K.stratus.lvs.ebay.com,minios-USE4220885.stratus.slc.ebay.com");

        taskContext.setTaskFormProperties(formInput);

        SaltTask task = new SaltTask();
        Boolean validate = task.validateInput(taskContext);
        assertTrue(validate);
    }

    @Test
    public void testValidateInputForRunAndLookupTypeHostWithBody() throws Exception {
        TaskContextImpl taskContext = new TaskContextImpl();

        HashMap<String,Object> formInput = new HashMap<>();
        formInput.put("action","run");
        formInput.put("lookuptype","hosts");
        formInput.put("auth","testUser:1234556");
        formInput.put("body","[{\"test\":\"test_data\"}]");
        formInput.put("enrollerrormessage","false");
        formInput.put("hosts","minios-2M2820057K.stratus.lvs.ebay.com,minios-USE4220885.stratus.slc.ebay.com");

        taskContext.setTaskFormProperties(formInput);

        SaltTask task = new SaltTask();
        Boolean validate = task.validateInput(taskContext);
        assertTrue(validate);
    }

    @Test
    public void testValidateInputForRunAndLookupTypeHostWithEmptyHost() throws Exception {
        TaskContextImpl taskContext = new TaskContextImpl();

        HashMap<String,Object> formInput = new HashMap<>();
        formInput.put("action","run");
        formInput.put("lookuptype","hosts");
        formInput.put("auth","testUser:1234556");
        formInput.put("body","[{\"test\":\"test_data\"}]");
        formInput.put("enrollerrormessage","false");
        formInput.put("hosts","");

        taskContext.setTaskFormProperties(formInput);

        SaltTask task = new SaltTask();
        Boolean validate = task.validateInput(taskContext);
        assertFalse(validate);
    }

    @Test
    public void testValidateInputForRunAndLookupTypeApplicationserviceWithBody() throws Exception {
        TaskContextImpl taskContext = new TaskContextImpl();

        HashMap<String,Object> formInput = new HashMap<>();
        formInput.put("action","run");
        formInput.put("lookuptype","applicationservice");
        formInput.put("auth","testUser:1234556");
        formInput.put("body","[{\"test\":\"test_data\"}]");
        formInput.put("enrollerrormessage","false");
        formInput.put("lookupattribute","fqdn");
        formInput.put("lookupid","123455");

        taskContext.setTaskFormProperties(formInput);

        SaltTask task = new SaltTask();
        Boolean validate = task.validateInput(taskContext);
        assertTrue(validate);
    }



    @Test
    public void testValidateInputForRunAndLookupTypeApplicationserviceWithMissingLookupParam() throws Exception {
        TaskContextImpl taskContext = new TaskContextImpl();

        HashMap<String,Object> formInput = new HashMap<>();
        formInput.put("action","run");
        formInput.put("lookuptype","applicationservice");
        formInput.put("auth","testUser:1234556");
        formInput.put("body","[{\"test\":\"test_data\"}]");
        formInput.put("enrollerrormessage","false");
        formInput.put("lookupattribute","");
        formInput.put("lookupid","");

        taskContext.setTaskFormProperties(formInput);

        SaltTask task = new SaltTask();
        Boolean validate = task.validateInput(taskContext);
        assertFalse(validate);
    }

    @Test
    public void testValidateInputForJobsAndJobIdIsDefined() throws Exception {
        TaskContextImpl taskContext = new TaskContextImpl();

        HashMap<String,Object> formInput = new HashMap<>();
        formInput.put("action","jobs");
        formInput.put("jobid","testJobId");
        formInput.put("auth","testUser:1234556");
        formInput.put("enrollerrormessage","false");

        taskContext.setTaskFormProperties(formInput);

        SaltTask task = new SaltTask();
        Boolean validate = task.validateInput(taskContext);
        assertTrue(validate);
    }

    @Test
    public void testValidateInputForJobsAndJobIdIsNotDefined() throws Exception {
        TaskContextImpl taskContext = new TaskContextImpl();

        HashMap<String,Object> formInput = new HashMap<>();
        formInput.put("action","jobs");
        formInput.put("jobid","");
        formInput.put("auth","testUser:1234556");
        formInput.put("enrollerrormessage","false");

        taskContext.setTaskFormProperties(formInput);

        SaltTask task = new SaltTask();
        Boolean validate = task.validateInput(taskContext);
        assertFalse(validate);
    }

    @Test
    public void testValidateInputForPingAndHostsDefined() throws Exception {
        TaskContextImpl taskContext = new TaskContextImpl();

        HashMap<String,Object> formInput = new HashMap<>();
        formInput.put("action","ping");
        formInput.put("auth","testUser:1234556");
        formInput.put("hosts","minios-2M2820057K.stratus.lvs.ebay.com,minios-USE4220885.stratus.slc.ebay.com");
        formInput.put("enrollerrormessage","false");

        taskContext.setTaskFormProperties(formInput);

        SaltTask task = new SaltTask();
        Boolean validate = task.validateInput(taskContext);
        assertTrue(validate);
    }

    @Test
    public void testValidateInputForPingAndHostsNotDefined() throws Exception {
        TaskContextImpl taskContext = new TaskContextImpl();

        HashMap<String,Object> formInput = new HashMap<>();
        formInput.put("action","ping");
        formInput.put("auth","testUser:1234556");
        formInput.put("hosts","");
        formInput.put("enrollerrormessage","false");

        taskContext.setTaskFormProperties(formInput);

        SaltTask task = new SaltTask();
        Boolean validate = task.validateInput(taskContext);
        assertFalse(validate);
    }

    @Test
    public void testValidateInputForPingAndHostsMalFormed() throws Exception {
        TaskContextImpl taskContext = new TaskContextImpl();

        HashMap<String,Object> formInput = new HashMap<>();
        formInput.put("action","ping");
        formInput.put("auth","testUser:1234556");
        formInput.put("hosts","thisisMalformed:url");
        formInput.put("enrollerrormessage","false");

        taskContext.setTaskFormProperties(formInput);

        SaltTask task = new SaltTask();
        Boolean validate = task.validateInput(taskContext);
        assertFalse(validate);
    }


    @Test
    public void testValidateInputForDeleteKeyAndHostsDefined() throws Exception {
        TaskContextImpl taskContext = new TaskContextImpl();

        HashMap<String,Object> formInput = new HashMap<>();
        formInput.put("action","delete_key");
        formInput.put("auth","testUser:1234556");
        formInput.put("hosts","minios-2M2820057K.stratus.lvs.ebay.com");
        formInput.put("enrollerrormessage","false");

        taskContext.setTaskFormProperties(formInput);

        SaltTask task = new SaltTask();
        Boolean validate = task.validateInput(taskContext);
        assertTrue(validate);
    }

    @Test
    public void testValidateInputForDeleteKeyAndHostsWithMultiDefined() throws Exception {
        TaskContextImpl taskContext = new TaskContextImpl();

        HashMap<String,Object> formInput = new HashMap<>();
        formInput.put("action","delete_key");
        formInput.put("auth","testUser:1234556");
        formInput.put("hosts","minios-2M2820057K.stratus.lvs.ebay.com,minios-2M2820057K.stratus.lvs.ebay.com,minios-USE4220885.stratus.slc.ebay.com");
        formInput.put("enrollerrormessage","false");

        taskContext.setTaskFormProperties(formInput);

        SaltTask task = new SaltTask();
        Boolean validate = task.validateInput(taskContext);
        assertFalse(validate);
    }

    @Test
    public void testValidateInputForDeleteKeyAndHostsNotDefined() throws Exception {
        TaskContextImpl taskContext = new TaskContextImpl();

        HashMap<String,Object> formInput = new HashMap<>();
        formInput.put("action","delete_key");
        formInput.put("auth","testUser:1234556");
        formInput.put("hosts","");
        formInput.put("enrollerrormessage","false");

        taskContext.setTaskFormProperties(formInput);

        SaltTask task = new SaltTask();
        Boolean validate = task.validateInput(taskContext);
        assertFalse(validate);
    }


    @Test
    public void testRunSaltWithLookupTypeHosts() throws Exception {
        TaskContextImpl taskContext = new TaskContextImpl();

        HashMap<String,Object> formInput = new HashMap<>();
        formInput.put("action","run");
        formInput.put("lookuptype","hosts");
        formInput.put("auth","test:123456");
        formInput.put("body","[{\"test\":\"test_data\"}]");
        formInput.put("enrollerrormessage","false");
        formInput.put("hosts","minios-2M2820057K.stratus.lvs.ebay.com,minios-USE4220885.stratus.slc.ebay.com");

        taskContext.setTaskFormProperties(formInput);

        SaltTask task = new SaltTask();
        Boolean validate = task.validateInput(taskContext);
        assertTrue(validate);

        TaskExecutionResult result = task.process(null,null);
        assertEquals(result.getStatus(),TaskExecutionStatus.COMPLETED);
    }

    @Test
    public void testRunSaltWithLookupTypeRaw() throws Exception{
        TaskContextImpl taskContext = new TaskContextImpl();

        HashMap<String,Object> formInput = new HashMap<>();
        formInput.put("action","run");
        formInput.put("lookuptype","raw");
        formInput.put("auth","X1JFUEFST19TQUxUOkVLPkg3ei9rakw");
        formInput.put("body","[{ \"client\": \"local_async\", \"fun\": \"cmd.run\", \"eauth\": \"auto\", \"kwarg\": { \"cmd\": \"md5sum /root/.bash_profile\", \"shell\": \"/bin/sh\" } }]");
        formInput.put("enrollerrormessage","false");
        formInput.put("cmsquery","ApplicationService[@_oid=\"58820ac3e4b0e1c2b58a2906\"].resourceClusters.computes{@resourceId,@label}");

        taskContext.setTaskFormProperties(formInput);

        SaltTask task = new SaltTask();
        Boolean validate = task.validateInput(taskContext);
        assertTrue(validate);

        TaskExecutionResult result = task.process(null,null);
        assertEquals(result.getStatus(),TaskExecutionStatus.COMPLETED);
    }

    @Test
    public void testCheckJobDetailWithJobId() throws Exception {
        TaskContextImpl taskContext = new TaskContextImpl();

        HashMap<String,Object> formInput = new HashMap<>();
        formInput.put("action","jobs");
        formInput.put("auth","X1JFUEFST19TQUxUOkVLPkg3ei9rakw");
        formInput.put("enrollerrormessage","false");
        formInput.put("jobid","268990");

        taskContext.setTaskFormProperties(formInput);

        SaltTask task = new SaltTask();
        Boolean validate = task.validateInput(taskContext);
        assertTrue(validate);

        TaskExecutionResult result = task.process(null,null);
        assertEquals(result.getStatus(),TaskExecutionStatus.COMPLETED);
    }


    @Test
    public void testCheckPingWithHosts() throws Exception {
        TaskContextImpl taskContext = new TaskContextImpl();

        HashMap<String,Object> formInput = new HashMap<>();
        formInput.put("action","ping");
        formInput.put("auth","X1JFUEFST19TQUxUOkVLPkg3ei9rakw=");
        formInput.put("enrollerrormessage","false");
        formInput.put("hosts","minios-2M2820057K.stratus.lvs.ebay.com,minios-USE4220885.stratus.slc.ebay.com");

        taskContext.setTaskFormProperties(formInput);

        SaltTask task = new SaltTask();
        Boolean validate = task.validateInput(taskContext);
        assertTrue(validate);

        TaskExecutionResult result = task.process(null,null);
        assertEquals(result.getStatus(),TaskExecutionStatus.COMPLETED);
    }

    @Test
    public void testDeleteKey() throws Exception{
        TaskContextImpl taskContext = new TaskContextImpl();

        HashMap<String,Object> formInput = new HashMap<>();
        formInput.put("action","delete_key");
        formInput.put("auth","testUser:1234556");
        formInput.put("hosts","minios-2M2820057K.stratus.lvs.ebay.com");
        formInput.put("enrollerrormessage","false");

        taskContext.setTaskFormProperties(formInput);

        SaltTask task = new SaltTask();
        Boolean validate = task.validateInput(taskContext);
        assertTrue(validate);

        TaskExecutionResult result = task.process(null,null);
        assertEquals(result.getStatus(),TaskExecutionStatus.COMPLETED);
    }
}
