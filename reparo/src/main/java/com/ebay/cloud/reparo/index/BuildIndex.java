package com.ebay.cloud.reparo.index;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.sql.Date;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPOutputStream;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cloudnative.CloudNativeRackManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.DiagnosticsUtil;
import com.ebay.cloud.reparo.helpers.ServiceHealth;
import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.lcm.LifeCycleManager.AdminStatus;
import com.ebay.cloud.reparo.lifemanagement.AssetLifeManager;
import com.ebay.cloud.reparo.lifemanagement.RemediationAuditAccess;
import com.ebay.cloud.reparo.lifemanagement.RemediationAuditLog;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.nova.NovaManager;
import com.ebay.cloud.reparo.stateserver.PaginationUtil;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.SherlockHealth;
/*
** Index Environments, Application Services and Instances for
** type-ahead lookup.
*/
public class BuildIndex extends Task implements Runnable {

    public static final String UNKNOWN = "n/a";
    public static final String APPLICATION = "A";
    public static final String INSTANCE = "I";
    public static final String RACK = "R";
    public static final String ASSET = "X";
    public static final String SERVER = "S";
    public static final String VM = "V";
    public static final String KVM = "K";
    public static final String SWITCH = "W";

    public static final String[] FORMATS = {

        /* IMPORTANT! If extending Environment, add to Application and Instance */
        "INDEXER Environment environmentId E|environmentId|classOfService|environment",

        /* IMPORTANT! If extending Application, add to Instance */
        "INDEXER Application appServiceId A|environmentId|classOfService|environment|appServiceId|architecture|appService|nugget|managedby|size|healthstatus|odbMoName|status|manifest|status-date|lastdeploy|avgcpu|avgmem|avgdisk|created|comments",
        "INDEXER Instance hostname I|environmentId|classOfService|environment|appServiceId|architecture|appService|nugget|managedby|size|healthstatus|odbMoName|status|manifest|status-date|lastdeploy|avgcpu|avgmem|avgdisk|created|comments|instanceId|hostname|ip|adminStatus",

        /* IMPORTANT! If extending Rack, add to Switch, Asset, Server, and VM */
        "INDEXER Rack rackid R|rackid|rackprofile|rackstatus|availabilityzone|owner",

        /* IMPORTANT! If extending Asset, add to Server, and VM */
        "INDEXER Switch name W|rackid|rackprofile|rackstatus|availabilityzone|rackowner|assetid|manufacturer|ip|name|",

        /* IMPORTANT! If extending Asset, add to Server, and VM */
        "INDEXER Asset assetid X|rackid|rackprofile|rackstatus|availabilityzone|rackowner|assetid|manufacturer|mac|servertype|state|healthstatus|classOfService|faultdays|modified|faultdomain|serial|reservedResource|sku|biosreleasedate|biosversion|bmcversion|ethmac|lomip|lcmstatus|lcmstatusdays|model|owner|astatus|disposition|tag|capacitystate|capacitysubstate",

        /* IMPORTANT! If extending Server, add to VM */
        "INDEXER Server hostname S|rackid|rackprofile|rackstatus|availabilityzone|rackowner|assetid|manufacturer|mac|servertype|state|healthstatus|classOfService|assetfaultdays|modified|faultdomain|serial|reservedResource|sku|biosreleasedate|biosversion|bmcversion|ethmac|lomip|lcmstatus|lcmstatusdays|model|owner|astatus|disposition|tag|capacitystate|capacitysubstate|ip|hostname|computetype|adminstatus|oscomputeprofile|oscomputeversion|faultdays|assetstatus|manager|availablecapacity|totalcapacity|account-label|vmcount|cpuUsagePercentage",
        "INDEXER VM hostname V|rackid|rackprofile|rackstatus|availabilityzone|rackowner|assetid|manufacturer|mac|servertype|state|healthstatus|classOfService|assetfaultdays|modified|faultdomain|serial|reservedResource|sku|biosreleasedate|biosversion|bmcversion|ethmac|lomip|lcmstatus|lcmstatusdays|model|owner|astatus|disposition|tag|capacitystate|capacitysubstate|serverip|serverhostname|servercomputetype|serveradminstatus|serveroscomputeprofile|serveroscomputeversion|serverfaultdays|serverassetstatus|manager|availablecapacity|totalcapacity|serveraccount-label|vmcount|cpuUsagePercentage|hostname|ip|type|computetype|adminstatus|oscomputeprofile|oscomputeversion|faultdays|assetstatus|account-label|adminnotes|cpuUsagePercentage|requesterEmail|uuid|c3_tenant",
        "INDEXER KVM serverip K|serverip|servername|novaservername|kvmfqdn|username|classOfService|vcpu|memory|disk|rackid|assetid|status|datacenter|id|zone|region|ipaddress|adminstatus|assetstatus|adminnotes"
    };

