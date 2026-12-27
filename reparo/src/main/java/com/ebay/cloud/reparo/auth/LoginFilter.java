package com.ebay.cloud.reparo.auth;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.Collections;
import java.util.Date;
import java.util.Enumeration;
import java.util.List;
import java.util.StringTokenizer;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.FilterConfig;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.ws.rs.client.Client;
import javax.ws.rs.client.ClientBuilder;
import javax.ws.rs.client.WebTarget;

import com.ebay.cloud.reparo.db.DBAccess;
import org.apache.commons.codec.binary.Base64;
import org.apache.commons.lang.StringUtils;
import org.codehaus.jettison.json.JSONObject;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBManager;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.platform.security.sso.config.ProviderConfig;
import com.ebay.platform.security.sso.config.SiteSsoConfig;
import com.ebay.platform.security.sso.context.ServletRequestContext;
import com.ebay.platform.security.sso.core.SiteSsoProcessor;
import com.ebay.platform.security.sso.domain.ProcessorResponse;
import com.ebay.platform.security.sso.providers.ProviderFactory;
import com.ebay.platform.security.sso.providers.impl.DefaultProviderFactory;

public class LoginFilter implements Filter {
	private static final String CORS_ALLOWED_HEADERS = "Content-Type, Accept, Authorization, X-Auth-Token, "
			+ "X-EBAY-TF-AUTHORIZATION, X-EBAY-SESSION-AUTHORIZATION, X-EBAY-SOA-SECURITY-IAFTOKEN";

