package com.ebay.cloud.reparo.cms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import org.apache.commons.lang.RandomStringUtils;
import org.apache.commons.lang3.StringUtils;

import java.util.List;

import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.cms.typsafe.service.CMSClientContext;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.cms.cmsmodel.Account;
import com.ebay.cloud.reparo.cms.cmsmodel.Agent;
import com.ebay.cloud.reparo.cms.cmsmodel.ApplicationService;
import com.ebay.cloud.reparo.cms.cmsmodel.ApplicationService.LifeCycleStateEnum;
import com.ebay.cloud.reparo.cms.cmsmodel.ApplicationService.TierEnum;
import com.ebay.cloud.reparo.cms.cmsmodel.ClassOfService;
import com.ebay.cloud.reparo.cms.cmsmodel.Compute;
import com.ebay.cloud.reparo.cms.cmsmodel.Compute.ComputeTypeEnum;
import com.ebay.cloud.reparo.cms.cmsmodel.AssetServer;
import com.ebay.cloud.reparo.cms.cmsmodel.Environment;
import com.ebay.cloud.reparo.cms.cmsmodel.Escalation;
import com.ebay.cloud.reparo.cms.cmsmodel.FQDN;
import com.ebay.cloud.reparo.cms.cmsmodel.NetworkAddress;
import com.ebay.cloud.reparo.cms.cmsmodel.ResourceCapacity;
import com.ebay.cloud.reparo.cms.cmsmodel.NetworkAddress.IpVersionEnum;
import com.ebay.cloud.reparo.cms.cmsmodel.NodeServer;
import com.ebay.cloud.reparo.cms.cmsmodel.NodeServer.AdminStatusEnum;
import com.ebay.cloud.reparo.cms.cmsmodel.NodeServer.AssetStatusEnum;
import com.ebay.cloud.reparo.cms.cmsmodel.NodeServer.NodeTypeEnum;
import com.ebay.cloud.reparo.cms.cmsmodel.Region;
import com.ebay.cloud.reparo.cms.cmsmodel.Resource.HealthStateEnum;
import com.ebay.cloud.reparo.cms.cmsmodel.ResourceCapacity.TypeEnum;
import com.ebay.cloud.reparo.cms.cmsmodel.ResourceCapacity.UnitEnum;
import com.ebay.cloud.reparo.cms.cmsmodel.ServiceInstance;
import com.ebay.cloud.reparo.cms.cmsmodel.Topology;
import com.ebay.cloud.reparo.cms.cmsmodel.VCluster;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateUpdate.Counters;
import com.ebay.cloud.reparo.util.LOG;

public class CMSCreate {

	public static CMSClientContext buildContext(String user, String msg) {
		CMSClientContext context = new CMSClientContext();
		context.setComment(user + "@ebay.com:reparo - " + msg);
		context.setUser(user);
		return context;
	}

	public static void createEscalation(String userid, String teamdl) throws Exception {
			CMSClientContext context = buildContext(userid, "Creating Escalation");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getPortus();
			Escalation escalation = new Escalation();
			escalation.setResourceId(userid);
			escalation.setTeamDL(teamdl);
			cmsClient.createEntity(escalation, context);
	}

