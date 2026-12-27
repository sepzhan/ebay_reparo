package com.ebay.cloud.reparo.diagnostics;

import java.net.URL;
import java.net.URLEncoder;
import java.text.DateFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.jsoup.Jsoup;
import org.jsoup.helper.StringUtil;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.IaasErrorMessage;
import com.ebay.cloud.reparo.api.data.JobsResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.iaas.FaultMap;
import com.ebay.cloud.reparo.iaas.IaasFaults;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.SPCBMCApiClient;
import com.ebay.cloud.reparo.ipmi.SPCCommonService;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.payload.DefaultPayloadPersist;
import com.ebay.cloud.reparo.payload.PayloadPersistService;
import com.ebay.cloud.reparo.payload.PayloadRecord;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.EntityUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.ebay.cloud.v1.common.types.JobStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.gson.Gson;
import com.google.gson.JsonObject;

/**
 * Perform diagnostic inspection of minios logs
 */
public class MiniOS {

    private final String m_rack;
    private final String m_serial;
    private final String m_cos;
    private final boolean m_validatejob;

    private String m_assetid = "";
    
    public MiniOS(final String rack, final String serial, final String cos, 
        boolean validatejob) {
        m_rack = rack;
        m_serial = serial;
        m_cos = cos;
        m_validatejob = validatejob;
    }

    public FaultReport.STATUS status(FaultReport report) {
        // Parse MiniOS if it is available
    	if(!validateAssetModel(report)){
    		StorageManager storageManager = StorageFactory.createStorageManager();
			PayloadPersistService persistService  = new DefaultPayloadPersist(storageManager);
			PayloadRecord payloadRecord = persistService.loadAssetLatestPayload(m_assetid);			
			if(null != payloadRecord){
				return FaultReport.STATUS.OK;			
			}else{
				return FaultReport.STATUS.DOWN;
			}
    	}
    	return FaultReport.STATUS.DOWN;
    }

    public String getMiniOSURL(final String logdir, boolean fromProd) {
        String tla = "";
        if(!fromProd && "qa".equalsIgnoreCase(m_cos)) {
            tla = "qa";
        } else {
            tla = StateServerUtil.getRackTLA(m_rack);
        }       
        if (StringUtils.isBlank(tla)) {
            return null;
        }
        String url = "http://";
        if (!StringUtils.isBlank(PaasContext.getProperty("installsvc.override.uri"))) {
            url += PaasContext.getProperty("installsvc.override.uri");
        } else {
            url += "installsvc.vip." + tla + ".ebay.com";
        }
        url += "/logs/minios-" + m_serial + "/";
        if (!StringUtils.isBlank(logdir)) {
            url += logdir;
        }
        return url;
    }
        
    @lombok.Generated
    public String getLogDir(FaultReport report, boolean fromProd) {
        if (StringUtils.isBlank(m_rack) || StringUtils.isBlank(m_serial)) {
            return null;
        }

        String logurl = getMiniOSURL(null, fromProd);
        LOG.DEBUG(this, "MiniOS Log lookup: " + logurl);
        try {
            String resp = NetworkUtil.perform(logurl, null, NetworkUtil.OpType.GET, 
                null, null, null, null, null, NetworkUtil.CHECK_TIMEOUT, true);
            if(StringUtils.isBlank(resp) && "qa".equalsIgnoreCase(m_cos)) {
                logurl = getMiniOSURL(null, true);
                resp = NetworkUtil.perform(logurl, null, NetworkUtil.OpType.GET, 
                        null, null, null, null, null, NetworkUtil.CHECK_TIMEOUT, true);
            }
            if (StringUtils.isBlank(resp)) {
                return null;
            }
            Document doc = Jsoup.parse(resp);
            if (doc == null) {
                return null;
            }
            Elements links = doc.select("a");
            if (links == null) {
                return null;
            }
            if(report != null) {
                report.addStatus("minios_retries", Integer.toString(links.size() - 5));
            }            
            Element link = links.last();
            if (link == null) {
                return null;
            }
            return link.attr("href");
        } catch (Exception ex) {
            LOG.ERROR(this, "Failure retrieving MiniOS logs: " + logurl + 
                " Error: " + ex.getMessage());
        }
        return null;
    }

