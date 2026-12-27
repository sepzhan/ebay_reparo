package com.ebay.cloud.reparo.ras;

import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.SearchIndex;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

public class RASManager {

	 	private static RASManager s_instance = null;
	    private static Initializable s_initializable = null;
	    public static RASManager getInstance() {
	        if (s_instance == null) {
	            getInitializable();
	        }
	        if (s_instance == null) {
	            LOG.FATAL(RASManager.class, Thread.currentThread().getStackTrace(),
	                "RAS manager is not initialized!");
	        }
	        return s_instance;
	    }

	    // Used with unit tests only!
	    public static void setInstance(RASManager iaasManager) {
	        s_instance = iaasManager;
	    }
	    

	    public static synchronized Initializable getInitializable() {
	        if (s_initializable == null) {
	            BaseInitializable initializable = new BaseInitializable() {
	                protected void initialize(final InitializationContext context) {
	                    s_instance = new RASManager();
	                }
	                protected void shutdown(final InitializationContext context) {
	                    s_initializable = null;
	                }
	            };
	            s_initializable = initializable;
	            return s_initializable;
	        }
	        return s_initializable;
	    }

	    public RASManager() {
	        LOG.INFO(this, "RASManager initialized.");
	    }
	    
	    //Returns list of hypervisors in descending order of cpu usage 95%ile value between the specified limits
	    //Takes maximum if no upperlimit is passed
	    public EntityResult getHotHypervisorList(String lowerLimit, String upperLimit, int count){
	    	List<Entity> hypervisors = new ArrayList<Entity>();
	    	EntityResult result = new EntityResult();
	    	if (PaasContext.getBooleanProperty("hypervisor.index.utilization", true)) {
	    		 SearchIndex sindex = (SearchIndex)IndexManager.getInstance().getIndex("ebay", IndexManager.TYPEAHEAD_INDEX);
	    		 if (sindex != null && sindex.getList() != null) {
	             	for (Entity entity : sindex.getList()) {
	             		try{
	             			if (IndexManager.SERVER.equals(entity.getType()) && "Production".equalsIgnoreCase(entity.get(StateConstants.CLASS_OF_SERVICE)) 
	             					&& entity.contains(StateConstants.CPUUSAGEPERCENTAGE) && "hypervisorESX".equalsIgnoreCase(entity.get(StateConstants.COMPUTETYPE))
	             					&& !entity.get(StateConstants.CPUUSAGEPERCENTAGE).equalsIgnoreCase("n/a")) {
	             				
	             				if(entity.contains(StateConstants.RESERVED_RESOURCE)){
	             					if(!"RR-Global-Prod".equalsIgnoreCase(entity.get(StateConstants.RESERVED_RESOURCE))){
	             						continue;
	             					}
	             				}
	             				if (entity.contains(StateConstants.HEALTHSTATUS)){
	             					if("maintenance".equalsIgnoreCase(entity.get(StateConstants.HEALTHSTATUS))){
	             						continue;
	             					}
	             				}
	             				
		             			double cpuUsage = Double.parseDouble(entity.get(StateConstants.CPUUSAGEPERCENTAGE));
		             			if (cpuUsage < 0 ||cpuUsage > 1) {
		             				LOG.ERROR(this, "Bad Hypervisor: "+entity.getName()+" Util: " +entity.get(StateConstants.CPUUSAGEPERCENTAGE));
		             			}
		             			if (cpuUsage >= Double.parseDouble(lowerLimit)) {
		             				if (StringUtils.isNotBlank(upperLimit)){
		             					if (cpuUsage > Double.parseDouble(upperLimit)) {
		             						continue;
		             					}
		             				}
	             					hypervisors.add(entity);
		             			} 
		             		}
	             		} catch (Exception e){
	             			LOG.INFO(this, "Error gettig cpuusage: "+e.getMessage());
	             		}
	             	}
	    		 }	else {
	    			 LOG.ERROR(this, "Search index empty");
	    			 return null;
	    		 }
	    	} else  {
	    		result =  StateServer.getInstance().hottestHypervisors(lowerLimit, upperLimit);
		    	for (Entity e: result.getResult()) {
					JSONObject obj = JSONObject.fromObject(e.get("cpuMetrics"));
					JSONObject obj2 = obj.getJSONObject("cpuUsagePercentage");
					JSONObject obj3 = obj2.getJSONObject("latestValue");
					//JSONObject obj3 = obj2.getJSONObject("95percentilValue");
					String value = obj3.getString("metricsValue");
					e.set(StateConstants.CPUUSAGEPERCENTAGE, value);
					hypervisors.add(e);
				}
	    	}
	    	
	    	Collections.sort(hypervisors, new HypervisorUsageComp());
	    	//Limiting the size of list to count specified
	    	if (count > 0) {
	    	    hypervisors = hypervisors.subList(0, count > hypervisors.size() ? hypervisors.size() : count);
	    	}	    	
	    	
	    	updateHypervisors(hypervisors);
	    	result.setResult(hypervisors);
	    	
	    	return result;
	    }
	    
