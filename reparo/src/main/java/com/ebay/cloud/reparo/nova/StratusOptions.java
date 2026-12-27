package com.ebay.cloud.reparo.nova;

import org.jclouds.http.options.BaseHttpRequestOptions;
import org.jclouds.openstack.v2_0.options.PaginationOptions;

public class StratusOptions extends PaginationOptions {

   public void addQueryParameter(String name, String value) {
      queryParameters.put(name, value);
   }
}
