package com.ebay.cloud.reparo.messaging.kafka;

import java.net.URLEncoder;
import java.util.UUID;

// import org.apache.commons.codec.binary.Base64;
import org.apache.commons.lang3.StringUtils;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.XStreamReader;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.messaging.CapAddUtil;
import com.ebay.cloud.reparo.messaging.ZabbixTriggerMessageExtractor;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.workflow.WorkflowConstants;
import com.ebay.cloud.reparo.workflow.WorkflowManager;

public class KafkaDeadHypervisorConsumer implements IKafkaConsumer {
	public static final boolean KAFKA_DEADHYPERVISOR_CONSUMER_ENABLE = PaasContext
			.getBooleanProperty("kafka.deadhypervisor.listener.enable", false);

	@Override
	public void process(String topic, byte[] message) {
		String strMsg = new String(message);
		LOG.INFO(this, String.format("[%s] Received: %s", topic, strMsg));
		String host = ZabbixTriggerMessageExtractor.extractMessage(strMsg, "hostname", topic);
		String hostGroup = ZabbixTriggerMessageExtractor.extractMessage(strMsg, "hostgroup", topic);
		String az = ZabbixTriggerMessageExtractor.extractMessage(strMsg, "az", topic);
		String eventId = ZabbixTriggerMessageExtractor.extractMessage(strMsg, "event", topic);
		String alertId = StringUtils.isBlank(az) || StringUtils.isBlank(eventId) ? UUID.randomUUID().toString()
				: az + eventId;

		if (StringUtils.equalsIgnoreCase("infra-hv", hostGroup)) {
			processDeadInfraHypervisor(host, topic, alertId, strMsg);
		} else {
			processDeadHypervisor(host, topic, alertId, strMsg);
		}
	}

	public void processDeadInfraHypervisor(final String host, final String topic, final String alertId,
			final String message) {
		LOG.INFO(KafkaDeadHypervisorConsumer.class, "Failure initiating fix infra hypervisor job: " + host);

		String workflowDefinitionKey = WorkflowConstants.WORKFLOW_INFRAHV_REMEDIATION;
		final EntityResponse r = new EntityResponse(workflowDefinitionKey, "", null, null, null);
		r.setUser(WorkflowConstants.WORKFLOW_EXECUTION_ENGINE_ADMIN_USER);

		WorkflowManager.instance().scheduleWorkflow(r, null, WorkflowConstants.WORKFLOW_PROJECT_CRP_ID, workflowDefinitionKey, "{\"infrahv\":\"" + host + "\"}");
		String jobid = r.getId();
		if (StringUtils.isNotBlank(jobid) && jobid.contains("WorkFlowJob")) {
			LOG.INFO(this,
					"remediation workflow Job kicked off, Job id: " + jobid + " for process " + workflowDefinitionKey);
		} else {
			LOG.ERROR(this, "Could not kick off remediation workflow Job: " + workflowDefinitionKey);
		}
	}

	public void processDeadHypervisor(final String host, final String topic, final String alertId,
			final String message) {
		if (StringUtils.isBlank(host) || StringUtils.isBlank(message)) {
			CapAddUtil capAddutil = new CapAddUtil();
			capAddutil.sendFailureEmailNotification(
					new Exception("Failure initiating fixc3hypervisor job corrupt message."), message);
			return;
		}

		try {
			String type = topic;
			if (topic.equals(PaasContext.getProperty("kafka.rheos.deadhypervisor.down.topic", "misc.crossdcs.c3.down_hypervisor"))) {
				type = "HypervisorDown";
			} else if (topic
					.equals(PaasContext.getProperty("kafka.rheos.deadhypervisor.readonly.topic", "misc.crossdcs.c3.readonly_hypervisor"))) {
				type = "HypervisorReadOnly";
			}
			String baseurl = PaasContext.getProperty("reparo.uri") + "/reparo";
			baseurl = baseurl + "/remediate/fixC3Hypervisor/" + URLEncoder.encode(host, "UTF-8") + "?output=json&type="
					+ URLEncoder.encode(type, "UTF-8") + "&alert=" + URLEncoder.encode(alertId, "UTF-8");

			// String authuser = PaasContext.getProperty("kafka.fixc3hypervisor.username", "_STRATUS_IAAS");
			// String authpass = PaasContext.getProperty("kafka.fixc3hypervisor.password",
			// 		"eB@y#2016");
			// String authkey = new String(Base64.encodeBase64((authuser + ":" + authpass).getBytes()));
			String tfToken = DefaultPerfromRequest.getTrustFabricToken();
			if (StringUtils.isBlank(tfToken)) {
				throw new IllegalStateException("TrustFabric token is unavailable");
			}

			String params = "reason=" + "KafkaEvent:" + host + " not reachable";
			StringEntity httpEntity = new StringEntity(params, "UTF-8");
			httpEntity.setContentType("application/x-www-form-urlencoded");

			// String result = NetworkUtil.perform(baseurl, httpEntity, NetworkUtil.OpType.POST, authkey, authuser, null,
			// 		null, null, NetworkUtil.DATA_TIMEOUT, false);
			String result = NetworkUtil.perform(baseurl, httpEntity, NetworkUtil.OpType.POST, null, null, null,
					null, "Bearer " + tfToken, null, NetworkUtil.DATA_TIMEOUT, false);
			EntityResponse response = (EntityResponse) XStreamReader.fromJSON(EntityResponse.class, result);
			if (response == null) {
				LOG.ERROR(KafkaDeadHypervisorConsumer.class, "Failure initiating fixc3hypervisor job: " + baseurl);
				CapAddUtil capAddutil = new CapAddUtil();
				capAddutil.sendFailureEmailNotification(new Exception("Failure initiating fixc3hypervisor job"),
						message);
			} else {
				LOG.INFO(KafkaDeadHypervisorConsumer.class,
						"Initiating fixc3hypervisor job: " + response.getId() + " for " + baseurl);
			}
		} catch (Exception e) {
			LOG.ERROR(KafkaDeadHypervisorConsumer.class, e, "Failure initiating fixc3hypervisor job: " + host);
			CapAddUtil capAddutil = new CapAddUtil();
			capAddutil.sendFailureEmailNotification(e, message);
		}
	}

}
