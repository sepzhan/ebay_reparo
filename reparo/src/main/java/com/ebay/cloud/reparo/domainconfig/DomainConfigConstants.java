package com.ebay.cloud.reparo.domainconfig;

public class DomainConfigConstants {
	public static enum DOMAIN{
		DEFAULT("_Default"),ZOOM("Zoom"),TESS("Tess"), HADOOP("Hadoop"),CASSINI("Cassini"),CAL("Cal"),STRATUSESX("StratusESX"), C3HV("C3HV");
		private String name;        
        private DOMAIN(String name) {
            this.name = name;            
        }
        public String getName() {
            return name;
        }
        public void setName(String name) {
            this.name = name;
        }
	}
	
	
	public static final String BURNIN_DISK_SCRIPT = "burnin.disk.script";
	
	public static final String BURNIN_DISK_DURATION = "burnin.disk.duration";
	
	public static final String BURNIN_DISK_COVERAGE = "burnin.disk.coverage";
	public static final String REIMAGE_OSPROFILE = "reimage.osprofile";
	public static final String REIMAGE_NOTIFY_EMAIL = "notify.email";
	public static final String ONBOARDING_SUBNET_SIZE = "onboarding.subnet.size";
	public static final String BURNIN_DISK_ENABLED_HEALTHYASSET = "burnin.disk.enabled.healthyasset";
	public static final String PROVISION_SIMULATION_ENABLED = "provision.simulation.enabled";
	public static final String REMEDIATION_DELETE = "remediation.delete";
	public static final String HWVALIDATION_ENABLED_HEALTHYASSET = "hwvalidation.enabled.healthyasset";
	public static final String HWVALIDATION_PERCENTAGE = "hwvalidation.percentage";
	public static final String HWVALIDATION_ENABLED_REGISTERASSET = "hwvalidation.enabled.registerasset";
	public static final String FWUPGRADE_PERCENTAGE = "fwupgrade.percentage";
	public static final String FWUPGRADE_ENABLED_REGISTERASSET = "fwupgrade.enabled.registerasset";
	public static final String FWUPGRADE_ENABLED_HEALTHYASSET = "fwupgrade.enabled.healthyasset";
	
	public static final String BURNIN_DISK_ENABLED_REGISTERASSET = "burnin.disk.enabled.registerasset";
	
	public static final String BURNIN_DISK_REGISTERASSET_PERCENTAGE = "burnin.disk.registerasset.percentage";

    public static final String BURNIN_DISK_REGISTERASSET_COVERAGE = "burnin.disk.registerasset.coverage";
    public static final String BURNIN_DISK_HEALTHYASSET_COVERAGE = "burnin.disk.healthyasset.coverage";
    
    public static final String BURNIN_DISK_REGISTERASSET_DURATION = "burnin.disk.registerasset.duration";
    public static final String BURNIN_DISK_HEALTHYASSET_DURATION = "burnin.disk.healthyasset.duration";
}
