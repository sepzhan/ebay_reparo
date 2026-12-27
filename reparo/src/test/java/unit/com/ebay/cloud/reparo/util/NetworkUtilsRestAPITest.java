package unit.com.ebay.cloud.reparo.util;

import com.ebay.cloud.reparo.config.PaasContext;
import unit.com.ebay.cloud.reparo.config.PaasContextInit;
import java.util.HashMap;
import java.util.Map;

import net.sf.json.JSONObject;
import org.jclouds.json.Json;
import org.junit.Before;
import org.junit.Test;

import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class NetworkUtilsRestAPITest {


	@Before
	public void init() throws Exception {
		LOG.DEBUG(NetworkUtilsRestAPITest.class, "Begin to init()");
		PaasContextInit.init();
		LOG.DEBUG(NetworkUtilsRestAPITest.class, "NetworkUtilsRestAPI:init over!");
	}

	/**
	 * Use to get the keystone request body.
	 *
	 * @return
	 */
	public static String getKeystoneBody() {
		final int RETRIES = PaasContext.getIntProperty("nova.retries", 3);
		final String _password = "b1-7CB565B9AAB7A8ABC95BA5EEE254A879";
		final String _user = "_REPARO_ADMIN";
		final String _tenantid = "197048c1b08545e59ba7633ac9e17b65";

		String m_user = PaasContext.getProperty("nova.auth.username", _user);
		String m_password = PaasContext.getProperty("nova.auth.password", _password);
		String m_tenant = PaasContext.getProperty("nova.auth.tenantname", _user);
		String m_tenantid = PaasContext.getProperty("nova.auth.tenantid", _tenantid);
		String m_region = "lvs02";

		String body = "{'auth' : {'passwordCredentials' : {'username' : '" +
				"%s" +
				"', 'password' : '" +
				"%s" +
				"'}, 'tenantName' : '" +
				"%s" +
				"', 'region': '" +
				"%s" +
				"'} }";
		body = body.replace("'", "\"");
		body = String.format(body, m_user, m_password, m_tenant, m_region);
		return body;
	}

	@Test
	public void testPerformRestAPIPOST() throws Exception {
		// String urlstr
		// String password
		// int timeout,
		// boolean retry
		final String className = "NetworkUtilRestAPITest";
		final String functionName = "performRestAPIPost";
		final String prefix = className + ":" + functionName + ":";

		// 1. Setup the URL.
		String keystoneURL = "https://os-identity.vip.ebayc3.com/v2.0";
		String token_url = keystoneURL + "/tokens";
		LOG.DEBUG(NetworkUtilsRestAPITest.class, prefix + "Begin to call " + token_url);

		NetworkUtil postRestAPI = new NetworkUtil();
		// headers
		Map<String, String> headers = new HashMap<String, String>();
		headers.put("Content-Type", "application/json");
		headers.put("Accept", "application/json");

		// Body
		LOG.DEBUG(NetworkUtilsRestAPITest.class, prefix + " : body = " + getKeystoneBody());
		JSONObject jObj = JSONObject.fromObject(getKeystoneBody());

		String result = postRestAPI.postRestAPI(token_url, headers, jObj.toString());
		LOG.DEBUG(NetworkUtilsRestAPITest.class, "NetworkUtilsRestAPITest():performRestAPIPOST() = " + result);
	}
}

