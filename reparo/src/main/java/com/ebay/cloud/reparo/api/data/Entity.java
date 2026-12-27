package com.ebay.cloud.reparo.api.data;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.apache.commons.lang.StringUtils;

public class Entity implements Comparable<Entity>, Serializable {

    private int m_hashCode;
    private String m_type;
    private String m_name;
    private String m_service;
    private Map<String, String> m_attributes;
    private Map<String, List<Entity>> m_children;
    private boolean m_isv2 = false;
    
    public final static String AGENT_SERVICE = "AGENT";
    public final static String VENDOR_SERVICE = "VENDOR";
    public final static String CLAW_SERVICE = "CLAW";
    public final static String CMS_SERVICE = "CMS";
    public final static String DIAGNOSTICS_SERVICE = "DIAGNOSTICS";
    public final static String WSM_MSG = "WSM";
    public final static String MULTISKU_SERVICE = "MULTISKU";
    public final static String IAAS_SERVICE = "IAAS";
    public final static String C3_SERVICE = "C3";
    public final static String PAAS_SERVICE = "PAAS";
    public final static String PROCTOR_SERVICE = "PROCTOR";
    public final static String CEPH_SERVICE = "CEPH";
    public final static String PATCH_SERVICE = "PATCH";
    public final static String MAF_SERVICE = "MAF";
    public final static String INVENTORY_SERVICE = "INVENTORY";
    public final static String CMPAAS_SERVICE = "CMPAAS";
    public final static String HEALTH_SERVICE = "HEALTH";
    public final static String MONITOR_SERVICE = "MONITORDB";
    public final static String ODB_SERVICE = "ODB";
    public final static String NETDB_SERVICE = "NETDB";
    public final static String LB_SERVICE = "LBMS";
    public final static String STATEHUB_SERVICE = "STATEHUB";
    public final static String IPMI_SERVICE = "IPMI";
    public final static String TRACE_SERVICE = "TRACE";
    public final static String SNOW_SERVICE = "SNOW";
    public final static String JIRA_SERVICE = "JIRA";
    public final static String ECAM_SERVICE = "ECAM";
    public final static String JOB_SERVICE = "JOB";
    public final static String REPORTS_SERVICE = "REPORTS";
    public final static String INDEX_SERVICE = "INDEXER";
    public final static String LBMS_SERVICE = "LBMS";
    public final static String UDNS_SERVICE = "UDNS";
    public final static String SUPERMAN_SERVICE = "SUPERMAN";
    public final static String DISCOVERY_SERVICE = "DISCOVERY";
    public final static String ONBOARDING_SERVICE = "ONBOARDING";
    public final static String NOVA_SERVICE = "NOVA";
    public final static String TESS_SERVICE = "TESS";
    public final static String MINIOS_SERVICE = "MINIOS";
    public final static String OPSVIEW_SERVICE = "OPSVIEW";
    public final static String CYCLADE_SERVICE = "CYCLADES";
    public final static String NETRANGER_SERVICE = "NETRANGER";
    public final static String PRODUCTMASTER_SERVICE = "PRODUCTMASTER";
    public final static String PORTUS_SERVICE = "PORTUS";
    public final static String PORTUS_RAS_SERVICE = "PORTUS_RAS";
    public final static String PHANTOM_SERVICE = "PHANTOM";
    public final static String PRONTO_SERVICE = "PRONTO";
    public final static String ZSTORE_SERVICE = "ZSTORE";
    public final static String NUDATA_SERVICE = "NUDATA";
    public final static String SALT_SERVICE = "SALT";
    public final static String DELOS_SERVICE = "DELOS";
    public final static String OSISOFT_SERVICE = "OSISOFT";
    public static final String ES_SERVICE = "ES";
    public static final String RAS_SERVICE = "RAS";


    private static final long serialVersionUID = -2672531984245897526L;
	

    public Entity(Entity clone) {
        m_service = clone.getService();
        m_type = clone.getType();
        m_name = clone.getName();
        m_hashCode = clone.getHash();
        m_attributes = clone.getAll();
        m_children = clone.getChildren();
    }

    public Entity(String service, String type, String name) {
        m_service = service;
        m_type = type;
        m_name = name;
        m_hashCode = (m_service + m_type + m_name).hashCode();

        m_attributes = new ConcurrentHashMap<String, String>();
        m_children = new HashMap<String, List<Entity>>();
    }
    /***
     * Create a shallow clone of this entity. 
     * Shallow clones of the origin have standalone attributes 
     * but share the same children with the origin. 
     * They are convenient to use as session variables without
     * worrying about change to the global caches. 
     * @return a clone of current entity
     */
    public Entity shallowClone(){
    	Entity en = new Entity(this.getService(),this.getType(),this.getName());
    	en.m_hashCode = this.getHash();
    	en.m_attributes = new ConcurrentHashMap<String, String>();
    	en.putAll(this.getAll());
    	en.m_children = this.getChildren();
    	return en;
    }

