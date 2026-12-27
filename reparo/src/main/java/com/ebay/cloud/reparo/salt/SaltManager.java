package com.ebay.cloud.reparo.salt;

import java.util.*;
import java.util.concurrent.*;

import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.db.mongo.data.MongoSaltAuditData;
import com.ebay.cloud.reparo.db.mongo.data.MongoSaltAuditDataDao;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.workflow.engine.RestTemplateService;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.ebay.cloud.reparo.workflow.util.JsonPathService;
import org.apache.commons.codec.binary.Base64;
import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpEntity;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.*;

public class SaltManager
{
	private static SaltManager s_instance = null;
	private static Initializable s_initializable = null;
	public static int RETRY_SEC = PaasContext.getIntProperty("salt.retry.interval", 20);
	public static int DISTRO_RETRY_SEC = PaasContext.getIntProperty("salt.distro.retry.interval", 60);
	public static int POLL_RETRY_SEC = PaasContext.getIntProperty("salt.poll.retry.interval", 3);
	public static int RETRIES = PaasContext.getIntProperty("salt.retries", 5);
	public static int BM_SHUTDOWN_RETRIES = PaasContext.getIntProperty("salt.shutdown.retries", 2);
	public static int SALT_NORESP_RETRIES = PaasContext.getIntProperty("salt.noresp.retries", 3);
	public static int VM_SHUTDOWN_RETRIES = PaasContext.getIntProperty("salt.vm.shutdown.retries", 10);
	public static int VALIDATE_PATCH_RETRIES = PaasContext.getIntProperty("salt.validate.patch.retries", 15);
	public static int JOB_TIMEOUT = PaasContext.getIntProperty("salt.job.timeout", 1200);
	public static int GIT_CLONE_TIMEOUT = PaasContext.getIntProperty("salt.job.gitclone.timeout", 60);
	public static int DOWNLOAD_TIMEOUT = PaasContext.getIntProperty("salt.job.download.timeout", 60);
	public static int CHECK_JOB_RESULT_TIMEOUT = PaasContext.getIntProperty("salt.job.get.log.timeout", 60);
	private String authuser = PaasContext.getProperty("salt.auth.username");
	private String authpass = PaasContext.getProperty("salt.auth.password");
	private String miniosAuthUser = PaasContext.getProperty("salt.minios.auth.username");
	private String miniosAuthpass = PaasContext.getProperty("salt.minios.auth.password");

	private String authkey = null; //new String(Base64.encodeBase64((authuser + ":" + authpass).getBytes()));
	private String devauthuser = PaasContext.getProperty("salt.dev.auth.username");
	private String devauthpass = PaasContext.getProperty("salt.dev.auth.password");
	private String devauthkey = new String(Base64.encodeBase64((devauthuser + ":" + devauthpass).getBytes()));
	
	private String sddzauthuser = PaasContext.getProperty("salt.sddz.auth.username");
	private String sddzauthpass = PaasContext.getProperty("salt.sddz.auth.password");
	private String sddzauthkey = new String(Base64.encodeBase64((sddzauthuser + ":" + sddzauthpass).getBytes()));
	
	private String miniosAuthKey = new String(Base64.encodeBase64((miniosAuthUser + ":" + miniosAuthpass).getBytes()));
	private volatile long slcLastAuth = 0;
	private volatile long lvsLastAuth = 0;
	private volatile long phxLastAuth = 0;
	private volatile String slcAuthToken = null;
	private volatile String lvsAuthToken = null;
	private volatile String phxAuthToken = null;
	public static final int OK = 200;
	public static final int INPROGRESS = 100;
	public static final int RETRY = 400;
	public static final int ERROR = 500;
	public static final int NORESPONSE = 300;
	public static final int INCONCLUSIVE = 600;

	//private MongoSaltAuditDataDao mongoSaltAuditDataDao;

