package com.ebay.cloud.reparo.jobs;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.sf.json.JSONObject;

import org.apache.axis2.transport.mail.EMailSender;
import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.time.DurationFormatUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.heatmap.base.MetricConstants;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.EmailClient;
import com.ebay.cloud.reparo.util.EmailNotifyUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.PropertyExpander;

public class EmailNotify
{
    // Cleanup all task status' and send email notification if configured
    public static void notify(JobContext ctx, JobStatusEnum jobStatus) {

        if (!PaasContext.getBooleanProperty("ctx.mail.enable", false) || 
            ((jobStatus != JobStatusEnum.ERROR) && PaasContext.getBooleanProperty("ctx.mail.error.only", true))) {
            return;
        }

        try {
            final JSONObject jsonInput = ctx.getJsonInput();
            final JSONObject jsonResult = ctx.getJsonResult();

            String template;
            String emailNotify = "";
            if (jobStatus == JobStatusEnum.ERROR) {
                template = PaasContext.getProperty("ctx.mail.notify.error.template");
                emailNotify = getEmail(ctx, jsonInput, jsonResult);
            } else if (jobStatus == JobStatusEnum.CANCELLED) {
                template = PaasContext.getProperty("ctx.mail.notify.cancelled.template");
                if (jsonInput.containsKey(JobConstants.EMAIL_NOTIFY)) {
                    emailNotify = jsonInput.getString(JobConstants.EMAIL_NOTIFY);
                }
            } else {
                template = PaasContext.getProperty("ctx.mail.notify.completed.template");
                if (jsonInput.containsKey(JobConstants.EMAIL_NOTIFY)) {
                    emailNotify = jsonInput.getString(JobConstants.EMAIL_NOTIFY);
                }
            }

            if (StringUtils.isBlank(emailNotify)) {
                return;
            }

            Map<String, String> properties = setup(ctx, jsonInput, jsonResult);

            String jobname = JobUtil.getJobName(ctx.getJobId().toString());
            String subject = jobname + " " + jobStatus.toString() + " - Service: " +
                jsonInput.getString(JobConstants.ID);

            properties.put("subject", subject);
            properties.put("jobname", jobname);
            EmailClient client = EmailClient.getInstance();
            client.sendHTML(subject,
                PropertyExpander.expandFile(PaasContext.getHome() + template, properties),
                emailNotify, null, null);
        } catch (Exception e) {
            LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
        }
    }
    
    // Generic email notification to remediation dl.
    public static void genericEmailNotifyToReparoDL(JobContext ctx, JobStatusEnum jobStatus) {
    	try {
    		final JSONObject jsonInput = ctx.getJsonInput();
    		final JSONObject jsonResult = ctx.getJsonResult();

    		final String owner = ctx.getJobStateData().getOwner();
    		if (!owner.equalsIgnoreCase("anonymous")) {
    			return;
    		}

    		String template;
    		String emailNotify = PaasContext.getProperty("ctx.mail.from", "DL-eBay-Cloud-Remediation@ebay.com");
    		if (jobStatus == JobStatusEnum.ERROR) {
    			template = PaasContext.getProperty("ctx.mail.notify.error.template");
    			emailNotify = getEmail(ctx, jsonInput, jsonResult);
    		} else if (jobStatus == JobStatusEnum.CANCELLED) {
    			template = PaasContext.getProperty("ctx.mail.notify.cancelled.template");
    			if (jsonInput.containsKey(JobConstants.EMAIL_NOTIFY)) {
    				emailNotify = jsonInput.getString(JobConstants.EMAIL_NOTIFY);
    			}
    		} else {
    			template = PaasContext.getProperty("ctx.mail.notify.completed.template");
    			if (jsonInput.containsKey(JobConstants.EMAIL_NOTIFY)) {
    				emailNotify = jsonInput.getString(JobConstants.EMAIL_NOTIFY);
    			}
    		}

    		if (StringUtils.isBlank(emailNotify)) {
    			return;
    		}

    		Map<String, String> properties = setup(ctx, jsonInput, jsonResult);

    		String jobname = JobUtil.getJobName(ctx.getJobId().toString());
    		String subject = jobname + " " + jobStatus.toString() + " - Service: " +
    			jsonInput.getString(JobConstants.ID);

    		properties.put("subject", subject);
    		properties.put("jobname", jobname);
    		EmailClient client = EmailClient.getInstance();
    		client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties),
    			emailNotify, null, null);
    	} catch (Exception e) {
    		LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton to remediation dl.");
    	}
    }
    
    public static void notifySunset(final String appserviceid, final String appsvcname, 
            final String reparosvcid, final String emailNotify, final String reason) {
        
        String template = PaasContext.getProperty("ctx.mail.notify.sunset.template");
        if (StringUtils.isBlank(emailNotify)) {
            return;
        }
        try {
            String subject = "SUNSET of "+appsvcname;        
            Map<String, String> properties = new HashMap<String, String>();
            int sunsetDuration = PaasContext.getIntProperty("ctx.sunset.duration.days", 14);
            properties.put("sunsetdays", Integer.toString(sunsetDuration));
            properties.put("appName", appsvcname);
            properties.put(JobConstants.REASON, reason);
            properties.put("reparoappsvcid", reparosvcid);
            properties.put("subject", "Decommissioning your app:"+appsvcname);
            properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

            EmailClient client = EmailClient.getInstance();
            client.sendHTML(subject,
                PropertyExpander.expandFile(PaasContext.getHome() + template, properties),
                emailNotify, null, null);
        } catch (Exception e) {
            LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
        }
    }
    
    public static void notifyReclamation(final String fqdn, final String ip, final String emailNotify, final String reason) throws Exception {
        
    	String template = null;
    	 String subject = null;
    	if (StringUtils.isNotBlank(reason)){
    		if (StringUtils.containsIgnoreCase(reason, "Initial Warning")){
        		template = PaasContext.getProperty("ctx.mail.notify.reclaimwarning.template");
        	} else if (StringUtils.containsIgnoreCase(reason, "VM Shutdown")) {
        		template = PaasContext.getProperty("ctx.mail.notify.reclaimshutdown.template");
        	} else if (StringUtils.containsIgnoreCase(reason, "VM Deletion"))  {
        		template = PaasContext.getProperty("ctx.mail.notify.reclaimdelete.template");
        	}
    	} 
         
        if (StringUtils.isBlank(emailNotify) || StringUtils.isBlank(template)) {
            throw new Exception("Failed notifying users msg or email address not found");
        }
        try {
            subject = "VM Reclamation notification for "+fqdn;        
            Map<String, String> properties = new HashMap<String, String>();
            properties.put("fqdn", fqdn);
            properties.put("ipaddress", ip);
            properties.put("subject", subject);
            properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

            EmailClient client = EmailClient.getInstance();
            client.sendHTML(subject,
                PropertyExpander.expandFile(PaasContext.getHome() + template, properties),
                emailNotify, null, null);
        } catch (Exception e) {
            LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
        }
    }
    
