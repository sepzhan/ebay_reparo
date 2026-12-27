package com.ebay.cloud.reparo.db.mongo;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.apache.commons.lang.StringUtils;
import org.mongodb.morphia.Datastore;
import org.mongodb.morphia.query.Query;
import org.monstor.client.RequestFactory;
import org.monstor.client.operations.common.Document;
import org.monstor.client.operations.common.DocumentFactory;
import org.monstor.client.operations.common.Filter;
import org.monstor.client.operations.common.FilterFactory;
import org.monstor.client.operations.common.Key;
import org.monstor.client.operations.common.KeyFactory;
import org.monstor.client.operations.common.KeyWithDocument;
import org.monstor.client.operations.get.GetRequest;
import org.monstor.client.operations.mutate.InsertRequest;
import org.monstor.client.operations.mutate.InsertResponse;
import org.monstor.client.operations.common.Filter.Condition;
import org.monstor.client.operations.query.QueryRequest;
import org.monstor.client.operations.query.QueryResponse;

import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.peers.PeersManager;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

public class MongoReparoInstanceDao {

	// default logical data source name for registerAssetJobs collection
	public static final String DFLT_DS_REPARO_MONGO = "cmsreparomongo";

	private Datastore m_ds = null;
	private String docName = PaasContext.getProperty("reparo.nudoc.instance", "Reparoinstance");

	private MongoReparoInstanceDao() {
		// Initialize the datastore with the morphia entities for this DAO
		try {
			m_ds = MongoDaoManager.instance().getDs();
		}catch(Exception ignore) {}
		// m_ds.ensureIndexes();
	}

	private static class Instance {
		private static final MongoReparoInstanceDao INSTANCE = new MongoReparoInstanceDao();
	}

	public static MongoReparoInstanceDao getInstance() {
		return Instance.INSTANCE;
	}

	// public String getReparoInstanceNotReachQueueLimit() {
	// try {
	// Query<ReparoInstance> query = m_ds.createQuery(ReparoInstance.class);
	// Iterator<ReparoInstance> it =
	// query.field("clusterName").equal(MongoDaoManager.instance().getClusterName())
	// .field("enabled").equal(true).retrievedFields(true,
	// "instanceId").iterator();
	// String targetInstanceId = null;
	// long executingCount = 0;
	// int selectTime = 0;
	// while (it.hasNext()) {
	// selectTime++;
	// if (selectTime > MAX_SELECT_INSTANCE_TIME) {
	// break;
	// }
	// String instanceId = it.next().getInstanceId();
	// long currentHostExecutingCount =
	// MongoReparoJobDAO.getInstance().countExecutingJobsByHost(instanceId);
	// if (executingCount == 0) {
	// executingCount = currentHostExecutingCount;
	// targetInstanceId = instanceId;
	// }
	// if (currentHostExecutingCount < executingCount) {
	// executingCount = currentHostExecutingCount;
	// targetInstanceId = instanceId;
	// }
	// if (executingCount < PaasContext.getIntProperty("Jobsched.ds.poolsize",
	// 100)) {
	// if (targetInstanceId == null) {
	// targetInstanceId = MongoDaoManager.instance().getHostName();
	// }
	// LOG.INFO(this, String.format("Pick up instance %s since it only has %s
	// running jobs",
	// targetInstanceId, executingCount));
	// return targetInstanceId;
	// }
	// }
	// LOG.INFO(this, String.format("Pick up instance %s since it has minimum
	// running jobs %s", targetInstanceId,
	// executingCount));
	// if (targetInstanceId == null) {
	// return MongoDaoManager.instance().getHostName();
	// }
	// return targetInstanceId;
	// } catch (Throwable t) {
	// return "unknowhost";
	// }
	// }

