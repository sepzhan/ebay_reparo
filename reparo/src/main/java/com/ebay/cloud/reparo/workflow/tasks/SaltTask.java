package com.ebay.cloud.reparo.workflow.tasks;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.engine.RestTemplateService;
import com.ebay.cloud.reparo.workflow.tasks.entity.SaltEndpoint;
import com.ebay.cloud.reparo.salt.SaltLookupType;
import com.ebay.cloud.reparo.workflow.util.EncryptionUtil;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.commons.lang.StringUtils;
import org.apache.commons.net.util.Base64;
import org.springframework.http.*;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;

import java.io.UnsupportedEncodingException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.*;

@TaskDescription( description = "Perform on API call to execute the Salt module though Salt Endpoint." +
        "It allows to call functionality available at Salt such as : run, jobs, ping, delete_key.",
        mockable = true,
        outputExample = "Example can be found via this <a href=\"https://wiki.vip.corp.ebay.com/display/~korekhov/Using+salt+API+for+RemoteExec+tasks+on+miniOS\">link</a>")
public class SaltTask extends BaseTask {

    public static final int REQUEST_TIMEOUT = PaasContext.getIntProperty("workflow.rest.task.query.timeout", 60);

    public static final int CONNECT_TIMEOUT = PaasContext.getIntProperty("networkutil.connect.timeout", 5000);

    @TaskInput(required = true,
            alias = "action",
            description = "The operation to perform: run, jobs, ping",
            defaultValue = "run")
    private String action;

    @TaskInput(alias = "jobid",
                description = "Id of job to check, required if endpoint is set to jobs")
    private String jobId;
    @TaskInput(alias = "hosts",
                description = "list of host separate by comma, required of endpoint is set to ping or lookup_type is set to hosts")
    private String hosts;

    @TaskInput(alias = "lookuptype",
               description = "lookup type for execution, possible values are : raw, applicationservice, " +
                                "environment, " +
                                "vcluster, " +
                                "compute, " +
                                "hosts. required if endpoint is set to run",
               defaultValue = "raw")
    private String lookupType;

    @TaskInput(alias = "lookupattribute",
               description = "The lookup_att to put into the request, This specifies the attribute the convenience queries will use to match the lookup_id." +
                       "Required for all types except raw")
    private String lookupAttribute;

    @TaskInput(alias = "lookupid",
                description = "The lookup_id to put into the request, This specifies the lookup value the convenience queries will use in conjunction with lookup_value.")
    private String lookupId;


    @TaskInput(alias = "cmsquery",
            description = "cms query, required if lookup_type is set to raw")
    private String cmsQuery;

    @TaskInput(alias = "body")
    private String body;

    @TaskInput(required = true,
            alias = "auth",
            description = "Base64 encrypted password of user, DO NOT enter the plain password here. Use this link to encrypt the password: https://reparo.stratus.ebay.com/reparo/workflow/tasks#encrypt")
    private String auth;

    @TaskInput(required = false, description = "Enroll the error message from exception occurred during the execution")
    private boolean enrollErrorMessage = false;

    private String plainAuth;

    private SaltEndpoint endpointEnum;

    private SaltLookupType lookupTypeEnum;

    private String saltUri;

    private int timeout = REQUEST_TIMEOUT;


    @Override
    public TaskExecutionResult process(TaskContext workerTaskContext, TaskOutput workerTaskOutput) throws Exception {
        TaskExecutionResult taskExecutionResult;
        switch (endpointEnum){
            case run:
                taskExecutionResult = processRun(workerTaskContext,workerTaskOutput);
                break;
            case jobs:
                taskExecutionResult = processJobs(workerTaskContext,workerTaskOutput);
                break;
            case ping:
                taskExecutionResult = processPing(workerTaskContext,workerTaskOutput);
                break;
            default:
                taskExecutionResult = new TaskExecutionResult(TaskExecutionStatus.FAILED,"Unknown endpoint");
                break;
        }
        return taskExecutionResult;
    }

