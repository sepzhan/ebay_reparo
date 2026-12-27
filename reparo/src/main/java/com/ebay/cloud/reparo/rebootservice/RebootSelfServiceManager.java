package com.ebay.cloud.reparo.rebootservice;

import com.ebay.cloud.reparo.api.Servers;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;
import org.apache.commons.lang.StringUtils;

import java.util.*;

public class RebootSelfServiceManager {

	public class CacheSession {

		EntityResult cachedVM = null;
		EntityResult cachedBM = null;

		Map<String, List<Entity>> vmIndex = new HashMap<String, List<Entity>>();
		Map<String,String> tenantDLMap = new HashMap<String, String>();
		Map<String,String> tenantNameMap = new HashMap<String, String>();
		CacheSession(EntityResult cachedBM, EntityResult cachedVM) {
			this.cachedBM = cachedBM;
			this.cachedVM = cachedVM;
		}

		public void close() {
			this.vmIndex.clear();
			this.cachedBM = null;
			this.cachedVM = null;
			this.tenantDLMap.clear();
			this.tenantNameMap.clear();
		}

		public void buildIndex() {
			vmIndex.clear();
			for (Entity en : cachedVM.getResult()) {
				String host = en.get(StateConstants.SERVERHOSTNAME);
				if (StringUtils.isBlank(host)) {
					host = "UNKNOWN";
				}
				List<Entity> vms = vmIndex.get(host);

				if (vms == null) {
					vms = new ArrayList<Entity>();
					vmIndex.put(host, vms);
				}
				vms.add(en);
			}
			
			this.tenantDLMap = RebootSelfServiceManager.getInstance().getTenantDLMap();
			this.tenantNameMap = RebootSelfServiceManager.getInstance().getTenantNameMap();

		}

		public List<Entity> getVMsByHostname(String hostname) {
			return this.vmIndex.get(hostname);
		}

		public Map<String, String> getTenantDLMap() {
			return tenantDLMap;
		}

		public Map<String, String> getTenantNameMap() {
			// TODO Auto-generated method stub
			return tenantNameMap;
		}

	}

	private static RebootSelfServiceManager s_instance = null;
	private static Initializable s_initializable = null;
	private List<String> serverList = new ArrayList<String>();
	private Map<String, String> tenantNameMap = new HashMap<String, String>();
	private Map<String, String> tenantDLMap = new HashMap<String, String>();
	private int batchMax = PaasContext.getIntProperty("rebootservice.batchMax", 5);

