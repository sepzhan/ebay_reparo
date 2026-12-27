package com.ebay.cloud.reparo.jobs.vm.down;

import java.io.Closeable;
import java.util.HashMap;
import java.util.Map;

import org.jclouds.ContextBuilder;
import org.jclouds.openstack.keystone.v2_0.KeystoneApi;
import org.jclouds.openstack.keystone.v2_0.domain.User;
import org.tuckey.web.filters.urlrewrite.utils.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.EmailClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.PropertyExpander;
@Deprecated
public class DownVmRemediationNotificationService {
	
	public static String subject = PaasContext.getProperty("remediation.vm.email.subject");
	
	public static DownVmRemediationNotificationService getInstance() {
		return new DownVmRemediationNotificationService();
	}

	private DownVmRemediationNotificationService() {
	}
	
	/**
	 * 
	 * @param detail	for the topic is VM_CANNOTFIX_NOTIFICATION
	 * @param topic
	 * @param userId
	 * @param vmIp
	 * @param vmUuid
	 * @param az
	 * @param action
	 * @return
	 * @throws Exception
	 */
	public boolean sendEmail(String detail, Topic topic, String userName, String vmIp, String vmUuid, String az, String action) throws Exception {
		String contact = userName;
		 if (!contact.contains("@"))
			 contact = contact + "@ebay.com";
		Map<String, String> properties = new HashMap<String, String>();
		properties.put("ipaddress", vmIp);
		properties.put("uuid", vmUuid);
		properties.put("region", az);
		properties.put("action", action);
		if (topic.equals(Topic.VM_CANNOTFIX_NOTIFICATION)) {
			properties.put("detial", detail);
		}
		EmailClient client = EmailClient.getInstance();
		String template = PaasContext.getProperty("remediation.vm.email.template." + topic.getName()+"_notification");
		String htmlmsg = null;
		try {
			String templatePath = PaasContext.getHome() + template;
			htmlmsg = PropertyExpander.expandFile(templatePath, properties);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Template getting failed for Vm Remediation notification.");
			return false;
		}
		if (StringUtils.isBlank(htmlmsg)) {
			LOG.ERROR(this, "Template getting failed for Vm Remediation notification.");
			return false;
		}
		try {
			client.sendHTML(subject, htmlmsg, contact, null, null);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Vm Remediation notification failed.");
			return false;
		}
		return true;
	}
	
}
