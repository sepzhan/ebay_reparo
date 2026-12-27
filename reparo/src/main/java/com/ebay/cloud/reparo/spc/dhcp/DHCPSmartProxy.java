package com.ebay.cloud.reparo.spc.dhcp;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import org.apache.commons.codec.binary.Base64;
import org.apache.commons.lang3.StringUtils;
import org.apache.http.HttpHost;
import org.apache.http.HttpResponse;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.conn.params.ConnRoutePNames;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.StringEntity;
import org.apache.http.util.EntityUtils;

import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.spc.SPCApi;
import com.ebay.cloud.reparo.spc.common.SmartProxy;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.google.gson.JsonObject;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

public class DHCPSmartProxy extends SmartProxy {

	private static class ClassHolder {
		private static final DHCPSmartProxy s_instance = new DHCPSmartProxy();
	}
	
	public static DHCPSmartProxy getInstance() {
		return ClassHolder.s_instance;
	}

	private DHCPSmartProxy() {
	}
	
	@SuppressWarnings("finally")
	public boolean createReservation(String dhcpEndpoint, String subnet, Map<String, String> attributes, TaskStatusData task) {
		if(isKea(dhcpEndpoint)) {
			String ip = attributes.get("ip");
			String mac = attributes.get("mac");
			String fqdn = attributes.get("hostname");
			return createKeaReservation(dhcpEndpoint, mac, ip, fqdn, task);
		}else {
			String url = dhcpEndpoint + (dhcpEndpoint.endsWith("/")?"":"/") + subnet;
			Map<String, String> header = new HashMap<String, String>();
			header.put("Accept", "application/json");
			String body = this.tranformBody(attributes);
			try {
				SPCApi.post(url, body, header, CA_CERT_PATH, PRIVATE_KEY_PATH, CERT_PATH, true);
			} catch (Exception e) {
				LOG.ERROR(this, e, "Failed to create DHCP host record.");
			} finally {
				String searchResult = this.search(dhcpEndpoint, attributes.get("ip"));
				if (searchResult==null || searchResult.isEmpty() || searchResult.trim().equals("null")) {
					return false;
				} else if (searchResult.contains("mac") && searchResult.contains("ip") && searchResult.contains("hostname")) {
					return true;
				}
				return false;
			}
		}
	}
	
	private String tranformBody(Map<String, String> attributes) {
		Iterator<String> it = attributes.keySet().iterator();
		StringBuilder sb = new StringBuilder();
		while (it.hasNext()) {
			String key = it.next();
			if (key.equals("subnet")) {
				continue;
			}
			String val = attributes.get(key);
			sb.append(key + "=" + val + "&");
		}
		String body = sb.toString();
		body = body.endsWith("&") ? body.substring(0, body.length()-1) : body;
		return body;
	}
	
