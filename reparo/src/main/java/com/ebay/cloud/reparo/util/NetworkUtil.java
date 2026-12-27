package com.ebay.cloud.reparo.util;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.InterruptedIOException;
import java.io.UnsupportedEncodingException;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.MalformedURLException;
import java.net.Socket;
import java.net.URI;
import java.net.URL;
import java.net.URLEncoder;
import java.net.UnknownHostException;
import java.nio.channels.IllegalBlockingModeException;
import java.nio.file.Files;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLSession;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import org.apache.commons.codec.binary.Base64;
import org.apache.commons.lang.StringUtils;
import org.apache.commons.net.util.SubnetUtils;
import org.apache.http.Header;
import org.apache.http.HeaderElement;
import org.apache.http.HttpEntity;
import org.apache.http.HttpEntityEnclosingRequest;
import org.apache.http.HttpException;
import org.apache.http.HttpHost;
import org.apache.http.HttpRequest;
import org.apache.http.HttpRequestInterceptor;
import org.apache.http.HttpResponse;
import org.apache.http.HttpResponseInterceptor;
import org.apache.http.HttpStatus;
import org.apache.http.NoHttpResponseException;
import org.apache.http.client.HttpRequestRetryHandler;
import org.apache.http.client.entity.GzipDecompressingEntity;
import org.apache.http.client.methods.HttpDelete;
import org.apache.http.client.methods.HttpEntityEnclosingRequestBase;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpHead;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.client.methods.HttpPut;
import org.apache.http.client.methods.HttpRequestBase;
import org.apache.http.client.params.CookiePolicy;
import org.apache.http.client.params.HttpClientParams;
import org.apache.http.conn.params.ConnManagerPNames;
import org.apache.http.conn.params.ConnRoutePNames;
import org.apache.http.entity.BufferedHttpEntity;
import org.apache.http.entity.StringEntity;
import org.apache.http.impl.client.AbstractHttpClient;
import org.apache.http.params.CoreConnectionPNames;
import org.apache.http.params.HttpParams;
import org.apache.http.protocol.ExecutionContext;
import org.apache.http.protocol.HttpContext;
import org.apache.http.util.EntityUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.auth.AxiomJwtService;
import com.ebay.cloud.reparo.auth.JwtService;
import com.ebay.cloud.reparo.auth.LoginUtil;
import com.ebay.cloud.reparo.auth.PBCJwtService;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.cms.CMSManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.jira.JiraClient.FinderJIRAOAuthHelper;
import com.ebay.cloud.reparo.lbms.LbmsManager;
import com.ebay.cloud.reparo.net.NetDbServer;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.platform.security.trustfabric.client.core.TrustFabricClient;
import com.ebay.platform.security.trustfabric.client.core.TrustFabricClientFactory;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.sf.json.JSONObject;



public class NetworkUtil {

    public static final int CONNECT_TIMEOUT = PaasContext.getIntProperty("networkutil.connect.timeout", 5000);
    public static final int PROXY_TIMEOUT = PaasContext.getIntProperty("networkutil.proxy.timeout", 600000);
    public static final int IAAS_TIMEOUT = PaasContext.getIntProperty("networkutil.iaas.timeout", 600000);
    public static final int TOOLS_TIMEOUT = PaasContext.getIntProperty("networkutil.iaas.timeout", 60000);
    public static final int POST_TIMEOUT = PaasContext.getIntProperty("networkutil.post.timeout", 240000);
    public static final int DATA_TIMEOUT = PaasContext.getIntProperty("networkutil.data.timeout", 120000);
    public static final int ODB_TIMEOUT = PaasContext.getIntProperty("networkutil.odb.timeout", 180000);
    public static final int SERVICE_TIMEOUT = PaasContext.getIntProperty("networkutil.checkservice.timeout", 10000);
    public static final int CHECK_TIMEOUT = PaasContext.getIntProperty("networkutil.checkurl.timeout", 15000);
    public static final int VIPCHECK_TIMEOUT = PaasContext.getIntProperty("networkutil.checkvip.timeout", 60000);
    public static final int LOGIN_TIMEOUT = PaasContext.getIntProperty("networkutil.checkurl.timeout", 90000);
    public static final int JIRA_TIMEOUT = PaasContext.getIntProperty("networkutil.jira.timeout", 600000);
    public static final int FOREMAN_TIMEOUT = PaasContext.getIntProperty("networkutil.foreman.timeout", 600000);
    public static final int HADOOP_TIMEOUT = PaasContext.getIntProperty("networkutil.hadooprobot.timeout", 100000);
    public static final int TESS_TIMEOUT = PaasContext.getIntProperty("networkutil.tess.timeout", 120000);
    public static final int KEYSTONE_AUTH_TIMEOUT = PaasContext.getIntProperty("nova.auth.timeout", 86400); 
    public static final int NOVA_TIMEOUT = PaasContext.getIntProperty("networkutil.nova.timeout", 86400);
    public static final int FOREMAN_PAYLOADQUERY_TIMEOUT = PaasContext.getIntProperty("networkutil.foreman.payloadquery.timeout", 60000);
	public static final int AXIOM_UPDATE_TIMEOUT_MILLI_SECONDS = PaasContext.getIntProperty("networkutil.axiom.update.timeout.milliseconds", 120 * 1000);

    public static final Boolean NETWORK_PROXY_ENABLED = PaasContext.getBooleanProperty("network.proxy.enable",false);
    public static final String HTTP_PROXY_SERVER=PaasContext.getProperty("network.proxy.http.server","");
    public static final int HTTP_PROXY_PORT=PaasContext.getIntProperty("network.proxy.http.port",0);

    public enum OpType { HEAD, PUT, POST, GET, DELETE };

    public static String getHostName(String ip) {
        if (StringUtils.isBlank(ip)) {
            return null;
        }
        try {
            InetAddress address = InetAddress.getByName(ip);
            return address.getHostName();
        } catch (Exception e) {
            LOG.DEBUG(NetworkUtil.class, "Failure finding hostname for '" + 
                ip + "': " + e.getMessage());
        }
        return null;
    }
    
    public static boolean ping(final String host, final int retries) {
        // Nova servers can have multiple IPs    	    	
    	if (StringUtils.isBlank(host)) {
			return false;
		}
        String ip = host;
        if (host.indexOf(',') > 0) {
            ip = host.substring(0, host.indexOf(',')).trim();
        }
    	try {
    		for (int i=0; i<retries; i++) {
    			if (pingCheck(ip)) {
    				return true;
    			}else {    				
    				try {    	
    					LOG.INFO(NetworkUtil.class, "checking ip range for "+ip);
	    				if((StringUtils.startsWith(ip, "10.49.") || StringUtils.startsWith(ip, "10.50.")) && Validator.isIPAddress(ip)) {
	    					LOG.INFO(NetworkUtil.class, "sddz ip matched>>>"+ip);
	    					boolean res = BMCSmartProxy.getInstance().ping("https://spc.vip.sddz.ebay.com:8443", ip);
							LOG.INFO(NetworkUtil.class, "checking sddz SPC ping for server "+ip+">>>"+res);
							if(res) {
								return true;
							}
	    				}
    				}catch(Exception ignore) {}
    				
    				if((i+1)==retries) {
    					return false;
    				}
    			}    			
    			Thread.sleep(5000);    			
    		}
    	} catch (Exception e) {
    		//ignore
    	}
    	return false;

    }
      
	public static boolean pingAndTelnet(final String host, final Integer port, final int retries, Entity entity) {
		if (entity == null) {
			entity = new Entity("Ping", "PingCheck", host);
		}
		entity.set("target", host);
		if (port != null && port > 0) {
			entity.set("port", port.toString());
			entity.set("portActive", "false");
		}
		entity.set("reachable", "false");
		// Nova servers can have multiple IPs
		String ip = host;
		if (host.indexOf(',') > 0) {
			ip = host.substring(0, host.indexOf(',')).trim();
		}
		try {
			for (int i = 0; i < retries; i++) {
				if (pingUsingBash(ip)) {
					entity.set("reachable", "true");
					if (port != null && port > 0) {
						StringBuilder fault = new StringBuilder();
						Boolean portActive = NetworkUtil.portActive(host, port, fault, 3000);
						entity.set("portActive", portActive.toString());
					}
					return true;
				}
			}
		} catch (Exception e) {
			// ignore
		}
		return false;
	}

	public static boolean ping(final String host) {
		/*
		 * if (StringUtils.isBlank(host)) {
			return false;
		}

		if (pingUsingBash(host)) {
			return true;
		}

		try {
			InetAddress address = InetAddress.getByName(host);

			// Try to reach the specified address within the timeout
			// periode. If during this periode the address cannot be
			// reach then the method returns false. If the service
			// does not have root permissions to run ICMP, echo will
			// be used (TCP connection to port 7).
			if (address.isReachable(2000)) {
				return true;
			}
		} catch (Exception e) {
			LOG.DEBUG(NetworkUtil.class, "Failure pinging host '" + host + "': " + e.getMessage());
		}

		// Handle ICMP traffic disabled by firewall
		StringBuilder fault = new StringBuilder();
		if (NetworkUtil.portActive(host, 22, fault, 3000)) {
			return true;
		}
		return false;
		*/
		return ping(host, 1);
		
	}
	
	public static boolean pingCheck(final String host) {
		if (StringUtils.isBlank(host)) {
			return false;
		}

		if (pingUsingBash(host)) {
			return true;
		}

		try {
			InetAddress address = InetAddress.getByName(host);

			// Try to reach the specified address within the timeout
			// periode. If during this periode the address cannot be
			// reach then the method returns false. If the service
			// does not have root permissions to run ICMP, echo will
			// be used (TCP connection to port 7).
			if (address.isReachable(2000)) {
				return true;
			}
		} catch (Exception e) {
			LOG.DEBUG(NetworkUtil.class, "Failure pinging host '" + host + "': " + e.getMessage());
		}

		// Handle ICMP traffic disabled by firewall
		StringBuilder fault = new StringBuilder();
		if (NetworkUtil.portActive(host, 22, fault, 3000)) {
			return true;
		}
		return false;
	}

