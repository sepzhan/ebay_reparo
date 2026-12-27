package com.ebay.cloud.reparo.opsview;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.util.LOG;

public class OpsviewUtil {

    public enum HEALTH {
        Outage, Alert, Disabled, Healthy, Offline, Warning
    };

    public enum TYPES {
		container, applicationService, cmsQuery, serverGroup, zabbixMonitor
    };
    public enum SUBTYPES {
		Container, 
        // Subtypes ending in "App" are shown for TYPES: applicationService
        GenericApp, IAASApp, RaptorApp,
        // Subtypes ending in "Servers" are shown for TYPES: serverGroup
        GenericServers, NovaIdentityServers,
        // Subtypes ending in "Zabbix" are shown for TYPES: zabbixMonitor
        C3Zabbix
    };
    public enum CATEGORIES {
		Infrastructure, C3, DB, Networking, PAAS
    };

    public static boolean isType(String type) {
        if (StringUtils.isBlank(type)) {
            return false;
        }
        for (TYPES otype : TYPES.values()) {
            if (otype.toString().equals(type)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isSubtype(String subtype) {
        if (StringUtils.isBlank(subtype)) {
            return false;
        }
        for (SUBTYPES osubtype : SUBTYPES.values()) {
            if (osubtype.toString().equals(subtype)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isCategory(String category) {
        if (StringUtils.isBlank(category)) {
            return false;
        }
        for (CATEGORIES ocategory : CATEGORIES.values()) {
            if (ocategory.toString().equals(category)) {
                return true;
            }
        }
        return false;
    }

    public static List<SUBTYPES> getSubtypes(final String type) {
        List<SUBTYPES> subtypes = new ArrayList<SUBTYPES>();
        for (SUBTYPES os : OpsviewUtil.SUBTYPES.values()) {
            if (type.equals(OpsviewUtil.TYPES.container.toString()) &&
                os.toString().endsWith("Container")) {
                subtypes.add(os);
            } else if (type.equals(OpsviewUtil.TYPES.applicationService.toString()) && 
                os.toString().endsWith("App")) {
                subtypes.add(os);
            } else if ((type.equals(OpsviewUtil.TYPES.cmsQuery.toString()) ||
                type.equals(OpsviewUtil.TYPES.serverGroup.toString())) && 
                os.toString().endsWith("Servers")) {
                subtypes.add(os);
            } else if (type.equals(OpsviewUtil.TYPES.zabbixMonitor.toString()) && 
                os.toString().endsWith("Zabbix")) {
                subtypes.add(os);
            }
        }

        return subtypes;
    }

    public static String getMessagingId(final Entity view) {
        return "[VIEW" + view.get("id") + " " + view.getName() + "]";
    }

    public static String getBackground(final String healthState, final String linkState) {
        if (HEALTH.Outage.toString().equals(healthState) ||
            HEALTH.Alert.toString().equals(healthState)) {
            return "opsview-alert";
        } else if (HEALTH.Alert.toString().equals(linkState)) {
            return "opsview-linkalert";
        } else if (HEALTH.Warning.toString().equals(healthState)) {
            return "opsview-warning";
        }
        return "";
    }

    public static String getLabel(final String healthState, final String linkState) {
        if (HEALTH.Outage.toString().equals(healthState) ||
            HEALTH.Alert.toString().equals(healthState) ||
            HEALTH.Alert.toString().equals(linkState)) {
            return "label-important";
        } else if (HEALTH.Warning.toString().equals(healthState)) {
            return "label-warning";
        } else if (HEALTH.Healthy.toString().equals(healthState)) {
            return "label-success";
        }
        return "label-info";
    }
}
