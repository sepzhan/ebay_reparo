package com.ebay.cloud.reparo.util;

import org.apache.commons.lang.StringUtils;

import com.sun.jersey.spi.container.ContainerRequest;
import com.sun.jersey.spi.container.ContainerResponse;
import com.sun.jersey.spi.container.ContainerResponseFilter;


public class CORSFilter implements ContainerResponseFilter {
	private static final String ALLOWED_HEADERS = "Content-Type, Accept, Authorization, X-Auth-Token, "
			+ "X-EBAY-TF-AUTHORIZATION, X-EBAY-SESSION-AUTHORIZATION, X-EBAY-SOA-SECURITY-IAFTOKEN";

	@Override
    public ContainerResponse filter(ContainerRequest creq, ContainerResponse cresp) {
		String allowedOrigin = "http://local.cloud.ebay.com:5173";
		String origin = creq.getRequestHeader("Origin")==null?null:creq.getRequestHeader("Origin").toString();
		if(StringUtils.containsIgnoreCase(origin, "https://local.cloud.ebay.com:5173")) {
			allowedOrigin = "https://local.cloud.ebay.com:5173";
		}else if(StringUtils.containsIgnoreCase(origin, "http://local.cloud.ebay.com:5174")) {
			allowedOrigin = "http://local.cloud.ebay.com:5174";
		}else if(StringUtils.containsIgnoreCase(origin, "https://local.cloud.ebay.com:5174")){
			allowedOrigin = "https://local.cloud.ebay.com:5174";
		}else if(StringUtils.containsIgnoreCase(origin, "https://reparo2ui.muse.qa.ebay.com")){
			allowedOrigin = "https://reparo2ui.muse.qa.ebay.com";
		}else if(StringUtils.containsIgnoreCase(origin, "https://reparo2ui.muse.vip.ebay.com")){
			allowedOrigin = "https://reparo2ui.muse.vip.ebay.com";
		}else if(StringUtils.containsIgnoreCase(origin, "https://secdev.reparo2ui.muse.sddz.ebay.com")){
			allowedOrigin = "https://secdev.reparo2ui.muse.sddz.ebay.com";
		}else if(StringUtils.containsIgnoreCase(origin, "https://secdev.reparo2ui.muse.qa.ebay.com")){
			allowedOrigin = "https://secdev.reparo2ui.muse.qa.ebay.com";
		}else if(StringUtils.containsIgnoreCase(origin, "https://reparo.muse.vip.ebay.com")){
			allowedOrigin = "https://reparo.muse.vip.ebay.com";
		}
		LOG.INFO(this, "CORSFilter>>>"+allowedOrigin);
		cresp.getHttpHeaders().putSingle("Access-Control-Allow-Origin", allowedOrigin);
        cresp.getHttpHeaders().putSingle("Access-Control-Allow-Credentials", "true");
        cresp.getHttpHeaders().putSingle("Access-Control-Allow-Methods", "GET, POST, DELETE, PUT, OPTIONS, HEAD");
		cresp.getHttpHeaders().putSingle("Access-Control-Allow-Headers", ALLOWED_HEADERS);
		cresp.getHttpHeaders().putSingle("Vary", "Origin");
        return cresp;
    }
}
