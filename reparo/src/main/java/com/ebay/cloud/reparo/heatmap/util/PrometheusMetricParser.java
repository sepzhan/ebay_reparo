package com.ebay.cloud.reparo.heatmap.util;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;


/***
 * parse metrics reported from Prometheus
 * @author lege
 *
 */
public class PrometheusMetricParser {
	
	private static final String test_path = "./promethuesu.payload";
	
	/**
	 * parse the payload
	 * @return
	 * @throws IOException 
	 * @throws NumberFormatException 
	 */
	public  PrometheusMetric parse(String payload) throws Exception{
		InputStream ins = new ByteArrayInputStream(payload.getBytes());
		BufferedReader bufferedReader = new BufferedReader(new InputStreamReader(ins));
		return parse(bufferedReader);
	}
	
	
	public PrometheusMetric parse(InputStream inStream) throws Exception{
		BufferedReader bufferedReader = new BufferedReader(new InputStreamReader(inStream));
		return parse(bufferedReader);
	}
	
	
	
	private PrometheusMetric parse(BufferedReader bufferedReader) throws Exception{
		PrometheusMetric prometheusMetric = new PrometheusMetric();
		String line = null;
		while(null != (line = bufferedReader.readLine())){
			if(StringUtils.startsWith(line, "#"))
				continue;
			int labelStartIndex = line.indexOf("{");
			int labelEndIndex = line.indexOf("}");
			String metricName = "";
			double value = 0.0d;
			PrometheusMetricNode node = new PrometheusMetricNode();
			if (labelStartIndex == -1 || labelEndIndex == -1){
				metricName = line.split("\\s+")[0];
				try {
					value =  Double.valueOf(line.split("\\s+")[1]);
				} catch (Exception e) {
					//ignore
				}
				
			}else{
				metricName = line.substring(0,labelStartIndex);
				try {
					value = Double.valueOf(line.substring(labelEndIndex+1));
				} catch (Exception e) {
					//ignore
				}
				String labelStr= "";
				node.setValue(value);
				labelStr = line.substring(labelStartIndex+1,labelEndIndex);
				String labels [] = labelStr.split("\",");
				for(String label : labels){
					String label_value [] = label.split("=");
					node.addLabel(label_value[0], StringUtils.strip(label_value[1], "\""));
				}
			}
			node.setMetricName(metricName);
			prometheusMetric.addNode(node);
			
			
		}
		return prometheusMetric;
	}
	
	
	public static void main(String args[]){
		PrometheusMetricParser parser = new PrometheusMetricParser();
		try {
			PrometheusMetric metric = parser.parse(PrometheusMetric.class.getResourceAsStream(test_path));
			String metricName = "node_problem_detector_disk_kernel_error";
			Map<String,String> labels =new HashMap<String,String>(){{
			    put("device", "/dev/sda");
			}};
			List<PrometheusMetricNode>  nodes = metric.getNodesByMetricName("http_response_size_bytes");
			
			for(PrometheusMetricNode node : nodes){
				System.out.println(node.getLabelMap()+":"+node.getValue());
			}
			
		} catch (NumberFormatException e) {
			// TODO Auto-generated catch block
			e.printStackTrace();
		} catch (IOException e) {
			// TODO Auto-generated catch block
			e.printStackTrace();
		} catch (Exception e) {
			// TODO Auto-generated catch block
			e.printStackTrace();
		}
		
	}
}
