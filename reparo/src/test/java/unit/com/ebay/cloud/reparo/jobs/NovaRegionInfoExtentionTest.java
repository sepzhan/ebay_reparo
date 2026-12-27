package unit.com.ebay.cloud.reparo.jobs;

import com.ebay.cloud.reparo.api.Nova;
import com.ebay.cloud.reparo.config.PaasContext;
import unit.com.ebay.cloud.reparo.config.PaasContextInit;

import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.tasks.NovaManagerExtention;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.StringEncrypter;
import com.ebay.dsf.common.error.Sys;
import com.ebay.dsf.javatocss.prop.Length;
import net.sf.json.JSON;
import net.sf.json.JSONArray;
import net.sf.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import com.ebay.cloud.reparo.jobs.tasks.NovaRegionInfoExtention;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/**
 * Created by youji on 8/15/16.
 */
public class NovaRegionInfoExtentionTest {
	private NovaRegionInfoExtention regionInfo = null;

	@Before
	public void init() throws Exception {
		PaasContextInit.init();
		regionInfo = new NovaRegionInfoExtention("lvs01");
		LOG.DEBUG(NovaRegionInfoExtentionTest.class, "NovaRegionInfoExtention:init over!");
	}

	@Test
	public void testGetComputeServiceURL() throws Exception {
		String default_region_list = "phx01,lvs01,slc01,phx02,lvs02,slc07";
		for (String region : default_region_list.split(",")) {
			regionInfo.setRegion(region);
			regionInfo.setKeystoneURL("https://os-identity.vip.ebayc3.com/v2.0");
			LOG.DEBUG(NovaRegionInfoExtentionTest.class, "testGetComputeServideURL():keystone uri = " + regionInfo.getKeystoneURL());
			// try get token.
			String token = regionInfo.getToken();
			LOG.DEBUG(NovaRegionInfoExtentionTest.class, "testNovaListVMOnHost(): token = " + token.substring(0, 10));
			// try get compute uri.
			String compute_uri = regionInfo.getComputeURL(region);
			LOG.DEBUG(NovaRegionInfoExtentionTest.class, "testGetComputeServiceURL(): compute_uri = " + compute_uri);

		}

	}

	@Test
	public void testGetNovaRegionInfo() throws Exception {
		Map<String, NovaRegionInfoExtention> m_records = new HashMap<String, NovaRegionInfoExtention>();
		LOG.DEBUG(NovaRegionInfoExtentionTest.class, "NovaRegionInfoExtentionTest():testGetNovaRegionInfo() begin");
		String default_region_list = "phx01,lvs01,slc01,phx02,lvs02,slc07";
		String nova_region_list = PaasContext.getProperty("nova.region.list", default_region_list);

		LOG.DEBUG(NovaRegionInfoExtentionTest.class, "Get region list from PaaSContext = " + PaasContext.getProperty("nova.region.list"));

		String region_list[] = nova_region_list.split(",");
		for (String region : region_list) {
			NovaRegionInfoExtention regionInfo = new NovaRegionInfoExtention(region);
			m_records.put(region, regionInfo);
		}

		for (String region : region_list) {
			LOG.DEBUG(NovaRegionInfoExtentionTest.class, "Begin to check " + region);
			if (m_records.containsKey(region)) {
				try {
					NovaRegionInfoExtention regionInfo = m_records.get(region);
					regionInfo.refreshToken();
					LOG.DEBUG(NovaRegionInfoExtentionTest.class, "Get the token = " + region + " " + regionInfo.getToken().substring(0, 10));
				} catch (Exception e) {
					LOG.DEBUG(NovaRegionInfoExtentionTest.class, "Get error for region " + region + " error = " + e.getMessage());
				}
			} else {
				LOG.DEBUG(NovaRegionInfoExtentionTest.class, "Can not find out the region.");
			}
		}
		LOG.DEBUG(NovaRegionInfoExtentionTest.class, "NovaRegionInfoExtentionTest():testGetNovaRegionInfo() end");
	}

