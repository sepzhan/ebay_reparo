package com.ebay.cloud.reparo.jclouds;

import javax.net.ssl.SSLContext;

import org.jclouds.http.HttpCommandExecutorService;
import org.jclouds.http.config.ConfiguresHttpCommandExecutorService;
import org.jclouds.http.config.JavaUrlHttpCommandExecutorServiceModule;
import org.jclouds.http.config.SSLModule;
import org.jclouds.http.internal.JavaUrlHttpCommandExecutorService;

import com.google.common.base.Supplier;
import com.google.inject.Key;
import com.google.inject.Scopes;
import com.google.inject.TypeLiteral;

@ConfiguresHttpCommandExecutorService
public class JavaUrlHttpTlsCommandExecutorServiceModule extends JavaUrlHttpCommandExecutorServiceModule {

    @Override
    protected void configure() {
        install(new SSLModule());
        Key<Supplier<SSLContext>> key = Key.get(new TypeLiteral<Supplier<SSLContext>>(){});
        bind(key).to(new TypeLiteral<TLSContextSupplier>(){});
        bind(HttpCommandExecutorService.class).to(JavaUrlHttpCommandExecutorService.class).in(Scopes.SINGLETON);
    }
}