	public static RebootSelfServiceManager getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		if (s_instance == null) {
			LOG.FATAL(RebootSelfServiceManager.class, Thread.currentThread().getStackTrace(),
					"Reboot Self Service Util is not initialized!");
		}
		return s_instance;
	}

	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			s_initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
					s_instance = new RebootSelfServiceManager();
				}

				protected void shutdown(final InitializationContext context) {
					s_initializable = null;
				}
			};
			return s_initializable;
		}
		return s_initializable;
	}

	public RebootSelfServiceManager() {

		initData();
		LOG.INFO(this, "RebootSelfServiceManager initialized.");
	}

	private void initData() {
		if (PaasContext.isStaging()) {
            return;
        }
		RebootInfo.load(serverList, tenantNameMap, tenantDLMap);

	}

	public synchronized void updateRebootInfo(List<String> serverList, Map<String, String> mapTenantName,
			Map<String, String> mapTenantDl) {
		LOG.INFO(this, String.format("refresh Rebootable Service Info. %d servers, %d tenants.", serverList.size(),
				mapTenantName.size()));

		this.serverList.clear();
		this.serverList.addAll(serverList);

		this.tenantNameMap.clear();
		this.tenantNameMap.putAll(mapTenantName);
		this.tenantDLMap.clear();
		this.tenantDLMap.putAll(mapTenantDl);

		RebootInfo.save(serverList, tenantNameMap, tenantDLMap);

	}

	public boolean isServerRebootable(String fqdn) {
		return serverList.contains(fqdn);
	}

	public List<String> getServerList() {
		RebootInfo.load(serverList, null, null);
		return new ArrayList<String>(serverList);
	}

	public Map<String, String> getTenantNameMap() {
		RebootInfo.load(null, tenantNameMap, null);
		return tenantNameMap;

	}

	public Map<String, String> getTenantDLMap() {
		RebootInfo.load(null, null, tenantDLMap);
		return tenantDLMap;

	}

	private EntityResult readAllBMs(PaasResponse r) {
		return IndexManager.getInstance().find(r.getSource(), "server*", 999999, true);
	}

	private EntityResult readAllVMs(PaasResponse r) {
		return IndexManager.getInstance().find(r.getSource(), "vm*", 999999, true);
	}

	public EntityResult getRebootableServers(PaasResponse r) {
		return getRebootableServers(r, null);
	}

	static public EntityResult filterHVbyFQDN(EntityResult all, List<String> fqdns){
		EntityResult result = new EntityResult(new ArrayList<Entity>());
		for (Entity en: all.getResult()) {
			String hostname = en.get(StateConstants.HOSTNAME);
			if(fqdns.contains(hostname)){
				result.appendResult(en);
			}
		}
		return result;
	}

	protected void addScheduledInfo(EntityResult all) {
		RebootInfo.addScheduledInfo(all);
	}

	public EntityResult getRebootableServers(PaasResponse r, CacheSession session) {
		List<String> hvFqdns = RebootSelfServiceManager.getInstance().getServerList();

		EntityResult all = session == null ? readAllBMs(r) : session.cachedBM;

		EntityResult result = filterHVbyFQDN(all, hvFqdns).shallowClone();
		addScheduledInfo(result);
		result.setIndexTime(all.getIndexTime());
		Servers.serverExtensions(r.getSource(), result);
		return result;
	}


	/**
	 * Start a cache session. The session cached data reading from index. This
	 * is used to do performance optimization.
	 */
	public CacheSession startCacheSession(PaasResponse r) {

		try {
			EntityResult cachedVM = readAllVMs(r);
			EntityResult cachedBM = readAllBMs(r);
			CacheSession session = new CacheSession(cachedBM, cachedVM);
			session.buildIndex();
			return session;

		} catch (Exception e) {

		}

		return null;
	}

	public void updateVMInfo(CacheSession session, Entity host) {
		LOG.DEBUG(this, "start update VMInfo for " + host);
		String fqdn = host.getName();
		try {
			List<Entity> vms = session.getVMsByHostname(fqdn);
			// check tenant info is ready or not; we may not get the tenant info
			// from index due to update
			boolean needReadCMS = false;
			LOG.DEBUG(this, "get Vms on host: " + host);
			if (vms != null) {
				for (Entity vm : vms) {
					String tenant = vm.get(StateConstants.C3_TENANT);
					if (StringUtils.isBlank(tenant)) {
						needReadCMS = true;
						break;
					}

				}
			}

			if (needReadCMS){
				LOG.INFO(this, "VM records in index is not complete, reading from CMS for " + fqdn);
				EntityResult vmResult = StateServer.getInstance().virtualMachinesOnServer(fqdn, StateServer.SOURCE.CMS);
				if (vmResult != null)
					vms = vmResult.getResult();
			}

			Set<String> tenants = new HashSet<String>();

			if (vms == null) {
				vms = new ArrayList<Entity>();// give an empty one
			}
			for (Entity vm : vms) {
				if (!vm.contains(StateConstants.HOSTNAME)) {
					vm.set(StateConstants.HOSTNAME, vm.get(StateConstants.FQDN));
				}
				String tenant = vm.get(StateConstants.C3_TENANT);
				if (StringUtils.isNotBlank(tenant)) {
					tenant = tenant.trim();
					if (!tenants.contains(tenant))
						tenants.add(tenant);
				}
			}

			host.setChildren("vm", vms);
			host.set("vmcount", String.valueOf(vms.size()));
			host.set("tenantcount", String.valueOf(tenants.size()));
		} catch (Exception e) {
			LOG.ERROR(this, e, "retrieve VM Info error");
			host.setChildren("vm", new ArrayList<Entity>());
			host.set("vmcount", "0");
			host.set("tenantcount", "0");
		}
	}

	public boolean updateRebootPermission(CacheSession session, Entity en, String user, List<String> userDls, boolean isAdmin) {
		List<Entity> vms = en.getChildren("vm");

		if (vms == null || vms.size() == 0) { // if no vm, only admin can
												// reboot; admin owns all the
												// VMs.
			en.set("rebootPermission", String.valueOf(isAdmin));
			en.set("ownVMs", String.valueOf(isAdmin));
			return isAdmin;
		}
		boolean canHVBoot = true;
		boolean ownVMs = false;
		Map<String, String> dlmap = session.getTenantDLMap();
		Map<String, String> namemap = session.getTenantNameMap();
		for (Entity vm : vms) {
			String tenant = vm.get(StateConstants.C3_TENANT);

			if (StringUtils.isBlank(tenant)) {

				canHVBoot = false;
				vm.set("rebootPermission", "false");
				vm.set("tenantName", "Undecided");
				vm.set("ownerDL", "Unknown");
			} else {
				String allowedDl = dlmap.get(tenant);
				boolean ownVM = userDls.contains(allowedDl) || user.equalsIgnoreCase(allowedDl);
				if (allowedDl == null)
					allowedDl = "Undecided";
				vm.set("ownerDL", allowedDl);
				canHVBoot = canHVBoot && ownVM;
				ownVMs = ownVMs || ownVM;
				vm.set("rebootPermission", String.valueOf(ownVM));
			}

			String tenantName = namemap.get(tenant);

			if (tenantName == null)
				tenantName = "Undecided";

			vm.set("tenantName", tenantName);

		}
		canHVBoot = canHVBoot || isAdmin;
		ownVMs = ownVMs || isAdmin;
		en.set("rebootPermission", String.valueOf(canHVBoot));
		en.set("ownVMs", String.valueOf(ownVMs));

		return ownVMs;
	}

	public boolean isUserAllowedForReboot(PaasResponse r, String user, boolean isAdmin, List<String> servers) {

		if (isAdmin)
			return true;

		if (servers == null)
			return false;
		List<String> allowedServers = this.getServerList();

		for (String server : servers) {
			if (!allowedServers.contains(server))
				return false;
		}

		RebootSelfServiceManager.CacheSession session = RebootSelfServiceManager.getInstance().startCacheSession(r);
		if (session == null)
			return false;
		try {
			EntityResult result = this.getRebootableServers(r, session);

			List<String> userDls = AuthManager.getInstance().getGroups(user);

			if (result.getResult().size() > 0) {

				for (Entity en : result.getResult()) {
					if (!servers.contains(en.getName()))
						continue;

					RebootSelfServiceManager.getInstance().updateVMInfo(session, en);
					RebootSelfServiceManager.getInstance().updateRebootPermission(session, en, user, userDls, false);
					if (!"true".equals(en.get("rebootPermission")))
						return false;
				}
				return true;
			}
		} finally {
			session.close();
		}
		return false;

	}

	public int getBatchMax() {
		return batchMax;
	}

}
