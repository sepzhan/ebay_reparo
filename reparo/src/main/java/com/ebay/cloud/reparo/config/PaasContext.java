package com.ebay.cloud.reparo.config;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.jar.Attributes;
import java.util.jar.Manifest;
import java.util.regex.Pattern;

import org.apache.commons.io.filefilter.FileFilterUtils;
import org.apache.commons.io.monitor.FileAlterationListenerAdaptor;
import org.apache.commons.io.monitor.FileAlterationMonitor;
import org.apache.commons.io.monitor.FileAlterationObserver;
import org.apache.commons.lang.ArrayUtils;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.secrets.SecretFileStore;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.IPMIStatus;
import com.ebay.cloud.reparo.ipmi.IPMIStatusAccess;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.PropertyExpander;
import com.ebay.cloud.reparo.util.StringEncrypter;
import com.ebay.cloud.reparo.util.XTrustProvider;
import com.ebay.cloud.reparo.workflow.util.EncryptionUtil;
import com.ebay.kernel.presentation.config.ServeTrafficCfg;

import net.sf.json.JSONObject;

/**
 * A PaaS Context is the application context.
 */
public final class PaasContext {
    private static PaasContext s_instance = null;

    private String m_home = null;
    private String m_buildid = null;
    private String m_fqdn = null;
    private String m_hostname = null;
    private Random m_random = null;
    private ConcurrentHashMap<String, String> m_props = null;
    private ConcurrentHashMap<String, String> m_status = null;

    private static long m_startTime = 0;
    private String m_appname = null;
    private String m_environment = null;
    private String m_overridePath = null;
    private boolean m_runInSrc = false;
    private boolean m_siteOutage = false;
    private boolean m_initFailure = false;

    public static final String UP = "UP";
    public static final String DOWN = "DOWN";
    public static final String SOURCE = "reparosrc";
    public static final String NOTIFY = "NOTIFY";
    public static final String DEV = "dev";
    public static final String PRODUCTION = "prod";
    public static final String PAYPAL = "paypal";
    public static final String STAGING = "staging";
    public static final String QA = "qa";
    private volatile String m_health = DOWN;
    private volatile boolean m_iaasHealthy = true;
    private volatile boolean m_clawHealthy = true;
    private volatile boolean m_jobsHealthy = true;
    private volatile boolean m_cmsHealthy = true;
    private volatile boolean m_firewallsHealthy = true;
    private List<Integer> m_outageCodes = null;
    private FileAlterationMonitor m_fileMonitor = null;

    static {
        m_startTime = System.currentTimeMillis();
    }

    /**
     * Construct a new PaasContext.
     */
    PaasContext(String home) throws Exception {
        m_home = home;
        m_random = new Random();
        s_instance = this;
        m_props = new ConcurrentHashMap<String, String>();
        m_status = new ConcurrentHashMap<String, String>();
        m_buildid = loadBuildId();

        LOG.INFO(PaasContext.class, "ctx.environment is >>> "+System.getProperty("ctx.environment"));
        
        if (m_environment == null) {
            m_environment = System.getProperty("ctx.environment", "1".equals(m_buildid) ? "dev" : "prod").toLowerCase();
        }

        if ("reparotess-stg-tessdev".equalsIgnoreCase(m_environment)) {
            m_props.put("reparotess-stg-tessdev", "true");
        }

        if ("pre-production".equalsIgnoreCase(m_environment) || 
            "staging".equalsIgnoreCase(m_environment) ||
            "reparotess-stg-tessdev".equalsIgnoreCase(m_environment)) {
            m_environment = STAGING;
        }

        if ("reparotess-dev-tessdev".equalsIgnoreCase(m_environment)) {
            m_environment = DEV;
        }

        if ("feature".equalsIgnoreCase(m_environment)) {
            m_environment = QA;
        }

        if ("production".equalsIgnoreCase(m_environment) ||
            "infrastructure".equalsIgnoreCase(m_environment) || "tcp".equalsIgnoreCase(m_environment)) {
            m_environment = PRODUCTION;
        }
        
        try {
            InetAddress inet = InetAddress.getLocalHost();
            m_hostname = inet.getHostAddress();
            //m_fqdn = inet.getCanonicalHostName();
            m_fqdn = inet.getHostAddress();
        } catch (UnknownHostException e) {
            m_fqdn = "localhost";
            m_hostname = "unknownHost";
        }
        m_props.put("ctx.hostname", m_hostname);
        LOG.INFO(PaasContext.class, "ctx.hostname is>>>"+m_hostname);        
        if(StringUtils.isNotBlank(m_hostname)) {
        	try {        		
        		StateServer.setInstance(new StateServer());
        		String env = null;//StateServer.getInstance().getInitialEnvLabel(m_hostname);
        		//LOG.INFO(PaasContext.class, "app env is>>>"+env);
        		if(StringUtils.equalsIgnoreCase(env, "reparotess-stg-tessdev")) {
        			m_environment = STAGING;
        			m_props.put("reparotess-stg-tessdev", "true");
        		}else if(StringUtils.equalsIgnoreCase(env, "reparotess-dev-tessdev")) {
        			m_environment = DEV;        			
        		}else if(env==null && (StringUtils.startsWithIgnoreCase(m_hostname, "10.50") || StringUtils.startsWithIgnoreCase(m_hostname, "10.51"))) {
        			m_environment = DEV;        			
        		}        		
        		LOG.INFO(PaasContext.class, "cronusapp home is>>>"+System.getenv("CRONUSAPP_HOME"));
        		
        	}catch(Exception ignore) {}
        }
        LOG.INFO(PaasContext.class, "m_environment is>>> " + m_environment);
        // Load properties
        initProperties();
        m_appname = PaasContext.getProperty("ctx.appname", "reparo");

        
        LOG.INFO(PaasContext.class, "Initializing reparo for " + m_environment + " on " + m_fqdn);

        validateConfig(m_environment, m_buildid);
        NetworkUtil.disableCertificateValidation();
        XTrustProvider.install();
        initReloader();
    }

