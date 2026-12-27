package com.ebay.cloud.reparo.jobs.healthstatus;

import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;

/**
 * HealthyAsset Context and State Machine.  
 * Reintroduce a healthy asset after maintenance work.
 */
public class HealthyAssetContext extends FixAssetContext
{
    public HealthyAssetContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler);
    }

}
