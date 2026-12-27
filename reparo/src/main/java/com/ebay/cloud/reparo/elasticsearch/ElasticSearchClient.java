package com.ebay.cloud.reparo.elasticsearch;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Map;

import net.sf.json.JSONObject;

import org.apache.commons.httpclient.DefaultHttpMethodRetryHandler;
import org.apache.commons.httpclient.HttpClient;
import org.apache.commons.httpclient.HttpStatus;
import org.apache.commons.httpclient.methods.GetMethod;
import org.apache.commons.httpclient.methods.PostMethod;
import org.apache.commons.httpclient.methods.PutMethod;
import org.apache.commons.httpclient.params.HttpMethodParams;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.StringEntity;
import org.tuckey.web.filters.urlrewrite.utils.StringUtils;

import com.ebay.cloud.reparo.util.LOG;

public class ElasticSearchClient {

	public String uri;

	public ElasticSearchClient(String uri) {
		this.uri = uri;
	}

	@SuppressWarnings("deprecation")
	public String createIndex(String indexName, String typeName, Map<String, String> mapping) throws Exception {
		JSONObject mappings = new JSONObject();
		JSONObject type = new JSONObject();
		type.put("properties", mapping);
		mappings.put(typeName, type);
		String resStr = null;
		HttpClient htpClient = new HttpClient();
		String link = uri + ((uri.endsWith("/") || uri.endsWith("\\")) ? "" : "/") + indexName;
		PutMethod putMethod = new PutMethod(link);
		putMethod.addRequestHeader("Content-Type", "application/json");
		putMethod.getParams().setParameter(HttpMethodParams.HTTP_CONTENT_CHARSET, "utf-8");
		putMethod.setRequestBody(mappings.toString());
		try {
			int statusCode = htpClient.executeMethod(putMethod);
			// log.info(statusCode);
			if (statusCode != HttpStatus.SC_OK) {
				return null;
			}
			byte[] responseBody = putMethod.getResponseBody();
			resStr = new String(responseBody, "utf-8");
		} finally {
			putMethod.releaseConnection();
		}
		return resStr;
	}
	
	public String createIndex(String indexName, Map<String, String> mapping) throws Exception {
        JSONObject mappings = new JSONObject();
        JSONObject type = new JSONObject();
        JSONObject properties = new JSONObject();
        properties.put("properties", mapping);
        type.put(indexName, properties);
        mappings.put("mappings", type);
        String resStr = null;
        HttpClient htpClient = new HttpClient();
        String link = uri + ((uri.endsWith("/") || uri.endsWith("\\")) ? "" : "/") + indexName;
        PutMethod putMethod = new PutMethod(link);
        putMethod.addRequestHeader("Content-Type", "application/json");
        putMethod.getParams().setParameter(HttpMethodParams.HTTP_CONTENT_CHARSET, "utf-8");
        putMethod.setRequestBody(mappings.toString());
        try {
            int statusCode = htpClient.executeMethod(putMethod);
            // log.info(statusCode);
            if (statusCode != HttpStatus.SC_OK) {
                return null;
            }
            byte[] responseBody = putMethod.getResponseBody();
            resStr = new String(responseBody, "utf-8");
        } finally {
            putMethod.releaseConnection();
        }
        return resStr;
    }

	public int deleteIndex(String indexName) throws Exception {
		if (StringUtils.isBlank(indexName))
			throw new Exception("Input parameters missing.");
		String link = uri + ((uri.endsWith("/") || uri.endsWith("\\")) ? "" : "/") + indexName;
		URL url = new URL(link);
		HttpURLConnection httpURLConnection = null;
		try {
			httpURLConnection = (HttpURLConnection) url.openConnection();
			httpURLConnection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
			httpURLConnection.setRequestMethod("DELETE");
			int returnCode = httpURLConnection.getResponseCode();
			return returnCode;
		} finally {
			if (httpURLConnection != null) {
				httpURLConnection.disconnect();
			}
		}
	}

