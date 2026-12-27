package com.ebay.cloud.reparo.test;

import java.io.FileInputStream;
import java.io.ObjectInputStream;
import java.util.HashMap;
import java.util.List;

import org.apache.http.HttpEntity;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

public class TestManager {

    private static TestManager s_instance = null;
    private static Initializable s_initializable = null;
    private boolean m_running = false;
    private boolean m_results = false;
    private StringBuffer m_status = null;

    private String m_user = null;
    private String m_authcookie = null;
    private String m_tests = null;
    private HashMap<String, Entity> m_cmsresults = new HashMap<String, Entity>();
    private HashMap<String, Integer> m_highlightnumbers = new HashMap<String, Integer>();
	private String passpercentage = null;

	public static TestManager getInstance() {
        if (s_instance == null) {
            getInitializable();
        }
        if (s_instance == null) {
            LOG.ERROR(TestManager.class, "TestManager is not initialized!");
        }

        return s_instance;
    }

    public static synchronized Initializable getInitializable() {
        if (s_initializable == null) {
            BaseInitializable initializable = new BaseInitializable() {
                protected void initialize(final InitializationContext context) {
                    s_instance = new TestManager();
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

    public TestManager() {
        LOG.INFO(this, "TestManager initialized.");
    }

    public synchronized boolean isRunning() {
        return m_running;
    }
    public synchronized void setRunning(boolean running) {
        m_running = running;
    }

    public boolean hasResults() {
        return m_results;
    }
    public void setHasResults(boolean results) {
        m_results = results;
    }

    public synchronized String getStatus() {
        if (m_status == null) {
            return "n/a";
        }
        return m_status.toString();
    }
    public synchronized void addStatus(final String message) {
        if (m_status != null) {
            m_status.append(message).append("\n");
        }
    }
    
	public void clearStatus() {
		m_status = new StringBuffer();
	}
	
	public synchronized HashMap<String, Entity> get_cmsresults() {
		return m_cmsresults;
	}

	public synchronized void set_cmsresults(HashMap<String, Entity> m_cmsresults) {
		this.m_cmsresults = m_cmsresults;
	}
	
	public synchronized String getPasspercentage() {
		return passpercentage;
	}

	public synchronized void setPasspercentage(String passpercentage) {
		this.passpercentage = passpercentage;
	}
	
    public HashMap<String, Integer> get_highlightnumbers() {
		return m_highlightnumbers;
	}

	public void set_highlightnumbers(
			HashMap<String, Integer> m_highlightnumbers) {
		this.m_highlightnumbers = m_highlightnumbers;
	}
    
	public void smokeTest(final String tests, final String user, final String authcookie) {
        if (isRunning()) {
            LOG.INFO(this, "SmokeTest is already running.");
            return;
        }
        LOG.INFO(this, "SmokeTests kicking off [" + user + "] " + tests);
        m_tests = tests;
        m_user = user;
        m_authcookie = authcookie;
        setRunning(true);
        m_status = new StringBuffer();;
        (new SmokeTest()).start();
    }
    
    public void cmsSmokeTest() {
    	if (isRunning()) {
    		LOG.INFO(this, "CMSSmokeTest is already running.");
    		return;
    	}
    	m_highlightnumbers = new HashMap<String, Integer>();
    	LOG.INFO(this, "CMSSmokeTest kicking off");
    	m_tests = "CMSSkuTest,CMSRackTest,CMSNodeServerTest";
    	setRunning(true);
    	m_status = new StringBuffer();
    	(new CMSSmokeTest()).start();
    }

    @SuppressWarnings("unchecked")
    public HashMap <String, Entity> deserializedata() {
        HashMap<String, Entity> result = new HashMap<String, Entity> ();
        try {
            FileInputStream fis = new FileInputStream("/tmp/odbcmshashmap.ser");
            ObjectInputStream ois = new ObjectInputStream(fis);
            result = (HashMap < String, Entity > ) ois.readObject();
            ois.close();
            fis.close();
        } catch (Exception e) {
            LOG.ERROR(this, e, e.getMessage());
        }
        return result;
    }
    
    public String iafcall(String urlstr, final HttpEntity httpEntity, 
        NetworkUtil.OpType op) throws Exception {
            String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
        return NetworkUtil.perform(urlstr, httpEntity, op, null, m_user, null, null,
            tfToken, null,
            NetworkUtil.DATA_TIMEOUT, true);
    }
    public String netcall(String urlstr, final HttpEntity httpEntity, 
        NetworkUtil.OpType op) throws Exception {
        return NetworkUtil.perform(urlstr, httpEntity, op, null, m_user, 
            null, null, m_authcookie, NetworkUtil.DATA_TIMEOUT, true);
    }
    public boolean shouldRun(final String test) {
        return (m_tests.indexOf(test) >= 0);
    }

    public String getUser() {
        return m_user;
    }
    public String getAuthCookie() {
        return m_authcookie;
    }

    public String getGuest() {
        return PaasContext.getProperty("smoketest.guest.username", "_CASSINI_SDSM");
    }
    public String getGuestPassword() {
        return PaasContext.getProperty("smoketest.guest.password", "ebay@1234");
    }
    public String getURI() {
        return PaasContext.getProperty("smoketest.uri", "http://localhost:8080/reparo");
    }
    public String getAppService() {
        return PaasContext.getProperty("smoketest.appservice");
    }
}