    /**
     * Initialize m_props property objects.
     */
    private void initProperties() throws Exception {
        String path;

        // Load the default properties
        path = "/config/base.properties";
        try {
	        InputStream is = s_instance.getClass().getResourceAsStream(path);
	        if (is == null) {
	        	path = "/resources/config/base.properties";
	        }
        }catch(Exception ignore) {}
        boolean isClasspathResource = true;
        Properties baseProps = readProps(path, isClasspathResource);


        // Override with dev/prod/qa/staging app properties
        path = "/config/" + m_environment + ".properties";
        try {
	        InputStream is = s_instance.getClass().getResourceAsStream(path);
	        if (is == null) {
	        	path = "/resources/config/" + m_environment + ".properties";
	        }
        }catch(Exception ignore) {}
        Properties envProps = readProps(path, isClasspathResource);

        String overridePath = getRawProperty("ctx.overrides.dir", envProps, baseProps) + "/"
                + getRawProperty("ctx.overrides.file", envProps, baseProps);
        boolean isOverridesClasspathResource = false;
        Properties overrideProps = readProps(overridePath, isOverridesClasspathResource);

        // The keys must be loaded before the first b1- value is decrypted, and applyProps is what decrypts them.
        // Throws (failing startup) if either key can't be loaded.
        loadBlowfishKeys();

        applyProps(m_props, baseProps);
        applyProps(m_props, envProps);
        m_props.put("ctx.environment", m_environment);
        String pw = "";
        
        Process process = null;
        try {
	        String[] cmd = { "bash","-c" ,"cat /etc/secrets/reparoadmin-password" };
			ProcessBuilder pb = new ProcessBuilder(cmd);
	    	process = pb.start();
	        InputStream is = process.getInputStream();
	        InputStreamReader isr = new InputStreamReader(is);
	        BufferedReader br = new BufferedReader(isr);
	        String temp;
	        StringBuilder response = new StringBuilder();
	        while ((temp = br.readLine()) != null) {
	            response.append(temp);
	        }
	        br.close();
	        is = process.getErrorStream();
	        isr = new InputStreamReader(is);
	        br = new BufferedReader(isr);
	        
	        while ((temp = br.readLine()) != null) {
	            //response.append(temp+"\n");
	        }
	        br.close();
	        try {
	            int exitValue = process.waitFor();                
	            LOG.INFO(this, "startup load adpw>>> "+exitValue);
	        } catch (InterruptedException e) {
	            //ignore
	        }
	        pw = response.toString();
        }catch(Throwable ignore) {}
        
        if(isDev()) {
        	pw = "abc1234";
        }
        
        String gitlabpw = "";
                
        try {
	        String[] cmd = { "bash","-c" ,"cat /etc/gitlab/gitlab-password" };
			ProcessBuilder pb = new ProcessBuilder(cmd);
	    	process = pb.start();
	        InputStream is = process.getInputStream();
	        InputStreamReader isr = new InputStreamReader(is);
	        BufferedReader br = new BufferedReader(isr);
	        String temp;
	        StringBuilder response = new StringBuilder();
	        while ((temp = br.readLine()) != null) {
	            response.append(temp);
	        }
	        br.close();
	        is = process.getErrorStream();
	        isr = new InputStreamReader(is);
	        br = new BufferedReader(isr);
	        
	        while ((temp = br.readLine()) != null) {
	            //response.append(temp+"\n");
	        }
	        br.close();
	        try {
	            int exitValue = process.waitFor();                
	            LOG.INFO(this, "startup load gitlabpw>>> "+exitValue);
	        } catch (InterruptedException e) {
	            //ignore
	        }
	        gitlabpw = response.toString();
        }catch(Throwable ignore) {}
        
        if(StringUtils.isNotBlank(gitlabpw)) {
        	m_props.put("gitlab.pwd", gitlabpw);
        } else {
            m_props.put("gitlab.pwd", "xxxxx");
        }

        if(StringUtils.isNotBlank(pw)) {
	        m_props.put("iaas.auth.password", pw);
	        m_props.put("ceph.auth.password", pw);
	        m_props.put("nudata.auth.password", pw);
	        m_props.put("salt.dev.auth.password", pw);
	        m_props.put("diagnostics.autorun.password", pw);
	        m_props.put("cms.reparo.password", pw);
	        m_props.put("nova.auth.password", pw);
	        m_props.put("auth.ldap.dir.password", pw);
	        m_props.put("auth.keystone.password", pw);
	        m_props.put("auth.health.password", pw);
	        m_props.put("puppet.service.password", pw);
	        m_props.put("kafka.fixc3hypervisor.password", pw);
	        m_props.put("jobs.reschedule.password", pw);
	        m_props.put("tess.user.pwd", pw);
	        // m_props.put("gitlab.pwd", gitlabpw);
        }
        m_overridePath = overridePath;
        // A missing or unreadable overrides file was already logged (or ignored) by readProps.
        applyProps(m_props, overrideProps);
    }

    /**
     * Reads both Blowfish keys once from their mounted secret files ({@code /etc/secrets/...}, the same source as
     * {@code /etc/secrets/reparoadmin-password}); from then on they are the keys every {@code b1-} encrypt and decrypt
     * uses. There is no hardcoded fallback.
     *
     * <p>
     * Reads files only: no Fidelius/TrustFabric HTTP call. Runs in every environment. Each key logs one INFO line
     * with its secret path when loaded, or one ERROR when its file is missing, unreadable, blank or
     * not printable ASCII (the signal that provisioning failed); a pod whose files live elsewhere points at them with
     * the JVM system properties {@code reparo.blowfish.session-and-config.path} and
     * {@code reparo.blowfish.task-input.path}.
     *
     * <p>
     * Runs only here, once: the overrides reloader doesn't reload keys, so a secret file fixed or provisioned after
     * startup takes effect only after Reparo is restarted.
     *
     * <p>
     * Fails startup if either key isn't loaded: the keys are critical (session cookies, {@code b1-} configuration
     * values and task input all depend on them), so a provisioning problem must surface at deploy time rather than as
     * scattered encrypt/decrypt failures later. Both keys are always attempted, so the log carries one ERROR per
     * missing key (from {@code BlowfishKey.load}) before the exception names which keys failed, using the same key
     * names ({@link StringEncrypter#KEY_NAME}, {@link EncryptionUtil#KEY_NAME}) as those ERROR lines.
     *
     * @throws IllegalStateException
     *             if either key couldn't be loaded, or loading failed unexpectedly; it propagates out of
     *             {@link #init} and {@code StartupListener} turns it into a failed webapp startup
     */
    private static void loadBlowfishKeys() {
        if (isDev()) {
            StringEncrypter.loadDevKey();
            LOG.INFO(PaasContext.class, "Loaded accepted development Blowfish key; task-input key is disabled");
            return;
        }

        SecretFileStore secretFileStore = new SecretFileStore();
        List<String> failedKeys = new ArrayList<String>();
        try {
            if (!StringEncrypter.loadKey(secretFileStore)) {
                failedKeys.add(StringEncrypter.KEY_NAME);
            }
            if (!EncryptionUtil.loadKey(secretFileStore)) {
                failedKeys.add(EncryptionUtil.KEY_NAME);
            }
        } catch (RuntimeException e) {
            throw new IllegalStateException("Loading Blowfish key secret files failed; failing startup", e);
        }
        if (!failedKeys.isEmpty()) {
            throw new IllegalStateException("Blowfish key(s) " + failedKeys + " could not be loaded from their "
                    + "secret files (see the ERROR above); failing startup because encrypting and decrypting b1- "
                    + "values and session cookies would fail");
        }
    }

