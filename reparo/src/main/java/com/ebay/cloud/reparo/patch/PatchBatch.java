package com.ebay.cloud.reparo.patch;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class PatchBatch {
	private String id=null;
	private String az=null;
	private int numOfHypervisor=0;
	private int numOfVm=0;
	private int numOfFunction=0;
	private int numOfDbCluster=0;
	private int numOfStandalone=0;
	private Map<String,PatchPool> poolMap;
	private List<PatchHypervisor> hypervisors;
	private boolean productionImpact =false;
	
	
	public PatchBatch(String az,boolean productionImpact){
		this.id=org.apache.commons.codec.digest.DigestUtils.md5Hex(az+new Date().getTime());
		this.productionImpact=productionImpact;
		this.az=az;
		this.hypervisors=new ArrayList<PatchHypervisor>();
		this.poolMap=new HashMap<String,PatchPool>();
	}
	
	public String getId() {
		return id;
	}
	public void setId(String id) {
		this.id = id;
	}
	public String getAz() {
		return az;
	}
	public void setAz(String az) {
		this.az = az;
	}
	
	public boolean isProductionImpact() {
		return productionImpact;
	}

	public void setProductionImpact(boolean productionImpact) {
		this.productionImpact = productionImpact;
	}

	public int getNumOfHypervisor() {
		return numOfHypervisor;
	}
	
	public int getNumOfVm() {
		return numOfVm;
	}
	
	public int getNumOfFunction() {
		return numOfFunction;
	}
	
	public int getNumOfDbCluster() {
		return numOfDbCluster;
	}
	
	public int getNumOfStandalone() {
		return numOfStandalone;
	}
	
	public Map<String,PatchPool> getPoolMap() {
		return poolMap;
	}
	
	public List<PatchHypervisor>  getHypervisors() {
		return hypervisors;
	}
	
	public void addHypervisor(PatchHypervisor patchHypervisor) {
		this.hypervisors.add(patchHypervisor);
		this.numOfHypervisor++;
		this.numOfVm+=patchHypervisor.getVmCount();
		
		//merge to the total pool
		
		String id;
		PatchPool aPool;
		
		Map<String,PatchPool> clusters=patchHypervisor.getDbClusters();
		if (clusters!=null && clusters.size()>0){
			//add to the pool map
			for (String name:clusters.keySet()){
				aPool=clusters.get(name);
				id=aPool.getId();
				PatchPool totalPool=this.poolMap.get(id);
				if (totalPool ==null){
					this.numOfDbCluster++;
					this.poolMap.put(id, aPool);
				}else{
					totalPool.setCount(totalPool.getCount()+aPool.getCount());
				}
			}
		}
		
		Map<String,PatchPool> standalones=patchHypervisor.getStandalones();
		if (standalones!=null && standalones.size()>0){
			//add to the pool map
			for (String name:standalones.keySet()){
				aPool=standalones.get(name);
				id=aPool.getId();
				PatchPool totalPool=this.poolMap.get(id);
				if (totalPool ==null){
					this.numOfStandalone++;
					this.poolMap.put(id, aPool);
				}
				else{
					totalPool.setCount(totalPool.getCount()+aPool.getCount());
				}
			}
		}
		
		Map<String,PatchPool> functions=patchHypervisor.getPools();
		if (functions!=null && functions.size()>0){
			//add to the pool map
			for (String name:functions.keySet()){
				aPool=functions.get(name);
				id=aPool.getId();
				PatchPool totalPool=this.poolMap.get(id);
				if (totalPool ==null){
					this.numOfFunction++;
					this.poolMap.put(id, aPool);
				}else{
					//add the percent
					totalPool.setPercent(totalPool.getPercent()+aPool.getPercent());
					totalPool.setCount(totalPool.getCount()+aPool.getCount());
				}
			}
		}
	}




	public boolean hasPool(PatchPool aPool) {
		return !(this.poolMap.get(aPool.getId())==null);
	}

	public boolean exceedFunctionThreshold(PatchPool aPool,double threshold) {
		String id=aPool.getId();
		PatchPool aTotalPool=this.poolMap.get(id);
		return !(aTotalPool==null || (aTotalPool.getPercent()+aPool.getPercent())<threshold);
		
	}
}
