package com.ebay.cloud.reparo.util;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.kernel.bean.configuration.BeanConfigCategoryInfo;
import com.ebay.kernel.service.invocation.client.exception.BaseClientSideException;
import com.ebay.kernel.service.invocation.client.smtp.SmtpClient;
import com.ebay.kernel.service.invocation.client.smtp.SmtpClientFactory;
import com.ebay.kernel.service.invocation.client.smtp.SmtpConnectionConfig;
import com.ebay.kernel.service.invocation.client.smtp.SmtpConnectionPoolMgr;
import com.ebay.kernel.service.invocation.client.smtp.SmtpMessageUtil;
import com.ebay.kernel.service.invocation.client.smtp.SmtpSvcInvocationConfig;

import java.text.SimpleDateFormat;

import javax.mail.Session;
import javax.mail.Message;
import javax.mail.MessagingException;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMessage;

import java.util.ArrayList;
import java.util.Date;
import java.lang.StringBuffer;
import java.util.List;
import java.util.Properties;

import org.apache.commons.lang.StringUtils;

/**
 * Email notification class.
 */
public class EmailClient {
	private static final Session EMPTY_SESSION = Session.getInstance(new Properties(), null);

	private static final EmailClient s_client = new EmailClient();
	private BeanConfigCategoryInfo m_categoryInfo = null;
	private SmtpSvcInvocationConfig m_config = null;

	public static EmailClient getInstance() {
		return s_client;
	}

	public EmailClient() {
		try {
			BeanConfigCategoryInfo categoryInfo = BeanConfigCategoryInfo
					.createBeanConfigCategoryInfo(
							"com.ebay.kernel.service.invocation.client.smtp.smtpsvcconnectionconfig",
							null,
							"com.ebay.kernel.service.invocation.client.smtp",
							false, true, null, null, true);
			m_categoryInfo = categoryInfo;
			SmtpConnectionConfig connectionConfig = new SmtpConnectionConfig(categoryInfo);
			final String emailServer = PaasContext.getProperty("ctx.mail.server", "atom.corp.ebay.com");
			connectionConfig.setSmtpHost(emailServer);
			connectionConfig.setConnectionWaitTimeoutInMs(
					PaasContext.getLongProperty("ctx.mail.connectionwaittimeout", 20000L));
			connectionConfig.setMailSmtpConnectiontimeout(
					PaasContext.getIntProperty("ctx.mail.smtpconnectiontimeout", 30000));
			connectionConfig.setMailSmtpTimeout(
					PaasContext.getIntProperty("ctx.mail.smtptimeout", 90000));
			connectionConfig.setMailRetryInterval(
					PaasContext.getIntProperty("ctx.mail.retryinterval", 2000));
			SmtpConnectionPoolMgr.getInstance().addSmtpConnectionMgr(emailServer,
					connectionConfig);
			m_config = new SmtpSvcInvocationConfig(m_categoryInfo, emailServer);
			m_config.setNumRetry(PaasContext.getIntProperty("ctx.mail.retries", 3));
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure initializing email, disabling");
		}
	}

	public boolean sendHTML(String subject, String htmlmsg, String to, String cc, String bcc) {
		return sendEmail("text/html; charset=ISO-8859-1", subject, htmlmsg, null, to, cc, bcc);
	}

	public boolean sendHTML(String subject, String htmlmsg, String from, String to, String cc, String bcc) {
		return sendEmail("text/html; charset=ISO-8859-1", subject, htmlmsg, from, to, cc, bcc);
	}

	private boolean isPermanentAddressFailure(Throwable failure) {
		if (failure == null) {
			return false;
		}
		String message = failure.getMessage();
		if (message != null && message.matches("(?s).*\\b5\\d\\d\\b.*")) {
			return true;
		}
		if (failure instanceof MessagingException) {
			Exception next = ((MessagingException) failure).getNextException();
			if (next != failure && isPermanentAddressFailure(next)) {
				return true;
			}
		}
		Throwable cause = failure.getCause();
		return cause != failure && isPermanentAddressFailure(cause);
	}

	public class CastInsensitiveList extends ArrayList<String> {
		@Override
		public boolean contains(Object obj) {
			String object = (String)obj;
			for (String string : this) {
				if (object.equalsIgnoreCase(string)) {
					return true;
				}
			}
			return false;
		}
	}

