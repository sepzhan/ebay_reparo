package com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.bm.management.GetPodPerfromResponse;
import com.ebay.cloud.reparo.bm.management.tess.ExpiringTMEndpointCache;
import com.ebay.cloud.reparo.bm.management.tess.TessClusterInfoDBAccess;
import com.ebay.cloud.reparo.bm.management.tess.TessComputeNode;
import com.ebay.cloud.reparo.bm.management.tess.TessGetPodRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import net.sf.json.JSONObject;


/**
 * TessInfoDBRefreshSharkJob: automate kicking off a tess info database refresh
 *
 */
public class TessInfoDBRefreshSharkJob extends CronJob implements SchedulerJob {
    private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
    public static final String OWNER = "TessInfoDBRefreshSharkJob";

    //Used with unit tests only!
    public static void setScheduler(SchedulerManager scheduler) {
        s_scheduler = scheduler;
    }

    @Override
	public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_SHARK,
            null,
					PaasContext.getProperty("job.TessInfoDBRefreshShark.describe"));
    }

    
    @Override
    public void execute(ExecutionContext ctx) throws JobException {
        CronContext cronContext;
        try {
            cronContext = new CronContext(ctx, s_scheduler);
        } catch (final Exception e) {
            throw new JobException("Failure initializing CronContext", e);
        }

        if (!isValid(ctx, cronContext, JobsCronManager.JOB_TESSINFODBREFRESHSHARK)) {
            LOG.WARN(this,
                "TessInfoDBRefreshSharkJob NOT PERFORMING tasks, Reparo is not healthy or a site outage is in effect."
            );
            return;
        }

        try {
        	MafDao.recordSharkTiming(OWNER);
        }catch(Exception ignore) {}
        final JSONObject jsonResult = cronContext.getJsonResult();
        final long start = (new Date()).getTime() / 1000;
        jsonResult.put(JobConstants.START_TIME, start);

       
//        if (PaasContext.getBooleanProperty("onboarding.rack.refresh.enable", true)) {
//	        try{
//	        	Date now = new Date(  ); 			 
//				long t = now.getTime(  ); 
//				t = t-(180*24*60*60*1000L); 
//				Date start = new Date(t); 
//				OnboardingUtils.refreshRackDetails(null, start, now);
//	            
//	        }catch(Exception e){
//	        	LOG.ERROR(this, "Error occrued when executing OnboardingRackSharkJob. "+e.getMessage());
//	        }
//        }
        
        LOG.INFO(this, "TessInfoDBRefreshSharkJob Start.");
        if (PaasContext.getBooleanProperty("tess.computenode.refresh.enable", true)) {
        	final List<String> sqlList = Collections.synchronizedList(new ArrayList<String>());
	        try{
	        	Map<String, TessComputeNode> tcnMap = TessClusterInfoDBAccess.getAll();
	        	LOG.INFO(this, "TessInfoDBRefreshSharkJob tcnMap>>>"+tcnMap.size());
	        	ExecutorService executor = PaasContext.newFixedThreadPool(10, 90000);

				List<String> azs = ExpiringTMEndpointCache.getAZs();
				LOG.INFO(this, "TessInfoDBRefreshSharkJob az list>>>"+azs.size()+">>>"+azs.toString());
				for (String az: azs) {					
					List<String> nsList = ExpiringTMEndpointCache.getNameSpacesByAz(az);
					LOG.INFO(this, "TessInfoDBRefreshSharkJob ns list>>>"+az+">>>"+nsList.size()+">>>"+nsList.toString());

					if(nsList!=null) {
						for (String ns: nsList) {							
							executor.submit(new UpdateTessCompute(az, ns, tcnMap, sqlList));
						}
					}
				}

				executor.shutdown();
				executor.awaitTermination(11, TimeUnit.HOURS);
	            
				if(sqlList.size()>0){
					LOG.INFO(this, "TessInfoDBRefreshSharkJob updates to commit>>>"+sqlList.size());
					int batchNum = 1;
					List<String> pendingBatch = new ArrayList<>();
					int batchStartIndex = 0;
					for (int i = 0; i < sqlList.size(); i++) {
						pendingBatch.add(sqlList.get(i));

						if(i%batchNum==0 || (i%batchNum != 0 && i==sqlList.size()-1))
						{
							for (int j = 0; j < pendingBatch.size(); j++) {
								String sql = pendingBatch.get(j);
								int rowUpdated = DBAccess.update(sql);
								if (rowUpdated <= 0) {
									LOG.WARN(this, "TessInfoDBRefreshSharkJob update failed or no-op at index=" + (batchStartIndex + j) + ", sql=" + sql);
								}
								LOG.INFO(this, "TessInfoDBRefreshSharkJob updates committed>>>" + (batchStartIndex + j));
							}
							pendingBatch.clear();
							batchStartIndex = i + 1;
						}
					}
				}
	        }catch(Exception e){
	        	LOG.ERROR(this, "Error occrued when executing TessInfoDBRefreshSharkJob. "+e.getMessage());
	        }
        }
        
        final long end = (new Date()).getTime() / 1000;
		LOG.INFO(this, "TessInfoDBRefreshSharkJob take "+(end - start)/60+" minutes");
        
        cronContext.setResult(jsonResult);
        LOG.INFO(this, "TessInfoDBRefreshSharkJob Done.");
    }


    public static class UpdateTessCompute implements Runnable {
		private final String az;
		private final String ns;
		private final Map<String, TessComputeNode> tcnMap;
		private final List<String> sqlList;
		
		public UpdateTessCompute(String az, String ns, Map<String, TessComputeNode> tcnMap, List<String> sqlList) {
			this.az = az;
			this.ns = ns;
			this.tcnMap = tcnMap;
			this.sqlList = sqlList;
		}

		@Override
		public void run() {
			

			try {
				
				JsonArray nodes = ExpiringTMEndpointCache.getComputeNodes(az, ns, null);
				if(nodes!=null) {
					ExecutorService executor = PaasContext.newFixedThreadPool(5, 90000);
					String cluster = ns.substring(4);
					for (int i=0; i < nodes.size(); i++) {
						JsonObject node = nodes.get(i).getAsJsonObject();
						executor.submit(new UpdateTessCompute2(node, sqlList, az, cluster, tcnMap));
					}
					executor.shutdown();
					executor.awaitTermination(5, TimeUnit.HOURS);
					
					LOG.INFO(this, "TessInfoDBRefreshSharkJob insert number is >>>"+az+">>>"+ns+">>>"+sqlList.size());					
				}
				

			} catch (Exception e) {
				LOG.ERROR(this, "tess.computenode.refresh error>>>"+e.getMessage());
			}
		}

	}
    
    public static class UpdateTessCompute2 implements Runnable {
		private final JsonObject node;
		//private final Statement batchStmt;
		private final String az;
		private final String cluster;
		private final List<String> sqlList;
		private final Map<String, TessComputeNode> tcnMap;
		public UpdateTessCompute2(JsonObject node, List<String> sqlList, String az, String cluster, Map<String, TessComputeNode> tcnMap) {
			this.node = node;
			//this.batchStmt =batchStmt;
			this.sqlList = sqlList;
			this.az = az;
			this.cluster = cluster;
			this.tcnMap = tcnMap;
		}

		@Override
		public void run() {
			String asset = "";
			try {
				JsonObject metadata = node.getAsJsonObject("metadata");
				
				String fqdn = "";
				
				String name = "";
				String nodepool = "";
				String failure_domain = "";
				String dedicated = null;
				String environment = null;				
				try {
					fqdn = metadata.getAsJsonObject("labels").get("node.tess.io/node_fqdn").getAsString();
				}catch(Exception ignore) {}
				try {
					asset = metadata.getAsJsonObject("labels").get("infra.tess.io/asset-name").getAsString();
				}catch(Exception ignore) {}				
				try {
					String bm = metadata.getAsJsonObject("labels").get("compute.tess.io/underlying_node").getAsString();
					if(StringUtils.isNotBlank(bm)) {
						LOG.INFO(this, "tess.computenode.refresh vm skip>>>"+asset+">>>"+fqdn);
						return;
					}
				}catch(Exception ignore) {}
				try {
					String cluster = metadata.getAsJsonObject("labels").get("k8s.tess.io/cluster").getAsString();
					if(StringUtils.isBlank(cluster)) {
						LOG.INFO(this, "tess.computenode.refresh cluster skip>>>"+asset+">>>"+fqdn);
						return;
					}
				}catch(Exception e) {
					LOG.INFO(this, "tess.computenode.refresh cluster skip>>>"+asset+">>>"+fqdn);
					return;
				}
				try {
					name = metadata.get("name").getAsString();
				}catch(Exception ignore) {}
				try {
					nodepool = metadata.getAsJsonObject("labels").get("nodepool").getAsString();
				}catch(Exception ignore) {}
				try {
					failure_domain = metadata.getAsJsonObject("labels").get("failure-domain.tess.io/network-device").getAsString();
				}catch(Exception ignore) {}
				try {
					if(!metadata.has("deletionTimestamp") || StringUtils.isBlank(metadata.get("deletionTimestamp").getAsString())){
						dedicated = metadata.getAsJsonObject("labels").get("dedicated").getAsString();
					}
					if(StringUtils.equalsIgnoreCase(dedicated, "generic") && StringUtils.isNotBlank(asset)) {
						try {							
							TessGetPodRequest req1 = new TessGetPodRequest(asset.toUpperCase());
							GetPodPerfromResponse resp1 = (GetPodPerfromResponse)req1.perform();							
							if (resp1.getStatus()) {
								JsonObject res1 = resp1.getGsonResult();
								JsonArray pods = res1.getAsJsonArray("response");								
								if (pods.size() > 0) {
									for (int i = 0; i < pods.size(); i++) {
										try {
											JsonObject pod = pods.get(i).getAsJsonObject();
											JsonObject podMetadata = pod.getAsJsonObject("metadata");
											String namespace = podMetadata.get("namespace").getAsString();
											if (StringUtils.equalsIgnoreCase(namespace, "monstor") || 
													StringUtils.equalsIgnoreCase(namespace, "monstor-rnpci")) {
												dedicated = "nudata";
												break;
											}
										} catch (Exception e) {
											LOG.ERROR(this, e, "Failed to query pods namespace");
										}
									}
								}
							}
						} catch (Exception e) {
							LOG.ERROR(this, e, "Failed to query pods for "+asset);
						}
					}
				}catch(Exception ignore) {}
				try {
					environment = metadata.getAsJsonObject("annotations").get("network.tess.io/network_zone").getAsString();
				}catch(Exception ignore) {}
				if(StringUtils.isBlank(dedicated)) {
					dedicated = "NULL";
				}
				if(StringUtils.isBlank(environment)) {
					environment = "NULL";
				}
				TessComputeNode computeNode = new TessComputeNode(az, asset, fqdn, name, cluster, environment,
						 dedicated, failure_domain, nodepool);
				TessComputeNode mnode = tcnMap.get(asset.toLowerCase());
				
				if (mnode == null) {
					String sql = TessClusterInfoDBAccess.InsertOrUpdateComputeNode(computeNode);
					sqlList.add(sql);
					LOG.INFO(this, "tess.computenode.refresh>>>"+asset+" new asset sql added.");
				} else if(computeNode.equals(mnode)) {				
					LOG.INFO(this, "tess.computenode.refresh>>>"+asset+" no change and skipped update");
				}else {
					if (StringUtils.equalsIgnoreCase(az, mnode.getAz()) && StringUtils.equalsIgnoreCase(asset, mnode.getAsset()) && StringUtils.equalsIgnoreCase(cluster, mnode.getCluster()) && StringUtils.equalsIgnoreCase(environment, mnode.getEnvironment())
				    		&& StringUtils.equalsIgnoreCase(dedicated, mnode.getDedicated()) && StringUtils.equalsIgnoreCase(failure_domain, mnode.getFailure_domain()) && StringUtils.equalsIgnoreCase(nodepool, mnode.getNodepool())) {
						String realfqdn = StateServer.getInstance().getNodeServerFQDN(asset.toUpperCase());
						if(StringUtils.isNotBlank(realfqdn) && !StringUtils.equalsIgnoreCase(realfqdn, fqdn)) {
							LOG.INFO(this, "tess.computenode.refresh only fqdn update skipped>>>"+asset+">>>"+mnode.getFqdn()+">>>"+fqdn+">>>"+realfqdn);
							return;							
						}else {
							LOG.INFO(this, "tess.computenode.refresh only fqdn update>>>"+asset+">>>"+mnode.getFqdn()+">>>"+fqdn+">>>"+realfqdn);
						}
					}
					String sql = TessClusterInfoDBAccess.InsertOrUpdateComputeNode(computeNode);
					sqlList.add(sql);
					//batchStmt.addBatch(sql);
					LOG.INFO(this, "tess.computenode.refresh>>>"+asset+" sql added.");
				}
			}catch(Exception e) {
				LOG.ERROR(this, "tess.computenode.refresh error for asset="+asset+", az="+az+", cluster="+cluster+">>>"+e.getMessage());
			}
		}

	}
    
    
}