	public List<ReparoInstance> getClusterInstances(final String clusterName) {
		List<ReparoInstance> result = getCachedClusterInstances(clusterName);
		if (result == null || result.isEmpty()) {
			result = getClusterInstancesFromRemote(clusterName);

			// Remove the not existing instances
			List<ReparoInstance> fianlResult = new ArrayList<>();
			if (result != null && !result.isEmpty()) {

				List<String> deployedPeers = PeersManager.getInstance().getDeployedPeers();
				if (deployedPeers == null || deployedPeers.isEmpty()) {
					return result;
				}

				for (ReparoInstance reparoInstance : result) {
					if (deployedPeers.contains(reparoInstance.getInstanceId())) {
						fianlResult.add(reparoInstance);
					} else {
						// FixMe Remove only under dev env
//						if (PaasContext.isDev()) {
//							Query<ReparoInstance> query = m_ds.createQuery(ReparoInstance.class).field("instanceId")
//									.equal(reparoInstance.getInstanceId());
//							ReparoInstance reparoInstanceDeleted = m_ds.findAndDelete(query);
//							if (reparoInstanceDeleted != null) {
//								LOG.INFO(this,
//										String.format("Reparo instance %s is deleted since not in deployed peers: %s",
//												reparoInstanceDeleted.getInstanceId(),
//												JacksonUtil.toJSon(reparoInstanceDeleted)));
//							}
//						}
					}
				}
			}

			result = fianlResult;
			cacheClusterInstances(clusterName, result);
		}
		return result;
	}

	private List<ReparoInstance> getClusterInstancesFromRemote(final String clusterName) {
		List<ReparoInstance> result = null;
		try {
			if(PaasContext.getBooleanProperty("mongo.enable", true)) {
				Query<ReparoInstance> query = m_ds.createQuery(ReparoInstance.class);
				if (StringUtils.isNotBlank(clusterName)) {
					query.criteria("clusterName").equal(clusterName);
				}
				return query.asList();
			}
		}catch(Throwable e) {
			result = null;
			LOG.ERROR(this, "Failed to getClusterInstancesFromRemote nudoc >>>"+e.getMessage());
		}
		
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				result = new ArrayList<ReparoInstance>();
				QueryRequest req = fac.startQueryOnRoot().batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 100)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
				if(StringUtils.isNotBlank(clusterName)) {
	    			Filter filter = FilterFactory.createFilter("clusterName", Condition.EQUAL, clusterName);
	    			req.match(filter);
	    		}
				QueryResponse response = req.execute();
				ObjectMapper mapper = new ObjectMapper();
				while(true) {
			        for (KeyWithDocument kwd: response.getDocuments()) {
			        	try {
				            ObjectNode cluster = kwd.getDocument().getContent();
				            ReparoInstance rInstance = new ReparoInstance();
				            rInstance.setInstanceId(cluster.get("instanceId").asText());
				            rInstance.setClusterName(cluster.get("clusterName").asText());
				            rInstance.setCurrentActiveClusterName(cluster.get("currentActiveClusterName").asText());
				            rInstance.setEnabled(cluster.get("enabled").asBoolean());
				            Date updateDate = mapper.convertValue(cluster.get("lastUpdated"), Date.class);
				            rInstance.setLastUpdated(updateDate);
				            Date created = mapper.convertValue(cluster.get("created"), Date.class);
				            rInstance.setLastUpdated(created);
			
				            result.add(rInstance);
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
			LOG.ERROR(this, "Failed to getClusterInstancesFromRemote nudoc >>>"+e.getMessage());
		}
		
		return result;
	}

	public ReparoInstance getCurrentReparoInstance() {
		return getReparoInstance(MongoDaoManager.instance().getHostName());
	}

	private ReparoInstance getReparoInstance(String targetHost) {
		try {
			if(PaasContext.getBooleanProperty("mongo.enable", true)) {
				try {
					Query<ReparoInstance> query = m_ds.createQuery(ReparoInstance.class);
					query.criteria("instanceId").equal(targetHost);
					return query.get();
				} catch (Throwable t) {
					LOG.WARN(this, t, String.format("Failed to get Reparo instance %s", targetHost));
				}
			}
			
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to getReparoInstance nudoc for " +targetHost+ ">>>"+e.getMessage());
		}
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				Key key = KeyFactory.create(targetHost);
				RequestFactory fac = RequestFactory.of(docName);
				GetRequest req = fac.startGet(key);
				Document doc = req.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 10000)).execute();
				ObjectMapper mapper = new ObjectMapper();
				