	/**
	 * 
	 * @param dhcpEndpoint
	 * @param addr		could be ip or mac
	 * @param subnet
	 * @throws Exception 
	 */
	@SuppressWarnings("finally")
	public boolean deleteReservation(String dhcpEndpoint, String subnet, String addr) {
		if(isKea(dhcpEndpoint)) {
			return deleteKeaReservation(dhcpEndpoint, addr);
		}else {
			if(StringUtils.isNotBlank(subnet)) {
				String querypath = subnet + "/" + addr;
				String url = dhcpEndpoint + (dhcpEndpoint.endsWith("/")?"":"/") + querypath;
				Map<String, String> header = new HashMap<String, String>();
				header.put("Accept", "application/json");
				try {
					SPCApi.delete(url, null, header, CA_CERT_PATH, PRIVATE_KEY_PATH, CERT_PATH, true);
				} catch (Exception e) {
					LOG.ERROR(this, e, "DHCP host record delete reservation err.");
				} finally {
					String searchResult = this.search(dhcpEndpoint, addr);
					if (searchResult==null || searchResult.isEmpty() || searchResult.trim().equals("null")) {
						return true;
					} else if (searchResult.contains("mac") && searchResult.contains("ip") && searchResult.contains("hostname")) {
						return false;
					}
					return true;
				}
			}else {
				return false;
			}
		}
	}
	
	
	public boolean deleteKeaReservation(String dhcpEndpoint, String addr) {
		CustomHttpClient client = null;
    	try{
    		dhcpEndpoint = convertToKeaEP(dhcpEndpoint);

    		String body=null;
    		if(Validator.isMacAddress(addr)) {
    			body="{ \"service\": [ \"dhcp4\" ],"
    					  +"\"command\": \"reservation-del\","
    					  +"\"arguments\": {"
    					    +"\"identifier\": \""+addr+"\","
    					    +"\"identifier-type\": \"hw-address\","
    					    +"\"subnet-id\": 0"
    					  +"}"
    				  +"}";
    		}else if (Validator.isIPAddress(addr)) {
    			body="{ \"service\": [ \"dhcp4\" ],"
    					  +"\"command\": \"reservation-del\","
    					  +"\"arguments\": {"
    					    +"\"ip-address\": \""+addr+"\","
    					    +"\"subnet-id\": 0"
    					  +"}"
    				  +"}";
    		}else {
    			return false;
    		}
    		
    		
    		client = NetworkUtil.getHttpClient(NetworkUtil.SERVICE_TIMEOUT, false);	
	    	
    		//use reverseproxy for sddz url
            if(StringUtils.containsIgnoreCase(dhcpEndpoint, ".sddz.") && !PaasContext.isDev()) {
            	try {
	            	String HTTP_PROXY_SERVER=PaasContext.getProperty("reverse.proxy.http.server","");
	                int HTTP_PROXY_PORT=PaasContext.getIntProperty("reverse.proxy.http.port",80);
	                if(StringUtils.isNotBlank(HTTP_PROXY_SERVER)) {
		            	HttpHost proxy = new HttpHost(HTTP_PROXY_SERVER, HTTP_PROXY_PORT);
		                client.getParams().setParameter(ConnRoutePNames.DEFAULT_PROXY, proxy);
		                LOG.INFO(NetworkUtil.class, String.format("set reverse proxy %s:%s for sddz %s", HTTP_PROXY_SERVER,HTTP_PROXY_PORT, dhcpEndpoint));
	                }
            	}catch(Exception ignore) {}
            }
            
	        HttpPost request = new HttpPost(dhcpEndpoint);
	        StringEntity entity = new StringEntity(body, ContentType.APPLICATION_JSON);
	        if(StringUtils.containsIgnoreCase(dhcpEndpoint, "sddz")) {
	        	prepareHeaders(request, true);
	        }else {
	        	prepareHeaders(request, false);
	        }
	        request.setEntity(entity);
	        HttpResponse resp = client.execute(request); 
	        String content = EntityUtils.toString(resp.getEntity());
	        if(content!=null && content.trim().startsWith("[")) {
	        	content = content.substring(1);
	        }
	        if(content!=null && content.trim().endsWith("]")) {
	        	content = content.substring(0,content.length()-1);
	        }
	        JSONObject json = JSONObject.fromObject(content);
	        int result = json.getInt("result");
	        if(result==0) {
	        	return true;
	        }
	        
    	}catch(Exception e){
    		LOG.ERROR(this, e, "deleteKeaReservation failed: "+addr );    		
    	}finally {
			if(client!=null) {
				try{
					client.cleanup();
				}catch(Exception ignore) {}
			}
		}
    	return false;
	}
	
	
	public boolean createKeaReservation(String dhcpEndpoint, String mac, String ip, String fqdn, TaskStatusData task) {
		CustomHttpClient client = null;
    	try{
    		dhcpEndpoint = convertToKeaEP(dhcpEndpoint);

    		final String body="{" 
    				+"\"service\": [ \"dhcp4\" ],"
    				+"\"command\": \"reservation-add\","
    				+"\"arguments\": {"
    					+"\"reservation\": {"
    						+"\"hw-address\": \""+mac+"\","
    						+"\"ip-address\": \""+ip+"\","
    						+"\"server-hostname\": \""+fqdn+"\","
    				        +"\"hostname\": \""+fqdn+"\","
    				        +"\"subnet-id\": 0"
    				    +"}"
    				+"}"
    			+"}";
    		
    		client = NetworkUtil.getHttpClient(NetworkUtil.SERVICE_TIMEOUT, false);	
    		
    		//use reverseproxy for sddz url
            if(StringUtils.containsIgnoreCase(dhcpEndpoint, ".sddz.") && !PaasContext.isDev()) {
            	try {
	            	String HTTP_PROXY_SERVER=PaasContext.getProperty("reverse.proxy.http.server","");
	                int HTTP_PROXY_PORT=PaasContext.getIntProperty("reverse.proxy.http.port",80);
	                if(StringUtils.isNotBlank(HTTP_PROXY_SERVER)) {
		            	HttpHost proxy = new HttpHost(HTTP_PROXY_SERVER, HTTP_PROXY_PORT);
		                client.getParams().setParameter(ConnRoutePNames.DEFAULT_PROXY, proxy);
		                LOG.INFO(NetworkUtil.class, String.format("set reverse proxy %s:%s for sddz %s", HTTP_PROXY_SERVER,HTTP_PROXY_PORT, dhcpEndpoint));
	                }
            	}catch(Exception ignore) {}
            }
	    	
	        HttpPost request = new HttpPost(dhcpEndpoint);
	        StringEntity entity = new StringEntity(body, ContentType.APPLICATION_JSON);
	        if(StringUtils.containsIgnoreCase(dhcpEndpoint, "sddz")) {
	        	prepareHeaders(request, true);
	        }else {
	        	prepareHeaders(request, false);
	        }
	        request.setEntity(entity);
	        HttpResponse resp = client.execute(request); 
	        String content = EntityUtils.toString(resp.getEntity());
	        if(content!=null && content.trim().startsWith("[")) {
	        	content = content.substring(1);
	        }
	        if(content!=null && content.trim().endsWith("]")) {
	        	content = content.substring(0,content.length()-1);
	        }
	        JSONObject json = JSONObject.fromObject(content);
	        int result = json.getInt("result");
	        if(result==0) {
	        	return true;
	        }else {
	        	try {
		        	if(task!=null) {
		        		task.updateStatus(JobStatusEnum.EXECUTING, "response of create Kea reservation: "+content);
		        	}
	        	}catch(Exception ignore) {}
	        }
	        
    	}catch(Exception e){
    		LOG.ERROR(this, e, "createKeaReservation failed: "+mac ); 
    		try {
	        	if(task!=null) {
	        		task.updateStatus(JobStatusEnum.EXECUTING, "create Kea reservation failed: "+e.getMessage());
	        	}
        	}catch(Exception ignore) {}
    	}finally {
			if(client!=null) {
				try{
					client.cleanup();
				}catch(Exception ignore) {}
			}
		}
    	return false;
	}
	
