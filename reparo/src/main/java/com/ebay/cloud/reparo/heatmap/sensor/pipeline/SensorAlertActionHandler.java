package com.ebay.cloud.reparo.heatmap.sensor.pipeline;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import com.ebay.cloud.reparo.heatmap.pipeline.AlertHandler;
import com.ebay.cloud.reparo.heatmap.pipeline.AlertHandlerChain;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert.FAULTY_TYPE;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert.FaultyAlert;
import com.ebay.cloud.reparo.heatmap.sensor.SENSOR;
import com.ebay.cloud.reparo.payload.DBStorageManager;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.content.editor.StringUtils;

public class SensorAlertActionHandler implements AlertHandler{

	private static final String INFO = "sensor alert handler - record and notify involved teams if  faulty alerts detected";
	@Override
	public void invoke(EventAlert eventAlert, AlertHandlerChain chain, boolean update) throws Exception {
		if (eventAlert.isFault()) {
			List<FaultyAlert> faultyAlerts = new ArrayList<>();
			faultyAlerts.addAll(eventAlert.getFaultyAlerts());
			if (faultyAlerts.isEmpty()) {
				eventAlert.setFaultyType(FAULTY_TYPE.CHASSIS_ERROR);
			} else {
				Iterator<FaultyAlert> iterator = eventAlert.getFaultyAlerts().iterator();
				while (iterator.hasNext()) {
					FaultyAlert faultyAlert = iterator.next();
					boolean remove = true;
					List<FAULTY_TYPE> faultyTypes = faultyAlert.getFaultyTypeList();
					if (faultyTypes.contains(FAULTY_TYPE.SENSOR_STATUS_ERROR)) {
						if (faultyTypes.contains(FAULTY_TYPE.CHASSIS_ERROR)
								|| StringUtils.equalsIgnoreCase(faultyAlert.getFaultySubType(),SENSOR.PSU.getName()) || faultyTypes.contains(FAULTY_TYPE.SEL_ERROR) || StringUtils.equalsIgnoreCase(faultyAlert.getFaultySubType(),SENSOR.BATTERY.getName())) {
							remove = false;
							LOG.INFO(this, "faulty sensor alert found " + eventAlert.getTarget() + " with "
									+ faultyAlert.getFaultyTypes());
						}
					}
					if (remove) {
						iterator.remove();
					}
				}
				if(eventAlert.getFaultyAlerts().isEmpty()){
					LOG.INFO(this, "no valid faulty alerts exist for asset "+eventAlert.getTarget());
					eventAlert.setFault(false);
				}
			}
			StorageManager faultyStorage = StorageFactory.createStorageManager();
			if(update && faultyStorage instanceof DBStorageManager) {
				((DBStorageManager)faultyStorage).refreshAssetFaultEvent(eventAlert);
			}else {
				faultyStorage.addAssetFaultEvent(eventAlert);
			}
		}
		chain.invoke(eventAlert, update);
	}

	@Override
	public String getInfo() {
		return INFO;
	}

}
