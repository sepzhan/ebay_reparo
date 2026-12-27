package com.ebay.cloud.reparo.auth;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URL;
import java.net.URLDecoder;
import java.security.MessageDigest;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.TimeZone;
import java.util.regex.Pattern;

import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import javax.ws.rs.client.Client;
import javax.ws.rs.client.ClientBuilder;
import javax.ws.rs.client.WebTarget;
import javax.xml.bind.DatatypeConverter;

import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.util.EntityUtils;
import org.codehaus.jettison.json.JSONObject;

import com.auth0.jwt.JWT;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.StringEncrypter;
import com.ebay.platform.security.sso.config.ProviderConfig;
import com.ebay.platform.security.sso.config.SiteSsoConfig;
import com.ebay.platform.security.sso.context.ServletRequestContext;
import com.ebay.platform.security.sso.core.SiteSsoProcessor;
import com.ebay.platform.security.sso.domain.ProcessorResponse;
import com.ebay.platform.security.sso.domain.UserSession;
import com.ebay.platform.security.sso.providers.ProviderFactory;
import com.ebay.platform.security.sso.providers.impl.DefaultProviderFactory;
import com.ebay.platform.security.trustfabric.ServiceTokenValidator;
import com.ebay.platform.security.trustfabric.SessionTokenValidator;
import com.ebay.platform.security.trustfabric.domain.ServicePrincipal;
import com.ebay.platform.security.trustfabric.domain.SessionPrincipal;

public class LoginUtil {
    public static final String AUTH_ISSU = "reparosu";
	public static final String AUTH_ISHWDIAG = "reparohwdiag";
    public static final String AUTH_ISADMIN = "reparoau";
    public static final String AUTH_ISCORE = "reparocu";
    public static final String AUTH_ROLE = "reparor";
    public static final String AUTH_COOKIE_NAME = "reparoc";
    public static final String SSO_COOKIE_NAME = "S_ID";
    public static final String AUTH_COOKIE_USER = "reparou";
    public static final String AUTH_COOKIE_NAME_SECURE = "reparocs";
    public static final String AUTH_COOKIE_ERROR = "reparoe";
    public static final String AUTH_COOKIE_STATE = "reparos";
    public static final String USER_NAME = "reparoun";
    public static final String PASSWORD = "reparopw";
    public static final String ROLE_ADMIN = "Administrator";
    public static final String ROLE_CORE = "Core";
    public static final String ROLE_PUBLIC = "Public";
    public static final String ROLE_UNAUTHENTICATED = "Unauthenticated";
    public static final String AUTH_REGION = "authregion";