    /**
     * Looks a property up across raw property files, honoring their precedence, without decrypting it.
     *
     * <p>
     * Used before {@link #applyProps} runs, when {@code m_props} is still empty, e.g. for {@code ctx.overrides.*}.
     *
     * @param key
     *            the property name
     * @param layersHighestFirst
     *            the raw property files, highest precedence first; null entries (an unreadable file) are skipped
     * @return the trimmed value from the first layer that defines {@code key}, or null if none does
     */
    private static String getRawProperty(String key, Properties... layersHighestFirst) {
        for (Properties layer : layersHighestFirst) {
            String value = Objects.isNull(layer) ? null : layer.getProperty(key);
            if (Objects.nonNull(value)) {
                return value.trim();
            }
        }
        return null;
    }

    private void initReloader() throws Exception {
        try {
            boolean isOverridesClasspathResource = false;
            // Reload overrides any time they change on disk (dynamically)
            FileAlterationObserver observer = new FileAlterationObserver(new File(getProperty("ctx.overrides.dir")),
                FileFilterUtils.and(FileFilterUtils.fileFileFilter(),
                FileFilterUtils.nameFileFilter(getProperty("ctx.overrides.file"))));
            observer.addListener(new FileAlterationListenerAdaptor() {
                @Override
                public void onFileChange(File file) {
                    try {
                        LOG.INFO(PaasContext.class, "Overrides changed, reloading.");
                        loadProps(m_props, m_overridePath, isOverridesClasspathResource);
                    } catch (Exception e) {
                        LOG.WARN(PaasContext.class, e, "Failure reloading changed overrides");
                    }
                }

                @Override
                public void onFileCreate(File file) {
                    try {
                        LOG.INFO(PaasContext.class, "Overrides created, reloading.");
                        loadProps(m_props, m_overridePath, isOverridesClasspathResource);
                    } catch (Exception e) {
                        LOG.WARN(PaasContext.class, e, "Failure reloading created overrides");
                    }
                }
            });

            // Check every 10 seconds
            m_fileMonitor = new FileAlterationMonitor(10 * 1000);
            m_fileMonitor.addObserver(observer);
            m_fileMonitor.start();
            LOG.INFO(PaasContext.class, "Overrides reloader initialized, check every 10 seconds.");
        } catch (Exception fe) {
            LOG.WARN(PaasContext.class, fe, "Failure initializing override reloader.");
        }
    }

    /**
     * Reads a property file and copies it into {@code props}, decrypting {@code b1-} values.
     *
     * <p>
     * Used by the overrides hot-reload. An unreadable file is logged (except a missing overrides file) and changes
     * nothing.
     *
     * @param props
     *            the live properties to update
     * @param path
     *            the file's path: a classpath resource if {@code isClasspathResource}, otherwise a file system path
     * @param isClasspathResource
     *            whether {@code path} is a classpath resource
     */
    private static void loadProps(Map<String, String> props, String path,
        boolean isClasspathResource) throws Exception {
        applyProps(props, readProps(path, isClasspathResource));
    }

    /**
     * Reads a property file without decrypting anything.
     *
     * <p>
     * Separate from {@link #applyProps} so raw values (e.g. {@code ctx.overrides.*}) can be read before any
     * {@code b1-} value is decrypted. Never throws: a missing or unreadable file is logged (except a missing overrides
     * file, which is optional) and returns null.
     *
     * @param path
     *            the file's path: a classpath resource if {@code isClasspathResource}, otherwise a file system path
     * @param isClasspathResource
     *            whether {@code path} is a classpath resource
     * @return the file's properties, or null if it can't be read
     */
    private static Properties readProps(String path, boolean isClasspathResource) {
        InputStream is = null;
        try {
            if (isClasspathResource)
                is = s_instance.getClass().getResourceAsStream(path);
            else
                is = new FileInputStream(path);
            if (Objects.isNull(is)) {
                throw new Exception("Can't find resource: " + path);
            }

            Properties fileProperties = new Properties();
            fileProperties.load(is);
            return fileProperties;
        } catch (FileNotFoundException fnf) {
            if (!path.endsWith("overrides"))
                LOG.ERROR(PaasContext.class, "Configuration files not found: " + path);
        } catch (Exception e) {
            LOG.ERROR(PaasContext.class, e, "loadProps: Exception reading " + path);
        } finally {
            try {
                if (Objects.nonNull(is))
                    is.close();
            } catch (IOException io) {
                // ignore
            }
        }
        return null;
    }

    /**
     * Copies {@code fileProperties} into {@code props}, trimming every value and decrypting {@code b1-} values.
     *
     * <p>
     * A null {@code fileProperties} (unreadable file) changes nothing. A {@code b1-} value that fails to decrypt is
     * kept as-is (unit tests have no valid ciphertext).
     *
     * @param props
     *            the live properties to update
     * @param fileProperties
     *            the file's raw properties, from {@link #readProps}; may be null
     */
    private static void applyProps(Map<String, String> props, Properties fileProperties) {
        if (Objects.isNull(fileProperties)) {
            return;
        }
        Enumeration<?> filePropertyNames = fileProperties.propertyNames();
        while (filePropertyNames.hasMoreElements()) {
            String propertyName = (String) filePropertyNames.nextElement();

            // Trim all properties so no trailing spaces etc.
            // result in mis-match on int/boolean properties.
            String value = fileProperties.getProperty(propertyName);
            if (Objects.nonNull(value)) {
                value = value.trim();
                if (value.startsWith("b1-")) {
                    try {
                        value = StringEncrypter.strDecrypt(value);
                    } catch (Exception se) {
                        //ignore: not valid encryption (won't work with junit)
                    }
                }
            } else {
                value = "";
            }

            props.put(propertyName, value);
        }
    }

