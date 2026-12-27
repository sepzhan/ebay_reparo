package com.ebay.cloud.reparo.db.mongo;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Set;

import org.apache.commons.lang.StringUtils;
import org.mongodb.morphia.Datastore;
import org.mongodb.morphia.query.Query;
import org.monstor.client.RequestFactory;
import org.monstor.client.operations.common.Document;
import org.monstor.client.operations.common.DocumentFactory;
import org.monstor.client.operations.common.Key;
import org.monstor.client.operations.common.KeyFactory;
import org.monstor.client.operations.common.KeyWithDocument;
import org.monstor.client.operations.get.GetRequest;
import org.monstor.client.operations.mutate.DeleteRequest;
import org.monstor.client.operations.mutate.DeleteResponse;
import org.monstor.client.operations.mutate.InsertRequest;
import org.monstor.client.operations.mutate.InsertResponse;
import org.monstor.client.operations.query.QueryRequest;
import org.monstor.client.operations.query.QueryResponse;

import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.mongodb.WriteResult;

public class MongoReparoClusterDao {

	private Datastore m_ds = null;
	private String docName = PaasContext.getProperty("reparo.nudoc.cluster", "Reparocluster");
	private MongoReparoClusterDao() {
		// Initialize the datastore with the morphia entities for this DAO
		try {
			m_ds = MongoDaoManager.instance().getDs();
		}catch(Exception ignore) {}
		// m_ds.ensureIndexes();
	}

	private static class Instance {
		private static final MongoReparoClusterDao INSTANCE = new MongoReparoClusterDao();
	}

	public static MongoReparoClusterDao getInstance() {
		return Instance.INSTANCE;
	}

	public List<ReparoCluster> getReparoClusters() {
		List<ReparoCluster> result = getCachedReparoClusters();
		if (result != null && !result.isEmpty()) {
			return result;
		}
		result = getReparoClustersFromRemote();
		cacheReparoClusters(result);
		return result;
	}

	private void updateReparoClustersCache() {
		cacheReparoClusters(getReparoClustersFromRemote());
	}