    public void setV2(boolean is) {
        m_isv2 = is;
    }

    public boolean isV2() {
        return m_isv2;
    }
    
    public int getHash() {
        return m_hashCode;
    }
    public void setHash(int hashCode) {
        m_hashCode = hashCode;
    }
    
    public void removeAll(){
    	m_attributes.clear();
    	removeAllChildren();
    }

    public String getService() {
        return m_service;
    }
    public void setService(String service) {
        m_service = service;
    }
    public String getType() {
        return m_type;
    }
    public void setType(String type) {
        m_type = type;
    }
    public String getName() {
        return m_name;
    }
    public void setName(String name) {
        m_name = name;
    }

    public void remove(String name) {
        if (StringUtils.isBlank(name))
            return;
        m_attributes.remove(name);
    }

    public void set(String name, String value) {
        if (StringUtils.isBlank(value))
            return;
        m_attributes.put(name, value);
    }

    public void addChild(String type, Entity entity) {
        if (entity == null) {
            return;
        }
        addChildren(type, Arrays.asList(entity));
    }
    public void setChild(String type, Entity entity) {
        if (entity == null) {
            setChildren(type, null);
        } else {
            setChildren(type, Arrays.asList(entity));
        }
    }

    public void addChild(String type, Map<String, String> map) {
        if (map == null || map.size() == 0) {
            return;
        }
        Entity entity = new Entity(m_service, type, type);
        for (Map.Entry<String, String> entry : map.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue();
            entity.set(key, value);
        }
        addChildren(type, Arrays.asList(entity));
    }

    public void addChildren(String type, List<Entity> entities) {
        if (entities == null || entities.size() == 0) {
            return;
        }

        List<Entity> childEntities = m_children.get(type);
        if (childEntities == null) {
            childEntities = new ArrayList<Entity>();
            m_children.put(type, childEntities);
        }

        childEntities.addAll(entities);
    }

    public void setChildren(String type, List<Entity> entities) {
        if (entities == null || entities.size() == 0) {
            m_children.remove(type);
            return;
        }
        m_children.put(type, entities);
    }

    public boolean hasChildren() {
        return (m_children.size() > 0);
    }
    public Set<String> getChildrenKeys() {
        return m_children.keySet();
    }
    public Map<String, List<Entity>> getChildren() {
        return m_children;
    }
    public List<Entity> getChildren(String type) {
        return m_children.get(type);
    }

    public void removeChildren(String type) {
        m_children.remove(type);
    }

    public boolean hasSingleChild(String type) {
        List<Entity> children = m_children.get(type);
        if (children == null) {
            return false;
        }

        return (children.size() == 1);
    }

    public Entity getSingleChild(String type) {
        List<Entity> children = m_children.get(type);
        if (children == null) {
            return null;
        }

        if (children.size() > 1) {
            throw new DataException("More than one child found");
        }

        return children.get(0);
    }

    public boolean contains(String attribute) {
        return m_attributes.containsKey(attribute);
    }
    public boolean matches(String attribute, String value) {
        String v = get(attribute);
        return (v != null && v.equalsIgnoreCase(value));
    }
    public boolean like(String attribute, String value) {
        String v = get(attribute);
        return (v != null && v.toLowerCase().startsWith(value.toLowerCase()));
    }

    public Map<String, String> getAll() {
        return m_attributes;
    }
    public void putAll(Map<String, String> attributes) {
        m_attributes.putAll(attributes);
    }

    public String get(String name) {

        if ("_name".equals(name)) {
            return getName();
        } else if ("_type".equals(name)) {
            return getType();
        } else if ("_service".equals(name)) {
            return getService();
        }

        return m_attributes.get(name);
    }

    public Set<String> getKeys() {
        return m_attributes.keySet();
    }
    
    public void removeAllChildren() {
		if(hasChildren()){
			m_children.clear();
		}
	}

    @Override
    public String toString() {
        return "Service: " + m_service +
                "Type " + m_type +
                " Name: " + m_name;
    }

    public String expand(){
    	StringBuilder sb = new StringBuilder();
    	
    	sb.append("Service: " + m_service +
                "Type " + m_type +
                " Name: " + m_name+" ");
    	Set<String> attKeys = getKeys();
    	Set<String> childrenKeys = getChildrenKeys();
    	for(String key: attKeys) {
    		String attVal = m_attributes.get(key);
    		sb.append(key+" : " +attVal + "\t");
    	}
    	
    	for (String key: childrenKeys) {
    		List<Entity> entities = m_children.get(key);
    		sb.append(key+ " : " + entities.toString() + "\n");
    	}
    	
    	return sb.toString();
    }
    public int compareTo(Entity e) {
        return getName().compareTo(e.getName());
    }
}