public static void notifyUnpingableC3VM(final String fqdn, final String ip, final String uuid, final String emailNotify, final String action, final String reason) throws Exception {
        
    	String template = null;
    	 String subject = null;
    	if (StringUtils.isNotBlank(action)){
    		if (StringUtils.containsIgnoreCase(action, "Initial Warning")){
        		template = PaasContext.getProperty("ctx.mail.notify.unpingableWarning.template");
        	} else if (StringUtils.containsIgnoreCase(action, "VM Shutdown")) {
        		template = PaasContext.getProperty("ctx.mail.notify.unpingableShutdown.template");
        	} else if (StringUtils.containsIgnoreCase(action, "VM Deletion"))  {
        		template = PaasContext.getProperty("ctx.mail.notify.unpingableDelete.template");
        	}
    	} 
         
        if (StringUtils.isBlank(emailNotify) || StringUtils.isBlank(template)) {
            throw new Exception("Failed notifying users msg or email address not found");
        }
        try {
            subject = "Unreachable C3 VM notification for "+fqdn;        
            Map<String, String> properties = new HashMap<String, String>();
            properties.put("fqdn", fqdn);
            properties.put("ipaddress", ip);
            properties.put("reason", reason);
            properties.put("uuid", uuid);
            properties.put("subject", subject);
            properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

            EmailClient client = EmailClient.getInstance();
            client.sendHTML(subject,
                PropertyExpander.expandFile(PaasContext.getHome() + template, properties),
                emailNotify, null, null);
        } catch (Exception e) {
            LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
        }
    }

	public static void notifyByTemplate(String tplPath, String subject, 
			Map<String, String> properties, String emailNotify, String cc) throws Exception {
		
		try {
			
			if (StringUtils.isBlank(emailNotify)) {
				throw new Exception("Missing information emailNotify");
			}
	
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));
	
			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject,
					PropertyExpander.expandFile(PaasContext.getHome() + tplPath, properties),
					emailNotify, cc, null);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}
	
	}

	public static void notifyVMEvacuate(String fqdn, String ip, String uuid, String appName, String region, String emailNotify, String cc) throws Exception {

		if (PaasContext.getBooleanProperty("fixC3Hypervisor.emailSelf", false)) {
			emailNotify = "DL-eBay-Cloud-Remediation@corp.ebay.com";
		}

		String template = PaasContext.getProperty("ctx.mail.notify.vm.evacuate.template");
		String subject = "C3 VM Evacuate Notification";

		try {
			// To avoid raise error in evacuate process.
			// If find useless parameters.
			// return & no email will send out.
			if (StringUtils.isBlank(fqdn) || StringUtils.isBlank(ip) || StringUtils.isBlank(uuid) || StringUtils.isBlank(emailNotify)) {
				LOG.DEBUG(EmailNotify.class, "fqdn = " + fqdn + ",ip = " + ip + ",uuid =" + uuid + ",email = " + emailNotify);
				return;
			}
			if (StringUtils.isBlank(appName)) {
				appName = "RBDBackend.VM";
			}

			Map<String, String> properties = new HashMap<String, String>();
			properties.put("fqdn", fqdn);
			properties.put("ipaddress", ip);
			properties.put("appName", appName);
			properties.put("subject", subject);
			properties.put("uuid", uuid);
			properties.put("region", region);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject,
					PropertyExpander.expandFile(PaasContext.getHome() + template, properties),
					emailNotify, cc, null);
		} catch (Exception e) {
			// when send out email meet error.
			// just return, otherwise will break evacuate process.
			LOG.INFO(EmailNotify.class, e, "Failure sending email notificaiton." + e.getMessage());
		}

	}

	public static void notifyVMEvacuateFailure(String fqdn, String ip, String uuid, String appName, String region, String emailNotify, String cc) throws Exception {

		if (PaasContext.getBooleanProperty("fixC3Hypervisor.emailSelf", false)) {
			emailNotify = "DL-eBay-Cloud-Remediation@corp.ebay.com";
		}

		String template = PaasContext.getProperty("ctx.mail.notify.vm.evacuate.failure.template");
		String subject = "C3 VM Evacuate Failure Notification";

		try {
			// To avoid raise error in evacuate process.
			// If find useless parameters.
			// return & no email will send out.
			if (StringUtils.isBlank(fqdn) || StringUtils.isBlank(ip) || StringUtils.isBlank(uuid) || StringUtils.isBlank(emailNotify)) {
				LOG.DEBUG(EmailNotify.class, "fqdn = " + fqdn + ",ip = " + ip + ",uuid =" + uuid + ",email = " + emailNotify);
				return;
			}
			if (StringUtils.isBlank(appName)) {
				appName = "RBDBackend.VM";
			}

			Map<String, String> properties = new HashMap<String, String>();
			properties.put("fqdn", fqdn);
			properties.put("ipaddress", ip);
			properties.put("appName", appName);
			properties.put("subject", subject);
			properties.put("uuid", uuid);
			properties.put("region", region);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject,
					PropertyExpander.expandFile(PaasContext.getHome() + template, properties),
					emailNotify, cc, null);
		} catch (Exception e) {
			// when send out email meet error.
			// just return, otherwise will break evacuate process.
			LOG.INFO(EmailNotify.class, e, "Failure sending email notificaiton.");
		}
	}

	public static void notifyVMEvacuateSuccess(String fqdn, String ip, String uuid, String appName, String region, String emailNotify, String cc) throws Exception {

		if (PaasContext.getBooleanProperty("fixC3Hypervisor.emailSelf", false)) {
			emailNotify = "DL-eBay-Cloud-Remediation@corp.ebay.com";
		}

		String template = PaasContext.getProperty("ctx.mail.notify.vm.evacuate.success.template");
		String subject = "C3 VM Evacuate Success Notification";

		try {
			// To avoid raise error in evacuate process.
			// If find useless parameters.
			// return & no email will send out.
			if (StringUtils.isBlank(fqdn) || StringUtils.isBlank(ip) || StringUtils.isBlank(uuid) || StringUtils.isBlank(emailNotify)) {
				LOG.DEBUG(EmailNotify.class, "fqdn = " + fqdn + ",ip = " + ip + ",uuid =" + uuid + ",email = " + emailNotify);
				return;
			}

			if (StringUtils.isBlank(appName)) {
				appName = "RBDBackend.VM";
			}

			Map<String, String> properties = new HashMap<String, String>();
			properties.put("fqdn", fqdn);
			properties.put("ipaddress", ip);
			properties.put("appName", appName);
			properties.put("subject", subject);
			properties.put("uuid", uuid);
			properties.put("region", region);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject,
					PropertyExpander.expandFile(PaasContext.getHome() + template, properties),
					emailNotify, cc, null);
		} catch (Exception e) {
			LOG.INFO(EmailNotify.class, e, "Failure sending email notificaiton.");
		}
	}

	public static void notifyVMDown(String fqdn, String ip, String uuid, String appName, String region, String emailNotify, String cc,String bcc) throws Exception {
		
		if (PaasContext.getBooleanProperty("fixC3Hypervisor.emailSelf", false)) {
			emailNotify = "DL-eBay-Cloud-Remediation@corp.ebay.com";
		}
		
		String template =  PaasContext.getProperty("ctx.mail.notify.vmdown.template");
		String subject = "C3 VM Failure Notification";
		

		try {
			
			if (StringUtils.isBlank(emailNotify) || StringUtils.isBlank(uuid) || StringUtils.isBlank(fqdn) || StringUtils.isBlank(ip)) {
				throw new Exception("Missing information emailNotify/uuid/fqdn/ip");
			}

			Map<String, String> properties = new HashMap<String, String>();
			properties.put("fqdn", fqdn);
			properties.put("ipaddress", ip);
			properties.put("appName", appName);
			properties.put("subject", subject);
			properties.put("uuid", uuid);
			properties.put("region", region);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject,
					PropertyExpander.expandFile(PaasContext.getHome() + template, properties),
					emailNotify, cc, bcc);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}

	}
	
	public static void notifyC3HVPatchingStatus(String fqdn, String ip, String emailTo, String bcc, String subject, 
			String description, String reason) throws Exception {
		
		String template =  PaasContext.getProperty("ctx.mail.notify.c3hvstatus.template");
		
		try {
			
			if (StringUtils.isBlank(emailTo) || StringUtils.isBlank(fqdn) || StringUtils.isBlank(ip)) {
				throw new Exception("Missing information emailTo/fqdn/ip");
			}

			Map<String, String> properties = new HashMap<String, String>();
			properties.put("fqdn", fqdn);
			properties.put("ipaddress", ip);
			properties.put("subject", subject);
			properties.put("description", description);
			properties.put("reason", reason);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties),
					emailTo, null, bcc);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}

	}
	
	public static void notifyBMMaintenanceStatus(String target, String rr, String emailTo, String bcc, String subject,
			String description, String reason) throws Exception {

		String template = PaasContext.getProperty("ctx.mail.notify.bmmaintenance.template");

		try {

			if (StringUtils.isBlank(emailTo) || StringUtils.isBlank(target)) {
				throw new Exception("Missing information emailTo/fqdn/ip");
			}

			Map<String, String> properties = new HashMap<String, String>();
			properties.put("target", target);
			properties.put("rr", rr);
			properties.put("subject", subject);
			properties.put("description", description);
			properties.put("reason", reason);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), emailTo,
					null, bcc);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users, target or email address not found");
		}

	}
	
	public static void requestRunApproval(String profileid, String profileName, String emailTo, String cc, String subject, String description)
			throws Exception {

		String template = PaasContext.getProperty("ctx.mail.notify.run.approval.template");
		try {
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("subject", subject);
			properties.put("description", description);
			properties.put("id", profileid);
			properties.put("name", profileName);
			properties.put("user", cc);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), emailTo, cc, cc);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notification for PAF profile appproval: " + profileid);
			//throw new Exception("Failed notifying users msg or email address not found");
		}

	}
	
	public static void notifyMafJobid(String subject, String description, String emailTo, String cc)
			throws Exception {

		String template = PaasContext.getProperty("ctx.mail.maf.notify.maintenance.jobid.template");
		try {
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("subject", subject);
			properties.put("description", description);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), emailTo, cc, cc);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying user or email address not found");
		}

	}
	
	public static void notifyCanceledMafJob(String subject, String description, String emailTo, String cc, String bcc)
			throws Exception {

		String template = PaasContext.getProperty("ctx.mail.maf.notify.maintenance.cancel.template");
		try {
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("subject", subject);
			properties.put("description", description);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), emailTo, cc, bcc);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending MAF job canceled notificaiton.");
			//throw new Exception("Failed notifying user");
		}
	}
	
	public static void notifyFailedHmsCanceledMafJob(String subject, String description, List<Entity> hms, String emailTo, String cc, 
			String bcc) throws Exception {

		String template = PaasContext.getProperty("ctx.mail.maf.notify.failed.hms.cancel.template");
		
		try {
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("subject", subject);
			properties.put("description", description);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));
			
			StringBuffer hmlist = new StringBuffer();
			hmlist.append("<table border=\"1\" cellpadding=\"2\" cellspacing=\"2\">");
			hmlist.append("<tr>");
			hmlist.append("<th>Health Monitor</th>");
			hmlist.append("<th>Cluster</th>");
			hmlist.append("<th>Namespace</th>");
			hmlist.append("<th>Additional Info</th>");
			hmlist.append("<th>Point Of Contact</th>");
			hmlist.append("</tr>");
			for (Entity hm : hms) {
				hmlist.append("<tr>");
				hmlist.append("<td>").append(hm.get("hmname")).append("</td>");
				hmlist.append("<td>").append(hm.get("cluster")).append("</td>");
				hmlist.append("<td>").append(hm.get("namespace")).append("</td>");
				hmlist.append("<td>").append(hm.get("additionalInfo")).append("</td>");
				hmlist.append("<td>").append(hm.get("pointOfContact")).append("</td>");
				hmlist.append("</tr>");
			}
			hmlist.append("</table>");		
			properties.put("hms", hmlist.toString());

			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), emailTo, cc, bcc);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}
	}
	
	public static void notifyFailedDbSwitchover(String subject, String description, List<Entity> pods, String emailTo, String cc, 
			String bcc) throws Exception {

		String template = PaasContext.getProperty("ctx.mail.maf.notify.failed.hms.cancel.template");
		
		try {
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("subject", subject);
			properties.put("description", description);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));
			
			StringBuffer podlist = new StringBuffer();
			podlist.append("<table border=\"1\" cellpadding=\"2\" cellspacing=\"2\">");
			podlist.append("<tr>");
			podlist.append("<th>Pod Name</th>");
			podlist.append("<th>Namespace</th>");
			podlist.append("<th>ADB Name</th>");
			podlist.append("</tr>");
			for (Entity pod : pods) {
				podlist.append("<tr>");
				podlist.append("<td>").append(pod.get("podname")).append("</td>");
				podlist.append("<td>").append(pod.get("namespace")).append("</td>");
				podlist.append("<td>").append(pod.get("adbname")).append("</td>");
				podlist.append("</tr>");
			}
			podlist.append("</table>");		
			properties.put("hms", podlist.toString());

			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), emailTo, cc, bcc);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}
	}
	
	public static void notifyHadoopRecomFailure(String subject, String description, String emailTo, String cc)
			throws Exception {

		String template = PaasContext.getProperty("ctx.mail.maf.notify.recom.failure.template");
		try {
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("subject", subject);
			properties.put("description", description);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), emailTo, cc, null);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending MAF hadoop recom failure notificaiton.");
			//throw new Exception("Failed notifying user");
		}

	}
	
	public static void notifyNudataMarkupFailure(String subject, String description, String emailTo, String cc)
			throws Exception {

		String template = PaasContext.getProperty("ctx.mail.maf.notify.markup.failure.template");
		try {
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("subject", subject);
			properties.put("description", description);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), emailTo, cc, null);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending MAF nudata markup failure notification.");
		}

	}
	
	public static void notifyJobCancel(String jobid, String profileid, String profileName, String emailTo, String cc, String subject, String description)
			throws Exception {

		String template = PaasContext.getProperty("ctx.mail.notify.run.cancel.template");
		try {
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("subject", subject);
			properties.put("description", description);
			properties.put("jid", jobid);
			properties.put("pid", profileid);
			properties.put("pname", profileName);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), emailTo, cc, cc);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}

	}
	
	//C3
	public static void notifyUnhealthyPool(String maintType, String subtype, String id, List<Entity> pools, String emailTo, String bcc, String subject, 
			String start, String end, String duration, String contact) throws Exception {

		String template = PaasContext.getProperty("ctx.mail.maf.notify.unhealthy.pool.template");		
		String[] tolist = emailTo.split("[\\s,]+");
		StringBuffer membersBuf = new StringBuffer();
		for (String user : tolist) {
			if (user.indexOf("@") < 0) {
				membersBuf.append(user).append(PaasContext.getProperty("ctx.mail.signature")).append(",");
			} else {
				membersBuf.append(user).append(",");
			}
		}
		String finalTo = membersBuf.substring(0, membersBuf.length()-1);
		
		try {
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("maintType", maintType);
			properties.put("subtype", subtype);
			properties.put("id", id);
			properties.put("subject", subject);
			
			StringBuffer vmlist = new StringBuffer();
			vmlist.append("<table border=\"1\" cellpadding=\"2\" cellspacing=\"2\">");
			vmlist.append("<tr>");
			vmlist.append("<th>Application Service</th>");
			vmlist.append("<th>Targeted VMs</th>");
			vmlist.append("<th>Intended Maintenance Start</th>");
			vmlist.append("<th>Intended Maintenance Duration</th>");
			vmlist.append("<th>Intended Maintenance End</th>");
			vmlist.append("</tr>");
			for (Entity pool : pools) {
				vmlist.append("<tr>");
				vmlist.append("<td>").append(pool.get("pool")).append("</td>");
				vmlist.append("<td>").append(pool.get("ips")).append("</td>");
				vmlist.append("<td>").append(start).append("</td>");
				vmlist.append("<td>").append(duration + " minutes").append("</td>");
				vmlist.append("<td>").append(end).append("</td>");
				vmlist.append("</tr>");
			}
			vmlist.append("</table>");
			
			properties.put("vms", vmlist.toString());
			properties.put("contact", contact);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			String cc = null;
			/*if (contact.indexOf("@") < 0) {
				cc = contact + PaasContext.getProperty("ctx.mail.signature");
			}*/
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), finalTo, cc, bcc);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}

	}
	
	public static void notifyUnhealthyTessPool(String maintType, String subtype, String id, List<Entity> epools, 
			String emailTo, String bcc, String subject, String start, String end, String duration,
			String contact) throws Exception {

		String template = PaasContext.getProperty("ctx.mail.maf.notify.unhealthy.pool.template");
		String[] tolist = emailTo.split("[\\s,]+");
		StringBuffer membersBuf = new StringBuffer();
		for (String user : tolist) {
			if (user.indexOf("@") < 0) {
				membersBuf.append(user).append(PaasContext.getProperty("ctx.mail.signature")).append(",");
			} else {
				membersBuf.append(user).append(",");
			}
		}
		String finalTo = membersBuf.substring(0, membersBuf.length() - 1);

		try {
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("maintType", maintType);
			properties.put("subtype", subtype);
			properties.put("id", id);
			properties.put("subject", subject);
			
			StringBuffer vmlist = new StringBuffer();
			vmlist.append("<table border=\"1\" cellpadding=\"2\" cellspacing=\"2\">");
			vmlist.append("<tr>");
			vmlist.append("<th>Application Service</th>");
			vmlist.append("<th>Targeted Pods</th>");
			vmlist.append("<th>Cluster</th>");
			vmlist.append("<th>Namespace</th>");
			vmlist.append("<th>Intended Maintenance Start</th>");
			vmlist.append("<th>Intended Maintenance Duration</th>");
			vmlist.append("<th>Intended Maintenance End</th>");
			vmlist.append("</tr>");

			for (Entity epool : epools) {
				vmlist.append("<tr>");
				vmlist.append("<td>").append(epool.get("pool")).append("</td>");
				vmlist.append("<td>").append(epool.get("ips")).append("</td>");
				vmlist.append("<td>").append(epool.get("cluster")).append("</td>");
				vmlist.append("<td>").append(epool.get("namespace")).append("</td>");
				vmlist.append("<td>").append(start).append("</td>");
				vmlist.append("<td>").append(duration + " minutes").append("</td>");
				vmlist.append("<td>").append(end).append("</td>");
				vmlist.append("</tr>");
			}

			vmlist.append("</table>");

			properties.put("vms", vmlist.toString());
			properties.put("contact", contact);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			String cc = null;
			/*if (contact.indexOf("@") < 0) {
				cc = contact + PaasContext.getProperty("ctx.mail.signature");
			}*/
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), finalTo, cc, bcc);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}

	}
	
	public static void notifyMaintenanceSchedule(String maintType, String subtype, String id, List<Entity> vms, String emailTo, String bcc, String subject, 
			String start, String end, String duration, String contact) throws Exception {

		String template = PaasContext.getProperty("ctx.mail.maf.notify.maintenance.schedule.template");
		try {
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("maintType", maintType);
			properties.put("subtype", subtype);
			properties.put("id", id);
			properties.put("subject", subject);
			
			StringBuffer vmlist = new StringBuffer();
			vmlist.append("<table border=\"1\" cellpadding=\"2\" cellspacing=\"2\">");
			vmlist.append("<tr>");
			vmlist.append("<th>Host</th>");
			vmlist.append("<th>IP</th>");
			vmlist.append("<th>Project/Application Service</th>");
			vmlist.append("<th>VPC</th>");
			vmlist.append("<th>AZ</th>");
			vmlist.append("<th>Maintenance Start</th>");
			vmlist.append("<th>Maintenance End</th>");
			vmlist.append("</tr>");
			for (Entity vm : vms) {
				vmlist.append("<tr>");
				vmlist.append("<td>").append(vm.get("fqdn")).append("</td>");
				vmlist.append("<td>").append(vm.get("ip")).append("</td>");
				vmlist.append("<td>").append(vm.get("pool")).append("</td>");
				vmlist.append("<td>").append(vm.get("vpc")).append("</td>");
				vmlist.append("<td>").append(vm.get("az")).append("</td>");
				vmlist.append("<td>").append(start).append("</td>");
				vmlist.append("<td>").append(end).append("</td>");
				vmlist.append("</tr>");
			}
			vmlist.append("</table>");
			
			properties.put("vms", vmlist.toString());
			properties.put("duration", duration);
			properties.put("contact", contact);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			String cc = null;
			/*if (contact.indexOf("@") < 0) {
				cc = contact + PaasContext.getProperty("ctx.mail.signature");
			}*/
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), emailTo, cc, bcc);
			
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}

	}
	
	public static void notifyTessMaintenanceSchedule(String maintType, String subtype, String id, List<Entity> pods, String emailTo, String bcc, String subject, 
			String start, String end, String duration, String contact) throws Exception {

		String template = PaasContext.getProperty("ctx.mail.maf.notify.maintenance.schedule.template");
		try {
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("maintType", maintType);
			properties.put("subtype", subtype);
			properties.put("id", id);
			properties.put("subject", subject);
			
			StringBuffer podlist = new StringBuffer();
			podlist.append("<table border=\"1\" cellpadding=\"2\" cellspacing=\"2\">");
			podlist.append("<tr>");
			podlist.append("<th>Pod IP</th>");
			podlist.append("<th>Pod Fqdn/Name</th>");
			podlist.append("<th>Cluster</th>");
			podlist.append("<th>Namespace</th>");
			podlist.append("<th>Maintenance Start</th>");
			podlist.append("<th>Maintenance End</th>");
			podlist.append("</tr>");
			for (Entity pod : pods) {
				podlist.append("<tr>");
				podlist.append("<td>").append(pod.get("ip")).append("</td>");
				podlist.append("<td>").append(pod.get("fqdn")).append("</td>");
				podlist.append("<td>").append(pod.get("cluster")).append("</td>");
				podlist.append("<td>").append(pod.get("namespace")).append("</td>");
				podlist.append("<td>").append(start).append("</td>");
				podlist.append("<td>").append(end).append("</td>");
				podlist.append("</tr>");
			}
			podlist.append("</table>");
			
			properties.put("vms", podlist.toString());
			properties.put("duration", duration);
			properties.put("contact", contact);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			String cc = null;
			/*if (contact.indexOf("@") < 0) {
				cc = contact + PaasContext.getProperty("ctx.mail.signature");
			}*/
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), emailTo, cc, bcc);
			
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}

	}
	
	public static void notifyHadoopMaintenanceSchedule(String jobid, String maintType, String subtype, String id, List<Entity> assets, String emailTo, String bcc, String subject, 
			String start, String end, String duration, String contact) throws Exception {

		String template = PaasContext.getProperty("ctx.mail.maf.notify.maintenance.schedule.template");
		try {
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("maintType", maintType);
			properties.put("subtype", subtype);
			properties.put("id", id);
			properties.put("subject", subject);
			
			List<String> assetids = new ArrayList<String>();
			StringBuffer vmlist = new StringBuffer();
			vmlist.append("<table border=\"1\" cellpadding=\"2\" cellspacing=\"2\">");
			vmlist.append("<tr>");
			vmlist.append("<th>Asset</th>");
			vmlist.append("<th>Host</th>");
			vmlist.append("<th>Maintenance Start</th>");
			vmlist.append("<th>Maintenance End</th>");
			vmlist.append("</tr>");
			for (Entity asset : assets) {
				String assetid = asset.getName();
				assetids.add(assetid);
				vmlist.append("<tr>");
				vmlist.append("<td>").append(assetid).append("</td>");
				vmlist.append("<td>").append(asset.get("fqdn")).append("</td>");
				vmlist.append("<td>").append(start).append("</td>");
				vmlist.append("<td>").append(end).append("</td>");
				vmlist.append("</tr>");
			}
			vmlist.append("</table>");
			
			properties.put("vms", vmlist.toString());
			properties.put("duration", duration);
			properties.put("contact", contact);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			String cc = null;
			/*if (contact.indexOf("@") < 0) {
				cc = contact + PaasContext.getProperty("ctx.mail.signature");
			}*/
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), emailTo, cc, bcc);
			
			//Log in DB
			MafDao.logMafScheduleEmail(jobid, subject, maintType, subtype + " " + id, assetids.toString(), null, null, start, end, emailTo, contact);
			
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}

	}
	
	public static void notifyTessMastersSchedule(String jobid, String maintType, String subtype, String id, List<String> assets, String emailTo, String bcc, String subject, 
			String start, String end, String duration, String contact) throws Exception {

		String template = PaasContext.getProperty("ctx.mail.maf.notify.maintenance.schedule.template");
		try {
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("maintType", maintType);
			properties.put("subtype", subtype);
			properties.put("id", id);
			properties.put("subject", subject);
			
			List<String> assetids = new ArrayList<String>();
			StringBuffer vmlist = new StringBuffer();
			vmlist.append("<table border=\"1\" cellpadding=\"2\" cellspacing=\"2\">");
			vmlist.append("<tr>");
			vmlist.append("<th>Asset</th>");
			vmlist.append("<th>Cluster</th>");
			vmlist.append("<th>Fqdn</th>");
			vmlist.append("<th>Maintenance Start</th>");
			vmlist.append("<th>Maintenance End</th>");
			vmlist.append("</tr>");
			for (String asset : assets) {
				String[] nug = asset.split("/");
				assetids.add(nug[0]);
				vmlist.append("<tr>");
				vmlist.append("<td>").append(nug[0]).append("</td>");
				vmlist.append("<td>").append(nug[2]).append("</td>");
				vmlist.append("<td>").append(nug[1]).append("</td>");
				vmlist.append("<td>").append(start).append("</td>");
				vmlist.append("<td>").append(end).append("</td>");
				vmlist.append("</tr>");
			}
			vmlist.append("</table>");
			
			properties.put("vms", vmlist.toString());
			properties.put("duration", duration);
			properties.put("contact", contact);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			String cc = null;
			/*if (contact.indexOf("@") < 0) {
				cc = contact + PaasContext.getProperty("ctx.mail.signature");
			}*/
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), emailTo, cc, bcc);
			
			//Log in DB
			MafDao.logMafScheduleEmail(jobid, subject, maintType, subtype + " " + id, assetids.toString(), null, null, start, end, emailTo, contact);
			
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}

	}
	
	public static void notifyStorageMaintenanceSchedule(String maintType, String subtype, String id, List<Entity> assets, String emailTo, 
			String bcc, String subject, String start, String end, String duration, String contact) throws Exception {

		String template = PaasContext.getProperty("ctx.mail.maf.notify.maintenance.schedule.template");
		try {
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("maintType", maintType);
			properties.put("subtype", subtype);
			properties.put("id", id);
			properties.put("subject", subject);
			
			StringBuffer vmlist = new StringBuffer();
			vmlist.append("<table border=\"1\" cellpadding=\"2\" cellspacing=\"2\">");
			vmlist.append("<tr>");
			vmlist.append("<th>Asset</th>");
			vmlist.append("<th>Host</th>");
			vmlist.append("<th>Type</th>");
			vmlist.append("<th>Maintenance Start</th>");
			vmlist.append("<th>Maintenance End</th>");
			vmlist.append("</tr>");
			for (Entity asset : assets) {
				vmlist.append("<tr>");
				vmlist.append("<td>").append(asset.getName()).append("</td>");
				vmlist.append("<td>").append(asset.get("fqdn")).append("</td>");
				vmlist.append("<td>").append(asset.get("storage_type")).append("</td>");
				vmlist.append("<td>").append(start).append("</td>");
				vmlist.append("<td>").append(end).append("</td>");
				vmlist.append("</tr>");
			}
			vmlist.append("</table>");
			
			properties.put("vms", vmlist.toString());
			properties.put("duration", duration);
			properties.put("contact", contact);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			String cc = null;
			/*if (contact.indexOf("@") < 0) {
				cc = contact + PaasContext.getProperty("ctx.mail.signature");
			}*/
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), emailTo, cc, bcc);
			
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}

	}
	
	public static void notifyMaintenanceStart(String maintType, List<Entity> assets, String emailTo, String bcc, String subject) throws Exception {

		String template = PaasContext.getProperty("ctx.mail.maf.notify.maintenance.start.template");
		try {
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("maintType", maintType);
			properties.put("subject", subject);
			
			StringBuffer vmlist = new StringBuffer();
			vmlist.append("<table border=\"1\" cellpadding=\"2\" cellspacing=\"2\">");
			vmlist.append("<tr>");
			vmlist.append("<th>Asset</th>");
			vmlist.append("<th>Host</th>");
			vmlist.append("<th>Maintenance Start</th>");
			vmlist.append("<th>Duration</th>");
			vmlist.append("</tr>");
			for (Entity asset : assets) {
				vmlist.append("<tr>");
				vmlist.append("<td>").append(asset.get("assetid")).append("</td>");
				vmlist.append("<td>").append(asset.get("fqdn")).append("</td>");
				vmlist.append("<td>").append(asset.get("start")).append("</td>");
				vmlist.append("<td>").append(asset.get("duration")).append("</td>");
				vmlist.append("</tr>");
			}
			vmlist.append("</table>");
			
			properties.put("vms", vmlist.toString());
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			String cc = null;
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), emailTo, cc, bcc);
			
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}

	}
	
	public static void notifyMaintenanceCompleted(String maintType, List<Entity> assets, String emailTo, String bcc, String subject) throws Exception {

		String template = PaasContext.getProperty("ctx.mail.maf.notify.maintenance.end.template");
		try {
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("maintType", maintType);
			properties.put("subject", subject);
			
			StringBuffer vmlist = new StringBuffer();
			vmlist.append("<table border=\"1\" cellpadding=\"2\" cellspacing=\"2\">");
			vmlist.append("<tr>");
			vmlist.append("<th>Asset</th>");
			vmlist.append("<th>Host</th>");
			vmlist.append("<th>Maintenance Started</th>");
			vmlist.append("<th>Maintenance Completed</th>");
			vmlist.append("</tr>");
			for (Entity asset : assets) {
				vmlist.append("<tr>");
				vmlist.append("<td>").append(asset.get("assetid")).append("</td>");
				vmlist.append("<td>").append(asset.get("fqdn")).append("</td>");
				vmlist.append("<td>").append(asset.get("start")).append("</td>");
				vmlist.append("<td>").append(asset.get("end")).append("</td>");
				vmlist.append("</tr>");
			}
			vmlist.append("</table>");
			
			properties.put("vms", vmlist.toString());
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			String cc = null;
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), emailTo, cc, bcc);
			
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}

	}
	
	public static void notifyMafSchedule(String maintType, List<Entity> vms, String emailTo, String bcc, String subject, String duration, String contact) throws Exception {

		String template = PaasContext.getProperty("ctx.mail.maf.notify.maf.schedule.template");
		try {
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("maintType", maintType);
			properties.put("subject", subject);
			
			StringBuffer vmlist = new StringBuffer();
			vmlist.append("<table border=\"1\" cellpadding=\"2\" cellspacing=\"2\">");
			vmlist.append("<tr>");
			vmlist.append("<th>Host</th>");
			vmlist.append("<th>IP</th>");
			vmlist.append("<th>Project/Application Service</th>");
			vmlist.append("<th>VPC</th>");
			vmlist.append("<th>AZ</th>");
			vmlist.append("<th>Maintenance Start</th>");
			vmlist.append("</tr>");
			for (Entity vm : vms) {
				vmlist.append("<tr>");
				vmlist.append("<td>").append(vm.get("fqdn")).append("</td>");
				vmlist.append("<td>").append(vm.get("ip")).append("</td>");
				vmlist.append("<td>").append(vm.get("pool")).append("</td>");
				vmlist.append("<td>").append(vm.get("vpc")).append("</td>");
				vmlist.append("<td>").append(vm.get("az")).append("</td>");
				vmlist.append("<td>").append(vm.get("start")).append("</td>");
				vmlist.append("</tr>");
			}
			vmlist.append("</table>");
			
			properties.put("vms", vmlist.toString());
			properties.put("duration", duration);
			properties.put("contact", contact + PaasContext.getProperty("ctx.mail.signature"));
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			String cc = null;
			if (contact.indexOf("@") < 0) {
				cc = contact + PaasContext.getProperty("ctx.mail.signature");
			}
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), emailTo, cc, bcc);
			
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}

	}
	
	public static void notifyMafTessSchedule(String maintType, List<Entity> pods, String emailTo, String bcc, String subject, String duration, String contact) throws Exception {

		String template = PaasContext.getProperty("ctx.mail.maf.notify.maf.schedule.template");
		try {
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("maintType", maintType);
			properties.put("subject", subject);
			
			StringBuffer podlist = new StringBuffer();
			podlist.append("<table border=\"1\" cellpadding=\"2\" cellspacing=\"2\">");
			podlist.append("<tr>");
			podlist.append("<th>Pod IP</th>");
			podlist.append("<th>Pod Fqdn/Name</th>");
			podlist.append("<th>Namespace</th>");
			podlist.append("<th>Maintenance Start</th>");
			podlist.append("</tr>");
			for (Entity pod : pods) {
				podlist.append("<tr>");
				podlist.append("<td>").append(pod.get("ip")).append("</td>");
				podlist.append("<td>").append(pod.get("fqdn")).append("</td>");
				podlist.append("<td>").append(pod.get("namespace")).append("</td>");
				podlist.append("<td>").append(pod.get("start")).append("</td>");
				podlist.append("</tr>");
			}
			podlist.append("</table>");
			
			properties.put("vms", podlist.toString());
			properties.put("duration", duration);
			properties.put("contact", contact + PaasContext.getProperty("ctx.mail.signature"));
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			String cc = null;
			if (contact.indexOf("@") < 0) {
				cc = contact + PaasContext.getProperty("ctx.mail.signature");
			}
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), emailTo, cc, bcc);
			
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}

	}
	
	public static void notifyMafHadoopSchedule(String maintType, List<Entity> assets, String emailTo, String bcc, String subject, String duration, String contact) throws Exception {

		String template = PaasContext.getProperty("ctx.mail.maf.notify.maf.schedule.template");
		try {
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("maintType", maintType);
			properties.put("subject", subject);
			
			StringBuffer vmlist = new StringBuffer();
			vmlist.append("<table border=\"1\" cellpadding=\"2\" cellspacing=\"2\">");
			vmlist.append("<tr>");
			vmlist.append("<th>Host</th>");
			vmlist.append("<th>Maintenance Start</th>");
			vmlist.append("</tr>");
			for (Entity vm : assets) {
				vmlist.append("<tr>");
				vmlist.append("<td>").append(vm.getName()).append("</td>");
				vmlist.append("<td>").append(vm.get("start")).append("</td>");
				vmlist.append("</tr>");
			}
			vmlist.append("</table>");
			
			properties.put("vms", vmlist.toString());
			properties.put("duration", duration);
			properties.put("contact", contact + PaasContext.getProperty("ctx.mail.signature"));
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			String cc = null;
			if (contact.indexOf("@") < 0) {
				cc = contact + PaasContext.getProperty("ctx.mail.signature");
			}
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), emailTo, cc, bcc);
			
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}

	}
	
	public static void lowInventoryAlert(List<Entity> parts, String emailTo, String cc, String subject) throws Exception {

		String template = PaasContext.getProperty("ctx.mail.ih4ws.notify.low.inventory.template");
		try {
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("subject", subject);
			
			StringBuffer partlist = new StringBuffer();
			partlist.append("<table border=\"1\" cellpadding=\"2\" cellspacing=\"2\">");
			partlist.append("<tr>");
			partlist.append("<th>Manufacturer Part Number</th>");
			partlist.append("<th>Manufacturer</th>");
			partlist.append("<th>Description</th>");
			partlist.append("<th>Region</th>");
			partlist.append("<th>WIRI Count</th>");
			partlist.append("<th>WISB Count</th>");
			partlist.append("<th>Threshold</th>");
			partlist.append("</tr>");
			for (Entity part : parts) {
				partlist.append("<tr>");
				partlist.append("<td>").append(part.get("manufacturerPartNumber")).append("</td>");
				partlist.append("<td>").append(part.get("manufacturer")).append("</td>");
				partlist.append("<td>").append(part.get("description")).append("</td>");
				partlist.append("<td>").append(part.get("region")).append("</td>");
				partlist.append("<td>").append(part.get("curCount")).append("</td>");
				partlist.append("<td>").append(part.get("neededCount")).append("</td>");
				partlist.append("<td>").append(part.get("threshold")).append("</td>");
				partlist.append("</tr>");
			}
			partlist.append("</table>");
			
			properties.put("parts", partlist.toString());
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), emailTo, cc, null);
			
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying DCTS on low inventory");
		}
	}
	
	
	public static void lomPingRateAlert(List<Entity> regions, String baselineDate, String targetDate, String threshold, String emailTo, String cc, String subject) throws Exception {

		String template = PaasContext.getProperty("ctx.mail.notify.lom.ping.alert.template");
		try {
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("subject", subject);
			
			StringBuffer partlist = new StringBuffer();
			partlist.append("<table border=\"1\" cellpadding=\"2\" cellspacing=\"2\">");
			partlist.append("<tr>");
			partlist.append("<th>Region</th>");
			partlist.append("<th>Baseline</th>");
			partlist.append("<th>Target</th>");
			partlist.append("<th>Drop</th>");
			partlist.append("</tr>");
			for (Entity region : regions) {
				partlist.append("<tr>");
				partlist.append("<td>").append(region.get("name")).append("</td>");
				partlist.append("<td>").append(region.get("baseline")).append("%</td>");
				partlist.append("<td>").append(region.get("target")).append("%</td>");
				partlist.append("<td>").append(region.get("drop")).append("%</td>");
				partlist.append("</tr>");
			}
			partlist.append("</table>");
			
			properties.put("regions", partlist.toString());
			properties.put("baselinedate", baselineDate);
			properties.put("targetdate", targetDate);
			properties.put("threshold", threshold);

			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), emailTo, cc, null);
			
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton on lom pingrate alert");
		}
	}
	
	
	public static void notifyUnhealthyC3HV(String hvlist, String emailTo, String cc, String bcc, String subject, String description) {
		
		String template =  PaasContext.getProperty("ctx.mail.notify.unhealthyc3hv.template");
		try {
			if (StringUtils.isBlank(emailTo) || StringUtils.isBlank(hvlist)) {
				throw new Exception("Missing information emailTo/hvlist");
			}
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("hvlist", hvlist);
			properties.put("subject", subject);
			properties.put("description", description);
			
			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties),
					emailTo, cc, bcc);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
		}
	}
	
	public static void notifyUnpingableVM(String vmlist, String emailTo, String cc, String subject, String description, String title) {
		
		String template =  PaasContext.getProperty("ctx.mail.notify.unpingablevm.template");
		try {
			if (StringUtils.isBlank(emailTo) || StringUtils.isBlank(vmlist)) {
				throw new Exception("Missing information emailTo/vmlist");
			}
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("title", title);
			properties.put("vmlist", vmlist);
			properties.put("subject", subject);
			properties.put("description", description);
			
			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties),
					emailTo, cc, null);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
		}
	}
	
    public static void notifyDiskCleanup(String fqdn, String threshold, String real_percentage, String file_usage, String root, String emailNotify, String cc) throws Exception {
		String template =  PaasContext.getProperty("ctx.mail.notify.diskcleanup.template");
		String subject = "C3 Disk Clean Up Notification";
		
		if(StringUtils.isBlank(emailNotify)) {
			emailNotify = PaasContext.getProperty("ctx.mail.disk_cleanup.notify");
		}
		
		try {
			
			if (StringUtils.isBlank(emailNotify) || StringUtils.isBlank(fqdn)) {
				throw new Exception("Missing information emailNotify/fqdn");
			}

			Map<String, String> properties = new HashMap<String, String>();
			properties.put("fqdn", fqdn);
			properties.put("threshold", threshold);
			properties.put("real_percentage", real_percentage);
			properties.put("file_usage", file_usage);
			properties.put("root", root);
			properties.put("subject", subject);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject,
					PropertyExpander.expandFile(PaasContext.getHome() + template, properties),
					emailNotify, cc, null);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}

	}
	
    
   public static void notifyVMCannotRecover(String fqdn, String ip, String uuid, String appName, String region, String emailNotify, String cc,String bcc) throws Exception {
	   if (PaasContext.getBooleanProperty("fixC3Hypervisor.emailSelf", false)) {
			emailNotify = "DL-eBay-Cloud-Remediation@corp.ebay.com";
		}
		
		String template =  PaasContext.getProperty("ctx.mail.notify.vmcannotrecover.template");
		String subject = "C3 VM Up Notification";
		

		try {
			
			if (StringUtils.isBlank(emailNotify) || StringUtils.isBlank(uuid) || StringUtils.isBlank(fqdn) || StringUtils.isBlank(ip)) {
				throw new Exception("Missing information emailNotify/uuid/fqdn/ip");
			}

			Map<String, String> properties = new HashMap<String, String>();
			properties.put("fqdn", fqdn);
			properties.put("ipaddress", ip);
			properties.put("appName", appName);
			properties.put("subject", subject);
			properties.put("uuid", uuid);
			properties.put("region", region);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject,
					PropertyExpander.expandFile(PaasContext.getHome() + template, properties),
					emailNotify, cc, bcc);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}
   }
   
   
   public static void notifySpcRequestFailure(String endpoint, String service,String example,String emailNotify, String cc,String bcc) throws Exception {
	   if (PaasContext.getBooleanProperty("fixC3Hypervisor.emailSelf", false)) {
			emailNotify = "DL-eBay-Cloud-Remediation@corp.ebay.com";
		}
		
		String template =  PaasContext.getProperty("ctx.mail.notify.spcmonitor.template");
		String subject = "SPC Monitor:detected service "+service+" of spc "+endpoint+" request failure" ;
		

		try {
			
			if (StringUtils.isBlank(emailNotify) || StringUtils.isBlank(endpoint) || StringUtils.isBlank(service)) {
				throw new Exception("Missing information emailNotify/endpoint/service");
			}
			String item = StringUtils.join(endpoint.split("\\."), "");

			Map<String, String> properties = new HashMap<String, String>();
			properties.put("spcEndpoint", endpoint);
			properties.put("service", service.toUpperCase());
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));
			properties.put("resultUrl", PaasContext.getProperty("reparo.uri")+"/console/spc.jsp?item="+item);
			properties.put("example", example);

			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject,
					PropertyExpander.expandFile(PaasContext.getHome() + template, properties),
					emailNotify, cc, bcc);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}
   }
   
   
   public static void notifyDualServerAudit(String currentConflict, String conflictNodeServer,String errorModel, String potentialConflict, String invalidlom,String jobs,String to, String cc,String bcc) throws Exception {
	   
		
		String template =  PaasContext.getProperty("ctx.mail.notify.dual.nodesever.audit.template");
		String subject = "Dual Nodeserver Audit" ;
		try {
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("currentConflict", currentConflict);
			properties.put("conflictNodeServer", conflictNodeServer);
			properties.put("errorModel", errorModel);
			properties.put("potentialConflict", potentialConflict);
			properties.put("invalidLom", invalidlom);
			properties.put("jobs", jobs);

			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject,
					PropertyExpander.expandFile(PaasContext.getHome() + template, properties),
					to, cc, bcc);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}
   }
   
   
   public static void notifyLoopAssetStop(String result,String to, String cc,String bcc){
	   
	   String template =  PaasContext.getProperty("ctx.mail.notify.loop.raj.template");
		String subject = "Loop RAJ Cleanup" ;
		try {
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("result", result);
			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject,
					PropertyExpander.expandFile(PaasContext.getHome() + template, properties),
					to, cc, bcc);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending loop RAJ  email notificaiton.");
		}
	   
   }
   
	public static void notifyFaultyAlertReport(List<Entity> faultyAlerts, String start,String end,String to, String cc, String bcc)
			throws Exception {
		StringBuffer htmlBuffer = new StringBuffer();
		Map<String, List<Entity>> domainMap = new HashMap<>();
		for (Entity entity : faultyAlerts) {
			String rr = entity.get(StateConstants.RESERVED_RESOURCE);
			List<Entity> alertEntities = null;
			if (domainMap.containsKey(rr)) {
				alertEntities = domainMap.get(rr);
			} else {
				alertEntities = new ArrayList<>();
			}
			alertEntities.add(entity);
			domainMap.put(rr, alertEntities);
		}

		for (Map.Entry<String, List<Entity>> entry : domainMap.entrySet()) {
			String domain = entry.getKey();
			htmlBuffer.append("<div class=\"header\"><h2 style=\"display: inline-block;\">").append(domain)
					.append("</h2> &nbsp;&nbsp;");
			htmlBuffer.append("<span  style=\"margin-bottom: 5px;margin-right:5px;\" class=\"box\">").append(entry.getValue().size())
					.append("</span>");
			for(String dc : PaasContext.getListProperty("ctx.datacenters")){
				EntityResult domainResult = new EntityResult(entry.getValue());
				int num = domainResult.countEntitiesLike(StateConstants.DATACENTER, dc);
				htmlBuffer.append("<span style=\"margin-bottom: 5px;margin-right:5px;\" class=\"box_dc\">").append(dc).append("&nbsp;").append(num).append("</span>");
			}
			htmlBuffer.append("</div>");
			
			htmlBuffer.append("<table frame=below cellpadding=\"2px\" style=\"margin-bottom:40px;\">");
			for (Entity entity : entry.getValue()) {
				htmlBuffer.append("<tr>");
				htmlBuffer.append("<td><a href = 'https://reparo.stratus.ebay.com/reparo/v2/heatmap/metricsdetail/")
						.append(entity.getName()).append("'>").append(entity.getName()).append("</a></td>");
				htmlBuffer.append("<td width=\"20px\">").append("</td>");
				htmlBuffer.append("<td width=\"20px\">").append("</td>");
				htmlBuffer.append("<td>").append(entity.get(MetricConstants.FAULTY_ITEMS)).append("</td>");
				htmlBuffer.append("<td width=\"20px\">").append("</td>");
				htmlBuffer.append("<td width=\"20px\">").append("</td>");
				htmlBuffer.append("<td>").append(entity.get(StateConstants.SKU)).append("</td>");
				htmlBuffer.append("<td width=\"20px\">").append("</td>");
				htmlBuffer.append("<td width=\"20px\">").append("</td>");
				htmlBuffer.append("<td>").append(entity.get(StateConstants.MANUFACTURER)).append("</td>");
				htmlBuffer.append("</tr>");
			}
			htmlBuffer.append("</table>");
		}

		String template = PaasContext.getProperty("ctx.mail.notify.faulty.alert.report.template");
		String subject = "Reparo Faulty Sensor Alerts Report";
		try {
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("report", htmlBuffer.toString());
			Calendar calendar = Calendar.getInstance();
			int days = PaasContext.getIntProperty("heatmap.report.intervals", 7);
			String from = PaasContext.getProperty("heatmap.faulty.notification.reporter", "lege@ebay.com");
			calendar.add(Calendar.DAY_OF_MONTH, -days);
			if(StringUtils.isBlank(start)){
				start =  DateUtil.day(calendar.getTime());
			}
			if(StringUtils.isBlank(end)){
				end = DateUtil.day(new Date());
			}
			String reportDateRange = "From "+ start + " To " + end;
			properties.put("dateRange", reportDateRange);
			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), from, to, cc, bcc);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}

	}
   
    public static void notifyVMUp(String fqdn, String ip, String uuid, String appName, String region, String emailNotify, String cc,String bcc) throws Exception {
		
		if (PaasContext.getBooleanProperty("fixC3Hypervisor.emailSelf", false)) {
			emailNotify = "DL-eBay-Cloud-Remediation@corp.ebay.com";
		}
		
		String template =  PaasContext.getProperty("ctx.mail.notify.vmup.template");
		String subject = "C3 VM Up Notification";
		

		try {
			
			if (StringUtils.isBlank(emailNotify) || StringUtils.isBlank(uuid) || StringUtils.isBlank(fqdn) || StringUtils.isBlank(ip)) {
				throw new Exception("Missing information emailNotify/uuid/fqdn/ip");
			}

			Map<String, String> properties = new HashMap<String, String>();
			properties.put("fqdn", fqdn);
			properties.put("ipaddress", ip);
			properties.put("appName", appName);
			properties.put("subject", subject);
			properties.put("uuid", uuid);
			properties.put("region", region);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject,
					PropertyExpander.expandFile(PaasContext.getHome() + template, properties),
					emailNotify, cc, bcc);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}

	}
    
