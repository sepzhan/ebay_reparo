package com.ebay.cloud.reparo.jobs.tasks;

import java.util.HashMap;
import java.util.Map;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.db.UnpingableC3VMRecordsManager;
import com.ebay.cloud.reparo.db.UnpingableC3VMRecordsManager.VMRecord;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.vm.down.Topic;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class DownVmPersistenceTask {

	private static final RollingTimer Task = RollingTimer.getTimer("DownVmPersistenceTask", "Try to persistence the result of remediation into reparo db.");

	public static Entity describe() {
		return DescribeUtils.describeStage("DownVmPersistenceTask", Entity.C3_SERVICE, "Try to persistence the result of remediation into reparo db.");
	}
	
	public final boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		JSONObject jsonInput = ctx.getJsonInput();
		JSONObject jsonResult = ctx.getJsonResult();
		String topicVal = jsonResult.getString(JobConstants.VM_REMEDIATION_RESULT_TYPE);
		Topic topic = Topic.valueOf(topicVal);
		String status = null;
		if (topic.equals(Topic.VM_CANNOTFIX_NOTIFICATION))
			status = "INACTIVE";
		if (topic.equals(Topic.VM_FIXED_NOTIFICATION))
			status = "ACTIVE";
		Map<String, String> values = new HashMap<String, String>();
		values.put("state", status);
		try {
			String vmUuid = jsonInput.getString(JobConstants.UUID);
			boolean res = false;
			try {
				if (topic.equals(Topic.VM_CANNOTFIX_NOTIFICATION)) {
				} else if (topic.equals(Topic.VM_FIXED_NOTIFICATION)) {
					values.put("deleted", "1");
				}
				res = this.updateVm(vmUuid, values);
			} catch (Exception e) {
				String msg = "Vm remediation result persistence is failed.";
				ctx.changeJobData(JobStatusEnum.EXECUTING, e, msg);
				LOG.ERROR(this, msg);
				return false;
			}
			String msg = null;
			if (res) {
				msg = "Vm remediation result persistence is successful.";
			} else {
				msg = "Vm remediation result persistence is failed.";
			}
			ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
			return res;
		} catch (Exception e) {
			String msg = "Vm remediation result persistence is failed.";
			ctx.changeJobData(JobStatusEnum.EXECUTING, e, msg);
			LOG.ERROR(this, msg);
			return false;
		} finally {
			rt.stop();
		}
	}
	
	private boolean updateVm(String vmUuid, Map<String, String> values) {
		VMRecord record = UnpingableC3VMRecordsManager.getVMRecord(vmUuid);
		if (record==null) {
			throw new NullPointerException("Cannot find record in reparo db by " + vmUuid + ".");
		} else {
			return UnpingableC3VMRecordsManager.updateField(vmUuid, values);
		}
	}
	
	@SuppressWarnings("unused")
	private boolean deleteVm(String vmUuid) {
		return UnpingableC3VMRecordsManager.removeVMRecord(vmUuid, true);
	}
	
}
