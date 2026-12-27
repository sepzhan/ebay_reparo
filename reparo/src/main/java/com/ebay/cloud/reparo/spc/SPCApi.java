package com.ebay.cloud.reparo.spc;

import java.io.FileInputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URL;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.KeyManager;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocketFactory;

import org.apache.commons.httpclient.HttpException;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang.StringUtils;
import org.jsoup.helper.StringUtil;

import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.data.MongoReparoSPCStatusDao;
import com.ebay.cloud.reparo.timer.RollingCounter;
import com.ebay.cloud.reparo.timer.SpcRollingCounterRotorListener;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;


public class SPCApi {
	private static final Integer CAPACITY = 60; // 60 minutes rotate bu minute;
	public static final Boolean NETWORK_PROXY_ENABLED = PaasContext.getBooleanProperty("network.proxy.enable",false);
    public static final String HTTP_PROXY_SERVER=PaasContext.getProperty("network.proxy.http.server","");
    public static final int HTTP_PROXY_PORT=PaasContext.getIntProperty("network.proxy.http.port",0);
	
	public static class MonitorFilter{
		private String endpoint;
		private String item;
		private String counterName;
		private StringBuffer errorSample = new StringBuffer();
	
		public MonitorFilter(String spc, String  item){
			this.item = item;
			this.endpoint = spc;
			String splits [] = endpoint.split("\\.");
			if(splits.length == 6){
        		if(StringUtils.containsIgnoreCase(endpoint, "qa")){
        			counterName = splits[2]+"_qa";
        		}else if(StringUtils.containsIgnoreCase(endpoint, "eaz")){
        			counterName = splits[3]+"_eaz";
        		}else{
        			counterName = splits[2];
        		}
        	}else{
        		if(StringUtils.containsIgnoreCase(endpoint, "rnoaz")){
        			counterName = splits[0].replaceAll("spc", "");
        		} else if(StringUtils.containsIgnoreCase(endpoint, "lvsaz")) {
        		    counterName = splits[0].replaceAll("spc", "");
        		} else{
        			counterName = splits[2];
        		}
        		
        	}
			counterName = (counterName+"-"+item).toUpperCase();
			String desc = "failed "+item+" request count of ["+endpoint+"]";
			RollingCounter counter = RollingCounter.getCounter(counterName, desc, CAPACITY);
			counter.addListener(new SpcRollingCounterRotorListener(counter,this));
		}
		
		public String getItem(){
			return item;
		}
		
		public String getCounterName(){
			return this.counterName;
		}
		
		public RollingCounter getCounter(){
			try {
				return RollingCounter.getCounter(counterName);
			} catch (Exception e) {
				return RollingCounter.getCounter(counterName, "failed "+item+" request count of ["+endpoint+"]", false);
			}
		}
		
		public String getSample(){
			return errorSample.toString();
		}
		
		public void setSample(String content){
			if(StringUtils.isNotBlank(content)){
				if(StringUtils.isNotBlank(errorSample.toString())){
					errorSample.append(content).append("\n");
				}
			}
		}
		
		public void clearSample(){
			errorSample = new StringBuffer();
		}
	}
	
	public static final class SPCCounter{
		public static final Map<String, List<MonitorFilter>> MONITOR_MAP = new HashMap<>();
		
		public static void initCounters(){
			List<String> spcs = PaasContext.getListByComma("spc.monitor.endpoints");
			for(String spc : spcs){
				if(MONITOR_MAP.containsKey(spc)){
					continue;
				}else{
					List<MonitorFilter> monitorFilters = new ArrayList<>();
					monitorFilters.add(new MonitorFilter(spc,"dhcp"));
					monitorFilters.add(new MonitorFilter(spc,"bmc"));
					MONITOR_MAP.put(spc, monitorFilters);
				}
			}
			
		}
		
