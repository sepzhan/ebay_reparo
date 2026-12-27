package com.ebay.cloud.reparo.jobs.vm.down;

import java.io.Closeable;
import java.util.HashMap;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.jclouds.ContextBuilder;
import org.jclouds.openstack.keystone.v2_0.KeystoneApi;
import org.jclouds.openstack.keystone.v2_0.domain.User;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.EmailClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.PropertyExpander;
@Deprecated
public class VmRemediationNotificationUtils {
	
//	public static boolean sendEmail(Topic topic, String vmIp, String userId, String az, String vmUuid, String downReason, String remediationAction) {
//		String template = PaasContext.getProperty("remediation.vm.email.template." + topic.getName());
//		if (StringUtils.isBlank(template)) {
//			LOG.ERROR(VmRemediationNotificationUtils.class, "Template for Vm Remediation is null.");
//		}
//		String subject = PaasContext.getProperty("remediation.vm.email.subject");
//		if (StringUtils.isBlank(subject)) {
//			LOG.ERROR(VmRemediationNotificationUtils.class, "Subject for Vm Remediation is null.");
//		}
//		if (StringUtils.isBlank(userId)) {
//			LOG.ERROR(VmRemediationNotificationUtils.class, "userId missing for Vm Remediation.");
//		}
//		String contact = getUserInfo(userId);
//		if (StringUtils.isBlank(contact)) {
//			LOG.ERROR(VmRemediationNotificationUtils.class, "user contact information missing for Vm Remediation.");
//		}
//		if (!contact.contains("@")) {
//			 contact = contact+"@ebay.com";
//		 }
//		Map<String, String> properties = new HashMap<String, String>();
//		properties.put("fqdn", " ");
//		properties.put("ipaddress", vmIp);
//		properties.put("uuid", vmUuid);
//		properties.put("region", az);
//		properties.put("reason", downReason);
//		properties.put("action", remediationAction);
//		EmailClient client = EmailClient.getInstance();
//		try {
//			boolean isSuccessful = client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), contact, null, null);
//			return isSuccessful;
//		} catch (Exception e) {
//			LOG.ERROR(VmRemediationNotificationUtils.class, e, "Email sending failed.");
//			return false;
//		}
//	}
//	
//	private static String getUserInfo(String userId) {
//		String keystoneEndpoint = PaasContext.getProperty("keystone.url", "https://os-identity.vip.ebayc3.com/v2.0");
//		String userName = PaasContext.getProperty("nova.auth.username");
//		String password = PaasContext.getProperty("nova.auth.password");
//		String tenant = PaasContext.getProperty("nova.auth.tenantname");
//		String identity  = String.format("%s:%s", tenant, userName);
//		KeystoneApi ksApi = ContextBuilder.newBuilder("openstack-keystone").endpoint(keystoneEndpoint).credentials(identity, password).buildApi(KeystoneApi.class);
//		User user = ksApi.getUserApi().get().get(userId);
//		close(ksApi);
//		return StringUtils.isBlank(user.getEmail()) ? user.getName() : user.getEmail();
//	}
//	
//	private static void close(Closeable something) {
//		if(something == null) {
//			return;
//		}
//		try {
//			something.close();
//		} catch (Exception x) {
//			LOG.ERROR(VmRemediationNotificationUtils.class, x, "Failed closing " + something);
//		}
//	}
	
}
