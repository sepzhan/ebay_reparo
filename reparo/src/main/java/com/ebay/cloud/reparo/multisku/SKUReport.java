package com.ebay.cloud.reparo.multisku;

import java.text.DateFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import com.ebay.cloud.reparo.util.*;
import org.apache.commons.lang3.StringUtils;
import org.jsoup.helper.Validate;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.FaultReport.FAULT;
import com.ebay.cloud.reparo.diagnostics.FaultReport.STATUS;
import com.ebay.cloud.reparo.diagnostics.MiniOS;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.multisku.validators.BIOSValidator;
import com.ebay.cloud.reparo.multisku.validators.BMCValidator;
import com.ebay.cloud.reparo.multisku.validators.GPUValidator;
import com.ebay.cloud.reparo.multisku.validators.HardwareModelValidator;
import com.ebay.cloud.reparo.multisku.validators.InterfaceSpeedValidator;
import com.ebay.cloud.reparo.multisku.validators.JbodRAIDValidator;
import com.ebay.cloud.reparo.multisku.validators.PayloadValidator;
import com.ebay.cloud.reparo.multisku.validators.ProcessorValidator;
import com.ebay.cloud.reparo.multisku.validators.RAIDValidator;
import com.ebay.cloud.reparo.multisku.validators.Validator;
import com.ebay.cloud.reparo.payload.DefaultPayloadPersist;
import com.ebay.cloud.reparo.payload.Foreman;
import com.ebay.cloud.reparo.payload.PayloadPersistService;
import com.ebay.cloud.reparo.payload.PayloadRecord;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;

/**
 * SKU Report
 */
public class SKUReport {
    
	private final String m_rackid;
    private final Entity m_asset;
    private final String m_serial;
    private StringBuffer m_fault;
    private List<FAULT> m_faults;
    private StringBuffer m_hwfault;
    private List<FAULT> m_hwfaults;    
    private Entity m_status;
    private StringBuffer m_details;   
    private String m_payload;
    private String m_skuname;
    
    public SKUReport(String rackid, Entity asset) {
        m_rackid = rackid;
        m_asset = asset;
        m_serial = m_asset.get(StateConstants.SERIAL);
        m_fault = new StringBuffer();
        m_hwfault = new StringBuffer();
        m_details = new StringBuffer();
        m_faults = new ArrayList<FAULT>();
        m_hwfaults = new ArrayList<FAULT>();
        m_status = new Entity(Entity.MULTISKU_SERVICE, "internal", asset.getName());
    }
    
    public SKUReport(String payload) {
        m_rackid = null;
        m_asset = null;        
        m_serial = null;
        m_fault = new StringBuffer();
        m_hwfault = new StringBuffer();
        m_details = new StringBuffer();
        m_faults = new ArrayList<FAULT>();
        m_hwfaults = new ArrayList<FAULT>();
        m_payload = payload;
        m_status = new Entity(Entity.MULTISKU_SERVICE, "internal", "");
    }
    
    public SKUReport(String payload, String skuName) {
        m_rackid = null;
        m_asset = null;        
        m_serial = null;
        m_skuname = skuName;
        m_fault = new StringBuffer();
        m_hwfault = new StringBuffer();
        m_details = new StringBuffer();
        m_faults = new ArrayList<FAULT>();
        m_hwfaults = new ArrayList<FAULT>();
        m_payload = payload;
        m_status = new Entity(Entity.MULTISKU_SERVICE, "internal", "");
    }

