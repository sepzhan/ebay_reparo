package com.ebay.cloud.reparo.jobs.cronjobs;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import net.sf.json.JSONObject;

import org.apache.commons.lang.Validate;
import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.BMCTools;
import com.ebay.cloud.reparo.diagnostics.DiagnosticsUtil;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.SearchIndex;
import com.ebay.cloud.reparo.ipmi.BMC.BMCFade;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobMap;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.test.CMSUtil;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.EmailClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NodeLomHealthUtil;
import com.hazelcast.map.IMap;


/**
 * FixNodeLomShark: Fix Assets with faultdomain and no nodelom periodically
 *
 */
public class FixNodeLomSharkJob extends CronJob implements SchedulerJob {
    private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
    public static final String OWNER = "FixNodeLomSharkJob";

    //Used with unit tests only!
    public static void setScheduler(SchedulerManager scheduler) {
        s_scheduler = scheduler;
    }

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_SHARK,
            null,
            "Find assets that have fault domain and no nodelom relationship and attempts to fix the nodelom" +
            PaasContext.getProperty("job.FixNodeLomShark.maxJobs","100") +
            "." + PaasContext.getProperty("job.FixNodeLomShart.describe"));
    }

    @Override
    public void execute(ExecutionContext ctx) throws JobException {
        CronContext cronContext;
        try {
            cronContext = new CronContext(ctx, s_scheduler);
        } catch (final Exception e) {
            throw new JobException("Failure initializing CronContext", e);
        }

        if (!isValid(ctx, cronContext, JobsCronManager.JOB_FIXNODELOMSHARK)) {
            LOG.WARN(this,
                "FixNodeLom Shark NOT PERFORMING tasks, Reparo is not healthy or a site outage is in effect."
            );
            return;
        }

        JobMap jLomJobmap = new JobMap(JobMap.FILTER.JOBNAME, "FixNodeLomJob",-60);
//        JobMap jRegisterJobmap = new JobMap(JobMap.FILTER.JOBNAME, "RegisterAssetJob");
//        int maxJobs = PaasContext.getIntProperty("job.FixModel.maxJobs", 20);
        int maxFixNodeLomJobs = PaasContext.getIntProperty("job.FixNodeLomShark.maxJobs", 200);
//        int maxRegisterAssetJobs = PaasContext.getIntProperty("job.RegisterAssetJobs.maxJobs", 10);
        int totalNoOfFixNodelomJobsRan = 0;
//        int totalRegisterJobsRan = 0;
        
        LOG.INFO(this, "Kicked off fixnodelom shark job at "+DateUtil.format(new Date())); 
//        SearchIndex sindex = (SearchIndex) IndexManager.getInstance().getIndex(IndexManager.getInstance().getMaster(), IndexManager.TYPEAHEAD_INDEX);
        IMap<String,Entity> nodelomCache = CacheManager.getInstance().getMap(CacheManager.CACHE_NODELOM_HEALTH);
        if(null == nodelomCache){
        	LOG.INFO(this, "nodelom health cache not found ,just return");
        	return;
        }
        List<Entity> remedationList = new ArrayList<>();
        for(Map.Entry<String, Entity> entry : nodelomCache.entrySet()){
        	Entity bmc = entry.getValue();
        	String healthstatus = bmc.get(NodeLomHealthUtil.HEALTHSTATUS);
        	String matched = bmc.get(NodeLomHealthUtil.MATCHED);
        	LOG.DEBUG(this, "maintenance assets will be taken by breakfix job");
        	if(StringUtils.isNotBlank(healthstatus)){
        		if(!StringUtils.equalsIgnoreCase(healthstatus, "maintenance") && !StringUtils.equalsIgnoreCase(healthstatus, "seedetail")){
        			if(StringUtils.isNotBlank(matched) && !StringUtils.equalsIgnoreCase(matched, "true")){
            			remedationList.add(bmc);
            		}
        		}
        		
        	}
        	
        }
        LOG.INFO(this, "remedation list size :"+remedationList.size());
        List<String> triggerredJobs = new ArrayList<>();
        for(Entity bmc : remedationList){
        	try {
        		if(totalNoOfFixNodelomJobsRan >= maxFixNodeLomJobs){
            		LOG.INFO(this, "total triggerred jobs :"+totalNoOfFixNodelomJobsRan);
            		break;
            	}
            	
            	if(jLomJobmap.getJobAttempts(bmc.getName()) == 0){
            		String url = "/bootstrap/ilom/" + URLEncoder.encode(bmc.get(NodeLomHealthUtil.RACK), "UTF-8") + "/" +
                            URLEncoder.encode(bmc.getName(), "UTF-8") + "?output=json";
            		String jobId = DiagnosticsUtil.networkCall(url, NetworkUtil.OpType.GET, null); 
            		if(Validator.isReparoJob(jobId)){
            			totalNoOfFixNodelomJobsRan ++;
            			triggerredJobs.add(jobId);
            		}
            	}
			} catch (Exception ignore) {
				
			}
        	
        }
        try {
			LOG.INFO(FixNodeLomSharkJob.class, "send email when finished shark job");
			String content = "total triggerred "+totalNoOfFixNodelomJobsRan+" ,fixnodelom job list: "+ StringUtils.join(triggerredJobs, ",");
			//EmailClient.getInstance().sendHTML("nodelom health check result",content, PaasContext.getProperty("email.notify.bcc", "lege@ebay.com"), null, null);
		} catch (Exception e) {
			LOG.ERROR(FixNodeLomSharkJob.class, "send email error,"+e.getMessage());
		}
        
        	
        /*if (sindex != null && sindex.getList() != null) {
            for (Entity entity: sindex.getList()) {
                boolean kickoffNodeLobJob = false;
                if ((totalNoOfFixNodelomJobsRan +  totalRegisterJobsRan) >= maxJobs) {
                    break;   
                }
                
                if (IndexManager.ASSET.equals(entity.getType())) {
                    if (StringUtils.isNotBlank(entity.get(StateConstants.FAULTDOMAIN))) {
                        String rackid = entity.get(StateConstants.RACKID);
                        String assetid = entity.getName();
                        String runJobOnTLA = PaasContext.getProperty("fixnodelom.rack.tla", null);
                        // special case: if we want to run on rack specific location
                        if (StringUtils.isNotBlank(rackid) && StringUtils.isNotBlank(runJobOnTLA)) {
                        	String location = StateServerUtil.getRackTLA(rackid);
                        	if (StringUtils.isNotBlank(location) && !location.equalsIgnoreCase(runJobOnTLA)) {
                        		LOG.DEBUG(this, "Currently fixing " + runJobOnTLA + " Assets so skipping Asset: " + entity.getName());
                                continue;
                        	}
                        }
                        
                        if (totalNoOfFixNodelomJobsRan < maxFixNodeLomJobs) {
                        	String dhcpLomip = null;
                            //First check for lom related issues
                            EntityResult result = StateServer.getInstance().lomOnAsset(entity.getName(),
                                StateServer.SOURCE.DEFAULT);
                            FaultReport.STATUS status = FaultReport.STATUS.OK;
                            if (result != null && result.getTotalNum() > 0) {
                                BMCTools bmc = new BMCTools(rackid, assetid,
                                        entity.get(StateConstants.MANUFACTURER), 
                                        entity.get(StateConstants.MAC), 
                                        entity.get(StateConstants.ETHMAC), 
                                        null, 
                                        entity.get(StateConstants.BMC_IPADDRESS),
                                        null, 
                                        false);
                               FaultReport report = new FaultReport();
                               status = bmc.bootstrappedLOMStatus(report);
                               dhcpLomip = bmc.getBMC().getLOMIP();
                            }
                            //check for network fault
                            boolean networkValidationPassed = true;
                            EntityResult rackResult = StateServer.getInstance().rack(rackid, false, StateServer.SOURCE.DEFAULT);
                            Entity rack = rackResult.getSingle();
                            Assets.assetExtensions(IndexManager.getInstance().getMaster(), entity);
                            FaultReport faultReport = new FaultReport(rack, entity,
                                    null, 0, false, false, false);
                            Entity networkConfig = faultReport.compareNetworkInfo();
                            if (networkConfig != null && networkConfig.contains("validation")) {
                            	networkValidationPassed = Boolean.parseBoolean(networkConfig.get("validation"));
                            	LOG.INFO(this, "FixNodLomSharkJob - NetworkValidation passed for asset : " + entity.getName() + " : "+networkValidationPassed);
                            }
                            //compare cms vs dhcp lomips
                            boolean lomComparison = true;
                            if (result != null && result.getTotalNum() == 1 && dhcpLomip != null) {
                            	String cmsLomIp = result.getFirst().getName();
                            	if (StringUtils.isNotBlank(cmsLomIp) && cmsLomIp != dhcpLomip) {
                            		lomComparison = false;
                            	}
                            }
                            //compare nodelommac and assetserver mac
                            boolean macComparison = StateServer.getInstance().compareNodeLomAndAssetServerMac(assetid);
                            if ((result != null && result.getTotalNum() == 0) || status.equals(FaultReport.STATUS.DOWN) || !networkValidationPassed || 
                            		!lomComparison || !macComparison) {
                                int fixNodeLomRetries = jLomJobmap.getJobAttempts(entity.getName());
                                if (fixNodeLomRetries > 0) {
                                    LOG.DEBUG(this, "Skipping Asset: " + entity.getName() + " " +
                                            fixNodeLomRetries + " Fix nodelom attempted in past week");
                                    continue;
                                }

                                try {
                                    LOG.INFO(this,
                                        "kicked off Fixnodelom job on asset :" + entity.getName());
                                    String url = "/bootstrap/ilomrecursive/" + URLEncoder.encode(rackid, "UTF-8") + "/" +
                                        URLEncoder.encode(assetid, "UTF-8") + "?output=json";
                                    DiagnosticsUtil.networkCall(url, NetworkUtil.OpType.GET, null); 
                                    totalNoOfFixNodelomJobsRan++;
                                    kickoffNodeLobJob = true;

                                } catch (Exception e) {
                                    LOG.ERROR(this, e, "Failure fixing nodelom job for asset:" + entity.getName());
                                }
                            }
                        }
                        

                        //Check for network controller related issues
                        //1. If network controller is present, check for 2 interfaces - ifindex1 and sp(lom). If one or both of them are not present, run job to fix it.
                        //2. Check if network controller's are present in CMS. if no network controller, run the job to fix the network controller
                        if (!kickoffNodeLobJob && totalRegisterJobsRan < maxRegisterAssetJobs) {
                            if (StringUtils.isNotBlank(entity.get(StateConstants.FAULTDOMAIN)) && "-1".equalsIgnoreCase(entity.get(StateConstants.FAULTDOMAIN))) {
                                continue;
                            }
                            EntityResult interfaceresult = StateServer.getInstance().interfacesOnAsset(entity.getName(),
                                    StateServer.SOURCE.DEFAULT);
                            if (interfaceresult != null && interfaceresult.getTotalNum() > 0) {
                                boolean ifIndex1 = false, ifIndex0 = false;
                                for (Entity interf : interfaceresult.getResult()) {
                                    if  (interf.contains("ifIndex") || interf.contains("ifindex")) {
                                       String ifIndexVal = interf.contains("ifIndex") ? interf.get("ifIndex") : (interf.contains("ifindex") ? interf.get("ifindex"): null);
                                       if (ifIndexVal != null && Integer.parseInt(ifIndexVal) == 1) {
                                           ifIndex1 = true;
                                       }
                                    } else if (interf != null && StringUtils.containsIgnoreCase(CMSUtil.correctMac(entity.get(StateConstants.MAC)), CMSUtil.correctMac(interf.getName()))) {
                                        ifIndex0 = true;
                                    }
                                }

                                if (!ifIndex1 || !ifIndex0) {
                                    try {
                                        if (hasPayload(rackid, assetid)) {
                                            LOG.INFO(this,
                                                "kicked off Fixnodelom job on asset :" + entity.getName());
                                            int registerAssetRetries = jRegisterJobmap.getJobAttempts(entity.getName());
                                            if (registerAssetRetries > 0) {
                                                LOG.DEBUG(this, "Skipping Asset: " + entity.getName() + " " +
                                                        registerAssetRetries + " Fix nodelom attempted in past week");
                                                continue;
                                            }
                                            String url = "/bootstrap/registerasset/" + URLEncoder.encode(rackid, "UTF-8") + "/" +
                                                    URLEncoder.encode(assetid, "UTF-8") + "?output=json";
                                            DiagnosticsUtil.networkCall(url, NetworkUtil.OpType.POST, null); 
                                            totalRegisterJobsRan++;  
                                        }
                                        
                                    } catch (Exception e) {
                                        LOG.ERROR(this, e, "Failure fixing nodelom job for asset:" + entity.getName());
                                    }
                                }
                            } else {
                                try {
                                    if (hasPayload(rackid, assetid)) {
                                        LOG.INFO(this,
                                            "kicked off Fixnodelom job on asset :" + entity.getName());
                                        int registerAssetRetries = jRegisterJobmap.getJobAttempts(entity.getName());
                                        if (registerAssetRetries > 0) {
                                            LOG.DEBUG(this, "Skipping Asset: " + entity.getName() + " " +
                                                    registerAssetRetries + " Fix nodelom attempted in past week");
                                            continue;
                                        }
                                        String url = "/bootstrap/registerasset/" + URLEncoder.encode(rackid, "UTF-8") + "/" +
                                                URLEncoder.encode(assetid, "UTF-8") + "?output=json";
                                        DiagnosticsUtil.networkCall(url, NetworkUtil.OpType.POST, null); 
                                        totalRegisterJobsRan++;
                                    }
                                } catch (Exception e) {
                                    LOG.ERROR(this, e, "Failure fixing nodelom job for asset:" + entity.getName());
                                }
                            }
                        }
                    }
                } 
            }
        }*/
    }
    
    /*private boolean hasPayload(String rackid, String assetid) {
        EntityResult assetResult = StateServer.getInstance().asset(rackid, assetid, 
                StateServer.SOURCE.DEFAULT);
        Validate.isTrue((assetResult.getTotalNum() == 1),
                String.format("Asset '%s' doesn't exist", assetid));
        Entity asset = assetResult.getSingle();
        SKUReport report = new SKUReport(rackid, asset);
        String payload = report.loadYamlPayload(report, null);
        if (StringUtils.isBlank(payload)) {
            return false;
        }
        return true;
    }*/
}
