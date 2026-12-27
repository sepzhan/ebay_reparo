package com.ebay.cloud.reparo.util;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC.BMCFade;
import com.ebay.cloud.reparo.stateserver.StateConstants;

import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.common.AttributesBuilder;
import io.opentelemetry.api.logs.LogRecordBuilder;
import io.opentelemetry.exporter.otlp.http.logs.OtlpHttpLogRecordExporter;
import io.opentelemetry.exporter.otlp.http.logs.OtlpHttpLogRecordExporterBuilder;
import io.opentelemetry.sdk.logs.LogRecordProcessor;
import io.opentelemetry.sdk.logs.SdkLoggerProvider;
import io.opentelemetry.sdk.logs.SdkLoggerProviderBuilder;
import io.opentelemetry.sdk.logs.export.BatchLogRecordProcessor;
import io.opentelemetry.sdk.logs.export.BatchLogRecordProcessorBuilder;
import io.opentelemetry.sdk.logs.export.LogRecordExporter;
import io.opentelemetry.sdk.resources.Resource;
import org.json.JSONObject;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class SherlockClient {
	public static void exportLogs(String endpoint, String applicationId, Resource resource, List<Map<String, Object>> events, int maxBatchSize) {
		LogRecordProcessor logRecordProcessor = null;
		try {
			// Create a logging exporter
			OtlpHttpLogRecordExporterBuilder exporterBuilder = OtlpHttpLogRecordExporter.builder()
					.setEndpoint(endpoint)
					.setCompression("gzip")
					.addHeader("Authorization", "Bearer " + applicationId);
			LogRecordExporter exporter = exporterBuilder.build();
			// Create a batch log record processor builder
			BatchLogRecordProcessorBuilder batchLogProcessorBuilder = BatchLogRecordProcessor.builder(exporter);
			batchLogProcessorBuilder.setMaxExportBatchSize(maxBatchSize);
			logRecordProcessor = batchLogProcessorBuilder.build();
			SdkLoggerProviderBuilder sdkLoggerProviderBuilder = SdkLoggerProvider.builder();
			sdkLoggerProviderBuilder.setResource(resource);
			SdkLoggerProvider provider = sdkLoggerProviderBuilder.addLogRecordProcessor(logRecordProcessor).build();
			for (Map<String, Object> event : events) {
				LogRecordBuilder logRecordBuilder = provider.loggerBuilder("").build().logRecordBuilder();
				logRecordBuilder.setEpoch(Instant.now());
				logRecordBuilder.setBody("");
				AttributesBuilder attributesBuilder = Attributes.builder();
				for (Map.Entry<String, Object> entry : event.entrySet()) {
					if (entry.getValue() instanceof Integer) {
						attributesBuilder.put(entry.getKey(), ((Integer) entry.getValue()));
					} else if (entry.getValue() instanceof Double) {
						attributesBuilder.put(entry.getKey(), ((Double) entry.getValue()));
					} else if (entry.getValue() instanceof Boolean) {
						attributesBuilder.put(entry.getKey(), ((Boolean) entry.getValue()));
					} else {
						attributesBuilder.put(entry.getKey(), entry.getValue().toString());
					}
				}
				logRecordBuilder.setAllAttributes(attributesBuilder.build());
				logRecordBuilder.emit();
			}
		} finally {
			// Shut down the exporter
			if (logRecordProcessor != null) {
				logRecordProcessor.forceFlush();
				logRecordProcessor.close();
			}
		}
	}


	public static void pushSDRSensorToSherlock(BMCFade asset, String sensors) throws Exception {
		// endpoint is the URL of the logging service
		// prod: http://ingress.sherlock-service.tess.io/api/signals/v3/events
		// qa: http://ingress.sherlock-service.qa.ebay.com/api/signals/v3/events;
		String endpoint = "http://ingress.sherlock-service.tess.io/api/signals/v3/events";
		// applicationId is the unique identifier of the application, it is used for authZ
		String applicationId = "urn:ebay-marketplace-consumerid:359689c2-40cd-4a5a-a88f-67303cada717";
		// export sample code
		// sherlock is the namespace, test is the schema, testOTelJavaSDK is the name, they are required fields
		Resource resource = Resource.create(Attributes.builder()
				.put("_namespace_", "reparotess")
				.put("_schema_", "sdrsensor")
				.build());

		List<Map<String, Object>> events = new ArrayList<>();
		String asset_id = asset.getAssetId();
		EntityResult indexedResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:" + asset_id.toLowerCase(), 1, false);
		if (null != indexedResult && null != indexedResult.getSingle()) {
			Entity indexedEntity = indexedResult.getSingle();
			String rack_id = indexedEntity.get(StateConstants.RACKID);
			String sku = indexedEntity.get(StateConstants.SKU);
			String serial = indexedEntity.get(StateConstants.SERIAL);
			String manufacturer = indexedEntity.get(StateConstants.MANUFACTURER);
			JSONObject jsonSensors = new JSONObject(sensors);
			JSONObject sensorTotalMetrics = jsonSensors.getJSONObject("sensor_totalmetrics");
			String sensorTotalMetricsStr = sensorTotalMetrics.toString();
			// produce events
			events.add(new HashMap<String, Object>() {{
				put("Asset", asset_id);
				put("Rack", rack_id);
				put("SKU", sku);
				put("SerialNumber", serial);
				put("Manufacturer", manufacturer);
				put("SensorData", sensorTotalMetricsStr);
			}});
		}
		// To enhance ingestion efficiency, the batch size should be at least 100, but ensuring that a single batch does not exceed 16MB.
		exportLogs(endpoint, applicationId, resource, events, 100);
	}

}