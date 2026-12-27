package com.ebay.cloud.reparo.patch;

public class PatchPool {
	
	public enum Type {
		function,
		dbcluster,
		standalone
	}
	
	private String name;
	private String arch;
	private String id;
	private String type;
	private double percent;
	private int count;
	
	
	
	public PatchPool(String type,String name,  String arch,double poolPercent, int poolCount){
		this.name=name;
		this.arch=arch;
		this.type=type;
		this.percent=poolPercent;
		this.count=poolCount;
		this.id=this.type+"_"+this.name;
	}
	
	
	public int getCount() {
		return count;
	}


	public void setCount(int count) {
		this.count = count;
	}


	public String getArch() {
		return arch;
	}
	public void setArch(String arch) {
		this.arch = arch;
	}

	
	public String getName() {
		return name;
	}
	public void setName(String name) {
		this.name = name;
	}
	public String getType() {
		return type;
	}
	public void setType(String type) {
		this.type = type;
	}
	public double getPercent() {
		return percent;
	}
	public void setPercent(double percent) {
		this.percent = percent;
	}
	public String getId() {
		return this.id;
	}
	
	

}