    public static void init(String home) throws Exception {
    	LOG.INFO(PaasContext.class, "Initial home is: " + home);
        s_instance = new PaasContext(home);
        System.getProperties().putAll(PaasContext.getProperties());
        s_instance.m_runInSrc = (home != null && home.startsWith("src"));

        // Generate all the configuration files
        List<String> genList = PaasContext.getListProperty("config.generate");
        if (genList != null) {
            for (String gen : genList) {
                String src = PaasContext.getProperty("config." + gen + ".template");
                String dst = PaasContext.getProperty("config." + gen + ".output");
                if ((src == null) || (dst == null))
                    continue;

                LOG.INFO(PaasContext.class, "Expanding configuration file: " + dst);
                PropertyExpander.expandFiles(s_instance.m_home + src,
                    s_instance.m_home + dst);
            }
        }
    }

    public static void shutdown() {
        try {
            if (s_instance.m_fileMonitor != null) {
                s_instance.m_fileMonitor.stop();
            }
        } catch (Exception e) {
            LOG.ERROR(PaasContext.class, e, "Error while stopping FileAlterationMonitor.");
        }
    }

    public static PaasContext getReference() {
        return s_instance;
    }

    public static String getHome() {
        return s_instance.m_home;
    }
    public static String getFQDN() {
        return s_instance.m_fqdn;
    }
    public static String getHostname() {
        return s_instance.m_hostname;
    }

    public static String getBuildId() {
        return s_instance.m_buildid;
    }

    public static int getRandom(int max) {
        return s_instance.m_random.nextInt(max);
    }