    @Override
    public boolean validateInput(TaskContext taskContext) throws Exception {
        boolean validated = true;

        saltUri = PaasContext.getProperty("salt.endpoint","https://saltapi.vip.ebay.com");

        action = taskContext.getTaskStringFormProperty("action");
        jobId = taskContext.getTaskStringFormProperty("jobid");
        hosts = taskContext.getTaskStringFormProperty("hosts");
        lookupType = taskContext.getTaskStringFormProperty("lookuptype");
        lookupAttribute = taskContext.getTaskStringFormProperty("lookupattribute");
        lookupId = taskContext.getTaskStringFormProperty("lookupid");
        cmsQuery = taskContext.getTaskStringFormProperty("cmsquery");
        body = taskContext.getTaskStringFormProperty("body");
        auth = taskContext.getTaskStringFormProperty("auth");
        String enrollErrorMessageStr = taskContext.getTaskStringFormProperty("enrollerrormessage");
        enrollErrorMessage = Boolean.parseBoolean(enrollErrorMessageStr);

        if(StringUtils.isBlank(auth)){
            ((TaskContextImpl)taskContext).setErrorMessage("auth is necessary.");
            return false;
        }
        try{
            plainAuth = auth.startsWith("b1-")?EncryptionUtil.strDecrypt(auth):auth;
        }catch(Exception e){
            ((TaskContextImpl)taskContext).setErrorMessage("auth cannot be decrypted, "+e.getMessage());
            return false;
        }

        endpointEnum = SaltEndpoint.convertToEnum(this.action);
        if(endpointEnum==null){
            ((TaskContextImpl)taskContext).setErrorMessage("Unsupported action : "+action);
            return false;
        }

        switch (endpointEnum){
            case run:
                validated = validateRunInput(taskContext);
                break;
            case jobs:
                validated = validateJobsInput(taskContext);
                break;
            case ping:
                validated = validatePingInput(taskContext);
                break;
        }

        return validated;
    }

    private boolean validateRunInput(TaskContext taskContext) {

        boolean validated = true;
        if (StringUtils.isBlank(lookupType)) {
            lookupType = "raw";
        }
        lookupTypeEnum = SaltLookupType.convertToEnum(lookupType);

        if(lookupTypeEnum==null){
            ((TaskContextImpl)taskContext).setErrorMessage("unknown look up type : "+lookupType);
            return false;
        }
        switch (lookupTypeEnum) {
            case raw:
                if(StringUtils.isBlank(cmsQuery)){
                    ((TaskContextImpl)taskContext).setErrorMessage("Cms query is required if lookup type is raw");
                    return false;
                }
                break;
            case hosts:
                validated = validatePingInput(taskContext);
                break;
            case compute:
            case vcluster:
            case environment:
            case applicationservice:
                if(StringUtils.isBlank(lookupAttribute)||
                   StringUtils.isBlank(lookupId)){
                    ((TaskContextImpl)taskContext).setErrorMessage("lookup_* parameters are required when lookup_type is set to "+lookupType);
                    validated=false;
                }
                break;
        }

        return validated;
    }

    private boolean validateJobsInput(TaskContext taskContext){

        if(StringUtils.isBlank(this.jobId)){
            ((TaskContextImpl)taskContext).setErrorMessage("The jobid is missing.");
            return false;
        }else{
            return true;
        }
    }

    private boolean validatePingInput(TaskContext taskContext){
        if(StringUtils.isBlank(this.hosts)){
            ((TaskContextImpl)taskContext).setErrorMessage("Host is required for ping or when lookup type is hosts.");
            return false;
        }
        String[] hostList = this.hosts.split(",");

        String invalidFqdn = "";
        for(int i = 0 ; i<hostList.length ; i++){
            String fqdn = hostList[i];
            if(!Validator.isFQDN(fqdn)){
                invalidFqdn += fqdn+",";
            }
        }
        if(StringUtils.isNotBlank(invalidFqdn)){
            ((TaskContextImpl)taskContext).setErrorMessage("Following fqdns are not in a correct format : "+invalidFqdn);
            return false;
        }else{
            return true;
        }
    }


