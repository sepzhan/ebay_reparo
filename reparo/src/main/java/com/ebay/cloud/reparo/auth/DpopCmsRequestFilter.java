package com.ebay.cloud.reparo.auth;

import java.lang.reflect.Field;

import com.ebay.cloud.cms.typsafe.service.CMSClientService;
import com.sun.jersey.api.client.Client;
import com.sun.jersey.api.client.ClientHandlerException;
import com.sun.jersey.api.client.ClientRequest;
import com.sun.jersey.api.client.ClientResponse;
import com.sun.jersey.api.client.filter.ClientFilter;

public final class DpopCmsRequestFilter extends ClientFilter {

    private static final String TRUSTFABRIC_AUTHORIZATION = "X-EBAY-TF-AUTHORIZATION";

    private final LocalDpopTokenProvider tokenProvider;

    DpopCmsRequestFilter(LocalDpopTokenProvider tokenProvider) {
        this.tokenProvider = tokenProvider;
    }

    public static void install(CMSClientService clientService, LocalDpopTokenProvider tokenProvider) {
        try {
            Field clientField = CMSClientService.class.getDeclaredField("client");
            clientField.setAccessible(true);
            Client client = (Client) clientField.get(clientService);
            client.addFilter(new DpopCmsRequestFilter(tokenProvider));
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Unable to install CMS DPoP request filter", exception);
        }
    }

    @Override
    public ClientResponse handle(ClientRequest request) throws ClientHandlerException {
        String accessToken = tokenProvider.getAccessToken();
        String proof = tokenProvider.getDpopToken(request.getMethod(), request.getURI().toString(), accessToken);
        request.getHeaders().putSingle(TRUSTFABRIC_AUTHORIZATION, proof);
        return getNext().handle(request);
    }
}