package com.ebay.cloud.reparo.techrefresh;

import com.ebay.cloud.reparo.config.PaasContext;

public class TechrefreshStatus{
	
	private static String REGION_EXIT = PaasContext.getProperty("job.TechrefreshVMShark.exitRegion", "PHX");
	
	public enum Status {
		Techrefreshed,
		Failed,
		Scheduled,
		Pending
	}
	public enum SubStatus {
		Migrated,
		Deleted, 
		TobeFlexdown, 
		Flexingdown,
		Flexeddown,
		TobeReplaced,
		Replacing,
		Replaced,
		TobePoolDecommission,
		PoolDecommissioning,
		PoolDecommissioned,
		Shutdown,
		TobeDecommissioned,
		Shutingdown,
		Deleting,
		TobeDeleted
	}
	public enum TechrefreshVMPath {
		NovaColdMigrate("nova cold migrate"),
		GenericPool("Generic Pool"),
		StandAlone("Standalone"),
		C3OverlayStandAlone("C3 Overlay Standalone"),
		V3("V3"),
		C3OverlayDelete("C3 Overlay Delete - " + REGION_EXIT +" Exit");

		private String name; 

		// Constructor 
		TechrefreshVMPath(String p) {
			name = p;
		}

		public String toString() {
			return name;
		}

	}
	
	public enum BatchStatus {
		Scheduled,
		ConfirmCutOver,
		Completed
	}
}
