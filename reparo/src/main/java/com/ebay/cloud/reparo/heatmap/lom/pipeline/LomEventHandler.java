package com.ebay.cloud.reparo.heatmap.lom.pipeline;

import java.util.ArrayList;
import java.util.List;


import com.ebay.cloud.reparo.heatmap.base.Alert;
import com.ebay.cloud.reparo.heatmap.lom.LOM;
import com.ebay.cloud.reparo.heatmap.pipeline.AlertHandler;
import com.ebay.cloud.reparo.heatmap.pipeline.AlertHandlerChain;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert.FAULTY_TYPE;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;

public class LomEventHandler implements AlertHandler{

	
	private static final String INFO = "persist lom alert event such as, not pingable, not loginable,etc, that indicate lom issue";
	

	@Override
	public void invoke(EventAlert eventAlert, AlertHandlerChain chain, boolean update) throws Exception {
		if(!eventAlert.getAlerts().isEmpty()){
			eventAlert.setFault(true);
			List<Alert> alerts = new ArrayList<>(eventAlert.getAlerts());
			for(Alert alert : alerts){
				LOM errorType = LOM.parseLOM(alert.itemName());
				eventAlert.addFaultAlert(alert, errorType.getErrorMessage(), FAULTY_TYPE.LOM_ERROR);
			}
			StorageManager faultyStorage = StorageFactory.createStorageManager();
			faultyStorage.addAssetFaultEvent(eventAlert);
		}
		
		chain.invoke(eventAlert, update);
	}

	@Override
	public String getInfo() {
		return (INFO);
	}
	
}


