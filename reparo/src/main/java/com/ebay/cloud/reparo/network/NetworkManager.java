package com.ebay.cloud.reparo.network;

import java.net.UnknownHostException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import javax.naming.NamingEnumeration;
import javax.naming.directory.Attributes;
import javax.naming.directory.DirContext;
import javax.naming.directory.InitialDirContext;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.net.util.SubnetUtils;
import org.apache.commons.net.util.SubnetUtils.SubnetInfo;
import org.xbill.DNS.ReverseMap;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.config.StartupTasks;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.dns.DnsClient;
import com.ebay.cloud.reparo.domainconfig.C3HVDomainFilter;
import com.ebay.cloud.reparo.domainconfig.Domain;
import com.ebay.cloud.reparo.domainconfig.DomainConfig;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.jobs.bootstrap.ValidateRackProfile;
import com.ebay.cloud.reparo.opsview.OpsviewManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;
import com.google.gson.Gson;

public class NetworkManager {
    private static NetworkManager s_instance;
    private static Initializable s_initializable = null;

    public static NetworkManager getInstance() {
        if (s_instance == null) {
            getInitializable();
        }
        if (s_instance == null) {
            LOG.FATAL(NetworkManager.class, Thread.currentThread().getStackTrace(),
                "NetworkManager is not initialized!");
        }
        return s_instance;
    }

    // Used with unit tests only!
    public static void setInstance(NetworkManager networkManager) {
        s_instance = networkManager;
    }

    public static synchronized Initializable getInitializable() {
        if (s_initializable == null) {
            s_initializable = new BaseInitializable() {
                protected void initialize(final InitializationContext context) {
                    s_instance = new NetworkManager();
                }
                protected void shutdown(final InitializationContext context) {
                    s_initializable = null;
                }
            };
            return s_initializable;
        }
        return s_initializable;
    }

    public NetworkManager() {
        LOG.INFO(this, "NetworkManager initialized.");                
    }