		public static MonitorFilter getCounter(String key,String item){
			MonitorFilter detail = null;
			if(MONITOR_MAP.containsKey(key)){
				Iterator<?> iterator = MONITOR_MAP.get(key).iterator();
				while(iterator.hasNext()){
					MonitorFilter tmpDetail = (MonitorFilter)iterator.next();
					if(StringUtils.equalsIgnoreCase(tmpDetail.getItem(), item)){
						detail = tmpDetail;
						break;
					}
				}
				if(null == detail){
					detail = new MonitorFilter(key,item);
					MONITOR_MAP.get(key).add(detail);
				}
			}else{
				detail = new MonitorFilter(key,item);
				List<MonitorFilter> monitorFilters = new ArrayList<>();
				monitorFilters.add(detail);
				MONITOR_MAP.put(key, monitorFilters);
			}
			return detail;
		}
		
		public static List<String> getSpcCounterNames(){
			List<String> counterNames = new ArrayList<>();
			for(Object key : MONITOR_MAP.keySet()){
				Iterator<?> iterator = MONITOR_MAP.get(key).iterator();
				while(iterator.hasNext()){
					MonitorFilter tmpDetail = (MonitorFilter)iterator.next();
					counterNames.add(tmpDetail.getCounterName());
				}
			}
			return counterNames;
		}
	}
	
	public static  class CACertifier implements HostnameVerifier {
		
		private String caPemPath = null;
		
		public CACertifier (String caPemPath) {
			this.caPemPath = caPemPath;
		}
		
		@Override
		public boolean verify(String hostname, SSLSession session) {
			try {
				Certificate[] certificates = session.getPeerCertificates();
				if (certificates==null || certificates.length==0) {
					LOG.DEBUG(SPCApi.class, "No Server Ceritificate");
					return true;
				}
				InputStream inStream = new FileInputStream(caPemPath);
				CertificateFactory cf = CertificateFactory.getInstance("X.509");
				Certificate cert = (Certificate) cf.generateCertificate(inStream);
				for (Certificate certificate : certificates) {
					if (certificate.equals(cert)) {
						LOG.DEBUG(this, "Certificates match.");
						return true;
					}
				}
			} catch (Exception e) {
				LOG.DEBUG(SPCApi.class, e, "Certificates check failed.");
			}
			LOG.DEBUG(this, "Certificates miss match.");
			return false;
		}
	}
	
	public static String post(
			String url, 
			String body, 
			Map<String, String> header, 
			String cacertPemPath,
			String privateKeyPemPath, 
			String clientCertPath,
			boolean acceptAllVerifier) throws HttpException {
		return SPCApi.exeHttpReq("post", url, body, header, cacertPemPath, privateKeyPemPath, clientCertPath, acceptAllVerifier);
	}
	
	public static String put(
			String url, 
			String body, 
			Map<String, String> header, 
			String cacertPemPath,
			String privateKeyPemPath, 
			String clientCertPath,
			boolean acceptAllVerifier) throws HttpException {
		return SPCApi.exeHttpReq("put", url, body, header, cacertPemPath, privateKeyPemPath, clientCertPath, acceptAllVerifier);
	}
	
	public static String get(
			String url, 
			Map<String, String> header, 
			String cacertPemPath,
			String privateKeyPemPath, 
			String clientCertPath,
			boolean acceptAllVerifier) throws HttpException {
		return SPCApi.exeHttpReq("get", url, null, header, cacertPemPath, privateKeyPemPath, clientCertPath, acceptAllVerifier);
	}
	
	public static String delete(
			String url, 
			String body,
			Map<String, String> header, 
			String cacertPemPath,
			String privateKeyPemPath, 
			String clientCertPath,
			boolean acceptAllVerifier) throws HttpException {
		return SPCApi.exeHttpReq("delete", url, body, header, cacertPemPath, privateKeyPemPath, clientCertPath, acceptAllVerifier);
	}
	
