package com.ebay.cloud.reparo.multisku;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

public class SKUManager {
    private static SKUManager s_instance = null;
    private static Initializable s_initializable = null;
    private volatile long m_lastSKUDetails = 0;
    private volatile EntityResult m_skudetails = null;
    
    public static SKUManager getInstance() {
        if (s_instance == null) {
            getInitializable();
        }
        if (s_instance == null) {
            LOG.FATAL(SKUManager.class, Thread.currentThread().getStackTrace(),
                "SKU Util is not initialized!");
        }
        return s_instance;
    }
    
    //For unit test
    public static void setInstance(SKUManager instance) {
    	s_instance = instance;
    }

    public static synchronized Initializable getInitializable() {
        if (s_initializable == null) {
            s_initializable = new BaseInitializable() {
                protected void initialize(final InitializationContext context) {
                    s_instance = new SKUManager();
                }
                protected void shutdown(final InitializationContext context) {
                    s_initializable = null;
                }
            };
            return s_initializable;
        }
        return s_initializable;
    }

    public SKUManager() {
        LOG.INFO(this, "SKUManager initialized.");
    }
    
    public EntityResult loadSKUInfo(boolean forceReload) {
        Calendar c = Calendar.getInstance();
        long now = c.getTime().getTime() / 1000;
        if (m_skudetails == null || 
            forceReload ||
            m_lastSKUDetails + PaasContext.getIntProperty("sku.details.timeout", 100800) < now) {
            try {
                EntityResult result = StateServer.getInstance().SKUConfigurations(StateServer.SOURCE.DEFAULT);
                List<Entity> entities = new ArrayList<Entity>();
                for (Entity e : result.getResult()) {
                    StateServer.getInstance().SKUInfo(e, StateServer.SOURCE.DEFAULT);
                    entities.add(e);
                }
                if (entities.size() > 0) {
                    EntityResult skuinfo = new EntityResult(entities);
                    m_skudetails = skuinfo;
                    m_lastSKUDetails = now;
                    LOG.DEBUG(this, "SKU Details loaded: " + entities.size());
                }                
            } catch (Exception e) {
                LOG.ERROR(this, "Error Retrieving SKU Details from ODB " +  e.getMessage());
            }
        }
        return m_skudetails;
    }
}
