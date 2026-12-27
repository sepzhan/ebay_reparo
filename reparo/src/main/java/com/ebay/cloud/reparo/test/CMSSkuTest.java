package com.ebay.cloud.reparo.test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import org.apache.commons.lang.time.DurationFormatUtils;
import org.junit.Test;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import junit.framework.Assert;

public class CMSSkuTest {
	private static final TestManager s_tm = TestManager.getInstance();
	private StringBuilder m_skudiff;
	private StringBuilder m_validateskudiff;
	private int skueditorpercentage;
	private int skuvalidatorpercentage;
    private HashMap<String, Integer> highlightmap;

	@Test
	public void testSku() throws Exception {
		m_skudiff = new StringBuilder();
		m_validateskudiff = new StringBuilder();
		highlightmap = s_tm.get_highlightnumbers();
		s_tm.addStatus("-------SKUs Comparison ODB/CMS-----------");
		Assert.assertTrue("CMSSkuTest suite cannot be run in production!",
				!PaasContext.isProduction());
		StateServer stateserver = StateServer.getInstance();
		boolean match = compareSkuobjects(stateserver);
		if (match) {
			s_tm.addStatus("Comparison Successfull!");
		} else {
			s_tm.addStatus("\n ..............SKUConfig Report ..............\n");
			s_tm.addStatus(m_skudiff.toString());
			s_tm.addStatus("\n ............ValidateSku Report .............\n");
			s_tm.addStatus(m_validateskudiff.toString());
		}
		
		float avgpercentage = (skueditorpercentage + skuvalidatorpercentage) / 2;
		s_tm.setPasspercentage(Float.toString(avgpercentage));
		Assert.assertTrue("Sku from ODB and CMS match.", match);
		s_tm.addStatus(" &rarr; DONE");
		s_tm.set_highlightnumbers(highlightmap);
	}

	private boolean compareSkuobjects(StateServer stateserver) throws Exception {
		boolean match = true;
		long start = System.currentTimeMillis();
		int diffcount = 0;
		int totalOdbSkus = 0;
		List<Entity> odbskuconfigs = getAllSkuConfiguration(StateServer.SOURCE.ODB);
		s_tm.addStatus("ODB SKU Read ["
				+ odbskuconfigs.size()
				+ "] "
				+ DurationFormatUtils.formatDurationHMS(System
						.currentTimeMillis() - start));
		start = System.currentTimeMillis();
		totalOdbSkus = odbskuconfigs.size();
		List<Entity> cmsskuconfigs = getAllSkuConfiguration(StateServer.SOURCE.CMS);
		s_tm.addStatus("CMS SKU Read ["
				+ cmsskuconfigs.size()
				+ "] "
				+ DurationFormatUtils.formatDurationHMS(System
						.currentTimeMillis() - start));

		HashMap<String, Entity> odbresult = (HashMap<String, Entity>) CMSUtil
				.buildMap(odbskuconfigs);
		HashMap<String, Entity> cmsresult = (HashMap<String, Entity>) CMSUtil
				.buildMap(cmsskuconfigs);
		List<Entity> skus = CMSUtil.buildMatchList(
				CMSUtil.buildMap(odbskuconfigs),
				CMSUtil.buildMap(cmsskuconfigs));
		for (Entity sku : skus) {
			boolean same = true;
			EntityResult oresult = new EntityResult();
			EntityResult cresult = new EntityResult();

			Entity oskuconfig = odbresult.get(sku.getName());
			Entity cskuconfig = cmsresult.get(sku.getName());

			oresult.setResult(oskuconfig);
			cresult.setResult(cskuconfig);

			if (!CMSUtil.compareEntities("SkuConfiguration", "-", oresult,
					cresult, m_skudiff, highlightmap)) {
				match = same = false;
			}

			if (oskuconfig.hasSingleChild("serverhwmodel")) {
				Entity ohwmodel = oskuconfig.getSingleChild("serverhwmodel");
				Entity chwmodel = cskuconfig.getSingleChild("serverhwmodel");

				oresult.setResult(ohwmodel);
				cresult.setResult(chwmodel);

				if (!CMSUtil.compareEntities("ServerHWModel", null, oresult,
						cresult, m_skudiff, highlightmap)) {
					match = same = false;
				}

			}

			if (oskuconfig.hasChildren()) {
				List<Entity> oserversku = oskuconfig.getChildren("serversku");
				List<Entity> cserversku = cskuconfig.getChildren("serversku");

				oresult.setResult(oserversku);
				cresult.setResult(cserversku);

				if (!CMSUtil.compareEntities("ServerSku", null, oresult,
						cresult, m_skudiff, highlightmap)) {
					match = same = false;
				}
			}

			if (!same) {
				diffcount++;
			}
		}

		s_tm.addStatus("ODB/CMS SKU's difference count - " + diffcount);
		skueditorpercentage = Math.round((totalOdbSkus - diffcount) * 100/totalOdbSkus);
	
		// validate sku
		match = compareValidateSku(stateserver, skus);

		return match;
	}

	public List<Entity> getAllSkuConfiguration(SOURCE useSource)
			throws Exception {
		List<Entity> entities = new ArrayList<Entity>();
		EntityResult skuconfigList = StateServer.getInstance()
				.SKUConfigurations(useSource);
		if (skuconfigList != null && skuconfigList.getResult() != null) {
			for (Entity skuconfig : skuconfigList.getResult()) {
				List<Entity> serverhwmodelList = StateServer
						.getInstance()
						.skuHWModel(skuconfig.getName(),
								StateServer.SOURCE.DEFAULT).getResult();
				if (serverhwmodelList != null && serverhwmodelList.size() == 1) {
					Entity serverhwmodel = serverhwmodelList.get(0);
					skuconfig.addChild("serverhwmodel", serverhwmodel);
					List<Entity> serverskuList = StateServer
							.getInstance()
							.serverSku(serverhwmodel.getName(),
									StateServer.SOURCE.DEFAULT).getResult();
					if (serverskuList != null && serverskuList.size() > 0) {
						skuconfig.addChildren("serversku", serverskuList);
					}
				}
				entities.add(skuconfig);
			}
		}
		return entities;
	}

	private boolean compareValidateSku(StateServer stateserver,
			List<Entity> skus) {
		int ototal = 0;
		int diffcount = 0;
		boolean match = true;
		for (Entity sku : skus) {
			Entity oentity = new Entity(Entity.ODB_SERVICE, "SKU",
					sku.getName());
			StateServer.getInstance().SKUInfo(oentity, StateServer.SOURCE.ODB);
			EntityResult oresult = new EntityResult();
			oresult.setResult(oentity);
			Entity centity = new Entity(Entity.CMS_SERVICE, "SKU",
					sku.getName());
			StateServer.getInstance().SKUInfo(centity, StateServer.SOURCE.CMS);
			EntityResult cresult = new EntityResult();
			cresult.setResult(centity);
			if (!CMSUtil.compareEntities("SkuConfiguration", sku.getName(),
					oresult, cresult, m_validateskudiff, highlightmap)) {
				diffcount++;
				match = false;
			}
		}
		if (skus != null && skus.size() > 0) {
			ototal = skus.size();
		}
	    skuvalidatorpercentage = Math.round((ototal - diffcount) * 100/ototal);

		return match;
	}
}
