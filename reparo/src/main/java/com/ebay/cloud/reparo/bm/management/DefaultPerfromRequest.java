package com.ebay.cloud.reparo.bm.management;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import org.apache.commons.lang.StringUtils;
import org.codehaus.jettison.json.JSONObject;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.LogStackTraceUtil;

public class DefaultPerfromRequest implements PerformRequest{
	private static final AtomicLong LAST_TF_TOKEN_STACK_LOG_TIME = new AtomicLong(0);
	private static final Object TRUST_FABRIC_TOKEN_LOCK = new Object();
	private static volatile String localTrustFabricToken = null;
	private static volatile long localTrustFabricTokenExpireTime = 0;
	
	protected String target;
	protected String assetId;
	protected String desc;
	protected String userName;
	protected String password;
	protected String authEndpoint;
	protected String endPoint;

	private Map<String, Object> attributes;
	protected DefaultPerfromRequest defaultPerfromRequest;
	
	protected DefaultPerfromRequest(PerformRequest request){
		this.target = request.getTarget();
		this.assetId = request.getAssetId();
		this.desc = request.getDesc();
		this.attributes = request.getAttributes();
		this.defaultPerfromRequest = (DefaultPerfromRequest)request;
	}
	
	public DefaultPerfromRequest(String assetId, String target, String desc) {
		this.authEndpoint = PaasContext.getProperty("keystone.url");
		this.userName = PaasContext.getProperty("nova.auth.username");
		this.password = PaasContext.getProperty("nova.auth.password");
		this.target = target;
		this.assetId = assetId;
		this.desc = desc;
	}
	
	public DefaultPerfromRequest(String target, String desc) {
		this.authEndpoint = PaasContext.getProperty("keystone.url");
		this.userName = PaasContext.getProperty("nova.auth.username");
		this.password = PaasContext.getProperty("nova.auth.password");
		this.target = target;
		this.desc = desc;
	}
	
	public DefaultPerfromRequest() {
		
	}
	
	public PerformResponse perform(int tryTimes, int sleepSec){
		if(tryTimes<=0) {
			tryTimes=1;
		}
		if(sleepSec<=0) {
			sleepSec=0;
		}
		PerformResponse resp = null;
		while(tryTimes>0) {
			try {
				resp = perform();
				if (resp.getStatus()) {
					return resp;
				}
			}catch(Throwable ignore) {}
			try {
				Thread.sleep(sleepSec*1000);
			}catch(Throwable ignore) {}
			tryTimes--;			
		}
		return resp;
			
	}
	
	
	public PerformResponse perform(PerformResponse response, int tryTimes, int sleepSec){
		if(tryTimes<=0) {
			tryTimes=1;
		}
		if(sleepSec<=0) {
			sleepSec=0;
		}
		PerformResponse resp = null;
		while(tryTimes>0) {
			try {
				resp = perform(response);
				if (resp.getStatus()) {
					return resp;
				}
			}catch(Exception ignore) {}
			try {
				Thread.sleep(sleepSec*1000);
			}catch(Exception ignore) {}
			tryTimes--;			
		}
		return resp;
			
	}
	
	public static String getTrustFabricToken() {
		String token = getLocalTrustFabricTokenIfValid();
		if(StringUtils.isNotBlank(token)) {
			return token;
		}

		synchronized (TRUST_FABRIC_TOKEN_LOCK) {
			token = getLocalTrustFabricTokenIfValid();
			if(StringUtils.isNotBlank(token)) {
				return token;
			}
			return getTrustFabricTokenOnCacheMiss();
		}
	}

