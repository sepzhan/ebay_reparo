package com.ebay.cloud.reparo.auth;

import java.io.Closeable;
import java.net.URL;
import java.net.URLEncoder;
import java.security.Principal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.http.NameValuePair;
import org.apache.http.client.entity.UrlEncodedFormEntity;
import org.apache.http.entity.StringEntity;
import org.apache.http.message.BasicNameValuePair;
import org.jclouds.ContextBuilder;
import org.jclouds.openstack.keystone.v2_0.KeystoneApi;
import org.jclouds.openstack.keystone.v2_0.domain.User;

import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.api.data.XStreamReader;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.LogStackTraceUtil;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.StringEncrypter;
import com.ebay.cloud.sec.authn.Authenticator;
import com.ebay.cloud.sec.authn.DomainUser;
import com.ebay.cloud.sec.consumers.IAFTokenManager;
import com.ebay.cloud.sec.ldap.LDAPPlugIn;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

public class Authenticate {
	private static final String KEYSTONE_DISABLED_MESSAGE =
			"Keystone token generation is disabled; migrate this integration to TrustFabric";

	public static final int ID_USERNAME = 1;
	public static final int ID_PASSWORD = 2;
	public static final int ID_APP = 3;
	public static final int ID_ISADMIN = 4;
	public static final int ID_ISCORE = 5;
	public static final int ID_ISSU = 6;
	public static final int ID_ISHWDIAG = 7;


	/**
	 * LDAP or IaaS calls to backend APIs for authentication, token generation
	 * @param userTenant TODO
	 * @param userName
	 * @param password
	 * @param isSysAcct TODO
	 * @return
	 * @throws none
	 */
	@Deprecated
	public static String authenticate(String userTenant, final String userName, 
			final String password, boolean proxy, boolean isSysAcct) {

		if (PaasContext.getBooleanProperty("auth.tfa.enable", false) && 
				(StringUtils.equals(userName, "_REPARO_ADMIN") || !StringUtils.startsWith(userName, "_"))) {

			Map<String,String> result=getKeystoneToken(userTenant,userName, password, null,isSysAcct,null);
			return result.get("token");
		} else if (!PaasContext.isProduction() && 
				PaasContext.getBooleanProperty("auth.reparo.enable", false) && proxy) {
			return proxyAuthenticate(userName, password);
		} else {
			int retries = PaasContext.getIntProperty("ctx.auth.retries", 3);
			int retryMsec = PaasContext.getIntProperty("ctx.auth.retrySec", 1) * 1000;

			int tries = 0;
			while (tries < retries) {
				tries++;

				try {
					final String token = IAFTokenManager.getIAFTokenForUser(IAFTokenManager.DOMAIN_CORP, userName, password);
					if (token != null) {
						LOG.DEBUG(Authenticate.class, "User IAF authenticated: " + userName);
					}
					return token;
				} catch (Exception se) {
					LOG.ERROR(Authenticate.class, "Failure authenticating user: " + 
							userName + " error: " + se.getMessage());
				}

				if (tries < retries) {
					try {
						Thread.sleep(retryMsec);
					} catch (Exception e) {
						//ignore
					}
				}
			}
			return null;
		}
	}

	public static String authenticateByKeystone(String userTenant, final String userName, 
			final String password, boolean proxy, boolean isSysAcct) {
		Map<String, String> result=getKeystoneToken(userTenant,userName,password, null, isSysAcct,null);
		return result.get("token");
	}


	/**
	 * LDAP authentication without token generation
	 * 
	 * @param userName
	 * @param password
	 * @return
	 * @throws none
	 */
	public static boolean authenticateByLDAP(final String userName, final String password) {
		final ExecutorService executor = Executors.newSingleThreadExecutor();
		Future<Boolean> future = executor.submit(new Callable<Boolean>() {
			public Boolean call() throws Exception {
				return new Boolean(EbayLdap.authenticate(userName, password));
			}
		});
		try {
			Boolean authed = future.get(PaasContext.getIntProperty("auth.ldap.timeout", 10), TimeUnit.SECONDS);
			if (authed) {
				LOG.DEBUG(Authenticate.class, "User LDAP authenticated: " + userName);
			}
			return authed;
		} catch (TimeoutException ex) {
			LOG.WARN(Authenticate.class, "LDAP login timed out");
		} catch (InterruptedException e) {
			LOG.WARN(Authenticate.class, e, "LDAP login interrupted/failed");
		} catch (Exception e) {
			LOG.ERROR(Authenticate.class, "Failure authenticating user: " + 
					userName + " error: " + e.getMessage());
		} finally {
			future.cancel(true);
			executor.shutdownNow();
		}
		return false;
	}

