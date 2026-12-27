package com.ebay.cloud.reparo.nova;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang3.ObjectUtils;
import org.apache.http.entity.StringEntity;
import org.jclouds.openstack.neutron.v2.NeutronApi;
import org.jclouds.openstack.neutron.v2.domain.Subnet;
import org.jclouds.openstack.neutron.v2.features.SubnetApi;
import org.jclouds.openstack.nova.v2_0.NovaApi;
import org.jclouds.openstack.nova.v2_0.domain.Address;
import org.jclouds.openstack.nova.v2_0.domain.Flavor;
import org.jclouds.openstack.nova.v2_0.domain.Image;
import org.jclouds.openstack.nova.v2_0.domain.RebootType;
import org.jclouds.openstack.nova.v2_0.domain.Server;
import org.jclouds.openstack.nova.v2_0.domain.Server.Status;
import org.jclouds.openstack.nova.v2_0.extensions.ServerAdminApi;
import org.jclouds.openstack.nova.v2_0.features.FlavorApi;
import org.jclouds.openstack.nova.v2_0.features.ImageApi;
import org.jclouds.openstack.nova.v2_0.features.ServerApi;
import org.jclouds.openstack.v2_0.domain.Resource;
import org.jclouds.openstack.v2_0.options.PaginationOptions;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.auth.Authenticate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;
import com.google.common.collect.FluentIterable;
import com.google.common.collect.Multimap;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import net.sf.json.JSONObject;

public class NovaManager {
	private static NovaManager s_instance = null;
	private static Initializable s_initializable = null;
	private static final int RETRIES = PaasContext.getIntProperty("nova.retries", 3);
    private volatile ConcurrentHashMap<String, NovaRegion> m_regions;

