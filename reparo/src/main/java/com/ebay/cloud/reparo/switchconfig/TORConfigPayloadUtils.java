package com.ebay.cloud.reparo.switchconfig;

import java.util.List;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.ConfigureTORRequest;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.IndividualSwitchInfo;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateServer;

public class TORConfigPayloadUtils {

	final static String samplePayloadURL = "Please refer: https://wiki.vip.corp.ebay.com/display/CLOUD/Register+Network+Config+Ticket for sample payload";
	
	public enum DBObject {
		BUBBLE, DISTRIBUTIONSWITCH, DISTRIBUTIONPORT
	}
	
	public static boolean validatePayload(ConfigureTORRequest payload) throws InvalidPayloadException{
		
		if (payload == null)
			return false;
		
		if (payload.getSwitchInfo() == null || payload.getSwitchInfo().size() <= 0)
			throw new InvalidPayloadException("Payload does not contain switch info. "+samplePayloadURL);
		
		List<IndividualSwitchInfo> switchInfo = payload.getSwitchInfo();
		
		for (IndividualSwitchInfo switchInf : switchInfo) {
			
			if ( switchInf.getSwitchName() == null ) {
				throw new InvalidPayloadException("Payload does not contain switch name. "+samplePayloadURL);
			}
			
			if (!StringUtils.containsIgnoreCase(switchInf.getSwitchType(),PaasContext.getProperty("nas.supported.switches", "Routed ToRS L3 Switch"))) {
				throw new InvalidPayloadException(switchInf.getSwitchName()+": Unsupported switch type: "+switchInf.getSwitchType());
			}
			
			if( switchInf.getUplinkMap() == null || switchInf.getUplinkMap().size() <= 0 ) {
				throw new InvalidPayloadException(switchInf.getSwitchName()+": Payload does not contain uplink information. "+samplePayloadURL);
			}
			
			if (switchInf.getConsolePort() == null || switchInf.getConsoleSwitch() == null) {
				throw new InvalidPayloadException(switchInf.getSwitchName()+": Payload does not contain console information. "+samplePayloadURL);
			}
			
			String distribSwitch = getDistributionSwitch(switchInf);
			
			if ( distribSwitch == null ) {
				throw new InvalidPayloadException(switchInf.getSwitchName()+": Payload does not contain distribution switch. "+samplePayloadURL);
			}
			
			//if(!lookUpDB(DBObject.DISTRIBUTIONSWITCH, distribSwitch )) {
			//	throw new InvalidPayloadException(distribSwitch+": Distribution switch not found in DB");
			//}
			
		}
		return true;
	}
	
	
	public static String getDistributionSwitch(IndividualSwitchInfo switchInf) {
		
		if ( switchInf == null || switchInf.getUplinkMap() == null || switchInf.getUplinkMap().size() == 0) {
			return null;
		}
		
		return switchInf.getUplinkMap().get(0) == null ? null : switchInf.getUplinkMap().get(0).getDistributionSwitch();
	}
	
}