	public static List<String> groups(final String userName, boolean proxy) {
		if (!PaasContext.isProduction() && 
				PaasContext.getBooleanProperty("auth.reparo.enable", false) && proxy) {
			return proxyGroups(userName);
		} else if (!PaasContext.getBooleanProperty("auth.use.cloud.security", false)) {
		    //we use cloud security for ldap use<->group query before. However, the package will not be maintenaned any more
			final ExecutorService executor = Executors.newSingleThreadExecutor();
			Future<List<String>> future = executor.submit(new Callable<List<String>>() {
				public List<String> call() throws Exception {
					return EbayLdap.getGroups(userName);
				}
			});
			try {
				List<String> groups = future.get(PaasContext.getIntProperty("auth.ldap.timeout", 10), TimeUnit.SECONDS);
				if (groups == null || groups.size() == 0) {
					LOG.INFO(Authenticate.class, "User " + userName + 
							" is in no groups in LDAP.");
					return null;
				}
				return groups;
			} catch (TimeoutException ex) {
				LOG.WARN(Authenticate.class, "LDAP getGroups timed out");
			} catch (InterruptedException e) {
				LOG.WARN(Authenticate.class, e, "LDAP getGroups interrupted/failed");
			} catch (Exception e) {
				LOG.WARN(Authenticate.class, e, "LDAP getGroups failed to execute");
			} finally {
				future.cancel(true);
				executor.shutdownNow();
			}
			return null;
		} else {
			final ExecutorService executor = Executors.newSingleThreadExecutor();
			Future<List<String>> future = executor.submit(new Callable<List<String>>() {
				public List<String> call() throws Exception {
					return LDAPPlugIn.getGroupsOfUserAccount(userName);
				}
			});
			try {
				List<String> groups = future.get(PaasContext.getIntProperty("auth.ldap.timeout", 10), TimeUnit.SECONDS);
				if (groups == null || groups.size() == 0) {
					LOG.DEBUG(Authenticate.class, "User " + userName + 
							" is in no groups in LDAP.");
					return null;
				}
				return groups;
			} catch (TimeoutException ex) {
				LOG.WARN(Authenticate.class, "LDAP getGroups timed out");
			} catch (InterruptedException e) {
				LOG.WARN(Authenticate.class, e, "LDAP getGroups interrupted/failed");
			} catch (Exception e) {
				LOG.WARN(Authenticate.class, e, "LDAP getGroups failed to execute");
			} finally {
				future.cancel(true);
				executor.shutdownNow();
			}
			return null;
		}
	}

	public static String createToken(String user, String password, 
			boolean issu, boolean isadmin, boolean iscore) throws Exception {
		return createToken(user, password, issu, isadmin, iscore, false);
	}

	public static String createToken(String user, String password,
			boolean issu, boolean isadmin, boolean iscore, boolean ishwdiag) throws Exception {
		return StringEncrypter.strEncrypt((System.currentTimeMillis() / 1000) + "|" +
				user + "|" + password + "|" + PaasContext.getAppName() + "|" + 
				(isadmin ? "1" : "0") + "|" + (iscore ? "1" : "0") + "|" + 
				(issu ? "1" : "0") + "|" + (ishwdiag ? "1" : "0"));
	}

	public static String validToken(String token, int pos) {
		// Check timeout, etc.
		if (token == null)
			return null;
		try {
			String s = StringEncrypter.strDecrypt(token);
			String[] sarray = s.split("\\|");
			if (sarray.length != 8) {
				LOG.DEBUG(Authenticate.class, "Old auth token ignored: " + 
						sarray.length + " tokens");
				return null;
			}

			// Old/timeout or invalid cookie?
			if (Integer.parseInt(sarray[0]) + 
					PaasContext.getIntProperty("auth.cookie.age", 24*60*60) < 
					System.currentTimeMillis() / 1000) {
				LOG.DEBUG(Authenticate.class, "User login has timed out: " + sarray[1]);
				return null;
			}
			return sarray[pos];
		} catch (Exception e) {
			LOG.WARN(Authenticate.class, "Invalidate token for validation: " + token);
		}

		return null;
	}