	public static void createEnvironment(final String label, final String teamdl, final String desc, 
			final String cos, final String account, final String user, final String duration) throws Exception {

		CMSClientContext context = buildContext(user, "Creating Environment for application: "+label);
		CMSClient cmsClient = StateServer.getInstance().getCMSManager().getPortus();
		StringBuilder cosQueryStr = new StringBuilder();
		cosQueryStr.append("ClassOfService[@resourceId=\"");
		cosQueryStr.append(cos.toUpperCase());
		cosQueryStr.append("\"]");
		ICMSEntity cosEntity = cmsClient.getSingleEntity("ClassOfService",cos.toUpperCase(),context);
		ClassOfService cose = new ClassOfService();
		cose.set_id(cosEntity.get_id());

		StringBuilder accQueryStr = new StringBuilder();
		accQueryStr.append("Account[@resourceId=\"");
		accQueryStr.append(account);
		accQueryStr.append("\"]");
		ICMSEntity accEntity = cmsClient.getSingleEntity(accQueryStr.toString(), context);
		Account acce = new Account();
		acce.set_id(accEntity.get_id());

		String envId = generateUniqueEnvid(duration);
		if (envId == null) {
			LOG.ERROR(CMSCreate.class,"Unable to generate unique env id");
			throw new Exception("Unable to generate unique env id");
		}
		Environment env = new Environment();
		env.setLabel(label+"-"+cos);
		env.setManagedBy(StateConstants.MANAGEDBY_Reparo);
		env.setResourceId(envId);
		env.setHealthState(HealthStateEnum.EV_healthy);
		env.setDescription(desc);
		env.setClassOfService(cose);
		env.setAccount(acce);
		cmsClient.createEntity(env, context);
		LOG.INFO(CMSCreate.class, "Created Environment: " +label);
	}

	private static String generateUniqueEnvid(String duration) throws Exception {
		if (duration == null) {
			duration = "0";
		}
		for (int i=0; i< 100 ; i++) {
			String rsu = RandomStringUtils.random(12, true, true);
            StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
			Entity env = stateApp.environment( "ENV"+duration+"R"+rsu);
			if (env == null) {
				return "ENV"+duration+"R"+rsu;
			}
		}
		return null;
	}
	
	private static String generateUniqueAppid() throws Exception {
        for (int i=0; i< 100 ; i++) {
            String appid = "portus:"+RandomStringUtils.random(8, true, true) + "-" + RandomStringUtils.random(4, true, true) +
                    "-" + RandomStringUtils.random(4, true, true) + "-" + RandomStringUtils.random(4, true, true) +
                    "-" + RandomStringUtils.random(8, true, true);
            StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
            if (!stateApp.searchApplicationServiceWithAppid(appid)) {
                return appid;
            }
        }
        return null;
    }

	public static void createApplicationService(final Entity env, final String appName, final String userid,
			String appid, final String desc, final String label, final String teamdl) throws Exception{
			CMSClientContext context = buildContext(userid, "Creating application service for application: "+label);
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getPortus();
            StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
			if (stateApp.escalationByUser(userid) == null) {
				createEscalation(userid, teamdl);
			}
			StringBuilder escalationQuery = new StringBuilder();
			escalationQuery.append("Escalation[@resourceId=\"");
			escalationQuery.append(userid);
			escalationQuery.append("\"]");
			ICMSEntity escalationEntity = cmsClient.getSingleEntity(escalationQuery.toString(), context);
			if (escalationEntity == null) {
				throw new Exception("Failed to find escalation: "+userid);
			}
			StringBuilder envQuery = new StringBuilder();
			envQuery.append("Environment[@resourceId=\"");
			envQuery.append(env.getName());
			envQuery.append("\"]");
			ICMSEntity envEntity = cmsClient.getSingleEntity(envQuery.toString(), context);
			Environment enve = new Environment();
			enve.set_id(envEntity.get_id());

			StringBuilder updateStrategyQuery = new StringBuilder();
			updateStrategyQuery.append("UpdateStrategy[@resourceId=\"");
			updateStrategyQuery.append(PaasContext.getProperty("portus.app.updatestrategy"));
			updateStrategyQuery.append("\"]");
			ICMSEntity updateStrategyEntity = cmsClient.getSingleEntity(updateStrategyQuery.toString(), context);
			if (StringUtils.isBlank(appid)) {
			    appid = generateUniqueAppid();
			}
			ApplicationService app = new ApplicationService();
			app.setResourceId(label+":"+env.getName());
			app.setLabel(label);
			app.setApplicationId(appid);
			app.setArchitecture("generic");
			app.setLifeCycleState(LifeCycleStateEnum.EV_PREP);
			app.setDescription(desc);
			app.setTier(TierEnum.EV_5);
			app.setNugget(label);
			app.setEnvironment(enve);
			cmsClient.createRelationship(app, "escalation", escalationEntity, context); 
			cmsClient.createRelationship(app, "updateStrategies", updateStrategyEntity, context);
			LOG.INFO(CMSCreate.class, "Successfully created application service: "+appid);
			
	}