    public boolean run(String trigger) {
    	LOG.DEBUG(this, "SkuReport - begin of sku report");
        boolean overallstatus = true;
        final SKUReport report = this;
        long start = System.currentTimeMillis();
        boolean findSKU = false;

        if (StringUtils.isBlank(m_skuname) && (m_asset == null || !m_asset.contains(StateConstants.SKU))) {
            findSKU = true;
        }   
        
        try {
            EntityResult result = SKUManager.getInstance().loadSKUInfo(false);
            if (result == null) {
                LOG.ERROR(this, "Exception occured while retrieving sku ODB/CMS details");
                report.addFault(FaultReport.FAULT.CMS, 
                        "cms_failure", "Failed retrieving sku from CMS",
                        "Failed retrieving sku from CMS");
                return false;
            }
            Entity skuInfo = null;
            if (m_asset != null && !findSKU) {
                for (Entity sku : result.getResult()) {
                    if (m_asset.get(StateConstants.SKU).equalsIgnoreCase(sku.getName())) {
                        skuInfo = sku;
                        break;
                    }
                } 
                
                if (skuInfo == null) {
                    LOG.ERROR(this, "Did not find the asset sku in ODB/CMS");
                    report.addFault(FaultReport.FAULT.CMS, 
                            "cms_failure", "Failed to find asset sku in CMS",
                            "Failed to fins asset sku in CMS");
                    return false;
                }
            }
            
            if (StringUtils.isNotBlank(m_skuname)) {
                for (Entity sku : result.getResult()) {
                    if (m_skuname.equalsIgnoreCase(sku.getName())) {
                        skuInfo = sku;
                        break;
                    }
                } 
                
                if (skuInfo == null) {
                    LOG.ERROR(this, "Did not find the sku "+m_skuname+" in ODB/CMS");
                    report.addFault(FaultReport.FAULT.CMS, 
                            "cms_failure", "Failed to find sku "+m_skuname+" in CMS",
                            "Failed to fins asset sku in CMS");
                    return false;
                }
            }
     
            
            if (StringUtils.isBlank(m_payload)) {
            	LOG.DEBUG(this, "SkuReport - payload is blank, calling loadyamlpayload to get the payload from installsvc");
                m_payload = loadYamlPayload(report, null, trigger);
            }
           
            if (StringUtils.isBlank(m_payload)) {
                LOG.DEBUG(this, "YAML payload is empty");
                report.addFault(FaultReport.FAULT.PAYLOAD, 
                        "payload_failure", "payload is blank",
                        "payload is blank");
                return false;
            }
            
            Entity attributes = new Entity("validationattributes", "attributes", "validationattributes");
            Entity odbattributes = new Entity("odbattr", "odb", "odbattr");
            Entity payloadattributes = new Entity("payloadattr", "payload", "payloadattr");
            
            EntityResult yamlEntityResult = ConverterUtils.convertYaml(m_payload, m_asset !=  null ? m_asset.getName() : null);
            Validate.isTrue(yamlEntityResult.getTotalNum() == 1, "Invalid number of yaml entities");
            Entity yamlEntity = yamlEntityResult.getSingle();
            
            //hardware validations
            HardwareModelValidator hardwaremodelValidator = new HardwareModelValidator();
            STATUS hardwaremodel = hardwaremodelValidator.validate(report, yamlEntity, 
                    skuInfo, odbattributes, payloadattributes, m_status, true);
            m_status.set("hardwaremodel", hardwaremodel.toString());
            if (STATUS.DOWN.toString().equals(hardwaremodel.toString())) {
                overallstatus = false;
            }
            if (findSKU) {
                skuInfo = hardwaremodelValidator.getHardwareModel();
                LOG.INFO(this, m_asset + "SkuReport - matched skuname " + skuInfo);
            }
            
            if (skuInfo == null) {
                //if no sku found, retrieve the sku info from other asset in the same rack
                String racksku = retrieveSKUFromRack();
                if (StringUtils.isNotBlank(racksku)) {
                    for (Entity sku : result.getResult()) {
                        if (racksku.equalsIgnoreCase(sku.getName())) {
                            skuInfo = sku;
                            break;
                        }
                    } 
                    LOG.INFO(this, m_asset+" SkuReport - SKU match failure. Nearest sku found is "+ skuInfo.getName());
                    clearFault();
                    m_status.set("skuname", "Not Found - Nearest SKU Found is: "+ skuInfo.getName());
                    report.addFault(FaultReport.FAULT.PAYLOAD, 
                            "odb_failure", "SKU Match failure. Nearest SKU Found is: "+ skuInfo.getName(),
                            "No sku matched in the ODB/CMS for the yaml payload. Nearest SKU Found is: "+ skuInfo.getName());
                    hardwaremodelValidator = new HardwareModelValidator();
                    hardwaremodel = hardwaremodelValidator.validate(report, yamlEntity, 
                            skuInfo, odbattributes, payloadattributes, m_status, true);
                    m_status.set("hardwaremodel", hardwaremodel.toString());
                    validate(report, yamlEntity, skuInfo, odbattributes, payloadattributes, overallstatus);
                }  else {
                        m_status.set("skuname", "Not Found");
                        report.addFault(FaultReport.FAULT.PAYLOAD, 
                                "odb_failure", "SKU Match failure.",
                                "No sku matched in the ODB/CMS for the yaml payload"); 
                    
                }

                validateNicFlapping(yamlEntity);
                attributes.addChild("odb", odbattributes);
                attributes.addChild("payload", payloadattributes); 
                report.addAttributes(attributes);
               
                m_status.set("details", m_details.toString().trim());
                m_status.set("fault", m_fault.toString().trim());
                return false;
            }
            m_status.set("skuname", skuInfo.getName());
            if (!findSKU) {
                overallstatus = validate(report, yamlEntity, skuInfo, odbattributes, payloadattributes, overallstatus);
            }
            if (!validateNicFlapping(yamlEntity)) {
                overallstatus = false;
            }
            
            attributes.addChild("odb", odbattributes);
            attributes.addChild("payload", payloadattributes); 
            report.addAttributes(attributes);
        } catch (Exception e) {
            LOG.ERROR(this, "Exception occured while running sku report");
        }
                   
        m_status.set("details", m_details.toString().trim());
        m_status.set("fault", m_fault.toString().trim());
        long end = System.currentTimeMillis();
        m_status.set("_diagnosticTimeTaken", ((end - start) / 1000) + " seconds");
        return overallstatus;
    }