	private static String exeHttpReq(
			String httpMethod, 
			String url, 
			String body, 
			Map<String, String> header, 
			String cacertPemPath,
			String privateKeyPemPath, 
			String clientCertPath,
			boolean acceptAllVerifier) throws HttpException {
		LOG.DEBUG(SPCApi.class, "SPC api client start to execute the request.");
		if (url==null || url.isEmpty() || httpMethod==null || httpMethod.isEmpty())
			throw new NullPointerException("Parameter Invalid.");
//		if(StringUtils.containsIgnoreCase(url,":8443")){
//			url = url.replaceAll("8443", "443");
//		}
		URL link = null;
		//MonitorFilter monitorFilter= monitorFilter(url);
		//String az = "";
		//if(null != monitorFilter){
		//	az = monitorFilter.counterName;
		//}
		int timeout = PaasContext.getIntProperty("spc.connection.timeout", 30) * 1000;
		int readtimeout = PaasContext.getIntProperty("spc.read.timeout", 30) * 1000;
		HttpURLConnection conn = null;
		try {
			LOG.DEBUG(SPCApi.class, "URL: " + url);
			link = new URL(url);
			
			if (url.startsWith("https:")) { // HTTPS
				if (PaasContext.isDev() && NETWORK_PROXY_ENABLED && StringUtils.isNotBlank(HTTP_PROXY_SERVER) && HTTP_PROXY_PORT != 0) {
					Proxy proxy = new Proxy(Proxy.Type.HTTP, new InetSocketAddress(HTTP_PROXY_SERVER, HTTP_PROXY_PORT));
					conn = (HttpsURLConnection) link.openConnection(proxy);
					conn.setConnectTimeout(timeout);
				  	conn.setReadTimeout(readtimeout);
				}else if(StringUtils.containsIgnoreCase(url, ".sddz.") && !PaasContext.isDev()) {
	            	try {
		            	String HTTP_PROXY_SERVER=PaasContext.getProperty("reverse.proxy.http.server","");
		                int HTTP_PROXY_PORT=PaasContext.getIntProperty("reverse.proxy.http.port",80);
		                if(StringUtils.isNotBlank(HTTP_PROXY_SERVER)) {
		                	Proxy proxy = new Proxy(Proxy.Type.HTTP, new InetSocketAddress(HTTP_PROXY_SERVER, HTTP_PROXY_PORT));
							conn = (HttpsURLConnection) link.openConnection(proxy);
							conn.setConnectTimeout(timeout);
						  	conn.setReadTimeout(readtimeout);
						  	if(!PaasContext.isDev()) {
							  	String tfToken = DefaultPerfromRequest.getTrustFabricToken();				        	
							  	conn.setRequestProperty("Proxy-Authorization", "Bearer "+tfToken);
						  	}
			                LOG.INFO(SPCApi.class, String.format("set reverse proxy for sddz %s, %s:%s", url, HTTP_PROXY_SERVER, HTTP_PROXY_PORT));
		                }
	            	}catch(Exception ignore) {}
	            }else {
					conn = (HttpsURLConnection) link.openConnection();
				    conn.setConnectTimeout(timeout);
				    conn.setReadTimeout(readtimeout);
				}		  	
				/** Set Http method
				 */
				conn.setRequestMethod(httpMethod.toUpperCase());
				SSLContext sslCtx = SSLContext.getInstance("SSL");
				/** set header
				 */
				setHeader(header, conn);
				LOG.DEBUG(SPCApi.class, "Header setted.");
				/** set private key and certificate
				 */
				setupCertificates(sslCtx, privateKeyPemPath, clientCertPath);
				LOG.DEBUG(SPCApi.class, "Certificates setted.");
				/** allow insecure API
				 */
				setTrustCA((HttpsURLConnection)conn, sslCtx, cacertPemPath);
				try {
					/** set body
					 */
					if (body!=null && !body.isEmpty()) {
						conn.setDoOutput(true);
						byte[] postDataBytes = body.toString().getBytes("UTF-8");
						conn.getOutputStream().write(postDataBytes);
					} else if (body!=null && body.isEmpty()) {
						conn.setDoOutput(true);
						conn.setRequestProperty("Content-Length", "0");
						conn.getOutputStream().close();
					}
				} catch (Exception e) {
					LOG.ERROR(SPCApi.class, e, "Body set failed.\n[" + body + "]\n"+e.getMessage());
					String res = e.getMessage();
					//errorFilter(monitorFilter,url,body,res);
					throw new HttpException(e.getMessage());
				}
				int returncode = conn.getResponseCode();
				if (returncode==200) {
					String res = IOUtils.toString(conn.getInputStream());
					LOG.DEBUG(SPCApi.class, "The result of the API is " + res + ".");
					//insertEntry(az, "success", true, String.valueOf(returncode), url);
					return res;
				} else {
				    LOG.WARN(SPCApi.class, "The return code of the API is " + returncode);
				    InputStream input;
				    if (returncode < HttpURLConnection.HTTP_BAD_REQUEST) {
				        input = conn.getInputStream();
				    } else {
				         /* error from server */
				        input = conn.getErrorStream();
				    }
					String res = IOUtils.toString(input);
					
					if(!StringUtil.isBlank(res)) {
					    res = res.replace("{", "\\{").replace("}", "\\}");
					}
					LOG.WARN(SPCApi.class, "spc error message is " + res);
					//errorFilter(monitorFilter,url,body,res);
					//insertEntry(az, res, false, String.valueOf(returncode), url);
					return String.valueOf(returncode);
				}
			} else {
				throw new HttpException("Protocol is not supported.");
			}
		} catch (Exception e) {
			String errmsg = e.getMessage();
			LOG.INFO(SPCApi.class, "spc request error "+errmsg);
			//errorFilter(monitorFilter,url,body,errmsg);
			LOG.ERROR(SPCApi.class, e, errmsg);
			//insertEntry(az, errmsg, false, "999", url);
			throw new HttpException(e.getMessage());
		} finally {
			try {
				if(conn!=null) {
					conn.disconnect();
				}
			} catch (Exception ignore) {}
		}
	}
	
