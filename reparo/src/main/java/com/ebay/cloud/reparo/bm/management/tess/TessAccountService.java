package com.ebay.cloud.reparo.bm.management.tess;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.jersey.api.client.Client;
import com.sun.jersey.api.client.ClientResponse;
import com.sun.jersey.api.client.config.ClientConfig;
import com.sun.jersey.api.client.config.DefaultClientConfig;
import com.sun.jersey.client.urlconnection.HttpURLConnectionFactory;
import com.sun.jersey.client.urlconnection.URLConnectionClientHandler;

public class TessAccountService {
	private static final int TESS_ACCOUNT_SERVICE_TIMEOUT_MS = 60000;
	private static final int TESS_ACCOUNT_SERVICE_TIMEOUT_SECONDS = 120;

	private static ClientConfig newClientConfig() {
		ClientConfig config = new DefaultClientConfig();
		config.getProperties().put(ClientConfig.PROPERTY_CONNECT_TIMEOUT, TESS_ACCOUNT_SERVICE_TIMEOUT_MS);
		config.getProperties().put(ClientConfig.PROPERTY_READ_TIMEOUT, TESS_ACCOUNT_SERVICE_TIMEOUT_MS);
		return config;
	}

	private static <T> T executeWithTimeout(Callable<T> task, String operation) {
		ExecutorService executor = Executors.newSingleThreadExecutor();
		Future<T> future = executor.submit(task);
		try {
			return future.get(TESS_ACCOUNT_SERVICE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
		} catch (Exception e) {
			future.cancel(true);
			LOG.ERROR(TessAccountService.class, e, operation + " timed out or failed after " + TESS_ACCOUNT_SERVICE_TIMEOUT_SECONDS + " seconds");
		} finally {
			executor.shutdownNow();
		}
		return null;
	}

	private static JsonObject parseJsonObject(String content) {
		return new JsonParser().parse(content).getAsJsonObject();
	}

	private static JsonObject getJsonObject(JsonObject parent, String key) {
		if (parent != null && parent.has(key) && !parent.get(key).isJsonNull()) {
			return parent.getAsJsonObject(key);
		}
		return null;
	}

	private static String getString(JsonObject parent, String key) {
		if (parent != null && parent.has(key) && !parent.get(key).isJsonNull()) {
			return parent.get(key).getAsString();
		}
		return null;
	}

	private static JsonArray getJsonArray(JsonObject parent, String key) {
		if (parent != null && parent.has(key) && !parent.get(key).isJsonNull()) {
			return parent.getAsJsonArray(key);
		}
		return null;
	}

	private static String getAccountName(JsonObject responseJson) {
		JsonObject metadata = getJsonObject(responseJson, "metadata");
		String account = getString(getJsonObject(metadata, "labels"), "account.tess.io/name");
		if (StringUtils.isBlank(account)) {
			account = getString(getJsonObject(metadata, "annotations"), "account.tess.io/name");
		}
		return account;
	}

	private static String[] toStringArray(JsonArray array) {
		if (array == null) {
			return null;
		}
		List<String> values = new ArrayList<String>();
		for (JsonElement element : array) {
			if (element != null && !element.isJsonNull()) {
				values.add(element.getAsString());
			}
		}
		return values.toArray(new String[values.size()]);
	}

	
	public static String getAccountByNamespace(final String nameSpace){
		return executeWithTimeout(new Callable<String>() {
			@Override
			public String call() throws Exception {
				return getAccountByNamespaceInternal(nameSpace);
			}
		}, "getAccountByNamespace " + nameSpace);
	}

	private static String getAccountByNamespaceInternal(String nameSpace){
		try {
			ClientConfig config = newClientConfig();
			Client client = Client.create(config);
			String url = PaasContext.getProperty("tess.account.service.endpoint.prod", "https://cr.ebay.tess.io/") + "api/v1/namespaces/" + nameSpace;
			String token = DefaultPerfromRequest.getTrustFabricToken();
			//String token = AuthManager.getInstance().getProdAuthToken();
			ClientResponse response = null;
			response = client.resource(url).accept("application/json").type("application/json").header("X-EBAY-TF-AUTHORIZATION", "Bearer "+token).get(ClientResponse.class);
			//response = client.resource(url).accept("application/json").type("application/json").header("Authorization", "Bearer "+token).get(ClientResponse.class);
			if ((response.getStatus() == 201 || response.getStatus() == 200)) {	
				String resp = response.getEntity(String.class);
				if(resp!=null) {
					return getAccountName(parseJsonObject(resp));
				}
			}else if(response.getStatus() == 404){
				url = PaasContext.getProperty("tess.account.service.endpoint.pp", "https://apiserver.fcp-pp.svc.11.tess.io/") + "api/v1/namespaces/" + nameSpace;				
				response = client.resource(url).accept("application/json").type("application/json").header("X-EBAY-TF-AUTHORIZATION", "Bearer "+token).get(ClientResponse.class);
				//response = client.resource(url).accept("application/json").type("application/json").header("Authorization", "Bearer "+token).get(ClientResponse.class);
				if ((response.getStatus() == 201 || response.getStatus() == 200)) {	
					String resp = response.getEntity(String.class);
					if(resp!=null) {
						return getAccountName(parseJsonObject(resp));
					}
				}
			}
		}catch(Exception e) {
			LOG.ERROR(e,"Encountered error in getAccountByNamespace query "+e.getMessage());
		}
		return null;
	}
	
	public static String getGroupByAccount(final String account){
		return executeWithTimeout(new Callable<String>() {
			@Override
			public String call() throws Exception {
				return getGroupByAccountInternal(account);
			}
		}, "getGroupByAccount " + account);
	}

	private static String getGroupByAccountInternal(String account){
		try {
			ClientConfig config = newClientConfig();
			Client client = Client.create(config);
			String url = PaasContext.getProperty("tess.account.service.endpoint.prod", "https://cr.ebay.tess.io/") + "apis/ebay/v1alpha1/accounts/" + account;
			String token = DefaultPerfromRequest.getTrustFabricToken();
			//String token = AuthManager.getInstance().getProdAuthToken();
			ClientResponse response = null;
			response = client.resource(url).accept("application/json").type("application/json").header("X-EBAY-TF-AUTHORIZATION", "Bearer "+token).get(ClientResponse.class);
			//response = client.resource(url).accept("application/json").type("application/json").header("Authorization", "Bearer "+token).get(ClientResponse.class);
			if ((response.getStatus() == 201 || response.getStatus() == 200)) {	
				String resp = response.getEntity(String.class);
				if(resp!=null) {
					JsonObject responseJson = parseJsonObject(resp);
					return getString(getJsonObject(getJsonObject(responseJson, "spec"), "groupRef"), "name");
				}
			}else if(response.getStatus() == 404) {
				url = PaasContext.getProperty("tess.account.service.endpoint.pp", "https://apiserver.fcp-pp.svc.11.tess.io/") + "apis/ebay/v1alpha1/accounts/" + account;
				response = client.resource(url).accept("application/json").type("application/json").header("X-EBAY-TF-AUTHORIZATION", "Bearer "+token).get(ClientResponse.class);
				//response = client.resource(url).accept("application/json").type("application/json").header("Authorization", "Bearer "+token).get(ClientResponse.class);
				if ((response.getStatus() == 201 || response.getStatus() == 200)) {	
					String resp = response.getEntity(String.class);
					if(resp!=null) {
						JsonObject responseJson = parseJsonObject(resp);
						return getString(getJsonObject(getJsonObject(responseJson, "spec"), "groupRef"), "name");
					}
				}
			}
		}catch(Exception e) {
			LOG.ERROR(e,"Encountered error in getGroupByAccount query "+e.getMessage());
		}
		return null;
	}
	
	
	public static String getPDBByClusterAndNamespace(final String clusterId, final String namespace){
		return executeWithTimeout(new Callable<String>() {
			@Override
			public String call() throws Exception {
				return getPDBByClusterAndNamespaceInternal(clusterId, namespace);
			}
		}, "getPDBByClusterAndNamespace " + clusterId + "/" + namespace);
	}

	private static String getPDBByClusterAndNamespaceInternal(String clusterId, String namespace){
		try {
			
			ClientConfig config = newClientConfig();
			Client client = Client.create(config);
			if (PaasContext.isDev()){
				client = new Client(new URLConnectionClientHandler(
				        new HttpURLConnectionFactory() {
				    Proxy p = new Proxy(Proxy.Type.HTTP,new InetSocketAddress("127.0.0.1", 8118));
				    @Override
				    public HttpURLConnection getHttpURLConnection(URL url)
				            throws IOException {
				        return (HttpURLConnection) url.openConnection(p);
				    }
				}), config);
			}
			String token = DefaultPerfromRequest.getTrustFabricToken();
			//String token = AuthManager.getInstance().getProdAuthToken();
			String ep = TessAccountService.getApiEpByClusterInternal(client, token, clusterId);						
			if(StringUtils.isBlank(ep)) {
				ep = "https://api.system.svc."+clusterId+".tess.io/apis/policy/v1beta1/namespaces/" + namespace+ "/poddisruptionbudgets";
			}else {
				ep = "https://"+ep+"/apis/policy/v1beta1/namespaces/" + namespace+ "/poddisruptionbudgets";
			}
			
			ClientResponse response = null;
			response = client.resource(ep).accept("application/json").type("application/json").header("X-EBAY-TF-AUTHORIZATION", "Bearer "+token).get(ClientResponse.class);
			//response = client.resource(ep).accept("application/json").type("application/json").header("Authorization", "Bearer "+token).get(ClientResponse.class);
			if ((response.getStatus() == 201 || response.getStatus() == 200)) {	
				String resp = response.getEntity(String.class);
				if(resp!=null) {
					JsonArray items = getJsonArray(parseJsonObject(resp), "items");
					return items == null ? null : items.toString();
				}
			}
		}catch(Exception e) {
			LOG.ERROR(e,"Encountered error in getPDBByClusterAndNamespace query "+e.getMessage());
		}
		return null;
	}
	
	
	public static String getHealthMonitorsByClusterAndNamespace(final String clusterId, final String namespace){
		return executeWithTimeout(new Callable<String>() {
			@Override
			public String call() throws Exception {
				return getHealthMonitorsByClusterAndNamespaceInternal(clusterId, namespace);
			}
		}, "getHealthMonitorsByClusterAndNamespace " + clusterId + "/" + namespace);
	}

	private static String getHealthMonitorsByClusterAndNamespaceInternal(String clusterId, String namespace){
		try {
			
			ClientConfig config = newClientConfig();
			Client client = Client.create(config);
			String token = DefaultPerfromRequest.getTrustFabricToken();
			//String token = AuthManager.getInstance().getProdAuthToken();
			String ep = TessAccountService.getApiEpByClusterInternal(client, token, clusterId);						
			if(StringUtils.isBlank(ep)) {
				ep = "https://api.system.svc."+clusterId+".tess.io/apis/app.tess.io/v1alpha1/namespaces/"+namespace+"/healthmonitors";
			}else {
				ep = "https://"+ep+"/apis/app.tess.io/v1alpha1/namespaces/"+namespace+"/healthmonitors";
			}
			
			ClientResponse response = null;
			response = client.resource(ep).accept("application/json").type("application/json").header("X-EBAY-TF-AUTHORIZATION", "Bearer "+token).get(ClientResponse.class);
			//response = client.resource(ep).accept("application/json").type("application/json").header("Authorization", "Bearer "+token).get(ClientResponse.class);
			if ((response.getStatus() == 201 || response.getStatus() == 200)) {	
				String resp = response.getEntity(String.class);
				if(resp!=null) {
					JsonArray items = getJsonArray(parseJsonObject(resp), "items");
					return items == null ? null : items.toString();
				}
			}
		}catch(Exception e) {
			LOG.ERROR(e,"Encountered error in getHealthMonitors query "+e.getMessage());
		}
		return null;
	}
	
	
	public static String getApiEpByCluster(final Client client, final String token, final String clusterId){
		return executeWithTimeout(new Callable<String>() {
			@Override
			public String call() throws Exception {
				return getApiEpByClusterInternal(client, token, clusterId);
			}
		}, "getApiEpByCluster " + clusterId);
	}

	private static String getApiEpByClusterInternal(Client client, String token, String clusterId){		
		try {
			String url = PaasContext.getProperty("tess.global.endpoint", "https://tessmasterglobal.vip.ebay.com/")+"apis/k8s.tess.io/v1alpha1/namespaces/default/k8sclusters/"+clusterId;
			String ep = null;
			ClientResponse response = null;
			response = client.resource(url).accept("application/json").type("application/json").header("X-EBAY-TF-AUTHORIZATION", "Bearer "+token).get(ClientResponse.class);
			//response = client.resource(url).accept("application/json").type("application/json").header("Authorization", "Bearer "+token).get(ClientResponse.class);
			if ((response.getStatus() == 201 || response.getStatus() == 200)) {	
				String resp = response.getEntity(String.class);
				if(resp!=null) {
					JsonObject responseJson = parseJsonObject(resp);
					ep = getString(getJsonObject(getJsonObject(responseJson, "status"), "loadBalancer"), "dns");
					return ep;
				}
			}			
		}catch(Exception e) {
			LOG.ERROR(e,"Encountered error in getApiEpByCluster query "+e.getMessage());
		}
		return null;
	}
	
	public static JsonArray getPodsByClusterAndNamespace(final String clusterId, final String namespace){
		return executeWithTimeout(new Callable<JsonArray>() {
			@Override
			public JsonArray call() throws Exception {
				return getPodsByClusterAndNamespaceInternal(clusterId, namespace);
			}
		}, "getPodsByClusterAndNamespace " + clusterId + "/" + namespace);
	}

	private static JsonArray getPodsByClusterAndNamespaceInternal(String clusterId, String namespace){
		try {
			ClientConfig config = newClientConfig();
			Client client = Client.create(config);
			if (PaasContext.isDev()){
				client = new Client(new URLConnectionClientHandler(
				        new HttpURLConnectionFactory() {
				    Proxy p = new Proxy(Proxy.Type.HTTP,new InetSocketAddress("127.0.0.1", 8118));
				    @Override
				    public HttpURLConnection getHttpURLConnection(URL url)
				            throws IOException {
				        return (HttpURLConnection) url.openConnection(p);
				    }
				}), config);
			}
			String token = DefaultPerfromRequest.getTrustFabricToken();
			//String token = AuthManager.getInstance().getProdAuthToken();
			String ep = TessAccountService.getApiEpByClusterInternal(client, token, clusterId);						
			if(StringUtils.isBlank(ep)) {
				ep = "https://api.system.svc."+clusterId+".tess.io/api/v1/namespaces/" + namespace+ "/pods";
			}else {
				ep = "https://"+ep+"/api/v1/namespaces/" + namespace+ "/pods";
			}
			ClientResponse response = null;
			response = client.resource(ep).accept("application/json").type("application/json").header("X-EBAY-TF-AUTHORIZATION", "Bearer "+token).get(ClientResponse.class);
			//response = client.resource(ep).accept("application/json").type("application/json").header("Authorization", "Bearer "+token).get(ClientResponse.class);
			if ((response.getStatus() == 201 || response.getStatus() == 200)) {	
				String resp = response.getEntity(String.class);
				if(resp!=null) {
					return getJsonArray(parseJsonObject(resp), "items");
				}
			}
		}catch(Exception e) {
			LOG.ERROR(e,"Encountered error in getPodsByClusterAndNamespace query "+e.getMessage());
		}
		return null;
	}
	
	
	public static String[] getMembersByGroup(final String group){
		return executeWithTimeout(new Callable<String[]>() {
			@Override
			public String[] call() throws Exception {
				return getMembersByGroupInternal(group);
			}
		}, "getMembersByGroup " + group);
	}

	private static String[] getMembersByGroupInternal(String group){
		try {
			ClientConfig config = newClientConfig();
			Client client = Client.create(config);
			String url = PaasContext.getProperty("tess.account.service.endpoint.prod", "https://cr.ebay.tess.io/") + "apis/ebay/v1alpha1/groups/" + group;
			String token = DefaultPerfromRequest.getTrustFabricToken();
			//String token = AuthManager.getInstance().getProdAuthToken();
			ClientResponse response = null;
			response = client.resource(url).accept("application/json").type("application/json").header("X-EBAY-TF-AUTHORIZATION", "Bearer "+token).get(ClientResponse.class);
			//response = client.resource(url).accept("application/json").type("application/json").header("Authorization", "Bearer "+token).get(ClientResponse.class);
			if ((response.getStatus() == 201 || response.getStatus() == 200)) {	
				String resp = response.getEntity(String.class);
				if(resp!=null) {
					JsonObject responseJson = parseJsonObject(resp);
					return toStringArray(getJsonArray(getJsonObject(responseJson, "spec"), "users"));
				}
			}else if(response.getStatus() == 404) {
				url = PaasContext.getProperty("tess.account.service.endpoint.pp", "https://apiserver.fcp-pp.svc.11.tess.io/") + "apis/ebay/v1alpha1/groups/" + group;
				response = client.resource(url).accept("application/json").type("application/json").header("X-EBAY-TF-AUTHORIZATION", "Bearer "+token).get(ClientResponse.class);
				//response = client.resource(url).accept("application/json").type("application/json").header("Authorization", "Bearer "+token).get(ClientResponse.class);
				if ((response.getStatus() == 201 || response.getStatus() == 200)) {	
					String resp = response.getEntity(String.class);
					if(resp!=null) {
						JsonObject responseJson = parseJsonObject(resp);
						return toStringArray(getJsonArray(getJsonObject(responseJson, "spec"), "users"));
					}
				}
			}
		}catch(Exception e) {
			LOG.ERROR(e,"Encountered error in getMembersByGroup query "+e.getMessage());
		}
		return null;
	}
	
	
	
	
}