    boolean validateNicFlapping(Entity yamlEntity) {
        String key = FactsEnum.NIC_FLAPPING.getKey();
        String value = yamlEntity.contains(key) ? yamlEntity.get(key) : null;
        if (!Boolean.parseBoolean(StringUtils.trim(value))) {
            return true;
        }

        String details = "Payload fact nic_flapping is true.";
        String bootifDevice = getBootifDevice(yamlEntity);
        if (StringUtils.isNotBlank(bootifDevice)) {
            details = "Payload fact nic_flapping is true for device " + StringUtils.trim(bootifDevice) + ".";
        }
        addFault(FaultReport.FAULT.NIC,
                key,
                "NIC flapping reported by asset payload.",
                details);
        return false;
    }

    private String getBootifDevice(Entity yamlEntity) {
        String interfaceCount = yamlEntity.get(FactsEnum.Interface_count.getKey());
        if (StringUtils.isBlank(interfaceCount)) {
            return null;
        }

        try {
            for (int index = 1; index <= Integer.parseInt(interfaceCount); index++) {
                String bootif = yamlEntity.get(String.format(FactsEnum.Interface_bootIf.getKey(), index));
                if ("yes".equalsIgnoreCase(StringUtils.trim(bootif))
                        || Boolean.parseBoolean(StringUtils.trim(bootif))) {
                    return yamlEntity.get(String.format(FactsEnum.Interface_device.getKey(), index));
                }
            }
        } catch (NumberFormatException ex) {
            return null;
        }
        return null;
    }
    
