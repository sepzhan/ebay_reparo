package com.ebay.cloud.reparo.circuitbreaker.factor;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.JobsResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.ipmi.SPCCommonService;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.SchedulerManager.StatusDetailLevel;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.WorkflowConstants;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.ebay.cloud.v1.common.types.ExecutionStatus;
import com.ebay.cloud.v1.common.types.JobStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

public class FactorReimage extends FactorBase {
    
    class WorkflowResult{
        String assetid;
        boolean status;
        public String getAssetid() {
            return assetid;
        }
        public void setAssetid(String assetid) {
            this.assetid = assetid;
        }
        public boolean isStatus() {
            return status;
        }
        public void setStatus(boolean status) {
            this.status = status;
        }
        public WorkflowResult(String assetid, boolean status) {
            super();
            this.assetid = assetid;
            this.status = status;
        }
    }
    
    class Rate{
        int count = 0;
        int success = 0;
    }
    
    Map<String, Rate> statistics = new HashMap<>();
    ReentrantLock lock = new ReentrantLock();

    @Override
    public Map<String, FactorParams> calculate() {
        Map<String, FactorParams> reimage = new HashMap<>();
        
        int interval = PaasContext.getIntProperty("circuit.breaker.factor.reimage.interval", 10);
        int limit = PaasContext.getIntProperty("circuit.breaker.factor.reimage.limit", 10000);
        int threshold = PaasContext.getIntProperty("circuit.breaker.factor.reimage.threshold", 20);
        int weight = PaasContext.getIntProperty("circuit.breaker.factor.reimage.weight", 5);
        List<WorkflowResult> workflows = new ArrayList<WorkflowResult>();
        
        try {
            Date end = new Date();
            Calendar now = Calendar.getInstance();
            now.add(Calendar.MINUTE, -interval);
            Date start = now.getTime();
            LOG.DEBUG(this, "Find work flow for " + start + "-" + end);
            JobsResult result = JobsManager.getInstance().jobs(null, StatusDetailLevel.JOB_SUMMARY, start, end, 0,
                    limit, null, "workflow", "WorkflowJob", null, null, null, false, null);
            List<JobStatus> jobs = new ArrayList<JobStatus>();
            if (result != null && result.getTotalNum() > 0) {
                LOG.INFO(this, "Find workflow " + result.getTotalNum());
                jobs = result.getResult();
                for (JobStatus job : jobs) {
                    ExecutionStatus status = job.getExecutionStatus();
                    if (status == ExecutionStatus.COMPLETED || status == ExecutionStatus.FAILED) {
                        try {
                            JsonNode jresult = JacksonUtil.readValue(job.getResult(), JsonNode.class);
                            if (jresult.has(JobConstants.JOB_ADDITIONAL_DATA)) {
                                ObjectNode additionalData = (ObjectNode) jresult.get(JobConstants.JOB_ADDITIONAL_DATA);
                                if (additionalData.has(WorkflowConstants.WORKFLOW_DEFINITION_KEY)
                                        && "ReimageWorkflowHadoop".equalsIgnoreCase(additionalData
                                                .get(WorkflowConstants.WORKFLOW_DEFINITION_KEY).asText())) {
                                    if (jresult.has("id")) {
                                        String assetid = jresult.get("id").asText();
                                        workflows.add(new WorkflowResult(assetid, status == ExecutionStatus.COMPLETED));
                                        LOG.DEBUG(this, assetid);
                                        
                                    }
                                }
                            }
                        } catch (Exception e) {
                            LOG.WARN(this, e, "Parse job failed" + e.getMessage());
                        }
                    }
                }
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "fetch reimage history error " + e.getMessage());
        }
        
        LOG.DEBUG(this, "reimage history size " + workflows.size());
        for(WorkflowResult w:workflows) {
            LOG.DEBUG(this, "reimage history " + w.assetid + " " + w.status);
        }
        
        int numThreads = PaasContext.getIntProperty("circuit.breaker.factor.reimage.numThreads", 150);
        ExecutorService executor = PaasContext.newBlockingThreadPool(numThreads, 300000);
        statistics.clear();
        try {
            for(WorkflowResult workflow:workflows) {
                Runnable worker = new AnalysisAsset(workflow);
                executor.submit(worker);
            }
            
            executor.shutdown();
            try {
                executor.awaitTermination(1800, TimeUnit.SECONDS);
            } catch (Exception ex) {
                LOG.DEBUG(this, "Check executor timed out");
            } finally {
                if (executor != null) {
                    executor.shutdownNow();
                    executor = null;
                }
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure search spc." + e.getMessage());
        } finally {
            if (executor != null) {
                executor.shutdownNow();
                executor = null;
            }
        }
                
        for(String key:statistics.keySet()) {
            Rate r = statistics.get(key);
            LOG.DEBUG(this, "key " + key + ": " + r.success + "/" + r.count);
            if(r.count != 0 && r.count > threshold) {
                double score = (double)r.success/(double)r.count;
                FactorParams p = new FactorParams(weight, score);
                reimage.put(key,p);
                LOG.INFO(this, "Reimage factor " + weight + " for az " + key + " score " + score + ": " + r.success + "/" + r.count);
            } else {
                LOG.INFO(this, "Not account reimage factor " + weight + " for az " + key + ": " + r.success + "/" + r.count);
            }
        }

        return reimage;
    }
    
    class AnalysisAsset implements Runnable {
        WorkflowResult workflow;
        public AnalysisAsset(WorkflowResult entity) {
            workflow = entity;
        }

        @Override
        public void run() {
            String assetid = workflow.assetid;
            boolean status = workflow.status;
            if(StringUtils.isBlank(assetid)) {
                return;
            }
            try {
                EntityResult policyGroups = StateServer.getInstance()
                        .getPolicyGroupFromSubnetByAssetId(assetid);
                if (null != policyGroups && policyGroups.getTotalNum() > 0) {
                    LOG.INFO(this, "get policy group");
                    for (Entity entity : policyGroups.getResult()) {
                        String spc = SPCCommonService.spcEndpoint(entity);
                        if (StringUtils.isNotBlank(spc)) {
                            LOG.INFO(this, "asset: " + assetid + " spc: " + spc + " " + status);
                            String splits [] = spc.split("\\.");
                            String az = "";
                            if(splits.length == 6){
                                if(StringUtils.containsIgnoreCase(spc, "qa")){
                                    az = splits[2]+"_qa";
                                }else if(StringUtils.containsIgnoreCase(spc, "eaz")){
                                    az = splits[3]+"_eaz";
                                }else{
                                    az = splits[2];
                                }
                            }else{
                                if(StringUtils.containsIgnoreCase(spc, "rnoaz")){
                                    az = splits[0].replaceAll("spc", "");
                                } else if(StringUtils.containsIgnoreCase(spc, "lvsaz")) {
                                    az = splits[0].replaceAll("spc", "");
                                } else{
                                    az = splits[2];
                                }
                                
                            }
                            if(StringUtils.isNotBlank(az) && az.contains("https://")) {
                                az = az.replace("https://", "");
                            }
                            lock.lock();
                            try {
                                Rate r = null;
                                if(statistics.containsKey(az)) {
                                    r = statistics.get(az);
                                    r.count++;
                                    if(status) r.success++;
                                } else {
                                    r = new Rate();
                                    r.count = 1;
                                    if(status) r.success++;
                                }
                                statistics.put(az, r);
                            } finally {
                                lock.unlock();
                            }
                            
                            break;
                        } else {
                            LOG.INFO(this, "SPC not found for " + assetid + ", continue...");
                        }
                    }
                }
            } catch (Exception e) {
                LOG.ERROR(this,  e, "Fail for analyse the entry");
            }
            
        }
        
    }

}
