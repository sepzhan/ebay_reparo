package com.ebay.cloud.reparo.netforce;


import java.net.URL;
import java.util.Map;

import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpStatus;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.auth.Authenticate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;
import net.sf.json.JSONObject;

/**
 * netforce service management
 * @author lege
 *
 */
public class NetForceManager {

	private static final String END_POINT = PaasContext.getProperty("netforce.uri","http://10.149.244.109:9696/v2.0/onboard_bridge_group/");
	private static final String TENNANT_ID = PaasContext.getProperty("netforce.tenantid","92cbd99904d44232986f9ae7a24557f6");
	private static final Integer NETFORCE_TIME_OUT = PaasContext.getIntProperty("netforce.timeout",90000);
	
	private static final String NETFORCE_AUTH_USERNAME = PaasContext.getProperty("netforce.auth.username","admin");
	private static final String NETFORCE_AUTH_PASSWORD = PaasContext.getProperty("netforc.auth.password","admin_pass");
	private static final String NETFORCE_AUTH_TENANT = PaasContext.getProperty("netforce.auth.tenant","netforce");
	private static final String NETFORCE_AUTH_AUTH_URL = PaasContext.getProperty("netforce.auth.url","http://10.149.244.210:35357/v2.0/tokens");
	
	private static class InstancHolder{
		   
		static NetForceManager netForceManager = new NetForceManager();
	}
	
	public static NetForceManager getInstance(){
		return InstancHolder.netForceManager;
	   
	}
	
	public enum ONBOARD_STATUS{
		FAILED,SUCCESS
	}
	
	public ONBOARD_STATUS onboardTORSBridgeGroupToNetforce(String bridge_group, String az){
		if(StringUtils.isBlank(bridge_group) || StringUtils.isBlank(az)){
			LOG.ERROR(NetForceManager.class, "bridge_group and az should not be null");
			return ONBOARD_STATUS.FAILED;
		}
		
		NetworkResponse networkResponse = null;
		try {
			
			String url = END_POINT.endsWith("/")?END_POINT+bridge_group+"/action":END_POINT+"/"+bridge_group+"/action";
			JSONObject param = new JSONObject();
			param.put("tenant_id", TENNANT_ID);
			param.put("onboard_netforce", true);
			param.put("onboard_neutron", true);
			param.put("available_zone", az);
			JSONObject request = new JSONObject();
			request.put("onboard_bridge_group", param);
			Map<String, String> tokenResult= Authenticate.getKeystoneToken(NETFORCE_AUTH_TENANT, NETFORCE_AUTH_USERNAME, NETFORCE_AUTH_PASSWORD, NETFORCE_AUTH_AUTH_URL, true, null);
			String token = tokenResult.get("token");
			if(StringUtils.isBlank(token)){
				LOG.ERROR(NetForceManager.class, "token is null when onboard TORS bridgeGroup "+bridge_group+"  to netforce");
				return ONBOARD_STATUS.FAILED;
			}
			StringEntity httpEntity = new StringEntity(request.toString(), "UTF-8");
			httpEntity.setContentType("application/json");
			networkResponse = NetworkUtil.call(new URL(url), httpEntity, NetworkUtil.OpType.POST, null, null, null, token, null, NETFORCE_TIME_OUT);
			if(null != networkResponse){
				Integer statusCode = networkResponse.getStatusCode();
				LOG.INFO(NetForceManager.class, "onboard TORS BridgeGroup to Netforce with url "+url+", statusCode is ["+statusCode+"]");
				if(statusCode.equals(HttpStatus.SC_ACCEPTED) || statusCode.equals(HttpStatus.SC_OK) || statusCode.equals(HttpStatus.SC_MULTIPLE_CHOICES)){
					String body = networkResponse.getBody();
					LOG.INFO(NetForceManager.class, "netforce response body "+body);
					JSONObject resJSONObject = JSONObject.fromObject(body);
					if(resJSONObject.containsKey("onboard_bridge_group")){
						JSONObject resStatus = resJSONObject.getJSONObject("onboard_bridge_group");
						String statusMsg = resStatus.getString("status");
						if(StringUtils.isNotBlank(statusMsg) && StringUtils.equalsIgnoreCase(statusMsg, "success")){
							return ONBOARD_STATUS.SUCCESS;
						}else{
							String errorMsg = resStatus.containsKey("error")?resStatus.getString("error"):"unknow servce error";
							LOG.ERROR(NetForceManager.class, "fail to onboard bridgeGroup "+bridge_group+" reason :"+errorMsg);
						}
					}
				}
			}
			
		} catch (Exception e) {
			LOG.ERROR(NetForceManager.class, "exception happens when onboard bridge_group for "+bridge_group+",reason "+e.getMessage());
		}
		return ONBOARD_STATUS.FAILED;
	}
	
}
