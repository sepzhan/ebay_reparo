package com.ebay.cloud.reparo.jobs.bmmaintenance;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

public class ValidatePodsTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.ValidatePodsTask", "POD_PING_CHECK");

	public static Entity describe() {
		return DescribeUtils.describeStage("ValidatePodsTask", Entity.TESS_SERVICE, "Ping and verify if pods are all up.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		final JSONObject jsonResult = ctx.getJsonResult();
		final JSONObject jsonInput = ctx.getJsonInput();
		String assetid = jsonInput.getString(JobConstants.ASSET);
		String target = jsonInput.getString(JobConstants.NODE_SERVER);

		try {
			rt.start();
			String nodeid = ValidateVMsTask.getNodeId(target);
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_POD_PING_CHECK);
			ctx.setResult(jsonResult);

			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "There are no target(s) available for fqdn");
				return false;
			}

			if (jsonResult.containsKey(JobConstants.POD_MAP)) {
				Thread.sleep(60000);
				Gson gson = new Gson();
				Type hmType = new TypeToken<HashMap<String, String>>() {}.getType();
				HashMap<String, String> pingMap = gson.fromJson(jsonResult.getString(JobConstants.POD_MAP), hmType);
				
				List<String> cassandraPods = new ArrayList<String>();
				if (jsonResult.containsKey(JobConstants.CASSANDRA_PODS)) {
					@SuppressWarnings("unchecked")
					List<String> cp = (List<String>) jsonResult.get(JobConstants.CASSANDRA_PODS);
					cassandraPods = cp;
				}
				List<String> dbPods = new ArrayList<String>();
				if (jsonResult.containsKey(JobConstants.DB_PODS)) {
					@SuppressWarnings("unchecked")
					List<String> dp = (List<String>) jsonResult.get(JobConstants.DB_PODS);
					dbPods = dp;
				}
				
				List<String> faultyPods = new ArrayList<String>();
				for (Map.Entry<String, String> entry : pingMap.entrySet()) {
					String pip = entry.getKey();
					String ping = entry.getValue();
					if (StringUtils.equalsIgnoreCase(ping, "true")) {
						if (!NetworkUtil.ping(pip, 1)) {
							faultyPods.add(pip);
							String insert = pip;
							String uuid = null;							
							for (String dbpod : dbPods) {
								String[] evm = dbpod.split("/");
								String ip = evm[0];
								String fqdn = evm[1];
								if (StringUtils.equals(ip, pip)) {
									uuid = "db";
									if (fqdn.startsWith("ca")) {
										uuid = "cassandra";
									}
									insert = fqdn;
									break;
								}
							}
							ValidateVMsTask.recordVmFailure(nodeid, insert, "Pod", uuid, null);
						}
					}
				}
				if (!faultyPods.isEmpty() && faultyPods.size() > 0) {
					jsonResult.put(JobConstants.FAULTY_PODS, faultyPods);
					ctx.setResult(jsonResult);
					ctx.changeJobData(JobStatusEnum.EXECUTING, faultyPods.size() + " pods up before maintenance but not pingable now: " + faultyPods.toString());
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Verified all the pods are pingable");
				}
			}

			return true;

		} catch (Exception xe) {
			String exMsg = "Exception validating Pods status.";
			LOG.ERROR(this, xe, exMsg);
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.PING.toString());
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.EXECUTING, xe, exMsg);
			return false;
		} finally {
			rt.stop();
		}
	}

}
