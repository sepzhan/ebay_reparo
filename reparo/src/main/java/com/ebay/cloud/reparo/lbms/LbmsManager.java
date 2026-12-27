package com.ebay.cloud.reparo.lbms;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.net.URL;

import org.apache.commons.lang.StringUtils;
import org.w3c.dom.Element;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.http.HttpEntity;
import org.apache.http.HttpHost;
import org.apache.http.HttpResponse;
import org.apache.http.HttpStatus;
import org.apache.http.client.HttpClient;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpRequestBase;
import org.apache.http.conn.params.ConnManagerPNames;
import org.apache.http.entity.StringEntity;
import org.apache.http.message.BasicHeader;
import org.apache.http.params.CoreConnectionPNames;
import org.apache.http.params.HttpParams;
import org.apache.http.util.EntityUtils;

import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.auth.Authenticate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.util.EntityUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.ElasticSearchClient;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;
import com.ebay.platform.security.trustfabric.client.core.TrustFabricClient;
import com.ebay.platform.security.trustfabric.client.core.TrustFabricClientFactory;
import com.ebay.platform.security.trustfabric.client.core.impl.common.Constants;

public class LbmsManager
{
	private static LbmsManager s_instance = null;
	private static Initializable s_initializable = null;
	private long m_lastAuth = 0;
	private String m_authToken = null;
	private boolean m_useKeystoneToken=true;

	private static final int LBMS_TIMEOUT = PaasContext.getIntProperty("lb.auth.timeout", 3600);