    @lombok.Generated
    public FaultReport.STATUS statusMiniosFromSpc(FaultReport report){
    	
    	if(processResponseLogOfSpc(report, null) || lomStatus(report)){
			return FaultReport.STATUS.OK;
		}
    	return FaultReport.STATUS.DOWN;
    	
    	
    }
    
    
    @lombok.Generated
    public String processFactsYaml(SKUReport report, final String logdir) {
        String factsyaml = getMiniOSURL(logdir, true);
        factsyaml += (factsyaml.endsWith("/") ? "" : "/") + "facts.yaml";
	    String facts_url = factsyaml;
//		try {
//			Entity asset = report.getAsset();
//			String miniOSMac = asset.get(StateConstants.ETHMAC).replace(":", "").toLowerCase();
//			JSONArray spcs = JSONArray.fromObject(asset.get(StateConstants.SPC_STATUS_EXISTS));
//			if (!spcs.isEmpty()) {
//				String spc = spcs.getString(0);
//				facts_url = "http://" + spc + ":8000/hooks/mac" + miniOSMac + ".json";
//				report.addStatus("facts_url", facts_url);
//				LOG.INFO(this, "Sku validate facts url: " + facts_url);
//			} else {
//				report.addStatus("facts_url", facts_url);
//				LOG.INFO(this, "No spc info, sku validate facts url: " + facts_url);
//			}
//		} catch (Exception ex) {
//			LOG.ERROR(this, "Failure processing Facts url: " + facts_url +
//					" Error: " + ex.getMessage());
//		}
        try {
            String resp = NetworkUtil.perform(factsyaml, null, NetworkUtil.OpType.GET, 
                null, null, null, null, null, NetworkUtil.DATA_TIMEOUT, true);
            if (StringUtils.isBlank(resp)) {
                report.addFault(FaultReport.FAULT.MINIOS, 
                        "minios_failure", "MiniOS facts.yaml not found.",
                        "Facts.yaml file not found in the minios: " + factsyaml);
                return null;
            }
            return resp;    
        } catch (Exception ex) {
            LOG.ERROR(this, "Failure processing Facts yaml logs: " + factsyaml + 
                " Error: " + ex.getMessage());
        }
        return null;
    }