public static void notifyHypervisorFlapping(String fqdn,String assetid, String emailNotify, String cc,String bcc) throws Exception {
		
		if (PaasContext.getBooleanProperty("fixC3Hypervisor.emailSelf", false)) {
			emailNotify = "DL-eBay-Cloud-Remediation@corp.ebay.com";
		}
		
		String template =  PaasContext.getProperty("ctx.mail.notify.hypervisor.flapping.template");
		String subject = "C3 Hypervisor Flapping Notification";
		

		try {
			
			if (StringUtils.isBlank(emailNotify) || StringUtils.isBlank(fqdn)) {
				throw new Exception("Missing information emailNotify/fqdn/");
			}

			Map<String, String> properties = new HashMap<String, String>();
			properties.put("fqdn", fqdn);
			properties.put("asset", assetid);
			properties.put("subject", subject);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject,
					PropertyExpander.expandFile(PaasContext.getHome() + template, properties),
					emailNotify, cc, bcc);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}

	}


   public static void notifyDownVmFlapping(String uuid,String ip, String emailNotify, String cc,String bcc) throws Exception {
	
	if (PaasContext.getBooleanProperty("fixC3Hypervisor.emailSelf", false)) {
		emailNotify = "DL-eBay-Cloud-Remediation@corp.ebay.com";
	}
	
	String template =  PaasContext.getProperty("ctx.mail.notify.downvm.flapping.template");
	String subject = "C3 Downvm Flapping Notification";
	

	try {
		
		if (StringUtils.isBlank(emailNotify) || StringUtils.isBlank(uuid)) {
			throw new Exception("Missing information emailNotify/fqdn/");
		}

		Map<String, String> properties = new HashMap<String, String>();
		properties.put("uuid", uuid);
		properties.put("ip", ip);
		properties.put("subject", subject);
		properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

		EmailClient client = EmailClient.getInstance();
		client.sendHTML(subject,
				PropertyExpander.expandFile(PaasContext.getHome() + template, properties),
				emailNotify, cc, bcc);
	} catch (Exception e) {
		LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
		throw new Exception("Failed notifying users msg or email address not found");
	}

}
    
    public static void notifyRebootFailure(String fqdn, String ip, String uuid, String appName, String region, Integer rebootTimes, String emailNotify, String cc,String bcc) throws Exception {
		
		if (PaasContext.getBooleanProperty("fixC3Hypervisor.emailSelf", false)) {
			emailNotify = "DL-eBay-Cloud-Remediation@corp.ebay.com";
		}
		
		String template =  PaasContext.getProperty("ctx.mail.notify.rebootfail.template");
		String subject = "C3 VM Failure Notification";
		

		try {
			
			if (StringUtils.isBlank(emailNotify) || StringUtils.isBlank(uuid) || StringUtils.isBlank(fqdn) || StringUtils.isBlank(ip)) {
				throw new Exception("Missing information emailNotify/uuid/fqdn/ip");
			}

			Map<String, String> properties = new HashMap<String, String>();
			properties.put("fqdn", fqdn);
			properties.put("ipaddress", ip);
			properties.put("appName", appName);
			properties.put("subject", subject);
			properties.put("uuid", uuid);
			properties.put("region", region);
			properties.put("times", String.valueOf(rebootTimes));
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject,
					PropertyExpander.expandFile(PaasContext.getHome() + template, properties),
					emailNotify, cc, bcc);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}

	}
    
