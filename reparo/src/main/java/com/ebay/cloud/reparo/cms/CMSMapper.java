package com.ebay.cloud.reparo.cms;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import net.sf.json.JSON;
import net.sf.json.JSONNull;
import net.sf.json.JSONObject;
import org.codehaus.jackson.JsonNode;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.cms.typsafe.entity.GenericCMSEntity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.EntityUtil;
import com.ebay.cloud.reparo.util.LOG;

public class CMSMapper {

    private static final boolean DEBUG = PaasContext.getBooleanProperty("cms.mapper.debug", false);

    private static final Map<String, String> m_attrmap;
    private static final Map<String, String> m_fieldmap;
    private static final HashSet<String> m_singleton;
    static {
        Map<String, String> fieldmap = new HashMap<String,String>();
        fieldmap.put("Rack._createtime", StateConstants.CREATED);
        fieldmap.put("Rack._lastmodified", StateConstants.LAST_MODIFIED);
        fieldmap.put("Rack._oid", StateConstants.CMS_ID);
        fieldmap.put("Rack.rackProfile", StateConstants.RACKPROFILE);
        fieldmap.put("Rack.healthState", StateConstants.ADMINSTATUS);
        fieldmap.put("Rack.healthState._lastmodified", StateConstants.UPDATED);
        fieldmap.put("Rack.Row.resourceId", StateConstants.RACKROW);
        fieldmap.put("Rack.Row.Room.resourceId", StateConstants.RACKROOM);
        fieldmap.put("Rack.managedBy", StateConstants.OWNER);
        fieldmap.put("Rack.Asset.assetStatus", StateConstants.ASTATUS);
        fieldmap.put("Rack.Asset.disposition", StateConstants.DISPOSITION);
        fieldmap.put("Rack.RackLocation.AvailabilityZone.label", StateConstants.AVAILABLITYZONE);
        fieldmap.put("Asset._lastmodified", StateConstants.LAST_MODIFIED);
        fieldmap.put("Asset._createtime", StateConstants.CREATED);
        fieldmap.put("Asset._oid", StateConstants.CMS_ID);
        fieldmap.put("Asset.assetTag", StateConstants.TAG);
        fieldmap.put("Asset.assetType", StateConstants.ASSETTYPE);
        fieldmap.put("Asset.ilomMacAddress", StateConstants.MAC);
        fieldmap.put("Asset.macAddress", StateConstants.ETHMAC);
        fieldmap.put("Asset.parentTag", StateConstants.PARENTTAG);
        fieldmap.put("Asset.locationCode", StateConstants.LOCATIONCODE);
        fieldmap.put("Asset.capacityState", StateConstants.CAPACITY_STATE);
        fieldmap.put("Asset.capacitySubState", StateConstants.CAPACITY_SUBSTATE);
        fieldmap.put("Asset.AssetServer.managedBy", StateConstants.OWNER);
        fieldmap.put("Asset.AssetServer.NodeServer.Compute.managedBy", StateConstants.COMPUTE_OWNER);
        fieldmap.put("Asset.AssetServer.NodeServer.Compute.Environment.managedBy", StateConstants.ENVIRONMENT_OWNER);
        fieldmap.put("Asset.AssetServer.faultDomain._lastmodified", StateConstants.MODIFIED);
        fieldmap.put("Asset.AssetServer.healthState", StateConstants.HEALTHSTATUS);
        fieldmap.put("Asset.AssetServer.efi", StateConstants.EFI);
        fieldmap.put("Asset.AssetServer.healthState._lastmodified", StateConstants.UPDATED);
        fieldmap.put("Asset.AssetServer.SkuConfiguration.resourceId", StateConstants.SKU);
        fieldmap.put("Asset.AssetServer.NodeLom.resourceId", StateConstants.LOMIP);
        fieldmap.put("Asset.AssetServer.NodeServer.resourceId", StateConstants.IPADDRESS);
        fieldmap.put("Asset.AssetServer.NodeServer.nodeType", StateConstants.TYPE);
        fieldmap.put("Asset.NetworkDevice.resourceId", StateConstants.IPADDRESS);
        fieldmap.put("Asset.ReservedResources.resourceId", StateConstants.RESERVED_RESOURCE);
        fieldmap.put("Asset.ReservedResources.Account.resourceId", StateConstants.ACCOUNT_ODB_ID);
        fieldmap.put("Asset.ReservedResources.Account.accountType", StateConstants.ACCOUNT_TYPE);
        fieldmap.put("Asset.ReservedResources.Account.managedBy", StateConstants.MANAGEDBY);
        fieldmap.put("Asset.ReservedResources.Account.dl", StateConstants.ACCOUNT_DL);
        fieldmap.put("Asset.ReservedResources.Account.label", StateConstants.ACCOUNT_LABEL);
        fieldmap.put("Asset.AssetServer.NetworkController.NetworkPort.label", StateConstants.NETWORK_PORT_LABEL);  
        fieldmap.put("AssetServer._oid", StateConstants.CMS_ID);
        fieldmap.put("AssetServer.SkuConfiguration.resourceId", StateConstants.SKU);
        fieldmap.put("AssetServer.NodeServer._lastmodified", StateConstants.LAST_MODIFIED);
        fieldmap.put("AssetServer.NodeServer._createtime", StateConstants.CREATED);
        fieldmap.put("AssetServer.NodeServer.resourceId", StateConstants.IPADDRESS);
        fieldmap.put("AssetServer.NodeServer.adminStatus._lastmodified", StateConstants.UPDATED);
        fieldmap.put("AssetServer.NodeServer.nodeType", StateConstants.TYPE);
        fieldmap.put("AssetServer.NodeServer.Compute.Environment.resourceId", StateConstants.ENVIRONMENT_ID);
        fieldmap.put("AssetServer.NodeServer.Compute.Environment.label", StateConstants.ENVIRONMENT);        
        fieldmap.put("AssetServer.NodeServer.Compute.Environment.Account.resourceId", StateConstants.ACCOUNT_ODB_ID);
        fieldmap.put("AssetServer.NodeServer.Compute.Environment.Account.accountType", StateConstants.ACCOUNT_TYPE);
        
        fieldmap.put("AssetServer.NodeServer.Compute.Environment.Account.dl", StateConstants.ACCOUNT_DL);
        fieldmap.put("AssetServer.NodeServer.Compute.Environment.Account.label", StateConstants.ACCOUNT_LABEL);
        //fieldmap.put("AssetServer.NodeServer.Compute.ServiceInstance.ApplicationService.Escalation.resourceId", StateConstants.USERID);
        fieldmap.put("AssetServer.NodeServer.Compute.ServiceInstance.ApplicationService.resourceId", StateConstants.APPLICATIONID);
        fieldmap.put("AssetServer.NodeServer.Compute.ServiceInstance.ApplicationService.Application.Consumer.LDAPContact.resourceId", StateConstants.USERID);
        fieldmap.put("AssetServer.NodeServer.Compute.ServiceInstance.ApplicationService.Application.Consumer.LDAPContact.phone", StateConstants.CONTACTNUMBER);
        fieldmap.put("AssetServer.NodeServer.Compute.ServiceInstance.ApplicationService.Application.Consumer.LDAPContact.loginName", StateConstants.CONTACT);
        fieldmap.put("AssetServer.NodeServer.Compute.ServiceInstance.ApplicationService.Application.Consumer.LDAPContact.LDAPContact.loginName", StateConstants.ESCALATION);
        fieldmap.put("AssetServer.NodeServer.Compute.ServiceInstance.ApplicationService.Application.DedicatedTeam.resourceId", StateConstants.DEDICATEDTEAM);
        fieldmap.put("AssetServer.NodeServer.Compute.ServiceInstance.ApplicationService.Application.DedicatedTeam.dl", StateConstants.DEDICATEDTEAMLEADDL);
        fieldmap.put("AssetServer.NodeServer.Compute.ServiceInstance.ApplicationService.Application.Consumer.LDAPContact.LDAPContact.phone", StateConstants.ESCALATIONNUMBER);
        fieldmap.put("AssetServer.NodeServer.Compute.ServiceInstance.ApplicationService.Application.OnCallService.email", StateConstants.TEAMDL);
        //fieldmap.put("AssetServer.NodeServer.Compute.ServiceInstance.ApplicationService.Application.Project.DedicatedTeam.OrganizationContact.LDAPContact.resourceId", StateConstants.USERID);
        fieldmap.put("AssetServer.NodeServer.Compute.ServiceInstance.ApplicationService.Application.Project.DedicatedTeam.OrganizationContact.LDAPContact.resourceId", StateConstants.CONTACT);


        
        fieldmap.put("AssetServer.NodeServer.ResourceCapacity.available", StateConstants.AVAILABLECAPACITY);
        fieldmap.put("AssetServer.NodeServer.ResourceCapacity.total", StateConstants.TOTALCAPACITY);
        fieldmap.put("AssetServer.NodeServer.ResourceCapacity.used", StateConstants.USEDCAPACITY);
        fieldmap.put("AssetServer.NodeServer.ResourceGroup.NodeServer.label", StateConstants.MANAGER);
        fieldmap.put("AssetServer.NodeServer.ResourceGroup.NodeServer.resourceId", StateConstants.MANAGER);
        fieldmap.put("AssetServer.Asset.ReservedResources.resourceId", StateConstants.RESERVED_RESOURCE);   
        fieldmap.put("AssetServer.NetworkController.NetworkPort.resourceId", StateConstants.NETWORK_PORT_ID);   
        fieldmap.put("Environment._lastmodified", StateConstants.LAST_MODIFIED);
        fieldmap.put("Environment._createtime", StateConstants.CREATED);
        fieldmap.put("Environment._oid", StateConstants.CMS_ID);
        fieldmap.put("Environment.managedBy", StateConstants.MANAGEDBY);
        fieldmap.put("Environment.ClassOfService.resourceId", StateConstants.CLASS_OF_SERVICE);
        fieldmap.put("ApplicationService._lastmodified", StateConstants.LAST_MODIFIED);
        fieldmap.put("ApplicationService._createtime", StateConstants.CREATED);
        fieldmap.put("ApplicationService._comment", StateConstants.COMMENTS);
        fieldmap.put("ApplicationService._oid", StateConstants.CMS_ID);
        fieldmap.put("ApplicationService.serviceInstances._length", StateConstants.SIZE);
        fieldmap.put("ApplicationService.applicationId", StateConstants.APP_ID);
        fieldmap.put("ApplicationService.lifeCycleState", StateConstants.STATUS);
        fieldmap.put("ApplicationService.lifeCycleState._lastmodified", "status-date");
        fieldmap.put("ApplicationService.activeManifestRef", "active-manifest-ref");
        fieldmap.put("ApplicationService.activeManifestRef._lastmodified", "active-manifest-date");
        fieldmap.put("ApplicationService.resourceId", StateConstants.ODB_ID);
        fieldmap.put("ApplicationService.Environment.managedBy", StateConstants.MANAGEDBY);
        fieldmap.put("ApplicationService.Environment.resourceId", StateConstants.ENVIRONMENT_ID);
        fieldmap.put("ApplicationService.Environment.label", StateConstants.ENVIRONMENT);
        fieldmap.put("ApplicaitonService.Environment.Account.resourceId", StateConstants.ACCOUNT_ODB_ID);
        fieldmap.put("ApplicationService.Environment.Account.accountType", StateConstants.ACCOUNT_TYPE);
        fieldmap.put("ApplicationService.Environment.Account.description", StateConstants.ACCOUNT_DESCRIPTION);
        fieldmap.put("ApplicationService.Environment.Account.dl", StateConstants.ACCOUNT_DL);
        fieldmap.put("ApplicationService.Environment.Account.label", StateConstants.ACCOUNT_LABEL);
        fieldmap.put("ApplicationService.Environment.ClassOfService.resourceId", StateConstants.CLASS_OF_SERVICE);
        //fieldmap.put("ApplicationService.Escalation.resourceId", StateConstants.USERID);
        fieldmap.put("ApplicationService.Escalation.Application.Consumer.LDAPContact.resourceId", StateConstants.USERID);
        fieldmap.put("ApplicationService.Application.Consumer.LDAPContact.phone", StateConstants.CONTACTNUMBER);
        fieldmap.put("ApplicationService.Application.Consumer.LDAPContact.loginName", StateConstants.CONTACT);
        fieldmap.put("ApplicationService.Application.Consumer.LDAPContact.LDAPContact.loginName", StateConstants.ESCALATION);
        fieldmap.put("ApplicationService.Application.DedicatedTeam.resourceId", StateConstants.DEDICATEDTEAM);
        fieldmap.put("ApplicationService.Application.DedicatedTeam.dl", StateConstants.DEDICATEDTEAMLEADDL);
        fieldmap.put("ApplicationService.Application.Consumer.LDAPContact.LDAPContact.phone", StateConstants.ESCALATIONNUMBER);
        fieldmap.put("ApplicationService.Application.OnCallService.email", StateConstants.TEAMDL);

        
        fieldmap.put("AvailabilityZone.Region.resourceId", StateConstants.REGION);
        fieldmap.put("ApplicationService.ServiceInstance.resourceId", StateConstants.INSTANCE_ID);
        fieldmap.put("ApplicationService.ServiceInstance.Compute.resourceId", StateConstants.RUNS_ON);
        fieldmap.put("ApplicationService.Topology.resourceId", StateConstants.TOPOLOGY);
        fieldmap.put("ServiceInstance._oid", StateConstants.CMS_ID);
        fieldmap.put("ServiceInstance.resourceId", StateConstants.ODB_ID);
        fieldmap.put("ServiceInstance.activeManifestCur", StateConstants.ACTIVE_MANIFEST_CUR);        	
        fieldmap.put("ServiceInstance.ApplicationService.resourceId", StateConstants.APPSERVICE_ID);
        fieldmap.put("ServiceInstance._createtime", StateConstants.CREATED);
        fieldmap.put("ServiceInstance.ApplicationService.label", StateConstants.APPSERVICE);
        fieldmap.put("ServiceInstance.ApplicationService.Environment.managedBy", StateConstants.MANAGEDBY);
        fieldmap.put("ServiceInstance.ApplicationService.Environment.resourceId", StateConstants.ENVIRONMENT_ID);
        fieldmap.put("ServiceInstance.ApplicationService.Environment.label", StateConstants.ENVIRONMENT);
        fieldmap.put("ServiceInstance.ApplicaitonService.Environment.Account.resourceId", StateConstants.ACCOUNT_ODB_ID);
        fieldmap.put("ServiceInstance.ApplicationService.Environment.Account.accountType", StateConstants.ACCOUNT_TYPE);
        fieldmap.put("ServiceInstance.ApplicationService.Environment.Account.description", StateConstants.ACCOUNT_DESCRIPTION);
        fieldmap.put("ServiceInstance.ApplicationService.Environment.Account.dl", StateConstants.ACCOUNT_DL);
        fieldmap.put("ServiceInstance.ApplicationService.Environment.Account.label", StateConstants.ACCOUNT_LABEL);
        fieldmap.put("ServiceInstance.ApplicationService.Environment.ClassOfService.resourceId", StateConstants.CLASS_OF_SERVICE);
        //fieldmap.put("ServiceInstance.ApplicationService.Escalation.resourceId", StateConstants.USERID);
        fieldmap.put("ServiceInstance.ApplicationService.Application.Consumer.LDAPContact.resourceId", StateConstants.USERID);
        fieldmap.put("ServiceInstance.ApplicationService.Application.Consumer.LDAPContact.phone", StateConstants.CONTACTNUMBER);
        fieldmap.put("ServiceInstance.ApplicationService.Application.Consumer.LDAPContact.loginName", StateConstants.CONTACT);
        fieldmap.put("ServiceInstance.ApplicationService.Application.Consumer.LDAPContact.LDAPContact.loginName", StateConstants.ESCALATION);
        fieldmap.put("ServiceInstance.ApplicationService.Application.DedicatedTeam.resourceId", StateConstants.DEDICATEDTEAM);
        fieldmap.put("ServiceInstance.ApplicationService.Application.DedicatedTeam.dl", StateConstants.DEDICATEDTEAMLEADDL);
        fieldmap.put("ServiceInstance.ApplicationService.Application.Consumer.LDAPContact.LDAPContact.phone", StateConstants.ESCALATIONNUMBER);
        fieldmap.put("ServiceInstance.ApplicationService.Application.OnCallService.email", StateConstants.TEAMDL);

        
        fieldmap.put("ServiceInstance.Compute.resourceId", StateConstants.IP);
        fieldmap.put("ServiceInstance.Compute.NodeServer.adminStatus", StateConstants.ADMIN_STATUS);
        fieldmap.put("ServiceInstance.Compute.NodeServer.assetStatus", StateConstants.ASSET_STATUS);
        fieldmap.put("ServiceInstance.Compute.NodeServer.NetworkAddress.networkAddress!LBMember", StateConstants.LBSTATUS);
        fieldmap.put("ServiceInstance.Compute.NodeServer.AssetServer.Asset.AssetServer.NodeServer.resourceId",StateConstants.SERVICEINSTANCE_BM_NODESERVER);
        fieldmap.put("AccessPoint.FQDN.resourceId", StateConstants.FQDN);
        fieldmap.put("AccessPoint.FQDN.DNSRecord.FQDN.resourceId", StateConstants.ALIAS);
        fieldmap.put("LBMember.label", StateConstants.DESCRIPTION);
        fieldmap.put("LBMember.resourceId", StateConstants.LBMEMBER);
        fieldmap.put("LBMember.LBMemberOf.opsState", StateConstants.STATUS);
        fieldmap.put("LBPool.label", StateConstants.POOLNAME);
        fieldmap.put("LBService.resourceId", StateConstants.IPADDRESS);
        fieldmap.put("LBService.label", StateConstants.FQDN);
        fieldmap.put("NetworkAddress.LBMember.resourceId", StateConstants.LBMEMBER);
        fieldmap.put("NetworkAddress.networkAddress!LBMember", "networkAddress!LBMember");
        fieldmap.put("NetworkDevice.resourceId", StateConstants.IPADDRESS);
        fieldmap.put("NodeServer._lastmodified", StateConstants.LAST_MODIFIED);
        fieldmap.put("NodeServer._createtime", StateConstants.CREATED);
        fieldmap.put("NodeServer._oid", StateConstants.CMS_ID);
        fieldmap.put("NodeServer.resourceId", StateConstants.IPADDRESS);
        fieldmap.put("NodeServer.adminStatus._lastmodified", StateConstants.UPDATED);
        fieldmap.put("NodeServer.nodeType", StateConstants.TYPE);
        fieldmap.put("NodeServer.AssetServer.NodeServer.ResourceGroup.NodeServer.label", StateConstants.MANAGER);
        fieldmap.put("NodeServer.AssetServer.NodeServer.ResourceGroup.NodeServer.resourceId", StateConstants.MANAGER);
        fieldmap.put("NodeServer.AssetServer.NodeServer.AssetServer.ReservedResources.resourceId", StateConstants.RESERVED_RESOURCE);        
        
        fieldmap.put("NodeServer.Compute.ServiceInstance.ApplicationService.resourceId", StateConstants.APPLICATIONID);
        fieldmap.put("NodeServer.Compute.ServiceInstance.resourceId", StateConstants.INSTANCE_ID);
        
        fieldmap.put("NodeServer.AssetServer.NodeServer.nodeType", StateConstants.TYPE);
        fieldmap.put("NodeServer.FQDN.fqdn", StateConstants.FQDN);
        fieldmap.put("NodeServer.AssetServer.Asset.resourceId", StateConstants.ASSETID);
        fieldmap.put("NodeServer.AssetServer.Asset.ReservedResources.resourceId", StateConstants.RESERVED_RESOURCE);
        fieldmap.put("NodeServer.AssetServer.Asset.Rack.resourceId", StateConstants.RACKID);
        fieldmap.put("NodeServer.Compute.Environment.label", StateConstants.ENVIRONMENT);
        fieldmap.put("NodeServer.Compute.Environment.Account.resourceId", StateConstants.ACCOUNT_ODB_ID);
        fieldmap.put("NodeServer.Compute.Environment.Account.accountType", StateConstants.ACCOUNT_TYPE);
        fieldmap.put("NodeServer.Compute.Environment.Account.dl", StateConstants.ACCOUNT_DL);
        fieldmap.put("NodeServer.Compute.Environment.Account.label", StateConstants.ACCOUNT_LABEL);
        //fieldmap.put("NodeServer.Compute.ServiceInstance.ApplicationService.Escalation.resourceId", StateConstants.USERID);
        fieldmap.put("NodeServer.Compute.ServiceInstance.ApplicationService.Application.Consumer.LDAPContact.resourceId", StateConstants.USERID);
        fieldmap.put("NodeServer.Compute.ServiceInstance.ApplicationService.Application.Consumer.LDAPContact.phone", StateConstants.CONTACTNUMBER);
        fieldmap.put("NodeServer.Compute.ServiceInstance.ApplicationService.Application.Consumer.LDAPContact.loginName", StateConstants.CONTACT);
        fieldmap.put("NodeServer.Compute.ServiceInstance.ApplicationService.Application.Consumer.LDAPContact.LDAPContact.loginName", StateConstants.ESCALATION);
        fieldmap.put("NodeServer.Compute.ServiceInstance.ApplicationService.Application.DedicatedTeam.resourceId", StateConstants.DEDICATEDTEAM);
        fieldmap.put("NodeServer.Compute.ServiceInstance.ApplicationService.Application.DedicatedTeam.dl", StateConstants.DEDICATEDTEAMLEADDL);
        fieldmap.put("NodeServer.Compute.ServiceInstance.ApplicationService.Application.Consumer.LDAPContact.LDAPContact.phone", StateConstants.ESCALATIONNUMBER);
        fieldmap.put("NodeServer.Compute.ServiceInstance.ApplicationService.Application.OnCallService.email", StateConstants.TEAMDL);

        

        fieldmap.put("NodeServer.ResourceCapacity.available", StateConstants.AVAILABLECAPACITY);
        fieldmap.put("NodeServer.ResourceCapacity.total", StateConstants.TOTALCAPACITY);
        fieldmap.put("NodeServer.ResourceCapacity.used", StateConstants.USEDCAPACITY);
        fieldmap.put("NodeServer.ResourceGroup.NodeServer.label", StateConstants.MANAGER);

        fieldmap.put("SkuConfiguration.biosVersion", StateConstants.BIOS_VERSIONS);
        fieldmap.put("SkuConfiguration.bmcVersion", StateConstants.BMC_VERSIONS);
        fieldmap.put("SkuConfiguration.raidCtrlVersion", StateConstants.RAID_CTRL_VERSIONS);
        fieldmap.put("SkuConfiguration.raidCtrlRaidLevel", StateConstants.RAID_CTRL_RAIDLEVELS);
        fieldmap.put("SkuConfiguration.raidCtrlRaidLevel", StateConstants.RAID_CTRL_RAIDLEVELS);
        fieldmap.put("ServerHWModel.ServerSku.processorCount", StateConstants.PROCESSOR_COUNT);
        fieldmap.put("ServerHWModel.logicalDiskCount", StateConstants.LOGICAL_DISC_COUNT);
        fieldmap.put("ServerHWModel.manufacturer", StateConstants.MANUFACTURER);
        fieldmap.put("ServerHWModel.metaDiskCount", StateConstants.META_DISC_COUNT);
        fieldmap.put("ServerHWModel.nicSpeed", StateConstants.NIC_SPEEDS);
        fieldmap.put("ServerHWModel.processor", StateConstants.PROCESSORS);
        fieldmap.put("ServerHWModel.productName", StateConstants.PRODUCT_NAME);
        fieldmap.put("ServerHWModel.raidCtrlCount", StateConstants.RAID_CTRL_COUNT);
        fieldmap.put("ServerHWModel.raidCtrlDevice", StateConstants.RAID_CTRL_DEVICE);
        fieldmap.put("ServerHWModel.ServerSku.memoryTotal", StateConstants.MEMORY_TOTAL);
        fieldmap.put("ServerHWModel.ServerSku.nicCount", StateConstants.NIC_COUNT);
        fieldmap.put("ServerHWModel.ServerSku.phyProcessorCount", StateConstants.PHYSICAL_PROCESSOR_COUNT);
        fieldmap.put("ServerHWModel.ServerSku.physicalDiskCount", StateConstants.PHYSICAL_DISCS_COUNT);
        fieldmap.put("ServerSku.memoryTotal", StateConstants.MEMORY_TOTAL);
        fieldmap.put("ServerSku.nicCount", StateConstants.NIC_COUNT);
        fieldmap.put("ServerSku.phyProcessorCount", StateConstants.PHYSICAL_PROCESSOR_COUNT);
        fieldmap.put("ServerSku.physicalDiskCount", StateConstants.PHYSICAL_DISCS_COUNT);
        fieldmap.put("ServerSku.processorCount", StateConstants.PROCESSOR_COUNT);
        fieldmap.put("VCluster.Environment.label", StateConstants.ENVIRONMENT);
        fieldmap.put("VCluster.Region.resourceId", StateConstants.REGION);
        fieldmap.put("VCluster.computes", StateConstants.SIZE);
        fieldmap.put("ReservedResources.managedBy", StateConstants.MANAGEDBY);
        fieldmap.put("ResourceGroup.resourceId", StateConstants.LABEL);
        fieldmap.put("ResourceGroup.NodeServer.resourceId", StateConstants.IPADDRESS);
        //fieldmap.put("Escalation.resourceId", StateConstants.USERID);
        fieldmap.put("Application.Consumer.LDAPContact.resourceId", StateConstants.USERID);
        fieldmap.put("Application.Consumer.LDAPContact.phone", StateConstants.CONTACTNUMBER);
        fieldmap.put("Application.Consumer.LDAPContact.loginName", StateConstants.CONTACT);
        fieldmap.put("Application.Consumer.LDAPContact.LDAPContact.loginName", StateConstants.ESCALATION);
        fieldmap.put("Application.DedicatedTeam.resourceId", StateConstants.DEDICATEDTEAM);
        fieldmap.put("Application.DedicatedTeam.dl", StateConstants.DEDICATEDTEAMLEADDL);
        fieldmap.put("Application.Consumer.LDAPContact.LDAPContact.phone", StateConstants.ESCALATIONNUMBER);
        fieldmap.put("Application.OnCallService.email", StateConstants.TEAMDL);

        
        
        fieldmap.put("ResourceMetrics.NodeServer.AssetServer.Asset.Rack.resourceId", StateConstants.RACKID);
        fieldmap.put("ResourceMetrics.NodeServer.AssetServer.Asset.resourceId", StateConstants.ASSETID);
        
        
        

        m_fieldmap = Collections.unmodifiableMap(fieldmap);

        Map<String, String> attrmap = new HashMap<String,String>();
        attrmap.put("adminStatus", StateConstants.ADMINSTATUS);
        attrmap.put("assetStatus", StateConstants.ASSETSTATUS);
        //attrmap.put("contactNumber", StateConstants.CONTACTNUMBER);
        //attrmap.put("dedicatedTeam", StateConstants.DEDICATEDTEAM);
        //attrmap.put("dedicatedTeamLeadDL", StateConstants.DEDICATEDTEAMLEADDL);
        //attrmap.put("escalationNumber", StateConstants.ESCALATIONNUMBER);
        attrmap.put("faultDomain", StateConstants.FAULTDOMAIN);
        attrmap.put("imageId", StateConstants.OSCOMPUTEVERSION);
        attrmap.put("imageProfile", StateConstants.OSCOMPUTEPROFILE);
        attrmap.put("tessDedicated", StateConstants.TESSDEDICATED);
        attrmap.put("requesterEmail", StateConstants.REQUESTER_EMAIL);
        //attrmap.put("teamDL", StateConstants.TEAMDL);
        attrmap.put("resourceCapabilities", StateConstants.RESOURCECAPABILITY);        
        m_attrmap = Collections.unmodifiableMap(attrmap);

        // If an array is returned, just grab the first (funky join logic)
        HashSet<String> set = new HashSet<String>();
        set.add("NodeServer.Compute.runsOn!ServiceInstance");
        set.add("AssetServer.NodeServer.Compute.runsOn!ServiceInstance");
        set.add("AssetServer.NodeServer.Compute.ServiceInstance.ApplicationService.Application.Project.DedicatedTeam.dtContact");
        m_singleton = set;
    }

