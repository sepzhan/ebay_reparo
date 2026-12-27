package com.ebay.cloud.reparo.db.mongo;

import java.util.*;
import java.util.Map.Entry;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

import org.apache.commons.lang.StringUtils;
import org.mongodb.morphia.Datastore;
import org.mongodb.morphia.query.Criteria;
import org.mongodb.morphia.query.FindOptions;
import org.mongodb.morphia.query.Query;
import org.mongodb.morphia.query.UpdateOperations;
import org.monstor.client.RequestFactory;
import org.monstor.client.operations.common.Document;
import org.monstor.client.operations.common.DocumentFactory;
import org.monstor.client.operations.common.Filter;
import org.monstor.client.operations.common.Filter.Condition;
import org.monstor.client.operations.common.FilterFactory;
import org.monstor.client.operations.common.Key;
import org.monstor.client.operations.common.KeyFactory;
import org.monstor.client.operations.common.KeyWithDocument;
import org.monstor.client.operations.common.MonstorException;
import org.monstor.client.operations.common.Options;
import org.monstor.client.operations.common.ReadConsistency;
import org.monstor.client.operations.get.GetRequest;
import org.monstor.client.operations.mutate.DeleteRequest;
import org.monstor.client.operations.mutate.DeleteResponse;
import org.monstor.client.operations.mutate.InsertRequest;
import org.monstor.client.operations.mutate.InsertResponse;
import org.monstor.client.operations.query.QueryRequest;
import org.monstor.client.operations.query.QueryResponse;
import org.quartz.JobDataMap;
import org.quartz.JobDetail;
import org.quartz.Trigger;
import org.quartz.impl.JobDetailImpl;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.scheduler.JobId;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.JobUtils;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.WorkFlowJob;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.mongodb.AggregationOutput;
import com.mongodb.BasicDBObject;
import com.mongodb.DBCollection;
import com.mongodb.DBObject;
import com.mongodb.WriteResult;

public class MongoReparoJobDAO {
	private Datastore ds;
	private String docName = PaasContext.getProperty("reparo.nudoc.jobs", "Reparojobs");
	private final static Integer MAX_FETCH_LIMIT = 19999;

	private MongoReparoJobDAO() {
		try {
			ds = MongoDaoManager.instance().getDs();
		}catch(Exception ignore) {}
		// ds.ensureIndexes(BaseJobDo.class, true);
	}

	private static class Instance {
		private static final MongoReparoJobDAO INSTANCE = new MongoReparoJobDAO();
	}

	public static MongoReparoJobDAO getInstance() {
		return Instance.INSTANCE;
	}

	// private void update(ReparoJobDo job) {
	// ds.merge(job);
	// }

	/**
	 * Save job detail to mongoDB
	 * 
	 * @param jobId
	 * @param jobDetail
	 */

	public Boolean saveOrUpdate(String jobId, JobDetail jobDetail, Trigger jobTrigger, String clusterName, String host,
			IStoreCallback callback) throws MonstorException{
		if (StringUtils.isBlank(clusterName)) {
			clusterName = MongoDaoManager.instance().getClusterName();
		}
		ReparoJobDo reparoJobDo = new ReparoJobDo();
		reparoJobDo.setJobId(jobId);
		reparoJobDo.setGroup(((JobDetailImpl) jobDetail).getGroup());
		reparoJobDo.setName(((JobDetailImpl) jobDetail).getName());
		reparoJobDo.setJobdata(jobDetail.getJobDataMap());
		reparoJobDo.setLastUpdated(new Date());
		reparoJobDo.setRunsOnHost(host);
		reparoJobDo.setClusterName(clusterName);
		if (jobTrigger != null) {
			reparoJobDo.setJobTriggerGroup(jobTrigger.getKey().getGroup());
			reparoJobDo.setJobTriggerInBytes(SchedulerManager.getTriggerInBytes(jobTrigger));
		}
		
		return saveOrUpdate(reparoJobDo, callback);
	}