    private TaskExecutionResult processRun(TaskContext workerTaskContext, TaskOutput workerTaskOutput){
        String output;
        TaskExecutionStatus taskExecutionStatus;
        try{
            String urlBuilder = this.saltUri+"/"+this.endpointEnum.toString()+"?lookup_type="+this.lookupTypeEnum.toString();

            switch (lookupTypeEnum){
                case raw:
                    urlBuilder += "&query={cmsQuery}";
                    return performSaltCall(urlBuilder);
                case hosts:
                    urlBuilder += "&hosts="+this.hosts;
                    break;
                default:
                    urlBuilder += "&lookup_attr="+lookupAttribute+"&lookup_id="+lookupId;
                    break;
            }
            return performSaltCall(urlBuilder);
        }catch(Exception ex){
            output = "Exception occured during the process, error "+ex.getMessage();
            taskExecutionStatus = TaskExecutionStatus.FAILED;
        }
        return new TaskExecutionResult(taskExecutionStatus,output);
    }

    private TaskExecutionResult processJobs(TaskContext workerTaskContext, TaskOutput workerTaskOutput){
        String output;
        TaskExecutionStatus taskExecutionStatus;
        try{
            String urlBuilder = this.saltUri+"/"+this.endpointEnum.toString()+"/"+this.jobId;
            return performSaltCall(urlBuilder);
        }catch(Exception ex){
            output = "Exception occured during the process, error "+ex.getMessage();
            taskExecutionStatus = TaskExecutionStatus.FAILED;
        }
        return new TaskExecutionResult(taskExecutionStatus,output);
    }

    private TaskExecutionResult processPing(TaskContext workerTaskContext, TaskOutput workerTaskOutput){
        String output;
        TaskExecutionStatus taskExecutionStatus;
        try{
            String urlBuilder = this.saltUri+"/"+this.endpointEnum.toString()+"?hosts="+this.hosts;
            return performSaltCall(urlBuilder);
        }catch(Exception ex){
            output = "Exception occured during the process, error "+ex.getMessage();
            taskExecutionStatus = TaskExecutionStatus.FAILED;
        }
        return new TaskExecutionResult(taskExecutionStatus,output);
    }

    private TaskExecutionResult performSaltCall(final String url) throws UnsupportedEncodingException {
        String output="";
        TaskExecutionStatus taskExecutionStatus=TaskExecutionStatus.UNKNOWN;
        String authHeader = plainAuth;
        if(plainAuth.contains(":")){
            byte[] encodedAuth = Base64.encodeBase64(plainAuth.getBytes("UTF-8"));
            authHeader = new String( encodedAuth );
        }
        authHeader = "Basic " + authHeader;

        final HttpHeaders httpHeaders = new HttpHeaders();
        httpHeaders.add("Content-Type","application/json");
        httpHeaders.add("Authorization",authHeader);

        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);

