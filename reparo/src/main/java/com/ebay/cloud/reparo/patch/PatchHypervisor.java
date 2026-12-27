package com.ebay.cloud.reparo.patch;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public class PatchHypervisor {
	private String fqdn;
	private String ip;
	private String vpc;
	private int vmCount;
	private Map<String,PatchPool> dbClusters;
	private Map<String,PatchPool> pools;
	private Map<String,PatchPool> standalones;
	private boolean productionImpact=false;

	public PatchHypervisor(String fqdn, String ip,String vpc,int vmCount) {
		this.fqdn=fqdn;
		this.ip=ip;
		this.vpc=(vpc==null)?null:vpc.toLowerCase();
		this.vmCount=vmCount;
		this.dbClusters=new HashMap<String,PatchPool>();
		this.pools=new HashMap<String,PatchPool>();;
		this.standalones=new HashMap<String,PatchPool>();
	}



	public boolean isProductionImpact() {
		return productionImpact;
	}



	public int getVmCount() {
		return vmCount;
	}



	public void setVmCount(int vmCount) {
		this.vmCount = vmCount;
	}



	public Map<String,PatchPool> getDbClusters() {
		return dbClusters;
	}




	public Map<String,PatchPool> getPools() {
		return pools;
	}



	public Map<String,PatchPool> getStandalones() {
		return standalones;
	}


	public String getVpc() {
		return vpc;
	}
	public void setVpc(String vpc) {
		this.vpc = vpc;
	}
	public String getFqdn() {
		return fqdn;
	}
	public void setFqdn(String fqdn) {
		this.fqdn = fqdn;
	}
	public String getIp() {
		return ip;
	}
	public void setIp(String ip) {
		this.ip = ip;
	}

	public void addStandalone(PatchPool aStandalone) {
		if (productionImpact!=true){
			this.productionImpact=true;
		}
		PatchPool found=this.standalones.get(aStandalone.getId());
		if (found==null){
			this.standalones.put(aStandalone.getId(), aStandalone);
		}else{
			//add up the count
			found.setCount(found.getCount()+aStandalone.getCount());
		}	
	}



	public void addDBCluser(PatchPool aDb) {
		PatchPool found=this.dbClusters.get(aDb.getId());
		if (found==null){
			this.dbClusters.put(aDb.getId(), aDb);
		}else{
			//add up the count
			int count=found.getCount()+aDb.getCount();
			found.setCount(count);
			if (count>1){
				if (productionImpact!=true){
					this.productionImpact=true;
				}
			}
		}	

	}

	public void addFunction(PatchPool aFunction,double threshold) {
		if (aFunction.getPercent()>threshold && !productionImpact){
			productionImpact=true;
		}
		PatchPool found=this.pools.get(aFunction.getId());
		if (found==null){
			this.pools.put(aFunction.getId(), aFunction);
		}else{
			//add up the count
			int count=found.getCount()+aFunction.getCount();
			double pct=found.getPercent()+aFunction.getPercent();
			found.setCount(count);
			found.setPercent(pct);
			if (pct>threshold && productionImpact!=true){
				this.productionImpact=true;
			}
		}	
	}
}