    public static ExecutorService newSingleThreadExecutor(long keepalive) {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1,
            keepalive, TimeUnit.MILLISECONDS,
            new LinkedBlockingQueue<Runnable>());
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    public static ExecutorService newFixedThreadPool(int nThreads, long keepalive) {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(nThreads, nThreads,
            keepalive, TimeUnit.MILLISECONDS,
            new LinkedBlockingQueue<Runnable>(getFixedThreadPoolQueueSize(nThreads)),
            new ThreadPoolExecutor.CallerRunsPolicy());
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    private static int getFixedThreadPoolQueueSize(int nThreads) {
        int defaultQueueSize = Math.max(1000, nThreads * 100);
        int queueSize = getIntProperty("paas.fixed.thread.pool.queue.size", defaultQueueSize);
        return Math.max(nThreads, queueSize);
    }

    public static ExecutorService newBlockingThreadPool(int nThreads, long keepalive) {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(nThreads, nThreads,
            keepalive, TimeUnit.MILLISECONDS, 
            new LinkedBlockingQueue<Runnable>(nThreads * 3), 
            new ThreadPoolExecutor.CallerRunsPolicy());
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    public static Map<String,String> getProperties() {
        return s_instance.m_props;
    }

    public static String getProperty(String key) {
        if (s_instance == null)
            return null;
        return s_instance.m_props.get(key);
    }
    
    
    
    
    public static boolean updatedToLatest(String user, final String lomIp, String lastPassword, String newPassword) {
    	if(StringUtils.isBlank(newPassword)) {
    		return false;
    	}
    	LOG.INFO(PaasContext.class, "updatedToLatest>>>"+lomIp+ ">>>" +user);
    	String response = BMC.exeLocalIPMICommand("power status", 15, 2, lomIp, user, newPassword);
    	LOG.DEBUG(PaasContext.class, "updatedToLatest>>> user is "+user+", lomIp is "+lomIp + ", lastPassword is "+lastPassword+", newPassword is "+newPassword);
    	LOG.DEBUG(PaasContext.class, "updatedToLatest>>> response is "+response);
        if(StringUtils.containsIgnoreCase(response, "power is o")){
        	CacheManager.getInstance().set("ipmi.username."+user+"_"+lomIp, newPassword, 3600*24); 
        	//CacheManager.getInstance().set("ipmi.lock_"+lomIp, Boolean.FALSE, 30);
        	try {
        		IPMIStatusAccess.insertOrUpdateLomStatus(new IPMIStatus(lomIp, user, newPassword, "latest password check passed", 0));
        	}catch(Throwable ignore) {}
        	LOG.INFO(PaasContext.class, "updatedToLatest skip as success>>> "+lomIp+" user is "+user);
        	return true;
        }
        
    	
    	
    	if(StringUtils.containsIgnoreCase(response, "Unable to establish") && !StringUtils.containsIgnoreCase(response, "insufficient resources for session")){
        	String newCredential = null;
        	if(StringUtils.isNotBlank(lastPassword)) {
	        	response = BMC.exeLocalIPMICommand("power status", 15, 1, lomIp, user, lastPassword);
	        	LOG.DEBUG(PaasContext.class, "updatedToLatest>>> response2 is "+response);
	        	if(StringUtils.containsIgnoreCase(response, "power is o")){
	        		newCredential = user+"___"+lastPassword;
	            }else{
	            	newCredential = BMC.tryOtherIPMIUsers(lomIp);
	            }
        	}else {
        		newCredential = BMC.tryOtherIPMIUsers(lomIp);
        	}
        	LOG.DEBUG(PaasContext.class, "updatedToLatest>>> newCredential is "+newCredential);
        	if(StringUtils.isNotBlank(newCredential)) {
        		
        		try {
            		Boolean locked = (Boolean)(CacheManager.getInstance().get("ipmi.lock_"+lomIp));
            		if(locked==null || !locked) {    			
            			CacheManager.getInstance().set("ipmi.lock_"+lomIp, Boolean.TRUE, 60);
            		}else{
            			//response = BMC.exeLocalIPMICommand("power status", 15, 2, lomIp, user, newPassword);
//            	    	LOG.DEBUG(PaasContext.class, "updatedToLatest>>> user is "+user+", lomIp is "+lomIp + ", lastPassword is "+lastPassword+", newPassword is "+newPassword);
//            	    	LOG.DEBUG(PaasContext.class, "updatedToLatest>>> response is "+response);
            	    	LOG.INFO(PaasContext.class, "updatedToLatest no lock>>>"+lomIp+ ">>>" +user);
//            	        if(StringUtils.containsIgnoreCase(response, "power is o")){
//            	        	CacheManager.getInstance().set("ipmi.username."+user+"_"+lomIp, newPassword, 3600*24);  
//            	        	return true;
//            	        }else {
//            	        	return false;
//            	        }
            	    	
            	    	return false;
            		}
        		}catch(Exception ignore) {}
        		
        		
        		boolean newEnabled = BMC.enableIPMIUsers(newCredential, lomIp, user, newPassword);
        		Boolean locked = (Boolean)(CacheManager.getInstance().get("ipmi.lock_"+lomIp));
        		if(locked!=null) {    			
        			CacheManager.getInstance().delete("ipmi.lock_"+lomIp);
        		}
        		LOG.INFO(PaasContext.class, "updatedToLatest>>>"+lomIp+">>>"+user+">>>result is "+newEnabled);
    			if(newEnabled) {    				
    				CacheManager.getInstance().set("ipmi.username."+user+"_"+lomIp, newPassword, 3600*24);    
    				//CacheManager.getInstance().set("ipmi.lock_"+lomIp, Boolean.FALSE, 30);
    				try {
    					IPMIStatusAccess.insertOrUpdateLomStatus(new IPMIStatus(lomIp, user, newPassword, "update to latest succeed",1));
    				}catch(Throwable ignore) {}
    		    	LOG.INFO(PaasContext.class, "updatedToLatest success>>> "+lomIp+" user is "+user);

    	        	return true;    	        	
    			}else {
    				try {
    					IPMIStatusAccess.insertOrUpdateLomStatus(new IPMIStatus(lomIp, user, newPassword, "update to latest failed [lom issue: set new password command failed]",-1));
    				}catch(Throwable ignore) {}
    			}
        	}else {
        		try {
        			IPMIStatusAccess.insertOrUpdateLomStatus(new IPMIStatus(lomIp, user, newPassword, "update to latest failed [password issue: no correct credential to update]",-2));
        		}catch(Throwable ignore) {}
        	}
        }else if(StringUtils.containsIgnoreCase(response, "insufficient resources for session")){
        	try {
    			IPMIStatusAccess.insertOrUpdateLomStatus(new IPMIStatus(lomIp, user, newPassword, "update to latest failed [lom issue: insufficient resources for session]",-3));
    		}catch(Throwable ignore) {}
        }else {
        	try {
        		if(StringUtils.isBlank(response)) {
        			response = "unknown";
        		}else {
        			if(response.length()>150) {
        				response = response.substring(0,150);
        			}
        		}
    			IPMIStatusAccess.insertOrUpdateLomStatus(new IPMIStatus(lomIp, user, newPassword, "update to latest failed [lom issue: "+response+"]",-9));
    		}catch(Throwable ignore) {}
        }
        //CacheManager.getInstance().set("ipmi.lock_"+lomIp, Boolean.FALSE, 30);
        LOG.INFO(PaasContext.class, "updatedToLatest fail>>> "+lomIp+" user is "+user);
    	return false;
    }
    
    //ipmi password rotation
    public static String getIPMIPassword(String user, String lomIp) {
    	if(isDev()) {
        	if(StringUtils.equalsIgnoreCase(user, PaasContext.getProperty("ipmi.username"))){
	    		return PaasContext.getProperty("ipmi.password");
			}else {
				return PaasContext.getProperty("ipmi.console.password");
			}        	
        }
    	String returnValue = null;
    	String[] nameList = new String[] {"cloudmgr","console","root"};
    	if ( !ArrayUtils.contains( nameList, user ) ) {
    		return null;
    	}
    	
        
    	if(Boolean.parseBoolean(PaasContext.getProperty("ipmi.password.rotation", "false"))) {    		
        	String lastPassword = (String) CacheManager.getInstance().get("ipmi.username."+user+"_"+lomIp);
        	String newPassword = (String) CacheManager.getInstance().get("ipmi.username."+user);
        	LOG.DEBUG(PaasContext.class, "getIPMIPassword for "+user+"_"+lomIp+">>> lastPassword is "+lastPassword + ", newPassword is "+newPassword);
        	if(StringUtils.isNotBlank(lastPassword) && StringUtils.equals(lastPassword, newPassword)) {
        		returnValue = lastPassword;
        	}else if(StringUtils.isNotBlank(lastPassword) && StringUtils.isNotBlank(newPassword) && !StringUtils.equals(lastPassword, newPassword)) {
        		if(updatedToLatest(user, lomIp, lastPassword, newPassword)) {
        			returnValue = newPassword;
        		}else {
        			returnValue = lastPassword;
        		}
        	}else if(StringUtils.isBlank(lastPassword) && StringUtils.isNotBlank(newPassword)) {
        		if(updatedToLatest(user, lomIp, lastPassword, newPassword)) {
        			returnValue = newPassword;
        		}
        	}else if(StringUtils.isBlank(newPassword)) {
        		newPassword = BMC.getLatestIPMIPassword(user, 2);
        		if(StringUtils.isNotBlank(newPassword) && StringUtils.equals(lastPassword, newPassword)) {
        			returnValue = newPassword;
        		}else if(StringUtils.isNotBlank(newPassword)) {
	        		if(updatedToLatest(user, lomIp, lastPassword, newPassword)) {
	        			returnValue = newPassword;
	        		}
        		}
        		if(StringUtils.isNotBlank(lastPassword)) {
        			returnValue = lastPassword;       		
        		}
        	}
        	
        	try {
    	    	for(String name: nameList) {
    	    		if(!StringUtils.equals(name, user)) {
    	    			String password = (String) CacheManager.getInstance().get("ipmi.username."+name+"_"+lomIp);
    	    			if(!StringUtils.equals(password, newPassword)) {
    	    				LOG.INFO(PaasContext.class, "getIPMIPassword for one>>> start checking "+name+" on "+lomIp);
    	    				getIPMIPasswordForOne(name, lomIp);
    	    			}else {
    	    				LOG.INFO(PaasContext.class, "getIPMIPassword for one>>> skip checking "+name+" on "+lomIp);
    	    			}
    	    		}
    	    	}
        	}catch(Exception ignore) {}
    	}
    	if(StringUtils.isBlank(returnValue)) {
	    	if(StringUtils.equalsIgnoreCase(user, PaasContext.getProperty("ipmi.username"))){
	    		returnValue = PaasContext.getProperty("ipmi.password");
			}else {
				returnValue = PaasContext.getProperty("ipmi.console.password");
			}
    	}    	
    	return returnValue;
    
    }
    
    
    public static String getLatestIPMIPassword(String user, String lomIp) {
    	String lastPassword = (String) CacheManager.getInstance().get("ipmi.username."+user+"_"+lomIp);
    	if(StringUtils.isBlank(lastPassword)) {    		
    		lastPassword = (String) CacheManager.getInstance().get("ipmi.username."+user);
    		if(StringUtils.isBlank(lastPassword)) {    		
        		lastPassword = BMC.getLatestIPMIPassword(user, 2);
        	}
    	}     	    	    	   	   
    	return lastPassword;
    }

    public static String getCachedIPMIPassword(String user, String lomIp) {
        String password = (String) CacheManager.getInstance().get("ipmi.username." + user + "_" + lomIp);
        String source = "per-lom cache";
        if (StringUtils.isBlank(password)) {
            password = (String) CacheManager.getInstance().get("ipmi.username." + user);
            source = "global cache";
        }
        if (StringUtils.isBlank(password)) {
            password = StringUtils.equalsIgnoreCase(user, PaasContext.getProperty("ipmi.username"))
                    ? PaasContext.getProperty("ipmi.password")
                    : PaasContext.getProperty("ipmi.console.password");
            source = "configured fallback";
        }
        LOG.INFO(PaasContext.class, "Selected " + source + " IPMI credential for " + user + " on " + lomIp);
        return password;
    }
    
    
    
    public static String getMiniOSPassword() {
    	if(Boolean.parseBoolean(PaasContext.getProperty("minios.password.rotation", "true"))) {
        	String lastPassword = (String) CacheManager.getInstance().get("minios.password");
        	
        	LOG.DEBUG(PaasContext.class, "getMiniOSPassword>>> lastPassword is "+lastPassword);
        	if(StringUtils.isNotBlank(lastPassword)) {
        		return lastPassword;
        	}else{
        		String newPassword = BMC.getLatestMiniOSPassword(2);
        		if(StringUtils.isNotBlank(newPassword)) {        			
        			return newPassword;
        		}
        	}
    	}    	
    	return PaasContext.getProperty("minios.password");
    
    }
    
    
    
    public static String getIPMIPasswordForOne(String user, String lomIp) {
    	String returnValue = null;    	
        if(isDev()) {
        	if(StringUtils.equalsIgnoreCase(user, PaasContext.getProperty("ipmi.username"))){
	    		returnValue = PaasContext.getProperty("ipmi.password");
			}else {
				returnValue = PaasContext.getProperty("ipmi.console.password");
			}
        	return returnValue;
        }
    	if(Boolean.parseBoolean(PaasContext.getProperty("ipmi.password.rotation", "false"))) {
        	String lastPassword = (String) CacheManager.getInstance().get("ipmi.username."+user+"_"+lomIp);
        	String newPassword = (String) CacheManager.getInstance().get("ipmi.username."+user);
        	LOG.DEBUG(PaasContext.class, "getIPMIPassword>>> lastPassword is "+lastPassword + ", newPassword is "+newPassword);
        	if(StringUtils.isNotBlank(lastPassword) && StringUtils.equals(lastPassword, newPassword)) {
        		returnValue = lastPassword;
        	}else if(StringUtils.isNotBlank(lastPassword) && StringUtils.isNotBlank(newPassword) && !StringUtils.equals(lastPassword, newPassword)) {
        		if(updatedToLatest(user, lomIp, lastPassword, newPassword)) {
        			returnValue = newPassword;
        		}else {
        			returnValue = lastPassword;
        		}
        	}else if(StringUtils.isBlank(lastPassword) && StringUtils.isNotBlank(newPassword)) {
        		if(updatedToLatest(user, lomIp, lastPassword, newPassword)) {
        			returnValue = newPassword;
        		}
        	}else if(StringUtils.isBlank(newPassword)) {
        		newPassword = BMC.getLatestIPMIPassword(user, 1);
        		if(StringUtils.isNotBlank(newPassword) && StringUtils.equals(lastPassword, newPassword)) {
        			returnValue = newPassword;
        		}else if(StringUtils.isNotBlank(newPassword)) {
	        		if(updatedToLatest(user, lomIp, lastPassword, newPassword)) {
	        			returnValue = newPassword;
	        		}
        		}
        		if(StringUtils.isNotBlank(lastPassword)) {
        			returnValue = lastPassword;       		
        		}
        	}
    	}
    	if(StringUtils.isBlank(returnValue)) {
	    	if(StringUtils.equalsIgnoreCase(user, PaasContext.getProperty("ipmi.username"))){
	    		returnValue = PaasContext.getProperty("ipmi.password");
			}else {
				returnValue = PaasContext.getProperty("ipmi.console.password");
			}
    	}
    	LOG.INFO(PaasContext.class, "getIPMIPassword for one>>> done checking "+user+" on "+lomIp);
    	return returnValue;
    
    }
    
    

    // Used for test suite only
    public static void setProperty(String key, String value) {
        if (s_instance == null)
            return;
        s_instance.m_props.put(key, value);
    }

    public static String getProperty(String key, String deflt) {
        if (s_instance == null)
            return deflt;
        String p = s_instance.m_props.get(key);
        if (p == null)
            return deflt;

        return p;
    }

    public static List<String> getListProperty(String key) {
        if (s_instance == null)
            return null;
        String p = s_instance.m_props.get(key);
        if (StringUtils.isBlank(p))
            return null;

        List<String> list = new ArrayList<String>();
        for (String s : p.split(" ")) {
            list.add(s.trim());
        }

        return list;
    }
    
    public static List<String> getListByComma(String key) {
        if (s_instance == null)
            return null;
        String p = s_instance.m_props.get(key);
        if (StringUtils.isBlank(p))
            return null;

        List<String> list = new ArrayList<String>();
        for (String s : p.split(",")) {
            list.add(s.trim());
        }

        return list;
    }

    public static HashSet<String> getSetProperty(String key) {
        if (s_instance == null)
            return null;
        String p = s_instance.m_props.get(key);
        if (StringUtils.isBlank(p))
            return null;

        HashSet<String> set = new HashSet<String>();
        for (String s : p.split(" ")) {
            set.add(s.trim());
        }
        return set;
    }

    public static int getIntProperty(String key, int deflt) {
        if (s_instance == null)
            return deflt;
        String p = s_instance.m_props.get(key);
        if (p == null)
            return deflt;

        try {
            return Integer.parseInt(p);
        } catch (NumberFormatException e) {
            LOG.ERROR(PaasContext.class, "getIntProperty(" + key + ") NFE.");
        }

        return deflt;
    }

    public static long getLongProperty(String key, long deflt) {
        if (s_instance == null)
            return deflt;
        String p = s_instance.m_props.get(key);
        if (p == null)
            return deflt;

        try {
            return Long.parseLong(p);
        } catch (NumberFormatException e) {
            LOG.ERROR(PaasContext.class, "getLongProperty(" + key + ") NFE.");
        }

        return deflt;
    }

    public static float getFloatProperty(String key, float deflt) {
        if (s_instance == null)
            return deflt;
        String p = s_instance.m_props.get(key);
        if (p == null)
            return deflt;

        try {
            return Float.parseFloat(p);
        } catch (NumberFormatException e) {
            LOG.ERROR(PaasContext.class, "getFloatProperty(" + key + ") NFE.");
        }

        return deflt;
    }

    public static boolean contains(String key) {
		if (s_instance == null) {
			LOG.ERROR(PaasContext.class, "s_instance is null.");
			return false;
		}
		return s_instance.m_props.containsKey(key);
	}
    
    public static boolean getBooleanProperty(String key, boolean deflt) {
        if (s_instance == null)
            return deflt;
        String p = s_instance.m_props.get(key);
        if (p == null)
            return deflt;

        if (p.equalsIgnoreCase("true"))
            return true;
        else if (p.equalsIgnoreCase("false"))
            return false;

        try {
            // Handle 0 and non-zero
            return Integer.parseInt(p) != 0;
        } catch (NumberFormatException e) {
            LOG.ERROR(PaasContext.class, "getBooleanProperty(" + key + ") !true|false");
        }

        return deflt;
    }

    public static long getStartTime() {
        return m_startTime;
    }

    public static String getEnvironment() {
        return getReference().m_environment;
    }
    public static boolean isDev() {
        return DEV.equals(getReference().m_environment);
    }
    public static boolean isQa() {
        return QA.equals(getReference().m_environment);
    }
    public static boolean isStaging() {
        return STAGING.equals(getReference().m_environment);
    }
    public static boolean isProduction() {
        return PRODUCTION.equals(getReference().m_environment);
    }
    public static boolean isPaypal() {
        return PAYPAL.equals(getReference().m_environment);
    }
    
    public static boolean isDebug() {
    	return getBooleanProperty("system.debug", false);
    }

    public static String getAppName() {
        return getReference().m_appname;
    }

    public static String getStarted() {
        return DateUtil.format(new java.util.Date(m_startTime));
    }

    public synchronized static boolean isSiteOutage() {
        return s_instance.m_siteOutage;
    }
    public synchronized static void setSiteOutage(boolean outage) {
        s_instance.m_siteOutage = outage;
    }

    public synchronized static void setInitFailure() {
        if (s_instance != null) {
            s_instance.m_initFailure = true;
            setHealth(false, true, Health.OUTAGE_INITIALIZED, 
                "Failed initializing", "Startup");
        }
    }

    public static void disableTraffic(String reason) {
        s_instance.m_health = DOWN;
        ServeTrafficCfg.disableTraffic();
        LOG.ERROR(PaasContext.class, "Server health marked down: " + reason);
    }

    public static void setHealth(boolean up, boolean changeTraffic,
        int outageCode, String outages, String user) {
        List<Integer> outageCodes = new ArrayList<Integer>();
        outageCodes.add(outageCode);
        setHealth(up, changeTraffic, outageCodes, outages, user);
    }

    public synchronized static void setHealth(boolean up, boolean changeTraffic,
        List<Integer> outageCodes, String outages, String user) {

        String health = s_instance.m_health;
        if (up) {
            s_instance.m_health = UP;
        } else {
            s_instance.m_health = DOWN;
        }
        s_instance.m_outageCodes = outageCodes;

        // Avoid redundant
        if (changeTraffic && !health.equals(s_instance.m_health)) {
            // Don't disable traffic when unit testing
            if (!s_instance.m_runInSrc) {
                if (up) {
                    ServeTrafficCfg.enableTraffic();
                } else {
                    ServeTrafficCfg.disableTraffic();
                }
            }
            LOG.INFO(PaasContext.class, "Server health changed [" + user + "]: " +
                s_instance.m_health);
        }

        if (isProduction() && 
            MessagingManager.isAvailable() &&
            !health.equals(s_instance.m_health) &&
            (!up || !"StartupTasks".equals(user))) {
            MessagingManager.getInstance().send(MessagingManager.CATEGORY.status,
                MessagingManager.TYPE.SYSTEM, PaasContext.getHostname(),
                "Reparo service marked " + (up ? "healthy" : "unhealthy, outages: " + outages),
                user);
        }
    }

    public synchronized static boolean isHealthy() {
        return (s_instance != null) && UP.equals(s_instance.m_health);
    }

    public static void setJobsHealth(boolean healthy) {
        if (s_instance == null) {
            s_instance.m_jobsHealthy = healthy;
        }
    }
    public static boolean isJobsHealthy() {
        return (s_instance != null) && s_instance.m_jobsHealthy;
    }

    public static void setIAASHealth(boolean healthy) {
        if (s_instance == null) {
            s_instance.m_iaasHealthy = healthy;
        }
    }
    public static boolean isIAASHealthy() {
        return (s_instance != null) && s_instance.m_iaasHealthy;
    }

    public static void setCLAWHealth(boolean healthy) {
        if (s_instance == null) {
            s_instance.m_clawHealthy = healthy;
        }
    }
    public static boolean isCLAWHealthy() {
        return (s_instance != null) && s_instance.m_clawHealthy;
    }

    public static void setCMSHealth(boolean healthy) {
        if (s_instance == null) {
            s_instance.m_cmsHealthy = healthy;
        }
    }
    public static boolean isCMSHealthy() {
        return (s_instance != null) && s_instance.m_cmsHealthy;
    }

    public static void setFirewallsHealth(boolean healthy) {
        if (s_instance == null) {
            s_instance.m_firewallsHealthy = healthy;
        }
    }
    public static boolean isFirewallsHealthy() {
        return (s_instance != null) && s_instance.m_firewallsHealthy;
    }

    public synchronized static List<Integer> getOutageCodes() {
        if (s_instance == null || s_instance.m_initFailure) {
            List<Integer> outageCodes = new ArrayList<Integer>();
            outageCodes.add(Health.OUTAGE_INITIALIZED);
            return outageCodes;
        }
        if (UP.equals(s_instance.m_health)) {
            return null;
        }

        if (s_instance.m_outageCodes == null) {
            s_instance.m_outageCodes = new ArrayList<Integer>();
        }

        if (s_instance.m_outageCodes.size() == 0) {
            s_instance.m_outageCodes.add(Health.OUTAGE_INITIALIZED);
        }
        return s_instance.m_outageCodes;
    }

    public static Map<String,String> getStatuses() {
        return s_instance.m_status;
    }
    public static String getStatus(final String key, final String deflt) {
        if (s_instance == null)
            return deflt;
        String p = s_instance.m_status.get(key);
        if (p == null)
            return deflt;
        return p;
    }
    public static void notify(final String value) {
        setStatus(NOTIFY, value);
    }
    public static void setStatus(final String key, final String value) {
        if (s_instance == null)
            return;
        s_instance.m_status.put(key, value);
    }
    public static void clearStatus(final String key) {
        if (s_instance == null)
            return;
        s_instance.m_status.remove(key);
    }

    public static String getSource(final String src) {
        if (!StringUtils.isBlank(src) &&
            (PaasContext.getProperty("indexer.sources", "eBay").indexOf(src) >= 0)) {
            return src;
        }
        return PaasContext.getProperty("indexer.master", "eBay");
    }

    /**
     * convert the properties to JSON
     * @return json object
     */
    public static JSONObject propsToJSON() {
        JSONObject json = new JSONObject();
        for (Map.Entry<String, String> e : s_instance.m_props.entrySet()) {
            try {
                json.put(e.getKey(), e.getValue());
            } catch (Exception ex) {
                LOG.WARN(PaasContext.class, ex, "Cannot create json object");
            }
        }
        return json;
    }

    /**
     * convert the status to JSON
     * @return json object
     */
    public static JSONObject statusToJSON() {
        JSONObject json = new JSONObject();
        for (Map.Entry<String, String> e : s_instance.m_status.entrySet()) {
            try {
                json.put(e.getKey(), e.getValue());
            } catch (Exception ex) {
                LOG.WARN(PaasContext.class, ex, "Cannot create json object");
            }
        }
        return json;
    }
    public static String statusToMessage() {
        StringBuilder msg = new StringBuilder();
        for (Map.Entry<String, String> e : s_instance.m_status.entrySet()) {
            try {
                if (msg.length() > 0) {
                    msg.append(", ");
                }
                msg.append(e.getKey()).append(": ").append(e.getValue());
            } catch (Exception ex) {
                LOG.WARN(PaasContext.class, ex, "Cannot create json object");
            }
        }
        return msg.toString();
    }
    public static String statusToHTML() {
        StringBuffer success = new StringBuffer();
        success.append("<b>OK services...</b><br/>");
        StringBuffer failures = new StringBuffer();
        failures.append("<b>Problem services...</b><br/>");
        for (Map.Entry<String, String> e : s_instance.m_status.entrySet()) {
            try {
                if (e.getValue().startsWith("DOWN")) {
                    failures.append(e.getKey()).append(": ").append("<b>").append(e.getValue()).append("</b><br/>");
                } else if (e.getValue().startsWith("OK")) {
                    success.append(e.getKey()).append(": ").append(e.getValue()).append("<br/>");
                }
            } catch (Exception ex) {
                LOG.WARN(PaasContext.class, ex, "Cannot create json object");
            }
        }
        return failures.toString() + "<br/>" + success.toString();
    }

    private String loadBuildId() throws Exception
    {
        FileInputStream is = null;
        try {
            is = new FileInputStream(new File(PaasContext.getHome(),
                "META-INF/MANIFEST.MF"));
            Manifest man = new Manifest(is);
            Attributes attrs = man.getMainAttributes();
            for (Object o : attrs.keySet()) {
                Attributes.Name attrName = (Attributes.Name)o;
                if (attrName.toString().equals("Build-Id")) {                    
                    if(StringUtils.isNotBlank(attrs.getValue(attrName))){
                    	return attrs.getValue(attrName);
                    }else{
                    	return "1";
                    }
                }
            }
        } catch (Exception e) {
            // ignore
        } finally {
            try {
                if (is != null)
                    is.close();
            } catch (Exception ioe) {
                //ignore
            }
        }

        return "1";
    }

    private void validateConfig(final String environment, final String buildid) throws Exception {
        if (StringUtils.isBlank(buildid)) {
            throw new Exception("You are attempting to start this service without a valid build ID!  You will corrupt the deploy and remediation database if not properly configured.  You are doing something VERY wrong that will harm eBay produciton!");
        }

        if (PRODUCTION.equals(environment) && "1".equals(buildid)) {
            throw new Exception("You cannot use a dev build in production!  You will corrupt the deploy and remediation database.  You are doing something VERY wrong that will harm eBay produciton!");
        }
    }
    
    
    /**
     * Try to parse service Id from Home Directory.
     * like: reparo-app:ENVirogjts1iuleh
     * @return Altus Service ID, or null if failed (e.g. in dev)
     */
    public static String getServiceId(){
        return findServiceId(getHome());
    }
    
    /***
     * return the service path parsed from Home Directory
     * like: /ENVirogjts1iuleh/reparo-app__ENVirogjts1iuleh
     * @return service path, or null if failed
     */
    public static String getServicePath(){
        String id = getServiceId();
        
        if (id == null)
            return null;
        
        String[] parts = id.split(":");
        if(parts.length != 2)
            return null;
        
        return "/" + parts[1] + "/" + parts[0] + "__" + parts[1];
        
    }
    /** separated for test **/
    
    public static String findServiceId(String path){
    	String result = null;
        try{
            String[] dirs = path.split("/");
            Pattern pattern = Pattern.compile("[\\w\\-]*__ENV\\w*$"); 
            for(String dir: dirs){
                if(StringUtils.isBlank(dir))
                    continue;
                if(!dir.startsWith(".ENV"))
                    continue;
                String[] items = dir.split("\\.");
                for (String i: items){
                    if (pattern.matcher(i).matches()){
                        result = i.replace("__",":");
                    }
                }
            }
        }catch(Exception e){
            LOG.ERROR(PaasContext.class, e, "failed in parse service id with Home: " + getHome());
        }
        if(result == null) {
        	result = PaasContext.getProperty("ctx.serviceid", null);
        }
        return result;
    }
}