    public EntityResult getRackSwitchDetails(Entity rack, EntityResult assets) {
        EntityResult switchesList = new EntityResult();
        if (rack == null) {
            LOG.ERROR(this, "Rack is empty");
            return null;
        }
        if (assets == null || assets.getTotalNum() == 0) {
            LOG.ERROR(this, "Assets list is empty ");
            return null;
        }
        ArrayList<Entity> entity = new ArrayList<Entity> ();
        List<String> subnetList = new ArrayList<String>();
        List<String> subnetListCIDRNotation = new ArrayList<String>();
        long startTime = System.currentTimeMillis();
        for (Entity asset: assets.getResult()) {
            try{
                long assetStartTime = System.currentTimeMillis();
            	if ("Network Equipment".equalsIgnoreCase(asset.get(StateConstants.ASSETTYPE)) && 
                		"Access Layer Switch".equalsIgnoreCase(asset.get(StateConstants.SUBTYPE))) {
                    String switchName = null;
                    String name = null;
                    String ip = null;
                    String bubble = null;
                    String bridgegroup = null;
                    Map<String,List<String>> vlan = new HashMap<String, List<String>>();
                    List<String> subnet = new ArrayList<String>();
                    Map<String, Boolean> reverseDNSZoneexists = new HashMap<String, Boolean>();
                    StringBuffer fault = new StringBuffer();
                    
                    Entity switchEntity = new Entity(Entity.ODB_SERVICE, "switch", asset.getName());
                    switchName = asset.getName();
                    Entity deviceNode = StateServer.getInstance().getNodeDeviceBySwitch(switchName, StateServer.SOURCE.DEFAULT);
                    if (deviceNode != null) {
                        ip = deviceNode.getName();
                        name = deviceNode.get("switchLabel") != null? deviceNode.get("switchLabel"):deviceNode.get(StateConstants.LABEL);
                        if (ip == null){
                            switchEntity.set(StateConstants.FAULTCODE, FaultReport.FAULT.NETWORKCONFIG.name());
                            fault.append("No ip for the node device");
                        } else {
                            Entity bubbleEntity = StateServer.getInstance().getBubblebyNodeDevice(ip, StateServer.SOURCE.DEFAULT);//deviceNode.get(StateConstants.BUBBLE);
                            if(bubbleEntity == null) {
                                fault.append("No bubble for the node device");
                            } else {
                                bubble = bubbleEntity.getName();
                            }
                            Entity bridgeGroupEntity = StateServer.getInstance().getBridgeGroupByNodeDevice(deviceNode.getName(), StateServer.SOURCE.DEFAULT);
                            if (bridgeGroupEntity != null) {
                                bridgegroup = bridgeGroupEntity.getName();
                                EntityResult vLanResult = StateServer.getInstance().getVlanFromBridgeGroup(bridgeGroupEntity.getName(), StateServer.SOURCE.DEFAULT);
                                if (vLanResult != null && vLanResult.getTotalNum() > 0) {
                                	validateSubnet(vLanResult,vlan,subnet,subnetList,reverseDNSZoneexists,fault,bridgeGroupEntity, asset.getName());
                                } else {
                                    fault.append("No vlan from bridge group for the node device");
                                }
                            } else {
                                fault.append("No bridge group for the node device");
                            }
                        }
                       
                    }
                    boolean rzoneTest = true;
                    for (Boolean exists : reverseDNSZoneexists.values()) {
                        rzoneTest &= exists;
                    }
                    if(name == null || ip == null || bubble == null || bridgegroup == null || vlan == null
                            || subnet == null || subnet.size() == 0 || reverseDNSZoneexists.size() == 0 || !rzoneTest) {
                        switchEntity.set(StateConstants.FAULTCODE, FaultReport.FAULT.NETWORKCONFIG.name());
                    }
                    switchEntity.set("asset", switchName);
                    switchEntity.set("name", name==null?"missing":name);
                    switchEntity.set("ip", ip==null?"network device not found":ip);
                    switchEntity.set("bubble", bubble==null?"missing":bubble);
                    switchEntity.set("bridgegroup", bridgegroup==null?"missing":bridgegroup);
                    switchEntity.set("vlan", vlan.size() == 0?"missing":new Gson().toJson(vlan));
                    switchEntity.set("subnet", subnet.size() == 0?"missing":subnet.toString());
                    switchEntity.set("assettype", "Network Equipment");
                    if (reverseDNSZoneexists.size() != 0) {
                        switchEntity.set("reversezone",reverseDNSZoneexists.toString());
                    }
                    
                    if(switchEntity.get(StateConstants.FAULTCODE)!=null){
                        switchEntity.set(StateConstants.FAULT, fault.toString());
                    }   
                    entity.add(switchEntity);
                    subnetListCIDRNotation.addAll(subnet);
                }
                long assetEndTime = System.currentTimeMillis();
                LOG.INFO(this, "Finished processing asset: " + asset.getName() + ", Time Taken: " + (assetEndTime - assetStartTime) + " ms");

            } catch(Exception e){
                LOG.ERROR(this, e, "Failed fetching switch details for: "+asset.getName());
            }
        }
        
        BMC bmc = new BMC(rack.getName(), assets.getFirst().getName(), null, null, null,
                null, null, null);
        long dhcpStartTime = System.currentTimeMillis();
        Map<String, String> scopeSubnetMap = bmc.getDhcpScope(subnetList);
        long dhcpEndTime = System.currentTimeMillis();
        LOG.INFO(this, "DHCP scope fetching completed in " + (dhcpEndTime - dhcpStartTime) + " ms");

        long dnsCheckStartTime = System.currentTimeMillis();
        for (Entity switchEntity: entity) {
            long startTime1 = System.currentTimeMillis();
            Map<String, String> dscope = new HashMap<String,String>();
            String slist = switchEntity.get("subnet");
            if (slist != null && slist.indexOf('[') >= 0 && slist.indexOf(']') > 0) {
                slist = slist.substring(slist.indexOf('[')+1,slist.indexOf(']'));
                slist = slist.trim();
            }
            for (String subnet : slist.split(",")) {
                try {
                	subnet = subnet.trim();
                	dscope.put(subnet,scopeSubnetMap.get(new SubnetUtils(subnet).getInfo().getAddress()));
                	
                	/*//-----calculating dhcp scope only for native VLAN-----
                	subnet = subnet.trim();
                	String vlanSubnetMapString = switchEntity.get("vlan");
                	Type type = new TypeToken<Map<String, List<String>>>(){}.getType();
            		Gson gson=new Gson();
                	Map<String, List<String>> vlanSubnetmap = gson.fromJson(vlanSubnetMapString,type);
                	for (String v : vlanSubnetmap.keySet()) {
                		if(vlanSubnetmap.get(v).contains(subnet) && 
                				StateServer.getInstance().isNative(v, StateServer.SOURCE.DEFAULT)) {
                			dscope.put(subnet,scopeSubnetMap.get(new SubnetUtils(subnet).getInfo().getAddress()));
                		}
                	}*/
                	
                } catch (Exception e) {
                    LOG.WARN(this, "Unable to get scope for: "+switchEntity.getName()+" with subnet: "+subnet+e.getMessage());
                }
            }
//          if (dscope.size() == 0) {
//              dscope.put("not_found", "not_found");
//          }
            switchEntity.set("dhcpscope", dscope.toString());
            String dsv2 = null;
            try {
            	dsv2 = URLEncoder.encode(dscope.toString(), "UTF-8").replace("+", "%20");
            }catch(Exception ignore) {}
            switchEntity.set("dhcpscope_v2", dsv2);
            if (dscope.size() == 0 && switchEntity.get("bridgegroup") != null && !switchEntity.get("bridgegroup").contains("mgmt")  ) {
                switchEntity.set(StateConstants.FAULTCODE, FaultReport.FAULT.NETWORKCONFIG.name());
            }
            
            if(dscope != null && dscope.size() > 1 && switchEntity.get("dhcpscope") != null) {
                
                String dhcpscope = switchEntity.get("dhcpscope");
                List<String> faultyips = new ArrayList<String>();
                
                String[] dhcpscopelist = (dhcpscope.substring(1, dhcpscope.length() - 1)).split("\\s+");
                
                for( String scope : dhcpscopelist) {
                    if((scope != null) && !(scope.contains("null"))) {      
                        if(dhcpscopelist.length > 1 && scope.contains("not_found")) {
                            continue;
                        } else if (dhcpscopelist.length == 1 && scope.contains("not_found")) {
                            switchEntity.set("ipswithnoreverseentry", "N/A");
                        } else {
                            String subnetip = scope.substring(0, scope.indexOf("="));
                            String start = scope.substring(scope.indexOf("=") + 1, scope.indexOf("-"));
                            String end = null;
                            if(scope.endsWith(",")) {
                                end = scope.substring(scope.indexOf("-") + 1, scope.length() - 1);
                            } else {
                                end = scope.substring(scope.indexOf("-") + 1, scope.length());
                            }
                            boolean range = false;
                            
                            ExecutorService executor = PaasContext.newFixedThreadPool(10, 300000);
                            Map<String, Future<Boolean>> mapIpToFuture = new HashMap<String, Future<Boolean>>();
                            
                            String[] addresses = new SubnetUtils(subnetip).getInfo().getAllAddresses();
                            for (String address : addresses) {
                                if (!(address.equals(start)) && !range) {
                                    continue;
                                } else {
                                    range = true;
                                }
                                if (range) {
                                    try {
                                        final String reverse = ReverseMap.fromAddress(address).toString();
                                        Future<Boolean> ipFuture = executor.submit(new Callable<Boolean>() {
                                            public Boolean call() throws Exception {                                         
                                                try {
                                                    Hashtable<String, String> env = new Hashtable<String, String>();
                                                    env.put("java.naming.factory.initial","com.sun.jndi.dns.DnsContextFactory");
    
                                                    DirContext ctx = new InitialDirContext(env);
                                                    Attributes attrs = ctx.getAttributes(reverse,new String[] {"PTR"});
                                                    
                                                    NamingEnumeration ae = attrs.getAll();
                                                    if (ae.hasMoreElements()) {
                                                        ctx.close();
                                                        return true;
                                                    } else {
                                                        return false;
                                                    }
                                                } catch(Exception e) {
                                                    return false;
                                                }
                                            }
                                        });
                                        mapIpToFuture.put(address, ipFuture);
                                        
                                        
                                    } catch (UnknownHostException e) {
                                        LOG.WARN(this, "Unable to reverse Ip address: "+ address +e.getMessage());
                                    }
                                    if(address.equals(end)) {
                                        break;
                                    }
                                }
                            }
                            
                            for(String ip: mapIpToFuture.keySet() ){
                                try {
                                    Future<Boolean> ipFuture = mapIpToFuture.get(ip);
                                    Boolean resp = ipFuture.get(120, TimeUnit.SECONDS);
                                    if(resp.booleanValue()){
                                        continue;
                                    }
                                } catch (InterruptedException e) {
                                    LOG.ERROR(NetworkManager.class, e.getMessage()); 
                                } catch (TimeoutException e) {
                                    LOG.ERROR(NetworkManager.class, e.getMessage());
                                } catch (Exception e) {
                                    LOG.ERROR(NetworkManager.class, e.getMessage());
                                }
                                faultyips.add(ip);
                            }
                        }
                    }
                }
                if (faultyips.size() == 0) {
                    switchEntity.set("ipswithnoreverseentry", null);
                } else {
                    switchEntity.set("ipswithnoreverseentry", faultyips.toString());
                }
            } else {
                switchEntity.set("ipswithnoreverseentry", "N/A");
            }
            long endTime1 = System.currentTimeMillis();
            LOG.INFO(this, "Each out for loop: "+(endTime1 -startTime1)+"ms");
        }
        long dnsCheckEndTime = System.currentTimeMillis();
        LOG.INFO(this, "Reverse DNS lookup completed in " + (dnsCheckEndTime - dnsCheckStartTime) + " ms");
        validateSubnetSize(subnetListCIDRNotation, rack, entity.get(0));
        switchesList.setResult(entity);
        long endTime = System.currentTimeMillis();
        LOG.INFO(this, "Completed getRackSwitchDetails execution in " + (endTime - startTime) + " ms");
        return switchesList;
    }
    