	public String getIndex(String indexName, String typeName) throws Exception {
		String resStr = null;
		HttpClient htpClient = new HttpClient();
		String link = uri + ((uri.endsWith("/") || uri.endsWith("\\")) ? "" : "/") + indexName;
		GetMethod getMethod = new GetMethod(link);
		getMethod.getParams().setParameter(HttpMethodParams.RETRY_HANDLER, new DefaultHttpMethodRetryHandler());
		try {
			int statusCode = htpClient.executeMethod(getMethod);
			if (statusCode != HttpStatus.SC_OK)
				return resStr;
			byte[] responseBody = getMethod.getResponseBody();
			resStr = new String(responseBody, "utf-8");
		} finally {
			getMethod.releaseConnection(); // release connection
		}
		return resStr;
	}

	@SuppressWarnings("deprecation")
	public String addDocument(String indexName, String typeName, JSONObject data) throws Exception {
		if (StringUtils.isBlank(indexName) || StringUtils.isBlank(typeName) || data==null) 
						throw new Exception("Input parameters missing.");
		if (StringUtils.isBlank(uri))
			throw new Exception("uri missing.");
		String link = uri + indexName + "/" + typeName+"/"+data.getString("docId");
		JSONObject mappings = new JSONObject();
		JSONObject type = new JSONObject();
		type.put("properties", data);
		mappings.put(typeName, type);
		String resStr = null;
		HttpClient htpClient = new HttpClient();
		PutMethod putMethod = new PutMethod(link);
		putMethod.addRequestHeader("Content-Type", "application/json");
		putMethod.getParams().setParameter(HttpMethodParams.HTTP_CONTENT_CHARSET, "utf-8");
		putMethod.setRequestBody(data.toString());
		try {
			htpClient.executeMethod(putMethod);
			byte[] responseBody = putMethod.getResponseBody();
			resStr = new String(responseBody, "utf-8");
		} finally {
			putMethod.releaseConnection();
		}
		return resStr;
	}
	
	public String addDocument(String indexName, String typeName, String docId,String content) throws Exception {
		if (StringUtils.isBlank(indexName) || StringUtils.isBlank(typeName) || docId==null) 
						throw new Exception("Input parameters missing.");
		if (StringUtils.isBlank(uri))
			throw new Exception("uri missing.");
		try {
			String existIndex = getIndex(indexName, typeName);
			if(StringUtils.isBlank(existIndex)){
				throw new Exception("index not found:"+indexName);
			}
		} catch (Exception e) {
			LOG.ERROR(this,e.getMessage());
			return null;
		}
		
		String link = uri + indexName + "/" + typeName+"/"+docId;
		String resStr = null;
		JSONObject json = new JSONObject();
		json.put("content", content);
		HttpClient htpClient = new HttpClient();
		PutMethod putMethod = new PutMethod(link);
		putMethod.addRequestHeader("Content-Type", "application/json");
		putMethod.getParams().setParameter(HttpMethodParams.HTTP_CONTENT_CHARSET, "utf-8");
		putMethod.setRequestBody(json.toString());
		try {
			htpClient.executeMethod(putMethod);
			byte[] responseBody = putMethod.getResponseBody();
			resStr = new String(responseBody, "utf-8");
		} finally {
			putMethod.releaseConnection();
		}
		return resStr;
	}
	
    public String addEntry(String indexName, String typeName, JSONObject data) throws Exception {
        if (StringUtils.isBlank(indexName) || StringUtils.isBlank(typeName) || data == null || StringUtils.isBlank(uri))
            throw new Exception("Input parameters missing.");
        if (StringUtils.isBlank(uri))
            throw new Exception("uri missing.");
        String link = uri + (uri.endsWith("/") ? "":"/") + indexName + "/" + typeName;
        String resStr = null;
        HttpClient htpClient = new HttpClient();
        PostMethod postMethod = new PostMethod(link);
        postMethod.addRequestHeader("Content-Type", "application/json");
        postMethod.getParams().setParameter(HttpMethodParams.HTTP_CONTENT_CHARSET, "utf-8");
        postMethod.setRequestBody(data.toString());
        try {
            htpClient.executeMethod(postMethod);
            byte[] responseBody = postMethod.getResponseBody();
            resStr = new String(responseBody, "utf-8");
        } finally {
            postMethod.releaseConnection();
        }
        return resStr;
    }
}
