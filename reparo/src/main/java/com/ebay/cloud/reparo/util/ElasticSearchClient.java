package com.ebay.cloud.reparo.util;

import java.io.File;
import java.io.IOException;
import java.security.KeyManagementException;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.SSLSession;

import org.apache.commons.codec.binary.Base64;
import org.apache.commons.lang3.StringUtils;
import org.apache.http.Header;
import org.apache.http.HttpEntity;
import org.apache.http.HttpHost;
import org.apache.http.client.config.RequestConfig;
import org.apache.http.entity.ContentType;
import org.apache.http.impl.nio.client.HttpAsyncClientBuilder;
import org.apache.http.message.BasicHeader;
import org.apache.http.nio.entity.NStringEntity;
import org.apache.http.ssl.SSLContextBuilder;
import org.apache.http.ssl.TrustStrategy;
import org.apache.http.util.EntityUtils;
import org.elasticsearch.client.HttpAsyncResponseConsumerFactory;
import org.elasticsearch.client.Request;
import org.elasticsearch.client.RequestOptions;
import org.elasticsearch.client.Response;
import org.elasticsearch.client.ResponseException;
import org.elasticsearch.client.RestClient;
import org.elasticsearch.client.RestClientBuilder;
import org.elasticsearch.client.RestClientBuilder.HttpClientConfigCallback;

import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.platform.security.trustfabric.client.core.TrustFabricClient;
import com.ebay.platform.security.trustfabric.client.core.TrustFabricClientFactory;
import com.ebay.platform.security.trustfabric.client.core.impl.common.Constants;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

public class ElasticSearchClient {
	private HttpHost httpHost;
	private Header[] defaultHeaders = new Header[0];

	private RestClient restClient;
	private RequestOptions requestOptions;

	private boolean initialized = false;
	private Integer batchFetchSize;
	
	//private static String host = "esdcts-datarno.vip.ebay.com";
	private static String host = "esdcts-datarno.vip.ebay.com";
	private static Integer port = 443;
	private static String auth = new String(Base64.encodeBase64((PaasContext.getProperty("auth.keystone.username") + ":" + PaasContext.getProperty("auth.keystone.password")).getBytes()));
	
	public ElasticSearchClient(HttpHost httpHost, Integer batchFetchSize, Header[] defaultHeaders) {
		this.httpHost = httpHost;
		this.batchFetchSize = batchFetchSize;
		this.defaultHeaders = defaultHeaders;

		try {
			initialize();
		} catch (Exception e) {
			LOG.ERROR(e, "Initalize Elastic RestClient failure.");
		}
	}
	
	//private static ElasticSearchClient s_service = null;
    public static ElasticSearchClient getService(){
    	//Integer count = null;
    	//try {
    	//	count = (Integer)CacheManager.getInstance().get("ElasticSearchClient.instance");
    	//}catch(Exception ignore) {}
    	
        //if (s_service == null || count==null) {
            LOG.INFO(ElasticSearchClient.class, "Initialized ElasticSearchClient");
            Header[] defaultHeaders = new Header[1];
    		defaultHeaders[0] = new BasicHeader("Authorization", String.format("Basic %s", auth));
    		
    		try {    			
    			TrustFabricClient tfClient = TrustFabricClientFactory.getInstance();
				if (tfClient.isTokenAvailable()) {
					String token = tfClient.getTokenWithBearerPrefix("pronto");
					defaultHeaders[0] = new BasicHeader(Constants.TF_AUTHORIZATION_HEADER, token);
					//LOG.INFO(ElasticSearchClient.class, "pronto tf token is "+token);
				} else {
					LOG.INFO(ElasticSearchClient.class, "TrustFabric token is unavailable");
				}
			} catch (Exception e) {
				LOG.ERROR(e, "get pronto ef token error>>>"+e.getMessage());
			}
    		
    		
    		ElasticSearchClient s_service = new ElasticSearchClient((port == 443 ? new HttpHost(host, port, "https") : new HttpHost(host, port)),
    				5000, defaultHeaders);
    		//CacheManager.getInstance().set("ElasticSearchClient.instance", 1, 60);
        //}
        return s_service;
    }

