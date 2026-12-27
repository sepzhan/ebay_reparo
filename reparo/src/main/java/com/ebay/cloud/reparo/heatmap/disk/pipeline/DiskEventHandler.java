package com.ebay.cloud.reparo.heatmap.disk.pipeline;


import com.ebay.cloud.reparo.heatmap.base.Alert;
import com.ebay.cloud.reparo.heatmap.disk.DiskAlert;
import com.ebay.cloud.reparo.heatmap.pipeline.AlertHandler;
import com.ebay.cloud.reparo.heatmap.pipeline.AlertHandlerChain;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert.FAULTY_TYPE;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.util.LOG;

public class DiskEventHandler implements AlertHandler{

	
	private static final String INFO = "treat disk alert to be disk faulty event directly";
	
	@Override
	public void invoke(EventAlert eventAlert, AlertHandlerChain chain, boolean update) throws Exception {
		LOG.INFO(this, "start to add disk alert for asset "+eventAlert.getTarget());
		if(!eventAlert.getAlerts().isEmpty()){
			eventAlert.setFault(true);
			for(Alert alert : eventAlert.getAlerts()){
				DiskAlert diskAlert = (DiskAlert)alert;
				FAULTY_TYPE faType  = FAULTY_TYPE.DISK_ERROR;
				eventAlert.addFaultAlert(diskAlert, diskAlert.getFaultyMsg(), faType);
			}
			StorageManager faultyStorage = StorageFactory.createStorageManager();
			if(faultyStorage.addAssetFaultEvent(eventAlert)){
				LOG.INFO(this, "added faulty disk alert for asset "+eventAlert.getTarget());
			}
			
		}
		chain.invoke(eventAlert, update);
	}

	@Override
	public String getInfo() {
		return INFO;
	}

}
