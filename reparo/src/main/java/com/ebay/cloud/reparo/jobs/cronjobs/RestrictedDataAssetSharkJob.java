package com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.dbutils.ResultSetHandler;
import org.apache.commons.collections.ListUtils;

import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.powermanagement.PowerManagementDao;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;


/**
 * RestrictedDataAssetShark: Identify assets that contain restricted data and record in DB
 * 
 */
public class RestrictedDataAssetSharkJob extends CronJob implements SchedulerJob {
	private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
	public static final String OWNER = "JOB_RESTRICTEDDATAASSETSHARK";
	
	public static void setScheduler(SchedulerManager scheduler) {
		s_scheduler = scheduler;
	}

	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(),
				DescribeUtils.JOB_TYPE_SHARK, null, PaasContext.getProperty("job.RestrictedDataAssetShark.describe"));
	}

	@Override
	public void execute(ExecutionContext ctx) throws JobException {
		PaasResponse r = new EntityResponse(JobsCronManager.JOB_RESTRICTEDDATAASSETSHARK, JobsCronManager.JOB_RESTRICTEDDATAASSETSHARK, null, null, null);
		r.setUser(OWNER);
		CronContext cronContext=null;
		try {
			if (!JobUtil.acquireLockForCronJob(r, JobsCronManager.JOB_RESTRICTEDDATAASSETSHARK)){
				return;
			}
			cronContext = new CronContext(ctx, s_scheduler);
			if (!isValid(ctx, cronContext, JobsCronManager.JOB_RESTRICTEDDATAASSETSHARK)) {
				LOG.WARN(this, "Restricted Data Asset Shark NOT PERFORMING tasks, Reparo is not healthy or a site outage is in effect.");
				return;
			}
		} catch (final Exception e) {
			throw new JobException("Failure initializing CronContext", e);
		}

		final JSONObject jsonResult = cronContext.getJsonResult();

		final long curTime = (new Date()).getTime() / 1000;
		jsonResult.put(JobConstants.START_TIME, curTime);
		
		try {
			HashMap<String,String> rnpci = new HashMap<String,String>();			
			HashMap<String,String> pci = new HashMap<String,String>();
			identifyGlobalSecureAssets(rnpci);
			identifyC3Assets(rnpci, pci);
			insertRestrictedDataAssets(rnpci, pci);
		} catch (Exception ex) {
			LOG.ERROR(this, ex, "RestrictedDataAssetSharkJob failed with the exception: " + ex.getMessage());
		}
	}

	public void identifyGlobalSecureAssets(HashMap<String, String> rnpci) throws Exception {
		List<String> assets = StateServer.getInstance().globalSecureAssets();
		for (String asset : assets) {
			rnpci.put(asset, "RR-Globbal-Secure");
		}
		LOG.INFO(this, assets.size() + " global secure assets found in CMS");
	}

	public void identifyC3Assets(HashMap<String, String> rnpci, HashMap<String, String> pci) throws Exception {
		StateServer.getInstance().c3SecureAssets("RNPCI", rnpci);
		LOG.INFO(this, rnpci.size() + " c3 and secure rnpci secure assets found in CMS");
		StateServer.getInstance().c3SecureAssets("PCI", pci);
		LOG.INFO(this, pci.size() + " c3 pci secure assets found in CMS");
	}

	public void insertRestrictedDataAssets(HashMap<String, String> rnpci, HashMap<String, String> pci) throws Exception {
		List<String> dbList = dbList();
		List<String> cmsList = new ArrayList<String>();
		for (Map.Entry<String, String> entry : rnpci.entrySet()) {
			cmsList.add(entry.getKey());
		}
		for (Map.Entry<String, String> entry : pci.entrySet()) {
			cmsList.add(entry.getKey());
		}
		LOG.INFO(this, cmsList.size() + " total secure assets found in CMS");
		if (dbList.size() > 0) {
			@SuppressWarnings("unchecked")
			List<String> common = ListUtils.intersection(cmsList, dbList);
			LOG.INFO(this, common.size() + " common secure assets found");
			if (common.size() > 0) {
				@SuppressWarnings("unchecked")
				List<String> newFromCms = ListUtils.subtract(cmsList, common);
				LOG.INFO(this, newFromCms.size() + " new secure assets found from CMS: " + newFromCms);
				//insert only diff in DB
				for (String s : newFromCms) {
					String vpc = null;
					String rr = null;
					if (rnpci.containsKey(s)) {
						vpc = "RNPCI";
						rr = rnpci.get(s);
					} else {
						vpc = "PCI";
						rr = pci.get(s);
					}				
					addAsset(s, vpc, rr);
				}
			}
		} else {
			//insert whole cmsList i.e merged maps (rnpci and pci)
			for (Map.Entry<String, String> entry : rnpci.entrySet()) {
				addAsset(entry.getKey(), "RNPCI", entry.getValue());
			}
			for (Map.Entry<String, String> entry : pci.entrySet()) {
				addAsset(entry.getKey(), "PCI", entry.getValue());
			}
		}
	}
	
	public List<String> dbList() throws Exception {
		LOG.INFO(PowerManagementDao.class, "Fetching all secure assets from DB");
		String findSql="select * from reparo_restricted_data_assets";
		try {
			List<String> assetList = DBAccess.query(assetListHandler(), findSql);
			LOG.INFO(this, assetList.size() + " secure assets found in DB");
			return assetList;
			
		} catch(Exception e) {
			LOG.ERROR(this, e, "Failure querying assets from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public void addAsset(String asset, String vpc, String rr) throws Exception {
		String insertSql="insert into reparo_restricted_data_assets(assetid,vpc,reserved_resource,date_created) values(?,?,?,?)";
		
		try {
			int rowsUpdated = DBAccess.update(insertSql,
					asset,
					vpc,
					rr,
					new java.sql.Timestamp(System.currentTimeMillis()));
			if (rowsUpdated <= 0) {
                throw new Exception("Failure inserting " + asset + " details. update returned " + rowsUpdated);
			}

		} catch(Exception e) {
			LOG.ERROR(this, e, "Failure inserting " + asset + " details."+e.getMessage());
			//throw e;
		}
	}
	
	public static String existsInDB(String assetid) throws Exception {
		String findSql="select vpc from reparo_restricted_data_assets where assetid=?";
		try {
			return DBAccess.query(firstStringHandler("vpc"), findSql, assetid);
		} catch(Exception e) {
			LOG.ERROR(RestrictedDataAssetSharkJob.class, e, "Failure querying asset: "+e.getMessage());
			//throw e;
		}
		return null;
	}

	private static ResultSetHandler<List<String>> assetListHandler() {
		return rs -> {
			List<String> assetList = new ArrayList<String>();
			while (rs.next()) {
				assetList.add(rs.getString("assetid"));
			}
			return assetList;
		};
	}

	private static ResultSetHandler<String> firstStringHandler(final String columnName) {
		return rs -> {
			String value = null;
			while (rs.next()) {
				value = rs.getString(columnName);
			}
			return value;
		};
	}
	
}