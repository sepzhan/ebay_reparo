package com.ebay.cloud.reparo.index;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.ServiceInstances;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;

public class SearchIndex extends Index {
    private TernaryTree m_tree;
    private List<Entity> m_list;

    public SearchIndex(final long indexTime, final TernaryTree tree, 
        final List<Entity> list) {
        super(indexTime, IndexManager.TYPEAHEAD_INDEX, tree.getDescription(), 
            tree.numNodes());
        this.m_tree = tree;
        this.m_list = list;
    }

    public List<Entity> getList() {
        return m_list;
    }

    public void clearTickets() {
        if (m_list == null) {
            return;
        }
        for (Entity e : m_list) {
            e.remove(StateConstants.TICKET);
            e.remove(StateConstants.TYPE);
        }
    }
    
    public void clearTicketsByAssetId(String assetId) {
        if (m_list == null) {
            return;
        }
        for (Entity e : m_list) {
        	if(StringUtils.equalsIgnoreCase(e.getName(), assetId)) {
	            e.remove(StateConstants.TICKET);
	            e.remove(StateConstants.TYPE);
        	}
        }
    }

    public void clearFaults() {
        if (m_list == null) {
            return;
        }
        for (Entity e : m_list) {
            e.remove(StateConstants.FAULT);
            e.remove(StateConstants.FAULTACTION);
            e.remove(StateConstants.FAULTCODE);
        }
    }

    public Entity get(final String name, final String type) {
        if (StringUtils.isBlank(name)) {
            return null;
        }

        HashSet<Entity> results = new HashSet<Entity>();
        TernarySearch search = new TernarySearch(m_tree);
        DoublyLinkedList dll = search.matchPrefix(name.toLowerCase(), 10);
        if (dll != null) {
            DoublyLinkedList.DLLIterator iterator = dll.iterator();
            while (iterator.hasNext()) {
                String s = (String) iterator.next();
                List<Entity> plist = m_tree.get(s);
                if (plist != null) {
                    if (type == null) {
                        results.addAll(plist);
                    } else {
                        for (Entity p : plist) {
                            if (matches(p, null, type, null, null)) {
                                results.add(p);
                            }
                        }
                    }
                }
            }
        }

        if (results.size() == 1) {
            List<Entity> list = new ArrayList<Entity>(results);
            return list.get(0);
        }

        return null;
    }

    public EntityResult prefixSearch(final String q, int limit, final String type, 
        final String attribute, final String filter) {
        HashSet<Entity> results = new HashSet<Entity>();
        TernarySearch search = new TernarySearch(m_tree);
        DoublyLinkedList dll = search.matchPrefix(q, 1000);
        if (dll != null) {
            DoublyLinkedList.DLLIterator iterator = dll.iterator();
            while (iterator.hasNext()) {
                String s = (String) iterator.next();
                List<Entity> plist = m_tree.get(s);
                if (plist != null) {
                    if (type == null && filter == null) {
                        results.addAll(plist);
                    } else {
                        for (Entity p : plist) {
                            if (matches(p, null, type, attribute, filter)) {
                                results.add(p);
                            }
                        }
                    }
                }
            }
        }
        return sortResults(results, limit);
    }

    public EntityResult scanSearch(final String q, int limit, final String type,
        final String attribute, final String filter) {
        HashSet<Entity> results = new HashSet<Entity>();
        int scanned = 0;
        for (Entity e : m_list) {
            if (type != null && type.equalsIgnoreCase(e.getType())) {
                scanned++;
            } else if (type != null) {
                continue;
            }
            if (matches(e, q, null, attribute, filter)) {
                results.add(e);
            }
        }
        EntityResult result = sortResults(results, limit);
        result.setTotalScanned(scanned);
        return result;
    }

    public Map<String, List<Entity>> getMap(final String type, final String key) {
        Map<String, List<Entity>> map = new HashMap<String, List<Entity>>();
        for (Entity e : m_list) {
            if (type != null && type.equalsIgnoreCase(e.getType())) {
                String mapKey = e.get(key);
                if (!map.containsKey(mapKey)) {
                    map.put(mapKey, new ArrayList<Entity>());
                }
                map.get(mapKey).add(e);
            }
        }
        return map;
    }


    public Map<String, HashSet<Entity>> scanSearchMultipleFilters(final String q, final String type,
            final String attribute, final List<String> filter) {
            Map<String, HashSet<Entity>> r = new HashMap<String, HashSet<Entity>>();
            for (String val: filter) {
            	 HashSet<Entity> results = new HashSet<Entity>();
            	 r.put(val, results);
            }
            int scanned = 0;
            for (Entity e : m_list) {
                if (type != null && type.equalsIgnoreCase(e.getType())) {
                    scanned++;
                } else if (type != null) {
                    continue;
                }
                
                if (matchesMultipleFilters(e, q, null, attribute, filter)){
                	String val = e.get(attribute);
                	HashSet<Entity> results = r.get(val);
            		results.add(e);
            		r.put(val, results);
                }
            }
            //EntityResult result = sortResults(results, limit);
            //result.setTotalScanned(scanned);
            return r;
        }

