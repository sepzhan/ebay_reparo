package com.ebay.cloud.reparo.cms;

import java.util.List;

import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.cms.typsafe.service.CMSClientContext;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate.Counters;
import com.ebay.cloud.reparo.util.LOG;

public class CMSDelete {

	public static CMSClientContext buildContext(String user, String msg) {
		CMSClientContext context = new CMSClientContext();
		context.setComment(user + "@ebay.com:reparo - " + msg);
		context.setUser(user);
		return context;
	}

	public static void deleteServiceInstance(Entity serviceInstance, String user) throws Exception {
		CMSClientContext context = buildContext(user, "Deleting Service Instance");
		CMSClient cmsClient = StateServer.getInstance().getCMSManager().getPortus();
		StringBuilder queryStr = new StringBuilder();
		queryStr.append("ServiceInstance[@resourceId=\"");
		queryStr.append(serviceInstance.getName()).append("\"]");
		ICMSEntity serviceInstanceEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
		if (serviceInstanceEntity != null) {
			cmsClient.deleteEntity(serviceInstanceEntity, context);
			LOG.DEBUG(CMSDelete.class,
					"Successfully deleted service instance entity from cms: " + serviceInstance.getName());
			Counters.CMSUpdates.increment();
		} else {
			LOG.DEBUG(CMSDelete.class,
					"No Service Instance entity found: " + serviceInstance.getName());
		}
	}

	public static void deleteApplicationService(Entity app, String user) throws Exception {
		CMSClientContext context = buildContext(user, "Deleting Application Service");
		CMSClient cmsClient = StateServer.getInstance().getCMSManager().getPortus();
		StringBuilder queryStr = new StringBuilder();
		queryStr.append("ApplicationService[@resourceId=\"");
		queryStr.append(app.getName()).append("\"]");
		ICMSEntity applicationServiceEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
		if (applicationServiceEntity != null) {
			cmsClient.deleteEntity(applicationServiceEntity, context);
			LOG.DEBUG(CMSDelete.class,
					"Successfully deleted application service from cms: " + app.getName());
			Counters.CMSUpdates.increment();
		} else {
			LOG.DEBUG(CMSDelete.class,
					"No Application service found: " + app.getName());
		}
	}
	
	public static void deleteEnvironment(Entity env, String user) throws Exception {
		CMSClientContext context = buildContext(user, "Deleting Environment");
		CMSClient cmsClient = StateServer.getInstance().getCMSManager().getPortus();
		StringBuilder queryStr = new StringBuilder();
		queryStr.append("Environment[@resourceId=\"");
		queryStr.append(env.getName()).append("\"");
		queryStr.append(" and ");
		queryStr.append("@managedBy=\"");
		queryStr.append(StateConstants.MANAGEDBY_Reparo);
		queryStr.append("\"]");
		ICMSEntity envEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
		if (envEntity != null) {
			cmsClient.deleteEntity(envEntity, context);
			LOG.DEBUG(CMSUpdate.class,
					"Successfully deleted environment from cms: " + env.getName());
			Counters.CMSUpdates.increment();
		} else {
			LOG.DEBUG(CMSDelete.class,
					"No Environment found: " + env.getName());
		}
	}
	
	public static void deleteVcluster(Entity app, String user) throws Exception {

		CMSClientContext context = buildContext(user, "Deleting Vcluster");
		CMSClient cmsClient = StateServer.getInstance().getCMSManager().getPortus();
		StringBuilder queryStr = new StringBuilder();
		queryStr.append("ApplicationService[@resourceId=\"");
		queryStr.append(app.getName()).append("\"].resourceClusters");
		List<Entity> vclusterEntity = cmsClient.search(queryStr.toString(), "resourceId");
		if (vclusterEntity != null && vclusterEntity.size() > 0) {
			for (Entity en : vclusterEntity) {
				StringBuilder vclusterQry = new StringBuilder();
				vclusterQry.append("VCluster[@resourceId=\"");
				vclusterQry.append(StateServerUtil.getCMSId(en.getName()));
				vclusterQry.append("\"]");
				ICMSEntity vcEntity = cmsClient.getSingleEntity(
						vclusterQry.toString(), context);
				cmsClient.deleteEntity(vcEntity, context);
				LOG.DEBUG(CMSDelete.class,
						"Successfully deleted vcluster from cms: " + en.getName());
				Counters.CMSUpdates.increment();
			} 
		} else {
			LOG.DEBUG(CMSDelete.class,
					"No Vcluster found for : " + app.getName());
		}
	}
	
