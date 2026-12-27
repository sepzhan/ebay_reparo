package com.ebay.cloud.reparo.stateserver;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URLDecoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;
import org.apache.commons.lang.exception.ExceptionUtils;
import org.apache.commons.net.util.SubnetUtils;
import org.codehaus.jackson.JsonNode;

import com.ebay.cloud.cms.typsafe.entity.GenericCMSEntity;
import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.cms.typsafe.restful.Constants;
import com.ebay.cloud.cms.typsafe.service.CMSClientConfig;
import com.ebay.cloud.cms.typsafe.service.CMSClientContext;
import com.ebay.cloud.cms.typsafe.service.CMSClientService;
import com.ebay.cloud.cms.typsafe.service.CMSClientConfig.CMSConsistentPolicy;
import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.data.DataException;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.cms.CMSClient;
import com.ebay.cloud.reparo.cms.CMSManager;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.config.Health;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.heatmap.base.MetricConstants;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.SPCCommonService;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.hwvalidation.HWValidationInitialTask.HWValidationType;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao;
import com.ebay.cloud.reparo.nova.PhantomManager;
import com.ebay.cloud.reparo.odb.ODB;
import com.ebay.cloud.reparo.stateserver.StateUpdate.Counters;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.EntityUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import static com.ebay.cloud.reparo.util.RackAZMapUtil.getOrLoadRackAZMap;


/*
 * Query for all "state" be it StateHub, ODB or CMS as the source.
 */
public class StateServer {

    private static StateServer s_instance = null;
    private static Initializable s_initializable = null;

    public static final boolean CMS_ENABLE = PaasContext.getBooleanProperty("cms.enable", true);

    private CMSManager m_cmsManager;
    private StateServerApp m_stateServerApp;
    private ODB m_odb;

    // Override the source of the StateServer query.
    public enum SOURCE {
        DEFAULT, ODB, CMS, NETDB
    };

    private static final class Timers
    {
        public static final RollingTimer
            RT_RACKS = RollingTimer.getTimer("StateServer.Racks",
                "Racks owned by stratusrack"),
            RT_RACK = RollingTimer.getTimer("StateServer.Rack",
                "Get a rack"),
            RT_ASSETS = RollingTimer.getTimer("StateServer.Assets",
                "Get assets in a rack "),
            RT_ASSET = RollingTimer.getTimer("StateServer.Asset",
                "Get an asset"),
            RT_INTERFACES = RollingTimer.getTimer("StateServer.Interfaces",
                "Interfaces on an asset or server lookup"),
            RT_CACHES = RollingTimer.getTimer("StateServer.Caches",
                "Caches lookup"),
            RT_SEARCH = RollingTimer.getTimer("StateServer.Search",
                "ODB Object search"),
            RT_NODESERVER = RollingTimer.getTimer("StateServer.NodeServer",
                "Get a NodeServer"),
            RT_RESERVEDRESOURCES = RollingTimer.getTimer("StateServer.ReservedResources",
                "Reserved Resources in CMS"),
            RT_SKUS = RollingTimer.getTimer("StateServer.SKUs",
                "SKUs in CMS"),
            RT_SKU = RollingTimer.getTimer("StateServer.SKU",
                "SKU lookup"),
            RT_VMS = RollingTimer.getTimer("StateServer.VMs",
                "Get VMs on an Asset or node server"),
            RT_RESOURCEGROUP = RollingTimer.getTimer("StateServer.ResourceGroup",
                "Retrieve a ResourceGroup");
    }

    public static StateServer getInstance() {
        if (s_instance == null) {
			getInitializable();
        }
        if (s_instance == null) {
            LOG.FATAL(StateServer.class, Thread.currentThread().getStackTrace(),
                "StateServer is not initialized!");
        }
        return s_instance;
    }

    // Used with unit tests only!
    public static void setInstance(StateServer stateServer) {
        s_instance = stateServer;
    }

    public static synchronized Initializable getInitializable() {
        if (s_initializable == null) {
            s_initializable = new BaseInitializable() {
                protected void initialize(final InitializationContext context) {
                    s_instance = new StateServer();
                }
                protected void shutdown(final InitializationContext context) {
                    s_initializable = null;
                }
            };
            return s_initializable;
        }
        return s_initializable;
    }

    public StateServer() {
		m_cmsManager = new CMSManager();
        m_odb = new ODB();
        m_stateServerApp = new StateServerApp(this);
        LOG.INFO(this, "Initialized successfully.");
    }

    public boolean isHealthy(PaasResponse r) {
        if (!PaasContext.isCMSHealthy()) {
            r.getStatus().setStatusCode(PaasStatus.ERROR);
            r.getStatus().setMessage(PaasContext.getProperty("ctx.outage." + Health.OUTAGE_CMS));
            return false;
        }
        return true;
    }

    public StateServerApp getStateServerApp() {
        return m_stateServerApp;
    }

    public CMSManager getCMSManager() {
        return m_cmsManager;
    }

    public boolean useCMS(SOURCE useSource) {
        return ((useSource == SOURCE.CMS) ||
            ((useSource == SOURCE.DEFAULT) &&  CMS_ENABLE));
    }
    
    public String getCMPAASLink(String serviceId, String env) {
        try {
            String id = URLDecoder.decode(serviceId, "UTF-8");
            return PaasContext.getProperty("cmpaas.uri") +
                    "/dashboard/appservice.jsp?appserviceid=/"+env+"/" + id;
            
        } catch (Exception uee) {
            //ignore
        }
        return null;
    }

    //Retrieve the Rack name given an asset
    public String rackOnAsset(String assetid) {
        try {

        StringBuilder queryStr = new StringBuilder();
        queryStr.append("Asset[@resourceId=\"");
        queryStr.append(assetid);
        queryStr.append("\"].assets!Rack{*}");
        List<Entity> racks = m_cmsManager.getClient().search(queryStr.toString(),
            "resourceId");
        if(racks.size() == 1){
        	return racks.get(0).getName();
        } 
        
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying CMS for assetid: " + assetid);
           
        }
        return null;
    }
    
    public String firstRackOnAsset(String assetid) {
        try {

        StringBuilder queryStr = new StringBuilder();
        queryStr.append("Asset[@resourceId=\"");
        queryStr.append(assetid);
        queryStr.append("\"].assets!Rack{*}");
        List<Entity> racks = m_cmsManager.getClient().search(queryStr.toString(),
            "resourceId");
        if(racks.size() > 0){
        	return racks.get(0).getName();
        } 
        
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying CMS for assetid: " + assetid);
           
        }
        return null;
    }
    
    
    //retrieve all assets which node server still exists but assetStatus is DISPOSED
    public EntityResult getAllSwappedOutAssets(SOURCE useSource) {
    	EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_VMS.copy();
		try {
			rt.start();
			List<Entity> assetServerList = null;
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("Asset[@assetStatus in (\"DISPOSED\")]{@resourceId}");
				queryStr.append(".asset!AssetServer[exists @resourceId]");
				r.setMetadata("CMS-Query", queryStr.toString());
	
				assetServerList = m_cmsManager.getClient().searchAll(queryStr.toString());
			}
			if (assetServerList != null && assetServerList.size() > 0) {
				r.setResult(assetServerList);
				return r;
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying: getAllSwappedOutAssets");
		} finally {
			rt.stop();
		}
		return null;
    }
    
    //Retrieve the Account Information from the Reserved Resource of an asset
    public void accountOnReservedResource(Entity entity, SOURCE useSource) {
        if (useCMS(useSource)) {
            LOG.ERROR(this, "accountOnReservedResource called for CMS, already available.");
            return;
        }
    }

    // Retrieve the Account Information from the Environment of an application service/vm
    public void accountInfo(Entity entity, SOURCE useSource) {
        if (useCMS(useSource)) {
            LOG.ERROR(this, "accountInfo called for CMS, already available.");
            return;
        }
    }
    

    public boolean isEnvironmentExistOnAccount(String accountName, 
        String enviLbl, SOURCE useSource) throws Exception {
        if (StringUtils.isBlank(enviLbl)) {
            return false;
        }
        List<Entity> environments = null;
        try {

            StringBuilder queryStr = new StringBuilder();
            queryStr.append("Account[@resourceId=\"");
            queryStr.append(accountName);
            queryStr.append("\"].account!Environment[@label=\"");
            queryStr.append(enviLbl);
            queryStr.append("\"]{@resourceId, @label}");
            environments = m_cmsManager.getClient().search(queryStr.toString(),
                "resourceId");

            /**if exact label match cannot be found, then try loose search **/
            if (environments == null) {
            	queryStr = new StringBuilder();
                queryStr.append("Account[@resourceId=\"");
                queryStr.append(accountName);
                queryStr.append("\"].account!Environment{@resourceId, @label}");
                environments = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId"); 
            }
            if (environments == null) {
                return false;
            }
            for (Entity envi : environments) {
                if (enviLbl.equalsIgnoreCase(envi.get("label"))) {
                    return true;
                }
            }
            return false; 
        } catch (Exception e) {
                LOG.WARN(this, e, "Failure querying CMS for account: " + accountName + "and environment: " + enviLbl);
                return false;
        }
    }
    
    public boolean vclusterInfo(Entity entity, SOURCE useSource) {
        String ip = entity.contains(StateConstants.IPADDRESS) ? 
            entity.get(StateConstants.IPADDRESS) : entity.get(StateConstants.IP);
        try {
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("VCluster{@resourceId,@label,@description}");
                queryStr.append(".(");
                queryStr.append("computes[@resourceId=\"");
                queryStr.append(ip);
                queryStr.append("\"] && ");
                queryStr.append("environment{@label} && ");
                queryStr.append("region{@resourceId}");
                queryStr.append(")");
                List<Entity> vclusters = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
                if ((vclusters == null) || (vclusters.size() < 1)) {
                    return false;
                }
                Entity vcluster = vclusters.get(0);
                for(int i = 0; i< vclusters.size(); i++){
	                vcluster = vclusters.get(i);
	                entity.set("vcluster-label", vcluster.get(StateConstants.LABEL));
	                entity.set("vcluster-description", vcluster.get(StateConstants.DESCRIPTION));
	                entity.set("vcluster-environment", vcluster.get(StateConstants.ENVIRONMENT));
	                entity.set("vcluster-region", vcluster.get(StateConstants.REGION));
	                if (StringUtils.isNotBlank(vcluster.get(StateConstants.LABEL)) && StringUtils.isNotBlank(vcluster.get(StateConstants.ENVIRONMENT))){
	                	break;
	                }
                }

                queryStr = new StringBuilder();
                queryStr.append("VCluster[@resourceId=\"");
                queryStr.append(vcluster.getName());
                queryStr.append("\"]{@computes._length}");
                vclusters = m_cmsManager.getClient().search(queryStr.toString(),
                    "computes._length");
                if ((vclusters != null) && (vclusters.size() == 1)) {
                    vcluster = vclusters.get(0);
                    entity.set("vcluster-size", vcluster.get("computes._length"));
                }
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying ODB for Vcluster: " + entity.getName());
            return false;
        }
        return true;
    }
    
    public boolean vpoolInfo(Entity entity, SOURCE useSource) {
        String ip = entity.contains(StateConstants.IPADDRESS) ? 
            entity.get(StateConstants.IPADDRESS) : entity.get(StateConstants.IP);
        try {
            if (useCMS(useSource)) {
                //LOG.DEBUG(this, "CMS does not have Vpools, only VClusters.");
            	//return false;
            	StringBuilder queryStr = new StringBuilder();
                queryStr.append("VCluster[not isNull @accessPoints and not isEmpty @accessPoints]{@resourceId,@label,@resourceOwner}");
                queryStr.append(".(");
                queryStr.append("computes[@resourceId=\"");
                queryStr.append(ip);                
                queryStr.append("\"] && ");
                queryStr.append("environment{@label}");
                queryStr.append(")");
                
                List<Entity> vclusters = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
                if ((vclusters == null) || (vclusters.size() < 1)) {
                    return false;
                }
                
                //vcluster number could be more than 1(maybe dirty data in cms), we need select the valid one of them to call iaas shrink. 
                for (int i=0;i<vclusters.size(); i++){
	                Entity vcluster = vclusters.get(i);
	                if (vcluster.get(StateConstants.LABEL)== null || vcluster.get(StateConstants.LABEL).trim().length()==0){
	                	continue;
	                }
	                entity.set(JobConstants.VPOOL_LABEL, vcluster.get(StateConstants.LABEL));                
	                entity.set(JobConstants.VPOOL_ENVIRONMENT, vcluster.get(StateConstants.ENVIRONMENT));
	                entity.set(JobConstants.VPOOL_RESOURCEOWNER,vcluster.get(StateConstants.RESOURCE_OWNER));
	                
	
	                queryStr = new StringBuilder();
	                queryStr.append("VCluster[@resourceId=\"");
	                queryStr.append(vcluster.getName());
	                queryStr.append("\"]{@computes._length}");
	                vclusters = m_cmsManager.getClient().search(queryStr.toString(),
	                    "computes._length");
	                if ((vclusters != null) && (vclusters.size() == 1)) {
	                    vcluster = vclusters.get(0);
	                    entity.set(JobConstants.VPOOL_SIZE, vcluster.get("computes._length"));
	                }
	                break;
                }
                //if no VPOOL_LABEL value, this can't be regard as vpool since IaaS call need it as input
                if (entity.get(JobConstants.VPOOL_LABEL)==null) {
                    return false;
                }
            	
                
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying ODB for Vpool details: " + entity.getName());
        }
        return true;
    }
    
    public EntityResult racks(SOURCE useSource) throws Exception {
        RollingTimer rt = Timers.RT_RACKS.copy();
        EntityResult r = new EntityResult();
        try {
            rt.start();
            Map<String,String> rackAZMap = getOrLoadRackAZMap();
            List<Entity> entities = null;
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                if (PaasContext.getBooleanProperty("stateserver.racks.paypal.enable", false)) {
                    queryStr.append("ReservedResources[@resourceId=\"RR-PayPal\" or @resourceId=\"RR-PayPal-Cloud\"].");
                    queryStr.append("allocatedCache!Asset[@assetType=\"Server\"]");
                    queryStr.append(".assets!Rack");
                    queryStr.append("{@resourceId,@_createtime,@_lastmodified,");
                    queryStr.append("@managedBy,@rackProfile,");
                    queryStr.append("@healthState,@healthState._lastmodified}");
                    entities = m_cmsManager.getClient().searchAll(queryStr.toString(),
                        "resourceId");
                } else {
                    queryStr.append("Rack[@managedBy=\"stratusrack\" or @managedBy=\"ironic\" or @managedBy=\"tess\" or @managedBy=\"stratus\"]");
                    queryStr.append("{@resourceId,@_createtime,@_lastmodified,");
                    queryStr.append("@managedBy,@rackProfile,");
                    queryStr.append("@healthState,@healthState._lastmodified}");
                    entities = m_cmsManager.getClient().searchAll(queryStr.toString(),
                        "resourceId");
                    
                    //index all non tess/stratus/ironic assets
                    try {                    	
                    	String query = "Rack[@rackProfile!=\"null\" and @lifeCycleState in (\"live\", \"prep\") and not @managedBy in (\"tess\", \"stratus\", \"ironic\", \"stratusrack\") and exists @rackLocation]{@resourceId,@_createtime,@_lastmodified,@managedBy,@rackProfile,@healthState,@healthState._lastmodified}.assets.asset!AssetServer[@healthState in (\"healthy\", \"maintenance\")]";
                    	List<Entity> moreEntities = m_cmsManager.getClient().searchAll(query, "resourceId");
                    	if(entities!=null && moreEntities!=null && moreEntities.size()>0) {
                    		for(Entity e: moreEntities) {
                    			String rid = e.getName();
                    			if(Validator.isRack(rid)) {
                    				entities.add(e);
                    			}
                    		}                    		
                    	}
                    }catch(Exception ignore) {}
                    //index all ISO racks
                    try {
                        String isoQuery = "ReservedResources[@resourceId =~ \"^RR.*ISO\"].allocatedCache!Asset[@assetType=\"Server\"].assets!Rack[@rackProfile!=\"null\" and not @managedBy in (\"tess\", \"stratus\", \"ironic\", \"stratusrack\") and exists @rackLocation]{@resourceId,@_createtime,@_lastmodified,@managedBy,@rackProfile,@healthState,@healthState._lastmodified}";
                        List<Entity> isoEntities = m_cmsManager.getClient().searchAll(isoQuery, "resourceId");
                        LOG.INFO(this, "ISO query result count: " + (isoEntities == null ? 0 : isoEntities.size()));
                        if(entities!=null && isoEntities!=null && isoEntities.size()>0) {
                            for(Entity e: isoEntities) {
                                String rid = e.getName();
                                if(Validator.isRack(rid)) {
                                    entities.add(e);
                                }
                            }
                        }
                    }catch(Exception e) {
                        LOG.WARN(this, e, "ISO racks query failed: " + e.getMessage());
                    }
                    LOG.INFO(this, "Racks query isoEntities complete.");
                }
                r.setMetadata("CMS-Query", queryStr.toString());
            }
            if (entities != null) {
                List<Entity> wentities = new ArrayList<Entity>();
                Set<String> azEntities = getAllAvailabilityZones();
                
                for (Entity entity : entities) {
                	String rackId = entity.getName();
                	if (StateServerUtil.isRackBlacklisted(rackId) ||
                        !Validator.supportedAvailabilityZone(rackId, azEntities)) {
                        continue;
                    }
                    entity.set(StateConstants.AVAILABLITYZONE, rackAZMap.get(entity.getName()));
                    wentities.add(entity);
                    int pos = entity.getName().indexOf(':');
                    if (pos > 0) {
                        entity.set("datacenter", entity.getName().substring(0, pos));
                    }
                }

                r.setResult(wentities);
                
                
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying ODB Racks");
        } finally {
            rt.stop();
        }
        return r;
    }

    public EntityResult rack(final String rackid, boolean assetDetails, SOURCE useSource) {
        EntityResult r = new EntityResult();
        RollingTimer rt = Timers.RT_RACK.copy();
        try {
            rt.start();
            Entity rack = null;
            if (useCMS(useSource)) {            	
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("Rack[@resourceId=\"");
                queryStr.append(rackid).append("\"]");
                queryStr.append("{@resourceId,@_createtime,@_lastmodified,");
                queryStr.append("@rackProfile,@healthState,@healthState._lastmodified,");
                queryStr.append("@location,@managedBy,@description}+.(racks!Row{@resourceId}+.rows!Room{@resourceId} && rackLocation.rackLocations!AvailabilityZone{@label})");
            
                r.setMetadata("CMS-Query", queryStr.toString());
                
                List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
                if ((entities != null) && (entities.size() == 1)) {
                    rack = entities.get(0);
                }
            }

            if (rack != null && assetDetails) {
                // Get the switches and interfaces and return the profile of the rack
                int servers = 0;
                int switches = 0;
                int managed = 0;
                int unregistered = 0;
                int free = 0;
                int used = 0;
                String manufacturer = null;
                String reservedResource = null;
                EntityResult assets = assets(rackid, false, useSource);
                if (assets != null && assets.getResult() != null) {
                    for (Entity entity : assets.getResult()) {
                        if ("Server".equals(entity.get(StateConstants.ASSETTYPE))) {
                            servers++;
                            if (StringUtils.isBlank(manufacturer)) {
                                manufacturer = entity.get(StateConstants.MANUFACTURER);
                            }
                            if ("Used".equalsIgnoreCase(entity.get(StateConstants.STATE))) {
                                used++;
                            } else {
                                free++;
                            }
                            String faultdomain = entity.get(StateConstants.FAULTDOMAIN);
                            if (!StringUtils.isBlank(faultdomain)) {
                                managed++;
                            } else {
                                unregistered++;
                            }

                            if (reservedResource == null) {
                                Entity rr = reservedResourceOnAsset(entity.getName(), useSource);
                                if (rr != null) {
                                    reservedResource = rr.getName();
                                }
                            }
                        } else if ("Network Equipment".equals(entity.get(StateConstants.ASSETTYPE))) {
                            switches++;
                        }
                    }
                } 

                rack.set(StateConstants.RACKID, rackid);
                rack.set("servers", Integer.toString(servers));
                rack.set("used", Integer.toString(used));
                rack.set("free", Integer.toString(free));
                rack.set("switches", Integer.toString(switches));
                rack.set("managed", Integer.toString(managed));
                rack.set("unregistered", Integer.toString(unregistered));
                if (reservedResource != null) {
                    rack.set(StateConstants.RESERVED_RESOURCE, reservedResource);
                }
                rack.set(StateConstants.MANUFACTURER, manufacturer);
                rack.set(StateConstants.BOOTPROFILE, 
                    StateServerUtil.getBootProfile(servers, switches));
            }
            r.setResult(rack);
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying ODB for Rack: " + rackid);
        } finally {
            rt.stop();
        }
        return r; 
    }


    private void assetExtensions(final String rackid, Entity entity) {
        entity.set(StateConstants.RACKID, rackid);
        String servertype = StateConstants.SERVERTYPE_BAREMETAL;
        String type = entity.get(StateConstants.TYPE);
        if (!StringUtils.isBlank(type)) {
            if ("vm".equalsIgnoreCase(type)) {
                servertype = StateConstants.SERVERTYPE_OPENSTRATUS;
            } else if ("bm".equalsIgnoreCase(type)) {
                servertype = StateConstants.SERVERTYPE_BAREMETAL;
            } else {
                servertype = type;
            }
        }

        entity.set(StateConstants.SERVERTYPE, servertype);
        
        
        //USEDCAPACITY will go away once we switch to CMS        
        if(entity.contains(StateConstants.CAPACITY_STATE)) {
        	entity.set(StateConstants.STATE, 
	                (StringUtils.equalsIgnoreCase("Provisioned", entity.get(StateConstants.CAPACITY_STATE))) ?
	                StateConstants.USED : StateConstants.FREE);
        }else {
	        entity.set(StateConstants.STATE, 
	                ("1".equals(entity.get("usedcapacity")) ||
	                 entity.contains(StateConstants.IPADDRESS)) ?
	                StateConstants.USED : StateConstants.FREE);
        }
        
        // For ODB backwards compatibility (isAllocated is actually bogus so use the node server IP)
        if (entity.contains(StateConstants.IS_ALLOCATED)) {
            entity.set("usedcapacity", 
                entity.contains(StateConstants.IPADDRESS) ? "1" : "0");
        }

        String cos = "Production";
        String resourcecapability = entity.get(StateConstants.RESOURCECAPABILITY);
        if (!StringUtils.isBlank(resourcecapability)) {
            if (resourcecapability.toLowerCase().indexOf("qa") >= 0) {
                cos = "QA";
            } else if (resourcecapability.toLowerCase().indexOf("sandbox") >= 0) {
                cos = "Sandbox";
            } else if (resourcecapability.toLowerCase().indexOf("secure") >= 0) {
                cos = "Secure";
            }
        }
        entity.set(StateConstants.CLASS_OF_SERVICE, cos);
        entity.set(StateConstants.ASSETID, entity.getName());

        JSONObject bmcjson = EntityUtil.getJSON(entity.get(StateConstants.BMC));
        if (bmcjson != null) {
            String ip = EntityUtil.getJSONString(bmcjson, "bmc_ipaddress");
            if (!StringUtils.isBlank(ip)) {
                entity.set(StateConstants.BMC_IPADDRESS, ip);
            }
            String bmc_version = EntityUtil.getJSONString(bmcjson, "bmc_version");
            if (!StringUtils.isBlank(bmc_version)) {
                entity.set(StateConstants.BMCVERSION, bmc_version);
            }
        }
        JSONObject biosjson = EntityUtil.getJSON(entity.get(StateConstants.BIOS));
        if (biosjson != null) {
            String bios_release_date = EntityUtil.getJSONString(biosjson, "bios_release_date");
            if (!StringUtils.isBlank(bios_release_date)) {
                entity.set(StateConstants.BIOS_RELEASE_DATE, bios_release_date);
            }
            String bios_version = EntityUtil.getJSONString(biosjson, "bios_version");
            if (!StringUtils.isBlank(bios_version)) {
                entity.set(StateConstants.BIOS_VERSION, bios_version);
            }
        }
        entity.set(StateConstants.MAC, 
            StateServerUtil.normalizeMac(entity.get(StateConstants.MAC)));
        entity.set(StateConstants.ETHMAC, 
            StateServerUtil.normalizeMac(entity.get(StateConstants.ETHMAC)));
    }

    public EntityResult assets(final String rackid, boolean serversOnly, SOURCE useSource) 
        throws Exception {
        EntityResult r = new EntityResult();
        RollingTimer rt = Timers.RT_ASSETS.copy();
        try {
            rt.start();
            List<Entity> entities = null;
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("Rack[@resourceId=\"");
                queryStr.append(rackid).append("\"]");
                queryStr.append(".assets");
                if (serversOnly) {
                    queryStr.append("[@assetType=\"Server\"]");
                }
                queryStr.append("{@resourceId,@_createtime,@_lastmodified,");
                queryStr.append("@assetTag,@assetStatus,@assetType,@disposition,@rackUnitNo,");
                queryStr.append("@ilomMacAddress,@locationCode,@macAddress,");
                queryStr.append("@manufacturer,@model,@parentTag,@serial,@subType,@capacityState,@capacitySubState}+.(");
                queryStr.append("allocatedCache{@resourceId}");
                queryStr.append("+.account{@resourceId,@accountType,@dl,@label} && ");
                queryStr.append("asset!AssetServer[@type=\"bm\"]");
                queryStr.append("{@bios,@bmc,@faultDomain,@isAllocated,");
                queryStr.append("@health,@healthState,@healthState._lastmodified,");
                queryStr.append("@memory,@resourceCapabilities,@type,@userData,@managedBy}+.(");
                queryStr.append("configuredTo{@resourceId} && lom{@resourceId} && ");
                queryStr.append("nodeServer{@resourceId}");
                queryStr.append("+.hostName{@fqdn}");
                queryStr.append(")");
                queryStr.append(")");
                r.setMetadata("CMS-Query", queryStr.toString());
                
                entities = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
            }

            if (entities != null) {
                List<Entity> filtered = new ArrayList<Entity>(entities.size());
                for (Entity entity : entities) {
                    if (!"Server".equals(entity.get(StateConstants.ASSETTYPE))) {
                        continue;
                    }
                    assetExtensions(rackid, entity);
                    filtered.add(entity);
                }
                if (serversOnly) {
                    r.setResult(filtered);
                } else {
                    r.setResult(entities);
                }
            }

        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying ODB Assets of: " + rackid);
        } finally {
            rt.stop();
        }
        return r;
    }

    
    public EntityResult networkAddressExtends(final String ip, SOURCE useSource) throws Exception {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_ASSETS.copy();
		try {
			rt.start();
			List<Entity> entities = null;
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("NetworkAddress[@resourceId=\"").append(ip).append("\"]{@address}+.(networkAddress!LBMember.lbMember!LBMemberOf{@resourceId}) ");
				r.setMetadata("CMS-Query", queryStr.toString());

				entities = m_cmsManager.getClient().search(queryStr.toString(), "address");
			}

			if (entities != null && entities.size() > 0) {
				r.setResult(entities);
				return r;
			}

		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying cms networkAddressExtends: " + ip);
		} finally {
			rt.stop();
		}
		return r;
	}
    
    public EntityResult nodeServerExtends(final String ip, SOURCE useSource) throws Exception {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_ASSETS.copy();
		try {
			rt.start();
			List<Entity> entities = null;
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("NodeServer[@resourceId=\"").append(ip).append("\"]{@resourceId, @adminStatus}+.(nodeServer!AssetServer{@healthState} "
						+ "&& hostname{@fqdn}+.fqdn!DNSRecord{@type})");
				r.setMetadata("CMS-Query", queryStr.toString());

				entities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			}

			if (entities != null && entities.size() > 0) {
				r.setResult(entities);
				return r;
			}

		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying cms nodeServerExtends: " + ip);
		} finally {
			rt.stop();
		}
		return r;
	}
    
    
    public EntityResult computeExtends(final String ip, SOURCE useSource) throws Exception {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_ASSETS.copy();
		try {
			rt.start();
			List<Entity> entities = null;
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("Compute[@resourceId=\"").append(ip).append("\"]{@resourceId, @computeType} ");
				r.setMetadata("CMS-Query", queryStr.toString());

				entities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			}

			if (entities != null && entities.size() > 0) {
				r.setResult(entities);
				return r;
			}

		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying cms computeExtends: " + ip);
		} finally {
			rt.stop();
		}
		return r;
	}
    
    public EntityResult osProfileExtends(final String ip, SOURCE useSource) throws Exception {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_ASSETS.copy();
		try {
			rt.start();
			List<Entity> entities = null;
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("OsProfileInstance[@resourceId=\"").append(ip).append("\"]{@resourceId} ");
				r.setMetadata("CMS-Query", queryStr.toString());

				entities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			}

			if (entities != null && entities.size() > 0) {
				r.setResult(entities);
				return r;
			}

		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying cms osProfileExtends: " + ip);
		} finally {
			rt.stop();
		}
		return r;
	}
    
    public EntityResult getLbmsInfoByIp(final String ip, SOURCE useSource) throws Exception {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_ASSETS.copy();
		try {
			rt.start();
			List<Entity> entities = null;
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("NetworkAddress[@resourceId=\"").append(ip).append("\"]{@address}.networkAddress!LBMember.lbMember!LBMemberOf{@label}.services!LBPool{@label}.lbService{@alias}");
				r.setMetadata("CMS-Query", queryStr.toString());

				entities = m_cmsManager.getClient().search(queryStr.toString(), "address");
			}

			if (entities != null && entities.size() > 0) {
				r.setResult(entities);
				return r;
			}

		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying cms getLbmsInfoByIp: " + ip);
		} finally {
			rt.stop();
		}
		return r;
	}
    
	public EntityResult nodeServerPorts(final String rackid, SOURCE useSource) throws Exception {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_ASSETS.copy();
		try {
			rt.start();
			List<Entity> entities = null;
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("Rack[@resourceId=\"");
				queryStr.append(rackid).append("\"]");
				queryStr.append(".assets");
				queryStr.append("[@assetType=\"Server\"]");

				queryStr.append("{@resourceId,@assetType,@ilomMacAddress,@macAddress,@capacityState,@capacitySubState}+.(");
				queryStr.append("asset!AssetServer[@type=\"bm\"]");
				queryStr.append("{@type}+.(");
				queryStr.append("nodeServer{@resourceId}");
				queryStr.append(".hostName{@fqdn} && ");
				queryStr.append("networkControllers[@ifIndex=1].port{@label}");
				queryStr.append(")");
				queryStr.append(")");
				r.setMetadata("CMS-Query", queryStr.toString());

				entities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			}

			if (entities != null) {
				List<Entity> filtered = new ArrayList<Entity>(entities.size());
				for (Entity entity : entities) {
					if (!"Server".equals(entity.get(StateConstants.ASSETTYPE))) {
						continue;
					}
					assetExtensions(rackid, entity);
					filtered.add(entity);
				}
				r.setResult(filtered);
			}

		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying ODB Assets of: " + rackid);
		} finally {
			rt.stop();
		}
		return r;
	}

    private void serverExtensions(Entity entity, Boolean useCachedComputeType) {
        if (entity == null) {
            return;
        }
        // Computetype used for root auth
        String computetype = StateConstants.COMPUTETYPE_UNKNOWN;
        //OSCOMPUTEPROFILE is imageProfile attribute from Compute in CMS
        String profile = entity.get(StateConstants.OSCOMPUTEPROFILE);
        //Type is nodetype attribute from NodeServer in CMS
        String type = entity.get(StateConstants.TYPE);         
        String tessDedicated = entity.get(StateConstants.TESSDEDICATED);

        if (!StringUtils.isBlank(profile)) {
            if (profile.indexOf("cassini") >= 0) {
                computetype = StateConstants.COMPUTETYPE_CASSINI;
            } else if (profile.indexOf("hadoop") >= 0) {
                computetype = StateConstants.COMPUTETYPE_HADOOP;
            } else if (profile.indexOf("nosqldb") >= 0) {
                computetype = StateConstants.COMPUTETYPE_NOSQL;
            } else if (profile.indexOf("nova") >= 0) {
            	if (StateConstants.COMPUTETYPE_UNKNOWN.equals(computetype)) {
            		computetype = StateConstants.COMPUTETYPE_OPENSTRATUS;
            	}
            	//even if profile is nova, some are not nova hypervisor but control panel node or infra hv
            	/*
				Boolean isHypervisor = null;
				if (useCachedComputeType) {
					isHypervisor = PhantomManager.getInstance().getCachedComputeType(entity.get("fqdn"));
					if (isHypervisor != null) {
						if (isHypervisor) {
							computetype = StateConstants.COMPUTETYPE_OPENSTRATUS;
						} else {
							computetype = StateConstants.COMPUTETYPE_C3_NONHV;
						}
					}
				}
				if (StateConstants.COMPUTETYPE_UNKNOWN.equals(computetype)) {
                    int retry = 0;
                    while (retry < 1) {
                        try {
                            retry++;
                            if (PhantomManager.getInstance().isHypervisor(entity.get("fqdn"))) {
                                computetype = StateConstants.COMPUTETYPE_OPENSTRATUS;
                            } else {
                                computetype = StateConstants.COMPUTETYPE_C3_NONHV;
                            }
                            break;
                        } catch (Exception e) {
//                            boolean needToRetry = PhantomManager.getInstance().isNeedToRetry(e);
//                            if(!needToRetry){
//                                break;
//                            }
//                            if (retry == 3) {
//                                LOG.ERROR(e, "fail to find out the node is NOVA hyperviosr or not:" + entity.get("fqdn")
//                                        + " Exception: " + e.getMessage());
//                            }
//                            try {
//                                Thread.sleep(1 * 1000);
//                            } catch (InterruptedException ignore) {
//                            }
                        }
                    }
                }*/
            } else if (profile.indexOf("raptor") >= 0) {
                computetype = StateConstants.COMPUTETYPE_ESX;
            } else if (profile.indexOf("stratus-win2k3-vm") >= 0 || profile.indexOf("stratus-win2k8-vm") >= 0) {
                computetype = StateConstants.COMPUTETYPE_V3;
            } else if (profile.indexOf("voyager") >= 0) {
                computetype = StateConstants.COMPUTETYPE_VOYAGER;
            } else if (profile.indexOf("zoom") >= 0) {
                computetype = StateConstants.COMPUTETYPE_ZOOM;
            } else if (profile.indexOf("-cal") >= 0) {
                computetype = StateConstants.COMPUTETYPE_CAL;
            } else if (profile.indexOf("infra-hv") >= 0 || profile.indexOf("ceph") >= 0) {
            	computetype = StateConstants.COMPUTETYPE_INFRA_HV;
            }
        } 
        
        
        //If compute type is not determined by profile, use nodeType attribute in NodeServer
        if (StateConstants.COMPUTETYPE_UNKNOWN.equals(computetype)) {
            if ("esxserver".equalsIgnoreCase(type)) {
                computetype = StateConstants.COMPUTETYPE_ESX;
            } else if ("vmm".equalsIgnoreCase(type) &&
                entity.contains(StateConstants.MANAGER)) {
                computetype = StateConstants.COMPUTETYPE_ESX;
            } else if ("vmm".equalsIgnoreCase(type)) {
                computetype = StateConstants.COMPUTETYPE_HYPERVISOR;
            } else if (entity.get(StateConstants.ENVIRONMENT)!=null && entity.get(StateConstants.ENVIRONMENT).toUpperCase().startsWith("HADOOP")){
            	computetype = StateConstants.COMPUTETYPE_HADOOP;
            } else if ("RR-CAL".equalsIgnoreCase(entity.get(StateConstants.RESERVED_RESOURCE))){
            	computetype = StateConstants.COMPUTETYPE_CAL;
            } else if (StringUtils.containsIgnoreCase(entity.get(StateConstants.SKU),"GPU")){
                computetype = StateConstants.COMPUTETYPE_AI;
            } else if (StringUtils.containsIgnoreCase(entity.get(StateConstants.RESERVED_RESOURCE), "RR-TessIO") || "RR-SLB".equalsIgnoreCase(entity.get(StateConstants.RESERVED_RESOURCE)) || "RR-TBZCloud".equalsIgnoreCase(entity.get(StateConstants.RESERVED_RESOURCE))){
            	if(StringUtils.equalsIgnoreCase(tessDedicated, "gpu") || StringUtils.equalsIgnoreCase(tessDedicated, "bigemem") || StringUtils.equalsIgnoreCase(tessDedicated, "bigmem")) {
        			computetype = StateConstants.COMPUTETYPE_AI;
        		}else if(StringUtils.equalsIgnoreCase(tessDedicated, "hadoop") || StringUtils.equalsIgnoreCase(tessDedicated, "etl") ) {
        			computetype = StateConstants.COMPUTETYPE_HADOOP;
        		}else if(StringUtils.equalsIgnoreCase(tessDedicated, "nudata")) {
        			computetype = StateConstants.COMPUTETYPE_NUDATA;
        		}else {
        			computetype = StateConstants.COMPUTETYPE_TESS;
        		}
            } else if (StringUtils.containsIgnoreCase(entity.get(StateConstants.RESERVED_RESOURCE), "RR-Zoom")){
                computetype = StateConstants.COMPUTETYPE_ZOOM;
            } else if ("RR-AI-eBay".equalsIgnoreCase(entity.get(StateConstants.RESERVED_RESOURCE))){
            	computetype = StateConstants.COMPUTETYPE_AI;
            } else if (StringUtils.containsIgnoreCase(entity.get(StateConstants.RESERVED_RESOURCE), "RR-Cassini")){
                computetype = StateConstants.COMPUTETYPE_CASSINI;
            } else if (entity.get(StateConstants.ENVIRONMENT)!=null && entity.get(StateConstants.ENVIRONMENT).toLowerCase().startsWith("c3-infrastructure")){
            	//even if profile is nova, some are not nova hypervisor but control panel node or infra hv
				Boolean isHypervisor = null;
				if (useCachedComputeType) {
					isHypervisor = PhantomManager.getInstance().getCachedComputeType(entity.get("fqdn"));
					if (isHypervisor != null) {
						if (isHypervisor) {
							computetype = StateConstants.COMPUTETYPE_OPENSTRATUS;
						} else {
							computetype = StateConstants.COMPUTETYPE_C3_NONHV;
						}
					}
				}
				if (StateConstants.COMPUTETYPE_UNKNOWN.equals(computetype)) {
                    int retry = 0;
                    while (retry < 1) {
                        try {
                            retry++;
                            if (PhantomManager.getInstance().isHypervisor(entity.get("fqdn"))) {
                                computetype = StateConstants.COMPUTETYPE_OPENSTRATUS;
                            } else {
                                computetype = StateConstants.COMPUTETYPE_C3_NONHV;
                            }
                            break;
                        } catch (Exception e) {
//                            boolean needToRetry = PhantomManager.getInstance().isNeedToRetry(e);
//                            if(!needToRetry){
//                                break;
//                            }
//                            if (retry == 3) {
//                                LOG.ERROR(e, "fail to find out the node is NOVA hyperviosr or not:" + entity.get("fqdn")
//                                        + " Exception: " + e.getMessage());
//                            }
//                            try {
//                                Thread.sleep(1 * 1000);
//                            } catch (InterruptedException ignore) {
//                            }
                        }
                    }
				}
            } 
        }
        
        if(StateConstants.COMPUTETYPE_UNKNOWN.equals(computetype) && !StringUtils.isBlank(profile) && profile.indexOf("atomic") >= 0) {
            if (StringUtils.containsIgnoreCase(entity.get(StateConstants.RESERVED_RESOURCE), "RR-Hadoop")){
                computetype = StateConstants.COMPUTETYPE_HADOOP;
            } else if (StringUtils.containsIgnoreCase(entity.get(StateConstants.RESERVED_RESOURCE), "RR-Cassini")){
                computetype = StateConstants.COMPUTETYPE_CASSINI;
        	}else{
        		if(StringUtils.equalsIgnoreCase(tessDedicated, "gpu") || StringUtils.equalsIgnoreCase(tessDedicated, "bigemem") || StringUtils.equalsIgnoreCase(tessDedicated, "bigmem")) {
        			computetype = StateConstants.COMPUTETYPE_AI;
        		}else if(StringUtils.equalsIgnoreCase(tessDedicated, "hadoop")) {
        			computetype = StateConstants.COMPUTETYPE_HADOOP;
        		}else if(StringUtils.equalsIgnoreCase(tessDedicated, "nudata")) {
        			computetype = StateConstants.COMPUTETYPE_NUDATA;
        		}else {
        			computetype = StateConstants.COMPUTETYPE_TESS;
        		}
        	}
        }
        
        if(StateConstants.COMPUTETYPE_UNKNOWN.equals(computetype)) {
            if (StringUtils.containsIgnoreCase(entity.get(StateConstants.RESERVED_RESOURCE), "RR-Hadoop")){
                computetype = StateConstants.COMPUTETYPE_HADOOP;
            } else if (StringUtils.containsIgnoreCase(entity.get(StateConstants.RESERVED_RESOURCE), "RR-Cassini")){
                computetype = StateConstants.COMPUTETYPE_CASSINI;
            } else if (StringUtils.containsIgnoreCase(entity.get(StateConstants.RESERVED_RESOURCE), "RR-TessIO") || "RR-SLB".equalsIgnoreCase(entity.get(StateConstants.RESERVED_RESOURCE)) || "RR-TBZCloud".equalsIgnoreCase(entity.get(StateConstants.RESERVED_RESOURCE))){
            	computetype = StateConstants.COMPUTETYPE_TESS;
        	}
        }
        
        if(StateConstants.COMPUTETYPE_HADOOP.equals(computetype)) {
        	if(!StringUtils.isBlank(tessDedicated) && !StringUtils.containsIgnoreCase(tessDedicated, "hadoop") && !StringUtils.containsIgnoreCase(tessDedicated, "etl")) {
    			computetype = StateConstants.COMPUTETYPE_UNKNOWN;
    		}
        }
        
        if (StringUtils.startsWithIgnoreCase(entity.get(StateConstants.APPLICATIONID),"zstore")){
        	computetype = StateConstants.COMPUTETYPE_ZSTORE;
    	}else if(StringUtils.containsIgnoreCase(tessDedicated, "zstore-rnpci")) {
			computetype = StateConstants.COMPUTETYPE_ZSTORE;
		}
        
        entity.set(StateConstants.COMPUTETYPE, computetype);

        // Map @faultDomain and/or @locationCode in CMS to derive the datacenter.
        // it's not set.  Need to parse this value -- 1st 3 tokens
        if (!entity.contains(StateConstants.DATACENTER) &&
            entity.contains(StateConstants.LOCATIONCODE)) {
            String tla = StateServerUtil.getLocationTLA(entity.get(StateConstants.LOCATIONCODE));
            if (!StringUtils.isBlank(tla)) {
                entity.set(StateConstants.DATACENTER, tla.toUpperCase());
            }
        }
        if (!entity.contains(StateConstants.DATACENTER) &&
            entity.contains(StateConstants.FAULTDOMAIN)) {
            String tla = StateServerUtil.getFaultdomainTLA(entity.get(StateConstants.FAULTDOMAIN));
            if (!StringUtils.isBlank(tla)) {
                entity.set(StateConstants.DATACENTER, tla.toUpperCase());
            }
        }
        if (!entity.contains(StateConstants.DATACENTER) &&
            entity.contains(StateConstants.FQDN)) {
            String tla = StateServerUtil.getFQDNTLA(entity.get(StateConstants.FQDN));
            if (!StringUtils.isBlank(tla)) {
                entity.set(StateConstants.DATACENTER, tla.toUpperCase());
            }
        }

        // CMS map 'type' based on manager and/or computetype
        if ("vmm".equalsIgnoreCase(type) &&
            entity.contains(StateConstants.MANAGER)) {
            entity.set(StateConstants.TYPE, "esxserver");
        } else if ("virtual".equalsIgnoreCase(type)) {
            entity.set(StateConstants.TYPE, "vm");
            //only for VM, we set attribute "c3_tenant" to "env"
            entity.set(StateConstants.C3_TENANT,entity.get(StateConstants.CMS_ENV));
        } else if (StringUtils.isBlank(type) &&
            StateConstants.COMPUTETYPE_ESX.equals(computetype)) {
            entity.set(StateConstants.TYPE, "esxserver");
        }
    }