	public static boolean isExpiredIAFToken(final String iaftoken) {
		if (StringUtils.isBlank(iaftoken)) {
			return true;
		}
		try {
			if (PaasContext.getBooleanProperty("auth.ldap.enable", false)) {
				return EbayLdap.isTokenExpired(iaftoken);
			} else {
				return IAFTokenManager.isTokenExpired(iaftoken);
			}
		} catch (Exception e) {
			LOG.ERROR(Authenticate.class, e, "IAFTokenManager failed to process token");
		} 
		return true;
	}


	public static Map<String, String> validateKeystoneToken(final String keystoneToken) {
		String url = PaasContext.getProperty("keystone.auth.url", "https://os-identity.vip.ebayc3.com:5443/v2.0/tokens"); 
		Map<String,String> result=new HashMap<String,String>();
		String token=null;
		String username=null;
		String userKeystoneId = null;
		String issuedat=null;
		String expires=null;

		try{
			String response = null;
//			if(keystoneToken.length() <= PaasContext.getIntProperty("keystone.auth.token.overlength.size", 4000)) {
//				url = url + "/" + keystoneToken;
//				response = NetworkUtil.performAuth(url, null,
//						NetworkUtil.OpType.GET, null,null,null,AuthManager.getInstance().getAuthToken(),
//						null, NetworkUtil.KEYSTONE_AUTH_TIMEOUT, true);
//			} else {
//				response = validateKeystoneToken(url,keystoneToken);
//			}
			// Use the validateKeystoneToken with POST method directly since AuthManager.getInstance().getAuthToken() is not required by it
			response = validateKeystoneToken(url,keystoneToken);
			Gson gson = new Gson();
			JsonObject accessJson = gson.fromJson(response,JsonElement.class).getAsJsonObject();
			if (accessJson != null && accessJson.has("access")) {
				JsonObject tokenJson = accessJson.getAsJsonObject("access");
				if (tokenJson != null && tokenJson.has("token")) {
					JsonObject idJson = tokenJson.get("token").getAsJsonObject();
					token=(idJson == null || !idJson.has("id") ? null : idJson.get("id").getAsString());
					issuedat=(idJson == null || !idJson.has("issued_at") ? null : idJson.get("issued_at").getAsString());
					expires=(idJson == null || !idJson.has("expires") ? null : idJson.get("expires").getAsString());
				}
				if (tokenJson != null && tokenJson.has("user")) {
					JsonObject userJson = tokenJson.get("user").getAsJsonObject();
					username=(userJson == null || !userJson.has("username") ? null : userJson.get("username").getAsString());
					userKeystoneId=(userJson == null || !userJson.has("id") ? null : userJson.get("id").getAsString());
				}
			} else if (accessJson != null && accessJson.has("error")) {
				JsonObject errorJson = accessJson.getAsJsonObject("error");
				if (errorJson != null && errorJson.has("message") && 
						errorJson.get("message").getAsString().contains("Resync")) {
					String challenge = errorJson.get("message").getAsString();
					String state = challenge.substring(challenge.indexOf(":") + 3, challenge.length() - 1);
					token=new StringBuilder(state).insert(state.length() - 4,"\\").toString();
					username=null;
				}
			}
		} catch (Exception e) {
			e.printStackTrace();
			if (username!=null){
				LOG.ERROR(Authenticate.class, "Failure authenticating user: " + 
						username + " error: " + e.getMessage());
			}
			if (keystoneToken!=null){
				LOG.ERROR(Authenticate.class, "Failure authenticating token: " + 
						keystoneToken + " error: " + e.getMessage());
			}
		}
		result.put("username", username);
		result.put("userKeystoneId", userKeystoneId);
		result.put("token", token);
		result.put("issuedat", issuedat);
		result.put("expires", expires);
		return result;
	}
	
