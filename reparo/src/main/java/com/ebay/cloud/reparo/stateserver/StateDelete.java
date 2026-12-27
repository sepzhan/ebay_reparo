package com.ebay.cloud.reparo.stateserver;

import com.ebay.cloud.cms.typsafe.service.CMSClientContext;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateUpdate.Counters;
import com.ebay.cloud.reparo.util.LOG;

/*
 * Perform various 'state' delete of ODB and CMS models.
 */
public class StateDelete {

    public static void removeCacheRelationshipAndCOS(String assetid, String user) 
        throws Exception {
        CMSUpdate.removeResourceCapability(assetid, user);
    }
    
    public static void removeReservedResources(String assetid, String user)
    	throws Exception {
        CMSUpdate.removeReservedResource(assetid, user);
    }

    public static void unregisterAssetModel(String assetid, boolean removeFD, 
        String user, final String target) throws Exception {
        CMSUpdate.unregisterAssetModel(assetid, removeFD, user, target);
    }
    
    /**
     * @param fqdn
     * @param lomip
     * @param user
     * @throws Exception
     */
    public static void removeFqdn(String fqdn, String lomip, String user)
    	throws Exception {
        CMSUpdate.removeFqdn(fqdn, lomip, user);
    }

    
    public static void removeNodeLomRelationshipbyAssetMOName(String assetid, 
        String user) throws Exception {
        CMSUpdate.removeNodeLomRelationship(assetid, user);
    }
    
    public static void removeLomConfiguredOnInterfaceRelationship(String ip) 
        throws Exception{
        //Todo: Ravi Punati. Why no caller into CMS?
    }
    
    public static CMSClientContext buildContext(String user, String msg) { 
    	CMSClientContext context = new CMSClientContext();
		context.setComment(user + "@ebay.com:reparo - " + msg);
		context.setUser(user);
		return context;
	}
    
    public static boolean removeServerhwmodelAndServerskuRelationship(String serverhwmodel, 
        String serversku, String user) {
    	boolean delete = false;
        try {
        	delete = CMSUpdate.removeServerHWModelAndServerSkuRelationship(serverhwmodel, serversku, user);
        } catch (Exception e) {
        	LOG.ERROR(StateDelete.class, e,e.getMessage());
            return false;
        }
    	return delete;
    }
}
