package com.ebay.cloud.reparo.util;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.Iterator;

import net.sf.json.JSONObject;

import org.apache.commons.lang3.StringUtils;
import org.apache.http.HttpEntity;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.cms.CMSManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants.DOMAIN;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.SnowTools;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.snow.validation.TicketPriority;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;

public class NotifyCustomerUtil {

    public static boolean notify(JobContext ctx, String description) {
        final JSONObject jsonInput = ctx.getJsonInput();
        JSONObject jsonResult = ctx.getJsonResult();

        String computeType = "";
        if (jsonInput.containsKey(JobConstants.COMPUTETYPE)) {
            computeType = jsonInput.getString(JobConstants.COMPUTETYPE);
        }
        String reservedResource = "";
        if (jsonInput.containsKey(JobConstants.RESERVED_RESOURCE)) {
        	reservedResource = jsonInput.getString(JobConstants.RESERVED_RESOURCE);
        }
        String assetid = "";
        if (jsonInput.containsKey(JobConstants.ID)) {
            assetid = jsonInput.getString(JobConstants.ID);
        }
        String rackid = "";
        if (jsonInput.containsKey(JobConstants.PARENT)) {
            rackid = jsonInput.getString(JobConstants.PARENT);
        }   
        String fqdn = "";
        if (jsonInput.containsKey(JobConstants.NODE_SERVER)) {
            fqdn = jsonInput.getString(JobConstants.NODE_SERVER);
        }           
        String nodeserverip = "";
        if (jsonInput.containsKey(JobConstants.NODE_SERVER_IP)) {
            nodeserverip = jsonInput.getString(JobConstants.NODE_SERVER_IP);
        }
        String cos = "";
        if (jsonInput.containsKey(JobConstants.CLASS_OF_SERVICE)) {
        	cos = jsonInput.getString(JobConstants.CLASS_OF_SERVICE);
        }
        String model = "";
        if (jsonInput.containsKey(JobConstants.MODEL)) {
            model = jsonInput.getString(JobConstants.MODEL);
        }
        String enable = "";
        if (jsonInput.containsKey(JobConstants.ENABLE)) {
            enable = jsonInput.getString(JobConstants.ENABLE);
        }

        try {
            if ("true".equalsIgnoreCase(enable) && DomainConfigManager.getInstance().isDomain(DOMAIN.HADOOP,assetid) || 
            		DomainConfigManager.getInstance().isDomain(DOMAIN.CASSINI,assetid)) { 
                String ticketId = null;   
                
                if (DomainConfigManager.getInstance().isDomain(DOMAIN.HADOOP,assetid)) {
					PaasResponse r = new PaasResponse("notifyHadopRobot", null,
							null, null, null);
					notifyHadoopRobot(r, fqdn);
					if (r.getStatus().getStatusCode() == PaasStatus.OK) {
						ctx.changeJobData(JobStatusEnum.EXECUTING,
								"Notified Hadoop Robot that the asset is healthy: "
										+ r.getStatus().getMessage());
					}
				    //needn't this any more per hadoop
//					} else {
//						ctx.changeJobData(JobStatusEnum.EXECUTING,
//								"Failed to send the healthy asset to Hadoop Robot: "
//										+ r.getStatus().getMessage());
//						JiraClient jclient = JiraClient.getJiraClient();
//						ticketId = jclient.notifyHadoopRobotJira(rackid,
//								assetid, fqdn, model,
//								JobUtil.getJobName(ctx.getJobId().toString()));
//					}
					
                } else if (DomainConfigManager.getInstance().isDomain(DOMAIN.CASSINI,assetid)) {
					PaasResponse r = new PaasResponse("cassiniHealthCheck", null, null, null, null);
					cassiniHealthCheck(r, ctx, fqdn, jsonResult);
					if (r.getStatus().getStatusCode() == PaasStatus.OK) {
						if (r.getStatus().getMessage().indexOf("failed") > 0) {
							jsonResult.put(JobConstants.REIMAGESERVER, true);
							ctx.setResult(jsonResult);
						}
						ctx.changeJobData(JobStatusEnum.EXECUTING, 
								r.getStatus().getMessage());
					} else {
						if (r.getStatus().getMessage().indexOf("unhealthy") > 0) {
							jsonResult.put(JobConstants.REASON, FaultReport.FAULT.CASSINIERROR.toString());
							jsonResult.put(JobConstants.ERROR_MSG, r.getStatus().getMessage());
			                ctx.setResult(jsonResult);
							ctx.changeJobData(JobStatusEnum.ERROR, 
									r.getStatus().getMessage());
							return false;
						} else {
							IndexManager indexManager = IndexManager.getInstance();
			                EntityResult tresult = indexManager.tickets(indexManager.getMaster(), assetid, true);
			                if (tresult != null && tresult.getTotalNum() > 0) {
			                    for (Entity ticket : tresult.getResult()) {
			                        if (BuildTickets.TYPE_SEARCHOPS.equals(ticket.get(StateConstants.TICKETTYPE))) {
			                            ctx.changeJobData(JobStatusEnum.EXECUTING,
			                            		"Reparo health check succeeded. Tried executing cassini health check. "
												+ r.getStatus().getMessage() + " Marking the asset healthy. " +
												"SASRV ticket already opened for asset " + 
												ticket.get(StateConstants.ID));
			                            return false;
			                        }
			                    }
			                }
							
							String title = "Tried executing cassini health check. "
									+ r.getStatus().getMessage();
							TraceAndSnowService traceService = TraceAndSnowService.getService();
							
							String extraInfo = SnowTools.addExtraInfoForSASRVTikcet(assetid, rackid);
							description = description + "\n" + extraInfo;
							
							ticketId = traceService.createSASRV(rackid, assetid, null, nodeserverip, 
									cos, null, title, description, TraceAndSnowService.SEARCH_TYPE,
									TraceAndSnowService.SEARCH_SUBTYPE, TraceAndSnowService.SEARCH_APP, null, 
									ctx.getJobStateData().getOwner(), null, null, TicketPriority.STANDARD);
							ctx.changeJobData(JobStatusEnum.EXECUTING,
									"Reparo health check succeeded. Tried executing cassini health check. "
											+ r.getStatus().getMessage() + " Marking the asset healthy.");
						}
					}
                }
                
                if (!StringUtils.isBlank(ticketId) && !StringUtils.startsWithIgnoreCase(ticketId, "Failure creating ticket")) {
                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
                        "Created ticket: " + ticketId);                  
                }
            }
            if ("true".equalsIgnoreCase(enable) && (DomainConfigManager.getInstance().isDomain(DOMAIN.CAL,assetid))) {
            	JSONObject result = getTinkerPostfixResult(fqdn);
				if (result == null) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "No response received from the Tinker Postfix Api.");					
				}
				if (result != null && result.containsKey("managed_by_mops") && 
						result.containsKey("delete_compute") && result.containsKey("success")) {
					boolean jsonManagedByMops = result.getBoolean("managed_by_mops");
					boolean jsonDeleteCompute = result.getBoolean("delete_compute");
					boolean jsonSuccess = result.getBoolean("success");
					if (jsonSuccess && jsonManagedByMops && jsonDeleteCompute) {						
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Tinker Postfix Api returned  the action: DeleteCompute.");
					}
				}
				jsonResult.put(JobConstants.DELETECOMPUTE, true);
				jsonResult.put(JobConstants.FORCE, true);
				ctx.setResult(jsonResult);
				return true;
            }
        } catch (Exception e) {
            LOG.ERROR(NotifyCustomerUtil.class, e, "Exception occured while creating ticket.");
            ctx.changeJobData(JobStatusEnum.ERROR, e,
                "Exception occured while creating ticket.");
            return false;
        }
        return true;
    }
    
    public static JSONObject getTinkerPostfixResult(String server) {
		String url = PaasContext.getProperty("tinker.postfix.uri") + server;
		try {
			String result = NetworkUtil.perform(url, null, 
                    NetworkUtil.OpType.GET, null, null, null, 
                    null, null, NetworkUtil.DATA_TIMEOUT, false);
			if (result == null) {
				return null;
			}

			if (!StringUtils.isBlank(result)) {
				LOG.DEBUG(NotifyCustomerUtil.class, "Result:" + result);
				return JSONObject.fromObject(result);
			}
		} catch (Exception se) {
			LOG.WARN(FaultReport.class, se, "Failure calling Tinker API");
		}
		return null;
	}
    
	public static JSONObject getJSON(String url, final HttpEntity httpEntity, String authKey) {
		try {
			NetworkResponse resp = NetworkUtil.performPaas(url, httpEntity,
					OpType.POST, authKey, null, null, null, null,
					NetworkUtil.HADOOP_TIMEOUT, null);
			if (resp == null) {
				return null;
			}

			String respBody = resp.getBody();
			if (!StringUtils.isBlank(respBody)) {
				LOG.DEBUG(NotifyCustomerUtil.class, "Resp:" + respBody);
				return JSONObject.fromObject(respBody);
			}
		} catch (Exception se) {
			LOG.WARN(NotifyCustomerUtil.class, se, "Failure quering PAAS");
		}
		return null;
	}

	public static void notifyHadoopRobot(PaasResponse r, String fqdn) {

		String url = PaasContext.getProperty("hadooprobot.rest.uri")
				+ "/take_action/?node=" + fqdn
				+ "&action=report2robot_after_remediation";
		String authKey = PaasContext.getProperty("hadooprobot.api.authKey");

		JSONObject result;
		try {
			result = getJSON(url, null, authKey);
			if (result == null) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("No response, opening Jira");
			}
			if (result != null && result.containsKey("success")) {
				boolean jsonSuccess = result.getBoolean("success");
				if (jsonSuccess) {
					String jsonResponse = result.getString("response");
					r.getStatus().setStatusCode(PaasStatus.OK);
					r.getStatus().setMessage(jsonResponse);
				} else {
					if (result.containsKey("exception")) {
						String jsonException = result.getString("exception");
						r.getStatus().setStatusCode(PaasStatus.ERROR);
						r.getStatus().setMessage(jsonException);
					} else {
						r.getStatus().setStatusCode(PaasStatus.ERROR);
						r.getStatus().setMessage("There is no exception message in the response");
					}
				}
			}
		} catch (Exception e) {
			LOG.ERROR(NotifyCustomerUtil.class,
					"Exception occured while notifying the hadoop robot for "
							+ fqdn + "" + e.getMessage());
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage(e.getMessage() + " Exception occured, opening Jira");
		}
	}
	
	public static void cassiniHealthCheck(PaasResponse r, JobContext ctx, String fqdn, JSONObject jsonResult ) {
		String url = PaasContext.getProperty("cassini.health.rest.uri");
		CMSManager cmsManager = StateServer.getInstance().getCMSManager();
		String token = cmsManager.getAuth(CMSManager.AUTH_REPARO, 
                PaasContext.getProperty("cms.reparo.username"),
                PaasContext.getProperty("cms.reparo.password"));
		String input = buildPostContent(url, fqdn, token);
		
		ctx.changeJobData(JobStatusEnum.EXECUTING, "Cassini health check URL: " + input);
		
		JSONObject result;
		try {
			result = getJSON(input, null, null);
			if (result == null) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("No response from cassini health check api, opening SASRV.");
			}
			if (result != null && result.containsKey("OverallSystemHealth")) {
				String jsonResponse = result.getString("OverallSystemHealth");
				if (StringUtils.equals(jsonResponse, "Healthy")) {
					r.getStatus().setStatusCode(PaasStatus.OK);
					r.getStatus().setMessage("Cassini health check succeeded");
				} else {
					if (result.containsKey("Unhealthy")) {
						JSONObject jsonResp = result.getJSONObject("Unhealthy");
						StringBuilder errors = new StringBuilder();
						Iterator iter = jsonResp.keys();
						while(iter.hasNext()){ 
							String key = (String)iter.next(); 
							String value = jsonResp.getString(key); 
							errors.append(key + " : " + value + "<br/>");							
							if (StringUtils.equals(key, "ReImage") && StringUtils.equals(value, "Yes")) {
								r.getStatus().setStatusCode(PaasStatus.OK);
								r.getStatus().setMessage("Cassini health check failed, asset is unhealthy: <br/>"+ errors.toString());
								return;
							}
						}
						r.getStatus().setStatusCode(PaasStatus.ERROR);
						r.getStatus().setMessage("Cassini health check failed, asset is unhealthy: <br/>"+ errors.toString());
					}
					if (result.containsKey("Priority")) {
						jsonResult.put("Priority", result.get("Priority"));
						ctx.setResult(jsonResult);
					}
					if (result.containsKey("HWFailure")) {
						jsonResult.put("HWFailure", result.get("HWFailure"));
						ctx.setResult(jsonResult);
					}
				}
			} else if (result !=null && result.containsKey("ERROR")) {
				String jsonException = result.getString("ERROR");
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("Cassini health check returned the following error: " + jsonException);
			}
		} catch (Exception e) {
			LOG.ERROR(NotifyCustomerUtil.class,
					"Exception occured while performing Cassini health check for "
							+ fqdn + "" + e.getMessage());
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Following exception occured while performing Cassini health check for "
							+ fqdn + ": "+ e.getMessage() + " Opening SASRV.");
			
		}
	}
	
	public static String buildPostContent(String url, String fqdn, String authkey) {
		try {
			url += "?node="+fqdn+"&token="+URLEncoder.encode(authkey, "UTF-8");
	        return url;
		} catch (UnsupportedEncodingException e) {
			LOG.ERROR(NotifyCustomerUtil.class,
			          "Exception occured while encoding cms token "
			              + e.getMessage());
			return null;
		}
	}

}
