package com.ebay.cloud.reparo.controlplane;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public enum ControlPlane {

	KEYSTONE("keystone", 1), 
	GLANCE("glance", 2), 
	CINDER("cinder", 3), 
	SWIFT("swift", 4), 
	NOVACOMPUTE("novacompute", 5), 
	NOVA("nova", 6), 
	NEUTRON("neutron", 7), 
	HORIZON("horizon", 8), 
	TROVE("trove", 9), 
	STAPI("stapi", 10), 
	STARCH("starch", 11), 
	STACKWATCH("stackwatch", 12), 
	STACKMETRICS("stackmetrics", 13), 
	DHCP("dhcp", 14), 
	ELASTICSEARCH("elasticsearch", 15), 
	GRAPHITE("graphite", 16), 
	ZABBIX("zabbix", 17), 
	MYSQL("mysql", 18), 
	RABBITMQ("rabbitmq", 19), 
	HEAT("heat", 20), 
	NSXCONTROLLER("nsxcontroller", 21), 
	NSXGATEWAY("nsxgateway", 22), 
	NSXSERVICE("nsxservice", 23), 
	NSXMANAGER("nsxmanager", 24), 
	PUPPET("puppet", 25), 
	TROVERABBITMQ("troverabbitmq", 26),
	JEFF("jeff", 27),
	TELEMETRY("telemetry", 28),
	GRAFANA("grafana", 29)
	;

	private String name;

	private int index;

	private static final Map<String, ControlPlane> lookup = new HashMap<String, ControlPlane>(64);

	static {
		for (ControlPlane e : EnumSet.allOf(ControlPlane.class)) {
			lookup.put(e.name, e);
		}
	}

	private ControlPlane(String name, int index) {
		this.name = name;
		this.index = index;
	}

	public String getName() {
		return name;
	}

	@Override
	public String toString() {
		return index + "-" + name;
	}

	/**
	 * get ControlPlane enum by input name, if there is no mapping ControlPlane
	 * enum, it will return the input default value.
	 * @param name
	 * @param defVal
	 * @return
	 */
	public static ControlPlane find(String name, ControlPlane defVal) {
		ControlPlane value = lookup.get(name);
		if (value == null) {
			return defVal;
		}
		return value;
	}
	
	public List<ControlPlane> rest() {
		List<ControlPlane> modifiers = new ArrayList<ControlPlane>(Arrays.asList(ControlPlane.values()));
		modifiers.remove(this);
		return modifiers;
	}

}