    private boolean validate(SKUReport report, Entity yamlEntity, Entity skuInfo, Entity odbattributes,
            Entity payloadattributes, boolean overallstatus) {
        
    	LOG.INFO(SKUReport.class, "valid sku in skureport");
        //payload validations
        PayloadValidator payloadValidator = new PayloadValidator();
        STATUS payload = payloadValidator.validate(report, yamlEntity,
                skuInfo, odbattributes, payloadattributes, m_status, true);
        m_status.set("validatepayload", payload.toString());
        if (STATUS.DOWN.toString().equals(payload.toString())) {
            overallstatus = false;
            LOG.DEBUG(this, "Payload validation failed");
        }
        
        //processor validations
        ProcessorValidator processorValidator = new ProcessorValidator();
        STATUS processor = processorValidator.validate(report, yamlEntity,
                skuInfo, odbattributes, payloadattributes, m_status, true);
        m_status.set("processor", processor.toString());
        if (STATUS.DOWN.toString().equals(processor.toString())) {
            overallstatus = false;
            LOG.DEBUG(this, "Processor validation failed");
        }
        
        //interface validations
        InterfaceSpeedValidator interfaceSpeedValidator = new InterfaceSpeedValidator();
        STATUS validateInteraceSpeed = interfaceSpeedValidator.validate(report, yamlEntity, 
                skuInfo, odbattributes, payloadattributes, m_status, true);
        m_status.set("interfacespeed", validateInteraceSpeed.toString());
        if (STATUS.DOWN.toString().equals(validateInteraceSpeed.toString())) {
            overallstatus = false;
            LOG.DEBUG(this, "InterfaceSpeed validation failed");
        }
        
        //bios validations
        BIOSValidator biosValidator = new BIOSValidator();
        STATUS bios = biosValidator.validate(report, yamlEntity,
                skuInfo, odbattributes, payloadattributes, m_status, (true && !StringUtils.startsWithIgnoreCase(skuInfo.getName(), "HA")));
        m_status.set("bios", bios.toString());
        if (STATUS.DOWN.toString().equals(bios.toString())) {
            overallstatus = false;
            LOG.DEBUG(this, " BIOS validation failed");
        }
        
        //bmc validations
        BMCValidator bmcValidator = new BMCValidator();
        STATUS bmc = bmcValidator.validate(report, yamlEntity, 
                skuInfo, odbattributes, payloadattributes, m_status, (true && !StringUtils.startsWithIgnoreCase(skuInfo.getName(), "HA")));
        m_status.set("bmc", bmc.toString());
        if (STATUS.DOWN.toString().equals(bmc.toString())) {
            overallstatus = false;
            LOG.DEBUG(this, "BMC validation failed");
        }
        
        //raid validations
        Validator raidValidator ;
        if(JbodRAIDValidator.isJBODSku(skuInfo)){
        	LOG.DEBUG(SKUReport.class, "validate jbod sku:"+skuInfo.getName());
        	raidValidator = new JbodRAIDValidator();
        }else{
        	LOG.DEBUG(SKUReport.class, "validate normal sku:"+skuInfo.getName());
        	raidValidator = new RAIDValidator();
        }
        STATUS raid = raidValidator.validate(report, yamlEntity, 
                skuInfo, odbattributes, payloadattributes, m_status, (true && !StringUtils.startsWithIgnoreCase(skuInfo.getName(), "HA")));
        boolean ignoreRaidValidation = StringUtils.equalsIgnoreCase(skuInfo.getName(), "HA4G5-Dell-R730XD-CFG");
        if (ignoreRaidValidation) {
            raid = STATUS.OK;
            LOG.INFO(this, "Ignoring RAID validation result for SKU " + skuInfo.getName());
        }
        try {
    	        if(!ignoreRaidValidation && PaasContext.getBooleanProperty("enable.sku.storage.validate", false)){
	    		if(STATUS.OK.toString().equals(raid.toString()) && null != RAIDValidator.isSkuDiskComponentValidate(skuInfo)){
	        		LOG.INFO(this, "validate sku disk component for >>>" + skuInfo.getName());
	        		raid = RAIDValidator.differentiateSkuByDiskComponent(yamlEntity, skuInfo, RAIDValidator.isSkuDiskComponentValidate(skuInfo) , false, odbattributes, payloadattributes);	        		
             		if (STATUS.DOWN.toString().equals(raid.toString())) {    					
                        LOG.INFO(this, "DISK validation failed");
                        report.addFault(FaultReport.FAULT.RAID, 
                                "disk_failure", "total disk size mismatch",
                                "The total disk size by the payload mismatch with sku definition in cms. ");  
                    } 
	             }
	    	}
        }catch(Exception ignore) {}
        m_status.set("raid", raid.toString());
        if (STATUS.DOWN.toString().equals(raid.toString())) {
            overallstatus = false;
            LOG.DEBUG(this, "RAID validation failed");
        } 
        
        // gpu validate
        GPUValidator gpuValidator = new GPUValidator();
        STATUS gpu = gpuValidator.validate(report, yamlEntity, skuInfo, odbattributes, payloadattributes, payloadattributes, true);
        if (STATUS.DOWN.toString().equals(gpu.toString())) {
            overallstatus = false;
            LOG.DEBUG(this, "GPU validation failed");
        } 
        m_status.set("gpu", gpu.toString());
        
        return overallstatus;
    }

