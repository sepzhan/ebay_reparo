package com.ebay.cloud.reparo.jclouds;

import java.util.Properties;

import org.jclouds.Constants;
import org.jclouds.ContextBuilder;

import com.google.common.collect.ImmutableSet;

public class C3ContextBuilder {

    private static Properties overrides = new Properties();

    static {
        overrides.put(Constants.PROPERTY_RELAX_HOSTNAME, true);
        overrides.put(Constants.PROPERTY_TRUST_ALL_CERTS, true);
    }

    public static ContextBuilder newBuilder(String providerOrApi) {
        return ContextBuilder
                .newBuilder(providerOrApi)
                .overrides(overrides)
                .modules(ImmutableSet.of(new JavaUrlHttpTlsCommandExecutorServiceModule()));
    }
}
