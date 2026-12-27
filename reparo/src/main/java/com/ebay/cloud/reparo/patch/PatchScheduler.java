package com.ebay.cloud.reparo.patch;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.commons.lang3.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.stackstash.StackStashManager;
import com.ebay.cloud.reparo.util.LOG;

public class PatchScheduler {
	private StackStashManager stackstashManager=null;
	private String az=null;
	private int size=5000;
	private int batchSize=500;
	private double threshold=10.0;
	private boolean minimizeImpact=true;
	public PatchScheduler(String az, int size,int batchSize, double threshold,boolean minimizeImpact){
		stackstashManager=null; //StackStashManager.getInstance();
		this.az=az;
		this.batchSize=batchSize;
		this.threshold= threshold;
		this.minimizeImpact=minimizeImpact;
		this.size=size;
	}


	public List<PatchBatch> calC3HypervisorBatch() throws Exception{
		List<PatchBatch> batches=new ArrayList<PatchBatch>();
		List<PatchBatch> noimpactBatches=new ArrayList<PatchBatch>(); 
		List<PatchBatch> impactBatches=new ArrayList<PatchBatch>(); 

		//get all hypervisors in az
		EntityResult rs=null;
		String fqdn=null;
		String ip=null;
		int numOfInstance=0;

		rs=null; //stackstashManager.getNovaHvByAz(this.size,az);
		
		/*rs=new EntityResult();
		Entity hv1=new Entity(Entity.DISCOVERY_SERVICE,"hv","lvt07c-8vob.stratus.lvs.ebay.com");
		hv1.set("hypervisor_hostname", "lvt07c-8vob.stratus.lvs.ebay.com");
		hv1.set("host_ip", "10.166.124.39");
		hv1.set("num_instances", "1");
		rs.appendResult(hv1);
		
		Entity hv2=new Entity(Entity.DISCOVERY_SERVICE,"hv","lvt07c-5uvq.stratus.lvs.ebay.com");
		hv2.set("hypervisor_hostname", "lvt07c-5uvq.stratus.lvs.ebay.com");
		hv2.set("host_ip", "10.166.124.46");
		hv2.set("num_instances", "1");
		rs.appendResult(hv2);
		
		Entity hv3=new Entity(Entity.DISCOVERY_SERVICE,"hv","lvs3b03c-1gpr.stratus.lvs.ebay.com");
		hv3.set("hypervisor_hostname", "lvs3b03c-1gpr.stratus.lvs.ebay.com");
		hv3.set("host_ip", "10.134.192.115");
		hv3.set("num_instances", "1");
		rs.appendResult(hv3);*/
		

		if (rs !=null && rs.getTotalNum()>0){
			LOG.INFO(this, "find hypervisor count:"+rs.getTotalNum());
			List<Entity> hvs=rs.getResult();
			for (Entity hv: hvs){
				fqdn=hv.get("hypervisor_hostname");
				ip=hv.get("host_ip");
				numOfInstance=(hv.get("num_instances")==null)?0:new Integer(hv.get("num_instances"));	
				if (numOfInstance==0){
					PatchHypervisor toadd=new PatchHypervisor(fqdn,ip,null,0);
					addEmptyHypervisor(noimpactBatches,toadd);
				}else{
					addNonEmptyHypervisors(noimpactBatches,impactBatches,fqdn,ip);
				}
			}
		}else{
			LOG.INFO(this, "find hypervisor count: 0");
		}

		batches.addAll(noimpactBatches);
		batches.addAll(impactBatches);
		return batches;
	}


