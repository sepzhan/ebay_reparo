package com.ebay.cloud.reparo.messaging.kafka;

import java.util.UUID;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.alerts.Alert;
import com.ebay.cloud.reparo.db.alerts.AlertAccess;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.WorkflowConstants;
import com.ebay.cloud.reparo.workflow.WorkflowManager;

import net.sf.json.JSONObject;

public class KafkaDiskCleanupConsumer implements IKafkaConsumer {
	public static final boolean KAFKA_DISK_CLEANUP_CONSUMER_ENABLE = PaasContext
			.getBooleanProperty("kafka.diskcleanup.listener.enable", false);

	@Override
	public void process(String topic, byte[] message) {
		String strMsg = new String(message);
		LOG.INFO(this, String.format("[%s] Received: %s", topic, strMsg));
		processDiskCleanup(strMsg);
	}

	public void processDiskCleanup(final String message) {
		if (!StringUtils.isBlank(message)) {
			JSONObject json = JSONObject.fromObject(message);
			if (json != null && json.containsKey("hostname") && json.containsKey("name")) {
				String hostname = json.getString("hostname");
				try {
					String triggerName = json.getString("name");

					String prefix = "Free disk space is less than ";
					String infix = " on volume ";
					int pos = triggerName.indexOf(infix);
					if (pos < 0 || prefix.length() >= pos) {
						LOG.ERROR(this, "Failed to parse trigger name [" + triggerName + "]");
						return;
					}
					// convert from "xx%" to "xx"
					String threshold = triggerName.substring(prefix.length(), pos - 1);
					String root = triggerName.substring(pos + infix.length());

					String az = json.getString("az");
					String eventId = json.containsKey("event") ? json.getString("event") : null;
					String alertId = StringUtils.isBlank(az) || StringUtils.isBlank(eventId)
							? UUID.randomUUID().toString() : az + eventId;
					String fqdn = hostname;

					Alert alert = new Alert();
					alert.setAlertId(alertId);
					alert.setGroupId("DiskCleanup");
					alert.setType("DiskCleanup");
					alert.setSource("Kafka");
					alert.setTargetId(fqdn);
					alert.setLevel("Default");
					JSONObject jsonObject = new JSONObject();
					jsonObject.put("assetid", "");
					alert.setExtension(jsonObject.toString());
					alert.setPayload(message);

					EntityResponse r = new EntityResponse("cleanupDisk", fqdn, null, null, null);
				    r.setUser(WorkflowConstants.WORKFLOW_EXECUTION_ENGINE_ADMIN_USER);
					if (JobsManager.getInstance().isHealthy(r)) {
						alert.setState(Alert.STATES.ACCEPTED.toString());
						if (AlertAccess.insert(alert)) {
							LOG.INFO(this, "Accepted alert for disk cleanup: " + fqdn);
						} else {
							LOG.ERROR(this, "Failed accepting alert for disk cleanup: " + fqdn);
							return;
						}

						String workflowDefinitionKey = WorkflowConstants.WORKFLOW_DISK_CLEANUP;
//						JobsManager.getInstance().cleanupDisk(r, fqdn, null, root, threshold, az, null);
						WorkflowManager.instance().scheduleWorkflow(r, null, WorkflowConstants.WORKFLOW_PROJECT_CRP_ID, workflowDefinitionKey, "{\"fqdn\":\"" + fqdn + "\",\"az\":\""+az+"\","+"\"threshold\":"+Integer.parseInt(threshold)+",\"root\":"+"\""+root+"\"}");
						LOG.INFO(this, "Initiating diskCleanup job: " + r.getId() + " for " + fqdn);
						
						AlertAccess.updateExtension(alert, "jobId", r.getId());
					} else {
						alert.setState(Alert.STATES.DECLINED.toString());
						if (AlertAccess.insert(alert)) {
							LOG.INFO(this, "Declined alert for disk cleanup: " + fqdn);
						} else {
							LOG.ERROR(this,
									"Failed to update db with Declined status for alerted disk cleanup: " + fqdn);
						}
					}

				} catch (Exception xe) {
					LOG.ERROR(KafkaDiskCleanupConsumer.class, xe, "Failure initiating diskCleanup job: " + hostname);
				}
			}
		}
	}

}
