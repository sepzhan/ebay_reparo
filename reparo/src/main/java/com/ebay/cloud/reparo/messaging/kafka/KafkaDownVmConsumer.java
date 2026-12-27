package com.ebay.cloud.reparo.messaging.kafka;


import java.util.List;

// import org.apache.commons.codec.binary.Base64;
import org.apache.commons.lang3.StringUtils;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.XStreamReader;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.messaging.CapAddUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

import net.sf.json.JSONObject;

public class KafkaDownVmConsumer implements IKafkaConsumer {
	public static final boolean KAFKA_DOWNVM_CONSUMER_ENABLE = PaasContext
			.getBooleanProperty("kafka.downvm.listener.enable", false);

	@Override
	public void process(String topic, byte[] message) {
		String strMsg = new String(message);
		LOG.INFO(this, String.format("[%s] Received: %s", topic, strMsg));
		processVmRemedation(strMsg);
	}

	public void processVmRemedation(final String message) {
		if (!StringUtils.isBlank(message)) {
			JSONObject json = JSONObject.fromObject(message);
			LOG.INFO(this, "process vm remedation :"+message);
			if (json != null && json.containsKey("vm_uuid") && json.containsKey("vm_ip") && json.containsKey("az") && json.containsKey("reason")) {
				List<String> rebootReasons = PaasContext.getListByComma("remediation.vm.reboot.reason");
		        if (!rebootReasons.contains(json.getString("reason"))) {
		        	LOG.INFO(this,"not supported reboot reason :"+json.getString("reason"));
		        	return ;
				}
		        
				String baseurl = PaasContext.getProperty("reparo.uri") + "/reparo";
				baseurl = baseurl + "/remediate/vmremediation/?reason=KafkaEvent&output=json";

				// String authuser = PaasContext.getProperty("kafka.fixc3hypervisor.username", "_STRATUS_IAAS");
				// String authpass = PaasContext.getProperty("kafka.fixc3hypervisor.password",
				// 		"eB@y#2016");
				// String authkey = new String(Base64.encodeBase64((authuser + ":" + authpass).getBytes()));
				String tfToken = DefaultPerfromRequest.getTrustFabricToken();
				if (StringUtils.isBlank(tfToken)) {
					throw new IllegalStateException("TrustFabric token is unavailable");
				}
				json.put("action", "reboot");
				try {
					StringEntity httpEntity = new StringEntity(json.toString(), "UTF-8");
					httpEntity.setContentType("application/json");

					// String result = NetworkUtil.perform(baseurl, httpEntity, NetworkUtil.OpType.POST, authkey, authuser, null,
					// 		null, null, NetworkUtil.DATA_TIMEOUT, false);
					String result = NetworkUtil.perform(baseurl, httpEntity, NetworkUtil.OpType.POST, null, null, null,
							null, "Bearer " + tfToken, null, NetworkUtil.DATA_TIMEOUT, false);
					EntityResponse response = (EntityResponse) XStreamReader.fromJSON(EntityResponse.class, result);
					if (response == null) {
						LOG.ERROR(this, "Failure initiating DownVmRemediationJob: " + baseurl);
						CapAddUtil capAddutil = new CapAddUtil();
						capAddutil.sendFailureEmailNotification(new Exception("Failure initiating DownVmRemediationJob, reponse is null"),
								message);
					} else {
						LOG.INFO(this,"Initiating DownVmRemediationJob : " + response.getStatus().getMessage() + " for " + baseurl);
					}
				} catch (Exception e) {
					CapAddUtil capAddutil = new CapAddUtil();
					capAddutil.sendFailureEmailNotification(
							new Exception("Failure initiating DownVmRemediationJob  corrupt message."), message);
				}
				
				
			}else{
				LOG.INFO(this, "incorrect kafka message format down vm ");
				CapAddUtil capAddutil = new CapAddUtil();
				capAddutil.sendFailureEmailNotification(
						new Exception("Failure initiating DownVmRemediationJob  corrupt message."), message);
				return;
			
			}
		}
	}

}