	private List<ReparoCluster> getReparoClustersFromRemote() {
		
		List<ReparoCluster> result = null;
		try {
			if(PaasContext.getBooleanProperty("mongo.enable", true)) {
				Query<ReparoCluster> query = m_ds.createQuery(ReparoCluster.class);
				result = query.asList();
				return result;
			}
		}catch(Throwable e) {
			result = null;
			LOG.ERROR(this, "Failed to getReparoClustersFromRemote mongo >>>"+e.getMessage());
		}
		
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				result = new ArrayList<ReparoCluster>();
				QueryRequest req = fac.startQueryOnRoot().batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 100)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
				QueryResponse response = req.execute();
				ObjectMapper mapper = new ObjectMapper();
				while(true) {
			        for (KeyWithDocument kwd: response.getDocuments()) {
			        	try {
				            ObjectNode cluster = kwd.getDocument().getContent();
				            ReparoCluster rCluster = new ReparoCluster();
				            rCluster.setClusterName(cluster.get("clusterName").asText());
				            rCluster.setDedicated(cluster.get("dedicated").asBoolean());
				            rCluster.setEnabled(cluster.get("enabled").asBoolean());
				            Date updateDate = mapper.convertValue(cluster.get("lastUpdated"), Date.class);
				            rCluster.setLastUpdated(updateDate);
				            Date created = mapper.convertValue(cluster.get("created"), Date.class);
				            rCluster.setCreated(created);
		
				            result.add(rCluster);
			        	}catch(Exception ignore) {}
			        }
			        if(response.hasMore()) {
			        	response = response.execute();
			        }else {
			        	break;
			        }
				}
			}
		}catch(Throwable e) {
			result = null;
			LOG.ERROR(this, "Failed to getReparoClustersFromRemote nudoc >>>"+e.getMessage());
		}
		return result;
	}

	private void cacheReparoClusters(List<ReparoCluster> clusterList) {
		Integer cclusterListAge = PaasContext.getIntProperty("Jobsched.v2.cluster.list.cache.age", 3600);
		if (cclusterListAge > 3600 || cclusterListAge < 0) {
			cclusterListAge = 3600;
		}

		String clusterListKey = PaasContext.getProperty("Jobsched.v2.cluster.list", "JobSchedulerV2ClusterList");
		CacheManager.getInstance().set(clusterListKey, JacksonUtil.toJSon(clusterList), cclusterListAge);
	}

	private List<ReparoCluster> getCachedReparoClusters() {
		String clusterListKey = PaasContext.getProperty("Jobsched.v2.cluster.list", "JobSchedulerV2ClusterList");
		String result = (String) CacheManager.getInstance().get(clusterListKey);
		if (StringUtils.isBlank(result)) {
			return null;
		}
		return JacksonUtil.toList(result, ReparoCluster.class);
	}

	public void updateReparoCluster() {
		updateOrCreateReparoCluster(MongoDaoManager.instance().getClusterName());
	}

	public String updateOrCreateReparoCluster(String clusterName) {
		clusterName = StringUtils.trim(clusterName);
		if (StringUtils.isBlank(clusterName)) {
			LOG.WARN(this, "updateReparoCluster failed due to cluster name is empty");
			return null;
		}
		
		String updateResult = null;
		
		if(PaasContext.getBooleanProperty("nudata.enable", false)) {
			try {
				Key key = KeyFactory.create(clusterName);
				RequestFactory fac = RequestFactory.of(docName);
				
				Document doc = null;
				try {
					GetRequest req = fac.startGet(key);
					doc = req.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 10000)).execute();
				}catch(Exception ignore) {}
				
				if(doc==null) {
					ObjectMapper mapper = new ObjectMapper();
					ObjectNode objParent = mapper.createObjectNode();
					objParent.put("clusterName", clusterName);
					objParent.put("dedicated", false);
					objParent.put("enabled", true);
					objParent.putPOJO("created", new Date());
					objParent.putPOJO("lastUpdated", new Date());
					doc = DocumentFactory.createDocument(objParent, new Date(System.currentTimeMillis() + (1000 * 3600 * 24 * 9000)));
					boolean r = fac.startInsert().addForUpsert(key, doc).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute().allSuccess();
					if(!r) {
						LOG.INFO(this, "Failed to upsert reparocluster nudoc for " +clusterName);
						doc = null;
					}else {
						updateResult = clusterName;
					}
				}
				
				
			}catch(Throwable e) {
				LOG.ERROR(this, "Failed to updateOrCreateReparoCluster nudoc for " +clusterName+ ">>>"+e.getMessage());
				//if(!PaasContext.getBooleanProperty("mongo.write.enable", true)) {
					throw new RuntimeException(e);
				//}
			}
		}
		if(PaasContext.getBooleanProperty("mongo.write.enable", true)) {
			try {
				Query<ReparoCluster> query = m_ds.createQuery(ReparoCluster.class);
				query.criteria("clusterName").equal(clusterName);
				ReparoCluster reparoCluster = query.get();
				if (reparoCluster == null) {
					reparoCluster = new ReparoCluster();
					reparoCluster.setClusterName(clusterName);
					reparoCluster.setCreated(new Date());
					reparoCluster.setDedicated(false);
					reparoCluster.setEnabled(true);
					reparoCluster.setLastUpdated(new Date());
					org.mongodb.morphia.Key<ReparoCluster> result = m_ds.save(reparoCluster);
					if (result != null) {
						//updateResult = (String) result.getId();
					}
				} else {
					if (reparoCluster.getCreated() == null) {
						if (reparoCluster.getCreated() == null) {
							reparoCluster.setCreated(new Date());
						}
					}
					reparoCluster.setLastUpdated(new Date());
					org.mongodb.morphia.Key<ReparoCluster> result = m_ds.merge(reparoCluster);
					if (result != null) {
						//updateResult = (String) result.getId();
					}
				}
			} catch (Throwable t) {
				LOG.WARN(this, t, String.format("Failed to update Reparo Cluster %s", clusterName));
				//throw t;
			}
			
		}
		if (StringUtils.isNotBlank(updateResult)) {
			updateReparoClustersCache();
		}
		return updateResult;
	}

	public int deleteReparoCluster(String clusterName) throws Exception {
		int deleteResult = 0;
		clusterName = StringUtils.trim(clusterName);
		if (StringUtils.isBlank(clusterName)) {
			throw new Exception("deleteReparoCluster failed due to cluster name is empty");
		}

		if (StringUtils.equalsIgnoreCase(clusterName, MongoDaoManager.instance().getDefaultClusterName())) {
			throw new Exception(
					"Failed to delete cluster :" + clusterName + " for trying to delete the default cluster");
		}
		
		List<ReparoInstance> reparoInstances = MongoReparoInstanceDao.getInstance().getClusterInstances(null);
		for (ReparoInstance reparoInstance : reparoInstances) {
			if (StringUtils.equalsIgnoreCase(clusterName, reparoInstance.getClusterName())) {
				throw new Exception("Please move intances away from cluster before deleting: " + clusterName);
			}
			if (StringUtils.equalsIgnoreCase(clusterName, reparoInstance.getCurrentActiveClusterName())) {
				throw new Exception(
						String.format("Failed to delele cluster %s for instance %s is still active in this cluster",
								clusterName, reparoInstance.getInstanceId()));
			}
		}


		if(PaasContext.getBooleanProperty("nudata.enable", false)) {
			try {
				Key key = KeyFactory.create(clusterName);
				RequestFactory fac = RequestFactory.of(docName);
				
				DeleteRequest delReq = fac.startDelete().addForDelete(key);
		        DeleteResponse res = delReq.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 10000)).execute();
		        Set<Key> keys = res.getDeletedKeysInDb();
		        deleteResult = keys.size();
				
				
			}catch(Throwable e) {
				LOG.ERROR(this, "Failed to deleteReparoCluster nudoc for " +clusterName+ ">>>"+e.getMessage());
				//if(!PaasContext.getBooleanProperty("mongo.write.enable", true)) {
					throw new RuntimeException(e);
				//}
			}
		}
		if(PaasContext.getBooleanProperty("mongo.write.enable", true)) {
			try {
				Query<ReparoCluster> query = m_ds.createQuery(ReparoCluster.class);
				query.criteria("clusterName").equal(clusterName);
				ReparoCluster reparoCluster = query.get();
				if (reparoCluster != null) {
					WriteResult res = m_ds.delete(query);
					//deleteResult = res.getN();
				}
			} catch (Throwable t) {
				LOG.WARN(this, t, String.format("Failed to update Reparo Cluster %s", clusterName));
				//throw t;
			}
		}

		if (deleteResult > 0) {
			updateReparoClustersCache();
		}
		return deleteResult;
	}

	public String enableReparoCluster(String clusterName, Boolean enabled) throws Exception {
		String enableResult = null;
		clusterName = StringUtils.trim(clusterName);
		if (StringUtils.isBlank(clusterName)) {
			throw new Exception("enableReparoCluster failed due to cluster name is empty");
		}

		if (!enabled && StringUtils.equalsIgnoreCase(clusterName, MongoDaoManager.instance().getDefaultClusterName())) {
			throw new Exception(
					"Failed to disable cluster :" + clusterName + " for trying to diable the default cluster");
		}

		
		if(PaasContext.getBooleanProperty("nudata.enable", false)) {
			try {
				Key key = KeyFactory.create(clusterName);
				RequestFactory fac = RequestFactory.of(docName);
				
				Document doc = null;
				GetRequest req = fac.startGet(key);
				doc = req.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 10000)).execute();
				doc.getContent().put("enabled", enabled).putPOJO("lastUpdated", new Date());
				InsertRequest request = fac.startInsert().addForUpsert(key, doc);
				InsertResponse response = request.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute();
				boolean bAllSuccess = response.allSuccess();
				if(bAllSuccess) {
					enableResult = clusterName;
				}
			}catch(Throwable e) {
				LOG.ERROR(this, "Failed to enableReparoCluster nudoc for " +clusterName+ ">>>"+e.getMessage());
				//if(!PaasContext.getBooleanProperty("mongo.write.enable", true)) {
					throw new RuntimeException(e);
				//}
			}
		}
		if(PaasContext.getBooleanProperty("mongo.write.enable", true)) {
			try {
				Query<ReparoCluster> query = m_ds.createQuery(ReparoCluster.class);
				query.criteria("clusterName").equal(clusterName);
				ReparoCluster reparoCluster = query.get();
				if (reparoCluster != null) {
					reparoCluster.setEnabled(enabled);
					reparoCluster.setLastUpdated(new Date());
					org.mongodb.morphia.Key<ReparoCluster> result = m_ds.merge(reparoCluster);
					if (result != null) {
						//enableResult = (String) result.getId();
					}
				}
			} catch (Throwable t) {
				LOG.WARN(this, t, String.format("Failed to enable Reparo Cluster %s", clusterName));
				//throw t;
			}
		}
		if (StringUtils.isNotBlank(enableResult)) {
			updateReparoClustersCache();
		}
		return enableResult;
	}

	public String markDedicatedReparoCluster(String clusterName, Boolean dedicated) throws Exception {
		String enableResult = null;
		clusterName = StringUtils.trim(clusterName);
		if (StringUtils.isBlank(clusterName)) {
			throw new Exception("markDedicatedReparoCluster failed due to cluster name is empty");
		}

		if (dedicated
				&& StringUtils.equalsIgnoreCase(clusterName, MongoDaoManager.instance().getDefaultClusterName())) {
			throw new Exception(
					"Failed to mark as dedicated :" + clusterName + " for trying to mark the default cluster");
		}

		if(PaasContext.getBooleanProperty("nudata.enable", false)) {
			try {
				Key key = KeyFactory.create(clusterName);
				RequestFactory fac = RequestFactory.of(docName);
				
				Document doc = null;
				GetRequest req = fac.startGet(key);
				doc = req.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 10000)).execute();
				doc.getContent().put("dedicated", dedicated).putPOJO("lastUpdated", new Date());
				InsertRequest request = fac.startInsert().addForUpsert(key, doc);
				InsertResponse response = request.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute();
				boolean bAllSuccess = response.allSuccess();
				if(bAllSuccess) {
					enableResult = clusterName;
				}
			}catch(Throwable e) {
				LOG.ERROR(this, "Failed to markDedicatedReparoCluster nudoc for " +clusterName+ ">>>"+e.getMessage());
				//if(!PaasContext.getBooleanProperty("mongo.write.enable", true)) {
					throw new RuntimeException(e);
				//}
			}
		}
		if(PaasContext.getBooleanProperty("mongo.write.enable", true)) {
			try {
				Query<ReparoCluster> query = m_ds.createQuery(ReparoCluster.class);
				query.criteria("clusterName").equal(clusterName);
				ReparoCluster reparoCluster = query.get();
				if (reparoCluster != null) {
					reparoCluster.setDedicated(dedicated);
					reparoCluster.setLastUpdated(new Date());
					org.mongodb.morphia.Key<ReparoCluster> result = m_ds.merge(reparoCluster);
					if (result != null) {
						//enableResult = (String) result.getId();
					}
				}
			} catch (Throwable t) {
				LOG.WARN(this, t, String.format("Failed to mark dedicated Reparo Cluster %s", clusterName));
				//throw t;
			}
		}
		if (StringUtils.isNotBlank(enableResult)) {
			updateReparoClustersCache();
		}
		return enableResult;
	}
}