    private static final HashSet<String> m_ignoreset;
    static {
        HashSet<String> hset = new HashSet<String>();
        hset.add("ServiceInstance.ApplicationService.serviceInstances");
        m_ignoreset = hset;
    }

    // Note: calpoolname is no longer used in Reparo but this mapping layer
    // remains for future attribute mapping (tsambar).
    private static final Map<String, String> m_userdatamap;
    static {
        Map<String, String> map = new HashMap<String,String>();
        map.put("calpoolname", "calPoolName");
        map.put("emailNotify", "emailNotify");
        map.put("osversion", "osver");
        map.put("ostype", "ostype");
        map.put("cluster", "tesscluster");
        map.put("namespace", "tessnamespace");
        map.put("podname", "tesspodname");
        map.put("containerPDLC", "containerpdlc");
        map.put("reparo",StateConstants.USERDATA);
        map.put(PaasContext.getProperty("asset.userdata.sku", "sku_history"), PaasContext.getProperty("asset.userdata.sku", "sku_history"));
        m_userdatamap = Collections.unmodifiableMap(map);
    }
    
    private static final HashSet<String> m_rawset;
    static{
    	m_rawset = new HashSet<String>();
    	m_rawset.add("SkuConfiguration.configurations");
    }

    public static void assign(final Entity e, final String type, 
        final String field, final Object o) {
        if (StringUtils.isBlank(field)) {
            return;
        }

        GenericCMSEntity cmsentity = null;
        if (o instanceof GenericCMSEntity) {
            cmsentity = (GenericCMSEntity)o;
        }else if((o instanceof ArrayList) && m_rawset.contains(type + "." + field)){
        	e.set(field, o.toString());
            if (DEBUG) {
                LOG.DEBUG(CMSMapper.class, "raw mapping " + type + "." + field );
            }
            return;
        }
        else if ((o instanceof ArrayList) && (((ArrayList) o).size() == 1)) {
            Object cmse = ((ArrayList) o).get(0);
            if (cmse instanceof GenericCMSEntity) {
                cmsentity = (GenericCMSEntity)cmse;
            }
        } else if ((o instanceof ArrayList) && 
            (((ArrayList) o).size() >= 1) && m_singleton.contains(type + "." + field)) {
            Object cmse = ((ArrayList) o).get(0);
            if (cmse instanceof GenericCMSEntity) {
                cmsentity = (GenericCMSEntity)cmse;
            }
        }

        if ("userData".equals(field)) {
            mapUserdata(e, field, o);
        } else {
            if (m_ignoreset.contains(type + "." + field)) {
                if (DEBUG) {
                    LOG.DEBUG(CMSMapper.class, "Ignoring " + type + "." + field);
                }
                return;
            }

            // Fully mapped fields beat individual attribute maps
            String mfield = m_fieldmap.get(type + "." + field);
            String afield = m_attrmap.get(field);
            if (mfield != null) {
                e.set(mfield, CMSMapper.map(mfield, o));
                if (DEBUG) {
                    LOG.DEBUG(CMSMapper.class, "MappedField " + type + "." + 
                        field + " [" + mfield + "] = " + e.get(mfield));
                }
            } else if (afield != null) {
                e.set(afield, CMSMapper.map(afield, o));
                if (DEBUG) {
                    LOG.DEBUG(CMSMapper.class, "MappedAttr " + type + "." + 
                        field + " [" + afield + "] = " + e.get(afield));
                }
            } else if (cmsentity != null) {
                if (DEBUG) {
                    LOG.DEBUG(CMSMapper.class, "Generic CMS entity " + type + "." + field);
                }
                for (String subfield : cmsentity.getFieldNames()) {
                    if (DEBUG && !"_oid".equals(subfield) && !"_type".equals(subfield)) {
                        LOG.DEBUG(CMSMapper.class, "Subfield " + type + "." + cmsentity.get_type() + "." + subfield);
                    }
                    CMSMapper.assign(e, type + "." + cmsentity.get_type(), 
                        subfield, cmsentity.getFieldValue(subfield));
                }
            } else if (!field.startsWith("_")) {
                e.set(field, CMSMapper.map(field, o));
                if (DEBUG) {
                    LOG.DEBUG(CMSMapper.class, "Field " + type + "." + field + " = " + e.get(field));
                }
            } 
        }
    }

