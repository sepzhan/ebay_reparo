package com.ebay.cloud.reparo.jclouds;

import java.security.SecureRandom;

import javax.inject.Inject;
import javax.inject.Singleton;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;

import org.jclouds.http.config.SSLModule.TrustAllCerts;

import com.google.common.base.Supplier;
import com.google.common.base.Throwables;

@Singleton
public class TLSContextSupplier implements Supplier<SSLContext> {

    private final TrustAllCerts trustAllCerts;

    @Inject
    TLSContextSupplier(TrustAllCerts trustAllCerts) {
        this.trustAllCerts = trustAllCerts;
    }

    @Override
    public SSLContext get() {
        try {
            SSLContext sc = SSLContext.getInstance("TLSv1.2");
            sc.init(null, new TrustManager[] { trustAllCerts }, new SecureRandom());
            return sc;
        } catch (Exception e) {
            throw Throwables.propagate(e);
        }
    }
}