	public static SaltManager getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		if (s_instance == null) {
			LOG.FATAL(SaltManager.class, Thread.currentThread().getStackTrace(),
					"Salt manager is not initialized!");
		}
		return s_instance;
	}

	public static void setInstance(SaltManager saltManager) {
		s_instance = saltManager;
	}

	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			BaseInitializable initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
					s_instance = new SaltManager();
				}
				protected void shutdown(final InitializationContext context) {
					s_initializable = null;
				}
			};
			s_initializable = initializable;
			return s_initializable;
		}
		return s_initializable;
	}

	public SaltManager() {
		LOG.INFO(this, "SaltManager initialized.");
		//mongoSaltAuditDataDao = new MongoSaltAuditDataDao();
	}

	@lombok.Generated
	private String getResp(String query, HttpEntity httpEntity, OpType op, String authkey) {
		return getResp(query, httpEntity, op, authkey, SALT_NORESP_RETRIES, NetworkUtil.DATA_TIMEOUT);
	}

	@lombok.Generated
	private String getResp(String query, HttpEntity httpEntity, OpType op, String authkey, int retries, int timeout) {
		int counter = 0;
		boolean failed = false;
		String response = null;
		do {
			try {
				if (counter > 0) {
					Thread.sleep(POLL_RETRY_SEC * 1000);
				}
				counter++;
			
				response = NetworkUtil.performSaltCall(query, httpEntity, op, authkey, null,null,null, 
						null, timeout, false);
				LOG.INFO(SaltManager.class, "Salt api response in attempt: "+counter + " -" + response);
			} catch (Exception e) {
				LOG.INFO(this, e, "Exception executing salt api: " + e.getMessage());
			}
			failed = StringUtils.isBlank(response);
		} while (counter<retries && failed);
		return response;
	}
	
	@lombok.Generated
	private boolean isValueBlank(String response) {
		JSONObject result = null;
		if (!StringUtils.isBlank(response)) {
			result = JSONObject.fromObject(response);
		}
		if (result != null && result.containsKey("return")) {
			JSONArray json = result.getJSONArray("return");
			JSONObject res = json.getJSONObject(0);
			if (!res.isEmpty() && res.size()>0) {
				return false;
			}
		}
		return true;
	}
	
	@lombok.Generated
	public String getJobId(String host, String cmd) {
		String sjid = null;
		String url = null;
		String auth = null;
		if (StringUtils.containsIgnoreCase(host, "dev.ebayc3.com")) {
			url = PaasContext.getProperty("salt.dev.auth.url");
			auth = devauthkey;
		} else {
			url = PaasContext.getProperty("salt.auth.url");
			auth = authkey;
		}
		url = url + "run?lookup_type=hosts&target_type=compute&hosts=" + host;
		try {
			JSONArray req = new JSONArray();
			JSONObject request = new JSONObject();
			request.put("client", "local_async");
			request.put("fun", "cmd.run");
			request.put("eauth", "auto");
			JSONObject subreq = new JSONObject();
			subreq.put("cmd", cmd);
			subreq.put("shell", "/bin/sh");
			request.put("kwarg", subreq);
			req.add(request);
			
			StringEntity stEntity;
			HttpEntity httpEntity = null;
			if (req != null && (req instanceof JSONArray)) {
				stEntity = new StringEntity(req.toString(), "UTF-8");
				stEntity.setContentType("application/json");
				httpEntity = stEntity;
			}
			String response = getResp(url, httpEntity, NetworkUtil.OpType.POST, auth);
			LOG.INFO(SaltManager.class, "Salt api response: " + response);
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				result = JSONObject.fromObject(response);
			}
			if (result != null && result.containsKey("jid")) {
				sjid = result.getString("jid");
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to submit the Salt job with cmd: " + cmd);
		}
		return sjid;
	}
	
	@lombok.Generated
	public Entity checkHealthStatus(PaasResponse r, String host, String sjid) {
		String url = null;
		String auth = null;
		if (StringUtils.containsIgnoreCase(host, "dev.ebayc3.com")) {
			url = PaasContext.getProperty("salt.dev.auth.url");
			auth = devauthkey;
		} else {
			url = PaasContext.getProperty("salt.auth.url");
			auth = authkey;
		}
		url = url + "jobs/" + sjid;
		
		Entity ent = null;
		try {
			String response = getResp(url, null, NetworkUtil.OpType.POST, auth);
			LOG.INFO(SaltManager.class, "Salt health check response for host: " + host + " - " + response);
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				result = JSONObject.fromObject(response);
			}
			if (result != null && result.containsKey("return")) {
				JSONArray json = result.getJSONArray("return");
				JSONObject res = json.getJSONObject(0);
				if (res != null && res.containsKey("Complete")) {
					if (StringUtils.equals("true", res.getString("Complete"))) {
						ent = new Entity(Entity.SALT_SERVICE, "health", host);
						if (res.containsKey("Result")) {
							JSONObject fres = res.getJSONObject("Result");
							if (fres != null && fres.containsKey(host)) {
								JSONObject fresult = fres.getJSONObject(host);
								if (fresult != null && fresult.containsKey("return")) {
									String hvalue = fresult.getString("return");
									String neededResult = hvalue.substring(hvalue.indexOf("json_output:")+13, hvalue.length());
									JSONObject neededJson = JSONObject.fromObject(neededResult);
									if(neededJson.containsKey("health_status")) {
										ent.set("status", neededJson.getString("health_status"));
										if(neededJson.containsKey("rebooted")) {
											ent.set("rebooted", neededJson.getString("rebooted"));
										}
										if(neededJson.containsKey("bios_version")) {
											ent.set("biosversion", neededJson.getString("bios_version"));
										}
										if(neededJson.containsKey("bmc_version")) {
											ent.set("bmcversion", neededJson.getString("bmc_version"));
										}
									} else if (neededJson.containsKey("failure_msg")) {
										r.getStatus().setStatusCode(ERROR);
										r.getStatus().setMessage("Failure_msg returned by salt health check api: "+ neededJson.getString("failure_msg"));
									}
								}
							}
						}
					} else {
						LOG.INFO(this, "Health check response completed: false");
						r.getStatus().setStatusCode(NORESPONSE);
						r.getStatus().setMessage("No response received from salt job: " + sjid);
					}
				}
			} else {
				r.getStatus().setStatusCode(NORESPONSE);
				r.getStatus().setMessage("No response received from salt job: " + sjid);
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception polling health check salt job for host: " + host);
			r.getStatus().setStatusCode(NORESPONSE);
			r.getStatus().setMessage("Exception: " + e.getMessage());
		}
		return ent;
	}
	
	@lombok.Generated
	public JSONObject checkSalt(PaasResponse r, String host, String sjid) {
		String url = PaasContext.getProperty("salt.auth.url") + "jobs/" + sjid;
		JSONObject result = null;
		try {
			String response = getResp(url, null, NetworkUtil.OpType.POST, authkey);
			LOG.INFO(SaltManager.class, "saltTest response for url: " + url + " - " + response);			
			if (!StringUtils.isBlank(response)) {
				result = JSONObject.fromObject(response);
				r.getStatus().setStatusCode(OK);
			}else {
				r.getStatus().setStatusCode(NORESPONSE);
				r.getStatus().setMessage("No response received from salt job: " + sjid);
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception polling details salt job for host: " + host);
			r.getStatus().setMessage("Exception: " + e.getMessage());
		}		
		return result;
	}
	
	@lombok.Generated
	public List<Entity> checkUpgradeDetails(PaasResponse r, String host, String sjid) {
		String url = PaasContext.getProperty("salt.auth.url") + "jobs/" + sjid;
		List<Entity> elist = new ArrayList<Entity>();
		try {
			String response = getResp(url, null, NetworkUtil.OpType.POST, authkey);
			//LOG.INFO(SaltManager.class, "Salt upgrade details response for host: " + host + " - " + response);
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				result = JSONObject.fromObject(response);
			}
			if (result != null && result.containsKey("return")) {
				JSONArray json = result.getJSONArray("return");
				JSONObject res = json.getJSONObject(0);
				if (res != null && res.containsKey("Complete")) {
					if (StringUtils.equals("true", res.getString("Complete"))) {
						if (res.containsKey("Result")) {
							JSONObject fres = res.getJSONObject("Result");
							if (fres != null && fres.containsKey(host)) {
								JSONObject fresult = fres.getJSONObject(host);
								if (fresult != null && fresult.containsKey("return")) {
									String hvalue = fresult.getString("return");
									//extract the json response hardcoded in the String value returned by Salt
									String neededResult = hvalue.substring(hvalue.indexOf("json_output:")+13, hvalue.length());
									JSONObject neededJson = JSONObject.fromObject(neededResult);
									if(neededJson.containsKey("result")) {
										JSONArray packages = neededJson.getJSONArray("result");
										if (packages.size() > 0) {
											for(int i = 0; i < packages.size() ; i++){
												Entity epkg = new Entity(Entity.SALT_SERVICE, "package", host);
												JSONObject pkg = packages.getJSONObject(i);
												epkg.set("package", pkg.getString("Package"));
												epkg.set("installed", pkg.getString("Installed"));
												epkg.set("available", pkg.getString("Available"));
												elist.add(epkg);
											}
										} else {
											r.getStatus().setMessage("There are no packages available for upgrade.");
										}
									} else {
										r.getStatus().setStatusCode(NORESPONSE);
										r.getStatus().setMessage("Json response is null");
									}
								}
							}
						}
					} else {
						LOG.INFO(this, "Upgrade-details response completed: false");
						r.getStatus().setStatusCode(NORESPONSE);
						r.getStatus().setMessage("No response received from salt job: " + sjid);
					}
				}
			} else {
				r.getStatus().setStatusCode(NORESPONSE);
				r.getStatus().setMessage("No response received from salt job: " + sjid);
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception polling upgrade details salt job for host: " + host);
			r.getStatus().setMessage("Exception: " + e.getMessage());
		}
		LOG.INFO(this, "Salt upgrade-details API for host: " + host + " returned " + elist.size() + " packages.");
		return elist;
	}
	
	@lombok.Generated
	public String getPatchingJob(PaasResponse r, String host, String sjid) {
		String url = null;
		String auth = null;
		if (StringUtils.containsIgnoreCase(host, "dev.ebayc3.com")) {
			url = PaasContext.getProperty("salt.dev.auth.url");
			auth = devauthkey;
		} else {
			url = PaasContext.getProperty("salt.auth.url");
			auth = authkey;
		}
		url = url + "jobs/" + sjid;
		String pjid = null;
		try {
			String response = getResp(url, null, NetworkUtil.OpType.POST, auth);
			LOG.INFO(SaltManager.class, "Salt patching response for host: " + host + " - " + response);
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				result = JSONObject.fromObject(response);
			}
			if (result != null && result.containsKey("return")) {
				JSONArray json = result.getJSONArray("return");
				JSONObject res = json.getJSONObject(0);
				if (res != null && res.containsKey("Complete")) {
					if (StringUtils.equals("true", res.getString("Complete"))) {
						if (res.containsKey("Result")) {
							JSONObject fres = res.getJSONObject("Result");
							if (fres != null && fres.containsKey(host)) {
								JSONObject fresult = fres.getJSONObject(host);
								if (fresult != null && fresult.containsKey("return")) {
									String hvalue = fresult.getString("return");
									String neededResult = hvalue.substring(hvalue.indexOf("json_output:")+13, hvalue.length());
									JSONObject neededJson = JSONObject.fromObject(neededResult);
									if(neededJson.containsKey("status")) {
										if (StringUtils.equals("success", neededJson.getString("status"))) {
											pjid = neededJson.getString("job");	
										} else if (StringUtils.equals("failed", neededJson.getString("status"))) {
											r.getStatus().setMessage("Failure_msg returned by salt patching api: "+ neededJson.getString("failure_msg"));
										}
									}
								}
							}
						}
					} else {
						LOG.INFO(this, "Submit patching response completed: false");
						r.getStatus().setStatusCode(NORESPONSE);
						r.getStatus().setMessage("No response received from salt job: " + sjid);
					}
				}
			} else {
				r.getStatus().setStatusCode(NORESPONSE);
				r.getStatus().setMessage("No response received from salt job: " + sjid);
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception starting patching through salt api.");
			r.getStatus().setStatusCode(NORESPONSE);
			r.getStatus().setMessage("Exception: " + e.getMessage());
		}
		return pjid;
	}
	
	@lombok.Generated
	public boolean checkHostPatchStatus(PaasResponse r, String host, String sjid) {		
		String url = null;
		String auth = null;
		if (StringUtils.containsIgnoreCase(host, "dev.ebayc3.com")) {
			url = PaasContext.getProperty("salt.dev.auth.url");
			auth = devauthkey;
		} else {
			url = PaasContext.getProperty("salt.auth.url");
			auth = authkey;
		}
		url = url + "jobs/" + sjid;
		try {
			String response = getResp(url, null, NetworkUtil.OpType.POST, auth);
			LOG.INFO(SaltManager.class, "Salt patching status response for host: " + host + " - " + response);
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				result = JSONObject.fromObject(response);
			}
			if (result != null && result.containsKey("return")) {
				JSONArray json = result.getJSONArray("return");
				JSONObject res = json.getJSONObject(0);
				if (res != null && res.containsKey("Complete")) {
					if (StringUtils.equals("true", res.getString("Complete"))) {
						if (res.containsKey("Result")) {
							JSONObject fres = res.getJSONObject("Result");
							if (fres != null && fres.containsKey(host)) {
								JSONObject fresult = fres.getJSONObject(host);
								if (fresult != null && fresult.containsKey("return")) {
									String hvalue = fresult.getString("return");
									String neededResult = hvalue.substring(hvalue.indexOf("json_output:")+13, hvalue.length());
									JSONObject neededJson = JSONObject.fromObject(neededResult);
									if(neededJson.containsKey("status")) {
										if (StringUtils.equals("success", neededJson.getString("status"))) {
											r.getStatus().setStatusCode(OK);
											return true;	
										} else if (StringUtils.equals("success_retry", neededJson.getString("status"))) {
											r.getStatus().setStatusCode(RETRY);
											return true;
										} else if (StringUtils.equals("in_progress", neededJson.getString("status"))) {
											r.getStatus().setStatusCode(INPROGRESS);
											return true;
										} else if (StringUtils.equals("failed", neededJson.getString("status"))) {
											r.getStatus().setStatusCode(ERROR);
											r.getStatus().setMessage("Failure_msg returned by salt api: " + neededJson.getString("failure_msg"));
											return false;
										} else if (StringUtils.equals("inconclusive", neededJson.getString("status"))) {
											r.getStatus().setStatusCode(INCONCLUSIVE);
											r.getStatus().setMessage("Failure_msg returned by salt api: " + neededJson.getString("failure_msg"));
											return false;
										}
									}
								}
							}
						}
					} else {
						LOG.INFO(this, "Poll patching status response completed: false");
						r.getStatus().setStatusCode(NORESPONSE);
						r.getStatus().setMessage("No response received from salt job: " + sjid);
					}
				}
			} else {
				r.getStatus().setStatusCode(NORESPONSE);
				r.getStatus().setMessage("No response received from salt job: " + sjid);
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception checking salt patching status.");
			r.getStatus().setStatusCode(NORESPONSE);
			r.getStatus().setMessage("Exception checking salt job: " + sjid + ". " + e.getMessage());
			return false;
		}
		return false;
	}
	
	@lombok.Generated
	public boolean checkHostRebootStatus(PaasResponse r, String host, String sjid) {		
		String url = null;
		String auth = null;
		if (StringUtils.containsIgnoreCase(host, "dev.ebayc3.com")) {
			url = PaasContext.getProperty("salt.dev.auth.url");
			auth = devauthkey;
		} else {
			url = PaasContext.getProperty("salt.auth.url");
			auth = authkey;
		}
		url = url + "jobs/" + sjid;
		try {
			String response = getResp(url, null, NetworkUtil.OpType.POST, auth);
			LOG.INFO(SaltManager.class, "Salt reboot status response for host: " + host + " - " + response);
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				result = JSONObject.fromObject(response);
			}
			if (result != null && result.containsKey("return")) {
				JSONArray json = result.getJSONArray("return");
				JSONObject res = json.getJSONObject(0);
				if (res != null && res.containsKey("Complete")) {
					if (StringUtils.equals("true", res.getString("Complete"))) {
						if (res.containsKey("Result")) {
							JSONObject fres = res.getJSONObject("Result");
							if (fres != null && fres.containsKey(host)) {
								JSONObject fresult = fres.getJSONObject(host);
								if (fresult != null && fresult.containsKey("return")) {
									String hvalue = fresult.getString("return");
									String neededResult = hvalue.substring(hvalue.indexOf("json_output:")+13, hvalue.length());
									JSONObject neededJson = JSONObject.fromObject(neededResult);
									if(neededJson.containsKey("status")) {
										if (StringUtils.equals("success", neededJson.getString("status"))) {
											return true;	
										} else {
											r.getStatus().setMessage("Reboot status: " + neededJson.getString("status"));
											return false;
										}
									}
								}
							}
						}
					} else {
						LOG.INFO(this, "Submit reboot response completed: false");
						r.getStatus().setStatusCode(NORESPONSE);
						r.getStatus().setMessage("No response received from salt job: " + sjid);
					}
				}
			} else {
				r.getStatus().setStatusCode(NORESPONSE);
				r.getStatus().setMessage("No response received from salt job: " + sjid);
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception rebooting the host through salt api.");
			r.getStatus().setStatusCode(NORESPONSE);
			r.getStatus().setMessage("Exception: " + e.getMessage());
			return false;
		}
		return false;
	}
	
	@lombok.Generated
	public boolean checkVMShutdownStatus(PaasResponse r, String host, String sjid) {		
		String url = PaasContext.getProperty("salt.auth.url") + "jobs/" + sjid;		
		try {
			String response = getResp(url, null, NetworkUtil.OpType.POST, authkey);
			LOG.INFO(SaltManager.class, "Salt VM shutdown status response for HV: " + host + " - " + response);
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				result = JSONObject.fromObject(response);
			}
			if (result != null && result.containsKey("return")) {
				JSONArray json = result.getJSONArray("return");
				JSONObject res = json.getJSONObject(0);
				if (res != null && res.containsKey("Complete")) {
					if (StringUtils.equals("true", res.getString("Complete"))) {
						if (res.containsKey("Result")) {
							JSONObject fres = res.getJSONObject("Result");
							if (fres != null && fres.containsKey(host)) {
								JSONObject fresult = fres.getJSONObject(host);
								if (fresult != null && fresult.containsKey("return")) {
									String hvalue = fresult.getString("return");
									String neededResult = hvalue.substring(hvalue.indexOf("json_output:")+13, hvalue.length());
									JSONObject neededJson = JSONObject.fromObject(neededResult);
									if(neededJson.containsKey("status")) {
										if (StringUtils.equals("success", neededJson.getString("status"))) {
											return true;	
										} else {
											r.getStatus().setMessage("VM shutdown status: " + neededJson.getString("status"));
											return false;
										}
									}
								}
							}
						}
					} else {
						LOG.INFO(this, "VM shutdown response completed: false");
						r.getStatus().setStatusCode(NORESPONSE);
						r.getStatus().setMessage("No response received from salt job: " + sjid);
					}
				}
			} else {
				r.getStatus().setStatusCode(NORESPONSE);
				r.getStatus().setMessage("No response received from salt job: " + sjid);
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception submitting VM shutdown through salt api.");
			r.getStatus().setStatusCode(NORESPONSE);
			r.getStatus().setMessage("Exception: " + e.getMessage());
			return false;
		}
		return false;
	}
	
	@lombok.Generated
	public boolean checkFixVMStatus(PaasResponse r, String host, String uuid, String sjid) {		
		String url = PaasContext.getProperty("salt.auth.url") + "jobs/" + sjid;		
		try {
			String response = getResp(url, null, NetworkUtil.OpType.POST, authkey);
			LOG.INFO(SaltManager.class, "Salt fix VM status response for HV: " + host + ", VM uuid: " + uuid + " - " + response);
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				result = JSONObject.fromObject(response);
			}
			if (result != null && result.containsKey("return")) {
				JSONArray json = result.getJSONArray("return");
				JSONObject res = json.getJSONObject(0);
				if (res != null && res.containsKey("Complete")) {
					if (StringUtils.equals("true", res.getString("Complete"))) {
						if (res.containsKey("Result")) {
							JSONObject fres = res.getJSONObject("Result");
							if (fres != null && fres.containsKey(host)) {
								JSONObject fresult = fres.getJSONObject(host);
								if (fresult != null && fresult.containsKey("return")) {
									String hvalue = fresult.getString("return");
									String neededResult = hvalue.substring(hvalue.indexOf("json_output:")+13, hvalue.length());
									JSONObject neededJson = JSONObject.fromObject(neededResult);
									if(neededJson.containsKey("status")) {
										if (StringUtils.equals("success", neededJson.getString("status"))) {
											r.getStatus().setStatusCode(OK);
											return true;	
										} else if (StringUtils.equals("failed", neededJson.getString("status"))) {
											r.getStatus().setStatusCode(ERROR);
											r.getStatus().setMessage("Failure_msg returned by salt api: " + neededJson.getString("failure_msg"));
											return false;
										}
									}
								}
							}
						}
					} else {
						LOG.INFO(this, "Fix VM status response completed: false");
						r.getStatus().setStatusCode(NORESPONSE);
						r.getStatus().setMessage("No response received from salt job: " + sjid);
					}
				}
			} else {
				r.getStatus().setStatusCode(NORESPONSE);
				r.getStatus().setMessage("No response received from salt job: " + sjid);
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception checking salt patching status.");
			r.getStatus().setStatusCode(ERROR);
			r.getStatus().setMessage("Exception: " + e.getMessage());
			return false;
		}
		return false;
	}
	
	@lombok.Generated
	public boolean checkRemoteCommandExecStatus(PaasResponse r, String host, String sjid) {		
		String url = PaasContext.getProperty("salt.auth.url") + "jobs/" + sjid;		
		try {
			String response = getResp(url, null, NetworkUtil.OpType.POST, authkey);
			LOG.INFO(SaltManager.class, "Remote command execution on host: " + host + " - " + response);
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				result = JSONObject.fromObject(response);
			}
			if (result != null && result.containsKey("return")) {
				JSONArray json = result.getJSONArray("return");
				JSONObject res = json.getJSONObject(0);
				if (res != null && res.containsKey("Complete")) {
					if (StringUtils.equals("true", res.getString("Complete"))) {
						r.getStatus().setStatusCode(OK);
						return true;
					} else {
						r.getStatus().setStatusCode(INPROGRESS);
						return false;
					}
				}
			} else {
				r.getStatus().setStatusCode(NORESPONSE);
				r.getStatus().setMessage("No response received from salt job: " + sjid);
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception executing the user specified command through salt.");
			r.getStatus().setStatusCode(NORESPONSE);
			r.getStatus().setMessage("Exception: " + e.getMessage());
			return false;
		}
		return false;
	}
	
	@lombok.Generated
	public HashMap<String, String> checkSaltStatus(PaasResponse r, String hosts) {
		return checkSaltStatus(r, hosts, SALT_NORESP_RETRIES, NetworkUtil.DATA_TIMEOUT);
	}

	@lombok.Generated
	public HashMap<String, String> checkSaltStatus(PaasResponse r, String hosts, int retries, int timeout) {
		String url = null;
		String auth = null;
		String[] inputlist = hosts.split("[\\s,]+");
		for(String host : inputlist) {
			if (StringUtils.containsIgnoreCase(host, "dev.ebayc3.com")) {
				url = PaasContext.getProperty("salt.dev.auth.url");
				auth = devauthkey;
			} else {
				url = PaasContext.getProperty("salt.auth.url");
				auth = authkey;
			}
			break;
		}
		url = url + "ping";
		
		HashMap<String, String> statusMap = new HashMap<String, String>();
		try {
			JSONObject request = new JSONObject();
			request.put("hosts", hosts);
			StringEntity stEntity;
			HttpEntity httpEntity = null;
			if (request != null && (request instanceof JSONObject)) {
				stEntity = new StringEntity(request.toString(), "UTF-8");
				stEntity.setContentType("application/json");
				httpEntity = stEntity;
			}

			String response = getResp(url, httpEntity, NetworkUtil.OpType.POST, auth, retries, timeout);
			LOG.INFO(SaltManager.class, "Salt ping status response: " + response);
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				result = JSONObject.fromObject(response);
			}

			if (result != null && result.size() > 0) {
				@SuppressWarnings("unchecked")
				Iterator<String> keys = result.keys();
				while (keys.hasNext()) {
					String host = keys.next();
					String status = result.getString(host);
					statusMap.put(host, status);
				}
			} else {
				r.getStatus().setStatusCode(NORESPONSE);
				r.getStatus().setMessage("No response received from salt status check api");
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception while executing the salt status check api.");
			r.getStatus().setMessage("Exception: " + e.getMessage());
		}
		return statusMap;
	}

	public Boolean miniosIsOnline(String assetId){
        Map<String,Boolean> checkRes = checkMinosStatusbyAssetId(assetId);
        if(checkRes!=null&&checkRes.containsKey(assetId)){
            return checkRes.get(assetId);
        }else{
            return false;
        }
    }
	
	

	public Map<String,Boolean> checkMinosStatusbyAssetId(String... assets){
		if(assets.length>0){
			Map<String,String> assetFqdnMap = new HashMap<>();
			for(String asset : assets){
				try {
					String fqdn = buildMinosUrl(asset);
					if(StringUtils.isNotBlank(fqdn)){
						if(fqdn.startsWith("minios-")&&fqdn.contains(".")){
							fqdn=fqdn.substring(0,fqdn.indexOf("."))+".*";
						}
						assetFqdnMap.put(fqdn,asset);
					}
				} catch (Exception e) {
					LOG.DEBUG(this,"Error when reading node server for "+asset);
				}
			}
			Map<String,Boolean> checkResult = checkMinosStatusbyFqdn(assetFqdnMap.keySet().toArray(new String[assetFqdnMap.keySet().size()]));
			if(checkResult!=null){
				Map<String,Boolean> assetCheckResult = new HashMap<>();
				for(Map.Entry<String,Boolean> entry : checkResult.entrySet()){
					String fqdn = entry.getKey();
					Boolean online = entry.getValue();
					if(fqdn!=null && fqdn.startsWith("minios-") && fqdn.contains(".")){
						fqdn=fqdn.substring(0,fqdn.indexOf("."))+".*";
					}
					String assetId = assetFqdnMap.get(fqdn);
					assetCheckResult.put(assetId,online);
					LOG.INFO(this, "checkMinosStatusbyAssetId response: " + assetCheckResult);
					return assetCheckResult;
				}
			}
		}
		return null;
	}
	
	
	public String checkSaltFqdnbyAssetId(String assetId){
		try {
			String fqdn = null;
		    EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetId, 
                    StateServer.SOURCE.DEFAULT);
            Entity nodeServer = noderesult.getFirst();
            if (nodeServer != null) {
                fqdn = nodeServer.get(StateConstants.FQDN);             
            }                    
            if(StringUtils.isNotBlank(fqdn)) {
            	Map<String,Boolean> checkResult = checkMinosStatusbyFqdn(fqdn);
        		if(checkResult!=null){        			
        			for(Map.Entry<String,Boolean> entry : checkResult.entrySet()){        				
        				Boolean online = entry.getValue();        				
        				if(online) {
        					return fqdn;
        				}
        			}
        		}
            }
			String fqdnMinios = buildMinosUrl(assetId);
			fqdn = fqdnMinios;
			if(StringUtils.isNotBlank(fqdn)){
				if(fqdn.startsWith("minios-")&&fqdn.contains(".")){
					fqdn=fqdn.substring(0,fqdn.indexOf("."))+".*";
				}				
			}
			if(StringUtils.isNotBlank(fqdn)) {
            	Map<String,Boolean> checkResult = checkMinosStatusbyFqdn(fqdn);
        		if(checkResult!=null){        			
        			for(Map.Entry<String,Boolean> entry : checkResult.entrySet()){        				
        				Boolean online = entry.getValue();        				
        				if(online) {
        					return fqdnMinios;
        				}
        			}
        		}
            }
            
		} catch (Exception e) {
			LOG.DEBUG(this,"Error when checkSaltFqdnbyAssetId for "+assetId);
		}		
		return null;
	}
	
	

	public String buildMinosUrl(String assetid) throws Exception {
		String serialNumber;
		String region;
		EntityResult result = StateServer.getInstance().getAssetFromId(assetid,StateServer.SOURCE.DEFAULT);
		if(result!=null&&result.getTotalNum()>0){
			Entity asset = result.getSingle();
			serialNumber = asset.get(StateConstants.SERIAL);
			String rackId = StateServer.getInstance().firstRackOnAsset(assetid);
			if(StringUtils.isNotBlank(rackId)){
				region = rackId.split(":")[0].toLowerCase();
				return "minios-"+serialNumber+".stratus."+region+".ebay.com";
			}
		}
		return "";
	}
	
	
	
	public String checkMsgOfSaltPingbyFqdn(String... assets){
		String message = null;
		try {
			Map<String,String> assetFqdnMap = new HashMap<>();
			for(String asset : assets){
				try {
					String fqdn = buildMinosUrl(asset);
					if(StringUtils.isNotBlank(fqdn)){
						if(fqdn.startsWith("minios-")&&fqdn.contains(".")){
							fqdn=fqdn.substring(0,fqdn.indexOf("."))+".*";
						}
						assetFqdnMap.put(fqdn,asset);
					}
				} catch (Exception e) {
					LOG.DEBUG(this,"Error when reading node server for "+asset);
				}
			}
			
			String[] hosts = assetFqdnMap.keySet().toArray(new String[assetFqdnMap.keySet().size()]);			
			String hostList = StringUtils.join(hosts,",");
			String requestUrl = buildSaltRequestURL(SaltJobType.PING,SaltLookupType.hosts,hostList,"","");
			message = "request Url is "+requestUrl+"; ";
			try{
				String host=null;
				if(hosts!=null && hosts.length>0) {
					host = hosts[0];
				}
				ResponseEntity<String> response = performSaltCall("",requestUrl,authkey,host);
				if(response!=null){					
					String body = response.getBody();
					message += "response is "+body;																	
				}else{					
					message += "response is null";
				}
				return message;

			}catch (Exception ex){
				message += "response is "+ex.getMessage();
			}		
		
		}catch(Exception e) {
			return e.getMessage();
		}
		return message;
	}

	public Map<String,Boolean> checkMinosStatusbyFqdn(String... hosts){
		Map<String,Boolean> checkResult=null;
		if(hosts!=null&&hosts.length>0){
			String hostList = StringUtils.join(hosts,",");
			String requestUrl = buildSaltRequestURL(SaltJobType.PING,SaltLookupType.hosts,hostList,"","");
			int retry_count = 0;

			while (retry_count<RETRIES){
				try{
					ResponseEntity<String> response = performSaltCall("",requestUrl,authkey,hosts[0]);
					if(response!=null){
						if(response.getStatusCode()==HttpStatus.OK){
							String body = response.getBody();
							LOG.INFO(this, "checkMinosStatusbyFqdn rsponse: " + body);
							JSONObject jsonBody = JacksonUtil.readValue(body,JSONObject.class);
							if(jsonBody!=null){
								Iterator<String> keys = jsonBody.keys();
								checkResult = new HashMap<>();
								while (keys.hasNext()) {
									String host = keys.next();
									String status = jsonBody.getString(host);
									Boolean isOn = SaltConstants.MINOS_ON.equals(status);
									checkResult.put(host, isOn);
								}
							}
						}
					}else{
						LOG.ERROR(this,"Salt minos status check failed for unknown reason");
					}
					return checkResult;

				}catch (Exception ex){
					retry_count++;
                    try {
                        Thread.sleep(SaltManager.RETRY_SEC * 1000);
                    } catch (InterruptedException e) {
                        e.printStackTrace();
                    }
					continue;
				}
			}
			return checkResult;

		}else{
			return checkResult;
		}
	}

	@lombok.Generated
	public String scrub(String assetId,String serial) throws Exception {
		try {
			String minosHost = buildMinosUrl(assetId);

			if(StringUtils.isBlank(minosHost)){
				throw new IllegalArgumentException("Impossible to find minios host url for "+assetId+" please check if its serial number and rack information is available");
			}

			String result = runLocalJob(assetId,SaltConstants.SCRUB_FILE_NAME,SaltConstants.SCRUB_COMMAND_ARGS+serial);
			return extractJobResult(result);
		} catch (Exception e) {
			LOG.ERROR(this,e,"failed to scrub server");
			throw e;
		}
	}

	public String miniosSalt(final String assetId, final String type,
							 final String command, final String args) throws Exception {
		if (!("local".equals(type) || "remote".equals(type) || "local_async".equals(type) || "local_async_get".equals(type) || "remote_download".equals(type) || "url_download".equals(type))) {
			LOG.ERROR(this, "MINIOS Flask command must be local or remote or local_async or local_async_get or remote_download or url_download.");
			return null;
		}
		String response = "";
		switch (type){
			case "local":
				response = this.runLocalJob(assetId,command,args);
				break;
			case "remote":
				response = this.runRemoteJob(assetId,command,args);
				break;
			case "local_async":
				response = this.runLocalAsyncJob(assetId,command,args);
				break;
			case "local_async_get":
				String miniosHost = buildMinosUrl(assetId);
				if(isJobDone(miniosHost,command)){
					response =  this.getJobResultWithoutWait(miniosHost,command).toString();
					if(StringUtils.equalsIgnoreCase(args,"exitcode")){
						int exitCode = this.getReturnCode(response);
						response = exitCode<0?"":String.valueOf(exitCode);
					}else if(StringUtils.equalsIgnoreCase(args,"log")){
						response = this.extractJobResult(response);
					}
				}
				break;
			case "remote_download":
				response = this.runRemoteDownloadJob(assetId,command);
				break;
			case "url_download":
				response = this.runUrlDownloadJob(assetId,command);
				break;
		}
		return response;
	}



	/**
	 * Download and run the local scripts defined in git repo: https://git.vip.ebay.com/os-provisioning/minios.git
	 * Supported scripts are :
	 *  bmc_tasks.sh
	 *  bonnie_test.sh
	 *  bootutil64e
	 *  compliance.sh
	 *  get_async.sh
	 *  git_clone.sh
	 *  hostname
	 *  hw-tests.sh
	 *  ipmitool
	 *  raid_reconfig.sh
	 *  reboot
	 *  run_async.sh
	 *  scrub.sh
	 * */
	public String runLocalJob(String assetid, String command, String args) throws Exception {
		String response = "";
		try {
				String minosHost = buildMinosUrl(assetid);
				String jobId = runLocalAsyncJob(assetid,command,args);
				if(StringUtils.isNotBlank(jobId)){
					JSONObject jobResult = getJobResult(minosHost,jobId, JOB_TIMEOUT);
					return extractJobResult(jobResult.toString());
				}
				return response;
		} catch (Exception e) {
			LOG.ERROR(this,e,"failed to run local job");
			throw e;
		}
	}
	
	
	public String runLocalShortJob(String assetid, String command, String args, int timeout) throws Exception {
		String response = "";
		try {
				String minosHost = buildMinosUrl(assetid);
				String jobId = runLocalAsyncJob(assetid,command,args);
				LOG.INFO(this, "runLocalShortJob jobid: " + jobId);
				if(StringUtils.isNotBlank(jobId)){
					JSONObject jobResult = getJobResult(minosHost,jobId, timeout);
					return extractJobResult(jobResult.toString());
				}				
		} catch (Exception e) {
			LOG.ERROR(this,e,"failed to run local job");			
		}
		return response;
	}
	
	public String runNormalCommandShortJob(String assetid, String command, String args, int timeout) throws Exception {
		String response = "";
		try {
				String minosHost = buildMinosUrl(assetid);
				String jobId = runNormalCommandAsyncJob(assetid,command,args);
				if(StringUtils.isNotBlank(jobId)){
					JSONObject jobResult = getJobResult(minosHost,jobId, timeout);
					return extractJobResult(jobResult.toString());
				}				
		} catch (Exception e) {
			LOG.ERROR(this,e,"failed to run local job");			
		}
		return response;
	}
	
	
	public String runNormalCommandShortJobWithFQDN(String host, String command, String args, int timeout) throws Exception {
		String response = "";
		try {
				
				String jobId = runNormalCommandAsyncJobWithFQDN(host,command,args);
				if(StringUtils.isNotBlank(jobId)){
					JSONObject jobResult = getJobResult(host,jobId, timeout);
					return extractJobResult(jobResult.toString());
				}				
		} catch (Exception e) {
			LOG.ERROR(this,e,"failed to run local job");			
		}
		return response;
	}

	public String runLocalAsyncJob(String assetid, String command, String args) throws Exception {
		String jobId = "";
		try {
			String minosHost = buildMinosUrl(assetid);
			if(StringUtils.isNotBlank(minosHost)){
				//command : ipmitool / hostname / reboot / bmc_task.sh / bonnie_test.sh / bootutil64e / ...
				//args : cmd arguments
				if(gitCloneLocalScripts(assetid)){
					String local_exec_folder = PaasContext.getProperty("salt.remote.localExecPath","/var/www/minios/local");
					String job_command = SaltConstants.RUN_LOCAL_SCRIPT;
					job_command = job_command.replace(SaltConstants.RUN_LOCAL_SCRIPT_LOCAL_EXEC_FOLDER_PLACEHOLDER,local_exec_folder);
					job_command = job_command.replace(SaltConstants.FILE_NAME_PLACE_HOLDER,command);
					job_command = job_command.replace(SaltConstants.ARGS_PLACE_HOLDER,args);
					jobId = startJob(minosHost,job_command);
					LOG.DEBUG(this,assetid +"command : "+command+" jobid is : "+jobId);
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this,e,"failed to start local async job");
			throw e;
		}
		return jobId;
	}
	
	public String runNormalCommandAsyncJob(String assetid, String command, String args) throws Exception {
		String jobId = "";
		try {
			String minosHost = buildMinosUrl(assetid);
			if(StringUtils.isNotBlank(minosHost)){
				//command : ipmitool / hostname / reboot / bmc_task.sh / bonnie_test.sh / bootutil64e / ...
				//args : cmd arguments
				if(gitCloneLocalScripts(assetid)){
					String local_exec_folder = PaasContext.getProperty("salt.remote.localExecPath","/var/www/minios/local");
					String job_command = SaltConstants.RUN_NORMAL_COMMAND;
					job_command = job_command.replace(SaltConstants.RUN_LOCAL_SCRIPT_LOCAL_EXEC_FOLDER_PLACEHOLDER,local_exec_folder);
					job_command = job_command.replace(SaltConstants.FILE_NAME_PLACE_HOLDER,command);
					job_command = job_command.replace(SaltConstants.ARGS_PLACE_HOLDER,args);
					jobId = startJob(minosHost,job_command);
					LOG.DEBUG(this,assetid +"command : "+command+" jobid is : "+jobId);
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this,e,"failed to start local async job");
			throw e;
		}
		return jobId;
	}
	
	
	public String runNormalCommandAsyncJobWithFQDN(String host, String command, String args) throws Exception {
		String jobId = "";
		try {			
			if(StringUtils.isNotBlank(host)){							
					String local_exec_folder = ".";
					String job_command = SaltConstants.RUN_NORMAL_COMMAND;
					job_command = job_command.replace(SaltConstants.RUN_LOCAL_SCRIPT_LOCAL_EXEC_FOLDER_PLACEHOLDER,local_exec_folder);
					job_command = job_command.replace(SaltConstants.FILE_NAME_PLACE_HOLDER,command);
					job_command = job_command.replace(SaltConstants.ARGS_PLACE_HOLDER,args);
					jobId = startJob(host,job_command);
					LOG.DEBUG(this,host +"command : "+command+" jobid is : "+jobId);				
			}
		} catch (Exception e) {
			LOG.ERROR(this,e,"failed to start local async job");
			throw e;
		}
		return jobId;
	}

	private boolean gitCloneLocalScripts(String assetid) throws Exception {
		String miniosGitUrl = PaasContext.getProperty("salt.minios.gitUrl","https://git.vip.ebay.com/os-provisioning");
		String miniosRepo = PaasContext.getProperty("salt.minios.repo","minios");
		String result = runGitCloneJob(assetid,miniosGitUrl,miniosRepo,"master");
		if(jobSucceed(result)){
			return getReturnCode(result)==0;
		}else{
			return false;
		}
	}

	public String runRemoteDownloadJob(String assetid, String remoteResource) throws Exception {
		String remoteResourceUrl = PaasContext.getProperty("salt.remote.execResourceRoot","http://installsvc.vip.ebay.com/scripts")+"/"+remoteResource;
		return runUrlDownloadJob(assetid,remoteResourceUrl);
	}

	public String runRemoteJob(String assetid, String remoteResource, String args) throws Exception {
		String remoteResourceUrl = PaasContext.getProperty("salt.remote.execResourceRoot","http://installsvc.vip.ebay.com/scripts")+"/"+remoteResource;
		return runUrlJob(assetid,remoteResourceUrl,args);
	}

	public String runUrlJob(String assetid, String url, String args) throws Exception {
		String minosHost = buildMinosUrl(assetid);
		String remoteResourceUrl = url;
		String[] execNameSplit = url.split("/");
		String execName = execNameSplit[execNameSplit.length-1];
		String localExecPath = PaasContext.getProperty("salt.remote.localExecPath","/var/www/minios/local")+"/"+execName;

		String command = SaltConstants.URL_DOWNLOAD_AND_RUN_SCRIPT;
		command = command.replace(SaltConstants.REMOTE_DOWNLOAD_RESOURCE_SCRIPT_FILE_PATH_HOLDER,localExecPath);
		command = command.replace(SaltConstants.REMOTE_DOWNLOAD_RESOURCE_SCRIPT_LOCAL_FOLDER_HOLDER, PaasContext.getProperty("salt.remote.localExecPath","/var/www/minios/local"));
		command = command.replace(SaltConstants.DOWN_LOAD_AND_RUN_SCRIPT_RESOURCE_URL_PLACE_HOLDER,remoteResourceUrl);
		command = command.replace(SaltConstants.FILE_NAME_PLACE_HOLDER,execName);
		if(StringUtils.isBlank(args)){
			args="";
		}
		command = command.replace(SaltConstants.ARGS_PLACE_HOLDER,args);

		String result = runSyncJob(minosHost,command, JOB_TIMEOUT);
		return extractJobResult(result);
	}

	public String runUrlDownloadJob(String assetid, String url) throws Exception {
		String minosHost = buildMinosUrl(assetid);
		String remoteResourceUrl = url;
		String[] execNameSplit = url.split("/");
		String execName = execNameSplit[execNameSplit.length-1];
		String localExecPath = PaasContext.getProperty("salt.remote.localExecPath","/var/www/minios/local")+"/"+execName;

		String command = SaltConstants.URL_DOWNLOAD_RESOURCE_SCRIPT;
		command = command.replace(SaltConstants.REMOTE_DOWNLOAD_RESOURCE_SCRIPT_FILE_PATH_HOLDER,localExecPath);
		command = command.replace(SaltConstants.REMOTE_DOWNLOAD_RESOURCE_SCRIPT_LOCAL_FOLDER_HOLDER, PaasContext.getProperty("salt.remote.localExecPath","/var/www/minios/local"));
		command = command.replace(SaltConstants.DOWN_LOAD_AND_RUN_SCRIPT_RESOURCE_URL_PLACE_HOLDER,remoteResourceUrl);

		String jobResult = runSyncJob(minosHost,command, DOWNLOAD_TIMEOUT);
		return extractJobResult(jobResult);
	}

	public String runGitCloneJob(String assetid, String gitUrl, String repoName, String branch) throws Exception {
		String host = buildMinosUrl(assetid);
		String localFolder = PaasContext.getProperty("salt.local.miniosRepo","/var/www");
		String localRepo = localFolder+"/"+repoName;
		String gitRepo = gitUrl+"/"+repoName+".git";

		String command = SaltConstants.GIT_CLONE_REPO_SCRIPT;
		command = command.replace(SaltConstants.GIT_CLONE_REPO_SCRIPT_BRANCH_PLACEHOLDER,branch);
		command = command.replace(SaltConstants.GIT_CLONE_REPO_SCRIPT_GIT_REPO_PLACEHOLDER,gitRepo);
		command = command.replace(SaltConstants.GIT_CLONE_REPO_SCRIPT_LOCAL_FOLDER_PLACEHOLDER,localFolder);
		command = command.replace(SaltConstants.GIT_CLONE_REPO_SCRIPT_LOCAL_REPO_PLACEHOLDER,localRepo);

		return runSyncJob(host,command, GIT_CLONE_TIMEOUT);
	}

	public String runGitCloneJob(String assetid, String command, String gitUrl, String branch, String reponame) throws Exception {
		return runLocalJob(assetid,"git_clone.sh",command+" "+gitUrl+" "+branch+" "+reponame);
	}

	public Boolean waitJobDone(String host, String jobId, int waitTimeout) throws Exception{
		int retry_count=0;
		if(waitTimeout<POLL_RETRY_SEC){
			waitTimeout=POLL_RETRY_SEC;
		}
		while (retry_count<waitTimeout/POLL_RETRY_SEC){
			if (isJobDone(host, jobId)) return true;
			Thread.sleep(POLL_RETRY_SEC*1000);
			retry_count++;
			continue;
		}
		return false;
	}

	public boolean isJobDone(String host, String jobId) throws Exception {
		String jobResult = checkJobResult(host, jobId);
		if (StringUtils.isNotBlank(jobResult)) {
			String jsonPath = "$.return[0].Complete";
			Boolean complete = ((Boolean) JsonPathService.filter(jobResult, jsonPath));
			if (Boolean.TRUE.equals(complete)) {
				LOG.DEBUG(this, "Job :" + jobId + " on host" + host + " is complete");
				return true;
			} else {
				if (complete == null) {
					LOG.DEBUG(this, "Job :" + jobId + " on host" + host + " ：" + jobResult);
				}
			}
		}
		return false;
	}

	public String runSyncJob(String host, String command, int waitTimeout) throws Exception {

		String jobId = startJob(host,command);
		if(StringUtils.isBlank(jobId)){
			return "";
		}else{
			return getJobResult(host,jobId, waitTimeout).toString();

		}
	}

	public String extractJobResult(String result){
		JSONObject jobResult = JacksonUtil.readValue(result,JSONObject.class);
		if(jobResult!=null&&jobResult.containsKey(SaltConstants.JOB_RESULT_RETURN_RESULT)){
			return jobResult.getString(SaltConstants.JOB_RESULT_RETURN_RESULT);
		}else{
			return "";
		}
	}

	private boolean jobSucceed(String result){
		JSONObject jobResult = JacksonUtil.readValue(result,JSONObject.class);
		if(jobResult!=null&&jobResult.containsKey(SaltConstants.JOB_RESULT_RETURN_SUCCESS)){
			return jobResult.getBoolean(SaltConstants.JOB_RESULT_RETURN_SUCCESS);
		}else{
			return false;
		}
	}

	private int getReturnCode(String result){
		JSONObject jobResult = JacksonUtil.readValue(result,JSONObject.class);
		if(jobResult!=null&&jobResult.containsKey(SaltConstants.JOB_RESULT_RETURN_CODE)){
			return jobResult.getInt(SaltConstants.JOB_RESULT_RETURN_CODE);
		}else{
			return -1;
		}
	}

	public JSONObject getJobResultWithoutWait(String host, String jobId) throws Exception {
		String jobResult = checkJobResult(host, jobId);
		if(StringUtils.isNotBlank(jobResult)){
			LOG.DEBUG(this,"Job result of job "+jobId+" on host"+host+" is "+jobResult);
			String jsonPath = "$.return[0].Result[\'"+host+"\']";
			String parsedResult = ((String)JsonPathService.filter(jobResult,jsonPath));
			
			if(StringUtils.isBlank(parsedResult) && host!=null && host.startsWith("minios-")&&host.contains(".")){
				host=host.substring(0,host.indexOf("."))+".*";
				String prefix = host.substring(0,host.indexOf("."));
				Map<String,Boolean> miniosCheck = checkMinosStatusbyFqdn(host);
				if(miniosCheck!=null && miniosCheck.keySet()!=null &&				
					miniosCheck.keySet().size()==1 && miniosCheck.get(miniosCheck.keySet().toArray()[0])){
					String newHost = miniosCheck.keySet().toArray()[0].toString();
					if(StringUtils.isNotBlank(newHost) && StringUtils.isNotBlank(prefix) && StringUtils.startsWithIgnoreCase(newHost, prefix)){
						host = newHost;
						jsonPath = "$.return[0].Result[\'"+host+"\']";
						parsedResult = ((String)JsonPathService.filter(jobResult,jsonPath));
					}
				}
			}
			
			LOG.DEBUG(this,"Parsed job result of job "+jobId+" on host"+host+" is "+parsedResult);
			//MongoSaltAuditDataDao.getInstance().completeJob(jobResult,false);
			JSONObject jobResObj = StringUtils.isBlank(parsedResult)?null:JacksonUtil.readValue(parsedResult,JSONObject.class);
			return jobResObj;
		}else{
			return null;
		}
	}

	public JSONObject getJobResult(String host, String jobId, int waitTimeout) throws Exception {
		if(waitJobDone(host,jobId, waitTimeout)){
			return getJobResultWithoutWait(host, jobId);
		}else{
			String jobDetail = checkJobResult(host, jobId);
			LOG.INFO(this, "jobDetail: " + jobDetail);
			//MongoSaltAuditDataDao.getInstance().completeJob(jobDetail,true);
			throw new Exception("Job timeout, max waiting time is "+waitTimeout+" seconds");
		}
	}

	public String checkJobResult(String host, String jobId) throws Exception{
		String url = buildSaltRequestURL(SaltJobType.JOBS,SaltLookupType.hosts,jobId,"","");
		int retry_count = 0;

		while (retry_count<RETRIES){
			try{
				ResponseEntity<String> response = performSaltCall("",url,miniosAuthKey,host);
				if(response!=null){
					if(response.getStatusCode()==HttpStatus.OK){
						LOG.INFO(this,jobId + "result : "+response.getBody());
                        return response.getBody();
					}else if(response.getStatusCode() == HttpStatus.FORBIDDEN){
                        throw new HttpClientErrorException(response.getStatusCode(),response.getBody());
                    }else if(response.getStatusCode() == HttpStatus.SERVICE_UNAVAILABLE){
                        throw new HttpClientErrorException(response.getStatusCode(),response.getBody());
                    }
				}else{
					LOG.ERROR(this,"Failed to get job result.");
				}
				retry_count++;
			}catch (Exception ex){
				retry_count++;
				if(retry_count==RETRIES){
					throw ex;
				}
			}
			Thread.sleep(1000);
		}
		return "";
	}

	public String startJob(String host, String command) throws Exception {
		String fqdn = host;
		String prefix = null;
		if(fqdn!=null && fqdn.startsWith("minios-")&&fqdn.contains(".")){
			fqdn=fqdn.substring(0,fqdn.indexOf("."))+".*";
			prefix = fqdn.substring(0,fqdn.indexOf("."));
		}
		Map<String,Boolean> miniosCheck = checkMinosStatusbyFqdn(fqdn);
		// if minios is offline, no need to start the job,
		// as no minios no job
		if(miniosCheck!=null && miniosCheck.keySet()!=null &&				
			miniosCheck.keySet().size()==1 && miniosCheck.get(miniosCheck.keySet().toArray()[0])){
			String newHost = miniosCheck.keySet().toArray()[0].toString();
			if(StringUtils.isNotBlank(prefix) && StringUtils.isNotBlank(newHost) && StringUtils.startsWithIgnoreCase(host, prefix) && StringUtils.startsWithIgnoreCase(newHost, prefix)){
				host=newHost;
			}
			//minios is online
			String saltJobRequestBodyTemplate = SaltConstants.SALT_JOB_REQUEST_BODY_TEMPLATE;
			String saltJobRequestBody = saltJobRequestBodyTemplate.replace(SaltConstants.SALT_JOB_REQUEST_BODY_CMD_PLACE_HOLDER,command);
			String url = buildSaltRequestURL(SaltJobType.RUN,SaltLookupType.hosts,host,"","");
			int retry_count = 0;

			while (retry_count<RETRIES){
				try{
					ResponseEntity<String> response = performSaltCall(saltJobRequestBody,url,miniosAuthKey,host);
					if(response!=null){
						if(response.getStatusCode()==HttpStatus.OK){
							String body = response.getBody();
							JSONObject jsonBody = JacksonUtil.readValue(body,JSONObject.class);
							if(jsonBody!=null){
								if(jsonBody.containsKey("jid")){
									LOG.DEBUG(this,host+" command: "+command+" jobId : "+jsonBody.getString("jid"));
									//save job
									//MongoSaltAuditDataDao.getInstance().createJob(host,jsonBody.getString("jid"));
									return jsonBody.getString("jid");
								}
							}
						}else if(response.getStatusCode() == HttpStatus.FORBIDDEN){
						    throw new HttpClientErrorException(response.getStatusCode(),response.getBody());
                        }else if(response.getStatusCode() == HttpStatus.SERVICE_UNAVAILABLE){
                            throw new HttpServerErrorException(response.getStatusCode(),response.getBody());
                        }
					}else{
						LOG.ERROR(this,"Failed to start a job, response is null.");
					}
					retry_count++;
				}catch (Exception ex){
					retry_count++;
					if(retry_count==RETRIES){
						throw ex;
					}
				}
				Thread.sleep(1000);
			}
		}
		return "";
	}
	
	private boolean isSDDZ(String host) {		
		if(StringUtils.startsWith(host,"minios-")&&StringUtils.contains(host, ".")){
			String serial=host.substring(7,host.indexOf("."));			
			String rr = StateServer.getInstance().getRRBySerial(serial);
			if(StringUtils.containsIgnoreCase(rr, "-ISO")) {
				return true;
			}
		}else{			
			String rr = StateServer.getInstance().getRRByFQDN(host);
			if(StringUtils.containsIgnoreCase(rr, "-ISO")) {
				return true;
			}
		}	
		return false;
	}

	private ResponseEntity<String> performSaltCall(final String body, String url, String authorization, String host) throws Exception {

		if(StringUtils.isBlank(authorization)){
			authorization = this.authkey;
		}
		
		String authHeader = "Basic " + authorization;
		String tfToken = DefaultPerfromRequest.getTrustFabricToken();
		//LOG.INFO(this, "SaltManager token>>>"+tfToken);
		final HttpHeaders httpHeaders = new HttpHeaders();
		httpHeaders.add("Content-Type","application/json");
		//httpHeaders.add("Authorization",authHeader);
		httpHeaders.add("X-EBAY-TF-AUTHORIZATION", "Bearer "+tfToken);
		//LOG.INFO(this, "SaltManager payload>>>"+url+">>>"+body+">>>"+authorization);
		final boolean isSDDZ = PaasContext.getBooleanProperty("salt.sddz.enable", false)&&isSDDZ(host);
		try {
			if(isSDDZ) {				
				String sddzauthuser = PaasContext.getProperty("salt.sddz.auth.username");
				String sddzauthpass = PaasContext.getProperty("salt.sddz.auth.password");
				String sddzauthkey = "Basic " + new String(Base64.encodeBase64((sddzauthuser + ":" + sddzauthpass).getBytes()));
				httpHeaders.add("Authorization",sddzauthkey);
				if(!PaasContext.isDev()) {
					httpHeaders.add("Proxy-Authorization", "Bearer "+tfToken);
				}
				url = StringUtils.replace(url, PaasContext.getProperty("salt.auth.url","https://saltapi.vip.ebay.com/"), PaasContext.getProperty("salt.sddz.auth.url","https://salt.vip.sddz.ebay.com/"));
				LOG.INFO(this, "sddz host detected "+host+". salt url change to " + url);
			
			}
		}catch(Exception ignore) {}
		final String url2 = url;
		final ExecutorService executor = PaasContext.newSingleThreadExecutor(NetworkUtil.DATA_TIMEOUT);

		Future<ResponseEntity<String>> future = executor.submit(new Callable<ResponseEntity<String>>() {
			org.springframework.http.HttpEntity<String> entity = new org.springframework.http.HttpEntity<>(body,httpHeaders);
			public ResponseEntity<String> call() throws Exception {
				RestTemplateService restTemplateService = new RestTemplateService(isSDDZ);
				return restTemplateService.exchange(url2,HttpMethod.POST,entity,String.class);
			}
		});
		ResponseEntity<String> resp = null;
		try {
			resp = future.get(NetworkUtil.DATA_TIMEOUT, TimeUnit.MILLISECONDS);
		} catch (ExecutionException e) {
			Exception ex = (Exception) e.getCause();
			if (ex == null) {
				LOG.ERROR(this, e, "http request failure");
			} else if (ex instanceof RestClientException) {
				// if get business error when calling api
				if (ex instanceof ResourceAccessException) {
					throw ex;
				} else if (ex instanceof HttpStatusCodeException) {
					// Exception thrown when an HTTP 4xx or 5xx is received.
					HttpStatusCodeException hsce = (HttpStatusCodeException) ex;
					resp = new ResponseEntity<String>(hsce.getResponseBodyAsString(),hsce.getStatusCode());
				} else {
					LOG.ERROR(this, ex, "http request failure");
				}
			} else if (ex instanceof TimeoutException) {
				LOG.ERROR(this, ex, "http request timeout.");
			} else if (ex instanceof Exception) {
				LOG.ERROR(this, ex,"http request failure");
			} else {
				LOG.ERROR(this, ex, "http request failure");
			}
		}catch (Exception e) {
				throw e;
		} finally {
			if (future != null && !future.isDone()) {
				future.cancel(true);
			}
			executor.shutdownNow();
		}
		return resp;
	}

	private String buildSaltRequestURL(SaltJobType jobType,
									   SaltLookupType saltLookupType,
									   String query,String lookupAttribute,
									   String lookupid){
		StringBuilder requestBuilder = new StringBuilder();
		requestBuilder.append( PaasContext.getProperty("salt.auth.url"));
		requestBuilder.append(jobType.getJobType());
		if(jobType==SaltJobType.PING){
			requestBuilder.append("?salt_ping=true&hosts=");
			requestBuilder.append(query);
		}else if(jobType==SaltJobType.RUN) {
			requestBuilder.append("?lookup_type="+saltLookupType.name()+"&");
			switch (saltLookupType){
				case hosts:
					requestBuilder.append("hosts=");
					requestBuilder.append(query);
					break;
				case raw:
					requestBuilder.append("query=");
					requestBuilder.append(query);
					break;

				default:
					requestBuilder.append("lookup_type=");
					requestBuilder.append(lookupAttribute);
					requestBuilder.append("&lookup_id=");
					requestBuilder.append(lookupid);
			}
		}else if(jobType==SaltJobType.JOBS){
			requestBuilder.append("/"+query);
		}
		return requestBuilder.toString();
	}


}