    private void validateSubnet(EntityResult vLanResult, Map<String, List<String>> vlan, 
            List<String> subnet, List<String> subnetList, 
            Map<String, Boolean> reverseDNSZoneexists,
            StringBuffer fault,
            Entity bridgegroup, String asset) {

        for (Entity vLanEntity : vLanResult.getResult()) {
            LOG.DEBUG(this, "vlan: " + vLanEntity.getName() + " isNativeVlan: " +
        			StateServer.getInstance().isNative(vLanEntity.getName(), StateServer.SOURCE.DEFAULT));
            List<String> slist = new ArrayList<String>();
            List<Entity> subnetEntityList = StateServer.getInstance().getAllSubnetsFromvLan(vLanEntity.getName(), StateServer.SOURCE.DEFAULT);
            vlan.put(vLanEntity.getName(), slist);
            for (Entity subnetEntity : subnetEntityList) {
                slist = vlan.get(vLanEntity.getName()); 
                slist.add(subnetEntity.getName());
                vlan.put(vLanEntity.getName(),slist);
                subnet.add(subnetEntity.getName());
                if (new SubnetUtils(subnetEntity.getName()).getInfo().getAddressCount() >= PaasContext.getIntProperty("min.subnet.addresses", 64)) {
                    //only validate scopes for subnets atleast /26
                    subnetList.add(new SubnetUtils(subnetEntity.getName()).getInfo().getAddress());
                }
                for (String snet: getslash24Subnets(subnetEntity.getName())) {
                    reverseDNSZoneexists.put(snet, DnsClient.getInstance().reverseZonebySubnetExists(snet));
                }
                LOG.DEBUG(this, "Subnet: "+subnetEntity.getName()+" Address: "+new SubnetUtils(subnetEntity.getName()).getInfo().getAddress());
            }
            if (bridgegroup != null && bridgegroup.contains("mgmt")) {
                subnet.add("Not Checked");
            } else if (subnetEntityList == null || subnetEntityList.size() == 0) {
                fault.append("No subnet for vlan: "+vLanEntity.getName()+" for: "+asset+" ");
            }
        }
    
    }
    