    @lombok.Generated
    public boolean processResponseLog(FaultReport report, final String logdir,boolean isinstallsvcdir) {
    	
    	if(StringUtils.isBlank(logdir)){
    		return assetregistrationAutoTriggerred(report) > 0;
    	}
        String resplog = getMiniOSURL(logdir, false);
        resplog += (resplog.endsWith("/") ? "" : "/") + "response.txt";
        LOG.DEBUG(this, "Response Log parser: " + resplog);
        try {
            String resp = NetworkUtil.perform(resplog, null, NetworkUtil.OpType.GET, 
                null, null, null, null, null, NetworkUtil.DATA_TIMEOUT, true);
            if (StringUtils.isBlank(resp) && "qa".equalsIgnoreCase(m_cos)) {
                resplog = getMiniOSURL(logdir, true);
                resplog += (resplog.endsWith("/") ? "" : "/") + "response.txt";
                resp = NetworkUtil.perform(resplog, null, NetworkUtil.OpType.GET, 
                        null, null, null, null, null, NetworkUtil.DATA_TIMEOUT, true);
            }
            boolean fault = false;
            String jobid = "";
            if (StringUtils.isNotBlank(resp)) {

                LOG.DEBUG(this, "in order to keep compatibility, check response log if exists,the response content is "+resp);
                if (resp.indexOf("Internal service error, Odb exception") >= 0) {
                     report.addFault(FaultReport.FAULT.ODB, 
                         "minios_failure", "MiniOS: ODB registration failure.",
                         "MiniOS: ODB exception during registration attempt. Possibilities include two assets with the same serial or asset tag.  Escalate to IAAS.");
                    fault = true;
                 }

                if ((resp.indexOf("No asset found for the given serial") >= 0) || 
                     (resp.indexOf("We could not find the asset in CMS using the asset tag") >= 0)) {
                     report.addFault(FaultReport.FAULT.ODB, 
                         "minios_failure", "MiniOS: No asset found with this serial and tag.",
                         "MiniOS: No asset found for the given serial and tag. Possible BIOS settings issue.");
                    fault = true;
                }

                if (resp.indexOf("asset tag value mismatch") >= 0) {
                    report.addFault(FaultReport.FAULT.ODB, 
                        "minios_failure", "MiniOS: Asset tag and serial do not match.",
                        "MiniOS: Asset tag in trace does not match the asset serial number.");
                    fault = true;
                }

                if ((resp.indexOf("Job cannot be initiated for asset whose bubble cannot be identified") >= 0) || 
                    (resp.indexOf("blank bubble id") >= 0)) {
                    report.addFault(FaultReport.FAULT.NETDB, 
                        "minios_failure", "MiniOS: Ports of asset are not attached to switch.",
                        "MiniOS: The ports on this asset do not appear attached to a switch that has the bubble ID. Issue could be with NetDB sync.");
                    fault = true;
                }

                if ((resp.indexOf("Could not schedule job") >= 0) ||
                    (resp.indexOf("Connection reset by peer") >= 0) ||
                    (resp.indexOf("Service Unavailable") >= 0) ||
                    (resp.indexOf("Missing SOA operation name header") >= 0)) {
                    report.addFault(FaultReport.FAULT.MINIOS, 
                        "minios_failure", "Cannot reach Reparo or bootstrap request rejected by Reparo",
                        "MiniOS: Cannot reach Reparo or bootstrap request rejected by Reparo");
                    fault = true;
                }
                int pos = resp.indexOf("{\"registerAssetResponse\"");
                
                if (!fault && pos >= 0) {
                    
                    JSONObject iaasjob = EntityUtil.getJSON(resp.substring(pos));
                    JSONObject jresp = iaasjob.getJSONObject("registerAssetResponse");
                    LOG.DEBUG(this, "registerAssetResponse for "+m_serial+ " "+jresp);
                    if (null != jresp) {
                        JSONObject jstatus = jresp.getJSONObject("jobStatus");
                        if (jstatus == null || jstatus.isNullObject()) {                   
                            if (jresp.containsKey("ack") && "Success".equals(jresp.getString("ack"))) {
                                report.addDetails("MiniOS: RegisterAsset job successful, no job ID.");
                                return true;
                            } else if (jresp.containsKey("errorMessage")) {
                                String errorMessage = jresp.getString("errorMessage");
                                try {
                                    Gson gson = new Gson();
                                    IaasErrorMessage error = gson.fromJson(errorMessage, IaasErrorMessage.class);
                                    if (error != null && error.getError() != null 
                                            && JobConstants.REGISTER_ASSET_INVALID_OWNER_ERROR.contains(error.getError().getErrorId())) {
                                        return true;
                                    }
                                } catch (Exception jex) {
                                    LOG.ERROR(jex, "This should have been a valid IAAS error message; verify the structure of the response");
                                    report.addFault(FaultReport.FAULT.STRATUSERROR, "stratus_error","Unable to read RegisterAssetResponse from response.txt","Error message improperly formed");
                                    fault = true;
                                }

                            }                
                        }else{
                            JSONObject jid = jstatus.getJSONObject("jobId");
                            LOG.DEBUG(this, "registerasset job id  for "+m_serial+"is "+jid);
                            if (null != jid) {
                                 jobid = jid.getString("id");
                            }
                        }
                    }
                }
            }
            if(StringUtils.isBlank(jobid) && !fault) {
                LOG.DEBUG(this, "check pxe boot result from Reparo side:"+m_serial);
                fault = validateAssetModel(report);
                if(!fault){
                    String miniOsLastUpdated  = formatLastReportDate(logdir);
                    DateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
                    java.util.Date startDate = dateFormat.parse(miniOsLastUpdated);
                    java.util.Date rangeStartDate = null;
                    java.util.Date rangeEndDate  = null;
                    if(isinstallsvcdir){
                    	rangeStartDate = new Date(startDate.getTime() - PaasContext.getIntProperty("job.query.time.range.start.installsvc", 300000));
                    	rangeEndDate = new Date(startDate.getTime() + PaasContext.getIntProperty("job.query.time.range.end.installsvc", 300000));
                    }else{
                    	rangeStartDate = new Date(startDate.getTime() - PaasContext.getIntProperty("job.query.time.range.start.spc", 900000));
                    	rangeEndDate = new Date(startDate.getTime() + PaasContext.getIntProperty("job.query.time.range.end.spc", 1800000));
                    }
                    
                    LOG.DEBUG(this, "if no faults found in the previous check,then verify whether minios has triggerred registerassetjob in Reparo, query start time is "+startDate);
                    LOG.DEBUG(this, "query time range is :"+rangeStartDate.toString() + "-"+rangeEndDate.toString());
                    JobsResult jobResult = JobsManager.getInstance().jobs(m_assetid, SchedulerManager.StatusDetailLevel.JOB_SUMMARY, startDate, null, 0, 100, null, null, "RegisterAssetJob", null, null);
                    if(null != jobResult){
                        for(JobStatus js : jobResult.getResult()){
                            java.util.Date jobCreatedTime = js.getCreated().toGregorianCalendar().getTime();
                            String jobOwner = js.getOwner();
                            LOG.DEBUG(this, "created time is :"+jobCreatedTime);
                            if(jobCreatedTime.after(rangeStartDate) && jobCreatedTime.before(rangeEndDate) && PaasContext.getProperty("foreman.auto.user","_FOREMAN_HOOKS").equalsIgnoreCase(jobOwner)){
                            	LOG.DEBUG(this, "job exists for asset:"+m_assetid);
                            	jobid = js.getJobId().getId();
                            	if(StringUtils.isNotBlank(jobid)){
                            		break;
                            	}

                            }

                        }
                    }
                }else{
                    report.addFault(FaultReport.FAULT.MINIOS, 
                            "minios_failure", "No Reparo response to bootstrap.",
                            "MiniOS: Reparo response to scheduling job not found.");
                    fault = true;
                }
            }
            
            //from both response.txt and Reparo side need to check whether registerasset job triggerred.
            if(StringUtils.isNotBlank(jobid)){
            	report.addStatus("minios_iaasjobid", jobid);
                LOG.DEBUG(this, "registerassetjob triggerred "+jobid);
                if (m_validatejob) {
                    LOG.DEBUG(this, "process job validation "+jobid);
                    if (Validator.isReparoJob(jobid)) {
                        return processReparoJob(report, jobid);
                    } else {
                        return processIAASJob(report, jobid);
                    }                 
                }
            }else{
                LOG.DEBUG(this, "registerassetjob  not triggerred :"+m_assetid);
                report.addFault(FaultReport.FAULT.MINIOS, 
                        "minios_failure", "Reparo failure scheduling job.",
                        "MiniOS: No response found for registerAsset request. If connectivity (i.e. firewall rules) is preventing the host from " +
                                "connecting to the registration service, you can try to manually bootstrap the asset via the Reparo UI..");
                fault = true;
            }
            
            return !fault;
            
        } catch (Exception ex) {
            report.addFault(FaultReport.FAULT.MINIOS, 
                "minios_failure", "MiniOS log corrupted.",
                "Failure processing MiniOS logs: " + resplog +
                " Error: " + ex.getMessage());
            LOG.ERROR(this, "Failure processing MiniOS logs: " + resplog + 
                " Error: " + ex.getMessage());
        }
        return false;
    }
    
