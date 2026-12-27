package com.ebay.cloud.reparo.util;

import java.io.IOException;
import java.net.Socket;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.apache.http.conn.ssl.SSLSocketFactory;
import org.apache.http.conn.ssl.X509HostnameVerifier;
import org.apache.http.params.HttpParams;

/**
 * An {@link SSLSocketFactory} supporting only SSLv3 and TLSv1 sockets.
 *
 * @author jdolan
 */
public class Sslv3SocketFactory extends SSLSocketFactory {

    private final Log log = LogFactory.getLog(getClass());

    public Sslv3SocketFactory(final SSLContext sslContext) {
        super(sslContext, BROWSER_COMPATIBLE_HOSTNAME_VERIFIER);
    }

    @Override
    public Socket createSocket(HttpParams params) throws IOException {

        if (log.isDebugEnabled()) {
            log.debug("createSocket: " + params);
        }

        SSLSocket socket = (SSLSocket) super.createSocket(params);

        //socket.setEnabledProtocols(new String[]{"SSLv3", "TLSv1", "TLSv1.1", "TLSv1.2"});

        return socket;
    }
}