    public BuildIndex() {
        super(IndexManager.TYPEAHEAD_INDEX, 
            "Remediation Index: Racks, Assets, Servers, Applications, Instances. Build by IndexSharkJob");
    }

    public boolean build() {
        OutputStream out = null;
        try {
            IndexManager indexManager = IndexManager.getInstance();
            File src = indexManager.getPath(indexManager.getMaster(), 
                IndexManager.TYPEAHEAD_INDEX, false, true);
            File dst = indexManager.getPath(indexManager.getMaster(),
                IndexManager.TYPEAHEAD_INDEX, true, false);
            out = new GZIPOutputStream(new FileOutputStream(src));
            LoadUtil.headers(out, IndexManager.TYPEAHEAD_INDEX, FORMATS);

            File primary = indexManager.getPath(indexManager.getMaster(),
                    IndexManager.TYPEAHEAD_INDEX, false, false);
            HashMap<String,Boolean> oldMap = LoadUtil.load(primary, BuildIndex.FORMATS);
            
            
            if (!buildIndexes(out)) {
                return false;
            }

            ((GZIPOutputStream)out).finish();
            ((GZIPOutputStream)out).flush();
            out.close();
            out = null;
            if (isCancelled()) { 
                return false;
            }
            if(src!=null) {
            	LOG.INFO(this, "new typeheadindex size is>>>"+src.length());
            }

            boolean renamed = src.renameTo(dst);
            LOG.INFO(this, "Typeahead index file rename: " + src.getAbsolutePath() + " -> " + dst.getAbsolutePath() + " success=" + renamed + " dst.exists=" + dst.exists() + " dst.size=" + dst.length());
            HashMap<String,Boolean> newMap = null;
            try {
                newMap = LoadUtil.load(dst, BuildIndex.FORMATS);
            } catch (Throwable t) {
                LOG.ERROR(this, "Typeahead build: LoadUtil.load threw: " + t.getClass().getName() + " - " + t.getMessage());
            }
            boolean reloaded = indexManager.reloadIndex(indexManager.getMaster(),
                IndexManager.TYPEAHEAD_INDEX);
            LOG.INFO(this, "Typeahead index reloaded=" + reloaded);
            if (reloaded) {
                LOG.INFO(this, "Index built and reloaded, now deploying index");
                SearchIndex sindex = (SearchIndex)indexManager.getIndex(indexManager.getMaster(),
                    IndexManager.TYPEAHEAD_INDEX);
                if ((sindex != null) &&
                    MessagingManager.isAvailable() && 
                    PaasContext.isProduction()) {
                    MessagingManager.getInstance().send(MessagingManager.CATEGORY.status,
                        MessagingManager.TYPE.SYSTEM, PaasContext.getHostname(),
                        "Search typeahead index built, " + sindex.numNodes() + " entries", 
                        PaasContext.getProperty("indexmanager.autorun.username", "_REPARO_ADMIN"));
                }
                indexManager.deployIndex(indexManager.getMaster(),
                    IndexManager.TYPEAHEAD_INDEX, null);
                
                LOG.INFO(this, "Index built and deployed");
                if(PaasContext.isProduction() && oldMap!=null && newMap!=null){
                	HashMap<String,String> changetohealthList = new HashMap<String,String>();
        			HashMap<String,String> changetomaintenanceList = new HashMap<String,String>();
        			for (String assetid : newMap.keySet()){
        				try{
	        				Boolean newstatus = newMap.get(assetid);
	        				Boolean oldstatus = oldMap.get(assetid);
	        				if (newstatus!=null && newstatus && oldstatus!=null && !oldstatus){
	        					changetohealthList.put(assetid,"");
	        				}else if (newstatus!=null && !newstatus && oldstatus!=null && oldstatus){
	        					changetomaintenanceList.put(assetid,"");
	        				}else if (newstatus!=null && !newstatus && oldstatus==null){
	        					changetomaintenanceList.put(assetid,"");
	        				}
        				}catch(Exception ignore){}   
        			}
        			
        			
        			Date auditTime = new Date(System.currentTimeMillis());
                    
                    for (String assetid : changetohealthList.keySet()){
                    	try{
                    		//need refresh lcm status for these new healthy asset to record the history
                    		LCMState status = LifeCycleManager.getInstance().getLCMState(assetid, false, false);
                    		try {
                    			if(LCMState.InRepair == status || LCMState.Repaired == status){
                    			
                            		Entity nodeServer = StateServer.getInstance().nodeServerLogicalOnAsset(assetid,
                                            StateServer.SOURCE.DEFAULT).getFirst();
                            		StateUpdate.setHealthstatus(assetid,StateServerUtil.HEALTHSTATUS.Maintenance.toString(), "reparo_admin", "sync with lcm status, which is in "+status);
                            		if(null != nodeServer){
                            			StateUpdate.setAdminstatus(nodeServer.getName(), AdminStatus.SACHECK.toString(), "reparo_admin", "sync with lcm status which is in "+status);
                            		}
                    			}
                    		}catch (Exception e) {
                				LOG.ERROR(this, String.format("healthstatus %s or admin status %s written failed",StateServerUtil.HEALTHSTATUS.Maintenance.toString(), AdminStatus.SACHECK.toString()));
                			}
	                    	String[] list = StateServer.getInstance().getAssetServerHealthStatusAuditFromCMS(assetid, "healthy");                 	
	                    	if(list!=null){            		
	                    		String userId=list[0];
	                    		String timestamp=list[1];
	                    		String comment=list[2];
	                    		RemediationAuditLog remediationAuditLog = new RemediationAuditLog(assetid, "maintenance",
	                    				"healthy", userId, comment, new Date(Long.parseLong(timestamp)),
	                    				auditTime );                    		
	                    		RemediationAuditAccess.insertAuditLog(remediationAuditLog);                    		
	                    	}else{
	                    		RemediationAuditLog remediationAuditLog = new RemediationAuditLog(assetid, "maintenance",
	                    				"healthy", "unknown", "n/a", auditTime,
	                    				auditTime );                    		
	                    		RemediationAuditAccess.insertAuditLog(remediationAuditLog);
	                    	}
                    	}catch(Exception ignore){}   
                    	
                    }
                    
                    
                    for (String assetid : changetomaintenanceList.keySet()){
                    	try{
	                    	String[] list = StateServer.getInstance().getAssetServerHealthStatusAuditFromCMS(assetid, "maintenance");            	
	                    	if(list!=null){            		
	                    		String userId=list[0];
	                    		String timestamp=list[1];
	                    		String comment=list[2];
	                    		RemediationAuditLog remediationAuditLog = new RemediationAuditLog(assetid, "healthy",
	                    				"maintenance", userId, comment, new Date(Long.parseLong(timestamp)),
	                    				auditTime );                    		
	                    		RemediationAuditAccess.insertAuditLog(remediationAuditLog);                    		
	                    	} else{
	                    		RemediationAuditLog remediationAuditLog = new RemediationAuditLog(assetid, "healthy",
	                    				"maintenance", "unknown", "n/a", auditTime,
	                    				auditTime );                    		
	                    		RemediationAuditAccess.insertAuditLog(remediationAuditLog);     
	                    	}
                    	}catch(Exception ignore){}  
                    }
                }
            } else {
                LOG.INFO(this, "Typeahead index NOT deployed to peers - reloadIndex returned false. Index file may be empty or corrupt: " + dst.getAbsolutePath());
            }

            if(PaasContext.isProduction()) {
            	// Finally, build the reports index once this is done.
                Task task = indexManager.getTask(IndexManager.REPORTS_INDEX);
                
                //Send email notification in case of assets that moved to maintenance than anticipated number
                if (PaasContext.getBooleanProperty("indexer.maintenance.mailnotification", false)) {
                    DiagnosticsUtil.notifyExcessMaintenance();
                }
                
                if (task != null) {
                    task.execute((Runnable)task, isInteractive());
                }
            }

            CloudNativeRackManager.expireCachedRackResourceDistribution();
            return true;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure building typeahead index");
            MessagingManager.getInstance().send(MessagingManager.CATEGORY.status,
                    MessagingManager.TYPE.SYSTEM, PaasContext.getHostname(),
                    "Search Typeadhead Index failed",
                    PaasContext.getProperty("indexmanager.autorun.username", "_REPARO_ADMIN"));
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Exception oe) {
                    //ignore
                }
            }
        }

        return false;
    }

    private boolean buildIndexes(final OutputStream out) throws Exception {
        ExecutorService executor = PaasContext.newFixedThreadPool(40, 30000);
        Collection<Callable<Boolean>> tasks = new ArrayList<Callable<Boolean>>();
        
        final long start = (new java.util.Date()).getTime() / 1000;
        try {
            if (PaasContext.getBooleanProperty("indexer.apps.enable", true)) {
            	EntityResult r = PaginationUtil.allApplicationServices(false, false,
                        StateServer.SOURCE.DEFAULT);
                if (r != null && r.getTotalNum() > 0) {
                	LOG.INFO(this, "Indexing AppServices total number: " + r.getTotalNum());
                	int i = 1;
                    for (final Entity e : r.getResult()) {
                        if (isCancelled()) {
                            break;
                        }
                        e.set("indexNumber", i+"");
                        i++;
                        
                        tasks.add(new Callable<Boolean>() {
                            public Boolean call() throws Exception {
                                return new Boolean(indexAppServices(out, e));
                            }
                        });
                        
                    }
                }
            }

            EntityResult r = StateServer.getInstance().racks(StateServer.SOURCE.DEFAULT);
            if (r == null || r.getTotalNum() < 10) {
            	LOG.INFO(this, "Typeahead Index build failed. Rack number <10 from CMS.");
            	return false;
            }
            Set<String> azEntities = StateServer.getInstance().getAllAvailabilityZones();
            if (r != null && r.getTotalNum() > 0) {
                LOG.INFO(this, "Indexing Rack total number: " + r.getTotalNum());
                int i = 1;
                for (final Entity e : r.getResult()) {
                    if (StringUtils.endsWith(e.getName(), ":00:00")) {
                        LOG.INFO(this, "Skipping placeholder rack from index: " + e.getName());
                        continue;
                    }
                    if (!Validator.supportedAvailabilityZone(e.getName(),azEntities)) {
                        continue;
                    }
                    if (isCancelled()) {
                        break;
                    }
                    e.set("indexNumber", i+"");
                    i++;
                    tasks.add(new Callable<Boolean>() {
                        public Boolean call() throws Exception {
                           return new Boolean(indexRacks(out, e));
                        }
                    });
                }
            }
        
            LOG.INFO(this, "Typeahead Index build initiated.");
            List<Future<Boolean>> results = executor.invokeAll(tasks, 4, TimeUnit.HOURS);
            executor.shutdown();
            int fCount = 0;
            for (Future<Boolean> f : results) {
                if (!f.isDone() || !f.get()) {
                    fCount++;
                }
            }
            if(fCount>3) {
                LOG.INFO(this, "Typeahead Index build failed.");
            	return false;
            }
        } finally {
            executor.shutdownNow();
        }
        final long end = (new java.util.Date()).getTime() / 1000;
        LOG.INFO(this, "Typeahead Index build complete in "+(end - start)/60+" minutes");
        return true;
    }

    private boolean indexAppServices(OutputStream out, Entity e) {
        try {
            // Calculate health of app service
            LOG.INFO(this, "Indexing AppServices: start "+e.get("indexNumber")+ " >>> " + e.getName());

            StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
            EntityResult instances = stateApp.serviceInstances(e.getName());
            if (instances == null || instances.getTotalNum() == 0) {
                return true;
            }
            ServiceHealth health = new ServiceHealth(e, instances, true);

            StringBuilder buf = new StringBuilder();
            String classOfService = e.get(StateConstants.CLASS_OF_SERVICE);
            addAttribute(buf, e, StateConstants.ENVIRONMENT_ID);
            addAttribute(buf, e, StateConstants.CLASS_OF_SERVICE);
            addAttribute(buf, e, StateConstants.ENVIRONMENT);
            buf.append(e.getName()).append('|');
            addAttribute(buf, e, StateConstants.ARCHITECTURE);
            String val = e.get(StateConstants.LABEL);
            if (StringUtils.isBlank(val)) {
                val =  StateServerUtil.extractAppLabel(e.getName());
            }
            buf.append(val.replace('|', '.')).append('|');
            addAttribute(buf, e, StateConstants.NUGGET);
            addAttribute(buf, e, StateConstants.MANAGEDBY);
            addAttribute(buf, e, StateConstants.SIZE);
            buf.append(health.getHealth().replace('|', '.')).append('|');
            addAttribute(buf, e, StateConstants.ODB_ID);
            addAttribute(buf, e, StateConstants.STATUS);
            buf.append(Boolean.toString(e.contains(StateConstants.ACTIVE_MANIFEST_REF))).append('|');
            addAttribute(buf, e, StateConstants.STATUS_DATE);
            buf.append(Integer.toString(health.getLastDeploy())).append('|');
            if ("Production".equalsIgnoreCase(classOfService) &&
                PaasContext.getBooleanProperty("indexer.sherlock.enable", false)) {
                SherlockHealth sherlock = new SherlockHealth();
                sherlock.avgAppSvcSherlockData(instances, e);
            }   
            
            buf.append(e.contains(StateConstants.SHERLOCK_AVG_CPU_STATUS) ? e.get(StateConstants.SHERLOCK_AVG_CPU_STATUS) : "").append('|');
            buf.append(e.contains(StateConstants.SHERLOCK_AVG_MEMORY_STATUS) ? e.get(StateConstants.SHERLOCK_AVG_MEMORY_STATUS) : "").append('|');
            buf.append(e.contains(StateConstants.SHERLOCK_AVG_DISK_STATUS) ? e.get(StateConstants.SHERLOCK_AVG_DISK_STATUS) : "").append('|'); 
            addAttribute(buf, e, StateConstants.CREATED);
            addAttribute(buf, e, StateConstants.COMMENTS);
            synchronized(out) {
                out.write(APPLICATION.getBytes());
                out.write('|');
                out.write(buf.toString().getBytes());
                out.write('\n');
            }
            if (!indexInstances(out, e, buf.toString(), instances)) {
                LOG.INFO(this, "Indexing AppServices: end fail "+e.get("indexNumber")+ " >>> " + e.getName());

                return false;
            }
            LOG.INFO(this, "Indexing AppServices: end succeed "+e.get("indexNumber")+ " >>> " + e.getName());

            return true;
        } catch (Exception er) {
            LOG.ERROR(this, er, "Failure indexing app service data.");
            
        }
        LOG.INFO(this, "Indexing AppServices: end fail "+e.get("indexNumber")+ " >>> " + e.getName());
        return false;
    }

    private boolean indexInstances(OutputStream out, Entity appsvc, 
        String appbuf, EntityResult instances) {
        try {
            if (instances != null && instances.getTotalNum() > 0) {
                for (Entity e : instances.getResult()) {
                    if (isCancelled()) {
                        break;
                    }
                    StringBuilder buf = new StringBuilder();
                    buf.append(appbuf);
                    buf.append(e.getName()).append('|');
                    String val = e.get(StateConstants.FQDN);
                    if (StringUtils.isBlank(val)) {
                        continue;
                    }
                    buf.append(val.replace('|', '.')).append('|');
                    val = e.get(StateConstants.IP);
                    if (StringUtils.isBlank(val)) {
                        continue;
                    }
                    buf.append(val.replace('|', '.')).append('|');
                    addAttribute(buf, e, StateConstants.ADMIN_STATUS);
                    synchronized(out) {
                        out.write(INSTANCE.getBytes());
                        out.write('|');
                        out.write(buf.toString().getBytes());
                        out.write('\n');
                    }
                }
            }
            return true;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure indexing service instance data.");
        }
        return false;
    }

    private boolean indexRacks(OutputStream out, Entity e) {
        try {
            StringBuilder buf = new StringBuilder();
            buf.append(e.getName()).append('|');
            addAttribute(buf, e, StateConstants.RACKPROFILE);
            if (e.contains(StateConstants.ADMINSTATUS)) {
                addAttribute(buf, e, StateConstants.ADMINSTATUS);
            } else {
                addAttribute(buf, e, StateConstants.HEALTH_STATE);
            }
            addAttribute(buf, e, StateConstants.AVAILABLITYZONE);
            addAttribute(buf, e, StateConstants.OWNER);
            synchronized(out) {
                out.write(RACK.getBytes());
                out.write('|');
                out.write(buf.toString().getBytes());
                out.write('\n');
            }
            LOG.INFO(this, "Indexing Rack: start "+e.get("indexNumber")+ " >>> " + e.getName());
            if (!indexSwitches(out, e, buf.toString())) {
                return false;
            }
            if (!indexAssets(out, e, buf.toString(),
                PaasContext.getBooleanProperty("stateserver.racks.paypal.enable", false))) {
                return false;
            }
            LOG.INFO(this, "Indexing Rack: end "+e.get("indexNumber")+ " >>> " + e.getName());

            return true;
        } catch (Exception ex) {
            LOG.ERROR(this, ex, "Failure indexing racks.");
        }
        return false;
    }

    private boolean indexSwitches(OutputStream out, Entity rack, String rackbuf) {
        try {
            List<Entity> r = StateServer.getInstance().getRackSwitchesFromRack(rack.getName(), 
                StateServer.SOURCE.DEFAULT);
            if (r != null && r.size() > 0) {
                for (Entity e : r) {
                    if (isCancelled()) {
                        break;
                    }
                    // Skip switches not onboarded with a NetworkDevice link
                    if (!e.contains(StateConstants.IPADDRESS)) {
                        continue;
                    }
                    StringBuilder buf = new StringBuilder();
                    buf.append(rackbuf);
                    buf.append(e.getName()).append('|');

                    addAttribute(buf, e, StateConstants.MANUFACTURER);
                    addAttribute(buf, e, StateConstants.IPADDRESS);
                    addAttribute(buf, e, StateConstants.LABEL);
                    synchronized(out) {
                        out.write(SWITCH.getBytes());
                        out.write('|');
                        out.write(buf.toString().getBytes());
                        out.write('\n');
                    }
                }
            }
            return true;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure indexing switches.");
        }
        return false;
    }

    private boolean indexAssets(OutputStream out, Entity rack, 
        String rackbuf, boolean paypalOnly) {
        try {
            EntityResult r = StateServer.getInstance().assets(rack.getName(), 
                true, StateServer.SOURCE.DEFAULT);
            if (r != null && r.getTotalNum() > 0) {
                for (Entity e : r.getResult()) {
                    if (isCancelled()) {
                        break;
                    }

                    // Only index RR-PayPal and RR-PayPal-Cloud assets if paypalOnly
                    if (paypalOnly && 
                        (!e.contains(StateConstants.RESERVED_RESOURCE) ||
                        e.get(StateConstants.RESERVED_RESOURCE).indexOf("PayPal") < 0)) {
                        continue;
                    }
                    String assetId = e.getName();
                    String healthstatus = e.get(StateConstants.HEALTHSTATUS);
                    if(Validator.isAsset(assetId) && "maintenance".equalsIgnoreCase(healthstatus)){
                    	try{
	                    	LCMState status = LifeCycleManager.getInstance().getLCMState(assetId, false, false);                    		
	                    	if (LCMState.Repaired==status){
	                    		status = LifeCycleManager.getInstance().loadState(assetId)==LCMState.InRepair?LCMState.InRepair:status;	                    		
	                    	}
	                    	e.set(StateConstants.LCMSTATUS, status.name());
	                    	long days = AssetLifeManager.getInstance().getCurrentStatusDays(assetId, status);	                    	
	                    	e.set(StateConstants.LCMSTATUSDAYS, days+"");
                    	}catch(Exception ignore){}
                    	
                    }
                    if(Validator.isAsset(assetId) && "healthy".equalsIgnoreCase(healthstatus) && 
                            (LCMState.Down.equals(LifeCycleManager.loadState(assetId)) || LCMState.Error.equals(LifeCycleManager.loadState(assetId)))) {
                        LifeCycleManager.getInstance().getLCMState(assetId, false, false);
                    }
                    StringBuilder buf = new StringBuilder();
                    buf.append(rackbuf);
                    buf.append(e.getName()).append('|');
                    addAttribute(buf, e, StateConstants.MANUFACTURER);
                    addAttribute(buf, e, StateConstants.MAC);
                    addAttribute(buf, e, StateConstants.SERVERTYPE);
                    addAttribute(buf, e, StateConstants.STATE);
                    addAttribute(buf, e, StateConstants.HEALTHSTATUS);
                    addAttribute(buf, e, StateConstants.CLASS_OF_SERVICE);
                    buf.append(Integer.toString(DateUtil.daysBefore(e.get("updated")))).append('|');
                    addAttribute(buf, e, StateConstants.MODIFIED);
                    addAttribute(buf, e, StateConstants.FAULTDOMAIN);
                    addAttribute(buf, e, StateConstants.SERIAL);
                    addAttribute(buf, e, StateConstants.RESERVED_RESOURCE);
                    addAttribute(buf, e, StateConstants.SKU);
                    addAttribute(buf, e, StateConstants.BIOS_RELEASE_DATE);
                    addAttribute(buf, e, StateConstants.BIOS_VERSION);
                    addAttribute(buf, e, StateConstants.BMCVERSION);
                    addAttribute(buf, e, StateConstants.ETHMAC);
                    addAttribute(buf, e, StateConstants.LOMIP);
                    addAttribute(buf, e, StateConstants.LCMSTATUS);
                    addAttribute(buf, e, StateConstants.LCMSTATUSDAYS);
                    addAttribute(buf, e, StateConstants.MODEL);
                    addAttribute(buf, e, StateConstants.OWNER);
                    addAttribute(buf, e, StateConstants.ASSETSTATUS);
                    addAttribute(buf, e, StateConstants.DISPOSITION);
                    addAttribute(buf, e, StateConstants.TAG);
                    addAttribute(buf, e, StateConstants.CAPACITY_STATE);
                    addAttribute(buf, e, StateConstants.CAPACITY_SUBSTATE);
                    synchronized(out) {
                        out.write(ASSET.getBytes());
                        out.write('|');
                        out.write(buf.toString().getBytes());
                        out.write('\n');
                    }
                    if (!indexServers(out, rack.getName(), e, buf.toString())) {
                        return false;
                    }
                }
            }
            return true;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure indexing assets.");
        }
        return false;
    }

    private boolean indexServers(OutputStream out, String rackid, 
        Entity asset, String assetbuf) {
        try {
            EntityResult r = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(), 
                StateServer.SOURCE.DEFAULT);
            if (r != null && r.getTotalNum() > 0) {
                for (Entity e : r.getResult()) {
                	try {
                		 if (isCancelled()) {
                             break;
                         }
                         StringBuilder buf = new StringBuilder();
                         buf.append(assetbuf);
                         buf.append(e.getName()).append('|');
                         addAttribute(buf, e, StateConstants.FQDN);
                         addAttribute(buf, e, StateConstants.COMPUTETYPE);
                         addAttribute(buf, e, StateConstants.ADMINSTATUS);
                         addAttribute(buf, e, StateConstants.OSCOMPUTEPROFILE);
                         addAttribute(buf, e, StateConstants.OSCOMPUTEVERSION);
                         buf.append(Integer.toString(DateUtil.daysBefore(e.get("updated")))).append('|');
                         addAttribute(buf, e, StateConstants.ASSETSTATUS);
                         addAttribute(buf, e, StateConstants.MANAGER);
                         addAttribute(buf, e, StateConstants.AVAILABLECAPACITY);
                         addAttribute(buf, e, StateConstants.TOTALCAPACITY);
                         addAttribute(buf, e, StateConstants.ACCOUNT_LABEL);

                         int vmcount = 0;
                         EntityResult vmr = null;
                         if (StateServerUtil.hasVMs(asset) || StateServerUtil.hasVMs(e)) {
                             vmr = StateServer.getInstance().virtualMachinesOnServer(e.getName(), 
                                 StateServer.SOURCE.DEFAULT);
                             if (vmr != null && vmr.getTotalNum() > 0) {
                                 vmcount = vmr.getTotalNum();
                             }
                         }
                         buf.append(Integer.toString(vmcount)).append('|');
                         addAttribute(buf, e, StateConstants.CPUUSAGEPERCENTAGE);

                         synchronized(out) {
                             out.write(SERVER.getBytes());
                             out.write('|');
                             out.write(buf.toString().getBytes());
                             out.write('\n');
                         }
                         if (vmr != null && vmr.getTotalNum() > 0) {
                             if (!indexVMs(out, e, vmr, buf.toString())) {
                                 return false;
                             }
                         }
                         if (PaasContext.getBooleanProperty("indexer.kvm.enable", false) && 
                             StateConstants.COMPUTETYPE_OPENSTRATUS.equals(e.get(StateConstants.COMPUTETYPE))) {
                             // Ignore KVM index failures for now until Nova stability is understood
                         	indexKVMs(out, rackid, asset, e);
                         }
					} catch (Exception e2) {
						LOG.ERROR(this, e2,"failure happens when indexing server");
					}
                   
                }
            }
            return true;
        } catch (Exception ex) {
            LOG.ERROR(this, ex, "Failure indexing servers.");
        }
        return false;
    }

    private boolean indexVMs(OutputStream out, Entity server, EntityResult r, String serverbuf) {
        try {
            if (r != null && r.getTotalNum() > 0) {
                for (Entity e : r.getResult()) {
                    if (isCancelled()) {
                        break;
                    }
                    StringBuilder buf = new StringBuilder();
                    buf.append(serverbuf);
                    addAttribute(buf, e, StateConstants.FQDN);
                    addAttribute(buf, e, StateConstants.IPADDRESS);
                    addAttribute(buf, e, StateConstants.TYPE);
                    addAttribute(buf, e, StateConstants.COMPUTETYPE);
                    addAttribute(buf, e, StateConstants.ADMINSTATUS);
                    addAttribute(buf, e, StateConstants.OSCOMPUTEPROFILE);
                    addAttribute(buf, e, StateConstants.OSCOMPUTEVERSION);
                    buf.append(Integer.toString(DateUtil.daysBefore(e.get("updated")))).append('|');
                    addAttribute(buf, e, StateConstants.ASSETSTATUS);
                    addAttribute(buf, e, StateConstants.ACCOUNT_LABEL);
                    addAttribute(buf, e, StateConstants.ADMIN_NOTES);
                    addAttribute(buf, e, StateConstants.CPUUSAGEPERCENTAGE);
                    addAttribute(buf, e, StateConstants.REQUESTER_EMAIL);
                    addAttribute(buf, e, StateConstants.UUID);
                    addAttribute(buf, e, StateConstants.C3_TENANT);
                    synchronized(out) {
                        out.write(VM.getBytes());
                        out.write('|');
                        out.write(buf.toString().getBytes());
                        out.write('\n');
                    }
                }
            }
            return true;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure indexing VMs.");
        }
        return false;
    }

    private boolean indexKVMs(OutputStream out, String rackid, 
        Entity asset, Entity server) {
    	EntityResult er;
		try {
			er = NovaManager.getInstance().getTenants(
                StateServerUtil.getRackTLA(rackid),
                server.get(StateConstants.FQDN));
			if (er != null) {
				for (Entity e : er.getResult()) {
	                if (isCancelled()) {
	                    break;
	                }
					StringBuilder buf = new StringBuilder();
					String ipAddress = e.get(StateConstants.IPADDRESS);
					if (ipAddress != null) {
						int idx = ipAddress.indexOf(",");
						if (idx != -1) {
							// take first IP in the list
							buf.append(ipAddress.substring(0, idx)).append("|");
						} else {
							buf.append(ipAddress).append("|");
						}
					} else {
						buf.append("").append("|");
					}
					buf.append(server.get(StateConstants.FQDN)).append("|");
					buf.append(e.getName()).append("|");
					//Fetch following information from CMS
					EntityResult nsResult = StateServer.getInstance().nodeServer(e.get(StateConstants.IPADDRESS), SOURCE.CMS);
					Entity ns = nsResult != null ? nsResult.getSingle(): null;
					Entity metadata = e.getSingleChild(StateConstants.METADATA);
					
					if(metadata.contains(StateConstants.FQDN)){
						buf.append(metadata != null ? metadata.get(StateConstants.FQDN) : "").append("|");
					} else {
						if(ns!=null){
							addAttribute(buf, ns, StateConstants.FQDN);
						} else {
							//Add empty space
							buf.append("").append("|");
						}
					}
					
					buf.append(metadata != null ? metadata.get(StateConstants.USER_NAME) : "").append("|");
					buf.append(metadata != null ? metadata.get(StateConstants.PROJECT_COS) : "").append("|");
					buf.append(e.get(StateConstants.VCPU)).append("|");
					buf.append(e.get(StateConstants.MEMORY)).append("|");
					buf.append(e.get(StateConstants.DISK)).append("|");
					buf.append(asset.get(StateConstants.RACKID)).append("|");
					buf.append(asset.getName()).append("|");
					buf.append(e.get(StateConstants.STATUS)).append("|");
					buf.append(StateServerUtil.getRackTLA(rackid)).append("|");
					buf.append(e.get(StateConstants.ID)).append("|");
					buf.append(e.get(StateConstants.ZONE)).append("|");
					buf.append(e.get(StateConstants.REGION)).append("|");
					buf.append(e.get(StateConstants.IPADDRESS)).append("|");
					
					if(ns!=null){
						addAttribute(buf, ns, StateConstants.ADMINSTATUS);
						addAttribute(buf, ns, StateConstants.ASSETSTATUS);
						addAttribute(buf, ns, StateConstants.ADMIN_NOTES);
					} else {
						addAttribute(buf, e, StateConstants.ADMINSTATUS);
						addAttribute(buf, e, StateConstants.ASSETSTATUS);
						addAttribute(buf, e, StateConstants.ADMIN_NOTES);
					}
					synchronized(out) {
						out.write(KVM.getBytes());
						out.write('|');
						out.write(buf.toString().getBytes());
						out.write('\n');
					}
				}
			}
            return true;
		} catch (Exception e1) {
			LOG.ERROR(this, e1, "Failure indexing KVMs.");
		}
    	return false;
    }

    private void addAttribute(final StringBuilder buf, final Entity e, final String name) {
        String val = e.get(name);
        if (StringUtils.isBlank(val) || "null".equals(val)) {
            val = UNKNOWN;
        } if (StateConstants.OSCOMPUTEPROFILE.equals(name)) {
            val = LoadIndex.cleanupOSProfile(val);
        } else if (StateConstants.OSCOMPUTEVERSION.equals(name)) {
            val = LoadIndex.cleanupOSVersion(val);
        }
        val = val.replace("\n", " ").replace("\r", " ");
        buf.append(val.replace('|', '.').trim()).append('|');
    }
}
