package com.ebay.cloud.reparo.nova;

import java.util.HashMap;
import java.util.Map;
import java.util.List;

import net.sf.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.net.URL;
import java.net.URLConnection;

import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;


public class NovaManagerExtention {
	private static NovaManagerExtention s_instance = null;
	private static Initializable s_initializable = null;

	private Map<String, NovaRegionInfoExtention> m_records = null;

	public static NovaManagerExtention getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		if (s_instance == null) {
			LOG.FATAL(NovaManagerExtention.class,
					Thread.currentThread().getStackTrace(),
					"NovaManagerExtention is not initialized!");
		}
		return s_instance;
	}

	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			s_initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
					try {
						s_instance = new NovaManagerExtention();
					} catch (Exception e) {
						throw new RuntimeException("Failure initializing NovaManagerExtention", e);
					}
				}

				protected void shutdown(final InitializationContext context) {
					s_initializable = null;
				}
			};
			return s_initializable;
		}
		return s_initializable;
	}

	private NovaManagerExtention() {
		m_records = new HashMap<String, NovaRegionInfoExtention>();

		String default_region_list = "phx01,lvs01,slc01,phx02,lvs02,slc07";
		String nova_region_list = PaasContext.getProperty("nova.region.list", default_region_list);

		String region_list[] = nova_region_list.split(",");
		for (String region : region_list) {
			NovaRegionInfoExtention regionInfo = new NovaRegionInfoExtention(region);
			m_records.put(region, regionInfo);
		}

		LOG.INFO(NovaManagerExtention.class, "NovaManagerExtention initialized.");
	}

	public NovaRegionInfoExtention getRegionInfo(String m_region) {
		if (m_records.containsKey(m_region))
			return m_records.get(m_region);

		LOG.DEBUG(this, "Can not find region info for: " + m_region);
		return null;
	}
}
