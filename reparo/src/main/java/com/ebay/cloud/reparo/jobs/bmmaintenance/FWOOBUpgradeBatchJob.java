package com.ebay.cloud.reparo.jobs.bmmaintenance;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobId;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.JobUtils;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSON;
import net.sf.json.JSONObject;

public class FWOOBUpgradeBatchJob implements SchedulerJob {

	private static final int BATCH_SIZE = 16;
	private static final String NEXT_ASSET_INDEX = "FirmWare upgrade.next.asset.index";
	public static final String ACTIVE_CHILDREN = "FirmWare upgrade.active.children";
	private static final String DONE_ASSETS = "FirmWare upgrade.done.assets";
	private static final String FAILED_ASSETS = "FirmWare upgrade.failed.assets";
	private static final String FAILURE_PREFIX = "FirmWare upgrade.failure.";
	private static final String SUCCESS_COUNT = "FirmWare upgrade.success.count";
	private static final String FAILURE_COUNT = "FirmWare upgrade.failure.count";

	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(), DescribeUtils.JOB_TYPE_JOB,
				null, "Perform OOB firmware upgrades in sequential batches of 16 assets.");
	}

	@Override
	public void execute(final ExecutionContext ctx) throws JobException {
		final JobStateData state = ctx.getJobStateData();
		final JSONObject input = (JSONObject) state.getJsonInput();
		JSON jsonResult = state.getJsonResult();
		JSONObject result = jsonResult instanceof JSONObject ? (JSONObject) jsonResult : new JSONObject();

		try {
			String[] assetIds = getAssetIds(input);
			JSONObject activeChildren = getActiveChildren(result);
			if (ctx.getJobStatus() == JobStatusEnum.CANCEL_IN_PROGRESS) {
				cancelActiveChildren(activeChildren);
				state.changeJobData(JobStatusEnum.CANCELLED, null, "FWOOB upgrade batch cancelled");
				SchedulerManager.getInstance().cancelJob(ctx.getJobId(), false);
				return;
			}
			pollActiveChildren(activeChildren, result);
			result.put(ACTIVE_CHILDREN, activeChildren);
			updateCounts(result);
			state.setJsonResult(result);

			if (!activeChildren.isEmpty()) {
				return;
			}

			int nextAssetIndex = result.containsKey(NEXT_ASSET_INDEX) ? result.getInt(NEXT_ASSET_INDEX) : 0;
			if (nextAssetIndex < assetIds.length) {
				int batchEnd = Math.min(nextAssetIndex + BATCH_SIZE, assetIds.length);
				for (int index = nextAssetIndex; index < batchEnd; index++) {
					scheduleChild(ctx, assetIds[index], activeChildren, result);
					result.put(NEXT_ASSET_INDEX, index + 1);
					result.put(ACTIVE_CHILDREN, activeChildren);
					updateCounts(result);
					state.setJsonResult(result);
				}
				state.changeJobData(JobStatusEnum.EXECUTING, null, "FWOOB upgrade batch scheduled for assets "
						+ (nextAssetIndex + 1) + "-" + batchEnd + " of " + assetIds.length + ". "
						+ getSummary(result, assetIds.length));
				return;
			}

			finish(ctx, result, assetIds.length);
		} catch (Exception e) {
			LOG.ERROR(this, e, "FWOOBUpgradeBatchJob failed");
			result.put(JobConstants.REASON, "FWOOB upgrade batch coordinator failed: " + e.getMessage());
			state.setJsonResult(result);
			state.changeJobData(JobStatusEnum.ERROR, e, getSummary(result, getAssetIds(input).length));
			ctx.setError();
		}
	}

	private void pollActiveChildren(JSONObject activeChildren, JSONObject result) {
		List<String> assets = new ArrayList<String>();
		for (Object key : activeChildren.keySet()) {
			assets.add(String.valueOf(key));
		}

		for (String assetId : assets) {
			try {
				String childJobId = activeChildren.getString(assetId);
				JobStatusDetails details = SchedulerManager.getInstance().getJobStatus(JobId.createFromString(childJobId));
				if (details == null || !isTerminal(details.getStatus())) {
					continue;
				}
				if (details.getStatus() == JobStatusEnum.COMPLETED) {
					appendAsset(result, DONE_ASSETS, assetId);
				} else {
					appendAsset(result, FAILED_ASSETS, assetId);
					copyFailureReason(result, assetId, details);
				}
				activeChildren.remove(assetId);
			} catch (Exception e) {
				LOG.ERROR(this, e, "Failed checking FWOOB child job for " + assetId);
			}
		}
	}

	private void copyFailureReason(JSONObject result, String assetId, JobStatusDetails details) {
		String reason = details.getStatusMsg();
		try {
			JSONObject childResult = (JSONObject) JobUtils.jsonFromText(details.getResult());
			if (childResult != null && childResult.containsKey(JobConstants.REASON)) {
				reason = childResult.getString(JobConstants.REASON);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed reading FWOOB child result for " + assetId);
		}
		result.put(FAILURE_PREFIX + assetId, StringUtils.defaultIfBlank(reason, "FirmWare upgrade failed"));
	}

	private void cancelActiveChildren(JSONObject activeChildren) {
		for (Object childJobId : activeChildren.values()) {
			try {
				SchedulerManager.getInstance().cancelJob(JobId.createFromString(String.valueOf(childJobId)), false);
			} catch (Exception e) {
				LOG.ERROR(this, e, "Failed cancelling FWOOB child job " + childJobId);
			}
		}
	}

	private void scheduleChild(ExecutionContext ctx, String assetId, JSONObject activeChildren,
			JSONObject result) {
		try {
			String rackId = StateServer.getInstance().getRack(assetId, StateServer.SOURCE.DEFAULT);
			EntityResult assetResult = StateServer.getInstance().asset(rackId, assetId, StateServer.SOURCE.DEFAULT);
			if (assetResult == null || assetResult.getTotalNum() != 1) {
				throw new IllegalArgumentException("Asset '" + assetId + "' doesn't exist in CMS");
			}
			Entity asset = assetResult.getSingle();
			EntityResponse response = new EntityResponse("fwoobupgradejob", assetId, null, null, null);
			response.setUser(ctx.getJobStateData().getOwner());
			String childJobId = JobsManager.getInstance().FWOOBUpgradeJob(response, assetId, rackId,
					asset.get(StateConstants.CLASS_OF_SERVICE));
			if (StringUtils.isBlank(childJobId)) {
				throw new IllegalStateException("Unable to acquire asset lock");
			}
			activeChildren.put(assetId, childJobId);
		} catch (Exception e) {
			appendAsset(result, FAILED_ASSETS, assetId);
			result.put(FAILURE_PREFIX + assetId,
					StringUtils.defaultIfBlank(e.getMessage(), "Unable to schedule FirmWare upgrade"));
			LOG.ERROR(this, e, "Failed scheduling FWOOB child job for " + assetId);
		}
	}

	private void finish(ExecutionContext ctx, JSONObject result, int total) throws JobException {
		updateCounts(result);
		String summary = getSummary(result, total) + ", successful assets=["
				+ result.optString(DONE_ASSETS) + "], failed assets=[" + result.optString(FAILED_ASSETS) + "]";
		ctx.getJobStateData().setJsonResult(result);
		if (result.getInt(FAILURE_COUNT) > 0) {
			result.put(JobConstants.REASON, summary);
			ctx.getJobStateData().setJsonResult(result);
			ctx.getJobStateData().changeJobData(JobStatusEnum.ERROR, null, summary);
			ctx.setError();
		} else {
			ctx.getJobStateData().changeJobData(JobStatusEnum.COMPLETED, null, summary);
			ctx.setComplete();
		}
	}

	private String[] getAssetIds(JSONObject input) {
		if (input == null || !input.containsKey(JobConstants.TARGETS)) {
			return new String[] {};
		}
		String[] assetIds = StringUtils.split(input.getString(JobConstants.TARGETS), " ,\r\n\t");
		return assetIds == null ? new String[] {} : assetIds;
	}

	private JSONObject getActiveChildren(JSONObject result) {
		Object activeChildren = result.get(ACTIVE_CHILDREN);
		return activeChildren instanceof JSONObject ? (JSONObject) activeChildren : new JSONObject();
	}

	private boolean isTerminal(JobStatusEnum status) {
		return status == JobStatusEnum.COMPLETED || status == JobStatusEnum.ERROR
				|| status == JobStatusEnum.CANCELLED || status == JobStatusEnum.WARNING
				|| status == JobStatusEnum.UNKNOWN;
	}

	private void appendAsset(JSONObject result, String key, String assetId) {
		String current = result.optString(key);
		String[] assets = StringUtils.split(current, ',');
		if (assets != null) {
			for (String asset : assets) {
				if (assetId.equals(asset)) {
					return;
				}
			}
		}
		result.put(key, StringUtils.isBlank(current) ? assetId : current + "," + assetId);
	}

	private void updateCounts(JSONObject result) {
		result.put(SUCCESS_COUNT, countAssets(result.optString(DONE_ASSETS)));
		result.put(FAILURE_COUNT, countAssets(result.optString(FAILED_ASSETS)));
	}

	private int countAssets(String assets) {
		String[] values = StringUtils.split(assets, ',');
		return values == null ? 0 : values.length;
	}

	private String getSummary(JSONObject result, int total) {
		return "success=" + countAssets(result.optString(DONE_ASSETS)) + ", failure="
				+ countAssets(result.optString(FAILED_ASSETS)) + ", total=" + total;
	}
}