    private String retrieveSKUFromRack() {
        try {
            EntityResult assets = StateServer.getInstance().assets(m_rackid,
                    true, StateServer.SOURCE.DEFAULT); 
            for (Entity entity: assets.getResult()) {
                if (StringUtils.isNotBlank(entity.get(StateConstants.FAULTDOMAIN)) && 
                        "Healthy".equalsIgnoreCase(entity.get(StateConstants.HEALTHSTATUS))) {
                    Entity sku = StateServer.getInstance().skuOnAsset(entity.getName(), StateServer.SOURCE.DEFAULT);
                    if (sku != null) {
                        return sku.getName();
                    }  
                }
            }
            for (Entity entity: assets.getResult()) {
                Entity sku = StateServer.getInstance().skuOnAsset(entity.getName(), StateServer.SOURCE.DEFAULT);
                if (sku != null) {
                    return sku.getName();
                }                  
            }
        } catch (Exception e) {
            
        }
        
        return null;
    }

    public void setPayload(String payload) {
    	m_payload = payload;
    }
    
    public String getPayload() {
        return m_payload;
    }
    
    public Entity getAsset() {
        return m_asset;
    }
    
    public String getSerial() {
        return m_serial;
    }
    public Entity getStatus() {
        return m_status;
    }
    public void addStatus(String name, String status) {
        m_status.set(name, status);
    }
    public boolean hasStatus(String name) {
        return m_status.contains(name);
    }
    public String getStatus(String name) {
        return m_status.get(name);
    }

    public void addDetails(String details) {
        if (m_details.length() > 0) {
            m_details.append("\n");
        }
        m_details.append(details);
    }

    /*public static boolean isFault(String faultcode) {
        for (FAULT fault : FAULT.values()) {
            if (fault.toString().equals(faultcode)) {
                return true;
            }
        }
        return false;
    }*/

    public boolean hasFault() {
        return !(m_faults == null || m_faults.size() == 0);
    }
    public List<FAULT> getFaults() {
        return m_faults;
    }
    
    
    public boolean hasHardwareFault() {    	
        for (FAULT fault : m_faults) {        
            if(isHWFault(fault)){
            	return true;
            }
        }
        return false;
    }
    
    public boolean hasHardwareFaultSkipRaid() {    	
        for (FAULT fault : m_faults) {        
            if(isHWFault(fault) && fault!=FAULT.RAID){
            	return true;
            }
        }
        return false;
    }

    public boolean isHWFault(FAULT fault) {
        switch (fault) {
        	case DISK:
            case DISKFULL:
            case HARDWARE:
            case PERFORMANCE:
            case IPMI:
            case PXEBOOT:
            case SKU:
            case CPU:
            case GPU:
            case MEMORY:
            case FAN:
            case NIC:
            case MAINBOARD:
            case LOM:    
            case RAID:
            	return true;
        }
        return false;
    }
    
