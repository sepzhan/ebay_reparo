package com.ebay.cloud.reparo.cms;

import java.util.Calendar;
import java.util.HashMap;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.StringEncrypter;
import com.ebay.cloud.cms.typsafe.service.CMSClientConfig;
import com.ebay.cloud.cms.typsafe.service.CMSClientService;
import com.ebay.cloud.cms.typsafe.restful.Constants;

public class CMSManager {
    public static final int AUTH_REPARO = 0;
    public static final int AUTH_ONBOARD = 1;
    public static final int AUTH_PORTUS = 2;
    public static final int AUTH_CLEANUP = 3;
    public static final int MAX_AUTH = 4;

    private final long[] m_lastAuth;
    private final String[] m_authToken;
    private final Map<String, String> workflowCMSToken;

    private final static String REPARO_USER = PaasContext.getProperty("cms.reparo.userid", "ReparoService");

    //for unit test
    private static CMSClient client;
    
    public CMSManager() { 
        m_lastAuth = new long[MAX_AUTH];
        m_authToken = new String[MAX_AUTH];
        for (int i = 0; i < MAX_AUTH; i++) {
            m_lastAuth[i] = 0;
            m_authToken[i] = null;
        }
        workflowCMSToken = new HashMap<>();
    }
    
    //for unit test
    public static void setCMSClient(CMSClient client) {
    	CMSManager.client = client;
    }

    // Authentication required for all queries for throttling.
    public CMSClient getClient() throws Exception {
        return getReparoAuth();
    }
    
    public CMSClient getSDDZClient() throws Exception {
        return getSDDZReparoAuth();
    }
    
    public CMSClient getClient(int timeout) throws Exception {
        return getReparoAuth(timeout);
    }

	// Authentication required for all queries for throttling.
	public CMSClient getWorkflowClient(String repo) throws Exception {
		if (PaasContext.isDev() && "1".equals(PaasContext.getBuildId())) {
			return new CMSClient(PaasContext.getProperty("cms.reparo.userid", "ReparoService"), PaasContext.getProperty("cms.reparo.username"), getAuth(AUTH_REPARO, PaasContext.getProperty("cms.reparo.username"),
					PaasContext.getProperty("cms.reparo.password")), null, repo);
		}else {
			return new CMSClient(PaasContext.getProperty("cms.reparo.userid", "ReparoService"), PaasContext.getProperty("cms.reparo.username"), null, null, repo);
		}
	}

    public CMSClient getOnboardAuth() throws Exception {
    	if(CMSManager.client != null) {
    		return CMSManager.client;
    	}
		if (PaasContext.isDev() && "1".equals(PaasContext.getBuildId())) {
			return new CMSClient(PaasContext.getProperty("cms.onboard.userid", "OnboardingService"),
				PaasContext.getProperty("cms.onboard.username"),
				getAuth(AUTH_ONBOARD, PaasContext.getProperty("cms.onboard.username"),
					PaasContext.getProperty("cms.onboard.password")),
				null);
		} else {
			return new CMSClient(PaasContext.getProperty("cms.onboard.userid", "OnboardingService"),
					PaasContext.getProperty("cms.onboard.username"), null, null);
		}
       
    }
    
    public CMSClient getReparoAuth(int timeout) throws Exception {
    	if (PaasContext.isDev() && "1".equals(PaasContext.getBuildId())) {
    		return new CMSClient(PaasContext.getProperty("cms.reparo.userid", "ReparoService"), PaasContext.getProperty("cms.reparo.username"),
	            getAuth(AUTH_REPARO, 
	                PaasContext.getProperty("cms.reparo.username"),
	                PaasContext.getProperty("cms.reparo.password")),null,timeout);
    	}else {    		
    		return new CMSClient(PaasContext.getProperty("cms.reparo.userid", "ReparoService"), PaasContext.getProperty("cms.reparo.username"),
    				null,null,timeout);
    	}
        
    }

