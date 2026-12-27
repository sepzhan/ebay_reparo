package com.ebay.cloud.reparo.messaging.kafka;

import java.util.Date;

import org.apache.commons.lang.StringUtils;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.api.Jobs;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.TapperJobDAO;
import com.ebay.cloud.reparo.db.mongo.TapperJobDo;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.ebay.cloud.reparo.workflow.WorkflowConstants;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import net.sf.json.JSONObject;

public class KafkaTapperAlertConsumer implements IKafkaConsumer {
	public static final boolean KAFKA_TAPPER_ALERT_CONSUMER_ENABLE = PaasContext
			.getBooleanProperty("kafka.tapper.alert.listener.enable", false);

	public static final String supportedVersion = "0.1";

	@Override
	public void process(String topic, byte[] message) {
		String strMsg = new String(message);
		LOG.INFO(this, String.format("[%s] Received: %s", topic, strMsg));
		if (StringUtils.isBlank(strMsg)) {
			return;
		}
		processTapperAlert(strMsg);
	}

	public static String processTapperAlert(String message) {
		return TapperManager.instance().handle(message);
	}

	public static class TapperManager {
		private TapperManager() {
			try {
				initialize();
			} catch (Exception e) {
				LOG.ERROR(this, e, "Initalize Tapper Manager Failue.");
			}
		}

		private static class Instance {
			private static final TapperManager INSTANCE = new TapperManager();
		}

		public static TapperManager instance() {
			return Instance.INSTANCE;
		}

		private void initialize() {
		}

		public String handle(String message) {
			ObjectNode result = new ObjectNode(JsonNodeFactory.instance);
			ObjectNode resultPayload = new ObjectNode(JsonNodeFactory.instance);

			ObjectNode alertJson = JacksonUtil.readValue(message, ObjectNode.class);

			if (alertJson == null) {
				LOG.ERROR(KafkaTapperAlertConsumer.class, "Failed to convert message to json: " + message);
				return "";
			}

			String jobId = "";

			if (alertJson.has("version")) {
				String version = alertJson.get("version").asText();
				if (!StringUtils.equalsIgnoreCase(version, supportedVersion)) {
					LOG.WARN(KafkaTapperAlertConsumer.class,
							String.format("Message with un-supported version detected: %s, current version: %s",
									message, supportedVersion));
				}

				jobId = alertJson.get("job-id").asText();
				result.put("version", supportedVersion);
				result.put("type", "tapper-alert-result");

				if (StringUtils.equals(jobId, "2")) {
					resultPayload.put("ticket", "");
					resultPayload.put("result-code", "FAILURE");
				} else {
					resultPayload.put("ticket", "CHNGE00000" + jobId);
					resultPayload.put("result-code", "SUCCESS");
				}
				resultPayload.put("message", "");

				result.put("payload", resultPayload);
			} else {
				jobId = alertJson.fields().next().getKey();
				// ObjectNode payload = (ObjectNode) alertJson.get(jobId);

				// {
				// "job-id":"100",
				// "ticket":"",
				// "status":"SUCCESS",
				// "mod-data":""
				// }

				// if (StringUtils.equals(jobId, "2")) {
				// resultPayload.put("ticket", "");
				// resultPayload.put("result-code", "FAILURE");
				// } else {
				// resultPayload.put("ticket", "CHNGE00000" + jobId);
				// resultPayload.put("result-code", "SUCCESS");
				// }
				// resultPayload.put("message", "");
				// result.put(jobId, resultPayload);

				if (StringUtils.equals(jobId, "2")) {
					result.put("job-id", jobId);
					result.put("ticket", "");
					result.put("status", "FAILURE");
					result.put("mod-data", "");
					result.put("module", "REPARO");
				} else {
					result.put("job-id", jobId);
					result.put("ticket", "CHNGE00000");
					result.put("status", "SUCCESS");
					result.put("mod-data", "");
					result.put("module", "REPARO");
				}
			}

			if (PaasContext.getBooleanProperty("tapper.kafka.triggerjob.enabled", false)) {
				try {
					TapperJobDo tapperJobDo = TapperJobDAO.getInstance().findJob(jobId);
					Boolean previousDoneJobFound = false;
					if (tapperJobDo != null) {
						previousDoneJobFound = JobsManager.getInstance().isJobDone(tapperJobDo.getJobId());
					}
					if (tapperJobDo == null || previousDoneJobFound) {
						final EntityResponse r = new EntityResponse("TapperPortRemediation", "", null, null, null);
						r.setUser(WorkflowConstants.WORKFLOW_EXECUTION_ENGINE_ADMIN_USER);

						String clusterName = SchedulerManager.getClusterName();
						String projectId = PaasContext.getProperty("tapper.kafka.project.id",
								"eefc2f47a79b460e9b1e40442f1010af");
						String workflowJobName = PaasContext.getProperty("tapper.kafka.default.workflow.name",
								"TapperPortRemediation");

						JSONObject jobInput = new JSONObject();
						jobInput.put("tapperJobId", jobId);

						JobsManager.getInstance().scheduleWorkflow(r, clusterName, projectId, workflowJobName,
								jobInput.toString(), false);
						if (StringUtils.isBlank(r.getId())) {
							throw new Exception(
									String.format("Failed to trigger workflow job by tapper alert[id: %s]", jobId));
						}
						String workflowJobId = r.getId();
						LOG.INFO(this, String.format("%s workflow triggered by tapper alert[id: ] with job id %s",
								workflowJobName, jobId, workflowJobId));

						// Database
						tapperJobDo = new TapperJobDo();
						tapperJobDo.setId(jobId);
						tapperJobDo.setJobId(workflowJobId);
						tapperJobDo.setPayload(message);
						tapperJobDo.setCreatedDate(new Date());
						if (!previousDoneJobFound) {
							TapperJobDAO.getInstance().create(tapperJobDo);
						} else {
							TapperJobDAO.getInstance().update(tapperJobDo);
						}
					}

					// Callback
					result.put("reparo-job-id", tapperJobDo.getJobId());

				} catch (Exception e) {
					LOG.ERROR(this, e, "Failed to trigger summer workflow job by tapper alert[id: %s]");
				}
			}

			if (PaasContext.getBooleanProperty("tapper.kafka.responce.enabled", false)) {
				KafkaProducerInitializer.getInstance().getKafkaRheosManager()
						.send(KafkaRheosProducerManager.TOPIC_TAPPER_ALERTS_RESULT, result.toString());
			} else if (PaasContext.getBooleanProperty("tapper.kafka.responce.callback.enabled", false)) {
				String url = PaasContext.getProperty("tapper.kafka.responce.callback.url",
						"http://10.169.109.220:6000/tapper/0.1/callback");
				// url =
				// PaasContext.getProperty("tapper.kafka.responce.callback.url",
				// "http://127.0.0.1:5000/jobs/test");
				try {
					String resp = callback(url, result.toString());
					LOG.INFO(this, "Response from tapper: " + resp);
				} catch (Exception e) {
					LOG.ERROR(this, e, String.format("Failed to do the call back to tapper with url(%s) and body(%s)",
							url, result.toString()));
				}
			}
			return result.toString();
		}

		public String callback(String urlstr, String requestBody) throws Exception {
			final StringEntity httpEntity = new StringEntity(requestBody, "UTF-8");
			httpEntity.setContentType("application/json");

			return NetworkUtil.perform(urlstr, httpEntity, OpType.POST, null, null, null, null, null,
					NetworkUtil.POST_TIMEOUT, true);

		}
	}
}