	public boolean initialize() throws Exception {
		if (!initialized) {
			try {
				RequestOptions.Builder builder = RequestOptions.DEFAULT.toBuilder();
				builder.setHttpAsyncResponseConsumerFactory(
						new HttpAsyncResponseConsumerFactory.HeapBufferedResponseConsumerFactory(
								5 * 100 * 1024 * 1024));
				requestOptions = builder.build();
				restClient = RestClient.builder(httpHost)
						.setHttpClientConfigCallback(new HttpClientConfigCallback() {
                            @Override
                            public HttpAsyncClientBuilder customizeHttpClient(HttpAsyncClientBuilder httpClientBuilder) {
                            	if (httpHost.getPort() == 443) {
            						try {
            							httpClientBuilder.setSSLContext(
            									new SSLContextBuilder().loadTrustMaterial(new TrustStrategy(){
            							            @Override
            							            public boolean isTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            							                return true;
            							            }
            							        }).build());
            						} catch (NoSuchAlgorithmException | KeyManagementException | KeyStoreException e) {
            							LOG.ERROR(e, "Failed to initialize ssl context");
            						}

            						httpClientBuilder.setSSLHostnameVerifier(new HostnameVerifier() {
            							@Override
            							public boolean verify(String hostname, SSLSession session) {
            								return true;
            							}
            						});
            						
            						if(PaasContext.isDev()) {
            							httpClientBuilder.setProxy(
            					                new HttpHost("127.0.0.1", 8118, "http"));  
            						}
            					}
                                return httpClientBuilder;
                            }
                        })
						.setRequestConfigCallback(new RestClientBuilder.RequestConfigCallback() {
							@Override
							public RequestConfig.Builder customizeRequestConfig(RequestConfig.Builder requestConfigBuilder) {
								return requestConfigBuilder
										.setConnectTimeout(5 * RestClientBuilder.DEFAULT_CONNECT_TIMEOUT_MILLIS)
										.setSocketTimeout(4 * RestClientBuilder.DEFAULT_SOCKET_TIMEOUT_MILLIS);
							}
						}).setDefaultHeaders(defaultHeaders).build();
				
				
				
//				restClient = RestClient.builder(httpHost).setHttpClientConfigCallback(httpClientBuilder -> {
//					if (httpHost.getPort() == 443) {
//						try {
//							httpClientBuilder.setSSLContext(
//									new SSLContextBuilder().loadTrustMaterial((chain, authType) -> true).build());
//						} catch (NoSuchAlgorithmException | KeyManagementException | KeyStoreException e) {
//							LOG.ERROR(e, "Failed to initialize ssl context");
//						}
//
//						httpClientBuilder.setSSLHostnameVerifier(new HostnameVerifier() {
//							@Override
//							public boolean verify(String hostname, SSLSession session) {
//								return true;
//							}
//						});
//					}
//					return httpClientBuilder;
//				}).setRequestConfigCallback(new RestClientBuilder.RequestConfigCallback() {
//					@Override
//					public RequestConfig.Builder customizeRequestConfig(RequestConfig.Builder requestConfigBuilder) {
//						return requestConfigBuilder
//								.setConnectTimeout(5 * RestClientBuilder.DEFAULT_CONNECT_TIMEOUT_MILLIS)
//								.setSocketTimeout(4 * RestClientBuilder.DEFAULT_SOCKET_TIMEOUT_MILLIS);
//					}
//				}).setDefaultHeaders(defaultHeaders).build();
			} catch (Exception e) {
				throw e;
			}
		}
		return initialized;
	}

	private RestClient getRestClient() {
		return restClient;
	}
	

	public String status() throws IOException {
		Response response = performRequest("GET", "/", Collections.singletonMap("pretty", "true"), null);
		return EntityUtils.toString(response.getEntity());
	}

	public String bulkIndex(final String index, final String type, List<String> contents) throws IOException {
		//LOG.INFO(ElasticSearchClient.class, "in bulkIndex");
		String target = toBatchJSon(index, type, contents);
		// logger.info("Indexing: " + target);
		//LOG.INFO(ElasticSearchClient.class, "in bulkIndex target");
		Map<String, String> params = Collections.emptyMap();
		HttpEntity entity = new NStringEntity(target, ContentType.APPLICATION_JSON);
		Response response = null;
		try {
			//LOG.INFO(ElasticSearchClient.class, "in bulkIndex request");
			response = performRequest("POST", String.format("/_bulk"), params, entity);
			LOG.INFO(ElasticSearchClient.class, "got ElasticSearchClient response>>>"+response.getStatusLine());
		} catch (ResponseException e) {
			LOG.ERROR(e, String.format("Failed to perform bulk operation for index %s: %s", index, e.getMessage()));
			throw e;
		}
		String res = EntityUtils.toString(response.getEntity());
		//LOG.INFO(ElasticSearchClient.class, "in bulkIndex response>>>"+ res);
		return res;
	}
	
	public String delete(final String index) throws IOException {
		Response response = null;
		try {
			response = performRequest("DELETE", String.format("/%s", index),
					Collections.singletonMap("pretty", "true"), null);
		} catch (ResponseException e) {
			LOG.ERROR(e, String.format("Failed to perform delete operation for index %s", index));
			throw e;
		}
		return EntityUtils.toString(response.getEntity());
	}

	private String toBatchJSon(final String index, final String type, List<String> contents) {
		StringBuffer stringBuffer = new StringBuffer();
		for (String content : contents) {
			ObjectNode item = JacksonUtils.readValue(content, ObjectNode.class);
			String id = null;
			if(item.has("_id")) {
				id = item.get("_id").asText();
				item.remove("_id");
			}
			String str = "{ \"index\" : { \"_index\" : \"" + index + "\"} }";
			if(StringUtils.isNotBlank(id)) {
				str = "{ \"index\" : { \"_index\" : \"" + index + "\", \"_id\" : \"" + id + "\"} }";
			}
			stringBuffer.append(str).append("\n");
			stringBuffer.append(item).append("\n");
		}
		return stringBuffer.toString();
	}

	public String get(final String index, final String type, String id) throws IOException {
		Response response = null;
		try {
			response = performRequest("GET", String.format("/%s/%s/%s", index, type, id),
					Collections.singletonMap("pretty", "true"), null);
		} catch (ResponseException e) {
			LOG.ERROR(e, String.format("Failed to perform get operation for index %s", index));
			throw e;
		}
		return EntityUtils.toString(response.getEntity());
	}

	public String get(final String index, final String type, List<String> ids) throws IOException {
		Response response = null;
		try {
			Map<String, String> params = Collections.emptyMap();
			String jsonIds = String.format("{\"ids\" : %s}", JacksonUtils.toJson(ids));
			HttpEntity entity = new NStringEntity(jsonIds, ContentType.APPLICATION_JSON);
			response = performRequest("GET", String.format("/%s/%s/_mget", index, type), params, entity);

		} catch (ResponseException e) {
			LOG.ERROR(e, String.format("Failed to perform mget operation for index %s", index));
			throw e;
		}
		return EntityUtils.toString(response.getEntity());
	}

	public String search(final String index, final String type, String q, Integer size) throws IOException {
		Response response = null;
		try {
			Map<String, String> params = Collections.emptyMap();
			response = performRequest("GET", String.format("/%s/%s/_search?q=%s&size=%s", index, type, q, size), params,
					null);

		} catch (ResponseException e) {
			LOG.ERROR(e, String.format("Failed to perform search operation for index %s with query: %s", index, q));
			throw e;
		}
		return EntityUtils.toString(response.getEntity());
	}

	public String search(final String index, String request) throws IOException {
		Response response = null;
		try {
			Map<String, String> params = Collections.emptyMap();
			HttpEntity entity = new NStringEntity(request, ContentType.APPLICATION_JSON);
			response = performRequest("POST", String.format("/%s/_search", index), params, entity);
		} catch (ResponseException e) {
			LOG.ERROR(e, String.format("Failed to perform search operation for index %s with body: %s", index, request));
			throw e;
		}
		return EntityUtils.toString(response.getEntity());
	}

	public ObjectNode searchAll(final String index, final String type) throws IOException {
		return searchAll(index, type, null);
	}

	public ObjectNode searchAll(final String index, final String type, SearchAfterHandler searchBatchResultHandler)
			throws IOException {
		ObjectNode result = new ObjectNode(JsonNodeFactory.instance);
		ArrayNode results = new ArrayNode(JsonNodeFactory.instance);
		result.set("results", results);

		String sort = null;
		while (true) {
			Response response = searchAfter(index, type, batchFetchSize, sort);
			if (response == null) {
				break;
			}
			String resp = EntityUtils.toString(response.getEntity());
			ObjectNode respJson = JacksonUtils.readValue(resp, ObjectNode.class);
			if (respJson == null || !respJson.has("hits")) {
				break;
			}
			ObjectNode hits = (ObjectNode) respJson.get("hits");
			ArrayNode hitsPaylod = (ArrayNode) hits.get("hits");
			if (hitsPaylod == null || hitsPaylod.size() == 0) {
				break;
			}
			ArrayNode data = new ArrayNode(JsonNodeFactory.instance);
			for (JsonNode hit : hitsPaylod) {
				data.add(hit.get("_source"));
			}
			ObjectNode lastHits = (ObjectNode) hitsPaylod.get(hitsPaylod.size() - 1);
			sort = ((ArrayNode) lastHits.get("sort")).get(0).asText();

			if (searchBatchResultHandler != null) {
				JsonNode res = searchBatchResultHandler.handle(data);
				if (res.isArray()) {
					results.addAll((ArrayNode) res);
				} else {
					results.add(res);
				}
			} else {
				results.addAll(data);
			}

			LOG.INFO(this, String.format("Searching all for index %s, type %s, search after slot %s", index, type, sort));
		}
		result.put("size", results.size());
		LOG.INFO(this, String.format("Searched all for index %s, type %s output with size %d", index, type, results.size()));
		return result;
	}

	public Response searchAfter(final String index, final String type, final Integer batchSize,
			final String after/* default value: null */) throws IOException {
		// ObjectNode search = new ObjectNode(JsonNodeFactory.instance);
		Map<String, String> params = Collections.emptyMap();
		String search = String.format(
				"{\"size\":%s,\"sort\":[{\"sys_created_on\":{\"order\":\"desc\"}}],\"search_after\":[\"%s\"]}", batchSize,
				after);
		if (StringUtils.isBlank(after)) {
			search = String.format("{\"size\":%s,\"sort\":[{\"sys_created_on\":{\"order\":\"desc\"}}]}", batchSize);
		}
		HttpEntity entity = new NStringEntity(search, ContentType.APPLICATION_JSON);
		Response response = null;
		try {
//            Request request = new Request("POST", String.format("/%s/_search", index));
//            request.addParameters(params);
//            request.setEntity(entity);
//            request.setOptions(requestOptions);
//            response = getRestClient().performRequest(request);
			response = performRequest("POST", String.format("/%s/_search", index), params, entity);
		} catch (ResponseException e) {
			/*
			 * 2020-04-28 00:15:50.578 ERROR 6 --- [nio-8080-exec-9]
			 * c.e.c.m.h.s.ElasticsearchRestClient : Failed to perform searchAfter operation
			 * for index carmel_error_log-2020.04.28
			 * org.elasticsearch.client.ResponseException: method [POST], host
			 * [http://carmeles-dataslc.vip.ebay.com:80], URI
			 * [/carmel_error_log-2020.04.28/doc/_search], status line [HTTP/1.1 404 Not
			 * Found] Warnings: [[types removal] Specifying types in search requests is
			 * deprecated.] {"error":{"root_cause":[{"type":"index_not_found_exception",
			 * "reason":"no such index [carmel_error_log-2020.04.28]","resource.type":
			 * "index_or_alias","resource.id":"carmel_error_log-2020.04.28","index_uuid":
			 * "_na_","index":"carmel_error_log-2020.04.28"}],"type":
			 * "index_not_found_exception",
			 * "reason":"no such index [carmel_error_log-2020.04.28]","resource.type":
			 * "index_or_alias","resource.id":"carmel_error_log-2020.04.28","index_uuid":
			 * "_na_","index":"carmel_error_log-2020.04.28"},"status":404}
			 */
			if (e.getResponse() != null && e.getResponse().getStatusLine().getStatusCode() == 404) {
				LOG.ERROR(e, String.format("Failed to perform searchAfter operation for index %s not found: %s", index,
						e.getMessage()));
			} else {
				LOG.ERROR(e, String.format("Failed to perform searchAfter operation for index %s", index));
				throw e;
			}
		}
		return response;
	}

	private Response performRequest(String method, String url, Map<String, String> params, HttpEntity entity)
			throws IOException {
		// logger.info("Elasticsearch request triggered with method: {}, url: {}",
		// method, url);
		Request request = new Request(method, url);
		if (params != null && !params.isEmpty()) {
			request.addParameters(params);
		}
		if (entity != null) {
			request.setEntity(entity);
		}
		request.setOptions(requestOptions);
		return getRestClient().performRequest(request);
	}

	public static interface SearchAfterHandler {
		JsonNode handle(ArrayNode batchResult);
	}
}