    public static void mapUserdata(final Entity e, final String field, final Object o) {
        if (o instanceof JsonNode) {
            JsonNode json = (JsonNode)o;
            for (Map.Entry entry : m_userdatamap.entrySet()) {
                if (json.has((String)entry.getKey())) {
                    String mfield = (String)entry.getValue();
                    if (DEBUG) {
                        LOG.DEBUG(CMSMapper.class, "Mapped userData." + entry.getKey() + " = " + mfield);
                    }
                    JsonNode jsonfield = json.get((String)entry.getKey());
                    String val = jsonfield.getTextValue();
                    if (!StringUtils.isBlank(val)) {
                        e.set(mfield, CMSMapper.map(mfield, val));
                    } else {
                        e.set(mfield, CMSMapper.map(mfield, jsonfield));
                    }
                }
            }
        } else if (o instanceof JSONObject) {
            JSONObject json = (JSONObject)o;
            for (Map.Entry entry : m_userdatamap.entrySet()) {
                if (json.containsKey(entry.getKey())) {
                    String mfield = (String)entry.getValue();
                    if (DEBUG) {
                        LOG.DEBUG(CMSMapper.class, "Mapped userData." + entry.getKey() + " = " + mfield);
                    }
                    e.set(mfield, CMSMapper.map(mfield, json.get(entry.getKey())));
                }
            }
        } else {
            e.set(field, CMSMapper.map(field, o));
        }
    }

