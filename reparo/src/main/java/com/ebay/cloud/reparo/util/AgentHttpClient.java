package com.ebay.cloud.reparo.util;

import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.security.KeyManagementException;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.UnrecoverableKeyException;
import java.security.cert.CertificateException;

import javax.net.ssl.KeyManager;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;

import org.apache.http.client.params.ClientPNames;
import org.apache.http.conn.ClientConnectionManager;
import org.apache.http.conn.ClientConnectionManagerFactory;
import org.apache.http.conn.scheme.PlainSocketFactory;
import org.apache.http.conn.scheme.Scheme;
import org.apache.http.conn.scheme.SchemeRegistry;
import org.apache.http.conn.ssl.SSLSocketFactory;
import org.apache.http.impl.client.DefaultHttpClient;
import org.apache.http.impl.conn.SingleClientConnManager;
import org.apache.http.impl.conn.tsccm.ThreadSafeClientConnManager;
import org.apache.http.params.CoreConnectionPNames;
import org.apache.http.params.HttpConnectionParams;
import org.apache.http.params.HttpParams;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.ebay.cloud.reparo.config.PaasContext;

@SuppressWarnings("deprecation")
public class AgentHttpClient extends CustomHttpClient {

    Logger log = LoggerFactory.getLogger(AgentHttpClient.class);

    public AgentHttpClient() {
        super();
    }

    private AgentHttpClient(ClientConnectionManager conman, HttpParams params) {
        super(conman, params);
    }

    public static AgentHttpClient getThreadsafeClient(int timeout,
                                                      int connectTimeOut) {

        AgentHttpClient client = new AgentHttpClient();
        ClientConnectionManager mgr = client.getConnectionManager();
        HttpParams params = client.getParams();

        params.setIntParameter(CoreConnectionPNames.SO_TIMEOUT, timeout);
        params.setIntParameter(CoreConnectionPNames.SO_LINGER, timeout);
        params.setIntParameter(CoreConnectionPNames.CONNECTION_TIMEOUT,
                connectTimeOut);
        params.setLongParameter(CoreConnectionPNames.CONNECTION_TIMEOUT,
                connectTimeOut + 1000);
        HttpConnectionParams.setConnectionTimeout(params, 60 * 60 * 1000);// 60
        // mins
        params.setBooleanParameter(CoreConnectionPNames.SO_REUSEADDR, true);
        // TODO: This deprecated API is a little hard to remove. Need to read a
        // little bit more.
        final ThreadSafeClientConnManager connMgr = new ThreadSafeClientConnManager(
                params, mgr.getSchemeRegistry());
        connMgr.setMaxTotal(1000);
        return new AgentHttpClient(connMgr, params);
    }

    @Override
    protected ClientConnectionManager createClientConnectionManager() {
        SchemeRegistry registry = new SchemeRegistry();
        final int httpPort = 80;
        final int httpsPort = 443;
        registry.register(new Scheme("http", httpPort, PlainSocketFactory
                .getSocketFactory()));


        registry.register(new Scheme("https", httpsPort, getSSLSocketFactory()));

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

    /*
     * Force a close of any CLOSE_WAIT connections
     */
    public void cleanup() {
        try {
            ClientConnectionManager mgr = getConnectionManager();
            if (mgr != null) {
                mgr.closeIdleConnections(0,
                        java.util.concurrent.TimeUnit.SECONDS);
                mgr.shutdown();
            }
        } catch (Exception e) {
            this.log.warn("Failure cleaning up http client connection.", e);
        }
    }

    protected SSLSocketFactory getSSLSocketFactory() {
        SSLSocketFactory sslSocketFactory = null;
        try {
            sslSocketFactory = new Sslv3SocketFactory(
                    this.getOutBoundInternalSSLConfig());
        } catch (Exception nsa) {
            this.log.error(nsa.getMessage(), nsa);
            sslSocketFactory = SSLSocketFactory.getSocketFactory();
        }

        sslSocketFactory
                .setHostnameVerifier(SSLSocketFactory.ALLOW_ALL_HOSTNAME_VERIFIER);
        return sslSocketFactory;
    }

    private SSLContext getOutBoundInternalSSLConfig() throws Exception {
        try {
            LOG.DEBUG(this,"Initializing context SSL_TLS ...");
            SSLContext sc = SSLContext.getDefault();
            // taken from https://github.corp.ebay.com/CronusAgentStore/DigitalCert/tree/master/live -- Sreekanth
            String keyStore = PaasContext.getHome() + "/WEB-INF/classes/config/agent/truststore.jks";
            String keyStorePassword = PaasContext.getProperty("cronus.agent.passpharse");
            sc.init(getKeyManagers(keyStore, keyStorePassword),
                    getTrustManagers(keyStore, keyStorePassword), null);
            return sc;
        } catch (NoSuchAlgorithmException e) {
            throw new Exception(e.getMessage(), e);
        } catch (KeyStoreException e) {
            throw new Exception(e.getMessage(), e);
        } catch (UnrecoverableKeyException e) {
            throw new Exception(e.getMessage(), e);
        } catch (KeyManagementException e) {
            throw new Exception(e.getMessage(), e);
        } catch (CertificateException e) {
            throw new Exception(e.getMessage(), e);
        } catch (FileNotFoundException e) {
            throw new Exception(e.getMessage(), e);
        } catch (IOException e) {
            throw new Exception(e.getMessage(), e);
        }
    }

    private KeyManager[] getKeyManagers(final String keyStoreName,
                                        String keystorepwd) throws NoSuchAlgorithmException,
            UnrecoverableKeyException, KeyStoreException, CertificateException,
            FileNotFoundException, IOException {
        KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
        ks.load(new FileInputStream(keyStoreName), keystorepwd.toCharArray());

        String kmfalgo = KeyManagerFactory.getDefaultAlgorithm();

        // initialize KeyManagerFactory with the loaded keystore
        KeyManagerFactory keyManagerFactory = KeyManagerFactory
                .getInstance(kmfalgo);
        keyManagerFactory.init(ks, keystorepwd.toCharArray());

        // get the key managers from TrustManagerFactory
        KeyManager[] keyManagers = keyManagerFactory.getKeyManagers();

        return keyManagers;
    }

    private TrustManager[] getTrustManagers(final String keyStoreName,
                                            String keystorepwd) throws NoSuchAlgorithmException,
            KeyStoreException, CertificateException, FileNotFoundException,
            IOException {

        KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
        ks.load(new FileInputStream(keyStoreName), keystorepwd.toCharArray());

        String tmfalgo = KeyManagerFactory.getDefaultAlgorithm();
        this.log.debug(
                "TrustManagerFactory instatiated to support alogorithm: "
                        + tmfalgo);
        // initialize TrustManagerFactory with the loaded keystore
        TrustManagerFactory trustManagerFactory = TrustManagerFactory
                .getInstance(tmfalgo);
        trustManagerFactory.init(ks);

        // get the trustmanagers from TrustManagerFactory
        TrustManager[] trustManagers = trustManagerFactory.getTrustManagers();

        return trustManagers;
    }

}