    public static Boolean pingUsingBash(final String host) {
    	Future<Boolean> future = null;
        final ExecutorService executor = PaasContext.newSingleThreadExecutor(3000);
        try {
            future = executor.submit(new Callable<Boolean>() {
                public Boolean call() throws Exception {
                    Process proc = null;
                    try {
                        proc = java.lang.Runtime.getRuntime().exec("ping -c 1 -w 1 " + host);
                        int returnVal = proc.waitFor();
                        return new Boolean(returnVal==0);
                    } catch (Exception e) {
                        LOG.ERROR(NetworkUtil.class, "Failed ping -c 1 -w 1 " + 
                            host + " Proc error: " + 
                            (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
                    } finally {
                        try {
                            if (proc != null) {
                                proc.destroy();
                            }
                        } catch (Exception pe) {
                            //ignore
                        }
                    }
                    return new Boolean(false);
                }
            });
            return future.get(1500, TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            LOG.ERROR(NetworkUtil.class, "Failed exec ping host '" + host + "' Error: " + 
                (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
        }
        return false;
    }
    
    
    public static boolean pingStabilityCheck(final String host, final int count) {
    	Future<Boolean> future = null;
        final ExecutorService executor = PaasContext.newSingleThreadExecutor(3000);
        try {
            future = executor.submit(new Callable<Boolean>() {
                public Boolean call() throws Exception {
                    Process process = null;
                    try {
                    	process = java.lang.Runtime.getRuntime().exec("ping -c "+ count + " " + host);
                        
                        InputStream is = process.getInputStream();
                        InputStreamReader isr = new InputStreamReader(is);
                        BufferedReader br = new BufferedReader(isr);
                        String response="";
                        String temp;
                        while ((temp = br.readLine()) != null) {
                            response+=temp+"\n";
                        }
                        process.waitFor();
                        if(StringUtils.containsIgnoreCase(response, "packets received") && !StringUtils.containsIgnoreCase(response, "0.0% packet loss")) {
                        	return false;
                        }else {
                        	return true;
                        }
                       
                    } catch (Exception e) {
                        LOG.ERROR(NetworkUtil.class, "Failed ping -c " + count +" "+ 
                            host + " Proc error: " + 
                            (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
                    } finally {
                        try {
                            if (process != null) {
                            	process.destroy();
                            }
                        } catch (Exception pe) {
                            //ignore
                        }
                    }
                    return true;
                }
            });
            return future.get(count*3000, TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            LOG.ERROR(NetworkUtil.class, "Failed exec ping host '" + host + "' Error: " + 
                (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
        }
        return true;
    }
    
    

    public static boolean portActive(String uristr, StringBuilder fault, int timeout) {
        try {
            URI uri = new URI(uristr);
            return portActive(uri.getHost(), uri.getPort() >= 0? uri.getPort() : uri.getScheme().equals("https") ? 443 :80,
                fault, timeout);
        } catch (Exception e) {
            fault.append(String.format("URI malformed: %s message: %s\n",
                uristr, e.getMessage()));
        }

        return false;
    }

    public static boolean portActive(String host, int port, 
        StringBuilder fault, final int timeout) {

        final Socket socket = new Socket();
        final InetSocketAddress remote = new InetSocketAddress(host, port);
        Future<Void> future = null;
        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout);
        try {
            if (remote.isUnresolved()) {
                // Checks wether the address has been resolved or not.
                fault.append("Not able to resolve host ").append(remote);
                return false;
            }

            future = executor.submit(new Callable<Void>() {
                public Void call() throws Exception {
                    socket.connect(remote, timeout);
                    return null;
                }
            });
            future.get(timeout, TimeUnit.MILLISECONDS);
            return true;
        } catch( IllegalBlockingModeException ibme ) {
            //Socket has an associated channel, and the channel is in non-blocking mode
            fault.append(String.format("Connect Blocked: %s message: %s - %s \n",
                remote, ibme.getClass().getSimpleName(), ibme.getMessage()));
        } catch( IllegalArgumentException iae ) {
            // Endpoint is null or is a SocketAddress subclass not supported by socket
            fault.append(String.format("Connect Illegal: %s message: %s - %s \n",
                remote, iae.getClass().getSimpleName(), iae.getMessage()));
        } catch (TimeoutException ex) {
            fault.append(String.format("Timeout connecting: %s message: %s - %s \n",
                remote, ex.getClass().getSimpleName(), ex.getMessage()));
        } catch (InterruptedException ie) {
            fault.append(String.format("Interrupted connecting: %s message: %s - %s \n",
                remote, ie.getClass().getSimpleName(), ie.getMessage()));
        } catch (Exception e) {
            fault.append(String.format("Failure connecting: %s message: %s - %s \n",
                remote, e.getClass().getSimpleName(), e.getMessage()));
        } finally {
            try {
                socket.close();
            } catch( IOException ioex ) {
                //ignore
            }
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
        }
        return false;
    }

    public static void disableCertificateValidation() {
        // Create a trust manager that does not validate certificate chains
        TrustManager[] trustAllCerts = new TrustManager[] { new X509TrustManager() {
            public X509Certificate[] getAcceptedIssuers() {
                return null;
            }
            public void checkClientTrusted(X509Certificate[] certs, String authType) {
                return;
            }
            public void checkServerTrusted(X509Certificate[] certs, String authType) {
                return;
            }
        }};

        // Install the all-trusting trust manager
        try {
            SSLContext sc = SSLContext.getInstance("SSL");
            sc.init(null, trustAllCerts, new SecureRandom());
            HttpsURLConnection.setDefaultSSLSocketFactory(sc.getSocketFactory());
            HostnameVerifier verifier = new HostnameVerifier() {
                @Override
                public boolean verify(String hostname, SSLSession session) { return true; }
            };
            HttpsURLConnection.setDefaultHostnameVerifier(verifier);

        } catch (Exception e) {
            return;
        }
    }

    public static CustomHttpClient getHttpClient(int timeout, boolean retry) {
        final CustomHttpClient client = CustomHttpClient.getThreadsafeClient();
        final HttpParams params = client.getParams();
        params.setIntParameter(CoreConnectionPNames.SO_TIMEOUT, timeout);
        params.setIntParameter(CoreConnectionPNames.SO_LINGER, timeout);
        params.setIntParameter(CoreConnectionPNames.CONNECTION_TIMEOUT, CONNECT_TIMEOUT);
        params.setLongParameter(ConnManagerPNames.TIMEOUT, CONNECT_TIMEOUT + 1000);
        if (retry) {
            ((AbstractHttpClient)client).setHttpRequestRetryHandler(getRetryHandler());
        }
        ((AbstractHttpClient)client).addRequestInterceptor(getGzipInHandler());
        ((AbstractHttpClient)client).addResponseInterceptor(getGzipOutHandler());
        if (PaasContext.isDev() && NETWORK_PROXY_ENABLED && StringUtils.isNotBlank(HTTP_PROXY_SERVER) && HTTP_PROXY_PORT != 0) {
            HttpHost proxy = new HttpHost(HTTP_PROXY_SERVER, HTTP_PROXY_PORT);
            client.getParams().setParameter(ConnRoutePNames.DEFAULT_PROXY, proxy);
            LOG.INFO(NetworkUtil.class, String.format("set proxy %s:%s", HTTP_PROXY_SERVER,HTTP_PROXY_PORT));
        }
        return client;
    }
    
    public static CustomHttpClient getHttpClientWithNoProxy(int timeout, boolean retry) {
        final CustomHttpClient client = CustomHttpClient.getThreadsafeClient();
        final HttpParams params = client.getParams();
        params.setIntParameter(CoreConnectionPNames.SO_TIMEOUT, timeout);
        params.setIntParameter(CoreConnectionPNames.SO_LINGER, timeout);
        params.setIntParameter(CoreConnectionPNames.CONNECTION_TIMEOUT, CONNECT_TIMEOUT);
        params.setLongParameter(ConnManagerPNames.TIMEOUT, CONNECT_TIMEOUT + 1000);
        if (retry) {
            ((AbstractHttpClient)client).setHttpRequestRetryHandler(getRetryHandler());
        }
        ((AbstractHttpClient)client).addRequestInterceptor(getGzipInHandler());
        ((AbstractHttpClient)client).addResponseInterceptor(getGzipOutHandler());
        
        return client;
    }
    
    public static CustomHttpClient getHttpClient(int timeout, boolean retry, String proxyUrl, int port) {
        final CustomHttpClient client = CustomHttpClient.getThreadsafeClient();
        final HttpParams params = client.getParams();
        params.setIntParameter(CoreConnectionPNames.SO_TIMEOUT, timeout);
        params.setIntParameter(CoreConnectionPNames.SO_LINGER, timeout);
        params.setIntParameter(CoreConnectionPNames.CONNECTION_TIMEOUT, CONNECT_TIMEOUT);
        params.setLongParameter(ConnManagerPNames.TIMEOUT, CONNECT_TIMEOUT + 1000);
        if (retry) {
            ((AbstractHttpClient)client).setHttpRequestRetryHandler(getRetryHandler());
        }
        ((AbstractHttpClient)client).addRequestInterceptor(getGzipInHandler());
        ((AbstractHttpClient)client).addResponseInterceptor(getGzipOutHandler());

        if (StringUtils.isNotBlank(proxyUrl) && port != 0) {
            HttpHost proxy = new HttpHost(proxyUrl, port);
            client.getParams().setParameter(ConnRoutePNames.DEFAULT_PROXY, proxy);
        }
        return client;
    }
    
    public static CustomHttpClient getAgentClient(int timeout, boolean retry) {
    	//System.setProperty("https.protocols", "TLSv1");
    	final CustomHttpClient client = AgentHttpClient.getThreadsafeClient(timeout,timeout);
        return client;
    }

    private static void doEncoding(final StringBuilder outputCollection,
        final String input, final String separator) throws UnsupportedEncodingException {
        final String[] segments = input.split(separator);
        for (int iCounter = 0; iCounter < segments.length; iCounter++) {
            final String segment = segments[iCounter];
            if ("&".equals(separator)) {
                doEncoding(outputCollection, segment, "=");
            } else {
                if (segment != null && !segment.isEmpty()) {
                    outputCollection.append(URLEncoder.encode(segment, "UTF-8"));
                }
            }
            if (iCounter < (segments.length - 1)) {
                outputCollection.append(separator);
            }
        }
    }

    private static String toUrl(final URL url) {
        StringBuilder buf = new StringBuilder();
        buf.append(url.getPath());
        if (!StringUtils.isBlank(url.getQuery())) {
            buf.append('?').append(url.getQuery());
        }
        return buf.toString();
    }

    private static String toFullUrl(final URL url) throws UnsupportedEncodingException {
        final String path = url.getPath();
        StringBuilder encodedURl = new StringBuilder();
        doEncoding(encodedURl, path, "/");
        final String query = url.getQuery();
        if ((query != null) && (!query.isEmpty())) {
            encodedURl.append('?');
            doEncoding(encodedURl, query, "&");
        }
        return encodedURl.toString();

    }

    private static HttpRequestBase getRequestBase(String urlstr, OpType op,
        HttpEntity entity) {
        HttpRequestBase method = null;
        switch(op) {
        case HEAD:
            method = new HttpHead(urlstr);
            break;
        case GET:
            if (entity != null) {
                method = new CustomHttpGet(urlstr);
            } else {
                method = new HttpGet(urlstr);
            }
            break;
        case POST:
            method = new HttpPost(urlstr.replaceAll(" ","%20"));
            if (entity != null && entity.getContentType() == null) {
                method.addHeader("Content-Type", "application/json");
            }
            break;
        case PUT:
            method = new HttpPut(urlstr);
            method.addHeader("Content-Type", "application/json");
            break;
        case DELETE:
            if (entity != null) {
                method = new HttpDeleteWithBody(urlstr);
            } else {
                method = new HttpDelete(urlstr); 
            }
            
            break;
        default:
            LOG.INFO(NetworkUtil.class, "Unexpected OpType passed");
            return null;
        }
        method.setHeader("Connection", "close");
        return method;
    }

    public static HttpHost getHost(final URL url) throws Exception {
        final String host = url.getHost();
        final String scheme = url.getProtocol();
        final int port = (url.getPort() > 0) ? url.getPort() :
            ("https".equals(scheme) ? 443 : 80);
        return new HttpHost(host, port, scheme);
    }

    public static boolean checkURL(String urlstr, OpType op, int timeout)
        throws Exception {
        return (checkURLStatus(urlstr, op, timeout) == HttpStatus.SC_OK);
    }

    public static int checkURLStatus(String urlstr, OpType op, int timeout)
        throws Exception {
        final HttpHost httpHost = getHost(new URL(urlstr));
        HttpRequestBase method = getRequestBase(urlstr, op, null);
        final CustomHttpClient client = getHttpClient(timeout, true);
        try {
            final HttpResponse response = execute(client, httpHost, method, timeout);
            if (response == null) {
                return HttpStatus.SC_REQUEST_TIMEOUT;
            }
            return response.getStatusLine().getStatusCode();
        } finally {
            client.cleanup();
        }
    }

    private static HttpRequestInterceptor getGzipInHandler() {
        return new HttpRequestInterceptor() {
            public void process(final HttpRequest request, final HttpContext context)
                throws HttpException, IOException {
                if (!request.containsHeader("Accept-Encoding")) {
                    request.addHeader("Accept-Encoding", "gzip");
                }
            }
        };
    }

    private static HttpResponseInterceptor getGzipOutHandler() {
        return new HttpResponseInterceptor() {
            public void process(final HttpResponse response, final HttpContext context)
                throws HttpException, IOException {
                HttpEntity entity = response.getEntity();
                if (entity != null) {
                    Header ceheader = entity.getContentEncoding();
                    if (ceheader != null) {
                        HeaderElement[] codecs = ceheader.getElements();
                        for (int i = 0; i < codecs.length; i++) {
                            if (codecs[i].getName().equalsIgnoreCase("gzip")) {
                                response.setEntity(new GzipDecompressingEntity(response.getEntity()));
                                return;
                            }
                        }
                    }
                }
            }
        };
    }

    private static HttpRequestRetryHandler getRetryHandler() {
        return new HttpRequestRetryHandler() {
            public boolean retryRequest(IOException exception,int executionCount,HttpContext context) {
                if (executionCount >= PaasContext.getIntProperty("networkutil.maxretries", 3)) {
                    return false;
                } else if (exception instanceof NoHttpResponseException) {
                    LOG.WARN(NetworkUtil.class, "Retrying dropped server connection (retrying " + executionCount + ").");
                    return true;
                } else if (exception instanceof UnknownHostException) {
                    return false;
                } else if (exception instanceof ConnectException) {
                    return false;
                } else if (exception instanceof SSLHandshakeException) {
                    return false;
                } else if (exception instanceof java.net.SocketTimeoutException) {
                    LOG.DEBUG(NetworkUtil.class, "Socket/Read timeout exception (retrying " + executionCount + ").");
                    return true;
                } else if (exception instanceof InterruptedIOException) {
                    LOG.DEBUG(NetworkUtil.class, "Interrupted I/O exception/Timeout (retrying " + executionCount + ").");
                    return true;
                } else if (exception instanceof java.net.SocketException) {
                    LOG.DEBUG(NetworkUtil.class, "Socket exception (retrying " + executionCount + ").");
                    return true;
                }

                HttpRequest request = (HttpRequest)context.getAttribute(ExecutionContext.HTTP_REQUEST);
                boolean idempotent = !(request instanceof HttpEntityEnclosingRequest);
                if (idempotent) {
                    // Retry if the request is considered idempotent
                    LOG.DEBUG(NetworkUtil.class, "Idempotent exception (retrying)");
                    return true;
                }
                Boolean b = (Boolean)context.getAttribute(ExecutionContext.HTTP_REQ_SENT);
                boolean sent = (b != null && b.booleanValue());
                if (!sent) {
                    // Retry if the request has not been sent fully
                    return true;
                }
                return false;
            }
        };
    }

    private static HttpResponse execute(final CustomHttpClient client,
        final HttpHost host, final HttpRequestBase method, int timeout) {
        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout + 
            CONNECT_TIMEOUT + 2000);
        Future<HttpResponse> future = null;
        try {
            future = executor.submit(new Callable<HttpResponse>() {
                public HttpResponse call() throws Exception {
                    return (client.execute(host, method));
                }
            });
           return future.get(timeout + CONNECT_TIMEOUT + 2000, TimeUnit.MILLISECONDS);
        } catch (TimeoutException ex) {
            try {
                method.abort();
            } catch (Exception ae) {
                //ignore abort exception
            }
            LOG.WARN(NetworkUtil.class, "HTTP request timed out");
        } catch (InterruptedException e) {
            try {
                method.abort();
            } catch (Exception ae) {
                //ignore abort exception
            }
            LOG.INFO(NetworkUtil.class, "HTTP request interrupted/failed");
        } catch (Exception e) {
            LOG.ERROR(NetworkUtil.class, e, "HTTP request failed to execute: " +
                e.getMessage());
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
        }
        return null;
    }

    public static String perform(String uri, int timeout) throws Exception {
        return perform(uri, null, OpType.GET, 
            null, null, null, null, null, timeout, true);
    }
    public static String perform(URI uri, int timeout) throws Exception {
        return perform(uri.toString(), null, OpType.GET, 
            null, null, null, null, null, timeout, true);
    }

    public static NetworkResponse call(URL url, final HttpEntity httpEntity, OpType op,
        String authKey, String authUser, String iafToken, String keystoneToken,
        String authCookie, int timeout) throws Exception {
        final HttpHost httpHost = getHost(url);
        final String urlstr = toFullUrl(url);
        HttpRequestBase method = getRequestBase(urlstr, op, httpEntity);
        if (httpEntity != null) {
            // HttpEntity httpEntity = new StringEntity(inStr, "UTF-8");
            ((HttpEntityEnclosingRequestBase)method).setEntity(httpEntity);
        }
        if(StringUtils.containsIgnoreCase(urlstr, PaasContext.getProperty("lb.rest.auth.uri", "https://lbms.vip.ebay.com"))) {
        	method.setHeader("CMS_WRITE", "true");
        }
        return perform(httpHost, method, urlstr, authKey, authUser,
            iafToken, keystoneToken, null, authCookie, timeout, true, null);
    }
    
    
    public static NetworkResponse call(URL url, final HttpEntity httpEntity, OpType op,
            String authKey, String authUser, String iafToken, String keystoneToken, String tfToken,
            String authCookie, int timeout) throws Exception {
            final HttpHost httpHost = getHost(url);
            final String urlstr = toFullUrl(url);
            HttpRequestBase method = getRequestBase(urlstr, op, httpEntity);
            if (httpEntity != null) {
                // HttpEntity httpEntity = new StringEntity(inStr, "UTF-8");
                ((HttpEntityEnclosingRequestBase)method).setEntity(httpEntity);
            }
            if(StringUtils.containsIgnoreCase(urlstr, PaasContext.getProperty("lb.rest.auth.uri", "https://lbms.vip.ebay.com"))) {
            	method.setHeader("CMS_WRITE", "true");
            }
            return perform(httpHost, method, urlstr, authKey, authUser,
                iafToken, keystoneToken, tfToken, authCookie, timeout, true, null);
        }

    /**
     * Variant of {@link #call} that calls the HTTP client directly instead of
     * routing through {@link #execute}'s per-call nested single-thread executor.
     * Relies on the client's own SO_TIMEOUT/CONNECTION_TIMEOUT (set by
     * {@link #getHttpClient}) to bound the call instead, avoiding the extra
     * thread + ExecutorService execute() creates per invocation.
     *
     * Intended for callers that already fan out many concurrent requests and
     * have their own outer deadline/cancellation (e.g. Log.grepLogs) - not a
     * drop-in replacement for call()/perform() elsewhere, since execute()'s
     * wrapper also actively aborts the method on timeout, which this does not
     * rely on (it returns null on a timeout-shaped IOException instead).
     */
    public static NetworkResponse callDirect(URL url, final HttpEntity httpEntity, OpType op,
            String authKey, String authUser, String iafToken, String keystoneToken, String tfToken,
            String authCookie, int timeout) throws Exception {
        final HttpHost httpHost = getHost(url);
        final String urlstr = toFullUrl(url);
        HttpRequestBase method = getRequestBase(urlstr, op, httpEntity);
        if (httpEntity != null) {
            ((HttpEntityEnclosingRequestBase) method).setEntity(httpEntity);
        }

        final CustomHttpClient client = getHttpClient(timeout, true);
        try {
            if (authKey != null) {
                method.setHeader("Authorization", "Basic " + authKey);
            }
            if (authUser != null) {
                method.setHeader("X-EBAY-SOA-SECURITY-USERID", authUser);
            }
            if (tfToken != null) {
                method.setHeader("X-EBAY-TF-AUTHORIZATION", tfToken);
            }
            if (keystoneToken != null) {
                method.setHeader("X-Auth-Token", keystoneToken);
            }
            if (iafToken != null) {
                method.setHeader("Authorization", "IAF " + iafToken);
                method.setHeader("X-EBAY-SOA-SECURITY-IAFTOKEN", iafToken);
            }
            if (authCookie != null) {
                final HttpParams params = client.getParams();
                HttpClientParams.setCookiePolicy(params, CookiePolicy.IGNORE_COOKIES);
                method.setHeader("Cookie", LoginUtil.AUTH_COOKIE_NAME + "=" + authCookie);
            }

            HttpResponse response;
            try {
                response = client.execute(httpHost, method);
            } catch (InterruptedIOException timeoutLike) {
                // SocketTimeoutException and HttpClient's ConnectTimeoutException
                // both extend InterruptedIOException - treat as "no response"
                // the same way execute()'s wrapper does on timeout.
                try {
                    method.abort();
                } catch (Exception ae) {
                    //ignore abort exception
                }
                LOG.WARN(NetworkUtil.class, "HTTP request timed out (direct): " + urlstr);
                return null;
            }

            String body = null;
            HttpEntity respEntity = null;
            try {
                respEntity = response.getEntity();
                if (respEntity == null) {
                    if (response.getStatusLine().getStatusCode() != HttpStatus.SC_NO_CONTENT) {
                        LOG.INFO(NetworkUtil.class, "Query failure [" +
                            response.getStatusLine().getStatusCode() + "] no response " + urlstr);
                    }
                    return new NetworkResponse(response.getStatusLine().getStatusCode(), null);
                }
                body = EntityUtils.toString(respEntity, "UTF-8");
            } finally {
                if (respEntity != null) {
                    try {
                        EntityUtils.consume(respEntity);
                    } catch (Exception ioe) {
                        //ignore
                    }
                }
            }
            return new NetworkResponse(response.getStatusLine().getStatusCode(), body);
        } finally {
            client.cleanup();
        }
    }

    /**
     *
     * load metrics from NPD for tess nodes.
     * 
     */
    
    public static String performTessMetric(String urlstr,HttpEntity httpEntity, OpType op,String bearerToken,HashMap<String, String> headers,int timeout,boolean retry ) throws  Exception{
    	
    	HttpHost httpHost = getHost(new URL(urlstr));
    	HttpRequestBase method = getRequestBase(urlstr, op, httpEntity);
    	if(StringUtils.isNotBlank(bearerToken)){
    		method.setHeader("Authorization", "Bearer " + bearerToken);
    	}
    	method.setHeader("Accept","text/plain");
    	if (httpEntity != null) {
            ((HttpEntityEnclosingRequestBase)method).setEntity(httpEntity);
        }
    	NetworkResponse resp = perform(httpHost, method, urlstr, 
                null, null, null, null, null, null, timeout, retry, headers);
            if (resp == null) {
                return null;
            }
            if (resp.getStatusCode() != HttpStatus.SC_OK && 
                resp.getStatusCode() != HttpStatus.SC_MULTIPLE_CHOICES &&
                resp.getStatusCode() != HttpStatus.SC_ACCEPTED) {
                LOG.INFO(NetworkUtil.class, "Query failure [" +
                    resp.getStatusCode() + "] " + urlstr);
                LOG.INFO(NetworkUtil.class, "Failed response:" +(resp==null?"":resp.getBody()));
                return null;
            }
            return resp.getBody();
    	
    }
    
    public static String performPortOperation(String target, String operation, String tid) {
    	String response = null;
    	try {
			Entity entity = new Entity("Networking", "PortOperation", target);			
			CustomHttpClient client = null;
	    	try{
	    		String switchLable = StateServer.getInstance().getPortLabelByMac(target, 
		                StateServer.SOURCE.DEFAULT);	
				if(StringUtils.isNotBlank(switchLable) && switchLable.contains(":")) {
					String switchId = switchLable.split(":")[0].trim();
					String portId = switchLable.split(":")[1].trim();
					final String body="{\"device\":\""+switchId+"\", \"port\":\""+portId+"\", \"ticket\":\""+tid+"\"}";
			    	client = NetworkUtil.getHttpClient(NetworkUtil.DATA_TIMEOUT, false);			    	
			    	HttpResponse resp = null;
			        if(StringUtils.equalsIgnoreCase(operation, "setup")) {
			        	HttpPost nRequest = null;
			        	nRequest = new HttpPost("https://api.nla.vip.ebay.com/v3/port");
			        	StringEntity params =new StringEntity(body);			        
				        nRequest.addHeader("content-type", "application/json; charset=UTF-8");
				        nRequest.addHeader("Accept", MediaType.APPLICATION_JSON.toString());
				        nRequest.addHeader("X-API-KEY", "d25b698a-29a9-4c5f-bf5a-d811bb43dfee");	
				        nRequest.setEntity(params);
				        resp = client.execute(nRequest);
			        }else if(StringUtils.equalsIgnoreCase(operation, "setdown")) {
			        	HttpDeleteWithBody nRequest = null;
			        	nRequest = new HttpDeleteWithBody("https://api.nla.vip.ebay.com/v3/port");
			        	StringEntity params =new StringEntity(body);			        
				        nRequest.addHeader("content-type", "application/json; charset=UTF-8");
				        nRequest.addHeader("Accept", MediaType.APPLICATION_JSON.toString());
				        nRequest.addHeader("X-API-KEY", "d25b698a-29a9-4c5f-bf5a-d811bb43dfee");	
				        nRequest.setEntity(params);
				        resp = client.execute(nRequest);
			        }else {
			        	return "invalid operation "+ operation;
			        }
			        
			        if(resp.getStatusLine().getStatusCode()==200) {
			        	return "success";
			        }
			        String content = EntityUtils.toString(resp.getEntity());
			        JsonObject o = new JsonParser().parse(content).getAsJsonObject();
			    	response = o.get("response").getAsString();
			    	
				}else {
					return "switch and port label not found in cms for "+target;
				}
		        
	    	}finally {
	    		if (client != null) {
					try {
						client.cleanup();
					} catch (Exception ioe) {}
				}
	    	}
		} catch (Exception e) {
			return "Port operation failed for "+target+" : "+e.getMessage();	
		}
    	
    	return response;
    }
    
	public static NetworkResponse performZoom(String urlstr, final HttpEntity httpEntity, OpType op, String zoomKey,
			int timeout, boolean retry) throws Exception {
        return performZoom(urlstr, httpEntity, op, zoomKey, null, timeout, retry);
    }

    public static NetworkResponse performZoom(String urlstr, final HttpEntity httpEntity, OpType op, String zoomKey,
            String tfToken, int timeout, boolean retry) throws Exception {

		final HttpHost httpHost = getHost(new URL(urlstr));
		HttpRequestBase method = getRequestBase(urlstr, op, httpEntity);
		method.setHeader("Accept", "application/json");
		if (zoomKey != null) {
			method.setHeader("Authorization", "Bearer " + zoomKey);
        }
        if (tfToken != null) {
            method.setHeader("X-EBAY-TF-AUTHORIZATION", tfToken);
            method.setHeader("X-eBay-Client-IP", PaasContext.getHostname());
        }
		method.setHeader("Content-Type", "application/json");
		if (httpEntity != null) {
			((HttpEntityEnclosingRequestBase) method).setEntity(httpEntity);
		}

		CustomHttpClient client = null;
		HttpResponse response = null;
		String body = null;
		HttpEntity respEntity = null;
		
		try {
			client = getHttpClient(timeout, retry);
			response = execute(client, httpHost, method, timeout);
		
			if (response == null) {
				LOG.INFO(NetworkUtil.class, "Query timed out: " + urlstr);
				return null;
			}		
			LOG.INFO(NetworkUtil.class, "Perform Zoom status code: " + response.getStatusLine().getStatusCode());
			respEntity = response.getEntity();
			if (respEntity == null) {
				LOG.INFO(NetworkUtil.class, "Query failure [" + response.getStatusLine().getStatusCode() + "] no response " + urlstr);
				return new NetworkResponse(response.getStatusLine().getStatusCode(), body);
			}
			body = EntityUtils.toString(respEntity, "UTF-8");
		} finally {
			if (respEntity != null) {
				try {
					EntityUtils.consume(respEntity);					
				} catch (Exception ignore) {}
			}
			if (client != null) {
				try {
					client.cleanup();					
				} catch (Exception ignore) {}
			}
		}
		return new NetworkResponse(response.getStatusLine().getStatusCode(), body);
	}

    public static String perform(String urlstr, final HttpEntity httpEntity,
        OpType op, String authKey, String authUser, String iafToken, 
        String keystoneToken, String authCookie, int timeout, boolean retry) throws Exception {

        final HttpHost httpHost = getHost(new URL(urlstr));
        HttpRequestBase method = getRequestBase(urlstr, op, httpEntity);
        method.setHeader("Accept","application/json,*/*");
        if (httpEntity != null) {
            // HttpEntity httpEntity = new StringEntity(inStr, "UTF-8");
            ((HttpEntityEnclosingRequestBase)method).setEntity(httpEntity);
        }
        
        NetworkResponse resp = perform(httpHost, method, urlstr, 
            authKey, authUser, iafToken, keystoneToken, null, authCookie, timeout, retry, null);
        if (resp == null) {
            return null;
        }
        if (resp.getStatusCode() != HttpStatus.SC_OK && 
            resp.getStatusCode() != HttpStatus.SC_MULTIPLE_CHOICES &&
            resp.getStatusCode() != HttpStatus.SC_ACCEPTED) {
            LOG.INFO(NetworkUtil.class, "Query failure [" +
                resp.getStatusCode() + "] " + urlstr);
            LOG.INFO(NetworkUtil.class, "Failed response:" +(resp==null?"":resp.getBody()));
            return null;
        }
        return resp.getBody();
    }
    
    public static String performSaltCall(String urlstr, final HttpEntity httpEntity,
            OpType op, String authKey, String authUser, String iafToken, 
            String keystoneToken, String authCookie, int timeout, boolean retry) throws Exception {

            final HttpHost httpHost = getHost(new URL(urlstr));
            HttpRequestBase method = getRequestBase(urlstr, op, httpEntity);
            method.setHeader("Accept","application/json,*/*");
            
            String tfToken = DefaultPerfromRequest.getTrustFabricToken();            
    		
            if (httpEntity != null) {
                // HttpEntity httpEntity = new StringEntity(inStr, "UTF-8");
                ((HttpEntityEnclosingRequestBase)method).setEntity(httpEntity);
            }
            
            NetworkResponse resp = perform(httpHost, method, urlstr, 
                authKey, authUser, iafToken, keystoneToken, tfToken, authCookie, timeout, retry, null);
            if (resp == null) {
                return null;
            }
            if (resp.getStatusCode() != HttpStatus.SC_OK && 
                resp.getStatusCode() != HttpStatus.SC_MULTIPLE_CHOICES &&
                resp.getStatusCode() != HttpStatus.SC_ACCEPTED) {
                LOG.INFO(NetworkUtil.class, "Query failure [" +
                    resp.getStatusCode() + "] " + urlstr);
                LOG.INFO(NetworkUtil.class, "Failed response:" +(resp==null?"":resp.getBody()));
                return null;
            }
            return resp.getBody();
        }
    
    
    public static String perform(String urlstr, final HttpEntity httpEntity,
            OpType op, String authKey, String authUser, String iafToken,
            String keystoneToken, String tfToken, String authCookie, int timeout, boolean retry) throws Exception {

            final HttpHost httpHost = getHost(new URL(urlstr));
            HttpRequestBase method = getRequestBase(urlstr, op, httpEntity);
            method.setHeader("Accept","application/json,*/*");
            if (httpEntity != null) {
                // HttpEntity httpEntity = new StringEntity(inStr, "UTF-8");
                ((HttpEntityEnclosingRequestBase)method).setEntity(httpEntity);
            }
            
            NetworkResponse resp = perform(httpHost, method, urlstr, 
                authKey, authUser, iafToken, keystoneToken, tfToken, authCookie, timeout, retry, null);
            if (resp == null) {
                return null;
            }
            if (resp.getStatusCode() != HttpStatus.SC_OK && 
                resp.getStatusCode() != HttpStatus.SC_MULTIPLE_CHOICES &&
                resp.getStatusCode() != HttpStatus.SC_ACCEPTED) {
                LOG.INFO(NetworkUtil.class, "Query failure [" +
                    resp.getStatusCode() + "] " + urlstr);
                LOG.INFO(NetworkUtil.class, "Failed response:" +(resp==null?"":resp.getBody()));
                return null;
            }
            return resp.getBody();
        }
    
    public static String performAuth(String urlstr, final HttpEntity httpEntity,
            OpType op, String authKey, String authUser, String iafToken,  String keystoneToken, 
            String authCookie, int timeout, boolean retry) throws Exception {

        final HttpHost httpHost = getHost(new URL(urlstr));
        HttpRequestBase method = getRequestBase(urlstr, op, httpEntity);
        method.setHeader("Accept","application/json,*/*");
        if (httpEntity != null) {
            ((HttpEntityEnclosingRequestBase)method).setEntity(httpEntity);
        }
        
        NetworkResponse resp = perform(httpHost, method, urlstr, 
            authKey, authUser, iafToken, keystoneToken, null, authCookie, timeout, retry, null);
        if (resp == null) {
            return null;
        }
        return resp.getBody();
    }
    
    public static String performProctor(String urlstr, final HttpEntity httpEntity,
            OpType op, String proctorAuth, String authKey, String authUser, String iafToken, 
            String authCookie, int timeout, boolean retry) throws Exception {

        final HttpHost httpHost = getHost(new URL(urlstr));
        HttpRequestBase method = getRequestBase(urlstr, op, httpEntity);
        method.setHeader("Accept","application/json,*/*");
        if (httpEntity != null) {
            ((HttpEntityEnclosingRequestBase)method).setEntity(httpEntity);
        }
        HashMap<String,String> headers = new HashMap<String,String>();
        headers.put("Content-Type", "application/json");
        headers.put("es-service-token", proctorAuth);
        NetworkResponse resp = perform(httpHost, method, urlstr, 
            authKey, authUser, iafToken, null, null, authCookie, timeout, retry, headers);
        if (resp == null) {
            return null;
        }
        return resp.getBody();
    }
    
    public static String performXML(String urlstr, final HttpEntity httpEntity,
            OpType op, String authKey, String authUser, String iafToken, 
            String authCookie, int timeout, boolean retry) throws Exception {

            final HttpHost httpHost = getHost(new URL(urlstr));
            HttpRequestBase method = getRequestBase(urlstr, op, httpEntity);
            method.setHeader("Accept","application/xml,*/*");
            if (httpEntity != null) {
                // HttpEntity httpEntity = new StringEntity(inStr, "UTF-8");
                ((HttpEntityEnclosingRequestBase)method).setEntity(httpEntity);
            }
            
            NetworkResponse resp = perform(httpHost, method, urlstr, 
                authKey, authUser, iafToken, null, null, authCookie, timeout, retry, null);
            if (resp == null) {
                return null;
            }
            if (resp.getStatusCode() != HttpStatus.SC_OK && 
                resp.getStatusCode() != HttpStatus.SC_MULTIPLE_CHOICES &&
                resp.getStatusCode() != HttpStatus.SC_ACCEPTED) {
                LOG.INFO(NetworkUtil.class, "Query failure [" +
                    resp.getStatusCode() + "] " + urlstr);
                return null;
            }
            return resp.getBody();
        }
    
    public static String performTRACEBatch(String urlstr, final HttpEntity httpEntity,
            OpType op, String authKey, String authUser, String iafToken, 
            String authCookie, int timeout, boolean retry) throws Exception {

            final HttpHost httpHost = getHost(new URL(urlstr));
            HttpRequestBase method = getRequestBase(urlstr, op, httpEntity);
            method.setHeader("Content-Type","application/json");
            method.setHeader("username",authUser);
            method.setHeader("password",authKey);
            if (httpEntity != null) {
                // HttpEntity httpEntity = new StringEntity(inStr, "UTF-8");
                ((HttpEntityEnclosingRequestBase)method).setEntity(httpEntity);
            }
            
            NetworkResponse resp = perform(httpHost, method, urlstr, 
                authKey, authUser, iafToken, null, null, authCookie, timeout, retry, null);
            if (resp == null) {
                return null;
            }
            if (resp.getStatusCode() != HttpStatus.SC_OK && 
                resp.getStatusCode() != HttpStatus.SC_MULTIPLE_CHOICES &&
                resp.getStatusCode() != HttpStatus.SC_ACCEPTED) {
                LOG.INFO(NetworkUtil.class, "Query failure [" +
                    resp.getStatusCode() + "] " + urlstr);
                return null;
            }
            return resp.getBody();
        }
    
    public static boolean performOK(String urlstr, final HttpEntity httpEntity,
            OpType op, String authKey, String authUser, String iafToken, 
            String keystoneToken, String authCookie, int timeout, boolean retry) throws Exception {
        return performOK(urlstr, httpEntity, op, authKey, authUser, iafToken,
            keystoneToken, null, authCookie, timeout, retry);
        }

        public static boolean performOK(String urlstr, final HttpEntity httpEntity,
            OpType op, String authKey, String authUser, String iafToken,
            String keystoneToken, String tfToken, String authCookie, int timeout, boolean retry) throws Exception {

        final HttpHost httpHost = getHost(new URL(urlstr));
        HttpRequestBase method = getRequestBase(urlstr, op, httpEntity);
        method.setHeader("Accept","application/json,*/*");
        if (httpEntity != null) {
            // HttpEntity httpEntity = new StringEntity(inStr, "UTF-8");
            ((HttpEntityEnclosingRequestBase)method).setEntity(httpEntity);
        }
        
        NetworkResponse resp = perform(httpHost, method, urlstr, 
            authKey, authUser, iafToken, keystoneToken, tfToken, authCookie, timeout, retry, null);
        
        try {
			String sql = String.format("insert into reparo_iaas_api_log (url, type, payload, response) values ('%s','%s','%s','%s')", urlstr, op==null?null:op.toString(), httpEntity==null?null:httpEntity.toString(), resp==null?null:resp.toString());            		
			DBAccess.updateNewDB2(sql);
    	}catch(Exception ignore) {}
        
        if (resp == null) {
            return false;
        }
        if (resp.getStatusCode() != HttpStatus.SC_OK && 
            resp.getStatusCode() != HttpStatus.SC_ACCEPTED) {
            LOG.INFO(NetworkUtil.class, "Query failure [" +
                resp.getStatusCode() + "] " + urlstr);
            return false;
        }
        return true;
    }

    private static NetworkResponse perform(final HttpHost httpHost, 
        final HttpRequestBase method, final String urlstr, 
        final String authKey, final String authUser,
        final String iafToken, String keystoneToken, String tfToken,
        final String authCookie, int timeout, boolean retry, HashMap<String,String> headerHashMap) throws Exception {
        final CustomHttpClient client = getHttpClient(timeout, retry);
        try {
            if (authKey != null) {
                method.setHeader("Authorization", "Basic " + authKey);
            }
            if (authUser != null) {
                method.setHeader("X-EBAY-SOA-SECURITY-USERID", authUser);
            }
            if (tfToken != null) {
                method.setHeader("X-EBAY-TF-AUTHORIZATION", tfToken);
            }
            if (keystoneToken != null) {
                method.setHeader("X-Auth-Token", keystoneToken);
            }
            if (iafToken != null) {
                method.setHeader("Authorization", "IAF "+iafToken);
                method.setHeader("X-EBAY-SOA-SECURITY-IAFTOKEN", iafToken);
            }
           
            if (headerHashMap != null) {
                for (Map.Entry<String, String> entry : headerHashMap.entrySet()) {
                    String key = entry.getKey();
                    String value = entry.getValue();
                    method.setHeader(key, value);
                }
            }

            HttpResponse response;
            if (authCookie != null) {
                // Manually set the cookie and ignore the cookie policy
                final HttpParams params = client.getParams();
                HttpClientParams.setCookiePolicy(params, CookiePolicy.IGNORE_COOKIES);
                method.setHeader("Cookie", LoginUtil.AUTH_COOKIE_NAME + "=" + authCookie);
            }
            //use reverseproxy for sddz url
            if(StringUtils.containsIgnoreCase(urlstr, ".sddz.") && !PaasContext.isDev()) {
            	try {
	            	String HTTP_PROXY_SERVER=PaasContext.getProperty("reverse.proxy.http.server","");
	                int HTTP_PROXY_PORT=PaasContext.getIntProperty("reverse.proxy.http.port",80);
	                if(StringUtils.isNotBlank(HTTP_PROXY_SERVER)) {
		            	HttpHost proxy = new HttpHost(HTTP_PROXY_SERVER, HTTP_PROXY_PORT);
		                client.getParams().setParameter(ConnRoutePNames.DEFAULT_PROXY, proxy);
		                LOG.INFO(NetworkUtil.class, String.format("set reverse proxy %s:%s for sddz %s", HTTP_PROXY_SERVER,HTTP_PROXY_PORT, urlstr));
		                String tfToken2 = DefaultPerfromRequest.getTrustFabricToken();
		                method.addHeader("Proxy-Authorization", "Bearer "+tfToken2);		                
	                }
            	}catch(Exception ignore) {}
            }
            response = execute(client, httpHost, method, timeout);
            if (response == null) {
                LOG.DEBUG(NetworkUtil.class, "Query timed out: " + urlstr);
                return null;
            }
            
            String body = null;
            HttpEntity respEntity = null;
            try {
                respEntity = response.getEntity();
                if (respEntity == null) {
                    // 204 response: No content
                    if (response.getStatusLine().getStatusCode() != HttpStatus.SC_NO_CONTENT) {
                        LOG.INFO(NetworkUtil.class, "Query failure [" +
                            response.getStatusLine().getStatusCode() + "] no response " + urlstr);
                    }
                    return new NetworkResponse(response.getStatusLine().getStatusCode(), null);
                }
                body = EntityUtils.toString(respEntity, "UTF-8");
            } finally {
                if (respEntity != null) {
                    try {
                        EntityUtils.consume(respEntity);
                    } catch (Exception ioe) {
                        //ignore
                    }
                }
            }
            return new NetworkResponse(response.getStatusLine().getStatusCode(), body);
        } finally {
            client.cleanup();
        }
    }

	public static NetworkResponse performPBC(String urlstr, final HttpEntity httpEntity, OpType op, int timeout,
			boolean retry) throws Exception {

		final HttpHost httpHost = getHost(new URL(urlstr));
		HttpRequestBase method = getRequestBase(urlstr, op, httpEntity);
		method.setHeader("Accept", "application/json,*/*");
		method.setHeader("X-eBay-Signed", PBCJwtService.instance().generateToken());
		if (httpEntity != null) {
			((HttpEntityEnclosingRequestBase) method).setEntity(httpEntity);
		}

		return perform(httpHost, method, urlstr, null, null, null, null, null, null, timeout, retry, null);
	}
	
	public static NetworkResponse performAxiom(String urlstr, final HttpEntity httpEntity, OpType op, int timeout,
			boolean retry) throws Exception {

		final HttpHost httpHost = getHost(new URL(urlstr));
		HttpRequestBase method = getRequestBase(urlstr, op, httpEntity);
		method.setHeader("Accept", "application/json,*/*");
		method.setHeader("X-eBay-Signed", AxiomJwtService.instance().generateToken());
		if (httpEntity != null) {
			((HttpEntityEnclosingRequestBase) method).setEntity(httpEntity);
		}

		return perform(httpHost, method, urlstr, null, null, null, null, null, null, timeout, retry, null);
	}

    private static NetworkResponse performPAASCall(final HttpHost httpHost, 
            final HttpRequestBase method, final String urlstr, 
            final String authKey, final String authUser,
            final String iafToken, final String keystoneToken, final String tfToken, final String authCookie, 
            int timeout, boolean retry, HashMap<String,String> headerHashMap) throws Exception {
            final CustomHttpClient client = getHttpClient(timeout, retry);
            try {
                if (authKey != null) {
                    method.setHeader("Authorization", "Basic " + authKey);
                }
                if (authUser != null) {
                    method.setHeader("X-EBAY-SOA-SECURITY-USERID", authUser);
                }
                if (iafToken != null) {                   
                    method.setHeader("Authorization", "IAF "+iafToken);
                    method.setHeader("X-EBAY-SOA-SECURITY-IAFTOKEN", iafToken);
                }
                if (keystoneToken != null) {
                    method.setHeader("X-Auth-Token", keystoneToken);
                }
                if (tfToken != null) {
                    method.setHeader("X-EBAY-TF-AUTHORIZATION", tfToken);
                }
                if (headerHashMap != null) {
                    for (Map.Entry<String, String> entry : headerHashMap.entrySet()) {
                        String key = entry.getKey();
                        String value = entry.getValue();
                        method.setHeader(key, value);
                    }
                }

                HttpResponse response;
                if (authCookie != null) {
                    // Manually set the cookie and ignore the cookie policy
                    final HttpParams params = client.getParams();
                    HttpClientParams.setCookiePolicy(params, CookiePolicy.IGNORE_COOKIES);
                    method.setHeader("Cookie", LoginUtil.AUTH_COOKIE_NAME + "=" + authCookie);
                }
                
                //use reverseproxy for sddz url
                if(StringUtils.containsIgnoreCase(urlstr, ".sddz.") && !PaasContext.isDev()) {
                	try {
    	            	String HTTP_PROXY_SERVER=PaasContext.getProperty("reverse.proxy.http.server","");
    	                int HTTP_PROXY_PORT=PaasContext.getIntProperty("reverse.proxy.http.port",80);
    	                if(StringUtils.isNotBlank(HTTP_PROXY_SERVER)) {
    		            	HttpHost proxy = new HttpHost(HTTP_PROXY_SERVER, HTTP_PROXY_PORT);
    		                client.getParams().setParameter(ConnRoutePNames.DEFAULT_PROXY, proxy);
    		                LOG.INFO(NetworkUtil.class, String.format("set reverse proxy %s:%s for sddz %s", HTTP_PROXY_SERVER,HTTP_PROXY_PORT, urlstr));
    		                String tfToken2 = DefaultPerfromRequest.getTrustFabricToken();
    		                method.addHeader("Proxy-Authorization", "Bearer "+tfToken2);		                
    	                }
                	}catch(Exception ignore) {}
                }
                response = execute(client, httpHost, method, timeout);
                if (response == null) {
                    LOG.DEBUG(NetworkUtil.class, "Query timed out: " + urlstr);
                    return null;
                }
                
                String body = null;
                HttpEntity respEntity = null;
                try {
                    respEntity = response.getEntity();
                    if (respEntity == null) {
                        // 204 response: No content
                        if (response.getStatusLine().getStatusCode() != HttpStatus.SC_NO_CONTENT) {
                            LOG.INFO(NetworkUtil.class, "Query failure [" +
                                response.getStatusLine().getStatusCode() + "] no response " + urlstr);
                        }
                        return new NetworkResponse(response.getStatusLine().getStatusCode(), null);
                    }
                    body = EntityUtils.toString(respEntity, "UTF-8");
                } finally {
                    if (respEntity != null) {
                        try {
                            EntityUtils.consume(respEntity);
                        } catch (Exception ioe) {
                            //ignore
                        }
                    }
                }
                return new NetworkResponse(response.getStatusLine().getStatusCode(), body);
            } finally {
                client.cleanup();
            }
        }
    
    public static boolean performJira(String urlstr, final HttpEntity httpEntity,
            OpType op, String authKey, String authUser, String iafToken, 
            String authCookie, int timeout, boolean retry) throws Exception {

        final HttpHost httpHost = getHost(new URL(urlstr));
        HttpRequestBase method = getRequestBase(urlstr, op, httpEntity);
        method.setHeader("Accept","application/json,*/*");
        
        /*
        String verificationcode = PaasContext.getProperty("jira.oauth.verificationcode");
		String assessToken = PaasContext.getProperty("jira.oauth.accesskey");
		String privateKey = PaasContext.getProperty("jira.oauth.privatekey");
		String consumerKey = PaasContext.getProperty("jira.oauth.consumerkey");
		String oauth_auth = FinderJIRAOAuthHelper.getOAuthAuthorizationHeader(op.toString(), urlstr,
				privateKey, assessToken, verificationcode, consumerKey);
		method.setHeader("Authorization", oauth_auth);
		*/
		method.setHeader("Authorization", "Bearer " + PaasContext.getProperty("jira.access.token"));
		
        if (httpEntity != null) {
            ((HttpEntityEnclosingRequestBase)method).setEntity(httpEntity);
        }
        
        NetworkResponse resp = perform(httpHost, method, urlstr, 
            null, null, null, null, null, authCookie, timeout, retry, null);
        if (resp == null) {
            return false;
        }
        if (resp.getStatusCode() != HttpStatus.SC_NO_CONTENT) {
            LOG.INFO(NetworkUtil.class, "Query failure [" +
                resp.getStatusCode() + "] " + urlstr + ", " + resp.getBody());
            return false;
        }
   
        return true;
    }

    public static NetworkResponse performJiraGet(String urlstr, int timeout) throws Exception {
        return performJiraRequest(urlstr, OpType.GET, null, timeout, true);
    }

    public static NetworkResponse performJiraRequest(String urlstr, OpType op, final HttpEntity httpEntity,
            int timeout, boolean retry) throws Exception {
        final HttpHost httpHost = getHost(new URL(urlstr));
        HttpRequestBase method = getRequestBase(urlstr, op, httpEntity);
        method.setHeader("Accept", "application/json");
        method.setHeader("Authorization", "Bearer " + PaasContext.getProperty("jira.access.token"));
        if (httpEntity != null) {
            ((HttpEntityEnclosingRequestBase)method).setEntity(httpEntity);
        }
        return perform(httpHost, method, urlstr,
            null, null, null, null, null, null, timeout, retry, null);
    }
    
    public static NetworkResponse performForeman(String urlstr, final HttpEntity httpEntity,
            OpType op, String authKey, int timeout, boolean retry) throws Exception {
        final HttpHost httpHost = getHost(new URL(urlstr));
        HttpRequestBase method = getRequestBase(urlstr, op, httpEntity);
        method.setHeader("Accept","application/json,*/*");
        if (httpEntity != null) {
            ((HttpEntityEnclosingRequestBase)method).setEntity(httpEntity);
        }
        
        NetworkResponse resp = perform(httpHost, method, urlstr, 
            authKey, null, null, null, null, null, timeout, retry, null);
        if (resp == null) {
            return null;
        }
        if (resp.getStatusCode() != HttpStatus.SC_OK) {
            LOG.INFO(NetworkUtil.class, "Query failure [" +
                resp.getStatusCode() + "] " + urlstr);
            return null;
        }
   
        return resp;
    }
    
    public static NetworkResponse performPaas(String urlstr, final HttpEntity httpEntity,
        OpType op, String authKey, String authUser, String iafToken, String keystoneToken, String tfToken, String authCookie,
        int timeout, HashMap<String,String> headerHashMap) throws Exception {
        NetworkResponse resp = null;
        final HttpHost httpHost = getHost(new URL(urlstr));
        HttpRequestBase method = getRequestBase(urlstr, op, httpEntity);
        method.setHeader("Accept","application/json,*/*");
        method.setHeader("CMS_WRITE","true");
        if (httpEntity != null) {
            // HttpEntity httpEntity = new StringEntity(inStr, "UTF-8");
            ((HttpEntityEnclosingRequestBase)method).setEntity(httpEntity);
        }
        return performPAASCall(httpHost, method, urlstr, 
            authKey, authUser, iafToken, keystoneToken, tfToken, authCookie, timeout, true, headerHashMap); 
    }
    
    
    public static NetworkResponse performPaas(String urlstr, final HttpEntity httpEntity,
            OpType op, String authKey, String authUser, String iafToken, String keystoneToken, String authCookie,
            int timeout, HashMap<String,String> headerHashMap) throws Exception {
            NetworkResponse resp = null;
            final HttpHost httpHost = getHost(new URL(urlstr));
            HttpRequestBase method = getRequestBase(urlstr, op, httpEntity);
            method.setHeader("Accept","application/json,*/*");
            method.setHeader("CMS_WRITE","true");
            if (httpEntity != null) {
                // HttpEntity httpEntity = new StringEntity(inStr, "UTF-8");
                ((HttpEntityEnclosingRequestBase)method).setEntity(httpEntity);
            }
            return performPAASCall(httpHost, method, urlstr, 
                authKey, authUser, iafToken, keystoneToken, null, authCookie, timeout, true, headerHashMap); 
        }
    
    
    
    /**
     * wrapper to call unds api
    **/
 
    public static NetworkResponse performUDNS(String urlstr, final HttpEntity httpEntity,
            OpType op, String authKey, String authUser, String iafToken, String keystoneToken, String tfToken, String authCookie,
            int timeout, HashMap<String,String> headerHashMap) throws Exception {
//            NetworkResponse resp = null;
//            final HttpHost httpHost = getHost(new URL(urlstr));
//            HttpRequestBase method = getRequestBase(urlstr, op, httpEntity);
//            method.setHeader("Accept","application/json,*/*");
//            method.setHeader("CMS_WRITE","False");
//            if (httpEntity != null) {
//                // HttpEntity httpEntity = new StringEntity(inStr, "UTF-8");
//                ((HttpEntityEnclosingRequestBase)method).setEntity(httpEntity);
//            }
//            return performPAASCall(httpHost, method, urlstr, 
//                authKey, authUser, iafToken, keystoneToken, authCookie, timeout, true, headerHashMap); 
            return performPaas(urlstr,httpEntity,op,authKey,authUser,iafToken,keystoneToken,tfToken,authCookie,timeout,headerHashMap);
     }
    
    public static NetworkResponse performCMPaas(final String urlstr,  final HttpEntity httpEntity,
    		OpType op, final String sessionId, int timeout, boolean retry, HashMap<String, String> headerHashMap) throws Exception {
            final CustomHttpClient client = getHttpClient(timeout, retry);
            final HttpHost httpHost = getHost(new URL(urlstr));
            HttpRequestBase method = getRequestBase(urlstr, op, httpEntity);
            if (httpEntity != null) {
                ((HttpEntityEnclosingRequestBase)method).setEntity(httpEntity);
            }
            
            try {
            	String tfToken = null;
        		try {    			
        			TrustFabricClient tfClient = TrustFabricClientFactory.getInstance();
        			if (tfClient.isTokenAvailable()) {
        				tfToken = tfClient.getTokenWithBearerPrefix("zebraprod");					
        				LOG.INFO(LbmsManager.class, "zebraprod tf token is "+tfToken);
        			} else {
        				LOG.INFO(LbmsManager.class, "zebraprod tf token is unavailable");
        			}
        		} catch (Exception e) {
        			LOG.ERROR(e, "get zebraprod tf token error>>>"+e.getMessage());
        		}
        		
        		if (StringUtils.isNotBlank(tfToken)) {
                	method.setHeader("X-EBAY-TF-AUTHORIZATION", tfToken);
        		}
                
                if (sessionId != null) {
                	method.setHeader("X-EBAY-SOA-SECURITY-SESSIONID", sessionId);
                	method.setHeader("Authorization", sessionId);
                	method.setHeader("X-PaaS-SessionId",sessionId);
                }
                
                if (headerHashMap != null) {
                    for (Map.Entry<String, String> entry : headerHashMap.entrySet()) {
                        String key = entry.getKey();
                        String value = entry.getValue();
                        method.setHeader(key, value);
                   }
                }

                HttpResponse response;
                response = execute(client, httpHost, method, timeout);
                if (response == null) {
                    LOG.DEBUG(NetworkUtil.class, "Query timed out: " + urlstr);
                    return null;
                }
                
                String body = null;
                HttpEntity respEntity = null;
                try {
                    respEntity = response.getEntity();
                    if (respEntity == null) {
                        // 204 response: No content
                        if (response.getStatusLine().getStatusCode() != HttpStatus.SC_NO_CONTENT) {
                            LOG.INFO(NetworkUtil.class, "Query failure [" +
                                response.getStatusLine().getStatusCode() + "] no response " + urlstr);
                        }
                        return new NetworkResponse(response.getStatusLine().getStatusCode(), null);
                    }
                    body = EntityUtils.toString(respEntity, "UTF-8");
                } finally {
                    if (respEntity != null) {
                        try {
                            EntityUtils.consume(respEntity);
                        } catch (Exception ioe) {
                            //ignore
                        }
                    }
                }
                return new NetworkResponse(response.getStatusLine().getStatusCode(), body);
            } finally {
                client.cleanup();
            }
        }
    
    
    public static HttpResponse performNosPost(final String url, 
            String apiKey, String body, boolean retry) throws Exception {    	
		CustomHttpClient client = null;
    	try{				
	    	client = NetworkUtil.getHttpClient(NetworkUtil.DATA_TIMEOUT, false);			    	
	        HttpPost nRequest = new HttpPost(url);
	        StringEntity params =new StringEntity(body);			        
	        nRequest.addHeader("content-type", "application/json");			        	        
	        nRequest.addHeader("X-API-KEY", apiKey);
	        nRequest.setEntity(params);
	        HttpResponse resp = client.execute(nRequest); 
	        return resp;		        						        
    	}catch (Exception e) {
			LOG.ERROR(NetworkUtil.class, "Nos Post request failed for "+url+" : "+e.getMessage());			
		}finally {
    		if (client != null) {
				try {
					client.cleanup();
				} catch (Exception ioe) {}
			}
    	}					
		return null;
    }
    
    
    public static NetworkResponse performCMPaasAuth(final String urlstr, 
            String password, int timeout, boolean retry) throws Exception {
        StringEntity httpEntity = null; 
        String request = "password="+password;
        httpEntity = new StringEntity(request, "UTF-8");        
        httpEntity.setContentType("application/x-www-form-urlencoded");            
     
        final CustomHttpClient client = getHttpClient(timeout, retry);
        final HttpHost httpHost = getHost(new URL(urlstr));
        HttpRequestBase method = getRequestBase(urlstr, OpType.POST, null);
        
        String tfToken = null;
		try {    			
			TrustFabricClient tfClient = TrustFabricClientFactory.getInstance();
			if (tfClient.isTokenAvailable()) {
				tfToken = tfClient.getTokenWithBearerPrefix("zebraprod");					
				LOG.INFO(LbmsManager.class, "zebraprod tf token is "+tfToken);
			} else {
				LOG.INFO(LbmsManager.class, "zebraprod tf token is unavailable");
			}
		} catch (Exception e) {
			LOG.ERROR(e, "get zebraprod tf token error>>>"+e.getMessage());
		}
		
		if(StringUtils.isNotBlank(tfToken)) {
			method.setHeader("X-EBAY-TF-AUTHORIZATION",tfToken);
		}
		
        if (password != null) {
            method.setHeader("Authorization", password);
            method.setHeader("password",password);            
        }
        if (httpEntity != null) {
            ((HttpEntityEnclosingRequestBase)method).setEntity(httpEntity);
        }
        
        try {
            HttpResponse response;
            response = execute(client, httpHost, method, timeout);
            if (response == null) {
                LOG.DEBUG(NetworkUtil.class, "Query timed out: " + urlstr);
                return null;
            }
            
            String body = null;
            HttpEntity respEntity = null;
            try {
                respEntity = response.getEntity();
                if (respEntity == null) {
                    // 204 response: No content
                    if (response.getStatusLine().getStatusCode() != HttpStatus.SC_NO_CONTENT) {
                        LOG.INFO(NetworkUtil.class, "Query failure [" +
                            response.getStatusLine().getStatusCode() + "] no response " + urlstr);
                    }
                    return new NetworkResponse(response.getStatusLine().getStatusCode(), null);
                }
                body = EntityUtils.toString(respEntity, "UTF-8");
            } finally {
                if (respEntity != null) {
                    try {
                        EntityUtils.consume(respEntity);
                    } catch (Exception ioe) {
                        //ignore
                    }
                }
            }
            return new NetworkResponse(response.getStatusLine().getStatusCode(), body);
        } finally {
            client.cleanup();
        }
    }

    
    public static NetworkResponse performZabbix(String urlstr, final HttpEntity httpEntity,
        OpType op, int timeout) throws Exception {
        NetworkResponse resp = null;
        final HttpHost httpHost = getHost(new URL(urlstr));
        HttpRequestBase method = getRequestBase(urlstr, op, httpEntity);
        method.setHeader("Accept","application/json,*/*");
        if (httpEntity != null) {
            ((HttpEntityEnclosingRequestBase)method).setEntity(httpEntity);
        }
        HashMap<String,String> headers = new HashMap<String,String>();
        headers.put("Content-Type", "application/json-rpc");
        return perform(httpHost, method, urlstr, 
            null, null, null, null, null, null, timeout, true, headers); 
    }
    
    public static NetworkResponse performPhantom(String urlstr, final HttpEntity httpEntity,
            OpType op, String authkey, int timeout) throws Exception {
            NetworkResponse resp = null;
            final HttpHost httpHost = getHost(new URL(urlstr));
            HttpRequestBase method = getRequestBase(urlstr, op, httpEntity);
            method.setHeader("Accept","application/json,*/*");
            if (authkey != null) {
                method.setHeader("Authorization", authkey);
            }
            if (httpEntity != null) {
                ((HttpEntityEnclosingRequestBase)method).setEntity(httpEntity);
            }           
            HashMap<String,String> headers = new HashMap<String,String>();
            headers.put("Content-Type", "application/json");
            return perform(httpHost, method, urlstr, 
                null, null, null, null, null, null, timeout, true, headers); 
        }

    public static NetworkResponse performDeleteWithBody(String urlstr, final String body, final Map<String,String> headers, int timeout) throws Exception{
        NetworkResponse resp = null;
        final HttpHost httpHost = getHost(new URL(urlstr));
        HttpEntity bodyEntity = new StringEntity(body);
        HttpRequestBase method = getRequestBase(urlstr, OpType.DELETE, bodyEntity);
        for(Map.Entry<String,String> header : headers.entrySet()){
            method.setHeader(header.getKey(),header.getValue());
        }
        ((HttpEntityEnclosingRequestBase)method).setEntity(bodyEntity);
        HashMap<String,String> headerMap = new HashMap<>();
        headerMap.putAll(headers);
        return perform(httpHost, method, urlstr,
                null, null, null, null, null, null, timeout, true, headerMap);
    }

    public static NetworkResponse performDocker(URL url, final HttpEntity httpEntity,
        OpType op, int timeout, HashMap<String,String> headerHashMap) throws Exception {
        String authKey = new String(Base64.encodeBase64((
            PaasContext.getProperty("docker.username", "portus") + ":" + 
            PaasContext.getProperty("docker.password", "hogwarts")).getBytes()));
        NetworkResponse resp = null;
        final HttpHost httpHost = getHost(url);
        final String urlstr = toUrl(url);
        HttpRequestBase method = getRequestBase(urlstr, op, httpEntity);
        method.setHeader("Accept","application/json,*/*");
        if (httpEntity != null) {
            ((HttpEntityEnclosingRequestBase)method).setEntity(httpEntity);
        }
        return perform(httpHost, method, urlstr, 
            authKey, null, null, null, null, null, timeout, true, headerHashMap); 
    }

    public static boolean download(String urlstr, File f, int timeout, String authCookie, String keystoneToken) throws Exception {
        return download(urlstr, f, timeout, authCookie, keystoneToken, null);
    }

    public static boolean download(String urlstr, File f, int timeout, String authCookie,
            String keystoneToken, String tfToken) throws Exception {

        final CustomHttpClient client = getHttpClient(timeout, true);
        final HttpHost httpHost = getHost(new URL(urlstr));
        HttpRequestBase method = getRequestBase(urlstr, OpType.GET, null);
        method.setHeader("Accept","application/json,*/*");
        setAuthCookie(client,method,authCookie);
        setKeystoneTokenHeader(client,method,keystoneToken);
        if (tfToken != null) {
            method.setHeader("X-EBAY-TF-AUTHORIZATION", tfToken);
        }
       
        
        try {
            HttpResponse response = execute(client, httpHost, method, timeout);
            if (response == null) {
                LOG.DEBUG(NetworkUtil.class, "Query timed out: " + urlstr);
                return false;
            }

            if (response.getStatusLine().getStatusCode() != HttpStatus.SC_OK) {
                LOG.INFO(NetworkUtil.class, "Query failure [" +
                    response.getStatusLine().getStatusCode() + "] " + urlstr);
                return false;
            }

            BufferedHttpEntity respEntity = null;
            InputStream is = null;
            FileOutputStream fos = null;
            try {
                respEntity = new BufferedHttpEntity(response.getEntity());
                if (respEntity == null) {
                    LOG.INFO(NetworkUtil.class, "Query failure [" +
                        response.getStatusLine().getStatusCode() + "] no response " + urlstr);
                    return false;
                }

                is = respEntity.getContent();
                fos = new FileOutputStream(f);
                byte[] buffer = new byte[1024];
                int length;
                while ((length = is.read(buffer))>0){
                    fos.write(buffer, 0, length);
                }

            } finally {
                if (respEntity != null) {
                    try {
                        EntityUtils.consume(respEntity);
                    } catch (Exception ioe) {
                        LOG.DEBUG(NetworkUtil.class, ioe, 
                            "Failure consuming entity on download");
                    }
                }
                try {
                    if (fos != null) {
                        fos.flush();
                        fos.close();
                    }
                    if (is != null) {
                        is.close();
                    }
                } catch (Exception foe) {
                    LOG.DEBUG(NetworkUtil.class, foe, 
                        "Failure closing file on download");
                }
            }
        } finally {
            client.cleanup();
        }

        return true;
    }
    
    private static void setKeystoneTokenHeader(CustomHttpClient client,
			HttpRequestBase method, String keystoneToken) {
    	 if (keystoneToken != null) {
             method.setHeader("X-Auth-Token", keystoneToken);
         }
		
	}

	private static void setAuthCookie(CustomHttpClient client, HttpRequestBase method,String authCookie) {
    	if (authCookie != null) {
    		// Manually set the cookie and ignore the cookie policy
    		final HttpParams params = client.getParams();
    		HttpClientParams.setCookiePolicy(params, CookiePolicy.IGNORE_COOKIES);
    		method.setHeader("Cookie", LoginUtil.AUTH_COOKIE_NAME + "=" + authCookie);
    	}
    }

	// Used by StateHub Client
    public static String web(URL url, final HttpEntity httpEntity, OpType op,
        String authKey, String authUser, String iafToken, String keystoneToken, String authCookie,
        int timeout, boolean agentCall) throws Exception {
		return web(url, httpEntity, op, authKey, authUser, iafToken, keystoneToken, null,
				authCookie, timeout, agentCall);
	}

    public static String web(URL url, final HttpEntity httpEntity, OpType op,
        String authKey, String authUser, String iafToken, String keystoneToken, String tfToken,
        String authCookie, int timeout, boolean agentCall) throws Exception {
    	CustomHttpClient client = null;
    	if (agentCall) {
    		client = getAgentClient(timeout, true);
    	} else {
    		client = getHttpClient(timeout, true);
    	}
        try {
            final HttpHost httpHost = getHost(url);
            final String urlstr = toFullUrl(url).replaceAll("\\+", "%20");
            HttpRequestBase method = getRequestBase(urlstr, op, httpEntity);
            if (httpEntity != null) {
                // HttpEntity httpEntity = new StringEntity(inStr, "UTF-8");
                ((HttpEntityEnclosingRequestBase)method).setEntity(httpEntity);
            }

            if (authKey != null) {
                method.setHeader("Authorization", "Basic " + authKey);
            }
            if (authUser != null) {
                method.setHeader("X-EBAY-SOA-SECURITY-USERID", authUser);
            }
            if (iafToken != null) {
                method.setHeader("X-EBAY-SOA-SECURITY-IAFTOKEN", iafToken);
            }
            if (keystoneToken != null) {
                method.setHeader("X-Auth-Token", keystoneToken);
            }
            if (tfToken != null) {
                method.setHeader("X-EBAY-TF-AUTHORIZATION", tfToken);
            }

            HttpResponse response;
            if (authCookie != null) {
                // Manually set the cookie and ignore the cookie policy
                final HttpParams params = client.getParams();
                HttpClientParams.setCookiePolicy(params, CookiePolicy.IGNORE_COOKIES);
                method.setHeader("Cookie", LoginUtil.AUTH_COOKIE_NAME + "=" + authCookie);
            }
            response = execute(client, httpHost, method, timeout);
            if (response == null) {
                LOG.DEBUG(NetworkUtil.class, "Query timed out: " + urlstr);
                return null;
            }

            HttpEntity respEntity = null;
            try {
                respEntity = response.getEntity();
                if (respEntity == null) {
                    LOG.INFO(NetworkUtil.class, "Query failure [" +
                        response.getStatusLine().getStatusCode() + "] no response " + urlstr);
                    return null;
                }
                return EntityUtils.toString(respEntity, "UTF-8");
            } finally {
                if (respEntity != null) {
                    try {
                        EntityUtils.consume(respEntity);
                    } catch (Exception ioe) {
                        //ignore
                    }
                }
            }
        } finally {
            client.cleanup();
        }
    }

    public static class NetworkResponse {
        private final int m_statusCode;
        private final String m_body;

        public NetworkResponse(int statusCode, final String body) {
            m_statusCode = statusCode;
            m_body = body;
        }

        public int getStatusCode() {
            return m_statusCode;
        }
        public String getBody() {
            return m_body;
        }
    }
    
    public static String getCIDR(String subnet) {
    	try {
    		String[] ipmask = subnet.split("\\:");
    		String ipaddress = ipmask[0];
	    	String subnetmask = ipmask[1].replace(":", "");
    		SubnetUtils utils = new SubnetUtils(ipaddress, subnetmask);
    		return utils.getInfo().getCidrSignature();
    	} catch (Exception e) {
    		LOG.ERROR(NetDbServer.class, "Failure converting subnet to CIDR");
    	}
	    return subnet;
    }
    
    public boolean validCIDRNotation(String subnet) {
    	try {
    		new SubnetUtils(subnet);
    		return true;
    	} catch (Exception e) {
    		LOG.ERROR(NetworkUtil.class, "Subnet is not i CIDR notation - " + subnet);
    	}
    	return false;
    }


    public static String getRestAPI(String url, Map<String, String> header) throws Exception {
        // NULL parameters.
        String authKey = null;
        String authUser = null;
        String iafToken = null;
        String keystoneToken = null;
        String authCookie = null;

        // send out get request.
        // No body here.
        LOG.DEBUG(NetworkUtil.class, "Begin to create null body.");
        StringEntity httpEntity = null;

        // setup the headers.
        LOG.DEBUG(NetworkUtil.class, "Begin to create headers");
        HttpRequestBase method = getRequestBase(url, OpType.GET, httpEntity);

        for (Map.Entry<String, String> entry : header.entrySet()) {
            String key = entry.getKey();
            String val = entry.getValue();
            method.setHeader(key, val);
        }

        LOG.DEBUG(NetworkUtil.class, "Set headers over.");
        LOG.DEBUG(NetworkUtil.class, "Begin to access url = " + url);

        final HttpHost httpHost = getHost(new URL(url));

        int retryTimes = 5;
        try {
            retryTimes = java.lang.Integer.parseInt(PaasContext.getProperty("nova.api.retries", "5"));
        } catch (Exception e) {
            LOG.DEBUG(NetworkUtil.class, "nova.api.retries error = " + e.getMessage());
        }

        for (int i = 0; i < retryTimes; ++i) {

            LOG.DEBUG(NetworkUtil.class, "Begin to send out request.");
            NetworkResponse resp = perform(httpHost, method, url,
                    authKey, authUser, iafToken, keystoneToken, null, authCookie, NOVA_TIMEOUT, true, null);
            LOG.DEBUG(NetworkUtil.class, "Get request over.");

            // if failed, retry.
            if (resp == null) {
                LOG.WARN(NetworkUtil.class, "rest api post failed retry in " + i + "times");
                continue;
            }
            // if failed, retry
            if (resp.getStatusCode() != HttpStatus.SC_OK &&
                    resp.getStatusCode() != HttpStatus.SC_MULTIPLE_CHOICES &&
                    resp.getStatusCode() != HttpStatus.SC_ACCEPTED) {
                LOG.INFO(NetworkUtil.class, "Query failure [" +
                        resp.getStatusCode() + "] " + url);
                LOG.INFO(NetworkUtil.class, "Failed response:" + (resp == null ? "" : resp.getBody()));
                LOG.DEBUG(NetworkUtil.class, "Get failed response.");

                LOG.DEBUG(NetworkUtil.class, NetworkUtil.class + "Query failure [" +
                        resp.getStatusCode() + "] " + url);
                LOG.DEBUG(NetworkUtil.class, NetworkUtil.class + "Failed response:" + (resp == null ? "" : resp.getBody()));
                LOG.WARN(NetworkUtil.class, "rest api post failed retry in " + i + "times");
                continue;
            }
            // if success, return the response.body.
            return resp.getBody();
        }
        return null;
    }
    
    public static NetworkResponse getRestAPIResponse(String url, Map<String, String> header) throws Exception {
        // NULL parameters.
        String authKey = null;
        String authUser = null;
        String iafToken = null;
        String keystoneToken = null;
        String authCookie = null;

        // send out get request.
        // No body here.
        LOG.DEBUG(NetworkUtil.class, "Begin to create null body.");
        StringEntity httpEntity = null;

        // setup the headers.
        LOG.DEBUG(NetworkUtil.class, "Begin to create headers");
        HttpRequestBase method = getRequestBase(url, OpType.GET, httpEntity);

        for (Map.Entry<String, String> entry : header.entrySet()) {
            String key = entry.getKey();
            String val = entry.getValue();
            method.setHeader(key, val);
        }

        LOG.DEBUG(NetworkUtil.class, "Set headers over.");
        LOG.DEBUG(NetworkUtil.class, "Begin to access url = " + url);

        final HttpHost httpHost = getHost(new URL(url));

        int retryTimes = 5;
        try {
            retryTimes = java.lang.Integer.parseInt(PaasContext.getProperty("nova.api.retries", "5"));
        } catch (Exception e) {
            LOG.DEBUG(NetworkUtil.class, "nova.api.retries error = " + e.getMessage());
        }

        for (int i = 0; i < retryTimes; ++i) {

            LOG.DEBUG(NetworkUtil.class, "Begin to send out request.");
            NetworkResponse resp = perform(httpHost, method, url,
                    authKey, authUser, iafToken, keystoneToken, null, authCookie, NOVA_TIMEOUT, true, null);
            LOG.DEBUG(NetworkUtil.class, "Get request over.");

            // if failed, retry.
            if (resp == null) {
                LOG.WARN(NetworkUtil.class, "rest api post failed retry in " + i + "times");
                continue;
            }
            LOG.DEBUG(NetworkUtil.class, "Get response " + resp.getStatusCode() + ": " + resp.getBody());
            // if success, return the response.body.
            return resp;
        }
        return null;
    }

    /**
     * This function is used to send POST rest api request.
     * @param url the rest api url address.
     * @param header Here use map<string,string>.
     *  Here is an example.
     *	Map<String, String> headers = new HashMap<String, String>();
	 *	headers.put("Accept", "application/json");
 	 *	headers.put("Content-Type", "application/json");
	 *	headers.put("X-Auth-Token", m_token);
     * @param body body should be string convert from JSONObject.
     *  Here is an example.
     *  String body = "{\"evacuate\":{\"onSharedStorage\":true}}";
	 *	JSONObject jsonBody = JSONObject.fromObject(body);
     *  body = jsonBody.toString();
     * @return Response body in string.
     * @throws Exception
     */
    public static NetworkResponse postRestAPIResponse(String url, Map<String, String> header, String body) throws Exception {
        // NULL parameters.
        String authKey = null;
        String authUser = null;
        String iafToken = null;
        String keystoneToken = null;
        String authCookie = null;

        StringEntity httpEntity = new StringEntity(body);
        // setup the headers.
        HttpRequestBase method = getRequestBase(url, OpType.POST, httpEntity);
        for (Map.Entry<String, String> entry : header.entrySet()) {
            String key = entry.getKey();
            String val = entry.getValue();
            method.setHeader(key, val);
        }

        if (httpEntity != null) {
            ((HttpEntityEnclosingRequestBase)method).setEntity(httpEntity);
        }

        final HttpHost httpHost = getHost(new URL(url));

        int retryTimes = 5;
        try {
            retryTimes = java.lang.Integer.parseInt(PaasContext.getProperty("nova.api.retries", "5"));
        } catch (Exception e) {
            LOG.DEBUG(NetworkUtil.class, "nova.api.retries error = " + e.getMessage());
        }

        NetworkResponse resp = null;
        for (int i = 0; i < retryTimes; ++i) {
            resp = perform(httpHost, method, url,
                    authKey, authUser, iafToken, keystoneToken, null, authCookie, NOVA_TIMEOUT, true, null);
            if (resp == null) {
                LOG.WARN(NetworkUtil.class, "rest api post failed retry in " + i + "times");
                continue;
            }
            if (resp.getStatusCode() != HttpStatus.SC_OK &&
                    resp.getStatusCode() != HttpStatus.SC_CREATED &&
                    resp.getStatusCode() != HttpStatus.SC_MULTIPLE_CHOICES &&
                    resp.getStatusCode() != HttpStatus.SC_ACCEPTED) {
                LOG.INFO(NetworkUtil.class, "Rest API with POST Query failure [" +
                        resp.getStatusCode() + "] " + url);
                LOG.INFO(NetworkUtil.class, "Failed response:" + (resp == null ? "" : resp.getBody()));
                LOG.WARN(NetworkUtil.class, "rest api post failed retry in " + i + "times");
                continue;
            }
            return resp;
        }

        return resp;
    }

    public static String postRestAPI(String url, Map<String, String> header, String body) throws Exception {
        NetworkResponse resp = postRestAPIResponse(url, header, body);
        // If failure, then return the failed information.
        if (resp != null) {
            return resp.getBody();
        }
        return null;
    }
    
    /**
     * perform cms batch query 
     */
    
    public static String performCMS(String urlstr, final HttpEntity httpEntity,
            OpType op, String authKey, String authUser, String iafToken, 
            String authCookie, int timeout, boolean retry,HashMap<String,String> headerHashMap,Map<String, String> queryParam) throws Exception{
    	
    	try {
    		String cmsUri = PaasContext.getProperty("cms.uri");
        	String baseQueryUrl = PaasContext.getProperty("cms.query.uri","/repositories/cmsdb/branches/main/query/");
    		String baseUrl = cmsUri+baseQueryUrl;
    		urlstr = URLEncoder.encode(urlstr,"utf-8");
    		urlstr = urlstr.replaceAll("\\+", "%20");
    		String queryUrl = baseUrl+urlstr;
    		if(null != queryParam){
    			String queryParamStr = "";
    			for(Map.Entry<String, String> param : queryParam.entrySet()){
    				String key = param.getKey();
    				String value = param.getValue();
    				queryParamStr+=key+"="+value+"&";
    				
    			}
    			if(StringUtils.isNotBlank(queryParamStr)){
    				queryParamStr = queryParamStr.substring(0,queryParamStr.lastIndexOf("&"));
    				queryParamStr = "?"+queryParamStr;
    				queryUrl+=queryParamStr;
    			}
    			
    		}
    		
    		if(null == headerHashMap || !headerHashMap.containsKey("Authorization")){
    			CMSManager manager = new CMSManager();
    			int retryGenerateAuthKey = 3;
    			String authkey = "";
    			while(retryGenerateAuthKey > 0){
    				authkey = manager.getAuth(CMSManager.AUTH_REPARO, 
    		                PaasContext.getProperty("cms.reparo.username"),
    		                PaasContext.getProperty("cms.reparo.password"));
    				if(StringUtils.isNotBlank(authkey)){
    					break;
    				}
    				retryGenerateAuthKey--;
    				Thread.sleep(3000);
    			}
    			if(null == headerHashMap){
    				headerHashMap = new HashMap<>();
    			}
                if(PaasContext.isDev() && "1".equals(PaasContext.getBuildId())) {
    				headerHashMap.put("Authorization", authkey);
    			}
    			
    		}
    		try {
    			LOG.INFO(NetworkUtil.class, String.format("set tftoken for performCMS"));
    			String tfToken = DefaultPerfromRequest.getTrustFabricToken();
    			headerHashMap.put("X-EBAY-TF-AUTHORIZATION", "Bearer "+tfToken);
    			headerHashMap.put("X-EBAY-CMS-ACCOUNT", PaasContext.getProperty("cms.reparo.username"));
    		}catch(Exception ignore) {}
    		
    		
    		
        	HttpHost httpHost = getHost(new URL(queryUrl));
            HttpRequestBase method = getRequestBase(queryUrl, op, httpEntity);
            method.setHeader("Accept","application/json,*/*");
            if (httpEntity != null) {
                ((HttpEntityEnclosingRequestBase)method).setEntity(httpEntity);
            }
            JsonArray result = new JsonArray();
            JsonParser parser = new JsonParser();
            while(true){
            	try {
            		NetworkResponse resp = perform(httpHost, method, queryUrl, 
                            authKey, authUser, iafToken, null, null, authCookie, timeout, retry, headerHashMap);
                        if (resp == null) {
                            break;
                        }
                        if (resp.getStatusCode() == HttpStatus.SC_OK ) {
                        	JsonObject tempResult = parser.parse(resp.getBody()).getAsJsonObject();
                        	LOG.DEBUG(NetworkUtil.class, "return num is :"+ tempResult.get("count")) ;
                        	result.addAll(tempResult.get("result").getAsJsonArray());
                        	if(tempResult.has("hasmore") && tempResult.get("hasmore").getAsBoolean()){
                        		LOG.INFO(NetworkUtil.class, "still has more data, continue");
                        		String nextUrl = tempResult.get("next").getAsJsonObject().get("url").getAsString();
                        		queryUrl = cmsUri + nextUrl;
                        		httpHost = getHost(new URL(queryUrl));
                        		method = getRequestBase(queryUrl, op, httpEntity);
                        		method.setHeader("Accept","application/json,*/*");
                        		if (httpEntity != null) {
                                    ((HttpEntityEnclosingRequestBase)method).setEntity(httpEntity);
                                }
                        		LOG.INFO(NetworkUtil.class, "next url is "+queryUrl);
                        	}else{
                        		break;
                        	}
                           
                        }else{
                        	break;
                        }
    			} catch (Exception e) {
    				LOG.ERROR(NetworkUtil.class, "Query failure " + e.getMessage());
    				break;
    			}
            	
            }
            JsonObject response = new JsonObject();
            response.addProperty("count", result.size());
            response.add("result", result);
            LOG.INFO(NetworkUtil.class, "total return num :"+result.size());
            return response.toString();
		} catch (Exception e) {
			LOG.ERROR(NetworkUtil.class,e, "failure query cms with http request");
		}
    	
    	return null;
    }
    
    public static String performTrace(String operation, String taskId, String filename, String base64Content, String index) throws Exception{
        
        try {
            String url = PaasContext.getProperty("trace.rest.uri", "https://trace.vip.ebay.com");
            String base = PaasContext.getProperty("trace.rest.uri.base", "/arsys/rest/service/");
            url = url + base + operation;

            Map<String, String> headers = new HashMap<String, String>();
            headers.put("Content-Type", "application/json");
            headers.put("username", PaasContext.getProperty("trace.user"));
            headers.put("password", PaasContext.getProperty("trace.password"));
            
            String body = "{\n" + 
                    "\n" + 
                    "  \"taskId\": \"" + taskId + "\",\n" + 
                    "\n" + 
                    "  \"fileName\": \"" + filename + "\",\n" + 
                    "\n" + 
                    "  \"submitter\": \"" + PaasContext.getProperty("trace.user") + "\",\n" + 
                    "\n" + 
                    "  \"content\": \"" + base64Content + "\",\n" + 
                    "\n" + 
                    "  \"legacyIndex\": \""  + index + "\"}";
            JSONObject jsonBody = JSONObject.fromObject(body);
            
            NetworkResponse resp = postRestAPIResponse(url, headers, jsonBody.toString());
            if (resp != null && resp.getBody() != null) {
                return resp.getBody();
            } else {
                return null;
            }
        } catch (Exception e) {
            LOG.ERROR(NetworkUtil.class,e, "failure query cms with http request");
        }
        
        return null;
    }
    
}