	public static void deleteCompute(String ip, String user) throws Exception {
		CMSClientContext context = buildContext(user, "Deleting Compute");
		CMSClient cmsClient = StateServer.getInstance().getCMSManager().getPortus();
		StringBuilder queryStr = new StringBuilder();
		queryStr.append("Compute[@resourceId=\"");
		queryStr.append(ip).append("\"]");
		ICMSEntity compute = cmsClient.getSingleEntity(queryStr.toString(), context);
		if (compute == null) {
			throw new Exception("Compute object not found for:"+ip);
		}
		cmsClient.deleteEntity(compute, context);
		Counters.CMSUpdates.increment();
		LOG.DEBUG(CMSDelete.class,
				"Successfully deleted compute from cms: " + ip);
	}
	
	public static void deleteNodeServer(String ip, String user) throws Exception {

		CMSClientContext context = buildContext(user, "Deleting Compute");
		CMSClient cmsClient = StateServer.getInstance().getCMSManager().getPortus();
		StringBuilder queryStr = new StringBuilder();
		queryStr.append("NodeServer[@resourceId=\"");
		queryStr.append(ip).append("\"]");
		ICMSEntity nodeserver = cmsClient.getSingleEntity(queryStr.toString(), context);
		if (nodeserver == null) {
			throw new Exception ("Node server object not found for:"+ip);
		}
		cmsClient.deleteEntity(nodeserver, context);
		Counters.CMSUpdates.increment();
		LOG.DEBUG(CMSDelete.class,
				"Successfully deleted node server from cms: " + ip);
	}
	
	public static void deleteNetworkAddress(String ip, String user) throws Exception {
		CMSClientContext context = buildContext(user, "Deleting Network Address");
		CMSClient cmsClient = StateServer.getInstance().getCMSManager().getPortus();
		StringBuilder queryStr = new StringBuilder();
		queryStr.append("NetworkAddress[@resourceId=\"");
		queryStr.append(ip).append("\"]");
		ICMSEntity networkAddress = cmsClient.getSingleEntity(queryStr.toString(), context);
		if (networkAddress == null) {
			throw new Exception ("Network Address object  not found for: "+ip);
		}
		cmsClient.deleteEntity(networkAddress, context);
		Counters.CMSUpdates.increment();
		LOG.DEBUG(CMSDelete.class,
				"Successfully deleted network address from cms: " + ip);
	}
	
	public static void deleteCronusAgent(String ip, String user) throws Exception {
		CMSClientContext context = buildContext(user, "Deleting Agent");
		CMSClient cmsClient = StateServer.getInstance().getCMSManager().getPortus();
		StringBuilder queryStr = new StringBuilder();
		queryStr.append("Agent[@resourceId=\"");
		queryStr.append(ip).append(":cronus").append("\"]");
		ICMSEntity agentEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
		if (agentEntity == null) {
			throw new Exception ("Agent object not found for:"+ip);
		}
		cmsClient.deleteEntity(agentEntity, context);
		Counters.CMSUpdates.increment();
		LOG.DEBUG(CMSDelete.class,
				"Successfully deleted agent from cms: " + ip);
	}
	
	public static void deleteFQDN(String fqdn, String user) throws Exception {
		CMSClientContext context = buildContext(user, "Deleting FQDN");
		CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
		StringBuilder queryStr = new StringBuilder();
		queryStr.append("FQDN[@resourceId=\"");
		queryStr.append(fqdn).append("\"]");
		ICMSEntity fqdne = cmsClient.getSingleEntity(queryStr.toString(), context);
		if (fqdne == null) {
			throw new Exception ("FQDN object not found for:"+fqdn);
		}
		cmsClient.deleteEntity(fqdne, context);
		Counters.CMSUpdates.increment();
		LOG.DEBUG(CMSDelete.class,
				"Successfully deleted FQDN from cms: " + fqdn);
	}
	
	public static void deleteAssetServer(String containerip, String containerid, String user) throws Exception {
		CMSClientContext context = buildContext(user, "Deleting AssetServer");
		CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
		StringBuilder queryStr = new StringBuilder();
		queryStr.append("AssetServer[@resourceId=\"");
		queryStr.append(containerip+":"+containerid).append("\"]");
		ICMSEntity ase = cmsClient.getSingleEntity(queryStr.toString(), context);
		if (ase == null) {
			throw new Exception ("asset server not found for:"+containerip+":"+containerid);	
		}
		cmsClient.deleteEntity(ase, context);
		Counters.CMSUpdates.increment();
		LOG.DEBUG(CMSDelete.class,
				"Successfully deleted asset server from cms: " +containerip+":"+containerid);
	}
}