    private List<String> getslash24Subnets(String subnet) {
        
        if (subnet == null) {
            LOG.ERROR(this, "Sunbet cannot be null");
            return null;
        }
        try {
            SubnetUtils su = new SubnetUtils(subnet);
            SubnetInfo si = su.getInfo();
            int totalAddrs = si.getAddressCount();
            List<String> slash24Subnets = new ArrayList<String>();
            if (totalAddrs <= 256) {
                slash24Subnets.add(getNetworkfromIP(si.getLowAddress())+".0/24");
                return slash24Subnets;
            }
            for(int i = 0; i<=totalAddrs/256 ; i++) {
                slash24Subnets.add(getNetworkfromIP(si.getAllAddresses()[i*256])+".0/24");
            }
            return slash24Subnets;
        } catch (Exception ex) {
            LOG.ERROR(this, ex.getMessage());
        }
        return null;
    }
    
    private String getNetworkfromIP(String ip) {
        
        if (ip == null || ip.split("\\.").length != 4) {
            return null;
        }
        return ip.substring(0,ip.lastIndexOf("."));
    }

    
    public EntityResult getRackInterfaceDetails(EntityResult assets) {
        EntityResult interfaceList = new EntityResult();
        if (assets == null || assets.getTotalNum() == 0) {
            LOG.ERROR(this, "Network Details Assets list is empty ");
            return null;
        }
        List<Entity> interfaceEntityList = new ArrayList<Entity> ();
        int numThreads = PaasContext.getIntProperty("rack.assetInterfaces.numThreads", 50);
        ExecutorService executor = PaasContext.newFixedThreadPool(numThreads, 300000);
        try {
            for (Entity asset: assets.getResult()) {
                if ("Server".equals(asset.get(StateConstants.ASSETTYPE))) {
                    Runnable worker = new NetworkManager.BuildInterfaceDetails(asset, interfaceEntityList);
                    executor.execute(worker);
                }
            }
            executor.shutdown();
            try {
                long startTime = System.currentTimeMillis();
                executor.awaitTermination(150, TimeUnit.SECONDS);
                long endTime = System.currentTimeMillis();
                LOG.INFO(this, "Network Details Completed getRackInterfaceDetails execution in " + (endTime - startTime) + " ms");
            } catch (Exception ie) {
                LOG.DEBUG(this, "Network Details Error occured while getting interfaces list for assets in a rack");
            }
        } finally {
            executor.shutdownNow();
        }
        Collections.sort(interfaceEntityList);
        interfaceList.setResult(interfaceEntityList);
        return interfaceList;
    }

