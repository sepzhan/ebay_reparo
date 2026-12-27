//package com.ebay.cloud.reparo.api.v2;
//
//import java.net.URL;
//import java.util.ArrayList;
//import java.util.List;
//import java.util.Map;
//import java.util.concurrent.Callable;
//import java.util.concurrent.ExecutorService;
//import java.util.concurrent.Future;
//import java.util.concurrent.TimeUnit;
//
//import javax.servlet.http.HttpServletRequest;
//import javax.ws.rs.GET;
//import javax.ws.rs.Path;
//import javax.ws.rs.PathParam;
//import javax.ws.rs.Produces;
//import javax.ws.rs.QueryParam;
//import javax.ws.rs.core.Context;
//import javax.ws.rs.core.HttpHeaders;
//import javax.ws.rs.core.Response;
//import javax.ws.rs.core.UriInfo;
//
//import net.sf.json.JSONArray;
//import net.sf.json.JSONObject;
//
//import org.apache.commons.lang.StringUtils;
//import org.apache.commons.lang.Validate;
//
//import com.ebay.cloud.reparo.api.Racks;
//import com.ebay.cloud.reparo.api.data.Entity;
//import com.ebay.cloud.reparo.api.data.EntityResponse;
//import com.ebay.cloud.reparo.api.data.EntityResult;
//import com.ebay.cloud.reparo.api.data.PaasStatus;
//import com.ebay.cloud.reparo.config.PaasContext;
//import com.ebay.cloud.reparo.diagnostics.FaultReport;
//import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants.DOMAIN;
//import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
//import com.ebay.cloud.reparo.iaas.IaasManager;
//import com.ebay.cloud.reparo.index.DiscoveryIndex;
//import com.ebay.cloud.reparo.index.IndexManager;
//import com.ebay.cloud.reparo.index.LoadIndex;
//import com.ebay.cloud.reparo.ipmi.BMC;
//import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
//import com.ebay.cloud.reparo.ipmi.SPCBMCApiClient;
//import com.ebay.cloud.reparo.ipmi.SPCCommonService;
//import com.ebay.cloud.reparo.jobs.JobUtil;
//import com.ebay.cloud.reparo.nova.NovaManager;
//import com.ebay.cloud.reparo.stackstash.StackStashManager;
//import com.ebay.cloud.reparo.stateserver.StateConstants;
//import com.ebay.cloud.reparo.stateserver.StateServer;
//import com.ebay.cloud.reparo.stateserver.StateServerApp;
//import com.ebay.cloud.reparo.stateserver.StateServerUtil;
//import com.ebay.cloud.reparo.stateserver.Validator;
//import com.ebay.cloud.reparo.util.DiscoveryUtil;
//import com.ebay.cloud.reparo.util.LOG;
//import com.ebay.cloud.reparo.util.NetworkUtil;
//import com.ebay.cloud.reparo.util.SherlockHealth;
//
///**
// * CMS query
// */
//@Path ("/v2/assets")
//public class Assets {
//
//    /**
//     * Retrieve the details of a given asset.
//     *
//     * @param fqdn  The fqdn of the nodeserver which belong to the asset want query or directly give the assetid
//     * @param page   Optional page to display output: /dashboard/asset.jsp (default)
//     * @param output   Optional output type: json | html (default)
//     * @param callback   The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//    @GET
//    @Path("{fqdn}")
//    @Produces("application/json")
//    public Response asset(
//        @PathParam("fqdn") final String fqdn,
//        @QueryParam("page") String page,
//        @QueryParam("output") String output,
//        @QueryParam("callback") String callback,
//        @Context HttpHeaders headers,
//        @Context HttpServletRequest request,
//        @Context UriInfo uriInfo) {
//
//    	String id = null;
//    	String rackid=null;
//    	String opage = "/dashboard/asset.jsp";
//    	EntityResponse r = new EntityResponse("asset", fqdn, uriInfo, headers, request);
//    	try {
//	    	if(Validator.isAsset(fqdn)){
//	    		id = fqdn;
//	    	}else{
//	            Validate.notEmpty(fqdn, "fqdn may not be empty");
//				id =  StateServer.getInstance().findAsset(fqdn);
//				if (id==null){
//		            EntityResult noderesult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "server:"+ fqdn, 1, false);
//					Validate.isTrue(noderesult.getTotalNum() ==1,
//							"Hypervisor not found. " + fqdn);
//					Entity nodeserver = noderesult.getFirst();
//					id =  nodeserver.get(StateConstants.ASSETID);
//					rackid =  nodeserver.get(StateConstants.RACKID);
//				}
//	    	}
//			Validate.notEmpty(id, "assetid not found");
//
//
//			if(rackid==null){
//				EntityResult assetresult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:"+ id.toLowerCase(), 1, false);
//				Validate.isTrue(assetresult.getTotalNum() ==1,
//						"asset not found. " + id);
//				Entity asset = assetresult.getFirst();
//				rackid =  asset.get(StateConstants.RACKID);
//			}
//
//			Validate.notEmpty(id, "rackid not found");
//
//
//	        r.setLabel(id);
//	        r.setParent(rackid);
//
//
//	        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
//	            opage = page;
//	        }
//
//            if (StateServer.getInstance().isHealthy(r)) {
//                Assets.loadAsset(r, rackid.trim(), id.trim(), true, true, false);
//                r.getStatus().setStatusCode(PaasStatus.OK);
//            }
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Asset query failure: " + uriInfo.getPath());
//            return r.finish(output, callback, opage, e);
//        }
//
//        return r.finish(output, callback, opage);
//    }
//
//
//
//
//    public static int loadAsset(final EntityResponse r, final String rackid,
//        final String assetid, boolean loadVMs, boolean loadTickets,
//        final boolean showAvgSherlockData)
//        throws Exception {
//        long start = System.currentTimeMillis();
//        Map<String, Entity> hardwares = StateServer.getInstance().hardwares(rackid, assetid);
//        final Entity rack = hardwares.get("rack");
//        final Entity asset = hardwares.get("asset");
//        EntityResult result = new EntityResult();
//        result.setResult(asset);
//        r.setResult(result);
//
//        ExecutorService executor = PaasContext.newFixedThreadPool(20, 10000);
//        List<Future<Void>> futuresList = new ArrayList<Future<Void>>();
//        int vmcount  = 0;
//        if (asset != null) {
//            JobUtil.checkAdvisoryLocks(asset);
//            asset.addChild("rack", rack);
//            if (loadTickets) {
//                EntityResult tresult = IndexManager.getInstance().tickets(r.getSource(), assetid, false);
//                if (tresult != null && tresult.getTotalNum() > 0) {
//                    asset.addChildren("tickets", tresult.getResult());
//                }
//                EntityResult mresult = IndexManager.getInstance().messages(r.getSource(), assetid);
//                if (mresult != null && mresult.getTotalNum() > 0) {
//                    asset.addChildren("messages", mresult.getResult());
//                }
//            }
//            Assets.assetExtensions(r.getSource(), asset);
//
//            if (loadVMs || loadTickets) {
//                Future<Void> lomFuture = executor.submit(new Callable<Void>() {
//                    public Void call() throws Exception {
//                        Assets.lomExtensions(asset);
//                        return null;
//                    }
//                });
//                futuresList.add(lomFuture);
//            }
//
//            Future<Void> spcFuture = executor.submit(new Callable<Void>() {
//                public Void call() throws Exception {
//
//                    Assets.spcExtensions(asset,false);
//                    return null;
//                }
//            });
//            futuresList.add(spcFuture);
//            final Entity nodeServer = hardwares.get("nodeserver");
//            if (nodeServer != null) {
//                JobUtil.checkAdvisoryLocks(nodeServer);
//                Assets.osExtensions(r.getSource(), nodeServer);
//                asset.addChild("phy_server", nodeServer);
//                if (StateServerUtil.hasVMs(nodeServer) || StateServerUtil.hasVMs(asset)) {
//                	List<Entity> virtualMachines = null;
//                	if(!nodeServer.contains("vms")){
//                		virtualMachines = StateServer.getInstance().virtualMachinesOnServer(nodeServer.getName(), StateServer.SOURCE.DEFAULT).getResult();
//                	} else {
//                		virtualMachines = nodeServer.getChildren("vms");
//                	}
//                    if (virtualMachines != null && virtualMachines.size() > 0) {
//                        vmcount = virtualMachines.size();
//                        if (loadVMs) {
//                            nodeServer.addChildren("vms", virtualMachines);
//                            for (final Entity vm : virtualMachines) {
//                                Future<Void> vmExtFuture = executor.submit(new Callable<Void>() {
//                                    public Void call() throws Exception {
//                                        Assets.osExtensions(r.getSource(), vm);
//                                        Assets.fqdnExtensions(r.getSource(), vm);
//                                        DiscoveryUtil.pingStatus(vm);
//                                        JobUtil.checkAdvisoryLocks(vm);
//                                        Assets.appExtensions(vm);
//                                        return null;
//                                    }
//                                });
//                                futuresList.add(vmExtFuture);
//                            }
//                        }
//                    }
//                } else {
//                    if (asset.contains(StateConstants.SERVERTYPE) &&
//                        StateConstants.SERVERTYPE_BAREMETAL.equals(asset.get(StateConstants.SERVERTYPE))) {
//                        Future<Void> sherlockFuture = executor.submit(new Callable<Void>() {
//                            public Void call() throws Exception {
//                                SherlockHealth sherlock = new SherlockHealth();
//                                sherlock.sherlockHealthStatus(r.getSource(),
//                                    nodeServer, showAvgSherlockData,
//                                    PaasContext.getIntProperty("sherlock.time.duration", -120));
//                                return null;
//                            }
//                        });
//                        futuresList.add(sherlockFuture);
//                    }
//                }
//
//                if (loadVMs &&
//                		DomainConfigManager.getInstance().isDomain(DOMAIN.C3HV, assetid) &&
//                    PaasContext.getBooleanProperty("nova.enable", false)) {
//                    nodeServer.set("hasTenants", Boolean.toString(true));
//
//                    Future<Void> tenantsFuture = executor.submit(new Callable<Void>() {
//                        public Void call() throws Exception {
//                	        EntityResult er = NovaManager.getInstance().getTenants(
//                                StateServerUtil.getRackTLA(rackid),
//                                nodeServer.get(StateConstants.FQDN));
//                	        if (er != null && er.getResult() != null) {
//                                nodeServer.addChildren("tenants", er.getResult());
//                	        }
//                            return null;
//                        }
//                    });
//                    futuresList.add(tenantsFuture);
//                }
//
//                if (!StateServerUtil.hasVMs(asset) && !StateServerUtil.hasVMs(nodeServer)) {
//                    //vcluster extensions
//                    Future<Void> vclusterFuture = executor.submit(new Callable<Void>() {
//                        public Void call() throws Exception {
//                            StateServer.getInstance().vclusterInfo(nodeServer,
//                                StateServer.SOURCE.DEFAULT);
//                            return null;
//                        }
//                    });
//                    futuresList.add(vclusterFuture);
//
//                    //fqdn extensions
//                    Future<Void> fqdnExtFuture = executor.submit(new Callable<Void>() {
//                        public Void call() throws Exception {
//                            Assets.fqdnExtensions(r.getSource(), nodeServer);
//                            return null;
//                        }
//                    });
//                    futuresList.add(fqdnExtFuture);
//                }
//
//                Future<Void> pingExtFuture = executor.submit(new Callable<Void>() {
//                    public Void call() throws Exception {
//                        DiscoveryUtil.pingStatus(nodeServer);
//                        return null;
//                    }
//                });
//                futuresList.add(pingExtFuture);
//            }
//
//            Future<Void> techrefreshFuture = executor.submit(new Callable<Void>() {
//                public Void call() throws Exception {
//                	 //get Tech refresh info
//                    try{
//                    	Entity sasset= null; //StackStashManager.getInstance().getAssetAnalysisAssetById( assetid);
//                    	if (sasset!=null){
//                    		String tyear=sasset.get("techrefresh_year");
//                    		String tmonth=sasset.get("techrefresh_month");
//                    		String tbucket=sasset.get("techrefresh_bucket");
//
//                    		if (!StringUtils.isEmpty(tyear) && !"0".equals(tyear)){
//                    			asset.set("techrefresh_year", tyear);
//                    			asset.set("techrefresh_month", tmonth);
//                    			asset.set("techrefresh_bucket", tbucket);
//                    		}
//                    	}
//                    }catch (Exception e){
//                    	LOG.ERROR(this, "error access stackstash");
//                    }
//                    return null;
//                }
//            });
//
//            futuresList.add(techrefreshFuture);
//
//
//            Assets.diagnosticExtensions(rack, asset, nodeServer, vmcount);
//
//            asset.set(StateConstants.ZONE, StateServer.getInstance().getavailabilityZone(asset.getName()));
//        }
//
//        try {
//            executor.shutdown();
//            // Wait until all threads are finish
//            executor.awaitTermination(300, TimeUnit.SECONDS);
//        } catch (Exception ex) {
//            executor.shutdownNow();
//        }
//
//        long end = System.currentTimeMillis();
//        asset.set("_assetLoadTimeTaken", ((end - start) / 1000) + " seconds");
//        return vmcount;
//    }
//
//	public static void assetExtensions(final String source, EntityResult assets) {
//        if (assets != null && assets.getResult() != null) {
//            for (Entity asset : assets.getResult()) {
//                Assets.assetExtensions(source, asset);
//            }
//        }
//    }
//
//    public static void assetExtensions(final String source, Entity entity) {
//        EntityResult sresult = IndexManager.getInstance().find(source, "asset:" + entity.getName().toLowerCase(), 1, false);
//        Racks.rackTicket(source, entity, entity.get(StateConstants.RACKID));
//        if (sresult != null && sresult.getResult() != null) {
//            for (Entity s : sresult.getResult()) {
//                if (s.contains(StateConstants.TICKET)) {
//                    entity.set(StateConstants.TICKET, s.get(StateConstants.TICKET));
//                    entity.set(StateConstants.TICKETTYPE, s.get(StateConstants.TICKETTYPE));
//                }
//                if (s.contains(StateConstants.FAULTCODE)) {
//                    entity.set(StateConstants.FAULTCODE, s.get(StateConstants.FAULTCODE));
//                    entity.set(StateConstants.FAULT, s.get(StateConstants.FAULT));
//                }
//                if (s.contains(StateConstants.SERVERTYPE)) {
//                    entity.set(StateConstants.SERVERTYPE, s.get(StateConstants.SERVERTYPE));
//                }
//                if (s.contains(StateConstants.COMPUTETYPE)) {
//                    entity.set(StateConstants.COMPUTETYPE, s.get(StateConstants.COMPUTETYPE));
//                }
//                Racks.rackTicket(source, s, s.get(StateConstants.RACKID));
//            }
//        }
//    }
//
//    public static boolean fqdnExtensions(final String source, Entity entity) {
//        final String fqdn = entity.contains(StateConstants.FQDN) ?
//            entity.get(StateConstants.FQDN) : entity.get(StateConstants.HOSTNAME);
//        EntityResult sresult = IndexManager.getInstance().find(source, fqdn, 5, false);
//        if (sresult != null && sresult.getResult() != null) {
//            for (Entity s : sresult.getResult()) {
//                if (IndexManager.INSTANCE.equals(s.getType())) {
//                    entity.set(StateConstants.APP_ODB_ID, s.get(StateConstants.ODB_ID));
//                    entity.set(StateConstants.ARCHITECTURE, s.get(StateConstants.ARCHITECTURE));
//                    entity.set(StateConstants.INSTANCE_ID, s.get(StateConstants.INSTANCE_ID));
//                    entity.set(StateConstants.APPSERVICE, s.get(StateConstants.APPSERVICE));
//                    entity.set(StateConstants.APPSERVICE_ID, s.get(StateConstants.APPSERVICE_ID));
//                    entity.set(StateConstants.MANAGEDBY, s.get(StateConstants.MANAGEDBY));
//                    entity.set(StateConstants.NUGGET, s.contains(StateConstants.NUGGET) ? s.get(StateConstants.NUGGET) : "");
//                    return true;
//                }
//            }
//        }
//        return false;
//    }
//
//    public static void diagnosticExtensions(Entity rack, Entity asset,
//        Entity server, int vmcount) {
//        FaultReport report = new FaultReport(rack, asset, server, vmcount,
//            false, false, false);
//        asset.set("remediationactions", report.getPossibleRemediations(null));
//    }
//
//    public static void lomExtensions(Entity asset) {
//        try {
//            EntityResult result = StateServer.getInstance().lomOnAsset(asset.getName(), StateServer.SOURCE.DEFAULT);
//            if (result != null && result.getResult() != null) {
//                Entity lom = result.getSingle();
//                if (lom != null) {
//                    asset.set(StateConstants.LOMIP, lom.getName());
//                    asset.set(StateConstants.PINGSTATUS, String.valueOf(NetworkUtil.ping(lom.getName())));
//                }
//            }
//        } catch (Exception e) {
//            LOG.WARN(Assets.class, "Failure retrieving lom information: " +
//                asset.getName());
//        }
//    }
//
//    public static void spcExtensions(Entity asset,boolean load){
//    	try {
//
//    		EntityResult result = StateServer.getInstance().getPolicyGroupFromSubnetByAssetId(asset.getName());
//    		List<String> testedSpcs = new ArrayList<>();
//    		if(null != result  && result.getTotalNum() > 0){
//    			if(load){
//    				JSONObject spcResult = new JSONObject();
//        			BMC bmc = new BMC(asset.get(StateConstants.RACKID), asset.getName(), asset.get(StateConstants.MANUFACTURER),
//                            asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null, null, null);
//
//        			for(Entity entity : result.getResult()){
//        				String spc = SPCCommonService.bmcEndpoint(entity);
//        				if(StringUtils.isNotBlank(spc)){
//        					if(testedSpcs.contains(spc)){
//        						continue;
//        					}
//        					testedSpcs.add(spc);
//        					if (!spc.endsWith("bmc") && !spc.endsWith("bmc/")) {
//        						spc = spc + (spc.endsWith("/")?"":"/") + "bmc";
//        					}
//        					JSONObject params = new JSONObject();
//        					params.put("spc_endpoint", spc);
//        					String bmcTestResult = SPCBMCApiClient.getInstance().performCmd(bmc, BMCOperation.BMCTEST, params);
//        					URL url = new URL(spc);
//        					spcResult.put(url.getHost(),bmcTestResult);
//
//        				}
//        			}
//        			if(null != spcResult.keySet() && !spcResult.keySet().isEmpty()){
//        				asset.set(StateConstants.SPC_STATUS, spcResult.toString());
//        			}
//    			}else{
//    				JSONArray spcUrls = new JSONArray();
//    				for(Entity entity : result.getResult()){
//        				String spc = SPCCommonService.spcEndpoint(entity);
//        				if(StringUtils.isNotBlank(spc)){
//        					if(testedSpcs.contains(spc)){
//        						continue;
//        					}
//        					testedSpcs.add(spc);
//        					URL url = new URL(spc);
//        					spcUrls.add(url.getHost());
//        				}
//        			}
//    				asset.set(StateConstants.SPC_STATUS_EXISTS, spcUrls.toString());
//    			}
//
//    		}
//
//		} catch (Exception e) {
//			LOG.WARN(Assets.class, "Failure retrieving spc info: " +
//	                asset.getName());
//		}
//    }
//
//    public static void appExtensions(Entity nodeServer) {
//        try {
//            if (nodeServer.contains(StateConstants.APP_ODB_ID)) {
//                StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
//                stateApp.escalationInfo(nodeServer,
//                    nodeServer.get(StateConstants.APP_ODB_ID));
//            }
//        } catch (Exception e) {
//            LOG.WARN(Assets.class, "Failure retrieving app escalation information: " +
//                nodeServer.getName());
//        }
//    }
//
//    public static void osExtensions(final String source, Entity e) {
//        final String fqdn = e.contains(StateConstants.FQDN) ?
//            e.get(StateConstants.FQDN) : e.get(StateConstants.HOSTNAME);
//
//        if (StringUtils.isBlank(e.get(StateConstants.OSCOMPUTEPROFILE)) &&
//                    StringUtils.isBlank(e.get(StateConstants.OSCOMPUTEVERSION))) {
//        	e.set(StateConstants.OSPROFILE, StateConstants.OSPROFILE_UNKNOWN);
//            e.set(StateConstants.BLESSED, Boolean.toString(false));
//            e.set(StateConstants.COMPLIANT,
//                IaasManager.getInstance().getCompliance("n/a"));
//
//       } else if (!StringUtils.isBlank(e.get(StateConstants.OSCOMPUTEPROFILE)) &&
//            StringUtils.isBlank(e.get(StateConstants.OSCOMPUTEVERSION))) {
//    	   e.set(StateConstants.OSCOMPUTEPROFILE,
//                   LoadIndex.cleanupOSProfile(e.get(StateConstants.OSCOMPUTEPROFILE)));
//    	   String osprofile = LoadIndex.buildOSProfile(e);
//           e.set(StateConstants.OSPROFILE, osprofile);
//           //Not sure of the blessed and compliance.
//           e.set(StateConstants.BLESSED, Boolean.toString(false));
//           e.set(StateConstants.COMPLIANT,
//                IaasManager.getInstance().getCompliance("n/a"));
//        } else {
//            e.set(StateConstants.OSCOMPUTEVERSION,
//                LoadIndex.cleanupOSVersion(e.get(StateConstants.OSCOMPUTEVERSION)));
//            e.set(StateConstants.OSCOMPUTEPROFILE,
//                LoadIndex.cleanupOSProfile(e.get(StateConstants.OSCOMPUTEPROFILE)));
//            String osprofile = LoadIndex.buildOSProfile(e);
//            e.set(StateConstants.OSPROFILE, osprofile);
//            e.set(StateConstants.BLESSED,
//                Boolean.toString(IaasManager.getInstance().isBlessedProfile(osprofile)));
//            e.set(StateConstants.COMPLIANT,
//                IaasManager.getInstance().getCompliance(osprofile));
//        }
//
//        //Tara: Did not find OSVERSION added anywhere in the index.
//        DiscoveryIndex sindex = (DiscoveryIndex) IndexManager.getInstance().getIndex(source,
//            IndexManager.DISCOVERY_INDEX);
//        if (fqdn != null && sindex != null && sindex.getMap() != null) {
//            Entity f = sindex.getMap().get(fqdn);
//            if (f != null && !"Unknown".equalsIgnoreCase(f.get(StateConstants.OSVERSION))) {
//                e.set(StateConstants.OSVERSION, f.get(StateConstants.OSVERSION));
//            }
//        }
//        if (!e.contains(StateConstants.OSVERSION)) {
//            e.set(StateConstants.OSVERSION, "Unknown");
//        }
//    }
//
//}