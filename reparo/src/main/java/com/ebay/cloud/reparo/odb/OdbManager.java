package com.ebay.cloud.reparo.odb;

import java.net.URL;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import javax.xml.namespace.QName;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.multisku.InterfaceTags;
import com.ebay.cloud.reparo.odb.ODBGetRelatedObjects.Direction;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;
import com.ebay.odb.gen.doi.IApplicationService.IApplicationServiceOdb;
import com.ebay.odb.gen.doi.IAsset.IAssetOdb;
import com.ebay.odb.gen.doi.ICache.ICacheOdb;
import com.ebay.odb.gen.doi.IFQDN.IFQDNOdb;
import com.ebay.odb.gen.doi.IInterface.IInterfaceOdb;
import com.ebay.odb.gen.doi.ILOMNode.ILOMNodeOdb;
import com.ebay.odb.gen.doi.IManagedViaLink.IManagedViaLinkOdb;
import com.ebay.odb.gen.doi.INode.INodeOdb;
import com.ebay.odb.gen.doi.IPartOfLink.IPartOfLinkOdb;
import com.ebay.odb.gen.doi.IPort.IPortOdb;
import com.ebay.odb.gen.doi.IRack.IRackOdb;
import com.ebay.odb.gen.doi.IReservedResources.IReservedResourcesOdb;
import com.ebay.odb.gen.doi.IResidesInLink.IResidesInLinkOdb;
import com.ebay.odb.gen.doi.ISKUConfiguration.ISKUConfigurationOdb;
import com.ebay.odb.gen.doi.IServerHWModel.IServerHWModelOdb;
import com.ebay.odb.gen.doi.IServerSKU.IServerSKUOdb;
import com.ebay.odb.gen.doi.IServerNode.IServerNodeOdb;
import com.ebay.odb.gen.doi.OdbLinkType;
import com.ebay.odb.gen.doi.OdbType;
import com.ebay.odb.tapi.IOdbFactory.InstantiationPolicy;
import com.ebay.odb.tapi.IWiriFactory;
import com.ebay.odb.tapi.ODBCond;
import com.ebay.odb.tapi.ODBFacade;
import com.ebay.odb.tapi.ODBLookupException;
import com.ebay.odb.tapi.ODBOP;
import com.ebay.odb.tapi.OdbErrorCode;
import com.ebay.test.odb.client.ArrayOfOdbSoapAttribute;
import com.ebay.test.odb.client.ObjectFactory;
import com.ebay.test.odb.client.OdbSoapAttribute;
import com.ebay.test.odb.client.OdbSoapObject;
import com.ebay.test.odb.client.OdbWebService;
import com.ebay.test.odb.client.OdbWebServicePortType;

public class OdbManager {
	private static OdbManager s_instance = null;
	private static Initializable s_initializable = null;

	private IWiriFactory m_factory;
	private static final String ODB_WEB_SERVICE = "com.ebay.cloud.endpoint.override.OdbWebService";
	private static final String ODB_REST_COLLECTION = "com.ebay.cloud.endpoint.override.OdbRestCollection";
	private static final QName SERVICE_NAME = new QName("http://ws.odb.ebay.com", "OdbWebService");

	private static final int MAX_LABEL = 30;