	public static boolean createTopology(final String appName, final String env) {
		try {
			CMSClientContext context = buildContext(appName, "Creating topology for application: "+appName);
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getPortus();
			Topology topo = new Topology();
			topo.setResourceId(appName+"-topo:"+env);
			cmsClient.createEntity(topo, context);
			return true;
		} catch (Exception e) {
			LOG.ERROR(CMSCreate.class, "Error creating application service: " + appName + " : "+e.getMessage());
			Counters.CMSFailures.increment();
		}
		return false;
	}

	public static String createServiceInstance(final Entity app, final Entity nodeServer) throws Exception {

		CMSClientContext context = buildContext(app.getName(), "Creating service instance for application: "+app+" compute:"+nodeServer.getName());
		CMSClient cmsClient = StateServer.getInstance().getCMSManager().getPortus();
		StringBuilder appQuery = new StringBuilder();
		appQuery.append("ApplicationService[@resourceId=\"");
		appQuery.append(app.getName());
		appQuery.append("\"]");
		ICMSEntity appEntity = cmsClient.getSingleEntity(appQuery.toString(), context);
		if (appEntity == null) {
			throw new Exception ("Cannot find app: "+app.getName());
		}
		StringBuilder computeQuery = new StringBuilder();
		computeQuery.append("Compute[@resourceId=\"");
		computeQuery.append(nodeServer.getName());
		computeQuery.append("\"]");
		ICMSEntity computeEntity = cmsClient.getSingleEntity(computeQuery.toString(), context);
		if (computeEntity == null) {
			throw new Exception ("Cannot find compute: "+nodeServer.getName());
		}
		ServiceInstance si = new ServiceInstance();
		String serviceInsResId = app.getName()+"-"+RandomStringUtils.random(11, true, true);
		si.setResourceId(serviceInsResId);
		si.setManagedBy(StateConstants.MANAGEDBY_Reparo);
		cmsClient.createRelationship(appEntity,"serviceInstances",si,context);
		cmsClient.createRelationship(si,"runsOn",computeEntity, context);
		LOG.INFO(CMSCreate.class, "Successfully created service instance: "+serviceInsResId);
		return serviceInsResId;
	}

	public static void createCompute(final Entity container, final String envt) throws Exception {
		CMSClientContext context = buildContext(container.getName(), "Creating compute for envt: "+envt+" on nodeServer:"+container.getName());
		CMSClient cmsClient = StateServer.getInstance().getCMSManager().getPortus();
		StringBuilder environmentQry = new StringBuilder();
		environmentQry.append("Environment[@resourceId=\"");
		environmentQry.append(envt);
		environmentQry.append("\"]");
		ICMSEntity envEntity = cmsClient.getSingleEntity(environmentQry.toString(), context);
		if (envEntity == null) {
			throw new Exception("Cannot find environment: "+envt);
		}
		StringBuilder nsQry = new StringBuilder();
		nsQry.append("NodeServer[@resourceId=\"");
		nsQry.append(container.getName());
		nsQry.append("\"]");
		ICMSEntity nsEntity = cmsClient.getSingleEntity(nsQry.toString(), context);
		if (nsEntity == null) {
			throw new Exception("Cannot find node server: "+container);
		}
		//associate compute with node server
		Environment enve = new Environment();
		enve.set_id(envEntity.get_id());
		Compute ce = new Compute();
		ce.setResourceId(container.getName());
		ce.setComputeType(ComputeTypeEnum.EV_vm);
		ce.setManagedBy(StateConstants.MANAGEDBY_Reparo);
		ce.setEnvironment(enve);
		ce.setImageProfile(container.get(StateConstants.IMAGE_PROFILE));
		ce.setImageId(container.get(StateConstants.IMAGE_ID));
		NodeServer nse = new NodeServer();
		nse.set_id(nsEntity.get_id());
		ce.setNodeServer(nse);
		cmsClient.createEntity(ce, context);
		LOG.INFO(CMSCreate.class, "Successfully created compute: "+container);		
	}
	