    private static final String IPV4_REGEX = "(([0-1]?[0-9]{1,2}\\.)|(2[0-4][0-9]\\.)|(25[0-5]\\.)){3}(([0-1]?[0-9]{1,2})|(2[0-4][0-9])|(25[0-5]))";
   private static Pattern IPV4_PATTERN = Pattern.compile(IPV4_REGEX);

    
    public static Boolean loginSiteSSO(HttpServletRequest hReq, HttpServletResponse hRes, String ipAddress, boolean isSysAcct) {
    	
    	String user = hReq.getParameter(LoginUtil.USER_NAME);
    	final String password = hReq.getParameter(LoginUtil.PASSWORD);
        
        String token = null;
        String newUser=null;
        
		Map<String, String> tokenInfo = null;
		if (StringUtils.isNotBlank(user) && StringUtils.isNotBlank(password)) {
			String cachedBasicAuthMd5 = getUserBasicAuthMD5(user);
			if (StringUtils.isNotBlank(cachedBasicAuthMd5)
					&& StringUtils.equalsIgnoreCase(cachedBasicAuthMd5, messageDigestMd5(user + ":" + password))) {
				String userToken = getUserBasicKeystoneToken(user);
				if (StringUtils.isNotBlank(userToken)) {
					tokenInfo = getUserBasicAuthKeystoneTokenDetail(userToken);
					try {
						LOG.DEBUG(LoginUtil.class, "get cached token for admin user :"+user+" with password: "+StringEncrypter.strEncrypt(password));
					} catch (Exception ignore) {}
				}
			}
		
        	if(tokenInfo == null ||  !tokenInfo.containsKey("expires")) {
        		try {
        			tokenInfo= Authenticate.getKeystoneToken(null, user, password, null, isSysAcct,null); 
        		}catch(Exception ignore) {}
        	}
        	if (null != tokenInfo) {
        		token=tokenInfo.get("token");
            	newUser=tokenInfo.get("username");
        	}
        	//handle api key account
        	if (user==null || (newUser!=null && ! user.equals(newUser))){
        		user=newUser;
        	}
        	boolean valid = validToken(token);
        	if (valid){
				cacheUserKeystoneToken(user, password, token, tokenInfo);
            	final AuthManager authManager = AuthManager.getInstance();
                boolean isSU = authManager.isSU(user);
                boolean isAdmin = isSU || authManager.isAdmin(user);
                boolean isCore = isSU || isAdmin || authManager.isCore(user);
                authManager.clearCache(user);
                cookieUser(hReq, hRes, user, password, isSU, isAdmin, isCore);
            	return true;
            }else {
            	hReq.setAttribute("rstate", token);   
            }
		}else {
			if (PaasContext.isStaging()) {
				try {
					hRes.sendRedirect("/?switchaccount=true");
				}catch(Exception ignore) {}
				return null;				
			}else {
				Boolean result = siteSSOLogin(hReq, hRes);
		    	return result;			
		    }
			
	        
		}
		
    	LOG.WARN(LoginUtil.class, "User: " + user + " FAILED auth from: " + ipAddress);
    	return false;
        
    }
    
//    public static Boolean loginSSOCallBack(HttpServletRequest hReq, HttpServletResponse hRes) {
//           
//    	Boolean result = siteSSOLogin(hReq, hRes);
//		return result;
//           
//    }
    
    
    public static boolean login(HttpServletRequest hReq, HttpServletResponse hRes, 
            String user, String password, String ipAddress, boolean isSysAcct) {
            if (StringUtils.isBlank(user) || StringUtils.isBlank(password)) {
                return false;
            }

            // Backdoor auth for issues in production with LDAP.
            String token = null;
            String newUser=null;
            boolean authorized = false;
            if (!authorized) {
    			Map<String, String> tokenInfo = null;
    			if (StringUtils.startsWith(user, "_")) {
    				String cachedBasicAuthMd5 = getUserBasicAuthMD5(user);
    				if (StringUtils.isNotBlank(cachedBasicAuthMd5)
    						&& StringUtils.equalsIgnoreCase(cachedBasicAuthMd5, messageDigestMd5(user + ":" + password))) {
    					String userToken = getUserBasicKeystoneToken(user);
    					if (StringUtils.isNotBlank(userToken)) {
    						tokenInfo = getUserBasicAuthKeystoneTokenDetail(userToken);
    						try {
    							LOG.DEBUG(LoginUtil.class, "get cached token for admin user :"+user+" with password: "+StringEncrypter.strEncrypt(password));
    						} catch (Exception ignore) {}
    					}
    				}
    			}
            	//default one
            	if(tokenInfo == null ||  !tokenInfo.containsKey("expires")) {
            		
            		if(null != tokenInfo && !tokenInfo.containsKey("expires")){
                			LOG.INFO(LoginUtil.class, String.format("need to re-generate token for user %s with expires date", user));
                		}
            		try {
            			tokenInfo= Authenticate.getKeystoneToken(null, user, password, null, isSysAcct,null); 
            		}catch(Exception ignore) {}
            	}
            	if (null != tokenInfo) {
            		token=tokenInfo.get("token");
                	newUser=tokenInfo.get("username");
            	}
            	//handle api key account
            	if (user==null || (newUser!=null && ! user.equals(newUser))){
            		user=newUser;
            	}
            	
            	if (!validToken(token)){
            		if (PaasContext.getBooleanProperty("auth.ldap.enable", false) || 
            				//support system account ldap login, need turn off later
            				(StringUtils.startsWith(user, "_") && PaasContext.getBooleanProperty("auth.reparoapi.ldap.enable", false))) {
            			authorized = Authenticate.authenticateByLDAP(user, password);
            		} 
    			} else {
    				// Cache token
    				cacheUserKeystoneToken(newUser, password, token, tokenInfo);
    			}
            	if (authorized ||validToken(token)) {
	            	final AuthManager authManager = AuthManager.getInstance();
	                boolean isSU = authManager.isSU(user);
	                boolean isAdmin = isSU || authManager.isAdmin(user);
	                boolean isCore = isSU || isAdmin || authManager.isCore(user);
	                authManager.clearCache(user);
	                cookieUser(hReq, hRes, user, password, isSU, isAdmin, isCore);
	            	return true;
                } else {
                	hReq.setAttribute("rstate", token);      		
                	return false;
                }           
            } else {
                LOG.WARN(LoginUtil.class, "User: " + user + " FAILED auth from: " + 
                    ipAddress);
                return false;
            }
        }

    
    private static Boolean siteSSOLogin(HttpServletRequest hReq, HttpServletResponse hRes) {
    	LOG.INFO(LoginUtil.class, "start sitesso login");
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
		LOG.INFO(LoginUtil.class, "start sitesso config setting");
		
		
		if(PaasContext.isDev() || PaasContext.isStaging()) {						
			try {
				final String url = hReq.getRequestURI();
				if(url.contains("/logout")) {					
					hRes.sendRedirect("/?switchaccount=true");
					return null;
				}				
			}catch(Exception e) {}
			final AuthManager authManager = AuthManager.getInstance();
			String user="_REPARO_ADMIN";
			authManager.clearCache(user);
            cookieUser(hReq, hRes, user, "unknown", true, true, true);
            return true;
		}
		
		
		SiteSsoConfig siteSsoConfig = new SiteSsoConfig();
		siteSsoConfig.put("sitesso.cookie.secure", true);
		siteSsoConfig.put("sitesso.cookie.domain",".ebay.com");
		siteSsoConfig.put("sitesso.cookie.name",SSO_COOKIE_NAME);
		siteSsoConfig.put("sitesso.oidc.scopes", "openid,reparotess");
		siteSsoConfig.put("sitesso.filter.allowed-cross-domains","https://local.cloud.ebay.com:5174,http://local.cloud.ebay.com:5174,https://local.cloud.ebay.com:5173,http://local.cloud.ebay.com:5173,https://reparo2ui.muse.qa.ebay.com,https://reparo2ui.muse.vip.ebay.com,https://secdev.reparo2ui.muse.qa.ebay.com,https://secdev.reparo2ui.muse.sddz.ebay.com,https://reparo.muse.vip.ebay.com");
		siteSsoConfig.put("sitesso.oidc.auth-redirect-url", PaasContext.getProperty("reparo.uri")+"/site-sso/callback");
		siteSsoConfig.put("sitesso.session.patronus-key-ref", "/reparotess/sitesso/session-key");
		siteSsoConfig.put("sitesso.session.patronus-key-auto-generate", true);
		ProviderFactory factory = new DefaultProviderFactory(providerConfig);
		SiteSsoProcessor processor = new SiteSsoProcessor(siteSsoConfig,
				factory);
		String uri = hReq.getRequestURI();
		String queryString = hReq.getQueryString();
		HttpSession session = null;
		try {
			session = hReq.getSession();
		} catch (Exception ignore) {
			// ignore
		}

		// Capture the UI return target (if any) so that when SSO completes and the
		// underlying processor redirects to a default location (e.g. /home), we can
		// send the user back to the ReparoUI app instead of Reparo classic.
		try {
			if (session != null && !StringUtils.containsIgnoreCase(uri, "/site-sso/callback")) {
				String refererParam = null;
				try {
					refererParam = hReq.getParameter("referer");
				} catch (Exception ignore) {
					// ignore
				}
				String uiReturn = resolveSafeUiReturnUrl(refererParam, queryString, hReq.getHeader("Referer"), hReq.getHeader("Origin"));
				if (StringUtils.isNotBlank(uiReturn)) {
					session.setAttribute("tReferer", uiReturn);
				}
			}
		} catch (Exception ignore) {
			// ignore
		}

		/*
		HttpSession session = hReq.getSession();
		String tReferer = null;
		try {
			if(session!=null) {
				tReferer = (String)session.getAttribute("tReferer");
			}
		}catch(Exception ignore) {}*/

		ServletRequestContext context = new ServletRequestContext(hReq, hRes);
		ProcessorResponse processorResponse = processor.doProcess(context);
		LOG.INFO(LoginUtil.class, "start sitesso process result>>"+processorResponse.getStatus()+">>>"+uri+">>>"+queryString);
		switch (processorResponse.getStatus()) {
			case REDIRECT:{
				try {
					String url = processorResponse.getLocation();
					
					if(url.contains("/logout")) {
						try {
							CustomHttpClient client = NetworkUtil.getHttpClient(60000, false);	        	      
					        HttpGet method = new HttpGet(url);
					        HttpResponse resp = client.execute(method); 
					        String content = EntityUtils.toString(resp.getEntity());
				        LOG.INFO(LoginUtil.class, "logout response>>>"+content);
						}catch(Exception ignore) {}
						hRes.sendRedirect("/?switchaccount=true");
					} else {
						String rUrl = processorResponse.getLocation();
						if (StringUtils.containsIgnoreCase(uri, "/site-sso/callback")
								&& (StringUtils.equalsIgnoreCase(rUrl, "/home") || StringUtils.equalsIgnoreCase(rUrl, "/"))) {
							String tReferer = null;
							try {
								if (session != null) {
									tReferer = (String) session.getAttribute("tReferer");
									session.removeAttribute("tReferer");
								}
							} catch (Exception ignore) {
								// ignore
							}
							if (StringUtils.isNotBlank(tReferer)) {
								LOG.INFO(LoginUtil.class, "sso redirect override to UI>>>" + tReferer);
								hRes.sendRedirect(tReferer);
								return null;
							}else if(StringUtils.equalsIgnoreCase(rUrl, "/home")) {
								LOG.INFO(LoginUtil.class, "sso redirect override to UI>>>https://reparo.muse.vip.ebay.com/");
								hRes.sendRedirect("https://reparo.muse.vip.ebay.com/");
								return null;
							}
						}
		    			/*
		    			if(StringUtils.containsIgnoreCase(rUrl, "user-info")) {
		    				String allowedOrigin = "http://local.cloud.ebay.com:5173";
		    				String origin = hReq.getHeader("Origin");
		    				if(StringUtils.equalsIgnoreCase(origin, "http://local.cloud.ebay.com:5174")){
		    					allowedOrigin = origin;
		    				}
		    				hRes.addHeader("Access-Control-Allow-Origin", allowedOrigin);
		    				hRes.addHeader("Access-Control-Allow-Credentials", "true");
		    				hRes.addHeader("Access-Control-Allow-Methods", "GET, POST, DELETE, PUT, OPTIONS, HEAD");
		    				hRes.addHeader("Access-Control-Allow-Headers", "*"); 		    				
		    			}*/
		    			/*
		    			if(StringUtils.startsWithIgnoreCase(queryString, "referer=")) {
		    				try {
			    				String ref = queryString.substring(8);			    				
			    				session.setAttribute("tReferer", ref);
		    				}catch(Exception ignore) {}
		    			}*/
		    			LOG.INFO(LoginUtil.class, "sso redirect2>>>"+rUrl+">>>"+uri+">>>"+queryString);
						hRes.sendRedirect(rUrl);
					}
				}catch(Exception e) {}
				return null;
			}
			case EXCLUDED:
			case LOGGED_IN: {
				String user = null;
				String roles = null;
				try {
					UserSession us = processorResponse.getUserSession();
					user = us.getUser();
					roles = us.getClaims().get("perms").toString();
					LOG.INFO(LoginUtil.class, "got roles from idm>>>"+user+"_"+roles);
				}catch(Exception ignore) {}
				if(StringUtils.isBlank(user)) {
					return false;
				}
				final AuthManager authManager = AuthManager.getInstance();
				boolean isIdmSU = StringUtils.containsIgnoreCase(roles, "auth.su");
				boolean isIdmAdmin = StringUtils.containsIgnoreCase(roles, "auth.admin");
				boolean isIdmCore = StringUtils.containsIgnoreCase(roles, "auth.core");
	            boolean isSU = authManager.isSUWithoutCache(user) || isIdmSU;
	            boolean isAdmin = isSU || authManager.isAdminWithoutCache(user) || isIdmAdmin;
	            boolean isCore = isSU || isAdmin || authManager.isCoreWithoutCache(user) || isIdmCore;
	            boolean isBulkDelete = StringUtils.containsIgnoreCase(roles, "bulk.delete");
	            boolean isSKUEditor = StringUtils.containsIgnoreCase(roles, "sku.editor");
	            boolean isHWDiag = StringUtils.containsIgnoreCase(roles, "auth.hwdiag");
	            boolean isMAFDcts = StringUtils.containsIgnoreCase(roles, "maf.dcts");
	            
	            authManager.clearCache(user);
	            cookieUser(hReq, hRes, user, "unknown", isSU, isAdmin, isCore, Boolean.valueOf(isHWDiag));
	            try {
	                CacheManager.getInstance().set(AuthManager.getHWDiagnoserCacheKey(user), Boolean.valueOf(isHWDiag), 3600*24);
	            }catch(Exception ignore) {}
	            
	            try {
	            	String userList = (String)(CacheManager.getInstance().get("idm.su.users"));
		            if(isIdmSU) {
		            	if(!StringUtils.containsIgnoreCase(userList, user)) {    			
			            	CacheManager.getInstance().set("idm.su.users", (StringUtils.isBlank(userList)?"":(userList+","))+user, 3600*24);
		        		}
		            }else {
		            	if(StringUtils.containsIgnoreCase(userList, user)) {    			
			            	CacheManager.getInstance().set("idm.su.users", userList.replaceAll(user,""), 3600*24);
		        		}
		            }
	            }catch(Exception ignore) {}
	            
	            try {
	            	String userList = (String)(CacheManager.getInstance().get("idm.core.users"));
		            if(isIdmCore) {
		            	if(!StringUtils.containsIgnoreCase(userList, user)) {    			
			            	CacheManager.getInstance().set("idm.core.users", (StringUtils.isBlank(userList)?"":(userList+","))+user, 3600*24);
		        		}
		            }else {
		            	if(StringUtils.containsIgnoreCase(userList, user)) {    			
			            	CacheManager.getInstance().set("idm.core.users", userList.replaceAll(user,""), 3600*24);
		        		}
		            }
	            }catch(Exception ignore) {}
	            
	            try {
	            	String userList = (String)(CacheManager.getInstance().get("idm.admin.users"));
		            if(isIdmAdmin) {
		            	if(!StringUtils.containsIgnoreCase(userList, user)) {    			
			            	CacheManager.getInstance().set("idm.admin.users", (StringUtils.isBlank(userList)?"":(userList+","))+user, 3600*24);
		        		}
		            }else {
		            	if(StringUtils.containsIgnoreCase(userList, user)) {    			
			            	CacheManager.getInstance().set("idm.admin.users", userList.replaceAll(user,""), 3600*24);
		        		}
		            }
	            }catch(Exception ignore) {}
	            
	            try {
	            	String userList = (String)(CacheManager.getInstance().get("idm.bulk.delete"));
		            if(isBulkDelete) {
		            	if(!StringUtils.containsIgnoreCase(userList, user)) {    			
			            	CacheManager.getInstance().set("idm.bulk.delete", (StringUtils.isBlank(userList)?"":(userList+","))+user, 3600*24);
		        		}
		            }else {
		            	if(StringUtils.containsIgnoreCase(userList, user)) {    			
			            	CacheManager.getInstance().set("idm.bulk.delete", userList.replaceAll(user,""), 3600*24);
		        		}
		            }
	            }catch(Exception ignore) {}
	            
	            try {
	            	String userList = (String)(CacheManager.getInstance().get("idm.sku.editor"));
		            if(isSKUEditor) {
		            	if(!StringUtils.containsIgnoreCase(userList, user)) {    			
			            	CacheManager.getInstance().set("idm.sku.editor", (StringUtils.isBlank(userList)?"":(userList+","))+user, 3600*24);
		        		}
		            }else {
		            	if(StringUtils.containsIgnoreCase(userList, user)) {    			
			            	CacheManager.getInstance().set("idm.sku.editor", userList.replaceAll(user,""), 3600*24);
		        		}
		            }
	            }catch(Exception ignore) {}
	            
	            
	            try {
	            	String userList = (String)(CacheManager.getInstance().get("idm.hwdiag.users"));
		            if(isHWDiag) {
		            	if(!StringUtils.containsIgnoreCase(userList, user)) {    			
			            	CacheManager.getInstance().set("idm.hwdiag.users", (StringUtils.isBlank(userList)?"":(userList+","))+user, 3600*24);
		        		}
		            }else {
		            	if(StringUtils.containsIgnoreCase(userList, user)) {    			
			            	CacheManager.getInstance().set("idm.hwdiag.users", userList.replaceAll(user,""), 3600*24);
		        		}
		            }
	            }catch(Exception ignore) {}
	            
	            
	            try {
	            	String userList = (String)(CacheManager.getInstance().get("idm.maf.dcts"));
		            if(isMAFDcts) {
		            	if(!StringUtils.containsIgnoreCase(userList, user)) {    			
			            	CacheManager.getInstance().set("idm.maf.dcts", (StringUtils.isBlank(userList)?"":(userList+","))+user, 3600*24);
		        		}
		            }else {
		            	if(StringUtils.containsIgnoreCase(userList, user)) {    			
			            	CacheManager.getInstance().set("idm.maf.dcts", userList.replaceAll(user,""), 3600*24);
		        		}
		            }
	            }catch(Exception ignore) {}
	            
				return true;
	        	
			}
			case DENY:
			case ERROR: {
				return false;
			}
		}
		return false;
	}