	private static String validateKeystoneToken(String url, String keystoneToken) throws Exception {
		ObjectNode request = new ObjectNode(JsonNodeFactory.instance);
		ObjectNode auth = new ObjectNode(JsonNodeFactory.instance);
		ObjectNode token = new ObjectNode(JsonNodeFactory.instance);
		token.put("id", keystoneToken);
		auth.set("token", token);
		request.set("auth", auth);
		StringEntity stEntity = new StringEntity(request.toString(), "UTF-8");
		stEntity.setContentType("application/json");
		return NetworkUtil.performAuth(url, stEntity,
				NetworkUtil.OpType.POST, null,null,null,null, 
				null, NetworkUtil.KEYSTONE_AUTH_TIMEOUT, true);
	}

	public static String validateIAFToken(final String iaftoken) {
		if (StringUtils.isBlank(iaftoken)) {
			return null;
		}

		if (!PaasContext.isProduction() && 
				PaasContext.getBooleanProperty("auth.reparo.enable", false)) {
			return proxyValidateIAF(iaftoken);
		} else {
			try {
				javax.security.auth.Subject s = Authenticator.authenticateToken(iaftoken);
				Set<Principal> d = s.getPrincipals();
				if (d == null) {
					return null;
				}

				for (Principal p:d) {
					if (p instanceof DomainUser) {
						DomainUser u = (DomainUser)p;
						return u.getUserID();
					}
				}
			} catch (Exception e) {
				LOG.ERROR(Authenticate.class, "Authenticator exception on token: " + 
						e.getMessage());
			}
			return null;
		}
	}

	private static String proxyValidateIAF(final String iaftoken) {
		if (StringUtils.isBlank(iaftoken)) {
			return null;
		}
		try {
			final String url = PaasContext.getProperty("auth.reparo.uri") + 
					"isvalid/" + URLEncoder.encode(iaftoken, "UTF-8");
			final String result = NetworkUtil.perform(url, null,
					NetworkUtil.OpType.GET, null, null, null, null, 
					null, NetworkUtil.LOGIN_TIMEOUT, true);
			if (result == null) {
				LOG.WARN(Authenticate.class, "Proxy IAF token validate failed (no response)");
				return null;
			}

			PaasResponse response = (PaasResponse)XStreamReader.fromJSON(PaasResponse.class, 
					result);
			if (response.getStatus().getStatusCode() != PaasStatus.OK) {
				LOG.WARN(Authenticate.class, "Proxy IAF validation failed: " + 
						response.getStatus().getMessage());
				return null;
			}

			LOG.DEBUG(Authenticate.class, "IAF validation succeeded: " + 
					response.getStatus().getUser());
			return response.getStatus().getUser();
		} catch (Exception e) {
			LOG.ERROR(Authenticate.class, e, "Proxy IAF validation failed.");
		}
		return null;
	}

	private static String proxyAuthenticate(final String userName, final String password) {
		if (StringUtils.isBlank(userName) || StringUtils.isBlank(password)) {
			return null;
		}
		try {
			final String url = PaasContext.getProperty("auth.reparo.uri") + URLEncoder.encode(userName, "UTF-8");
			List<NameValuePair> listNameValuePairs = new ArrayList<NameValuePair>();
			NameValuePair nameValuePair = new BasicNameValuePair("password", password);
			listNameValuePairs.add(nameValuePair);
			final String result = NetworkUtil.perform(url, 
					new UrlEncodedFormEntity(listNameValuePairs, "UTF-8"),
					NetworkUtil.OpType.POST, null, userName, null, null, 
					null, NetworkUtil.LOGIN_TIMEOUT, true);
			if (result == null) {
				LOG.WARN(Authenticate.class, "Proxy login failed (no response): " + userName);
				return null;
			}

			PaasResponse response = (PaasResponse)XStreamReader.fromJSON(PaasResponse.class, 
					result);
			if (response.getStatus().getStatusCode() != PaasStatus.OK) {
				LOG.WARN(Authenticate.class, "Proxy login failed: " + userName + 
						" / " + response.getStatus().getMessage());
				return null;
			}

			LOG.DEBUG(Authenticate.class, "Auth succeeded: " + userName);
			return response.getIAFToken();
		} catch (Exception e) {
			LOG.ERROR(Authenticate.class, e, "Proxy login failed: " + userName);
		}
		return null;
	}