	private void addNonEmptyHypervisors(List<PatchBatch> noimpactBatches, List<PatchBatch> impactBatches, String hvFqdn, String hvIP) throws Exception{
		EntityResult vms= null; //stackstashManager.getVDAVMByHvFqdn(hvFqdn);
		List<String> functionvms=new ArrayList<String>();
		List<String> dbclustervms=new ArrayList<String>();
		List<String> standalonevms=new ArrayList<String>();
		
		String fqdn=null;
		String vpc=null;
		String isDBA=null;
		String function=null;
		String projectName=null;
		String nsOwner=null;
		int vmCount=0;
		
		PatchHypervisor hv=new PatchHypervisor(hvFqdn,hvIP,vpc,vmCount);

		//for each vm find pool info
		if (vms ==null || vms.getResult()==null || vms.getTotalNum()<=0){
			addEmptyHypervisor(noimpactBatches, hv);
			return;
		}
		vmCount=vms.getTotalNum();
		hv.setVmCount(vmCount);
		for (Entity vm: vms.getResult()){
			fqdn=vm.get("ns_fqdn");
			vpc = (vpc==null || vpc.trim().length()==0)?vm.get("project_vpc"):vpc;
			isDBA = vm.get("is_dba");
			function=vm.get("function_name");
			projectName=vm.get("project_name");
			nsOwner=vm.get("ns_owner");
			hv.setVpc(vpc);
			if (!("mpt-prod".equalsIgnoreCase(vpc) || "eaz".equalsIgnoreCase(vpc) || "ext".equalsIgnoreCase(vpc) 
					|| "sandbox".equalsIgnoreCase(vpc) || "getcorp".equalsIgnoreCase(vpc) || "".equalsIgnoreCase(vpc))){
				//it is a dev vpc hypervisor, treat as empty hypervisor
				this.addEmptyHypervisor(noimpactBatches,hv);
				//only add once
				return;
			}

			if ("Y".equalsIgnoreCase(isDBA)){
				//get dba cluster name
				dbclustervms.add(fqdn);	
			}
			else if(function!=null && function.trim().length()>0 ){
				//it is poolvm
				functionvms.add(fqdn);
			}else{
				standalonevms.add(fqdn);
				String sname=StringUtils.isEmpty(projectName)?nsOwner:projectName;
				PatchPool aStandalone=new PatchPool(PatchPool.Type.standalone.toString(),sname,null,-1,1);
				hv.addStandalone(aStandalone);
			}
		}

		if (dbclustervms.size()>0){
			//check cluster information
			EntityResult rd=null; //stackstashManager.getDBCluserByFqdns(dbclustervms);
			String clusterName=null;
			String dbType=null;
			if (rd !=null && rd.getResult()!=null){
				for(Entity cluster:rd.getResult()){
					//bad data if cluster name is null
					clusterName=cluster.get("cluster_name")==null?cluster.get("ns_fqdn"):cluster.get("cluster_name");
					dbType=cluster.get("ns_db_type");
					PatchPool aDB=new PatchPool(PatchPool.Type.dbcluster.toString(),clusterName,dbType,-1,1);
					hv.addDBCluser(aDB);
				}
			}
		}

		if (functionvms.size()>0){
			String id=null;
			double percent=0;
			String percentStr=null;
			String arch=null;
			EntityResult rd=null; //stackstashManager.getHvFunctionInfoByFqdn(hvFqdn);
			if (rd !=null && rd.getResult()!=null){
				for(Entity pool:rd.getResult()){
					id=pool.get("function_app_id");
					percentStr=pool.get("pool_percentage");
					arch=pool.get("function_architecture");
					if (isDBAFunction(arch)){
						continue;
					}
					
					if (percentStr!=null && percentStr.trim().length()>0){
						percent=new Double(percentStr);
					}
					PatchPool aFunction=new PatchPool(PatchPool.Type.function.toString(),id,arch,percent,1);
					hv.addFunction(aFunction,this.threshold);
			}
			}
		}
		if (hv.isProductionImpact()){
			addImpactHypvervisor(impactBatches,hv);
		}else{
			addNoImpactHypervisor(noimpactBatches,hv);
		}	

	}