//    private boolean isInNovaDB(Entity entity) {
//    	String fqdn=entity.get(StateConstants.FQDN);
//    	StackStashManager sm=StackStashManager.getInstance();
//    	try{
//    		return sm.isNovaHypervisor(fqdn);
//    	}catch (Exception e){
//    		LOG.ERROR(e,"fail to find out the node is NOVA hyperviosr or not:"+fqdn);
//    		return false;
//    	}
//	}

    public EntityResult virtualMachinesOnServer(String serverId, SOURCE useSource) {
    	return virtualMachinesOnServer(serverId, false, useSource);
    }
    
	public EntityResult virtualMachinesOnServer(String serverId, Boolean useCachedComputeType, SOURCE useSource) {
        EntityResult r = new EntityResult();
        RollingTimer rt = Timers.RT_VMS.copy();
        try {
            rt.start();
            List<Entity> virtualMachines = null;
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                if(Validator.isFQDN(serverId)){
                	queryStr.append("NodeServer[@label=\"");
                    queryStr.append(serverId).append("\"].");
                } else {
                	queryStr.append("NodeServer[@resourceId=\"");
                    queryStr.append(serverId).append("\"].");
                }
                queryStr.append("managementServer!AssetServer");
                queryStr.append(".nodeServer{@resourceId,@_createtime,@_lastmodified,");
                queryStr.append("@adminStatus,@adminNotes,@assetStatus,");
                queryStr.append("@healthState,@healthState._lastmodified,");
                queryStr.append("@nodeType,@env,@uuid}");
                queryStr.append("+.(");
                queryStr.append("hostName{@fqdn} && nodeServer!ResourceMetrics{@cpuUsagePercentage} &&");
                queryStr.append("nodeServer!Compute{@imageId,@imageProfile,@tessDedicated,@requesterEmail}+.(");
                queryStr.append("environment{@label}.account{@resourceId,@accountType,@dl,@label} && ");
                queryStr.append("runsOn!ServiceInstance{@resourceId,@userData}.serviceInstances!ApplicationService{@resourceId,@resourceOwner,@architecture}");
                queryStr.append("+.(application.consumer.owner{@resourceId,@loginName,@phone}.manager{@loginName,@phone} && application.dedicatedTeam{@resourceId, @dl} && application.applications!OnCallService{@email})");
                queryStr.append(") && ");
                queryStr.append("nodeServer!AssetServer{@cpucount}");
                queryStr.append("+.(asset.allocatedCache{@resourceId} && managementServer.(nodeServer!AssetServer{@faultDomain} && ");
                queryStr.append("parentResourceGroup[@type=\"vcentercluster\"]");
                queryStr.append(".<NodeServer>manager{@resourceId,@label}))");
                queryStr.append(")");
                r.setMetadata("CMS-Query", queryStr.toString());
                
                virtualMachines = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
            }
            List<Entity> virtualMachinesTemp = new ArrayList<Entity>(virtualMachines);
            try {
	            if (virtualMachinesTemp != null) {			    
					for (Entity entity : virtualMachinesTemp) {
						if(StringUtils.startsWithIgnoreCase(entity.get("resourceOwner"),"_tess") && 
								(StringUtils.equalsIgnoreCase(entity.get("type"),"virtual") || StringUtils.containsIgnoreCase(entity.get("fqdn"),".compute."))) {
							String resId = entity.get("ipaddress");
							if(StringUtils.isBlank(resId)) {
								resId = entity.get("fqdn");
							}
							if(StringUtils.isNotBlank(resId)) {
								List<Entity> virtualMachines2 = StateServer.getInstance().virtualMachinesOnServerF(resId, true, StateServer.SOURCE.DEFAULT).getResult();
								if(virtualMachines2!=null) {
									LOG.INFO(this, "embeded virtualMachines query result from CMS: " + virtualMachines2.size() + " for " + resId);
									virtualMachines.addAll(virtualMachines2);
								}
							}
						}
						
					}
				}
            }catch(Exception ignore) {}

			if (virtualMachines != null) {
			    LOG.INFO(this, "virtualMachines query result from CMS: " + virtualMachines.size() + " for " + serverId);
				for (Entity entity : virtualMachines) {
					serverExtensions(entity, useCachedComputeType);
				}
			} else {
			    LOG.INFO(this, "null virtualMachines query result from CMS for " + serverId);
			}

            r.setResult(virtualMachines);
            

        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure querying Virtual Machines for Server: " + serverId);
            //LOG.ERROR(this, e, "Assuming there are VMs and skipping DeleteTechRefreshHV job on HV: " + serverId);
            //r = null;
        } finally {
            rt.stop();
        }
        return r;
    }
	
	
	public EntityResult virtualMachinesOnServerF(String serverId, Boolean useCachedComputeType, SOURCE useSource) {
        EntityResult r = new EntityResult();
        RollingTimer rt = Timers.RT_VMS.copy();
        try {
            rt.start();
            List<Entity> virtualMachines = null;
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                if(Validator.isFQDN(serverId)){
                	queryStr.append("NodeServer[@label=\"");
                    queryStr.append(serverId).append("\"].");
                } else {
                	queryStr.append("NodeServer[@resourceId=\"");
                    queryStr.append(serverId).append("\"].");
                }
                queryStr.append("managementServer!AssetServer");
                queryStr.append(".nodeServer{@resourceId,@_createtime,@_lastmodified,");
                queryStr.append("@adminStatus,@adminNotes,@assetStatus,");
                queryStr.append("@healthState,@healthState._lastmodified,");
                queryStr.append("@nodeType,@env,@uuid}");
                queryStr.append("+.(");
                queryStr.append("hostName{@fqdn} && nodeServer!ResourceMetrics{@cpuUsagePercentage} &&");
                queryStr.append("nodeServer!Compute{@imageId,@imageProfile,@tessDedicated,@requesterEmail}+.(");
                queryStr.append("environment{@label}.account{@resourceId,@accountType,@dl,@label} && ");
                queryStr.append("runsOn!ServiceInstance{@resourceId,@userData}.serviceInstances!ApplicationService{@resourceId,@resourceOwner,@architecture}");
                queryStr.append("+.(application.consumer.owner{@resourceId,@loginName,@phone}.manager{@loginName,@phone} && application.dedicatedTeam{@resourceId, @dl} && application.applications!OnCallService{@email})");
                queryStr.append(") && ");
                queryStr.append("nodeServer!AssetServer{@cpucount}");
                queryStr.append("+.(asset.allocatedCache{@resourceId} && managementServer.(nodeServer!AssetServer{@faultDomain} && ");
                queryStr.append("parentResourceGroup[@type=\"vcentercluster\"]");
                queryStr.append(".<NodeServer>manager{@resourceId,@label}))");
                queryStr.append(")");
                r.setMetadata("CMS-Query", queryStr.toString());
                
                virtualMachines = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
            }
			if (virtualMachines != null) {
			    LOG.INFO(this, "virtualMachines query result from CMS: " + virtualMachines.size() + " for " + serverId);
				for (Entity entity : virtualMachines) {
					serverExtensions(entity, useCachedComputeType);
				}
			} else {
			    LOG.INFO(this, "null virtualMachines query result from CMS for " + serverId);
			}

            r.setResult(virtualMachines);
            

        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure querying Virtual Machines for Server: " + serverId);
            //LOG.ERROR(this, e, "Assuming there are VMs and skipping DeleteTechRefreshHV job on HV: " + serverId);
            //r = null;
        } finally {
            rt.stop();
        }
        return r;
    }
	
	public EntityResult nodeServerLogicalOnAsset(String assetId, SOURCE useSource) {
		return nodeServerLogicalOnAsset(assetId, false, useSource);
	}

    private boolean useSDDZNodeServerEntity(String assetId, SOURCE useSource) {
        EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:" + assetId.toLowerCase(), 1, false);
        if (result != null) {
            Entity asset = result.getSingle();
            if (asset != null) {
                String rr = asset.get("reservedResource");
                return rr != null && StringUtils.containsIgnoreCase(rr, "ISO");
            }
        }
        Entity rr = reservedResourceOnAsset(assetId, useSource);
        return rr != null && StringUtils.containsIgnoreCase(rr.getName(), "ISO");
    }

    public EntityResult nodeServerLogicalOnAsset(String assetId, Boolean useCachedComputeType, SOURCE useSource) {

        EntityResult r = new EntityResult();
        RollingTimer rt = Timers.RT_NODESERVER.copy();
        try {
            rt.start();
            List<Entity> entities = null;
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("AssetServer[@type=\"bm\"]{@faultDomain}.(configuredTo{@resourceId} && ");
                queryStr.append("asset[@resourceId=\"");
                queryStr.append(assetId).append("\"]{@model,@locationCode}.allocatedCache{@resourceId} && ");
                queryStr.append("nodeServer{@resourceId,@_createtime,@_lastmodified,");
                queryStr.append("@adminStatus,@assetStatus,");
                queryStr.append("@healthState,@healthState._lastmodified,");
                queryStr.append("@nodeType,@userData}");
                queryStr.append("+.(");
                queryStr.append("hostName{@fqdn} && osProfileInstance{@os,@osversion} && nodeServer!ResourceMetrics{@cpuUsagePercentage}  && ");
                queryStr.append("nodeServer!Compute{@imageId,@imageProfile,@tessDedicated,@uuid}+.(");
                queryStr.append("environment{@resourceId,@label}.account{@resourceId,@accountType,@dl,@label} && ");
                queryStr.append("runsOn!ServiceInstance.serviceInstances!ApplicationService{@resourceId}");
                queryStr.append("+.(application.consumer.owner{@resourceId,@loginName,@phone}.manager{@loginName,@phone} && application.dedicatedTeam{@resourceId, @dl} && application.applications!OnCallService{@email} && application.jira.dedicatedTeam.dtContact[@enabled=true]{@role,@decisionType}.ldapContact{@resourceId})");
                queryStr.append(") && ");
                queryStr.append("capacities[@type=\"slot\"]{@available,@total,@used} && ");
                queryStr.append("parentResourceGroup[@type=\"vcentercluster\"]");
                queryStr.append(".<NodeServer>manager{@resourceId,@label}");
                queryStr.append(")");
                queryStr.append(")");

				String cmsQuery = queryStr.toString();
				r.setMetadata("CMS-Query", cmsQuery);
				entities = m_cmsManager.getClient().search(cmsQuery, StateConstants.IPADDRESS);
				if (useSDDZNodeServerEntity(assetId, useSource)) {
					LOG.INFO(this, "start switched to SDDZ CMS for ISO asset: " + assetId);
					try {
						List<Entity> sddzEntities = m_cmsManager.getSDDZClient().search(cmsQuery,
							StateConstants.IPADDRESS);
						LOG.INFO(this, "nodeServerLogicalOnAsset sddzEntities: " + (sddzEntities == null ? "null" : sddzEntities.size()) + " for ISO asset: " + assetId);
						if (sddzEntities != null) {
							entities = sddzEntities;
							LOG.INFO(this, "nodeServerLogicalOnAsset switched to SDDZ CMS for ISO asset: " + assetId);
						}
					} catch (Exception e) {
                        LOG.ERROR(this,
                                "nodeServerLogicalOnAsset failed querying SDDZ CMS for ISO asset: " + assetId + ", exType=" + (e == null ? "null" : e.getClass().getName())
                                        + ", exMsg=" + (e == null ? "null" : e.getMessage()));
                        LOG.ERROR(this, e, "nodeServerLogicalOnAsset stacktrace for ISO asset: " + assetId);
                    }
				}
			}

            if (entities != null) {
                LOG.INFO(this, "nodeServerLogicalOnAsset query result from CMS for: " + assetId);
                for (Entity entity : entities) {
                    LOG.INFO(this, "nodeServerLogicalOnAsset query result: " + entity.toString() + " for asset: " + assetId);
                    serverExtensions(entity, useCachedComputeType);
                }
            } else {
                LOG.INFO(this, "null nodeServerLogicalOnAsset query result from CMS for " + assetId);
            }
            r.setResult(entities);

        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying Node Server for Asset: " + assetId);
        } finally {
            rt.stop();
        }
        return r;
    }
    
    public EntityResult getCompute(String assetId, boolean tess) {

		EntityResult r = new EntityResult();
		try {
			List<Entity> entities = null;
			StringBuilder queryStr = new StringBuilder();

			queryStr.append("Asset[@resourceId=\"");
			queryStr.append(assetId);
			queryStr.append("\"].asset!AssetServer");
			if (tess) {
				queryStr.append(".nodeServer.managementServer!AssetServer.nodeServer{@label,@adminStatus}");
			} else {
				queryStr.append(".nodeServer{@label,@adminStatus}");
			}
			queryStr.append(".nodeServer!Compute{@resourceId}");

			entities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			r.setResult(entities);

		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying compute: " + assetId);
		}
		return r;
	}
	
	public EntityResult getServiceInstance(String assetId, boolean tess) {

		EntityResult r = new EntityResult();
		try {
			List<Entity> entities = null;
			StringBuilder queryStr = new StringBuilder();

			queryStr.append("Asset[@resourceId=\"");
			queryStr.append(assetId);
			queryStr.append("\"].asset!AssetServer");
			if (tess) {
				queryStr.append(".nodeServer.managementServer!AssetServer.nodeServer");
			} else {
				queryStr.append(".nodeServer");
			}
			queryStr.append(".nodeServer!Compute.runsOn!ServiceInstance{@resourceId}.serviceInstances!ApplicationService{@resourceId}");

			entities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			r.setResult(entities);

		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying Service Instance for Asset: " + assetId);
		}
		return r;
	}


	public String getAssetFQDN(String assetId) {

		EntityResult aresult = StateServer.getInstance().nodeServerLogicalOnAsset(assetId, StateServer.SOURCE.DEFAULT);
		if (aresult == null)
			return null;
		Entity server = aresult.getSingle();

		if (server == null)
			return null;
		return server.get(StateConstants.FQDN);
	}

	public EntityResult lomOnAsset(String assetId, SOURCE useSource) {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("Asset[@resourceId=\"");
				queryStr.append(StateServerUtil.getCMSId(assetId));
				queryStr.append("\"].asset!AssetServer.lom{*}+.hostName{*}");

				List<Entity> entities = m_cmsManager.getClient().search(
						queryStr.toString(), "resourceId");
				r.setResult(entities);
			}
			return r;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying LOM in DB for Asset: "
					+ assetId);
			return new EntityResult();
		} finally {
			rt.stop();
		}
	}

    public EntityResult assetOnLom(String lomIp, SOURCE useSource) { 
    	EntityResult r = new EntityResult();
        RollingTimer rt = Timers.RT_SEARCH.copy();
        try {
            rt.start();
            StringBuilder queryStr = new StringBuilder();
        	queryStr.append("NodeLom[@resourceId=\"");
        	queryStr.append(StateServerUtil.getCMSId(lomIp));
        	queryStr.append("\"]");
        	queryStr.append(".lom!AssetServer.asset{*}");
        	List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(),
                "resourceId");
        	r.setResult(entities);
            return r;

        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying asset for Lom: " + lomIp);
            return new EntityResult();
        } finally {
            rt.stop();
        }
    }
    
    public EntityResult interfaceOnLom(String lomIp){
        RollingTimer rt = Timers.RT_SEARCH.copy();
        try {
            rt.start();
            if (useCMS(StateServer.SOURCE.DEFAULT)) {
            	return new EntityResult();
            }
            return new EntityResult();

        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying interface for Lom: " + lomIp);
            return new EntityResult();
        } finally {
            rt.stop();
        }
    }
    
    public Entity skuOnAsset(String assetId, SOURCE useSource) {
    	RollingTimer rt = Timers.RT_SKU.copy();
        try {
        	rt.start();
        	if (useCMS(useSource)) {
        		StringBuilder queryStr = new StringBuilder();
        		queryStr.append("Asset[@resourceId=\"");
        		queryStr.append(assetId).append("\"]");
        		queryStr.append(".asset!AssetServer.configuredTo{@resourceId}");
        		
        		List<Entity> skus = m_cmsManager.getClient().search(queryStr.toString(), 
                    "resourceId");
        		if (skus != null && skus.size() > 0) {
        			return skus.get(0);
        		}
        	}
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying SKU in DB for Asset: " + assetId);
        } finally {
        	rt.stop();
        }
        return null;
    }
    
    
    public Entity skuConfigDetailOnAsset(String assetId, String type) {
    	RollingTimer rt = Timers.RT_SKU.copy();
        try {
        	rt.start();        
    		StringBuilder queryStr = new StringBuilder();
    		queryStr.append("Asset[@resourceId=\"");
    		queryStr.append(assetId).append("\"]");
    		queryStr.append(".asset!AssetServer.configuredTo+.configurations[@component=\""+type+"\"]{@resourceId, @configurationDetails}");
    		
    		List<Entity> skus = m_cmsManager.getClient().search(queryStr.toString(), 
                "resourceId");
    		if (skus != null && skus.size() > 0) {
    			return skus.get(0);
    		}
    	
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying SKU in DB for Asset: " + assetId);
        } finally {
        	rt.stop();
        }
        return null;
    }

    public boolean isIaasProvisionedVM(String target,SOURCE cmsSource) throws Exception{
        String query;
        if(Validator.isFQDN(target)){
            String ip = "";
            EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "vm:"+target.toLowerCase(), 1, false);
            if(result!=null && result.getTotalNum()>0){
                Entity vm = result.getFirst();
                ip = vm.get(StateConstants.IP);
            }
            if(StringUtils.isNotBlank(ip)){
                query = "Compute[@resourceId=\""+ip+"\"].environment[@resourceOwner=\"CloudMgr\"]";
            }else{
                query = "Compute[@label=\""+target+"\"].environment[@resourceOwner=\"CloudMgr\"]";
            }
        }else{
            query = "Compute[@resourceId=\""+target+"\"].environment[@resourceOwner=\"CloudMgr\"]";
        }
        if(useCMS(cmsSource)){
            List<Entity> checkResult = m_cmsManager.getClient().search(query,"resourceId");
            return CollectionUtils.isNotEmpty(checkResult);
        } else{
            return false;
        }
    }
    
    public boolean hasLbMembers(String ip) throws Exception {
        try {
            List<Entity> services = null;
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("NetworkAddress[@resourceId=\"");
            queryStr.append(ip).append("\"]");
            queryStr.append(".networkAddress!LBMember{@resourceId}");

            services = m_cmsManager.getClient().search(queryStr.toString(),
                "resourceId");
            if ((services == null) || (services.size() == 0)) {
                return false;
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying LB info for vm: " + ip);
        }
        return true;
    }
    
	public boolean isLbaasLb(String lb) throws Exception {
		try {
			List<Entity> lbs = null;
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("LBService[@label=\"");
			queryStr.append(lb).append("\"]");

			lbs = m_cmsManager.getClient().search(queryStr.toString(), "label");
			if (lbs != null && lbs.size() > 0) {
				Entity elb = lbs.get(0);
				if (StringUtils.equals(elb.get("managedBy"), "C3AppLB")) {
					return true;
				}
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying LB: " + lb);
		}
		return false;
	}
	
	public boolean isStratusRack(String rack) throws Exception {
		try {
			List<Entity> racks = null;
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Rack[@resourceId=\"");
			queryStr.append(rack).append("\"]{@resourceId,@managedBy}");

			racks = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if (racks != null && racks.size() > 0) {
				Entity erack = racks.get(0);
				if (StringUtils.equalsIgnoreCase(erack.get("owner"), "stratusrack") ||
						StringUtils.equalsIgnoreCase(erack.get("owner"), "ironic")) {
					return true;
				}
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying rack owner: " + rack);
		}
		return false;
	}
    
    public List < Entity > fqdnOnLom(String ip, SOURCE useSource) throws Exception {
        RollingTimer rt = Timers.RT_SEARCH.copy();
        List < Entity > entities = null;
        try {
            rt.start();
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("NodeLom[@resourceId=\"");
                queryStr.append(ip).append("\"]");
                queryStr.append(".hostName");

                entities = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying FQDN in DB for Lom: " + ip);
        }
        return entities;
    }
    
    public Entity hwModelOnAsset(String assetId, SOURCE useSource) {
    	RollingTimer rt = Timers.RT_SEARCH.copy();
        try {
        	rt.start();
        	if (useCMS(useSource)) {
        		StringBuilder queryStr = new StringBuilder();
        		queryStr.append("Asset[@resourceId=\"");
        		queryStr.append(assetId).append("\"]");
        		queryStr.append(".asset!AssetServer.configuredTo.supportedBy");
        		
        		List<Entity> hwModels =m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
        		if (hwModels != null && hwModels.size() > 0) {
        			return hwModels.get(0);
        		}
        	}
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying HWModel in DB for Asset: " + assetId);
        } finally {
        	rt.stop();
        }
        return null;
    }
    
    //Retrieve all the available SKU Configurations from ODB
    public EntityResult SKUConfigurations(SOURCE useSource) throws Exception {
    	EntityResult r = new EntityResult();
        RollingTimer rt = Timers.RT_SKUS.copy();
        try {
            rt.start();
            if (useCMS(useSource)) {
            	String queryStr = "SkuConfiguration{@resourceId,@biosVersion,@bmcVersion,@raidCtrlRaidLevel,@raidCtrlVersion,@operations}+.configurations{@resourceId,@component,@configurationDetails,@operations}";
            	r.setMetadata("CMS-Query", queryStr);
            	
            	
            	List<Entity> skuConfigurationList = m_cmsManager.getClient().search(queryStr, 
                    "resourceId");
            	if (skuConfigurationList != null && skuConfigurationList.size() > 0) {
            		r.setResult(skuConfigurationList);
            	}
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying ODB SKU Configurations");
        } finally {
            rt.stop();
        }
        return r;
    }
    
    public String getGPUTypeBySKU(String skuConfigurationId){    	
		try {
			EntityResult skuconfigurationComponents = getSkuConfigurationComponent(skuConfigurationId, StateServer.SOURCE.DEFAULT);
			JsonParser jsonParser = new JsonParser();
			if (null != skuconfigurationComponents && skuconfigurationComponents.getTotalNum() > 0) {
				for (Entity cp : skuconfigurationComponents.getResult()) {
					if (StringUtils.endsWithIgnoreCase(cp.getName(), "-GPU")) {
						JsonObject cpDetailsJsonObject = jsonParser.parse(cp.get("configurationDetails")).getAsJsonObject();
						if (null != cpDetailsJsonObject) {
							for (Map.Entry<String, JsonElement> elEntry : cpDetailsJsonObject.entrySet()) {
								String value = elEntry.getValue().toString();
								String gpuType = StringUtils.substringBetween(value, "[", "]");
								if (gpuType != null) {
									String upper = gpuType.toUpperCase();
									if (upper.contains("V100")) return "V100";
									if (upper.contains("H100")) return "H100";
									if (upper.contains("H200")) return "H200";
									if (upper.contains("A100")) return "A100";
								}
								return gpuType;
							}
						}
						break;
					}
				}
			}
		} catch (Exception ignore) {}
		return null;
    }

    private static final String[] SKU_FIELDS = {
        StateConstants.MEMORY_TOTAL, StateConstants.NIC_COUNT,
        StateConstants.PHYSICAL_PROCESSOR_COUNT, StateConstants.PHYSICAL_DISCS_COUNT,
        StateConstants.PROCESSOR_COUNT};
    
    private static final String[] SERVER_HW_FIELDS = {
        StateConstants.LOGICAL_DISC_COUNT, StateConstants.MANUFACTURER,
        StateConstants.META_DISC_COUNT, StateConstants.NIC_SPEEDS,
        StateConstants.PROCESSORS, StateConstants.PRODUCT_NAME,
        StateConstants.RAID_CTRL_COUNT, StateConstants.RAID_CTRL_DEVICE };
 
    //Retrieve SKU HWModel and SKU Info from the SKU Configuration
    public void SKUInfo(Entity entity, SOURCE useSource) {
    	RollingTimer rt = Timers.RT_SKU.copy();
        try {
            rt.start();
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("SkuConfiguration[@resourceId=\"");
                queryStr.append(entity.getName());
                queryStr.append("\"]");
                queryStr.append(".supportedBy{@resourceId,");
                queryStr.append("@logicalDiskCount,@manufacturer,");
                queryStr.append("@metaDiskCount,@nicSpeed,@processor,");
                queryStr.append("@productName,@raidCtrlCount,@raidCtrlDevice}");

                List<Entity> serverhwEntities = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");

                if (serverhwEntities != null && serverhwEntities.size() == 1) {
                    Entity serverhwentity = serverhwEntities.get(0);
                    entity.set(StateConstants.HW_MODEL, serverhwentity.getName());
                    for (String field: SERVER_HW_FIELDS) {
                        entity.set(field, serverhwentity.get(field));
                    }

                    StringBuilder subqueryStr = new StringBuilder();
                    subqueryStr.append("ServerHWModel[@resourceId=\"");
                    subqueryStr.append(serverhwentity.getName());
                    subqueryStr.append("\"]");
                    subqueryStr.append(".supports{@resourceId,@memoryTotal,@nicCount,");
                    subqueryStr.append("@phyProcessorCount,@physicalDiskCount,@processorCount}");
                    List<Entity> serverskuEntities = m_cmsManager.getClient().search(subqueryStr.toString(),
                        "resourceId");
                    if (serverskuEntities != null && serverskuEntities.size() > 0) {
                        for (Entity serversku: serverskuEntities) {
                            for (String field: SKU_FIELDS) {
                                entity.set(field, entity.contains(field) ?
                                    entity.get(field).concat("," + serversku.get(field)) : serversku.get(field));
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying HWModel: " + entity.getName());
        } finally {
            rt.stop();
        }
    }

    public EntityResult mainInterfaceOnAsset(String assetId, SOURCE useSource) {
    	RollingTimer rt = Timers.RT_INTERFACES.copy();
        EntityResult r = new EntityResult();
        try {
            rt.start();
            if (useCMS(useSource)) {
            	StringBuilder queryStr = new StringBuilder();
	            queryStr.append("Asset[@resourceId=\"");
	            queryStr.append(StateServerUtil.getCMSId(assetId));
	            queryStr.append("\"]");
	            queryStr.append(".asset!AssetServer[@type=\"bm\"]");
	            queryStr.append(".networkControllers[@ifIndex=1]");
	            
	            r.setMetadata("CMS-Query", queryStr.toString());
	            
	            List<Entity> ifaces = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
	            if (ifaces != null) {
	            	r.setResult(ifaces);
	            }
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying Interfaces for Asset: " + assetId);
            return new EntityResult();
        } finally {
            rt.stop();
        }
        return r;
    }
    
    
    public EntityResult interfacesOnAsset(String assetId, SOURCE useSource) {
    	RollingTimer rt = Timers.RT_INTERFACES.copy();
        EntityResult r = new EntityResult();
        try {
            rt.start();
            if (useCMS(useSource)) {
            	StringBuilder queryStr = new StringBuilder();
	            queryStr.append("Asset[@resourceId=\"");
	            queryStr.append(StateServerUtil.getCMSId(assetId));
	            queryStr.append("\"]");
	            queryStr.append(".asset!AssetServer[@type=\"bm\"]");
	            queryStr.append(".networkControllers");
	            
	            r.setMetadata("CMS-Query", queryStr.toString());
	            
	            List<Entity> ifaces = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
	            if (ifaces != null) {
	            	r.setResult(ifaces);
	            }
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying Interfaces for Asset: " + assetId);
            return new EntityResult();
        } finally {
            rt.stop();
        }
        return r;
    }
    
    
	// Retrieve all the available Reserved Resources from CMS
	public EntityResult getAllReservedResources(SOURCE useSource)
			throws Exception {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_RESERVEDRESOURCES.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				String queryStr = "ReservedResources{*}";
				r.setMetadata("CMS-Query", queryStr);
				List<Entity> reservedResourceList = m_cmsManager.getClient().search(queryStr, "resourceId");
				if (reservedResourceList != null && reservedResourceList.size() > 0) {
					r.setResult(reservedResourceList);
				}
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying Reserved Resources from CMS.");
		} finally {
			rt.stop();
		}
		return r;
	}
	
	// Retrieve all the available Reserved Resources from CMS
	public EntityResult getAllReservedResourceIds(SOURCE useSource)
			throws Exception {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_RESERVEDRESOURCES.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				String queryStr = "ReservedResources{@resourceId}";
				r.setMetadata("CMS-Query", queryStr);
				List<Entity> reservedResourceList = m_cmsManager.getClient().search(queryStr, "resourceId");
				if (reservedResourceList != null && reservedResourceList.size() > 0) {
					r.setResult(reservedResourceList);
				}
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying Reserved Resources from CMS.");
		} finally {
			rt.stop();
		}
		return r;
	}
    
    public Map<String, String> ipAddressesOnAsset(String assetid, SOURCE useSource) {
        try {
            if (useCMS(useSource)) {
                //In CMS, there is a hard rule that for every asset there will be only one Node Server.
                //So removed all the redundant code to loop through Interfaces.
                Map<String, String> ipAddressMap = new HashMap<String, String>();
                EntityResult nodeServers = nodeServerLogicalOnAsset(StateServerUtil.getCMSId(assetid), SOURCE.DEFAULT);
                String nsIPAddress = null;
                if (nodeServers.getTotalNum() == 1) {
                    nsIPAddress = nodeServers.getSingle().get(StateConstants.IPADDRESS);
                    if (StringUtils.isNotBlank(nsIPAddress)) {
                        ipAddressMap.put("1", nsIPAddress);
                    }
                } 
                return ipAddressMap;
            }
            return null;
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying ip addresses on Asset: " + assetid);
            return null;
        }
    }
    
    /** Severity to log a swallowed CMS lookup failure at — see {@link #logCmsLookupFailure}. */
    private enum CmsFailureSeverity { WARN, ERROR }

    /**
     * Logs a {@code getSingleEntity} lookup that failed and is about to be swallowed into a
     * {@code null} "not found" result, preserving the deepest (root) cause and each call site's
     * original WARN/ERROR severity. Centralizes the catch/log/return-null pattern duplicated
     * across the CMS lookups below — several of which previously dropped the exception (or its
     * stack trace) entirely — so a CMS/TLS connectivity failure is always diagnosable from the
     * logs, the same class of bug fixed for {@link #asset(String, String, SOURCE)} (misreported
     * as "Asset not found").
     */
    private static void logCmsLookupFailure(CmsFailureSeverity severity, Object source, String operation,
            Exception e) {
        Throwable cause = ExceptionUtils.getRootCause(e);
        Throwable loggable = (cause != null ? cause : e);
        String msg = operation + ": " + ExceptionUtils.getRootCauseMessage(e);
        if (severity == CmsFailureSeverity.ERROR) {
            LOG.ERROR(source, loggable, msg);
        } else {
            LOG.WARN(source, loggable, msg);
        }
    }

    public static ICMSEntity getFQDN(String fqdn){
        ICMSEntity fqdnEntity = null;
        try {
            CMSClientContext context = new CMSClientContext();
            CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("FQDN[@resourceId=\""+fqdn+"\"]");
            fqdnEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
        } catch (Exception e){
            logCmsLookupFailure(CmsFailureSeverity.ERROR, CMSUpdate.class, "Failed fetching FQDN entity for fqdn: " + fqdn, e);
        }
        return fqdnEntity;
    }
    
    public  ICMSEntity getNodeServerByFqdn(String fqdn){
        ICMSEntity fqdnEntity = null;
        try {
        	CMSClientContext context = new CMSClientContext();
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("NodeServer[@label=\""+fqdn+"\"]");
            fqdnEntity = m_cmsManager.getClient().getSingleEntity(queryStr.toString(), context);
        } catch (Exception e){
            logCmsLookupFailure(CmsFailureSeverity.ERROR, CMSUpdate.class, "Failed fetching node server entity by fqdn: " + fqdn, e);
        }
        return fqdnEntity;
    }
    
    public ICMSEntity getTenantOfNodeServerByIP(String ip){
		try {
			CMSClientContext context = new CMSClientContext();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("NodeServer[@resourceId=\"" + ip + "\"].nodeServer!Compute.environment{*}");
			return m_cmsManager.getClient().getSingleEntity(queryStr.toString(), context);
		} catch (Exception e) {
			logCmsLookupFailure(CmsFailureSeverity.ERROR, CMSUpdate.class, "Failed fetching node server tenant by ip: " + ip, e);
		}
		return null;
    }
    
    public ICMSEntity getAZthroughNodeServer(String ip){
		try {
			CMSClientContext context = new CMSClientContext();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("NodeServer[@resourceId=\"" + ip + "\"].availabilityZone{*}");
			return m_cmsManager.getClient().getSingleEntity(queryStr.toString(), context);
		} catch (Exception e) {
			logCmsLookupFailure(CmsFailureSeverity.ERROR, CMSUpdate.class, "Failed fetching availability zone by node server ip: " + ip, e);
		}
		return null;
    }
    
    public String getHypervisorAZ(String fqdn) {
        try {
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("NodeServer[@label=\"");
            queryStr.append(fqdn);
            queryStr.append("\"].managementServer!AssetServer.nodeServer{@label}.availabilityZone{@resourceId}");
            List<Entity> azList = m_cmsManager.getClient().search(queryStr.toString(),"resourceId");
            if (azList != null && azList.size() > 0) {
                Entity az = azList.get(0);
                return az.get("resourceId").toLowerCase();
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying availability zone for: " + fqdn);
        }
        return null;
    }
    
    public String getColumn(String instance) {
        try {
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("ServiceInstance[@resourceId=\"");
            queryStr.append(instance);
            queryStr.append("\"].parentResourceGroup[@type=\"COLUMN\"]{@resourceId}");
            List<Entity> azList = m_cmsManager.getClient().search(queryStr.toString(),"resourceId");
            if (azList != null && azList.size() > 0) {
                Entity az = azList.get(0);
                return az.get("label");
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying column for: " + instance);
        }
        return null;
    }
    
    public ICMSEntity getAssetServer(String rid){
		try {
			CMSClientContext context = new CMSClientContext();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("AssetServer[@resourceId=\"" + rid + "\"]{*}");
			return m_cmsManager.getClient().getSingleEntity(queryStr.toString(), context);
		} catch (Exception e) {
			logCmsLookupFailure(CmsFailureSeverity.ERROR, CMSUpdate.class, "Failed fetching asset server entity for: " + rid, e);
		}
		return null;
    }
    
    public String getEnvLabel(String fqdn) {
        try {
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("Compute[@label=\"");
            queryStr.append(fqdn);
            queryStr.append("\"].environment{@label}");
            List<Entity> envList = m_cmsManager.getClient().search(queryStr.toString(),"label");
            if (envList != null && envList.size() > 0) {
                Entity env = envList.get(0);
                return env.get("label");
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying env label for: " + fqdn);
        }
        return null;
    }
    
    public String getInitialEnvLabel(String fqdn) {
        try {
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("Compute[@label=\"");
            queryStr.append(fqdn);
            queryStr.append("\"].environment{@label}");

    		CMSClientConfig config = new CMSClientConfig("https://cms.vip.stratus.ebay.com/cms", "cmsdb",
    				"main", Constants.META_PACKAGE + ".ignored");
    		config.setTimeOut(20000);
    		config.setConsistentPolicy(CMSConsistentPolicy.NEAREST);
    		CMSClientService service = CMSClientService.getClientService(config);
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
                if( pw.length() > 2 ) {
                    LOG.INFO(this, "pw>>> "+pw.substring(0,2));
                }
            }catch(Throwable ignore) {}    
            if(StringUtils.isBlank(pw)) {
            	pw = "abc1234";
            }
    		//String token = service.getToken("_REPARO_ADMIN", pw);  
    		//config.setAuthorization(token);    		
            CMSClient client = new CMSClient("_REPARO_ADMIN", config);                      
            
            List<Entity> envList = client.search(queryStr.toString(),"label");
            if (envList != null && envList.size() > 0) {
                Entity env = envList.get(0);
                LOG.INFO(this, "initial_env_label>>> " + env.get("label"));
                return env.get("label");
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying env label for: " + fqdn);
        }
        return null;
    }
    
    public String getVcluster(String ip) {
        try {
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("Compute[@resourceId=\"");
            queryStr.append(ip);
            queryStr.append("\"].computes!VCluster{@label}");
            List<Entity> azList = m_cmsManager.getClient().search(queryStr.toString(),"label");
            if (azList != null && azList.size() > 0) {
                Entity az = azList.get(0);
                return az.get("label");
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying vcluster for: " + ip);
        }
        return null;
    }
    
    public ICMSEntity getTenantOfNodeServerByFqdn(String fqdn){
		try {
			CMSClientContext context = new CMSClientContext();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("NodeServer[@label=\"" + fqdn + "\"].nodeServer!Compute.environment{*}");
			return m_cmsManager.getClient().getSingleEntity(queryStr.toString(), context);
		} catch (Exception e) {
			logCmsLookupFailure(CmsFailureSeverity.ERROR, CMSUpdate.class, "Failed fetching node server tenant by fqdn: " + fqdn, e);
		}
		return null;
    }
    

    public Entity nodeDeviceByInterface(String interf, SOURCE useSource, String assetId){
    	Entity nodeDevice = null;
    	
    	try{
    		if (useCMS(useSource)) {
    			StringBuilder queryStr = new StringBuilder();
    			queryStr.append("Asset[@resourceId=\"");
    			queryStr.append(assetId);
	            queryStr.append("\"].asset!AssetServer.networkControllers[@macAddress=\"");
	            queryStr.append(interf.toUpperCase());
	            queryStr.append("\"]");
	            queryStr.append(".port.networkPorts");
	            queryStr.append("!NetworkDevice{@resourceId}");
	            
	          
	            List<Entity> nodeDevices = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
	            if (nodeDevices != null && nodeDevices.size() == 1) {
	    			StringBuilder bubbleQueryStr = new StringBuilder();
	    			bubbleQueryStr.append("NetworkDevice[@resourceId=\"");
	    			bubbleQueryStr.append(nodeDevices.get(0).getName());
	    			bubbleQueryStr.append("\"]");
	    			bubbleQueryStr.append(".networkDevices!NetworkBubble");
	    			List<Entity> bubblesList = m_cmsManager.getClient().search(bubbleQueryStr.toString(),"resourceId");
	    			if (bubblesList != null && bubblesList.size() == 1) {
	    				nodeDevice = nodeDevices.get(0);
	    				nodeDevice.set("bubble", bubblesList.get(0).getName());
	    				return nodeDevice;
	    			} else {
	    				LOG.WARN(interf, "Bubble not found for the Node Device: "+nodeDevices.get(0).getName());
	    			}
	            } else {
	            	LOG.WARN(interf, "Node device not found for the interface");
	            }
	            return nodeDevice;
    		}
    	}catch(Exception e){
    		LOG.WARN(this, e, "Failure querying interfaces for: " + interf);
            
    	}
    	return nodeDevice;
    }
    
    public List<Entity> nodeDeviceByAsset(SOURCE useSource, String assetId){
    	
    	try{
    		if (useCMS(useSource)) {
    			StringBuilder queryStr = new StringBuilder();
    			queryStr.append("Asset[@resourceId=\"");
    			queryStr.append(assetId);
	            queryStr.append("\"].asset!AssetServer.networkControllers.port.networkPorts!NetworkDevice.networkDevices!NetworkBubble{@resourceId}");
	            List<Entity> nodeDevices = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
	            
	            return nodeDevices;
    		}
    	}catch(Exception e){
    		LOG.WARN(this, e, "Failure querying network bubble for: " + assetId);
            
    	}
    	return null;
    }
    
    public String getavailabilityZone(String assetid) {
        try {
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("Asset[@resourceId=\"");
            queryStr.append(assetid);
            queryStr.append("\"]");
            queryStr.append(".asset!AssetServer.networkControllers[@ifIndex=1].port");
            queryStr.append(".networkPorts!NetworkDevice.networkDevices!NetworkBubble.networkBubble!AvailabilityZone");
            List<Entity> azList = m_cmsManager.getClient().search(queryStr.toString(),"resourceId");
            if (azList != null && azList.size() == 1) {
                Entity az = azList.get(0);
                return az.get("resourceId");
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying availability for: " + assetid);
        }
        return null;
    }
    
    
    public String getAZ(String assetid) {
        try {
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("Asset[@resourceId=\"");
            queryStr.append(assetid);
            queryStr.append("\"]");
            queryStr.append(".assets!Rack.rackLocation.rackLocations!AvailabilityZone{@label}");            
            List<Entity> azList = m_cmsManager.getClient().search(queryStr.toString(),"label");
            if (azList != null && azList.size() == 1) {
                Entity az = azList.get(0);
                return az.get("label");
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying availability zone for: " + assetid);
        }
        return null;
    }
    
    
    public Map<String,String> getRackAZMap() {
    	Map<String,String> rackAzMap = new HashMap<String,String>();
        try {        	
        	StringBuffer query = new StringBuffer();
    		query.append("Rack{@resourceId}.rackLocation.rackLocations!AvailabilityZone{@resourceId}");
    		Map<String, String> paramMap = new HashMap<>();
    		paramMap.put("allowFullTableScan", "true");
    		paramMap.put("noLessThanReturn", "9999");
    		paramMap.put("skipEmptyPage", "true");
    		String response = NetworkUtil.performCMS(query.toString(), null, OpType.GET, null, null,
    				null, null, 30000, true, null, paramMap);

    		if(StringUtils.isNotBlank(response)){
    			JsonParser jsonParser = new JsonParser();
	    		JsonArray results = jsonParser.parse(response).getAsJsonObject().get("result").getAsJsonArray();	    		
	    		for(int i = 0; i< results.size();i++){
	    			try {
	    				String rackId = results.get(i).getAsJsonObject().get("resourceId").getAsString();
	    				String azLabel = results.get(i).getAsJsonObject().get("rackLocation").getAsJsonObject().getAsJsonArray("rackLocations!AvailabilityZone").get(0).getAsJsonObject().get("resourceId").getAsString();
	    				rackAzMap.put(rackId, azLabel);
	    			}catch(Exception ignore) {}
	    		}
    		}    		
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying getRackAZMap");
        }
        return rackAzMap;
    }
    
    public String getRackAZById(String rackid) {
        try {        	
        	StringBuffer query = new StringBuffer();
    		query.append("Rack[@resourceId=\""+rackid+"\"].rackLocation.rackLocations!AvailabilityZone{@label}");
    		List<Entity> azList = null;
            try {
                azList = m_cmsManager.getClient().search(query.toString(), "label");
            } catch (Exception e) {
                LOG.ERROR(StateServer.class, "Get error when query getRackAZById " + e.getMessage());
                return null;
            }
            if (azList != null && azList.size() == 1) {
                Entity az = azList.get(0);
                return az.get("label");
            }
    		   		
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure querying getRackAZById>>>"+rackid);
        }
        return null;
    }



    //JIRA-3298 no further actions need after vm moved to FLEXCHECK/sunset status
    /***
     * Test if the target VM is eligible for changing to SACHECK and Sunset
     * For example, the VM marked as FLEXCHECK and Sunset by paas is not eligible for changeing status to SACHECK.
     * return true if it is otherwise false.
     */
    public static boolean isVMEgligibleForSACHECKAndSunset(CMSManager cmsManager, String nodeServer){
        try{
            //check if the node server is a PAAS managed VM in FLEXCHECK & sunset status
            String query = "NodeServer[@resourceId=\""+nodeServer+"\" " +
                    "AND @adminStatus=\"FLEXCHECK\" " +
                    "AND @assetStatus=\"sunset\" AND " +
                    "@nodeType=\"virtual\"]{@nodeType,@resourceId}" +
                    ".nodeServer!Compute.computes!VCluster.resourceClusters!ApplicationService[@resourceOwner=\"_paas_cms\"]";
            List<Entity> nodeList =  cmsManager.getClient().search(query,"resourceId");
            if(nodeList==null||nodeList.size()==0){
                //the target node server is eligible for the change adminStatus to SACHECK
                return true;
            }else{
                return false;
            }
        }catch(Exception ex){
            LOG.ERROR(StateUpdate.class, ex.getMessage());
            return true;
        }
    }
    //JIRA-3298 no further actions need after vm moved to FLEXCHECK/sunset status
    public boolean isVMEgligibleForSACHECKAndSunset(String nodeServer){
        return isVMEgligibleForSACHECKAndSunset(m_cmsManager,nodeServer);
    }


    public static String getAZThroughVClusterFromCMS(CMSManager cmsManager, String assetID) throws Exception {
        StringBuilder queryStr = new StringBuilder();
        queryStr.append("Asset[@resourceId=\"");
        queryStr.append(assetID);
        queryStr.append("\"]");
        queryStr.append(".asset!AssetServer.nodeServer.nodeServer!Compute.computes!VCluster.availabilityZone");
        LOG.DEBUG(StateServer.class, "begin cmsManager.getClient()");

        List<Entity> azList = null;
        try {
            azList = cmsManager.getClient().search(queryStr.toString(), "resourceId");
        } catch (Exception e) {
            LOG.ERROR(StateServer.class, "Get error when query CMS " + e.getMessage());
            return null;
        }
        LOG.DEBUG(StateServer.class, "after get azList = " + azList.size());
        if (azList != null && azList.size() == 1) {
            Entity az = azList.get(0);
            return az.get("resourceId");
        }

        return null;
    }

    public String getAZThroughVCluster(String assetID) throws Exception {
        return getAZThroughVClusterFromCMS(m_cmsManager, assetID);
    }

    //CMS version - Not Required as there is no cache concept in cms
    public EntityResult cachesOnAsset(String assetId, SOURCE useSource) {
        RollingTimer rt = Timers.RT_CACHES.copy();
        try {
            rt.start();
            if (useCMS(useSource)) {
            	final String msg = "CacheOnAsset - Method not supported in CMS";
            	LOG.WARN(this, msg);
            	throw new Exception(msg);
            }
            return null;
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying Caches for Asset: " + assetId);
            return new EntityResult();
        } finally {
            rt.stop();
        }
    }
    
    public Entity reservedResourceOnAsset(String assetId, SOURCE useSource) {
        try {
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("Asset[@resourceId=\"");
                queryStr.append(assetId).append("\"]");
                queryStr.append(".allocatedCache{@resourceId,");
                queryStr.append("@label,@managedBy,@resourceCapabilities}");

                List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
                if ((entities != null) && (entities.size() > 0)) {
                    return entities.get(0);
                }
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying ReservedResources for Asset: " + assetId);
        }
        return null;
    }
    
    
    public Entity sddzReservedResourceOnAsset(String assetId, SOURCE useSource) {
        try {
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("Asset[@resourceId=\"");
                queryStr.append(assetId).append("\"]");
                queryStr.append(".allocatedCache{@resourceId,");
                queryStr.append("@label,@managedBy,@resourceCapabilities}");

                List<Entity> entities = m_cmsManager.getSDDZClient().search(queryStr.toString(),
                    "resourceId");
                if ((entities != null) && (entities.size() > 0)) {
                    return entities.get(0);
                }
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying sddzReservedResourceOnAsset for Asset: " + assetId);
        }
        return null;
    }
    
    //TODO: surekha -new method to get rr from asset in cms flow for comparing results, will remove this method once it looks good 
    public Entity reservedResourceOnAssetForTesting(String assetId, SOURCE useSource) {
        try {
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("Asset[@resourceId=\"");
                queryStr.append(assetId).append("\"]");
                queryStr.append(".allocatedCache{@resourceId,");
                queryStr.append("@label,@managedBy,@resourceCapabilities}");

                List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
                if ((entities != null) && (entities.size() > 0)) {
                    return entities.get(0);
                }
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying ReservedResources for Asset: " + assetId);
        }
        return null;
    }

    // Used to find the asset associated with an FQDN or IP (cms-only)
    public String findAsset(final String id) {
        try {
            StringBuilder queryStr = new StringBuilder();
            if (Validator.isFQDN(id)) {
                queryStr.append("FQDN[@resourceId=\"");
                queryStr.append(id).append("\"]");
                queryStr.append(".hostName!NodeServer.nodeServer!AssetServer.asset{@resourceId}");

            } else if (Validator.isIPAddress(id)) {
                queryStr.append("NetworkAddress[@resourceId=\"");
                queryStr.append(id).append("\"]");
                queryStr.append(".networkAddress!NodeServer.nodeServer!AssetServer.asset{@resourceId}");
            }

            if (queryStr.length() > 0) {
                LOG.DEBUG(this, "FindAsset: " + id + " : " + queryStr.toString());
                List<Entity> assets = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
                if ((assets != null) && (assets.size() > 0)) {
                    return assets.get(0).getName();
                }
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying CMS for Asset Id: " + id);
        }
        return null;
    }

    public EntityResult asset(final String rackid, final String assetId, SOURCE useSource) {
        EntityResult r = new EntityResult();
        RollingTimer rt = Timers.RT_ASSET.copy();
        try {
            rt.start();
            Entity asset = null;
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("Asset[@resourceId=\"");
                queryStr.append(assetId).append("\"]");
                queryStr.append("{@resourceId,@_createtime,@_lastmodified,@assetStatus,");
                queryStr.append("@assetTag,@assetType,@rackUnitNo,@userData,");
                queryStr.append("@ilomMacAddress,@locationCode,@macAddress,");
                queryStr.append("@manufacturer,@model,@parentTag,@serial,@subType,@capacityState,@capacitySubState}+.(");
                queryStr.append("allocatedCache{@resourceId}");
                queryStr.append("+.account{@resourceId,@accountType,@dl,@label} && ");
                queryStr.append("asset!AssetServer[@type=\"bm\"]");
                queryStr.append("{@efi,@bios,@disk,@raidController,@bmc,@faultDomain,@faultDomain._lastmodified,");
                queryStr.append("@isAllocated,@managedBy,@health,@healthState,@healthState._lastmodified,");
                queryStr.append("@memory,@processor,@resourceCapabilities,@type}+.(");
                queryStr.append("configuredTo{@resourceId} && ");
                queryStr.append("lom{@resourceId} && ");
                queryStr.append("nodeServer{@resourceId}+.(");
                queryStr.append("hostName{@fqdn} &&");
                queryStr.append("nodeServer!Compute{@managedBy}+.(");
                queryStr.append("environment{@managedBy}");
                queryStr.append(")");
                queryStr.append(")");
                queryStr.append(")");
                queryStr.append(")");
                r.setMetadata("CMS-Query", queryStr.toString());

                List<Entity> assets = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");

                // overwrite owner base on priority COMPUTE_OWNER > ENVIRONMENT_OWNER > OWNER(asset owner)                
                if (assets != null) {
                    for (Entity a : assets) {
                        if (StringUtils.containsIgnoreCase(a.get(StateConstants.COMPUTE_OWNER),"tess")) {                        	
                        	a.set(StateConstants.OWNER, "tess");
                        }else if (StringUtils.containsIgnoreCase(a.get(StateConstants.ENVIRONMENT_OWNER),"tess")) {
                        	a.set(StateConstants.OWNER, "tess");                            
                        }
                    }
                }

                if(assets != null) {
                    LOG.INFO(this, "asset query result from CMS:" + assets.size() + " for " + assetId);
                } else {
                    LOG.INFO(this, "null asset query result from CMS for " + assetId);
                }
                if ((assets != null) && (assets.size() == 1)) {
                    asset = assets.get(0);
                }
            }
            if (asset != null) {
                assetExtensions(rackid, asset);
            }
            r.setResult(asset);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure querying CMS for Asset: " + assetId);
            r.setError("CMS query failed", e);
        } finally {
            rt.stop();
        }
        return r;
    }
    
    public EntityResult sddzAsset(final String rackid, final String assetId, SOURCE useSource) {
        EntityResult r = new EntityResult();
        RollingTimer rt = Timers.RT_ASSET.copy();
        try {
            rt.start();
            Entity asset = null;
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("Asset[@resourceId=\"");
                queryStr.append(assetId).append("\"]");
                queryStr.append("{@resourceId,@_createtime,@_lastmodified,@assetStatus,");
                queryStr.append("@assetTag,@assetType,@rackUnitNo,@userData,");
                queryStr.append("@ilomMacAddress,@locationCode,@macAddress,");
                queryStr.append("@manufacturer,@model,@parentTag,@serial,@subType,@capacityState,@capacitySubState}+.(");
                queryStr.append("allocatedCache{@resourceId}");
                queryStr.append("+.account{@resourceId,@accountType,@dl,@label} && ");
                queryStr.append("asset!AssetServer[@type=\"bm\"]");
                queryStr.append("{@efi,@bios,@disk,@raidController,@bmc,@faultDomain,@faultDomain._lastmodified,");
                queryStr.append("@isAllocated,@managedBy,@health,@healthState,@healthState._lastmodified,");
                queryStr.append("@memory,@processor,@resourceCapabilities,@type}+.(");
                queryStr.append("configuredTo{@resourceId} && ");
                queryStr.append("lom{@resourceId} && ");
                queryStr.append("nodeServer{@resourceId}+.(");
                queryStr.append("hostName{@fqdn} &&");
                queryStr.append("nodeServer!Compute{@managedBy}+.(");
                queryStr.append("environment{@managedBy}");
                queryStr.append(")");
                queryStr.append(")");
                queryStr.append(")");
                queryStr.append(")");
                r.setMetadata("CMS-Query", queryStr.toString());

                List<Entity> assets = m_cmsManager.getSDDZClient().search(queryStr.toString(),
                    "resourceId");

                // overwrite owner base on priority COMPUTE_OWNER > ENVIRONMENT_OWNER > OWNER(asset owner)                
                if (assets != null) {
                    for (Entity a : assets) {
                        if (StringUtils.containsIgnoreCase(a.get(StateConstants.COMPUTE_OWNER),"tess")) {                        	
                        	a.set(StateConstants.OWNER, "tess");
                        }else if (StringUtils.containsIgnoreCase(a.get(StateConstants.ENVIRONMENT_OWNER),"tess")) {
                        	a.set(StateConstants.OWNER, "tess");                            
                        }
                    }
                }

                if(assets != null) {
                    LOG.INFO(this, "sddz asset query result from CMS:" + assets.size() + " for " + assetId);
                } else {
                    LOG.INFO(this, "sddz null asset query result from CMS for " + assetId);
                }
                if ((assets != null) && (assets.size() == 1)) {
                    asset = assets.get(0);
                }
            }
            if (asset != null) {
                assetExtensions(rackid, asset);
            }
            r.setResult(asset);
        } catch (Exception e) {
            LOG.ERROR(this, e, "sddz Failure querying CMS for Asset: " + assetId);
            r.setError("CMS query failed", e);
        } finally {
            rt.stop();
        }
        return r;
    }
    
	public String getAssetCreatedTime(String assetid, SOURCE useSource) throws Exception {

		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("Asset[@resourceId=\"");
				queryStr.append(assetid).append("\"]");
				queryStr.append("{@resourceId,@tmaCreateTime}");
				List<Entity> assets = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
				if (assets != null) {
					if (assets.size() == 1) {
						return assets.get(0).get("tmaCreateTime");
					} else if (assets.size() > 1) {
						throw new Exception("Multiple assets found for port: " + assetid);
					}
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure fetching tmaCreateTime for asset :" + assetid);
		} finally {
			rt.stop();
		}
		return null;
	}

    public EntityResult hwValidationConf(final String assetId, HWValidationType type) {        
        EntityResult r = new EntityResult();
        RollingTimer rt = Timers.RT_ASSET.copy();
        try {
            rt.start();
            Entity skuconfig = null;       
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("Asset[@resourceId=\"");
            queryStr.append(assetId).append("\"]");
            if (type==HWValidationType.INTEGRATION){
            	queryStr.append(".asset!AssetServer.configuredTo{@operations,@resourceId}");
            }else{
            	queryStr.append(".asset!AssetServer.configuredTo.configurations[@component=\"");
            	queryStr.append(type.getName()).append("\"]{@operations,@resourceId}");
            }
            
            r.setMetadata("CMS-Query", queryStr.toString());
            
            List<Entity> skuconfigs = m_cmsManager.getClient().search(queryStr.toString(),
                "resourceId");
            if ((skuconfigs != null) && (skuconfigs.size() == 1)) {
            	skuconfig = skuconfigs.get(0);
            }
        
            r.setResult(skuconfig);
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying CMS for skuconfig of: " + assetId);
        } finally {
            rt.stop();
        }
        return r;
    }
    
    public EntityResult nodeServer(final String ipaddress, SOURCE useSource) {
        EntityResult r = new EntityResult();
        RollingTimer rt = Timers.RT_NODESERVER.copy();
        try {
            rt.start();
            Entity server = null;
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("NodeServer[@resourceId=\"");
                queryStr.append(ipaddress).append("\"]");
                queryStr.append("{@resourceId,@_createtime,@_lastmodified,");
                queryStr.append("@adminNotes,@adminStatus,@adminStatus._lastmodified,@assetStatus,");
                queryStr.append("@healthState,@healthState._lastmodified,");
                queryStr.append("@nodeType,@userData}");
                queryStr.append("+.(");
                queryStr.append("hostName{@fqdn} && ");
                queryStr.append("nodeServer!Compute{@imageId,@imageProfile,@tessDedicated}+.(");
                queryStr.append("environment{@label}.account{@resourceId,@accountType,@dl,@label} && ");
                queryStr.append("runsOn!ServiceInstance.serviceInstances!ApplicationService{@resourceId}");
                queryStr.append("+.(application.consumer.owner{@resourceId,@loginName,@phone}.manager{@loginName,@phone} && application.dedicatedTeam{@resourceId, @dl} && application.applications!OnCallService{@email})");
                queryStr.append(") && ");
                queryStr.append("nodeServer!AssetServer{@faultDomain}");
                queryStr.append("+.(asset.allocatedCache{@resourceId} && managementServer.(nodeServer!AssetServer{@faultDomain} && ");
                queryStr.append("parentResourceGroup[@type=\"vcentercluster\"]");
                queryStr.append(".<NodeServer>manager{@resourceId,@label})) &&");
                queryStr.append("capacities[@type=\"slot\"]{@available,@total,@used} && ");
                queryStr.append("parentResourceGroup[@type=\"vcentercluster\"]");
                queryStr.append(".<NodeServer>manager{@resourceId,@label}");
                queryStr.append(")");
                r.setMetadata("CMS-Query", queryStr.toString());
                
                List<Entity> servers = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
                if ((servers != null) && (servers.size() == 1)) {
                    server = servers.get(0);
                }
            }
            serverExtensions(server, false);
            r.setResult(server);
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying ODB for NodeServer: " + ipaddress);
        } finally {
            rt.stop();
        }
        return r;
    }

    public EntityResult interfacesOnNodeServer(String serverId, SOURCE useSource) {
        RollingTimer rt = Timers.RT_INTERFACES.copy();
        try {
        	rt.start();
        	
        	if (useCMS(useSource)) {
        		StringBuilder queryStr = new StringBuilder();
        		queryStr.append("NodeServer[@resourceId=\"");
        		queryStr.append(serverId).append("\"]");
        		queryStr.append(".nodeServer!AssetServer[@type=\"bm\"]");
        		queryStr.append(".networkControllers[@ifIndex=1]");

        		List<Entity> interfaces = m_cmsManager.getClient().search(queryStr.toString(),
        		"resourceId");
        		if ((interfaces != null) && (interfaces.size() == 1)) {
        			String physaddress = interfaces.get(0).getName();
        			interfaces.get(0).set("physaddress", physaddress);
        			//interfaceResult.setResult(interfaces.get(0));
        		} else {
        			LOG.WARN(this, "No interface found for node server: "+serverId);
        			return new EntityResult();
        		}
        		
        		queryStr.append(".port");        		
        		List<Entity> ports = m_cmsManager.getClient().search(queryStr.toString(),"resourceId");
        		if (ports != null && ports.size() == 1) {
        			interfaces.get(0).addChildren("ports", ports);
        		} else {
        			return new EntityResult(interfaces);
        		}
        		queryStr.append(".networkPorts!NetworkDevice");
        		List<Entity> nds = m_cmsManager.getClient().search(queryStr.toString(),"resourceId");
        		if (nds != null && nds.size() == 1) {
        			String server = nds.get(0).get("nrServer");
        			nds.get(0).set("server", server);
        			ports.get(0).addChildren("devices", nds);
        			return new EntityResult(interfaces);
        		}
        		return new EntityResult();
        	}
        
        	return null;
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying Interfaces for Server: " + serverId);
            return new EntityResult();
        } finally {
            rt.stop();
        }
    }

    /***
     * Scans all ports on a NodeServer
     * CMS query search NodeServers by label
     *
     * @param serverId
     * @param useSource
     * @return
     */
    public EntityResult portsOnNodeServer (String serverId, SOURCE useSource) {
        RollingTimer rt = Timers.RT_INTERFACES.copy();
        try {
            rt.start();

            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("NodeServer[@label=\"");
                queryStr.append(serverId).append("\"]");
                queryStr.append(".nodeServer!AssetServer[@type=\"bm\"]");
                queryStr.append(".networkControllers.port");

                List<Entity> ports = m_cmsManager.getClient().search(queryStr.toString(),
                        "resourceId");

                queryStr.append(".networkPorts!NetworkDevice");
                List<Entity> nds = m_cmsManager.getClient().search(queryStr.toString(),"resourceId");
                if (nds != null) {
                    for (int i = 0; i < nds.size(); i++) {
                        String server = nds.get(i).get("nrServer");
                        String switchLabel = nds.get(i).get("switchLabel");

                        nds.get(i).set("server", server);
                        nds.get(i).set("label", switchLabel);

                        ports.get(i).addChild("devices", nds.get(i));
                    }

                    return new EntityResult(ports);
                }

                return new EntityResult();
            }

            return null;
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying Interfaces for Server: " + serverId);
            return new EntityResult();
        } finally {
            rt.stop();
        }
    }

    // CMS version not required checked with team
    public List<Entity> searchNode(final String fqdn, SOURCE useSource) {
        RollingTimer rt = Timers.RT_SEARCH.copy();
        try {
            rt.start();
            if (useCMS(useSource)) {
            	final String msg = "SearchNode - Method not supported in CMS";
            	LOG.WARN(this, msg);
            	throw new Exception(msg);
            }
        } catch (Exception e) {
            LOG.WARN(this, "Failure searching ODB Node for: " + fqdn);
        } finally {
            rt.stop();
        }
        return null;
    }

   
    // use specific searchFqdn, searchLomIp. If can, comment and make this private.
    public List<Entity> searchObject(final String searchid, SOURCE useSource) {
        if (StringUtils.isBlank(searchid)) {
            return null;
        }

        RollingTimer rt = Timers.RT_SEARCH.copy();
        try {
            rt.start();
            return m_odb.search(searchid, 0, 10);

        } catch (Exception e) {
            LOG.WARN(this, "Failure searching ODB for: " + searchid);
        } finally {
            rt.stop();
        }
        return null;
    }
    
	public List<Entity> searchFqdn(final String fqdn, SOURCE useSource) {
		if (StringUtils.isBlank(fqdn)) {
			return null;
		}
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("FQDN[@resourceId=\"");
				queryStr.append(StateServerUtil.getCMSId(fqdn));
				queryStr.append("\"]");
				r.setMetadata("CMS-Query", queryStr.toString());
				
				List<Entity> fqdnEntities = m_cmsManager.getClient().search(
						queryStr.toString(), "resourceId");
				return fqdnEntities;
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Error searching fqdn: " + fqdn);
		} finally {
			rt.stop();
		}
		return null;
	}
    
	public List<Entity> searchLomip(final String lomip, SOURCE useSource) {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("NodeLom[@resourceId=\"");
				queryStr.append(StateServerUtil.getCMSId(lomip));
				queryStr.append("\"]");
				r.setMetadata("CMS-QUERY", queryStr.toString());
				

				List<Entity> nodeLomEntities = m_cmsManager.getClient().search(
                    queryStr.toString(), "resourceId");
				return nodeLomEntities;
			}
		} catch (Exception e) {
			LOG.ERROR(this, "Error getting nodelom for ip: " + lomip);
		} finally {
			rt.stop();
		}
		return null;
	}

	public String deriveBubble(String port, SOURCE useSource) throws Exception {
		
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				ICMSEntity portEntity = getNetworkPort(port);
				if (null != portEntity) {
					StringBuilder queryStr = new StringBuilder();
					queryStr.append("NetworkPort[@resourceId=\"");
					queryStr.append(portEntity.getFieldValue("resourceId").toString()).append("\"].networkPorts!NetworkDevice.networkDevices!NetworkBubble");
					List<Entity> bubbles = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
					if (bubbles != null) {
						if (bubbles.size() == 1) {
							return bubbles.get(0).getName();
						} else if (bubbles.size() > 1) {
							throw new Exception("Multiple bubbles found for port: " + port);
						}
					}
				}
				
			}
		} catch (Exception e) {
	        LOG.WARN(this, e, "Failure fetching bubble for port :" + port);
	    } finally {
	        rt.stop();
	    }
		return null;
		
	}
	
	
	public ICMSEntity getNetworkPort(String port) {
		LOG.INFO(this, String.format("get network port entity for %s", port));
		StringBuilder queryStr = new StringBuilder();
		queryStr.append("NetworkPort[@resourceId=\"" + port).append("\"]");
		
		// retry to get port info
		CMSClientContext context = new CMSClientContext();
		context.setRetryCount(3);
		try {
		     ICMSEntity result =  m_cmsManager.getClient().getSingleEntity(queryStr.toString(), context);
		     if (null == result) {
		    	 String newPort = "";
		    	 if (port.contains("-")) {
		    		 newPort = port.substring(0, port.indexOf(":"));
		    		 //10.146.63.28:xe-00/00/02:02/00
		    		 newPort = newPort + ":xe" + port.substring(port.indexOf(":") + 1);
		    	 } else {
		    		 String portSplits[] = port.split(":");
		    		 newPort = portSplits[0] + ":Ethernet" + portSplits[1];
		    	 }
		    	 queryStr.setLength(0);
		    	 queryStr.append("NetworkPort[@resourceId=\"" + newPort).append("\"]");
		    	 result =  m_cmsManager.getClient().getSingleEntity(queryStr.toString(), context);
		    	 if (null == result) {
		    		 queryStr.setLength(0);
			    	 queryStr.append("NetworkPort[@newRid=\"" + port).append("\"]");
			    	 result = m_cmsManager.getClient().getSingleEntity(queryStr.toString(), context);
		    	 }
		     }
		     return result;
		} catch (Exception e) {
			logCmsLookupFailure(CmsFailureSeverity.ERROR, this, "Failed querying network port " + queryStr.toString(), e);
		}
		return null;
	}


	public ICMSEntity sddzGetNetworkPort(String port) {
		LOG.INFO(this, String.format("sddz get network port entity for %s", port));		
		try {
			 CMSClientContext context = new CMSClientContext();
			 context.setRetryCount(3);
			 CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZClient();			 
			 StringBuilder queryStr = new StringBuilder();
			 queryStr.append("NetworkPort[@resourceId=\"" + port).append("\"]");			 
		     ICMSEntity result =  cmsClient.getSingleEntity(queryStr.toString(), context);
		     if (null == result) {
		    	 String newPort = "";
		    	 if (port.contains("-")) {
		    		 newPort = port.substring(0, port.indexOf(":"));
		    		 //10.146.63.28:xe-00/00/02:02/00
		    		 newPort = newPort + ":xe" + port.substring(port.indexOf(":") + 1);
		    	 } else {
		    		 String portSplits[] = port.split(":");
		    		 newPort = portSplits[0] + ":Ethernet" + portSplits[1];
		    	 }
		    	 queryStr.setLength(0);
		    	 queryStr.append("NetworkPort[@resourceId=\"" + newPort).append("\"]");
		    	 result =  cmsClient.getSingleEntity(queryStr.toString(), context);
		    	 if (null == result) {
		    		 queryStr.setLength(0);
			    	 queryStr.append("NetworkPort[@newRid=\"" + port).append("\"]");
			    	 result = cmsClient.getSingleEntity(queryStr.toString(), context);
		    	 }
		     }
		     return result;
		} catch (Exception e) {
			logCmsLookupFailure(CmsFailureSeverity.ERROR, this, "Failed querying sddz network port " + port, e);
		}
		return null;
	}
	
	public ICMSEntity getNetworkPortByMacAddress(String ifMac) {
		LOG.INFO(this, String.format("get network port from cms  for mac %s", ifMac));
		StringBuilder queryStr = new StringBuilder();
		String ifMacUpper = ifMac.toUpperCase();
		String ifMacLower = ifMac.toLowerCase();
		//NetworkPort[@macAddress in ("ac:1f:6b:ca:34:50","AC:1F:6B:CA:34:50")]
		queryStr.append("NetworkPort[@macAddress in (\"" +ifMacLower+"\",\""+ifMacUpper+"\")]");
		CMSClientContext context = new CMSClientContext();
		context.setRetryCount(3);
		try {
		     ICMSEntity result =  m_cmsManager.getClient().getSingleEntity(queryStr.toString(), context);
		     return result;
		} catch (Exception e) {
			logCmsLookupFailure(CmsFailureSeverity.ERROR, this, "Failed querying network port by mac " + ifMac, e);
		}
		return null;
	}
	
	
	public List<GenericCMSEntity> getNetworkPortsByMacAddress(String ifMac) {
		LOG.INFO(this, String.format("get network port from cms  for mac %s", ifMac));
		StringBuilder queryStr = new StringBuilder();
		String ifMacUpper = ifMac.toUpperCase();
		String ifMacLower = ifMac.toLowerCase();		
		queryStr.append("NetworkPort[@macAddress in (\"" +ifMacLower+"\",\""+ifMacUpper+"\")]");
		CMSClientContext context = new CMSClientContext();
		context.setRetryCount(3);
		try {
			List<GenericCMSEntity> entities =  m_cmsManager.getClient().getEntities(queryStr.toString(), context);
		    return entities;
		} catch (Exception e) {
			LOG.ERROR(this, "query port error " + queryStr.toString());
		}
		return null;
	}

	public String getSwitchLabel(String switchId, SOURCE useSource){
        RollingTimer rt = Timers.RT_SEARCH.copy();
        try {
            rt.start();
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("Asset[@resourceId=\"");
                queryStr.append(switchId);
                queryStr.append("\" AND @assetType=\"Network Equipment\"]{@label}");

                List<Entity> switchList = m_cmsManager.getClient().search(queryStr.toString(), "label");
                if (CollectionUtils.isNotEmpty(switchList)) {
                   return switchList.get(0).get("label").toString();
                } else {
                    throw new Exception("No switches found : " + switchId);
                }
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure fetching switches  :" + switchId);
        } finally {
            rt.stop();
        }
        return null;
    }
	
	public Set<String> getRackSwitches(String rackLocation, SOURCE useSource) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("Rack[@location=\"");
				queryStr.append(rackLocation);
				queryStr.append("\"].assets[@assetType=\"Network Equipment\"]"); 

				List<Entity> switchEntityList = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
				if (switchEntityList != null) {
					Set<String> rackSwitches = new HashSet<String>();
					for (Entity switchEntity: switchEntityList) {
						rackSwitches.add(switchEntity.getName());
					}
					return rackSwitches;
				} else {
					throw new Exception("No switches found for rack location: " + rackLocation);
				}
			}
		} catch (Exception e) {
	        LOG.WARN(this, e, "Failure fetching switches for rack location :" + rackLocation);
	    } finally {
	        rt.stop();
	    }
		return null;
	}
	
	public Set<String> getSwitchesByRackid(String rackid, SOURCE useSource) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("Rack[@resourceId=\"");
				queryStr.append(rackid);
				queryStr.append("\"].assets[@assetType=\"Network Equipment\" and ");
				queryStr.append("(@subType=\"Access Layer Switch\" or @subType=\"Access layer switch\" or @subType=\"access layer switch\")]");
				
				List<Entity> switchEntityList = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
				if (switchEntityList != null) {
					Set<String> rackSwitches = new HashSet<String>();
					for (Entity switchEntity: switchEntityList) {
						rackSwitches.add(switchEntity.get("label"));
					}
					return rackSwitches;
				} else {
					throw new Exception("No switches found for rack name: " + rackid);
				}
			}
		} catch (Exception e) {
	        LOG.WARN(this, e, "Failure fetching switches for rack location :" + rackid);
	    } finally {
	        rt.stop();
	    }
		return null;
	}

	public String getRackAssetId(String rackid,SOURCE useSource)throws Exception {
        RollingTimer rt = Timers.RT_SEARCH.copy();
        try {
            rt.start();
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("Rack[@resourceId=\"");
                queryStr.append(rackid);
                queryStr.append("\"].assets[@assetType=\"Rack\"]");
                queryStr.append("{@resourceId}");
                List<Entity> result =  m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
                return CollectionUtils.isEmpty(result)?"":result.get(0).getName();
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure fetching rack for rack location :" + rackid);
        } finally {
            rt.stop();
        }
        return null;
    }
	
	public List<Entity> getRackSwitchesFromRack(String resourceId, SOURCE useSource) 
        throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("Rack[@resourceId=\"");
				queryStr.append(resourceId);
				queryStr.append("\"].assets[@assetType=\"Network Equipment\"]"); 
				queryStr.append("{@resourceId,@label,@manufacturer,@serial}");
				queryStr.append("+.asset!NetworkDevice{@resourceId}");
				return m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			}
		} catch (Exception e) {
	        LOG.WARN(this, e, "Failure fetching switches for rack location :" + resourceId);
	    } finally {
	        rt.stop();
	    }
		return null;
	}
	
	public Set<String> getConnectedRackSwitches(String rackLocation, SOURCE useSource) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("Rack[@location=\"");
				queryStr.append(rackLocation);
				queryStr.append("\"].assets[@assetType=\"Network Equipment\"]"); 
				
				List<Entity> switchEntityList = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
				
				if (switchEntityList != null) {
					Set<String> rackSwitches = new HashSet<String>();
					for (Entity switchEntity: switchEntityList) {
						queryStr = new StringBuilder();
						queryStr.append("Asset[@resourceId=\"");
						queryStr.append(switchEntity.getName()+"\"].asset!NetworkDevice");
						List<Entity> networkDeviceList = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
						if (networkDeviceList != null && networkDeviceList.size() == 1){
							rackSwitches.add(switchEntity.getName());
						}
					}
					return rackSwitches;
				} else {
					throw new Exception("No switches with node server found for rack location: " + rackLocation);
				}
			}
		} catch (Exception e) {
	        LOG.WARN(this, e, "Failure fetching switches with node server for rack location :" + rackLocation);
	    } finally {
	        rt.stop();
	    }
		return null;
	}

	public String getSwitchForPort(String port, SOURCE useSource) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				ICMSEntity portEntity = getNetworkPort(port);
				if (null != portEntity) {
					StringBuilder queryStr = new StringBuilder();
					queryStr.append("NetworkPort[@resourceId=\"");
					queryStr.append(portEntity.getFieldValue("resourceId").toString()).append("\"].networkPorts!NetworkDevice.asset");
					List<Entity> switches = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
					if (switches != null) {
						if (switches.size() == 1) {
							return switches.get(0).getName();
						} else if (switches.size() > 1) {
							throw new Exception("Multiple switches found for port: " + port);
						}
					}
				}
			}
		} catch (Exception e) {
	        LOG.WARN(this, e, "Failure fetching switch for port :" + port);
	    } finally {
	        rt.stop();
	    }
		return null;
	}
	
	public String getSwitchLabelByMac(String mac, SOURCE useSource) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				LOG.INFO(this, String.format("get switch from cms for mac %s", mac));
				StringBuilder queryStr = new StringBuilder();
				String ifMacUpper = mac.toUpperCase();
				String ifMacLower = mac.toLowerCase();
				queryStr.append("NetworkPort[@macAddress in (\"" +ifMacLower+"\",\""+ifMacUpper+"\")]");
				CMSClientContext context = new CMSClientContext();
				context.setRetryCount(3);
				ICMSEntity portEntity =  m_cmsManager.getClient().getSingleEntity(queryStr.toString(), context);
				if (null != portEntity) {
					queryStr = new StringBuilder();
					queryStr.append("NetworkPort[@resourceId=\"");
					queryStr.append(portEntity.getFieldValue("resourceId").toString()).append("\"].networkPorts!NetworkDevice.asset");
					List<Entity> switches = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
					if (switches != null) {
						if (switches.size() == 1) {
							return switches.get(0).get("label");
						} else if (switches.size() > 1) {
							throw new Exception("Multiple switches found for mac: " + mac);
						}
					}
				}
			}
		} catch (Exception e) {
	        logCmsLookupFailure(CmsFailureSeverity.WARN, this, "Failure fetching switch for mac: " + mac, e);
	    } finally {
	        rt.stop();
	    }
		return null;
	}
	
	
	public String getPortLabelByMac(String mac, SOURCE useSource) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				LOG.INFO(this, String.format("get switch from cms for mac %s", mac));
				StringBuilder queryStr = new StringBuilder();
				String ifMacUpper = mac.toUpperCase();
				String ifMacLower = mac.toLowerCase();
				queryStr.append("NetworkPort[@macAddress in (\"" +ifMacLower+"\",\""+ifMacUpper+"\")]");
				CMSClientContext context = new CMSClientContext();
				context.setRetryCount(3);
				ICMSEntity portEntity =  m_cmsManager.getClient().getSingleEntity(queryStr.toString(), context);
				if (null != portEntity) {
					return portEntity.getFieldValue("label").toString();
				}
			}
		} catch (Exception e) {
	        logCmsLookupFailure(CmsFailureSeverity.WARN, this, "Failure fetching port label for mac: " + mac, e);
	    } finally {
	        rt.stop();
	    }
		return null;
	}
	

	public String getVlan(String nodePort, SOURCE useSource) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				ICMSEntity portEntity = getNetworkPort(nodePort);
				if (null != portEntity) {
					StringBuilder queryStr = new StringBuilder();
					queryStr.append("NetworkPort[@resourceId=\"");
					queryStr.append(portEntity.getFieldValue("resourceId").toString()).append("\"].networkPorts!Vlan");
					List<Entity> vlans = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
					if (vlans != null) {
						if (vlans.size() == 1) {
							return vlans.get(0).getName();
						} else if (vlans.size() > 1) {
							throw new Exception("Multiple vlans found for port: " + nodePort);
						}
					}
				}
				
			}
		} catch (Exception e) {
	        LOG.WARN(this, e, "Failure fetching switch for port :" + nodePort);
	    } finally {
	        rt.stop();
	    }
		return null;
		 
	}
	
	public List<Entity> getAllVlan(String nodePort, SOURCE useSource) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				ICMSEntity portEntity = getNetworkPort(nodePort);
				if (null != portEntity) {
					StringBuilder queryStr = new StringBuilder();
					queryStr.append("NetworkPort[@resourceId=\"");
					queryStr.append(portEntity.getFieldValue("resourceId").toString()).append("\"].networkPorts!Vlan");
					List<Entity> vlans = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
					if (vlans != null) {
						return vlans;
					}
				}
				
			}
		} catch (Exception e) {
	        LOG.WARN(this, e, "Failure fetching switch for port :" + nodePort);
	    } finally {
	        rt.stop();
	    }
		return null;
		 
	}
	
	public List<Entity> getAllVlans(String nodePort, SOURCE useSource) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				ICMSEntity portEntity = getNetworkPort(nodePort);
				if (null != portEntity) {
					StringBuilder queryStr = new StringBuilder();
					queryStr.append("NetworkPort[@resourceId=\"");
					queryStr.append(portEntity.getFieldValue("resourceId").toString()).append("\"].networkPorts!Vlan");
					return  m_cmsManager.getClient().search(queryStr.toString(), "resourceId");	
				}
			}
		} catch (Exception e) {
	        LOG.WARN(this, e, "Failure fetching switch for port :" + nodePort);
	    } finally {
	        rt.stop();
	    }
		return null;
		 
	}
	public String getNodeDevice(String assetSwitch, SOURCE useSource) throws Exception {
	    RollingTimer rt = Timers.RT_SEARCH.copy();
	    try {
	        rt.start();
	        if (useCMS(useSource)) {
	            StringBuilder queryStr = new StringBuilder();
	            queryStr.append("Asset[@resourceId=\"");
	            queryStr.append(StateServerUtil.getCMSId(assetSwitch));
	            queryStr.append("\"]");
	            queryStr.append(".asset!NetworkDevice");

	            List < Entity > networkDevices = m_cmsManager.getClient().search(queryStr.toString(),
	                "resourceId");
	            if (networkDevices != null) {
	                if (networkDevices.size() == 1) {
	                    return networkDevices.get(0).getName();
	                } else if (networkDevices.size() > 1) {
	                    throw new Exception("Multiple nodedevice found for switch: " + assetSwitch);
	                }
	            }
	        }
	    } catch (Exception e) {
	        LOG.WARN(this, e, "Failure fetching node device from DB for Switch :" + assetSwitch);
	    } finally {
	        rt.stop();
	    }
	    return null;
	}
	
	public EntityResult getAssetFromSerial(String serial, SOURCE useSource) throws Exception {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_ASSET.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("Asset[@serial=\"");
				queryStr.append(StateServerUtil.getCMSId(serial));
				queryStr.append("\"]");
				r.setMetadata("CMS-Query", queryStr.toString());
				
				List<Entity> assets = m_cmsManager.getClient().search(queryStr.toString(), 
                    "resourceId");
				if (assets != null) {
					if (assets.size() > 1) {
						throw new Exception("Multiple assets found for the same serial " + serial);
					} else if (assets.size() > 0){
						Entity asset = assets.get(0);
						r.setResult(asset);
						return r;
					}
				}
			}
		}finally {
			rt.stop();
		}
		return null;
	}
	
	
	public EntityResult getUnDisposedAssetFromSerial(String serial, SOURCE useSource) throws Exception {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_ASSET.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("Asset[@assetStatus!=\"DISPOSED\" and @serial=\"");
				queryStr.append(StateServerUtil.getCMSId(serial));
				queryStr.append("\"]");
				r.setMetadata("CMS-Query", queryStr.toString());
				
				List<Entity> assets = m_cmsManager.getClient().search(queryStr.toString(), 
                    "resourceId");
				if (assets != null) {
					if (assets.size() > 1) {
						throw new Exception("Multiple assets found for the same serial " + serial);
					} else {
						Entity asset = assets.get(0);
						r.setResult(asset);
						return r;
					}
				}
			}
		}finally {
			rt.stop();
		}
		return null;
	}

	public String getVmUuidByIp(String ip,SOURCE cmsSource)throws Exception{
        RollingTimer rt = Timers.RT_SEARCH.copy();
        try {
            rt.start();
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("Compute[@resourceId=\"" + ip + "\"]");
            if (useCMS(cmsSource)) {
                List<Entity> checkResult = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
                if (checkResult != null) {
                    return checkResult.get(0).get(StateConstants.UUID);
                }
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure fetching uuid for vm :" + ip);
        } finally {
            rt.stop();
        }
        return "";
    }

    public String getVmUuidByFqdn(String fqdn) throws Exception {
        RollingTimer rt = Timers.RT_SEARCH.copy();
        try {
            rt.start();
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("FQDN[@resourceId=\"");
            queryStr.append(fqdn);
            queryStr.append("\"].hostName!NodeServer.nodeServer!Compute{@uuid}");

            List<Entity> uuid = m_cmsManager.getClient().search(queryStr.toString(), "uuid");
            if (uuid != null) {
                return uuid.get(0).getName();
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure fetching uuid for vm :" + fqdn);
        } finally {
            rt.stop();
        }
        return null;
    }

	public String getVmUuid(String fqdn) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("FQDN[@resourceId=\"");
			queryStr.append(fqdn);
			queryStr.append("\"].hostName!NodeServer.nodeServer!AssetServer{@resourceId}");

			List<Entity> uuid = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if (uuid != null) {
				return uuid.get(0).getName();
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching uuid for vm :" + fqdn);
		} finally {
			rt.stop();
		}
		return null; 
	}
	
	public boolean hasApplication(String host) throws Exception {
		try {
			List<Entity> services = null;
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Compute[@label=\"");
			queryStr.append(host).append("\"]{@managedBy}");
			queryStr.append(".runsOn!ServiceInstance{@resourceId}");

			services = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if ((services == null) || (services.size() == 0)) {
				return false;
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure querying app info for host: " + host);
		}
		return true;
	}
	
	public String getHostDL(String host) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		List<String> dlList = new ArrayList<String>();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Compute[@label=\"");
			queryStr.append(host);
			queryStr.append("\"]{@managedBy}+.runsOn!ServiceInstance.serviceInstances!ApplicationService"
					+ ".(application.consumer.owner{@resourceId} && application.dedicatedTeam{@dl})");
			
			List<Entity> dlEntities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if (dlEntities != null) {
				Entity dlEntity = dlEntities.get(0);
				if (dlEntity.contains("resourceId")) {
					dlList.add(dlEntity.get("resourceId"));
				}
				if (dlEntity.contains("dl")) {
					String dl = dlEntity.get("dl");
					if (StringUtils.startsWith(dl, "[\"")) {
						dlList.add(dl.substring(2, dl.length()-2));
					} else {
						dlList.add(dl);
					}
				}	
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure fetching DL info for host :" + host);
		} finally {
			rt.stop();
		}
		if(dlList.size() > 0) {
			String str = dlList.toString();
			return str.substring(1, str.length()-1);
		}
		return null;
	}
	
	public String getAppDL(String app) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		List<String> dlList = new ArrayList<String>();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(app);
			queryStr.append(".application.consumer.owner{@resourceId}");
			List<Entity> ownerEntities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if (ownerEntities != null && ownerEntities.size() > 0) {
				Entity dlEntity = ownerEntities.get(0);
				dlList.add(dlEntity.get("resourceId"));
			}
			
			StringBuilder dlQueryStr = new StringBuilder();
			dlQueryStr.append(app);
			dlQueryStr.append(".application.dedicatedTeam{@resourceId,@dl}");
			List<Entity> dlEntities = m_cmsManager.getClient().search(dlQueryStr.toString(), "resourceId");
			if (dlEntities != null && dlEntities.size() > 0) {
				Entity dlEntity = dlEntities.get(0);
				String dl = dlEntity.get("dl");
				if (StringUtils.startsWith(dl, "[\"")) {
					dlList.add(dl.substring(2, dl.length()-2));
				} else if (StringUtils.startsWithIgnoreCase(dl, "[dl")) {
					dlList.add(dl.substring(1, dl.length()-1));
				} else {
					dlList.add(dl);
				}	
			}
			
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure fetching DL info for app :" + app);
		} finally {
			rt.stop();
		}
		if(dlList.size() > 0) {
			String str = dlList.toString();
			return str.substring(1, str.length()-1);
		}
		return null;
	}
	
	public String getAppJira(String app) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		String jira = null;
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(app);
			queryStr.append(".application.jira{@resourceId}");
			List<Entity> jiraEntities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if (jiraEntities != null && jiraEntities.size() > 0) {
				jira = jiraEntities.get(0).getName();
			}
			
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure fetching Jira info for app :" + app);
		} finally {
			rt.stop();
		}
		return jira;
	}
	
	public String getRackAssets(String query) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		List<String> assetList = new ArrayList<String>();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(query);
			
			List<Entity> dlEntities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if (dlEntities != null) {
				for (Entity asset : dlEntities) {
					assetList.add(asset.getName());
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure executing cmsquery :" + query);
		} finally {
			rt.stop();
		}
		if(assetList.size() > 0) {
			String str = assetList.toString();
			return str.substring(1, str.length()-1);
		}
		return null;
	}
	
	public String getChassisAssets(String query) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		List<String> assetList = new ArrayList<String>();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(query);
			
			List<Entity> dlEntities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if (dlEntities != null) {
				for (Entity asset : dlEntities) {
					if(!assetList.contains(asset.getName())) {
						assetList.add(asset.getName());
					}
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure executing cmsquery :" + query);
		} finally {
			rt.stop();
		}
		if(assetList.size() > 0) {
			String str = assetList.toString();
			return str.substring(1, str.length()-1);
		}
		return null;
	}
	
	public Entity getAppUserData(String app) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		Entity udata = new Entity(Entity.CMS_SERVICE, "userdata", "userdata");
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(app);
			queryStr.append("{@managedBy,@userData}.application.belongTo!AltusApplicationMetadata.admins{@loginName}");
			String response = NetworkUtil.performCMS(queryStr.toString(), null, OpType.GET, null,
					null, null, null, MetricConstants.CMS_BATCHQUERY_TIMEOUT, true, null, null);
			
			JSONObject resp = null;
			if (!StringUtils.isBlank(response)) {
				resp = JSONObject.fromObject(response);
			}
			JSONArray jsonArr = resp.getJSONArray("result");
			if (jsonArr.size() > 0) {
				JSONObject result = jsonArr.getJSONObject(0);
				String managedBy = null;
				String authRoles = null;
				List<String> adminlist = new ArrayList<String>();
				
				if (result.containsKey("managedBy")) {
					managedBy = result.getString("managedBy");
				}
				JSONObject userdata = null;
				if (result.containsKey("userData")) {
					userdata = result.getJSONObject("userData");
				}
				if (userdata != null) {
					if (userdata.containsKey("authRoles")) {
						String users = userdata.getString("authRoles");
						if (StringUtils.isNotBlank(users)) {
							String userlist = users.replaceAll("\"", "");
							authRoles = userlist.substring(1, userlist.length() - 1);
							String[] ulist = authRoles.split("[\\s,;]+");
							for (String str : ulist) {
								str = str.trim();
								adminlist.add(str);
							}
						}
					}
				}
				
				JSONObject application = null;
				if (result.containsKey("application")) {
					application = result.getJSONObject("application");
				}
				if (application != null) {
					if (application.containsKey("belongTo!AltusApplicationMetadata")) {
						JSONArray metadata = application.getJSONArray("belongTo!AltusApplicationMetadata");
						JSONObject mdata = metadata.getJSONObject(0);
						if (mdata.containsKey("admins")) {
							JSONArray admins = mdata.getJSONArray("admins");
							for (int i=0; i < admins.size(); i++) {
								String user = admins.getJSONObject(i).getString("loginName");
								if (!adminlist.contains(user)) {
									adminlist.add(user);
								}
							}
						}	
					}
				}

				String admins = null;
				if (adminlist.size() > 0) {
					String alist = adminlist.toString();
					admins = alist.substring(1, alist.length() - 1);
				}
				
				udata.set("managedBy", managedBy);
				udata.set("authRoles", admins);
			}
			
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure fetching userdata info for app :" + app);
		} finally {
			rt.stop();
		}
		
		return udata;
	}
	
	public String getZstoreEndpoint(String fqdn) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		String endpoint = null;
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Compute[@label=\"");
			queryStr.append(fqdn).append("\"].runsOn!ServiceInstance.serviceInstances!ApplicationService{@resourceId,@userData}");
			
			String response = NetworkUtil.performCMS(queryStr.toString(), null, OpType.GET, null,
					null, null, null, MetricConstants.CMS_BATCHQUERY_TIMEOUT, true, null, null);

			JSONObject resp = null;
			if (!StringUtils.isBlank(response)) {
				resp = JSONObject.fromObject(response);
				JSONArray jsonArr = resp.getJSONArray("result");
				if (jsonArr.size() > 0) {
					JSONObject result = jsonArr.getJSONObject(0);
					JSONObject userdata = null;
					if (result.containsKey("userData")) {
						userdata = result.getJSONObject("userData");
					}
					if (userdata != null) {
						if (userdata.containsKey("zccEndpoint")) {
							endpoint = userdata.getString("zccEndpoint");
						}
					}
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure fetching endpoint for host :" + fqdn);
		} finally {
			rt.stop();
		}
		return endpoint;
	}
	
	public String getHostArchitecture(String fqdn) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		String architecture = null;
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Compute[@label=\"");
			queryStr.append(fqdn).append("\"].runsOn!ServiceInstance.serviceInstances!ApplicationService{@resourceId,@architecture}");
			
			String response = NetworkUtil.performCMS(queryStr.toString(), null, OpType.GET, null,
					null, null, null, MetricConstants.CMS_BATCHQUERY_TIMEOUT, true, null, null);

			JSONObject resp = null;
			if (!StringUtils.isBlank(response)) {
				resp = JSONObject.fromObject(response);
				JSONArray jsonArr = resp.getJSONArray("result");
				if (jsonArr.size() > 0) {
					JSONObject result = jsonArr.getJSONObject(0);
					if (result.containsKey("architecture")) {
						architecture = result.getString("architecture");
					}
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure fetching architecture for host :" + fqdn);
		} finally {
			rt.stop();
		}
		return architecture;
	}
	
	public boolean isViEligible(String ip) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		String architecture = null;
		String managedBy = null;
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Compute[@resourceId=\"");
			queryStr.append(ip).append("\"].runsOn!ServiceInstance.serviceInstances!ApplicationService{@resourceId,@managedBy,@architecture}");
			
			String response = NetworkUtil.performCMS(queryStr.toString(), null, OpType.GET, null,
					null, null, null, MetricConstants.CMS_BATCHQUERY_TIMEOUT, true, null, null);

			JSONObject resp = null;
			if (!StringUtils.isBlank(response)) {
				resp = JSONObject.fromObject(response);
				JSONArray jsonArr = resp.getJSONArray("result");
				if (jsonArr.size() > 0) {
					JSONObject result = jsonArr.getJSONObject(0);
					if (result.containsKey("architecture")) {
						architecture = result.getString("architecture");
					}
					if (result.containsKey("managedBy")) {
						managedBy = result.getString("managedBy");
					}
					if (StringUtils.equals(architecture, "r1") && StringUtils.equals(managedBy, StateConstants.MANAGEDBY_PaaS)) {
						return true;
					}
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure fetching managedby and architecture for host :" + ip);
		} finally {
			rt.stop();
		}
		return false;
	}
	
	public String getVclusterDL(String vcluster) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		List<String> dlList = new ArrayList<String>();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(vcluster);
			queryStr.append(".resourceClusters!ApplicationService{@resourceId}.escalation{@resourceId,@teamDL}");
			/*//Replace it with query below: pending on TMTOOLS-5678
			queryStr.append(".resourceClusters!ApplicationService{@resourceId}"
					+ ".(application.consumer.owner{@resourceId} && application.dedicatedTeam{@dl})");*/

			List<Entity> dlEntities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if (dlEntities != null) {
				for (Entity dlEntity : dlEntities) {
					if (!dlList.contains(dlEntity.get("userid"))) {
						dlList.add(dlEntity.get("userid"));
					}
					if (!dlList.contains(dlEntity.get("teamdl"))) {
						dlList.add(dlEntity.get("teamdl"));
					}
				}	
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure fetching DL info for vcluster :" + vcluster);
		} finally {
			rt.stop();
		}
		if(dlList.size() > 0) {
			String str = dlList.toString();
			return str.substring(1, str.length()-1);
		}
		return null;
	}

	public String getVmFqdn(String uuid) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("AssetServer[@resourceId=\"Uuid-");
			queryStr.append(uuid);
			queryStr.append("\"].nodeServer.hostName{@fqdn}");

			List<Entity> fqdn = m_cmsManager.getClient().search(queryStr.toString(), "fqdn");
			if (fqdn != null) {
				return fqdn.get(0).getName();
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching fqdn for vm :" + uuid);
		} finally {
			rt.stop();
		}
		return null;
	}

	public Entity getAppData(String appsvc) {
		EntityResult r = new EntityResult();
		Entity adata = new Entity(Entity.CMS_SERVICE, "appdata", "appdata");
		RollingTimer rt = Timers.RT_VMS.copy();
		try {
			rt.start();
			List<Entity> apps = null;

			StringBuilder queryStr = new StringBuilder();
			queryStr.append("ApplicationService[@resourceId=\"").append(appsvc).append("\"]");
			queryStr.append("{@resourceId,@tier,@paasRealm}");
			r.setMetadata("CMS-Query", queryStr.toString());

			apps = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if (apps != null) {
				Entity e = apps.get(0);
				adata.set("tier", e.get("tier"));
				adata.set("env",e.get("paasRealm"));
				return adata;
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure querying app data for appsvc: " + appsvc);
		} finally {
			rt.stop();
		}
		return null;
	}
	
	public EntityResult getAppInstances(String appsvc) {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_VMS.copy();
		try {
			rt.start();
			List<Entity> serviceInstances = null;

			StringBuilder queryStr = new StringBuilder();
			queryStr.append("ApplicationService[@resourceId=\"").append(appsvc).append("\"]");
			queryStr.append(".serviceInstances.runsOn.nodeServer{@label,@adminStatus}");
			r.setMetadata("CMS-Query", queryStr.toString());

			serviceInstances = m_cmsManager.getClient().searchAll(queryStr.toString());
			if (serviceInstances != null && serviceInstances.size() > 0) {
				r.setResult(serviceInstances);
				return r;
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure querying service instances for appsvc: " + appsvc);
		} finally {
			rt.stop();
		}
		return null;
	}
	
	public EntityResult getAppInstancesNew(String appsvc) {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_VMS.copy();
		try {
			rt.start();
			List<Entity> serviceInstances = null;

			StringBuilder queryStr = new StringBuilder();
			queryStr.append("ApplicationService[@resourceId=\"").append(appsvc).append("\"]");
			queryStr.append(".serviceInstances{@label}.runsOn.nodeServer{@label,@assetStatus,@adminStatus}");
			r.setMetadata("CMS-Query", queryStr.toString());

			serviceInstances = m_cmsManager.getClient().searchAll(queryStr.toString());
			if (serviceInstances != null && serviceInstances.size() > 0) {
				r.setResult(serviceInstances);
				return r;
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure querying service instances for appsvc: " + appsvc);
		} finally {
			rt.stop();
		}
		return null;
	}
	
	public HashMap<String, String> getInstancesLbStatus(String appsvc) {
		HashMap<String, String> lbStatusMap = new HashMap<String, String>();
		RollingTimer rt = Timers.RT_VMS.copy();
		try {
			rt.start();
			List<Entity> serviceInstances = null;

			StringBuilder queryStr = new StringBuilder();
			queryStr.append("ApplicationService[@resourceId=\"").append(appsvc).append("\"]");
			queryStr.append(".serviceInstances{@label}.lbMemberOfs{@label,@opsState}");
			
			String response = NetworkUtil.performCMS(queryStr.toString(), null, OpType.GET, null,
					null, null, null, MetricConstants.CMS_BATCHQUERY_TIMEOUT, true, null, null);

			JSONObject resp = null;
			if (!StringUtils.isBlank(response)) {
				resp = JSONObject.fromObject(response);
				JSONArray lbArr = resp.getJSONArray("result");
				if (lbArr.size() > 0) {
					for (int i = 0; i < lbArr.size(); i++) {
						try {
							JSONObject slb = lbArr.getJSONObject(i);
							String si = slb.getString("_oid");
							JSONArray sublbArr = slb.getJSONArray("lbMemberOfs");
							String lbstatus = "up";
							if (sublbArr.size() > 0) {
								for (int j = 0; j < sublbArr.size(); j++) {
									JSONObject s = sublbArr.getJSONObject(j);
									String memLabel = s.getString("label");
									String status = s.getString("opsState");
									if (!StringUtils.equalsIgnoreCase(status, "up")) {
										lbstatus = status;
										break;
									}
								}
								lbStatusMap.put(si, lbstatus);
							}
						} catch (Exception e) {
							LOG.ERROR(this, e, "Failure querying LB status of a service instance from " + appsvc);
						}
					}
				}
			}
			
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure querying service instances LB status for appsvc: " + appsvc);
		} finally {
			rt.stop();
		}
		return lbStatusMap;
	}
	
	public EntityResult getWarmCacheAssets() {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_ASSETS.copy();
		try {
			rt.start();
			List<Entity> assets = null;
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@capacityState=\"WarmCache\"and@assetType=\"Server\"]{*}");
			queryStr.append("+.allocatedCache{@resourceId}");
			r.setMetadata("CMS-Query", queryStr.toString());

			assets = m_cmsManager.getClient().searchAll(queryStr.toString());
			if (assets != null && assets.size() > 0) {
				r.setResult(assets);
				return r;
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying assets in warm cache.");
		} finally {
			rt.stop();
		}
		return null;
	}

	public EntityResult getColdCacheAssets() {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_ASSETS.copy();
		try {
			rt.start();
			List<Entity> assets = null;
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@capacityState=\"ColdCache\"and@assetType=\"Server\"]{*}");
			queryStr.append("+.allocatedCache{@resourceId}");
			r.setMetadata("CMS-Query", queryStr.toString());

			assets = m_cmsManager.getClient().searchAll(queryStr.toString());
			if (assets != null && assets.size() > 0) {
				r.setResult(assets);
				return r;
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying assets in cold cache.");
		} finally {
			rt.stop();
		}
		return null;
	}

	public List<String> getC3Hypervisors(String az) {
		RollingTimer rt = Timers.RT_VMS.copy();
		try {
			rt.start();
			List<Entity> serviceInstances = null;
			List<String> hosts = new ArrayList<String>();

			StringBuilder queryStr = new StringBuilder();
			queryStr.append("AvailabilityZone[@resourceId=\"").append(az).append("\"]");
			queryStr.append(".availabilityZone!VCluster.computes{@resourceId,@label}");
			queryStr.append(".runsOn!ServiceInstance.serviceInstances!ApplicationService[@nugget=\"c3novacompute\"]");
			
			serviceInstances = m_cmsManager.getClient().searchAll(queryStr.toString());
			for(Entity instance : serviceInstances) {
				String fqdn = instance.get("label");
				String host = fqdn.substring(0, fqdn.indexOf("."));
				if(!hosts.contains(host)) {
 					hosts.add(host);
 				}
			}
			LOG.INFO(this, "Total C3 Hypervisors from CMS query: " + hosts.size());
			return hosts;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying hosts from az: " + az);
		} finally {
			rt.stop();
		}
		return null;
	}
	
	public HashMap<String, HashMap<String, String>> getHostsKernel() {
		HashMap<String, HashMap<String, String>> hostKernelMap = new HashMap<String, HashMap<String, String>>();
		RollingTimer rt = Timers.RT_VMS.copy();
		try {
			rt.start();
			List<Entity> computes = null;

			StringBuilder queryStr = new StringBuilder();
			queryStr.append("ApplicationService[@nugget=\"c3novacompute\"]");
			queryStr.append(".resourceClusters.computes{@label}");
			queryStr.append(".nodeServer.osProfileInstance{@kernel,@osversion}");
			queryStr.append(".osProfileInstance!NodeServer.nodeServer!AssetServer.configuredTo{@resourceId}");
			
			computes = m_cmsManager.getClient().searchAll(queryStr.toString());
			for (Entity compute : computes) {
				if(StringUtils.equalsIgnoreCase(compute.get("kernel"), "unknown")) {
					if(!PatchingDao.blacklisted(compute.get("label"))) {
 						PatchingDao.blacklistHost(compute.get("label"), "Kernel and osversion are unknown in CMS");
 					}
					continue;
				}
				HashMap<String, String> kernelInfo = new HashMap<String, String>();
				String kernelCms = compute.get("kernel");
				String kernel = null;
 				try {
 					kernel = kernelCms.substring(kernelCms.indexOf("Linux ")+6, kernelCms.indexOf("-generic")).replaceAll("[.-]", "");
 				} catch (Exception e) {
 					LOG.INFO(this, "---------EXCEPTION for host: " + compute.get("label") + " - " + kernelCms + " - " + e.getMessage());
 					continue;
 				}
 				kernelInfo.put("kernel", kernel);
				kernelInfo.put("osversion", compute.get("osversion"));
				kernelInfo.put("sku", compute.get("resourceId"));
				String fqdn = compute.get("label");
				String host = fqdn.substring(0, fqdn.indexOf("."));
				hostKernelMap.put(host, kernelInfo);
			}
			LOG.INFO(this, "hostKernelMap size (includes HVs from all AZs): " + hostKernelMap.size());
			return hostKernelMap;			
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure querying kernel information for C3 hosts");
		} finally {
			rt.stop();
		}
		return null;
	}
	
	public EntityResult getRackFromLocation(String rackLocation, SOURCE useSource) throws Exception {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_RACK.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("Rack[@location=\"");
				queryStr.append(StateServerUtil.getCMSId(rackLocation));
				queryStr.append("\"]");
				r.setMetadata("CMS-Query", queryStr.toString());
				
				List<Entity> racks = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
				if (racks != null) {
					if ( racks.size() > 1) {
						throw new Exception("Multiple racks found for the same locationcode " + rackLocation);
					} else {
						Entity rack = racks.get(0);
						r.setResult(rack);
						return r;
					}
				}
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching rack from DB for locationcode : " + rackLocation);
		} finally {
			rt.stop();
		}
		return null;
	}
	
	public String getRackRoom(String assetId, SOURCE useSource) throws Exception {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_RACK.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("Asset[@resourceId=\"");
				queryStr.append(assetId).append("\"].assets!Rack{@resourceId}.racks!Row{@resourceId}.rows!Room{@resourceId}");
				LOG.DEBUG(this, "[CMS query]" + queryStr);
				r.setMetadata("CMS-Query", queryStr.toString());
				List<Entity> rooms = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
				
				if (rooms != null) {
					String room = rooms.get(0).get("rackroom");
					return room;
				}
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching rack room from DB for asset : " + assetId);
		} finally {
			rt.stop();
		}
		return null;
	}
	
	public Entity getNodeDeviceBySwitch(String swtichName, SOURCE useSource) {
		Entity nodeDevice = null;
        EntityResult r = new EntityResult();
        try{
	        if (useCMS(useSource)) {
	            StringBuilder queryStr = new StringBuilder();
	            queryStr.append("Asset[@resourceId=\"");
	            queryStr.append(StateServerUtil.getCMSId(swtichName));
	            queryStr.append("\"]");
	            queryStr.append(".asset!NetworkDevice");
	            r.setMetadata("CMS-Query", queryStr.toString());
	            
	            List<Entity> networkDevices = m_cmsManager.getClient().search(queryStr.toString(),
                	"resourceId");
	            if ((networkDevices != null) && (networkDevices.size() > 0 )) {
	                nodeDevice =  networkDevices.get(0);
	            }
	        }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure fetching node device from DB for: " + swtichName);
        }
        return nodeDevice;
    }
	
	public boolean isNative(String vlan, SOURCE useSource) {
		Entity evlan = null;
        EntityResult r = new EntityResult();
        try{
	        if (useCMS(useSource)) {
	            StringBuilder queryStr = new StringBuilder();
	            queryStr.append("Vlan[@resourceId=\"");
	            queryStr.append(vlan);
	            queryStr.append("\"]");
	            r.setMetadata("CMS-Query", queryStr.toString());
	            
	            List<Entity> vlans = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
	            if ((vlans != null) && (vlans.size() > 0)) {
	                evlan =  vlans.get(0);
	            } 
	            
	            if (StringUtils.equals(evlan.get("vlanNumber"), "1")) {
	            	return true;
	            }
	        }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure fetching vlan number from CMS for: " + vlan);
        }
        return false;
    }
    
    public Entity getBridgeGroupByNodeDevice(String nodeDeviceIp, SOURCE useSource) {
        Entity bridgeGroup = null;
        EntityResult r = new EntityResult();
        try {
        	 if (useCMS(useSource)) {
 	            StringBuilder queryStr = new StringBuilder();
 	            queryStr.append("NetworkDevice[@resourceId=\"");
 	            queryStr.append(StateServerUtil.getCMSId(nodeDeviceIp));
 	            queryStr.append("\"]");
 	            queryStr.append(".networkDevices!BridgeGroup");
 	            r.setMetadata("CMS-Query", queryStr.toString());
 	            
 	            List<Entity> bridgeGroups = m_cmsManager.getClient().search(queryStr.toString(),
                 	"resourceId");
 	            if ((bridgeGroups != null) && (bridgeGroups.size() > 0 )) {
 	                bridgeGroup =  bridgeGroups.get(0);
 	            }
 	        }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure fetching bridge group from DB for node device: " + nodeDeviceIp);
        }
        return bridgeGroup;
    }
    
    public EntityResult getVlanFromBridgeGroup(String bridgeGroup, SOURCE useSource) {
    	EntityResult r = new EntityResult();
    	try {
    		if (useCMS(useSource)) {
    			StringBuilder queryStr = new StringBuilder();
    			queryStr.append("BridgeGroup[@resourceId=\"");
    			queryStr.append(StateServerUtil.getCMSId(bridgeGroup));
    			queryStr.append("\"]");
    			queryStr.append(".vlans");

    			r.setMetadata("CMS-Query", queryStr.toString());

    			List < Entity > vlans = m_cmsManager.getClient().search(queryStr.toString(),
    				"resourceId");
    			if ((vlans != null) && (vlans.size() > 0)) {
    				r.setResult(vlans);
    			}
    		}
    	} catch (Exception e) {
    		LOG.WARN(this, e, "Failure fetching vlan from DB for bridge group: " + bridgeGroup);
    	}
    	return r;
    }
    
    public EntityResult getSubnetFromvLan(String vlan, SOURCE useSource) {
    	EntityResult r = new EntityResult();
    	try {
    		if (useCMS(useSource)) {
    			StringBuilder queryStr = new StringBuilder();
    			queryStr.append("Vlan[@resourceId=\"");
    			queryStr.append(StateServerUtil.getCMSId(vlan));
    			queryStr.append("\"]");
    			queryStr.append(".subnets");

    			r.setMetadata("CMS-Query", queryStr.toString());

    			List < Entity > subnets = m_cmsManager.getClient().search(queryStr.toString(),
    				"resourceId");
    			if ((subnets != null) && (subnets.size() > 0)) {
    				r.setResult(subnets);
    			}
    		}
    	} catch (Exception e) {
    		LOG.WARN(this, e, "Failure fetching subnet from DB for vlan: " + vlan);
    	}
    	return r;
    }
    
    public EntityResult getSubnetFromSwitch(String switchIp, SOURCE useSource) {
    	EntityResult r = new EntityResult();
    	try {
    		if (useCMS(useSource)) {
    			StringBuilder queryStr = new StringBuilder();
    			queryStr.append("NetworkDevice[@resourceId=\"");
    			queryStr.append(switchIp);
    			queryStr.append("\"]");
    			queryStr.append(".networkDevices!BridgeGroup.vlans.subnets{@resourceId}");

    			r.setMetadata("CMS-Query", queryStr.toString());

    			List < Entity > subnets = m_cmsManager.getClient().search(queryStr.toString(),
    				"resourceId");
    			if ((subnets != null) && (subnets.size() > 0)) {
    				r.setResult(subnets);
    			}
    		}
    	} catch (Exception e) {
    		LOG.WARN(this, e, "Failure fetching subnet from DB for switch: " + switchIp);
    	}
    	return r;
    }

    public List<Entity> getSubnetsFromAllSwitches(SOURCE useSource) {
    	RollingTimer rt = Timers.RT_SEARCH.copy();
    	try {
    		rt.start();
    		if (useCMS(useSource)) {
    			StringBuilder queryStr = new StringBuilder();
                queryStr.append("NetworkDevice[@switchLabel!=\"\"]{@switchLabel}.networkDevices!BridgeGroup.vlans.subnets[@resourceId!=\"\"]{@resourceId}");
    			return m_cmsManager.getClient().searchAll(queryStr.toString());
    		}
    	} catch (Exception e) {
    		LOG.WARN(this, e, "Failure fetching subnets from all switches");
    	} finally {
    		rt.stop();
    	}
    	return null;
    }
    
    public List<Entity> getAllSubnetsFromvLan(String vlan, SOURCE useSource) {
    	EntityResult r = new EntityResult();
    	try {
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("Vlan[@resourceId=\"");
                queryStr.append(StateServerUtil.getCMSId(vlan));
                queryStr.append("\"]");
                queryStr.append(".subnets");
    
                r.setMetadata("CMS-Query", queryStr.toString());
            
                return m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
		    }
    	} catch (Exception e) {
    		LOG.WARN(this,e, "Failure fetching subnet from DB for vlan: " + vlan);
    	}
    	return null;
    }
    
    
    public List<Entity> getRnpciRacks(SOURCE useSource) {
    	EntityResult r = new EntityResult();
    	try {
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("VPC[@resourceId=\"RNPCI\"].vpc!Environment.environment!Compute.nodeServer.nodeServer!AssetServer.managementServer.nodeServer!AssetServer.asset.assets!Rack<@resourceId>{@resourceId}");    
                r.setMetadata("CMS-Query", queryStr.toString());
            
                return m_cmsManager.getClient().searchAll(queryStr.toString(),
                    "resourceId");
		    }
    	} catch (Exception e) {
    		LOG.WARN(this,e, "Failure fetching RNPCI racks");
    	}
    	return null;
    }
    
    
    public String getVPC(String assetId) {
    	EntityResult r = new EntityResult();
    	try {           
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("VPC{@resourceId}.vpc!Environment.environment!Compute.nodeServer.nodeServer!AssetServer.managementServer.nodeServer!AssetServer.asset[@resourceId=\""+assetId+"\"]");    
            r.setMetadata("CMS-Query", queryStr.toString());                        
            List<Entity> vpcs = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
            if (vpcs!=null && vpcs.size()>0) {
                return vpcs.get(0).getName();                
            }
    	} catch (Exception e) {
    		LOG.WARN(this,e, "Failure fetching VPC for "+assetId);
    	}
    	return null;
    }
    
    public Entity getProvisionableSubnetfromVlan(String vlan, SOURCE useSource) {
    	EntityResult r = new EntityResult();
    	try {
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("Vlan[@resourceId=\"");
                queryStr.append(StateServerUtil.getCMSId(vlan));
                queryStr.append("\"]");
                queryStr.append(".subnets");
                r.setMetadata("CMS-Query", queryStr.toString());
                
                List<Entity> subnets = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
                if ((subnets != null) && (subnets.size() > 0)) {
                    for(Entity subnet : subnets) {
                        SubnetUtils utils = new SubnetUtils(subnet.getName());
                        if (utils.getInfo().getAddressCount() >= PaasContext.getIntProperty("min.usable.ips", 254)) {
                            return subnet;
                        }
                    }
                    return null;
                }
		    }
    	} catch (Exception e) {
    		LOG.WARN(this,e, "Failure fetching subnet from DB for vlan: " + vlan);
    	}
    	return null;
    }
    
    public List<Entity> getAllSubnetsfromVlan(String vlan, SOURCE useSource) {
    	EntityResult r = new EntityResult();
    	try {
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("Vlan[@resourceId=\"");
                queryStr.append(StateServerUtil.getCMSId(vlan));
                queryStr.append("\"]");
                queryStr.append(".subnets");
                r.setMetadata("CMS-Query", queryStr.toString());
                
                List<Entity> subnets = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
                return subnets;
		    }
    	} catch (Exception e) {
    		LOG.WARN(this,e, "Failure fetching subnet from DB for vlan: " + vlan);
    	}
    	return null;
    }
    
	public List<Entity> getProvisionableSubnetsfromVlan(String vlan, SOURCE useSource) {
		EntityResult r = new EntityResult();
		try {
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("Vlan[@resourceId=\"");
				queryStr.append(StateServerUtil.getCMSId(vlan));
				queryStr.append("\"]");
				queryStr.append(".subnets");
				r.setMetadata("CMS-Query", queryStr.toString());
				List<Entity> subnets = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
				
//				List<Entity> res = new ArrayList<Entity>();
//				if ((subnets != null) && (subnets.size() > 0)) {
//					for (Entity subnet : subnets) {
//						SubnetUtils utils = new SubnetUtils(subnet.getName());
//						
//						if (utils.getInfo().getAddressCount() >= PaasContext.getIntProperty("min.usable.ips", 254))
//							res.add(subnet);
//					}
//					return res;
//				}
				return subnets;
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching subnet from DB for vlan: " + vlan);
		}
		return null;
	}
    
    public List<Entity> getPortFromInterface(String interfaceId, SOURCE useSource) {
        EntityResult r = new EntityResult();
        RollingTimer rt = Timers.RT_SEARCH.copy();
        try {
            rt.start();
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("AssetServer");
                queryStr.append(".networkControllers[@resourceId=\"");
                queryStr.append(StateServerUtil.getCMSId(interfaceId));
                queryStr.append("\"]");
                queryStr.append(".port");
                r.setMetadata("CMS-Query", queryStr.toString());
                
                return m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
                
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure fetching port ODB for interface : " + interfaceId);
        } finally {
        	rt.stop();
        }
        return null;
    }

	public List<Entity> getPortAndDeviceFromInterface(String interfaceId, SOURCE useSource) {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("AssetServer");
				queryStr.append(".networkControllers[@resourceId=\"");
				queryStr.append(StateServerUtil.getCMSId(interfaceId));
				queryStr.append("\"]");
				queryStr.append(
						".port{@resourceId,@nativeVlan,@label}.networkPorts!NetworkDevice{@switchLabel}.fqdn{@fqdn}");
				r.setMetadata("CMS-Query", queryStr.toString());

				return m_cmsManager.getClient().search(queryStr.toString(), "resourceId");

			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching port ODB for interface : " + interfaceId);
		} finally {
			rt.stop();
		}
		return null;
	}
    
    public Entity getvLanFromInterface(String interfaceId, SOURCE useSource) {
        Entity vlan = null;
        EntityResult r = new EntityResult();
        RollingTimer rt = Timers.RT_SEARCH.copy();
        try {
            rt.start();
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("AssetServer");
                queryStr.append(".networkControllers[@resourceId=\"");
                queryStr.append(StateServerUtil.getCMSId(interfaceId));
                queryStr.append("\"]");
                queryStr.append(".port");
                queryStr.append(".networkPorts!Vlan");
                r.setMetadata("CMS-QUERY", queryStr.toString());
                
                List < Entity > vlans = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
                if (vlans != null) {
                	if(vlans.size() > 0) {
                		for (Entity vl : vlans) {
                            if (vl.contains("vlanNumber") && (Integer.valueOf(vl.get("vlanNumber")).equals(1) || Integer.valueOf(vl.get("vlanNumber")).equals(2))) {
                			    vlan = vl;
                			    break;
                			}
                		}
                		if (vlan == null) {
                			LOG.ERROR(this, "Multiple vlans found for this mac and doesnt have native vlan : " + interfaceId);
                		}
                	} else {
                		vlan = vlans.get(0);
                	}
                }
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure fetching vlan ODB for interface : " + interfaceId);
        } finally {
        	rt.stop();
        }
        return vlan;
    }

	public List<Entity> getAllVlansFromInterface(String interfaceId, SOURCE useSource) {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("AssetServer");
				queryStr.append(".networkControllers[@resourceId=\"");
				queryStr.append(StateServerUtil.getCMSId(interfaceId));
				queryStr.append("\"]");
				queryStr.append(".port");
				queryStr.append(".networkPorts!Vlan");
				r.setMetadata("CMS-QUERY", queryStr.toString());

				return m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching vlan ODB for interface : " + interfaceId);
		} finally {
			rt.stop();
		}
		return null;
	}

    public EntityResult resourceGroups() {
        EntityResult r = new EntityResult();
        RollingTimer rt = Timers.RT_RESOURCEGROUP.copy();
        try {
            rt.start();
            List<Entity> entities;
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("ResourceGroup[@resourceOwner=\"");
            queryStr.append(PaasContext.getProperty("cms.reparo.username")).append("\"]");
            entities = m_cmsManager.getClient().search(queryStr.toString(),
                "resourceId");
            if (entities != null && entities.size() > 0) {
                List<Entity> filtered = new ArrayList<Entity>(entities.size());
                for (Entity e : entities) {
                    StringBuilder nodeServerQuery = new StringBuilder();
                    nodeServerQuery.append("NodeServer[@parentResourceGroup=\"");
                    nodeServerQuery.append(e.getName()).append("\"]");
                    List<Entity> nodeServerEntities = m_cmsManager.getClient().search(nodeServerQuery.toString(),
                        "resourceId");
                    e.addChildren("resources", nodeServerEntities);
                    filtered.add(e);
                }
                r.setResult(filtered);
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure fetching resourceGroups");
        } finally {
            rt.stop();
        }
        return r;
    }

    public String getNodeServer(String asset, SOURCE useSource) throws Exception {
        RollingTimer rt = Timers.RT_NODESERVER.copy();
        try {
            rt.start();
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("Asset[@resourceId=\"");
                queryStr.append(StateServerUtil.getCMSId(asset));
                queryStr.append("\"]");
                queryStr.append(".asset!AssetServer[@type=\"bm\"].nodeServer");
                List < Entity > nodeservers = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
                if (nodeservers != null) {
                    if (nodeservers.size() == 1) {
                        return nodeservers.get(0).getName();
                    } else if (nodeservers.size() > 1) {
                        throw new Exception("Multiple nodeservers found for asset:" + asset);
                    }
                }
            }
        } catch (Exception e) {
            LOG.WARN(e.getMessage(), "Failure fetching nodeserver for asset: " + asset);
        } finally {
            rt.stop();
        }
        return null;
    }
    
    
    public String getNodeServerFQDN(String asset) throws Exception {
        RollingTimer rt = Timers.RT_NODESERVER.copy();
        try {
            rt.start();           
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("Asset[@resourceId=\"");
            queryStr.append(StateServerUtil.getCMSId(asset));
            queryStr.append("\"]");
            queryStr.append(".asset!AssetServer[@type=\"bm\"].nodeServer{@label}");
            List < Entity > nodeservers = m_cmsManager.getClient().search(queryStr.toString(),
                "label");
            if (nodeservers != null) {
            	return nodeservers.get(0).getName(); 
            }
        
        } catch (Exception e) {
            LOG.WARN(e.getMessage(), "Failure fetching getNodeServerFQDN for asset: " + asset);
        } finally {
            rt.stop();
        }
        return null;
    }
    

	public String getAssetFd(String assetid, SOURCE useSource) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("Asset[@resourceId=\"");
	            queryStr.append(assetid);
	            queryStr.append("\"]");
	            queryStr.append(".asset!AssetServer{@resourceId, @faultDomain}");
	            
	            ICMSEntity entity = m_cmsManager.getClient().getSingleEntity(queryStr.toString(), new CMSClientContext());
	            if (entity != null) {
	            	return (String)(entity.getFieldValue("faultDomain"));
	            }
			}
		} catch (Exception e) {
			logCmsLookupFailure(CmsFailureSeverity.ERROR, this, "Failure fetching faultdomain for asset: " + assetid, e);
		} finally {
			rt.stop();
		}
		return null;
	}
	
	public String[] getAssetServerHealthStatusAuditFromCMS(String assetId, String value){
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try{
          StringBuilder queryStr = new StringBuilder();
          queryStr.append("Asset[@resourceId=\""+assetId+"\"].asset!AssetServer{@resourceId, @_oid}");
          List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(),
            "resourceId");
    	
	      if (entities != null) {
	          for (Entity entity : entities) {
	          	String oid = entity.get("_oid");
	          	String audit = PaasContext.getProperty("cmsaudit.url","https://cmsaudit.vip.stratus.ebay.com/audit/cmsdb/main");
	          	String url = audit+"/AssetServer/"+oid+"?fieldName=healthState&format=attribute&limit=10";
	          	String response = NetworkUtil.perform(url, 1000*60);
	          	JSONObject o = JSONObject.fromObject(response);
	          	if(o==null){
	          		return null;
	          	}
	          	JSONArray array= o.getJSONArray("result");
	          	if (array==null||array.size()==0){
	          		return null;
	          	}
	             for (int i = 0; i < array.size(); i++){
	            	 JSONObject r = array.getJSONObject(i);
	            	 String v = r.getString("value");
	            	 String user = r.getString("_userid");
	            	 String comment = r.getString("_comment");
	            	 String timestamp = r.getString("_timestamp");
	            	 if (value.equalsIgnoreCase(v)&& timestamp!=null && user!=null){
	            		 if (comment==null){
	            			 comment = "";
	            		 }	  
	            		 String[] result = new String[3];
	            		 result[0]=user;
	            		 result[1]=timestamp;
	            		 result[2]=comment;
	            		 return result;
	            	 }	            	
	             }
	             return null;
	          }
	      }
		}catch(Exception e){
			LOG.ERROR(this, "Failure fetching audit log for asset: " + assetId);		
		} finally {
            rt.stop();
        }
		return null;		
	}

    public JSONObject getReparoUserData(String assetid) throws Exception {
        RollingTimer rt = Timers.RT_SEARCH.copy();
        try {
            rt.start();
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("Asset[@resourceId=\"");
            queryStr.append(assetid);
            queryStr.append("\"]");
            queryStr.append(".asset!AssetServer[@type=\"bm\"]{@userData}");
            ICMSEntity entity = m_cmsManager.getOnboardPrimarySliceAuth().getSingleEntity(queryStr.toString(), new CMSClientContext());
            if (entity != null) {
                JsonNode userData = (JsonNode) entity.getFieldValue("userData");
                if (userData != null && userData.has("reparo")) {
                    JsonNode reparoUserData = userData.get("reparo");
                    if (reparoUserData != null) {
                        return JSONObject.fromObject(reparoUserData.toString());
                    }
                }
            }
        } catch (Exception e) {
            logCmsLookupFailure(CmsFailureSeverity.ERROR, this, "Failure fetching reparo user data for asset: " + assetid, e);
        } finally {
            rt.stop();
        }
        return null;
    }

	public Map<String, Entity> getReparoAssetData(List<String> assetIds) throws Exception {
		Map<String, Entity> dataByAsset = new HashMap<String, Entity>();
		int batchSize = Math.max(1, PaasContext.getIntProperty("cms.onboard.bulk.query.batch.size", 500));
		for (int start = 0; start < assetIds.size(); start += batchSize) {
			List<String> batch = assetIds.subList(start, Math.min(start + batchSize, assetIds.size()));
			try {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("AssetServer[@type=\"bm\"]{@healthState,@userData}.asset[@resourceId in (");
				for (int i = 0; i < batch.size(); i++) {
					if (i > 0) {
						queryStr.append(",");
					}
					queryStr.append("\"").append(batch.get(i)).append("\"");
				}
				queryStr.append(")]{@resourceId}");
				List<Entity> entities = m_cmsManager.getOnboardPrimarySliceAuth()
						.searchAll(queryStr.toString(), "resourceId");
				if (entities != null) {
					for (Entity entity : entities) {
						String assetId = entity.get("resourceId");
						if (StringUtils.isNotBlank(assetId)) {
							dataByAsset.put(assetId, entity);
						}
					}
				}
				for (String assetId : batch) {
					if (!dataByAsset.containsKey(assetId)) {
						dataByAsset.put(assetId, getReparoAssetData(assetId));
					}
				}
			} catch (Exception e) {
				LOG.WARN(this, e, "Bulk reparo asset data query failed; falling back for " + batch.size() + " assets");
				for (String assetId : batch) {
					try {
						dataByAsset.put(assetId, getReparoAssetData(assetId));
					} catch (Exception fallbackException) {
						LOG.WARN(this, fallbackException, "Failure fetching reparo asset data for " + assetId);
					}
				}
			}
		}
		return dataByAsset;
	}

	private Entity getReparoAssetData(String assetId) throws Exception {
		Entity entity = new Entity(Entity.CMS_SERVICE, "Asset", assetId);
		JSONObject userData = getReparoUserData(assetId);
		if (userData != null) {
			entity.set(StateConstants.USERDATA, userData.toString());
		}
		entity.set(StateConstants.HEALTHSTATUS, getAssetHealthState(assetId));
		return entity;
	}
    
    public List <Entity> getAllReparoUserData() throws Exception {
        RollingTimer rt = Timers.RT_SEARCH.copy();
        try {
            rt.start();
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("AssetServer[@type=\"bm\" and exists @userData]{@userData}.asset{@resourceId}");
            List <Entity> assetEnities = m_cmsManager.getClient().searchAll(queryStr.toString());
            return assetEnities;
        } catch (Exception e) {
            LOG.ERROR(this, "Failure fetching getAllReparoUserData>>" + e.getMessage());
        } finally {
            rt.stop();
        }
        return null;
    }
    
    public String getAssetHealthState(String assetid) throws Exception {
        RollingTimer rt = Timers.RT_SEARCH.copy();
        try {
            rt.start();
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("Asset[@resourceId=\"");
            queryStr.append(assetid);
            queryStr.append("\"]");
            queryStr.append(".asset!AssetServer[@type=\"bm\"]{@healthState}");
            ICMSEntity entity = m_cmsManager.getOnboardPrimarySliceAuth().getSingleEntity(queryStr.toString(), new CMSClientContext());
            if (entity != null) {
                String healthState = (String) entity.getFieldValue("healthState");
                return healthState;
            }
        } catch (Exception e) {
            logCmsLookupFailure(CmsFailureSeverity.ERROR, this, "Failure fetching healthState for asset: " + assetid, e);
        } finally {
            rt.stop();
        }
        return null;
    }

    public String getAssetPowerStatus(final String assetid){
        RollingTimer rt = Timers.RT_SEARCH.copy();
        try {
            rt.start();
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("Asset[@resourceId=\"");
            queryStr.append(assetid);
            queryStr.append("\"]");
            queryStr.append(".asset!AssetServer[@type=\"bm\"]{@managedPowerState}");
            ICMSEntity entity = m_cmsManager.getOnboardPrimarySliceAuth().getSingleEntity(queryStr.toString(), new CMSClientContext());
            if (entity != null) {
                String healthState = (String) entity.getFieldValue("managedPowerState");
                return healthState;
            }
        } catch (Exception e) {
            logCmsLookupFailure(CmsFailureSeverity.ERROR, this, "Failure fetching power status for asset: " + assetid, e);
        } finally {
            rt.stop();
        }
        return null;
    }

    @Deprecated
	public Set<String> getAssetPorts(String assetName, SOURCE useSource) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("Asset[@resourceId=\"");
				queryStr.append(assetName);
				queryStr.append("\"].asset!AssetServer.networkControllers.port");

				List<Entity> portsEntities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
				if (portsEntities != null && portsEntities.size() > 0) {
					Set<String> ports = new HashSet<String>();
					for (Entity port: portsEntities) {
						ports.add(port.getName());
					}
					return ports;
				} else {
					throw new Exception("No ports found for asset: " + assetName);
				}
			}
		} catch (Exception e) {
	        LOG.WARN(this, e, "Failure fetching switch for port :" + assetName);
	    } finally {
	        rt.stop();
	    }
		return null;
		
	}
	
    /**
     * generally eth0 should be linked to data switch
     * @param assetName
     * @param useSource
     * @return
     * @throws Exception
     */
	public Set<String> getAssetEth0LinkedPort(String assetName,SOURCE useSource) throws Exception{
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if(useCMS(useSource)){
				Entity assetInfo = asset(assetName, null);
				String macAddress = assetInfo.get(JobConstants.ETHMAC);
				StringBuffer queryStr = new StringBuffer();
				queryStr.append("Asset[@resourceId=\"").
				append(assetName).
				append("\"].asset!AssetServer.networkControllers[@resourceId =\"").
				append(macAddress.toUpperCase()).
				append("\"].port");
				List<Entity> portsEntities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
				if (portsEntities != null && portsEntities.size() > 0) {
					Set<String> ports = new HashSet<String>();
					for (Entity port: portsEntities) {
						ports.add(port.getName());
					}
					return ports;
				} else {
					throw new Exception("No ports found for asset: " + assetName);
				}
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching fault domain switch for port :" + assetName);
		}finally {
			rt.stop();
		}
		return null;
	}
	
	public Entity getNodeDevicebyLabel(String label, SOURCE useSource) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("NetworkDevice[@switchLabel=\"");
				queryStr.append(label);
				queryStr.append("\"]");
				List<Entity> nodeDeviceEntities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
				if (nodeDeviceEntities != null && nodeDeviceEntities.size() == 1) {
					Entity nodeDevice = new Entity(Entity.CMS_SERVICE, nodeDeviceEntities.get(0).getType(), nodeDeviceEntities.get(0).getName());
					nodeDevice.set("server", nodeDeviceEntities.get(0).get("nrServer"));
					nodeDevice.set("zone", nodeDeviceEntities.get(0).get("zone"));
					return nodeDevice;
				} else if (nodeDeviceEntities != null && nodeDeviceEntities.size() > 1){
					throw new Exception("More than one node device found for label: " + label);
				} else {
					throw new Exception("No node device found for label: " + label);
				}
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching node device by label :" + label);
		} finally {
			rt.stop();
		}
		return null;
	}
	
	public Entity getPodbyNodeDevice(String nodeDevice, SOURCE useSource) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("NetworkDevice[@resourceId=\"");
				queryStr.append(nodeDevice);
				queryStr.append("\"].networkDevices!Pod");
				List<Entity> pods = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
				if (pods != null && pods.size() == 1) {
					Entity pod = new Entity(Entity.CMS_SERVICE, pods.get(0).getType(), pods.get(0).getName());
					pod.set("sourceid", pods.get(0).get("sourceId"));
					return pod;
				} else if (pods != null && pods.size() > 1) {
					throw new Exception("More than one pod found for node device: " + nodeDevice);
				} else {
					throw new Exception("No pod found for node device: " + nodeDevice);
				}

			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching bubble for nodedevice :" + nodeDevice);
		} finally {
			rt.stop();
		}
		return null;

	}
	
	public Entity getBubblebyNodeDevice(String nodeDevice, SOURCE useSource) throws Exception {

		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("NetworkDevice[@resourceId=\"");
				queryStr.append(nodeDevice);
				queryStr.append("\"].networkDevices!NetworkBubble");
				List<Entity> bubbles = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
				if (bubbles != null && bubbles.size() > 0 ) {
					Entity bubble = new Entity(Entity.CMS_SERVICE, bubbles.get(0).getType(), bubbles.get(0).getName());
					bubble.set("sourceid", bubbles.get(0).get("sourceId"));
					return bubble;
				} else {
					throw new Exception("No bubble found for node device: " + nodeDevice);
				}

			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching bubble for nodedevice :" + nodeDevice);
		} finally {
			rt.stop();
		}
		return null;

	}
	
	public EntityResult skuHWModel(String skuconfiguration, SOURCE useSource) {
        RollingTimer rt = Timers.RT_SKU.copy();
        EntityResult r = new EntityResult();
        try {
            rt.start();
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("SkuConfiguration[@resourceId=\"");
                queryStr.append(skuconfiguration);
                queryStr.append("\"]");
                queryStr.append(
                    ".supportedBy{@resourceId,@logicalDiskCount,@manufacturer,@metaDiskCount,@nicSpeed,@processor,@productName,@raidCtrlCount,@raidCtrlDevice}"
                );

                List < Entity > skuEntities = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");

                if (skuEntities != null && skuEntities.size() == 1) {
                    r.setResult(skuEntities.get(0));
                } else {
                    LOG.ERROR(this, "None or More than one skuhwmodel found in cms for sku : " + skuconfiguration);
                }
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failed to query skuhwmodel for sku " + skuconfiguration + e.getMessage());
        } finally {
            rt.stop();
        }
        return r;
    }

    public EntityResult serverSku(String hwmodel, SOURCE useSource) {
        RollingTimer rt = Timers.RT_SKU.copy();
        EntityResult r = new EntityResult();
        try {
            rt.start();
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("ServerHWModel[@resourceId=\"");
                queryStr.append(hwmodel);
                queryStr.append("\"]");
                queryStr.append(
                    ".supports{@resourceId,@memoryTotal,@nicCount,@phyProcessorCount,@physicalDiskCount,@processorCount}"
                );

                List < Entity > serverskuEntity = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");

                if (serverskuEntity != null && serverskuEntity.size() > 0) {
                    r.setResult(serverskuEntity);
                } else {
                    LOG.ERROR(this, "serversku not found in cms for serverhwmodel : " + hwmodel);
                }
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Error querying serversku in DB for serverhwmodel : " + hwmodel + e.getMessage());
        } finally {
            rt.stop();
        }
        return r;
    }
    
    public EntityResult getSkuConfiguration(String skuconfiguration, SOURCE useSource) {
        RollingTimer rt = Timers.RT_SKU.copy();
        EntityResult r = new EntityResult();
        try {
            rt.start();
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("SkuConfiguration[@resourceId=\"");
                queryStr.append(skuconfiguration);
                queryStr.append("\"]");
                queryStr.append("{@resourceId,@biosVersion,@bmcVersion,@raidCtrlRaidLevel,@raidCtrlVersion,@operations}+.configurations{@resourceId,@component,@configurationDetails,@operations}");

                List < Entity > skuconfigEntities = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
                if (skuconfigEntities != null && skuconfigEntities.size() == 1) {
                    r.setResult(skuconfigEntities.get(0));
                } else {
                    LOG.ERROR(this, "Found more than one sku configuration entities in CMS for sku : " + skuconfiguration);
                }
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure querying skuconfiguration in DB for sku : " + skuconfiguration + e.getMessage());
        } finally {
            rt.stop();
        }
        return r;
    }
    
    
    public Entity getSkuCompotent(String skuName, String component) {
        RollingTimer rt = Timers.RT_SKU.copy();
        Entity r = null;
        try {
            rt.start();
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("SkuConfiguration[@resourceId=\"");
            queryStr.append(skuName);
            queryStr.append("\"]");
            queryStr.append("+.configurations[@resourceId=\""+component+"\"]{@resourceId,@component,@configurationDetails,@operations}");

            List < Entity > skuconfigEntities = m_cmsManager.getClient().search(queryStr.toString(),
                "resourceId");
            if (skuconfigEntities != null) {
                return skuconfigEntities.get(0);
            } 
            
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure querying getSkuCompotent for sku : " + skuName + e.getMessage());
        } finally {
            rt.stop();
        }
        return r;
    }
    
    public EntityResult getSkuConfigurationComponent(String skuconfiguration, SOURCE useSource){
    	RollingTimer rt = Timers.RT_SKU.copy();
        EntityResult r = new EntityResult();
        try {
        	 if (useCMS(useSource)){
        		 StringBuilder queryStr = new StringBuilder();
                 queryStr.append("SkuConfiguration[@resourceId=\"");
                 queryStr.append(skuconfiguration);
                 queryStr.append("\"]");
                 queryStr.append(".configurations{@resourceId,@component,@configurationDetails,@operations}");
                 List < Entity > skuconfigComponets = m_cmsManager.getClient().search(queryStr.toString(),
                         "resourceId");
                 if(null != skuconfigComponets){
                	 r.setResult(skuconfigComponets);
                 }
                 
        	 }
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure querying skuconfiguration componets in DB for sku : " + skuconfiguration + e.getMessage());
		}finally {
			rt.stop();
		}
        return r;
    }
    
    public EntityResult getServerSku(String serversku, SOURCE useSource) {
        RollingTimer rt = Timers.RT_SKU.copy();
        EntityResult r = new EntityResult();
        try {
            rt.start();
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("ServerSku[@resourceId=\"");
                queryStr.append(serversku);
                queryStr.append("\"]");
                queryStr.append("{@resourceId,@memoryTotal,@nicCount,@phyProcessorCount,@physicalDiskCount,@processorCount}");

                List < Entity > serverskuEntities = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
                if (serverskuEntities != null && serverskuEntities.size() == 1) {
                    r.setResult(serverskuEntities.get(0));
                } else {
                    LOG.ERROR(this, "Found more than one serversku entities in CMS for sku : " + serversku);
                }
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure querying serversku in DB for sku : " + serversku + e.getMessage());
        } finally {
            rt.stop();
        }
        return r;
    }
    
    public EntityResult getServerHWModel(String serverhwmodel, SOURCE useSource) {
        RollingTimer rt = Timers.RT_SKU.copy();
        EntityResult r = new EntityResult();
        try {
            rt.start();
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("ServerHWModel[@resourceId=\"");
                queryStr.append(serverhwmodel);
                queryStr.append("\"]");
                queryStr.append("{@resourceId,@logicalDiskCount,@manufacturer,@metaDiskCount,@nicSpeed,@processor,@productName,@raidCtrlCount,@raidCtrlDevice}");

                List < Entity > serverhwmodelEntities = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
                if (serverhwmodelEntities != null && serverhwmodelEntities.size() == 1) {
                    r.setResult(serverhwmodelEntities.get(0));
                } else {
                    LOG.ERROR(this, "Found more than one serverhwmodel entities in CMS : " + serverhwmodel);
                }
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure querying serverhwmodel in DB : " + serverhwmodel + e.getMessage());
        } finally {
            rt.stop();
        }
        return r;
    }

    public EntityResult listServerSku(SOURCE useSource) {
        RollingTimer rt = Timers.RT_SKUS.copy();
        EntityResult r = new EntityResult();
        try {
            rt.start();
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("ServerSku");

                List < Entity > hwmodelEntity = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");

                if (hwmodelEntity != null && hwmodelEntity.size() > 0) {
                    r.setResult(hwmodelEntity);
                }
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failed to query list of all serverskus supported " + e.getMessage());
        } finally {
            rt.stop();
        }
        return r;
    }
    
    public List<Entity> getServerSkuByAttribute(String memory, String nic, String ppc, String pdc, String pc) {
        RollingTimer rt = Timers.RT_SKUS.copy();
        List < Entity > serverSkuEntity = null;
        try {
            rt.start();           
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("ServerSku[@memoryTotal=\""+memory+" GB\" and @nicCount="+nic+" and @phyProcessorCount="+ppc+" and @physicalDiskCount="+pdc+" and @processorCount="+pc+"]{@resourceId,@memoryTotal,@nicCount,@phyProcessorCount,@physicalDiskCount,@processorCount}");
            serverSkuEntity = m_cmsManager.getClient().search(queryStr.toString(),
                "resourceId");
            
        } catch (Exception e) {
            LOG.WARN(this, e, "Failed to query list of all serverskus supported " + e.getMessage());
        } finally {
            rt.stop();
        }
        return serverSkuEntity;
    }
    
    public List<Entity> listSkuConfiguration() {
        RollingTimer rt = Timers.RT_SKUS.copy();
        List<Entity> result = null;
        try {
            rt.start();
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("SkuConfiguration{@resourceId}");
            result = m_cmsManager.getClient().search(queryStr.toString(),
                "resourceId");                            
        } catch (Exception e) {
            LOG.WARN(this, e, "Failed to query list of all SkuConfiguration " + e.getMessage());
        } finally {
            rt.stop();
        }
        return result;
    }
    
    public List<Entity> isSkuUnique(String skuModelName, String sku, SOURCE useSource) {
    	EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				if(skuModelName.equalsIgnoreCase("SkuConfiguration")) {
					r = getSkuConfiguration(sku, useSource);
				} else if (skuModelName.equalsIgnoreCase("ServerHWModel")) {
					r = getServerHWModel(sku, useSource);
				} else if (skuModelName.equalsIgnoreCase("ServerSku")) {
					r = getServerSku(sku, useSource);
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Error searching "+skuModelName+ " : " + sku);
		} finally {
			rt.stop();
		}
		return r.getResult();
    }
    
    public boolean isSkuInUse(String sku) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
            queryStr.append("SkuConfiguration[@resourceId=\"");
            queryStr.append(sku);
            queryStr.append("\"].configuredTo!AssetServer{@resourceId}");

            List < Entity > skuconfigEntities = m_cmsManager.getClient().search(queryStr.toString(),
                "resourceId");
            if (skuconfigEntities != null && skuconfigEntities.size() == 0) {
                return false;
            }
		} catch (Exception e) {
			LOG.ERROR(this, e, "Error searching configuredTo of "+sku);
		} finally {
			rt.stop();
		}
		return true;
    }

	public String getAssetTag(String assetid, SOURCE useSource) {
		
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("Asset[@resourceId=\"");
	            queryStr.append(assetid);
	            queryStr.append("\"]");
	            
	            List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(), 
                    "resourceId");
	            if (entities != null && entities.size() > 0) {
	            	Entity asset = entities.get(0);
	            	return asset.get("tag");
	            }
			}
		} catch (Exception e) {
			LOG.ERROR(this, "Failure fetching asset tag for asset: " + assetid);
		} finally {
			rt.stop();
		}
		return null;
	}
	
	public String getAssetCapStates(String assetid) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\"");
            queryStr.append(assetid);
            queryStr.append("\"]");
            List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(), 
                "resourceId");
            if (entities != null && entities.size() > 0) {
            	Entity asset = entities.get(0);
            	//LOG.INFO(this, "got asset cap states for asset: " + assetid + ">>>"+asset.get("capacitystate")+","+asset.get("capacitysubstate"));
            	return asset.get("capacitystate")+","+asset.get("capacitysubstate");
            }
		} catch (Exception e) {
			LOG.ERROR(this, "Failure fetching asset tag for asset: " + assetid);
		} finally {
			rt.stop();
		}
		return null;
	}
	
	
	public Entity getAssetAndParentTags(String assetid, SOURCE useSource) {
		
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("Asset[@resourceId=\"");
	            queryStr.append(assetid);
	            queryStr.append("\" or @assetTag =& Asset[@resourceId=\"");
	            queryStr.append(assetid);
	            queryStr.append("\"]{@parentTag} ]{@resourceId,@serial,@assetTag,@parentTag, @assetType}");
	            
	            List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(), 
                    "resourceId");
	            if (entities != null && entities.size() > 0) {
	            	if(entities.size()==1) {
	            		Entity asset = new Entity("", "", assetid);
	            		asset.set("assetTag", entities.get(0).get("tag"));
	            		asset.set("serial", entities.get(0).get("serial"));
	            		asset.set("parentTag", entities.get(0).get("parenttag"));	            		
	            		return asset;
	            	}else if(entities.size()==2) {
	            		String assetTag = entities.get(1).get("tag");
	            		String serial = entities.get(1).get("serial");
	            		String parentTag = entities.get(1).get("parenttag");
	            		String parentSerial = entities.get(0).get("serial");
	            		String assetType = entities.get(0).get("assettype");	            			
	            		if(StringUtils.equalsIgnoreCase(entities.get(1).get("tag"),entities.get(0).get("parenttag"))) {
	            			assetTag = entities.get(0).get("tag");
	            			serial = entities.get(0).get("serial");
	            			parentTag = entities.get(0).get("parenttag");
	            			parentSerial = entities.get(1).get("serial");
	            			assetType = entities.get(1).get("assettype");
	            		}
	            		Entity asset = new Entity("", "", assetid);
	            		asset.set("assetTag", assetTag);
	            		asset.set("serial", serial);
	            		asset.set("parentTag", parentTag);
	            		asset.set("parentSerial", parentSerial);
	            		asset.set("subType", assetType);
	            		return asset;
	            	}	            	
	            }
			}
		} catch (Exception e) {
			LOG.ERROR(this, "Failure fetching asset tag for asset: " + assetid);
		} finally {
			rt.stop();
		}
		return null;
	}
	
	public boolean isNovaCompute(String assetid) {
        
        RollingTimer rt = Timers.RT_SEARCH.copy();
        try {
            rt.start();
            
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("Asset[@resourceId=\"");
            queryStr.append(assetid);
            queryStr.append("\"]");
            queryStr.append(".asset!AssetServer[@type=\"bm\"].nodeServer.nodeServer!Compute.computes!VCluster{*}");
            
            List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(), 
                "resourceId");
            if (entities != null && entities.size() > 0) {
                Entity asset = entities.get(0);
                boolean computeStatus = asset.contains(StateConstants.LABEL) ? 
                        ((asset.get(StateConstants.LABEL).contains("nova-compute") || 
                                asset.get(StateConstants.LABEL).contains("prod-cos")) ? true : false) : false;
                return computeStatus;
            } else {
                return true;
            }
        } catch (Exception e) {
            LOG.ERROR(this, "Failure fetching asset tag for asset: " + assetid);
        } finally {
            rt.stop();
        }
        return false;
    }

	public EntityResult Pod(String networkDeviceId) throws Exception {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_ASSET.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("NetworkDevice[@resourceId=\"" + networkDeviceId + "\"].networkDevices!Pod");
			r.setMetadata("CMS-Query", queryStr.toString());
			
			List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(), 
					"resourceId");
			r.setResult(entities);
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying pod for networkdeviceid: "  + networkDeviceId);
			return null;
		}
		return r;
	}
	
	public EntityResult Module(String networkDeviceId) throws Exception {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("NetworkDevice[@resourceId=\"" + networkDeviceId + "\"].modules");
			r.setMetadata("CMS-Query", queryStr.toString());
			
			List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(), 
				"resourceId");
			r.setResult(entities);
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying module for networkdeviceid: " + networkDeviceId);
			return null;
		}
		return r;
	}
	
	public EntityResult NetworkPort(String networkDeviceId) throws Exception {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("NetworkDevice[@resourceId=\"" + networkDeviceId + "\"].networkPorts");
			r.setMetadata("CMS-Query", queryStr.toString());
			
			List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(), 
				"resourceId");
			r.setResult(entities);
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying NetworkPort for networkdeviceid: " + networkDeviceId);
			return null;
		}
		return r;
	}
	
	public EntityResult getNetworkControllerOfAsset(String assetid) {
		EntityResult r = new EntityResult();
		try{
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\""+assetid+"\"].asset!AssetServer.networkControllers{*}");
			List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(),"resourceId");
			r.setResult(entities);
		}catch(Exception e){
			LOG.ERROR(CMSUpdate.class, e, " Failed fetching network controllers for asset : " + 
					assetid + " : "+e.getMessage());	
			Counters.CMSFailures.increment();
		}
		return r;
	}
	
	public String getEFIOfAsset(String assetid) {
		try{
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\""+assetid+"\"].asset!AssetServer{@resourceId,@efi}");
			List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(),"resourceId");
            if (entities != null && entities.size() > 0) {
            	Entity asset = entities.get(0);
            	return asset.get("efi");
            }
		}catch(Exception e){
			LOG.ERROR(CMSUpdate.class, e, " Failed getEFIOfAsset for asset : " + 
					assetid + " : "+e.getMessage());	
			Counters.CMSFailures.increment();
		}
		return null;
	}
	
	public EntityResult getNetworkPortsofAsset(String assetid){
		EntityResult r = new EntityResult();
		try{
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\""+assetid+"\"].asset!AssetServer.networkControllers.port{*}");
			List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(),"resourceId");
			r.setResult(entities);
		}catch(Exception e){
			LOG.ERROR(CMSUpdate.class, e, " Failed fetching network ports for asset : " + 
					assetid + " : "+e.getMessage());	
			Counters.CMSFailures.increment();
		}
		return r;
	}
	public EntityResult getNetworkPortsofAssetForNic(String assetid,String nic){
		EntityResult r = new EntityResult();
		try{
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\""+assetid+"\"].asset!AssetServer.networkControllers[@resourceId=\"").append(nic).append("\"]").append(".port{*}");
			List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(),"resourceId");
			r.setResult(entities);
		}catch(Exception e){
			LOG.ERROR(CMSUpdate.class, e, " Failed fetching network ports for asset : " + 
					assetid + " : "+e.getMessage());	
			Counters.CMSFailures.increment();
		}
		return r;
	}
	
	public EntityResult Phase(String networkDeviceId) throws Exception {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("NetworkDevice[@resourceId=\""+networkDeviceId+"\"].networkDevices!Phase");
			r.setMetadata("CMS-Query", queryStr.toString());
			
			List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(), 
					"resourceId");
			r.setResult(entities);
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying Phase for networkdeviceid: " + networkDeviceId);
			return null;
		}
		return r;
	}
	
	public String getRack(String assetId, SOURCE useSource) {
		RollingTimer rt = Timers.RT_ASSET.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("Asset[@resourceId=\"");
				queryStr.append(assetId).append("\"].assets!Rack{@resourceId}");
				List<Entity> racks = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
				if (racks != null && racks.size() == 1) {
					return racks.get(0).getName();
				} else {
					throw new Exception("Asset linked to multiple or no racks");
				}
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying CMS for rack of the Asset: " + assetId);			
		} finally {
			rt.stop();
		}
		return null;
	}
	
	public String getRackLifeCycleState(String rackId, SOURCE useSource) {
		RollingTimer rt = Timers.RT_ASSET.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("rack[@resourceId=\"");
				queryStr.append(rackId).append("\"]");
				List<Entity> racks = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
				if (racks != null && racks.size() == 1) {
					return racks.get(0).get("lifeCycleState");
				} else {
					throw new Exception("No rack found or multiple racks found with same rackid.");
				}
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying CMS for life cycle status of the rack: " + rackId);			
		} finally {
			rt.stop();
		}
		return null;
	}

	public List<Entity> getPort(String resourceId, SOURCE useSource) {
        
        EntityResult r = new EntityResult();
        RollingTimer rt = Timers.RT_SEARCH.copy();
        try {
            rt.start();
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("NetworkPort[@resourceId=\"").append(resourceId).append("\"]");
                r.setMetadata("CMS-Query", queryStr.toString());
                
                List < Entity > ports = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
                if (ports != null && ports.size() > 0) {
                    return ports;
                }
            } 
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure fetching port ODB with id : " + resourceId);
        } finally {
        	rt.stop();
        }
        return null;
    }
	
	public List <Entity> dnsRecordOnNetworkAddressCMS(String ip) throws Exception {
   	 RollingTimer rt = Timers.RT_SEARCH.copy();
        List < Entity > entities = null;
        try {
            rt.start();
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("NetworkAddress[@resourceId=\"");
            queryStr.append(ip).append("\"]");
            queryStr.append(".networkAddress!DNSRecord[@type=\"");
            queryStr.append("A\"]");
            queryStr.append("{@resourceId}");

            entities = m_cmsManager.getClient().search(queryStr.toString(),
                "resourceId");
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying FQDN in DB for Lom: " + ip);
        }
        return entities;
   }
 
	public List<Entity> subnetsByAsset(String assetid, SOURCE useSource, int... ifIndex) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("Asset[@resourceId=\"");
				queryStr.append(assetid);
				queryStr.append("\"].asset!AssetServer");
				if(ifIndex != null && ifIndex.length > 0) {
					queryStr.append(".networkControllers[@ifIndex=" + ifIndex[0] + "]");
				} else {
					queryStr.append(".networkControllers");
				}
				queryStr.append(".port.networkPorts!Vlan.subnets[not exists @usedBy or @usedBy=\"stratus\"]");
				List<Entity> subnets = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
				if (subnets != null && subnets.size() > 0 ) {
					Set<String> keys = new HashSet<String>();
					List<Entity> dedup = new ArrayList<Entity>();
					for(Entity subnet : subnets) {
						if(!keys.contains(subnet.get("resourceId"))) {
							keys.add(subnet.get("resourceId"));
							dedup.add(subnet);
						}
					}
					return dedup;
				} else {
					throw new Exception("No subnet found for host: " + assetid);
				}

			} else {
				//implement for ODB
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching subnet for :" + assetid);
		} finally {
			rt.stop();
		}
		return null;
	}
	
	/**
	 * Find the sub-net of input LOM IP, 
	 * The logic is NodeLom -> AssetServer -> NetworkController -> Vlan -> subnet
	 * @param lomIp
	 * @return
	 * @throws Exception
	 */
	public Entity subnetOfLomIp(String lomIp) throws Exception {
		if (!Validator.isIPAddress(lomIp)) {
			throw new Exception("Invalid param.");
		}
		String prefix = lomIp.substring(0, lomIp.lastIndexOf("."));
		StringBuilder queryStr = new StringBuilder();
		queryStr.append("NodeLom[@resourceId=\"" + lomIp + "\"].lom!AssetServer.networkControllers.port.networkPorts!Vlan.subnets{*}");
		List<Entity> subnets = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
		if (subnets != null && subnets.size() > 0) {
			for (Entity subnet : subnets) {
				if (!subnet.contains("resourceId")) {
					LOG.ERROR(this, "CMS record " + subnet.toString() + " doesn't contains resource Id.");
					continue;
				}
				String resourceId = subnet.get("resourceId");
				if (StringUtils.isBlank(resourceId)) {
					LOG.ERROR(this, "CMS record " + subnet.toString() + " doesn't contains resource Id.");
					continue;
				}
				if (resourceId.contains(prefix)) {
					return subnet;
				}
			}
			String msg = "No subnet records does match LOM: " + lomIp + " in CMS.";
			LOG.ERROR(this, msg);
			return null;
		} else {
			String msg = "No subnet records found for LOM: " + lomIp + " in CMS.";
			LOG.ERROR(this, msg);
			return null;
		}
	}

	public Entity subnetOfNodeLom(BMC bmc) throws Exception{
		
		String assetid = bmc.getAssetId();
		String ilomMacAddress = bmc.getMAC();
		Validate.isTrue(StringUtils.isNotBlank(assetid), "assetid should not be null when query subnet ");
		Validate.isTrue(StringUtils.isNotBlank(ilomMacAddress), "ilomMacAddress should not be null when query subnet");
		StringBuilder queryBuild = new StringBuilder();
		queryBuild.append("Asset[@resourceId=\"").append(assetid).append("\"].asset!AssetServer.networkControllers[@resourceId=\"").append(ilomMacAddress.toUpperCase()).append("\"].port.networkPorts!Vlan.subnets{@resourceId}");
		List<Entity> subnetList= m_cmsManager.getClient().search(queryBuild.toString(), "resourceId");
		if(null != subnetList && subnetList.size() > 0){
			// need to deal with multiple subnets per vlan，select the one with policyGroup first while actually we can random choose one cause they can all be used to do the privision
			if(subnetList.size() > 1){
				for(Entity subnet : subnetList){
					EntityResult policyGroup = getPolicyGroupBySubnet(subnet.getName());
					if(null != policyGroup && policyGroup.getTotalNum() == 1){
						return subnet;
					}
				}
			}
			return subnetList.get(0);
		}else{
			String msg = "No subnet records found for LOM of asset  " + assetid + " in CMS.";
			LOG.ERROR(this, msg);
		}
		return null;
		
	}
	
	public Entity subnetOfLom(BMC bmc) throws Exception{
		
		String assetid = bmc.getAssetId();
		Validate.isTrue(StringUtils.isNotBlank(assetid), "assetid should not be null when query subnet ");
		StringBuilder queryBuild = new StringBuilder();
		queryBuild.append("Asset[@resourceId=\"").append(assetid).append("\"].asset!AssetServer.networkControllers[not exists @ifIndex].port.networkPorts!Vlan.subnets{@resourceId}");
		List<Entity> subnetList= m_cmsManager.getClient().search(queryBuild.toString(), "resourceId");
		if(null != subnetList && subnetList.size() > 0){
			// need to deal with multiple subnets per vlan，select the one with policyGroup first while actually we can random choose one cause they can all be used to do the privision
			if(subnetList.size() > 1){
				for(Entity subnet : subnetList){
					EntityResult policyGroup = getPolicyGroupBySubnet(subnet.getName());
					if(null != policyGroup && policyGroup.getTotalNum() == 1){
						return subnet;
					}
				}
			}
			return subnetList.get(0);
		}else{
			String msg = "No subnet records found for LOM of asset  " + assetid + " in CMS.";
			LOG.ERROR(this, msg);
		}
		return null;
		
	}
	public List<Entity> nodeServerByRack(String rackId, String managedBy, SOURCE useSource) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder("Rack[@resourceId=\"");
				queryStr.append(rackId);
				queryStr.append("\"].assets.asset!AssetServer.nodeServer{@resourceId}");
				queryStr.append(".nodeServer!Compute[@managedBy=\"").append(managedBy).append("\"]");
				List<Entity> nodeServers = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
				if (nodeServers != null && nodeServers.size() > 0 ) {
					List<Entity> dedup = new ArrayList<Entity>();
					Set<String> keys = new HashSet<String>();
					for(Entity node : nodeServers) {
						if(!keys.contains(node.get("resourceId"))) {
							keys.add(node.get("resourceId"));
							dedup.add(node);
						}
					}
					 return dedup;
				} else {
					return null;
				}

			} else {
				//implement for ODB
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching NodeServer for :" + rackId);
		} finally {
			rt.stop();
		}
		return null;
	}

	/**
	 * 
	 * @param rackId
	 * @param useSource
	 * @return
	 * @throws Exception
	 */
	public List<Entity> subnetsByRack(String rackId, SOURCE useSource) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder("Rack[@resourceId=\"");
				queryStr.append(rackId);
				queryStr.append("\"].assets.asset!AssetServer.networkControllers[@ifIndex=1]");
				queryStr.append(".port.networkPorts!Vlan.subnets[not exists @usedBy or @usedBy=\"stratus\"]");
				List<Entity> subnets = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
				if (subnets != null && subnets.size() > 0 ) {
					List<Entity> dedup = new ArrayList<Entity>();
					Set<String> keys = new HashSet<String>();
					for(Entity subnet : subnets) {
						if(!keys.contains(subnet.get("resourceId"))) {
							keys.add(subnet.get("resourceId"));
							dedup.add(subnet);
						}
					}
					return dedup;
				} else {
					throw new Exception("No subnet found for rack: " + rackId);
				}

			} else {
				//implement for ODB
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching subnet for :" + rackId);
		} finally {
			rt.stop();
		}
		return null;
	}

	/**
	 * 
	 * @param rackId
	 * @param nativeVlan
	 * @return
	 * @throws Exception
	 */
	public List<Entity> subnetsByNativeVlan(String rackId, String nativeVlan) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder("Rack[@resourceId=\"");
			queryStr.append(rackId);
			queryStr.append("\"].assets.asset!AssetServer.networkControllers[@ifIndex=1]");
			queryStr.append(".port.networkPorts!Vlan[@vlanNumber=\"1\"].subnets[not exists @usedBy or @usedBy=\"stratus\"]");
			List<Entity> subnets = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if (subnets != null && subnets.size() > 0 ) {
				List<Entity> dedup = new ArrayList<Entity>();
				Set<String> keys = new HashSet<String>();
				for(Entity subnet : subnets) {
					if(!keys.contains(subnet.get("resourceId"))) {
						keys.add(subnet.get("resourceId"));
						dedup.add(subnet);
					}
				}
				return dedup;
			} else {
				throw new Exception("No subnet found for rack: " + rackId);
			}

		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching subnet for :" + rackId);
		} finally {
			rt.stop();
		}
		return null;
	}

	/**
	 * 
	 * @param assetId
	 * @param nativeVlan
	 * @return
	 * @throws Exception
	 */
	public List<Entity> subnetsByAssetNativeVlan(String assetId, String nativeVlan) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder("Asset[@resourceId=\"");
			queryStr.append(assetId);
			queryStr.append("\"].asset!AssetServer.networkControllers[@ifIndex=1]");
			queryStr.append(".port.networkPorts!Vlan[@vlanNumber=\"1\"].subnets[not exists @usedBy or @usedBy=\"stratus\"]");
			List<Entity> subnets = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if (subnets != null && subnets.size() > 0 ) {
				List<Entity> dedup = new ArrayList<Entity>();
				Set<String> keys = new HashSet<String>();
				for(Entity subnet : subnets) {
					if(!keys.contains(subnet.get("resourceId"))) {
						keys.add(subnet.get("resourceId"));
						dedup.add(subnet);
					}
				}
				return dedup;
			} else {
				throw new Exception("No subnet found for asset: " + assetId);
			}

		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching subnet for :" + assetId);
		} finally {
			rt.stop();
		}
		return null;
	}
	
	
	/**
	 * 
	 * @param assetId
	 * @param nativeVlan
	 * @return
	 * @throws Exception
	 */
	public List<Entity> sddzSubnetsByAssetNativeVlan(String assetId, String nativeVlan) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder("Asset[@resourceId=\"");
			queryStr.append(assetId);
			queryStr.append("\"].asset!AssetServer.networkControllers[@ifIndex=1]");
			queryStr.append(".port.networkPorts!Vlan[@vlanNumber=\"1\"].subnets[not exists @usedBy or @usedBy=\"stratus\"]");
			List<Entity> subnets = m_cmsManager.getSDDZClient().search(queryStr.toString(), "resourceId");
			if (subnets != null && subnets.size() > 0 ) {
				List<Entity> dedup = new ArrayList<Entity>();
				Set<String> keys = new HashSet<String>();
				for(Entity subnet : subnets) {
					if(!keys.contains(subnet.get("resourceId"))) {
						keys.add(subnet.get("resourceId"));
						dedup.add(subnet);
					}
				}
				return dedup;
			} else {
				throw new Exception("sddz No subnet found for asset: " + assetId);
			}

		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching subnet for :" + assetId);
		} finally {
			rt.stop();
		}
		return null;
	}
	

	/**
	 * 
	 * @param rackId
	 * @param useSource
	 * @return
	 * @throws Exception
	 */
	public String bubbleByRack(String rackId, SOURCE useSource) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder("Rack[@resourceId=\"");
				queryStr.append(rackId);
				queryStr.append("\"].assets.asset!AssetServer.networkControllers.port");
				queryStr.append(".networkPorts!NetworkDevice.networkDevices!NetworkBubble");
				List<GenericCMSEntity> bubbles = 
						m_cmsManager.getClient().getEntities(queryStr.toString(), new CMSClientContext());
				if (bubbles != null) {
					return (String)(bubbles.get(0).getFieldValue("resourceId"));
				}
			} else {
				//implement for ODB
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching bubble for :" + rackId);
		} finally {
			rt.stop();
		}
		return null;
	}

	
	public String bootStrapDateByRack(String rackId) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");
			rt.start();		
			StringBuilder queryStr = new StringBuilder("Rack[@resourceId=\"");
			queryStr.append(rackId);
			queryStr.append("\"].assets.asset!AssetServer[@type=\"bm\"]{@faultDomain._lastmodified}");			
			List<GenericCMSEntity> assets = 
					m_cmsManager.getClient().getEntities(queryStr.toString(), new CMSClientContext());
			if (assets != null && assets.size()>0) {
				Date date = (Date)(assets.get(0).getFieldValue("faultDomain._lastmodified"));
				if(date!=null) {
					return formatter.format(date);
				}				
			}
		
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching assets for :" + rackId);
		} finally {
			rt.stop();
		}
		return null;
	}
	
	public String c3AvailabilityZoneByBubble(String bubbleId, SOURCE useSource) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder("NetworkBubble[@resourceId=\"");
				queryStr.append(bubbleId);
				queryStr.append("\"].networkBubble!AvailabilityZone");
				List<GenericCMSEntity> azList =
						m_cmsManager.getClient().getEntities(queryStr.toString(), new CMSClientContext());
				if (azList != null) {
					String c3Az = (String)(azList.get(0).getFieldValue("resourceId")); 
					return c3Az.toLowerCase();
				}
			} else {
				//implement for ODB
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching AvailabilityZone for :" + bubbleId);
		} finally {
			rt.stop();
		}
		return null;
	}

	/*public Entity bubbleByNodeserver(String ipaddress, SOURCE useSource) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("NodeServer[@resourceId=\"");
				queryStr.append(ipaddress);
				queryStr.append("\"].nodeServer!AssetServer{@resourceId}.networkControllers");
				queryStr.append("[@ifIndex=1]");				
				List<Entity> networkControllers = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
				if (networkControllers != null && networkControllers.size() == 1 ) {
					 return nodeDeviceByInterface(networkControllers.get(0).getName(), useSource);
				} else {
					throw new Exception("No networkController found for host: " + ipaddress);
				}

			} else {
				//implement for ODB
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching bubble for :" + ipaddress);
		} finally {
			rt.stop();
		}
		return null;
	}*/
	
	public EntityResult availableContainerCapacity(final String resourceGroup) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			EntityResult r = new EntityResult();
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("ResourceGroup[@resourceId=\"");
			queryStr.append(resourceGroup);
			queryStr.append("\"].parentResourceGroup!NodeServer[@nodeType=\"physical\" and @adminStatus = \"NORMAL\"]{@resourceId}");
			queryStr.append(".(nodeServer!AssetServer[@healthState = \"healthy\"]{@faultDomain}.asset{@resourceId}.allocatedCache{@resourceId} && ");
			queryStr.append("capacities[@type=\"");	
			queryStr.append(PaasContext.getProperty("portus.container.allocation.metric","slot"));
			queryStr.append("\" and @available > 0]{@available})");
			List<Entity> servers = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if (servers != null && servers.size() > 0) {
				r.setResult(servers);
			}
			return r;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching container capacity");
		} finally {
			rt.stop();
		}
		return null;
	}

	public EntityResult SwitchPorts(String asset) {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\"" + asset + "\"].asset!NetworkDevice.networkPorts");
			r.setMetadata("CMS-Query", queryStr.toString());

			List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			r.setResult(entities);
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying switchports for switch : "
					+ asset);
			return null;
		}
		return r;
	}
	
	public EntityResult switchPortsbyDevice(String deviceid) {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("NetworkDevice[@sourceId=\""+deviceid+"\"].networkPorts");
			r.setMetadata("CMS-Query", queryStr.toString());
			List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			r.setResult(entities);
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying switchports for switch : "
					+ deviceid);
			return null;
		}
		return r;
	}
	
	public EntityResult getIPFromFQDN(String fqdn) {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("FQDN[@resourceId=\"" + fqdn + "\"].hostName!NodeServer");
			r.setMetadata("CMS-Query", queryStr.toString());
			List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			r.setResult(entities);
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying ip for fqdn : " + fqdn);
			return null;
		}
		return r;
	}
	
	
	public String getDnsIPFromFQDN(String fqdn) {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("FQDN[@resourceId=\"" + fqdn + "\"].fqdn!DNSRecord.networkAddress");
			r.setMetadata("CMS-Query", queryStr.toString());
			List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if (entities != null && entities.size() > 0) {
            	return entities.get(0).getName();
            }
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying dns ip for fqdn : " + fqdn);
			return null;
		}
		return null;
	}
	
	public EntityResult getAppHosts(String query) {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			r.setMetadata("CMS-Query", query);
			List<Entity> entities = m_cmsManager.getClient().searchAll(query, "label");
			if(entities != null && entities.size() > 0) {
				r.setResult(entities);
				return r;
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure querying hosts from query: " + query);
		}
		return null;
	}
	
	public Entity getHostKernel(String fqdn) {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("NodeServer[@label=\"" + fqdn + "\"]{@label,@nodeType}+.osProfileInstance{@os,@osversion,@kernel,@ebossRelease}");
			r.setMetadata("CMS-Query", queryStr.toString());
			List<Entity> entities = m_cmsManager.getClient().searchAll(queryStr.toString(), "label");
			if(entities != null && entities.size() > 0) {
				return entities.get(0);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure querying host kernel info for: " + fqdn);
		}
		return null;
	}
	
	public Entity getHostInfo(String fqdn) {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("FQDN[@resourceId=\"" + fqdn + "\"].hostName!NodeServer{@resourceId,@adminStatus,@nodeType}");
			r.setMetadata("CMS-Query", queryStr.toString());
			List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if(entities != null && entities.size() > 0) {
				return entities.get(0);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure querying host info: " + fqdn);
		}
		return null;
	}
	
	public Entity getHostAppInfo(String fqdn) {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("FQDN[@resourceId=\"" + fqdn + "\"].hostName!NodeServer.nodeServer!Compute.runsOn!ServiceInstance.serviceInstances!ApplicationService{@resourceId,@managedBy}");
			r.setMetadata("CMS-Query", queryStr.toString());
			List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if(entities != null && entities.size() > 0) {
				return entities.get(0);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure querying app info: " + fqdn);
		}
		return null;
	}

	public EntityResult searchVMsByHVFQDN(String hypervisor_fqdn) {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("FQDN[@resourceId in (\"" + 
					hypervisor_fqdn.trim() + 
					"\")].hostName!NodeServer.managementServer!" + 
					"AssetServer.nodeServer" + 
					"{@resourceId, @label, @nodeType, @env, @uuid}");

			List<Entity> entities = m_cmsManager.getClient().search(
							queryStr.toString(), "resourceId");
			r.setResult(entities);
		} catch (Exception e) {
			LOG.DEBUG(this, e, "Failure querying ip for hypervisor : " + hypervisor_fqdn);
			return null;
		}
		return r;
	}
	
	public EntityResult getVRFbyId(String vrf) {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("VRF[@resourceId=\""+vrf+"\"]");
			r.setMetadata("CMS-Query", queryStr.toString());
			List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			r.setResult(entities);
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying: "
					+ vrf);
			return null;
		}
		return r;
	}

    // FIX THIS sreekanth: Should we reuse the standard nodeServer query for this 
    // and pass a boolean to query for slot or cpu capacities?
	public EntityResult nodeServerContainerCapacity(String nsip) {
		EntityResult r = new EntityResult();
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("NodeServer[@resourceId=\"");
			queryStr.append(nsip);
			queryStr.append("\"].capacities[@type=\"");
			queryStr.append(PaasContext.getProperty("portus.container.allocation.metric","slot"));
			queryStr.append("\"]");
			r.setMetadata("CMS-Query", queryStr.toString());
			List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			r.setResult(entities);
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying switchports for switch : "
					+ nsip);
			return null;
		}
		return r;
	}

	public EntityResult altusProvisionedVms() {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		EntityResult r = new EntityResult();
		String queryStr = "ApplicationService[@paasRealm=\"QA\" or @paasRealm=\"qa\"or @paasRealm=\"LnP\"]" +
			".serviceInstances.runsOn.computes!VCluster.computes.nodeServer{@resourceId,@label}";
		try {
			rt.start();
			List < Entity > entities = m_cmsManager.getClient().search(queryStr, "resourceId");
			r.setMetadata("CMS-Query", queryStr);
			if (entities != null && entities.size() > 0) {
				r.setResult(entities);
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying Altus provisioned VMs");
		} finally {
			rt.stop();
		}
		return r;
	}

	public EntityResult hottestHypervisors(String lowerLimit, String upperLimit){

		RollingTimer rt = Timers.RT_SEARCH.copy();
		EntityResult r = new EntityResult();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			/*queryStr.append("ResourceMetrics[@cpuMetrics.$cpuUsagePercentage.$95percentilValue.$metricsValue>=");
			queryStr.append(lowerLimit);
			if (StringUtils.isNotBlank(upperLimit)) {
				queryStr.append(" and @cpuMetrics.$cpuUsagePercentage.$95percentilValue.$metricsValue<");
				queryStr.append(upperLimit);
			}
			queryStr.append("]{@cpuMetrics.$cpuUsagePercentage.$95percentilValue.$metricsValue}.nodeServer[@nodeType=\"vmm\"]{@resourceId,@label}");
			queryStr.append(".nodeServer!AssetServer.asset{@resourceId}.(allocatedCache[@resourceId=\"RR-Global-Prod\"] && assets!Rack{@resourceId})");*/
			queryStr.append("ResourceMetrics[@cpuMetrics.$cpuUsagePercentage.$latestValue.$metricsValue>=");
			queryStr.append(lowerLimit);
			if (StringUtils.isNotBlank(upperLimit)) {
				queryStr.append(" and @cpuMetrics.$cpuUsagePercentage.$latestValue.$metricsValue<");
				queryStr.append(upperLimit);
			}
			queryStr.append("]{@cpuMetrics.$cpuUsagePercentage.$latestValue.$metricsValue}.nodeServer[@nodeType=\"vmm\"]{@resourceId,@label}");
			queryStr.append(".nodeServer!AssetServer.asset{@resourceId}.(allocatedCache[@resourceId=\"RR-Global-Prod\"] && assets!Rack{@resourceId})");
			List<Entity> entities = m_cmsManager.getClient().searchAll(
					queryStr.toString(), "resourceId");
			r.setResult(entities);
			return r;
			
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying hottest hypervisors in given range");	
			return null;
		} finally {
			rt.stop();
		}
	}

	public EntityResult vmStatsOnHypervisor(String hypervisor){

		RollingTimer rt = Timers.RT_SEARCH.copy();
		EntityResult r = new EntityResult();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("NodeServer[@resourceId=\""+hypervisor+"\"].managementServer!AssetServer[@type=\"vm\"]" +
			".nodeServer[@nodeType=\"virtual\"]{@resourceId,@label}.nodeServer!ResourceMetrics{@cpuMetrics.$cpuUsagePercentage.$95percentilValue.$metricsValue}");
			List<Entity> entities = m_cmsManager.getClient().search(
					queryStr.toString(), "resourceId");
			r.setResult(entities);
			return r;			
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying hypervisor for vm stats");	
			return null;
		} finally {
			rt.stop();
		}
	}
	
	public String hypervisorUtilization(String hypervisor){

		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("ResourceMetrics{@cpuMetrics.$cpuUsagePercentage.$95percentilValue.$metricsValue}" +
					".nodeServer[@resourceId=\""+hypervisor+"\" and @nodeType=\"vmm\"]{@resourceId,@label}");
			List<Entity> entities = m_cmsManager.getClient().search(
					queryStr.toString(), "resourceId");
			Entity e = entities.get(0);
			JSONObject obj = JSONObject.fromObject(e.get("cpuMetrics"));
			JSONObject obj2 = obj.getJSONObject("cpuUsagePercentage");
			JSONObject obj3 = obj2.getJSONObject("95percentilValue");
			String value = obj3.getString("metricsValue");
			return value;
			
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying hypervisor for vm stats");	
			return null;
		} finally {
			rt.stop();
		}
	}
	
	public EntityResult nodelomMac(String assetid) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		EntityResult r = new EntityResult();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("Asset[@resourceId=\"" + assetid + "\"].asset!AssetServer[@type=\"bm\"].lom");
			List < Entity > entities = m_cmsManager.getClient().search(
				queryStr.toString(), "resourceId");
			r.setResult(entities);
			return r;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying hypervisor for vm stats");
			return null;
		} finally {
			rt.stop();
		}
	}

	public boolean compareNodeLomAndAssetServerMac(String assetid) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		String assetservermac = null;
		String nodelommac = null;
		try {
			rt.start();
			EntityResult lomresult = nodelomMac(assetid);
			if (lomresult != null && lomresult.getTotalNum() > 0) {
				nodelommac = lomresult.getFirst().get("macAddress");
			}

			EntityResult assetServerInterfaces = interfacesOnAsset(assetid, StateServer.SOURCE.DEFAULT);
			if (assetServerInterfaces != null && assetServerInterfaces.getTotalNum() > 0) {
				for (Entity interf: assetServerInterfaces.getResult()) {
					if (!interf.contains("ifIndex") && !interf.contains("ifindex")) {
						assetservermac = interf.getName();
					}
				}
			}

			if (assetservermac != null && nodelommac != null && !assetservermac.equalsIgnoreCase(nodelommac)) {
				return false;
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying lom macs");
		}
		return true;
	}
	
	public EntityResult getAllOpenstratusAsset() {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		EntityResult r = new EntityResult();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("AssetServer{@resourceId,@health,@healthState}.(asset{@locationCode} && reservedResources[@resourceId=\"RR-OpenStratus\"])");
			List<Entity> entities = m_cmsManager.getClient().searchAll(
				queryStr.toString(), "resourceId");
			r.setResult(entities);
			return r;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying hypervisor for vm stats");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	
	public EntityResult getAllMaintenanceAsset() {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		EntityResult r = new EntityResult();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("AssetServer[@healthState=\"maintenance\" and exists @faultDomain]{@userData}.asset[@assetStatus!=\"DISPOSED\"]{@resourceId}.assets!Rack[@managedBy in (\"stratusrack\",\"ironic\")]");
			List<Entity> entities = m_cmsManager.getClient().searchAll(
				queryStr.toString(), "resourceId");
			r.setResult(entities);
			return r;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying hypervisor for vm stats");
			return null;
		} finally {
			rt.stop();
		}
	}

	/**
	 * get total assets connecting to the subnet
	 * @param subnet
	 * @param useSource
	 * @return
	 */
	public int countAssetsBySubnet(String subnet, SOURCE useSource) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder("Subnet[@resourceId=\"");
				queryStr.append(subnet);
				queryStr.append("\"].subnets!Vlan.networkPorts.port!NetworkController");
				queryStr.append(".networkControllers!AssetServer{@resourceId}");
				List<Entity> assetServers = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
				if (assetServers != null && assetServers.size() > 0 ) {
					Set<String> resourceIds = new HashSet<String>();
					for(Entity assetServer : assetServers) {
						if(!resourceIds.contains(assetServer.get("resourceId"))) {
							resourceIds.add(assetServer.get("resourceId"));
						}
					}
					 return resourceIds.size();
				} else {
					return 0;
				}

			} else {
				//implement for ODB
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching asset servers for :" + subnet);
		} finally {
			rt.stop();
		}
		return 0;
	}

	/**
	 * 
	 * @param subnet
	 * @param useSource
	 * @return
	 */
	public String gatewayOfSubnet(String subnet, SOURCE useSource) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder("Subnet[@resourceId=\"");
				queryStr.append(subnet);
				queryStr.append("\"].gateway");
				ICMSEntity netwkAddrEntity = m_cmsManager.getClient().getSingleEntity(queryStr.toString(), new CMSClientContext());
				if (netwkAddrEntity != null) {
					return (String)(netwkAddrEntity.getFieldValue("resourceId"));
				}
			} else {
				//implement for ODB
			}
		} catch (Exception e) {
			logCmsLookupFailure(CmsFailureSeverity.WARN, this, "Failure fetching gateway for " + subnet, e);
		} finally {
			rt.stop();
		}
		return null;
	}

	/**
	 * get ServerSku by rack
	 * @param rack
	 * @param useSource
	 */
	public Entity serverConfigByRack(String rack, SOURCE useSource) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder("Rack[@resourceId=\"");
				queryStr.append(rack);
				queryStr.append("\"].assets.asset!AssetServer.configuredTo.supportedBy.supports");
				List<Entity> serverSkuList = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
				if(serverSkuList != null && serverSkuList.size() > 0) {
					return serverSkuList.get(0);
				}
			} else {
				//implement for ODB
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching server config for " + rack);
		} finally {
			rt.stop();
		}
		return null;
	}
	
	public String getSkuByRack(String rack, SOURCE useSource) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder("Rack[@resourceId=\"");
				queryStr.append(rack);
				queryStr.append("\"].assets.asset!AssetServer.configuredTo{@resourceId}");
				List<Entity> serverSkuList = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
				if(serverSkuList != null && serverSkuList.size() > 0) {
					return serverSkuList.get(0).get("resourceId");
				}
			} else {
				//implement for ODB
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching server config for " + rack);
		} finally {
			rt.stop();
		}
		return null;
	}
	
	public String getSkuByChassis(String chassisId) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();		
			StringBuilder queryStr = new StringBuilder("Asset[@resourceId=\"");
			queryStr.append(chassisId);
			queryStr.append("\"].assets!Rack.assets.asset!AssetServer.configuredTo{@resourceId}");
			List<Entity> serverSkuList = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if(serverSkuList != null && serverSkuList.size() > 0) {
				return serverSkuList.get(0).get("resourceId");
			}		
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching sku for chassis " + chassisId);
		} finally {
			rt.stop();
		}
		return null;
	}

	/**
	 * 
	 * @param asset
	 * @return
	 */
	public Entity serverConfigByAsset(String asset) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder("Asset[@resourceId=\"");
			queryStr.append(asset);
			queryStr.append("\"].asset!AssetServer.configuredTo.supportedBy.supports");
			List<Entity> serverSkuList = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if(serverSkuList != null && serverSkuList.size() > 0) {
				return serverSkuList.get(0);
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching server config for " + asset);
		} finally {
			rt.stop();
		}
		return null;
	}

	/**
	 * get rack manufacturer
	 * @param rack
	 * @param useSource
	 */
	public String manufacturerByRack(String rack, SOURCE useSource) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder("Rack[@resourceId=\"");
				queryStr.append(rack);
				queryStr.append("\"].assets.asset!AssetServer.configuredTo.supportedBy");
				List<Entity> hwModelList = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
				if(hwModelList != null && hwModelList.size() > 0) {
					return hwModelList.get(0).get("manufacturer").toLowerCase();
				}
			} else {
				//implement for ODB
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching server config for " + rack);
		} finally {
			rt.stop();
		}
		return null;
	}

	public String primaryMacByAsset(String assetid, SOURCE useSource) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder("Asset[@resourceId=\"");
				queryStr.append(assetid);
				queryStr.append("\"].asset!AssetServer.networkControllers[@ifIndex=1]");
				ICMSEntity nic = m_cmsManager.getClient().getSingleEntity(queryStr.toString(), new CMSClientContext());
				if(nic != null) {
					return (String)(nic.getFieldValue("resourceId"));
				}
			} else {
				//implement for ODB
			}
		} catch (Exception e) {
			logCmsLookupFailure(CmsFailureSeverity.WARN, this, "Failure fetching primary mac " + assetid, e);
		} finally {
			rt.stop();
		}
		return null;
	}
	
	
	
	public String diskInfoByAsset(String assetid, SOURCE useSource) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder("Asset[@resourceId=\"");
				queryStr.append(assetid);
				queryStr.append("\"].asset!AssetServer{@disk}");
				ICMSEntity asset = m_cmsManager.getClient().getSingleEntity(queryStr.toString(), new CMSClientContext());
				if(asset != null) {
					return (String)(asset.getFieldValue("disk"));
				}
			} else {
				//implement for ODB
			}
		} catch (Exception e) {
			logCmsLookupFailure(CmsFailureSeverity.WARN, this, "Failure fetching disk info for asset " + assetid, e);
		} finally {
			rt.stop();
		}
		return null;
	}

	public List<Entity> subnetByMac(String mac, SOURCE useSource) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("AssetServer.networkControllers[@resourceId=\"");
				queryStr.append(mac);
				queryStr.append("\"].port.networkPorts!Vlan[@vlanNumber=\"1\"].subnets[not exists @usedBy or @usedBy=\"stratus\"]");
				List<Entity> subnets = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
				if (subnets != null && subnets.size() > 0 ) {
					 return subnets;
				} else {
					throw new Exception("No subnet found by mac: " + mac);
				}

			} else {
				//implement for ODB
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching subnet for :" + mac);
		} finally {
			rt.stop();
		}
		return null;
	}

	public String bubbleByAsset(String assetid, SOURCE useSource) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder queryStr = new StringBuilder("Asset[@resourceId=\"");
				queryStr.append(assetid);
				queryStr.append("\"].asset!AssetServer.networkControllers.port");
				queryStr.append(".networkPorts!NetworkDevice.networkDevices!NetworkBubble");
				List<GenericCMSEntity> bubbles = 
						m_cmsManager.getClient().getEntities(queryStr.toString(), new CMSClientContext());
				if (bubbles != null) {
					return (String)(bubbles.get(0).getFieldValue("resourceId"));
				}
			} else {
				//implement for ODB
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching bubble for :" + assetid);
		} finally {
			rt.stop();
		}
		return null;
	}

	/**
	 * 
	 * @param ips
	 * @param useSource
	 */
	public void deleteNetworkAddres(List<String> ips, SOURCE useSource) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder ipStr = new StringBuilder();
				for(String ip : ips) {
					ipStr.append("\"").append(ip).append("\",");
				}
				ipStr.deleteCharAt(ipStr.length() - 1);
				StringBuilder queryStr = new StringBuilder("NetworkAddress[@resourceId in (");
				queryStr.append(ipStr).append(")]");
				CMSClientContext ctx = new CMSClientContext();
				List<GenericCMSEntity> netaddrList = 
						m_cmsManager.getClient().getEntities(queryStr.toString(), ctx);
				if (netaddrList != null) {
					for(GenericCMSEntity netaddr : netaddrList) {
						m_cmsManager.getClient().deleteEntity(netaddr, ctx);
					}
				}
				LOG.INFO(this, "Removed NetworkAddress: " + StringUtils.join(ips, ','));
			} else {
				//implement for ODB
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failed removing NetworkAddress: " + StringUtils.join(ips, ','));
		} finally {
			rt.stop();
		}
	}

	/**
	 * 
	 * @param ips
	 * @param useSource
	 */
	public void transferNetworkAddressOwnership(List<String> ips, String owner, SOURCE useSource) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			if (useCMS(useSource)) {
				StringBuilder ipStr = new StringBuilder();
				for(String ip : ips) {
					ipStr.append("\"").append(ip).append("\",");
				}
				ipStr.deleteCharAt(ipStr.length() - 1);
				StringBuilder queryStr = new StringBuilder("NetworkAddress[@resourceId in (");
				queryStr.append(ipStr).append(")]");
				CMSClientContext ctx = new CMSClientContext();
				List<GenericCMSEntity> netaddrList = 
						m_cmsManager.getClient().getEntities(queryStr.toString(), ctx);
				if (netaddrList != null) {
					for(GenericCMSEntity netaddr : netaddrList) {
						netaddr.setFieldValue("resourceOwner", owner);
						m_cmsManager.getClient().updateEntity(netaddr, ctx);
					}
				}
				LOG.INFO(this, "Transferred " + StringUtils.join(ips, ',') + " to " + owner);
			} else {
				//implement for ODB
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failed transfer " + StringUtils.join(ips, ',') + " to " + owner);
		} finally {
			rt.stop();
		}
	}

	/**
	 * VRF racks have 2+ vlans
	 * @param rackid
	 * @return
	 */
	public boolean isVrfRack(String rackid) {
		List<Entity> vlans = vlansByRack(rackid);
		return vlans.size() > 2;
	}

	/**
	 * get vlans by rackid
	 * @param rackid
	 * @return
	 */
	public List<Entity> vlansByRack(String rackid) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder("Rack[@resourceId=\"");
			queryStr.append(rackid);
			queryStr.append("\"].assets.asset!AssetServer.networkControllers.port");
			queryStr.append(".networkPorts!Vlan");
			return m_cmsManager.getClient().searchAll(queryStr.toString(), "vlanNumber");
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching bubble for :" + rackid);
		} finally {
			rt.stop();
		}
		return null;
	}

	/**
	 * 
	 * @param rack
	 * @return
	 */
	public Set<String> nativeVlansByRack(String rack) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder("Rack[@resourceId=\"");
			queryStr.append(rack);
			queryStr.append("\"].assets.asset!AssetServer.networkControllers[@ifIndex=1].port");
			List<Entity> portList = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if(portList != null && portList.size() > 0) {
				Set<String> nativeVlans = new HashSet<String>();
				for(Entity port : portList) {
					String nativeVlan = port.get("nativeVlan");
		            if(StringUtils.isBlank(nativeVlan) || "0".equals(nativeVlan)) {
		            	// workaround for invalid native vlan tag in cms
		            	nativeVlan = "1";
		            }
					nativeVlans.add(nativeVlan);
				}
				return nativeVlans;
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching native vlan for " + rack);
		} finally {
			rt.stop();
		}
		return null;
	}

	/**
	 * 
	 * @param assetid
	 * @return
	 */
	public String nativeVlanByAsset(String assetid) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder("Asset[@resourceId=\"");
			queryStr.append(assetid);
			queryStr.append("\"].asset!AssetServer.networkControllers[@ifIndex=1].port");
			List<Entity> portList = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if(portList != null) {
				if(portList.size() == 0) {
					throw new Exception("Primary interfaces not found");
				} else if(portList.size() > 1) {
					throw new Exception("Multiple primary interfaces are found");
				}
				Entity port = portList.get(0);
				String nativeVlan = port.get("nativeVlan");
		        if(StringUtils.isBlank(nativeVlan) || "0".equals(nativeVlan)) {
		        	// workaround for invalid native vlan tag in cms
		        	nativeVlan = "1";
		        }
				return nativeVlan;
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching native vlan for " + assetid);
		} finally {
			rt.stop();
		}
		return null;
	}

	/**
	 * get bridge groups by rackid
	 * @param rackid
	 * @return
	 */
	public List<String> bridgeGroupsByRack(String rackid) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder("Rack[@resourceId=\"");
			queryStr.append(rackid);
			queryStr.append("\"].assets.asset!AssetServer.networkControllers[@ifIndex=1].port");
			queryStr.append(".networkPorts!NetworkDevice.networkDevices!BridgeGroup");
			List<Entity> bgEntities = m_cmsManager.getClient().searchAll(queryStr.toString(), "resourceId");
			if(bgEntities == null || bgEntities.size() == 0) {
				return null;
			}
			List<String> bgs = new ArrayList<String>();
			for(Entity bg : bgEntities) {
				String name = bg.getName();
				if(name.startsWith("BG:")) {
					bgs.add(name.substring(3));
				} else {
					bgs.add(name);
				}
			}
			return bgs;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching bridge group for " + rackid);
		} finally {
			rt.stop();
		}
		return null;
	}
	
	/**
	 * retrieve tors bridge groups of rack
	 * @param rackid
	 * @return
	 */
	public List<String> bridgeGroupsWithFullNameByRack(String rackid){
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder("Rack[@resourceId=\"");
			queryStr.append(rackid);
			queryStr.append("\"].assets.asset!AssetServer.networkControllers[@ifIndex=1].port");
			queryStr.append(".networkPorts!NetworkDevice.networkDevices!BridgeGroup");
			List<Entity> bgEntities = m_cmsManager.getClient().searchAll(queryStr.toString(), "resourceId");
			if(bgEntities == null || bgEntities.size() == 0) {
				return null;
			}
			Set<String> bgs = new HashSet<>();
			for(Entity bg : bgEntities) {
				String name = bg.getName();
				bgs.add(name);
			}
			return new ArrayList<>(bgs);
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching bridge group for " + rackid);
		} finally {
			rt.stop();
		}
		return null;
	}

	/**
	 * get bridge group by subnet
	 * @param subnetCidr
	 * @return
	 */
	public String bridgeGroupBySubnet(String subnetCidr) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder("Subnet[@resourceId=\"");
			queryStr.append(subnetCidr);
			queryStr.append("\"].subnets!Vlan.vlans!BridgeGroup");
			List<Entity> bgEntities = m_cmsManager.getClient().searchAll(queryStr.toString(), "resourceId");
			if(bgEntities == null || bgEntities.size() == 0) {
				return null;
			} else {
				String name = bgEntities.get(0).getName();
				if(name.startsWith("BG:")) {
					name = name.substring(3);
				}
				return name;
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching bridge group for " + subnetCidr);
		} finally {
			rt.stop();
		}
		return null;
	}

	/**
	 * 
	 * @param assetId
	 * @return
	 */
	public String bridgeGroupByAsset(String assetId) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder("Asset[@resourceId=\"");
			queryStr.append(assetId)
				.append("\"].asset!AssetServer.networkControllers[@ifIndex=1].port")
				.append(".networkPorts!NetworkDevice.networkDevices!BridgeGroup");
			List<Entity> bgEntities = m_cmsManager.getClient().searchAll(queryStr.toString(), "resourceId");
			if(bgEntities == null || bgEntities.size() == 0) {
				return null;
			} else {
				String name = bgEntities.get(0).getName();
				if(name.startsWith("BG:")) {
					name = name.substring(3);
				}
				return name;
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching bridge group for " + assetId);
		} finally {
			rt.stop();
		}
		return null;
	}
	
	/***
	 * retrieve Tor bridge group of an asset 
	 * @param assetId
	 * @return
	 */
	public List<String> bridgeGroupsWithFullNameByAsset(String assetId){
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder("Asset[@resourceId=\"");
			queryStr.append(assetId)
				.append("\"].asset!AssetServer.networkControllers[@ifIndex=1].port")
				.append(".networkPorts!NetworkDevice.networkDevices!BridgeGroup");
			List<Entity> bgEntities = m_cmsManager.getClient().searchAll(queryStr.toString(), "resourceId");
			if(bgEntities == null || bgEntities.size() == 0) {
				return null;
			} else {
				Set<String> bgs = new HashSet<>();
				for(Entity bgEntity : bgEntities){
					String name = bgEntity.getName();
					bgs.add(name);
				}
				return new ArrayList<>(bgs);
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching bridge group for " + assetId);
		} finally {
			rt.stop();
		}
		return null;
	}
	
	public Entity getAssetFirmwareWisb(String assetId) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		if(StringUtils.isBlank(assetId)){
			return null;
		}
		String query = "Asset[@resourceId=\"" + assetId + "\"]{@resourceId}.asset!AssetServer{@bios.$bios_version,@bmc.$bmc_version}"
				+ ".configuredTo{@resourceId,@biosVersion.$latestversion,@bmcVersion.$latestversion}";
		LOG.DEBUG(this, "CMS query: " + query);
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(query);
			List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if (null != entities && entities.size() != 0) {
				return entities.get(0);
			}
			return null;

		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying asset firmware wisb info");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	public List<String> globalSecureAssets() {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder("ReservedResources[@label = \"Global-Secure\"].reservedResources!AssetServer.asset{@resourceId}");
			List<Entity> eassets = m_cmsManager.getClient().searchAll(queryStr.toString(), "resourceId");
			if (eassets == null || eassets.size() == 0) {
				return null;
			}
			List<String> assets = new ArrayList<String>();
			for (Entity e : eassets) {
				String asset = e.getName();
				if (!assets.contains(asset)) {
					assets.add(asset);
				}
			}
			return assets;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching global secure assets");
		} finally {
			rt.stop();
		}
		return null;
	}
	
	public void c3SecureAssets(String vpc, HashMap<String, String> hm) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder("VPC[@resourceId=\"");
			queryStr.append(vpc);
			queryStr.append("\"].vpc!Environment.environment!Compute.nodeServer.nodeServer!AssetServer");
			queryStr.append(".managementServer.nodeServer!AssetServer.asset{@resourceId}.allocatedCache{@resourceId}");
			List<Entity> eassets = m_cmsManager.getClient().searchAll(queryStr.toString(), "resourceId");
			if (eassets == null || eassets.size() == 0) {
				return;
			}
			for (Entity e : eassets) {
				String asset = e.getName();
				String rr = e.get("reservedResource");
				hm.put(asset, rr);
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching C3 secure assets");
		} finally {
			rt.stop();
		}
	}
	
	public EntityResult getNodeServerByLomIp(String lomIp) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		EntityResult r = new EntityResult();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("NodeLom[@resourceId=\"" + lomIp + "\"].lom!AssetServer.nodeServer{*}");
			List<Entity> entities = m_cmsManager.getClient().searchAll(queryStr.toString(), "resourceId");
			if (entities == null || entities.isEmpty()) {
				return null;
			}
			r.setResult(entities);
			return r;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying NodeServer by lom Ip.");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	
	public EntityResult getAssetByLomIp(String lomIp) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		EntityResult r = new EntityResult();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("NodeLom[@resourceId=\"" + lomIp + "\"].lom!AssetServer.asset{@resourceId}");
			List<Entity> entities = m_cmsManager.getClient().searchAll(queryStr.toString(), "resourceId");
			if (entities == null || entities.isEmpty()) {
				return null;
			}
			r.setResult(entities);
			return r;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying NodeServer by lom Ip.");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	
	public EntityResult getManufacturerByLomIp(String lomIp) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		EntityResult r = new EntityResult();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("NodeLom[@resourceId=\"" + lomIp + "\"].lom!AssetServer.asset{@manufacturer}");
			List<Entity> entities = m_cmsManager.getClient().searchAll(queryStr.toString(), "manufacturer");
			if (entities == null || entities.isEmpty()) {
				return null;
			}
			r.setResult(entities);
			return r;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying NodeServer by lom Ip.");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	 /**
     * @desc
     * The asset provides the Asset-level attributes for a physical AssetServer.  A virtual AssetServer does not necessarily
     * have a reference to the Asset on which it is located (some teams populate it and others dont) in which case the
     * Asset must be found via the AssetServers managementServer
     * @param uuid
     * @return
     */

    public String getAssetForVm(String uuid){

        RollingTimer rt = Timers.RT_SEARCH.copy();
        try{
            rt.start();
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("AssetServer[@resourceId=\"").
                    append(uuid).append("\"]+.asset{@resourceId}");

            List<Entity> assets = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
            if(null == assets || assets.isEmpty()){
                //virtual assetServer may not exists  directly associated asset, so search by managementServer
                queryStr = new StringBuilder();
                queryStr.append("AssetServer[@resourceId=\"").append(uuid).append("\"].managementServer.nodeServer!AssetServer.asset{@resourceId}");
                assets = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
            }
            if(null != assets && !assets.isEmpty()){
            	return null != assets.get(0)? assets.get(0).getName():null;
            }

        }catch(Exception e){
            LOG.WARN(this, e, "Failure fetching asset  for assetServer " + uuid);
        }finally {
            rt.stop();
        }

        return null;

    }
    
    /**
     * 
     * @param address could be LOMIP or ASSETID
     * @return
     */
	public Entity getPolicyGroupsByLomIp(String lomIp) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		String query = "NodeLom[@resourceId=\"" + lomIp + "\"].lom!AssetServer.policyGroups{*}";
		LOG.DEBUG(this, "CMS query: " + query);
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(query);
			List<Entity> entities = m_cmsManager.getClient().searchAll(queryStr.toString(), "resourceId");
			if (entities == null || entities.isEmpty()) {
				LOG.ERROR(this, "Cannot find the PolicyGroup for the asset");
				return null;
			}
			if (entities.size() != 1) {
				LOG.ERROR(this, "Duplication of PolicyGroup for the asset");
				return null;
			}
			return entities.get(0);
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying NodeServer by lom Ip.");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	 /**
     * 
     * @param address could be LOMIP or ASSETID
     * @return
     */
	public Entity getPolicyGroupsByAssetId(String assetId) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		String query = "Asset[@resourceId=\"" + assetId + "\"].asset!AssetServer.policyGroups{*}";
		LOG.DEBUG(this, "CMS query: " + query);
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(query);
			List<Entity> entities = m_cmsManager.getClient().searchAll(queryStr.toString(), "resourceId");
			if (entities == null || entities.isEmpty()) {
				LOG.ERROR(this, "Cannot find the PolicyGroup for the asset");
				return null;
			}
			if (entities.size() != 1) {
				LOG.ERROR(this, "Duplication of PolicyGroup for the asset");
				return null;
			}
			return entities.get(0);
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying NodeServer by lom Ip.");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	/**
	 * get spc pg from rack level with rackid provided
	 * @param rackid
	 * @return
	 */
	public EntityResult getPolicyGroupByRack(String rackid){
		try {
			EntityResult r = new EntityResult();
			String query = "Rack[@resourceId=\""+rackid+"\"].assets.asset!AssetServer.networkControllers.port.networkPorts!Vlan.subnets{@resourceId}.members!PolicyGroup{*}";
			List<Entity> entities = m_cmsManager.getClient().search(query.toString(), "resourceId");
			if(null != entities){
				r.setResult(entities);
			}
			return r;
		} catch (Exception e) {
			e.printStackTrace();
		}
		return null;
	}
	
	/**
	 * get spc pg from rack level with assetid provided
	 * @param assetid
	 * @return
	 */
	public EntityResult getPolicyGroupByAccompanyAsset(String assetid){
		try {
			String rackId = getRack(assetid, SOURCE.DEFAULT);
			return getPolicyGroupByRack(rackId);
		} catch (Exception e) {
			
		}
		return null;
	}

	/**
	 * 
	 * @param assetId
	 * @return
	 */
	public EntityResult getPolicyGroupFromSubnetByAssetId(String assetId) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		EntityResult r = new EntityResult();
		String query = "Asset[@resourceId=\"" + assetId + "\"].asset!AssetServer.networkControllers.port.networkPorts!Vlan.subnets.members!PolicyGroup{*}";
		LOG.DEBUG(this, "policygroup CMS query: " + query);
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(query);
			List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if (entities == null || entities.isEmpty()) {
				LOG.DEBUG(this, query + " no result return ");
				return null;
			}
			r.setResult(entities);
			return r;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying PolicyGroup by assetid "+ assetId);
			return null;
		} finally {
			rt.stop();
		}
	}
	
	
	public EntityResult getPolicyGroupFromSelectedSubnetOfAsset(String assetId,String subnet) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		EntityResult r = new EntityResult();
		String query = "Asset[@resourceId=\"" + assetId + "\"].asset!AssetServer.networkControllers.port.networkPorts!Vlan.subnets[@resourceId=\""+ subnet +"\"].members!PolicyGroup{*}";
		LOG.DEBUG(this, "CMS query: " + query);
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(query);
			List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if (entities == null || entities.isEmpty()) {
				LOG.DEBUG(this, query + " execution failed.");
				return null;
			}
			r.setResult(entities);
			return r;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying PolicyGroup from subnet "+subnet+" of asset "+assetId);
			return null;
		} finally {
			rt.stop();
		}
	}
	
	/**
	 * 
	 * @param assetId
	 * @param networkctrl
	 * @return EntityResult
	 */
	
	public Entity getPolicyGroupFromSelectedNetworkCtrlSubnetOfAssetId(String assetId, String networkctrl) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		if(StringUtils.isBlank(networkctrl)){
			return null;
		}
		String query = "Asset[@resourceId=\"" + assetId + "\"].asset!AssetServer.networkControllers[@resourceId=\""+networkctrl.toUpperCase()+"\"].port.networkPorts!Vlan.subnets.members!PolicyGroup{*}";
		LOG.DEBUG(this, "CMS query: " + query);
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(query);
			List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if (null != entities && entities.size() != 0) {
				return entities.get(0);
			}
			return null;
			
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying spc info");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	/**
	 * 
	 * @param address	could be lomIp or assetId.
	 * @return
	 */
	public EntityResult getPolicyGroupFromSubnetByLomIp(String lomIp) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		EntityResult r = new EntityResult();
		String query = "NodeLom[@resourceId=\"" + lomIp + "\"].lom!AssetServer.networkControllers.port.networkPorts!Vlan.subnets.members!PolicyGroup{*}";
		LOG.DEBUG(this, "CMS query: " + query);
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(query);
			List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if (entities == null || entities.isEmpty()) {
				LOG.ERROR(this, query + " execution failed.");
				return null;
			}
			r.setResult(entities);
			return r;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying NodeServer by lom Ip.");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	public Entity getPolicyGroup(String oid) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		String query = "PolicyGroup[@_oid=\"" + oid + "\"]{*}";
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(query);
			List<Entity> entities = m_cmsManager.getClient().searchAll(queryStr.toString(), "_oid");
			if (entities == null || entities.isEmpty()) {
				LOG.ERROR(this, query + " execution failed.");
				return null;
			}
			if (entities.size() != 1) {
				LOG.ERROR(this, "Duplication of PolicyGroup for the asset");
				return null;
			}
			return entities.get(0);
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying NodeServer by lom Ip.");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	
	public Entity getPolicyGroupById(String resourceId) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		String query = "PolicyGroup[@resourceId=\"" + resourceId + "\"]{*}";
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(query);
			List<Entity> entities = m_cmsManager.getClient().searchAll(queryStr.toString(), "resourceId");
			if (entities == null || entities.isEmpty()) {
				LOG.ERROR(this, query + " execution failed.");
				return null;
			}
			if (entities.size() != 1) {
				LOG.ERROR(this, "Duplication of PolicyGroup for the asset");
				return null;
			}
			return entities.get(0);
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying PolicyGroup by resourceId.");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	public Entity getAssetByLomMac(String mac) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		String query = "Asset[@ilomMacAddress=\"" + mac.toUpperCase() + "\" and @l1State!=\"EOL\"]";
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(query);
			List<Entity> entities = m_cmsManager.getClient().searchAll(queryStr.toString(), "resourceId");
			if (entities == null || entities.isEmpty()) {
				LOG.ERROR(this, query + " execution failed.");
				return null;
			}
			if (entities.size() != 1) {
				String assets = "[";
				for(Entity entity: entities){
					assets+=entity.getName()+",";
				}
				assets = assets.substring(0,assets.lastIndexOf(",")) + "]";
				throw new Exception("Duplication assets "+assets+" with same ilom macadress "+mac);
			}
			return entities.get(0);
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying Asset by iLomMacAddress.");
			throw e;
		} finally {
			rt.stop();
		}
	}
	
	public Entity getAnyAssetByLomMac(String mac) throws Exception {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		String query = "Asset[@ilomMacAddress=\"" + mac.toUpperCase() + "\"]";
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(query);
			List<Entity> entities = m_cmsManager.getClient().searchAll(queryStr.toString(), "resourceId");
			if (entities == null || entities.isEmpty()) {
				LOG.ERROR(this, query + " execution failed.");
				return null;
			}
			if (entities.size() != 1) {
				String assets = "[";
				for(Entity entity: entities){
					assets+=entity.getName()+",";
				}
				assets = assets.substring(0,assets.lastIndexOf(",")) + "]";
				throw new Exception("Duplication assets "+assets+" with same ilom macadress "+mac);
			}
			return entities.get(0);
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying Asset by iLomMacAddress.");
			throw e;
		} finally {
			rt.stop();
		}
	}
	
	
	public String[] getLomPortMacByAsset(String assetId) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		StringBuilder queryStr = new StringBuilder();
		queryStr.append("Asset[@resourceId=\"");
		queryStr.append(assetId);
        queryStr.append("\"].asset!AssetServer.networkControllers[not exists @ifIndex]");
        queryStr.append(".port{@macAddress}");        
		try {
			rt.start();
			List<Entity> entities = m_cmsManager.getClient().searchAll(queryStr.toString(), "macAddress");			
			if (entities != null && entities.size() > 0) {
                Entity az = entities.get(0);
                String result = az.get("macAddress");
                if(result!=null){
                	result = result.replaceAll("\\[", "");
                	result = result.replaceAll("\\]", "");
                	result = result.replaceAll("\"", "");
                	String[] tmp = result.split(",");
                	for(int i=0; i<tmp.length; i++){
                		if(tmp[i]!=null){
                			tmp[i]=tmp[i].trim();
                		}
                	}
                	return tmp;
                }
            }
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying getPortMacByAssetControllerMac");
		} finally {
			rt.stop();
		}
		return null;
	}
	
	public Entity getAssetByMac(String mac) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		String query = "Asset[@macAddress=\"" + mac.toUpperCase() + "\"]{*}";
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(query);
			List<Entity> entities = m_cmsManager.getClient().searchAll(queryStr.toString(), "resourceId");
			if (entities == null || entities.isEmpty()) {
				LOG.ERROR(this, query + " execution failed.");
				return null;
			}
			if (entities.size() != 1) {
				LOG.ERROR(this, "Duplication of Asset.");
				return null;
			}
			return entities.get(0);
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying Asset by iLomMacAddress.");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	public Entity getAssetFromFQDN(String fqdn) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		String query = "FQDN[@resourceId=\"" + fqdn + "\"].hostName!NodeServer.nodeServer!AssetServer.asset{*}";
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(query);
			List<Entity> entities = m_cmsManager.getClient().searchAll(queryStr.toString(), "resourceId");
			if (entities == null || entities.isEmpty()) {
				LOG.ERROR(this, query + " execution failed.");
				return null;
			}
			if (entities.size() != 1) {
				LOG.ERROR(this, "Duplication of Asset.");
				return null;
			}
			return entities.get(0);
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying Asset From NodeServer By FQDN.");
			return null;
		} finally {
			rt.stop();
		}
	}
	public List<Entity> getAssetFromNodeServer(String fqdn) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		String query = "NodeServer[@label=\""+fqdn+"\"].nodeServer!AssetServer.asset{*}";
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(query);
			List<Entity> entities = m_cmsManager.getClient().searchAll(queryStr.toString(), "resourceId");
			if (entities == null || entities.isEmpty()) {
				LOG.ERROR(this, query + " execution failed.");
				return null;
			}
			return entities;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying Asset From NodeServer By FQDN.");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	public Entity getLomFromNodeServer(String ip) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		String query = "NodeServer[@resourceId=\""+ip+"\"]{@label}.nodeServer!AssetServer[@type=\"bm\"]+.(lom{@resourceId} && asset{@serial,@resourceId})";
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(query);
			List<Entity> entities = m_cmsManager.getClient().searchAll(queryStr.toString(), "resourceId");
			if (entities == null || entities.isEmpty()) {
				LOG.ERROR(this, query + " execution failed.");
				return null;
			}
			return entities.get(0);
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying LOMIP From NodeServer By IP.");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	public Entity getAssetFromLomFQDN(String fqdn) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		String query = "FQDN[@resourceId=\"" + fqdn + "\"].hostName!NodeLom.lom!AssetServer.asset{*}";
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(query);
			List<Entity> entities = m_cmsManager.getClient().searchAll(queryStr.toString(), "resourceId");
			if (entities == null || entities.isEmpty()) {
				LOG.ERROR(this, query + " execution failed.");
				return null;
			}
			if (entities.size() != 1) {
				LOG.ERROR(this, "Duplication of Asset.");
				return null;
			}
			return entities.get(0);
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying Asset From NodeServer By FQDN.");
			return null;
		} finally {
			rt.stop();
		}
	}

	public List<Entity> getAssetsFromLomFQDN(String fqdn) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		String query = "FQDN[@resourceId=\"" + fqdn + "\"].hostName!NodeLom.lom!AssetServer.asset{*}";
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(query);
			List<Entity> entities = m_cmsManager.getClient().searchAll(queryStr.toString(), "resourceId");
			if (entities == null || entities.isEmpty()) {
				LOG.ERROR(this, query + " execution failed.");
				return null;
			}
			return entities;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying Asset From NodeServer By FQDN.");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	
	public List<Entity> getPhxLoms() {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		String query = "FQDN[@resourceId=~\"^phx.*\"]{@fqdn}.hostName!NodeLom{@resourceId}";
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(query);
			List<Entity> entities = m_cmsManager.getClient(300).searchAll(queryStr.toString(), "resourceId");
			if (entities == null || entities.isEmpty()) {
				LOG.ERROR(this, query + " execution failed.");
				return null;
			}
			return entities;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying Asset From NodeServer By FQDN.");
			return null;
		} finally {
			rt.stop();
		}
	}
	/**
	 * use parallel sequence instead of serializable sequence to get asset and
	 * rack information.
	 * 
	 * @param rackid
	 * @param assetid
	 * @return
	 */
	public Map<String, Entity> hardwares(final String rackid, final String assetid) {
		ExecutorService executor = PaasContext.newFixedThreadPool(3, 60000);
		List<Future<Entity>> tasks = new ArrayList<Future<Entity>>();
		Future<Entity> rackTask = executor.submit(new Callable<Entity>() {
			@Override
			public Entity call() throws Exception {
				EntityResult result = StateServer.getInstance().rack(rackid, false, StateServer.SOURCE.DEFAULT);
				Validate.isTrue((result.getTotalNum() == 1), String.format("Rack '%s' doesn't exist in CMS", rackid));
				final Entity rack = result.getSingle();
				rack.set("hardware_type", "rack");
				//LOG.INFO(Assets.class, rack.expand());
				return rack;
			}
		});
		tasks.add(rackTask);

		Future<Entity> assetTask = executor.submit(new Callable<Entity>() {
			@Override
			public Entity call() throws Exception {
				return asset(assetid, rackid);
			}
		});
		tasks.add(assetTask);

		Future<Entity> nodeserverTask = executor.submit(new Callable<Entity>() {
			@Override
			public Entity call() throws Exception {
				EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, true,
						StateServer.SOURCE.DEFAULT);
				Validate.isTrue((noderesult.getTotalNum() == 1),
						String.format("Asset '%s' doesn't exist in CMS", assetid));
				Entity nodeserver = noderesult.getSingle();
				nodeserver.set("hardware_type", "nodeserver");
				return nodeserver;
			}
		});
		tasks.add(nodeserverTask);

		Future<Entity> reservedResourcesTask = executor.submit(new Callable<Entity>() {
			@Override
			public Entity call() throws Exception {
				EntityResult reservedResources = StateServer.getInstance()
						.getAllReservedResourceIds(StateServer.SOURCE.DEFAULT);
				Collections.sort(reservedResources.getResult());
				Entity reservedResourcesEntity = new Entity("CMS", "ReservedResources", "ReservedResources");
				reservedResourcesEntity.addChildren("reservedResourceList", reservedResources.getResult());
				reservedResourcesEntity.set("hardware_type", "reservedResources");
				return reservedResourcesEntity;
			}
		});
		tasks.add(reservedResourcesTask);

		Map<String, Entity> res = new HashMap<String, Entity>();
		for (Future<Entity> task : tasks) {
			try {
				Entity hardware = task.get(60, TimeUnit.SECONDS);
				res.put(hardware.get("hardware_type"), hardware);
			} catch (Exception e) {
				LOG.ERROR(Assets.class, e, "Failed to get result from the task.");
			}
		}

		// resclaimResource
		try {
			executor.shutdown();
			if (!executor.isTerminated()) {
				executor.awaitTermination(10, TimeUnit.SECONDS);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Force to shutdown the executor.");
			executor.shutdownNow();
		}
		return res;
	}

	private static Entity asset(String assetid, String rackid) {
		EntityResult result = StateServer.getInstance().asset(rackid, assetid, StateServer.SOURCE.DEFAULT);
		if (Objects.nonNull(result) && result.hasError()) {
			throw new DataException(result.errorMessage(), result.getError());
		}
		Validate.isTrue((result.getTotalNum() == 1), String.format("Asset '%s' doesn't exist in CMS", assetid));
		Entity asset = result.getSingle();
		asset.set("hardware_type", "asset");
		//LOG.INFO(Assets.class, asset.expand());
		return asset;
	}
	
	public EntityResult spcEndpoints() {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		EntityResult r = new EntityResult();
//		String query = "PolicyGroup[@resourceId=~\"^spc.*\" and exists @policy or @resourceId=~\"^rno.*\" and exists @policy]{*}";
		String query = "PolicyGroup[@resourceId=~\"^(?!TechRefresh).*\" and exists @policy and @policyType=\"iaas\"]{*}";
		LOG.DEBUG(this, "CMS query: " + query);
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(query);
			List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if (entities == null || entities.isEmpty()) {
				LOG.ERROR(this, query + " execution failed.");
				return null;
			}
			List<Entity> result = new ArrayList<>();
			for(Entity entity : entities){
				if(StringUtils.containsIgnoreCase(entity.getName(), "spc")){
					result.add(entity);
				}
			}
			r.setResult(result);
			return r;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying PolicyGroups storing all SPC endpoints.");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	
	public EntityResult getLiteSpcEndpoints() {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		EntityResult r = new EntityResult();
		Map<String, Entity> cResult = (Map<String, Entity>)CacheManager.getInstance().get("spc.list");
		if(cResult!=null && cResult.size()>0) {
			List<Entity> valueList = cResult.entrySet()
				    .stream()
				    .map(Map.Entry::getValue)
				    .collect(java.util.stream.Collectors.toList());
			r.setResult(valueList);
			return r;
		}
		
		String query = "PolicyGroup[@policyType=\"iaas\"]{@resourceId, @policy}";
		LOG.DEBUG(this, "CMS query: " + query);
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(query);
			List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if (entities == null || entities.isEmpty()) {
				LOG.ERROR(this, query + " execution failed.");
				return null;
			}
			List<Entity> result = new ArrayList<>();
			Map<String, Entity> spcMap = new HashMap<String, Entity>();
			for(Entity entity : entities){
				if(!StringUtils.containsIgnoreCase(entity.getName(), "TechRefresh") && StringUtils.containsIgnoreCase(entity.getName(), "spc") && StringUtils.isNotBlank(entity.get("policy"))){
					result.add(entity);
					spcMap.put(entity.getName(), entity);
				}
			}
			if(spcMap.size()>0) {
				CacheManager.getInstance().set("spc.list", spcMap, 3600);
			}
			r.setResult(result);
			return r;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying PolicyGroups storing all SPC endpoints.");
			return null;
		} finally {
			rt.stop();
		}
	}

	/**
	 * 
	 * @param subnet    subnet cidr
	 * @return
	 */
	public EntityResult getPolicyGroupBySubnet(String subnet) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		EntityResult r = new EntityResult();
		String query = "Subnet[@resourceId=\"" + subnet + "\"].members!PolicyGroup[@policyType=\"iaas\"]{@resourceId,@policy}";
		LOG.DEBUG(this, "CMS query: " + query);
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(query);
			List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if (entities == null || entities.isEmpty()) {
				LOG.ERROR(this, query + " execution failed.");
				return null;
			}
			r.setResult(entities);
			return r;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying NodeServer by lom Ip.");
			return null;
		} finally {
			rt.stop();
		}
	}

	public String getIronicHostBySubnets(List<String> subnets) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		String concatSubnets = StringUtils.join(subnets, "\",\"");
		String query = "Subnet[@resourceId in (\"" + concatSubnets + "\")].members!PolicyGroup[@policyType=\"iaas\"]{@resourceId,@policy}";
		LOG.DEBUG(this, "CMS query: " + query);
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append(query);
			List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");
			if (entities == null || entities.isEmpty()) {
				LOG.ERROR(this, query + " execution failed.");
				return null;
			}
			Set<String> ironicFqdns = new HashSet<String>();
			for(Entity entity : entities) {
				ironicFqdns.add(StringUtils.substringBetween(entity.get("policy"), "\"ironic_fqdn\":\"", "\""));
			}
			if(ironicFqdns.size() > 1) {
				throw new Exception("Different SPC PolicyGroups found by subnets: " + StringUtils.join(subnets, ','));
			}
			return ironicFqdns.iterator().next();
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying Ironic FQDN (SPC) by subnets " + StringUtils.join(subnets, ','));
			return null;
		} finally {
			rt.stop();
		}
	}

	public String getDataCenterByRack(String rackid) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder("Rack[@resourceId=\"");
			queryStr.append(rackid);
			queryStr.append("\"].racks!Row.rows!Room.rooms!DataCenter");
			ICMSEntity dataCenter = m_cmsManager.getClient().getSingleEntity(queryStr.toString(), new CMSClientContext());
			if(dataCenter != null) {
				return (String)(dataCenter.getFieldValue("resourceId"));
			}
		} catch (Exception e) {
			logCmsLookupFailure(CmsFailureSeverity.ERROR, this, "Failed to query data center of " + rackid, e);
		} finally {
			rt.stop();
		}
		return null;
	}

	public String getDataCenterByAsset(String assetid) {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			StringBuilder queryStr = new StringBuilder("Asset[@resourceId=\"");
			queryStr.append(assetid);
			queryStr.append("\"].assets!Rack.racks!Row.rows!Room.rooms!DataCenter");
			ICMSEntity dataCenter = m_cmsManager.getClient().getSingleEntity(queryStr.toString(), new CMSClientContext());
			if(dataCenter != null) {
				return (String)(dataCenter.getFieldValue("resourceId"));
			}
		} catch (Exception e) {
			logCmsLookupFailure(CmsFailureSeverity.ERROR, this, "Failed to query data center of " + assetid, e);
		} finally {
			rt.stop();
		}
		return null;
	}
	
	/**
	 * get All Availability zones from CMS
	 * @return Set<String>
	 */
	public final Set<String> getAllAvailabilityZones() {
		try {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("Region.dataCenters{@resourceId}");
				List<Entity> azEntities =  m_cmsManager.getClient().searchAll(
						queryStr.toString(), "resourceId");
				
				 return StateServerUtil.convertListToSet(azEntities);
				
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching All Availability Zones from CMS" );
		}
		return null;
	}
	
	/**
	 * get All Regions from CMS
	 * @return Set<String>
	 */
	public final Set<String> getAllRegions() {
		try {
				StringBuilder queryStr = new StringBuilder();
				queryStr.append("Region{@resourceId}");
				List<Entity> regEntities =  m_cmsManager.getClient().searchAll(
						queryStr.toString(), "resourceId");
				
				 return StateServerUtil.convertListToSet(regEntities);
				
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure fetching All Availability Zones from CMS" );
		}
		return null;
	}
	
	
	public List<Entity>  getallNodeServersWithSamelabel() {
		RollingTimer rt = Timers.RT_SEARCH.copy();
		String query = "NodeServer<@label>[$count()>1 and not @label=~\"^monterey.*?\"]{@label,$count()}";
		LOG.DEBUG(this, "CMS query: " + query);
		try {
			rt.start();
			List<Entity> entities = m_cmsManager.getClient().searchAll(query);
			if (entities == null || entities.isEmpty()) {
				LOG.ERROR(this, query + " execution failed.");
				return null;
			}
			return entities;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying NodeServer");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	/**
	 * get assets resides in the same chassis
	 * @param parentTag
	 * @param rackid
	 * @return
	 */
	public List<Entity> getAllAssetsWithinSameChassis(String parentTag,String rackid){
		String query = "Asset[@parentTag=\""+parentTag+"\" and @assetType=\"Server\"]{@resourceId}.assets!Rack[@resourceId=\""+rackid+"\"]";
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			List<Entity> entities = m_cmsManager.getClient().searchAll(query);
			if (entities == null || entities.isEmpty()) {
				LOG.ERROR(this, query + " execution failed.");
				return null;
			}
			return entities;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying NodeServer");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	public String getChassisAssetIdByAsset(String assetId){
		String query = "Asset[@assetTag =& Asset[@resourceId=\""+assetId+"\"]{@parentTag} and @assetType=\"Server Chassis\"]{@resourceId}";
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			List<Entity> entities = m_cmsManager.getClient().searchAll(query);
			if (entities != null && entities.size()>0) {
				return entities.get(0).get("resourceId");
			}
			return null;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying getChassisTag");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	public String getChassisTagByAsset(String assetId){
		String query = "Asset[@assetTag =& Asset[@resourceId=\""+assetId+"\"]{@parentTag} and @assetType=\"Server Chassis\"]{@assetTag}";
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			List<Entity> entities = m_cmsManager.getClient().searchAll(query);
			if (entities != null && entities.size()>0) {
				return entities.get(0).get("tag");
			}
			return null;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying getChassisTag");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	public List<String> getAssetListByChassisTag(String chassisTag){
		String query = "Asset[@parentTag = \""+chassisTag+"\" and @assetType=\"Server\"]{@resourceId}";
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			List<Entity> entities = m_cmsManager.getClient().searchAll(query);
			List<String> res = new ArrayList<String>();
			if (entities != null && entities.size()>0) {
				for(Entity e: entities) {
					res.add(e.get("resourceId"));
				}
			}
			return res;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying getChassisTag");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	public String getRackIdByChassis(String chassisTag){
		String query = "Asset[@assetTag = \""+chassisTag+"\"].assets!Rack{@resourceId}";
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			List<Entity> entities = m_cmsManager.getClient().searchAll(query);
			if (entities != null || entities.size()>0) {
				return entities.get(0).get("resourceId");
			}
			return null;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying getRackId");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	public String getAssetIdByChassisTag(String chassisTag){
		String query = "Asset[@assetTag = \""+chassisTag+"\"]{@resourceId}";
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			List<Entity> entities = m_cmsManager.getClient().searchAll(query);
			if (entities != null || entities.size()>0) {
				return entities.get(0).get("resourceId");
			}
			return null;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying getAssetIdByChassisTag");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	
	public String getRackAssetIdByRackId(String rackId){
		String query = "Asset[@locationCode =& Rack[@resourceId = \""+rackId+"\"]{@location} and @assetType=\"Rack\"]{@resourceId}";
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			List<Entity> entities = m_cmsManager.getClient().searchAll(query);
			if (entities != null || entities.size()>0) {
				return entities.get(0).get("resourceId");
			}
			return null;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying getRackAssetIdByRackId");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	
	public List<Entity> getAsset(String assetid){		
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			String query = "Asset[@assetType=\"Server\" and @resourceId=\""+assetid.toUpperCase()+"\"]{@resourceId,@rackUnitNo,@assetTag}";
			rt.start();
			List<Entity> entities = m_cmsManager.getClient().searchAllWithHint(query, 1);
			if (entities == null || entities.isEmpty()) {
				LOG.ERROR(this, query + " execution failed.");
				return null;
			}
			return entities;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying NodeServer");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	
	public String getRRBySerial(String serial){
		if(StringUtils.isBlank(serial)) {
			return null;
		}
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			String query = "Asset[@serial=\""+serial+"\"].allocatedCache{@resourceId}";
			rt.start();
			List<Entity> entities = m_cmsManager.getClient().searchAll(query);
			if (entities != null && entities.size()>0) {
				return entities.get(0).get("resourceId");
			}			
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying RR");			
		} finally {
			rt.stop();
		}
		return null;
	}
	
	
	public String getRRByAsset(String assetId){
		if(StringUtils.isBlank(assetId)) {
			return null;
		}
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			String query = "Asset[@resourceId=\""+assetId+"\"].allocatedCache{@resourceId}";
			rt.start();
			List<Entity> entities = m_cmsManager.getClient().searchAll(query);
			if (entities != null && entities.size()>0) {
				return entities.get(0).get("resourceId");
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying RR");			
		} finally {
			rt.stop();
		}
		return null;
	}
	
	public String getRRByRack(String rackId){
		if(StringUtils.isBlank(rackId)) {
			return null;
		}
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			String query = "Rack[@resourceId=\""+rackId+"\"].assets.allocatedCache{@resourceId}";
			rt.start();
			List<Entity> entities = m_cmsManager.getClient().searchAll(query);
			if (entities != null && entities.size()>0) {
				return entities.get(0).get("resourceId");
			}			
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying RR");			
		} finally {
			rt.stop();
		}
		return null;
	}
	
	public String getRRByFQDN(String fqdn){	
		if(StringUtils.isBlank(fqdn)) {
			return null;
		}
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			String query = "NodeServer[@label=\""+fqdn+"\"].nodeServer!AssetServer.reservedResources{@resourceId}";
			rt.start();
			List<Entity> entities = m_cmsManager.getClient().searchAll(query);
			if (entities != null && entities.size()>0) {
				return entities.get(0).get("resourceId");
			}			
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying RR");			
		} finally {
			rt.stop();
		}
		return null;
	}
	
	
	public String getRRByServerIP(String ip){	
		if(StringUtils.isBlank(ip)) {
			return null;
		}		
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			String rr = (String) CacheManager.getInstance().get("cms.rr."+ip);
			if(StringUtils.isNotBlank(rr)){
				return rr;
			}
			String query = "NodeServer[@resourceId=\""+ip+"\"].nodeServer!AssetServer.reservedResources{@resourceId}";
			rt.start();
			List<Entity> entities = m_cmsManager.getClient().searchAll(query);			
			if (entities != null && entities.size()>0) {
				String res = entities.get(0).get("resourceId");
				if(StringUtils.isNotBlank(res)) {
					CacheManager.getInstance().set("cms.rr."+ip, res, 3600*24);
					return res;
				}				
			}	
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure getRRByServerIP");			
		} finally {
			rt.stop();
		}
		return null;
	}
	
	public String sddzGetRRByServerIP(String ip){	
		if(StringUtils.isBlank(ip)) {
			return null;
		}		
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			String rr = (String) CacheManager.getInstance().get("cms.rr."+ip);
			if(StringUtils.isNotBlank(rr)){
				return rr;
			}
			String query = "NodeServer[@resourceId=\""+ip+"\"].nodeServer!AssetServer.reservedResources{@resourceId}";
			rt.start();
			List<Entity> entities = m_cmsManager.getSDDZClient().searchAll(query);			
			if (entities != null && entities.size()>0) {
				String res = entities.get(0).get("resourceId");
				if(StringUtils.isNotBlank(res)) {
					CacheManager.getInstance().set("cms.rr."+ip, res, 3600*24);
					return res;
				}				
			}	
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure getRRByServerIP");			
		} finally {
			rt.stop();
		}
		return null;
	}
	
	
	public String getRRByLomIP(String ip){			
		if(StringUtils.isBlank(ip)) {
			return null;
		}		
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			String rr = (String) CacheManager.getInstance().get("cms.rr."+ip);
			if(StringUtils.isNotBlank(rr)){
				return rr;
			}
			String query = "NodeLom[@resourceId=\""+ip+"\"].lom!AssetServer.reservedResources{@resourceId}";
			rt.start();
			List<Entity> entities = m_cmsManager.getClient().searchAll(query);
			if (entities != null && entities.size()>0) {
				String res = entities.get(0).get("resourceId");
				if(StringUtils.isNotBlank(res)) {
					CacheManager.getInstance().set("cms.rr."+ip, res, 3600*24);
					return res;
				}				
			}			
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure getRRByLomIP");			
		} finally {
			rt.stop();
		}
		return null;
	}
	
	public List<Entity> getAllAssetsWithinSameRack(String rackid){
		String query = "Asset[@assetType=\"Server\"]{@resourceId,@rackUnitNo,@assetTag}.assets!Rack[@resourceId=\""+rackid+"\"]";
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			List<Entity> entities = m_cmsManager.getClient().searchAllWithHint(query, 1);
			if (entities == null || entities.isEmpty()) {
				LOG.ERROR(this, query + " execution failed.");
				return null;
			}
			return entities;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying NodeServer");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	public List<Entity> getAllAssetsWithinSameRackRow(String rowid){
		String query = "Asset[@assetType=\"Server\"]{@resourceId,@rackUnitNo,@assetTag}.assets!Rack.racks!Row[@resourceId=\""+rowid+"\"]";
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			List<Entity> entities = m_cmsManager.getClient().searchAllWithHint(query, 1);
			if (entities == null || entities.isEmpty()) {
				LOG.ERROR(this, query + " execution failed.");
				return null;
			}
			return entities;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying NodeServer");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	
	public List<Entity> getAllAssetsWithinSameRackRoom(String roomid){
		String query = "Asset[@assetType=\"Server\"]{@resourceId,@rackUnitNo,@assetTag}.assets!Rack.racks!Row.rows!Room[@resourceId=\""+roomid+"\"]";
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			List<Entity> entities = m_cmsManager.getClient().searchAllWithHint(query, 1);
			if (entities == null || entities.isEmpty()) {
				LOG.ERROR(this, query + " execution failed.");
				return null;
			}
			return entities;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying NodeServer");
			return null;
		} finally {
			rt.stop();
		}
	}
	
	public List<GenericCMSEntity> getInvalidNodelom(){
		StringBuffer query = new StringBuffer();
		List<String> invalidPatterns = PaasContext.getListByComma("invalid.lomip.patterns");
		query.append("NodeLom[");
		int index = 0;
		for(String invalidPattern : invalidPatterns){
			if(index < invalidPatterns.size() - 1){
				query.append("@resourceId =~ \"^").append(invalidPattern).append(".*\" or ");
			}else{
				query.append("@resourceId =~  \"^").append(invalidPattern).append(".*\"");
			}
			++index;
		}
		query.append("]{@resourceId}.lom!AssetServer.asset{@resourceId}");
		
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			List<GenericCMSEntity>  entities = m_cmsManager.getClient().getEntities(query.toString(), new CMSClientContext());
			if (entities == null || entities.isEmpty()) {
				LOG.ERROR(this, query + " execution failed.");
				return null;
			}
			return entities;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure querying NodeServer");
			return null;
		} finally {
			rt.stop();
		}
	}

	public boolean isLegacyEazNetwork(List<String> subnets) {
		for(String subnet : subnets) {
			EntityResult pg = this.getPolicyGroupBySubnet(subnet);
			if(pg == null) {
				continue;
			}
			String endpoint = SPCCommonService.spcEndpoint(pg, "spc_fqdn");
			if(StringUtils.contains(endpoint, "eaz")) {
				return true;
			}
		}
		return false;
	}
	
	
	 public EntityResult getAssetFromTag(String tag, SOURCE useSource) throws Exception {
        EntityResult r = new EntityResult();
        RollingTimer rt = Timers.RT_ASSET.copy();
        try {
            rt.start();
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("Asset[@assetTag=\"");
                queryStr.append(StateServerUtil.getCMSId(tag));
                queryStr.append("\"]");
                r.setMetadata("CMS-Query", queryStr.toString());

                List<Entity> assets = m_cmsManager.getClient().search(queryStr.toString(),
                        "resourceId");
                if (assets != null && assets.size()>0) {
                    if (assets.size() > 1) {
                        throw new Exception("Multiple assets found for the same serial " + tag);
                    } else {
                        Entity asset = assets.get(0);
                        r.setResult(asset);
                        return r;
                    }
                }
            }
        }finally {
            rt.stop();
        }
        return null;
    }

    public EntityResult getAssetFromId(String assetid, SOURCE useSource) throws Exception {
        EntityResult r = new EntityResult();
        RollingTimer rt = Timers.RT_ASSET.copy();
        try {
            rt.start();
            if (useCMS(useSource)) {
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("Asset[@resourceId=\"");
                queryStr.append(StateServerUtil.getCMSId(assetid));
                queryStr.append("\"]");
                r.setMetadata("CMS-Query", queryStr.toString());

                List<Entity> assets = m_cmsManager.getClient().search(queryStr.toString(),
                        "resourceId");
                if (assets != null) {
                    if (assets.size() > 1) {
                        throw new Exception("Multiple assets found for the same ID " + assetid);
                    } else {
                        Entity asset = assets.get(0);
                        r.setResult(asset);
                        return r;
                    }
                }
            }
        }finally {
            rt.stop();
        }
        return null;
    }
    
    public List<Entity> devicesInfoByBubble(String bubbleId, SOURCE useSource) throws Exception {
         RollingTimer rt = Timers.RT_SEARCH.copy();

        List<Entity> resultEntity = new ArrayList<Entity>();
        try {
            rt.start();
            if (useCMS(useSource)) {

                StringBuilder queryStr = new StringBuilder("NetworkBubble[@resourceId=\"");
                queryStr.append(bubbleId);
                queryStr.append("\"].networkDevices.networkPorts");

                resultEntity = m_cmsManager.getClient().search(queryStr.toString(),
                        "resourceId");


            }

        } catch (Exception e) {
            LOG.WARN(this, e, "Failure fetching devicesInfoByBubble for :" + bubbleId);
        } finally {
            rt.stop();
        }
        return resultEntity;
    }
    
    public List<Entity> getObjects(String query) {
    	List<Entity> elist = new ArrayList<Entity>();
		RollingTimer rt = Timers.RT_SEARCH.copy();
		try {
			rt.start();
			//r.setMetadata("CMS-Query", query);
			elist = m_cmsManager.getClient().searchAll(query, "resourceId");
			return elist;
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure querying objects from query: " + query);
		}
		return null;
	}
}
