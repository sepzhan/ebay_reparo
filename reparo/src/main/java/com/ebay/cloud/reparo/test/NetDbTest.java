package com.ebay.cloud.reparo.test;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.exception.ExceptionUtils;
import org.junit.Ignore;
import org.junit.Test;
import org.quartz.JobDataMap;

import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.cms.typsafe.service.CMSClientContext;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cms.CMSClient;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.cms.cmsmodel.AssetServer;
import com.ebay.cloud.reparo.cms.cmsmodel.AssetServer.TypeEnum;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.tasks.UpdateAssetAttrsTask;
import com.ebay.cloud.reparo.net.NetDbConnPool;
import com.ebay.cloud.reparo.net.NoSManager;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.util.FilerHelper;
import com.ebay.cloud.reparo.util.ProcessPayload;

public class NetDbTest {
	private static final TestManager s_tm = TestManager.getInstance();

	@Test
	public void netDbConnect() {
		Connection conn = null;
		try {
			long stTime = System.currentTimeMillis();
			conn = NetDbConnPool.getInstance().getConnection();
			s_tm.addStatus("Time taken to retrieve connection : " + (System.currentTimeMillis() - stTime) + " mSec");
			s_tm.addStatus("NetDb Connection Pool Stats: " + NetDbConnPool.getInstance().showConnections());
			assertNotNull(conn);
		} finally {
			try {
				conn.close();
			} catch (SQLException e) {
				s_tm.addStatus(" Error Occured While Closing Connection: " + e.getMessage());
			}
		}
		s_tm.addStatus(" &rarr; DONE");
	}

	@Test
	public void validateRackNet() throws Exception {
		String rack = "LVS01-01-400-2404";
		s_tm.addStatus("Validating Rack: " + rack);
		/*RackNetResult r = RackNetValidator.validateRackNetConfig(rack);
		s_tm.addStatus("Verbose Result " + r);
		assertTrue(r.isValid());
		s_tm.addStatus(" &rarr; DONE");*/
	}

	@Test
	public void derivePort() {
		String ifMac = "38:EA:A7:A4:12:5D";
		String port = NoSManager.getInstance().getPort(ifMac);
		assertNotNull(port);
		s_tm.addStatus("Port Derived For : " + ifMac + " ==> " + port);
		s_tm.addStatus(" &rarr; DONE");
	}

	@Test
	public void deriveVlan() {
		String ifMac = "38:EA:A7:A4:12:A9";
		String vlan = NoSManager.getInstance().getVlan(ifMac);
		assertNotNull(vlan);
		s_tm.addStatus("Vlan Derived For : " + ifMac + " ==> " + vlan);
		s_tm.addStatus(" &rarr; DONE");
	}

	@Ignore
	public void assetNetworkTest() throws Exception {
		s_tm.addStatus("Asset ASSET00328421 Network Test ...");
		String sNo = "USE339FFNA";
		s_tm.addStatus("Adding Port and Vlan Relationship For: " + sNo);
		String payload = new FilerHelper().getLatestPayloadFromFiler(sNo, "lvs");
		JSONObject result = new JSONObject();
        JSONArray interfaces = new ProcessPayload(payload).getAssetNetworkInfo();

		TaskStatusData taskData = new TaskStatusData("ASSET00328421", new JobDataMap());
		NoSManager.getInstance().relateIfacePortVlan(result, interfaces, taskData, "Reparo", false);
		Set<String> switches = NoSManager.getInstance().getSwitches(interfaces);
		s_tm.addStatus("Asset connected to Switch: " + switches);
		String faultDomain = new UpdateAssetAttrsTask().getFaultDomain(taskData.getId(),
				StateServer.getInstance().asset(null, taskData.getId(), SOURCE.ODB).getSingle().get("locationcode"), NoSManager
						.getInstance().getSwitches(interfaces));
		assertNotNull(faultDomain);
		assertNotNull(result.getString(JobConstants.PORT));
		assertNotNull(result.getString(JobConstants.BUBBLE));
		assertNotNull(result.getString(JobConstants.VLAN));
		s_tm.addStatus("Port: " + result.getString(JobConstants.PORT) + ", Bubble: " + result.getString(JobConstants.BUBBLE)
				+ ", Vlan: " + result.getString(JobConstants.VLAN) + ", FaultDomain: " + faultDomain);
		StateUpdate.setFaultDomain("ASSET00328421", faultDomain, "reparo", "TestCase");
		s_tm.addStatus(" &rarr; DONE");
	}

	/**
	 * Very Resource Intensive Test - Ignoring for now
	 */
	@Ignore
	public static void deriveFaultDomain() {
		try {
			String rackMo = "LVS:LVS01:01-600:13:06";
			s_tm.addStatus("Fault Domain Test : Deriving Fault Domains For Assets In Rack : " + rackMo);
			Map<String, Set<String>> rackFdDistro = new HashMap<String, Set<String>>();
			EntityResult eResult = StateServer.getInstance().assets(rackMo, true, SOURCE.ODB);

			for (Entity ent : eResult.getResult()) {
				s_tm.addStatus("Working on " + ent.getName());
				try {
					String payload = new FilerHelper().getLatestPayloadFromFiler(ent.get("serial"), rackMo.substring(0, 3)
							.toLowerCase());
					if (StringUtils.isEmpty(payload)) {
						continue;
					}
					String fd = "";
					JSONObject result = new JSONObject();
					JSONArray interfaces = new ProcessPayload(payload).getAssetNetworkInfo();
					TaskStatusData taskData = new TaskStatusData(ent.getName(), new JobDataMap());
					NoSManager.getInstance().relateIfacePortVlan(result, interfaces, taskData, "Reparo", false);
					fd = new UpdateAssetAttrsTask().getFaultDomain(ent.getName(), ent.get("locationcode"), NoSManager
							.getInstance().getSwitches(interfaces));
					if (rackFdDistro.containsKey(fd)) {
						rackFdDistro.get(fd).add(ent.getName());
					} else {
						Set<String> assets = new HashSet<String>();
						assets.add(fd);
						rackFdDistro.put(fd, assets);
					}
				} catch (Throwable t) {
					s_tm.addStatus("Exception occurred while working on: " + ent.getName() + " => " + t.getMessage());
					continue;
				}
			}
			for (Entry<String, Set<String>> e : rackFdDistro.entrySet()) {
				assertTrue(e.getValue().size() == 48);
				s_tm.addStatus("Fault Domain: " + e.getKey());
				s_tm.addStatus("# of Assets In This FD: " + e.getValue().size());
			}
			s_tm.addStatus(" &rarr; DONE");

		} catch (Throwable t) {
			s_tm.addStatus("Error Occured: " + ExceptionUtils.getFullStackTrace(t));
		}
	}
}