    public CMSClient getReparoAuth() throws Exception {
    	if (PaasContext.isDev() && "1".equals(PaasContext.getBuildId())) {
	        return new CMSClient(PaasContext.getProperty("cms.reparo.userid", "ReparoService"), PaasContext.getProperty("cms.reparo.username"),
	            getAuth(AUTH_REPARO, 
	                PaasContext.getProperty("cms.reparo.username"),
	                PaasContext.getProperty("cms.reparo.password")),null);
    	}else {       
	        return new CMSClient(PaasContext.getProperty("cms.reparo.userid", "ReparoService"), PaasContext.getProperty("cms.reparo.username"),
	                null,null);
    	}
        
    }
    
    public CMSClient getSDDZOnboardAuth() throws Exception {
    	if (PaasContext.isDev() && "1".equals(PaasContext.getBuildId())) {
	        return new CMSClient(PaasContext.getProperty("cms.reparo.userid", "ReparoService"), PaasContext.getProperty("cms.onboard.username"),
	        	//use prod token as sddz also support
	        	getAuth(AUTH_ONBOARD, 
	                PaasContext.getProperty("cms.onboard.username"),
	                PaasContext.getProperty("cms.onboard.password")),null,true);
	    }else {
	        return new CMSClient(PaasContext.getProperty("cms.reparo.userid", "ReparoService"), PaasContext.getProperty("cms.onboard.username"),
	            	//use prod token as sddz also support
	            	null,null,true);
    	}
        
    }
    
    public CMSClient getSDDZReparoAuth() throws Exception {
    	if (PaasContext.isDev() && "1".equals(PaasContext.getBuildId())) {
	        return new CMSClient(PaasContext.getProperty("cms.reparo.userid", "ReparoService"), PaasContext.getProperty("cms.reparo.username"),
	        	//use prod token as sddz also support
	        	getAuth(AUTH_REPARO, 
	                PaasContext.getProperty("cms.reparo.username"),
	                PaasContext.getProperty("cms.reparo.password")),null,true);
    	}else {        
	        return new CMSClient(PaasContext.getProperty("cms.reparo.userid", "ReparoService"), PaasContext.getProperty("cms.reparo.username"),
	            	//use prod token as sddz also support
	            	null,null,true);
    	}
        
    }
    
    public CMSClient getPortus() throws Exception {
    	if (PaasContext.isDev() && "1".equals(PaasContext.getBuildId())) {
	        return new CMSClient(PaasContext.getProperty("cms.portus.userid", "PortusService"), PaasContext.getProperty("cms.portus.username"),
	            getAuth(AUTH_PORTUS, 
	                PaasContext.getProperty("cms.portus.username"),
	                PaasContext.getProperty("cms.portus.password")),null);
    	}else {
	        return new CMSClient(PaasContext.getProperty("cms.portus.userid", "PortusService"), PaasContext.getProperty("cms.portus.username"),
	                null,null);
    	}
    }
    
    public CMSClient getCleanupAuth() throws Exception {
    	if (PaasContext.isDev() && "1".equals(PaasContext.getBuildId())) {
	        return new CMSClient(PaasContext.getProperty("cms.cleanup.service", "CleanupService"), PaasContext.getProperty("cms.cleanup.username"),
	            getAuth(AUTH_CLEANUP,
	                PaasContext.getProperty("cms.cleanup.username"),
	                PaasContext.getProperty("cms.cleanup.password")),null);
    	}else {
	    	return new CMSClient(PaasContext.getProperty("cms.cleanup.service", "CleanupService"), PaasContext.getProperty("cms.cleanup.username"),
	                null,null);
    	}
    }

    public CMSClient getClient(final String userid) throws Exception {
    	if (PaasContext.isDev() && "1".equals(PaasContext.getBuildId())) {
	        return new CMSClient(userid, PaasContext.getProperty("cms.reparo.username"),
	            getAuth(AUTH_REPARO, 
	                PaasContext.getProperty("cms.reparo.username"),
	                PaasContext.getProperty("cms.reparo.password")),null);
    	}else {
	        return new CMSClient(userid, PaasContext.getProperty("cms.reparo.username"),
	                null,null);
    	}
    }