    private boolean matches(final Entity e, final String q, 
        final String type, final String attribute, final String filter) {
        if (e == null) {
            return false;
        }

        if (type != null && !type.equals(e.getType()))
            return false;
        if ("Faulty".equals(filter)) {
            if (!"Maintenance".equalsIgnoreCase(e.get(StateConstants.HEALTHSTATUS)) && 
                !e.contains(StateConstants.FAULTCODE)) {
                return false;
            }
        } else if (attribute != null && filter != null &&
            !filter.equalsIgnoreCase(e.get(attribute))) {
            return false;
        }
        if (q != null && e.getName() == null) {
            return false;
        }
        if (q != null && e.getName().toLowerCase().indexOf(q.toLowerCase()) < 0) {
            return false;
        }
        return true;
    }
    
    private boolean matchesMultipleFilters(final Entity e, final String q, 
            final String type, final String attribute, final List<String> filter) {
            if (e == null) {
                return false;
            }
            
            if (type != null && !type.equals(e.getType()))
                return false;
            if ("Faulty".equals(filter)) {
                if (!"Maintenance".equalsIgnoreCase(e.get(StateConstants.HEALTHSTATUS)) && 
                    !e.contains(StateConstants.FAULTCODE)) {
                    return false;
                }
            } else if (attribute != null && filter != null &&
                !filter.contains(e.get(attribute))) {
                return false;
            }
            if (q != null && e.getName() == null) {
                return false;
            }
            if (q != null && e.getName().toLowerCase().indexOf(q) < 0) {
                return false;
            }
            return true;
        }

    private EntityResult sortResults(HashSet<Entity> hashset, int limit) {
        List<Entity> results = new ArrayList<Entity>(hashset);
        Collections.sort(results, new SearchComparable());

        if (results.size() > limit) {
            int totalNum = results.size();
            EntityResult r = new EntityResult(
                new ArrayList<Entity>(results.subList(0, limit)), totalNum);
            r.setIndexTime(getIndexTime());
            return r;
        }
        EntityResult r = new EntityResult(results);
        r.setIndexTime(getIndexTime());
        return r;
    }

    private boolean assetFind(final Entity entity, final String id) {
        EntityResult sresult = prefixSearch(id, 5, null, null, null);
        if (sresult != null && sresult.getResult() != null) {
            for (Entity s : sresult.getResult()) {
                if (IndexManager.SERVER.equals(s.getType()) ||
                    IndexManager.VM.equals(s.getType())) {
                    entity.set(StateConstants.RACKID, s.get(StateConstants.RACKID));
                    entity.set(StateConstants.ASSETID, s.get(StateConstants.ASSETID));
                    return true;
                } else if (IndexManager.KVM.equals(s.getType())) {
                    entity.set(StateConstants.RACKID, s.get(StateConstants.RACKID));
                    entity.set(StateConstants.ASSETID, s.get(StateConstants.ASSETID));
                    entity.set(StateConstants.CPUCOUNT, s.get("vcpu"));
                    return true;
                }
            }
        }
        return false;
    }