	public static void createNodeServer(Entity container) throws Exception {
		if (container == null ) {
			throw new Exception ("Container cannot be null");
		}
		String ip = container.getName();
		String fqdn = container.get(StateConstants.FQDN);
		CMSClientContext context = buildContext(ip, "Creating node server for: "+ip);
		CMSClient cmsClient = StateServer.getInstance().getCMSManager().getPortus();
		StringBuilder fqdnqry = new StringBuilder();
		fqdnqry.append("FQDN[@resourceId=\"");
		fqdnqry.append(fqdn);
		fqdnqry.append("\"]");
		ICMSEntity fqdnEntity = cmsClient.getSingleEntity(fqdnqry.toString(), context);
		if (fqdnEntity == null) {
			throw new Exception ("Cannot find FQDN: "+fqdn);
		}
		FQDN fqdne = new FQDN();
		fqdne.set_id(fqdnEntity.get_id());

		StringBuilder networkAddressqry = new StringBuilder();
		networkAddressqry.append("NetworkAddress[@resourceId=\"");
		networkAddressqry.append(ip);
		networkAddressqry.append("\"]");
		ICMSEntity networkAddressEntity = cmsClient.getSingleEntity(networkAddressqry.toString(), context);
		if (networkAddressEntity == null) {
			throw new Exception ("Cannot find network address object for ip: "+ip);
		}
		NetworkAddress nae = new NetworkAddress();
		nae.set_id(networkAddressEntity.get_id());
		List<NetworkAddress> naeList = new ArrayList<NetworkAddress>();
		naeList.add(nae);

		Agent agnte = new Agent();
		agnte.setResourceId(ip+":cronus");
		agnte.setHealthState(HealthStateEnum.EV_healthy);
		agnte.setPort(PaasContext.getProperty("cronus.agent.port"));
		agnte.setType(StateConstants.CRONUS_AGENT_TYPE);
		agnte.setDomain("ebay.com");
		agnte.setNetworkAddress(nae);
		List<Agent> agntList = new ArrayList<Agent>();
		agntList.add(agnte);

		ResourceCapacity rc = new ResourceCapacity();
		rc.setResourceId(container.getName()+":slot");
		rc.setTotal((long) PaasContext.getIntProperty("docker.flavor." + container.get(StateConstants.FLAVOR) + ".cpu", 1));
		rc.setType(TypeEnum.EV_slot);
		rc.setUnit(UnitEnum.EV_unit);
		rc.setUsed((long) PaasContext.getIntProperty("docker.flavor." + container.get(StateConstants.FLAVOR) + ".cpu", 1));
		rc.setReserved((long)0);
		List<ResourceCapacity> rclist = new ArrayList<ResourceCapacity>();
		rclist.add(rc);

		NodeServer ns = new NodeServer();
		ns.setResourceId(ip);
		ns.setAssetStatus(AssetStatusEnum.EV_prep);
		ns.setAdminNotes("Portus managed container");
		ns.setAdminStatus(AdminStatusEnum.EV_NORMAL);
		ns.setNodeType(NodeTypeEnum.EV_container);
		ns.setHostName(fqdne);
		ns.setNetworkAddress(naeList);
		ns.setAgents(agntList);
		ns.setLabel(fqdn);
		ns.setCapacities(rclist);
		cmsClient.createEntity(ns, context);
		LOG.INFO(CMSCreate.class, "Successfully created node server: "+ip);
	}
		

