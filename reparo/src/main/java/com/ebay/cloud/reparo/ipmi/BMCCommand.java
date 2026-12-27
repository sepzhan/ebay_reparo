package com.ebay.cloud.reparo.ipmi;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.ipmi.BMC.BMCFade;

public class BMCCommand {

	protected final BMCFade bmFade;
	
	public BMCCommand nextCommand;
	
	public BMCCommand(BMCFade fade) {
		this.bmFade = fade;
	}
	
	public String buildCommand() {
		String duser = PaasContext.getProperty("ipmi.username");
		boolean autoretry = PaasContext.getBooleanProperty("heatmap.ipmi.password.autoretry", false);
		String dpwd = (String) CacheManager.getInstance().get("ipmi.username."+duser);
		if(StringUtils.isBlank(dpwd) || autoretry) {
			dpwd = PaasContext.getLatestIPMIPassword(PaasContext.getProperty("ipmi.username"), bmFade.getLomIp());
			//dpwd = PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), bmFade.getLomIp());
		}
		return buildCommand(duser,dpwd,bmFade.getLomIp());
	}
	
	public  String buildCommand(String user,String pwd, String ip) {
		return "";
	}
	
	
	public static final class BmcFWVersionCommand extends BMCCommand {

		public BmcFWVersionCommand(BMCFade fade) {
			super(fade);
		}

		@Override
		public String buildCommand(String user,String pwd,String m_ospip) {
			
	    	return String.format("timeout 10 ../ipmitool -I lanplus  -U %s  -P '%s'  -H %s  bmc info | grep 'Firmware Revision' | awk -F':' '{print $2}'", user,pwd,m_ospip);
		}
	}

	public static final class BMCSelCheckCommand extends BMCCommand {

		public BMCSelCheckCommand(BMCFade fade) {
			super(fade);
		}
		@Override
		public String buildCommand(String user,String pwd,String m_ospip) {
			String sellogCommand = "";
			if(PaasContext.isProduction()){
				sellogCommand = String.format("timeout 600 ../ipmitool -I lanplus -N 5 -U %s  -P '%s'  -H %s  sel elist", user,pwd,m_ospip);
			}else{
				sellogCommand = String.format("../ipmitool -I lanplus  -U %s  -P '%s'  -H %s  sel elist", user,pwd,m_ospip);
			}
			return sellogCommand;
		}
	}
	public static final class BmcSelTimeCheckCommand extends BMCCommand {

		public BmcSelTimeCheckCommand(BMCFade fade) {
			super(fade);
		}

		@Override
		public String buildCommand(String user,String pwd,String ip) {
			return String.format("timeout 10 ../ipmitool -I lanplus  -U %s  -P '%s'  -H %s  sel time get", user,pwd,ip);
		}
	}
	
	public static final class BmcMacCheckCommand extends BMCCommand {

		public BmcMacCheckCommand(BMCFade fade) {
			super(fade);
		}

		@Override
		public String buildCommand(String user,String pwd,String ip) {
			return String.format("timeout 10 ../ipmitool -I lanplus -H  %s lan print 1 -U %s  -P '%s'  | grep -i 'Mac Address'", ip, user, pwd);
		}
		
	}
	
	public static final class BMCSensorItemCheckCommand extends BMCCommand {
		private final  String sensorItem;
		public BMCSensorItemCheckCommand(BMCFade fade, String sensorItem) {
			super(fade);
			this.sensorItem = sensorItem;
		}
		
		@Override
		public String buildCommand(String user,String pwd,String ip) {
			if(PaasContext.isDev()) {
				if(StringUtils.equals(sensorItem,"battery")) {
					return String.format("timeout 15 ipmitool -N 5 -I lanplus -H  %s  -U %s  -P '%s'  sdr elist |grep 'CMOS Battery\\|VBAT\\|Volt_P3V_BAT\\|VOL_BATTERY\\|P3V_BAT\\|RTC_BAT' ", ip, user, pwd);
				}else {
					return String.format("timeout 15 ipmitool -N 5 -I lanplus -H  %s  -U %s  -P '%s'  sdr type %s", ip, user, pwd, sensorItem);
				}
    		}
			if(StringUtils.equals(sensorItem,"battery")) {
				return String.format("timeout 15 ../ipmitool -N 5 -I lanplus -H  %s  -U %s  -P '%s'  sdr elist |grep 'CMOS Battery\\|VBAT\\|Volt_P3V_BAT\\|VOL_BATTERY\\|P3V_BAT\\|RTC_BAT' ", ip, user, pwd);
			}
			return String.format("timeout 15 ../ipmitool -N 5 -I lanplus -H  %s  -U %s  -P '%s'  sdr type %s", ip, user, pwd, sensorItem);
		}
	}
}

