package com.ebay.cloud.reparo.index;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.Service;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.DiscoveryUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class BuildDiscoveryIndex extends Task implements Runnable {
	private static final int AGENT_PORT = PaasContext.getIntProperty("agents.query.port", 12020);
	private static final String AGENT_SCHEME = PaasContext.getProperty("agents.query.scheme", "https");
	private static final String AGENT_VI = PaasContext.getProperty("agents.query.check", "/agent/ValidateInternals");
    private static final int CONNECT_TIMEOUT = PaasContext.getIntProperty("vcenter.connect.timeout", 20000);
	    
	public static final String UNKNOWN = "n/a";
    public static final String SERVER = "S";
    public static final String VM = "V";
    public static final String KVM = "K";
    public static final String VCENTER = "X";
    
    private Map<String, Entity> m_discoveryMap;
    private static boolean isSunday;
    
    public static final String[] FORMATS = {
    	"DISCOVERY Server hostname S|hostname|ip|servertype|computetype|osprofile|agentstatus|osversion|pingstatus|rackid|assetid|classOfService|adminstatus|healthstatus|daysDown|ssh|reservedResource|account-label|servicefault",
    	"DISCOVERY VM hostname V|hostname|computetype|type|osprofile|agentstatus|osversion|pingstatus|rackid|assetid|classOfService|daysDown|serverhostname|adminstatus|account-label",
    	"DISCOVERY VCenter hostname X|hostname|status|numberOfServers|numberOfVMs|daysDown",
    	"DISCOVERY KVM hostname K|hostname|serverip|servername|novaservername|username|classOfService|vcpu|rackid|assetid|status|pingstatus|daysDown|id|zone|region|ipaddress"
    };

    public BuildDiscoveryIndex() {
        super(IndexManager.DISCOVERY_INDEX, "Remediation Index: Discovery");
    }

    public boolean build() {
		IndexManager indexManager = IndexManager.getInstance();
		DiscoveryIndex dindex = (DiscoveryIndex) indexManager.getIndex(indexManager.getMaster(),
            IndexManager.DISCOVERY_INDEX);
		if (dindex != null) {
			m_discoveryMap = dindex.getMap();
		}
		isSunday = DateUtil.isSunday();
        OutputStream out = null;
        try {
            File src = indexManager.getPath(indexManager.getMaster(),
                IndexManager.DISCOVERY_INDEX, false, true);
            File dst = indexManager.getPath(indexManager.getMaster(),
                IndexManager.DISCOVERY_INDEX, true, false);
            out = new GZIPOutputStream(new FileOutputStream(src));
            LoadUtil.headers(out, IndexManager.DISCOVERY_INDEX, FORMATS);

            if (!indexServersAndVMsAndKVMs(out)) {
                return false;
            }
            
            if (!indexVCenters(out)) {
            	return false;
            }
            
            ((GZIPOutputStream)out).finish();
            ((GZIPOutputStream)out).flush();
            out.close();
            out = null;
            if (isCancelled()) { 
                return false;
            }

            src.renameTo(dst);
            boolean reloaded = indexManager.reloadIndex(indexManager.getMaster(),
                IndexManager.DISCOVERY_INDEX);
            if (reloaded) {
                LOG.DEBUG(this, "Index reloaded, now deploying index");
                dindex = (DiscoveryIndex)indexManager.getIndex(indexManager.getMaster(),
                    IndexManager.DISCOVERY_INDEX);
                if ((dindex != null) && (dindex.getMap() != null) &&
                    MessagingManager.isAvailable() &&
                    PaasContext.isProduction()) {

                    int serverCount = 0;
                    int vmCount = 0;
                    int kvmCount = 0;
                    for (Entity entity : dindex.getMap().values()) {
                        if (IndexManager.SERVER.equals(entity.getType())) {
                            if ("false".equals(entity.get(StateConstants.PINGSTATUS))) {
                                serverCount++;
                            }
                        } else if (IndexManager.VM.equals(entity.getType())) {
                            if ("false".equals(entity.get(StateConstants.PINGSTATUS))) {
                                vmCount++;
                            }
                        } else if (IndexManager.KVM.equals(entity.getType())) {
                            if ("false".equals(entity.get(StateConstants.PINGSTATUS))) {
                                kvmCount++;
                            }
                        }
                    }

                    MessagingManager.getInstance().send(MessagingManager.CATEGORY.status,
                        MessagingManager.TYPE.SYSTEM, PaasContext.getHostname(),
                        "Discovery index built, " + dindex.numNodes() + " entries: " +
                        serverCount + " down servers, " +
                        vmCount + " down vms, " +
                        kvmCount + " down kvms",
                        null);
                }
                indexManager.deployIndex(indexManager.getMaster(),
                    IndexManager.DISCOVERY_INDEX, null);
            }
            return true;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure building discovery index");
            MessagingManager.getInstance().send(MessagingManager.CATEGORY.status,
                    MessagingManager.TYPE.SYSTEM, PaasContext.getHostname(),
                    "Discovery index failed",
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

    private boolean indexServersAndVMsAndKVMs(OutputStream out) {
    	try {
    		IndexManager indexManager = IndexManager.getInstance();
    		SearchIndex sindex = (SearchIndex)indexManager.getIndex(indexManager.getMaster(),
                IndexManager.TYPEAHEAD_INDEX);
            if (sindex != null && sindex.getList() != null) {
            	int scount = 0;
            	int vcount = 0;
            	int kcount = 0;
            	List<Entity> serverList = new ArrayList<Entity>();
            	List<Entity> vmList = new ArrayList<Entity>();
            	List<Entity> kvmList = new ArrayList<Entity>();
                for (Entity e : sindex.getList()) {
                    if (isCancelled()) {
                        break;
                    }
                    if (IndexManager.SERVER.equals(e.getType())) {
                    	serverList.add(e);
                    	if (serverList.size() % 1000 == 0) {
                    		indexServers(serverList, out);
                    		LOG.DEBUG(this, "Discovery: Indexed " + (++scount * 1000) + " servers");
                    		serverList.clear();
                    	} 
                    } else if (IndexManager.VM.equals(e.getType())) {
                        // Don't double-index KVM, only applicable for VMWare.
                        if (!StateConstants.COMPUTETYPE_OPENSTRATUS.equals(e.get("servercomputetype"))) {
                    	    vmList.add(e);
                    	    if (vmList.size() % 1000 == 0) {
                    		    indexVMs(vmList, out);
                    		    LOG.DEBUG(this, "Discovery: Indexed " + (++vcount * 1000) + " VMs");
                    		    vmList.clear();
                    	    }
                        }
                    }  else if (IndexManager.KVM.equals(e.getType())) {
                    	kvmList.add(e);
                    	if (kvmList.size() % 1000 == 0) {
                    		if (indexKVMs(kvmList, out)) {
                    			LOG.DEBUG(this, "Discovery: Indexed " + (++kcount * 1000) + " KVMs");
                    		}
                    		kvmList.clear();
                    	}
                    }
                }
                if (serverList.size() > 0) {
                	indexServers(serverList, out);
                	LOG.DEBUG(this, "Discovery: Indexed " + ((scount * 1000) + serverList.size()) + " servers");
                	serverList.clear();
                }
                if (vmList.size() > 0) {
                	indexVMs(vmList, out);
                	LOG.DEBUG(this, "Discovery: Indexed " + ((vcount * 1000) + vmList.size()) + " VMs");
                	vmList.clear();
                }
                if (kvmList.size() > 0) {
                	if (indexKVMs(kvmList, out)) {
                		LOG.DEBUG(this, "Discovery: Indexed " + ((kcount * 1000) + kvmList.size()) + " KVMs");
                	}
                	kvmList.clear();
                }
            }
            return true;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure indexing servers and VMs.");
        }
        return false;
    }

    private void indexServers(List<Entity> serverList, OutputStream out) throws Exception {
    	BreakfixIndex breakfix = (BreakfixIndex)IndexManager.getInstance().getIndex(IndexManager.getInstance().getMaster(), IndexManager.BREAKFIX_INDEX);

    	for (Entity server : serverList) {
            Service.buildAgentEcvURL(server);
			String url = AGENT_SCHEME + "://" + server.get(StateConstants.HOSTNAME) + ":" + AGENT_PORT + AGENT_VI;
		}
    	
		if (PaasContext.getBooleanProperty("discovery.agent.enable", true)) {
            DiscoveryUtil.getDetails("agentStatus", serverList, 
                PaasContext.getIntProperty("discovery.batch.maxSec", 3600));
		} else if (PaasContext.getBooleanProperty("discovery.ping.enable", true)) {
            DiscoveryUtil.getDetails("pingStatus", serverList, 
                PaasContext.getIntProperty("discovery.batch.maxSec", 3600));
        }
		if (isSunday && PaasContext.getBooleanProperty("discovery.ssh.enable", true)) {
            DiscoveryUtil.getDetails("sshStatus", serverList, 
                PaasContext.getIntProperty("discovery.batch.maxSec", 3600));
		}
		
		for (Entity server : serverList) {
			StringBuilder buf = new StringBuilder();
        	buf.append(server.get(StateConstants.HOSTNAME)).append('|');
        	addAttribute(buf, server, StateConstants.IP);
        	addAttribute(buf, server, StateConstants.SERVERTYPE);
        	addAttribute(buf, server, StateConstants.COMPUTETYPE);
        	addAttribute(buf, server, StateConstants.OSPROFILE);
        	
        	String agentStatus = server.get(StateConstants.AGENTSTATUS);
        	if (!FaultReport.STATUS.OK.toString().equals(agentStatus) && 
                !FaultReport.STATUS.DOWN.toString().equals(agentStatus) &&
        		!FaultReport.STATUS.WARNING.toString().equals(agentStatus)) {
        		agentStatus = "UNKNOWN";
        	}
        	buf.append(agentStatus);
        	buf.append("|");
        	
        	String os = server.get("os");
        	if (os == null) {
                os = "Unknown";
        	} else {
        		os = os.replace('_', ' ');
        	}
            buf.append(os.replace('|', '.').trim()).append('|');
        	buf.append(server.get(StateConstants.PINGSTATUS));
        	buf.append("|");
        	addAttribute(buf, server, StateConstants.RACKID);
        	addAttribute(buf, server, StateConstants.ASSETID);
        	addAttribute(buf, server, StateConstants.CLASS_OF_SERVICE);
        	addAttribute(buf, server, StateConstants.ADMINSTATUS);
        	addAttribute(buf, server, StateConstants.HEALTHSTATUS);
        	buf.append(Integer.toString(getDaysDown(server))).append("|");
    		
    		String ssh = "n/a";
    		if (isSunday) {
    			if (StateConstants.COMPUTETYPE_ESX.equalsIgnoreCase(server.get(StateConstants.COMPUTETYPE))) {
    				if ("true".equalsIgnoreCase(server.get(StateConstants.PINGSTATUS))) {
    					ssh = server.get("ssh_status");
    				} else {
    					ssh = "Server down";
    				}
    			}
    		} else if (m_discoveryMap != null) {
				Entity e = m_discoveryMap.get(server.get(StateConstants.HOSTNAME));
				if (e != null) {
					ssh = e.get(StateConstants.SSH);
					if (ssh == null) {
						ssh = "n/a";
					}
				}
			}
        	buf.append(ssh).append("|");        	
        	addAttribute(buf, server, StateConstants.RESERVED_RESOURCE);
        	addAttribute(buf, server, StateConstants.ACCOUNT_LABEL);

        	// Retrieve VCenter Status from last Breakfix Index
			String servicefault = "";
			if (StateConstants.COMPUTETYPE_ESX.equalsIgnoreCase(server.get(StateConstants.COMPUTETYPE))) {
				try {
					Entity breakfixeAsset = breakfix.get(server.get(StateConstants.ASSETID));
					if (breakfixeAsset != null) {
						servicefault = breakfixeAsset.get(StateConstants.SERVICE_FAULT);
					}
				} catch (Exception e) {
				}
			}
			addAttribute(buf, servicefault, StateConstants.SERVICE_FAULT);

        	out.write(SERVER.getBytes());
        	out.write('|');
        	out.write(buf.toString().getBytes());
        	out.write('\n');
		}
    }
    
    private void indexVMs(List<Entity> vmList, OutputStream out) throws Exception {
       	for (Entity vm : vmList) {
       		String url = AGENT_SCHEME + "://" + vm.get(StateConstants.HOSTNAME) + ":" + AGENT_PORT + AGENT_VI;
       		vm.set("agent_status_uri", url);
       	}
        	
        DiscoveryUtil.getDetails("agentStatus", vmList, 
            PaasContext.getIntProperty("discovery.batch.maxSec", 3600));
		for (Entity vm : vmList) {
			StringBuilder buf = new StringBuilder();
        	buf.append(vm.get(StateConstants.HOSTNAME)).append('|');
        	addAttribute(buf, vm, StateConstants.COMPUTETYPE);
        	addAttribute(buf, vm, StateConstants.TYPE);
        	addAttribute(buf, vm, StateConstants.OSPROFILE);
        	
        	String agentStatus = vm.get(StateConstants.AGENTSTATUS);
        	if (!FaultReport.STATUS.OK.toString().equals(agentStatus) && 
                !FaultReport.STATUS.DOWN.toString().equals(agentStatus)) {
        		agentStatus = "UNKNOWN";
        	}
        	buf.append(agentStatus);
        	buf.append("|");
        	
        	String os = vm.get("os");
        	if (os == null) {
        		os = "Unknown";
        	} else {
        		os = os.replace('_', ' ');
        	}
            buf.append(os.replace('|', '.').trim()).append('|');
        	buf.append(vm.get(StateConstants.PINGSTATUS));
        	buf.append("|");
        	addAttribute(buf, vm, StateConstants.RACKID);
        	addAttribute(buf, vm, StateConstants.ASSETID);
        	addAttribute(buf, vm, StateConstants.CLASS_OF_SERVICE);
        	buf.append(Integer.toString(getDaysDown(vm)));
    		buf.append("|");
        	addAttribute(buf, vm, StateConstants.SERVERHOSTNAME);
        	addAttribute(buf, vm, StateConstants.ADMINSTATUS);        	
        	addAttribute(buf, vm, StateConstants.ACCOUNT_LABEL);
        	out.write(VM.getBytes());
        	out.write('|');
        	out.write(buf.toString().getBytes());
        	out.write('\n');
		}
    }

    private boolean indexKVMs(List<Entity> kvmList, OutputStream out) throws Exception {
    	if (!PaasContext.getBooleanProperty("discovery.kvm.enable", false)) {
    		return false;
    	}

        DiscoveryUtil.getDetails("pingStatus", kvmList, 
            PaasContext.getIntProperty("discovery.batch.maxSec", 3600));
		
		for (Entity kvm : kvmList) {
			StringBuilder buf = new StringBuilder();
        	buf.append(kvm.get(StateConstants.SERVERIP)).append('|');
        	addAttribute(buf, kvm, StateConstants.SERVERIP);
        	addAttribute(buf, kvm, StateConstants.SERVERNAME);
        	addAttribute(buf, kvm, StateConstants.NOVASERVERNAME);
        	addAttribute(buf, kvm, StateConstants.USERNAME);
        	addAttribute(buf, kvm, StateConstants.CLASS_OF_SERVICE);
        	addAttribute(buf, kvm, StateConstants.VCPU);
        	addAttribute(buf, kvm, StateConstants.RACKID);
        	addAttribute(buf, kvm, StateConstants.ASSETID);
        	addAttribute(buf, kvm, StateConstants.STATUS);
        	buf.append(kvm.get(StateConstants.PINGSTATUS)).append("|");
        	buf.append(Integer.toString(getDaysDown(kvm))).append("|");
        	addAttribute(buf, kvm, StateConstants.ID);
        	addAttribute(buf, kvm, StateConstants.ZONE);
        	addAttribute(buf, kvm, StateConstants.REGION);
        	addAttribute(buf, kvm, StateConstants.IPADDRESS);

        	out.write(KVM.getBytes());
        	out.write('|');
        	out.write(buf.toString().getBytes());
        	out.write('\n');
		}
		return true;
    }

    private int getDaysDown(Entity server) {
        int daysDown = 0;
        if (m_discoveryMap != null && 
            "false".equals(server.get(StateConstants.PINGSTATUS))) {
            String name = server.contains(StateConstants.HOSTNAME) ?
                server.get(StateConstants.HOSTNAME) : server.get(StateConstants.SERVERIP);
            if (!StringUtils.isBlank(name)) {
                Entity e = m_discoveryMap.get(name);
                if (e != null) {
                    String dDown = e.get(StateConstants.DAYS_DOWN);
                    if (dDown != null) {
                        daysDown = Integer.parseInt(dDown);
                        daysDown++;
                    } else {
                        daysDown = 1;
                    }
                } else {
                    daysDown = 1;
                }
            }
        }
        return daysDown;
    }
    
    
    private boolean indexVCenters(OutputStream out) {
    	try {          
    		IndexManager indexManager = IndexManager.getInstance();
    		SearchIndex sindex = (SearchIndex)indexManager.getIndex(indexManager.getMaster(),
                IndexManager.TYPEAHEAD_INDEX);
            if (sindex != null && sindex.getList() != null) {
                HashMap<String, VCounter> serversAndVMsInVCenter = new HashMap<String, VCounter>(); 
                for (Entity e : sindex.getList()) {
                    if (isCancelled()) {
                        break;
                    }
                    if (IndexManager.SERVER.equals(e.getType()) || IndexManager.VM.equals(e.getType())) {
                    	String manager = e.get(StateConstants.MANAGER);
                    	if (!StringUtils.isBlank(manager) && !"n/a".equalsIgnoreCase(manager)) {
                    		VCounter counter = serversAndVMsInVCenter.get(manager);
                    		if (counter == null) {
                    			counter = new VCounter();
                    		}
                    		if (IndexManager.SERVER.equals(e.getType())) {
                    			counter.serverCount++;
                    		} else if (IndexManager.VM.equals(e.getType())) {
                    			counter.vmCount++;
                    		}
                    		serversAndVMsInVCenter.put(manager, counter);
                    	}
                    }
                }
                    
                Iterator<String> it = serversAndVMsInVCenter.keySet().iterator();
                while (it.hasNext()) {
                	String manager = it.next();
                	StringBuilder buf = new StringBuilder();
                	buf.append(manager).append('|');
            	
                	boolean status = vCenterStatus(manager);
                	buf.append(status).append("|");
            	
                	VCounter counter = serversAndVMsInVCenter.get(manager);
                	buf.append(counter.serverCount).append("|");
                	buf.append(counter.vmCount).append("|");
                	
                	int daysDown = 0;
                	if (m_discoveryMap != null && !status) {
                		Entity entity = m_discoveryMap.get(manager);
                		if (entity != null) {
                			String dDown = entity.get(StateConstants.DAYS_DOWN);
                			if (dDown != null) {
                				daysDown = Integer.parseInt(dDown);
                				daysDown++;
                			} else {
                				daysDown = 1;
                			}
                		} else {
                			daysDown = 1;
                		}
                	}
                    	
                	buf.append(daysDown);
                	buf.append("|");
                	
                	out.write(VCENTER.getBytes());
                	out.write('|');
                	out.write(buf.toString().getBytes());
                	out.write('\n');
                }
            }
            return true;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure indexing VCenters.");
        }
        return false;
    }
    
    public boolean vCenterStatus(String manager) {
        boolean connected = false;
        final String vcenterURL = "https://" + manager;
        try {
            connected = NetworkUtil.checkURL(vcenterURL, NetworkUtil.OpType.GET, CONNECT_TIMEOUT);
        } catch (Exception ex) {
            connected = false;
        }
        return connected;
    }
    
    private class VCounter {
    	int serverCount;
    	int vmCount;
    }
    
    private void addAttribute(final StringBuilder buf, final Entity e, final String name) {
        String val = e.get(name);
        if (StringUtils.isBlank(val)) {
            val = UNKNOWN;
        }
        buf.append(val.replace('|', '.').trim()).append('|');
    }

	private void addAttribute(final StringBuilder buf, final String attr, final String name) {
		String val = attr;
		if (StringUtils.isBlank(attr)) {
			val = UNKNOWN;
		}
		buf.append(val.replace('|', '.').trim()).append('|');
	}
}