	public static ICMSEntity createNetworkAddress(String ip, boolean useOnboardmgr) throws Exception {
		CMSClientContext context = buildContext(ip, "Creating network address: "+ip);
		CMSClient cmsClient = null;
		if (useOnboardmgr) {
			cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
		} else {	
			cmsClient = StateServer.getInstance().getCMSManager().getPortus();
		}
		StringBuilder naqry = new StringBuilder();
		naqry.append("NetworkAddress[@resourceId=\"");
		naqry.append(ip);
		naqry.append("\"]");
		ICMSEntity naEntity = cmsClient.getSingleEntity(naqry.toString(), context);
		if (naEntity != null) {
			LOG.INFO(CMSCreate.class, "Network address already exists: "+ip);
			return naEntity;
		}
		NetworkAddress na = new NetworkAddress();
		na.setResourceId(ip);
		na.setIpVersion(IpVersionEnum.EV_IPv4);
		na.setAddress(ip);
		ICMSEntity nae = cmsClient.createEntity(na, context);
		LOG.INFO(CMSCreate.class, "Successfully created network address: "+ip);
		return nae;
	}
	
	public static void createVcluster(final HashMap<String, ArrayList<Entity>> regionMap, final Entity app, final Entity env) throws Exception {
		Iterator it = regionMap.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry regions = (Map.Entry)it.next();
			String region = (String)regions.getKey();

			CMSClientContext context = buildContext(app.getName(), "Creating vcluster for application: "+app.getName());
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getPortus();
			StringBuilder appsvcQry = new StringBuilder();
			appsvcQry.append("ApplicationService[@resourceId=\"");
			appsvcQry.append(app.getName());
			appsvcQry.append("\"]");
			ICMSEntity appsvcEntity = cmsClient.getSingleEntity(appsvcQry.toString(), context);
			if (appsvcEntity == null) {
				throw new Exception ("Cannot find app: "+app.getName());
			}
			StringBuilder environmentQry = new StringBuilder();
			environmentQry.append("Environment[@resourceId=\"");
			environmentQry.append(env.getName());
			environmentQry.append("\"]");
			ICMSEntity envEntity = cmsClient.getSingleEntity(environmentQry.toString(), context);
			if (envEntity == null) {
				throw new Exception ("Cannot find env: "+env.getName());
			}
			StringBuilder regionQry = new StringBuilder();
			regionQry.append("Region[@resourceId=\"");
			regionQry.append(region.toUpperCase());
			regionQry.append("\"]");
			ICMSEntity regionEntity = cmsClient.getSingleEntity(regionQry.toString(), context);
			if (regionEntity == null) {
				throw new Exception ("Cannot find region: "+region.toUpperCase());
			}
			VCluster vcluster = new VCluster();
			vcluster.setResourceId("CL"+RandomStringUtils.random(8, true, true));
			vcluster.setLabel(app.getName()+"-"+region+"-1");
			vcluster.setManagedBy(StateConstants.MANAGEDBY_Reparo);

			Region regEntity = new Region();
			regEntity.set_id(regionEntity.get_id());
			vcluster.setRegion(regEntity);

			Environment envi = new Environment();
			envi.set_id(envEntity.get_id());
			vcluster.setEnvironment(envi);

			cmsClient.createRelationship(appsvcEntity, "resourceClusters", vcluster, context);
			//cmsClient.createRelationship(vcluster, "environment", envEntity, context);
			cmsClient.createRelationship(vcluster, "region", regionEntity, context);

			ArrayList<Entity> nodeServers = (ArrayList<Entity>)regions.getValue();
			for (Entity nodeServer : nodeServers) {
				StringBuilder computeQuery = new StringBuilder();
				computeQuery.append("Compute[@resourceId=\"");
				computeQuery.append(nodeServer.getName());
				computeQuery.append("\"]");
				ICMSEntity computeEntity = cmsClient.getSingleEntity(computeQuery.toString(), context);
				cmsClient.createRelationship(vcluster, "computes", computeEntity, context);
			}
		}

	}
	
	public static void updateAvailableSlot(String nsip) throws Exception {
		
		CMSClientContext context = buildContext(nsip, "updating available capacities: "+nsip);
		CMSClient cmsClient = StateServer.getInstance().getCMSManager().getPortus();
		StringBuilder processorCountqry = new StringBuilder();
		processorCountqry.append("NodeServer[@resourceId=\"");
		processorCountqry.append(nsip);
		processorCountqry.append("\"].nodeServer!AssetServer.configuredTo.supportedBy");
		processorCountqry.append(".supports{@processorcount}");
		CMSManager cmsmngr = new CMSManager();
		List<Entity> servers = cmsmngr.getClient().search(processorCountqry.toString(),
				"processorCount");
		if (servers == null || servers.size() != 1) {
			throw new Exception ("Cannot find processor count for: "+nsip);				
		}
		int processorCount = Integer.valueOf(servers.get(0).get(StateConstants.PROCESSOR_COUNT));
		
		StringBuilder nsqry = new StringBuilder();
		nsqry.append("NodeServer[@resourceId=\"");
		nsqry.append(nsip);
		nsqry.append("\"]");
		ICMSEntity nsEntity = cmsClient.getSingleEntity(nsqry.toString(), context);
		if (nsEntity == null) {
			throw new Exception ("Cannot find node server: "+nsip);	
		}
		
		NodeServer ns = new NodeServer();
		ns.set_id(nsEntity.get_id());
		List<ResourceCapacity> capacities = (List<ResourceCapacity>)nsEntity.getFieldValue("capacities");
		long totalSlots = processorCount/PaasContext.getIntProperty("docker.flavor.small.cpu", 2);
		ResourceCapacity rc = new ResourceCapacity();
		rc.setResourceId(nsip+":slot");
		rc.setTotal(totalSlots);
		rc.setType(TypeEnum.EV_slot);
		rc.setUnit(UnitEnum.EV_unit);
		rc.setAvailable(totalSlots);
		rc.setReserved((long)0);
		rc.setUsed((long)0);
		capacities.add(rc);
		ns.setCapacities(capacities);
		cmsClient.updateEntity(ns, context);
		LOG.INFO(CMSCreate.class, "Successfully updated available capacity: "+nsip);


	}
	
	public static void createAssetServer(Entity container) throws Exception {
		CMSClientContext context = buildContext(container.get(StateConstants.CONTAINERID), "Adding AssetServer Entity for container");
		CMSClient cmsClient = StateServer.getInstance().getCMSManager().getPortus();
		String dockerHost = container.get(StateConstants.DOCKER_HOST);
		StringBuilder toqueryStr = new StringBuilder();
		toqueryStr.append("NodeServer[@resourceId=\"");
		toqueryStr.append(dockerHost);
		toqueryStr.append("\"].nodeServer!AssetServer.asset{@resourceId}");
		ICMSEntity assetEntity = cmsClient.getSingleEntity(toqueryStr.toString(), context);
		if (assetEntity == null) {
			throw new Exception ("Failed to find the asset associated with docker host: "+dockerHost);
		}
			
		StringBuilder nsqueryStr = new StringBuilder();
		nsqueryStr.append("NodeServer[@resourceId=\"");
		nsqueryStr.append(container.getName());
		nsqueryStr.append("\"]");
		ICMSEntity nsEntity = cmsClient.getSingleEntity(nsqueryStr.toString(), context);
		if (nsEntity == null) {
			throw new Exception ("Failed to find the node server for container: "+container.getName());
		}
		NodeServer ns = new NodeServer();
		ns.set_id(nsEntity.get_id());
		AssetServer assetServerEntity = new AssetServer();
		assetServerEntity.setType(AssetServer.TypeEnum.EV_container);
		assetServerEntity.setResourceId(container.getName()+":"+container.get(StateConstants.CONTAINERID));
		assetServerEntity.setHealthState(HealthStateEnum.EV_healthy);
		assetServerEntity.setNodeServer(ns);
		cmsClient.createRelationship(assetServerEntity, "asset", assetEntity, context);
		LOG.INFO(CMSCreate.class, "Created AssetServer on asset: " + assetEntity.getFieldValue("resourceId"));
		Counters.CMSUpdates.increment();
	}
}
