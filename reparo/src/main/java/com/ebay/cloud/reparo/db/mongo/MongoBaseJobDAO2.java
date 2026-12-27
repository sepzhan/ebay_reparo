package com.ebay.cloud.reparo.db.mongo;

import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang3.StringUtils;
import org.mongodb.morphia.Datastore;
import org.mongodb.morphia.query.Query;
import org.mongodb.morphia.query.UpdateOperations;
import org.monstor.client.RequestFactory;
import org.monstor.client.operations.common.Document;
import org.monstor.client.operations.common.DocumentFactory;
import org.monstor.client.operations.common.Filter;
import org.monstor.client.operations.common.FilterFactory;
import org.monstor.client.operations.common.Key;
import org.monstor.client.operations.common.KeyFactory;
import org.monstor.client.operations.common.KeyWithDocument;
import org.monstor.client.operations.common.Options;
import org.monstor.client.operations.common.ReadConsistency;
import org.monstor.client.operations.common.Filter.Condition;
import org.monstor.client.operations.get.GetRequest;
import org.monstor.client.operations.mutate.DeleteRequest;
import org.monstor.client.operations.mutate.DeleteResponse;
import org.monstor.client.operations.mutate.InsertRequest;
import org.monstor.client.operations.mutate.InsertResponse;
import org.monstor.client.operations.query.QueryRequest;
import org.monstor.client.operations.query.QueryResponse;
import org.quartz.JobDataMap;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager.JobsListFilter;
import com.ebay.cloud.reparo.util.LOG;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.mongodb.MongoException;
import com.mongodb.WriteResult;

public class MongoBaseJobDAO2 {
	private final static Integer MAX_FETCH_LIMIT = 19999;
	private Datastore m_ds = null;
	private String docName = "Reparojobbase2";

	private MongoBaseJobDAO2() throws MongoException {
		// Initialize the datastore with the morphia entities for this DAO
		try {
			m_ds = MongoDaoManager.instance().getDs();
		}catch(Exception ignore) {}
		// m_ds.ensureIndexes(BaseJobDo.class, true);
	}

	private static class Instance {
		private static final MongoBaseJobDAO2 INSTANCE = new MongoBaseJobDAO2();
	}

	public static MongoBaseJobDAO2 getInstance() {
		return Instance.INSTANCE;
	}

	public static synchronized Boolean isMongoDBAvailable() {
		return getInstance() != null;
	}

	/**
	 * Updates a BaseMongoJobDo instance
	 * 
	 * @param job
	 */