    public String getFault() {
        return m_fault.toString();
    }
    public String getHWFaultsDetails() {
    	return m_hwfault.toString();
    }
    public void addFault(FAULT fault, String faultname, String problem, String details) {
        // Fault already raised?  Avoid duplicate logging between MiniOS and Service
        if (m_faults.contains(fault) && (m_fault.indexOf(problem) >= 0)) {
            return;
        }
        
        if(isHWFault(fault)){
        	if (m_hwfault.length() > 0) {
                m_hwfault.append(' ');
            }
        	
        	m_hwfault.append(fault+"{"+details+"}");
        	if (!m_hwfaults.contains(fault)) {
                m_hwfaults.add(fault);
            }
        	
        }

        if (m_fault.length() > 0) {
            m_fault.append(' ');
        }
        m_fault.append(problem);
        if (!m_faults.contains(fault)) {
            m_faults.add(fault);
        }
        if (faultname != null) {
            String fdetails = getStatus(faultname);
            if (fdetails == null) {
                addStatus(faultname, (details == null ? problem : details));
            } else {
                addStatus(faultname, fdetails + " " + (details == null ? problem : details));
            }
        }
        if (details != null) {
            addDetails(details);
        }
    }
    
    public void clearFault() {
        m_fault.setLength(0);
        m_hwfault.setLength(0);
        m_details.setLength(0);
        m_faults.clear();
        m_hwfaults.clear();
        m_status.removeAll();
    }
    
    public void addAttributes(Entity e) {
        m_status.addChild("attributes", e);
    }
    