public static void notifyFaultyEsxMigration(String hvfqdn, String vmfqdn, String ip, String uuid, String appName, String region, String emailNotify, String cc,String bcc) throws Exception {
		
		if (PaasContext.getBooleanProperty("fixC3Hypervisor.emailSelf", false)) {
			emailNotify = "DL-eBay-Cloud-Remediation@corp.ebay.com";
		}
		
		String template =  PaasContext.getProperty("ctx.mail.notify.faultyesxmigrate.template");
		String subject = "C3 HV Remediation Notification";
		

		try {
			
			if (StringUtils.isBlank(emailNotify) || StringUtils.isBlank(uuid) || StringUtils.isBlank(vmfqdn) || StringUtils.isBlank(ip)) {
				throw new Exception("Missing information emailNotify/uuid/fqdn/ip");
			}

			Map<String, String> properties = new HashMap<String, String>();
			properties.put("hvfqdn", hvfqdn);
			properties.put("vmfqdn", vmfqdn);
			properties.put("ipaddress", ip);
			properties.put("appName", appName);
			properties.put("subject", subject);
			properties.put("uuid", uuid);
			properties.put("region", region);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject,
					PropertyExpander.expandFile(PaasContext.getHome() + template, properties),
					emailNotify, cc, bcc);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}

	}


   public static void notifyFixC3HypervisorException(String fqdn, String ip, String uuid, String appName, String region, Integer rebootTimes,String operation, String emailNotify, String cc,String bcc) throws Exception{
	   if (PaasContext.getBooleanProperty("fixC3Hypervisor.emailSelf", false)) {
			emailNotify = "DL-eBay-Cloud-Remediation@corp.ebay.com";
		}
		
		String template =  PaasContext.getProperty("ctx.mail.notify.fixc3HypervisorException.template");
		String subject = "C3 VM Failure Notification";
		

		try {
			
			if (StringUtils.isBlank(emailNotify) || StringUtils.isBlank(uuid) || StringUtils.isBlank(fqdn) || StringUtils.isBlank(ip)) {
				throw new Exception("Missing information emailNotify/uuid/fqdn/ip");
			}

			Map<String, String> properties = new HashMap<String, String>();
			properties.put("fqdn", fqdn);
			properties.put("ipaddress", ip);
			properties.put("appName", appName);
			properties.put("subject", subject);
			properties.put("uuid", uuid);
			properties.put("region", region);
			properties.put("times", String.valueOf(rebootTimes));
			properties.put("operation", operation);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));

			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject,
					PropertyExpander.expandFile(PaasContext.getHome() + template, properties),
					emailNotify, cc, bcc);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}

   }

    public static void notifyDecomm(final String appsvcname, final String cos, 
        final String size, final String created, final String envid,
        final String emailNotify, final String user) {
        
        String template = PaasContext.getProperty("ctx.mail.notify.decomm.template");
        if (StringUtils.isBlank(emailNotify)) {
            return;
        }
        try {
            String subject = "Decommission of "+appsvcname;        
            Map<String, String> properties = new HashMap<String, String>();
            properties.put("appName", appsvcname);
            properties.put("cos", cos);
            properties.put("size", size);
            properties.put("created", created);
            properties.put("environment", envid);
            properties.put("subject", "Decommissioning your app: " + appsvcname);
            properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));
            EmailClient client = EmailClient.getInstance();
            client.sendHTML(subject,
                PropertyExpander.expandFile(PaasContext.getHome() + template, properties),
                emailNotify, null, null);
        } catch (Exception e) {
            LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
        }
    }
    
    public static void notifyDecommVmOnly(final String appName, final String environment, final String topologyType, final String jobid, final String fqdn,
            final String emailNotify) {
            
            String template = PaasContext.getProperty("ctx.mail.notify.decommvmonlyapp.template");
            if (StringUtils.isBlank(emailNotify)) {
                return;
            }
            try {
                String subject = "Decommission of "+appName;        
                Map<String, String> properties = new HashMap<String, String>();
                properties.put("appName", appName);
                properties.put("environment", environment);
                properties.put("jobid", StringUtils.isBlank(jobid)?"None":jobid);
                properties.put("fqdn", fqdn);
                properties.put("subject", "Decommissioning your app: " + appName);
                properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));
                EmailClient client = EmailClient.getInstance();
                client.sendHTML(subject,
                    PropertyExpander.expandFile(PaasContext.getHome() + template, properties),
                    emailNotify, null, null);
            } catch (Exception e) {
                LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
            }
        }

	public static void notifyDiscovery(String emailBody, String emailNotify, int downCount) {
		if (StringUtils.isBlank(emailNotify)) {
			return;
		}
		String template = PaasContext.getProperty("ctx.mail.notify.discovery.template");
        try {
            String subject = "Down Servers Report [" + downCount + " down]";        
            Map<String, String> properties = new HashMap<String, String>();
            properties.put("tableOfDownServers", emailBody);
            EmailClient client = EmailClient.getInstance();
            client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), emailNotify, null, null);
        } catch (Exception e) {
            LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
        }
	}
	
	public static void notifyAltus(String emailBody, String emailNotify, int reclaimCount) {
		if (StringUtils.isBlank(emailNotify)) {
			return;
		}
		String template = PaasContext.getProperty("ctx.mail.notify.altus.template");
		try {
			String subject = "Altus Provisioned VMs Reclaimable Report [ " + reclaimCount + " reclaimable]";
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("tableOfReclaimableVMs", emailBody);
			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), emailNotify, null, null);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, "Failure sending email notifications.");
		}
	}
	
	public static void notifyExcessMaintenance(String emailBody, String emailNotify, int maintenanceCount) {
        if (StringUtils.isBlank(emailNotify)) {
            return;
        }
        String template = PaasContext.getProperty("ctx.mail.notify.excessmaintenance.template");
        try {
            String subject = "More than anticipated assets moved to Maitenance last day";        
            Map<String, String> properties = new HashMap<String, String>();
            properties.put("numOfMaintenanceAssets", emailBody);
            EmailClient client = EmailClient.getInstance();
            client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), emailNotify, null, null);
        } catch (Exception e) {
            LOG.ERROR(EmailNotify.class, e, "Failure sending excess maintenance email notificaiton.");
        }
    }
	
	public static void notifyRemediationKPI(String emailBody, String emailNotify) {
        if (StringUtils.isBlank(emailNotify)) {
            return;
        }
        try {
            String subject = "Remediation KPI shark data posted to Graphite";        
            Map<String, String> properties = new HashMap<String, String>();
            properties.put("graphitedata", emailBody);
            EmailClient client = EmailClient.getInstance();
            client.sendHTML(subject, emailBody, emailNotify, null, null);
        } catch (Exception e) {
            LOG.ERROR(EmailNotify.class, e, "Failure sending remediation KPI email notificaiton.");
        }
    }
	
	public static void notifyExcessHVDown() {
		String emailNotify = PaasContext.getProperty("fixC3Hypervisor.excesshvdown.notify");
        if (StringUtils.isBlank(emailNotify)) {
        	EmailClient.getInstance().sendHTML("Failed alerting on excess hypervisors", "Failed alerting on excess hypervisors, emailNotify empty.", "DL-eBay-Cloud-Remediation@corp.ebay.com", null, null);
            return;
        }
        String template = PaasContext.getProperty("ctx.mail.notify.excesshvdown.template");
        boolean emailSent = false;
        try {
            String subject = "Excess Hypervisors Down Notification";        
            Map<String, String> properties = new HashMap<String, String>();
            properties.put("threshold", Integer.toString(PaasContext.getIntProperty("fixC3Hypervisor.maxjobs.day", 5)));
            EmailClient client = EmailClient.getInstance();
            if(!client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), emailNotify, null, null)){
            	EmailClient.getInstance().sendHTML("Failed alerting on excess hypervisors", "Failed alerting on excess hypervisors, sendHTML returns false after retries.", "DL-eBay-Cloud-Remediation@corp.ebay.com", null, null);
            }
        } catch (Exception e) {
            LOG.ERROR(EmailNotify.class, e, "Failure sending excess hv down email notificaiton.");
            StringWriter sw = new StringWriter();
			e.printStackTrace(new PrintWriter(sw));
			String exceptionAsString = sw.toString();
			EmailClient.getInstance().sendHTML("Failed alerting on excess hypervisors", "Failed alerting on excess hypervisors: "+e.getMessage()+" "+exceptionAsString, "DL-eBay-Cloud-Remediation@corp.ebay.com", null, null);
        }
    }

    private static String getEmail(JobContext ctx, JSONObject jsonInput,
        JSONObject jsonResult) {

        String emailNotify = "";
        final String owner = ctx.getJobStateData().getOwner();
        if ((owner == null) ||
            (PaasContext.getProperty("job.ignoreUsers") != null && 
            PaasContext.getProperty("job.ignoreUsers").indexOf(owner) >= 0)) {
            return emailNotify;
        }

        if (jsonInput.containsKey(JobConstants.EMAIL_NOTIFY)) {
            emailNotify = jsonInput.getString(JobConstants.EMAIL_NOTIFY);
        }

        if (StringUtils.isBlank(emailNotify) && 
            PaasContext.getProperty("ctx.mail.signature") != null) {
            emailNotify = owner + PaasContext.getProperty("ctx.mail.signature");
        }

        if (!StringUtils.isBlank(PaasContext.getProperty("ctx.mail.notify.error.cc"))) {
            if (!StringUtils.isBlank(emailNotify)) {
                emailNotify += ",";
            }
            emailNotify += PaasContext.getProperty("ctx.mail.notify.error.cc");
        }

        return emailNotify;
    }
    
    private static Map<String, String> setup(JobContext ctx, JSONObject jsonInput,
        JSONObject jsonResult) throws Exception {

        JobsManager jobsManager = JobsManager.getInstance();
        final JobStateData jobStateData = ctx.getJobStateData();
        final JobStatusDetails jobDetails = jobsManager.getJobDetails(ctx.getJobId(),
            SchedulerManager.StatusDetailLevel.JOB_DETAIL);

        String serviceid = "n/a";
        if (jsonInput.containsKey(JobConstants.ID)) {
            serviceid = jsonInput.getString(JobConstants.ID);
        }

        String service = serviceid;
        if (jsonInput.containsKey(JobConstants.NAME)) {
            service = jsonInput.getString(JobConstants.NAME);
        }

        Map<String, String> properties = new HashMap<String, String>();
        properties.putAll(PaasContext.getProperties());
        for (Iterator iter = jsonInput.keys(); iter.hasNext();) {
            String key = (String)iter.next();
            final String val = ConverterUtils.getString(jsonInput, key);
            if (!StringUtils.isBlank(val)) {
                properties.put(key, val);
            }
        }

        for (Iterator iter = jsonResult.keys(); iter.hasNext();) {
            String key = (String)iter.next();
            final String val = ConverterUtils.getString(jsonResult, key);
            if (!StringUtils.isBlank(val)) {
                if(key.equalsIgnoreCase(JobConstants.DETAILS)) {
                    JSONObject details = (JSONObject) ConverterUtils.getObject(jsonResult, key);
                    Iterator itererator = details.keys();
                    while(itererator.hasNext()){
                        String detailsKey = (String)itererator.next();
                        String detailsVal = details.getString(detailsKey);
                        properties.put(detailsKey, detailsVal);
                    }                  
                } else {
                    properties.put(key, val);
                }
                
            }
        }

        properties.put("service", service);
        properties.put("id", serviceid);
        properties.put("jobid", ctx.getJobId().toString());

        // Setup the job target links for email.
        String id = jsonInput.getString(JobConstants.ID);
        String name = jsonInput.getString(JobConstants.NAME);
        String type = jsonInput.getString(JobConstants.TYPE);
        String parent = jsonInput.getString(JobConstants.PARENT);
        if (StringUtils.isBlank(type) ||
            StringUtils.isBlank(id) ||
            StringUtils.isBlank(name) ||
            StringUtils.isBlank(parent)) {
            type = null;
        }

        if (JobConstants.TYPE_APP.equals(type)) {
            properties.put("parent", parent);
            properties.put("parent_uri", "/reparo/applicationServices");
            properties.put("target", name);
            properties.put("target_uri", "/reparo/applicationServices/details" + 
                URLEncoder.encode(id, "UTF-8"));
        } else if (JobConstants.TYPE_INSTANCE.equals(type)) {
            properties.put("parent", parent);
            properties.put("parent_uri", "/reparo/applicationServices/" + 
                URLEncoder.encode(parent, "UTF-8"));
            properties.put("target", name);
            properties.put("target_uri", "/reparo/serviceInstances/details" + 
                URLEncoder.encode(id, "UTF-8"));
        } else if (JobConstants.TYPE_ASSET.equals(type)) {
            properties.put("parent", parent);
            properties.put("parent_uri", "/assets/" +
                URLEncoder.encode(parent, "UTF-8"));
            properties.put("target", name);
            properties.put("target_uri", "/assets/" +
                URLEncoder.encode(parent, "UTF-8") + "/" +
                URLEncoder.encode(id, "UTF-8"));
        } else if (JobConstants.TYPE_RACK.equals(type)) {
        	properties.put("parent", parent);
            properties.put("parent_uri", "/racks/" +
                URLEncoder.encode(parent, "UTF-8"));
            properties.put("target", name);
            properties.put("target_uri", "/racks/" +
                URLEncoder.encode(parent, "UTF-8") + "/" +
                URLEncoder.encode(id, "UTF-8"));
        }else {
            properties.put("parent", "Overview");
            properties.put("parent_uri", "/reparo/overview");
            properties.put("target", "Overview");
            properties.put("target_uri", "/reparo/overview");
        }

        String reason = FaultReport.FAULT.STRATUSERROR.toString();
        if (jsonResult.containsKey(JobConstants.REASON)) {
            reason = jsonResult.getString(JobConstants.REASON);
        }
        String contact = PaasContext.getProperty("diagnostics.fault." + reason + ".contact");
        if (contact == null) {
            contact = PaasContext.getProperty("diagnostics.fault.default.contact", "n/a");
        }
        String desc = PaasContext.getProperty("diagnostics.fault." + reason + ".description");
        if (desc == null) {
            desc = PaasContext.getProperty("diagnostics.fault.default.description", "n/a");
        }
        properties.put(JobConstants.REASON, reason); 
        properties.put(JobConstants.CONTACT, contact); 
        properties.put(JobConstants.DESCRIPTION, desc); 

        properties.put("startTime", DateUtil.format(jobDetails.getCreated()));
        long stime = 0;
        if (jobDetails.getCreated() != null) {
            stime = jobDetails.getCreated().getTime();
        }
        long etime = 0;
        Date endTime = jobDetails.getEndTime();
        if (endTime == null) {
            endTime = new Date();
        }
        properties.put("endTime", DateUtil.format(endTime));
        etime = endTime.getTime();
        String duration = "n/a";
        if (stime > 0) {
            duration = DurationFormatUtils.formatDurationHMS(etime - stime);
        }
        properties.put("duration", duration);
        properties.put("owner", jobDetails.getOwner());
        properties.put("status", jobDetails.getStatusMsg());
        properties.put("result", jobDetails.getResult());

        StringBuffer jobStatus = new StringBuffer();
        JobIdUtil.format(jobStatus, jobStateData.getStatusUpdates());
        properties.put("jobStatus", jobStatus.toString());

        StringBuffer badServers = new StringBuffer();
        JobIdUtil.format(badServers, jobStateData.getAllTaskStatuses());
        properties.put("badServers", badServers.toString());

        return properties;
    }

    public static boolean notifyNovaMigrateVM(String emailsTo, String emailsCC,
    		String uuid,String fqdn, String ipaddress,String az,String projectVPC,String projectName,String projectOwner, String reason, String subject, String template, String scheduledDate) {
    	try {
    		Map<String, String> properties = new HashMap<String, String>();
    		properties.putAll(PaasContext.getProperties());
    		properties.put("fqdn", fqdn==null?"":fqdn);
    		properties.put("ipaddress", ipaddress==null?"":ipaddress);
    		properties.put("uuid", uuid==null?"":uuid);
    		properties.put("az", az==null?"":az);   
    		properties.put("reason", reason==null?"":reason); 
    		properties.put("project_vpc", projectVPC==null?"":projectVPC); 
    		properties.put("project_name", projectName==null?"":projectName); 
    		properties.put("project_owner", projectOwner==null?"":projectOwner); 
    		properties.put("scheduledDate", scheduledDate==null?"":scheduledDate);
    		String content = PropertyExpander.expandFile(PaasContext.getHome() + template, properties);
    		
    		//if (reason !=null && TechrefreshVMNovaMigrateSharkJob.REASON.equals(reason)){
    		String emailBCC=PaasContext.getProperty("job.TechrefreshVMNovaMigrateShark.notify.bcc");
    		
    		//}
    		EmailClient.getInstance().sendHTML(subject, 
    				content, emailsTo, emailsCC, emailBCC);
    		return true;
    	} catch (Exception e) {
    		LOG.ERROR(EmailNotifyUtil.class, "Email notification error:"+fqdn+" "+e.getMessage());
    		return false;
    	}
    }
    
    public static boolean notifyBatchVMTechrefresh(String batchId,String nextStep, String nextStepScheduled,
    		String emailsTo, String emailsCC, String emailsBCC, String reason, String subject, String template, List<Entity> vms) {
    	try {
    		Map<String, String> properties = new HashMap<String, String>();
    		properties.putAll(PaasContext.getProperties());
    		LOG.DEBUG(EmailNotify.class, "BatchId is " + batchId + ".");
    		properties.put("batch_id", batchId==null?"":batchId);
    		properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));
    		properties.put("nextStep",  nextStep==null?"":nextStep);
    		properties.put("nextStepScheduled",  nextStepScheduled==null?"":nextStepScheduled);
    		formatProperty(vms, properties);
    		if(StringUtils.isNotBlank(properties.get("migrated_vms")) && (properties.get("migrated_vms").indexOf("<tr>") != -1)){
    			properties.put("migrated_vms_content","Following VMs were migrated:" + properties.get("migrated_vms"));
    		}else{
    			properties.put("migrated_vms_content",properties.get("migrated_vms"));
    		}
    		if(StringUtils.isNotBlank(properties.get("deleted_vms")) && (properties.get("deleted_vms").indexOf("<tr>") != -1) ){
    			properties.put("deleted_vms_content","Following VMs were deleted:" + properties.get("deleted_vms"));
    		}else{
    			properties.put("deleted_vms_content",properties.get("deleted_vms"));
    		}
    		String content = PropertyExpander.expandFile(PaasContext.getHome() + template, properties);
    		
    		EmailClient.getInstance().sendHTML(subject, 
    				content, emailsTo, emailsCC, emailsBCC);
    		return true;
    	} catch (Exception e) {
    		LOG.ERROR(EmailNotifyUtil.class, "Email notification error:"+batchId+" "+e.getMessage());
    		return false;
    	}
    }
    
    private static void formatProperty(List<Entity> vms, Map<String, String> properties) {
    		if (vms==null) {
    			LOG.ERROR(EmailNotify.class, "VMs is null.");
    			return;
    		}
    		StringBuffer deleted=new StringBuffer();
    		deleted.append("<table boder=\"0\">");
    		StringBuffer migrated=new StringBuffer();
    		migrated.append("<table boder=\"0\">");
    		StringBuffer vmlist = new StringBuffer();
    		vmlist.append("<table boder=\"0\">");
    		for (Entity vm : vms) {
    			vmlist.append("<tr>");
    			vmlist.append("<td>").append(vm.get("ip")).append("</td>");
    			vmlist.append("<td>").append(vm.get("fqdn")).append("</td>");
    			vmlist.append("<td>").append((vm.get("function_arch")==null)?"":(vm.get("function_arch")+" ")).append(vm.get("node_type")).append("</td>");
    			vmlist.append("<tr>");
    			String status = vm.get("sub_status");
    			if (status==null || status.isEmpty()) {
    				continue;
    			}
    			if (status.equalsIgnoreCase("deleted")) {
    				deleted.append("<tr>");
    				deleted.append("<td>").append(vm.get("ip")).append("</td>");
    				deleted.append("<td>").append(vm.get("fqdn")).append("</td>");
    				deleted.append("<td>").append(vm.get("node_type")).append("</td>");
    				deleted.append("<tr>");
    			}
    			if (status.equalsIgnoreCase("migrated")) {
    				migrated.append("<tr>");
    				migrated.append("<td>").append(vm.get("ip")).append("</td>");
    				migrated.append("<td>").append(vm.get("fqdn")).append("</td>");
    				migrated.append("<td>").append(vm.get("node_type")).append("</td>");
    				migrated.append("<tr>");
    			}
    		}
    		migrated.append("</table>");
    		deleted.append("</table>");
    		vmlist.append("</table>");
    		properties.put("migrated_vms", migrated.toString());
    		properties.put("deleted_vms", deleted.toString());
    		properties.put("vmList", vmlist.toString());
    }

	public static void notifyWorkflow(String subject, String message, String from, String toList, String workflowName)
			throws Exception {
		String template = PaasContext.getProperty("ctx.mail.notify.workflow.template");
		try {
			toList = getCommaSeparateToList(toList);
			if (StringUtils.isBlank(message) || StringUtils.isBlank(toList)) {
				throw new Exception("Missing information message/to list");
			}

			Integer toListSize = StringUtils.countMatches(toList, ";");
			if (toListSize >= PaasContext.getIntProperty("workflow.email.notification.to.size.max", 500)) {
				throw new Exception(String.format("To many receivers listed(>%s)",
						PaasContext.getIntProperty("workflow.email.notification.to.size.max", 500)));
			}

			Map<String, String> properties = new HashMap<String, String>();
			properties.put("subject", subject);
			properties.put("message", message);
			properties.put("workflowName", workflowName);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));
			EmailClient client = EmailClient.getInstance();

			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), from,
					toList, null, null);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}
	}

	public static String getCommaSeparateToList(String toList) {
		StringBuffer result = new StringBuffer();
		String[] arr = StringUtils.split(toList, ";,");
		if (arr == null || arr.length <= 0) {
			return "";
		}

		for (String item : arr) {
			String target = StringUtils.trim(item);
			if (StringUtils.isNotBlank(target)) {
				if (PaasContext.getBooleanProperty("workflow.email.notification.to.skip.service.account", true)
						&& StringUtils.startsWith(target, "_")) {
					continue;
				}
				if (result.length() != 0) {
					result.append(";");
				}
				result.append(target);
			}
		}
		return result.toString();
	}

	public static void notifyWithOriginMessage(String subject, String message, String from, String toList)
			throws Exception {
		try {
			if(StringUtils.isBlank(from)) {
				from = PaasContext.getProperty("ctx.mail.from", "cloudReparo@ebay.com");
			}
			if (StringUtils.isBlank(message) || StringUtils.isBlank(toList)) {
				throw new Exception("Missing mail message or to list");
			}
			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject, message, from, toList,
					null, null);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}
	}

	public static void notifyWorkflowInteraction(String subject, String message, String toList, String workflowName,
			String jobOwner, String taskName) throws Exception {
		String template = PaasContext.getProperty("ctx.mail.notify.workflow.interaction.template");
		try {
			if (StringUtils.isBlank(message) || StringUtils.isBlank(toList)) {
				throw new Exception("Missing information emailNotify/uuid/fqdn/ip");
			}
			Map<String, String> properties = new HashMap<String, String>();
			properties.put("subject", subject);
			properties.put("message", message);
			properties.put("jobOwner", jobOwner);

			StringBuffer stringBuffer = new StringBuffer();
			String[] assignees = StringUtils.split(toList, ";,");
			for (String assignee : assignees) {
				assignee = StringUtils.trim(assignee);
				if (StringUtils.contains(assignee, "@")) {
					assignee = StringUtils.substringBefore(assignee, "@");
				}
				if (stringBuffer.length() != 0) {
					stringBuffer.append(",");
				}
				stringBuffer.append(assignee);
			}
			properties.put("assignees", stringBuffer.toString());
			properties.put("workflowName", workflowName);
			properties.put("subTitle", taskName);
			properties.put("reparo.uri", PaasContext.getProperty("reparo.uri"));
			EmailClient client = EmailClient.getInstance();
			client.sendHTML(subject, PropertyExpander.expandFile(PaasContext.getHome() + template, properties), toList,
					null, null);
		} catch (Exception e) {
			LOG.ERROR(EmailNotify.class, e, "Failure sending email notificaiton.");
			throw new Exception("Failed notifying users msg or email address not found");
		}
	}
}