	private static void setHeader(Map<String, String> header, HttpURLConnection conn) {
		if (header == null || header.isEmpty()) {
			return;
		}
		Iterator<String> it = header.keySet().iterator();
		while (it.hasNext()) {
			String key = it.next();
			String val = header.get(key);
			conn.setRequestProperty(key, val);
			LOG.DEBUG(SPCApi.class, key + " and " + val + " are added as header.");
		}
	}
	
	private static void setTrustCA(HttpsURLConnection connection, SSLContext sslCtx, String caPemPath) {
		SSLSocketFactory sslSocketFactory = sslCtx.getSocketFactory();
		connection.setSSLSocketFactory(sslSocketFactory);
//		HostnameVerifier verifier = new CACertifier(caPemPath);
//		connection.setHostnameVerifier(verifier);
		connection.setHostnameVerifier(new SPCApi.TrustAnyHostnameVerifier());
	}
	
	public static class TrustAnyHostnameVerifier implements HostnameVerifier {
		public boolean verify(String hostname, SSLSession session) {
		   return true;
		}
	}
	
	protected static SSLSocketFactory setupCertificates(SSLContext sslCtx, String privateKeyPemPath, String httpsCertPath) throws Exception {
		if (sslCtx == null) 
			sslCtx = SSLContext.getInstance("SSL");
		
		InputStream inStream = new FileInputStream(httpsCertPath);
		CertificateFactory cf = CertificateFactory.getInstance("X.509");
		X509Certificate certificate = (X509Certificate) cf.generateCertificate(inStream);
		
		PrivateKeyReader pkReader = new PrivateKeyReader(privateKeyPemPath);
		PrivateKey key = pkReader.getPrivateKey();
		
		KeyStore keystore = KeyStore.getInstance("JKS");
		keystore.load(null);
		// set certificate in pem formation
		keystore.setCertificateEntry("certificate", certificate);
		// set private key in pem formation
		keystore.setKeyEntry("privatekey", key, "".toCharArray(), new Certificate[] {certificate});
		KeyManagerFactory kmf = KeyManagerFactory.getInstance("SunX509");
		kmf.init(keystore, "".toCharArray());
		KeyManager[] km = kmf.getKeyManagers();
		LOG.DEBUG(SPCApi.class, "Private key from " + privateKeyPemPath + " setted.");
		LOG.DEBUG(SPCApi.class, "Client certificate from " + httpsCertPath + " setted.");
		sslCtx.init(km, null, null);
		return sslCtx.getSocketFactory();
	}
	