	            ObjectNode cluster = doc.getContent();
	            ReparoInstance rInstance = new ReparoInstance();
	            rInstance.setInstanceId(cluster.get("instanceId").asText());
	            rInstance.setClusterName(cluster.get("clusterName").asText());
	            rInstance.setCurrentActiveClusterName(cluster.get("currentActiveClusterName").asText());
	            rInstance.setEnabled(cluster.get("enabled").asBoolean());
	            Date updateDate = mapper.convertValue(cluster.get("lastUpdated"), Date.class);
	            rInstance.setLastUpdated(updateDate);
	            Date created = mapper.convertValue(cluster.get("created"), Date.class);
	            rInstance.setLastUpdated(created);

	            return rInstance;
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to getReparoInstance nudoc for " +targetHost+ ">>>"+e.getMessage());
		}
		
		return null;
	}

	public void updateCurrentReparoInstance() {
		updateInstance(MongoDaoManager.instance().getHostName());
	}

	private void updateInstance(String targetHost) {
		boolean updated = false;
		if(PaasContext.getBooleanProperty("nudata.enable", false)) {
			try {
				Key key = KeyFactory.create(targetHost);
				RequestFactory fac = RequestFactory.of(docName);
				GetRequest req = fac.startGet(key);
				Document doc = null;
				try {
					doc = req.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 10000)).execute();
				}catch(Exception ignore) {}
	            
				if(doc==null) {
					ObjectMapper mapper = new ObjectMapper();
					ObjectNode objParent = mapper.createObjectNode();
					objParent.put("instanceId", targetHost);
					objParent.put("clusterName", MongoDaoManager.instance().getClusterName());
					objParent.put("currentActiveClusterName", MongoDaoManager.instance().getClusterName());
					objParent.put("enabled", true);
					objParent.putPOJO("created", new Date());
					objParent.putPOJO("lastUpdated", new Date());
					doc = DocumentFactory.createDocument(objParent, new Date(System.currentTimeMillis() + (1000 * 3600 * 24 * 9000)));
					boolean r = fac.startInsert().addForUpsert(key, doc).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute().allSuccess();
					if(!r) {
						LOG.INFO(this, "Failed to insertInstance nudoc for " +targetHost);
					}else {
						updated = true;
					}
				}else {
					doc.getContent().put("currentActiveClusterName", MongoDaoManager.instance().getClusterName()).putPOJO("lastUpdated", new Date());
					InsertRequest request = fac.startInsert().addForUpsert(key, doc);
					InsertResponse response = request.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute();
					boolean bAllSuccess = response.allSuccess();
					if(bAllSuccess) {
						updated = true;
					}else {
						LOG.INFO(this, "Failed to updateInstance nudoc for " +targetHost);
					}
				}

			}catch(Throwable e) {
				LOG.ERROR(this, "Failed to getReparoInstance nudoc for " +targetHost+ ">>>"+e.getMessage());
			}
		}
		
		if(PaasContext.getBooleanProperty("mongo.write.enable", true)) {
			try {
				Query<ReparoInstance> query = m_ds.createQuery(ReparoInstance.class);
				query.criteria("instanceId").equal(targetHost);
				ReparoInstance reparoInstance = query.get();
				if (reparoInstance == null) {
					reparoInstance = new ReparoInstance();
					reparoInstance.setInstanceId(targetHost);
					reparoInstance.setClusterName(MongoDaoManager.instance().getClusterName());
					reparoInstance.setCurrentActiveClusterName(MongoDaoManager.instance().getClusterName());
					reparoInstance.setCreated(new Date());
					reparoInstance.setEnabled(true);
					reparoInstance.setLastUpdated(new Date());
					m_ds.save(reparoInstance);
					//updated = true;
	
				} else {
					reparoInstance.setCurrentActiveClusterName(MongoDaoManager.instance().getClusterName());
					reparoInstance.setLastUpdated(new Date());
					m_ds.merge(reparoInstance);
					//updated = true;
				}
	
				
			} catch (Throwable t) {
				LOG.WARN(this, t, String.format("Failed to update Reparo instance %s", targetHost));
			}
		}
		if(updated) {
			expireClusterInstancesCache();
		}
	}

	public Boolean updateInstanceCluster(String targetHost, String clusterName) throws Exception {
		
		boolean result = false;
		if(PaasContext.getBooleanProperty("nudata.enable", false)) {
			try {
				Key key = KeyFactory.create(targetHost);
				RequestFactory fac = RequestFactory.of(docName);
				
				Document doc = null;
				GetRequest req = fac.startGet(key);
				doc = req.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 10000)).execute();
				doc.getContent().put("clusterName", clusterName).putPOJO("lastUpdated", new Date());
				InsertRequest request = fac.startInsert().addForUpsert(key, doc);
				InsertResponse response = request.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute();
				boolean bAllSuccess = response.allSuccess();
				if(bAllSuccess) {
					result = true;
				}
			}catch(Throwable e) {
				LOG.ERROR(this, "Failed to updateInstanceCluster nudoc for " +targetHost+ ">>>"+e.getMessage());
				//if(!PaasContext.getBooleanProperty("mongo.write.enable", true)) {
					throw new RuntimeException(e);
				//}
			}
		}
		if(PaasContext.getBooleanProperty("mongo.write.enable", true)) {
			try {
				Query<ReparoInstance> query = m_ds.createQuery(ReparoInstance.class);
				query.criteria("instanceId").equal(targetHost);
				ReparoInstance reparoInstance = query.get();
				if (reparoInstance == null) {
					//return false;
				} else {
					reparoInstance.setClusterName(clusterName);
					reparoInstance.setLastUpdated(new Date());
					m_ds.merge(reparoInstance);
	
					expireClusterInstancesCache();
					//return true;
				}
			} catch (Throwable t) {
				LOG.WARN(this, t, String.format("Failed to update Reparo instancec clusterName %s", targetHost));
				//throw t;
			}
		}
		return result;
	}

	private void cacheClusterInstances(final String clusterName, List<ReparoInstance> clusterInstances) {
		if (StringUtils.isBlank(clusterName)) {
			return;
		}

		Integer clusterInstancesAge = PaasContext.getIntProperty("Jobsched.v2.cluster.instances.list.cache.age", 1800);
		if (clusterInstancesAge > 1800 || clusterInstancesAge < 0) {
			clusterInstancesAge = 1800;
		}

		String clusterInstancesKey = PaasContext.getProperty("Jobsched.v2.cluster.instances.list." + clusterName,
				"JobSchedulerV2ClusterInstances." + clusterName);
		CacheManager.getInstance().set(clusterInstancesKey, JacksonUtil.toJSon(clusterInstances), clusterInstancesAge);
	}

	private List<ReparoInstance> getCachedClusterInstances(final String clusterName) {
		if (StringUtils.isBlank(clusterName)) {
			return null;
		}

		String clusterInstancesKey = PaasContext.getProperty("Jobsched.v2.cluster.instances.list." + clusterName,
				"JobSchedulerV2ClusterInstances." + clusterName);
		String result = (String) CacheManager.getInstance().get(clusterInstancesKey);
		if (StringUtils.isBlank(result)) {
			return null;
		}
		return JacksonUtil.toList(result, ReparoInstance.class);
	}

	private void expireClusterInstancesCache() {
		List<ReparoCluster> reparoClusters = MongoReparoClusterDao.getInstance().getReparoClusters();
		for (ReparoCluster reparoCluster : reparoClusters) {
			expireClusterInstances(reparoCluster.getClusterName());
		}
	}

	private void expireClusterInstances(final String clusterName) {
		if (StringUtils.isBlank(clusterName)) {
			return;
		}
		String clusterInstancesKey = PaasContext.getProperty("Jobsched.v2.cluster.instances.list." + clusterName,
				"JobSchedulerV2ClusterInstances." + clusterName);
		CacheManager.getInstance().delete(clusterInstancesKey);
	}
}
