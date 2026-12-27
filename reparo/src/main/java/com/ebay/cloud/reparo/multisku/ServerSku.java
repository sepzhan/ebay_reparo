package com.ebay.cloud.reparo.multisku;

import java.util.List;

public class ServerSku {
	private List<Sku> serversku;

	public List<Sku> getServersku() {
		return serversku;
	}

	public void setServersku(List<Sku> serversku) {
		this.serversku = serversku;
	}
}

class Sku {
	private String skuname;
	private String memorytotal;
	private String phyprocessorcount;
	private String physicaldiskscount;
	private String processorcount;
	private String niccount;
	public String getSkuname() {
		return skuname;
	}
	public void setSkuname(String skuname) {
		this.skuname = skuname;
	}
	public String getMemorytotal() {
		return memorytotal;
	}
	public void setMemorytotal(String memorytotal) {
		this.memorytotal = memorytotal;
	}
	public String getPhyprocessorcount() {
		return phyprocessorcount;
	}
	public void setPhyprocessorcount(String phyprocessorcount) {
		this.phyprocessorcount = phyprocessorcount;
	}
	public String getPhysicaldiskscount() {
		return physicaldiskscount;
	}
	public void setPhysicaldiskscount(String physicaldiskscount) {
		this.physicaldiskscount = physicaldiskscount;
	}
	public String getProcessorcount() {
		return processorcount;
	}
	public void setProcessorcount(String processorcount) {
		this.processorcount = processorcount;
	}
	public String getNiccount() {
		return niccount;
	}
	public void setNiccount(String niccount) {
		this.niccount = niccount;
	}
}
