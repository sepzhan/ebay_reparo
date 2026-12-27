package com.ebay.cloud.reparo.stateserver;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import com.ebay.cloud.reparo.config.PaasContext;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cms.CMSManager;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

/*
 * Query for all "state" relating to application services.
 */
public class StateServerApp {

    private final StateServer m_stateServer;
    private final CMSManager m_cmsManager;

    private static final class Timers
    {
        public static final RollingTimer
            RT_APPSERVICES = RollingTimer.getTimer("StateServer.ApplicationServices",
                "List Application Services for environment"),
            RT_APPSERVICE = RollingTimer.getTimer("StateServer.ApplicationService",
                "Get an Application Service"),
            RT_INSTANCE = RollingTimer.getTimer("StateServer.ServicesInstance",
                "Get Service Instance"),
            RT_INSTANCES = RollingTimer.getTimer("StateServer.ServicesInstances",
                "List Service Instances for an app service");
    }

    public StateServerApp(StateServer stateServer) {
        m_stateServer = stateServer;
		m_cmsManager = stateServer.getCMSManager();
        LOG.INFO(this, "Initialized successfully.");
    }

    public Entity environment(final String environmentId) throws Exception {
        try {
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("Environment[@resourceId=\"");
            queryStr.append(environmentId).append("\"]");
            queryStr.append("{@label,@managedBy,@resourceId,");
            queryStr.append("@_createtime,@_lastmodified}");
            queryStr.append(".classOfService{@resourceId}");
            List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(),
                "resourceId");

            if (entities != null && entities.size() == 1) {
                Entity e = entities.get(0);
                return e;
            }
        } catch (Exception mnfe) {
            // Ignore, no environment
        }
        return null;
    }

    private void applicationServiceExtensions(List<Entity> entities) {
        if (entities == null) {
            return;
        }

        // Override the managed by for our purposes
        for (Entity e : entities) {
            if (StateConstants.RESOURCE_OWNER_Cassini.equals(e.get(StateConstants.RESOURCE_OWNER))) {
                e.set(StateConstants.MANAGEDBY, StateConstants.MANAGEDBY_Cassini);
            } else if (StateConstants.RESOURCE_OWNER_CLAW.equals(e.get(StateConstants.RESOURCE_OWNER))) {
                if ("hadoop".equalsIgnoreCase(e.get(StateConstants.ARCHITECTURE))) {
                    e.set(StateConstants.MANAGEDBY, StateConstants.MANAGEDBY_Hadoop);
                } else {
                    e.set(StateConstants.MANAGEDBY, StateConstants.MANAGEDBY_CLAW);
                }
            }
        }
    }

    public boolean applicationServiceExists(final String label) {
    	try {
             StringBuilder queryStr = new StringBuilder();
             queryStr.append("ApplicationService[@label=\"");
             queryStr.append(label).append("\"]");
             List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(),
                 "resourceId");
             if (entities != null && entities.size() > 0) {
                 return true;
             }
         } catch (Exception mnfe) {
             // Ignore, no environment
        	 LOG.INFO(this, "Application Service not found:"+label);
         }
         return false;
    }
    
    public EntityResult applicationServices(final String env, final String managedBy,
        final String resourceOwner, boolean liveOnly, boolean prodOnly) 
        throws Exception {

        EntityResult r = new EntityResult();
        RollingTimer rt = Timers.RT_APPSERVICES.copy();
        try {
            rt.start();
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("ApplicationService");
            boolean filtering = false;
            if (liveOnly) {
                if (!filtering) {
                    filtering = true;
                    queryStr.append("[");
                } else {
                    queryStr.append(" and ");
                }
                queryStr.append("@lifeCycleState=\"LIVE\"");
            }
            if (!StringUtils.isBlank(resourceOwner)) {
                if (!filtering) {
                    filtering = true;
                    queryStr.append("[");
                } else {
                    queryStr.append(" and ");
                }
                queryStr.append("@resourceOwner=\"");
                queryStr.append(resourceOwner).append("\"");
            }
            if (filtering) {
                queryStr.append("]");
            }
            queryStr.append("{@resourceId,@_createtime,@_lastmodified,@_comment,");
            queryStr.append("@applicationId,@architecture,@label,@nugget,");
            queryStr.append("@resourceOwner,");
            queryStr.append("@activeManifestRef,");
            queryStr.append("@activeManifestRef._lastmodified,");
            queryStr.append("@lifeCycleState,");
            queryStr.append("@lifeCycleState._lastmodified,");
            queryStr.append("@description,@userData,@serviceInstances._length}");
            queryStr.append(".environment");
            filtering = false;
            if (!StringUtils.isBlank(env)) {
                if (!filtering) {
                    filtering = true;
                    queryStr.append("[");
                } else {
                    queryStr.append(" and ");
                }
                queryStr.append("@resourceId=\"");
                queryStr.append(StateServerUtil.getCMSId(env)).append("\"");
            }
            if (!StringUtils.isBlank(managedBy)) {
                if (!filtering) {
                    filtering = true;
                    queryStr.append("[");
                } else {
                    queryStr.append(" and ");
                }
                queryStr.append("@managedBy=\"").append(managedBy).append("\"");
            }
            if (filtering) {
                queryStr.append("]");
            }
            queryStr.append("{@resourceId,@managedBy,@label}.(");
            queryStr.append("account{@resourceId,@accountType,@dl,@label} && ");
            queryStr.append("classOfService{@resourceId}");
            queryStr.append(")");
            r.setMetadata("CMS-Query", queryStr.toString());
            List<Entity> entities = m_cmsManager.getClient().searchAll(queryStr.toString(), "resourceId");
            applicationServiceExtensions(entities);
            r.setResult(entities);
            // Post-filter result block with COS Production
            if (prodOnly) {
                return r.applyFilter("classOfService:*Production", false);
            }
            
        } catch (Exception mnfe) {
            // Ignore, no application services
        } finally {
            rt.stop();
        }
        return r;
    }

    public EntityResult applicationService(final String serviceid) 
        throws Exception {
        EntityResult r = new EntityResult();
        RollingTimer rt = Timers.RT_APPSERVICE.copy();
        try {
            rt.start();
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("ApplicationService[@resourceId=\"");
            queryStr.append(StateServerUtil.getCMSId(serviceid));
            queryStr.append("\"]{");
            queryStr.append("@resourceId,@_createtime,@_lastmodified,");
            queryStr.append("@applicationId,@architecture,@label,@nugget,");
            queryStr.append("@resourceOwner,");
            queryStr.append("@activeManifestRef,");
            queryStr.append("@activeManifestRef._lastmodified,");
            queryStr.append("@lifeCycleState,");
            queryStr.append("@lifeCycleState._lastmodified,");
            queryStr.append("@description,@resourceOwner,");
            queryStr.append("@userData,@serviceInstances._length}+.(");
            queryStr.append("environment{@resourceId,@label,@managedBy}.(");
            queryStr.append("account{@resourceId,@accountType,@dl,@description,@label} && ");
            queryStr.append("classOfService{@resourceId}) && ");
            queryStr.append("application.consumer.owner{@resourceId,@loginName,@phone}.manager{@loginName,@phone} && application.dedicatedTeam{@resourceId, @dl} && application.applications!OnCallService{@email}");
            queryStr.append(" && applicationServices!Topology{@resourceId}");
            queryStr.append(")");
            r.setMetadata("CMS-Query", queryStr.toString());
            
            List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(),
                "resourceId");
            applicationServiceExtensions(entities);
            r.setResult(entities);      
        } catch (Exception mnfe) {
            // Ignore, no service metadata
        } finally {
            rt.stop();
        }
        return r;
    }
    
    public boolean searchApplicationServiceWithAppid(final String appsvcid) 
            throws Exception {
            EntityResult r = new EntityResult();
            RollingTimer rt = Timers.RT_APPSERVICE.copy();
            try {
                rt.start();
                StringBuilder queryStr = new StringBuilder();
                queryStr.append("ApplicationService[@applicationId=\"");
                queryStr.append(StateServerUtil.getCMSId(appsvcid));
                queryStr.append("\"]{*}");
                r.setMetadata("CMS-Query", queryStr.toString());
                
                List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
                if (entities != null && entities.size() > 0) {
                    return true;
                }  
            } catch (Exception mnfe) {
                // Ignore, no service metadata
            } finally {
                rt.stop();
            }
            return false;
        }

    
    public void escalationInfo(Entity entity, String appsvcid) throws Exception {
        if ((entity == null) || StringUtils.isBlank(appsvcid)) {
            return;
        }
        try {
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("ApplicationService[@resourceId=\"");
            queryStr.append(StateServerUtil.getCMSId(appsvcid));
            queryStr.append("\"]");
            
            queryStr.append("+.(application.consumer.owner{@resourceId,@loginName,@phone}.manager{@loginName,@phone} && application.dedicatedTeam{@resourceId, @dl} && application.applications!OnCallService{@email})");

            List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(),
                "resourceId");
            
            
            
            
            
            if (entities == null || entities.size() == 0) {
                return;
            }
            Entity escalation = entities.get(0);
            entity.set(StateConstants.CONTACT, escalation.get(StateConstants.CONTACT));
            entity.set(StateConstants.CONTACTNUMBER, escalation.get(StateConstants.CONTACTNUMBER));
            if (!StringUtils.isBlank(escalation.get(StateConstants.TEAMDL))) {
                entity.set(StateConstants.TEAMDL, escalation.get(StateConstants.TEAMDL));
            } else {
                entity.set(StateConstants.TEAMDL, escalation.get(StateConstants.DEDICATEDTEAMLEADDL));
            }
            entity.set(StateConstants.ESCALATION, escalation.get(StateConstants.ESCALATION));
            entity.set(StateConstants.ESCALATIONNUMBER, escalation.get(StateConstants.ESCALATIONNUMBER));
            entity.set(StateConstants.USERID, escalation.get(StateConstants.USERID));
        } catch (Exception e) {
            LOG.DEBUG(this, e, "Failure querying escalation details: " + appsvcid);
        }
    }
    
    public Entity escalationByUser(String userid) {
        if (StringUtils.isBlank(userid)) {
            return null;
        }
        try {
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("Escalation[@resourceId=\"");
            queryStr.append(userid);
            queryStr.append("\"]");
            List<Entity> entities = m_cmsManager.getClient().search(queryStr.toString(),
                "resourceId");
            if (entities != null && entities.size() == 1) {
                Entity e = entities.get(0);
                return e;
            }
        } catch (Exception e) {
            LOG.ERROR(this, "Failed to get escalation for user:"+userid);
        }
        return null;
    }
    
    private void buildTier(Entity entity, String tier, List<Entity> accessPoints,
        boolean dedup) {
        if (accessPoints == null || accessPoints.size() == 0) {
            return;
        }

        HashSet<String> tiers = new HashSet<String>();
        List<Entity> entities = new ArrayList<Entity>();
        for (Entity accessPoint : accessPoints) {
            String fqdn = accessPoint.get(StateConstants.FQDN);
            if (!StringUtils.isBlank(fqdn) && 
                !fqdn.startsWith("anonymous-") &&
                (!dedup || !tiers.contains(fqdn))) {
                Entity e = new Entity(Entity.CMS_SERVICE, "AccessPoint", fqdn);
                e.set(StateConstants.FQDN, fqdn);
                e.set(StateConstants.PORTMAP, accessPoint.get(StateConstants.PORTMAP));
                e.set(StateConstants.PROTOCOL, accessPoint.get(StateConstants.PROTOCOL));
                tiers.add(fqdn);
                entities.add(e);
            }
            fqdn = accessPoint.get(StateConstants.ALIAS);
            if (!StringUtils.isBlank(fqdn) && 
                !fqdn.startsWith("anonymous-") &&
                (!dedup || !tiers.contains(fqdn))) {
                Entity e = new Entity(Entity.CMS_SERVICE, "AccessPoint", fqdn);
                e.set(StateConstants.FQDN, fqdn);
                e.set(StateConstants.PORTMAP, accessPoint.get(StateConstants.PORTMAP));
                e.set(StateConstants.PROTOCOL, accessPoint.get(StateConstants.PROTOCOL));
                tiers.add(fqdn);
                entities.add(e);
            }
        }
        entity.addChildren(tier, entities);
    }

    // Retrieve the VPOOL and Access Point details for an application service
    public void appTierInfo(Entity entity) {
        try {
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("ApplicationService[@resourceId=\"");
            queryStr.append(StateServerUtil.getCMSId(entity.getName()));
            queryStr.append("\"]");
            queryStr.append(".resourceClusters.accessPoints{@resourceId,@portmap,@protocol}.fqdns{@resourceId}");
            List<Entity> accessPoints = m_cmsManager.getClient().search(queryStr.toString(), 
                "resourceId");
            buildTier(entity, "appTiers", accessPoints, true);
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying ODB for appTier: " + entity.getName());
        }
    }

    public void webTierInfo(Entity entity) {
        try {
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("ApplicationService[@resourceId=\"");
            queryStr.append(StateServerUtil.getCMSId(entity.getName()));
            queryStr.append("\"]");
            queryStr.append(".accessPoints{@resourceId,@portmap,@protocol}.fqdns{@resourceId}");
            queryStr.append("+.fqdn!DNSRecord.cname{@resourceId}");
            List<Entity> accessPoints = m_cmsManager.getClient().search(queryStr.toString(),
                "resourceId");
            buildTier(entity, "webTiers", accessPoints, false);
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying ODB for webTier: " + entity.getName());
        }
    }

    private void serviceInstanceExtensions(List<Entity> entities) {
        if (entities == null) {
            return;
        }
        for (Entity entity : entities) {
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
        }
    }

    public EntityResult serviceInstances(final String serviceId) throws Exception {
        EntityResult r = new EntityResult();
        RollingTimer rt = Timers.RT_INSTANCES.copy();
        try {
            rt.start();
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("ServiceInstance{@resourceId,@activeManifestCur,@_createtime}.(");
            queryStr.append("runsOn{@resourceId,@label,@healthState,@imageId,@imageProfile}");
            queryStr.append(".nodeServer{@resourceId,@assetStatus,@adminStatus,@userData}");
            queryStr.append("+.(");
            queryStr.append("hostName{@fqdn} && ");
            queryStr.append("nodeServer!AssetServer{@resourceId}.asset.asset!AssetServer[@type=\"bm\"].nodeServer{@resourceId} && ");
            queryStr.append("nodeServer!AssetServer{@resourceId}");
            queryStr.append(".managementServer.nodeServer!AssetServer{@faultDomain} && ");
            queryStr.append("networkAddress.networkAddress!LBMember{@resourceId}.lbMember!LBMemberOf{@opsState}");
            queryStr.append(") && ");
            queryStr.append("serviceInstances!ApplicationService[@resourceId=\"");
            queryStr.append(StateServerUtil.getCMSId(serviceId));
            queryStr.append("\"]{@resourceId,@label,@architecture,@resourceOwner}");
            queryStr.append("+.(");
            queryStr.append("environment{@resourceId,@label,@managedBy}.(");
            queryStr.append("account{@resourceId,@accountType,@dl,@description,@label} && ");
            queryStr.append("classOfService{@resourceId}) && ");
            queryStr.append("application.consumer.owner{@resourceId,@loginName,@phone}.manager{@loginName,@phone} && application.dedicatedTeam{@resourceId, @dl} && application.applications!OnCallService{@email}");
            queryStr.append(")");
            queryStr.append(")");

            r.setMetadata("CMS-Query", queryStr.toString());
            int cmsTimeoutSecs = PaasContext.getIntProperty("cms.indexer.timeout", 60);
            List<Entity> results = m_cmsManager.getClient(cmsTimeoutSecs).searchAll(queryStr.toString(),
                "resourceId");
            applicationServiceExtensions(results);
            serviceInstanceExtensions(results);
            r.setResult(results);
            
        } catch (Exception mnfe) {
            // Ignore, no service instances
        } finally {
            rt.stop();
        }
        return r;
    }
    
    public EntityResult serviceComputes(final String serviceId) throws Exception {
        EntityResult r = new EntityResult();
        RollingTimer rt = Timers.RT_INSTANCES.copy();
        try {
            rt.start();
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("ApplicationService[@resourceId=\"").append(serviceId).append("\"].applicationServices!Topology.resourceClusters.computes{@resourceId}");
            r.setMetadata("CMS-Query", queryStr.toString());            
            List<Entity> results = m_cmsManager.getClient().searchAll(queryStr.toString(),
                "resourceId");
            r.setResult(results);
            
        } catch (Exception mnfe) {
            // Ignore, no service instances
        } finally {
            rt.stop();
        }
        return r;
    }
    
    public EntityResult serviceInstancesIgnoreFlexCheck(final String serviceId) throws Exception {
        EntityResult r = new EntityResult();
        RollingTimer rt = Timers.RT_INSTANCES.copy();
        try {
            rt.start();
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("ServiceInstance{@resourceId,@activeManifestCur}.(");
            queryStr.append("runsOn{@resourceId,@label,@healthState,@imageId,@imageProfile}");
            queryStr.append(".nodeServer[@adminStatus != \"FLEXCHECK\" or @assetStatus != \"sunset\"]{@resourceId,@assetStatus,@adminStatus,@userData}");
            queryStr.append("+.(");
            queryStr.append("hostName{@fqdn} && ");
            queryStr.append("nodeServer!AssetServer{@resourceId}.asset.asset!AssetServer[@type=\"bm\"].nodeServer{@resourceId} && ");
            queryStr.append("nodeServer!AssetServer{@resourceId}");
            queryStr.append(".managementServer.nodeServer!AssetServer{@faultDomain} && ");
            queryStr.append("networkAddress.networkAddress!LBMember{@resourceId}.lbMember!LBMemberOf{@opsState}");
            queryStr.append(") && ");
            queryStr.append("serviceInstances!ApplicationService[@resourceId=\"");
            queryStr.append(StateServerUtil.getCMSId(serviceId));
            queryStr.append("\"]{@resourceId,@label,@architecture,@resourceOwner}");
            queryStr.append("+.(");
            queryStr.append("environment{@resourceId,@label,@managedBy}.(");
            queryStr.append("account{@resourceId,@accountType,@dl,@description,@label} && ");
            queryStr.append("classOfService{@resourceId}) && ");
            queryStr.append("application.consumer.owner{@resourceId,@loginName,@phone}.manager{@loginName,@phone} && application.dedicatedTeam{@resourceId, @dl} && application.applications!OnCallService{@email}");
            queryStr.append(")");
            queryStr.append(")");

            r.setMetadata("CMS-Query", queryStr.toString());
            
            List<Entity> results = m_cmsManager.getClient().searchAll(queryStr.toString(),
                "resourceId");
            applicationServiceExtensions(results);
            serviceInstanceExtensions(results);
            r.setResult(results);
            
        } catch (Exception mnfe) {
            // Ignore, no service instances
        } finally {
            rt.stop();
        }
        return r;
    }

    public EntityResult serviceInstance(String instanceId) 
        throws Exception {
        EntityResult r = new EntityResult();
        RollingTimer rt = Timers.RT_INSTANCE.copy();
        try {
            rt.start();
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("ServiceInstance[@resourceId=\"");
            queryStr.append(StateServerUtil.getCMSId(instanceId));
            queryStr.append("\"]{@resourceId,@activeManifestCur,@userData}.(");
            queryStr.append("runsOn{@resourceId,@label,@healthState,@imageId,@imageProfile}");
            queryStr.append(".nodeServer{@resourceId,@assetStatus,@adminStatus,@userData}");
            queryStr.append("+.(");
            queryStr.append("hostName{@fqdn} && ");
            queryStr.append("nodeServer!AssetServer{@resourceId}.asset.asset!AssetServer[@type=\"bm\"].nodeServer{@resourceId} && ");
            queryStr.append("nodeServer!AssetServer");
            queryStr.append(".managementServer.nodeServer!AssetServer{@faultDomain} && ");
            queryStr.append("networkAddress.networkAddress!LBMember{@resourceId}.lbMember!LBMemberOf{@opsState}");
            queryStr.append(") && ");
            queryStr.append("serviceInstances!ApplicationService");
            queryStr.append("{@resourceId,@label,@architecture,@resourceOwner}+.(");
            queryStr.append("environment{@resourceId,@label,@managedBy}.(");
            queryStr.append("account{@resourceId,@accountType,@dl,@description,@label} && ");
            queryStr.append("classOfService{@resourceId}) && ");
            queryStr.append("application.consumer.owner{@resourceId,@loginName,@phone}.manager{@loginName,@phone} && application.dedicatedTeam{@resourceId, @dl} && application.applications!OnCallService{@email}");
            queryStr.append(")");
            queryStr.append(")");
            r.setMetadata("CMS-Query", queryStr.toString());
            
            List<Entity> results = m_cmsManager.getClient().search(queryStr.toString(),
                "resourceId");
            applicationServiceExtensions(results);
            serviceInstanceExtensions(results);
            r.setResult(results);
                
            } catch (Exception mnfe) {
            // Ignore, no service instances
        } finally {
            rt.stop();
        }
        return r;
    }

    public void lbmsInfo(Entity entity, boolean isV3) throws Exception {
        try {
            List<Entity> services = null;
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("ServiceInstance[@resourceId=\"");
            queryStr.append(StateServerUtil.getCMSId(entity.getName()));
            queryStr.append("\"]");
            queryStr.append(".runsOn");
            queryStr.append(".nodeServer");
            queryStr.append(".networkAddress.networkAddress!LBMember{@resourceId,@port,@label}.lbMember!LBMemberOf{@opsState,@enabled}");
            services = m_cmsManager.getClient().search(queryStr.toString(),
                "resourceId");
            if ((services == null) || (services.size() == 0)) {
                return;
            }

            for (Entity service : services) {
                // Fix up for parity with ODB
                String enabled = service.get(StateConstants.ENABLED);
                if ("true".equals(enabled)) {
                    service.set(StateConstants.ENABLED, "yes");
                } else if ("false".equals(enabled)) {
                    service.set(StateConstants.ENABLED, "no");
                }

                queryStr = new StringBuilder();
                queryStr.append("LBMember[@resourceId=\"");
                queryStr.append(service.getName());
                queryStr.append("\"]");
                queryStr.append(".lbMember!LBMemberOf");
                queryStr.append(".services!LBPool{@resourceId,@label}");
                List<Entity> pools = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
                if ((pools == null) || (pools.size() == 0)) {
                    continue;
                }

                service.addChildren("pools", pools);
                for (Entity pool : pools) {
                    pool.set(StateConstants.DATACENTER, entity.get(StateConstants.DATACENTER));
                    queryStr = new StringBuilder();
                    queryStr.append("LBPool[@resourceId=\"");
                    queryStr.append(pool.getName());
                    queryStr.append("\"]");
                    queryStr.append(".lbService{@resourceId,@label}");
                    List<Entity> lbms = m_cmsManager.getClient().search(queryStr.toString(),
                        "resourceId");
                    if ((lbms == null) || (lbms.size() == 0)) {
                        continue;
                    }
                    pool.addChildren("lbms", lbms);
                }
            }

            entity.addChildren("services", services);
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying ODB for services: " + entity.getName());
        }
    }
    
	public Entity lbMemberInfo(String ip) throws Exception {
		Entity lbEntity = new Entity(Entity.LB_SERVICE, "LBInfo", ip);
		try {
			List<Entity> members = null;
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("NetworkAddress[@resourceId=\"");
			queryStr.append(ip).append("\"].networkAddress!LBMember.lbMember!LBMemberOf{@label}");

			members = m_cmsManager.getClient().searchAll(queryStr.toString());
			if ((members != null) && (members.size() > 0)) {
				lbEntity.addChildren("members", members);
				return lbEntity;
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure querying LB member info for VM: " + ip);
		}
		return null;
	}

	public Entity lbPool(String member) throws Exception {
		Entity lbEntity = new Entity(Entity.LB_SERVICE, "LBInfo", member);
		try {
			List<Entity> pools = null;
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("LBMemberOf[@label=\"");
			queryStr.append(member).append("\"].services!LBPool{@label}");

			pools = m_cmsManager.getClient().searchAll(queryStr.toString());
			if ((pools != null) && (pools.size() > 0)) {
				lbEntity.addChildren("pools", pools);
				return lbEntity;
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure querying LB pool info for LB member: " + member);
		}
		return null;
	}

	public Entity lbService(String member, String pool) throws Exception {
		try {
			List<Entity> lbs = null;
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("LBMemberOf[@label=\"").append(member).append("\"].services!LBPool[@label=\"");
			queryStr.append(pool).append("\"].lbService{@label}");

			lbs = m_cmsManager.getClient().searchAll(queryStr.toString());
			if ((lbs != null) && (lbs.size() > 0)) {
				return lbs.get(0);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure querying LB info for LB pool: " + pool);
		}
		return null;
	}
    
    public Entity lbmsInfo(String ip) throws Exception {
        Entity entity = new Entity(Entity.LB_SERVICE, "LBInfo", ip);
        try {
            List<Entity> services = null;
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("NetworkAddress[@resourceId=\"");
            queryStr.append(ip).append("\"]");
            queryStr.append(".networkAddress!LBMember{@resourceId,@port,@label}");

            services = m_cmsManager.getClient().search(queryStr.toString(),
                "resourceId");
            if ((services == null) || (services.size() == 0)) {
                return null;
            }

            for (Entity service : services) {
                // Fix up for parity with ODB
                String enabled = service.get(StateConstants.ENABLED);
                if ("true".equals(enabled)) {
                    service.set(StateConstants.ENABLED, "yes");
                } else if ("false".equals(enabled)) {
                    service.set(StateConstants.ENABLED, "no");
                }

                queryStr = new StringBuilder();
                queryStr.append("LBMember[@resourceId=\"");
                queryStr.append(service.getName());
                queryStr.append("\"]");
                queryStr.append(".lbMember!LBMemberOf");
                queryStr.append(".services!LBPool{@resourceId,@label}");
                List<Entity> pools = m_cmsManager.getClient().search(queryStr.toString(),
                    "resourceId");
                if ((pools == null) || (pools.size() == 0)) {
                    continue;
                }

                service.addChildren("pools", pools);
                for (Entity pool : pools) {
                    queryStr = new StringBuilder();
                    queryStr.append("LBPool[@resourceId=\"");
                    queryStr.append(pool.getName());
                    queryStr.append("\"]");
                    queryStr.append(".lbService{@resourceId,@label}");
                    List<Entity> lbms = m_cmsManager.getClient().search(queryStr.toString(),
                        "resourceId");
                    if ((lbms == null) || (lbms.size() == 0)) {
                        continue;
                    }
                    pool.addChildren("lbms", lbms);
                }
            }

            entity.addChildren("services", services);
            return entity;
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying ODB for services: " + entity.getName());
        }
        return null;
    }

    public String getAppServiceProperty(final String appServiceId, 
        final String property) throws Exception {
        try {
            EntityResult r = applicationService(appServiceId);
            if (r != null && r.getTotalNum() == 1) {
                String val = r.getResult().get(0).get(property);
                if (StateConstants.LABEL.equals(property) && StringUtils.isBlank(val)) {
                    val =  StateServerUtil.extractAppLabel(appServiceId);
                }
                return val;
            } else {
                LOG.WARN(StateServer.class, "AppService entity not found: " + appServiceId);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure getting property for: " + appServiceId);
        }
        return null;
    }
    
    public EntityResult environmentCleanup(final String queryKeyword) throws Exception {
        try {
            EntityResult r = new EntityResult();
            List<Entity> entities = null;
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("Environment[");              
            queryStr.append(queryKeyword);
            queryStr.append("]");
            queryStr.append("{@label,@managedBy,@resourceId,");
            queryStr.append("@_createtime,@_lastmodified}");
            entities = m_cmsManager.getClient().search(queryStr.toString(),
                "resourceId");
            
            if (entities != null && entities.size() > 0) {
                r.setResult(entities);
                return r;
            }
        } catch (Exception mnfe) {
            LOG.ERROR(this, mnfe.getMessage());
        }
        return null;
    }
    
    public EntityResult computesOnEnvironment(final String environmentId) throws Exception {
        try {
            EntityResult r = new EntityResult();
            List<Entity> entities = null;
            StringBuilder queryStr = new StringBuilder();
            queryStr.append("NodeServer{@resourceId}");           
            queryStr.append(".(hostName{@fqdn}");
            queryStr.append("&& nodeServer!Compute.environment[@resourceId=\"");
            queryStr.append(environmentId);
            queryStr.append("\"] && nodeServer!AssetServer.asset{@resourceId} && nodeServer!AssetServer.asset.assets!Rack{@resourceId})");
            entities = m_cmsManager.getClient().search(queryStr.toString(),
                "resourceId");
            
            if (entities != null && entities.size() > 0) {
                r.setResult(entities);
                return r;
            }
        } catch (Exception mnfe) {
            LOG.ERROR(this, mnfe.getMessage());
        }
        return null;
    }

    public List<String> getEscalationList(String appService) throws Exception {
        Entity instance = new Entity("","","");
        StateServer.getInstance().getStateServerApp().escalationInfo(instance,appService);
        String emailPattern = "^[A-Za-z0-9._%+-]+@ebay.com$";
        String contact = instance.get(StateConstants.CONTACT);
        String teamDL = instance.get(StateConstants.TEAMDL);
        List<String> escalation = new ArrayList<>();
        if(!contact.endsWith(PaasContext.getProperty("ctx.mail.signature"))){
            contact += contact + PaasContext.getProperty("ctx.mail.signature");
        }
        if(contact.matches(emailPattern)){
            escalation.add(contact);
        }
        if(!teamDL.endsWith(PaasContext.getProperty("ctx.mail.signature"))){
            teamDL += teamDL + PaasContext.getProperty("ctx.mail.signature");
        }
        if(teamDL.matches(emailPattern)){
            escalation.add(teamDL);
        }
        return escalation;
    }
}