	private static List<String> proxyGroups(final String userName) {
		if (StringUtils.isBlank(userName)) {
			return null;
		}
		try {
			final String url = PaasContext.getProperty("auth.reparo.uri") + "groups/" + 
					URLEncoder.encode(userName, "UTF-8");
			final String result = NetworkUtil.perform(url, null, NetworkUtil.OpType.POST, 
					null, userName, null, null, null, NetworkUtil.CHECK_TIMEOUT, true);
			if (result == null) {
				LOG.WARN(Authenticate.class, "Proxy groups lookup failed: " + userName);
				return null;
			}

			PaasResponse response = (PaasResponse)XStreamReader.fromJSON(PaasResponse.class, result);
			if (response.getStatus().getStatusCode() != PaasStatus.OK) {
				LOG.WARN(Authenticate.class, "Proxy groups failed: " + userName);
				return null;
			}

			if (StringUtils.isBlank(response.getGroups())) {
				LOG.WARN(Authenticate.class, "User belongs to no groups: " + userName);
				return null;
			}

			LOG.DEBUG(Authenticate.class, "Groups lookup succeeded: " + userName);
			return Arrays.asList(response.getGroups().split("[\\s,]+"));
		} catch (Exception e) {
			LOG.ERROR(Authenticate.class, e, "Proxy groups lookup failed: " + userName);
		}
		return null;
	}
	
	/**
	 * 
	 * @param userTenant
	 * @param username
	 * @param password
	 * @param resynctokenstate
	 * @param url
	 * @param isSysAcct
	 * @param keystoneToken
	 * @return map of attributes, key will be username, token
	 */
	public static Map<String,String> getKeystoneToken(String userTenant, 
			String username,String password, String url,boolean isSysAcct,String keystoneToken){
		ensureKeystoneTokenGenerationEnabled();
		if (StringUtils.equalsIgnoreCase(username, "_REPARO_ADMIN")
				&& (!PaasContext.isDev() && !StringUtils.equals(password, PaasContext.getProperty("auth.keystone.password")))) {
			LOG.ERROR(Authenticate.class, "USING REPARO ADMIN with Old password: " + password);
//			LogStackTraceUtil.logCurrentStackTrace();
			return null;
		}

		if(StringUtils.isBlank(url)){
			url = PaasContext.getProperty("keystone.auth.url", "https://os-identity.vip.lvs.ebayc3.com:5443/v2.0/tokens"); 
		}
		Map<String,String> result=new HashMap<String,String>();
		String newToken=null;
		String newUsername=null;
		String userKeystoneId=null;
		String expireDate = null;

		final JSONObject auth = new JSONObject();

		if (username != null && password != null) {
			final JSONObject passwordCredentials = new JSONObject();
			passwordCredentials.put("username", username);
			passwordCredentials.put("password", password);

			if (!isSysAcct) {
				if (PaasContext.getBooleanProperty("keystone.auth.bypass.tfa.service.accounts.all", true)
						&& StringUtils.startsWith(username, "_")) {
					// bypass
					LOG.INFO(Authenticate.class, "Bypass tfa for service account " + username);
				} else {
					List<String> byPassTfaServiceAccounts = PaasContext
							.getListProperty("keystone.auth.bypass.tfa.service.accounts");
					if (StringUtils.startsWith(username, "_") && byPassTfaServiceAccounts != null
							&& !byPassTfaServiceAccounts.isEmpty() && byPassTfaServiceAccounts.contains(username)) {
						// bypass
						LOG.INFO(Authenticate.class, "Bypass tfa for service account: " + username);
					} else {
						passwordCredentials.put("type", "tfa");
					}
				}
			}

			auth.put("passwordCredentials", passwordCredentials);
		}
		if (userTenant!=null){
			auth.put("tenantName", userTenant);
		}
		if (keystoneToken!=null){
			final JSONObject tokenReqObj = new JSONObject();
			tokenReqObj.put("id", keystoneToken);
			auth.put("token", tokenReqObj);
		}

		final JSONObject request = new JSONObject();
		request.put("auth", auth);
		// LOG.DEBUG(Authenticate.class,"Keystone auth request - "+username+" : "+request.toString());
		try{
			StringEntity stEntity = new StringEntity(request.toString(), "UTF-8");
			stEntity.setContentType("application/json");
			String response = NetworkUtil.performAuth(url, stEntity,
					NetworkUtil.OpType.POST, null,null,null,null, 
					null, NetworkUtil.KEYSTONE_AUTH_TIMEOUT, true);
			// LOG.DEBUG(Authenticate.class, "Keystone auth response - "+username+ " : "+response);
			Gson gson = new Gson();
			JsonObject accessJson = gson.fromJson(response,JsonElement.class).getAsJsonObject();
			if (accessJson != null && accessJson.has("access")) {
				JsonObject tokenJson = accessJson.getAsJsonObject("access");
				if (tokenJson != null && tokenJson.has("token")) {
					JsonObject idJson = tokenJson.get("token").getAsJsonObject();
					newToken=(idJson == null || !idJson.has("id") ? null : idJson.get("id").getAsString());
					expireDate = (idJson == null || !idJson.has("expires") ? null : idJson.get("expires").getAsString());
				}
				if (tokenJson != null && tokenJson.has("user")) {
					JsonObject userJson = tokenJson.get("user").getAsJsonObject();
					newUsername=(userJson == null || !userJson.has("username") ? null : userJson.get("username").getAsString());
					userKeystoneId=(userJson == null || !userJson.has("id") ? null : userJson.get("id").getAsString());
				}
			} else if (accessJson != null && accessJson.has("error")) {
				JsonObject errorJson = accessJson.getAsJsonObject("error");
				if (errorJson != null && errorJson.has("message") && 
						errorJson.get("message").getAsString().contains("Resync")) {
					String challenge = errorJson.get("message").getAsString();
					String state = challenge.substring(challenge.indexOf(":") + 3, challenge.length() - 1);
					newToken=new StringBuilder(state).insert(state.length() - 4,"\\").toString();
					newUsername=null;
				} else if(errorJson != null && errorJson.has("message")) {
					throw new Exception(errorJson.get("message").getAsString());
				}
			}
		} catch (Exception e) {
			// e.printStackTrace();
			if (username!=null){
				String userTenantName = "";
				if (userTenant != null) {
					userTenantName = userTenant;
				}
				String errorMessage = "Failure authenticating user by keystone: " + username + "[" + userTenantName
						+ "] error: " + e.getMessage();
				result.put("errorMessage", errorMessage);
				LOG.ERROR(Authenticate.class, errorMessage);
				LogStackTraceUtil.logCurrentStackTrace();
			}
			if (keystoneToken!=null){
				LOG.ERROR(Authenticate.class, "Failure authenticating token by kestone: " + 
						keystoneToken + " error: " + e.getMessage());
			}
		}
		result.put("username", newUsername);
		result.put("userKeystoneId", userKeystoneId);
		result.put("token", newToken);
	    result.put("expires", expireDate);
		return result;
	}