    class BuildInterfaceDetails implements Runnable {
        private final Entity m_asset;
        private final List<Entity> m_interfacelist;

        public BuildInterfaceDetails(final Entity asset, final List<Entity> interfacelist) {
            m_asset = asset;
            m_interfacelist = interfacelist;
        }

        @Override
        public void run() {
            buildDetails(m_asset, m_interfacelist);
        }
    }

    private void buildDetails(Entity asset, List<Entity> interfaceEntityList) {
        long assetStartTime = System.currentTimeMillis();
        String assetId = asset.getName();
        EntityResult interfaceResult = StateServer.getInstance().interfacesOnAsset(asset.getName(), StateServer.SOURCE.DEFAULT);
        for (Entity inter: interfaceResult.getResult()) {
            String interfaceId = inter.getName();
            String port = null;
            String vlan = null;
            String subnet = null;

            Entity interfaceEntity = new Entity(Entity.ODB_SERVICE, "interface", asset.getName());
            List<Entity> portEntity = StateServer.getInstance().getPortFromInterface(interfaceId, StateServer.SOURCE.DEFAULT);
            if (portEntity != null && portEntity.size() == 1) {
                port = portEntity.get(0).getName();
            }

            Entity vlanEntity = StateServer.getInstance().getvLanFromInterface(interfaceId, StateServer.SOURCE.DEFAULT);
            if (vlanEntity != null) {
                vlan = vlanEntity.getName();

                EntityResult subnetResult = StateServer.getInstance().getSubnetFromvLan(vlan, StateServer.SOURCE.DEFAULT);
                if (subnetResult != null && subnetResult.getTotalNum() > 0) {
                    for (Entity subnetEntity : subnetResult.getResult()) {
                        if (subnet == null) {
                            subnet = subnetEntity.getName();
                        } else {
                            subnet = subnet + ", " + subnetEntity.getName();
                        }
                    }
                }
            }

            interfaceEntity.setName(assetId);
            interfaceEntity.set("asset", assetId);
            interfaceEntity.set("interface", interfaceId);
            interfaceEntity.set("port", port);
            interfaceEntity.set("vlan", vlan);
            interfaceEntity.set("subnet", subnet);
            interfaceEntityList.add(interfaceEntity);
        }
        long assetEndTime = System.currentTimeMillis();
        LOG.INFO(this, "Network Details Finished buildDetails processing asset: " + assetId + ", Time Taken: " + (assetEndTime - assetStartTime) + " ms");
    }
    
//    public EntityResult buildSwitchPortDetails(List < Entity > assets) {
//        EntityResult r = new EntityResult();
//        long startTime = System.currentTimeMillis();
//        try {
//            for (Entity assetEntity: assets) {
//                long assetStartTime = System.currentTimeMillis();
//                List<Entity> switchEntityList = new ArrayList<Entity> ();
//                EntityResult switchPorts = StateServer.getInstance().SwitchPorts(assetEntity.getName());
//                if (switchPorts != null && switchPorts.getTotalNum() > 0) {
//                    for (Entity portEntity: switchPorts.getResult()) {
//                        Entity porten = new Entity(Entity.CMS_SERVICE, "ports", portEntity.getName());
//                        String port = portEntity.getName();
//                        List<String> vlanlist = new ArrayList<String>();
//                        String subnet = null;
//
//                        List<Entity> vlanelist = StateServer.getInstance().getAllVlans(port, StateServer.SOURCE.DEFAULT);
//
//                        for (Entity ve : vlanelist) {
//                            vlanlist.add(ve.getName());
//                        }
//
//                        if (vlanlist != null && vlanlist.size() > 0) {
//                            for (String vlan : vlanlist) {
//                                EntityResult subnetResult = StateServer.getInstance().getSubnetFromvLan(vlan, StateServer.SOURCE.DEFAULT);
//                                if (subnetResult != null && subnetResult.getTotalNum() > 0) {
//                                    for (Entity subnetEntity : subnetResult.getResult()) {
//                                        if (subnet == null) {
//                                            subnet = subnetEntity.getName();
//                                        } else {
//                                            subnet = subnet + ", " + subnetEntity.getName();
//                                        }
//                                    }
//                                }
//                            }
//                        }
//                        porten.set("vlan", vlanlist.toString());
//                        porten.set("subnet", subnet);
//                        porten.set("asset", assetEntity.getName());
//                        switchEntityList.add(porten);
//                    }
//                }
//                r.appendResult(switchEntityList);
//                long assetEndTime = System.currentTimeMillis();
//                LOG.INFO(this, "Finished processing asset: " + assetEntity.getName() + ", Time Taken: " + (assetEndTime - assetStartTime) + " ms");
//                System.out.println("Finished processing asset: " + assetEntity.getName() + ", Time Taken: " + (assetEndTime - assetStartTime) + " ms");
//            }
//            long endTime = System.currentTimeMillis();
//            LOG.INFO(this, "Completed buildSwitchPortDetails execution in: " + (endTime - startTime) + " ms");
//            System.out.println("Completed buildSwitchPortDetails execution in: " + (endTime - startTime) + " ms");
//        } catch (Exception e) {
//            LOG.ERROR(this, "failed to build port details : " + e.getMessage());
//        }
//        return r;
//    }