	    class HypervisorUsageComp implements Comparator<Entity>{
	    	 
	        @Override
	        public int compare(Entity e1, Entity e2) {
	            if(Double.parseDouble(e1.get(StateConstants.CPUUSAGEPERCENTAGE)) > Double.parseDouble(e2.get(StateConstants.CPUUSAGEPERCENTAGE))){
	                return 1;
	            } else {
	                return -1;
	            }
	        }
	    }
	    public Map<String, HashSet<Entity>> buildvmsMap(List<String> hypervisors){
	    	Map<String, HashSet<Entity>> vmsmap  = new HashMap<String, HashSet<Entity>>();
	    	for (String hypervisor: hypervisors) {
	    		EntityResult er = StateServer.getInstance().vmStatsOnHypervisor(hypervisor);
	    		HashSet<Entity> vmsentity = new HashSet<Entity>();
	    		if(er != null && er.getTotalNum() >0) {
	    			for (Entity e: er.getResult()) {
	    				JSONObject cpuusageObjbasic = JSONObject.fromObject(e.get("cpuMetrics"));
	    				if (cpuusageObjbasic != null && cpuusageObjbasic.containsKey(StateConstants.CPUUSAGEPERCENTAGE)) {
	    					JSONObject cpuusageObj = cpuusageObjbasic.getJSONObject(StateConstants.CPUUSAGEPERCENTAGE);
	    					if(cpuusageObj != null && cpuusageObj.containsKey("95percentilValue")) {
	    						JSONObject cpuusage95Obj = cpuusageObj.getJSONObject("95percentilValue");
		    					if (cpuusage95Obj != null && cpuusage95Obj.containsKey("metricsValue")) {
		    						String cpuusage = cpuusage95Obj.getString("metricsValue");
				    				e.set(StateConstants.CPUUSAGEPERCENTAGE, cpuusage);
				    				vmsentity.add(e);
		    					} 
		    				}
	    				}
	    			}
	    			vmsmap.put(hypervisor, vmsentity);
	    		}
	    	}
	    	
	    	return vmsmap;
	    }
	    public void updateHypervisors(List<Entity> hypervisors){
	    	List<String> servers = new ArrayList<String>();
	    	for (Entity e:hypervisors) {
	    		servers.add(e.getName());
	    	}
	    	Map<String, HashSet<Entity>> vmsmap = null;
	    	if (PaasContext.getBooleanProperty("hypervisor.index.utilization", true)) {
	    		vmsmap = IndexManager.getInstance().searchMultiple(IndexManager.getInstance().getMaster(), 
	    				IndexManager.VM, StateConstants.SERVERHOSTNAME, servers);
	    	} else {
	    		vmsmap =  buildvmsMap(servers);
	    	}
	    	if (vmsmap == null){
	    		LOG.ERROR(this, "Failed to retrieve vms for the hot hypervisors");
	    		return;
	    	}
	    	int hypsize = hypervisors.size();
	    	int count = 0;
	    	
	    	for (Entity e: hypervisors){
	    		LOG.DEBUG(this, "Working on "+count+" of "+hypsize+" hypervisors");
	    		count++;
	    		String ip = null;
	    		 
	    		HashSet<Entity> vms = vmsmap.get(e.getName());
	    		if(vms == null || vms.size() == 0) {
	    			LOG.INFO(this, "No vms or failed fetching hypervisor vms");
	    			continue;
	    		}
	    		Entity hotVM = getHotVM(vms);
	    		if (hotVM != null) {
	    			String appName = hotVM.get(StateConstants.APPSERVICE);
	    			if (appName == null) {
	    				LOG.INFO(this, "App service: " + hotVM.getName());
	    			}
	    			e.set(StateConstants.APPSERVICE, appName);
	    			e.set(StateConstants.APPSERVICE_ID,  URLDecoder.decode(hotVM.get(StateConstants.APPSERVICE_ID)));
	    			
	    			ip = null;
	    			if (hotVM.contains(StateConstants.IP)) {
		    			ip = hotVM.get(StateConstants.IP);
		    		} else if (hotVM.contains(StateConstants.IPADDRESS)) {
		    			ip = hotVM.get(StateConstants.IPADDRESS);
		    		} else if (Validator.isIPAddress(hotVM.getName())){
		    			ip = hotVM.getName();
		    		}
	    			e.set("hotVM", ip);
	    			e.set("hotVMFQDN", hotVM.getName());
	    			e.set("vmCPU", hotVM.get(StateConstants.CPUUSAGEPERCENTAGE));
	    			e.set(StateConstants.ARCHITECTURE, hotVM.get(StateConstants.ARCHITECTURE));
	    		} else {
	    			LOG.INFO(this, "Hypervisor without proper hot VM " + e.getName()+"  Its VMS: " +vms.toString());
	    		}
	    	}
	    }
	    public boolean validateVM(Entity vm) {
			Assets.fqdnExtensions(IndexManager.getInstance().getMaster(), vm);
			List<String> exclusionList = PaasContext.getListProperty("rebalancing.exclusion.pools");
			if (StringUtils.isNotEmpty(vm.get(StateConstants.INSTANCE_ID)) && 
					(StateConstants.MANAGEDBY_PaaS.equalsIgnoreCase(vm.get(StateConstants.MANAGEDBY))  && "r1".equalsIgnoreCase(vm.get(StateConstants.ARCHITECTURE)) ) 
					|| (StateConstants.MANAGEDBY_CLAW.equalsIgnoreCase(vm.get(StateConstants.MANAGEDBY)) && "v3".equalsIgnoreCase(vm.get(StateConstants.ARCHITECTURE)) )) {
			
				String appLabel = vm.get(StateConstants.APPSERVICE);
				if (appLabel == null) {
					LOG.ERROR(this, "Empty app label: " + vm.getName());
				}
				//Should not belong to exclusion list
				if (!exclusionList.contains(appLabel)){
					return true;
				}
			}
			return false;
		}

		//Returns hot vm among the vms passed based on max usage and considering app type
		public Entity getHotVM(HashSet<Entity> vms){
			Entity hotVM = null;
			
			double maxusage = 0.0;
			if (vms == null || vms.size() == 0){
				return null;
			}
			for (Entity vm: vms){
				try{
					if (!vm.contains("cpuUsagePercentage")) {
						continue;
					} else if ("n/a".equalsIgnoreCase(vm.get("cpuUsagePercentage"))){
						continue;
					}
					double usage = vm.contains("cpuUsagePercentage")  ? Double.parseDouble(vm.get("cpuUsagePercentage")) : 0.0;
					if (usage > maxusage){
						Entity vmEntity = vm;
						if (vmEntity != null) {
							if (validateVM(vmEntity)){
								maxusage = usage;
								hotVM = vmEntity;
							}
						}					
					}
				} catch(Exception e) {
					return null;
				}
			}
			return  hotVM;
		}
}