	@Test
	public void testNovaListVMOnHost() throws Exception {
		// Test get the token.
		regionInfo.setRegion("lvs02");
		regionInfo.setKeystoneURL("https://os-identity.vip.ebayc3.com/v2.0");
		LOG.DEBUG(NovaRegionInfoExtentionTest.class, "testNovaListVMOnHost(): " + regionInfo.getKeystoneURL());
		String token = regionInfo.getToken();
		LOG.DEBUG(NovaRegionInfoExtentionTest.class, "testNovaListVMOnHost(): token = " + token);

		String shortHostname = "lvt03c-8vhw";
		LOG.DEBUG(NovaRegionInfoExtentionTest.class, "testNovaListVMOnHost(): host = " + shortHostname);
		String vmList = regionInfo.listAllVMInHost(shortHostname, token);
		LOG.DEBUG(NovaRegionInfoExtentionTest.class, "Get all the vm on the host " + shortHostname + ": " + vmList);

		// Try to analysis with json.
			// Scan each vm, then try to find out the VM not in CMS.
		// If the VM is not in CMS, then add to the allVM List.
		JSONObject json = JSONObject.fromObject(vmList);
		JSONArray res = json.getJSONArray("servers");
		for (Object o : res) {
			JSONObject r = JSONObject.fromObject(o);
			String vmid = r.getString("id");
			LOG.DEBUG(NovaRegionInfoExtentionTest.class, "testNovaListVMOnHost(): get vmid = " + vmid);

			// Try to get the vm info in detail.
			JSONObject vmJson = regionInfo.getNovaShowResult(vmid, regionInfo.getToken());
			String fqdn = regionInfo.getVMFqdnFromJSONObject(vmJson);
			LOG.DEBUG(NovaRegionInfoExtentionTest.class, "testNovaListVMOnHost(): get fqdn = " + fqdn);

			String vmIP = regionInfo.getVMIPFromJSONObject(vmJson);
			LOG.DEBUG(NovaRegionInfoExtentionTest.class, "testNovaListVMOnHost(): get vmIP = " + vmIP);
		}
	}

	//@Test
	public void testNovaEvacuateVM() throws Exception {
		// Test get the token.
		regionInfo.setRegion("lvs02");
		regionInfo.setKeystoneURL("https://os-identity.vip.ebayc3.com/v2.0");
		LOG.DEBUG(NovaRegionInfoExtentionTest.class, "NovaEvacuateVMTest(): " + regionInfo.getKeystoneURL());
		String token = regionInfo.getToken();
		LOG.DEBUG(NovaRegionInfoExtentionTest.class, "NovaEvacuateVMTest(): token = " + token);

		// Test use token to get the service list.
		ArrayList<String> serviceList = regionInfo.getNovaServiceList();
		LOG.DEBUG(NovaRegionInfoExtentionTest.class, "NovaEvacuateVMTest(): serviceList.size = " + serviceList.size());

		ArrayList<String> vms = new ArrayList<String>();
		if (regionInfo.getRegion().compareToIgnoreCase("lvs02") == 0) {
			String vmsUUID[] = {
					//"93910d65-907a-45b1-8c8e-62c163904549",
					//"598f9140-3603-47be-a73d-67bcd8411a56",
					//"6cbf95eb-8136-4ec9-b7ff-18c708cb06a4",
					"7fddcee0-b4df-42b9-9dad-e3dd26d9d582",
					"88445da4-ab15-42a8-ac10-f4837c68fb11",
			};

			for (String uuid : vmsUUID) {
				vms.add(uuid);
			}
		}

		for (String uuid : vms) {
			// Begin to test the evacuate.
			try {
				// Get vm status.
				String status = regionInfo.getNovaVMStatus(uuid, token);
				if (status == null) {
					continue;
				}

				LOG.DEBUG(NovaRegionInfoExtentionTest.class, "NovaEvacuateVMTest(): status = " + status);
				JSONObject json = regionInfo.getNovaShowResult(uuid, token);
				if (regionInfo.isBootFromVolume(json)) {
					LOG.DEBUG(NovaRegionInfoExtentionTest.class, "NovaEvacuateVMTest(): boot from volume = yes");
				} else {
					LOG.DEBUG(NovaRegionInfoExtentionTest.class, "NovaEvacuateVMTest(): boot from volume = no");
				}

				if (regionInfo.isBootFromRBDImage(json)) {
					LOG.DEBUG(NovaRegionInfoExtentionTest.class, "NovaEvacuateVMTest(): boot from rbdimage = yes");
				} else {
					LOG.DEBUG(NovaRegionInfoExtentionTest.class, "NovaEvacuateVMTest(): boot from rbdimage = no");
				}

				// Try to get the vm fqdn and ip
				String fqdn = regionInfo.getVMIPFromJSONObject(json);
				String ip = regionInfo.getVMIPFromJSONObject(json);

				// Try to do evacuate api test.
				LOG.DEBUG(NovaRegionInfoExtentionTest.class, "NovaEvacuateVMTest(): Begin to test evacuate vm = " + uuid);
				regionInfo.novaEvacuateVM(uuid, regionInfo.getToken());
				LOG.DEBUG(NovaRegionInfoExtentionTest.class, "NovaEvacuateVMTest(): Over.");

				// Try to check the new hv name.
				json = regionInfo.getNovaShowResult(uuid, regionInfo.getToken());
				String newHostname = regionInfo.getNovaVMPhysicalHost(uuid, regionInfo.getToken());
				LOG.DEBUG(NovaRegionInfoExtentionTest.class, "NovaEvacuateVMTest(): evacuate to the new host = " + newHostname);

				// Try go get the email address.
				String emailAddress = regionInfo.getUserEmailFromJSONObject(json, regionInfo.getToken());
				LOG.DEBUG(NovaRegionInfoExtentionTest.class, "Get the user email " + emailAddress);

				// Test send email.
				// get the vm ip address
				EmailNotify.notifyVMEvacuate(fqdn,
						ip,
						uuid,
						null, // set appName = null
						regionInfo.getRegion(),
						emailAddress,
						emailAddress); // no cc email address.

			} catch (Exception e) {
				LOG.DEBUG(NovaRegionInfoExtentionTest.class, "NovaEvacuateVMTest(): meet exception");
				LOG.DEBUG(NovaRegionInfoExtentionTest.class, "NovaEvacuateVMTest(): get error msg = " + e.getMessage());
			}
		}
	}

