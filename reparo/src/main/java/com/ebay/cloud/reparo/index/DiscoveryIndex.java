package com.ebay.cloud.reparo.index;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;

public class DiscoveryIndex extends Index {
	private final List<Entity> m_list;
	private final Map<String, Entity> m_map;

	public DiscoveryIndex(final long indexTime, final List<Entity> list,
        final Map<String, Entity> map, final String description) {
		super(indexTime, IndexManager.DISCOVERY_INDEX, description, map.size());
		m_list = list;
		m_map = map;
	}
	
	public List<Entity> getList() {
		return m_list;
	}
	public Map<String, Entity> getMap() {
		return m_map;
	}

    public EntityResult search(final String type) {
        List<Entity> result = new ArrayList<Entity>();
        if (m_map != null) {
            for (Entity entity : m_map.values()) {
                if (type.equals(entity.getType())) {
                    result.add(entity);
                }
            }
        }

        Collections.sort(result, new Comparator<Entity>() {
            public int compare(Entity e1, Entity e2) {
                final String e1Down = e1.get(StateConstants.DAYS_DOWN);
                if (e1Down == null) {
                    return -1;
                }
                final String e2Down = e2.get(StateConstants.DAYS_DOWN);
                if (e2Down == null) {
                    return 1;
                }
                try {
                    return Integer.parseInt(e1Down) - Integer.parseInt(e2Down);
                } catch (NumberFormatException nfe) {
                    //ignore
                }
                return 1;
            }
        });

        return new EntityResult(result);
    }

    public Entity get(String fqdn) {
        if (m_map == null) {
            return null;
        }
        return m_map.get(fqdn);
    }

    public void clear(final String attribute) {
        if (m_map == null) {
            return;
        }
        for (Entity e : m_map.values()) {
            e.remove(attribute);
        }
    }

    public void postLoadUpdate(IndexManager indexManager, final String source) {
        if (m_map == null) {
            return;
        }
        BreakfixIndex bindex = (BreakfixIndex)indexManager.getIndex(source,
            IndexManager.BREAKFIX_INDEX);
        if (bindex == null || bindex.getMap() == null) {
            return;
        }

        clear(StateConstants.SERVERHEALTH);
        List<String> kvmrestart = PaasContext.getListProperty("discovery.kvm.restart.classOfService");
        for (Entity e : m_map.values()) {
            if ((IndexManager.VM.equals(e.getType()) || 
                 IndexManager.KVM.equals(e.getType())) && 
                "false".equalsIgnoreCase(e.get(StateConstants.PINGSTATUS))) {
            	String resetType = IndexManager.VM.equals(e.getType()) ? "RESETVM" : "RESETKVM";
            	
            	if (IndexManager.VM.equals(e.getType())) {
            		// VM adminstatus be in SACHECK|NORMAL
            		if (!"NORMAL".equalsIgnoreCase(e.get(StateConstants.ADMINSTATUS)) &&
            		    !"SACHECK".equalsIgnoreCase(e.get(StateConstants.ADMINSTATUS))) {
            			continue;
            		}

            	} else if (IndexManager.KVM.equals(e.getType())) {
            		// KVM status must be ACTIVE
            		if (!"ACTIVE".equalsIgnoreCase(e.get(StateConstants.STATUS))) {
            			continue;
            		}
            		String cos = e.get(StateConstants.CLASS_OF_SERVICE);
                    if (StringUtils.isBlank(cos)) {
                        continue;
                    }
                    if (kvmrestart != null && !kvmrestart.contains(cos)) {
                        continue;
                    }
                }
            	
            	String serverHostname = IndexManager.VM.equals(e.getType()) ? e.get(StateConstants.SERVERHOSTNAME) : e.get(StateConstants.SERVERNAME);
                if (StringUtils.isBlank(serverHostname)) {
                    continue;
                }
                Entity server = m_map.get(serverHostname);
                if (server == null) {
                    continue;
                }
                e.set(StateConstants.SERVER_PINGSTATUS, server.get(StateConstants.PINGSTATUS));

                // VMs must be down for 2+ days before a Shark should operate
                String daysDown = e.get(StateConstants.DAYS_DOWN);
                if (StringUtils.isBlank(daysDown) ||
                        daysDown.equals("0") || 
                        daysDown.equals("1") || 
                        daysDown.equals("2")) {
                    continue;
                }
 
                // Hypervisor not up and normal? 
                if (!"true".equalsIgnoreCase(server.get(StateConstants.PINGSTATUS))) {
                    continue;
                }

                if (IndexManager.VM.equals(e.getType())) {
                	String status = null; 
                	EntityResult sresult = indexManager.find(source, e.getName(), 5, false);
                	if (sresult != null && sresult.getResult() != null) {
                		for (Entity s : sresult.getResult()) {
                			if (IndexManager.INSTANCE.equals(s.getType())) {
                				status = s.get(StateConstants.STATUS);
                			}
                		}
                	}

                	// Service status must be prep|live
                	if (!StringUtils.isBlank(status) &&
                			!"prep".equalsIgnoreCase(status) &&
                			!"live".equalsIgnoreCase(status)) {
                		continue;
                	}
                }

                // Asset has no breakfix entry?
                Entity asset = bindex.get(server.get(StateConstants.ASSETID));
                if ((asset == null) || !asset.contains(StateConstants.FAULT)) {
                    e.set(StateConstants.SERVERHEALTH, resetType);
                    continue;
                }
            }

            if (IndexManager.VM.equals(e.getType()) && isDown(e)) {
                EntityResult vresult = indexManager.find(source, "vm:" + 
                    e.getName().toLowerCase(), 1, false);
                if (vresult != null && vresult.getTotalNum() == 1) {
                    Entity vm = vresult.getFirst();
                    if (vm != null) {
                        vm.set(StateConstants.PINGSTATUS, "false");
                    }
                }
            } else if (IndexManager.SERVER.equals(e.getType()) && isDown(e)) {
                EntityResult aresult = indexManager.find(source, "asset:" + 
                    e.get(StateConstants.ASSETID).toLowerCase(), 1, false);
                if (aresult != null && aresult.getTotalNum() == 1) {
                    Entity asset = aresult.getFirst();
                    if (asset != null) {
                        asset.set(StateConstants.PINGSTATUS, "false");
                    }
                }
            }
        }
        LOG.INFO(this, "Discovery index post load update complete.");
    }

    private boolean isDown(Entity e) {
        if (!"false".equalsIgnoreCase(e.get(StateConstants.PINGSTATUS))) {
            return false;
        }

        // Servers must be down for 2+ days before reporting
        String daysDown = e.get(StateConstants.DAYS_DOWN);
        if (StringUtils.isBlank(daysDown) ||
            daysDown.equals("0") ||
            daysDown.equals("1")) {
            return false;
        }
        return true;
    }
}
