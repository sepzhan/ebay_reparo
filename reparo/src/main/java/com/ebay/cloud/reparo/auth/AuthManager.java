package com.ebay.cloud.reparo.auth;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.HashSet;

import org.apache.commons.lang.StringUtils;

import java.util.concurrent.ConcurrentHashMap;

import javax.servlet.http.HttpServletRequest;

import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.sec.CloudSecurity;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;
import com.ebay.cloud.sec.ldap.LDAPPlugIn;

public class AuthManager {
	private static final String HW_DIAGNOSER_CACHE_KEY_PREFIX = "idm.hwdiag.user:";

	public enum HWDiagnoserAuthorization {
		AUTHORIZED,
		DENIED,
		UNAVAILABLE
	}

	private static Initializable s_initializable = null;
	private static AuthManager s_instance = null;
	private ConcurrentHashMap<String, AuthList> m_auth = null;

	//system account token
	private long m_lastAuth = 0;
	private long m_lastProdAuth = 0;
	private String m_authToken=null;
	private String m_authProdToken=null;
	//todo make it configurable
	private boolean m_isKeyStoneAuth=true;

	public static AuthManager getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		if (s_instance == null) {
			LOG.FATAL(AuthManager.class, Thread.currentThread().getStackTrace(),
					"Auth Manager not initialized!");
		}
		return s_instance;
	}

	// Used with unit tests only!
	public static void setInstance(AuthManager authManager) {
		s_instance = authManager;
	}

	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			BaseInitializable initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
					try {
						s_instance = new AuthManager();
					} catch (Exception e) {
						LOG.ERROR(AuthManager.class, e,
								"Failure initializing Auth manager.");
						throw new RuntimeException("Can't init Auth Manager", e);
					}
				}
				protected void shutdown(final InitializationContext context) {
					s_initializable = null;
				}
			};
			s_initializable = initializable;
			return s_initializable;
		}
		return s_initializable;
	}

	/**
	 * Construct a Auth Manager.
	 */
	public AuthManager() throws Exception {
		CloudSecurity.initialize();
		m_auth = new ConcurrentHashMap<String, AuthList>();
		if (PaasContext.getBooleanProperty("auth.tfa.enable", false)){
			m_isKeyStoneAuth=true;
		}else{
			m_isKeyStoneAuth=false;
		}
		LOG.INFO(this, "AuthManager initialized.");
	}

	public static void cleanup() {
		AuthManager authManager = AuthManager.getInstance();
		authManager.cleanupPermissions();
	}

	public boolean isSUWithoutCache(String username) {
		if (StringUtils.isBlank(username)) {
			return false;
		}
		HashSet<String> suUsers = PaasContext.getSetProperty("auth.su.users");
		if (suUsers != null && suUsers.contains(username)) {
			LOG.DEBUG(this, "SU user: " + username);
			return true;
		}
		return false;
	}
	
	public boolean isSU(String username) {
		if (StringUtils.isBlank(username)) {
			return false;
		}
		try {
			String userList = (String)(CacheManager.getInstance().get("idm.su.users"));
			if(StringUtils.containsIgnoreCase(userList, username)) {    			
				LOG.DEBUG(this, "IDM SU user: " + username);
				return true;
			}
		}catch(Exception ignore) {}
		
		HashSet<String> suUsers = PaasContext.getSetProperty("auth.su.users");
		if (suUsers != null && suUsers.contains(username)) {
			LOG.DEBUG(this, "SU user: " + username);
			return true;
		}
		return false;
	}
	
	public boolean isBulkDelete(String username) {
		if (StringUtils.isBlank(username)) {
			return false;
		}
		try {
			String userList = (String)(CacheManager.getInstance().get("idm.bulk.delete"));
			if(StringUtils.containsIgnoreCase(userList, username)) {    			
				LOG.DEBUG(this, "IDM bulk delete user: " + username);
				return true;
			}
		}catch(Exception ignore) {}
		
		HashSet<String> suUsers = PaasContext.getSetProperty("bulk.delete.users");
		if (suUsers != null && suUsers.contains(username)) {
			LOG.DEBUG(this, "Bulk delete user: " + username);
			return true;
		}
		return false;
	}
	
	public boolean isSKUEditor(String username) {
		if (StringUtils.isBlank(username)) {
			return false;
		}
		try {
			String userList = (String)(CacheManager.getInstance().get("idm.sku.editor"));
			if(StringUtils.containsIgnoreCase(userList, username)) {    			
				LOG.DEBUG(this, "IDM SKU editor user: " + username);
				return true;
			}
		}catch(Exception ignore) {}
		
		HashSet<String> seUsers = PaasContext.getSetProperty("sku.editor.users");
		if (seUsers != null && seUsers.contains(username)) {
			LOG.DEBUG(this, "SKU editor user: " + username);
			return true;
		}
		return false;
	}
	
	
	public boolean isHWDiagnoser(String username) {
		return getHWDiagnoserAuthorization(username) == HWDiagnoserAuthorization.AUTHORIZED;
	}

	public HWDiagnoserAuthorization getHWDiagnoserAuthorization(String username) {
		if (StringUtils.isBlank(username)) {
			return HWDiagnoserAuthorization.DENIED;
		}
		CacheManager.CacheLookupResult userLookup;
		CacheManager.CacheLookupResult legacyLookup = null;
		try {
			userLookup = CacheManager.getInstance().getWithStatus(getHWDiagnoserCacheKey(username));
			if (userLookup.getStatus() == CacheManager.CacheLookupStatus.MISS) {
				legacyLookup = CacheManager.getInstance().getWithStatus("idm.hwdiag.users");
			}
		}catch(Exception e) {
			LOG.WARN(this, e, "Failure checking IDM HWDiagnoser role for user: " + username);
			userLookup = new CacheManager.CacheLookupResult(CacheManager.CacheLookupStatus.ERROR, null);
		}

		HashSet<String> seUsers = PaasContext.getSetProperty("auth.hwdiag.users");
		boolean configuredUser = seUsers != null && seUsers.contains(username);
		HWDiagnoserAuthorization authorization = resolveHWDiagnoserAuthorization(username, userLookup,
				legacyLookup, configuredUser);
		if (authorization == HWDiagnoserAuthorization.AUTHORIZED) {
			LOG.DEBUG(this, "HW diagnose user: " + username);
		} else if (authorization == HWDiagnoserAuthorization.UNAVAILABLE) {
			LOG.WARN(this, "Unable to verify IDM HWDiagnoser role for user " + username
					+ "; per-user cache status: " + userLookup.getStatus()
					+ "; legacy cache status: " + (legacyLookup == null ? "not checked" : legacyLookup.getStatus()));
		}
		return authorization;
	}

	static String getHWDiagnoserCacheKey(String username) {
		return HW_DIAGNOSER_CACHE_KEY_PREFIX + StringUtils.trim(username).toLowerCase(Locale.ENGLISH);
	}

	static HWDiagnoserAuthorization resolveHWDiagnoserAuthorization(String username,
			CacheManager.CacheLookupResult userLookup, CacheManager.CacheLookupResult legacyLookup,
			boolean configuredUser) {
		if (StringUtils.isBlank(username)) {
			return HWDiagnoserAuthorization.DENIED;
		}
		if (configuredUser) {
			return HWDiagnoserAuthorization.AUTHORIZED;
		}
		if (userLookup == null) {
			return HWDiagnoserAuthorization.UNAVAILABLE;
		}
		if (userLookup.getStatus() == CacheManager.CacheLookupStatus.HIT) {
			Boolean cachedRole = toBoolean(userLookup.getValue());
			if (cachedRole == null) {
				return HWDiagnoserAuthorization.UNAVAILABLE;
			}
			return cachedRole.booleanValue() ? HWDiagnoserAuthorization.AUTHORIZED
					: HWDiagnoserAuthorization.DENIED;
		}
		if (userLookup.getStatus() != CacheManager.CacheLookupStatus.MISS || legacyLookup == null
				|| legacyLookup.getStatus() != CacheManager.CacheLookupStatus.HIT) {
			return HWDiagnoserAuthorization.UNAVAILABLE;
		}
		return containsUser((String)legacyLookup.getValue(), username) ? HWDiagnoserAuthorization.AUTHORIZED
				: HWDiagnoserAuthorization.UNAVAILABLE;
	}

	private static Boolean toBoolean(Object value) {
		if (value instanceof Boolean) {
			return (Boolean)value;
		}
		if (value instanceof String && (StringUtils.equalsIgnoreCase((String)value, "true")
				|| StringUtils.equalsIgnoreCase((String)value, "false"))) {
			return Boolean.valueOf((String)value);
		}
		return null;
	}

	private static boolean containsUser(String userList, String username) {
		for (String user : StringUtils.split(userList, ',')) {
			if (StringUtils.equalsIgnoreCase(StringUtils.trim(user), username)) {
				return true;
			}
		}
		return false;
	}
	
	public boolean isMAFDcts(String username) {
		if (StringUtils.isBlank(username)) {
			return false;
		}
		try {
			String userList = (String)(CacheManager.getInstance().get("idm.maf.dcts"));
			if(StringUtils.containsIgnoreCase(userList, username)) {    			
				LOG.DEBUG(this, "IDM MAF DCTs user: " + username);
				return true;
			}
		}catch(Exception ignore) {}
		
		HashSet<String> seUsers = PaasContext.getSetProperty("maf.dcts.accesslist");
		if (seUsers != null && seUsers.contains(username)) {
			LOG.DEBUG(this, "MAF DCTs user: " + username);
			return true;
		}
		return false;
	}
	
	public boolean isCoreWithoutCache(String username) {
		if (StringUtils.isBlank(username)) {
			return false;
		}
		
		// Quick search/override for configured users
		HashSet<String> coreUsers = PaasContext.getSetProperty("auth.core.users");
		if (coreUsers != null && coreUsers.contains(username)) {
			LOG.DEBUG(this, "Core user: " + username);
			return true;
		}

		List<String> coreGroups = PaasContext.getListProperty("auth.core.groups");
		if (coreGroups == null || coreGroups.size() == 0) {
			return false;
		}
		if (!isLdapGroupLookupEnabled()) {
			LOG.DEBUG(this, "LDAP group lookup disabled; skip core group lookup for user: " + username);
			return false;
		}

		return isMember(username, coreGroups);
	}

	public boolean isCore(String username) {
		if (StringUtils.isBlank(username)) {
			return false;
		}

		try {
			String userList = (String)(CacheManager.getInstance().get("idm.core.users"));
			if(StringUtils.containsIgnoreCase(userList, username)) {    			
				LOG.DEBUG(this, "IDM Core user: " + username);
				return true;
			}
		}catch(Exception ignore) {}
		
		// Quick search/override for configured users
		HashSet<String> coreUsers = PaasContext.getSetProperty("auth.core.users");
		if (coreUsers != null && coreUsers.contains(username)) {
			LOG.DEBUG(this, "Core user: " + username);
			return true;
		}

		List<String> coreGroups = PaasContext.getListProperty("auth.core.groups");
		if (coreGroups == null || coreGroups.size() == 0) {
			return false;
		}
		if (!isLdapGroupLookupEnabled()) {
			LOG.DEBUG(this, "LDAP group lookup disabled; skip core group lookup for user: " + username);
			return false;
		}

		return isMember(username, coreGroups);
	}
	
	public boolean isAdminWithoutCache(String username) {
		if (StringUtils.isBlank(username)) {
			return false;
		}
		
		// Quick search/override for configured users
		HashSet<String> adminUsers = PaasContext.getSetProperty("auth.admin.users");
		if (adminUsers != null) {
			for(String adminusr : adminUsers){
				if(adminusr.equalsIgnoreCase(username)) return true;
			}
			
		}

		List<String> adminGroups = PaasContext.getListProperty("auth.admin.groups");
		if (adminGroups == null || adminGroups.size() == 0) {
			return false;
		}
		if (!isLdapGroupLookupEnabled()) {
			LOG.DEBUG(this, "LDAP group lookup disabled; skip admin group lookup for user: " + username);
			return false;
		}

		return isMember(username, adminGroups);
	}

	public boolean isAdmin(String username) {
		if (StringUtils.isBlank(username)) {
			return false;
		}
		try {
			String userList = (String)(CacheManager.getInstance().get("idm.admin.users"));
			if(StringUtils.containsIgnoreCase(userList, username)) {    			
				LOG.DEBUG(this, "IDM Admin user: " + username);
				return true;
			}
		}catch(Exception ignore) {}
		// Quick search/override for configured users
		HashSet<String> adminUsers = PaasContext.getSetProperty("auth.admin.users");
		if (adminUsers != null) {
			for(String adminusr : adminUsers){
				if(adminusr.equalsIgnoreCase(username)) return true;
			}
			
		}

		List<String> adminGroups = PaasContext.getListProperty("auth.admin.groups");
		if (adminGroups == null || adminGroups.size() == 0) {
			return false;
		}
		if (!isLdapGroupLookupEnabled()) {
			LOG.DEBUG(this, "LDAP group lookup disabled; skip admin group lookup for user: " + username);
			return false;
		}

		return isMember(username, adminGroups);
	}

	public boolean isNseTeamUser(String username) {
		return isBurninUser(username);
	}

	public boolean isMember(String username, List<String> groups) {
		// No groups configured, assume membership
		if (groups == null || groups.size() == 0) {
			return true;
		}

		if (StringUtils.isBlank(username)) {
			return false;
		}

		AuthList aList = m_auth.get(username);
		if (aList == null || aList.isExpired()) {
			aList = loadCache(username, true);
		}
		for (String group : groups) {
			if (aList.inGroup(group)) {
				LOG.DEBUG(this, "isMember ok: " + username + " in " + group);
				return true;
			}
		}
		return false;
	}
	
	//CLCM-4265: LDAP nested member search
	public boolean isMemberRecursive(String username, List<String> groups, HashMap<String, List<String>> coveredDls) {
		if (StringUtils.isBlank(username)) {
			return false;
		}
		for (String group : groups) {
			if (coveredDls.containsKey(group) && coveredDls.get(group).contains(username)) {
				return true;
			}
			if (isDlMember(username, group, coveredDls)) {
				LOG.INFO(this, "isDlMember ok: " + username + " in " + group);
				return true;
			}
		}
		return false;
	}
	
	public boolean isDlMember(String username, String group, HashMap<String, List<String>> coveredDls) {
		ArrayList<String> userlist = new ArrayList<String>();
		try {
			EbayLdap.getDlMembersRecursive(group, userlist);
			coveredDls.put(group, userlist);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception occurred while finding the DL members recursively");
		}
		if (userlist.size() > 0 && userlist.contains(username)) {
			return true;
		}
		return false;
	}
	
	public boolean hasPermissionBurnin(final PaasResponse response, HttpServletRequest hReq) {
	    String userid = (String) hReq.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
	    return isBurninUser(userid);
	}
	
	public boolean isBurninUser(String username) {
	    if (StringUtils.isBlank(username)) {
            return false;
        }
	    if (isSU(username)) {
	    	return true;
	    }
        // Quick search/override for configured users
        HashSet<String> burninUsers = PaasContext.getSetProperty("auth.burnin.users");
        if (burninUsers != null) {
            for(String burninusr : burninUsers){
                if(burninusr.equalsIgnoreCase(username)) return true;
            }
            
        }
        
        return false;
    }

	public boolean hasPermission(final PaasResponse response, HttpServletRequest hReq,
								 boolean requireCore, boolean requireAdmin,boolean requireSu) {
		if (!requireCore && !requireAdmin && !requireSu) {
			return true;
		}

		// First see if the AuthFilter has approved this user
		String userid = (String)hReq.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
        LOG.DEBUG(this, "AuthManager userid ("+ userid + ")");
		if (userid == null) {
			// Now see if the cookie is set
			String sessId = LoginUtil.getSessionId(hReq);
            LOG.DEBUG(this, "AuthManager sessId ("+ sessId + ")");
			if (sessId != null) {
				userid = Authenticate.validToken(sessId, Authenticate.ID_USERNAME);
			}
		}

		if (userid != null) {
			if (!userid.equalsIgnoreCase(response.getUser())) {
				LOG.DEBUG(this, "USERID header (" + response.getUser() +
						") does not match authenticated token (" + userid + ")");
				response.setUser((String)hReq.getAttribute(LoginUtil.AUTH_COOKIE_NAME));
			}
			final String isAdmin = (String)hReq.getAttribute(LoginUtil.AUTH_ISADMIN);

			if(requireSu){
				final String isSu = (String)hReq.getAttribute(LoginUtil.AUTH_ISSU);
				if ("true".equalsIgnoreCase(isSu) || "1".equals(isSu)) {
					return true;
				}else{
					return false;
				}
			}

			if ("true".equalsIgnoreCase(isAdmin) || "1".equals(isAdmin)) {
				return true;
			}
			if (requireCore) {
				final String isCore = (String)hReq.getAttribute(LoginUtil.AUTH_ISCORE);
				if ("true".equalsIgnoreCase(isCore) || "1".equals(isCore)) {
					return true;
				}
			}
			return false;
		}

		if (response.getIAFToken() == null) {
			LOG.DEBUG(this, "No IAF token [" + response.getUser() + "] auth required");
			return false;
		}

		if (Authenticate.isExpiredIAFToken(response.getIAFToken())) {
			LOG.DEBUG(this, "IAF token expired [" + response.getUser() + "] auth required");
			return false;
		}

		final String authuser = Authenticate.validateIAFToken(response.getIAFToken());
		if (authuser == null) {
			LOG.DEBUG(this, "IAF token invalid [" + response.getUser() + "] auth required");
			return false;
		}

		if (!authuser.equalsIgnoreCase(response.getUser())) {
			LOG.DEBUG(this, "USERID header (" + response.getUser() +
					") does not match IAF token userid (" + authuser + ")");
			response.setUser(authuser);
		}

        LOG.DEBUG(this, "AuthManager User role ("+ response.getUser() + ")");

		if (requireSu) {
			return isSU(response.getUser());
		} else if (requireAdmin) {
			return isAdmin(response.getUser()) || isSU(response.getUser());
		} else if (requireCore) {
			return isCore(response.getUser()) || isAdmin(response.getUser()) || isSU(response.getUser());
		} else {
			return false;
		}
	}


	// Check either the authenticated filter attributes or the iaftoken to determine
	// if this request can perform the operation.
	public boolean hasPermission(final PaasResponse response, HttpServletRequest hReq,
			boolean requireCore, boolean requireAdmin) {
		return hasPermission(response,hReq,requireCore,requireAdmin,false);

	}

	public List<String> getGroups(String username) {
		if (StringUtils.isBlank(username)) {
			return null;
		}

		AuthList aList = m_auth.get(username);
		if (aList == null || aList.isExpired()) {
			aList = loadCache(username, false);
		}
		return aList.getGroupList();
	}

	public void clearCache(String username) {
		try {
			final String cacheKey = "AL-" + username;
			CacheManager cache = CacheManager.getInstance();
			boolean useCache = cache != null && cache.isRunning();
			if (useCache) {
				cache.delete(cacheKey);
			}
			m_auth.remove(username);
		} catch (Exception e) {
			//ignore
		}
	}

	private AuthList loadCache(final String username, boolean proxy) {
		AuthList aList = new AuthList(username);
		try {
			final String cacheKey = "AL-" + username;
			CacheManager cache = CacheManager.getInstance();
			boolean useCache = cache != null && cache.isRunning();
			if (useCache) {
				List<String> groups = (List<String>)cache.get(cacheKey);
				if (groups != null) {
					aList.add(groups);
					m_auth.put(username, aList);
					return aList;
				}
			}

			List<String> groups = Authenticate.groups(username, proxy);
			if (groups != null && groups.size() > 0) {
				for (String group : groups) {
					aList.add(group);
				}
			} else { 
				LOG.DEBUG(this, "User " + username + " is in no groups in LDAP.");
			}

			if (useCache) {
				cache.set(cacheKey, aList.getGroupList(), 
						PaasContext.getIntProperty("auth.health.timeout", 3600));
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure finding groups for user " + username);
		}
		//LOG.DEBUG(this, "User " + username + " in groups: " + aList.getGroups());
		m_auth.put(username, aList);
		return aList;
	}

	private boolean isLdapGroupLookupEnabled() {
		return PaasContext.getBooleanProperty("auth.ldap.group.lookup.enable", false);
	}

	public void cleanupPermissions() {
		int count = 0;
		for (Map.Entry<String, AuthList> e : m_auth.entrySet()) {
			AuthList aList = e.getValue();
			if (aList.isExpired()) {
				count++;
				m_auth.remove(e.getKey());
			}
		}
		LOG.DEBUG(this, "AuthManager cleaned up " + count + " permissions.");
	}

	public synchronized boolean checkAuth() {
		if (Authenticate.isKeystoneDisabled()) {
			m_authToken = null;
			return false;
		}
		Calendar c = Calendar.getInstance();
		long now = c.getTime().getTime() / 1000;

		if (m_authToken==null || m_lastAuth + PaasContext.getIntProperty("nova.auth.timeout", 3600) < now) {
			final String authUser = PaasContext.getProperty("nova.auth.username", "_STRATUS_IAAS");
			final String authPass =  PaasContext.getProperty("nova.auth.password", "eB@y#2016");
			final String authTenant= PaasContext.getProperty("nova.auth.tenantname", "_STRATUS_IAAS");
			try {
				m_authToken = Authenticate.authenticateByKeystone(authTenant,authUser, authPass, true,true);
				if (m_authToken !=null){
					m_lastAuth = now;
				} else {
					LOG.ERROR(this, "Failed generating Auth Token: " + authUser);
					Boolean tokenCacheEnabled = PaasContext.getBooleanProperty("nova.auth.token.cache.enabled", false);
					String token = PaasContext.getProperty("nova.auth.token.cache", "");
					if(tokenCacheEnabled && StringUtils.isNotBlank(token)) {
						LOG.WARN(this, "Use the cached nova auth token: " + authUser);
						m_authToken = token;
						m_lastAuth = now;
					}
				}
			} catch (Exception e) {
				m_authToken = null;
				LOG.ERROR(this, "Failed generating  Auth Token [" + 
						authUser + "]: " + e.getMessage());
			}
		}
		return (m_authToken!=null);
	}
	
	public synchronized boolean checkProdAuth() {
	    if (Authenticate.isKeystoneDisabled()) {
	        m_authProdToken = null;
	        return false;
	    }
	    Calendar c = Calendar.getInstance();
	    long now = c.getTime().getTime() / 1000;

	    if (m_authProdToken == null || m_lastProdAuth + PaasContext.getIntProperty("nova.auth.timeout", 3600) < now) {
	        final String authUser = PaasContext.getProperty("nova.auth.username", "_STRATUS_IAAS");
	        final String authPass = PaasContext.getProperty("nova.auth.password", "eB@y#2016");
	        final String authTenant = PaasContext.getProperty("nova.auth.prod.tenantname", "_REPARO_ADMIN_PROD");
	        try {
	            m_authProdToken = Authenticate.authenticateByKeystone(authTenant, authUser, authPass, true, true);
	            if (m_authProdToken != null) {
	                m_lastProdAuth = now;
	            } else {
	                LOG.ERROR(this, "Failed generating prod Auth Token: " + authUser);
	                Boolean tokenCacheEnabled = PaasContext.getBooleanProperty("nova.auth.token.cache.enabled", false);
	                String token = PaasContext.getProperty("nova.auth.token.cache", "");
	                if (tokenCacheEnabled && StringUtils.isNotBlank(token)) {
	                    LOG.WARN(this, "Use the cached nova prod auth token: " + authUser);
	                    m_authProdToken = token;
	                    m_lastProdAuth = now;
	                }
	            }
	        } catch (Exception e) {
	            m_authProdToken = null;
	            LOG.ERROR(this, "Failed generating prod Auth Token [" + authUser + "]: " + e.getMessage());
	        }
	    }
	    return (m_authProdToken != null);
	}
	
	public String getAuthToken(){
		if (checkAuth()){
			return m_authToken;
		}else{
			return null;
			
		}
	}
	
	public String getProdAuthToken() {
	    if (checkProdAuth()) {
	        return m_authProdToken;
	    } else {
	        return null;
	    }
	}

	public boolean isKeystoneToken() {
		return m_isKeyStoneAuth;
	}
}
