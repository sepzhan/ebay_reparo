/**
 * 
 */
package com.ebay.cloud.reparo.util;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * @author wennhe
 *
 */
public enum C3Drift {

	nova("nova"), nsx("nsx"), reg("reg"), conn("conn"), zabbix("zabbix"), foreman("foreman"), disabled("disabled"),
	novaDrift("nova drift"), nsxRegDrift("nsx reg drift"), nsxConnDrift("nsx conn drift"), foremanDrift("foreman drift"),zabbixDrift("zabbix drift"),
	novaCount("nova count"), nsxRegCount("nsx reg count"), nsxConnCount("nsx conn count"), zabbixCount("zabbix count"), foremanCount("foreman count");
	
	private String name;
	
	private C3Drift(String name) {
		this.name = name;
	}
	
	public static List<C3Drift> toList() {
		C3Drift types[] = C3Drift.values();
		return Arrays.asList(types);
	}
	
	public static List<String> toStrList() {
		C3Drift types[] = C3Drift.values();
		List<String> list = new ArrayList<String>();
		for (C3Drift type:types)
			list.add(type.getName());
		return list;
	}
	
	/**
	 * transform String to C3Drift enum class. If it cannot find the matching type, will return null.
	 * @param name
	 * @return
	 */
	public static C3Drift transform(String name) {
		if (name==null || name.isEmpty()) {
			return null;
		}
		C3Drift type = null;
		name = name.toLowerCase().trim();
		if (name.contains("nova")) {
			type = C3Drift.novaDrift;
		} else if (name.contains("foreman")) {
			type = C3Drift.foremanDrift;
		} else if (name.contains("zabbix")) {
			type = C3Drift.zabbixDrift;
		} else if (name.contains("nsx") && name.contains("reg")) {
			type = C3Drift.nsxRegDrift;
		} else if (name.contains("nsx") && name.contains("conn")) {
			type = C3Drift.nsxConnDrift;
		} else {
			return null;
		}
		return type;
	}
	
	@Override
	public String toString() {
		return this.name;
	}
	
	public String getName() {
		return name;
	}
	
}