    public EntityResult buildSwitchPortDetails(List<Entity> assets) {
        EntityResult r = new EntityResult();
        if (assets == null || assets.isEmpty()) {
            LOG.ERROR(this, "Port Details Assets list is empty");
            return r;
        }

        final List<Entity> portEntityList = Collections.synchronizedList(new ArrayList<Entity>());
        int numThreads = PaasContext.getIntProperty("switch.portDetails.numThreads", 50);
        ExecutorService executor = PaasContext.newFixedThreadPool(numThreads, 300000);

        try {
            for (Entity asset : assets) {
                Runnable worker = new BuildSwitchPortDetails(asset, portEntityList);
                executor.execute(worker);
            }
            executor.shutdown();

            try {
                long startTime = System.currentTimeMillis();
                executor.awaitTermination(150, TimeUnit.SECONDS);
                long endTime = System.currentTimeMillis();

                LOG.INFO(this, "Port Details Completed buildSwitchPortDetails execution in: " + (endTime - startTime) + " ms");
            } catch (InterruptedException ie) {
                LOG.ERROR(this, "Port Details Interrupted while building switch port details: " + ie.getMessage());
            }
        } finally {
            if (!executor.isTerminated()) {
                executor.shutdownNow();
            }
        }

        r.setResult(portEntityList);
        r.setTotalNum(portEntityList.size());
        return r;
    }

    class BuildSwitchPortDetails implements Runnable {
        private final Entity m_asset;
        private final List<Entity> m_portList;

        public BuildSwitchPortDetails(final Entity asset, final List<Entity> portList) {
            m_asset = asset;
            m_portList = portList;
        }

