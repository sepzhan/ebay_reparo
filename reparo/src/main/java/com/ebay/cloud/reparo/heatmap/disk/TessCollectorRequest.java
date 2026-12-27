package com.ebay.cloud.reparo.heatmap.disk;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.heatmap.util.PrometheusMetric;
import com.ebay.cloud.reparo.heatmap.util.PrometheusMetricNode;
import com.ebay.cloud.reparo.heatmap.util.PrometheusMetricParser;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

public class TessCollectorRequest implements CollectorRequest {

	private static final String TESS_METRICS_URL = PaasContext.getProperty("heatmap.disk.tess.url", "http://%s:10557/metrics");
	private String assetid;
	private String tessnode ;
	private String formatedResult;
	
	
	private static final String TESS_SMART_METRIC_NAME = "node_problem_detector_disk_info";
	private static final String TESS_SMART_METRIC_ATTR_NAME = "node_problem_detector_disk_attribute";
	
	public  TessCollectorRequest(String assetid,String hostname) {
		this.assetid = assetid;
		tessnode = hostname;
	}
	
	
	@Override
	public String getTarget() {
		return assetid;
	}

	@Override
	public void performCheck() {
		String urlstr = String.format(TESS_METRICS_URL, tessnode);
		try {
			String metrics = NetworkUtil.performTessMetric(urlstr, null, OpType.GET, null, null,NetworkUtil.TESS_TIMEOUT, false);
			if(StringUtils.isNotBlank(metrics)){
				PrometheusMetricParser parser = new PrometheusMetricParser();
				PrometheusMetric metric = parser.parse(metrics);
				List<PrometheusMetricNode> smartNodes =  metric.getNodesByMetricName(TESS_SMART_METRIC_NAME);
				JsonObject result = new JsonObject();
				JsonObject diskCheckResult = new JsonObject();
				JsonArray disksArray = new JsonArray();
				for(PrometheusMetricNode sn : smartNodes){
					JsonObject diskJsonObject = new JsonObject();
					Map<String, String> labelMap = sn.getLabelMap();
					String device = labelMap.get("device");
					String firmware_version = labelMap.get("Firmware_Version");
					String serial_number = labelMap.get("Serial_Number");
					String health_status = labelMap.get("SMART_overall_health");
					String device_model = labelMap.get("Device_Model");
					
					diskJsonObject.addProperty("disk", device);
					diskJsonObject.addProperty("label", device);
					diskJsonObject.addProperty("smart_health", health_status);
					diskJsonObject.addProperty("Device Model", device_model);
					diskJsonObject.addProperty("Serial Number", serial_number);
					diskJsonObject.addProperty("firmwareVersion", firmware_version);
					Map<String, String> queryLabelMap = new HashMap<>();
					queryLabelMap.put("device", device);
					List<PrometheusMetricNode> attrNodes = metric.getNodesByMetricLabels(TESS_SMART_METRIC_ATTR_NAME, queryLabelMap);
					JsonArray attrArray = new JsonArray();
					for(PrometheusMetricNode aNode: attrNodes){
						JsonObject nodeJson = new JsonObject();
						for(Map.Entry<String, String> entry : aNode.getLabelMap().entrySet()){
							nodeJson.addProperty(entry.getKey(), entry.getValue());
						}
						nodeJson.addProperty("RAW_VALUE", aNode.getValue());
						attrArray.add(nodeJson);
					}
					diskJsonObject.add("attributes", attrArray);
					disksArray.add(diskJsonObject);
					
				}
				diskCheckResult.add("smart check result", disksArray);
				diskCheckResult.addProperty("disk_error", false);
				result.add("disk_check_result", diskCheckResult);
				formatedResult = result.toString();
				LOG.INFO(this, "formated disk result "+formatedResult);
				
			}
		} catch (Exception e) {
			LOG.ERROR(this, String.format("error loading tess metrics with url %s", urlstr));
		}

	}

	@Override
	public String getCheckResult() {
		
		return formatedResult;
	}

}