	public void update(BaseJobDo job) {
		if(PaasContext.getBooleanProperty("nudata.enable", false)) {
			try {
				String strId = job.getJobId();
				Key key = KeyFactory.create(strId);
				RequestFactory fac = RequestFactory.of(docName);
				ObjectMapper mapper = new ObjectMapper();
				ObjectNode objParent = mapper.createObjectNode();
				objParent.put("_id", job.getJobId());
				objParent.put("jobId", job.getJobId());
				objParent.put("clusterName", job.getClusterName());
				objParent.put("groupName", job.getGroupName());
				objParent.put("jobName", job.getJobName());
				objParent.put("ownerName", job.getOwnerName());

				objParent.put("jobStatus", job.getJobStatus());
				objParent.put("jobStage", job.getJobStage());
				objParent.put("jobBussinessId", job.getJobBussinessId());

				objParent.put("jobAliasName", job.getJobAliasName());
				objParent.putPOJO("jobSimpleName", job.getJobSimpleName());
				objParent.putPOJO("additionalData", job.getAdditionalData());
				objParent.putPOJO("statusMessage", job.getStatusMessage());

				objParent.putPOJO("createdDate", job.getCreatedDate());
				objParent.putPOJO("endDate", job.getEndDate());
				objParent.putPOJO("updateDate", job.getUpdateDate());
				
				Document doc = DocumentFactory.createDocument(objParent, new Date(System.currentTimeMillis() + (1000 * 3600 * 24 * 90)));
				boolean result = fac.startInsert().addForUpsert(key, doc).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 10000)).execute().allSuccess();
				if(!result) {
					LOG.INFO(this, "Failed to upsert nudoc base job for " +job.getJobId());
				}
			}catch(Throwable e) {
				LOG.ERROR(this, "Failed to upsert nudoc base job for " +job.getJobId()+ ">>>"+e.getMessage());
				//if(!PaasContext.getBooleanProperty("mongo.write.enable", true)) {
					throw new RuntimeException(e);
				//}
			}
		}
		if(PaasContext.getBooleanProperty("mongo.write.enable", true)) {
			try {
				m_ds.merge(job);
			}catch(Exception ignore) {}
		}
	}

	/**
	 * Creates a BaseMongoJobDo instance.
	 * 
	 * @param job
	 */
	public void create(BaseJobDo job) {
		if(PaasContext.getBooleanProperty("nudata.enable", false)) {
			try {
				String strId = job.getJobId();
				Key key = KeyFactory.create(strId);
				RequestFactory fac = RequestFactory.of(docName);
				ObjectMapper mapper = new ObjectMapper();
				ObjectNode objParent = mapper.createObjectNode();
				objParent.put("_id", job.getJobId());
				objParent.put("jobId", job.getJobId());
				objParent.put("clusterName", job.getClusterName());
				objParent.put("groupName", job.getGroupName());
				objParent.put("jobName", job.getJobName());
				objParent.put("ownerName", job.getOwnerName());

				objParent.put("jobStatus", job.getJobStatus());
				objParent.put("jobStage", job.getJobStage());
				objParent.put("jobBussinessId", job.getJobBussinessId());

				objParent.put("jobAliasName", job.getJobAliasName());
				objParent.putPOJO("jobSimpleName", job.getJobSimpleName());
				objParent.putPOJO("additionalData", job.getAdditionalData());
				objParent.putPOJO("statusMessage", job.getStatusMessage());

				objParent.putPOJO("createdDate", job.getCreatedDate());
				objParent.putPOJO("endDate", job.getEndDate());
				objParent.putPOJO("updateDate", job.getUpdateDate());
				
				Document doc = DocumentFactory.createDocument(objParent, new Date(System.currentTimeMillis() + (1000 * 3600 * 24 * 90)));
				boolean result = fac.startInsert().addForUpsert(key, doc).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 10000)).execute().allSuccess();
				if(!result) {
					LOG.INFO(this, "Failed to upsert nudoc base job for " +job.getJobId());
				}
			}catch(Throwable e) {
				LOG.ERROR(this, "Failed to upsert nudoc base job for " +job.getJobId()+ ">>>"+e.getMessage());
				//if(!PaasContext.getBooleanProperty("mongo.write.enable", true)) {
					throw new RuntimeException(e);
				//}
			}
		}
		if(PaasContext.getBooleanProperty("mongo.write.enable", true)) {
			try {
				m_ds.save(job);
			}catch(Exception ignore) {}
		}
	}

	

	/**
	 * Delete BaseMongoJobDo instance given the jobIds.
	 * 
	 * @param jobId
	 */
	public Integer delete(List<String> jobIds) {
		int result = 0;
		if(PaasContext.getBooleanProperty("nudata.enable", false)) {
			try {
				RequestFactory fac = RequestFactory.of(docName);
				DeleteRequest delReq = fac.startDelete();
				for (String jobId: jobIds) {
		            Key key = KeyFactory.create(jobId);
		            delReq.addForDelete(key);
		        }
		        DeleteResponse res = delReq.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 10000)).execute();
		        Set<Key> keys = res.getDeletedKeysInDb();
				result = keys.size();
			}catch(Throwable e) {
				LOG.ERROR(this, "Failed to delete nudoc base job for " +jobIds+ ">>>"+e.getMessage());
				//if(!PaasContext.getBooleanProperty("mongo.write.enable", true)) {
					throw new RuntimeException(e);
				//}
			}
		}
		if(PaasContext.getBooleanProperty("mongo.write.enable", true)) {
			try {
				Query<BaseJobDo> query = m_ds.createQuery(BaseJobDo.class).filter("jobId in", jobIds);
				WriteResult wr = m_ds.delete(query);
				//result = wr.getN();
			}catch(Exception ignore) {}
		}
		return result;
	}
	
    /**
     * Finds a BaseMongoJobDo instance given the jobIds.
     * 
     * @param jobIds
     * @return List<BaseMongoJobDo>
     */
    public List<BaseJobDo> findJobs(List<String> jobIds) {
    	List<BaseJobDo> result = null;
    	try {
    		if(PaasContext.getBooleanProperty("mongo.enable", true)) {
    			Query<BaseJobDo> q = m_ds.createQuery(BaseJobDo.class).filter("jobId in", jobIds);
    			result = q.asList();
    			return result;
    		}
    	}catch(Throwable e) {
			result = null;
			LOG.ERROR(this, "Failed to findJobs nudoc base job for " +jobIds+ ">>>"+e.getMessage());
			if(!PaasContext.getBooleanProperty("nudata.enable", true)) {
				throw new RuntimeException(e);
			}
		}
		
    	try {
    		if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				result = new ArrayList<BaseJobDo>();
				Filter filter = null;
				
				for(int i=1;i<=jobIds.size();i++) {
					String jobId = jobIds.get(i-1);
					Filter filter2 = FilterFactory.createFilter("jobId", Condition.EQUAL, jobId);
					if(filter==null) {
						filter = filter2;
					}else {
						filter = filter.or(filter2);
					}
					if(i%200==0 || i==jobIds.size()) {
						QueryRequest req = fac.startQueryOnRoot().match(filter).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 250)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 300000));
						QueryResponse response = null;//req.execute();

						final QueryRequest req2 = req;
			        	ExecutorService executor = Executors.newCachedThreadPool();
			        	Callable<QueryResponse> task = new Callable<QueryResponse>() {
			        	   public QueryResponse call() throws Exception{
			        	      return req2.execute();
			        	   }
			        	};
			        	Future<QueryResponse> future = executor.submit(task);
			        	response = future.get(60, TimeUnit.SECONDS); 
			        	
						ObjectMapper mapper = new ObjectMapper();
						while(true) {
					        for (KeyWithDocument kwd: response.getDocuments()) {
					        	try {
						            ObjectNode job = kwd.getDocument().getContent();
						            BaseJobDo rJob = new BaseJobDo();
						            rJob.setJobId(job.get("_id").asText());
						            rJob.setJobId(job.get("jobId").asText());
						            try {
						            	rJob.setClusterName(job.get("clusterName").asText());
						            }catch(Exception ignore) {}
						            try {
						            	rJob.setGroupName(job.get("groupName").asText());
						            }catch(Exception ignore) {}
						            try {
						            	rJob.setJobName(job.get("jobName").asText());
						            }catch(Exception ignore) {}
						            try {
						            	rJob.setOwnerName(job.get("ownerName").asText());
						            }catch(Exception ignore) {}
		
						            rJob.setJobStatus(job.get("jobStatus").asText());
						            try {
						            	rJob.setJobStage(job.get("jobStage").asText());
						            }catch(Exception ignore) {}
						            try {
						            	rJob.setJobBussinessId(job.get("jobBussinessId").asText());
						            }catch(Exception ignore) {}
		
						            try {
						            	rJob.setJobAliasName(job.get("jobAliasName").asText());
						            }catch(Exception ignore) {}
						            try {
						            	rJob.setJobSimpleName(job.get("jobSimpleName").asText());
						            }catch(Exception ignore) {}
						            try {
						            	rJob.setAdditionalData(job.get("additionalData").asText());
						            }catch(Exception ignore) {}
						            try {
						            	rJob.setStatusMessage(job.get("statusMessage").asText());
						            }catch(Exception ignore) {}
						            
						            Date createdDate = mapper.convertValue(job.get("createdDate"), Date.class);
						            Date endDate = mapper.convertValue(job.get("endDate"), Date.class);
						            Date updateDate = mapper.convertValue(job.get("updateDate"), Date.class);
						            
						            rJob.setCreatedDate(createdDate);
						            rJob.setEndDate(endDate);
						            rJob.setUpdateDate(updateDate);
		
						            result.add(rJob);
						        }catch(Exception ignore) {}
					        }
					        if(response.hasMore()) {
					        	try {
						        	final QueryResponse response2 = response;
						        	executor = Executors.newCachedThreadPool();
						        	task = new Callable<QueryResponse>() {
						        	   public QueryResponse call() throws Exception{
						        	      return response2.execute();
						        	   }
						        	};
						        	future = executor.submit(task);
						        	response = future.get(300, TimeUnit.SECONDS); 
					        	}catch(Exception e) {
					    			LOG.ERROR(this, "Failed to fetch query result nudoc>>>"+e.getMessage()+(filter!=null?(">>>"+filter.toString()):""));
					    			break;
					        	}
					        	//response = response.execute();
					        }else {
					        	break;
					        }
						}
			            filter = null;

					}
				}
			}
    	}catch(Throwable e) {
			LOG.ERROR(this, "Failed to findJobs nudoc base job for " +jobIds+ ">>>"+e.getMessage());
			throw new RuntimeException(e);
		}
        return result;
    }

	/**
	 * Finds a BaseMongoJobDo instance given the jobId.
	 * 
	 * @param jobId
	 * @return BaseMongoJobDo
	 */
	public BaseJobDo findJob(String jobId) {
		try {
			if(PaasContext.getBooleanProperty("mongo.enable", true)) {
				Query<BaseJobDo> q = m_ds.createQuery(BaseJobDo.class).filter("jobId", jobId);
				return q.get();
			}
			
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to findJobs nudoc base job for " +jobId+ ">>>"+e.getMessage());
			if(!PaasContext.getBooleanProperty("nudata.enable", true)) {
				throw new RuntimeException(e);
			}
		}
		
		
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				Filter filter = FilterFactory.createFilter("jobId", Condition.EQUAL, jobId);
				QueryRequest req = fac.startQueryOnRoot().match(filter).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 100)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000));;
				QueryResponse response = req.execute();
				ObjectMapper mapper = new ObjectMapper();
				
		        for (KeyWithDocument kwd: response.getDocuments()) {
		        	try {
			            ObjectNode job = kwd.getDocument().getContent();
			            BaseJobDo rJob = new BaseJobDo();
			            rJob.setJobId(job.get("_id").asText());
			            rJob.setJobId(job.get("jobId").asText());
			            try {
			            	rJob.setClusterName(job.get("clusterName").asText());
			            }catch(Exception ignore) {}
			            try {
			            	rJob.setGroupName(job.get("groupName").asText());
			            }catch(Exception ignore) {}
			            try {
			            	rJob.setJobName(job.get("jobName").asText());
			            }catch(Exception ignore) {}
			            try {
			            	rJob.setOwnerName(job.get("ownerName").asText());
			            }catch(Exception ignore) {}
	
			            rJob.setJobStatus(job.get("jobStatus").asText());
			            try {
			            	rJob.setJobStage(job.get("jobStage").asText());
			            }catch(Exception ignore) {}
			            try {
			            	rJob.setJobBussinessId(job.get("jobBussinessId").asText());
			            }catch(Exception ignore) {}
			            try {
			            	rJob.setJobAliasName(job.get("jobAliasName").asText());
			            }catch(Exception ignore) {}
			            try {
			            	rJob.setJobSimpleName(job.get("jobSimpleName").asText());
			            }catch(Exception ignore) {}
			            try {
			            	rJob.setAdditionalData(job.get("additionalData").asText());
			            }catch(Exception ignore) {}
			            try {
			            	rJob.setStatusMessage(job.get("statusMessage").asText());
			            }catch(Exception ignore) {}
			            
			            Date createdDate = mapper.convertValue(job.get("createdDate"), Date.class);
			            Date endDate = mapper.convertValue(job.get("endDate"), Date.class);
			            Date updateDate = mapper.convertValue(job.get("updateDate"), Date.class);
			            
			            rJob.setCreatedDate(createdDate);
			            rJob.setEndDate(endDate);
			            rJob.setUpdateDate(updateDate);
			            return rJob;
		        	}catch(Exception ignore) {}
		        }
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to findJobs nudoc base job for " +jobId+ ">>>"+e.getMessage());
			throw new RuntimeException(e);
		}

		return null;
	}

	/**
	 * Finds and modify the BaseMongoJobDo instance given the jobId and the
	 * field to modify. Returns null if the object is not found.
	 * 
	 * @param jobId
	 * @param fieldExpr
	 * @param value
	 * @return BaseMongoJobDo
	 */
	public BaseJobDo findJobAndModify(String jobId, String fieldExpr, Object value) {
		return findJobAndModify(jobId, new String[] { fieldExpr }, new Object[] { value });
	}

	/**
	 * Finds and modify the BaseMongoJobDo instance given the jobId and fields
	 * to modify. Returns null if the object is not found.
	 * 
	 * @param jobId
	 * @param fieldExprList
	 * @param valueList
	 * @return BaseMongoJobDo
	 */
	public BaseJobDo findJobAndModify(String jobId, String[] fieldExprList, Object[] valueList) {
		BaseJobDo udpatedJob = null;
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				Key key = KeyFactory.create(jobId);
				GetRequest req = fac.startGet(key).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 20000)); //.setOption(Options.READ_CONSISTENCY, ReadConsistency.STRONG.name())
				Document doc = null;
				for (int i=0;i<3;i++) {
					try {
						doc = req.execute();
					}catch(Exception e) {
						if(i==2 || StringUtils.containsIgnoreCase(e.getMessage(),"DOCUMENT_NOT_FOUND")) {
							throw e;
						}
					}
					if(doc!=null) {
						break;
					}
				}
				for (int i=0; i<fieldExprList.length; i++) {
					String field = fieldExprList[i];
					Object value = valueList[i];
					if(value instanceof Date) {
						doc.getContent().putPOJO(field, (Date)value);
					}else {
						doc.getContent().put(field, (String)value);
					}
				}
				
				InsertRequest request = fac.startInsert().addForUpsert(key, doc);
				InsertResponse response = request.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute();
				boolean bAllSuccess = response.allSuccess();
				if(bAllSuccess) {
					ObjectMapper mapper = new ObjectMapper();
		            ObjectNode job = doc.getContent();
		            BaseJobDo rJob = new BaseJobDo();
		            rJob.setJobId(job.get("_id").asText());
		            rJob.setJobId(job.get("jobId").asText());
		            try {
		            	rJob.setClusterName(job.get("clusterName").asText());
		            }catch(Exception ignore) {}
		            try {
		            	rJob.setGroupName(job.get("groupName").asText());
		            }catch(Exception ignore) {}
		            try {
		            	rJob.setJobName(job.get("jobName").asText());
		            }catch(Exception ignore) {}
		            try {
		            	rJob.setOwnerName(job.get("ownerName").asText());
		            }catch(Exception ignore) {}
		            
		            rJob.setJobStatus(job.get("jobStatus").asText());
		            try {
		            	rJob.setJobStage(job.get("jobStage").asText());
		            }catch(Exception ignore) {}
		            try {
		            	rJob.setJobBussinessId(job.get("jobBussinessId").asText());
		            }catch(Exception ignore) {}
		            try {
		            	rJob.setJobAliasName(job.get("jobAliasName").asText());
		            }catch(Exception ignore) {}
		            try {
		            	rJob.setJobSimpleName(job.get("jobSimpleName").asText());
		            }catch(Exception ignore) {}
		            try {
		            	rJob.setAdditionalData(job.get("additionalData").asText());
		            }catch(Exception ignore) {}
		            try {
		            	rJob.setStatusMessage(job.get("statusMessage").asText());
		            }catch(Exception ignore) {}
		            
		            Date createdDate = mapper.convertValue(job.get("createdDate"), Date.class);
		            Date endDate = mapper.convertValue(job.get("endDate"), Date.class);
		            Date updateDate = mapper.convertValue(job.get("updateDate"), Date.class);
		            
		            rJob.setCreatedDate(createdDate);
		            rJob.setEndDate(endDate);
		            rJob.setUpdateDate(updateDate);
		            udpatedJob = rJob;
				}
			}
			
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to findJobAndModify nudoc base job for " +jobId+ ">>>"+e.getMessage());
			//if(!PaasContext.getBooleanProperty("mongo.write.enable", true)) {
				throw new RuntimeException(e);
			//}
		}
		
		if(PaasContext.getBooleanProperty("mongo.write.enable", true)) {
			try {
				Query<BaseJobDo> q = m_ds.createQuery(BaseJobDo.class).filter("jobId", jobId);
		
				UpdateOperations<BaseJobDo> uo = m_ds.createUpdateOperations(BaseJobDo.class);
				for (int i = 0; i < fieldExprList.length; i++) {
					if (valueList[i] != null) {
						uo.set(fieldExprList[i], valueList[i]);
					} else {
						uo.unset(fieldExprList[i]);
						LOG.WARN(this, String.format("Field %s will be set to null: %s", fieldExprList[i], jobId));
					}
				}
				long start = System.currentTimeMillis();
				BaseJobDo baseJobDo = m_ds.findAndModify(q, uo);
				LOG.INFO(this,
						"[findJobAndModify] [" + (System.currentTimeMillis() - start) + "ms] findJobAndModify: " + jobId);
				BaseJobDo udpatedJob2 = null;
				udpatedJob2 = baseJobDo;
				if(udpatedJob==null) {
					//udpatedJob = udpatedJob2;
				}
			}catch(Exception ignore) {}
		}
		return udpatedJob;
	}

	public Integer searchAndDeleteByJobSimpleName(String jobSimpleName) {
		int result = 0;
		if(PaasContext.getBooleanProperty("nudata.enable", false)) {
			try {
				RequestFactory fac = RequestFactory.of(docName);
				Filter filter = FilterFactory.createFilter("jobSimpleName", Condition.EQUAL, jobSimpleName);
				QueryRequest req = fac.startQueryOnRoot().match(filter).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 100)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
				
				QueryResponse response = req.execute();
				DeleteRequest delReq = fac.startDelete();
		        for (KeyWithDocument kwd: response.getDocuments()) {
		        	try {
			            ObjectNode job = kwd.getDocument().getContent();
			            String jobId = job.get("jobId").asText();
			            Key key = KeyFactory.create(jobId);
			            delReq.addForDelete(key);
		        	}catch(Exception ignore) {}
		        }
		        DeleteResponse res = delReq.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute();
		        Set<Key> keys = res.getDeletedKeysInDb();
				result = keys.size();
			}catch(Throwable e) {
				//if(!PaasContext.getBooleanProperty("mongo.write.enable", true)) {
					throw new RuntimeException(e);
				//}
			}
		}
		if(PaasContext.getBooleanProperty("mongo.write.enable", true)) {
			try {
				Query<BaseJobDo> searchQuery = m_ds.createQuery(BaseJobDo.class);
				searchQuery.filter("jobSimpleName", jobSimpleName);
				long start = System.currentTimeMillis();
				WriteResult wr = m_ds.delete(searchQuery);
				LOG.DEBUG(this, "[searchAndDeleteByJobName] [ " + (System.currentTimeMillis() - start)
						+ " ms ] mongoDB query: " + searchQuery.toString());				
				//result = wr.getN();
			} catch (Throwable t) {
				//throw new RuntimeException(t);
			}
		}
		return result;
	}

	/**
	 * Finds a list of BaseMongoJobDo instances given the JobsListFilter. The
	 * BaseMongoJobDo returned would be a shallow object that only contains the
	 * jobId.
	 * 
	 * @param jobFilter
	 * @return List<BaseMongoJobDo>
	 */
	public List<BaseJobDo> findJobs(JobsListFilter jobFilter) {
		long overallStart = System.currentTimeMillis();
		List<BaseJobDo> result = null;
		
		try {
			if(PaasContext.getBooleanProperty("mongo.enable", true)) {
				Query<BaseJobDo> q = m_ds.createQuery(BaseJobDo.class);
				// q.retrievedFields(true, "jobId");
		
				if (jobFilter.clusterName != null) {
					q.field("clusterName").equal(jobFilter.clusterName);
				}
		
				// first filter on owner
				if (jobFilter.userName != null) {
					q.field("ownerName").equal(jobFilter.userName);
				}
				if (jobFilter.startDate != null) {
					q.field("createdDate").greaterThanOrEq(jobFilter.startDate);
				}
				if (jobFilter.maxStartDate != null) {
					q.field("createdDate").lessThanOrEq(jobFilter.maxStartDate);
				}
				if (jobFilter.endDate != null) {
					q.field("endDate").lessThanOrEq(jobFilter.endDate);
				}
				if(jobFilter.minEndDate != null){
					q.field("endDate").greaterThanOrEq(jobFilter.minEndDate);
				}
				if (jobFilter.jobStatus != null && jobFilter.jobStatus != JobStatusEnum.UNKNOWN) {
					q.field("jobStatus").equal(jobFilter.jobStatus.toString());
				}
				if (jobFilter.jobName != null) {
					q.field("jobSimpleName").equal(jobFilter.jobName);
				}
				if (jobFilter.jobAliasName != null) {
					q.field("jobAliasName").equal(jobFilter.jobAliasName);
				}
				if (jobFilter.excludeJobName != null) {
					q.field("jobSimpleName").notEqual(jobFilter.excludeJobName);
				}
		
				BaseJobInputDo jobInputDo = null;
				if (jobFilter.jsonInputClaz != null) {
					jobInputDo = getInputDoInstance(jobFilter.jsonInputClaz);
				}
				if (jobFilter.searchNames != null) {
					if (jobFilter.searchNames.length == 1 && StringUtils.equalsIgnoreCase(jobFilter.searchNames[0], "id")) {
						q.field("jobBussinessId").equal(jobFilter.values[0].toString());
					} else {
						// keep this
						q.disableValidation();
		
						String jsonKey;
		
						for (int i = 0; i < jobFilter.searchNames.length; i++) {
							jsonKey = jobFilter.searchNames[i];
		
							if (jobInputDo != null) {
								jsonKey = jobInputDo.mapInputKey(jsonKey);
							}
		
							if (jsonKey != null) {
								q.field("jobInputDo." + jsonKey).equal(jobFilter.values[i]);
							}
						}
					}
				}
		
				if (jobFilter.order != null) {
					q.order(jobFilter.order);
				} else {
					q.order("-createdDate");
				}
		
				if (jobFilter.skip >= 0) {
					q.offset(jobFilter.skip);
				}
		
				if (jobFilter.limit <= 0 || jobFilter.limit > MAX_FETCH_LIMIT) {
					jobFilter.limit = MAX_FETCH_LIMIT;
				}
		
				if (jobFilter.limit > 0) {
					q.limit(jobFilter.limit);
				}
		
				long start = System.currentTimeMillis();
				result = q.asList();
				LOG.INFO(this,
						"[findJobs] [" + (System.currentTimeMillis() - start) + "ms] List jobs using filter: " + q.toString());
				return result;
			}
			
		}catch(Throwable e) {
			result = null;
			if(!PaasContext.getBooleanProperty("nudata.enable", true)) {
				throw new RuntimeException(e);
			}
		}
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				Filter filter = null;
				String hint = "";
				
				if (jobFilter.startDate != null) {
					Filter n = FilterFactory.createFilter("createdDate", Condition.GREATER_THAN_OR_EQUAL, jobFilter.startDate);
					filter = (filter==null?n:filter.and(n));
					//hint = "createdDate";
				}
				if (jobFilter.maxStartDate != null) {
					Filter n = FilterFactory.createFilter("createdDate", Condition.LESS_THAN_OR_EQUAL, jobFilter.maxStartDate);
					filter = (filter==null?n:filter.and(n));
					//hint = "createdDate";
				}
				if (jobFilter.endDate != null) {
					Filter n = FilterFactory.createFilter("endDate", Condition.LESS_THAN_OR_EQUAL, jobFilter.endDate);
					filter = (filter==null?n:filter.and(n));
					//hint = "endDate";
				}
				if(jobFilter.minEndDate != null){
					Filter n = FilterFactory.createFilter("endDate", Condition.GREATER_THAN_OR_EQUAL, jobFilter.minEndDate);
					filter = (filter==null?n:filter.and(n));
					//hint = "endDate";
				}
				if (jobFilter.clusterName != null) {
					Filter n = FilterFactory.createFilter("clusterName", Condition.EQUAL, jobFilter.clusterName);
					filter = (filter==null?n:filter.and(n));
					//hint = "clusterName";
				}
		
				if (jobFilter.userName != null) {
					Filter n = FilterFactory.createFilter("ownerName", Condition.EQUAL, jobFilter.userName);
					filter = (filter==null?n:filter.and(n));
					//hint = "ownerName";
				}
				if (jobFilter.jobStatus != null && jobFilter.jobStatus != JobStatusEnum.UNKNOWN) {
					Filter n = FilterFactory.createFilter("jobStatus", Condition.EQUAL, jobFilter.jobStatus.toString());
					filter = (filter==null?n:filter.and(n));
//					hint = "jobStatus";
				}
				if (jobFilter.jobName != null) {
					Filter n = FilterFactory.createFilter("jobSimpleName", Condition.EQUAL, jobFilter.jobName);
					filter = (filter==null?n:filter.and(n));
					//hint = "jobSimpleName";
				}
				if (jobFilter.jobAliasName != null) {
					Filter n = FilterFactory.createFilter("jobAliasName", Condition.EQUAL, jobFilter.jobAliasName);
					filter = (filter==null?n:filter.and(n));
					//hint = "jobAliasName";
				}
				if (jobFilter.excludeJobName != null) {
					Filter n = FilterFactory.createFilter("jobSimpleName", Condition.NOT_EQUAL, jobFilter.excludeJobName);
					filter = (filter==null?n:filter.and(n));
					//hint = "jobSimpleName";
				}
		
				BaseJobInputDo jobInputDo = null;
				if (jobFilter.jsonInputClaz != null) {
					jobInputDo = getInputDoInstance(jobFilter.jsonInputClaz);
				}
				if (jobFilter.searchNames != null) {
					if (jobFilter.searchNames.length == 1 && StringUtils.equalsIgnoreCase(jobFilter.searchNames[0], "id")) {
						Filter n = FilterFactory.createFilter("jobBussinessId", Condition.EQUAL, jobFilter.values[0].toString());
						filter = (filter==null?n:filter.and(n));
						//if(!StringUtils.equalsIgnoreCase(jobFilter.order,"!order")){
						hint = "jobBussinessId";
						//}
					} else {
						String jsonKey;
						for (int i = 0; i < jobFilter.searchNames.length; i++) {
							jsonKey = jobFilter.searchNames[i];
							if (jobInputDo != null) {
								jsonKey = jobInputDo.mapInputKey(jsonKey);
							}
							if (jsonKey != null) {
								Filter n = FilterFactory.createFilter("jobInputDo." + jsonKey, Condition.EQUAL, jobFilter.values[i].toString());
								filter = (filter==null?n:filter.and(n));
							}
						}
					}
				}

                GregorianCalendar calendar = new GregorianCalendar();
                calendar.add(Calendar.MONTH, -3);
                Date threeMonthsAgo = calendar.getTime();
                Filter createdDateFilter = FilterFactory.createFilter("createdDate", Condition.GREATER_THAN_OR_EQUAL, threeMonthsAgo);
                filter = (filter==null?createdDateFilter:filter.and(createdDateFilter));
				
				
				QueryRequest req = null;
				if(filter!=null) {
					req = fac.startQueryOnRoot().match(filter).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 50)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 300000)).setOption(Options.READ_CONSISTENCY, ReadConsistency.EVENTUAL.name());
				}else {
					req = fac.startQueryOnRoot().batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 50)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 300000)).setOption(Options.READ_CONSISTENCY, ReadConsistency.EVENTUAL.name());
				}
				if(StringUtils.isNotBlank(hint)) {
					req.setOption(Options.INDEX_HINT, hint);
				}
				if (jobFilter.order != null && !StringUtils.equalsIgnoreCase(jobFilter.order,"!order")) {
					if(StringUtils.startsWith(jobFilter.order, "-")) {
						req.orderDescending(jobFilter.order.substring(1));
					}else {
						req.orderAscending(jobFilter.order);
					}
				} else {
					req.orderDescending("createdDate");
				}
		