    public static String map(final String field, Object o) {
        if (o == null || o instanceof JSONNull) {
            return null;
        }
        if (o instanceof String) {
            return (String)o;
        }
        if (o instanceof Double) {
            return Double.toString((Double)o);
        }
        if (o instanceof Integer) {
            return Integer.toString((Integer)o);
        }
        if (o instanceof Long) {
            // Return unix epoc time for last modified (same as ODB)
            if (StateConstants.LAST_MODIFIED.equals(field)) {
                return Long.toString((Long)o / 1000);
            }
            if (StateConstants.CREATED.equals(field) ||
                StateConstants.MODIFIED.equals(field) ||
                StateConstants.UPDATED.equals(field)) {
                return DateUtil.day((Long)o);
            }
            return Long.toString((Long)o);
        }
        if (o instanceof Boolean) {
            return Boolean.toString((Boolean)o);
        }
        if (o instanceof Date) {
            return DateUtil.day((Date)o);
        }
        if (o instanceof JsonNode) {
            return ((JsonNode)o).toString();
        }
        if (o instanceof ArrayList) {
            if (StateConstants.SIZE.equals(field)) {
                return Integer.toString(((ArrayList) o).size());
            }
            if (StateConstants.LBSTATUS.equals(field)) {
                return CMSMapper.encodeLBStatus((ArrayList)o);
            }
            if (StateConstants.RAID_CTRL_RAIDLEVELS.equals(field)) {
                return StringUtils.join((ArrayList) o, ",");
            }

            return (((ArrayList) o).size() > 0 ? "[\"" : "[")
                    + StringUtils.join((ArrayList) o, "\", \"")
                    + (((ArrayList) o).size() > 0 ? "\"]" : "]");
        }
        return o.toString();
    }

    public static String encodeLBStatus(ArrayList lblist) {
        if (lblist == null || lblist.size() == 0) {
            return null;
        }
        StringBuilder lbstatus = new StringBuilder();
        for (Object cmse : lblist) {
            if (cmse instanceof GenericCMSEntity) {
                GenericCMSEntity cmsentity = (GenericCMSEntity)cmse;
                Object memberOf = cmsentity.getFieldValue("lbMember!LBMemberOf");
                if ((memberOf instanceof ArrayList) &&
                    (((ArrayList) memberOf).size() == 1)) {
                    Object cmmo = ((ArrayList) memberOf).get(0);
                    if (cmmo instanceof GenericCMSEntity) {
                        GenericCMSEntity cmssub = (GenericCMSEntity)cmmo;
                        if (lbstatus.length() > 0) {
                            lbstatus.append(',');
                        }
                        lbstatus.append(cmsentity.getFieldValue("resourceId"));
                        lbstatus.append("=");
                        lbstatus.append(cmssub.getFieldValue("opsState"));
                    }
                }
            }
        }
        return lbstatus.toString();
    }
}
