package com.ebay.cloud.reparo.util;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.ConnectException;
import java.net.UnknownHostException;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import org.apache.http.HttpEntityEnclosingRequest;
import org.apache.http.HttpRequest;
import org.apache.http.NoHttpResponseException;
import org.apache.http.client.HttpRequestRetryHandler;
import org.apache.http.client.params.ClientPNames;
import org.apache.http.conn.ClientConnectionManager;
import org.apache.http.conn.ClientConnectionManagerFactory;
import org.apache.http.conn.params.ConnManagerParams;
import org.apache.http.conn.scheme.PlainSocketFactory;
import org.apache.http.conn.scheme.Scheme;
import org.apache.http.conn.scheme.SchemeRegistry;
import org.apache.http.conn.ssl.SSLSocketFactory;
import org.apache.http.impl.client.DefaultHttpClient;
import org.apache.http.impl.conn.SingleClientConnManager;
import org.apache.http.impl.conn.tsccm.ThreadSafeClientConnManager;
import org.apache.http.params.HttpParams;
import org.apache.http.protocol.ExecutionContext;
import org.apache.http.protocol.HttpContext;

/**
 * A customized HttpClient which allows you to connect to Http Server with a
 * mechanism to ignore validity of SSL certificate provided by server
 *
 * @author kpatil
 *
 */

public class CustomHttpClient extends DefaultHttpClient {

    public CustomHttpClient() {
    	super();
    }
    
	private CustomHttpClient(ClientConnectionManager conman) {
		super(conman);
	}

	protected CustomHttpClient(ClientConnectionManager conman, HttpParams params) {
		super(conman, params);
	}
	 
	/*
	 * Fix for http://jirap.corp.ebay.com/browse/INDXDIST-394
	 * Always use this method to create the only instance of CustomHttpClient in your application. 
	 * This creates a CustomHttpClient instances with ThreadSafeClientConnManager to avoid the following exception. 
	 * java.lang.IllegalStateException: Invalid use of SingleClientConnManager: connection still allocated. Make sure to release the connection before allocating another one.
	 * This fix is based on http://foo.jasonhudgins.com/2010/03/http-connections-revisited.html.
	 */
    public static CustomHttpClient getThreadsafeClient() {    	
        CustomHttpClient client = new CustomHttpClient();
        ClientConnectionManager mgr = client.getConnectionManager();
        HttpParams params = client.getParams();
        ConnManagerParams.setTimeout(params, 60 * 60 * 1000L); // 60 minutes
        ConnManagerParams.setMaxTotalConnections(params, 1600);

        final ThreadSafeClientConnManager connMgr = new ThreadSafeClientConnManager(params, mgr.getSchemeRegistry());
		return new CustomHttpClient(connMgr, params);
	}

    /*
     * Force a close of any CLOSE_WAIT connections
     */
    public void cleanup() {
        try {
            ClientConnectionManager mgr = getConnectionManager();
            if (mgr != null) {
                mgr.closeIdleConnections(0, java.util.concurrent.TimeUnit.SECONDS);
                mgr.shutdown();
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure cleaning up http client connection.");
        }
    }

	@Override
    protected ClientConnectionManager createClientConnectionManager() {
        SchemeRegistry registry = new SchemeRegistry();
        final int httpPort = 80;
        final int httpsPort = 443;
        registry.register(new Scheme("http", PlainSocketFactory.getSocketFactory(), 
            httpPort));

        SSLSocketFactory sslSocketFactory = null;
        try
        {
            SSLContext ctx = SSLContext.getInstance("TLSv1.2");
            X509TrustManager tm = new X509TrustManager() {
                public void checkClientTrusted(X509Certificate[] xcs, String string) throws CertificateException { }
 
                public void checkServerTrusted(X509Certificate[] xcs, String string) throws CertificateException { }
     
                public X509Certificate[] getAcceptedIssuers() {
                    return null;
                }
            };
            ctx.init(null, new TrustManager[]{tm}, null);
            sslSocketFactory = new SSLSocketFactory(ctx);
        }
        catch (Exception nsa)
        {
            sslSocketFactory = SSLSocketFactory.getSocketFactory();
        }

        sslSocketFactory
                .setHostnameVerifier(SSLSocketFactory.ALLOW_ALL_HOSTNAME_VERIFIER);

        registry.register(new Scheme("https", sslSocketFactory, httpsPort));

        ClientConnectionManager connManager = null;
        HttpParams params = getParams();

        ClientConnectionManagerFactory factory = null;

        String className = (String) params
                .getParameter(ClientPNames.CONNECTION_MANAGER_FACTORY_CLASS_NAME);
        if (className != null) {
            try {
                Class<?> clazz = Class.forName(className);
                factory = (ClientConnectionManagerFactory) clazz.newInstance();
            } catch (ClassNotFoundException ex) {
                throw new IllegalStateException("Invalid class name: "
                        + className);
            } catch (IllegalAccessException ex) {
                throw new IllegalAccessError(ex.getMessage());
            } catch (InstantiationException ex) {
                throw new InstantiationError(ex.getMessage());
            }
        }
        if (factory != null) {
            connManager = factory.newInstance(params, registry);
        } else {
            connManager = new SingleClientConnManager(getParams(), registry);
        }

        return connManager;
    }
}
