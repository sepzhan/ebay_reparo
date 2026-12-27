package com.ebay.cloud.reparo.diagnostics.diskreadonly;

import java.util.*;
import com.ebay.cloud.reparo.config.PaasContext;

/**
 * We create the Factory Class to reserve for possible future changes of switch checking methods.
 * @author xiwhuang
 *
 */
public class DiskReadOnlyCheckUtil {

	static final String RootFSMountPoint = "/";
	static final String VarFSMountPoint = "/var";
	/**
	 * Check the Root FS readonly status of a host
	 * @param host
	 * @return Triple status: null=unknown, true=
	 */
	static public Boolean isRootFSWritable(String host){
		IDiskReadOnlyChecker checker = new SSHReadOnlyChecker();

		Map<String,Boolean> diskStatus = checker.isDiskWritable(host);
		if (diskStatus == null)
			return null;
		else
			return diskStatus.get(RootFSMountPoint) && diskStatus.get(VarFSMountPoint);
	}
}
