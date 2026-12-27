package com.ebay.cloud.reparo.domainconfig;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.FaultReport.REMEDIATION;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants.DOMAIN;
import com.ebay.cloud.reparo.domainconfig.DomainConfigOption.DomainConfigOptionType;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

/**
 * Manages the domain configs.
 * 
 * @author mialiu
 *
 */
public abstract class DomainConfigManager {
	public static final String DOMAIN_USERS_CONFIG_FILE = "config/domain_users.json";
	public static final String DOMAIN_CONFIG_OPTIONS_CONFIG_FILE = "config/domain_config_options.json";
	
	private Map<String, Domain> domains = null;
	private Map<String, DomainConfig> configs = null;
	private Map<String, DomainConfigOption> options = null;
	
	protected DomainConfigManager() {
		this.loadDomains();
		this.loadDomainConfigs();
		this.loadDomainConfigOptions();
	}
	
	private void loadDomains() {
		this.domains = new HashMap<String, Domain>();
		
		InputStream is = this.getClass().getClassLoader().getResourceAsStream(DOMAIN_USERS_CONFIG_FILE);
		try {
			String content = IOUtils.toString(is);
			JSONArray array = JSONArray.fromObject(content);
			for(int domainIdx = 0; domainIdx < array.size(); domainIdx++) {
				JSONObject obj = array.getJSONObject(domainIdx);
				if(obj.has("groups") && obj.has("domain")) {
					String domainName = obj.getString("domain");
					JSONArray groupsArray = obj.getJSONArray("groups");
					List<String> groups = new ArrayList<String>();
					for(int groupIdx = 0; groupIdx < groupsArray.size(); groupIdx++) {
						String group = groupsArray.getString(groupIdx);
						groups.add(group);
					}
					
					String parent = null;
					if(obj.has("extends")) {
						parent = obj.getString("extends");
					}
					
					DomainFilter filter = null;
					if(obj.has("filter")) {
						String filterClassName = obj.getString("filter");
						try {
							Class<?> filterClass = Class.forName(filterClassName);
							filter = (DomainFilter) filterClass.newInstance();
						}
						catch(Exception e) {
							LOG.ERROR(this, e, "Failed to load domain filter");
						}
					}
					
					boolean isDefault = DOMAIN.DEFAULT.getName().equals(domainName);
					Domain domain = new Domain(domainName, groups, parent, filter, isDefault);
					this.domains.put(domainName, domain);
					LOG.DEBUG(this, "Loaded domain " + domain);
				}
			}
		}
		catch(Exception e) {
			LOG.ERROR(this, e, "Failed to load domain users");
		}
		finally {
			if(is != null) {
				try {
					is.close();
				} catch (IOException e) {
				}
			}
		}
	}
	
	private void loadDomainConfigs() {
		this.configs = new HashMap<String, DomainConfig>();
	}
	
	private void loadDomainConfigOptions() {
		this.options = new HashMap<String, DomainConfigOption>();
		
		InputStream is = this.getClass().getClassLoader().getResourceAsStream(DOMAIN_CONFIG_OPTIONS_CONFIG_FILE);
		try {
			String content = IOUtils.toString(is);
			JSONArray array = JSONArray.fromObject(content);
			for(int optionIdx = 0; optionIdx < array.size(); optionIdx++) {
				JSONObject obj = array.getJSONObject(optionIdx);
				DomainConfigOption option = new DomainConfigOption();
				if(obj.has("name")) {
					option.setName(obj.getString("name"));
				}
				else {
					continue;
				}
				if(obj.has("description")) {
					option.setDescription(obj.getString("description"));
				}
				if(obj.has("type")) {
					DomainConfigOptionType type = DomainConfigOptionType.String;
					try {
						type = DomainConfigOptionType.valueOf(obj.getString("type"));
					}
					catch(Exception e) {
					}
					option.setType(type);
				}
				if(obj.has("default")) {
					option.setDefaultValue(obj.getString("default"));
				}
				if(obj.has("values")) {
					JSONArray valueArray = obj.getJSONArray("values");
					String [] values = new String [valueArray.size()];
					for(int valueIdx = 0; valueIdx < valueArray.size(); valueIdx++) {
						values[valueIdx] = valueArray.getString(valueIdx);
					}
					option.setValues(values);
				}
				
				LOG.INFO(this, "Loaded domain config option " + option);
				this.options.put(option.getName(), option);
			}
		}
		catch(Exception e) {
			LOG.ERROR(this, e, "Failed to load domain config options");
		}
		finally {
			if(is != null) {
				try {
					is.close();
				} catch (IOException e) {
				}
			}
		}
	}
	
	public static DomainConfigManager getInstance() {
		return DBDomainConfigManager.getInstance();
	}
	
	public DomainConfig getDefaultDomainConfig() {
		return this.getDomainConfig(DOMAIN.DEFAULT.getName());
	}
	
	public Domain getDefaultDomain() {
		return this.getDomain(DOMAIN.DEFAULT.getName());
	}
	