	private String convertToKeaEP(String dhcpEndpoint) {
		if(StringUtils.containsIgnoreCase(dhcpEndpoint,":8443")){
			dhcpEndpoint = dhcpEndpoint.replaceAll("8443", "443");
		}
		if(StringUtils.endsWithIgnoreCase(dhcpEndpoint, "dhcp/")) {
			dhcpEndpoint = StringUtils.removeEndIgnoreCase(dhcpEndpoint, "dhcp/");
		}else if(StringUtils.endsWithIgnoreCase(dhcpEndpoint, "dhcp")) {
			dhcpEndpoint = StringUtils.removeEndIgnoreCase(dhcpEndpoint, "dhcp");
		}
		if(StringUtils.startsWithIgnoreCase(dhcpEndpoint, "kea>>")) {
			dhcpEndpoint = StringUtils.removeStartIgnoreCase(dhcpEndpoint, "kea>>");
		}
		return dhcpEndpoint;
	}
	
	
	public boolean isKea(String dhcpEndpoint) {
		if(StringUtils.startsWithIgnoreCase(dhcpEndpoint, "kea>>")) {
			LOG.INFO(this, "isKea true>>"+dhcpEndpoint); 
			return true;
		}else {
			LOG.INFO(this, "isKea false>>"+dhcpEndpoint); 
			return false;
		}
	}
	
	
	
