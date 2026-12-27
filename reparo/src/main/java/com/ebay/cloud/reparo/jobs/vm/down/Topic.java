/**
 * 
 */
package com.ebay.cloud.reparo.jobs.vm.down;

import org.apache.commons.lang3.StringUtils;

/**
 * @author wennhe
 *
 */
public enum Topic {

	VM_DOWN_NOTIFICATION(1, "vm_down"),VM_CANNOTFIX_NOTIFICATION(2, "vm_cannotfix"), VM_FIXED_NOTIFICATION(3, "vm_fixed"), VM_NONEED_FIX(4,"vm_noneed_fix"),VM_UNKNOW_STATE(5,"vm_unknow");
	
	private int id;
	
	private String name;
	
	private Topic(int id, String name) {
		this.id = id;
		this.name = name;
	}

	public int getId() {
		return id;
	}

	public String getName() {
		return name;
	}
	
	public static Topic fromVal(String val) {
		if (StringUtils.isBlank(val)) {
			return null;
		}
		val = val.toLowerCase().trim();
		if (val.contains("down")) {
			return VM_DOWN_NOTIFICATION;
		}
		if ((val.contains("cannot") || val.contains("can't"))&&(val.contains("fix")||val.contains("remediate")||val.contains("remediation"))) {
			return VM_CANNOTFIX_NOTIFICATION;
		}
		return null;
	}
	
}
