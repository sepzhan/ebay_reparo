package com.ebay.cloud.reparo.heatmap.pipeline;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import com.ebay.cloud.reparo.heatmap.base.IMetricManager;


public  abstract class BaseAlertHandlerPipeline  implements AlertHandlerPipeline{
	
	private List<AlertHandler> handlers = new ArrayList<>();

	private IMetricManager metricsManager;
	
	
	@Override
	public void addAlertHandler(AlertHandler handler) {
		synchronized (handlers) {
			boolean existHandler = false;
			for(AlertHandler aHandler : handlers){
				if(aHandler == handler){
					existHandler = true;
					break;
				}
				if(aHandler instanceof IMetricManagerContained){
					((IMetricManagerContained)aHandler).setMetricManager(metricsManager);
				}
			}
			if(!existHandler){
				handlers.add(handler);
			}
		}
		
	}

	@Override
	public void removeAlertHandler(AlertHandler handler) {
		synchronized (handlers) {
			Iterator<AlertHandler> hIterator = handlers.iterator();
			while(hIterator.hasNext()){
				AlertHandler alertHandler = hIterator.next();
				if(alertHandler == handler){
					hIterator.remove();
				}
			}
		}
		
	}
	
	@Override
	public IMetricManager getMetricManager() {
		return metricsManager;
	}


	@Override
	public void setMetricManager(IMetricManager metricsManager) {
		this.metricsManager = metricsManager;
	}
	

	@Override
	public void invoke(EventAlert alert, boolean update) throws Exception{
		new SensorAlertChain().invoke(alert, update);
	}
	
	@Override
	public List<AlertHandler> getAllHandlers(){
		return handlers;
	}
	
	class SensorAlertChain implements AlertHandlerChain{

		int handlerSize = handlers.size();
		int  cur = -1;
		
		@Override
		public void invoke(EventAlert eventAlert, boolean update) throws Exception{
			cur ++;
			if(cur < handlerSize){
				AlertHandler handler = handlers.get(cur);
				handler.invoke(eventAlert, this, update);
			}
		}
	}
}