    public String loadYamlPayload(SKUReport report, JobContext ctx, String trigger) {
        String factsyaml = null;
        Calendar calendar2 = Calendar.getInstance();
        calendar2.add(Calendar.DAY_OF_YEAR, -PaasContext.getIntProperty("payload.latest.days", 1));
        if(StringUtils.isBlank(factsyaml) && PaasContext.getBooleanProperty("payload.persist.enable", false)){
        	StorageManager storageManager = StorageFactory.createStorageManager();
			PayloadPersistService persistService  = new DefaultPayloadPersist(storageManager);
			PayloadRecord payloadRecord = persistService.loadAssetLatestPayload(m_asset.getName());
			if(null != payloadRecord){
				Date createDate = new Date(payloadRecord.getCreateTime().getTime());
				if(createDate.after(calendar2.getTime())){
					factsyaml = payloadRecord.getPayload();
					LOG.INFO(SKUReport.class, "fresh payload found in reparo db>>"+m_asset);
				}
			}
        }
        
        if(StringUtils.isBlank(factsyaml) && PaasContext.getBooleanProperty("payload.foreman.enable", false)){

        	boolean needSkip = false;        	
        	if (ctx!=null && ctx.getJobId()!=null){
        		String jobName = JobUtil.getJobName(ctx.getJobId().toString());
        		String jobOwner = ctx.getJobStateData().getOwner();
        		if(trigger==null) {
        			trigger = jobName+"_"+jobOwner;
        		}
        		if ("RegisterAssetJob".equals(jobName) && "_FOREMAN_HOOKS".equals(jobOwner)){        			
        			needSkip = true;
        		}
        	}
        	if(!needSkip){
	        	LOG.INFO(SKUReport.class,"load payload from foreman for asset: "+m_asset.getName());        	
	        	Entity res =  Foreman.getPayloadFromSpc(report, null, m_rackid, m_asset.getName(), trigger);
	        	if (res != null) {
	        		factsyaml = res.get("payload");
	        	}
        	}
            
        }
        Calendar calendar = Calendar.getInstance();
        calendar.add(Calendar.DAY_OF_YEAR, -PaasContext.getIntProperty("payload.outofdate.days", 60));
        
        if(StringUtils.isBlank(factsyaml) && PaasContext.getBooleanProperty("payload.default.installsvc", false)){
        	
            MiniOS miniOs = new MiniOS(m_rackid, m_serial,
                    m_asset.get(StateConstants.CLASS_OF_SERVICE), 
                    false);
                String dir = miniOs.getLogDir(null, true); 
                if(StringUtils.isNotBlank(dir)){
                	String miniOsLastUpdated = MiniOS.formatLastReportDate(dir);
                	DateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
                    try {
						Date lastUpdateDate = dateFormat.parse(miniOsLastUpdated);
						
	                    if(lastUpdateDate.after(calendar.getTime())){
	                    	LOG.INFO(this, "load payload from installsvc for asset"+m_asset.getName()+",payload date is "+DateUtil.format(lastUpdateDate));
	                    	factsyaml = miniOs.processFactsYaml(report, dir);
		                	if (StringUtils.isNotBlank(factsyaml) /*|| (factsyaml!=null && StringUtils.containsIgnoreCase(factsyaml, "ERROR"))*/) {
		                		LOG.DEBUG(SKUReport.class, "successfully load payload from minios");
		                		String last_report = formatLastReportDate(dir);
		                		StorageManager storageManager = StorageFactory.createStorageManager();
		    					PayloadPersistService persistService = new DefaultPayloadPersist(storageManager);
		    					boolean result = persistService.persistPayload(new PayloadRecord(m_rackid,m_asset.getName(), factsyaml, last_report));
		    					LOG.DEBUG(Foreman.class, "persist payload  comes from minios,result:" + result);
		                    }
	                    }
	                	
					} catch (ParseException ignore) {
						
					}
                    
                }
        }
        if(StringUtils.isBlank(factsyaml) && PaasContext.getBooleanProperty("payload.persist.enable", false)){
        	StorageManager storageManager = StorageFactory.createStorageManager();
			PayloadPersistService persistService  = new DefaultPayloadPersist(storageManager);
			PayloadRecord payloadRecord = persistService.loadAssetLatestPayload(m_asset.getName());
			if(null != payloadRecord){
				Date createDate = new Date(payloadRecord.getCreateTime().getTime());
				
				if(createDate.after(calendar.getTime())){
					factsyaml = payloadRecord.getPayload();
					LOG.DEBUG(SKUReport.class, "payload found in reparo db.");
				}else{
					if(payloadRecord.getRack()!=null && payloadRecord.getRack().equalsIgnoreCase(m_rackid)){
						factsyaml = payloadRecord.getPayload();
						LOG.DEBUG(SKUReport.class, "old payload found in reparo db.");
					}
					report.addFault(FaultReport.FAULT.OLDPAYLOAD, "old_payload", "payload is an old one and may be obsolete", "payload is an old one and may be obsolete");
				}
			}else{
				LOG.DEBUG(SKUReport.class, "payload not found in reparo db.");
				
			}
        }
        
        if(StringUtils.isBlank(factsyaml)){
    		report.addFault(FaultReport.FAULT.PAYLOAD,
            "payload_failure", "facts.yaml not found.",
            "Facts.yaml file not found");

        }
        
        m_status.set("details", m_details.toString().trim());
        m_status.set("fault", m_fault.toString().trim());
        return factsyaml;    
    }


	private String formatLastReportDate(String dir){
        try {
        	LOG.DEBUG(SKUReport.class, "format last report date:"+dir);
            dir = dir.replace("/", "");
            String dateSplits[] = dir.split("-");
            String dateStr = "";
            for(int i = 0;i<dateSplits.length;i++){
                if(i<2){
                    dateStr+=dateSplits[i]+"-";
                }else if(i==2){
                    dateStr+=dateSplits[i]+" ";
                }else{
                    dateStr+=dateSplits[i]+":";
                }
            }
            dateStr+="00";
            LOG.DEBUG(SKUReport.class,"format result is:"+dateStr);
            return dateStr;
        } catch (Exception e) {
        	LOG.ERROR(SKUReport.class,"format date error"+e);
        }
        return null;
    }
}