    @lombok.Generated
    public boolean processResponseLogOfSpc(FaultReport report, final String logdir) {
    	String triggerLink = logdir;
    	String lastUpdatedLink = this.getLogDir(null, false);
    	
    	if (StringUtils.isNotBlank(lastUpdatedLink)) {
    		lastUpdatedLink = lastUpdatedLink.substring(0, lastUpdatedLink.length()-1);
        	if(null == logdir){
        		return processResponseLog(report, lastUpdatedLink, true);
        	}
        	else if (logdir.compareTo(lastUpdatedLink) <= 0) {  
        		LOG.DEBUG(this, "process reponse log for spc with installsvc logdir");
        		triggerLink = lastUpdatedLink;
        		return processResponseLog(report, triggerLink, true);
            }
        }
        LOG.DEBUG(this, "process reponse log for spc without installsvc logdir");
    	return processResponseLog(report, triggerLink, false);
    	
    }
    
    private boolean processReparoJob(FaultReport report, String jobid) {
        try {
            JobStatus jobstatus = JobsManager.getInstance().details(jobid, SchedulerManager.StatusDetailLevel.ALL, 0, 50);
            if (jobstatus == null) {
                report.addFault(FaultReport.FAULT.MINIOS, 
                    "minios_failure", "Reparo bootstrap job not found.",
                    "Asset booted into MiniOS but Reparo returns no job: " + jobid);
                return false;
            }
            
            String execstatus = jobstatus.getExecutionStatus().toString();
            report.addStatus("minios_executionstatus", execstatus);
            if ("RUNNING".equals(execstatus) || "SCHEDULED".equals(execstatus)) {
                report.addDetails("Reparo bootstrap job still running.");
                return true;
            }
            
            if ("CANCELLED".equals(execstatus) || "PAUSED".equals(execstatus)) {
                report.addFault(FaultReport.FAULT.STRATUSERROR, null,
                    "Reparo bootstrap job was "+execstatus,
                    "MiniOS: Reparo bootstrap job was "+execstatus);
                return false;
            }
            
            String jobmsg = jobstatus.getStatusMessage();
            if (StringUtils.isBlank(jobmsg)) {
                report.addFault(FaultReport.FAULT.STRATUSERROR, 
                    "minios_failure", "No Reparo job status message.", null);
                return false;
            }
            
            if ("COMPLETED".equals(execstatus)) {
                report.addDetails("Reparo bootstrap job completed.");
                return true;
            }
            
			String reason = "";
			try {
				JsonNode json = JacksonUtil.readValue(jobstatus.getResult(), JsonNode.class);
				reason = json.get("reason").asText();
			} catch (Exception e) {
			}
			report.addFault(FaultReport.FAULT.MINIOS, "minios_failure", jobmsg, reason);
			return false;
        } catch (Exception be) {
            //ignore
        }
       
        return false;
    }
    