//				if (jobFilter.skip >0) {
//					req.skip(jobFilter.skip);
//				}
		
//				if (jobFilter.limit <= 0 || jobFilter.limit > MAX_FETCH_LIMIT) {
//					jobFilter.limit = 100;
//				}
//		
//				if (jobFilter.limit > 0) {
//					req.batchSize(jobFilter.limit);
//				}
		
				long start = System.currentTimeMillis();
				
				QueryResponse response = null; //req.execute();
				
				final QueryRequest req2 = req;
	        	ExecutorService executor = Executors.newCachedThreadPool();
	        	Callable<QueryResponse> task = new Callable<QueryResponse>() {
	        	   public QueryResponse call() throws Exception{
	        	      return req2.execute();
	        	   }
	        	};
	        	Future<QueryResponse> future = executor.submit(task);
				long requestStart = System.currentTimeMillis();
	        	response = future.get(300, TimeUnit.SECONDS);
				long requestEnd = System.currentTimeMillis();				
				
				ObjectMapper mapper = new ObjectMapper();
				result = new ArrayList<BaseJobDo>();
				
				if (jobFilter.limit <= 0 || jobFilter.limit > MAX_FETCH_LIMIT) {
					jobFilter.limit = MAX_FETCH_LIMIT;
				}
				
				if (jobFilter.skip <0) {
					jobFilter.skip = 0;
				}

				
				for(int i=0; i<(float)(jobFilter.skip+jobFilter.limit)/PaasContext.getIntProperty("reparo.nudata.query.limit", 50); i++) {
					LOG.INFO(this, "Reparojobbase2 findJobs handle " + (i+1) + " th request>>>"+(response==null?"":(response.getDocuments()==null?"":response.getDocuments().size())));
			        for (KeyWithDocument kwd: response.getDocuments()) {
			        	BaseJobDo rJob = new BaseJobDo();			        	
			        	try {
			        		ObjectNode job = kwd.getDocument().getContent();				            
				            rJob.setJobId(job.get("_id").asText());
				            rJob.setJobId(job.get("jobId").asText());
				            try {
				            	rJob.setClusterName(job.get("clusterName").asText());
				            }catch(Exception ignore) {}
				            try {
				            	rJob.setGroupName(job.get("groupName").asText());
				            }catch(Exception ignore) {}
				            try {
				            	rJob.setJobName(job.get("jobName").asText());
				            }catch(Exception ignore) {}
				            try {
				            	rJob.setOwnerName(job.get("ownerName").asText());
				            }catch(Exception ignore) {}
		
				            rJob.setJobStatus(job.get("jobStatus").asText());
				            try {
				            	rJob.setJobStage(job.get("jobStage").asText());
				            }catch(Exception ignore) {}
				            try {
				            	rJob.setJobBussinessId(job.get("jobBussinessId").asText());
				            }catch(Exception ignore) {}
		
				            try {
				            	rJob.setJobAliasName(job.get("jobAliasName").asText());
				            }catch(Exception ignore) {}
				            try {
				            	rJob.setJobSimpleName(job.get("jobSimpleName").asText());
				            }catch(Exception ignore) {}
				            try {
				            	rJob.setAdditionalData(job.get("additionalData").asText());
				            }catch(Exception ignore) {}
				            try {
				            	rJob.setStatusMessage(job.get("statusMessage").asText());
				            }catch(Exception ignore) {}
				            
				            Date createdDate = mapper.convertValue(job.get("createdDate"), Date.class);
				            Date endDate = mapper.convertValue(job.get("endDate"), Date.class);
				            Date updateDate = mapper.convertValue(job.get("updateDate"), Date.class);
				            
				            rJob.setCreatedDate(createdDate);
				            rJob.setEndDate(endDate);
				            rJob.setUpdateDate(updateDate);
		
				            result.add(rJob);
			        	}catch(Exception e) {
			        		LOG.ERROR(this, "Reparojobbase2 Failed to fetch query result nudoc>>>"+rJob.getJobId()+">>>"+e.getMessage());
			        	}
			        }
					if (result.size() >= jobFilter.skip + jobFilter.limit) {						
						break;
					}
			        if(response.hasMore()) {
			        	try {
				        	final QueryResponse response2 = response;
				        	executor = Executors.newCachedThreadPool();
				        	task = new Callable<QueryResponse>() {
				        	   public QueryResponse call() throws Exception{
				        	      return response2.execute();
				        	   }
				        	};
				        	future = executor.submit(task);
					        long nextRequestEnd = System.currentTimeMillis();
				        	response = future.get(300, TimeUnit.SECONDS);
					        long nextRequesEnd = System.currentTimeMillis();					        
			        	}catch(Exception e) {
			    			LOG.ERROR(this, "Failed to fetch query result nudoc>>>"+e.getMessage()+(filter!=null?(">>>"+filter.toString()):""));
			    			break;
			        	}
			        }else {
			        	break;
			        }
				}
				if(filter!=null) {
		        	LOG.INFO(this,
						"[findJobs] [" + (System.currentTimeMillis() - start) + "ms] List jobs using nudata filter: " + filter.toString());
		        }
				
		
				if(result!=null && result.size()>0) {
					if(jobFilter.skip>0) {
						if(result.size()>=jobFilter.skip) {
							result.subList(0, jobFilter.skip).clear();
						}else {
							result.clear();
						}
					}
					
					if(result.size()>jobFilter.limit && jobFilter.limit>0) {
						result = result.subList(0, jobFilter.limit);
					}
				}
				
			}
		        
		}catch(Throwable e) {
			throw new RuntimeException(e);
		}
		long overallEnd = System.currentTimeMillis();
		LOG.INFO(this, "[NSE-8117] findJobs overall cost: " + (overallEnd - overallStart) + " ms");
		return result;
	}

	private BaseJobInputDo getInputDoInstance(Class<? extends BaseJobInputDo> jsonInputClaz) {
		BaseJobInputDo jobInputDo = null;

		// expect specific job input data (JSON) to be saved to mongo
		if (jsonInputClaz != null) {

			try {
				jobInputDo = jsonInputClaz.newInstance();
				return jobInputDo;
			} catch (Exception e) {
				StringBuilder sb = new StringBuilder().append("invalid BaseJobInputDo class = ").append(jsonInputClaz)
						.append(", error=").append(e.getMessage());
				throw new RuntimeException(sb.toString(), e);
			}
		}
		return null;
	}
}
