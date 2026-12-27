package com.ebay.cloud.reparo.jobs.register;

import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;


public class UpdateAssetContext extends RegisterAssetContext {
	public UpdateAssetContext(final ExecutionContext ctx,
			final SchedulerManager scheduler) throws Exception {
		super(ctx, scheduler);
	}	
}
