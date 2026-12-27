package com.ebay.cloud.reparo.spc.common;

import org.apache.axis.encoding.Base64;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.StringEncrypter;

import scala.reflect.generic.Trees.This;

public class SmartProxy {

	protected static String CERT_PATH =  PaasContext.getHome() + PaasContext.getProperty("spc.cert.path", "WEB-INF/classes/spc/certs/reparo.stratus.ebay.com.pem");
	
	protected static String PRIVATE_KEY_PATH = PaasContext.getHome() + PaasContext.getProperty("spc.privatekey.path", "WEB-INF/classes/spc/private_keys/reparo.stratus.ebay.com.pem");
	
	protected static String CA_CERT_PATH = PaasContext.getHome() + PaasContext.getProperty("spc.ca.path","WEB-INF/classes/spc/cacert/ca.pem");
	
	protected static String KEYSTONE_TOKEN = null;
	
	protected static String IAFTOKEN = null;
	
	protected static boolean RETRY = true;
	
	public static String uncrypted(String lomIp) {
		EntityResult cmsRec = null;
		try {
			cmsRec = StateServer.getInstance().getNodeServerByLomIp(lomIp);
		} catch (Exception e) {
			LOG.ERROR(BMCSmartProxy.class, "CMS query failed.\n" + e.getMessage());
			return null;
		}
		boolean isProvisioned = false;
		if (cmsRec!=null && cmsRec.getSingle()!=null) {
			isProvisioned = true;
		}
		LOG.DEBUG(BMCSmartProxy.class, "The Asset " + lomIp + " is " + (isProvisioned?"":"not") + " provisioned.");
		String username = null, pwd = null;
		
		//CLCM-4264 Use cloudmgr for all SPC LOM operations, regardless of the asset is provisioned/not.
		username = PaasContext.getProperty("ipmi.username");
		String encrypted = PaasContext.getCachedIPMIPassword(username, lomIp);
		try {
			pwd = StringEncrypter.strDecrypt(encrypted);
		} catch (Exception e) {
			LOG.ERROR(BMCSmartProxy.class, "Decrypt failed for SPC credential.\n" + e.getMessage());
			return null;
		}
		/*if (isProvisioned) {
			username = PaasContext.getProperty("ipmi.username");
			String encrypted = PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), lomIp);
			try {
				pwd = StringEncrypter.strDecrypt(encrypted);
			} catch (Exception e) {
				LOG.ERROR(BMCSmartProxy.class, "Encrypt failed for " + encrypted + ".\n" + e.getMessage());
				return null;
			}
		} else {
			EntityResult entityRes = null;
			try {
				entityRes = StateServer.getInstance().assetOnLom(lomIp, SOURCE.CMS);
			} catch (Exception e) {
				LOG.ERROR(BMCSmartProxy.class, "CMS query failed.\n" + e.getMessage());
				return null;
			}
			if (entityRes==null || entityRes.getSingle()==null) {
				LOG.ERROR(BMCSmartProxy.class, "CMS data missing for Asset " + lomIp + ".");
				return null;
			}
			Entity entity = entityRes.getSingle();
			if (!entity.contains("manufacturer")) {
				LOG.ERROR(BMCSmartProxy.class, "Manufacturer data missing for Asset " + lomIp + ".");
				return null;
			}
			String manufacturer = entity.get("manufacturer");
			if (manufacturer!=null && !manufacturer.isEmpty()) {
				username = PaasContext.getProperty("ipmi.factory." + manufacturer.toLowerCase().trim() + ".username");
				String encrypted = PaasContext.getProperty("ipmi.factory." + manufacturer.toLowerCase().trim() + ".password");
				try {
					pwd = StringEncrypter.strDecrypt(encrypted);
				} catch (Exception e) {
					LOG.ERROR(BMCSmartProxy.class, "Decrypt failed for " + encrypted + ".\n" + e.getMessage());
					return null;
				}
			} else {
				LOG.ERROR(BMCSmartProxy.class, "Manufacturer data missing for Asset " + lomIp + ".");
				return null;
			}
		}*/
		LOG.DEBUG(BMCSmartProxy.class, "User Name for " + lomIp + " is " + username + ".");
		String input = username + ":" + pwd;
		return input;
	}
	
	/**
	 * find username/pwd by different manufactor
	 * @param lomIp
	 * @return
	 */
	protected static String auth(String lomIp) {
		String uncrypt = uncrypted(lomIp);
		if (uncrypt==null || uncrypt.isEmpty()) {
			LOG.DEBUG(SmartProxy.class, "auth for default ipmi post provision user :"+PaasContext.getProperty("ipmi.post.provision.username"));
			uncrypt =  PaasContext.getProperty("ipmi.post.provision.username")+":"+PaasContext.getProperty("ipmi.post.provision.password");
		}
		if(StringUtils.isBlank(uncrypt))
			return null;
		
		String auth = Base64.encode(uncrypt.getBytes());
		return "Basic "+ auth;
	}
	
}