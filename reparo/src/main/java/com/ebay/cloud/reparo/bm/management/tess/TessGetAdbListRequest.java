package com.ebay.cloud.reparo.bm.management.tess;

import java.util.Date;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;
import org.apache.http.HttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.util.EntityUtils;
import org.codehaus.jettison.json.JSONObject;
import org.monstor.client.operations.query.QueryResponse;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromResponse;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.ProvisionType;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class TessGetAdbListRequest extends DefaultPerfromRequest{
	
	private ADB_ENV environment;
	private String namespace;
	
	public static enum ADB_ENV {
		FCP_PREDEV("https://apiserver.fcp-pp.svc.53.tess.io"), FCP_DEV("https://cr-dev.ebay.tess.io"), FCP_PREPROD("https://apiserver.fcp-pp.svc.11.tess.io"), FCP_PROD("https://cr.ebay.tess.io");
		private String envEP;

		ADB_ENV(String envEP) {
			this.envEP = envEP;
		}

		public String getEnvEP() {
			return envEP;
		}
	};
	
	
	
	public TessGetAdbListRequest(ADB_ENV environment, String namespace) {
		this.environment = environment;
		this.namespace = namespace;
	}
	
	public PerformResponse perform(){
		final DefaultPerfromResponse performResponse = new DefaultPerfromResponse(namespace,
				ProvisionType.GET_ADB_LIST);
		String url = environment.getEnvEP() + "/apis/osupgrade.tess.io/v1alpha1/namespaces/" + namespace
				+ "/applicationdisruptionbudgets";
		ExecutorService executor = Executors.newCachedThreadPool();
		Callable<DefaultPerfromResponse> task = new Callable<DefaultPerfromResponse>() {
			public DefaultPerfromResponse call() throws Exception {
				final long start = (new Date()).getTime() / 1000;
				CustomHttpClient client = null;
				try {
					if (environment == null) {
						performResponse.setResponse(ProvisionType.GET_ADB_LIST.getType(), false,
								"environment is not valid " + environment);
						return performResponse;
					}
					if (StringUtils.isBlank(namespace)) {
						performResponse.setResponse(ProvisionType.GET_ADB_LIST.getType(), false,
								"namespace is not valid " + namespace);
						return performResponse;
					}

					String tfToken = DefaultPerfromRequest.getTrustFabricToken();
					//String keystoneToken = AuthManager.getInstance().getProdAuthToken();

					client = NetworkUtil.getHttpClient(10000, false);
					HttpGet method = new HttpGet(url);
					method.addHeader("Content-Type", "application/json");
					method.addHeader("X-EBAY-TF-AUTHORIZATION", "Bearer " + tfToken);
					//method.addHeader("Authorization", "Bearer " + keystoneToken);

					HttpResponse resp = client.execute(method);
					String content = EntityUtils.toString(resp.getEntity());
					JSONObject o = new JSONObject(content);
					if (!(resp.getStatusLine().getStatusCode() == 201 || resp.getStatusLine().getStatusCode() == 200)) {
						performResponse.setResponse(ProvisionType.GET_ADB_LIST.getType(), false, "Get " + url + " "
								+ resp.getStatusLine().getStatusCode() + " returned. " + (String) o.get("message"));
					} else {
						if (o.getJSONArray("items") != null) {
							performResponse.setResponse(ProvisionType.GET_ADB_LIST.getType(), true,
									o.getJSONArray("items").toString());
						} else {
							performResponse.setResponse(ProvisionType.GET_ADB_LIST.getType(), false,
									"Get " + url + " succeed but no adb found. ");
						}
					}
				} catch (Exception e) {
					performResponse.setResponse(ProvisionType.GET_ADB_LIST.getType(), false,
							"Get url " + url + " failed with message " + e.getMessage());
				} finally {
					if (client != null) {
						client.cleanup();
					}
				}
				final long finish = (new Date()).getTime() / 1000;
				LOG.INFO(this, "TessGetAdbListRequest take " + (finish - start) + " secs >>>" + namespace);
				return performResponse;
			}
		};
		Future<DefaultPerfromResponse> future = executor.submit(task);
		try {
			DefaultPerfromResponse performResponse2 = future.get(120, TimeUnit.SECONDS);
			return performResponse2;
		} catch (Exception e) {
			performResponse.setResponse(ProvisionType.GET_ADB_LIST.getType(), false,
					"Get url " + url + " timeout with message " + e.getMessage());
		}

		return performResponse;
	}

}