        @Override
        public void run() {
            buildPortDetails(m_asset, m_portList);
        }
    }

    private void buildPortDetails(Entity asset, List<Entity> portEntityList) {
        long assetStartTime = System.currentTimeMillis();
        String assetName = asset.getName();

        try {
            EntityResult switchPorts = StateServer.getInstance().SwitchPorts(assetName);
            if (switchPorts != null && switchPorts.getTotalNum() > 0) {
                for (Entity portEntity : switchPorts.getResult()) {
                    String port = portEntity.getName();
                    List<String> vlanlist = new ArrayList<>();
                    String subnet = null;

                    List<Entity> vlanelist = StateServer.getInstance().getAllVlans(port, StateServer.SOURCE.DEFAULT);
                    for (Entity ve : vlanelist) {
                        vlanlist.add(ve.getName());
                    }

                    if (!vlanlist.isEmpty()) {
                        for (String vlan : vlanlist) {
                            EntityResult subnetResult = StateServer.getInstance().getSubnetFromvLan(vlan, StateServer.SOURCE.DEFAULT);
                            if (subnetResult != null && subnetResult.getTotalNum() > 0) {
                                for (Entity subnetEntity : subnetResult.getResult()) {
                                    if (subnet == null) {
                                        subnet = subnetEntity.getName();
                                    } else {
                                        subnet = subnet + ", " + subnetEntity.getName();
                                    }
                                }
                            }
                        }
                    }

                    Entity porten = new Entity(Entity.CMS_SERVICE, "ports", port);
                    porten.set("vlan", vlanlist.toString());
                    porten.set("subnet", subnet);
                    porten.set("asset", assetName);
                    portEntityList.add(porten);
                }
            }

            long assetEndTime = System.currentTimeMillis();
            LOG.INFO(this, "Port Details Finished buildPortDetails processing asset: " + assetName + ", Time Taken: " + (assetEndTime - assetStartTime) + " ms");
        } catch (Exception e) {
            LOG.ERROR(this, "Port Details Failed to process asset " + assetName + ": " + e.getMessage());
        }
    }
    
    private Entity validateSubnetSize(List<String> subnetList, Entity rack, Entity switchEntity) {
        Entity subnetSizeCheck = new Entity(Entity.ONBOARDING_SERVICE, "subnetsizecheck", rack.getName());
        String rr = rack.contains(StateConstants.RESERVED_RESOURCE) ? rack.get(StateConstants.RESERVED_RESOURCE) : null;
        Domain domain = DomainConfigManager.getInstance().findDomainbyRR(rr);
        if (domain!=null) {
        	DomainConfig config = domain.getDomainConfig();
        	Integer expectedSize = (Integer)config.getValue(DomainConfigConstants.ONBOARDING_SUBNET_SIZE);
        	if(expectedSize==null || expectedSize <1){
        		expectedSize = 1;
        	}
            int totalAddressSpace = 0; 
            for (String subnet : subnetList) {
                SubnetUtils su = new SubnetUtils(subnet);
                su.setInclusiveHostCount(true);
                totalAddressSpace += su.getInfo().getAddressCount();
            }
            if(new C3HVDomainFilter().acceptRR(rr)){
            	String profile = rack.get("rackprofile");
                if(!StringUtils.isBlank(profile)){
                	profile = ValidateRackProfile.mapRackProfile(profile);
                	if(profile.matches("p[0-9]+[a-z]*g[0-9]*")){
                		//make sure we atleast have /24 addresses
                		if (totalAddressSpace < expectedSize) {
                			switchEntity.set(StateConstants.FAULTCODE, FaultReport.FAULT.NETWORKCONFIG.name());
                			switchEntity.set(StateConstants.FAULT, "Rack does not have minimum required IPs "+expectedSize+" for RR-Openstratus; Total available IPs: "+totalAddressSpace);
                		}
                	}
                }
            }else{
            	if (totalAddressSpace < expectedSize) {
        			switchEntity.set(StateConstants.FAULTCODE, FaultReport.FAULT.NETWORKCONFIG.name());
        			switchEntity.set(StateConstants.FAULT, "Rack does not have minimum required IPs "+expectedSize+" for RR-Openstratus; Total available IPs: "+totalAddressSpace);
        		}
            }
            
        }
        return subnetSizeCheck;
    }
}