	public static void ensureKeystoneTokenGenerationEnabled() {
		if (isKeystoneDisabled()) {
			throw new IllegalStateException(KEYSTONE_DISABLED_MESSAGE);
		}
	}

	public static boolean isKeystoneDisabled() {
		return PaasContext.getBooleanProperty("auth.keystone.disabled", false);
	}

	public static String getUserInfo(String userId) {
		ensureKeystoneTokenGenerationEnabled();
		String keystoneEndpoint = PaasContext.getProperty("keystone.url", "https://os-identity.vip.ebayc3.com/v2.0");
		String userName = PaasContext.getProperty("nova.auth.username");
		String password = PaasContext.getProperty("nova.auth.password");
		String tenant = PaasContext.getProperty("nova.auth.tenantname");

		if (StringUtils.equalsIgnoreCase(userName, "_REPARO_ADMIN")
				&& (!PaasContext.isDev() && !StringUtils.equals(password, PaasContext.getProperty("auth.keystone.password")))) {
			LOG.ERROR(Authenticate.class, "USING REPARO ADMIN with old password: " + password);
//			LogStackTraceUtil.logCurrentStackTrace();
			return null;
		}
		
		String identity  = String.format("%s:%s", tenant, userName);
		KeystoneApi ksApi = ContextBuilder.newBuilder("openstack-keystone").endpoint(keystoneEndpoint).credentials(identity, password).buildApi(KeystoneApi.class);
		User user = ksApi.getUserApi().get().get(userId);
		close(ksApi);
		return StringUtils.isBlank(user.getEmail()) ? user.getName() : user.getEmail();
	}
	
	private static void close(Closeable something) {
		if(something == null) {
			return;
		}
		try {
			something.close();
		} catch (Exception x) {
			LOG.ERROR(Authenticate.class, x, "Failed closing " + something);
		}
	}
}
