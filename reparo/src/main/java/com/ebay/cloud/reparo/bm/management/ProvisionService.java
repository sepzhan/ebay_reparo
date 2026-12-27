package com.ebay.cloud.reparo.bm.management;

public interface ProvisionService {
	
	public void createServer(PerformRequest request,PerformResponse response);
	public void deleteServer(PerformRequest request,PerformResponse response);
	public void rebootServer(PerformRequest request,PerformResponse response);
	public void shrinkPool(PerformRequest request,PerformResponse response);
	public void reimageServer(PerformRequest request,PerformResponse response);
	public void serverStatus(PerformRequest request,PerformResponse response);

}
