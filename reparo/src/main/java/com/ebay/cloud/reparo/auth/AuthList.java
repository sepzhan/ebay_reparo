package com.ebay.cloud.reparo.auth;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Calendar;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.config.PaasContext;
 
public class AuthList {

    private final String m_user;
    private final long m_cached;
    private final Map<String, String> m_groups;

    // Cache of the LDAP DL/email map
    public AuthList(final String user) {
        Calendar c = Calendar.getInstance();
        m_cached = c.getTime().getTime() / 1000;
        m_user = user.toUpperCase();
        m_groups = new HashMap<String, String>();
        m_groups.put(m_user, null);
    }

    public String getUser() {
        return m_user;
    }

    public void add(List<String> groups) {
        if (groups == null) {
            return;
        }
        for (String group : groups) {
            m_groups.put(group.toUpperCase(), null);
        }
    }

    public void add(String group) {
        if (!StringUtils.isBlank(group)) {
            if (group.startsWith("CN=")) {
                String ngroup = group.substring(3);
                int tail = ngroup.indexOf(',');
                if (tail > 0) {
                    ngroup = ngroup.substring(0, tail);
                }
                m_groups.put(ngroup.toUpperCase(), null);
            } else {
                m_groups.put(group.toUpperCase(), null);
            }
        }
    }

    public boolean hasGroups() {
        return (m_groups.size() > 0);
    }

    public List<String> getGroupList() {
        return new ArrayList<String>(m_groups.keySet());
    }

    public String getGroups() {
        if (hasGroups()) {
            return Arrays.toString(m_groups.keySet().toArray());
        } 
        return null;
    }

    public boolean isExpired() {
        Calendar c = Calendar.getInstance();
        long now = c.getTime().getTime() / 1000;
        return (m_cached + PaasContext.getIntProperty("auth.timeout", 7200) < now);
    }

    public boolean inGroup(String group) {
        return m_groups.containsKey(group.toUpperCase());
    }
}
