package com.ebay.cloud.reparo.jobs.cronjobs;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.data.MongoAssetOperationCandidateDao;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.scheduler.*;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.engine.RestTemplateService;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.JsonNode;
import net.sf.json.JSONArray;
import net.sf.json.JSONObject;
// import org.apache.commons.codec.binary.Base64;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.util.CollectionUtils;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;

import java.util.*;

public class PowerReadingShark extends CronJob implements SchedulerJob {
    private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
    public static final String OWNER = "PowerReadingShark";
    // private String authuser = PaasContext.getProperty("jobs.reschedule.username");
    // private String authpass = PaasContext.getProperty("jobs.reschedule.password");


    @Override
    public void execute(ExecutionContext ctx) throws JobException {
        PaasResponse r = new EntityResponse(JobsCronManager.JOB_POWERREADINGSHARK, JobsCronManager.JOB_POWERREADINGSHARK, null, null, null);
        r.setUser(OWNER);
        CronContext cronContext=null;
        try {
            if (!JobUtil.acquireLockForCronJob(r, JobsCronManager.JOB_POWERREADINGSHARK)){
                return;
            }
            cronContext = new CronContext(ctx, s_scheduler);
            if (!isValid(ctx, cronContext, JobsCronManager.JOB_POWERREADINGSHARK)) {
                LOG.WARN(this, "Power Reading Shark NOT PERFORMING tasks, Reparo is not healthy or a site outage is in effect.");
                return;
            }
        } catch (final Exception e) {
            throw new JobException("Failure initializing CronContext", e);
        }

        final JSONObject jsonResult = cronContext.getJsonResult();

        final long curTime = (new Date()).getTime() / 1000;
        jsonResult.put(JobConstants.START_TIME, curTime);

        try {
            if (!PaasContext.isSiteOutage()) {
                triggerPowerReadingJobs();

            } else {
                LOG.INFO(PowerUsageSharkJob.class, "Site outage in effect, JOB_POWERREADINGSHARK will not trigger power off in this run.");
            }

        } catch (Exception ex) {
            LOG.ERROR(this, ex, "JOB_POWERREADINGSHARK failed with the exception: " + ex.getMessage());
        }
    }


    private void triggerPowerReadingJobs(){

        // get asset list from mongodb
        List<String> assetList = MongoAssetOperationCandidateDao.getInstance().getPowerReadingSharkCandidates();
        if(CollectionUtils.isEmpty(assetList)){
            return;
        }

        // splite to groups
        int maxAssetPerGroup = PaasContext.getIntProperty("job.PowerReadingShark.maxAssetPerGroup",1600);
        int assetGroupCount = assetList.size()/maxAssetPerGroup+1;

        Map<Integer,List<String>> assetGroup = new HashMap<>();

        for(int i=0;i<assetList.size();i++){
            int index = i%assetGroupCount;
            if(!assetGroup.containsKey(index)){
                assetGroup.put(index,new ArrayList<String>());
            }
            assetGroup.get(index).add(assetList.get(i));
        }

        for(Integer index : assetGroup.keySet()){
            triggerPowerReadingJob(assetGroup.get(index));
        }
    }

    private void triggerPowerReadingJob(List<String> assets){
        //build job trigger url
        String reparoUrl = PaasContext.getProperty("reparo.uri") + "/reparo/v2/utilization/power?output=json";
        JSONArray jsonInput = new JSONArray();
        jsonInput.addAll(assets);

        HttpHeaders header = new HttpHeaders();
        // String authkey = new String(Base64.encodeBase64((authuser + ":" + authpass).getBytes()));
        // authkey = "Basic "+authkey;
        String tfToken = DefaultPerfromRequest.getTrustFabricToken();
        if (tfToken == null || tfToken.trim().isEmpty()) {
            throw new IllegalStateException("TrustFabric token is unavailable");
        }
        header.add("Content-Type","application/json");
        // header.add("Authorization",authkey);
        header.add("X-EBAY-TF-AUTHORIZATION", "Bearer " + tfToken);

        HttpEntity<String> entity = new HttpEntity<String>(jsonInput.toString(),header);

        RestTemplateService restTemplate = new RestTemplateService();
        try{
            restTemplate.exchange(reparoUrl,HttpMethod.POST,entity,String.class);
        }catch(RestClientException ex){
            // if get business error when calling api
            if (ex instanceof ResourceAccessException) {
                LOG.ERROR(this,"Unable to reach the requested address."+ ex.getMessage());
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
                LOG.ERROR(this,JacksonUtil.toJSon(respMap));
            } else {
                LOG.ERROR(this,"http request failure"+ex.getMessage());
            }
        }

    }

    @Override
    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
                com.ebay.cloud.reparo.scheduler.DescribeUtils.JOB_TYPE_SHARK, null, PaasContext.getProperty("job.PowerManagementShark.describe"));
    }
}