        Future<ResponseEntity<String>> future = executor.submit(new Callable<ResponseEntity<String>>() {
            HttpEntity<String> entity = new HttpEntity<>(body,httpHeaders);
            public ResponseEntity<String> call() throws Exception {
                RestTemplateService restTemplateService = new RestTemplateService();
                if(lookupTypeEnum==SaltLookupType.raw){
                    return restTemplateService.exchange(url,HttpMethod.POST,entity,String.class,cmsQuery);
                }
                return restTemplateService.exchange(url,HttpMethod.POST,entity,String.class);
            }
        });
        ResponseEntity<String> resp = null;
        try {
            resp = future.get(timeout * 1000 + CONNECT_TIMEOUT + 2000, TimeUnit.MILLISECONDS);
            Map<String, Object> respMap = new HashMap<>();
            respMap.put("headers", resp.getHeaders());
            respMap.put("statusCode", resp.getStatusCode());
            String body = resp.getBody();
            JsonNode bodyJson = JacksonUtil.readValue(body, JsonNode.class);
            if (bodyJson != null) {
                respMap.put("body", bodyJson);
            } else {
                respMap.put("body", body);
            }
            output = JacksonUtil.toJSon(respMap);
            taskExecutionStatus = TaskExecutionStatus.COMPLETED;
        } catch (ExecutionException e) {
            Exception ex = (Exception) e.getCause();
            if (ex == null) {
                output = getErrorMessage("http request failure", e);
            } else if (ex instanceof RestClientException) {
                // if get business error when calling api
                if (ex instanceof ResourceAccessException) {
                    output = getErrorMessage("Unable to reach the requested address.", ex);
                } else if (ex instanceof HttpStatusCodeException) {
                    // Exception thrown when an HTTP 4xx or 5xx is received.
                    HttpStatusCodeException hsce = (HttpStatusCodeException) ex;
                    Map<String, Object> respMap = new HashMap<>();
                    respMap.put("headers", hsce.getResponseHeaders());
                    respMap.put("statusCode", hsce.getStatusCode());
                    String body = hsce.getResponseBodyAsString();
                    JsonNode bodyJson = JacksonUtil.readValue(body, JsonNode.class);
                    if (bodyJson != null) {
                        respMap.put("body", bodyJson);
                    } else {
                        respMap.put("body", body);
                    }
                    output = JacksonUtil.toJSon(respMap);
                    taskExecutionStatus = TaskExecutionStatus.COMPLETED;
                } else {
                    output = getErrorMessage("http request failure", ex);
                    taskExecutionStatus = TaskExecutionStatus.COMPLETED;
                }
            } else if (ex instanceof TimeoutException) {
                output = getErrorMessage("http request timeout.", ex);
                taskExecutionStatus = TaskExecutionStatus.COMPLETED;
            } else if (ex instanceof Exception) {
                output = menageException(ex);
                taskExecutionStatus = TaskExecutionStatus.FAILED;
            } else {
                output = getErrorMessage("http request failure", ex);
                taskExecutionStatus = TaskExecutionStatus.FAILED;
            }
        } catch (InterruptedException e) {
            output = getErrorMessage("Execution has been interrupted while waiting", e);
            taskExecutionStatus = TaskExecutionStatus.CANCELLED;
        } catch (CancellationException e) {
            output = getErrorMessage("Execution has been cancelled", e);
            taskExecutionStatus = TaskExecutionStatus.CANCELLED;
        } catch (Exception e) {
            LOG.ERROR(this, "exception " + e);
            if (e instanceof TimeoutException) {
                output = getErrorMessage("http request timeout.", e);
                taskExecutionStatus = TaskExecutionStatus.FAILED;
            } else {
                output = menageException(e);
                taskExecutionStatus = TaskExecutionStatus.FAILED;
            }
            if (resp != null) {
                output += ". Response: " + resp.toString();
                taskExecutionStatus = TaskExecutionStatus.FAILED;
            }
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
            return new TaskExecutionResult(taskExecutionStatus,output);
        }
    }

    private String getErrorMessage(String message, Throwable e) {
        if (enrollErrorMessage) {
            Map<String, Object> respMap = new HashMap<>();
            respMap.put("message", message);
            respMap.put("exceptionMessage", e.getMessage());
            return JacksonUtil.toJSon(respMap);
        } else {
            return message;
        }
    }

    private String menageException(Exception e) {
        String output;
        if (org.apache.commons.lang3.StringUtils.isNotBlank(e.getMessage())) {
            String errorMsg = e.getMessage().toLowerCase();
            if (errorMsg.contains("connection refused")) {
                output = getErrorMessage("http request Connection refused", e);
            } else if (errorMsg.contains("timeout")) {
                output = getErrorMessage("http request timeout", e);
            } else {
                output = getErrorMessage("http request failure", e);
            }
        } else {
            output = getErrorMessage("http request failure", e);
        }
        return output;
    }

}