	public static NovaManager getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		if (s_instance == null) {
			LOG.FATAL(NovaManager.class, Thread.currentThread().getStackTrace(),
                "NovaManager is not initialized!");
		}
		return s_instance;
	}

	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			s_initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
                    try {
					    s_instance = new NovaManager();
                    } catch (Exception e) {
                        throw new RuntimeException("Failure initializing Nova Manager", e);
                    }
				}

				protected void shutdown(final InitializationContext context) {
					s_initializable = null;
				}
			};
			return s_initializable;
		}
		return s_initializable;
	}
	
	public static void setInstance(NovaManager novaManager){
		s_instance = novaManager;
	}

	public NovaManager() {
        m_regions = new ConcurrentHashMap<String, NovaRegion>();
        for (String region : PaasContext.getListProperty("nova.regions")) {
            NovaRegion novaRegion = new NovaRegion(region);
            m_regions.put(novaRegion.getName(), novaRegion);
        }
		LOG.INFO(this, "Nova Manager initialized.");
	}

    public Set<String> regions() {
        return m_regions.keySet();
    }

    public Set<String> zones(final String region) {
        if (StringUtils.isBlank(region)) {
            LOG.ERROR(this, "Invalid zones request: " + region);
            return null;
        }

        NovaRegion novaRegion = m_regions.get(region.toLowerCase());
        if (novaRegion == null) {
            LOG.ERROR(this, "Nova region not configured for zones: " + region);
            return null;
        }

        return novaRegion.getZones();
    }

    public boolean checkNova(final String name, final String url, final StringBuilder fault) {
        try {
            NovaRegion region = new NovaRegion(name, url);
            Set<String> zones = region.getZones();
            if (zones == null || zones.size() == 0) {
                LOG.ERROR(this, "Nova zones unvailable: " +
                    name + "/" + url);
                fault.append("; ")
                    .append(name)
                    .append(" no zones");
                return false;
            }

            final NovaApi nova = region.getNovaApi();
            if (nova == null) {
                LOG.ERROR(this, "Nova API unvailable: " +
                    name + "/" + url);
                fault.append("; ")
                    .append(name)
                    .append(" API fault");
                return false;
            }

            for (String zone : zones) {
        	    Future<Boolean> future = null;
                final ExecutorService executor = PaasContext.newFixedThreadPool(1, 300000);
        	    try {
                    final ServerApi serverApi = nova.getServerApiForZone(zone);
                    if (serverApi == null) {
                        LOG.ERROR(this, "Nova serverAPI unvailable: " +
                            name + "/" + zone + "/" + url);
                        fault.append("; ")
                            .append(name)
                            .append(" server API fault");
                        return false;
                    }
                    final ImageApi imageApi = nova.getImageApiForZone(zone);
                    if (imageApi == null) {
                        LOG.ERROR(this, "Nova imageApi unvailable: " +
                            name + "/" + zone + "/" + url);
                        fault.append("; ")
                            .append(name)
                            .append(" image API fault");
                        return false;
                    }

        		    future = executor.submit(new Callable<Boolean>() {
        			    public Boolean call() throws Exception {
        	                final StratusOptions options = new StratusOptions();
        	                options.limit(5);
                            FluentIterable<? extends Resource> servers = serverApi.list(options);
                            FluentIterable<? extends Resource> images = imageApi.list(options);
                            int numservers = servers.size();
                            int numimages = images.size();
                            LOG.DEBUG(this, "Nova list/5 servers=" + numservers + " / images=" + numimages);
                            if (numservers <=0) {
                            	fault.append("; ")
                                    .append(name)
                                    .append(" # servers=" + numservers);
                            }
                            if (numimages <=0) {
                            	fault.append("; ")
                                    .append(name)
                                    .append(" # images=" + numimages);
                            }
                            // FIX THIS sambar - should be && but numservers on SLC always 0
                            return new Boolean(numservers > 0 || numimages > 0);
        			    }
        		    });
        		    Boolean ok = future.get(PaasContext.getIntProperty("nova.list.timeout", 90), 
                        TimeUnit.SECONDS);
                    if (!ok) {
                        LOG.ERROR(this, "Nova serverApi or imageApi unvailable: " +
                            name + "/" + zone + "/" + url);
                        fault.append("; ")
                            .append(name)
                            .append(" list servers/images timeout");
                        return false;
                    }
                } catch (Exception e) {
                    LOG.ERROR(this, "Failed retrieving Nova serer/image details [" + 
                        region + "/" + zone + "] " +
                        " Error: " +
                        (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
                } finally {
                    if (future != null && !future.isDone()) {
                        future.cancel(true);
                    }
                    executor.shutdownNow();
                }
            }
            return true;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure checking Nova APIs for [" + 
                name + "]: " + url);
        }
        fault.append("; ")
            .append(name)
            .append(" list servers/images fault");
        return false;
    }

    public EntityResult getTenants(final String region, final String fqdn)
        throws Exception {
        if (StringUtils.isBlank(fqdn) || StringUtils.isBlank(region)) {
            LOG.ERROR(this, "Invalid tenants request: " + region + "/" + fqdn);
            return null;
        }

        NovaRegion novaRegion = m_regions.get(region.toLowerCase());
        LOG.DEBUG(this, "novaRegion: " + novaRegion);
        if (novaRegion == null) {
            LOG.ERROR(this, "Nova region not configured for tenants: " + region + "/" + fqdn);
            return null;
        }

        final NovaApi nova = novaRegion.getNovaApi();
        //Set<String> zones = novaRegion.getZones();
        List<String> zones = PaasContext.getListByComma("nova.region.list");
        LOG.INFO(this, "zones: " + zones.toString());
        if (nova == null || zones == null) {
            LOG.ERROR(this, "Nova service unvailable for tenants: " + region + "/" + fqdn);
            return null;
        }
        
        //Remove unrelated zone
        Iterator<String> itr = zones.iterator();
        while (itr.hasNext()) 
        { 
            String zone = (String)itr.next(); 
            if (zone.indexOf(region) == -1) {
               itr.remove();  
            }
        } 
        
        // Get flavor of zones
		Map<String, Map<String, Flavor>> zoneFlavorsMap = new HashMap<>();
		for (String zone : zones) {
			Map<String, Flavor> flavorsMap = new HashMap<>();
			FlavorApi flavorApi = nova.getFlavorApiForZone(zone);
			FluentIterable<? extends Flavor> flavors = flavorApi.listInDetail().concat();
			for (Flavor fl : flavors) {
				LOG.DEBUG(this, "flavor: " + fl.getName());
				flavorsMap.put(fl.getId(), fl);
			}
			zoneFlavorsMap.put(zone, flavorsMap);
		}

        for (String zone : zones) {
        	LOG.DEBUG(this, "zone: " + zone);
        	final ServerApi serverApi = nova.getServerApiForZone(zone);
        	final StratusOptions options = new StratusOptions();
        	options.addQueryParameter("all_tenants", "1");
        	options.addQueryParameter("host", 
                fqdn.indexOf('.') > 0 ? fqdn.substring(0, fqdn.indexOf('.')) : fqdn);

        	Future<FluentIterable<? extends Server>> future = null;
            final ExecutorService executor = PaasContext.newFixedThreadPool(1, 10000);
        	try {
        		future = executor.submit(new Callable<FluentIterable<? extends Server>>() {
        			public FluentIterable<? extends Server> call() throws Exception {
        				return serverApi.listInDetail((PaginationOptions)options);
        			}
        		});
        		FluentIterable<? extends Server> servers = future.get(PaasContext.getIntProperty("nova.command.timeout", 20), TimeUnit.SECONDS);
        		if (servers == null || servers.size() == 0) {
        			continue;
        		}
        		List<Entity> list = new ArrayList<Entity>();
        		for (Server s: servers) {
        			Entity e = new Entity(Entity.NOVA_SERVICE, "Server", s.getName());
        			e.set(StateConstants.ID, s.getId());
        			e.set(StateConstants.ZONE, zone);
        			e.set(StateConstants.REGION, novaRegion.getName());
        			e.set(StateConstants.STATUS, ObjectUtils.toString(s.getStatus()));
        			e.set("flavor", ObjectUtils.toString(s.getFlavor()));
        			e.set("image", ObjectUtils.toString(s.getImage()));
        			e.set("keyname", s.getKeyName());
        			e.set("tenantid", s.getTenantId());
        			e.set("userid", s.getUserId());
        			e.set("updated", DateUtil.format(s.getUpdated()));
        			e.set("hostid", s.getHostId());
        			
        			int count = 0;
                    Multimap<String, Address> addresses = s.getAddresses();
                    Collection<Address> adds = addresses.values();
                    String ipAddress = "";
                    for (Address add : adds) {
                    	ipAddress += add.getAddr();
                    	if (count < adds.size() - 1) {
                    		ipAddress += ", ";
                    		count++;
                    	}
                    }
					e.set(StateConstants.IPADDRESS, ipAddress);
					e.addChild("metadata", s.getMetadata());

					// ---
					try {
						Flavor f = null;
						if (zoneFlavorsMap.get(zone).containsKey(s.getFlavor().getId())) {
							f = zoneFlavorsMap.get(zone).get(s.getFlavor().getId());
						} else {
							FlavorApi flavorApi = nova.getFlavorApiForZone(zone);
							f = flavorApi.get(s.getFlavor().getId());
						}
						e.set("memory", String.valueOf(f.getRam() / 1024 + " GB"));
						e.set("disk", String.valueOf(f.getDisk()) + " GB");
						e.set("vcpu", String.valueOf(f.getVcpus()));
					} catch (Exception e2) {
						LOG.ERROR(this, e2, "Failed to get the flavor: " + s.getFlavor().getId());
					}
					list.add(e);
        		}
        		return new EntityResult(list);
        	} catch (Exception e) {
        		StringWriter sw = new StringWriter();
        		e.printStackTrace(new PrintWriter(sw));
        		LOG.ERROR(this, "Failed retrieving Nova server [" + 
                    region + "/" + fqdn + "] " +
                    " Error: " +
                    (e.getCause() != null ? e.getCause().getMessage() : e.toString()) +"\n"+sw.toString());
        	} finally {
        		if (future != null && !future.isDone()) {
        			future.cancel(true);
        		}
                executor.shutdownNow();
        	}
        }
        return null;
    }
    
	public EntityResult getHvTenants(final String region, final String az, final String fqdn) throws Exception {
		if (StringUtils.isBlank(fqdn) || StringUtils.isBlank(region) || StringUtils.isBlank(az)) {
			LOG.ERROR(this, "Invalid tenants request: " + az + "/" + fqdn);
			return null;
		}

		NovaRegion novaRegion = m_regions.get(region.toLowerCase());
		LOG.DEBUG(this, "novaRegion: " + novaRegion);
		if (novaRegion == null) {
			LOG.ERROR(this, "Nova region not configured for tenants: " + region + "/" + fqdn);
			return null;
		}

		final NovaApi nova = novaRegion.getNovaApi();
		if (nova == null) {
			LOG.ERROR(this, "Nova service unvailable for tenants: " + region + "/" + fqdn);
			return null;
		}
		
		// Get flavor
		Map<String, Map<String, Flavor>> zoneFlavorsMap = new HashMap<>();
		Map<String, Flavor> flavorsMap = new HashMap<>();
		FlavorApi flavorApi = nova.getFlavorApiForZone(az);
		FluentIterable<? extends Flavor> flavors = flavorApi.listInDetail().concat();
		for (Flavor fl : flavors) {
			LOG.DEBUG(this, "flavor: " + fl.getName());
			flavorsMap.put(fl.getId(), fl);
		}
		zoneFlavorsMap.put(az, flavorsMap);

		final ServerApi serverApi = nova.getServerApiForZone(az);
		final StratusOptions options = new StratusOptions();
		options.addQueryParameter("all_tenants", "1");
		options.addQueryParameter("host", fqdn.indexOf('.') > 0 ? fqdn.substring(0, fqdn.indexOf('.')) : fqdn);

		Future<FluentIterable<? extends Server>> future = null;
		final ExecutorService executor = PaasContext.newFixedThreadPool(1, 10000);
		try {
			future = executor.submit(new Callable<FluentIterable<? extends Server>>() {
				public FluentIterable<? extends Server> call() throws Exception {
					return serverApi.listInDetail((PaginationOptions) options);
				}
			});
			FluentIterable<? extends Server> servers = future
					.get(PaasContext.getIntProperty("nova.command.timeout", 20), TimeUnit.SECONDS);
			if (servers == null || servers.size() == 0) {
				return null;
			}
			List<Entity> list = new ArrayList<Entity>();
			for (Server s : servers) {
				Entity e = new Entity(Entity.NOVA_SERVICE, "Server", s.getName());
				e.set(StateConstants.ID, s.getId());
				e.set(StateConstants.ZONE, az);
				e.set(StateConstants.REGION, novaRegion.getName());
				e.set(StateConstants.STATUS, ObjectUtils.toString(s.getStatus()));
				e.set("flavor", ObjectUtils.toString(s.getFlavor()));
				e.set("image", ObjectUtils.toString(s.getImage()));
				e.set("keyname", s.getKeyName());
				e.set("tenantid", s.getTenantId());
				e.set("userid", s.getUserId());
				e.set("updated", DateUtil.format(s.getUpdated()));
				e.set("hostid", s.getHostId());

				int count = 0;
				Multimap<String, Address> addresses = s.getAddresses();
				Collection<Address> adds = addresses.values();
				String ipAddress = "";
				for (Address add : adds) {
					ipAddress += add.getAddr();
					if (count < adds.size() - 1) {
						ipAddress += ", ";
						count++;
					}
				}
				e.set(StateConstants.IPADDRESS, ipAddress);
				e.addChild("metadata", s.getMetadata());

				try {
					Flavor f = null;
					if (zoneFlavorsMap.get(az).containsKey(s.getFlavor().getId())) {
						f = zoneFlavorsMap.get(az).get(s.getFlavor().getId());
					} else {
						FlavorApi nflavorApi = nova.getFlavorApiForZone(az);
						f = nflavorApi.get(s.getFlavor().getId());
					}
					e.set("memory", String.valueOf(f.getRam() / 1024 + " GB"));
					e.set("disk", String.valueOf(f.getDisk()) + " GB");
					e.set("vcpu", String.valueOf(f.getVcpus()));
				} catch (Exception e2) {
					LOG.ERROR(this, e2, "Failed to get the flavor: " + s.getFlavor().getId());
				}
				list.add(e);
			}
			return new EntityResult(list);
		} catch (Exception e) {
			StringWriter sw = new StringWriter();
			e.printStackTrace(new PrintWriter(sw));
			LOG.ERROR(this, "Failed retrieving Nova server [" + az + "/" + fqdn + "] " + " Error: "
					+ (e.getCause() != null ? e.getCause().getMessage() : e.toString()) + "\n" + sw.toString());
		} finally {
			if (future != null && !future.isDone()) {
				future.cancel(true);
			}
			executor.shutdownNow();
		}
		return null;
	}

    public void rebootServer(final String region, final String zone, final String serverId) {
        if (StringUtils.isBlank(region) || 
            StringUtils.isBlank(zone) || 
            StringUtils.isBlank(serverId)) {
            LOG.ERROR(this, "Invalid reboot request: " + region + "/" + zone + "/" + serverId);
            return;
        }

        NovaRegion novaRegion = m_regions.get(region.toLowerCase());
        if (novaRegion == null) {
            LOG.ERROR(this, "Nova region not configured for reboot: " + 
                region + "/" + zone + "/" + serverId);
            return;
        }

        final NovaApi nova = novaRegion.getNovaApi();
        if (nova == null) {
            LOG.ERROR(this, "Nova service unvailable for reboot: " + 
                region + "/" + zone + "/" + serverId);
            return;
        }

    	final ServerApi serverApi = nova.getServerApiForZone(zone);
    	if (serverApi != null) {
    		serverApi.reboot(serverId, RebootType.HARD);
            LOG.DEBUG(this, "Nova reboot ok: " + 
                region + "/" + zone + "/" + serverId);
    	}
    }
    
    @Deprecated
    public static String getAuthToken(String tenant, String username, 
			String url, String password, String project) throws Exception {
		Authenticate.ensureKeystoneTokenGenerationEnabled();

		final JSONObject passwordCredentials = new JSONObject();
		passwordCredentials.put("username", username);
		passwordCredentials.put("password", password);
		final JSONObject auth = new JSONObject();
		if (StringUtils.isNotBlank(project)) {
		    auth.put("project", project);
		}
//		auth.put("tenant", tenant);
		auth.put("tenantName", tenant);
		auth.put("passwordCredentials", passwordCredentials);
		final JSONObject request = new JSONObject();
		request.put("auth", auth);

		StringEntity stEntity = new StringEntity(request.toString(), "UTF-8");
		stEntity.setContentType("application/json");
		String response = NetworkUtil.perform(url, stEntity,
				NetworkUtil.OpType.POST, null,null,null, 
				null, null, NetworkUtil.KEYSTONE_AUTH_TIMEOUT, true);

		Gson gson = new Gson();
		JsonObject accessJson = gson.fromJson(response,JsonElement.class).getAsJsonObject();
		if (accessJson != null && accessJson.has("access")) {
			JsonObject tokenJson = accessJson.getAsJsonObject("access");
			if (tokenJson != null && tokenJson.has("token")) {
				JsonObject idJson = tokenJson.get("token").getAsJsonObject();
				return idJson == null || !idJson.has("id") ? null : idJson.get("id").getAsString();
			}
		}
		return null;
	}
    
	  public boolean shutdownServer(final String region, final String zone, final String serverId) {
	        if (StringUtils.isBlank(region) || 
	            StringUtils.isBlank(zone) || 
	            StringUtils.isBlank(serverId)) {
	            LOG.ERROR(this, "Invalid shutdown request: " + region + "/" + zone + "/" + serverId);
	            return false;
	        }

	        NovaRegion novaRegion = m_regions.get(region.toLowerCase());
	        if (novaRegion == null) {
	            LOG.ERROR(this, "Nova region not configured for shutdown: " + 
	                region + "/" + zone + "/" + serverId);
	            return false;
	        }

	        final NovaApi nova = novaRegion.getNovaApi();
	        if (nova == null) {
	            LOG.ERROR(this, "Nova service unvailable for shutdown: " + 
	                region + "/" + zone + "/" + serverId);
	            return false;
	        }

	    	final ServerApi serverApi = nova.getServerApiForZone(zone);
	    	if (serverApi != null) {
	    		try {
	    			serverApi.stop(serverId);
	    			//Sleep 30 seconds to check if it is shutdown
					Thread.sleep(30000);
					Server srv = serverApi.get(serverId);
					if (srv != null && Status.SHUTOFF == srv.getStatus()){
						 LOG.DEBUG(this, "Nova shutdown ok: " + 
					                region + "/" + zone + "/" + serverId);
						 return true;
					} else {
						//Probably increase timeout.
						LOG.DEBUG(this, "Server not found or did not shutdown yet. " + 
				                region + "/" + zone + "/" + serverId);
						return false;
					}
				} catch (Exception e) {
					LOG.ERROR(this, "Failed shuttingdown server: "+serverId+" "+e.getMessage());
				}
	    	}
	    	return false;
	    }
	    
	    public boolean deleteServer(final String region, final String zone, final String serverId) {
	        if (StringUtils.isBlank(region) || 
	            StringUtils.isBlank(zone) || 
	            StringUtils.isBlank(serverId)) {
	            LOG.ERROR(this, "Invalid delete request: " + region + "/" + zone + "/" + serverId);
	            return false;
	        }

	        NovaRegion novaRegion = m_regions.get(region.toLowerCase());
	        if (novaRegion == null) {
	            LOG.ERROR(this, "Nova region not configured for delete: " + 
	                region + "/" + zone + "/" + serverId);
	            return false;
	        }

	        final NovaApi nova = novaRegion.getNovaApi();
	        if (nova == null) {
	            LOG.ERROR(this, "Nova service unvailable for delete: " + 
	                region + "/" + zone + "/" + serverId);
	            return false;
	        } 

	    	final ServerApi serverApi = nova.getServerApiForZone(zone);
	    	if (serverApi != null) {
	    		serverApi.delete(serverId);
	    		try {
					Thread.sleep(120000);
					Server srv = serverApi.get(serverId);
					if (srv == null || (Status.DELETED == srv.getStatus()) ) {
						 LOG.DEBUG(this, "Nova delete ok: " + 
					                region + "/" + zone + "/" + serverId);
						return true;
					}
				} catch (Exception e) {
					
				}
	    	}
	    	return false;
	    }
	    
	    
	    public boolean createIronicNode(PaasResponse r, final String region, final String serverId,
	            final String manufacturer, final String serial, final String rr, final String lomip,
	            final String lomfqdn, final String memory, final String cpus, final String loc, final String model) {
	        try {
	            if (StringUtils.isBlank(region)) {
	                LOG.ERROR(this, "Invalid delete request: " + region + "/" + serverId);
	                return false;
	            }
	            String ipakernelid = null;
	            String ipainitrd = null;
	            NovaRegion novaRegion = m_regions.get(region.toLowerCase());
	            if (novaRegion == null) {
	                LOG.ERROR(this, "Nova region not configured for ironic registration: " + 
	                    region + "/" + "/" + serverId);
	                return false;
	            }

	            final NovaApi nova = novaRegion.getNovaApi();
	            if (nova == null) {
	                LOG.ERROR(this, "Nova service unvailable for ironic registration: " + 
	                    region + "/" + "/" + serverId);
	                return false;
	            } 

	            final ImageApi imageApi = nova.getImageApiForZone(region);
	            if (imageApi != null) {
	                try {
	                    FluentIterable<? extends Image> images = imageApi.listInDetail().concat();
	                    for (Image image : images) {
	                        if ("ipa.kernel".equalsIgnoreCase(image.getName())) {
	                            ipakernelid = image.getId();
	                        } else if ("ipa.initrd".equalsIgnoreCase(image.getName())) {
	                            ipainitrd = image.getId();
	                        }
	                    }
	                } catch (Exception e) {
	                    r.getStatus().setStatusCode(PaasStatus.ERROR);
	                    r.getStatus().setMessage("Exception occured while retrieving the image list " +
	                            e.getMessage());
	                    LOG.ERROR(this, e, "Exception occured while retrieving the image list");
	                }
	            }
	            
	            if (StringUtils.isBlank(ipakernelid)) {
	                r.getStatus().setStatusCode(PaasStatus.ERROR);
                    r.getStatus().setMessage("Failure retrieving image id for ipa.kernel in " +
                            region);
                    return false;
	            }
	            if (StringUtils.isBlank(ipainitrd)) {
                    r.getStatus().setStatusCode(PaasStatus.ERROR);
                    r.getStatus().setMessage("Failure retrieving image id for ipainitrd in " +
                            region);
                    return false;
                }
	            
	            
	            String token = AuthManager.getInstance().getAuthToken();
	            if (StringUtils.isBlank(token)) {
	                r.getStatus().setStatusCode(PaasStatus.ERROR);
                    r.getStatus().setMessage("Failed Generating Keystone Authentication " +
                            region);
	                return false;
	            }
	            
	            final JSONObject node = new JSONObject();
	            node.put("driver", PaasContext.getProperty("ironic.driver"));
	            final JSONObject driverinfo = new JSONObject();
	            driverinfo.put("ipmi_address", lomip);
	            driverinfo.put("ipmi_username", PaasContext.getProperty("ipmi.username"));
	            driverinfo.put("ipmi_password", PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), lomip));
	            driverinfo.put("deploy_kernel", ipakernelid);
	            driverinfo.put("deploy_ramdisk", ipainitrd);
	            
	            final JSONObject properties = new JSONObject();
	            properties.put("memory_mb", memory);
	            properties.put("local_gb", "1024");
	            properties.put("cpus", cpus);
	            properties.put("serial", serial);
	            properties.put("manufacturer", manufacturer);
	            properties.put("location", loc);
	            properties.put("model", model);
	            properties.put("owner", rr);
	            
	            //Tara: Passing possible hypervisor fqdn
	            if(!StringUtils.isBlank(lomfqdn)){
	            	int prefixLength =  lomfqdn.indexOf("-sp.stratus.");
	            	node.put("name", lomfqdn.substring(0, prefixLength));
	            }
	            
	            node.put("driver_info", driverinfo);
	            node.put("properties", properties);
	            
	            String ironicurl = PaasContext.getProperty("nova.ironic.regions.slc07");
	            JSONObject response = getJSON(ironicurl+"nodes", token, node, OpType.POST);
	            if (response == null) {
	                r.getStatus().setStatusCode(PaasStatus.ERROR);
	                r.getStatus().setMessage("No response while creating the ironic node ");
	                LOG.ERROR(this, "No response while creating the ironic node ");
	            }
	            if (response.containsKey(StateConstants.UUID)) {
	                r.setId(response.getString(StateConstants.UUID));
	                return true;
	            } 
	        } catch (Exception e) {
	            r.getStatus().setStatusCode(PaasStatus.ERROR);
	            r.getStatus().setMessage("Exception occured while creating the ironic node " +
	                    e.getMessage());
	            LOG.ERROR(this, e, "Exception occured while creating the ironic node");
	        }
            return false;
        }
	    
	    
	    public String getNeutronNetwork(PaasResponse r, final String region, final String serverId, final String subnetid) {
	        if (StringUtils.isBlank(region)) {
	            r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("Region cannot be empty");
                LOG.ERROR(this, "Region cannot be empty for " + serverId);
                return null;
            }
	        if (StringUtils.isBlank(subnetid)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("Subnetid cannot be empty");
                LOG.ERROR(this, "Subnetid cannot be empty for " + serverId);
                return null;
            }

            NovaRegion novaRegion = m_regions.get(region.toLowerCase());
            if (novaRegion == null) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("Nova region not configured for ironic registration: " + 
                        region + "/" + "/" + serverId);
                LOG.ERROR(this, "Nova region not configured for ironic registration: " + 
                        region + "/" + "/" + serverId);
                return null;
            }

            final NeutronApi neutron = novaRegion.getNeutronApi();
            if (neutron == null) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("Nova service unvailable for ironic registration: " + 
                        region + "/" + "/" + serverId);
                LOG.ERROR(this, "Nova service unvailable for ironic registration: " + 
                        region + "/" + "/" + serverId);
                return null;
            } 
            final SubnetApi subnetsapi = neutron.getSubnetApi(region);
            if (subnetsapi != null) {
                try {
                    FluentIterable<? extends Subnet> subnets = subnetsapi.list().concat();
                    for (Subnet subnet : subnets) {
                        if (subnet.getCidr().equals(subnetid)) {
                            return subnet.getNetworkId();
                        }
                    }
                } catch (Exception e) {
                    r.getStatus().setStatusCode(PaasStatus.ERROR);
                    r.getStatus().setMessage("Exception occured while retrieving network id " +
                            e.getMessage());
                    LOG.ERROR(this, e, "Exception occured while creating the ironic node");
                }
            }
            return null;
	    }
	    
	    
	    public boolean createIronicPort(PaasResponse r, final String nodeuuid, 
	            final String networkid, final String ifIndexmac) {
	        try {
	            String token = AuthManager.getInstance().getAuthToken();
	            if (StringUtils.isBlank(token)) {
                    r.getStatus().setStatusCode(PaasStatus.ERROR);
                    r.getStatus().setMessage("Failed Generating Keystone Authentication ");
                    return false;
                }
	            final JSONObject port = new JSONObject();
	            port.put("node_uuid", nodeuuid);
	            port.put("address", ifIndexmac);
	            
	            final JSONObject extra = new JSONObject();
	            extra.put("index", 1);
	            extra.put("net_id", networkid);
	            
	            port.put("extra", extra);
	            
	            String ironicurl = PaasContext.getProperty("nova.ironic.regions.slc07");
	            JSONObject response = getJSON(ironicurl+"ports", token, port, OpType.POST);
	            if (response == null) {
	                return false;
	            }
	        } catch (Exception ex) {
	            r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("Exception occured while creating the ironic port " +
                        ex.getMessage());
                LOG.ERROR(this, ex, "Exception occured while creating the ironic port");
	        }
	        return true;
	    }
	    
	    
	    public JSONObject getJSON(String url, String authToken, JSONObject request, 
	            OpType optype) throws Exception {
	        
	            StringEntity httpEntity = null;
	            if (request != null){          
	                httpEntity = new StringEntity(request.toString(), "UTF-8");        
	                httpEntity.setContentType("application/json");
	            }
	            	                
                try {
                    NetworkResponse resp = NetworkUtil.performPaas(url, httpEntity,
                            OpType.POST, null, null, null, authToken, null,
                            NetworkUtil.NOVA_TIMEOUT, null);
                    if (resp == null) {
                        return null;
                    }
                    String respBody = resp.getBody();
                    if (!StringUtils.isBlank(respBody)) {
                        LOG.DEBUG(NovaManager.class, "Resp:" + respBody);
                        return JSONObject.fromObject(respBody);
                    }
                } catch (Exception se) {
                    throw se;
                }
                return null;
	     }
	    public Server getServer(String region, String az, String uuid) throws Exception{
	    	final ServerApi serverApi=getServerApi(region,az);
	    	return serverApi.get(uuid);
	    }
	    
	    public void stopServerNoWait(String region, String az, String uuid) throws Exception{
	    	final ServerApi serverApi=getServerApi(region,az);
	        serverApi.stop(uuid);
		}   
	    
	    public void resizeServerNoWait(String region, String az, String uuid,String flavorId) throws Exception{
	    	final ServerApi serverApi=getServerApi(region,az);
	    	 serverApi.resize(uuid,flavorId);	
		}  
	    
	    public void migrateServerNoWait(String region, String az, String uuid) throws Exception{
	    	final ServerAdminApi serverApi=getServerAdminApi(region,az);
	    	serverApi.migrate(uuid);
		}   
	    
		public void startServerNoWait(String region, String az, String uuid) throws Exception{
			final ServerApi serverApi=getServerApi(region,az);
	    	 serverApi.start(uuid);
		}
	    
	    public void confirmResizeServerNoWait(String region, String az, String uuid) throws Exception{
	    	final ServerApi serverApi=getServerApi(region,az);
	    	serverApi.confirmResize(uuid);
		}   

	    private ServerApi getServerApi(String region, String az) throws Exception{
	    	if (StringUtils.isBlank(region) || StringUtils.isBlank(az) ) {
	    		throw new Exception("Region and AZ can not be null.");
	    	}

	    	NovaRegion novaRegion = m_regions.get(region.toLowerCase());
	    	if (novaRegion == null) {
	    		throw new Exception("Nova region is not configured: " + region);
	    	}

	    	final NovaApi nova = novaRegion.getNovaApi();
	    	if (nova == null) {
	    		throw new Exception("Nova api is unvailable for region: " + region);
	    	} 

	    	final ServerApi serverApi = nova.getServerApiForZone(az);
	    	if (serverApi == null) {
	    		throw new Exception("Nova server api is unvailable for az: " + az);
	    	} 
	    	else
	    		return serverApi;
	    }
	    
	    /**
	     * get flavor Api for a specific az
	     * @param region
	     * @param az
	     * @return
	     * @throws Exception
	     */
	    
	    public FlavorApi getFlavorApi(String region,String az) throws Exception{
	    	if (StringUtils.isBlank(region) || StringUtils.isBlank(az) ) {
	    		throw new Exception("Region and AZ can not be null.");
	    	}
	    	NovaRegion novaRegion = m_regions.get(region);
	    	if(null == novaRegion){
	    		throw new Exception("Nova region is not configured: "+region);
	    	}
	    	FlavorApi flavorApi = novaRegion.getNovaApi().getFlavorApi(az);
	    	if(null == flavorApi){
	    		throw new Exception("Flavor api is not available for az "+az);
	    	}
	    	return flavorApi;
	    	
	    }
	    
	    public ImageApi getImageApi(String region, String az) throws Exception{
	    	if (StringUtils.isBlank(region) || StringUtils.isBlank(az) ) {
	    		throw new Exception("Region and AZ can not be null.");
	    	}

	    	NovaRegion novaRegion = m_regions.get(region.toLowerCase());
	    	if (novaRegion == null) {
	    		throw new Exception("Nova region is not configured: " + region);
	    	}

	    	final NovaApi nova = novaRegion.getNovaApi();
	    	if (nova == null) {
	    		throw new Exception("Nova Image api is unvailable for region: " + region);
	    	} 

	    	final ImageApi serverApi = nova.getImageApiForZone(az);
	    	if (serverApi == null) {
	    		throw new Exception("Nova Image api is unvailable for az: " + az);
	    	} 
	    	else
	    		return serverApi;
	    }
	    
	    public Image getImage(String region, String az, String uuid) throws Exception{
	    	final ImageApi serverApi=getImageApi(region,az);
	    	return serverApi.get(uuid);
	    }
	    
	    private ServerAdminApi getServerAdminApi(String region, String az) throws Exception{
	    	if (StringUtils.isBlank(region) || StringUtils.isBlank(az) ) {
	    		throw new Exception("Region and AZ can not be null.");
	    	}

	    	NovaRegion novaRegion = m_regions.get(region.toLowerCase());
	    	if (novaRegion == null) {
	    		throw new Exception("Nova region is not configured: " + region);
	    	}

	    	final NovaApi nova = novaRegion.getNovaApi();
	    	if (nova == null) {
	    		throw new Exception("Nova api is unvailable for region: " + region);
	    	} 

	    	final ServerAdminApi serverApi =nova.getServerAdminExtensionForZone(az).get();
	    	if (serverApi == null) {
	    		throw new Exception("Nova server admin api is unvailable for az: " + az);
	    	} 
	    	else
	    		return serverApi;
	    }	
}
