package com.ebay.cloud.reparo.multisku;

public enum FactsEnum {

    //Network Interfaces
    Interface_count("nic_count"),
    Interface_keyword("nic%d"),
    Interface_macaddress("nic%d_macaddress"),
    Interface_speed("nic%d_speed"),
    Interface_device("nic%d_device"),
    Interface_link("nic%d_link"),
    Interface_ipaddress("nic%d_ipaddress"),
    Interface_bootIf("nic%d_bootif"),
    Interface_version("nic%d_version"),
    Interface_index("nic_index"),
    Interface_network("nic%d_network"),
    Interface_netmask("nic%d_netmask"),
    NIC_FLAPPING("nic_flapping"),

    //Manufacturer
    Manufacturer("manufacturer"),

    //SerialNumber
    SerialNumber("serialnumber"),

    //Memory
    Memory("memorytotal"),

    //Product Name
    ProductName("productname"),

    //Asset Tag
    AssetTag("asset_tag"),
    
    //UEFI mode
    Efi("efi"),

    //Disk Details
    Disk_count("disks_count"),
    Disk_keyword("disk%d"),
    Disk_raid_keyword("raidctrl1_pd"),
    Disk_size("disk%d_size"),
    Disk_firmware("disk%d_firmware"),
    Disk_serial("disk%d_serial"),
    Disk_id("disk%d_id"),
    Disk_model("disk%d_model"),
    Disk_type("disk%d_type"),
    Disk_vendor("disk%d_vendor"),
    Disk_device("disk%d_device"),



    //Metadisk Details
    MetaDisk_count("metadisk_count"),   
    MetaDisk_size("metadisk%d_size"),
    MetaDisk_keyword("metadisk%d"),
    MetaDisk_id("disk%d_id"),

    //BMC Version
    BMC_KEYWORD("bmc"),
    BMC_VERSION("bmc_version"),
    BMC_IPADDRESS("bmc_ipaddress"),
    BMC_MACADDRESS("bmc_macaddress"),
    BMC_USERS("bmc_users"),
    BMC_NETMASK("bmc_netmask"),


    //BIOS_version
    BIOS_KEYWORD("bios"),
    BIOS_VERSION("bios_version"),

    //GPU SKU details
    GPU_KEYWORD("nvidia_3d_controller"),
    GPU_COUNT("nvidia_3d_count"),
    GPU_DEVICE_ID("nvidia_3d_type"),

    //RAID contollers
    RAID_COUNT("raidctrl_count"),
    RAID_KEYWORD("raidctrl%d"),
    RAID_device("raidctrl%d_device"),
    RAID_version("raidctrl%d_version"),
    RAIDCTRL_PD_COUNT("raidctrl%d_pd_count"),
    RAIDCTRL_LD_COUNT("raidctrl%d_ld_count"),
    RAIDCTRL_RAID_LEVEL("raidctrl%d_ld%d_raidlevel"),

    

    //Processors
    PhysicalProcessor_count("physicalprocessorcount"),
    Processor_count("processorcount"),
    processor("processor%d"),
    
    //SPC
  	SPC_EP("spc_ep");

	

    String payloadKey;

    private FactsEnum(String key) {
      this.payloadKey = key;    
    }

    public String getKey() {
      return this.payloadKey;
    }

}