	/**
	 * get RollingCounter based on url and functionality,i.e dhcp,bmc
	 * @param url
	 * @return
	 */
//	private static MonitorFilter monitorFilter(String url){
//		try {
//			if(StringUtils.isNotBlank(url)){
//				String spc = "";
//				url = StringUtils.startsWith(url, "https://")? url.replaceAll("https://", ""):url;
//				spc = url.substring(0,url.indexOf(":8443"));
//				if(StringUtils.containsIgnoreCase(url, "dhcp")){
//					return SPCCounter.getCounter(spc, "dhcp");
//				}else if(StringUtils.containsIgnoreCase(url, "bmc")){
//					return SPCCounter.getCounter(spc, "bmc");
//				}
//			}
//		} catch (Exception e) {
//			LOG.ERROR(SPCApi.class, "get RollingCounter error for "+url+",reason "+e.getMessage());
//		}
//		
//		return null;
//	}
//	
//	private static void errorFilter(MonitorFilter filter,String url,String body,String error){
//		if(null != filter && StringUtils.isNotBlank(error)){
//			if(StringUtils.containsIgnoreCase(error, "timeout") || StringUtils.containsIgnoreCase(error, "timed out") || StringUtils.containsIgnoreCase(error, "timeout connecting")){
//				filter.getCounter().increment();
//				JSONObject errorSample = new JSONObject();
//				errorSample.put("url", url);
//				errorSample.put("body", body);
//				errorSample.put("response", error);
//				filter.setSample(errorSample.toString());
//			}
//			if(StringUtils.containsIgnoreCase(error, "Connection refused") || StringUtils.containsIgnoreCase(error, "refused")){
//				if(StringUtils.equalsIgnoreCase(filter.getItem(), "bmc")){
//					filter.getCounter().increment();
//					JSONObject errorSample = new JSONObject();
//					errorSample.put("url", url);
//					errorSample.put("body", body);
//					errorSample.put("response", error);
//					filter.setSample(errorSample.toString());
//				}
//			}
//		}
//	}
//	
//    private static void insertEntry(String az, String msg, boolean success, String code, String url) {
//        
//        String azParse = "";
//        String itemParse = "";
//
//        try {
//            if (!StringUtil.isBlank(az)) {
//                String[] split = az.split("-");
//                if (split.length == 2) {
//                    azParse = split[0].toLowerCase();
//                    itemParse = split[1].toLowerCase();
//                } else {
//                    azParse = az;
//                }
//            } else {
//                azParse=  az;
//            }
//        } catch (Exception e) {
//            LOG.ERROR(SPCApi.class, "Error happens when parse az " + az);
//        }
//        
//        try {
//            MongoReparoSPCStatusDao.getInstance().createEntry(azParse, itemParse, msg, url, code, success);
//            LOG.DEBUG(SPCApi.class, "Insert entry for spc spi result success");
//        } catch (Exception e) {
//            LOG.ERROR(SPCApi.class, "Error to insert entry " + e.getMessage());
//        }
//    }
}