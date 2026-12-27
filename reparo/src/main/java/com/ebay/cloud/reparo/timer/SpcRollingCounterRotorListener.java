package com.ebay.cloud.reparo.timer;

import java.util.List;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.spc.SPCApi;
import com.ebay.cloud.reparo.spc.SPCApi.MonitorFilter;
import com.ebay.cloud.reparo.util.LOG;

/**
 *  notify when spc service request failure
 * @author lege
 *
 */
public class SpcRollingCounterRotorListener implements RollingCounterListener{

	private RollingCounter counter;
	private MonitorFilter filter;
	public SpcRollingCounterRotorListener(RollingCounter rollingCounter,MonitorFilter filter){
		this.counter = rollingCounter;
		this.filter = filter;
	}
	@Override
	public void process() {
		try {
			if(null != counter){
				String counterName = counter.getName();
				List<String> notifiyCounterNames = SPCApi.SPCCounter.getSpcCounterNames();
				if(notifiyCounterNames.contains(counterName)){
					postNotify();
					
				}
			}
		} catch (Exception ignore) {}
		
	}

	
	private void postNotify() {
		if(null != counter){
			Rotor rotor = counter.getRotor();
			String counterDesc = counter.getDescription();
			String counterName  = counter.getName();
			String service = counterName.split("-")[1];
			String endpoint = counterDesc.substring(counterDesc.indexOf("[")+1, counterDesc.indexOf("]"));
			long currentCount = rotor.getCurrentBucketCount();
			long previousCount = rotor.getPreviousBucketCount();
			if(previousCount < 0){
				previousCount = 0;
			}
			if(currentCount - previousCount >= PaasContext.getIntProperty("spc.monitor.notify.threshold", 5)){
				try {
					LOG.INFO(this, "current count "+currentCount+" pre count "+previousCount);
					String sample = "";
					if(null != filter){
						sample = filter.getSample();
					}
					filter.clearSample();
					EmailNotify.notifySpcRequestFailure(endpoint, service, sample,PaasContext.getProperty("spc.monitor.email", "lege@ebay.com"), null, null);
				} catch (Exception e) {
					if(null != filter){
						filter.clearSample();
					}
					LOG.ERROR(this, "send email error");
				}
			}
		}
	}
}