	private boolean validateAssetModel(FaultReport report) {
		boolean fault = false;
		try {
			// 1. check whether asset exist with serial
			LOG.DEBUG(this, "check whether asset exist with serial:" + m_serial);
			EntityResult assetResult = StateServer.getInstance().getAssetFromSerial(m_serial,
					StateServer.SOURCE.DEFAULT);
			if (null == assetResult || null == assetResult.getSingle() ) {
				report.addFault(FaultReport.FAULT.ODB, "minios_failure",
						"MiniOS: No asset found with this serial and tag.",
						"MiniOS: No asset found for the given serial and tag. Possible BIOS settings issue.");
				fault = true;
			}else{
				Entity asset = assetResult.getSingle();
				m_assetid = asset.getName();
			}

		} catch (Exception e) {
			// 2. check whether existing assets with the same serial
			if (e.getMessage().indexOf("Multiple assets") != -1) {
				LOG.ERROR(this, "assets with the same serial:" + m_serial);
				report.addFault(FaultReport.FAULT.ODB, "minios_failure", "MiniOS: ODB registration failure.",
						"MiniOS: ODB exception during registration attempt. include two assets with the same serial or asset tag.  Escalate to IAAS.");

			} else {
				LOG.ERROR(this, "exception happens when query cms for asset serial:" + m_serial + "," + e);
				report.addFault(FaultReport.FAULT.ODB, "minios_failure", "MiniOS: ODB registration failure.",
						"MiniOS: ODB exception during registration attempt.");

			}
			fault = true;
		}
		return fault;
	}
	
	@lombok.Generated
	private int assetregistrationAutoTriggerred(FaultReport report){
		
		int minios_assetregistrationcount = 0;
		try {
			JobsResult jobResult = JobsManager.getInstance().jobs(m_assetid, SchedulerManager.StatusDetailLevel.JOB_SUMMARY, null, null, 0, PaasContext.getIntProperty("jobquery.limit", 200), null, null, "RegisterAssetJob", null, null);
			if(null != jobResult && null != jobResult.getResult()){
				
				for(JobStatus jobStatus : jobResult.getResult()){
					String ower = jobStatus.getOwner();
					if(StringUtils.equalsIgnoreCase(ower, PaasContext.getProperty("foreman.auto.user","_FOREMAN_HOOKS"))){
						minios_assetregistrationcount++;
					}
				}
				
				report.addStatus("minios_retries", Integer.toString(minios_assetregistrationcount));
			}
		} catch (Exception e) {
			
			e.printStackTrace();
		}
		return minios_assetregistrationcount;
	}
	