	//@Test
	public void testNovaRegionInfoExtentionTest() throws Exception {
		// Test get the token.
		regionInfo.setRegion("lvs01");
		regionInfo.setKeystoneURL("https://os-identity.vip.ebayc3.com/v2.0");
		LOG.DEBUG(NovaRegionInfoExtentionTest.class, "NovaRegionInfoExtention: " + regionInfo.getKeystoneURL());
		String token = regionInfo.getToken();
		LOG.DEBUG(NovaRegionInfoExtentionTest.class, "NovaRegionInfoExtentionTest: token = " + token);

		// Test use token to get the service list.
		ArrayList<String> serviceList = regionInfo.getNovaServiceList();
		LOG.DEBUG(NovaRegionInfoExtentionTest.class, "NovaRegionInfoExtentionTest: serviceList.size = " + serviceList.size());

		ArrayList<String> vms = new ArrayList<String>();
		if (regionInfo.getRegion().compareToIgnoreCase("lvs") == 0) {
			String vmsUUID[] = {"7b7f45f8-2b1a-4d1d-b68f-daa560d95a19",
					"5127b62a-4a38-432e-a7b4-6f7231953781",
					"d1eb490c-722d-47f6-bc19-40490b64622c"
			};

			for (String uuid : vmsUUID) {
				vms.add(uuid);
			}
		}


		for (String uuid : vms) {
			// Begin to test the evacuate.
			try {
				String status = regionInfo.getNovaVMStatus(uuid, token);
				LOG.DEBUG(NovaRegionInfoExtentionTest.class, "NovaRegionInfoExtentionTest: status = " + status);
				JSONObject json = regionInfo.getNovaShowResult(uuid, token);
				if (regionInfo.isBootFromVolume(json)) {
					LOG.DEBUG(NovaRegionInfoExtentionTest.class, "NovaRegionInfoExtentionTest: boot from volume = yes");
				} else {
					LOG.DEBUG(NovaRegionInfoExtentionTest.class, "NovaRegionInfoExtentionTest: boot from volume = no");
				}

				if (regionInfo.isBootFromRBDImage(json)) {
					LOG.DEBUG(NovaRegionInfoExtentionTest.class, "NovaRegionExtentionTest: boot from rbdimage = yes");
				} else {
					LOG.DEBUG(NovaRegionInfoExtentionTest.class, "NovaRegionExtentionTest: boot from rbdimage = no");
				}

				// Try to get the vm fqdn and ip
				String fqdn = regionInfo.getVMIPFromJSONObject(json);
				String ip = regionInfo.getVMIPFromJSONObject(json);


			} catch (Exception e) {
				LOG.DEBUG(NovaRegionInfoExtentionTest.class, "NovaRegionInfoExtentionTest: meet exception");
				LOG.DEBUG(NovaRegionInfoExtentionTest.class, "NovaRegionInfoExtentionTest: get error msg = " + e.getMessage());
			}
		}
	}

}