	public void doFilter(ServletRequest req, ServletResponse res, FilterChain chain)
			throws IOException, ServletException {

		HttpServletRequest hReq = (HttpServletRequest) req;
		HttpServletResponse hRes = (HttpServletResponse) res;
		final String uri = hReq.getRequestURI();
		final String logout = hReq.getParameter("logout");
		final String switchaccount = hReq.getParameter("switchaccount");
		String ipAddress = hReq.getHeader("X-eBay-Client-IP");
		String tfClientIp = hReq.getHeader("X-Real-IP");
		
		try {
			Enumeration<String> clientIpHeaders = hReq.getHeaders("X-eBay-Client-IP");
			List<String> clientIps = Collections.list(clientIpHeaders);
			LOG.INFO(this, "clientIps: " + clientIps);
			if(clientIps!=null && clientIps.size()>1) {
				ipAddress = clientIps.get(clientIps.size()-1);
			}
		}catch(Exception ignore) {}
		
		LOG.INFO(this, "start login>>>ipAddress>>>" + uri);
		if (ipAddress == null) {
			ipAddress = hReq.getRemoteAddr();
		}
        
		// For TF token validation, the JWT instances is bound to the original caller's IP
		// (e.g. Nessies). Pass-through services like reparomcp forward this IP in X-Real-IP,
		// which intermediate proxies do not rewrite (unlike X-eBay-Client-IP, where each proxy
		// hop appends its own IP, causing reparo to see reparomcp's IP as the last value).
		if (StringUtils.isBlank(tfClientIp)) {
			tfClientIp = ipAddress;
		}
		int port = hReq.getLocalPort();
		String allowedOrigin = "http://local.cloud.ebay.com:5173";
		String origin = hReq.getHeader("Origin");
		if(StringUtils.equalsIgnoreCase(origin, "https://local.cloud.ebay.com:5173") 
				|| StringUtils.equalsIgnoreCase(origin, "http://local.cloud.ebay.com:5174") 
				|| StringUtils.equalsIgnoreCase(origin, "https://local.cloud.ebay.com:5174")
				|| StringUtils.equalsIgnoreCase(origin, "https://reparo2ui.muse.qa.ebay.com")
				|| StringUtils.equalsIgnoreCase(origin, "https://reparo2ui.muse.vip.ebay.com")
				|| StringUtils.equalsIgnoreCase(origin, "https://secdev.reparo2ui.muse.qa.ebay.com")
				|| StringUtils.equalsIgnoreCase(origin, "https://secdev.reparo2ui.muse.sddz.ebay.com")
				|| StringUtils.equalsIgnoreCase(origin, "https://reparo.muse.vip.ebay.com")){
			allowedOrigin = origin;
			if(StringUtils.containsIgnoreCase(uri, "sitesso/logout")){    			
	    		hRes.setHeader("Access-Control-Allow-Origin", allowedOrigin);
	    		hRes.setHeader("Access-Control-Allow-Credentials", "true");
	    		hRes.setHeader("Access-Control-Allow-Methods", "GET, POST, DELETE, PUT, OPTIONS, HEAD");
				hRes.setHeader("Access-Control-Allow-Headers", CORS_ALLOWED_HEADERS);
				hRes.setHeader("Vary", "Origin");
    			hRes.setStatus(200);
    			return;
    		}
		}
		
		if (StringUtils.endsWithIgnoreCase(uri, "/swagger.json")
				|| StringUtils.endsWithIgnoreCase(uri, "/swagger.yaml")) {
			chain.doFilter(req, res);
			return;
		}
		
		if ("OPTIONS".equals(hReq.getMethod())) {
			hRes.setHeader("Access-Control-Allow-Origin", allowedOrigin);
			hRes.setHeader("Access-Control-Allow-Credentials", "true");
			hRes.setHeader("Access-Control-Allow-Methods", "GET, POST, DELETE, PUT, OPTIONS, HEAD");
			hRes.setHeader("Access-Control-Allow-Headers", CORS_ALLOWED_HEADERS);
			hRes.setHeader("Vary", "Origin");
			hRes.setStatus(200);
			return;
		}
		if(StringUtils.equalsIgnoreCase(uri, "/reparo/overview/user-info")) {
			String user = (String) hReq.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
			if (user == null) {		
				if(PaasContext.isDev()) {
					hReq.setAttribute(LoginUtil.AUTH_COOKIE_NAME, "_REPARO_ADMIN");
					hReq.setAttribute(LoginUtil.AUTH_ISADMIN, "true");
					hReq.setAttribute(LoginUtil.AUTH_ISCORE, "true");
					hReq.setAttribute(LoginUtil.AUTH_ISSU, "true");
					hReq.setAttribute(LoginUtil.AUTH_ROLE, LoginUtil.ROLE_ADMIN);
				}else {
					ProviderConfig providerConfig = new ProviderConfig() {
						@Override
						public WebTarget getPatronusWebTarget(String s) {
							LOG.INFO(this, "in getPatronusWebTarget");
							Client client = ClientBuilder.newBuilder().build();
							WebTarget target = client.target(PaasContext.getProperty("patronus.uri","https://patronus.vip.ebay.com/v1/api"));
							return target.path(s);
						}
	
						@Override
						public WebTarget getSiteSsoWebTarget(String s) {
							LOG.INFO(this, "in getSiteSsoWebTarget");
							Client client = ClientBuilder.newBuilder().build();
							WebTarget target = client.target(PaasContext.getProperty("siteiam.uri","https://siteiam.vip.ebay.com"));
							return target.path(s);
						}
	
						@Override
						public String getTrustFabricToken() {
							LOG.INFO(this, "in getTrustFabricToken");
							StringBuilder response = new StringBuilder();
							try {
								String[] cmd = { "bash", "-c", "cat "+PaasContext.getProperty("trustfabric.path","/var/run/secrets/trustfabric/trustfabric*.cg") };
								ProcessBuilder pb = new ProcessBuilder(cmd);
								Process process = pb.start();
								InputStream is = process.getInputStream();
								InputStreamReader isr = new InputStreamReader(is);
								BufferedReader br = new BufferedReader(isr);
								String temp;
								
								while ((temp = br.readLine()) != null) {
									response.append(temp + "\n");
								}
								br.close();
								is = process.getErrorStream();
								isr = new InputStreamReader(is);
								br = new BufferedReader(isr);
	
								while ((temp = br.readLine()) != null) {
									//response.append(temp + "\n");
								}
								br.close();
	
								int exitValue = process.waitFor();
								if (exitValue != 0) {
									response.setLength(0);
								}
							} catch (Throwable e) {
								LOG.ERROR(this, "getTrustFabricToken error: " + e.getMessage());
							}  
							LOG.INFO(this, "trustfabric code is: " + response);
							String code = response.toString();
							if(StringUtils.isNotBlank(code)) {
								String token = null;
								try {
									String[] cmd = { "bash", "-c", "curl -k -X POST https://trustfabric.vip.ebay.com/v2/token -d 'client_id=ou%3Dreparotess%2Bl%3Dtcop%2Co%3Dreparotess%2Cdc%3Dtess%2Cdc%3Debay%2Cdc%3Dcom&grant_type=authorization_code&code="+code+"'" };
									ProcessBuilder pb = new ProcessBuilder(cmd);
									Process process = pb.start();
									InputStream is = process.getInputStream();
									InputStreamReader isr = new InputStreamReader(is);
									BufferedReader br = new BufferedReader(isr);
									String temp;
									response.setLength(0);
									while ((temp = br.readLine()) != null) {
										response.append(temp + "\n");
									}
									br.close();
									is = process.getErrorStream();
									isr = new InputStreamReader(is);
									br = new BufferedReader(isr);
	
									while ((temp = br.readLine()) != null) {
										//response.append(temp + "\n");
									}
									br.close();
	
									int exitValue = process.waitFor();
									if (exitValue == 0) {
										JSONObject o = new JSONObject(response.toString());    
							 	        token = o.getString("access_token");
							 	        if(StringUtils.isNotBlank(token)) {
							 	        	LOG.INFO(this, "trustfabric token is: " + token);
											return token;
							 	        }
									}
								} catch (Throwable e) {
									LOG.ERROR(this, "getTrustFabricToken error: " + e.getMessage());
								} 
							}
							return PaasContext.getProperty("trustfabric.token.default","");
						}
					};
					SiteSsoConfig siteSsoConfig = new SiteSsoConfig();
					siteSsoConfig.put("sitesso.cookie.secure", true);
					siteSsoConfig.put("sitesso.cookie.domain",".ebay.com");
					siteSsoConfig.put("sitesso.cookie.name",LoginUtil.SSO_COOKIE_NAME);
					siteSsoConfig.put("sitesso.oidc.scopes", "openid,reparotess");
					siteSsoConfig.put("sitesso.filter.allowed-cross-domains","http://local.cloud.ebay.com:5174");
					siteSsoConfig.put("sitesso.oidc.auth-redirect-url", PaasContext.getProperty("reparo.uri")+"/site-sso/callback");
					siteSsoConfig.put("sitesso.session.patronus-key-ref", "/reparotess/sitesso/session-key");
					siteSsoConfig.put("sitesso.session.patronus-key-auto-generate", true);
					ProviderFactory factory = new DefaultProviderFactory(providerConfig);
					SiteSsoProcessor processor = new SiteSsoProcessor(siteSsoConfig,
							factory);
					ServletRequestContext context = new ServletRequestContext(hReq, hRes);
					ProcessorResponse processorResponse = processor.doProcess(context);
					LOG.INFO(this, "userinfo session check>>>"+processorResponse.getStatus());
					if(processorResponse.getStatus()  != ProcessorResponse.Status.LOGGED_IN) {								
						hRes.setHeader("Access-Control-Allow-Origin", allowedOrigin);
						hRes.setHeader("Access-Control-Allow-Credentials", "true");
						hRes.setHeader("Access-Control-Allow-Methods", "GET, POST, DELETE, PUT, OPTIONS, HEAD");
						hRes.setHeader("Access-Control-Allow-Headers", CORS_ALLOWED_HEADERS);
						hRes.setHeader("Vary", "Origin");
						hRes.setStatus(401);
						return;
					}	
				}
			}
		}
		if("/Login".equalsIgnoreCase(uri) || "/reparo/login".equalsIgnoreCase(uri)){
			hReq.getRequestDispatcher("/sitesso/login").forward(hReq, hRes);
			return;
		}else if (StringUtils.isEmpty(uri) || "true".equals(logout)) {
			//chain.doFilter(req, res);
			hRes.sendRedirect("/sitesso/logout");
			return;
		}
		
		
		String failedLogin = null; // for tracking
		String keystoneToken = hReq.getHeader("X-Auth-Token");

//		if ("/home".equalsIgnoreCase(uri)) {
//			hRes.sendRedirect("/");
//			return;
//		}
		// AuthFilter will set the attribute if a cookie was found.
		String user = (String) hReq.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
		if (user != null) {
			trackUserLogin("Web Login", uri, ipAddress, port, hReq, null, false);
			if (StringUtils.containsIgnoreCase(uri, "sitesso/login")) {
				String rUrl = null;
				boolean needsDecode = false;
				try {
					rUrl = hReq.getParameter("referer");
				} catch (Exception ignore) {
					// ignore
				}
				if (StringUtils.isBlank(rUrl) && StringUtils.startsWithIgnoreCase(hReq.getQueryString(), "referer=")) {
					rUrl = hReq.getQueryString().substring(8);
					needsDecode = true;
				}
				if (StringUtils.isNotBlank(rUrl)) {
					String redirectUrl = rUrl;
					if (needsDecode) {
						redirectUrl = URLDecoder.decode(rUrl, "UTF-8");
					}
					String hostName = null;
					try {
						URL url = new URL(redirectUrl);
						hostName = url.getHost();
					} catch (Exception ignore) {}
					if (StringUtils.startsWithIgnoreCase(redirectUrl, "http")
							&& !StringUtils.endsWithIgnoreCase(hostName, ".ebay.com")) {
						LOG.INFO(this, "reset redirect url as not .ebay.com: " + redirectUrl);
						redirectUrl = "/";
					}
					hRes.sendRedirect(redirectUrl);
					return;
				}

				String uiUrl = resolveSafeUiReturnUrlFromHeaders(hReq.getHeader("Referer"), hReq.getHeader("Origin"));
				if (StringUtils.isNotBlank(uiUrl)) {
					hRes.sendRedirect(uiUrl);
					return;
				}
			}
			chain.doFilter(req, res);			
			return;
		}

		// Support BASIC Authorization header (HTTP 401 Auth)
		String authHeader = hReq.getHeader("Authorization");
		if (authHeader != null) {
			try {
				StringTokenizer st = new StringTokenizer(authHeader);
				if (st.hasMoreTokens()) {
					String basic = st.nextToken();

					// We only handle HTTP Basic authentication
					if (basic.equalsIgnoreCase("Basic")) {
						String credentials = st.nextToken();
						String userPass = new String(Base64.decodeBase64(credentials.getBytes()));
						// The decoded string is in the form "userID:password".
						int p = userPass.indexOf(":");
						if (p != -1) {
							user = userPass.substring(0, p);
							String pass = userPass.substring(p + 1);
							try {
								if (LoginUtil.login(hReq, hRes, user, pass, ipAddress, true)) {
									trackUserLogin("Authorization Basic", uri, ipAddress, port, hReq, null, false);
									chain.doFilter(req, res);
									return;
									
								} else {
									failedLogin = "Authorization Basic:" + user;
//									trackUserLogin("Authorization Basic",uri,ipAddress,port,hReq,failedLogin,true);
								}
							} catch (Exception e) {
//								trackUserLogin("Authorization Basic",uri,ipAddress,port,hReq,"Authorization Basic:"+user,true);
								throw e;
							}
						}
					}
				}
				failedLogin = "Authorization Basic:" + authHeader;
			} catch (Exception e) {
				LOG.WARN(this, e, "Failure authenticating user: " + e.getMessage());
				failedLogin = "Authorization Basic:" + authHeader;
			}
		}
		String iaftoken = hReq.getHeader("X-EBAY-SOA-SECURITY-IAFTOKEN");
		if (iaftoken != null) {
			if (PaasContext.getBooleanProperty("auth.reparoapi.ldap.enable", false)) {
				if (!LoginUtil.loginByIAFToken(hReq, hRes, iaftoken)) {
					LoginUtil.logout(hReq, hRes);
					failedLogin = "X-EBAY-SOA-SECURITY-IAFTOKEN:" + iaftoken;
				} else {
					trackUserLogin("X-EBAY-SOA-SECURITY-IAFTOKEN", uri, ipAddress, port, hReq, null, false);
					chain.doFilter(req, res);
					return;
				}
			}
			failedLogin = "X-EBAY-SOA-SECURITY-IAFTOKEN:" + iaftoken;
		}

		String serviceToken = hReq.getHeader("X-EBAY-TF-AUTHORIZATION");
		String sessionToken = hReq.getHeader("X-EBAY-SESSION-AUTHORIZATION");
		if (StringUtils.isNotBlank(serviceToken) && StringUtils.isNotBlank(sessionToken)) {
			if (!LoginUtil.loginBySiteSSOToken(hReq, hRes, ipAddress, serviceToken, sessionToken)) {
				LoginUtil.logout(hReq, hRes);
				failedLogin = "X-EBAY-SESSION-AUTHORIZATION:" + sessionToken;
			} else {
				trackUserLogin("X-EBAY-SESSION-AUTHORIZATION", uri, ipAddress, port, hReq, null, false);
				chain.doFilter(req, res);
				return;
			}
		}else if (StringUtils.isNotBlank(serviceToken)) {
			if ((PaasContext.isProduction() || PaasContext.isStaging()
					|| (PaasContext.isDev() && !"1".equals(PaasContext.getBuildId())))
					&& !LoginUtil.loginByTFToken(hReq, hRes, tfClientIp, serviceToken)) {
				LoginUtil.logout(hReq, hRes);
				failedLogin = "X-EBAY-TF-AUTHORIZATION:" + serviceToken;
				hRes.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
				hRes.setContentType("application/json");
				hRes.getWriter().write("{\"error\":\"Unauthorized\",\"message\":\"TF token rejected - ensure the calling service is onboarded\"}");
				return;
			} else {
				trackUserLogin("X-EBAY-TF-AUTHORIZATION", uri, ipAddress, port, hReq, null, false);
				chain.doFilter(req, res);
				return;
			}
		}

		if (keystoneToken != null) {
			if (Authenticate.isKeystoneDisabled()) {
				hRes.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Keystone token authentication is disabled");
				return;
			}
			if (!LoginUtil.loginByKeystoneToken(hReq, hRes, keystoneToken)) {
				LoginUtil.logout(hReq, hRes);
				failedLogin = "X-Auth-Token:" + keystoneToken;
			} else {
				trackUserLogin("X-Auth-Token", uri, ipAddress, port, hReq, null, false);
				chain.doFilter(req, res);
				return;
			}
		}
		
		
		List<String> NOAUTH = PaasContext.getListProperty("auth.uri.noath");
		if (NOAUTH != null) {
			for (String noauthuri : NOAUTH) {
				if (uri.startsWith(noauthuri)) {
					trackUserLogin("noauth", uri, ipAddress, port, hReq, failedLogin, false);
					chain.doFilter(req, res);
					return;
				}
			}
		}


		if (!PaasContext.isDev()
				&& StringUtils.startsWith(uri, "/reparo/")
				&& !StringUtils.equals(uri, "/reparo/overview")
				&& !StringUtils.equals(uri, "/reparo/overview/user-info")) {
			hRes.setHeader("Access-Control-Allow-Origin", allowedOrigin);
			hRes.setHeader("Access-Control-Allow-Credentials", "true");
			hRes.setHeader("Vary", "Origin");
			hRes.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
			hRes.setContentType("application/json");
			hRes.getWriter().write("{\"error\":\"Unauthorized\",\"message\":\"Authentication required\"}");
			return;
		}

		
		if("/".equals(uri) && "true".equals(switchaccount)){
			chain.doFilter(req, res);
			return;
		}/*else if (!StringUtils.containsIgnoreCase(uri, "site-sso") && !StringUtils.containsIgnoreCase(uri, "sitesso") && !StringUtils.containsIgnoreCase(uri, "callback") && !StringUtils.containsIgnoreCase(uri, "/home")) {
			//hReq.getRequestDispatcher("/?logout=true").forward(hReq, hRes);			
			hRes.sendRedirect("/sitesso/login");
			return;
		}*/
		/*
		if(StringUtils.equalsIgnoreCase(uri, "/reparo/overview/user-info")) {
			allowedOrigin = "http://local.cloud.ebay.com:5173";
			origin = hReq.getHeader("Origin");
			if(StringUtils.equalsIgnoreCase(origin, "https://local.cloud.ebay.com:5173") 
					|| StringUtils.equalsIgnoreCase(origin, "http://local.cloud.ebay.com:5174") 
					|| StringUtils.equalsIgnoreCase(origin, "https://local.cloud.ebay.com:5174")
					|| StringUtils.equalsIgnoreCase(origin, "https://reparo2ui.muse.qa.ebay.com")
					|| StringUtils.equalsIgnoreCase(origin, "https://reparo2ui.muse.vip.ebay.com")
					|| StringUtils.equalsIgnoreCase(origin, "https://secdev.reparo2ui.muse.qa.ebay.com")
					|| StringUtils.equalsIgnoreCase(origin, "https://secdev.reparo2ui.muse.sddz.ebay.com")
					|| StringUtils.equalsIgnoreCase(origin, "https://reparo.muse.vip.ebay.com")){
				allowedOrigin = origin;
	    		hRes.setHeader("Access-Control-Allow-Origin", allowedOrigin);
	    		hRes.setHeader("Access-Control-Allow-Credentials", "true");
	    		hRes.setHeader("Access-Control-Allow-Methods", "GET, POST, DELETE, PUT, OPTIONS, HEAD");
	    		hRes.setHeader("Access-Control-Allow-Headers", "*");        
    			hRes.setStatus(401);
    			return;
			}
		}*/
    	Boolean result = LoginUtil.loginSiteSSO(hReq, hRes, ipAddress, false);
    	if(result==null){     		
    		return;
    	}else if(result){
    		trackUserLogin("SiteSSO", uri, ipAddress, port, hReq, null, false);
    		
    		/*
    		String rUrl = "/";	
    		if(StringUtils.containsIgnoreCase(uri, "sitesso/login") && StringUtils.startsWithIgnoreCase(queryString, "referer=")) {    			
    			rUrl = queryString.substring(8);    			
    			hRes.sendRedirect(URLDecoder.decode(rUrl,"UTF-8"));
    			return;
    		}
    		hRes.sendRedirect(rUrl);
			return;*/
			chain.doFilter(req, res);
			return;
    	}
		
		if ("/".equals(uri)) {
			chain.doFilter(req, res);
			return;
		}else if ("/sitesso/login".equals(uri)) {
			hReq.getRequestDispatcher("/?logout=true").forward(hReq, hRes);
			return;
		}

		trackUserLogin("failed login", uri, ipAddress, port, hReq, failedLogin, false);
		if (PaasContext.getBooleanProperty("auth.basic", true)) {
			String s = "Basic realm=\"Service Login\n You must enter valid password to access this resource.\"";
			hRes.setHeader("WWW-Authenticate", s);
			hRes.setStatus(401);
			return;
		} else {
			if (!"GET".equalsIgnoreCase(hReq.getMethod())) {
				// unauthorized
				hRes.setStatus(401);
				return;
			}

			if (!StringUtils.isBlank(failedLogin) && StringUtils.startsWithIgnoreCase(failedLogin, "X-Auth-Token")) {
				// unauthorized
				hRes.sendError(401, "Keystone token auth failed, please renew your token");
				return;
			}

			String p = URLEncoder.encode(uri, "UTF-8");
			if (hReq.getQueryString() != null) {
				p += URLEncoder.encode("?" + hReq.getQueryString(), "UTF-8");
			}
			String url = PaasContext.getProperty("reparo.uri") + PaasContext.getProperty("auth.loginpage", "/")
					+ "?page=" + p;
			hRes.sendRedirect(url);
			LOG.DEBUG(this, "Login redirect: " + ipAddress);
			return;
		}
	}

