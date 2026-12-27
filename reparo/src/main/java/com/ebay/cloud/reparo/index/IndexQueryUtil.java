package com.ebay.cloud.reparo.index;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;

public class IndexQueryUtil {

	static public Index getIndex(String type) {
		Index ind = IndexManager.getInstance().getIndex(IndexManager.getInstance().getMaster(), type);
		if (ind == null) {
			LOG.DEBUG(IndexQueryUtil.class, "Index not found:" + type);
		}
		return ind;
	}

	static public Entity getAsset(String assetId){
        SearchIndex sindex = (SearchIndex) getIndex(IndexManager.TYPEAHEAD_INDEX);
        if (sindex == null)
			return null;
		return sindex.get(assetId, IndexManager.ASSET);
	}


	public static String getRackId(final String assetid) {
		EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
				"asset:" + assetid.toLowerCase(), 1, false);
		if (result != null && result.getResult() != null) {
			for (Entity s : result.getResult()) {
				if (s.contains(StateConstants.RACKID)) {
					return s.get(StateConstants.RACKID);
				}
			}
		}
		return "";
	}

}