    // Update the Search index setting the compute type for assets based on server
    public void postLoadUpdate(IndexManager indexManager, final String source) {
        if ((m_tree == null) || (m_list == null)) {
            return;
        }

        Map<String, RackDetails> rackDetails = new HashMap<String, RackDetails>();
        for (Entity e : m_list) {
            if (IndexManager.ASSET.equals(e.getType())) {
                final String rackid = e.get(StateConstants.RACKID);
                RackDetails details = rackDetails.get(rackid);
                if (details == null) {
                    details = new RackDetails();
                    rackDetails.put(rackid, details);
                }
                
                details.servers++;
                if ("Used".equalsIgnoreCase(e.get(StateConstants.STATE))) {
                    details.used++;
                } else {
                    details.free++;
                }

                if (details.manufacturer == null) {
                    details.manufacturer = e.get(StateConstants.MANUFACTURER);
                }

                final String faultdomain = e.get(StateConstants.FAULTDOMAIN);
                if (!StringUtils.isBlank(faultdomain) && 
                    !BuildIndex.UNKNOWN.equals(faultdomain)) {
                    details.managed++;
                } else {
                    details.unregistered++;
                }
            }

            if (IndexManager.SERVER.equals(e.getType()) ||
                IndexManager.VM.equals(e.getType())) {
                e.set(StateConstants.HAS_APP, Boolean.toString(false));
                final String fqdn = e.contains(StateConstants.FQDN) ?
                    e.get(StateConstants.FQDN) : e.get(StateConstants.HOSTNAME);
                Entity inst = get(fqdn, IndexManager.INSTANCE);
                if (inst != null) {
                    e.set(StateConstants.APP_ODB_ID, inst.get(StateConstants.ODB_ID));
                    e.set(StateConstants.ARCHITECTURE, inst.get(StateConstants.ARCHITECTURE));
                    e.set(StateConstants.INSTANCE_ID, inst.get(StateConstants.INSTANCE_ID));
                    e.set(StateConstants.APPSERVICE, inst.get(StateConstants.APPSERVICE));
                    e.set(StateConstants.APPSERVICE_ID, inst.get(StateConstants.APPSERVICE_ID));
                    e.set(StateConstants.HAS_APP, Boolean.toString(true));
                }

                String computetype = StateConstants.COMPUTETYPE_UNKNOWN;
                if (e.contains(StateConstants.COMPUTETYPE)) {
                    computetype = e.get(StateConstants.COMPUTETYPE);
                    if ("none".equals(computetype) || 
                        BuildIndex.UNKNOWN.equals(computetype)) {
                        computetype = StateConstants.COMPUTETYPE_UNKNOWN;
                        e.set(StateConstants.COMPUTETYPE, computetype);
                    }
                } else {
                    e.set(StateConstants.COMPUTETYPE, StateConstants.COMPUTETYPE_UNKNOWN);
                }
            } else if (IndexManager.KVM.equals(e.getType())) {
                Entity asset = get(e.get(StateConstants.ASSETID), IndexManager.ASSET);
                if (asset != null) {
                    asset.set(StateConstants.SERVERTYPE, StateConstants.SERVERTYPE_OPENSTRATUS);
                }
                Entity server = get(e.get("novaservername"), IndexManager.SERVER);
                if (server != null) {
                    server.set(StateConstants.COMPUTETYPE, StateConstants.COMPUTETYPE_OPENSTRATUS);
                }
            }

            if (IndexManager.SERVER.equals(e.getType())) {
                Entity asset = get(e.get(StateConstants.ASSETID), IndexManager.ASSET);
                if (asset != null) {
                    asset.set(StateConstants.STATE, "Used");
                    asset.set(StateConstants.ACCOUNT_LABEL, e.get(StateConstants.ACCOUNT_LABEL));
                    asset.set(StateConstants.ADMINSTATUS, e.get(StateConstants.ADMINSTATUS));
                    asset.set(StateConstants.OSPROFILE, e.get(StateConstants.OSPROFILE));
                    asset.set(StateConstants.OSCOMPUTEPROFILE, e.get(StateConstants.OSCOMPUTEPROFILE));
                    asset.set(StateConstants.NODESERVERIP, e.get(StateConstants.IP));
                    asset.set(StateConstants.HOSTNAME, e.get(StateConstants.HOSTNAME));


                    String computetype = e.get(StateConstants.COMPUTETYPE);
                    if (StateConstants.COMPUTETYPE_UNKNOWN.equals(computetype) &&
                        StateConstants.SERVERTYPE_ESX.equals(asset.get(StateConstants.SERVERTYPE))) {
                        e.set(StateConstants.COMPUTETYPE, StateConstants.COMPUTETYPE_ESX);
                        asset.set(StateConstants.COMPUTETYPE, StateConstants.COMPUTETYPE_ESX);
                    } else {
                        asset.set(StateConstants.COMPUTETYPE, computetype);
                        if (StateConstants.COMPUTETYPE_ESX.equals(computetype) ||
                            StateConstants.COMPUTETYPE_V3.equals(computetype)) {
                            asset.set(StateConstants.SERVERTYPE, StateConstants.SERVERTYPE_ESX);
                        }
                    }
                }
            }
            

            if (IndexManager.INSTANCE.equals(e.getType())) {
                final String fqdn = e.contains(StateConstants.FQDN) ?
                    e.get(StateConstants.FQDN) : e.get(StateConstants.HOSTNAME);
                boolean found = false;
                if (!StringUtils.isBlank(fqdn)) {
                    found = assetFind(e, fqdn);
                }
                if (!found && e.contains(StateConstants.IP)) {
                    assetFind(e, e.get(StateConstants.IP));
                }
            }
        }

        for (Map.Entry<String, RackDetails> e : rackDetails.entrySet()) {
            String rackid = e.getKey();
            RackDetails details = e.getValue();
            Entity rack = get(e.getKey(), IndexManager.RACK);
            if (rack != null) {
                rack.set("servers", Integer.toString(details.servers));
                rack.set("managed", Integer.toString(details.managed));
                rack.set("unregistered", Integer.toString(details.unregistered));
                rack.set("used", Integer.toString(details.used));
                rack.set("free", Integer.toString(details.free));
                rack.set(StateConstants.MANUFACTURER, details.manufacturer);
            }
        }

        LOG.INFO(this, "Typeahead index post load update complete.");
    }

    class RackDetails {
        public int servers = 0; 
        public int used = 0; 
        public int free = 0; 
        public int managed = 0; 
        public int unregistered = 0; 
        public String manufacturer = null; 
    }
} 