	@lombok.Generated
	private boolean lomStatus(FaultReport report){
		
		boolean checkResult = false;
		try {

			EntityResult result = StateServer.getInstance().getPolicyGroupFromSubnetByAssetId(m_assetid);
			EntityResult sresult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:" + m_assetid.toLowerCase(), 1, false);
	    	if(null == sresult  || (null != sresult && sresult.getTotalNum() != 1)){
	    		sresult = StateServer.getInstance().asset(m_rack, m_assetid, SOURCE.CMS);
	    	}
	    	
	    	if(null != sresult && sresult.getTotalNum() == 1){
	    		Entity asset = sresult.getSingle();
	    		List<String> testedSpcs = new ArrayList<>();
				if (null != result && result.getTotalNum() > 0) {
					JSONObject spcResult = new JSONObject();
					BMC bmc = new BMC(asset.get(StateConstants.RACKID), asset.getName(),
							asset.get(StateConstants.MANUFACTURER), asset.get(StateConstants.MAC),
							asset.get(StateConstants.ETHMAC), null, null, null);

					for (Entity entity : result.getResult()) {
						String spc = SPCCommonService.bmcEndpoint(entity);
						if (StringUtils.isNotBlank(spc)) {
							if (testedSpcs.contains(spc)) {
								continue;
							}
							testedSpcs.add(spc);
							if (!spc.endsWith("bmc") && !spc.endsWith("bmc/")) {
								spc = spc + (spc.endsWith("/") ? "" : "/") + "bmc";
							}
							JSONObject params = new JSONObject();
							params.put("spc_endpoint", spc);
							String bmcTestResult = SPCBMCApiClient.getInstance().performCmd(bmc, BMCOperation.BMCTEST,
									params);
							URL url = new URL(spc);
							spcResult.put(url.getHost(), bmcTestResult);

						}
					}
					if (null != spcResult.keySet() && !spcResult.keySet().isEmpty()) {
						for(Object key : spcResult.keySet() ){
							Object value = spcResult.get(key);
							if(null != value){
								String status = value.toString();
								if(StringUtils.equalsIgnoreCase(status, "true")){
									checkResult =  true;
									break;
								}
							}
						}
						if(!checkResult){
							report.addFault(FaultReport.FAULT.BMC, 
				                    "minios_failure", "BMC TEST return false",
				                    "BMC: spc bmc test failed, maybe lomip issue or spc service issue or wrong spc endpoint");
						}
					}

				}else{
					report.addFault(FaultReport.FAULT.MINIOS, "minios_failure", "spc ep not found", "no spc ep found for this asset:"+m_assetid);
				}
			}
			

		} catch (Exception e) {
			LOG.WARN(Assets.class, "Failure retrieving spc info: " + m_assetid);
		}
		
		return checkResult;
	}
	