	private static String resolveSafeUiReturnUrlFromHeaders(String refererHeader, String originHeader) {
		String candidate = StringUtils.trimToNull(refererHeader);
		if (StringUtils.isBlank(candidate)) {
			candidate = StringUtils.trimToNull(originHeader);
		}
		if (StringUtils.isBlank(candidate)) {
			return null;
		}
		try {
			URL url = new URL(candidate);
			String scheme = url.getProtocol();
			String host = url.getHost();
			if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
				return null;
			}
			if (StringUtils.isBlank(host) || !StringUtils.endsWithIgnoreCase(host, ".ebay.com")) {
				return null;
			}
			String normalized = scheme + "://" + url.getAuthority() + "/";
			if (StringUtils.containsIgnoreCase(normalized, "/sitesso/login")
					|| StringUtils.containsIgnoreCase(normalized, "/site-sso/callback")) {
				return null;
			}
			return normalized;
		} catch (Exception ignore) {
			return null;
		}
	}
	
	

	private void trackUserLogin(String method, String uri, String ipAddress, int port, HttpServletRequest req,
			String failedLogin, boolean forceTrack) {
		try {
			if(StringUtils.equalsIgnoreCase((String)req.getAttribute(LoginUtil.AUTH_COOKIE_NAME), "_REPARO_ADMIN")
					&& failedLogin == null && StringUtils.isNotBlank(req.getHeader("X-EBAY-TF-AUTHORIZATION"))) {
				LOG.INFO(this, "Request carrying TF token succeeded via " + method + ": " + uri);
			}
		}catch(Exception ignore) {}
		boolean track = PaasContext.getBooleanProperty("auth.track.userlogin", false) || forceTrack;
		String loginUser;
		if (!track || uri == null || uri.startsWith("/img/") || uri.startsWith("/css/") || uri.startsWith("/js/")) {
			return;
		}
		LOG.INFO(this, "start to track user login");
		DBManager dbManager = DBManager.getInstance();
		if (dbManager == null) {
			// not ready yet
			return;
		}
		LOG.INFO(this, "start to track user login to db");
		loginUser = (String) req.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
		String userRole = (String) req.getAttribute(LoginUtil.AUTH_ROLE);
		if (loginUser == null && failedLogin != null) {
			// when login failed
			loginUser = failedLogin;
		}
		String host = PaasContext.getHostname();
		if(StringUtils.containsIgnoreCase(host, ",")) {
			host = host.substring(0, host.indexOf(","));
		}
		String insertSql = "insert into reparo_user_login(remote_ip,uri,method,host_name,login_user,user_role,date_created,port) "
				+ "values(?,?,?,?,?,?,?,?)";
		try {
			Date now = new Date();
			int rowsUpdated = DBAccess.update(insertSql,
					ipAddress,
					uri,
					method,
					host,
					StringUtils.left(loginUser, 100),
					userRole,
					new java.sql.Timestamp(now.getTime()),
					port);
			if (rowsUpdated <= 0) {
				LOG.ERROR(this, "Failure to track user login.");
			}
		} catch (Exception e) {
			LOG.ERROR(this, "Failure to track user login." + e.getMessage());
			// do nothing
		}
	}

	public void init(FilterConfig config) throws ServletException {
		// noop
	}

	public void destroy() {
		// noop
	}
}
