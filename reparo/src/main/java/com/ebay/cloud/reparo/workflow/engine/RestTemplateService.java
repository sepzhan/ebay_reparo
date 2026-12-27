package com.ebay.cloud.reparo.workflow.engine;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import org.apache.commons.lang3.StringUtils;
import org.apache.http.HttpHost;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.net.InetSocketAddress;
import java.net.Proxy;

@Service
public class RestTemplateService {
	private RestTemplate restTemplate;

	public RestTemplateService() {

		if (PaasContext.isDev() && NetworkUtil.NETWORK_PROXY_ENABLED && StringUtils.isNotBlank(NetworkUtil.HTTP_PROXY_SERVER) && NetworkUtil.HTTP_PROXY_PORT != 0) {
			LOG.INFO(this, "The http proxy is enabled");
			SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
			Proxy proxy = new Proxy(Proxy.Type.HTTP, new InetSocketAddress(NetworkUtil.HTTP_PROXY_SERVER, NetworkUtil.HTTP_PROXY_PORT));
			requestFactory.setProxy(proxy);
			restTemplate = new RestTemplate(requestFactory);
		} else {
			restTemplate = new RestTemplate();
		}
	}
	
	public RestTemplateService(boolean isSDDZ) {
		if (isSDDZ && !PaasContext.isDev()) {			
			LOG.INFO(this, "reverse proxy is enabled for sddz salt");
			SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
			String HTTP_PROXY_SERVER=PaasContext.getProperty("reverse.proxy.http.server","");
            int HTTP_PROXY_PORT=PaasContext.getIntProperty("reverse.proxy.http.port",80);
            if(StringUtils.isNotBlank(HTTP_PROXY_SERVER)) {
            	LOG.INFO(this, "reverse proxy is " + HTTP_PROXY_SERVER+":"+HTTP_PROXY_PORT);
            	Proxy proxy = new Proxy(Proxy.Type.HTTP, new InetSocketAddress(HTTP_PROXY_SERVER, HTTP_PROXY_PORT));
            	requestFactory.setProxy(proxy);
            }						
			restTemplate = new RestTemplate(requestFactory);
		} else {
			restTemplate = new RestTemplate();
		}
	}

	public <T> ResponseEntity<T> exchange(String url, HttpMethod method, HttpEntity<?> requestEntity,
			Class<T> responseType, Object... uriVariables) throws RestClientException {
		return restTemplate.exchange(url, method, requestEntity, responseType, uriVariables);
	}
}