	private boolean sendEmail(String format, String subject, String content, String from, String to, String cc, String bcc)
	{



		// exclude the dl from notification CLCM-3502

		List<String> excludeUserList = PaasContext.getListByComma("ctx.mail.exclude");

		LOG.INFO(this, "Notification email skip list "+excludeUserList );


		CastInsensitiveList caseList = new CastInsensitiveList();

		caseList.addAll(excludeUserList);

		if (caseList != null) {

			StringBuffer projectMembersBuf = new StringBuffer();

			String[] emailsTo = getCommaSeparateEmailsArray(to);

			LOG.INFO(this, "------ Email for user before exclusion ("+emailsTo+"  )------ ");


			int j = 0;
			for (String add : emailsTo) {
				if (!caseList.contains(add)) {

					projectMembersBuf.append(add);

					if (++j < emailsTo.length) {
						projectMembersBuf.append(",");
					}

				} else {
					LOG.INFO(this, "Notification email for user "+add+" skipped ");
				}


			}
			to = projectMembersBuf.toString();

			LOG.INFO(this, "------ Notification email for user ("+to+"  )------ ");


		}

		try {

			if (caseList != null) {

				StringBuffer projectMembersBuf = new StringBuffer();

				String[] emailsCC = getCommaSeparateEmailsArray(cc);

				LOG.INFO(this, "------ Email for user before exclusion (" + emailsCC + "  )------ ");


				int j = 0;
				for (String add : emailsCC) {
					if (!caseList.contains(add)) {

						projectMembersBuf.append(add);

						if (++j < emailsCC.length) {
							projectMembersBuf.append(",");
						}

					} else {
						LOG.INFO(this, "Notification email for user " + add + " skipped ");
					}


				}
				cc = projectMembersBuf.toString();

				LOG.INFO(this, "------ Notification email for user  CC : (" + cc + "  )------ ");


			}

		}catch(Exception ee) {
			LOG.INFO(this, "------ Notification email for user  CC : (" + cc + "  )------ "+ee);

		}


		if (!PaasContext.getBooleanProperty("ctx.mail.enable", false) ||
				m_config == null || StringUtils.isBlank(to)) {


			return false;
		}



		int tries = 0;
		do {
			if (tries > 0) {
				try {
					Thread.sleep(PaasContext.getLongProperty("ctx.mail.retrySec", 30) * 1000);
				} catch (Exception e) {
					//ignore
				}
			}
			tries++;

			try {
				MimeMessage msg = new MimeMessage(EMPTY_SESSION);
				if(StringUtils.isBlank(from)) {
					from = PaasContext.getProperty("ctx.mail.from", "cloudReparo@ebay.com");
				}
				msg.setFrom(new InternetAddress(from));
				msg.setSubject(subject);
				msg.setSentDate(new Date());
				msg.setContent(content, format);
				InternetAddress[] tolist = InternetAddress.parse(to);
				for (InternetAddress ia : tolist) {
					if (! ia.getAddress().contains("paypal.com")){
						msg.addRecipient(Message.RecipientType.TO, ia);
					}
				}
				if (cc !=null){
					InternetAddress[] cclist = InternetAddress.parse(cc);
					for (InternetAddress ia : cclist) {
						if (! ia.getAddress().contains("paypal.com")){
							msg.addRecipient(Message.RecipientType.CC, ia);
						}
					}
				}
				if (bcc !=null){
					InternetAddress[] bcclist = InternetAddress.parse(bcc);
					for (InternetAddress ia : bcclist) {
						if (! ia.getAddress().contains("paypal.com")){
							msg.addRecipient(Message.RecipientType.BCC, ia);
						}
					}
				}


				final SmtpClient smtpService = SmtpClientFactory.newSmtpClient(m_config);
				smtpService.send(msg, null);
				LOG.INFO(this, "Email notify [" + to + "] " + subject);
				return true;
			} catch (Exception e) {
				if (isPermanentAddressFailure(e)) {
					LOG.ERROR(this, e, "Permanent recipient failure, skipping email retries.");
					return false;
				}
				if (tries > PaasContext.getIntProperty("ctx.mail.retries", 2)) {
					LOG.ERROR(this, e, "Failure sending notification message.");
				}
			}
		} while (tries <= PaasContext.getIntProperty("ctx.mail.retries", 2));
		return false;
	}

	public boolean sentInternalText(String subject, String msg, String to)
	{

		SimpleDateFormat sdf = new SimpleDateFormat("MM/dd/yy 'at' HH:mm");
		StringBuilder buf = new StringBuilder();
		buf.append(msg);
		buf.append("\n\n");
		buf.append("Reported from ");
		buf.append(PaasContext.getHostname());
		buf.append(" on ");
		buf.append(sdf.format(new Date(System.currentTimeMillis())));
		buf.append("\n\n");
		return sendEmail("text/plain; charset=ISO-8859-1",subject,buf.toString(),null,to,null, null);
		//return sendEmail("text/html; charset=ISO-8859-1",subject,buf.toString(),to,null, null);

	}


	public static String[] getCommaSeparateEmailsArray(String tempProjectMembers){
		String[] tempArr = null;

		if (tempProjectMembers != null && tempProjectMembers.length() > 0) {
			StringBuffer projectMembersBuf = new StringBuffer();
			if (tempProjectMembers.indexOf(";") > 0) {
				tempArr = tempProjectMembers.split(";");
			} else {
				tempArr = tempProjectMembers.split(",");
			}

			return tempArr;
		}
		return null;
	}


}