	/**
	 * Saves the CacheObject object to DB
	 * 
	 * @param object
	 */
	public Boolean saveOrUpdate(ReparoJobDo job, IStoreCallback callback) throws MonstorException{
		LOG.DEBUG(this, "[saveOrUpdate] job: " + job.getJobId());
		job.setLastUpdated(new Date());
		if (StringUtils.isBlank(job.getClusterName())) {
			job.setClusterName(MongoDaoManager.instance().getClusterName());
		}
		try {
			String jobStatus = job.getJobdata().getString(JobUtils.KEY_JOBSTATUS);
			if (StringUtils.isNotBlank(jobStatus)) {
				job.setJobStatus(jobStatus); // JobStatusEnum.SUBMITTED.toString()
			}
		} catch (Exception e) {
			// Ignore
		}
		// Update runs on host
		if (StringUtils.isNotBlank(job.getRunsOnHost())) {
			job.getJobdata().put(JobUtils.KEY_JOBRUNSONHOST_V2, job.getRunsOnHost());
		}
		
		
		boolean result = false;
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				String strId = job.getJobId();
				Key key = KeyFactory.create(strId);
				RequestFactory fac = RequestFactory.of(docName);
				ObjectMapper mapper = new ObjectMapper();
				JsonNode jobDataOrigin = null;
				ObjectNode jobOrigin = null;
				try {
					GetRequest req = fac.startGet(key);
					Document doc = req.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000)).execute();
					jobDataOrigin = doc.getContent().get("jobdata");
					jobOrigin = doc.getContent();
				}catch(Exception ignore) {}
				Map<String, Object> jdata = new HashMap<String, Object>();
				
				if(jobOrigin!=null) {
					try {
						ReparoJobDo rJob = new ReparoJobDo();
			            rJob.setJobId(jobOrigin.get("_id").asText());
			            try {
			            	rJob.setGroup(jobOrigin.get("group").asText());
			            }catch(Exception ignore) {}
			            try {
			            	rJob.setName(jobOrigin.get("name").asText());
			            }catch(Exception ignore) {}
			            rJob.setJobStatus(jobOrigin.get("jobStatus").asText());
			            JobDataMap map = new JobDataMap();
			            map.putAll(mapper.convertValue(jobOrigin.get("jobdata"), new TypeReference<Map<String, Object>>(){}));
			            rJob.setJobdata(map);
			            try {
			            	rJob.setClusterName(jobOrigin.get("clusterName").asText());
			            }catch(Exception ignore) {}
			            try {
			            	rJob.setRunsOnHost(jobOrigin.get("runsOnHost").asText());
			            }catch(Exception ignore) {}
			            try {
			            	rJob.setJobTriggerGroup(jobOrigin.get("jobTriggerGroup").asText());
			            }catch(Exception ignore) {}
			            try {
			            	rJob.setJobTriggerInBytes(jobOrigin.get("jobTriggerInBytes").binaryValue());
			            }catch(Exception ignore) {}
			            Date lastUpdated = mapper.convertValue(jobOrigin.get("lastUpdated"), Date.class);
			            rJob.setLastUpdated(lastUpdated);
						if (callback != null && !callback.process(rJob)) {
							return false;
						}
					}catch(Exception ignore) {}
				}
				if(jobDataOrigin!=null) {
					jdata = mapper.convertValue(jobDataOrigin, new TypeReference<Map<String, Object>>(){});
				}
				jdata.putAll(job.getJobdata().getWrappedMap());
				
				ObjectNode objParent = mapper.createObjectNode();
				objParent.put("_id", job.getJobId());
				objParent.put("jobId", job.getJobId());
				objParent.put("group", job.getGroup());
				objParent.put("name", job.getName());
				objParent.put("jobStatus", job.getJobStatus());
				objParent.set("jobdata", mapper.valueToTree(jdata));
				objParent.put("clusterName", job.getClusterName());
				objParent.put("runsOnHost", job.getRunsOnHost());
				objParent.put("jobTriggerGroup", job.getJobTriggerGroup());
				objParent.put("jobTriggerInBytes", job.getJobTriggerInBytes());
				objParent.putPOJO("lastUpdated", job.getLastUpdated());
	
				
				
				Document doc = DocumentFactory.createDocument(objParent, new Date(System.currentTimeMillis() + (1000 * 3600 * 24 * 90)));
				result = fac.startInsert().addForUpsert(key, doc).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute().allSuccess();
				if(!result) {
					LOG.INFO(this, "Failed to upsert nudoc for " +job.getJobId());
				}
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to create nudoc for " +job.getJobId()+ ">>>"+e.getMessage());
			//if(!PaasContext.getBooleanProperty("mongo.write.enable", true)) {
				throw e;
			//}
		}

		try {
			if(PaasContext.getBooleanProperty("mongo.write.enable", true)) {
				ReparoJobDo jobInMongo = null;
				try {
					Map<String, String> fieldsMap = new HashMap<String, String>();
					fieldsMap.put("jobId", job.getJobId());
					
					Query<ReparoJobDo> query = ds.find(ReparoJobDo.class).queryPrimaryOnly();
					Iterator<Entry<String, String>> it = fieldsMap.entrySet().iterator();
					while (it.hasNext()) {
						Entry<String, String> entry = it.next();
						if (entry.getValue() != null && entry.getValue().contains(",")) {
							final String[] values = entry.getValue().split(",");
							Iterable<String> valuesIt = new Iterable<String>() {
								@Override
								public Iterator<String> iterator() {
									return Arrays.asList(values).iterator();
								}
							};
							query.field(entry.getKey()).in(valuesIt);
						} else {
							query.field(entry.getKey()).equal(entry.getValue());
						}
					}
					Iterable<ReparoJobDo> iter =  query.fetch();
					
					if (iter.iterator().hasNext()) {
						jobInMongo = iter.iterator().next();
					}
				}catch(Exception ignore) {}
				
				if (jobInMongo == null) {
					ds.save(job);
					//result = true;
				} else {
					if (callback != null && !callback.process(jobInMongo)) {
						return false;
					}
		
					// COMP-4166
					JobDataMap jobDataMapInMongo = jobInMongo.getJobdata();
					JobDataMap jobDataMap = job.getJobdata();
		
					jobDataMapInMongo.putAll(jobDataMap.getWrappedMap());
					job.setJobdata(jobDataMapInMongo);
		
					ds.merge(job);
					//result = true;
				}
			}
		}catch(Exception e) {
			LOG.ERROR(this, "Failed to merge job data: " + job.getJobId() +" >> "+e.getMessage());
			if(!result) {
				//throw e;
			}
		}
		
		return result;
	}

	// private Iterable<ReparoJobDo> findAll() {
	// return ds.find(ReparoJobDo.class).fetch();
	// }

	// public Iterable<ReparoJobDo> findByfieldValues(String fieldName, List<?>
	// values) {
	// if (fieldName == null || fieldName.length() < 1) {
	// return null;
	// }
	//
	// long start = System.currentTimeMillis();
	// Query<ReparoJobDo> query =
	// ds.find(ReparoJobDo.class).field("clusterName")
	// .equal(MongoDaoManager.instance().getClusterName()).field(fieldName).in(values).queryPrimaryOnly();
	//
	// Iterable<ReparoJobDo> result = query.fetch();
	//
	// query.asList();
	//
	// LOG.DEBUG(this, "[findByfieldValues] [ " + (System.currentTimeMillis() -
	// start) + " ms ] mongoDB query: "
	// + query.toString());
	// return result;
	// }

	public List<ReparoJobDo> findByfieldValuesAsList(String fieldName, List<String> values) {
		if (fieldName == null || fieldName.length() < 1) {
			return null;
		}
		List<ReparoJobDo> result = null;
		
		try {
			
			if(PaasContext.getBooleanProperty("mongo.enable", true)) {
				long start = System.currentTimeMillis();
				Query<ReparoJobDo> query = ds.find(ReparoJobDo.class).field(fieldName).in(values).queryPrimaryOnly();
		
				result = query.asList();
		
				LOG.DEBUG(this, "[findByfieldValuesAsList] [ " + (System.currentTimeMillis() - start) + " ms ] mongoDB query: "
						+ query.toString());
				return result;
			}
			
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to findByfieldValuesAsList for " +fieldName+ ">>>"+e.getMessage());
			if(!PaasContext.getBooleanProperty("nudata.enable", false)) {
				throw new RuntimeException(e);
			}
			result = null;
			
		}
		
		try {
		
			if(result==null && PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				result = new ArrayList<ReparoJobDo>();
				Filter filter = null;
				for(String value: values) {
					Filter filter2 = FilterFactory.createFilter(fieldName, Condition.EQUAL, value);
					if(filter==null) {
						filter = filter2;
					}else {
						filter = filter.or(filter2);
					}
				}
				QueryRequest req = null;
				if(filter!=null) {
					req = fac.startQueryOnRoot().setOption(Options.READ_CONSISTENCY, ReadConsistency.STRONG.name()).match(filter).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 30)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 300000));
				}else {
					req = fac.startQueryOnRoot().setOption(Options.READ_CONSISTENCY, ReadConsistency.STRONG.name()).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 30)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 300000));
				}
				QueryResponse response = null; //req.execute();
				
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
				            ReparoJobDo rJob = new ReparoJobDo();
				            rJob.setJobId(job.get("_id").asText());
				            try {
				            	rJob.setGroup(job.get("group").asText());
				            }catch(Exception ignore) {}
				            try {
				            	rJob.setName(job.get("name").asText());
				            }catch(Exception ignore) {}
				            rJob.setJobStatus(job.get("jobStatus").asText());
				            JobDataMap map = new JobDataMap();
				            map.putAll(mapper.convertValue(job.get("jobdata"), new TypeReference<Map<String, Object>>(){}));
				            rJob.setJobdata(map);
				            try {
				            	rJob.setClusterName(job.get("clusterName").asText());
				            }catch(Exception ignore) {}
				            try {
				            	rJob.setRunsOnHost(job.get("runsOnHost").asText());
				            }catch(Exception ignore) {}
				            try {
				            	rJob.setJobTriggerGroup(job.get("jobTriggerGroup").asText());
				            }catch(Exception ignore) {}
				            try {
				            	rJob.setJobTriggerInBytes(job.get("jobTriggerInBytes").binaryValue());
				            }catch(Exception ignore) {}
				            Date lastUpdated = mapper.convertValue(job.get("lastUpdated"), Date.class);
				            rJob.setLastUpdated(lastUpdated);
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
				
		        
				
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to findByfieldValuesAsList for " +fieldName+ ">>>"+e.getMessage());
			throw new RuntimeException(e);
		}
		return result;
	}

	

	// number of scheduled jobs
	public long countScheduledJobs(){
		long result = -1;
		try {
			if(PaasContext.getBooleanProperty("mongo.enable", true)) {
				Query<ReparoJobDo> query = ds.find(ReparoJobDo.class).field("jobStatus").equal(JobStatusEnum.SUBMITTED.name());
				result = query.count();
				return result;
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to countScheduledJobs >>>"+e.getMessage());
			if(!PaasContext.getBooleanProperty("nudata.enable", false)) {
				throw new RuntimeException(e);
			}
		}
		
		
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				Filter filter = FilterFactory.createFilter("jobStatus", Condition.EQUAL, JobStatusEnum.SUBMITTED.name());
				QueryRequest req = fac.startQueryOnRoot().includeFields("COUNT(*)").match(filter).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 100)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
				QueryResponse response = req.execute();
				List<ObjectNode> results = response.getAggregationResults();
				result = results.get(0).get("COUNT(*)").asInt();
				
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to countScheduledJobs >>>"+e.getMessage());
			throw new RuntimeException(e);
		}
		
		return result;
	}

	// number of scheduled jobs of host
	public long countScheduledJobsByHost(String host) {
		long result = -1;
		
		try {
			if(PaasContext.getBooleanProperty("mongo.enable", true)) {
				Query<ReparoJobDo> query = ds.find(ReparoJobDo.class).field("runsOnHost").equal(host).field("jobStatus")
						.equal(JobStatusEnum.SUBMITTED.name());
				result = query.count();
				return result;
			}
			
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to countScheduledJobsByHost for " +host+ ">>>"+e.getMessage());
			if(!PaasContext.getBooleanProperty("nudata.enable", false)) {
				throw new RuntimeException(e);
			}
		}
		
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				Filter filter = FilterFactory.createFilter("runsOnHost", Condition.EQUAL, host);
				Filter filter2 = FilterFactory.createFilter("jobStatus", Condition.EQUAL, JobStatusEnum.SUBMITTED.name());
				filter = filter.and(filter2);
				QueryRequest req = fac.startQueryOnRoot().includeFields("COUNT(*)").match(filter).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 100)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
				QueryResponse response = req.execute();
				List<ObjectNode> results = response.getAggregationResults();
				result = results.get(0).get("COUNT(*)").asInt();
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to countScheduledJobsByHost for " +host+ ">>>"+e.getMessage());
			throw new RuntimeException(e);
		}
		return result;
	}

	// number of running jobs
	public long countRunningJobs() {
		long result = -1;
		try {
			if(PaasContext.getBooleanProperty("mongo.enable", true)) {
				Query<ReparoJobDo> query = ds.find(ReparoJobDo.class).field("jobStatus").equal(JobStatusEnum.EXECUTING.name());
				result = query.count();
				return result;
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to countRunningJobs >>>"+e.getMessage());
			if(!PaasContext.getBooleanProperty("nudata.enable", false)) {
				throw new RuntimeException(e);
			}
		}
		
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				Filter filter = FilterFactory.createFilter("jobStatus", Condition.EQUAL, JobStatusEnum.EXECUTING.name());
				QueryRequest req = fac.startQueryOnRoot().includeFields("COUNT(*)").match(filter).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 100)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
				QueryResponse response = req.execute();
				List<ObjectNode> results = response.getAggregationResults();
				result = results.get(0).get("COUNT(*)").asInt();
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to countRunningJobs >>>"+e.getMessage());
			throw new RuntimeException(e);
		}
		
		
		return result;
	}

	// number of running jobs of host
	public long countRunningJobsByHost(String host) {
		long result = -1;
		
		try {
			if(PaasContext.getBooleanProperty("mongo.enable", true)) {
				Query<ReparoJobDo> query = ds.find(ReparoJobDo.class).field("runsOnHost").equal(host).field("jobStatus")
						.equal(JobStatusEnum.EXECUTING.name());
				result = query.count();
				return result;
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to countRunningJobsByHost for " +host+ ">>>"+e.getMessage());
			if(!PaasContext.getBooleanProperty("nudata.enable", false)) {
				throw new RuntimeException(e);
			}
		}
		
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				Filter filter = FilterFactory.createFilter("runsOnHost", Condition.EQUAL, host);
				Filter filter2 = FilterFactory.createFilter("jobStatus", Condition.EQUAL, JobStatusEnum.EXECUTING.name());
				filter = filter.and(filter2);
				QueryRequest req = fac.startQueryOnRoot().includeFields("COUNT(*)").match(filter).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 100)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
				QueryResponse response = req.execute();
				List<ObjectNode> results = response.getAggregationResults();
				result = results.get(0).get("COUNT(*)").asInt();
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to countRunningJobsByHost for " +host+ ">>>"+e.getMessage());
			throw new RuntimeException(e);
		}
		return result;
	}

	// number of paused jobs
	public long countPausedJobs() {
		long result = -1;
		
		try {
			if(PaasContext.getBooleanProperty("mongo.enable", true)) {
				Query<ReparoJobDo> query = ds.find(ReparoJobDo.class).field("jobStatus").equal(JobStatusEnum.PAUSED.name());
				result = query.count();
				return result;
			}
			
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to countPausedJobs >>>"+e.getMessage());
			if(!PaasContext.getBooleanProperty("nudata.enable", false)) {
				throw new RuntimeException(e);
			}
		}
		
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				Filter filter = FilterFactory.createFilter("jobStatus", Condition.EQUAL, JobStatusEnum.PAUSED.name());
				QueryRequest req = fac.startQueryOnRoot().includeFields("COUNT(*)").match(filter).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 100)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
				QueryResponse response = req.execute();
				List<ObjectNode> results = response.getAggregationResults();
				result = results.get(0).get("COUNT(*)").asInt();
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to countPausedJobs >>>"+e.getMessage());
			throw new RuntimeException(e);
		}
		return result;
	}

	// number of paused jobs of host
	public long countPausedJobsByHost(String host) {
		long result = -1;
		
		try {
			if(PaasContext.getBooleanProperty("mongo.enable", true)) {
				Query<ReparoJobDo> query = ds.find(ReparoJobDo.class).field("runsOnHost").equal(host).field("jobStatus")
						.equal(JobStatusEnum.PAUSED.name());
				result = query.count();
				return result;
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to countPausedJobsByHost for " +host+ ">>>"+e.getMessage());
			if(!PaasContext.getBooleanProperty("nudata.enable", false)) {
				throw new RuntimeException(e);
			}
		}
		
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				Filter filter = FilterFactory.createFilter("runsOnHost", Condition.EQUAL, host);
				Filter filter2 = FilterFactory.createFilter("jobStatus", Condition.EQUAL, JobStatusEnum.PAUSED.name());
				filter = filter.and(filter2);
				QueryRequest req = fac.startQueryOnRoot().includeFields("COUNT(*)").match(filter).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 100)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
				QueryResponse response = req.execute();
				List<ObjectNode> results = response.getAggregationResults();
				result = results.get(0).get("COUNT(*)").asInt();
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to countPausedJobsByHost for " +host+ ">>>"+e.getMessage());
			throw new RuntimeException(e);
		}
		return result;
	}

	/**
	 * find job detail from mongoDB
	 * 
	 * @param fieldsMap
	 * @return
	 */
	public Iterable<ReparoJobDo> findByFields(Map<String, String> fieldsMap) {
		if (fieldsMap == null || fieldsMap.size() <= 0) {
			return null;
		}
		Iterable<ReparoJobDo> result = null;
		try {
			
			if(PaasContext.getBooleanProperty("mongo.enable", true)) {
				Query<ReparoJobDo> query = ds.find(ReparoJobDo.class).queryPrimaryOnly();
				Iterator<Entry<String, String>> it = fieldsMap.entrySet().iterator();
				while (it.hasNext()) {
					Entry<String, String> entry = it.next();
					if (entry.getValue() != null && entry.getValue().contains(",")) {
						final String[] values = entry.getValue().split(",");
						Iterable<String> valuesIt = new Iterable<String>() {
							@Override
							public Iterator<String> iterator() {
								return Arrays.asList(values).iterator();
							}
						};
						query.field(entry.getKey()).in(valuesIt);
					} else {
						query.field(entry.getKey()).equal(entry.getValue());
					}
				}
				LOG.DEBUG(this, "[findByFields] mongoDB query: " + query.toString());
				result =  query.fetch();
				return result;
			}
		}catch(Throwable e) {
			if(!PaasContext.getBooleanProperty("nudata.enable", false)) {
				throw new RuntimeException(e);
			}
			result = null;
		}
		Filter filter = null;
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				LOG.INFO(this, ">>> Start job recover task for host " + MongoDaoManager.instance().getHostName()+" start nudoc query.");
				RequestFactory fac = RequestFactory.of(docName);
				ArrayList<ReparoJobDo> resultList = new ArrayList<ReparoJobDo>();
				
				Iterator<Entry<String, String>> it = fieldsMap.entrySet().iterator();
				while (it.hasNext()) {
					Entry<String, String> entry = it.next();
					if (entry.getValue() != null && entry.getValue().contains(",")) {
						final String[] values = entry.getValue().split(",");
						Filter filter1 = null;
						for(String value: values) {
							Filter filter2 = FilterFactory.createFilter(entry.getKey(), Condition.EQUAL, value);
							if(filter1==null) {
								filter1 = filter2;
							}else {
								filter1 = filter1.or(filter2);
							}
						}
						if(filter==null){
							filter = filter1;
						}else {
							filter = filter.and(filter1);
						}
					} else if(entry.getValue()==null){
						Filter filter1 = FilterFactory.equalsNullFilter(entry.getKey());
						if(filter==null){
							filter = filter1;
						}else {
							filter = filter.and(filter1);
						}
					} else {
						Filter filter1 = FilterFactory.createFilter(entry.getKey(), Condition.EQUAL, entry.getValue());
						if(filter==null){
							filter = filter1;
						}else {
							filter = filter.and(filter1);
						}
					}
				}
				QueryRequest req = null;
				if(filter!=null) {
					if(fieldsMap.containsKey("runsOnHost") && fieldsMap.containsKey("jobStatus")) {
						req = fac.startQueryOnRoot().setOption(Options.READ_CONSISTENCY, ReadConsistency.STRONG.name()).setOption(Options.INDEX_HINT, "hostJobStatus").match(filter).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 30)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
					}else {
						req = fac.startQueryOnRoot().setOption(Options.READ_CONSISTENCY, ReadConsistency.STRONG.name()).match(filter).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 30)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
					}
				}else {
					if(fieldsMap.containsKey("runsOnHost") && fieldsMap.containsKey("jobStatus")) {
						req = fac.startQueryOnRoot().setOption(Options.READ_CONSISTENCY, ReadConsistency.STRONG.name()).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 30)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
					}else {
						req = fac.startQueryOnRoot().setOption(Options.READ_CONSISTENCY, ReadConsistency.STRONG.name()).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 30)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
					}
				}
				LOG.INFO(this, ">>> Start job recover task for host " + MongoDaoManager.instance().getHostName()+" start query execution" +" with filter>>"+(filter!=null?(filter.toString()):""));
				QueryResponse response = null; //req.execute();
				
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
				if(response!=null && response.getDocuments()!=null && response.getDocuments().size()>0){
					LOG.INFO(this, "findByFields for nudoc get result size>>>"+response.getDocuments().size()+" with filter>>"+(filter!=null?(filter.toString()):""));
				}else {
					LOG.INFO(this, ">>> Start job recover task for host " + MongoDaoManager.instance().getHostName()+" nudoc response is null");
				}
				while(true) {
			        for (KeyWithDocument kwd: response.getDocuments()) {
			        	try {
				            ObjectNode job = kwd.getDocument().getContent();
				            ReparoJobDo rJob = new ReparoJobDo();
				            rJob.setJobId(job.get("_id").asText());
				            try {
				            	rJob.setGroup(job.get("group").asText());
				            }catch(Exception ignore) {}
				            try {
				            	rJob.setClusterName(job.get("clusterName").asText());
				            }catch(Exception ignore) {}
				            try {
				            	rJob.setRunsOnHost(job.get("runsOnHost").asText());
				            }catch(Exception ignore) {}
				            try {
				            	rJob.setJobTriggerGroup(job.get("jobTriggerGroup").asText());
				            }catch(Exception ignore) {}
				            try {
				            	rJob.setJobTriggerInBytes(job.get("jobTriggerInBytes").binaryValue());
				            }catch(Exception ignore) {}
				            
				            rJob.setName(job.get("name").asText());
				            rJob.setJobStatus(job.get("jobStatus").asText());
				            JobDataMap map = new JobDataMap();
				            map.putAll(mapper.convertValue(job.get("jobdata"), new TypeReference<Map<String, Object>>(){}));
				            rJob.setJobdata(map);
				            
				            Date lastUpdated = mapper.convertValue(job.get("lastUpdated"), Date.class);
				            rJob.setLastUpdated(lastUpdated);
				            resultList.add(rJob);
				            //result = resultList;
			        	}catch(Exception e) {
			    			LOG.ERROR(this, "Failed to findByFields for add job nudoc>>>"+e.getMessage()+(filter!=null?(">>>"+filter.toString()):""));
			        	}
			        }
			        if(response.hasMore()) {
			        	LOG.INFO(this, ">>> hasmore for host " + MongoDaoManager.instance().getHostName()+" with filter>>"+(filter!=null?(filter.toString()):""));
			        	
			        	try {
				        	final QueryResponse response2 = response;
				        	executor = Executors.newCachedThreadPool();
				        	task = new Callable<QueryResponse>() {
				        	   public QueryResponse call() throws Exception{
				        	      return response2.execute();
				        	   }
				        	};
				        	future = executor.submit(task);
				        	response = future.get(60, TimeUnit.SECONDS); 
			        	}catch(Exception e) {
			    			LOG.ERROR(this, "Failed to fetch query result nudoc>>>"+e.getMessage()+(filter!=null?(">>>"+filter.toString()):""));
			    			break;
			        	}
			        	
			        	//response = response.execute();
			        	if(response!=null && response.getDocuments()!=null && response.getDocuments().size()>0){
							LOG.INFO(this, "findByFields for nudoc get result size>>>"+response.getDocuments().size()+" with filter>>"+(filter!=null?(filter.toString()):""));
						}else {
							LOG.INFO(this, ">>> Start job recover task for host " + MongoDaoManager.instance().getHostName()+" nudoc response is null");
						}
			        }else {
			        	LOG.INFO(this, "findByFields for nudoc get result finish with filter>>"+(filter!=null?(filter.toString()):""));
			        	break;
			        }
				}
				result = resultList;
			}
			
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to findByFields nudoc>>>"+e.getMessage()+(filter!=null?(">>>"+filter.toString()):""));
			throw new RuntimeException(e);
		}
		
		return result;
	}

	/**
	 * find job detail from mongoDB
	 * 
	 * @param fieldsMap
	 * @return
	 */
	public Iterable<ReparoJobDo> findByFilters(Map<String, Object> filterMap) {
		if (filterMap == null || filterMap.size() <= 0) {
			return null;
		}
		Iterable<ReparoJobDo> result = null;
		try {
			if(PaasContext.getBooleanProperty("mongo.enable", true)) {
				Query<ReparoJobDo> query = ds.find(ReparoJobDo.class).queryPrimaryOnly();
				Iterator<Entry<String, Object>> it = filterMap.entrySet().iterator();
				while (it.hasNext()) {
					Entry<String, Object> entry = it.next();
					query.filter(entry.getKey(), entry.getValue());
				}
				LOG.DEBUG(this, "[findByFilters] mongoDB query: " + query.toString());
				result = query.fetch();
				return result;
			}
		}catch(Throwable e) {
			if(!PaasContext.getBooleanProperty("nudata.enable", false)) {
				throw new RuntimeException(e);
			}
			result = null;
		}
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				ArrayList<ReparoJobDo> resultList = new ArrayList<ReparoJobDo>();
				Filter filter = null;
				Iterator<Entry<String, Object>> it = filterMap.entrySet().iterator();
				while (it.hasNext()) {
					Entry<String, Object> entry = it.next();
					if (entry.getValue() != null){
						Filter filter1 = FilterFactory.createFilter(entry.getKey(), Condition.EQUAL, entry.getValue().toString());
						if(filter==null){
							filter = filter1;
						}else {
							filter = filter.and(filter1);
						}
					}
				}
				
				QueryRequest req = null;
				if(filter==null) {
					req = fac.startQueryOnRoot().setOption(Options.READ_CONSISTENCY, ReadConsistency.STRONG.name()).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 30)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 300000));
				}else {
					req = fac.startQueryOnRoot().setOption(Options.READ_CONSISTENCY, ReadConsistency.STRONG.name()).match(filter).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 30)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 300000));
				}
				
				QueryResponse response = null; //req.execute();
				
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
				            ReparoJobDo rJob = new ReparoJobDo();
				            rJob.setJobId(job.get("_id").asText());
				            try {
				            	rJob.setGroup(job.get("group").asText());
				            }catch(Exception ignore) {}
				            try {
				            	rJob.setName(job.get("name").asText());
				            }catch(Exception ignore) {}
				            rJob.setJobStatus(job.get("jobStatus").asText());
				            JobDataMap map = new JobDataMap();
				            map.putAll(mapper.convertValue(job.get("jobdata"), new TypeReference<Map<String, Object>>(){}));
				            rJob.setJobdata(map);
				            try {
				            	rJob.setClusterName(job.get("clusterName").asText());
				            }catch(Exception ignore) {}
				            try {
				            	rJob.setRunsOnHost(job.get("runsOnHost").asText());
				            }catch(Exception ignore) {}
				            try {
				            	rJob.setJobTriggerGroup(job.get("jobTriggerGroup").asText());
				            }catch(Exception ignore) {}
				            try {
				            	rJob.setJobTriggerInBytes(job.get("jobTriggerInBytes").binaryValue());
				            }catch(Exception ignore) {}
				            Date lastUpdated = mapper.convertValue(job.get("lastUpdated"), Date.class);
				            rJob.setLastUpdated(lastUpdated);
				            resultList.add(rJob);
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
				result = resultList;
			}
			
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to findByFilters for nudoc>>>"+e.getMessage());
			throw new RuntimeException(e);
		}
		
		return result;
	}

	/**
	 * find job detail from mongoDB
	 * 
	 * @param fieldsMap
	 * @return
	 */
	public List<ReparoJobDo> findByFiltersAsList(Map<String, Object> filterMap) {
		if (filterMap == null || filterMap.size() <= 0) {
			return null;
		}
		Iterable<ReparoJobDo> re = findByFilters(filterMap);
		if(re==null) {
			return null;
		}
		Iterator<ReparoJobDo> it = re.iterator();
		List<ReparoJobDo> result = new ArrayList<ReparoJobDo>();
		while (it.hasNext()) {
			ReparoJobDo job = it.next();
			result.add(job);
		}
		LOG.DEBUG(this, "[findByFiltersAsList] mongoDB query: " + filterMap.toString());
		return result;
	}

	

	public Iterable<ReparoJobDo> fetchRunningJobsByHost(final String clusterName, final String hostname) {
		try {
			Map<String, String> fieldsMap = new HashMap<String, String>();
			fieldsMap.put("clusterName", clusterName);
			fieldsMap.put("runsOnHost", hostname);
			fieldsMap.put("jobStatus", JobStatusEnum.SUBMITTED.name() + "," + JobStatusEnum.EXECUTING.name() + ","
					+ JobStatusEnum.PAUSED.name() + "," + JobStatusEnum.CANCEL_IN_PROGRESS.name());
			return findByFields(fieldsMap);
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
	}
	
	
	public Iterable<ReparoJobDo> fetchCancelledJobs() {
		try {
			Map<String, String> fieldsMap = new HashMap<String, String>();
			fieldsMap.put("jobStatus", JobStatusEnum.CANCELLED.name());
			return findByFields(fieldsMap);
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
	}

	public Iterable<ReparoJobDo> fetchRunningJobsByHostAndNotInCluster(final String clusterName,
			final String hostname) {
		try {
			Map<String, Object> filtersMap = new HashMap<>();
			filtersMap.put("clusterName != ", clusterName);
			filtersMap.put("runsOnHost", hostname);
			filtersMap.put("jobStatus in",
					new String[] { JobStatusEnum.SUBMITTED.name(), JobStatusEnum.EXECUTING.name(),
							JobStatusEnum.PAUSED.name(), JobStatusEnum.CANCEL_IN_PROGRESS.name() });
			return findByFilters(filtersMap);
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
	}

	public List<ReparoJobDo> fetchRunningCronJobs() {
		try {
			Map<String, Object> filtersMap = new HashMap<>();
			filtersMap.put("jobTriggerGroup", JobUtils.TRIGGER_GROUP_CRON);
			return findByFiltersAsList(filtersMap);
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
	}

	public ReparoJobDo findAndModifyTargetHost(ReparoJobDo job, String targetHost, String clusterName) {
		return findAndModifyTargetHost(job, targetHost, clusterName, new Date());
	}

	// should only be used by unit test
	private ReparoJobDo findAndModifyTargetHost(ReparoJobDo job, String targetHost, String clusterName,
			Date lastUpdate) {
		ReparoJobDo udpatedJob = null;
		Filter filter = null;
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				String strId = job.getJobId();
				Key key = KeyFactory.create(strId);
				
				if(StringUtils.isBlank(job.getRunsOnHost()) || StringUtils.equalsIgnoreCase(job.getRunsOnHost(), "null")) {
					filter = FilterFactory.equalsNullFilter("runsOnHost").and(FilterFactory.createFilter("clusterName", Condition.EQUAL, clusterName));
				}else {
					filter = FilterFactory.createFilter("runsOnHost", Condition.EQUAL, job.getRunsOnHost()).and(FilterFactory.createFilter("clusterName", Condition.EQUAL, clusterName));
				}
				
				GetRequest req = fac.startGet(key).setOption(Options.READ_CONSISTENCY, ReadConsistency.STRONG.name()).match(filter);
				Document doc = req.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute();

				doc.getContent().putPOJO("lastUpdated", lastUpdate);
				if (StringUtils.isNotBlank(targetHost)) {
					doc.getContent().put("runsOnHost", targetHost);
					ObjectMapper mapper = new ObjectMapper();
					try {
						JobDataMap map0 = new JobDataMap();
			            map0.putAll(mapper.convertValue(doc.getContent().get("jobdata"), new TypeReference<Map<String, Object>>(){}));
			            map0.put(JobUtils.KEY_JOBRUNSONHOST_V2, targetHost);
			            doc.getContent().set("jobdata", mapper.valueToTree(map0));
					}catch(Exception e) {
						LOG.ERROR(this, "Nudoc failed to set inner JobStatus for " +strId+ ">>>"+e.getMessage());
					}
				} else {
					doc.getContent().remove("runsOnHost");
					ObjectMapper mapper = new ObjectMapper();
					try {
						JobDataMap map0 = new JobDataMap();
			            map0.putAll(mapper.convertValue(doc.getContent().get("jobdata"), new TypeReference<Map<String, Object>>(){}));
			            map0.remove(JobUtils.KEY_JOBRUNSONHOST_V2);
			            doc.getContent().set("jobdata", mapper.valueToTree(map0));
					}catch(Exception e) {
						LOG.ERROR(this, "Nudoc failed to set inner JobStatus for " +strId+ ">>>"+e.getMessage());
					}
				}
				InsertRequest request = fac.startInsert().addForUpsert(key, doc);
				InsertResponse response = request.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute();
				boolean bAllSuccess = response.allSuccess();
				if(bAllSuccess) {
					ObjectMapper mapper = new ObjectMapper();
		            ObjectNode job2 = doc.getContent();
		            ReparoJobDo rJob = new ReparoJobDo();
		            rJob.setJobId(job2.get("_id").asText());
		            try {
		            	rJob.setGroup(job2.get("group").asText());
		            }catch(Exception ignore) {}
		            try {
		            	rJob.setName(job2.get("name").asText());
		            }catch(Exception ignore) {}
		            rJob.setJobStatus(job2.get("jobStatus").asText());
		            JobDataMap map = new JobDataMap();
		            map.putAll(mapper.convertValue(job2.get("jobdata"), new TypeReference<Map<String, Object>>(){}));
		            rJob.setJobdata(map);
		            try {
		            	rJob.setClusterName(job2.get("clusterName").asText());
		            }catch(Exception ignore) {}
		            try {
		            	rJob.setRunsOnHost(job2.get("runsOnHost").asText());
		            }catch(Exception ignore) {}
		            try {
		            	rJob.setJobTriggerGroup(job2.get("jobTriggerGroup").asText());
		            }catch(Exception ignore) {}
		            try {
		            	rJob.setJobTriggerInBytes(job2.get("jobTriggerInBytes").binaryValue());
		            }catch(Exception ignore) {}
		            Date lastUpdated = mapper.convertValue(job2.get("lastUpdated"), Date.class);
		            rJob.setLastUpdated(lastUpdated);
		            udpatedJob = rJob;
					LOG.INFO(this, "findAndModifyTargetHost succeed, for host "+udpatedJob.getRunsOnHost()+", jobid>>"+udpatedJob.getJobId()+" with filter"+filter.toString());
				}
			}
			
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed in findAndModifyTargetHost for " +job.getJobId()+ ">>>"+(job.getRunsOnHost()==null?"isNULL":job.getRunsOnHost())+">>>"+e.getMessage()+" >>>with filter>>>"+filter.toString());
		}
		
		if(PaasContext.getBooleanProperty("mongo.write.enable", true)) {
			try {
				Query<ReparoJobDo> query = ds.find(ReparoJobDo.class).field("jobId").equal(job.getJobId()).field("runsOnHost")
						.equal(job.getRunsOnHost()).field("clusterName").equal(clusterName).queryPrimaryOnly();
		
				// MapperOptions mapperOptions = new MapperOptions();
				// mapperOptions.setStoreNulls(true);
		
				UpdateOperations<ReparoJobDo> ops = null;
				if (StringUtils.isNotBlank(targetHost)) {
					ops = ds.createUpdateOperations(ReparoJobDo.class).set("runsOnHost", targetHost).set("lastUpdated",
							lastUpdate);
				} else {
					ops = ds.createUpdateOperations(ReparoJobDo.class).unset("runsOnHost").set("lastUpdated", lastUpdate);
				}
				ReparoJobDo udpatedJob2 = null;
				udpatedJob2 = ds.findAndModify(query, ops);
				if(udpatedJob==null) {
					//udpatedJob = udpatedJob2;
				}
			}catch(Exception ignore) {}
		}
		return udpatedJob;
	}

	public ReparoJobDo findAndModifyJobStatus(JobId jobId, JobStatusEnum jobStatus) {
		ReparoJobDo job = null;
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				String strId = jobId.toString();
				Key key = KeyFactory.create(strId);
				GetRequest req = fac.startGet(key).setOption(Options.READ_CONSISTENCY, ReadConsistency.STRONG.name());
				Document doc = req.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute();
				doc.getContent().putPOJO("lastUpdated", new Date());
				doc.getContent().put("jobStatus", jobStatus.name());
				
				ObjectMapper mapper = new ObjectMapper();
				try {
					JobDataMap map0 = new JobDataMap();
		            map0.putAll(mapper.convertValue(doc.getContent().get("jobdata"), new TypeReference<Map<String, Object>>(){}));
		            map0.put(JobUtils.KEY_JOBSTATUS, jobStatus.name());
		            String endDateStr = JobUtils.dateAsString(new Date());
					map0.put(JobUtils.KEY_JOBENDDATE, endDateStr);
		            doc.getContent().set("jobdata", mapper.valueToTree(map0));
				}catch(Exception e) {
					LOG.ERROR(this, "Nudoc failed to set inner JobStatus for " +jobId+ ">>>"+e.getMessage());
				}
				
				InsertRequest request = fac.startInsert().addForUpsert(key, doc);
				InsertResponse response = request.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute();
				boolean bAllSuccess = response.allSuccess();
				if(bAllSuccess) {
					//ObjectMapper mapper = new ObjectMapper();
		            ObjectNode job2 = doc.getContent();
		            ReparoJobDo rJob = new ReparoJobDo();
		            rJob.setJobId(job2.get("_id").asText());
		            try {
		            	rJob.setGroup(job2.get("group").asText());
		            }catch(Exception ignore) {}
		            try {
		            	rJob.setName(job2.get("name").asText());
		            }catch(Exception ignore) {}
		            rJob.setJobStatus(job2.get("jobStatus").asText());
		            JobDataMap map = new JobDataMap();
		            map.putAll(mapper.convertValue(job2.get("jobdata"), new TypeReference<Map<String, Object>>(){}));
		            rJob.setJobdata(map);
		            try {
		            	rJob.setClusterName(job2.get("clusterName").asText());
		            }catch(Exception ignore) {}
		            try {
		            	rJob.setRunsOnHost(job2.get("runsOnHost").asText());
		            }catch(Exception ignore) {}
		            try {
		            	rJob.setJobTriggerGroup(job2.get("jobTriggerGroup").asText());
		            }catch(Exception ignore) {}
		            try {
		            	rJob.setJobTriggerInBytes(job2.get("jobTriggerInBytes").binaryValue());
		            }catch(Exception ignore) {}
		            Date lastUpdated = mapper.convertValue(job2.get("lastUpdated"), Date.class);
		            rJob.setLastUpdated(lastUpdated);
		            job = rJob;
				}
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to findAndModifyJobStatus for " +jobId+ ">>>"+e.getMessage());
		}
		if(PaasContext.getBooleanProperty("mongo.write.enable", true)) {
			try {
				//job = findByJobId(jobId.toString());
				ReparoJobDo job2 = null;
				try {
					Map<String, String> fieldsMap = new HashMap<String, String>();
					fieldsMap.put("jobId", jobId.toString());
					
					Query<ReparoJobDo> query = ds.find(ReparoJobDo.class).queryPrimaryOnly();
					Iterator<Entry<String, String>> it = fieldsMap.entrySet().iterator();
					while (it.hasNext()) {
						Entry<String, String> entry = it.next();
						if (entry.getValue() != null && entry.getValue().contains(",")) {
							final String[] values = entry.getValue().split(",");
							Iterable<String> valuesIt = new Iterable<String>() {
								@Override
								public Iterator<String> iterator() {
									return Arrays.asList(values).iterator();
								}
							};
							query.field(entry.getKey()).in(valuesIt);
						} else {
							query.field(entry.getKey()).equal(entry.getValue());
						}
					}
					Iterable<ReparoJobDo> iter =  query.fetch();
					
					if (iter.iterator().hasNext()) {
						job2 = iter.iterator().next();
					}
				}catch(Exception ignore) {}
				
				if (job2 != null) {
					job2.setJobStatus(jobStatus.name());
					job2.getJobdata().put(JobUtils.KEY_JOBSTATUS, jobStatus.name());
					
					try {
						if(PaasContext.getBooleanProperty("mongo.write.enable", true)) {
							ds.merge(job2);
						}
					}catch(Exception e) {
						LOG.ERROR(this, "Failed to merge job data: " + job2.getJobId()+">>>"+e.getMessage());
						throw e;
					}
					if(job==null) {
						//job = job2;
					}
				}
			}catch(Exception ignore) {}
			
		}
		return job;
	}

	public List<LostedServer> findHostsHaveRunningJobPending(Date deadline) {
		List<LostedServer> result = new ArrayList<MongoReparoJobDAO.LostedServer>();
		try {
			if(PaasContext.getBooleanProperty("mongo.enable", true)) {
				DBCollection dbCollection = ds.getCollection(ReparoJobDo.class);
		
				BasicDBObject filterDBObject = new BasicDBObject();
				BasicDBObject status = new BasicDBObject();
				status.put("$in", Arrays.asList(new String[] { JobStatusEnum.SUBMITTED.name(), JobStatusEnum.EXECUTING.name(),
						JobStatusEnum.CANCEL_IN_PROGRESS.name() }));
				BasicDBObject statusAndClusterFilterMap = new BasicDBObject();
				statusAndClusterFilterMap.put("jobStatus", status);
				statusAndClusterFilterMap.put("clusterName", MongoDaoManager.instance().getClusterName());
				filterDBObject.put("$match", statusAndClusterFilterMap);
		
				BasicDBObject groupDBObject = new BasicDBObject();
				BasicDBObject hostMap = new BasicDBObject();
				hostMap.put("runsOnHost", "$runsOnHost");
				BasicDBObject lastupdateMap = new BasicDBObject();
				lastupdateMap.put("$max", "$lastUpdated");
				BasicDBObject groupCriteria = new BasicDBObject();
				groupCriteria.put("_id", hostMap);
				groupCriteria.put("_max_updated", lastupdateMap);
				groupDBObject.put("$group", groupCriteria);
		
				BasicDBObject matchDBObject = new BasicDBObject();
				BasicDBObject ltDBObject = new BasicDBObject();
				ltDBObject.put("$lt", deadline);
				BasicDBObject maxupdate = new BasicDBObject();
				maxupdate.put("_max_updated", ltDBObject);
				matchDBObject.put("$match", maxupdate);
		
				
				AggregationOutput groupResult = dbCollection.aggregate(filterDBObject, groupDBObject, matchDBObject);
				if (groupResult != null && groupResult.results() != null && groupResult.results().iterator() != null) {
					Iterator<DBObject> it = groupResult.results().iterator();
					while (it.hasNext()) {
						DBObject dbObject = it.next();
						DBObject runsOnHost = (DBObject) dbObject.get("_id");
						if (runsOnHost != null) {
							String hostname = (String) runsOnHost.get("runsOnHost");
							Date lastUpdated = null;
							try {
								lastUpdated = (Date) dbObject.get("_max_updated");
							} catch (Exception e) {
								// Ignore
							}
							LostedServer server = new LostedServer(hostname, lastUpdated);
							result.add(server);
						}
					}
				}
				return result;
			}
		}catch(Throwable e) {
			if(!PaasContext.getBooleanProperty("nudata.enable", false)) {
				throw new RuntimeException(e);
			}
			result = new ArrayList<MongoReparoJobDAO.LostedServer>();
		}
		if(PaasContext.getBooleanProperty("nudata.enable", false)) {
			try {
				RequestFactory fac = RequestFactory.of(docName);
				Filter filter1 = FilterFactory.createFilter("jobStatus", Condition.EQUAL, JobStatusEnum.SUBMITTED.name());
				Filter filter2 = FilterFactory.createFilter("clusterName", Condition.EQUAL, MongoDaoManager.instance().getClusterName());
				
				Filter filter = filter1.and(filter2);
				QueryRequest req = fac.startQueryOnRoot().includeFields("runsOnHost", "MAX(lastUpdated) as lastUpdated").setOption(Options.INDEX_HINT, "hostJobStatus").match(filter).groupBy("runsOnHost").batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 100)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
				QueryResponse response = req.execute();
				List<ObjectNode> results1 = response.getAggregationResults();
				
				
				filter1 = FilterFactory.createFilter("jobStatus", Condition.EQUAL, JobStatusEnum.EXECUTING.name());
				filter = filter1.and(filter2);
				req = fac.startQueryOnRoot().includeFields("runsOnHost", "MAX(lastUpdated) as lastUpdated").setOption(Options.INDEX_HINT, "hostJobStatus").match(filter).groupBy("runsOnHost").batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 100)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
				response = req.execute();
				List<ObjectNode> results2 = response.getAggregationResults();
				
				
				filter1 = FilterFactory.createFilter("jobStatus", Condition.EQUAL, JobStatusEnum.CANCEL_IN_PROGRESS.name());
				filter = filter1.and(filter2);
				req = fac.startQueryOnRoot().includeFields("runsOnHost", "MAX(lastUpdated) as lastUpdated").setOption(Options.INDEX_HINT, "hostJobStatus").match(filter).groupBy("runsOnHost").batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 100)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
				response = null; //req.execute();
				
				final QueryRequest req2 = req;
	        	ExecutorService executor = Executors.newCachedThreadPool();
	        	Callable<QueryResponse> task = new Callable<QueryResponse>() {
	        	   public QueryResponse call() throws Exception{
	        	      return req2.execute();
	        	   }
	        	};
	        	Future<QueryResponse> future = executor.submit(task);
	        	response = future.get(60, TimeUnit.SECONDS); 
	        	
				List<ObjectNode> results3 = response.getAggregationResults();
				
				ObjectMapper mapper = new ObjectMapper();
				Map<String, ObjectNode> consolidateMap = new HashMap<String, ObjectNode>();
				for (ObjectNode node : results1) {
					try {
						String hostname = node.get("runsOnHost").asText();
						Date newUpdated = mapper.convertValue(node.get("lastUpdated"), Date.class);
						LOG.INFO(this, "[SUBMITTED latest] host: " + hostname + "[" + newUpdated + "]" );
						ObjectNode last = consolidateMap.get(hostname);
						if(last!=null) {
							Date lastUpdated = mapper.convertValue(last.get("lastUpdated"), Date.class);
							if(newUpdated.after(lastUpdated)) {
								consolidateMap.put(hostname, node);
							}
						}else {
							consolidateMap.put(hostname, node);
						}
					}catch(Exception ignore) {}
					
				}
				
				for (ObjectNode node : results2) {
					try {
						String hostname = node.get("runsOnHost").asText();
						Date newUpdated = mapper.convertValue(node.get("lastUpdated"), Date.class);
						LOG.INFO(this, "[EXECUTING latest] host: " + hostname + "[" + newUpdated + "]" );
						ObjectNode last = consolidateMap.get(hostname);
						if(last!=null) {
							Date lastUpdated = mapper.convertValue(last.get("lastUpdated"), Date.class);
							if(newUpdated.after(lastUpdated)) {
								consolidateMap.put(hostname, node);
							}
						}else {
							consolidateMap.put(hostname, node);
						}
					}catch(Exception ignore) {}
					
				}
				
				for (ObjectNode node : results3) {
					try {
						String hostname = node.get("runsOnHost").asText();
						Date newUpdated = mapper.convertValue(node.get("lastUpdated"), Date.class);
						LOG.INFO(this, "[CANCEL_IN_PROGRESS latest] host: " + hostname + "[" + newUpdated + "]" );
						ObjectNode last = consolidateMap.get(hostname);
						if(last!=null) {
							Date lastUpdated = mapper.convertValue(last.get("lastUpdated"), Date.class);
							if(newUpdated.after(lastUpdated)) {
								consolidateMap.put(hostname, node);
							}
						}else {
							consolidateMap.put(hostname, node);
						}
					}catch(Exception ignore) {}
					
				}
				
				List<ObjectNode> results = new ArrayList<ObjectNode>(consolidateMap.values());
				for(ObjectNode node: results) {
					String hostname = node.get("runsOnHost").asText();
					Date newUpdated = mapper.convertValue(node.get("lastUpdated"), Date.class);
					LOG.INFO(this, "[consolidateMap latest] host: " + hostname + "[" + newUpdated + "]" );
				}
				
				while(true) {
					for (ObjectNode node : results) {
						String hostname = node.get("runsOnHost").asText();
						Date lastUpdated = mapper.convertValue(node.get("lastUpdated"), Date.class);
						if(lastUpdated.before(deadline)) {
							LostedServer server = new LostedServer(hostname, lastUpdated);
							result.add(server);
						}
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
				        	response = future.get(60, TimeUnit.SECONDS); 
			        	}catch(Exception e) {
			    			LOG.ERROR(this, "Failed to fetch query result nudoc>>>"+e.getMessage()+(filter!=null?(">>>"+filter.toString()):""));
			    			break;
			        	}
			        	//response = response.execute();
			        }else {
			        	break;
			        }
				}
			}catch(Throwable e) {
				throw new RuntimeException(e);
			}
		}
		

		return result;
	}

	public ReparoJobDo findByJobId(String jobId) {
		long start = System.currentTimeMillis();
		try {
			Map<String, String> fieldsMap = new HashMap<String, String>();
			fieldsMap.put("jobId", jobId);
			Iterable<ReparoJobDo> iter = findByFields(fieldsMap);
			if (iter.iterator().hasNext()) {
				return iter.iterator().next();
			}
		} finally {
			LOG.DEBUG(this, "[findByJobId] [" + (System.currentTimeMillis() - start) + "ms] job: " + jobId);
			// LogStackTraceUtil.logCurrentStackTrace();
		}
		return null;
	}

	

	public List<ReparoJobDo> findByJobId(List<String> jobIds) {
		long overallStart = System.currentTimeMillis();
		List<ReparoJobDo> reparoJobDos = new ArrayList<>();
		final int batchSize = PaasContext.getIntProperty("reparo.jobs.v2.list.batch.size", 200);
		final int maxSize = PaasContext.getIntProperty("reparo.jobs.v2.list.max.size", 10000);
		if (jobIds == null || jobIds.isEmpty()) {
			long overallEnd = System.currentTimeMillis();
			LOG.INFO(this, "[NSE-8117] findByJobId overall cost: " + (overallEnd - overallStart) + " ms");
			return reparoJobDos;
		} else if (jobIds.size() <= batchSize) {
			long overallEnd = System.currentTimeMillis();
			LOG.INFO(this, "[NSE-8117] findByJobId overall cost: " + (overallEnd - overallStart) + " ms");
			return findByfieldValuesAsList("jobId", jobIds);
		} else {
			int start = 0;
			int end = batchSize - 1;
			do {
				List<String> tmpJobIds = new ArrayList<>();
				for (int i = 0; i < jobIds.size(); i++) {
					if (i >= start && i <= end) {
						tmpJobIds.add(jobIds.get(i));
					}
				}
				reparoJobDos.addAll(findByfieldValuesAsList("jobId", tmpJobIds));
				start = end + 1;
				end = (end + batchSize) < jobIds.size() ? (end + batchSize) : jobIds.size() - 1;

			} while (start < end && end < maxSize);
			long overallEnd = System.currentTimeMillis();
			LOG.INFO(this, "[NSE-8117] findByJobId overall cost: " + (overallEnd - overallStart) + " ms");
			return reparoJobDos;
		}
	}

	

	

	// public List<ReparoJobDo> searchJobs(String searchString) {
	// List<ReparoJobDo> matchJobs = new ArrayList<ReparoJobDo>();
	// try {
	// Query<ReparoJobDo> findQuery =
	// ds.find(ReparoJobDo.class).queryPrimaryOnly();
	// Criteria jobClusterCriteria = (Criteria)
	// findQuery.criteria("clusterName")
	// .equal(MongoDaoManager.instance().getClusterName());
	//
	// List<Criteria> criteriaList = new ArrayList<Criteria>();
	// criteriaList.add(jobClusterCriteria);
	// criteriaList.add((Criteria)
	// findQuery.criteria("jobdata").contains(searchString));
	// findQuery.and(criteriaList.toArray(new Criteria[criteriaList.size()]));
	// matchJobs = findQuery.asList();
	// } catch (Throwable t) {
	// throw new RuntimeException(t);
	// }
	//
	// return matchJobs;
	// }

	public List<ReparoJobDo> searchJobs(String searchString, int skip, int limit, String jobName) {
		List<ReparoJobDo> matchJobs = new ArrayList<ReparoJobDo>();
		try {
			if(PaasContext.getBooleanProperty("mongo.enable", true)) {
				Query<ReparoJobDo> searchQuery = ds.createQuery(ReparoJobDo.class);
				Pattern jobRegExp = Pattern.compile(Pattern.quote(searchString), Pattern.CASE_INSENSITIVE);
				Criteria jobinputCriteria = (Criteria) searchQuery.criteria("jobdata.@jobinput").equal(jobRegExp);
				Criteria jobresultCriteria = (Criteria) searchQuery.criteria("jobdata.@jobresult").equal(jobRegExp);
	
				Criteria nameCriteria;
				if (StringUtils.isNotBlank(jobName) && !StringUtils.equalsIgnoreCase(jobName, "null")) {
					if (StringUtils.equalsIgnoreCase(jobName, WorkFlowJob.class.getSimpleName())) {
						jobName = WorkFlowJob.class.getSimpleName();
					}
					nameCriteria = (Criteria) searchQuery.criteria("name").equal(Pattern.compile(Pattern.quote(jobName), Pattern.CASE_INSENSITIVE));
					searchQuery.and(nameCriteria, searchQuery.or(jobinputCriteria, jobresultCriteria));
				} else {
					nameCriteria = (Criteria) searchQuery.criteria("name").equal(jobRegExp);
					searchQuery.or(nameCriteria, jobinputCriteria, jobresultCriteria);
				}
				searchQuery.order("-lastUpdated");
	
				// AcceptOption
				FindOptions findOptions = new FindOptions();
				findOptions.skip(skip);
				findOptions.limit(limit);
	
				long start = System.currentTimeMillis();
				matchJobs = searchQuery.asList(findOptions);
				LOG.DEBUG(this, "[searchJobs] [ " + (System.currentTimeMillis() - start) + " ms ] mongoDB query: "
						+ searchQuery.toString());
				return matchJobs;
				
			}
			
		}catch(Throwable e) {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				throw new RuntimeException(e);
			}
			matchJobs =  new ArrayList<ReparoJobDo>();
		}
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				final long start = (new Date()).getTime() / 1000;
				RequestFactory fac = RequestFactory.of(docName);
				String searchPattern = "(?i)^.*" + Pattern.quote(searchString);
				Filter filter1 = FilterFactory.createFilter("jobdata.@jobinput", Condition.PATTERN_MATCH, searchPattern);
				Filter filter2 = FilterFactory.createFilter("jobdata.@jobresult", Condition.PATTERN_MATCH, searchPattern);
				Filter filterJob = filter1.or(filter2);
				String hint = "";
				Filter filter = null;
				if (StringUtils.isNotBlank(jobName) && !StringUtils.equalsIgnoreCase(jobName, "null")) {
					String jobNamePattern = "(?i)^.*" + Pattern.quote(jobName);
					Filter filterName = FilterFactory.createFilter("name", Condition.PATTERN_MATCH, jobNamePattern);
					filter = filterName.and(filterJob);
					hint = "name";
				} else {
					Filter filterName = FilterFactory.createFilter("name", Condition.PATTERN_MATCH, searchPattern);
					filter = filterName.or(filterJob);
				}
                GregorianCalendar calendar = new GregorianCalendar();
                calendar.add(Calendar.MONTH, -3);
                Date threeMonthsAgo = calendar.getTime();
                Filter lastUpdatedFilter = FilterFactory.createFilter("lastUpdated", Condition.GREATER_THAN_OR_EQUAL, threeMonthsAgo);
                filter = (filter==null?lastUpdatedFilter:filter.and(lastUpdatedFilter));
				
				
				QueryRequest req = fac.startQueryOnRoot().setOption(Options.READ_CONSISTENCY, ReadConsistency.EVENTUAL.name()).match(filter).orderDescending("lastUpdated").batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 30)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 300000));
				if(StringUtils.isNotBlank(hint)) {
					req.setOption(Options.INDEX_HINT, hint);
				}
				if(skip>0) {
					req.skip(skip);
				}
				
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
				LOG.INFO(this, "[NSE-8117-jobSearch] searchJobs request 1 cost: " + (requestEnd - requestStart) + " ms, request: " + req);


				ObjectMapper mapper = new ObjectMapper();
				
				if (limit <= 0 || limit > MAX_FETCH_LIMIT) {
					limit = MAX_FETCH_LIMIT;
				}
				
				if (skip <0) {
					skip = 0;
				}
				LOG.INFO(this, "[NSE-8117-jobSearch] searchJobs will iterate for total: " + (skip+limit)/PaasContext.getIntProperty("reparo.nudata.query.limit", 30) + " times");
				for(int i=0; i<(skip+limit)/PaasContext.getIntProperty("reparo.nudata.query.limit", 30); i++) {
					LOG.INFO(this, "[NSE-8117-jobSearch] searchJobs handle " + (i+1) + " th request");
					for (KeyWithDocument kwd: response.getDocuments()) {
			        	try {
				            ObjectNode job = kwd.getDocument().getContent();
				            ReparoJobDo rJob = new ReparoJobDo();
				            rJob.setJobId(job.get("_id").asText());
				            try {
				            	rJob.setGroup(job.get("group").asText());
				            }catch(Exception ignore) {}
				            try {
				            	rJob.setName(job.get("name").asText());
				            }catch(Exception ignore) {}
				            rJob.setJobStatus(job.get("jobStatus").asText());
				            JobDataMap map = new JobDataMap();
				            map.putAll(mapper.convertValue(job.get("jobdata"), new TypeReference<Map<String, Object>>(){}));
				            rJob.setJobdata(map);
				            try {
				            	rJob.setClusterName(job.get("clusterName").asText());
				            }catch(Exception ignore) {}
				            try {
				            	rJob.setRunsOnHost(job.get("runsOnHost").asText());
				            }catch(Exception ignore) {}
				            try {
				            	rJob.setJobTriggerGroup(job.get("jobTriggerGroup").asText());
				            }catch(Exception ignore) {}
				            try {
				            	rJob.setJobTriggerInBytes(job.get("jobTriggerInBytes").binaryValue());
				            }catch(Exception ignore) {}
				            Date lastUpdated = mapper.convertValue(job.get("lastUpdated"), Date.class);
				            rJob.setLastUpdated(lastUpdated);
				            matchJobs.add(rJob);
			        	}catch(Exception ignore) {}
			        }
                    if (matchJobs.size() >= (skip+limit)) {
                        LOG.INFO(this, "[NSE-8117-jobSearch] searchJobs collected enough results, break loop early.");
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
					        long nextRequestStart = System.currentTimeMillis();
					        response = future.get(300, TimeUnit.SECONDS);
					        long nextRequestEnd = System.currentTimeMillis();
					        LOG.INFO(this, "[NSE-8117-jobSearch] searchJobs call next request cost: " + (nextRequestEnd - nextRequestStart) + " ms");
				        }catch(Exception e) {
			    			LOG.ERROR(this, "Failed to fetch query result nudoc>>>"+e.getMessage()+(filter!=null?(">>>"+filter.toString()):""));
			    			break;
			        	}
			        	//response = response.execute();
			        }else {
			        	break;
			        }
				}
		        if(matchJobs!=null) {
		        	final long end = (new Date()).getTime() / 1000;
		        	LOG.DEBUG(this, "nudoc job query returned " + matchJobs.size() + " jobs in "+(end-start)+" secs");
		        }
				
		
				if(matchJobs!=null && matchJobs.size()>0) {
					if(skip>0) {
						if(matchJobs.size()>=skip) {
							matchJobs.subList(0, skip).clear();
						}else {
							matchJobs.clear();
						}
					}
					if(matchJobs.size()>limit && limit>0) {
						matchJobs = matchJobs.subList(0, limit);
					}
				}
		        
			}
		}catch(Throwable e) {
			throw new RuntimeException(e);
		}

		return matchJobs;
	}

	public Integer searchAndDeleteByJobName(String jobName) {
		int result = 0;
		if(PaasContext.getBooleanProperty("nudata.enable", false)) {
			try {
				RequestFactory fac = RequestFactory.of(docName);
				Filter filter = FilterFactory.createFilter("name", Condition.PATTERN_MATCH, "^.*"+jobName);
				QueryRequest req = fac.startQueryOnRoot().setOption(Options.READ_CONSISTENCY, ReadConsistency.STRONG.name()).match(filter).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 30)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
				
				QueryResponse response = req.execute();
				DeleteRequest delReq = fac.startDelete();
				while(true) {
			        for (KeyWithDocument kwd: response.getDocuments()) {
			        	try {
				            ObjectNode job = kwd.getDocument().getContent();
				            String jobId = job.get("_id").asText();
				            Key key = KeyFactory.create(jobId);
				            delReq.addForDelete(key);
			        	}catch(Exception ignore) {}
			        }
			        if(response.hasMore()) {
			        	response = response.execute();
			        }else {
			        	break;
			        }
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
				Query<ReparoJobDo> searchQuery = ds.createQuery(ReparoJobDo.class);
				Pattern jobRegExp = Pattern.compile("^" + jobName);
				searchQuery.filter("name", jobRegExp);
				long start = System.currentTimeMillis();
				WriteResult wr = ds.delete(searchQuery);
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
	 * Delete ReparoJobDo instance given the jobIds.
	 * 
	 * @param jobId
	 */
	public Integer delete(List<String> jobIds) {
		int result = 0;
		if(PaasContext.getBooleanProperty("nudata.enable", false)) {
			try {
				RequestFactory fac = RequestFactory.of(docName);
				Filter filter = null;
				for(String value: jobIds) {
					Filter filter2 = FilterFactory.createFilter("jobId", Condition.EQUAL, value);
					if(filter==null) {
						filter = filter2;
					}else {
						filter = filter.or(filter2);
					}
				}
				QueryRequest req = fac.startQueryOnRoot().setOption(Options.READ_CONSISTENCY, ReadConsistency.STRONG.name()).match(filter).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 30)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
				
				QueryResponse response = null; //req.execute();
				
				final QueryRequest req2 = req;
	        	ExecutorService executor = Executors.newCachedThreadPool();
	        	Callable<QueryResponse> task = new Callable<QueryResponse>() {
	        	   public QueryResponse call() throws Exception{
	        	      return req2.execute();
	        	   }
	        	};
	        	Future<QueryResponse> future = executor.submit(task);
	        	response = future.get(60, TimeUnit.SECONDS); 
	        	
				DeleteRequest delReq = fac.startDelete();
				while(true) {
			        for (KeyWithDocument kwd: response.getDocuments()) {
			        	try {
				            ObjectNode job = kwd.getDocument().getContent();
				            String jobId = job.get("_id").asText();
				            Key key = KeyFactory.create(jobId);
				            delReq.addForDelete(key);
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
				        	response = future.get(60, TimeUnit.SECONDS); 
			        	}catch(Exception e) {
			    			LOG.ERROR(this, "Failed to fetch query result nudoc>>>"+e.getMessage()+(filter!=null?(">>>"+filter.toString()):""));
			    			break;
			        	}
			        	//response = response.execute();
			        }else {
			        	break;
			        }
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
				Query<ReparoJobDo> query = ds.createQuery(ReparoJobDo.class).filter("jobId in", jobIds);
				WriteResult wr = ds.delete(query);
				//result = wr.getN();
			}catch(Exception ignore) {}
		}
		return result;
	}

	public static class LostedServer {

		private String hostname;
		private Date lastUpdated;

		public LostedServer(String hostname, Date lastUpdated) {
			this.hostname = hostname;
			this.lastUpdated = lastUpdated;
		}

		public String getHostname() {
			return hostname;
		}

		public Date getLastUpdated() {
			return lastUpdated;
		}

	}

	public static interface IStoreCallback {
		Boolean process(ReparoJobDo jobInMongo);
	}

	public static class JobVetoed {
		private Boolean vetoed = false;

		public Boolean getVetoed() {
			return vetoed;
		}

		public void setVetoed(Boolean vetoed) {
			this.vetoed = vetoed;
		}

	}
}
