package com.ebay.cloud.reparo.ironic;

import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.Map;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSession;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import javax.ws.rs.core.MediaType;

import org.apache.commons.lang3.StringUtils;
import org.codehaus.jackson.jaxrs.JacksonJaxbJsonProvider;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.StringEncrypter;
import com.sun.jersey.api.client.Client;
import com.sun.jersey.api.client.ClientResponse;
import com.sun.jersey.api.client.WebResource;
import com.sun.jersey.api.client.config.ClientConfig;
import com.sun.jersey.api.client.config.DefaultClientConfig;
import com.sun.jersey.api.client.filter.LoggingFilter;

public class NsxClient {

	// Create a trust manager that does not validate certificate chains
	private static TrustManager[] trustAllCerts = new TrustManager[]{new X509TrustManager() {
	    public X509Certificate[] getAcceptedIssuers() {
	    	return null;
	    }
	    public void checkClientTrusted(X509Certificate[] certs, String authType){}
	    public void checkServerTrusted(X509Certificate[] certs, String authType){}
	}};
	private static HostnameVerifier openVerifier = new HostnameVerifier() {
		@Override
		public boolean verify(String hostname, SSLSession session) {
			return true;
		}
    	
    };

	private static final String ENDPOINT_PATTERN = "https://%s";
	private static final String LOGIN_PATTERN = "username=%s&password=%s";
	private static final String ZONE_CREATION_PATTERN = "{\"display_name\":\"%s\"}";
	private WebResource nsxResource;
	private String endpoint;
	private String cookie;

	public static NsxClient newInstance(String region) {
		String url = PaasContext.getProperty("nsx." + region);
		if(StringUtils.isBlank(url)) {
			url = PaasContext.getProperty("nsx.*");
		}
		if(StringUtils.isBlank(url)) {
			throw new IllegalArgumentException("NSX url not found for " + region);
		}
		String user = StringUtils.substringBefore(url, ":").trim();
		String password = StringUtils.substringBetween(url, ":", "@").trim();
        if (password.startsWith("b1-")) {
            try {
            	password = StringEncrypter.strDecrypt(password);
            } catch (Exception se) {
            	throw new IllegalArgumentException("Unable to decrypt password: " + password);
            }
        }
		String vip = StringUtils.substringAfter(url, "@");
		vip = StringUtils.replace(vip, "{region}", region.toLowerCase());
		try {
			NsxClient client = new NsxClient(vip);
			client.login(user, password);
			return client;
		} catch (GeneralSecurityException e) {
			throw new RuntimeException(e);
		}
	}

	private NsxClient(String nsx) throws GeneralSecurityException {
		endpoint = String.format(ENDPOINT_PATTERN, nsx);
		// Install the all-trusting trust manager
	    SSLContext sc = SSLContext.getInstance("TLSv1.2");
	    sc.init(null, trustAllCerts, new SecureRandom());
	    HttpsURLConnection.setDefaultSSLSocketFactory(sc.getSocketFactory());
	    HttpsURLConnection.setDefaultHostnameVerifier(openVerifier);
	}

	/**
	 * 
	 * @return
	 */
	public WebResource getNsxResource() {
		if(nsxResource != null) {
			return nsxResource;
		}
		ClientConfig config = new DefaultClientConfig();
		config.getClasses().add(JacksonJaxbJsonProvider.class);
		Client client = Client.create(config);
		client.addFilter(new LoggingFilter());
		nsxResource = client.resource(endpoint).path("ws.v1");
		return nsxResource;
	}

	/**
	 * 
	 * @param user
	 * @param password
	 */
	public void login(String user, String password) {
		String payload = String.format(LOGIN_PATTERN, user, password);
		ClientResponse resp = getNsxResource().path("login")
				.type(MediaType.APPLICATION_FORM_URLENCODED_TYPE)
				.post(ClientResponse.class, payload);
		if(resp.getStatus() != 200) {
			throw new RuntimeException(String.format("Failed login nsx server %s", this.endpoint));
		}
		List<String> cookies = resp.getHeaders().get("Set-Cookie");
		if(cookies != null && cookies.size() > 0) {
			this.cookie = cookies.get(0);
		}
	}

	/**
	 * 
	 * @param displayName
	 * @return
	 */
	@SuppressWarnings({ "rawtypes", "unchecked" })
	public String getTransportZone(String vpc, String subnet) {
		String displayName = IronMan.toNetworkName(vpc, subnet);
		Map result = getNsxResource().path("transport-zone")
				.queryParam("fields", "*")
				.queryParam("display_name", displayName)
				.header("Cookie", this.cookie)
				.type(MediaType.APPLICATION_JSON_TYPE)
				.get(Map.class);
		List<Map> zones = (List<Map>)result.get("results");
		if(zones == null || zones.size() == 0) {
			return null;
		} else if(zones.size() > 1) {
			throw new RuntimeException(String.format("Multipe transport zones found: %s", displayName));
		} else {
			Map zone = zones.get(0);
			return (String)zone.get("uuid");
		}
	}

	/**
	 * 
	 * @param displayName
	 */
	@SuppressWarnings({ "rawtypes"})
	public String createTransportZone(String vpc, String subnet) {
		String displayName = IronMan.toNetworkName(vpc, subnet);
		String payload = String.format(ZONE_CREATION_PATTERN, displayName);
		Map result = getNsxResource().path("transport-zone")
				.header("Cookie", this.cookie)
				.type(MediaType.APPLICATION_JSON_TYPE)
				.post(Map.class, payload);
		return (String)result.get("uuid");
	}
}