	public String searchKeaDHCPScope(String dhcpEndpoint, String subnetId) {
		CustomHttpClient client = null;
		
    	try{
    		client = NetworkUtil.getHttpClient(NetworkUtil.SERVICE_TIMEOUT, false);
    		
    		//use reverseproxy for sddz url
            if(StringUtils.containsIgnoreCase(dhcpEndpoint, ".sddz.") && !PaasContext.isDev()) {
            	try {
	            	String HTTP_PROXY_SERVER=PaasContext.getProperty("reverse.proxy.http.server","");
	                int HTTP_PROXY_PORT=PaasContext.getIntProperty("reverse.proxy.http.port",80);
	                if(StringUtils.isNotBlank(HTTP_PROXY_SERVER)) {
		            	HttpHost proxy = new HttpHost(HTTP_PROXY_SERVER, HTTP_PROXY_PORT);
		                client.getParams().setParameter(ConnRoutePNames.DEFAULT_PROXY, proxy);
		                LOG.INFO(NetworkUtil.class, String.format("set reverse proxy %s:%s for sddz %s", HTTP_PROXY_SERVER,HTTP_PROXY_PORT, dhcpEndpoint));
	                }
            	}catch(Exception ignore) {}
            }

    		subnetId = StringUtils.substringBefore(subnetId, "/");

    		dhcpEndpoint = convertToKeaEP(dhcpEndpoint);
    		String body=null;

    		JsonArray subnetList = (JsonArray) CacheManager.getInstance().get("dhcpSubnetList");
    		if(subnetList==null) {
    			body="{ \"service\": [ \"dhcp4\" ],"
  					  +"\"command\": \"remote-subnet4-list\","
  					  +"\"arguments\": {"
  					    +"\"server-tags\": [ \"all\" ],"
  					    +"\"remote\": { \"type\": \"mysql\" }"
  					  +"}"
  				  +"}";
	  	    	
	  	        HttpPost request = new HttpPost(dhcpEndpoint);
	  	        StringEntity entity = new StringEntity(body, ContentType.APPLICATION_JSON);
	  	        if(StringUtils.containsIgnoreCase(dhcpEndpoint, "sddz")) {
		        	prepareHeaders(request, true);
		        }else {
		        	prepareHeaders(request, false);
		        }
	  	        request.setEntity(entity);
	  	        HttpResponse resp = client.execute(request);
	  	        String content = EntityUtils.toString(resp.getEntity());
	  	        if(content!=null) {
	  	        	if(content.startsWith("[") && content.endsWith("]")) {
	  	        		content = content.substring(1,content.length()-1);
	  	        	}
	  	        	long jsonStartTime = System.currentTimeMillis();
	  	        	JsonParser parser = new JsonParser();
	  	        	JsonObject json = parser.parse(content).getAsJsonObject();
	  	        	JsonObject arguments = json.getAsJsonObject("arguments");
	  	        	subnetList = arguments.getAsJsonArray("subnets");
	  	        	long jsonEndTime = System.currentTimeMillis();
	  	        	LOG.INFO(this,"json parse time: " + (jsonEndTime-jsonStartTime) + "ms");
	  	        }
    			
    			
    			if(subnetList!=null && subnetList.size()>0) {
    				CacheManager.getInstance().set("dhcpSubnetList", subnetList, 3600);
    			}
    		}
    		
    		if(subnetList!=null) {
			
	        	for(int i=0; i<subnetList.size();i++ ) {
			        JsonObject subnet = subnetList.get(i).getAsJsonObject();

			        if (StringUtils.containsIgnoreCase(subnet.get("subnet").getAsString(), subnetId)) {
				        String networkName = subnet.has("shared-network-name")
						        ? subnet.get("shared-network-name").getAsString()
						        : "";
	        			if(StringUtils.isNotBlank(networkName)) {
	        				body="{ \"service\": [ \"dhcp4\" ],"
	          					  +"\"command\": \"remote-network4-get\","
	          					  +"\"arguments\": {"
	          					    +"\"subnets-include\": \"full\","
	          					    +"\"remote\": { \"type\": \"mysql\" },"
	          					    +"\"shared-networks\": [" +
	          					    "      {" +
	          					    "        \"name\": \""+ networkName +"\"" +
	          					    "      }" +
	          					    "    ]"
	          					  +"}"
	          				  +"}";
	        				HttpPost request2 = new HttpPost(dhcpEndpoint);
	        		        StringEntity entity2 = new StringEntity(body, ContentType.APPLICATION_JSON);
	        		        if(StringUtils.containsIgnoreCase(dhcpEndpoint, "sddz")) {
	        		        	prepareHeaders(request2, true);
	        		        }else {
	        		        	prepareHeaders(request2, false);
	        		        }
	        		        request2.setEntity(entity2);
	        		        HttpResponse resp2 = client.execute(request2);
	        		        String content2 = EntityUtils.toString(resp2.getEntity());
	        		        if(content2!=null) {
	        		        	if(content2.startsWith("[") && content2.endsWith("]")) {
	        		        		content2 = content2.substring(1,content2.length()-1);
	        		        	}
				                long jsonStartTime2 = System.currentTimeMillis();
				                JsonParser parser = new JsonParser();
				                JsonObject json2 = parser.parse(content2).getAsJsonObject();

				                JsonArray subnetList2 = json2.getAsJsonObject("arguments").getAsJsonArray("shared-networks");
	        		        	for(int j=0; j<subnetList2.size();j++ ) {
					                JsonObject subnet2 = subnetList2.get(j).getAsJsonObject();
					                JsonArray subnetList3 = subnet2.getAsJsonArray("subnet4");
	        		        		for(int k=0; k<subnetList3.size();k++ ) {
						                JsonObject subnet3 = subnetList3.get(k).getAsJsonObject();
						                if (StringUtils.containsIgnoreCase(subnet3.get("subnet").getAsString(), subnetId)){
							                JsonObject s = subnet3.getAsJsonArray("pools").get(0).getAsJsonObject();
	        		        				return s.get("pool").getAsString();
	        		        			}
	        		        		}
	        		        			
	        		        		
	        		        	}
	        		        	long jsonEndTime2 = System.currentTimeMillis();
	        		        	LOG.INFO(this,"json2 parse time: " + (jsonEndTime2-jsonStartTime2) + "ms");
	        		        	
	        		        	

	        		        }
	        				
	        			}
	        		}
	        	}
	        }
	        
	        
	        
	        
    	}catch(Exception e){
    		LOG.ERROR(this, e, "searchKeaDHCPScope failed: "+subnetId );    		
    	}finally {
			if(client!=null) {
				try{
					client.cleanup();
				}catch(Exception ignore) {}
			}
		}
    	return null;
	}
	
	
	public String searchKeaReservation(String dhcpEndpoint, String addr) {
		CustomHttpClient client = null;
    	try{
    		dhcpEndpoint = convertToKeaEP(dhcpEndpoint);
    		String body=null;
    		if(Validator.isMacAddress(addr)) {
    			body="{ \"service\": [ \"dhcp4\" ],"
    					  +"\"command\": \"reservation-get\","
    					  +"\"arguments\": {"
    					    +"\"identifier\": \""+addr+"\","
    					    +"\"identifier-type\": \"hw-address\","
    					    +"\"subnet-id\": 0"
    					  +"}"
    				  +"}";
    		}else if (Validator.isIPAddress(addr)) {
    			body="{ \"service\": [ \"dhcp4\" ],"
    					  +"\"command\": \"reservation-get\","
    					  +"\"arguments\": {"
    					    +"\"ip-address\": \""+addr+"\","
    					    +"\"subnet-id\": 0"
    					  +"}"
    				  +"}";
    		}else {
    			return null;
    		}
    		
    		client = NetworkUtil.getHttpClient(NetworkUtil.SERVICE_TIMEOUT, false);	
	    	
    		//use reverseproxy for sddz url
            if(StringUtils.containsIgnoreCase(dhcpEndpoint, ".sddz.") && !PaasContext.isDev()) {
            	try {
	            	String HTTP_PROXY_SERVER=PaasContext.getProperty("reverse.proxy.http.server","");
	                int HTTP_PROXY_PORT=PaasContext.getIntProperty("reverse.proxy.http.port",80);
	                if(StringUtils.isNotBlank(HTTP_PROXY_SERVER)) {
		            	HttpHost proxy = new HttpHost(HTTP_PROXY_SERVER, HTTP_PROXY_PORT);
		                client.getParams().setParameter(ConnRoutePNames.DEFAULT_PROXY, proxy);
		                LOG.INFO(NetworkUtil.class, String.format("set reverse proxy %s:%s for sddz %s", HTTP_PROXY_SERVER,HTTP_PROXY_PORT, dhcpEndpoint));
	                }
            	}catch(Exception ignore) {}
            }
            
	        HttpPost request = new HttpPost(dhcpEndpoint);
	        StringEntity entity = new StringEntity(body, ContentType.APPLICATION_JSON);
	        if(StringUtils.containsIgnoreCase(dhcpEndpoint, "sddz")) {
	        	prepareHeaders(request, true);
	        }else {
	        	prepareHeaders(request, false);
	        }
	        request.setEntity(entity);
	        HttpResponse resp = client.execute(request); 
	        String content = EntityUtils.toString(resp.getEntity());
	        if(content!=null && content.trim().startsWith("[")) {
	        	content = content.substring(1);
	        }
	        if(content!=null && content.trim().endsWith("]")) {
	        	content = content.substring(0,content.length()-1);
	        }
	        JSONObject json = JSONObject.fromObject(content);
	        int result = json.getInt("result");
	        if(result==0) {
	        	JSONObject r = json.getJSONObject("arguments");
	        	r.put("mac", r.getString("hw-address"));
	        	r.put("ip", r.getString("ip-address"));
	        	return r.toString();
	        }
	        
    	}catch(Exception e){
    		LOG.ERROR(this, e, "searchKeaReservation failed: "+addr );    		
    	}finally {
			if(client!=null) {
				try{
					client.cleanup();
				}catch(Exception ignore) {}
			}
		}
    	return null;
	}
	
	
	