	public static OdbManager getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		if (s_instance == null) {
			LOG.FATAL(OdbManager.class, Thread.currentThread().getStackTrace(),
			"OdbManager is not initialized!");
		}
		return s_instance;
	}

	// Used with unit tests only!
	public static void setInstance(OdbManager odbManager) {
		s_instance = odbManager;
	}

	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			BaseInitializable initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
					try {
						s_instance = new OdbManager();
					} catch (Exception e) {
						throw new RuntimeException("Failure initializing ODB Manager", e);
					}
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

	public OdbManager() throws Exception {
		try {

			Properties properties = ODBFacade.getThreadLocalProperties();
			properties.put(ODB_WEB_SERVICE, PaasContext.getProperty("odb.uri"));
			properties.put(ODB_REST_COLLECTION, PaasContext.getProperty("odb.rest.uri"));
			ODBFacade.setStickyComponentNameForComments("Stratus", "Reparo");
			m_factory = ODBFacade.getODBFactory();

		} catch (Exception e) {
			LOG.ERROR(this, e, "Invalid ODB uri(" + PaasContext.getProperty("odb.uri") + 
					"), REST uri(" + PaasContext.getProperty("odb.rest.uri") + ")");
			throw new Exception("Bad ODB uri(" + 
					PaasContext.getProperty("odb.uri") + "), REST uri(" + 
					PaasContext.getProperty("odb.rest.uri") + ")", e);
		}

		LOG.INFO(this, "ODB Manager initialized.");
	}

	private OdbWebServicePortType getOdbPort() throws Exception {
		return new OdbWebService(new URL(PaasContext.getProperty("odb.uri") + "?wsdl"), SERVICE_NAME).getOdbWebServiceHttpPort();
	}

	public void addFqdnObject(String fqdn, String user)
	throws Exception {
		IFQDNOdb fqdnObj = (IFQDNOdb) m_factory.createOdbObject(IFQDNOdb.class, fqdn);
		m_factory.commitOdbObject(fqdnObj);
	}


	public void upgradeNodetoNodeLom(String ip) throws Exception{

		m_factory.narrowObject(ip, OdbType.ODB_NODE_LOM);

	}

	public void updateFQDNType(String fqdn, String type) throws Exception{
		IFQDNOdb fqdnObj = (IFQDNOdb)m_factory.getOdbObject(IFQDNOdb.class, fqdn, InstantiationPolicy.ObjectWithAttributes);
		fqdnObj.getType().getMetadata().setComments(getComment("Updating type of rec for node lom"));
		fqdnObj.getType().set(type, true);
	}

	public String getAppStatus(final String moId) throws Exception {
		IApplicationServiceOdb a = (IApplicationServiceOdb) m_factory
		.getOdbObject(IApplicationServiceOdb.class, moId,
				InstantiationPolicy.ObjectWithAttributes);
		return a.getStatusAsString();
	}

	public void setAdminstatus(final String moId, final String status, 
			final String user, final String msg) throws Exception {
		if (!StateServerUtil.isAdminstatus(status)) {
			throw new Exception("Unsupported ODB admin status: " + status);
		}
		IServerNodeOdb a = (IServerNodeOdb)m_factory.getOdbObject(
				IServerNodeOdb.class, moId,
				InstantiationPolicy.ObjectWithAttributes);
		a.getAdminstatus().getMetadata()
		.setComments(user + "@ebay.com:reparo - " + msg);
		a.getAdminstatus().set(status, true);
	}


	public void setAssetstatus(final String moId, final String status, 
			final String user, final String msg) throws Exception {
		if (!StateServerUtil.isAssetstatus(status)) {
			throw new Exception("Unsupported ODB asset status: " + status);
		}
		IServerNodeOdb a = (IServerNodeOdb)m_factory.getOdbObject(
				IServerNodeOdb.class, moId,
				InstantiationPolicy.ObjectWithAttributes);
		a.getAssetstatus().getMetadata()
		.setComments(user + "@ebay.com:reparo - " + msg);
		a.getAssetstatus().set(status, true);
	}

	public void setFaultDomain(final String moId, final String faultDomain, final String user, final String msg)
	throws Exception {
		IAssetOdb a = (IAssetOdb)m_factory.getOdbObject(
				IAssetOdb.class, moId,
				InstantiationPolicy.ObjectWithAttributes);
		a.getHealthstatus().getMetadata()
		.setComments(user + "@ebay.com:reparo - " + msg);
		a.getFaultdomain().set(faultDomain, true);
	}

	public void setHealthstatus(final String moId, final String status, 
			final String user, final String msg) throws Exception {

		if (!StateServerUtil.isHealthstatus(status)) {
			throw new Exception("Unsupported ODB asset healthstatus: " + status);
		}
		IAssetOdb a = (IAssetOdb) m_factory.getOdbObject(IAssetOdb.class, moId, InstantiationPolicy.ObjectWithAttributes);
		a.getHealthstatus().getMetadata().setComments(user + "@ebay.com:reparo - " + msg);
		a.getHealthstatus().set(status, true);
	}

	public void setAppstatus(final String moId,
			final String status, final String user,
			final String msg) throws Exception {

		if (!StateServerUtil.isAssetstatus(status)) {
			throw new Exception("Unsupported ODB asset status: " + status);
		}
		IApplicationServiceOdb a = (IApplicationServiceOdb)m_factory.getOdbObject(
				IApplicationServiceOdb.class, moId,
				InstantiationPolicy.ObjectWithAttributes);
		a.getStatus().getMetadata().setComments(user + "@ebay.com:reparo - " + msg);
		a.getStatus().set(status, true);
	}

	public void setHealth(final String moId, 
			final String health, final String user, final String msg) 
	throws Exception {

		IAssetOdb a = (IAssetOdb)m_factory.getOdbObject(
				IAssetOdb.class, moId,
				InstantiationPolicy.ObjectWithAttributes);
		a.getHealth().getMetadata().setComments(user + "@ebay.com:reparo - " + msg);
		a.getHealth().set(StringUtils.isBlank(health) ? "" : health, true);
	}

	public void setRackstatus(final String moId, final String status, 
			final String user, final String msg) throws Exception {
		if (!StateServerUtil.isRackstatus(status)) {
			throw new Exception("Unsupported ODB rack status: " + status);
		}
		IRackOdb a = (IRackOdb)m_factory.getOdbObject(
				IRackOdb.class, moId,
				InstantiationPolicy.ObjectWithAttributes);
		a.getAdminstatus().getMetadata().setComments(user + "@ebay.com:reparo - " + msg);
		a.getAdminstatus().set(status, true);
	}

	public void setRackLifecycle(final String moId, 
			final String status, final String user, final String msg) throws Exception {

		if (!StateServerUtil.isLifecyclestatus(status)) {
			throw new Exception("Unsupported ODB lifecycle status: " + status);
		}
		IRackOdb a = (IRackOdb)m_factory.getOdbObject(
				IRackOdb.class, moId,
				InstantiationPolicy.ObjectWithAttributes);
		a.getLifecyclestate().getMetadata()
		.setComments(user + "@ebay.com:reparo - " + msg);
		a.getLifecyclestate().set(status, true);
	}

	public void setRackOwner(final String moId, 
			final String owner, final String user, final String msg) throws Exception {

		IRackOdb a = (IRackOdb)m_factory.getOdbObject(
				IRackOdb.class, moId,
				InstantiationPolicy.ObjectWithAttributes);
		a.getOwner().getMetadata()
		.setComments(user + "@ebay.com:reparo - " + msg);
		a.getOwner().set(StringUtils.isBlank(owner) ? "" : owner, true);
	}

	public void deleteFqdnObject(String fqdn) throws Exception {
		m_factory.deleteOdbObject(OdbType.ODB_FQDN, fqdn);
	}

	/**
	 * Downgrades the ODB::Node::LOM  object to  ODB::Node
	 */
	public void downgradeToNode(String nodeMoName) throws Exception {
		m_factory.widenObject(nodeMoName, OdbType.ODB_NODE);
	}

	/**
	 * Deletes the interface object from ODB
	 */
	public void deleteInterface(String interfaceName) throws Exception {
		m_factory.deleteOdbObject(OdbType.ODB_INTERFACE, interfaceName);
	}

	public boolean createNode(String ip) throws Exception {
		boolean alreadyPresent = false;
		if (!isAssetPresent(ip)) {
			ObjectFactory oFactory = new ObjectFactory();
			OdbSoapObject node = new OdbSoapObject();
			node.setName(oFactory.createOdbSoapObjectName(ip));
			node.setClazz(oFactory.createOdbSoapObjectClazz("ODB::Node"));
			node.setComments(oFactory.createOdbSoapObjectComments(
					getComment("Creating Node: " + ip)));
			OdbSoapAttribute attr = new OdbSoapAttribute();
			attr.setName(oFactory.createOdbSoapAttributeName("adminstatus"));
			attr.setValue(oFactory.createOdbSoapAttributeValue("NORMAL"));
			ArrayOfOdbSoapAttribute attrs = new ArrayOfOdbSoapAttribute();
			List<OdbSoapAttribute> lAttrs = attrs.getOdbSoapAttribute();
			lAttrs.add(attr);
			node.setAttributes(oFactory.createOdbSoapObjectAttributes(attrs));
			getOdbPort().addObject(node);
		} else {
			alreadyPresent = true;
		}
		return alreadyPresent;
	}

	public boolean createObject(String objName, String objMoName) throws Exception {
		boolean alreadyPresent = false;
		if (!isAssetPresent(objMoName)) {
			ObjectFactory oFactory = new ObjectFactory();
			OdbSoapObject node = new OdbSoapObject();
			node.setName(oFactory.createOdbSoapObjectName(objMoName));
			node.setClazz(oFactory.createOdbSoapObjectClazz(objName));
			node.setComments(oFactory.createOdbSoapObjectComments(
					getComment("Creating "+objName+": " + objMoName)));
			getOdbPort().addObject(node);
		} else {
			alreadyPresent = true;
		}
		return alreadyPresent;
	}

	public void createLomConfiguredonInterface(String interf, String lomIp) throws Exception{
		if (StringUtils.isNotBlank(interf)) {
			interf = interf.replaceAll(":", "");
			getOdbPort().addRelationship(lomIp,interf.toUpperCase(), "ODB::Link::ConfiguredOn", getComment("Node lom to interface"));
		}		
	}

	public void createFQDNReferstoNodeLomRelation(String fqdn, String lomip) throws Exception{
		getOdbPort().addRelationship(fqdn, lomip, "ODB::Link::RefersTo", getComment("FQDN to Node Lom"));
		//Set forward to true on the refers to link;
		String refersTo = fqdn+"-ODB::Link::RefersTo-"+lomip;
		getOdbPort().updateAttribute(refersTo, "forward", "true", getComment("Setting forward to true for a A type rec"));

	}

	public void createAssetManagedViaNodeLom(String lomIp, String assetid) throws Exception{

		getOdbPort().addRelationship(assetid, lomIp, "ODB::Link::ManagedVia", getComment("Node lom to asset"));

	}

	public void updateBMCDetails(String assetid, String bmcDetials, 
			String user, String msg) throws Exception{

		IAssetOdb asset = (IAssetOdb)m_factory.getOdbObject(IAssetOdb.class, assetid,
				InstantiationPolicy.ObjectWithAttributes);
		asset.getBmc().getMetadata().setComments(user + "@ebay.com:reparo - " + msg);
		asset.getBmc().set(bmcDetials, true);
	}

	private String getComment(String msg) {
		return "reparo@" + PaasContext.getHostname() + " - Workflow " + msg;
	}

	public void addRelationship(String relationshipType, String objectMoName, String assetid, String object) throws Exception{       
		getOdbPort().addRelationship(assetid, objectMoName, relationshipType, getComment(object+" to asset"));
	}


	private boolean isAssetPresent(String assetId) {
		boolean isPresent = true;
		try {
			m_factory.getOdbObject(INodeOdb.class, assetId,
					InstantiationPolicy.ObjectWithAttributesRelations);
		} catch (Exception oe) {
			isPresent = false;
		}
		return isPresent;
	}

	public void setResourceCapability(final String assetid, final String resourceCapability) 
        throws Exception {
		IAssetOdb asset = (IAssetOdb)m_factory.getOdbObject(IAssetOdb.class, assetid,
				InstantiationPolicy.ObjectWithAttributes);
		asset.getResourcecapability().getMetadata().setComments(getComment("Bootstrap of rack/asset " + assetid));
		asset.getResourcecapability().set(resourceCapability, true);
    }

	public void removeCacheRelationshipAndCOS(final String assetid) throws Exception {
		IAssetOdb asset = (IAssetOdb)m_factory.getOdbObject(IAssetOdb.class, assetid,
				InstantiationPolicy.ObjectWithAttributes);
		asset.getResourcecapability().getMetadata().setComments(getComment("Decom of rack/asset " + assetid));
		asset.getResourcecapability().set("", true);

		Collection<IPartOfLinkOdb<IAssetOdb, ICacheOdb>> cachePartOf = asset.getCachesAssetPartOf().getAllLinks();
		for (IPartOfLinkOdb<IAssetOdb, ICacheOdb> link : cachePartOf){
			ICacheOdb cacheObj = link.getTo();
			cacheObj.getAssetsPartOfCache().remove(asset, true);
		}
	}

	public void unregisterAssetModel(final String assetid, boolean removeFD,
	        final String target) throws Exception {
		IAssetOdb asset = (IAssetOdb)m_factory.getOdbObject(
				IAssetOdb.class, assetid, InstantiationPolicy.ObjectWithAttributes);

		// Reset Asset Attributes
		final String comment = getComment("Unregistering asset model");
		asset.getMaxcapacity().getMetadata().setComments(comment);
		asset.getMaxcapacity().set("", true);
		asset.getReservedcapacity().getMetadata().setComments(comment);
		asset.getReservedcapacity().set("", true);
		asset.getUsedcapacity().getMetadata().setComments(comment);
		asset.getUsedcapacity().set("", true);

		// Reset WIRI Attributes
		asset.getBios().getMetadata().setComments(comment);
		asset.getBios().set("",true);
		asset.getBmc().getMetadata().setComments(comment);
		asset.getBmc().set("",true);
		asset.getMemory().getMetadata().setComments(comment);
		asset.getMemory().set("",true);
		asset.getProductName().getMetadata().setComments(comment);
		asset.getProductName().set("",true);
		asset.getDisks().getMetadata().setComments(comment);
		asset.getDisks().set("",true);
		asset.getRootdiskwwn().getMetadata().setComments(comment);
		asset.getRootdiskwwn().set("",true);
		asset.getRootdiskserialnumber().getMetadata().setComments(comment);
		asset.getRootdiskserialnumber().set("",true);
		asset.getRaidControllers().getMetadata().setComments(comment);
		asset.getRaidControllers().set("",true);  
		asset.getProcessors().getMetadata().setComments(comment);
		asset.getProcessors().set("",true);
		if(removeFD){
			asset.getFaultdomain().getMetadata().setComments(comment);
			asset.getFaultdomain().set("", true);
		}
		if (Validator.isRack(target)){
		    asset.getHealth().getMetadata().setComments(comment);
	        asset.getHealth().set("", true);
	        asset.getHealthstatus().getMetadata().setComments(comment);
	        asset.getHealthstatus().set("", true);
		}
		removeSkuRelationships(asset);
		removeNodeLomRelationship(asset);
		removeInterfacesRelationship(asset);
	}

	public void registerAssetUpdateWiri(String assetid, 
			Map<String, String> attributes) throws Exception {
		IAssetOdb asset = (IAssetOdb)m_factory.getOdbObject(
				IAssetOdb.class, assetid, InstantiationPolicy.ObjectWithAttributes);
		final String comment = getComment("Register asset model");
		
		if (StringUtils.isNotBlank(attributes.get(StateConstants.MEMORY))) {
			asset.getMemory().getMetadata().setComments(comment);
			asset.getMemory().set(attributes.get(StateConstants.MEMORY), true);
		}
		if (StringUtils.isNotBlank(attributes.get(StateConstants.SERIAL))) {
			asset.getSerial().getMetadata().setComments(comment);
			asset.getSerial().set(attributes.get(StateConstants.SERIAL), true);
		}
		if (StringUtils.isNotBlank(attributes.get(StateConstants.MANUFACTURER))) {
			asset.getManufacturer().getMetadata().setComments(comment);
			asset.getManufacturer().set(attributes.get(StateConstants.MANUFACTURER), true);
		}
		if (StringUtils.isNotBlank(attributes.get(StateConstants.PRODUCT_NAME))) {
			asset.getProductName().getMetadata().setComments(comment);
			asset.getProductName().set(attributes.get(StateConstants.PRODUCT_NAME), true);
		}
		if (StringUtils.isNotBlank(attributes.get(StateConstants.TAG))) {
			asset.getTag().getMetadata().setComments(comment);
			asset.getTag().set(attributes.get(StateConstants.TAG), true);
		}
		if (StringUtils.isNotBlank(attributes.get("biosdetails"))) {
			asset.getBios().getMetadata().setComments(comment);
			asset.getBios().set(attributes.get("biosdetails"), true);
		}
		if (StringUtils.isNotBlank(attributes.get("bmcdetails"))) {
			asset.getBmc().getMetadata().setComments(comment);
			asset.getBmc().set(attributes.get("bmcdetails"), true);
		}
		if (StringUtils.isNotBlank(attributes.get("diskdetails"))) {
			asset.getDisks().getMetadata().setComments(comment);
			asset.getDisks().set(attributes.get("diskdetails"), true);
		}
		if (StringUtils.isNotBlank(attributes.get("rootdiskwwn"))) {
			asset.getRootdiskwwn().getMetadata().setComments(comment);
			asset.getRootdiskwwn().set(attributes.get("rootdiskwwn"), true);
		}
		if (StringUtils.isNotBlank(attributes.get("rootdiskserialnumber"))) {
			asset.getRootdiskserialnumber().getMetadata().setComments(comment);
			asset.getRootdiskserialnumber().set(attributes.get("rootdiskserialnumber"), true);
		}
		if (StringUtils.isNotBlank(attributes.get("raidcontrollers"))) {
			asset.getRaidControllers().getMetadata().setComments(comment);
			asset.getRaidControllers().set(attributes.get("raidcontrollers"), true);
		}
		if (StringUtils.isNotBlank(attributes.get("processors"))) {
			asset.getProcessors().getMetadata().setComments(comment);
			asset.getProcessors().set(attributes.get("processors"), true);
		}       
	}

	private void removeSkuRelationships(IAssetOdb assetOdb) throws Exception {
		if (assetOdb.getSKUConfigurationsAssetConfiguredTo() != null) {
			Collection<ISKUConfigurationOdb>  itr = assetOdb.getSKUConfigurationsAssetConfiguredTo().getAll();
			for (ISKUConfigurationOdb skuConfig : itr) {
				assetOdb.getSKUConfigurationsAssetConfiguredTo().remove(skuConfig, true);	
			}
		}

		if (assetOdb.getServerHWModelsAssetBelongsTo() != null) {
			Collection<IServerHWModelOdb> itr = assetOdb.getServerHWModelsAssetBelongsTo().getAll();
			for (IServerHWModelOdb hwModel : itr) {
				assetOdb.getServerHWModelsAssetBelongsTo().remove(hwModel,true);	
			}
		}
	}

	public void removeReservedResourcesRelationship(String assetid) throws Exception {
		IAssetOdb assetOdb = (IAssetOdb)m_factory.getOdbObject(
				IAssetOdb.class, assetid, InstantiationPolicy.ObjectWithAttributes);
		if (assetOdb.getReservedResourcessAssetBelongsTo() != null) {
			Collection<IReservedResourcesOdb>  itr = assetOdb.getReservedResourcessAssetBelongsTo().getAll();
			for (IReservedResourcesOdb reservedResource : itr) {
				assetOdb.getReservedResourcessAssetBelongsTo().remove(reservedResource,true);    
			}
		}      
	}


	public void registerAssetModel(final String assetid, final String eth0Mac, 
			final String spMac, final boolean hasNS) throws Exception {
		IAssetOdb asset = (IAssetOdb)m_factory.getOdbObject(
				IAssetOdb.class, assetid, InstantiationPolicy.ObjectWithAttributes);
		final String comment = getComment("Registering asset model");
        asset.getMaxcapacity().getMetadata().setComments(comment);
        asset.getMaxcapacity().set("1", true);
        asset.getReservedcapacity().getMetadata().setComments(comment);
        asset.getReservedcapacity().set("0", true); 
		if (hasNS) {
			asset.getUsedcapacity().getMetadata().setComments(comment);
			asset.getUsedcapacity().set("1", true);
		} else {
			asset.getUsedcapacity().getMetadata().setComments(comment);
			asset.getUsedcapacity().set("0", true);
		}

		asset.getEthmac().getMetadata().setComments(comment);
		asset.getEthmac().set(eth0Mac, true);
		asset.getMac().getMetadata().setComments(comment);
		asset.getMac().set(spMac, true);
	}

	public Map<String, String> getIPAddressOnAsset(String assetid)
	throws Exception {
		Map<String, String> ipAddressMap = new HashMap<String, String>();
		IAssetOdb assetOdb = (IAssetOdb)m_factory.getOdbObject(
				IAssetOdb.class, assetid, InstantiationPolicy.ObjectWithAttributes);

		// Find out the ipaddress for the main interface
		Collection<IServerNodeOdb> serverNodeOdbs = assetOdb
		.getServerNodesLogicalOnAsset().getAll();
		Collection<ILOMNodeOdb> nodeLoms = assetOdb
		.getLOMNodesAssetManagedVia().getAll();
		String nsIPAddress = null;
		String nsFqdn = null;
		if (serverNodeOdbs.size() == 1) {
			nsIPAddress = serverNodeOdbs.iterator().next().getMOName();
			nsFqdn = serverNodeOdbs.iterator().next().getFqdnAsString();
		} else {
			//If there are multiple node servers, derive the right one using nodelom
			for (IServerNodeOdb serverOdb : serverNodeOdbs) {
				String fqdn = serverOdb.getFqdnAsString();
				String hostName = null;
				if (StringUtils.isNotBlank(fqdn)) {
					int index = fqdn.indexOf(".");
					if (index > 0) {
						hostName = fqdn.substring(0, index);
					}
				}

				for (ILOMNodeOdb nodeLom : nodeLoms) {
					if (nodeLom.getFqdnAsString() != null
							&& nodeLom.getFqdnAsString().contains(hostName)) {
						nsIPAddress = serverOdb.getMOName();
						nsFqdn = serverOdb.getFqdnAsString();
						break;
					}
				}
				if (nsIPAddress != null && nsFqdn != null) {
					break;
				}

			}
		}
		if (StringUtils.isNotBlank(nsIPAddress)) {
			ipAddressMap.put("1", nsIPAddress);
		}

		if (StringUtils.isNotBlank(nsFqdn)) {
			// Find out the ipaddresses for other interfaces
			for (int i = 2; i < 6; i++) {
				int firstDotIndex = nsFqdn.indexOf(".");
				int nsFqdnLength = nsFqdn.length();
				String fqdn = nsFqdn.substring(0, firstDotIndex) + "-"
				+ String.valueOf(i)
				+ nsFqdn.substring(firstDotIndex, nsFqdnLength);
				if (StringUtils.isBlank(fqdn)) {
					continue;
				}
				IFQDNOdb fqdnOdb = null;
				try{
					fqdnOdb = (IFQDNOdb)m_factory.getOdbObject(IFQDNOdb.class,
							fqdn, InstantiationPolicy.ObjectWithAttributesRelations);
				} catch(Exception e){
					LOG.INFO(this, "Failure finding FQDN object for fqdn: " + fqdn + " " + e.getMessage());
				}
				if (fqdnOdb == null) {
					continue;
				}
				String ipAddress = null;
				if (fqdnOdb.getNodesFQDNRefersTo() != null) {
					ipAddress = fqdnOdb.getNodesFQDNRefersTo().iterator()
					.next().getMOName();
				}
				if (ipAddress != null) {
					ipAddressMap.put(String.valueOf(i), ipAddress);
				}
			}
		}
		return ipAddressMap;
	}


	public void removeNodeLomRelationshipbyAssetMOName(String assetid) throws Exception{
		IAssetOdb asset = (IAssetOdb)m_factory.getOdbObject(
				IAssetOdb.class, assetid, InstantiationPolicy.ObjectWithAttributes);
		removeNodeLomRelationship(asset);
	}


	private void removeNodeLomRelationship(IAssetOdb assetOdb) throws Exception {
		String lomip = null;
		for (IManagedViaLinkOdb<IAssetOdb, ILOMNodeOdb> lnk : assetOdb
				.getLOMNodesAssetManagedVia().getAllLinks()) {
			ILOMNodeOdb nodeOdb = lnk.getTo();
			lomip = nodeOdb.getMOName();
			nodeOdb.getAssetsManagedViaLOMNode().remove(assetOdb, true); 	
		}
		if (StringUtils.isNotBlank(lomip)) {
			downgradeToNode(lomip); 
		}    
	}

	private void removeInterfacesRelationship(IAssetOdb assetOdb) throws Exception {
		for (IResidesInLinkOdb<IInterfaceOdb, IAssetOdb> lnk : assetOdb
				.getInterfacesResidesInAsset().getAllLinks()) {

			IInterfaceOdb interfaceOdb = lnk.getFrom();
			deleteInterface(interfaceOdb.getMOName());
		}
	}

	public void updateFQDNAttributeonNodeLom(String fqdn, String lomip) throws Exception{
		ILOMNodeOdb lomNode = (ILOMNodeOdb)m_factory.getOdbObject(ILOMNodeOdb.class,lomip, InstantiationPolicy.ObjectWithAttributes);
		lomNode.getFqdn().getMetadata().setComments(getComment("Updating lom FQDN"));
		lomNode.getFqdn().set(fqdn, true);

	}

	public void removeLomConfiguredOnInterfaceRelationship(String ip,String interf) throws Exception{
		m_factory.deleteOdbObject(OdbType.ODB_LINK_CONFIGUREDON, ip+"-ODB::Link::ConfiguredOn-"+interf);
	}

	public void addConfigurationRelationship(String serial, String hwmodel,
			String skuconfig, String assetid) throws Exception {
		IAssetOdb assetOdb = (IAssetOdb)m_factory.getOdbObject(
				IAssetOdb.class, assetid, InstantiationPolicy.ObjectWithAttributes);
		IServerHWModelOdb hwModelOdb = (IServerHWModelOdb)m_factory.getOdbObject(IServerHWModelOdb.class, 
				hwmodel, InstantiationPolicy.ObjectWithAttributes);
		if (assetOdb.getServerHWModelsAssetBelongsTo() != null) {
			boolean hasHwModel = false;
			for (IServerHWModelOdb model : assetOdb
					.getServerHWModelsAssetBelongsTo()) {
				if (model.getMOName().equalsIgnoreCase(hwmodel)) {
					hasHwModel = true;
					break;
				}
			}
			if (!hasHwModel) {
				assetOdb.getServerHWModelsAssetBelongsTo()
				.add(hwModelOdb, true);
			}

		}

		ISKUConfigurationOdb skuConfigOdb = (ISKUConfigurationOdb)m_factory.getOdbObject(ISKUConfigurationOdb.class, 
				skuconfig, InstantiationPolicy.ObjectWithAttributes);
		if (assetOdb.getSKUConfigurationsAssetConfiguredTo() != null) {
			boolean hasSkuConfig = false;
			for (ISKUConfigurationOdb model : assetOdb
					.getSKUConfigurationsAssetConfiguredTo()) {
				if (model.getMOName().equalsIgnoreCase(skuconfig)) {
					hasSkuConfig = true;
					break;
				}
			}
			if (!hasSkuConfig) {
				assetOdb.getSKUConfigurationsAssetConfiguredTo().add(
						skuConfigOdb, true);
			}
		} else {
			assetOdb.getSKUConfigurationsAssetConfiguredTo().add(skuConfigOdb,
					true);
		}        
	}

	public void createNonLinkedUpInterfaces(String assetid, JSONArray interfaces) 
	throws Exception {

		List<IInterfaceOdb> interfaceOdbList = getInterfacesByAsset(assetid);
		Map<String, IInterfaceOdb> odbInterfaceMap = new HashMap<String, IInterfaceOdb>();
		for (IInterfaceOdb interfaceOdb : interfaceOdbList) {
			odbInterfaceMap.put(interfaceOdb.getMOName(), interfaceOdb);
		}
		if (interfaces != null) {
			final String comment = getComment("_createNonLinkedUpInterfaces");
			for (int i=0; i< interfaces.size(); i++) {
				JSONObject assetinterface = interfaces.getJSONObject(i);
				IInterfaceOdb interfaceOdb = null;
				String ifName = assetinterface.getString(StateConstants.MAC).replaceAll(":", "")
				.toUpperCase();
				if (odbInterfaceMap.containsKey(ifName)) {
					// update the new attributes
					interfaceOdb = fetchOrCreateOdbInterface(ifName);
					if (assetinterface.containsKey(StateConstants.INTERFACE_SPEED)) {
						interfaceOdb.getIfSpeed().getMetadata().setComments(comment);
						interfaceOdb.getIfSpeed().set(assetinterface.getString(StateConstants.INTERFACE_SPEED),
								true);
					}
					if (assetinterface.containsKey(StateConstants.INTERFACE_LINK)) { // get if link
						interfaceOdb.getIflink().getMetadata().setComments(comment);
						interfaceOdb.getIflink().set(assetinterface.getString(StateConstants.INTERFACE_LINK), 
								true);
					}
					if (assetinterface.containsKey(StateConstants.INTERFACE_VERSION)) {
						interfaceOdb.getIfversion().getMetadata().setComments(comment);
						interfaceOdb.getIfversion().set(assetinterface.getString(StateConstants.INTERFACE_VERSION), 
								true);
					}
				} else {
					IAssetOdb assetOdb = (IAssetOdb)m_factory.getOdbObject(
							IAssetOdb.class, assetid, InstantiationPolicy.ObjectWithAttributes);
					interfaceOdb = fetchOrCreateOdbInterface(ifName);
					if (assetinterface.containsKey(StateConstants.INTERFACE_INDEX)) {
						interfaceOdb.getIfindex().getMetadata().setComments(comment);
						interfaceOdb.getIfdescr().getMetadata().setComments(comment);
					}
					if (InterfaceTags.sp.name().equalsIgnoreCase(
							assetinterface.getString(StateConstants.INTERFACE_INDEX))) {
						interfaceOdb.getIfindex().set("");
					} else {
						interfaceOdb.getIfindex().set(assetinterface.getString(StateConstants.INTERFACE_INDEX));
					}
					if (assetinterface.containsKey(StateConstants.MAC)) { // get if link
						interfaceOdb.getPhysaddress().getMetadata().setComments(comment);
						interfaceOdb.getPhysaddress().set(assetinterface.getString(StateConstants.MAC), 
								true);
					}
					if (assetinterface.containsKey(StateConstants.INTERFACE_SPEED)) {
						interfaceOdb.getIfSpeed().getMetadata().setComments(comment);
						interfaceOdb.getIfSpeed().set(assetinterface.getString(StateConstants.INTERFACE_SPEED),
								true);
					}
					if (assetinterface.containsKey(StateConstants.INTERFACE_LINK)) { // get if link
						interfaceOdb.getIflink().getMetadata().setComments(comment);
						interfaceOdb.getIflink().set(assetinterface.getString(StateConstants.INTERFACE_LINK), 
								true);
					}
					if (assetinterface.containsKey(StateConstants.INTERFACE_VERSION)) {
						interfaceOdb.getIfversion().getMetadata().setComments(comment);
						interfaceOdb.getIfversion().set(assetinterface.getString(StateConstants.INTERFACE_VERSION), 
								true);
					}
					updateInterfaceOdb(assetOdb, interfaceOdb);
				}
			}
		}       
	}

	public void updateInterfaceOdb(IAssetOdb assetOdb,
			IInterfaceOdb interfaceOdb) throws Exception {
		final String comment = getComment("_createNonLinkedUpInterfaces");
		boolean residesInAlreadyExists = false;
		if (assetOdb == null || interfaceOdb == null)
			throw new Exception();

		for (IResidesInLinkOdb<IInterfaceOdb, IAssetOdb> lnk : interfaceOdb
				.getAssetsInterfaceResidesIn().getAllLinks()) {
			if (lnk.getTo() != null
					&& lnk.getTo().getMOName().equals(assetOdb.getMOName())) {
				residesInAlreadyExists = true;
			}
		}
		// If not found already, add this relationship
		if (!residesInAlreadyExists) {
			getOdbPort().addRelationship(interfaceOdb.getMOName(), assetOdb.getMOName(),
					"ODB::Link::ResidesIn", comment);
		}
		m_factory.commitOdbObject(interfaceOdb); 
	}

	public List<IInterfaceOdb> getInterfacesByAsset(String assetid)
	throws Exception {
		List<IInterfaceOdb> interfaceList = new ArrayList<IInterfaceOdb>();
		IAssetOdb assetOdb = (IAssetOdb)m_factory.getOdbObject(
				IAssetOdb.class, assetid, InstantiationPolicy.ObjectWithAttributes);

		try {
			for (IResidesInLinkOdb<IInterfaceOdb, IAssetOdb> lnk : assetOdb
					.getInterfacesResidesInAsset().getAllLinks()) {
				interfaceList.add(lnk.getFrom());
			}
		} catch (Exception e) {
			//Why catch and throw again??
			throw e;
		}	
		return interfaceList;
	}

	public IInterfaceOdb fetchOrCreateOdbInterface(String interfaceMoName)
	throws Exception {
		IInterfaceOdb interfaceOdb = null;
		try {
			interfaceOdb = (IInterfaceOdb)m_factory.getOdbObject(IInterfaceOdb.class, 
					interfaceMoName, InstantiationPolicy.ObjectWithAttributes);
		} catch (ODBLookupException e) {
			interfaceOdb = (IInterfaceOdb)m_factory.createOdbObject(IInterfaceOdb.class, 
					interfaceMoName);
			m_factory.commitOdbObject(interfaceOdb);           
		}
		return interfaceOdb;
	}

	public void addReservedResource(String assetid, String rrName)
	throws Exception {
		IReservedResourcesOdb rrOdb = null;
		rrOdb = (IReservedResourcesOdb)m_factory.getOdbObject(IReservedResourcesOdb.class, 
				rrName, InstantiationPolicy.ObjectWithAttributes);
		if (rrOdb != null) {
			IAssetOdb assetOdb = (IAssetOdb)m_factory.getOdbObject(
					IAssetOdb.class, assetid, InstantiationPolicy.ObjectWithAttributes);
			assetOdb.getReservedResourcessAssetBelongsTo().add(rrOdb, true);
		}       
	}

	public void linkNodeServerToInterface(String ipAddress, String ifName) throws Exception{
		IServerNodeOdb nodeServerOdb = (IServerNodeOdb)m_factory.getOdbObject(
				IServerNodeOdb.class, ipAddress,
				InstantiationPolicy.ObjectWithAttributesRelations);
		IInterfaceOdb interfaceOdb = fetchOrCreateOdbInterface(ifName);
		if (interfaceOdb.getServerNodesInterfaceHostedOn().getAll() != null) {
			boolean foundNS = false;
			for (IServerNodeOdb odbObj : interfaceOdb.getServerNodesInterfaceHostedOn().getAll()) {
				if (ipAddress.equalsIgnoreCase(odbObj.getMOName())) {
					foundNS = true;
					break;
				}
			}
			if (!foundNS) {
				interfaceOdb.getServerNodesInterfaceHostedOn().add(nodeServerOdb, true);
			}
		} else {
			interfaceOdb.getServerNodesInterfaceHostedOn().add(nodeServerOdb,
					true);
		}       
	}

	public void linkNodeToInterface(String ipAddress, String ifName) throws Exception{

		INodeOdb nodeOdb = (INodeOdb)m_factory.getOdbObject(
				INodeOdb.class, ipAddress,
				InstantiationPolicy.ObjectWithAttributesRelations);
		IInterfaceOdb interfaceOdb = fetchOrCreateOdbInterface(ifName);
		if (interfaceOdb.getNodesConfiguredOnInterface().getAll() != null) {
			boolean foundNode = false;
			for (INodeOdb odbObj : interfaceOdb.getNodesConfiguredOnInterface()
					.getAll()) {
				if (ipAddress.equalsIgnoreCase(odbObj.getMOName())) {
					foundNode = true;
					break;
				}
			}
			if (!foundNode) {
				interfaceOdb.getNodesConfiguredOnInterface().add(nodeOdb, true);
			}
		} else {
			interfaceOdb.getNodesConfiguredOnInterface().add(nodeOdb, true);
		}
	}

	public String deriveBubble(String port) throws Exception {
		List<OdbSoapObject> odbSoapObjects = getOdbPort().getFromObjects(port.trim(), "ODB::Link::HostedOn", "ODB::Node::Device").getOdbSoapObject();
		OdbSoapObject o;
		if(odbSoapObjects == null || odbSoapObjects.size() == 0){
			LOG.ERROR(this, "No node device soap object for port: "+port);
			return null;
		} else {
			o = odbSoapObjects.get(0);
		}
		for (OdbSoapAttribute attr : o.getAttributes().getValue().getOdbSoapAttribute()) {
			if (attr.getName().getValue().equals(JobConstants.BUBBLE))
				return attr.getValue().getValue();
		}
		return null;
	}

	public String getSwitchForPort(String port) throws Exception {
		List<String> listString = getOdbPort().getFromObjectNames(port, "ODB::Link::HostedOn", "ODB::Node::Device").getString();
		String nodeDevice;
		if (listString == null || listString.size()==0) {
			LOG.ERROR(this, "No node device for port: "+port);
			return null;
		} else {
			nodeDevice = listString.get(0);
		}
		listString = getOdbPort().getFromObjectNames(nodeDevice, "ODB::Link::LogicalOn", "ODB::Asset").getString();
		if (listString == null || listString.size()==0) {
			LOG.ERROR(this, "No conn switch for node device: "+nodeDevice);
			return null;
		} else {
			return listString.get(0);
		}
	}

	public Set<String> getRackSwitches(String rackLocation) throws Exception {
		List<Entity> rackOb = new ODB().search("ODB::Rack", "", new String[] { "location", rackLocation });
		if(rackOb == null || rackOb.size() == 0){
			LOG.ERROR(this, "Rack not found in ODB for location: "+rackLocation);
			return null;
		}
		String rack = rackOb.get(0).getName();
		Set<String> switches = new HashSet<String>();
		List<Entity> assets = new ODB().getRelatedObjects(rack, Direction.to, "ODB::Link::ContainedIn", "ODB::Asset",
				"assettype", false);
		for (Entity asset : assets) {
			if (asset.contains("assettype") && asset.get("assettype").equals("Network Equipment")) {
				switches.add(asset.getName());
			}
		}
		return switches;
	}
	
	public Set<String> getConnectedRackSwitches(String rackLocation) throws Exception {
		List<Entity> rackOb = new ODB().search("ODB::Rack", "", new String[] { "location", rackLocation });
		if(rackOb == null || rackOb.size() == 0){
			LOG.ERROR(this, "Rack not found in ODB for location: "+rackLocation);
			return null;
		}
		String rack = rackOb.get(0).getName();
		Set<String> switches = new HashSet<String>();
		List<Entity> assets = new ODB().getRelatedObjects(rack, Direction.to, "ODB::Link::ContainedIn", "ODB::Asset",
				"assettype", false);
		for (Entity asset : assets) {
			if (asset.contains("assettype") && asset.get("assettype").equals("Network Equipment")) {
				try{
					List<Entity> nodeDevice = new ODB().getRelatedObjects(asset.getName(), Direction.to, "ODB::Link::LogicalOn", "ODB::Node::Device");
					if(nodeDevice != null && nodeDevice.size() ==1) {
						switches.add(asset.getName());
					}
				}catch(Exception e){
					LOG.INFO(this, "No node server for switch asset: "+asset.getName());
				}
				
			}
		}
		return switches;
	}

	public String getAssetLocation(String assetName) throws Exception {
		List<Entity> rackOb = new ODB().search("s", "d", new String[] { assetName, "print=locationcode" });
		if(rackOb == null || rackOb.size() == 0){
			LOG.ERROR(this, "Asset not found in ODB for id: "+assetName);
			return null;
		}
		return rackOb.get(0).get("locationcode");
	}

	public List<OdbSoapObject> getPorts(String nodeDevice) throws Exception {
		return getOdbPort().getToObjects(nodeDevice, OdbLinkType.ODB_LINK_HOSTEDON.getOdbTypeName(),
				OdbType.ODB_PORT.getOdbTypeName()).getOdbSoapObject();
	}

	public String getVlan(String nodePort) throws Exception {
		List<String> listString = getOdbPort()
		.getFromObjectNames(nodePort, OdbLinkType.ODB_LINK_CONFIGUREDON.getOdbTypeName(),
				OdbType.ODB_VLAN.getOdbTypeName()).getString();
		if (listString == null || listString.size() == 0) {
			LOG.ERROR(this, "No Vlan found for the nodeport: "+nodePort);
			return null;
		} else {
			return listString.get(0);
		}

	}

	public String getNodeDevice(String assetSwitch) throws Exception {

		List<String> listString = getOdbPort()
		.getToObjectNames(assetSwitch, OdbLinkType.ODB_LINK_LOGICALON.getOdbTypeName(),
				OdbType.ODB_NODE_DEVICE.getOdbTypeName()).getString();
		if (listString == null || listString.size() == 0) {
			LOG.ERROR(this, "No node device found for the switch: " + assetSwitch);
			return null;
		} else {
			return listString.get(0);
		}
	}
	
	public OdbSoapObject getNodeDeviceOdb(String assetswitch) throws Exception {
		List<OdbSoapObject> odbSoapObjects = getOdbPort().getToObjects(assetswitch.trim(), 
				"ODB::Link::LogicalOn", "ODB::Node::Device").getOdbSoapObject();
		OdbSoapObject o;
		if(odbSoapObjects == null || odbSoapObjects.size() == 0){
			LOG.ERROR(this, "No node device for switch: "+assetswitch);
			return null;
		} else {
			o = odbSoapObjects.get(0);
			return o;
		}
	}
	
	public String getNodeDeviceLabel(String assetswitch) throws Exception {
		OdbSoapObject o = getNodeDeviceOdb(assetswitch);
		if (o == null) {
			return null;
		}
		for (OdbSoapAttribute attr : o.getAttributes().getValue().getOdbSoapAttribute()) {
			if (StateConstants.LABEL.equals(attr.getName().getValue()))
				return attr.getValue().getValue();
		}
		return null;
	}
	
	public String getBubble(String assetswitch) throws Exception {
		OdbSoapObject o = getNodeDeviceOdb(assetswitch);
		if(o==null){
			return null;
		}
		for (OdbSoapAttribute attr : o.getAttributes().getValue().getOdbSoapAttribute()) {
			if (StateConstants.BUBBLE.equals(attr.getName().getValue()))
				return attr.getValue().getValue();
		}
		return null;
	}

	public EntityResult getAssetNameFromSerial(String serial) throws Exception {
		EntityResult r = new EntityResult();
		IAssetOdb assetOdb = null;
		if (serial == null || serial.length() <= 0) {
			return null;
		}
		Collection < IAssetOdb > assetOdbCollection;
		ODBCond queryCondition = new ODBCond(IAssetOdb.Attributes.Serial,
				ODBOP.eq, serial);
		assetOdbCollection = m_factory.searchObjects(IAssetOdb.class,
				InstantiationPolicy.ObjectOnly, queryCondition);
		if (assetOdbCollection == null) {
			return null;
		}
		if (assetOdbCollection != null && assetOdbCollection.size() > 0) {
			if (assetOdbCollection.size() > 1)
				throw new Exception(
						"Multiple assets are found for same serial " + serial);
			else {
				for (Iterator < IAssetOdb > iterator = assetOdbCollection
						.iterator(); iterator.hasNext();) {
					assetOdb = (IAssetOdb) iterator.next();

				}
			}
		}	
		Entity asset = new Entity(Entity.ODB_SERVICE, 
				"asset", assetOdb.getMOName());
		asset.set(StateConstants.LOCATIONCODE, assetOdb.getLocationcodeAsString());
		asset.set("serial", serial);
		r.setResult(asset);
		return r;
	}

	public EntityResult getRackNameByLocation(String rackLocation)
	throws ODBLookupException {
		EntityResult r = new EntityResult();
		IRackOdb rackOdb = null;
		if (rackLocation == null || rackLocation.length() <= 0) {
			return null;
		}
		Collection < IRackOdb > rackOdbCollection;
		ODBCond queryCondition = new ODBCond(IRackOdb.Attributes.Location,
				ODBOP.eq, rackLocation);
		try {
			rackOdbCollection = m_factory.searchObjects(IRackOdb.class, 
					InstantiationPolicy.ObjectOnly, queryCondition);
			if (rackOdbCollection == null) {
				return null;
			}
			if (rackOdbCollection != null && rackOdbCollection.size() > 0) {
				if (rackOdbCollection.size() > 1)
					new ODBLookupException(OdbErrorCode.InternalError);
				else {
					for (Iterator < IRackOdb > iterator = rackOdbCollection
							.iterator(); iterator.hasNext();) {
						rackOdb = (IRackOdb) iterator.next();

					}
				}
			}
		} catch (Exception e) {
			LOG.ERROR(OdbManager.class, e, e.getMessage());
			throw new ODBLookupException(OdbErrorCode.InternalError);
		}

		Entity rack = new Entity(Entity.ODB_SERVICE, 
				"rack", rackOdb.getMOName());
		rack.set(StateConstants.OWNER, rackOdb.getOwnerAsString());

		r.setResult(rack);
		return r;
	}

	public String getAssetFd(String assetName) throws Exception {
		IAssetOdb a = (IAssetOdb) m_factory.getOdbObject(IAssetOdb.class, assetName, InstantiationPolicy.ObjectWithAttributes);
		a.getHealthstatus().getMetadata();
		return a.getFaultdomain().getValueWithoutReload();
	}

	public String getAssetTag(String assetName) throws Exception {
		IAssetOdb a = (IAssetOdb) m_factory.getOdbObject(IAssetOdb.class, assetName, InstantiationPolicy.ObjectWithAttributes);
		a.getHealthstatus().getMetadata();
		return a.getTagAsString();
	}
	
	public Set<String> getAssetPorts(String assetName) throws Exception {
		Set<String> ports = new HashSet<String>();
		for (String iFace : getOdbPort().getToObjectNames(assetName, "ODB::Link::ResidesIn", "ODB::Interface").getString()) {
			String port = null;
			try {
				port = getOdbPort().getFromObjectNames(iFace, "ODB::Link::ConnectedTo", "ODB::Port").getString().get(0);
			} catch (IndexOutOfBoundsException ie) {
				//Ignore and move on to next interface
			}
			ports.add(port);
		}
		return ports;
	}

	public String getNodeServer(String asset) throws Exception {
		return getOdbPort()
		.getToObjectNames(asset, OdbLinkType.ODB_LINK_LOGICALON.getOdbTypeName(),
				OdbType.ODB_NODE_SERVER.getOdbTypeName()).getString().get(0);
	}
	
	public IServerSKUOdb getServersku(String serversku) {
	    IServerSKUOdb serverskuodb = null;
	    try {
	        serverskuodb = (IServerSKUOdb) m_factory.getOdbObject(IServerSKUOdb.class,
	            serversku, InstantiationPolicy.ObjectWithAttributes);
	    } catch (Exception e) {
	        LOG.DEBUG(this, "No ServerSKU found in ODB - " + serversku + e.getMessage());

	    }
	    return serverskuodb;
	}

	public IServerSKUOdb createServersku(String serversku) {

	    IServerSKUOdb serverskuodb = null;
	    try {
	        serverskuodb = (IServerSKUOdb) m_factory.createOdbObject(
	            IServerSKUOdb.class, serversku);
	        m_factory.commitOdbObject(serverskuodb);
	    } catch (Exception e) {
	        LOG.DEBUG(this, "Failed to create serversku - " + serversku + e.getMessage());
	    }

	    return serverskuodb;
	}

	public boolean createUpdateServerSku(Entity serversku, String action, String comments) {
	    try {
	        IServerSKUOdb serverskuObj = null;
	        if (action.equalsIgnoreCase("create")) {
	            serverskuObj = getServersku(serversku.getName());
	            if (serverskuObj != null) {
	                LOG.INFO(this, "trying to add duplicate serversku - " +
	                    serversku.getName());
	                return false;
	            } else {
	                serverskuObj = createServersku(serversku.getName());
	            }
	        } else {
	            serverskuObj = getServersku(serversku.getName());
	        }
	        if (serverskuObj != null) {
	            final String comment = getComment(comments);
	            if (serversku.contains(StateConstants.MEMORY_TOTAL)) {
	                serverskuObj.getMemorytotal().getMetadata().setComments(
	                    comment);
	                serverskuObj.getMemorytotal().set(serversku.get(StateConstants
	                        .MEMORY_TOTAL),
	                    true);
	            }
	            if (serversku.contains(StateConstants.NIC_COUNT)) {
	                serverskuObj.getNiccount().getMetadata().setComments(comment);
	                serverskuObj.getNiccount().set(serversku.get(StateConstants.NIC_COUNT),
	                    true);
	            }
	            if (serversku.contains(StateConstants.PHYSICAL_PROCESSOR_COUNT)) {
	                serverskuObj.getPhyprocessorcount().getMetadata().setComments(
	                    comment);
	                serverskuObj.getPhyprocessorcount().set(serversku.get(
	                    StateConstants.PHYSICAL_PROCESSOR_COUNT), true);
	            }
	            if (serversku.contains(StateConstants.PHYSICAL_DISCS_COUNT)) {
	                serverskuObj.getPhysicaldiskscount().getMetadata().setComments(
	                    comment);
	                serverskuObj.getPhysicaldiskscount().set(serversku.get(
	                    StateConstants.PHYSICAL_DISCS_COUNT), true);
	            }
	            if (serversku.contains(StateConstants.PROCESSOR_COUNT)) {
	                serverskuObj.getProcessorcount().getMetadata().setComments(
	                    comment);
	                serverskuObj.getProcessorcount().set(serversku.get(
	                        StateConstants.PROCESSOR_COUNT),
	                    true);
	            }
	        } else {
	            return false;
	        }
	    } catch (Exception e) {
	        LOG.DEBUG(this, "Failed to create or update serversku - " + serversku.getName() +
	            e.getMessage());
	        return false;
	    }
	    return true;
	}

	 //Internal purpose only - mainly testing
	public void deleteServerSku(String serversku) throws Exception {
	    m_factory.deleteOdbObject(OdbType.ODB_SKU_SERVER, serversku);
	}

	public IServerHWModelOdb createServerhwmodel(String serverhwmodel) {
	    IServerHWModelOdb serverhwmodelodb = null;
	    try {
	        serverhwmodelodb = (IServerHWModelOdb) m_factory.createOdbObject(
	            IServerHWModelOdb.class, serverhwmodel);
	        m_factory.commitOdbObject(serverhwmodelodb);
	    } catch (Exception e) {;
	        LOG.DEBUG(this, "Failed to createserverhwmodel - " + serverhwmodel);
	    }

	    return serverhwmodelodb;
	}
	public IServerHWModelOdb getServerhwmodel(String serverhwmodel) {
	    IServerHWModelOdb serverhwmodelodb = null;
	    try {
	        serverhwmodelodb = (IServerHWModelOdb) m_factory.getOdbObject(
	            IServerHWModelOdb.class,
	            serverhwmodel, InstantiationPolicy.ObjectWithAttributes);
	    } catch (Exception e) {
	        LOG.DEBUG(this, "Failed to get serverhwmodel - " + serverhwmodel);
	    }
	    return serverhwmodelodb;
	}

	public boolean createUpdateServerhwmodel(Entity serverhwmodel, String action, String comments) {
	    try {
	        IServerHWModelOdb serverhwmodelObj = null;
	        if (action.equalsIgnoreCase("create")) {
	            serverhwmodelObj = getServerhwmodel(serverhwmodel.getName());
	            if (serverhwmodelObj != null) {
	                LOG.INFO(this, "trying to add duplicate serverhwmodel - " +
	                    serverhwmodel.getName());
	                return false;
	            } else {
	                serverhwmodelObj = createServerhwmodel(serverhwmodel.getName());
	            }
	        } else {
	            serverhwmodelObj = getServerhwmodel(serverhwmodel.getName());
	        }
	        if (serverhwmodelObj != null) {
	        	final String comment = getComment(comments);
	            if (serverhwmodel.contains(StateConstants.LOGICAL_DISC_COUNT)) {
	                serverhwmodelObj.getLogicaldiskCount().getMetadata().setComments(
	                    comment);
	                serverhwmodelObj.getLogicaldiskCount().set(serverhwmodel.get(
	                    StateConstants.LOGICAL_DISC_COUNT), true);
	            }
	            if (serverhwmodel.contains(StateConstants.MANUFACTURER)) {
	                serverhwmodelObj.getManufacturer().getMetadata().setComments(
	                    comment);
	                serverhwmodelObj.getManufacturer().set(serverhwmodel.get(
	                    StateConstants.MANUFACTURER), true);
	            }
	            if (serverhwmodel.contains(StateConstants.META_DISC_COUNT)) {
	                serverhwmodelObj.getMetadiskcount().getMetadata().setComments(
	                    comment);
	                serverhwmodelObj.getMetadiskcount().set(serverhwmodel.get(
	                    StateConstants.META_DISC_COUNT), true);
	            }
	            if (serverhwmodel.contains(StateConstants.NIC_SPEEDS)) {
	                serverhwmodelObj.getNicspeeds().getMetadata().setComments(
	                    comment);
	                serverhwmodelObj.getNicspeeds().set(serverhwmodel.get(
	                    StateConstants.NIC_SPEEDS), true);
	            }
	            if (serverhwmodel.contains(StateConstants.PROCESSORS)) {
	                serverhwmodelObj.getProcessors().getMetadata().setComments(
	                    comment);
	                serverhwmodelObj.getProcessors().set(serverhwmodel.get(
	                    StateConstants.PROCESSORS), true);
	            }
	            if (serverhwmodel.contains(StateConstants.PRODUCT_NAME)) {
	                serverhwmodelObj.getProductname().getMetadata().setComments(
	                    comment);
	                serverhwmodelObj.getProductname().set(serverhwmodel.get(
	                    StateConstants.PRODUCT_NAME), true);
	            }
	            if (serverhwmodel.contains(StateConstants.RAID_CTRL_COUNT)) {
	                serverhwmodelObj.getRaidctrlcount().getMetadata().setComments(
	                    comment);
	                serverhwmodelObj.getRaidctrlcount().set(serverhwmodel.get(
	                    StateConstants.RAID_CTRL_COUNT), true);
	            }
	            if (serverhwmodel.contains(StateConstants.RAID_CTRL_DEVICE)) {
	                serverhwmodelObj.getRaidctrldevice().getMetadata().setComments(
	                    comment);
	                serverhwmodelObj.getRaidctrldevice().set(serverhwmodel.get(
	                    StateConstants.RAID_CTRL_DEVICE), true);
	            }
	        } else {
	            return false;
	        }
	    } catch (Exception e) {
	        LOG.DEBUG(this, "Failed to create or update Serverhwmodel - " +
	            serverhwmodel.getName() + e.getMessage());
	        return false;
	    }
	    return true;
	}
	 //Internal purpose only - mainly testing 
	public void deleteServerhwmodel(String serverhwmodel) throws Exception {
	    m_factory.deleteOdbObject(OdbType.ODB_HWMODEL_SERVER, serverhwmodel);
	}

	public ISKUConfigurationOdb getSkuconfiguration(String skuconfiguration) {
	    ISKUConfigurationOdb skuconfigurationodb = null;
	    try {
	        skuconfigurationodb = (ISKUConfigurationOdb) m_factory.getOdbObject(
	            ISKUConfigurationOdb.class,
	            skuconfiguration, InstantiationPolicy.ObjectWithAttributes);
	    } catch (ODBLookupException e) {
	        LOG.DEBUG(this, "No ServerSKU found in ODB - " + skuconfiguration +
	            e.getMessage());
	    }
	    return skuconfigurationodb;
	}

	public ISKUConfigurationOdb createSkuconfiguration(String skuconfiguration) {
	    ISKUConfigurationOdb skuconfigurationodb = null;
	    try {
	        skuconfigurationodb = (ISKUConfigurationOdb) m_factory.createOdbObject(
	            ISKUConfigurationOdb.class,
	            skuconfiguration);
	        m_factory.commitOdbObject(skuconfigurationodb);
	    } catch (Exception ex) {
	        LOG.DEBUG(this, "Failed to create new ServerSku in ODB - " +
	            skuconfiguration + ex.getMessage());
	    }
	    return skuconfigurationodb;
	}

	public boolean createUpdateSkuconfiguration(Entity skuconfiguration, String action,
			String comments) {
	    try {
	        ISKUConfigurationOdb skuconfigurationObj = null;
	        if (action.equalsIgnoreCase("create")) {
	            skuconfigurationObj = getSkuconfiguration(skuconfiguration.getName());
	            if (skuconfigurationObj != null) {
	                LOG.DEBUG(this, "Trying to duplicate skuconfiguration - " +
	                    skuconfiguration.getName());
	                return false;
	            } else {
	                skuconfigurationObj = createSkuconfiguration(skuconfiguration.getName());
	            }
	        } else {
	            skuconfigurationObj = getSkuconfiguration(skuconfiguration.getName());
	        }
	        if (skuconfigurationObj != null) {
	        	final String comment = getComment(comments);
	            if (skuconfiguration.contains(StateConstants.BIOS_VERSIONS)) {
	                skuconfigurationObj.getBiosversions().getMetadata().setComments(
	                    comment);
	                skuconfigurationObj.getBiosversions().set(skuconfiguration.get(
	                    StateConstants.BIOS_VERSIONS), true);
	            }
	            if (skuconfiguration.contains(StateConstants.BMC_VERSIONS)) {
	                skuconfigurationObj.getBmcversions().getMetadata().setComments(
	                    comment);
	                skuconfigurationObj.getBmcversions().set(skuconfiguration.get(
	                    StateConstants.BMC_VERSIONS), true);
	            }
	            if (skuconfiguration.contains(StateConstants.RAID_CTRL_RAIDLEVELS)) {
	                skuconfigurationObj.getRaidctrlraidlevels().getMetadata().setComments(
	                    comment);
	                skuconfigurationObj.getRaidctrlraidlevels().set(
	                    skuconfiguration
	                    .get(StateConstants.RAID_CTRL_RAIDLEVELS),
	                    true);
	            }
	            if (skuconfiguration.contains(StateConstants.RAID_CTRL_VERSIONS)) {
	                skuconfigurationObj.getRaidctrlversions().getMetadata().setComments(
	                    comment);
	                skuconfigurationObj.getRaidctrlversions().set(skuconfiguration
	                    .get(
	                        StateConstants.RAID_CTRL_VERSIONS),
	                    true);
	            }
	        } else {
	            return false;
	        }
	    } catch (Exception e) {
	        LOG.DEBUG(this, "Failed to createupdate skuconfiguration - " +
	            skuconfiguration.getName() + e.getMessage());
	        return false;
	    }
	    return true;
	}

	 //Internal purpose only - mainly testing 
	public void deleteSkuconfiguration(String skuconfiguration) throws Exception {
	    m_factory.deleteOdbObject(OdbType.ODB_CONFIGURATION_SKU, skuconfiguration);
	}

	public boolean addSkuconfigAndServerHWModelRelationship(String skuconfiguration,
	    String serverhwmodel) {
	    try {
	        ISKUConfigurationOdb skuconfigurationodb = getSkuconfiguration(
	            skuconfiguration);
	        IServerHWModelOdb serverhwmodelodb = getServerhwmodel(serverhwmodel);
	        if (skuconfigurationodb != null && serverhwmodelodb != null) {
	            skuconfigurationodb.getServerHWModelsSKUConfigurationSupportedBy()
	                .add(
	                    serverhwmodelodb, true);
	        }
	    } catch (Exception e) {
	        LOG.DEBUG(this,
	            "Error creating relationship between skuconfiguration - " +
	            skuconfiguration +
	            " and serverhwmodel - " + serverhwmodel + e.getMessage());
	        return false;
	    }
	    return true;
	}

	public boolean addServerHWModelAndServerSkuRelationship(String serverhwmodel,
	    String serversku) {
	    try {
	        IServerHWModelOdb serverhwmodelodb = getServerhwmodel(serverhwmodel);
	        IServerSKUOdb serverskuodb = getServersku(serversku);
	        if (serverhwmodelodb != null && serverskuodb != null) {
	            serverhwmodelodb.getServerSKUsServerHWModelSupports().add(
	                serverskuodb, true);
	        }
	    } catch (Exception e) {
	        LOG.DEBUG(this, "Error creating relationship between serverhwmodel - " +
	            serverhwmodel +
	            " and serversku - " + serversku + e.getMessage());
	        return false;
	    }
	    return true;
	}

	public boolean removeServerHWModelAndServerSkuRelationship(String serverhwmodel,
	    String serversku) {
	    try {
	        IServerHWModelOdb serverhwmodelodb = getServerhwmodel(serverhwmodel);
	        IServerSKUOdb serverskuodb = getServersku(serversku);
	        if (serverhwmodelodb != null && serverskuodb != null) {
	            serverhwmodelodb.getServerSKUsServerHWModelSupports().remove(
	                serverskuodb, true);
	        }
	    } catch (Exception e) {
	        LOG.DEBUG(this, "Error removing relationship between serverhwmodel - " +
	            serverhwmodel +
	            " and serversku - " + serversku + e.getMessage());
	        return false;
	    }
	    return true;
	}
	
	public boolean updatePortNodeDeviceRelationship(String port, String nodeDevice) {

		try {
			addRelationship("ODB::Link::HostedOn", port, nodeDevice, "relatePortNodeDevice");
			return true;
		} catch (Exception e) {
			LOG.ERROR(this, "Failed to rcreate port: "+port+" node device:"+nodeDevice);
		}
		return false;
	}
	
	public boolean createPortVlanRelationship(String port, String vlan) {
		try {
			addRelationship("ODB::Link::ConfiguredOn", port, vlan, "relatePortVlan");
			return true;
		} catch (Exception e) {
			LOG.ERROR(this, "Failed to create port: "+port+" vlan:"+vlan);
		}
		return false;
	}
}