	private boolean isDBAFunction(String arch) {
		//ignore dba architecture, they should covered in db cluster already???? no double counting
		if ("mysql".equalsIgnoreCase(arch) || "mongo".equalsIgnoreCase(arch) || "cassandra".equalsIgnoreCase(arch) || "couchbase".equalsIgnoreCase(arch)){
			return true;
		}
		return false;
	}


	private void addImpactHypvervisor(List<PatchBatch> batches, PatchHypervisor hv) {
		
		for (PatchBatch batch: batches){
			boolean addToBatch=addToImpactBatchOrNot(batch,hv);		
			if (addToBatch){
				batch.addHypervisor(hv);
				LOG.DEBUG(this, "add to current impact batch : "+batch.getId());
				LOG.DEBUG(this, "current batch size: "+batch.getNumOfHypervisor());
				return;
			}
		}

		//add a new batch 
		PatchBatch aBatch=new PatchBatch(az,true);
		aBatch.addHypervisor(hv);
		batches.add(aBatch);
		LOG.INFO(this, "number of impact batches : "+batches.size());
	}


	private boolean addToImpactBatchOrNot(PatchBatch batch, PatchHypervisor hv) {
		if (batch.getNumOfHypervisor()>=this.batchSize){
			return false;
		}
		Map<String,PatchPool> dbclusters=hv.getDbClusters();
		Map<String,PatchPool> pools=hv.getPools();
		Map<String,PatchPool> standalones=hv.getStandalones();
		//check duplicate cluster name
		for(String cluster: dbclusters.keySet()){
			if (this.minimizeImpact && batch.hasPool(dbclusters.get(cluster))){
				return false;
			}
		}

		for (String pool:pools.keySet()){
			if (this.minimizeImpact && batch.exceedFunctionThreshold(pools.get(pool), this.threshold)){
				return false;
			}
		}

		for (String standalone:standalones.keySet()){
			if (this.minimizeImpact && batch.hasPool(standalones.get(standalone))){
				return false;
			}
		}

		return true;

	}


	private void addNoImpactHypervisor(List<PatchBatch> batches,PatchHypervisor hv) {

		for (PatchBatch batch: batches){
			//add to first available batch
			boolean addToBatch=addToNoImpactBatchOrNot(batch,hv);
			if (addToBatch){
				batch.addHypervisor(hv);
				LOG.DEBUG(this, "add to current non impact batch : "+batch.getId());
				LOG.DEBUG(this, "current batch size: "+batch.getNumOfHypervisor());
				return;
			}

		}
		//add a new batch 
		PatchBatch aBatch=new PatchBatch(az,false);
		aBatch.addHypervisor(hv);
		batches.add(aBatch);
		LOG.INFO(this, "number of non impact batches : "+batches.size());

	}

	private boolean addToNoImpactBatchOrNot(PatchBatch batch, PatchHypervisor hv) {
		if (batch.getNumOfHypervisor()>=this.batchSize)
			return false;
		Map<String,PatchPool> dbclusters=hv.getDbClusters();
		Map<String,PatchPool> pools=hv.getPools();

		//check duplicate cluster name
		for(String cluster: dbclusters.keySet()){
			if (batch.hasPool(dbclusters.get(cluster))){
				return false;
			}
		}


		for (String pool:pools.keySet()){
			if (batch.exceedFunctionThreshold(pools.get(pool),this.threshold)){
				return false;
			}
		}
		return true;
	}


	private void addEmptyHypervisor(List<PatchBatch> batches,PatchHypervisor hv) {
		//add to first available batch
		for (PatchBatch batch: batches){
			if (batch.getNumOfHypervisor()<batchSize){
				batch.addHypervisor(hv);
				LOG.DEBUG(this, "add to current batch : "+batch.getId());
				LOG.DEBUG(this, "current batch size: "+batch.getNumOfHypervisor());
				return;
			}
		}
		//add a new batch 
		PatchBatch aBatch=new PatchBatch(az,false);
		aBatch.addHypervisor(hv);
		batches.add(aBatch);
		LOG.INFO(this, "number of batches : "+batches.size());
	}
}