	/**
	 * Load the domain config by the domain name
	 * 
	 * @param domainName
	 * @return null if the domain config could not be loaded
	 */
	protected abstract DomainConfig createDomainConfig(String domainName);
	
	public Domain getDomain(String domainName) {
		if(StringUtils.isBlank(domainName)) {
			return null;
		}
		
		return this.domains.get(domainName);
	}
	
	public DomainConfig getDomainConfig(String domainName) {
		if(StringUtils.isBlank(domainName)) {
			return null;
		}
		
		if(!this.hasDomain(domainName)) {
			return null;
		}
		
		DomainConfig config = this.configs.get(domainName);
		if(config == null) {
			LOG.INFO(this, "Created domain config for [" + domainName + "]");
			config = this.createDomainConfig(domainName);
			this.configs.put(domainName, config);
		}
		
		return config;
	}
	
	/**
	 * Convenient method to find configuration for an object: 
	 * 1. mapping the domain for the object
	 * 2. get the configuration value
	 * @param objectId
	 * @param key
	 * @return
	 */
	public Object findDomainConfigValue(String objectId, String key) {
			Domain domain = this.findDomain(objectId);
    		DomainConfig config = domain.getDomainConfig();
    		return config.getValue(key);
	}
	
	
	public List<DomainConfig> getDomainConfigs(String user) {
		List<DomainConfig> configs = new ArrayList<DomainConfig>();
		if(StringUtils.isBlank(user)) {
			return configs;
		}
		
		List<Domain> domains = this.getDomains(user);
		LOG.DEBUG(this, "Found domains: " + domains.size());
		for(Domain domain : domains) {
			DomainConfig config = this.getDomainConfig(domain.getName());
			if(config != null) {
				configs.add(config);
			}
		}
		
		return configs;
	}
	
	public List<Domain> getDomains(String user) {
		List<Domain> domains = new ArrayList<Domain>();
		
		for(Domain domain : this.getDomains()) {
			if(domain.contains(user)) {
				domains.add(domain);
			}
		}
		
		return domains;
	}
	
	public Collection<Domain> getDomains() {
		return this.domains.values();
	}
	
	public boolean hasDomain(String domainName) {
		if(StringUtils.isBlank(domainName)) {
			return false;
		}
		
		for(Domain domain : this.getDomains()) {
			if(domainName.equals(domain.getName())) {
				return true;
			}
		}
		
		return false;
	}
	
	public Collection<DomainConfigOption> getDomainConfigOptions() {
		return this.options.values();
	}
	
	public DomainConfigOption getDomainConfigOption(String optionName) {
		if(StringUtils.isBlank(optionName)) {
			return null;
		}
		
		return this.options.get(optionName);
	}
	
	public Domain findDomain(String assetId) {
		if(StringUtils.isBlank(assetId)) {
			return this.getDefaultDomain();
		}
		
		Domain domain = null;
		for(Domain d : this.domains.values()) {
			if(!d.isDefault() && d.accept(assetId)) {
				domain = d;
				break;
			}
		}
		
		if(domain == null) {
			domain = this.getDefaultDomain();
		}
		
		return domain;
	}
	

    public Domain findDomainbyRR(String reservedResourceId) {
        if (StringUtils.isBlank(reservedResourceId)) {
            return this.getDefaultDomain();
        }

        Domain domain = null;
        for (Domain d : this.domains.values()) {
            if (!d.isDefault() && d.acceptRR(reservedResourceId)) {
                domain = d;
                break;
            }
        }

        if (domain == null) {
            domain = this.getDefaultDomain();
        }

        return domain;
    }
	   
	
	public boolean isDomain(DOMAIN domainType, String assetId) {
		Domain domain = this.getDomain(domainType.getName());		
		return domain.accept(assetId);
	}
	
	public DOMAIN identifyDomains(final String assetId, DOMAIN[] domains) {
		ExecutorService executor = PaasContext.newFixedThreadPool(domains.length, 300000);
		List<Future<DOMAIN>> tasks = new ArrayList<>();
		for (final DOMAIN domain : domains) {
			tasks.add(executor.submit(new Callable<DOMAIN>() {
				@Override
				public DOMAIN call() throws Exception {
					if (DomainConfigManager.getInstance().isDomain(domain, assetId)) {
						return domain;
					}
					return null;
				}
			}));
		}
		for (Future<DOMAIN> task : tasks) {
			try {
				DOMAIN domain = task.get();
				if (domain != null) {
					return domain;
				}
			} catch (Exception e) {
				LOG.ERROR(this, e, "Failed to get result from the task.");
			}
		}
		reclaimResource(executor);
		return null;
	}
	
	private void reclaimResource(ExecutorService executor) {
		try {
			executor.shutdown();
			executor.awaitTermination(300, TimeUnit.SECONDS);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Force to shutdown the executor.");
			executor.shutdownNow();
		}
	}

}