	public String searchKeaLease(String dhcpEndpoint, String addr) {
		CustomHttpClient client = null;
    	try{
    		dhcpEndpoint = convertToKeaEP(dhcpEndpoint);
    		String body=null;
    		boolean isMac = false;
    		if(Validator.isMacAddress(addr)) {
    			isMac = true;
    			body="{ \"service\": [ \"dhcp4\" ],"
    					  +"\"command\": \"lease4-get-by-hw-address\","
    					  +"\"arguments\": {"
    					    +"\"hw-address\": \""+addr+"\""
    					  +"}"
    				  +"}";
    		}else if (Validator.isIPAddress(addr)) {
    			body="{ \"service\": [ \"dhcp4\" ],"
    					  +"\"command\": \"lease4-get\","
    					  +"\"arguments\": {"
    					    +"\"ip-address\": \""+addr+"\""
    					  +"}"
    				  +"}";
    		}else {
    			return null;
    		}
    		
    		client = NetworkUtil.getHttpClient(NetworkUtil.SERVICE_TIMEOUT, false);	
	    	
    		//use reverseproxy for sddz url
            if(StringUtils.containsIgnoreCase(dhcpEndpoint, ".sddz.") && !PaasContext.isDev()) {
            	try {
	            	String HTTP_PROXY_SERVER=PaasContext.getProperty("reverse.proxy.http.server","");
	                int HTTP_PROXY_PORT=PaasContext.getIntProperty("reverse.proxy.http.port",80);
	                if(StringUtils.isNotBlank(HTTP_PROXY_SERVER)) {
		            	HttpHost proxy = new HttpHost(HTTP_PROXY_SERVER, HTTP_PROXY_PORT);
		                client.getParams().setParameter(ConnRoutePNames.DEFAULT_PROXY, proxy);
		                LOG.INFO(NetworkUtil.class, String.format("set reverse proxy %s:%s for sddz %s", HTTP_PROXY_SERVER,HTTP_PROXY_PORT, dhcpEndpoint));
	                }
            	}catch(Exception ignore) {}
            }
            
	        HttpPost request = new HttpPost(dhcpEndpoint);
	        StringEntity entity = new StringEntity(body, ContentType.APPLICATION_JSON);
	        if(StringUtils.containsIgnoreCase(dhcpEndpoint, "sddz")) {
	        	prepareHeaders(request, true);
	        }else {
	        	prepareHeaders(request, false);
	        }
	        request.setEntity(entity);
	        HttpResponse resp = client.execute(request); 
	        String content = EntityUtils.toString(resp.getEntity());
	        if(content!=null && content.trim().startsWith("[")) {
	        	content = content.substring(1);
	        }
	        if(content!=null && content.trim().endsWith("]")) {
	        	content = content.substring(0,content.length()-1);
	        }
	        JSONObject json = JSONObject.fromObject(content);
	        int result = json.getInt("result");
	        if(result==0) {
	        	JSONObject r = json.getJSONObject("arguments");
	        	if(isMac) {
	        		JSONArray rArray = r.getJSONArray("leases");
	        		if (rArray.size()>1) {
	        			for(int i=(rArray.size()-1);i>=0;i--) {
	        				r = (JSONObject)rArray.get(i);
	        				if(i==0) {
	        					r.put("mac", r.getString("hw-address"));
					        	r.put("ip", r.getString("ip-address"));
					        	r.put("islease", true);
					        	return r.toString();
	        				}else {
		        				String ip = r.getString("ip-address");
		        				if(StringUtils.isNotBlank(ip)) {
		        					String macaddress = BMC.exeCommonIPMICommand(ip, "lan print |grep -i 'Mac Address'", 10, 1);
		        					if(StringUtils.containsIgnoreCase(macaddress, addr)) {
		        						r.put("mac", r.getString("hw-address"));
		    				        	r.put("ip", r.getString("ip-address"));
		    				        	r.put("islease", true);
		    				        	return r.toString();
		        					}
		        				}
	        				}
		        			
	        			}
	        		}else {
		        		for(Object l: rArray) {
		        			r = (JSONObject)l;
		        			r.put("mac", r.getString("hw-address"));
				        	r.put("ip", r.getString("ip-address"));
				        	r.put("islease", true);
				        	return r.toString();
		        		}
	        		}
	        	}else {
		        	r.put("mac", r.getString("hw-address"));
		        	r.put("ip", r.getString("ip-address"));
		        	r.put("islease", true);
		        	return r.toString();
	        	}
	        }
	        
    	}catch(Exception e){
    		if(StringUtils.containsIgnoreCase(dhcpEndpoint, ".sddz.") && !PaasContext.isDev()) {
    			LOG.ERROR(this, e, "sddz searchKeaLease failed: "+addr +">>>"+e.getMessage()); 
    		}else {
    			LOG.ERROR(this, e, "searchKeaLease failed: "+addr +">>>"+e.getMessage()); 
    		}
    	}finally {
			if(client!=null) {
				try{
					client.cleanup();
				}catch(Exception ignore) {}
			}
		}
    	return null;
	}
	
	
	public void prepareHeaders(HttpPost request, boolean isSDDZ) {
		String username = PaasContext.getProperty("kea.auth.username","reparo");
		String password = PaasContext.getProperty("kea.auth.password","fFzECjk-bf4iu)*A");
		if(isSDDZ) {
			password = PaasContext.getProperty("kea.sddz.auth.password","fFzECjk-bf4iu)*A");
			if(!PaasContext.isDev()) {
				String tfToken = DefaultPerfromRequest.getTrustFabricToken();
				request.addHeader("Proxy-Authorization", "Bearer "+tfToken);
			}
		}
		String authkey = "Basic " + new String(Base64.encodeBase64((username + ":" + password).getBytes()));
        request.addHeader("Content-type", "application/json");
		request.addHeader("Authorization",authkey);		
	}
	/**
	 * 
	 * @param val	could be mac, ip or hostname
	 * @return res.contains("mac") && res.contains("ip") && res.contains("hostname"))
	 * @throws Exception 
	 */
	public String search(String dhcpEndpoint, String val) {
		if(isKea(dhcpEndpoint)) {
			String result = searchKeaLease(dhcpEndpoint, val);
			if(StringUtils.isBlank(result)) {
				result = searchKeaReservation(dhcpEndpoint, val);;
			}
			if(StringUtils.containsIgnoreCase(dhcpEndpoint, "sddz")){
				LOG.INFO(this, "sddz isKea query result for mac:"+val+">>>"+result); 
			}
			return result;
		}else {
			String querypath = "search/" + val;
			String res = null;
			try {
				res = (String) this.get(dhcpEndpoint, querypath);
			} catch (Exception e) {
				String msg = "DHCP search API failed.";
				res = e.getMessage();
				LOG.ERROR(this, e, msg + e.getMessage());
			}
			return res;
		}
	}
	
	public String searchHRFirst(String dhcpEndpoint, String val) {
		if(isKea(dhcpEndpoint)) {
			String result = searchKeaReservation(dhcpEndpoint, val);
			if(StringUtils.isNotBlank(result)) {
				return result;
			}else {
				return searchKeaLease(dhcpEndpoint, val);
			}
		}else {
			String querypath = "search/" + val;
			String res = null;
			try {
				res = (String) this.get(dhcpEndpoint, querypath);
			} catch (Exception e) {
				String msg = "DHCP search API failed.";
				res = e.getMessage();
				LOG.ERROR(this, e, msg + e.getMessage());
			}
			return res;
		}
	}
	
	private Object get(String spcep, String querypath) throws Exception {
		String url = spcep + (spcep.endsWith("/")?"":"/") + querypath;
		Map<String, String> header = new HashMap<String, String>();
		header.put("Accept", "application/json");
		String res = SPCApi.get(url, header, CA_CERT_PATH, PRIVATE_KEY_PATH, CERT_PATH, true);
		JSONObject json = JSONObject.fromObject(res);
		return json.toString();
	}
	
}