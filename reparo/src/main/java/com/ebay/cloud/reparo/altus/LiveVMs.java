package com.ebay.cloud.reparo.altus;

import java.util.ArrayList;
import java.util.List;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;

public class LiveVMs {
	private String[] result;

	public EntityResult getResult() {
		EntityResult eresult = new EntityResult();
		List<Entity> livevms = null;
		if (result != null) {
			livevms = new ArrayList<Entity>();
			for (String vm : result) {
				Entity entity = new Entity(Entity.PAAS_SERVICE, "altus", vm);
				livevms.add(entity);
			}
			eresult.setResult(livevms);
		}
		return eresult;
	}

	public void setResult(String[] result) {
		this.result = result;
	}
}