	@lombok.Generated
    private boolean processIAASJob(FaultReport report, String jobid) {
        try {
            String joburl = PaasContext.getProperty("iaas.uri") + "job/" + 
                URLEncoder.encode(jobid, "UTF-8") + "?respformat=json";
            LOG.DEBUG(this, "IAAS job parser: " + joburl);
            String resp = IaasManager.getInstance().performWithAuth(joburl, null,
                NetworkUtil.OpType.GET, NetworkUtil.DATA_TIMEOUT, true);
            if (StringUtils.isBlank(resp)) {
                report.addFault(FaultReport.FAULT.IAAS, 
                    "minios_failure", "Reparo bootstrap job not found.",
                    "Asset booted into MiniOS but Reparo returns no job: " + joburl);
                return false;
            }

            JSONObject iaasjob = EntityUtil.getJSON(resp);
            JSONObject jresp = iaasjob.getJSONObject("getJobStatusResponse");
            if (jresp == null || jresp.isNullObject()) {
                report.addFault(FaultReport.FAULT.MINIOS, 
                    "minios_failure", "No Reparo job response found.",
                    "MiniOS: Reparo response to bootstrap job not found.");
                return false;
            }

            JSONObject jstatus = jresp.getJSONObject("jobStatus");
            if (jstatus == null || jstatus.isNullObject()) {
                report.addFault(FaultReport.FAULT.MINIOS, 
                    "minios_failure", "No Reparo bootstrap job status found.",
                    "MiniOS: Reparo status response to bootstrap job not found.");
                return false;
            }


            String execstatus = jstatus.getString("executionStatus");
            report.addStatus("minios_executionstatus", execstatus);
            if ("RUNNING".equals(execstatus) || "SCHEDULED".equals(execstatus)) {
                report.addDetails("Reparo bootstrap job still running.");
                return true;
            }
				
            
            if ("CANCELLED".equals(execstatus) || "PAUSED".equals(execstatus)) {
                report.addFault(FaultReport.FAULT.MINIOS, null,
                    "Reparo bootstrap job was "+execstatus,
                    "MiniOS: Reparo bootstrap job was "+execstatus);
                return false;
            }
            
            String jobmsg = jstatus.getString("statusMessage");
            if (StringUtils.isBlank(jobmsg)) {
                report.addFault(FaultReport.FAULT.MINIOS, 
                    "minios_failure", "No Reparo job status message.", null);
                return false;
            }
            
            if ("COMPLETED".equals(execstatus)) {
                report.addDetails("Reparo bootstrap job completed.");
                return true;
            }

            try {
                JSONObject json = EntityUtil.getJSON(jobmsg);
                String errorcode = null;
                String desc = null;
                if (json.containsKey("errorCode")) {
                    errorcode = json.getString("errorCode");
                }
                if (json.containsKey("exceptionDesc")) {
                    desc = json.getString("exceptionDesc");
                } else if (json.containsKey("errorCodeDesc")) {
                    desc = json.getString("errorCodeDesc");
                }

                if (!StringUtils.isBlank(errorcode) &&
                    !"null".equalsIgnoreCase(errorcode) &&
                    !"0".equals(errorcode) &&
                    !StringUtils.isBlank(desc) &&
                    !"null".equalsIgnoreCase(desc)) {

                    FaultMap fault = IaasFaults.find(errorcode);
                    if (fault != null) {
                        report.addFault(fault.getFault(), "minios_failure",
                            fault.getDescription(),
                            desc + " [ErrorCode: " + errorcode + "]");
                        return false;
                    }
                }
            } catch (Exception be) {
                //ignore
            }

            report.addDetails("Reparo bootstrap failed: " + jobmsg);
            if (jobmsg.indexOf("Exception occured at CREATE_LOM") >= 0) {
                report.addFault(FaultReport.FAULT.IAAS, "minios_failure",
                    "Reparo failure creating LOM.",
                    "Reparo failure creating LOM. Might be an ODB or bubble ID error on the rack or switch.");
                return false;
            }

            if (jobmsg.indexOf("Exception occured at CREATE_FQDN") >= 0) {
                report.addFault(FaultReport.FAULT.MINIOS, "minios_failure",
                    "Reparo failure creating DNS.", null);
                return false;
            }
            
            if (jobmsg.indexOf("Exception occured at POLL_ODB_SYNC") >= 0) {
                report.addFault(FaultReport.FAULT.MINIOS, "minios_failure",
                    "Reparo failure polling ODB.", null);
                return false;
            }
            
            if (jobmsg.indexOf("Exception occured at ADD_UPDATE_INTERFACES") >= 0) {
                report.addFault(FaultReport.FAULT.MINIOS, "minios_failure",
                    "Reparo failed updating interfaces.", null);
                return false;
            }

            if (jobmsg.indexOf("ODB sync timed out") >= 0) {
                report.addFault(FaultReport.FAULT.NETDB, "minios_failure",
                    "NetDB sync timed out.",
                    "Reparo bootstrap failed on NetDB sync time out.");
                return false;
            }
				
            if (jobmsg.indexOf("Disable Console User") >= 0) {
                report.addFault(FaultReport.FAULT.IPMI, "minios_failure",
                    "IPMI disable console failed.",
                    "IPMI disable console user command failed in register asset job.");
                return false;
            }
				
            if (jobmsg.indexOf("ODB::Node does not match ODB::Node::LOM") >= 0) {
                report.addFault(FaultReport.FAULT.ODB, "minios_failure",
                    "ODB Node to LOM mismatch.", 
                    "Node attached in CMS does not match the LOM found in DHCP.");
                return false;
            }
            
            if (jobmsg.indexOf("Create user command") >= 0) {
                report.addFault(FaultReport.FAULT.IPMI, "minios_failure",
                    "LOM user could not be created.",
                    "A LOM user could not be created during registration. Escalate to the OSP team.");
                return false;
            }
                
            if (jobmsg.indexOf("number of disks derived") >= 0) {
                report.addFault(FaultReport.FAULT.IAAS, "minios_failure",
                    "Wrong number of disks found during bootstrapping.", null);
                return false;
            }
            
            if (jobmsg.indexOf("Duplicate dhcp entry for the MacAddress") >= 0) {
                report.addFault(FaultReport.FAULT.ODB, "minios_failure",
                    "DHCP has duplicate MAC address.",
                    "A duplicate DHCP entry for the MAC address was discovered.");
                return false;
            }

            if (jobmsg.indexOf("No matched zone found") >= 0) {
                report.addFault(FaultReport.FAULT.NETDB, "minios_failure",
                    "Forward DNS zone issue.",
                    "A forward zone such as .chd.stratus.ebay.com was missing.");
                return false;
            }
            
            if (jobmsg.indexOf("raid version reported") >= 0) {
                report.addFault(FaultReport.FAULT.RAID, "minios_failure",
                    "The RAID firmware version is incorrect.", null);
                return false;
            }
            
            if (jobmsg.indexOf("physical processor count") >= 0) {
                report.addFault(FaultReport.FAULT.IAAS, "minios_failure",
                    "Physical processor count is wrong.",
                    "An incorrect number of CPUs were found.");
                return false;
            }
            
            if (jobmsg.indexOf("DHCP Operation failed") >= 0) {
                report.addFault(FaultReport.FAULT.MINIOS, "minios_failure",
                    "DHCP operation failed.", null);
                return false;
            }
            
            if (jobmsg.indexOf("connect to iLom") >= 0) {
                report.addFault(FaultReport.FAULT.IPMI, "minios_failure",
                    "ILOM failure during bootstrap.",
                    "Could not connect to ILOM during bootstrap job.");
                return false;
            }
            
            if (jobmsg.indexOf("Failure while adding the static IP address entry") >= 0) {
                report.addFault(FaultReport.FAULT.MINIOS, "minios_failure",
                    "Failure adding static IP.",
                    "DHCP failed attempting to add the static IP address entry.");
                return false;
            }
                            
            if (jobmsg.indexOf("SSH Execution timeout exception while removing host entries from DHCP") >= 0) {
                report.addFault(FaultReport.FAULT.MINIOS, "minios_failure",
                    "SSH execution timeout.",
                    "OSP could not connect to the DHCP server via SSH.");
                return false;
            }
            
            if (jobmsg.indexOf("Could not find the hardwaremodel") >= 0) {
                report.addFault(FaultReport.FAULT.ODB, "minios_failure",
                    "No HW model in CMS.",
                    "Could not find the hardware model in CMS.");
                return false;
            }
            
            if (jobmsg.indexOf("Reconciliation Failed") >= 0) {
                report.addFault(FaultReport.FAULT.MINIOS, "minios_failure",
                    "Reconciliation error.",
                    "Bootstrap of asset failed during reconciliation.");
                return false;
            }				

            if ((jobmsg.indexOf("Asset has 0 ETH2 interface") >= 0) ||  
                (jobmsg.indexOf("Asset has no interface with if-index: 3") >= 0)) {
                report.addFault(FaultReport.FAULT.NETDB, "minios_failure",
                    "ETH2 is not up and found on the network.",
                    "Fatal error, ETH2 not found, investigate MAC error or retry bootstrap.");
                return false;
            }
            
            if ((jobmsg.indexOf("Asset has 0 ETH1 interface") >= 0) || 
                (jobmsg.indexOf("Asset has no interface with if-index: 2") >= 0)) {
                report.addFault(FaultReport.FAULT.NETDB, "minios_failure",
                    "ETH1 is not up and found on the network.",
                    "Fatal error, ETH1 not found, investigate MAC error or retry bootstrap.");
                return false;
            }
				
            if ((jobmsg.indexOf("Asset has 0 ETH0 interface") >= 0) || 
                (jobmsg.indexOf("Asset has no interface with if-index: 1") >= 0)) {
                report.addFault(FaultReport.FAULT.NETDB, "minios_failure",
                    "ETH0 is not up and found on the network.",
                    "Fatal error, ETH0 not found, investigate MAC error or retry bootstrap.");
                return false;
            }

            report.addFault(FaultReport.FAULT.MINIOS, "minios_failure",
                "Reparo bootstrap failure.", jobmsg);
            return false;

        } catch (Exception ex) {
            report.addFault(FaultReport.FAULT.MINIOS, 
                "minios_failure", "Reparo job corrupted.",
                "Failure processing Reparo bootstrap job: " + jobid +
                " Error: " + ex.getMessage());
            LOG.ERROR(this, "Failure processing Reparo bootstrap job: " + jobid + 
                " Error: " + ex.getMessage());
        }

        return false;
    }
    
    
    public static String formatLastReportDate(String dir){
        try {
        	LOG.DEBUG(SKUReport.class, "format last report date:"+dir);
            dir = dir.replace("/", "");
            String dateSplits[] = dir.split("-");
            String dateStr = "";
            for(int i = 0;i<dateSplits.length;i++){
                if(i<2){
                    dateStr+=dateSplits[i]+"-";
                }else if(i==2){
                    dateStr+=dateSplits[i]+" ";
                }else{
                    dateStr+=dateSplits[i]+":";
                }
            }
            dateStr+="00";
            LOG.DEBUG(SKUReport.class,"format result is:"+dateStr);
            return dateStr;
        } catch (Exception e) {
        	LOG.ERROR(SKUReport.class,"format date error"+e);
        }
        return null;
    }
    
}