	public static LbmsManager getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		if (s_instance == null) {
			LOG.FATAL(LbmsManager.class, Thread.currentThread().getStackTrace(),
					"LbmsManager is not initialized!");
		}
		return s_instance;
	}

	// Used with unit tests only!
	public static void setInstance(LbmsManager lbmsManager) {
		s_instance = lbmsManager;
	}

	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			BaseInitializable initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
					s_instance = new LbmsManager();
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

	public LbmsManager() {
		LOG.INFO(this, "LBMS Manager initialized.");
	}

	public EntityResult getLBStatus(Entity instance, String cos) throws Exception {

		// FIX THIS sambar - change to use CMS and use nodeServerIP 
		// (runsOn for Service Instance) rather than serviceId for lookup
		// so it can be used for ASSET level operations.
		Entity e = new Entity(Entity.LBMS_SERVICE, instance.getType(), instance.getName());
		String ip = instance.get("ip");
		/*if (!StringUtils.isBlank(runsOn)) {
            int n = runsOn.lastIndexOf("/");
            if (n >= 0) {
                ip = runsOn.substring(n + 1);
            }
        }*/

		if (ip != null && instance.getChildren("services") != null) {
			for (Entity service : instance.getChildren("services")) {
				if (service.getChildren("pools") == null) {
					continue;
				}
				for (Entity pool : service.getChildren("pools")) {
					if (pool.getChildren("lbms") == null) {
						continue;
					}
					for (Entity lbms : pool.getChildren("lbms")) {
						String port = service.get("port");
						String lbFQDN = lbms.get("fqdn");
						String lbIP = lbms.get("ipaddress");
						if (!StringUtils.isBlank(lbIP) && 
								!StringUtils.isBlank(lbFQDN) && 
								!StringUtils.isBlank(port)) {
							LbmsRest client = new LbmsRest(pool.get("datacenter"), 
									null, AuthManager.getInstance().getAuthToken(), null);
							client.getLBStatus(e, lbFQDN, pool.get("poolname"), 
									service.get("description"), ip, port);
						}
					}
				}
			}
		}

		if (e.getKeys().size() == 0) {
			e.set("service", "n/a");
		}

		return new EntityResult(e);
	}

	public boolean setLBStatus(final PaasResponse r, Entity instance,
			final String cos, final String owner, boolean enable) throws Exception {

		try {
			// FIX THIS sambar - change to use CMS and use nodeServerIP 
			// (runsOn for Service Instance) rahter than serviceId for lookup
			// so it can be used for ASSET level operations.
			String ip = instance.get("ip");
			/* if (!StringUtils.isBlank(runsOn)) {
                int n = runsOn.lastIndexOf("/");
                if (n >= 0) {
                    ip = runsOn.substring(n + 1);
                }
            }*/

			if (ip == null || instance.getChildren("services") == null) {
				if (r != null) {
					r.getStatus().setStatusCode(PaasStatus.ERROR);
					r.getStatus().setMessage("Could not find any Loadbalancer services associated with service instance: " + instance.getName());
				}
				return false;
			}

			boolean failed = false;
			StringBuffer status = new StringBuffer();
			for (Entity service : instance.getChildren("services")) {
				if (service.getChildren("pools") == null) {
					continue;
				}
				for (Entity pool : service.getChildren("pools")) {
					if (pool.getChildren("lbms") == null) {
						continue;
					}
					for (Entity lbms : pool.getChildren("lbms")) {
						String port = service.get("port");
						String lbFQDN = lbms.get("fqdn");
						String lbIP = lbms.get("ipaddress");
						if (StringUtils.isBlank(lbIP) || 
								StringUtils.isBlank(lbFQDN) || 
								StringUtils.isBlank(port)) {
							failed = true;
							status.append(" Loadbalancer missing port or ip, fqdn for service: " +
									service);
							continue;
						}
						if (PaasContext.getBooleanProperty("lb.iaas.enable", false)) {
							try {
								if (!IaasManager.getInstance().setLBStatus(r, lbIP, pool.get("poolname"), 
										service.get("description"), ip, port, enable)) {
									status.append(" IAAS API:Loadbalancer failed setting status: " +
											service + "\n");
								} else {
									status.append(" IAAS API:Loadbalancer enabled status set to: " +
											enable + " for " + service + "\n");
								}
							} catch (Exception se) {
								LOG.ERROR(this, se, "IAAS API: Failure setting LB status: " + 
										service + " lbIP:" + lbIP + " port:" + port);
								status.append(" IAAS API:Loadbalancer failed setting status: " +
										service + " / " + se.getMessage() + "\n");
							} 
						}else{
							LbmsRest client = null;
								client = new LbmsRest(pool.get("datacenter"), 
										AuthManager.getInstance().getAuthToken(), null, null);
							try {
								if (!client.setLBStatus(lbFQDN, pool.get("poolname"), 
										service.get("description"), ip, port, enable)) {
									failed = true;
									status.append(" Loadbalancer failed setting status: " +
											service);
								} else {
									status.append(" Loadbalancer enabled status set to: " +
											enable + " for " + service);
								}
							} catch (Exception se) {
								LOG.ERROR(this, se, "Failure setting LB status: " + 
										service + " lbIP:" + lbIP + " port:" + port);
								failed = true;
								status.append(" Loadbalancer failed setting status: " +
										service + " / " + se.getMessage());
							}
						}
					}
				}
			}

			if (r != null) {
				r.getStatus().setMessage(status.toString());
			}
			if (failed) {
				if (r != null) {
					r.getStatus().setStatusCode(PaasStatus.ERROR);
				}
				return false;
			}
			return true;
		} catch (Exception xe) {
			final String msg = "Failure changing Loadbalancer status for: " +
					instance.getName() + " : " + xe.getMessage();
			LOG.ERROR(this, xe, msg);
			if (r != null) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage(msg);
			}
		}
		return false;
	}

	/*protected synchronized String getAuth(boolean lbauth) {
    	m_useKeystoneToken=PaasContext.getBooleanProperty("lbms.auth.usekeystone", true);
    	if (!this.m_useKeystoneToken){
    		Calendar c = Calendar.getInstance();
            long now = c.getTime().getTime() / 1000;

            if (m_authToken == null || m_lastAuth + LBMS_TIMEOUT < now) {
                try {
                    String authToken = null;
                    if (lbauth) {
                        authToken = authenticate(LBMS_USERNAME, LBMS_PASSWORD);
                    } else {
                        IaasManager iaasManager = IaasManager.getInstance();
                        authToken = iaasManager.authenticate(LBMS_USERNAME, LBMS_PASSWORD);
                    }

                    if (authToken != null) {
                        LOG.INFO(this, "Generated LBMS auth token: " +
                            LBMS_USERNAME + " : " + authToken);
                        m_authToken = authToken;
                        m_lastAuth = now;
                    } else {
                        LOG.ERROR(this, "Failed generating LBMS Admin Token: " + LBMS_USERNAME);
                    }
                } catch (Exception e) {
                    LOG.ERROR(this, e, "Failure generating LBMS Admin Token: " + LBMS_USERNAME);
                }
            }

            return m_authToken;
    	}else{
    		return AuthManager.getInstance().getAuthToken();
    	}
    }*/

	@Deprecated
	public String authenticate(final String userName, final String password) {
		HttpEntity respEntity = null;
		CustomHttpClient client = null;
		try {
			String urlstr = PaasContext.getProperty("lb.rest.auth.uri") +
					"/user/" + userName + "/token";
			URL url = new URL(urlstr);
			final String host = url.getHost();
			final int port = (url.getPort() > 0) ? url.getPort() : 80;
			final String scheme = url.getProtocol();
			final HttpHost httpHost = new HttpHost(host, port, scheme);

			final HttpRequestBase method = new HttpGet(urlstr);
			method.addHeader("Accept", "application/json");
			method.addHeader("X-Password", password);

			client = new CustomHttpClient();
			final HttpParams params = client.getParams();
			params.setIntParameter(CoreConnectionPNames.SO_TIMEOUT,
					NetworkUtil.DATA_TIMEOUT);
			params.setIntParameter(CoreConnectionPNames.SO_LINGER,
					NetworkUtil.DATA_TIMEOUT);
			params.setParameter(CoreConnectionPNames.CONNECTION_TIMEOUT,
					NetworkUtil.CONNECT_TIMEOUT);
			params.setLongParameter(ConnManagerPNames.TIMEOUT,
					NetworkUtil.CONNECT_TIMEOUT + 1000);
			final HttpResponse response = client.execute(httpHost, method);
			respEntity = response.getEntity();
			if (response.getStatusLine().getStatusCode() != HttpStatus.SC_OK ||
					respEntity == null) {
				return null;
			}

			String resp = EntityUtils.toString(respEntity, "UTF-8");
			JSONObject json = JSONObject.fromObject(resp);
			if (json.containsKey("token")) {
				return json.getString("token");
			}

			LOG.INFO(this, "Auth failure " + userName + ": " + json);
		} catch (Exception e) {
			LOG.ERROR(this, e, "LBMS Service call GenrateToken failed: " + userName);
		} finally {
			if (respEntity != null) {
				try {
					EntityUtils.consume(respEntity);
				} catch (Exception ioe) {
					//ignore
				}
			}
			if (client != null) {
				try {
					client.cleanup();
				} catch (Exception ioe) {
					//ignore
				}
			}
		}

		return null;
	}


	public boolean deleteLBEntry(final PaasResponse r, Entity instance,
			final String cos, final String ip) throws Exception {

		try {
			StringBuffer status = new StringBuffer();

			for (Entity service : instance.getChildren("services")) {
				if (service.getChildren("pools") == null) {
					continue;
				}
				for (Entity pool : service.getChildren("pools")) {
					if (pool.getChildren("lbms") == null) {
						continue;
					}
					for (Entity lbms : pool.getChildren("lbms")) {
						LbmsRest client =null;
						if (this.m_useKeystoneToken){
							client = new LbmsRest(pool.get("datacenter"), 
									null,AuthManager.getInstance().getAuthToken(), null);
						}else{
							client = new LbmsRest(pool.get("datacenter"), 
									AuthManager.getInstance().getAuthToken(), null, null);
						}
						String port = service.get("port");
						String lbFQDN = lbms.get("fqdn");
						String lbIP = lbms.get("ipaddress");
						if (StringUtils.isBlank(lbIP) || 
								StringUtils.isBlank(lbFQDN)) {
							status.append(" Loadbalancer missing port or ip, fqdn for service: " +
									service);
							continue;
						}   

						try {
							if (!client.removeLBEntry(lbFQDN, pool.get("poolname"), 
									service.get("description"), ip, port)) {

								status.append(" Failed removing load balancer entry for : " +
										service);
							} else {
								status.append(" Removed load balancer entry " +
										" for " + service);
							}
						} catch (Exception se) {
							LOG.ERROR(this, se, "Failure setting LB status: " + 
									service + " lbIP:" + lbIP + " port:" + port);
							status.append(" Loadbalancer failed setting status: " +
									service + " / " + se.getMessage());
						}
					}
				}
			}
			if (r != null) {
				r.getStatus().setMessage(status.toString());
			}
			return true;
		} catch (Exception xe) {
			final String msg = "Failure changing Loadbalancer status for: " +
					instance.getName() + " : " + xe.getMessage();
			LOG.ERROR(this, xe, msg);
			if (r != null) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage(msg);
			}
		}
		return false;
	}
	
	public HashMap<String,HashMap<String,String>> getLBStatusV2(String lbName) throws Exception {
		final String query = PaasContext.getProperty("lb.rest.auth.uri") + "/v2/lbs/" + lbName+ "/pools"; 
		try {
			String tfToken = null;
			try {    			
    			TrustFabricClient tfClient = TrustFabricClientFactory.getInstance();
				if (tfClient.isTokenAvailable()) {
					tfToken = tfClient.getTokenWithBearerPrefix("tac");					
					LOG.INFO(LbmsManager.class, "lbms tf token is "+tfToken);
				} else {
					LOG.INFO(LbmsManager.class, "lbms tf token is unavailable");
				}
			} catch (Exception e) {
				LOG.ERROR(e, "get lbms tf token error>>>"+e.getMessage());
			}
            String resp = NetworkUtil.perform(query, null,
                NetworkUtil.OpType.GET, null, null, null, AuthManager.getInstance().getAuthToken(), tfToken,
                null, NetworkUtil.DATA_TIMEOUT, true);
            
			if (resp == null) {
				LOG.INFO(LbmsManager.class, "GetLBStatusV2 response is null");
				return null;
			} else {
				LOG.INFO(LbmsManager.class, "GetLBStatusV2 response: " + resp.toString());
				JSONObject result = JSONObject.fromObject(resp);
				JSONArray pools = null;
				HashMap<String, HashMap<String, String>> poolServices = new HashMap<String, HashMap<String, String>>();
				if (result.containsKey("pool") && (result.get("pool") instanceof JSONArray)) {
					pools = result.getJSONArray("pool");
					if (pools != null) {
						for (int i = 0; i < pools.size(); i++) {
							JSONObject pool = pools.getJSONObject(i);
							String poolName = pool.getString("name");
							if (pool.containsKey("services") && (pool.get("services") instanceof JSONArray)) {
								JSONArray services = pool.getJSONArray("services");
								HashMap<String, String> serviceEnabled = new HashMap<String, String>();
								for (int j = 0; j < services.size(); j++) {
									JSONObject service = services.getJSONObject(j);
									String serviceName = service.getString("name");
									String enabled = service.getString("enabled");
									serviceEnabled.put(serviceName, enabled);
								}
								poolServices.put(poolName, serviceEnabled);
							}
						}
					}
					LOG.INFO(LbmsManager.class, "Pool-Services mapping: " + poolServices.toString());
					return poolServices;
				}
			}
		} catch (Exception e) {
			LOG.INFO(LbmsManager.class, "Exception calling LBMS api to get the LB status for: " + lbName + ". " + e.getMessage());
		}
		return null;		
	}
	
	@SuppressWarnings("unused")
	public boolean setLBStatusV2(String lbName, HashMap<String, String> poolServices, boolean enable) throws Exception {
		String query = null;
		if (enable) {
			query = PaasContext.getProperty("lb.rest.auth.uri") + "/v2/lbs/" + lbName+ "/actions/enableservices";
		} else {
			query = PaasContext.getProperty("lb.rest.auth.uri") + "/v2/lbs/" + lbName+ "/actions/disableservices";
		}
		try {
			JSONObject reqJson = new JSONObject();
			JSONArray pools = new JSONArray();
			for (Map.Entry<String, String> entry : poolServices.entrySet()) {
			    String poolName = entry.getKey();
			    String service = entry.getValue();
			    JSONObject poolObj = new JSONObject();
			    poolObj.put("name", poolName);
			    JSONArray services = new JSONArray();
			    
		    	JSONObject serviceObj = new JSONObject();
		    	serviceObj.put("name", service);
		    	services.add(serviceObj);
			    poolObj.put("services", services);
			    pools.add(poolObj);
			}
			reqJson.put("pool", pools);
			LOG.INFO(LbmsManager.class, "payload: " + reqJson.toString());
			
			HttpEntity httpEntity = null;
			StringEntity stEntity = new StringEntity(reqJson.toString(), "UTF-8");
			stEntity.setContentType("application/json");
			httpEntity = stEntity;
			String tfToken = null;
			try {    			
    			TrustFabricClient tfClient = TrustFabricClientFactory.getInstance();
				if (tfClient.isTokenAvailable()) {
					tfToken = tfClient.getTokenWithBearerPrefix("tac");					
					LOG.INFO(LbmsManager.class, "lbms tf token is "+tfToken);
				} else {
					LOG.INFO(LbmsManager.class, "lbms tf token is unavailable");
				}
			} catch (Exception e) {
				LOG.ERROR(e, "get lbms tf token error>>>"+e.getMessage());
			}
			String resp = NetworkUtil.perform(query, httpEntity,
	                NetworkUtil.OpType.POST, null, null, null, AuthManager.getInstance().getAuthToken(), tfToken,
	                null, NetworkUtil.DATA_TIMEOUT, true);
			LOG.INFO(LbmsManager.class, "SetLBStatusV2 response: " + resp.toString());
			
            if (resp == null) {
                return false;
            } else {
            	JSONObject result = JSONObject.fromObject(resp);
            	if (result.containsKey("errorCode") && StringUtils.equals(result.getString("errorCode"), "0")) {
            		return true;
            	}
            }
		} catch (Exception e) {
			LOG.INFO(LbmsManager.class, "Exception calling LBMS api to " + (enable? "enable" : "disable") +"services in LB: " + lbName + ". " + e.getMessage());
		}
		return false;		
	}
	
}