	private static String resolveSafeUiReturnUrl(String refererParam, String queryString, String refererHeader, String originHeader) {
		String candidate = StringUtils.trimToNull(refererParam);
		if (StringUtils.isBlank(candidate)) {
			try {
				if (StringUtils.startsWithIgnoreCase(queryString, "referer=")) {
					candidate = queryString.substring(8);
					candidate = URLDecoder.decode(candidate, "UTF-8");
				}
			} catch (Exception ignore) {
				candidate = null;
			}
		}
		if (StringUtils.isBlank(candidate)) {
			candidate = StringUtils.trimToNull(refererHeader);
		}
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

    private static boolean validToken(String token) {
		return token !=null && StringUtils.length(token) > 20 && !StringUtils.contains(token, "Token Resync");
	}

	public static boolean loginByIAFToken(HttpServletRequest hReq, HttpServletResponse hRes, 
        final String iaftoken) {
        if (Authenticate.isExpiredIAFToken(iaftoken)) {
            LOG.DEBUG(LoginUtil.class, "IAF token expired, auth required");
            return false;
        }
        final String userid = Authenticate.validateIAFToken(iaftoken);
        if (userid != null) {
            final AuthManager authManager = AuthManager.getInstance();
            boolean isSU = authManager.isSU(userid);
            boolean isAdmin = isSU || authManager.isAdmin(userid);
            boolean isCore = isSU || isAdmin || authManager.isCore(userid);
            authManager.clearCache(userid);
            cookieUser(hReq, hRes, userid, "unknown", isSU, isAdmin, isCore);
            return true;
        }
        LOG.DEBUG(LoginUtil.class, "IAF token invalid, auth required");
        return false;
    }
    
	public static boolean loginByKeystoneToken(HttpServletRequest hReq, HttpServletResponse hRes,
			final String keystoneToken) {
		// Check cache first
		Map<String, String> result = getUserKeystoneTokenDetail(keystoneToken);
		Boolean cacheMissed = (result == null || result.isEmpty());
		if (cacheMissed) {
			result = Authenticate.validateKeystoneToken(keystoneToken);
		}

		final String userid = result.get("username");
		if (userid != null) {
			final AuthManager authManager = AuthManager.getInstance();
			boolean isSU = authManager.isSU(userid);
			boolean isAdmin = isSU || authManager.isAdmin(userid);
			boolean isCore = isSU || isAdmin || authManager.isCore(userid);
			authManager.clearCache(userid);
			cookieUser(hReq, hRes, userid, "unknown", isSU, isAdmin, isCore);
			// final String token = result.get("token");
			if (cacheMissed) {
				cacheUserKeystoneToken(userid, null, keystoneToken, result);
			}
			return true;
		}
		LOG.DEBUG(LoginUtil.class, "Keystone token invalid, auth required");
		return false;
	}
	
	
	public static boolean loginByFEToken(HttpServletRequest hReq, HttpServletResponse hRes,
			final String feToken) {

		final String userid = feToken;
		if (userid != null) {
			final AuthManager authManager = AuthManager.getInstance();
			boolean isSU = authManager.isSU(userid);
			boolean isAdmin = isSU || authManager.isAdmin(userid);
			boolean isCore = isSU || isAdmin || authManager.isCore(userid);
			authManager.clearCache(userid);
			cookieUser(hReq, hRes, userid, "unknown", isSU, isAdmin, isCore);			
			return true;
		}		
		return false;
	}
	
	
	public static boolean loginBySiteSSOToken(HttpServletRequest hReq, HttpServletResponse hRes,
			final String clientIp, String serviceToken, String sessionToken) {
		try {
			if(StringUtils.startsWithIgnoreCase(sessionToken,"Bearer ")) {
				sessionToken = sessionToken.substring(7);
			}
			if(StringUtils.startsWithIgnoreCase(serviceToken,"Bearer ")) {
				serviceToken = serviceToken.substring(7);
			}
			ServiceTokenValidator serviceTokenValidator = new ServiceTokenValidator("reparotess", "production", "pre-production");
			SessionTokenValidator sessionTokenValidator = new SessionTokenValidator("reparotess", serviceTokenValidator);
			SessionPrincipal sessionPrincipal = sessionTokenValidator.validate(sessionToken, serviceToken, clientIp);
			Map<String, String> loginResult = buildTokenLoginResult(sessionPrincipal.getName(), null);
			return cookieCachedLoginResult(hReq, hRes, loginResult);
		}catch(Exception e) {
			LOG.ERROR(LoginUtil.class, e, "Failure loginBySiteSSOToken on "+clientIp+">>>"+e.getMessage());
		}
		LOG.DEBUG(LoginUtil.class, "SiteSSO token invalid, auth required");
		return false;
	}
	
	
	public static boolean loginByTFToken(HttpServletRequest hReq, HttpServletResponse hRes,
			final String clientIp, String serviceToken) {
		try {
			if(StringUtils.startsWithIgnoreCase(serviceToken,"Bearer ")) {
				serviceToken = serviceToken.substring(7);
			}
			try {
				LOG.INFO(LoginUtil.class, "loginByTFToken on "+clientIp+">>>"+StringUtils.right(serviceToken, 10));
			}catch(Exception ignore) {}
			final String normalizedServiceToken = serviceToken;
			Map<String, String> cachedLoginResult = getCachedTokenLoginResult("tf_service_token", clientIp,
					normalizedServiceToken);
			if(cookieCachedLoginResult(hReq, hRes, cachedLoginResult)) {
				return true;
			}
			ServiceTokenValidator serviceTokenValidator;
			if(PaasContext.isDev() && !"1".equals(PaasContext.getBuildId())) {
				serviceTokenValidator = new ServiceTokenValidator("reparotess", "qa");
			}else {
				serviceTokenValidator = new ServiceTokenValidator("reparotess", "production", "pre-production", "staging");
			}
			ServicePrincipal servicePrincipal = serviceTokenValidator.validate(normalizedServiceToken, clientIp);
			String region = null;
			String realm = "";
			try {
				realm = servicePrincipal.getRealm();
				Map<?, ?> claims = servicePrincipal.getClaims();
				if(claims != null) {
					for(Object claimValue : claims.values()) {
						if(claimValue != null && StringUtils.containsIgnoreCase(claimValue.toString(), ".sddz.")) {
							region = "SDDZ";
							break;
						}
					}
				}
			}catch(Exception ignore) {}
			LOG.INFO(LoginUtil.class, "Success loginByTFToken on "+clientIp+">>>"+servicePrincipal.getName());
			LOG.INFO(LoginUtil.class, "Success loginByTFToken on "+clientIp+">>>"+realm);
			String tfPrincipalName = servicePrincipal.getName();
			String userid = getEffectiveTfUserId(tfPrincipalName);
			Map<String, String> loginResult = buildTokenLoginResult(userid, region);
			applyTfRoleOverrides(tfPrincipalName, loginResult);
			cacheTokenLoginResult("tf_service_token", clientIp, normalizedServiceToken, loginResult);
			return cookieCachedLoginResult(hReq, hRes, loginResult);
		}catch(Exception e) {
			String jwtLogInfo = isTfDiagnosticClientIp(clientIp)
					? "; " + getUnverifiedJwtLogInfo(serviceToken) : "";
			LOG.ERROR(LoginUtil.class, e,
					"Failure loginByTFToken on "+clientIp+">>>"+e.getMessage()+jwtLogInfo);
		}
		LOG.DEBUG(LoginUtil.class, "SiteSSO token invalid, auth required");
		return false;
	}

	static String getEffectiveTfUserId(String userid) {
		if(StringUtils.equalsIgnoreCase(userid, "reparotess")) {
			return "_REPARO_ADMIN";
		}
		if(StringUtils.equalsIgnoreCase(userid, "tessmaster")) {
			return "_tess_reparo_control";
		}
		if(StringUtils.equalsIgnoreCase(userid, "delos")) {
			return "_hadoop_robot";
		}
		if(StringUtils.equalsIgnoreCase(userid, "dctsstreamlittess")
				|| StringUtils.equalsIgnoreCase(userid, "dctsapi")
				|| StringUtils.equalsIgnoreCase(userid, "dctsairflow")) {
			return "_DCTS_ADMIN";
		}
		if(StringUtils.equalsIgnoreCase(userid, "sdssam")) {
			return "_service_sds";
		}
		if(StringUtils.equalsIgnoreCase(userid, "ebaysnq")) {
			return "_cms_snuser";
		}
		if(StringUtils.equalsIgnoreCase(userid, "dpaa")) {
			return "_cap_service";
		}
		if(StringUtils.equalsIgnoreCase(userid, "cassinfrapi")
				|| StringUtils.equalsIgnoreCase(userid, "cassiniopsappapi")
				|| StringUtils.equalsIgnoreCase(userid, "jengasyncop")
				|| StringUtils.equalsIgnoreCase(userid, "jenga")
				|| StringUtils.equalsIgnoreCase(userid, "cassinicontroller")) {
			return "_UDNS_MIT";
		}
		return userid;
	}

	static void applyTfRoleOverrides(String tfPrincipalName, Map<String, String> loginResult) {
		if(StringUtils.equalsIgnoreCase(tfPrincipalName, "tess2inventory")) {
			loginResult.put(AUTH_ISADMIN, Boolean.TRUE.toString());
			loginResult.put(AUTH_ISCORE, Boolean.TRUE.toString());
		}
	}


	private static Map<String, String> getCachedTokenLoginResult(String cachePrefix, String clientIp,
			String serviceToken) {
		return getCachedTokenLoginResult(getTokenLoginCacheKey(cachePrefix, clientIp, serviceToken));
	}

	@SuppressWarnings("unchecked")
	private static Map<String, String> getCachedTokenLoginResult(String cacheKey) {
		try {
			if(StringUtils.isBlank(cacheKey)) {
				return null;
			}
			return (Map<String, String>)CacheManager.getInstance().get(cacheKey);
		}catch(Exception e) {
			return null;
		}
	}

	private static void cacheTokenLoginResult(String cachePrefix, String clientIp, String serviceToken,
			Map<String, String> loginResult) {
		cacheTokenLoginResult(getTokenLoginCacheKey(cachePrefix, clientIp, serviceToken), loginResult);
	}

	private static void cacheTokenLoginResult(String cacheKey, Map<String, String> loginResult) {
		try {
			if(loginResult == null || StringUtils.isBlank(loginResult.get("userid"))) {
				return;
			}
			if(StringUtils.isBlank(cacheKey)) {
				return;
			}
			int ttl = getTokenLoginCacheTtlSeconds();
			if(ttl <= 0) {
				return;
			}
			CacheManager.getInstance().set(cacheKey, loginResult, ttl);
		}catch(Exception ignore) {}
	}

	private static String getTokenLoginCacheKey(String cachePrefix, String clientIp, String serviceToken) {
		if(StringUtils.isBlank(clientIp) || StringUtils.isBlank(serviceToken)) {
			return null;
		}
		String cacheValue = clientIp.length() + ":" + clientIp + serviceToken;
		String md5 = messageDigestMd5(cacheValue);
		if(StringUtils.isBlank(md5)) {
			return null;
		}
		return PaasContext.getProperty("auth.token.login.cache.key", "AuthTokenLoginResult") + ":" + cachePrefix + ":" + md5;
	}

	private static int getTokenLoginCacheTtlSeconds() {
		int ttl = PaasContext.getIntProperty("auth.token.login.cache.ttl.seconds", 300);
		if(ttl < 0) {
			return 0;
		}
		if(ttl > 3600) {
			return 3600;
		}
		return ttl;
	}

	private static Map<String, String> buildTokenLoginResult(String userid, String region) {
		final AuthManager authManager = AuthManager.getInstance();
		boolean isSU = authManager.isSU(userid);
		boolean isAdmin = isSU || authManager.isAdmin(userid);
		boolean isCore = isSU || isAdmin || authManager.isCore(userid);
		authManager.clearCache(userid);
		Map<String, String> loginResult = new HashMap<String, String>();
		loginResult.put("userid", userid);
		loginResult.put(AUTH_ISSU, Boolean.toString(isSU));
		loginResult.put(AUTH_ISADMIN, Boolean.toString(isAdmin));
		loginResult.put(AUTH_ISCORE, Boolean.toString(isCore));
		if(StringUtils.isNotBlank(region)) {
			loginResult.put(AUTH_REGION, region);
		}
		return loginResult;
	}

	private static boolean cookieCachedLoginResult(HttpServletRequest hReq, HttpServletResponse hRes,
			Map<String, String> loginResult) {
		if(loginResult == null || StringUtils.isBlank(loginResult.get("userid"))) {
			return false;
		}
		String region = loginResult.get(AUTH_REGION);
		if(StringUtils.isNotBlank(region)) {
			hReq.setAttribute(AUTH_REGION, region);
		}
		cookieUser(hReq, hRes, loginResult.get("userid"), "unknown",
				Boolean.parseBoolean(loginResult.get(AUTH_ISSU)),
				Boolean.parseBoolean(loginResult.get(AUTH_ISADMIN)),
				Boolean.parseBoolean(loginResult.get(AUTH_ISCORE)));
		return true;
	}

    public static void error(HttpServletRequest hReq,
        HttpServletResponse hRes, String user, String error) {
        try {
            LOG.INFO(LoginUtil.class, "Login ERROR " + user + " : " + error); 
            addCookie(hReq, hRes, AUTH_COOKIE_ERROR, error);
        } catch (Exception e) {
            LOG.ERROR(LoginUtil.class, e, "Failure encrypting user auth cookie.");
        }
    }

    private static void addCookie(HttpServletRequest hReq, HttpServletResponse hRes, 
        String name, final String value) {

        Cookie c = new Cookie(name, value);
        c.setPath("/");
        c.setMaxAge(PaasContext.getIntProperty("auth.cookie.age", 24*60*60));
        String host = hReq.getHeader("Host");
        LOG.INFO(LoginUtil.class, "host for cookie " + host);
        if (host.indexOf(":") > 0) {
            host = host.substring(0, host.indexOf(":"));
        }
        if ((host.indexOf(".") > 0) && !IPV4_PATTERN.matcher(host).matches()) {
        	if(StringUtils.endsWithIgnoreCase(host, ".ebay.com")) {
        		if(PaasContext.isDev()) {
        			c.setDomain("qa.ebay.com");
        		}else {
        			c.setDomain("ebay.com");
        		}        		
        		LOG.INFO(LoginUtil.class, "set domian for cookie "+(PaasContext.isDev()?".qa":"")+".ebay.com");
        	}else {
        		c.setDomain(host.substring(host.indexOf(".")));
        		LOG.INFO(LoginUtil.class, "set domian for cookie "+host.substring(host.indexOf(".")));
        	}
        }else {
        	c.setDomain(host);
        	LOG.INFO(LoginUtil.class, "set domian for cookie "+host);
        }
        hRes.addCookie(c);
        LOG.INFO(LoginUtil.class, "added cookie "+c.toString());
    }
    
    
    private static void addSecureCookie(HttpServletRequest hReq, HttpServletResponse hRes, 
        String name, final String value) {

        Cookie c = new Cookie(name, value);
        c.setPath("/");
        c.setMaxAge(PaasContext.getIntProperty("auth.cookie.age", 24*60*60));
        String host = hReq.getHeader("Host");
        if (host.indexOf(":") > 0) {
            host = host.substring(0, host.indexOf(":"));
        }
        if ((host.indexOf(".") > 0) && !IPV4_PATTERN.matcher(host).matches()) {
        	if(StringUtils.endsWithIgnoreCase(host, ".ebay.com")) {
        		c.setDomain("ebay.com");
        	}else {
        		c.setDomain(host.substring(host.indexOf(".")+1));
        	}
        }else {
        	c.setDomain(host);
        }
        
		String sameSiteHeader = String.format("%s=%s; Domain=%s; Path=%s; Max-Age=%d; Secure; HttpOnly; SameSite=None",
                c.getName(), c.getValue(), c.getDomain(), c.getPath(), c.getMaxAge());
        hRes.addHeader("Set-Cookie", sameSiteHeader);
    }

    public static void recookieCore(HttpServletRequest hReq,
        HttpServletResponse hRes, String user) {
        try {
            LOG.INFO(LoginUtil.class, "Recookie " + user + " core-only");
			String sessId = getSessionId(hReq);
			boolean isHWDiag = sessId != null && "1".equals(
					Authenticate.validToken(sessId, Authenticate.ID_ISHWDIAG));
			String key = Authenticate.createToken(user, "unknown", false, false, true, isHWDiag);
            addCookie(hReq, hRes, AUTH_COOKIE_NAME, key);
			addSecureCookie(hReq, hRes, AUTH_COOKIE_NAME_SECURE, key);
        } catch (Exception e) {
            LOG.ERROR(LoginUtil.class, e, "Failure encrypting user auth cookie.");
        }
    }

    private static void cookieUser(HttpServletRequest hReq,
        HttpServletResponse hRes, String user, String password, 
        boolean isSU, boolean isAdmin, boolean isCore) {
		cookieUser(hReq, hRes, user, password, isSU, isAdmin, isCore, null);
	}

	private static void cookieUser(HttpServletRequest hReq,
		HttpServletResponse hRes, String user, String password,
		boolean isSU, boolean isAdmin, boolean isCore, Boolean isHWDiag) {
        try {
            LOG.INFO(LoginUtil.class, "Login " + user + 
                " isAdmin: " + isAdmin + " isCore: " + isCore); 
			boolean hwdiag = Boolean.TRUE.equals(isHWDiag);
			String key = Authenticate.createToken(user, password, isSU, isAdmin, isCore, hwdiag);
            addCookie(hReq, hRes, AUTH_COOKIE_NAME, key);
            addCookie(hReq, hRes, AUTH_COOKIE_USER, user);
            addSecureCookie(hReq, hRes, AUTH_COOKIE_NAME_SECURE, key);
            hReq.setAttribute(AUTH_COOKIE_NAME, user);
            hReq.setAttribute(AUTH_ISSU, Boolean.toString(isSU));
            hReq.setAttribute(AUTH_ISADMIN, Boolean.toString(isAdmin));
            hReq.setAttribute(AUTH_ISCORE, Boolean.toString(isCore));
			hReq.setAttribute(AUTH_ISHWDIAG, Boolean.toString(hwdiag));
            hReq.setAttribute(AUTH_ROLE, 
                isAdmin ? ROLE_ADMIN : (isCore ? ROLE_CORE : ROLE_PUBLIC));
            clearError(hReq, hRes);
        } catch (Exception e) {
            LOG.ERROR(LoginUtil.class, e, "Failure encrypting user auth cookie.");
        }
    }

    public static String getSessionId(HttpServletRequest hReq) {
        Cookie[] cookies = hReq.getCookies();
        if ((cookies == null) || (cookies.length == 0)) {
            return null;
        }

        for (int i = 0; i < cookies.length; i++) {
            if (cookies[i].getName().equals(AUTH_COOKIE_NAME) || cookies[i].getName().equals(AUTH_COOKIE_NAME_SECURE)) {
                if (Authenticate.validToken(cookies[i].getValue(), 
                    Authenticate.ID_USERNAME) != null) {
                    return cookies[i].getValue();
                } else {
                    LOG.DEBUG(LoginUtil.class, "Auth cookie is invalid, skipping: " +  
                        cookies[i].getValue());
                }
            }
        }
        return null;
    }

    public static String getSSOSessionId(HttpServletRequest hReq) {
        Cookie[] cookies = hReq.getCookies();
        if ((cookies == null) || (cookies.length == 0)) {
            return null;
        }

        for (int i = 0; i < cookies.length; i++) {
            if (cookies[i].getName().equals(SSO_COOKIE_NAME)) {
            	 return cookies[i].getValue();
            }
        }
        return null;
    }

    public static void logout(HttpServletRequest hReq, HttpServletResponse hRes) {
        final String user = (String)hReq.getAttribute(AUTH_COOKIE_NAME);
        if (user != null) {
            LOG.DEBUG(LoginUtil.class, "Logout user: " + user);
        }

        try {
            Cookie[] cookies = hReq.getCookies();
            if (cookies != null) {
                for (Cookie cookie : cookies) {
                    if (cookie.getName().equals(AUTH_COOKIE_NAME) || 
                    	cookie.getName().equals(AUTH_COOKIE_NAME_SECURE) ||
                        cookie.getName().equals(AUTH_COOKIE_USER) ||
                        cookie.getName().equals(AUTH_COOKIE_ERROR)) {
                        cookie.setMaxAge(0);
                        String host = hReq.getHeader("Host");
                        if (host.indexOf(":") > 0) {
                            host = host.substring(0, host.indexOf(":"));
                        }
                        if ((host.indexOf(".") > 0) && !IPV4_PATTERN.matcher(host).matches()) {
                        	if(StringUtils.endsWithIgnoreCase(host, ".ebay.com")) {
                        		cookie.setDomain("ebay.com");
                        	}else {
                        		cookie.setDomain(host.substring(host.indexOf(".")+1));
                        	}
                        }else {
                        	cookie.setDomain(host);
                        }
                        cookie.setValue(null);
                        hRes.addCookie(cookie);
                    }
                }
            }
            hReq.setAttribute(AUTH_COOKIE_NAME, null);
            hReq.setAttribute(AUTH_ISSU, "false");
            hReq.setAttribute(AUTH_ISADMIN, "false");
            hReq.setAttribute(AUTH_ISCORE, "false");
            hReq.setAttribute(AUTH_ROLE, ROLE_UNAUTHENTICATED);
        } catch (Exception e) {
            LOG.ERROR(LoginUtil.class, e, "Failure logging out user.");
        }
    }

    public static void clearError(HttpServletRequest hReq, HttpServletResponse hRes) {
        try {
            Cookie[] cookies = hReq.getCookies();
            if (cookies != null) {
                for (Cookie cookie : cookies) {
                    if (cookie.getName().equals(AUTH_COOKIE_ERROR)) {
                        cookie.setMaxAge(0);
                        String host = hReq.getHeader("Host");
                        if (host.indexOf(":") > 0) {
                            host = host.substring(0, host.indexOf(":"));
                        }
                        if ((host.indexOf(".") > 0) && !IPV4_PATTERN.matcher(host).matches()) {
                            cookie.setDomain(host.substring(host.indexOf(".")+1));
                        }
                        cookie.setValue(null);
                        hRes.addCookie(cookie);
                    }
                }
            }
        } catch (Exception e) {
            LOG.ERROR(LoginUtil.class, e, "Failure clearing user error.");
        }
    }

	private static void cacheUserKeystoneToken(String userName, String password, String token, Map<String, String> result) {
		if (StringUtils.isBlank(userName) || StringUtils.isBlank(token)) {
			return;
		}

		removeCachedUserKeystoneToken(userName, password);

		// Cache token
		Integer keyStoneTokenAge = PaasContext.getIntProperty("auth.keystone.token.age", 12 * 60 * 60);
		if (keyStoneTokenAge > 12 * 60 * 60 || keyStoneTokenAge < 0) {
			keyStoneTokenAge = 12 * 60 * 60;
		}
		if (result.containsKey("expires")) { // 2017-08-23T19:58:48Z
			String expires = result.get("expires");
			try {
				SimpleDateFormat simpleDateFormat = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssX");
				simpleDateFormat.setTimeZone(TimeZone.getTimeZone("GMT"));
				Date date = simpleDateFormat.parse(expires);
				Long diff = date.getTime() - System.currentTimeMillis();
				if (diff > 0) {
					diff = diff / 1000;
					keyStoneTokenAge = Math.min(keyStoneTokenAge, Integer.valueOf(diff.toString()));
					if (keyStoneTokenAge > 12 * 60 * 60 || keyStoneTokenAge < 0) {
						keyStoneTokenAge = 12 * 60 * 60;
					}
				} else {
					LOG.ERROR(LoginUtil.class, "Skip the cache of the expired token");
					return;
				}
			} catch (ParseException e) {
				LOG.ERROR(LoginUtil.class, e, "Failed to parse the expires time of token");
			}
		}

		if (keyStoneTokenAge <= 12 * 60 * 60 && keyStoneTokenAge > 0) {
			String keyStoneTokenKey = PaasContext.getProperty("auth.keystone.token.key", "UserKeystoneToken");
			CacheManager.getInstance().set(keyStoneTokenKey + ":" + userName, token, keyStoneTokenAge);
			
			String userKeystoneId = result.get("userKeystoneId");
			if (StringUtils.isNotBlank(userKeystoneId)) {
				String keyStoneTokenUserIdKey = PaasContext.getProperty("auth.keystone.user.id.key",
						"UserKeystoneUserId");
				CacheManager.getInstance().set(keyStoneTokenUserIdKey + ":" + userName, userKeystoneId,
						keyStoneTokenAge);
			}

			String keyStoneTokenDetailKey = PaasContext.getProperty("auth.keystone.token.detail.key",
					"UserKeystoneTokenDetail");
			String md5 = messageDigestMd5(token);
			CacheManager.getInstance().set(keyStoneTokenDetailKey + ":" + md5, result, keyStoneTokenAge);

			if (StringUtils.isNotBlank(password) && StringUtils.startsWith(userName, "_")) {
				String basicAuth = userName + ":" + password;
				String basicAuthMD5 = messageDigestMd5(basicAuth);
				String userBasicAuthMD5Key = PaasContext.getProperty("auth.user.basic.auth.md5.key", "UserBasicAuthMD5");
				CacheManager.getInstance().set(userBasicAuthMD5Key + ":" + userName, basicAuthMD5, keyStoneTokenAge);
				
				String basicAuthKeystoneTokenKey = PaasContext.getProperty("auth.user.basic.auth.token.key", "UserBasicKeystoneToken");
				CacheManager.getInstance().set(basicAuthKeystoneTokenKey + ":" + userName, token, keyStoneTokenAge);
				
				String basicAuthKeystoneTokenDetailKey = PaasContext.getProperty("auth.user.basic.auth.token.detail.key",
						"UserBasicKeystoneTokenDetail");
				CacheManager.getInstance().set(basicAuthKeystoneTokenDetailKey + ":" + md5, result, keyStoneTokenAge);
			}
		}
	}

	private static void removeCachedUserKeystoneToken(String userName, String password) {
		try {
			String token = getCachedUserKeystoneToken(userName);
			if(StringUtils.isNotBlank(token)) {
				String keyStoneTokenKey = PaasContext.getProperty("auth.keystone.token.key", "UserKeystoneToken");
				CacheManager.getInstance().delete(keyStoneTokenKey + ":" + userName);

				String keyStoneTokenUserIdKey = PaasContext.getProperty("auth.keystone.user.id.key",
						"UserKeystoneUserId");
				CacheManager.getInstance().delete(keyStoneTokenUserIdKey + ":" + userName);

				String keyStoneTokenDetailKey = PaasContext.getProperty("auth.keystone.token.detail.key",
						"UserKeystoneTokenDetail");
				String md5 = messageDigestMd5(token);
				CacheManager.getInstance().delete(keyStoneTokenDetailKey + ":" + md5);

				if (StringUtils.isNotBlank(password) && StringUtils.startsWith(userName, "_")) {
					String userBasicAuthMD5Key = PaasContext.getProperty("auth.user.basic.auth.md5.key",
							"UserBasicAuthMD5");
					CacheManager.getInstance().delete(userBasicAuthMD5Key + ":" + userName);

					String basicAuthKeyStoneTokenKey = PaasContext.getProperty("auth.user.basic.auth.token.key",
							"UserBasicKeystoneToken");
					CacheManager.getInstance().delete(basicAuthKeyStoneTokenKey + ":" + userName);

					String basicAuthKeystoneToken = getCachedUserBasicKeystoneToken(userName);
					if (StringUtils.isNotBlank(basicAuthKeystoneToken)) {
						md5 = messageDigestMd5(basicAuthKeystoneToken);
						String basicAuthKeystoneTokenDetailKey = PaasContext
								.getProperty("auth.user.basic.auth.token.detail.key", "UserBasicKeystoneTokenDetail");
						CacheManager.getInstance().delete(basicAuthKeystoneTokenDetailKey + ":" + md5);
					}
				}
			}
		} catch (Exception e) {
		}
	}

	public static String getUserKeystoneToken(String userName) {
		if (Authenticate.isKeystoneDisabled()) {
			return null;
		}
		return getCachedUserKeystoneToken(userName);
	}

	private static String getCachedUserKeystoneToken(String userName) {
		if (StringUtils.isBlank(userName)) {
			return null;
		}
		String keyStoneTokenKey = PaasContext.getProperty("auth.keystone.token.key", "UserKeystoneToken");
		return (String) CacheManager.getInstance().get(keyStoneTokenKey + ":" + userName);
	}

	public static String getCachedUserKeystoneUserId(String userName) {
		if (Authenticate.isKeystoneDisabled()) {
			return null;
		}
		if (StringUtils.isBlank(userName)) {
			return null;
		}
		String keyStoneTokenUserIdKey = PaasContext.getProperty("auth.keystone.user.id.key", "UserKeystoneUserId");
		return (String) CacheManager.getInstance().get(keyStoneTokenUserIdKey + ":" + userName);
	}
	
	@SuppressWarnings("unchecked")
	public static Map<String, String> getUserKeystoneTokenDetail(String keystoneToken) {
		try {
			if (Authenticate.isKeystoneDisabled()) {
				return null;
			}
			String tokenMessageDigest = messageDigestMd5(keystoneToken);
			if (StringUtils.isBlank(tokenMessageDigest)) {
				return null;
			}
			String keyStoneTokenDetailKey = PaasContext.getProperty("auth.keystone.token.detail.key",
					"UserKeystoneTokenDetail");
			return (Map<String, String>) CacheManager.getInstance()
					.get(keyStoneTokenDetailKey + ":" + tokenMessageDigest);
		} catch (Exception e) {
		}
		return null;
	}
	
	public static String getUserBasicAuthMD5(String userName) {
		if (StringUtils.isBlank(userName)) {
			return null;
		}
		String userBasicAuthMD5Key = PaasContext.getProperty("auth.user.basic.auth.md5.key", "UserBasicAuthMD5");
		return (String) CacheManager.getInstance().get(userBasicAuthMD5Key + ":" + userName);
	}
	
	private static String getUserBasicKeystoneToken(String userName) {
		if (Authenticate.isKeystoneDisabled()) {
			return null;
		}
		return getCachedUserBasicKeystoneToken(userName);
	}

	private static String getCachedUserBasicKeystoneToken(String userName) {
		if (StringUtils.isBlank(userName)) {
			return null;
		}
		String basicAuthKeyStoneTokenKey = PaasContext.getProperty("auth.user.basic.auth.token.key", "UserBasicKeystoneToken");
		return (String) CacheManager.getInstance().get(basicAuthKeyStoneTokenKey + ":" + userName);
	}
	
	@SuppressWarnings("unchecked")
	public static Map<String, String> getUserBasicAuthKeystoneTokenDetail(String keystoneToken) {
		try {
			if (Authenticate.isKeystoneDisabled()) {
				return null;
			}
			String tokenMessageDigest = messageDigestMd5(keystoneToken);
			if (StringUtils.isBlank(tokenMessageDigest)) {
				return null;
			}
			String basicAuthKeystoneTokenDetailKey = PaasContext.getProperty("auth.user.basic.auth.token.detail.key",
					"UserBasicKeystoneTokenDetail");
			return (Map<String, String>) CacheManager.getInstance()
					.get(basicAuthKeystoneTokenDetailKey + ":" + tokenMessageDigest);
		} catch (Exception e) {
		}
		return null;
	}

	public static String messageDigestMd5(String input) {
		if (StringUtils.isBlank(input)) {
			return null;
		}
		try {
			MessageDigest messageDigest = MessageDigest.getInstance("MD5");
			messageDigest.update(input.getBytes());
			return DatatypeConverter.printHexBinary(messageDigest.digest());
			// return Hex.encodeHexString(messageDigest.digest());
		} catch (Exception e) {
		}
		return null;
	}

	private static boolean isTfDiagnosticClientIp(String clientIp) {
		return StringUtils.equals(clientIp, "10.48.1.94") || StringUtils.equals(clientIp, "10.48.1.95");
	}

	private static String getUnverifiedJwtLogInfo(String token) {
		try {
			DecodedJWT jwt = JWT.decode(token);
			return "unverifiedJwt={alg=" + sanitizeJwtLogValue(jwt.getAlgorithm())
					+ ", kid=" + sanitizeJwtLogValue(jwt.getKeyId())
					+ ", realm=" + sanitizeJwtLogValue(jwt.getClaim("realm").asString())
					+ ", aud=" + sanitizeJwtLogValue(jwt.getAudience())
					+ ", instances=" + sanitizeJwtLogValue(jwt.getClaim("instances").asList(String.class))
					+ ", iss=" + sanitizeJwtLogValue(jwt.getIssuer())
					+ ", sub=" + sanitizeJwtLogValue(jwt.getSubject())
					+ ", exp=" + sanitizeJwtLogValue(jwt.getExpiresAt()) + "}; >>>"+token;
		} catch (Exception e) {
			return "unverifiedJwt=unavailable";
		}
	}

	private static String sanitizeJwtLogValue(Object value) {
		if (value == null) {
			return null;
		}
		String sanitized = value.toString().replace('\r', '_').replace('\n', '_').replace('\t', '_');
		return StringUtils.abbreviate(sanitized, 256);
	}
}
