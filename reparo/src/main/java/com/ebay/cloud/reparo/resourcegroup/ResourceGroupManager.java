package com.ebay.cloud.reparo.resourcegroup;

import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

public class ResourceGroupManager {

    private static ResourceGroupManager s_instance = null;
    private static Initializable s_initializable = null;

    public static ResourceGroupManager getInstance() {
        if (s_instance == null) {
            getInitializable();
        }
        if (s_instance == null) {
            LOG.FATAL(ResourceGroupManager.class, Thread.currentThread().getStackTrace(),
                "ResourceGroupManager is not initialized!");
        }
        return s_instance;
    }

    // Used with unit tests only!
    public static void setInstance(ResourceGroupManager resourceGroupManager) {
        s_instance = resourceGroupManager;
    }

    public static synchronized Initializable getInitializable() {
        if (s_initializable == null) {
            s_initializable = new BaseInitializable() {
                protected void initialize(final InitializationContext context) {
                    s_instance = new ResourceGroupManager();
                }
                protected void shutdown(final InitializationContext context) {
                    s_initializable = null;
                }
            };
            return s_initializable;
        }
        return s_initializable;
    }

    public ResourceGroupManager() {
        LOG.INFO(this, "ResourceGroupManager initialized.");
    }
    
    public boolean createResourceGroup(final String resourceGroup, final String resources, 
            final String managerdl, final String user) {
        boolean success = false;
        if (StateUpdate.createResourceGroup(resourceGroup, managerdl, user)) {
            String[] resourceArray = resources.split(",");
            for (String resource : resourceArray) {
                success = updateNSToRG(resource, resourceGroup, user);
            }
            return success;
        } else {
            return false;
        }        
    }
    
    public EntityResult resourceGroups() {
        return StateServer.getInstance().resourceGroups();
    }
    
    public boolean updateNSToRG(final String ipaddress, final String resourceGroup, final String user) {
        return StateUpdate.updateNSToRG(ipaddress, resourceGroup, user);
    }
    
    public boolean deleteResourceGroup(final String resourceGroup, final String user) {
        return StateUpdate.deleteResourceGroup(resourceGroup, user);
    }
    
}