	private static String getTrustFabricTokenOnCacheMiss() {
		LOG.INFO(DefaultPerfromRequest.class, "tess getTrustFabricToken local cache miss");
		logTrustFabricTokenCallerStackIfNeeded();
		String token = null;
		StringBuilder response = new StringBuilder();
		try {
			String[] cmd = { "bash", "-c", "cat "+PaasContext.getProperty("trustfabric.path","/var/run/secrets/trustfabric/trustfabric*.cg") };
			ProcessBuilder pb = new ProcessBuilder(cmd);
			Process process = pb.start();
			InputStream is = process.getInputStream();
			InputStreamReader isr = new InputStreamReader(is);
			BufferedReader br = new BufferedReader(isr);
			String temp;
			
			while ((temp = br.readLine()) != null) {
				response.append(temp + "\n");
			}
			br.close();
			is = process.getErrorStream();
			isr = new InputStreamReader(is);
			br = new BufferedReader(isr);

			while ((temp = br.readLine()) != null) {
				//response.append(temp + "\n");
			}
			br.close();

			int exitValue = process.waitFor();
			if (exitValue != 0) {
				response.setLength(0);
			}
		} catch (Throwable e) {
			LOG.ERROR(DefaultPerfromRequest.class, "getTrustFabricToken error: " + e.getMessage());
		}  
		String code = response.toString();
		if(StringUtils.isNotBlank(code)) {
			token = null;
			try {
				String[] cmd = { "bash", "-c", "curl -k -X POST https://trustfabric.vip.ebay.com/v3/token -d 'client_id=ou%3Dreparotess%2Bl%3Dtcop%2Co%3Dreparotess%2Cdc%3Dtess%2Cdc%3Debay%2Cdc%3Dcom&grant_type=authorization_code&code="+code+"'" };
				ProcessBuilder pb = new ProcessBuilder(cmd);
				Process process = pb.start();
				InputStream is = process.getInputStream();
				InputStreamReader isr = new InputStreamReader(is);
				BufferedReader br = new BufferedReader(isr);
				String temp;
				response.setLength(0);
				while ((temp = br.readLine()) != null) {
					response.append(temp + "\n");
				}
				br.close();
				is = process.getErrorStream();
				isr = new InputStreamReader(is);
				br = new BufferedReader(isr);

				while ((temp = br.readLine()) != null) {
					//response.append(temp + "\n");
				}
				br.close();

				int exitValue = process.waitFor();
				if (exitValue == 0) {
					JSONObject o = new JSONObject(response.toString());    
		 	        token = o.getString("access_token");
		 	        if(StringUtils.isNotBlank(token)) {
		 	        	cacheLocalTrustFabricToken(token);
		 	        	LOG.INFO(DefaultPerfromRequest.class, "tess getTrustFabricToken fetched and cached locally");
						return token;
		 	        }
				}
			} catch (Throwable e) {
				LOG.ERROR(DefaultPerfromRequest.class, "getTrustFabricToken error: " + e.getMessage());
			} 
		}
		String defaultToken = PaasContext.getProperty("trustfabric.token.default","");
		if (StringUtils.isNotBlank(defaultToken)) {
			cacheLocalTrustFabricToken(defaultToken);
		}
		return defaultToken;
	}

	private static String getLocalTrustFabricTokenIfValid() {
		String token = localTrustFabricToken;
		if (StringUtils.isNotBlank(token) && System.currentTimeMillis() < localTrustFabricTokenExpireTime) {
			return token;
		}
		return null;
	}

	private static void cacheLocalTrustFabricToken(String token) {
		int ttlSeconds = PaasContext.getIntProperty("trustfabric.token.local.cache.ttl.seconds", 600);
		localTrustFabricToken = token;
		localTrustFabricTokenExpireTime = System.currentTimeMillis() + ttlSeconds * 1000L;
	}

	private static void logTrustFabricTokenCallerStackIfNeeded() {
		long now = System.currentTimeMillis();
		long interval = PaasContext.getIntProperty("trustfabric.token.stacktrace.log.interval.ms", 300000);
		long last = LAST_TF_TOKEN_STACK_LOG_TIME.get();
		if (now - last < interval) {
			return;
		}
		if (LAST_TF_TOKEN_STACK_LOG_TIME.compareAndSet(last, now)) {
			LOG.INFO(DefaultPerfromRequest.class, "tess getTrustFabricToken cache miss caller stack, rate limited to once per " + interval + " ms");
			LogStackTraceUtil.logCurrentStackTrace();
		}
	}
	
	
	@Override
	public PerformResponse perform() {
		throw new UnsupportedOperationException("Not supported operation");
	}


	@Override
	public PerformResponse perform(PerformResponse response) {
		throw new UnsupportedOperationException("Not supported operation");
	}

	@Override
	public void setAttribute(String key, Object value) {
		if(null == attributes){
			attributes = new HashMap<>();
		}
		attributes.put(key, value);
	}

	@Override
	public Object getKey(String key) {
		if(null != attributes){
			return attributes.get(key);
		}
		return null;
		
	}

	@Override
	public String getStringValue(String key) {
		try {
			return(String) attributes.get(key);
		} catch (Exception e) {
			
		}
		return null;
	}

	
	@Override
	public String getAssetId() {
		return assetId;
	}

	@Override
	public String getTarget() {
		return target;
	}

	@Override
	public String getDesc() {
		return desc;
	}
	
	public String getEndPoint() {
		return endPoint;
	}

	public void setEndPoint(String endPoint) {
		this.endPoint = endPoint;
	}

	

	final public String getAuthUser(){
		return this.userName;
	}
	
	final public String getAuthPassord(){
		return this.password;
	}
	
	final public String getAuthUrl(){
		return this.authEndpoint;
	}

	@Override
	public Map<String, Object> getAttributes() {
		return attributes;
	}

}
