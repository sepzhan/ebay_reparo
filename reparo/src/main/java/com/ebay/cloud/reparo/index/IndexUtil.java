package com.ebay.cloud.reparo.index;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class IndexUtil
{
    public static void syncProdIndexes() {
        try {
            IndexManager indexManager = IndexManager.getInstance();
            if (indexManager == null) {
                LOG.ERROR(IndexUtil.class, 
                    "No index manager, sync of production indexes failed.");
                return;
            }
            if (!PaasContext.isProduction()) {
                LOG.INFO(IndexUtil.class, "Syncing indexes with production Reparo.");
                indexManager.syncAll(null);
            }
        } catch (Exception e) {
            LOG.ERROR(IndexUtil.class, e, "Failure syncing production indexes");
        }
    }

    public static void syncAppmonIndex() {
        try {
            IndexManager indexManager = IndexManager.getInstance();
            if (indexManager == null) {
                LOG.ERROR(IndexUtil.class, 
                    "No index manager, sync of production indexes failed.");
                return;
            }
            if (!PaasContext.isProduction()) {
                LOG.INFO(IndexUtil.class, "Syncing indexes with production Reparo.");
                indexManager.syncIndex(indexManager.getMaster(), IndexManager.APPMON_INDEX);
            }
        } catch (Exception e) {
            LOG.ERROR(IndexUtil.class, e, "Failure syncing production indexes");
        }
    }

    public static void pushProdIndexes() {
        try {
            IndexManager indexManager = IndexManager.getInstance();
            if (indexManager == null) {
                LOG.ERROR(IndexUtil.class, 
                    "No index manager, push of production indexes failed.");
                return;
            }
            if (PaasContext.isPaypal()) {
                LOG.INFO(IndexUtil.class, "Push of indexes for PayPal Reparo.");
                indexManager.push();
            } else {
                LOG.WARN(IndexUtil.class, "Push of PayPal indexes enabled, but not PayPal server!");
            }
        } catch (Exception e) {
            LOG.ERROR(IndexUtil.class, e, "Failure pushing production indexes from paypal");
        }
    }
}