    public CMSClient getOnboardPrimarySliceAuth() throws Exception {
    	if (PaasContext.isDev() && "1".equals(PaasContext.getBuildId())) {
	        return new CMSClient(PaasContext.getProperty("cms.onboard.userid", "OnboardingService"), PaasContext.getProperty("cms.onboard.username"),
	            getAuth(AUTH_ONBOARD, 
	                PaasContext.getProperty("cms.onboard.username"),
	                PaasContext.getProperty("cms.onboard.password")),"SECONDARY_PREFERRED");
    	}else {
	        return new CMSClient(PaasContext.getProperty("cms.onboard.userid", "OnboardingService"), PaasContext.getProperty("cms.onboard.username"),
	                null,"SECONDARY_PREFERRED");
    	}
    }
    
    public CMSClient getOnboardPrimaryAuth() throws Exception {
    	if (PaasContext.isDev() && "1".equals(PaasContext.getBuildId())) {
	        return new CMSClient(PaasContext.getProperty("cms.onboard.userid", "OnboardingService"), PaasContext.getProperty("cms.onboard.username"),
	            getAuth(AUTH_ONBOARD, 
	                PaasContext.getProperty("cms.onboard.username"),
	                PaasContext.getProperty("cms.onboard.password")),"PRIMARY");
    	}else {
	        return new CMSClient(PaasContext.getProperty("cms.onboard.userid", "OnboardingService"), PaasContext.getProperty("cms.onboard.username"),
	                null,"PRIMARY");
    	}
    }
    
    public synchronized String getAuth(final int authId, final String username, final String password) {
		if (PaasContext.isDev() && "1".equals(PaasContext.getBuildId())) {
			return null;
		}
        Calendar c = Calendar.getInstance();
        long now = c.getTime().getTime() / 1000;
        if (m_authToken[authId] == null || 
            m_lastAuth[authId] + PaasContext.getIntProperty("cms.auth.timeout", 3600) < now) {
			if (authId == AUTH_REPARO || authId == AUTH_ONBOARD) {
				String encryptedCachedToken = null;
				if (authId == AUTH_REPARO) {
					encryptedCachedToken = PaasContext.getProperty("cms.reparo.cached.token");
				} else if (authId == AUTH_ONBOARD) {
					encryptedCachedToken = PaasContext.getProperty("cms.onboard.cached.token");
				}

				String cachedToken = null;
				if (StringUtils.isNotBlank(encryptedCachedToken)) {
					try {
						cachedToken = StringEncrypter.strDecrypt(encryptedCachedToken);
					} catch (Exception e) {
					}
				}

				if (StringUtils.isNotBlank(cachedToken)) {
					m_authToken[authId] = cachedToken;
					m_lastAuth[authId] = now;
					return m_authToken[authId];
				}
				LOG.ERROR(this, "Failed to load cached token of " + username);
			}

            try {
                final String authToken = getCMSAuthToken(null, username, password);
                if (authToken != null) {
                    LOG.INFO(this, "Generated CMS auth token service changes: " +
                        username);
                    m_authToken[authId] = authToken;
                    m_lastAuth[authId] = now;
                } else {
                    LOG.ERROR(this, "Failed generating CMS auth token: " + username +
                        (m_authToken != null ? " [using old token]" : " [no old token]"));
                }
            } catch (Exception e) {
                LOG.ERROR(this, e, "Error generating CMS auth token: " + username +
                    (m_authToken[authId] != null ? " [using old token]" : " [no old token]"));
            }
        }

        return m_authToken[authId];
    }

	private String getCMSAuthToken(String repo, final String username, final String password) {
		if (StringUtils.isBlank(repo)) {
			repo = PaasContext.getProperty("cms.repo");
		}

		CMSClientConfig config = new CMSClientConfig(PaasContext.getProperty("cms.uri"), repo,
				PaasContext.getProperty("cms.branch"), Constants.META_PACKAGE + PaasContext.getProperty("cms.package"));
		config.setTimeOut(PaasContext.getIntProperty("cms.timeout", 20000));
		CMSClientService service = CMSClientService.getClientService(config);
		LOG.INFO(this, "Requesting service from: " + PaasContext.getProperty("cms.uri"));
		LOG.INFO(this, "Requesting service token for: " + username);
		return service.getToken(username, password);
	}
}
