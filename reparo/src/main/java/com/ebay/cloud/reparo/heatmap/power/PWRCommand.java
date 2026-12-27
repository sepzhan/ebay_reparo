package com.ebay.cloud.reparo.heatmap.power;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.content.editor.StringUtils;

import java.util.List;

public enum PWRCommand {
    SDR_ENTITY("sdr entity 10"),
    SDR_TYPE("sdr type 0x03"),
    DCMI("dcmi power reading"),

        ;
    private String command;
    PWRCommand(String command){
        this.command = command;
    }

    public String getCommand(){
        return this.command;
    }

    public static class CommandMapper{

        public static List<String> SDR_ENTITY_SUPPORTED_SKU = PaasContext.getListByComma("pwr.sdr.entity.supported.sku");
        public static List<String> SDR_TYPE_SUPPORTED_SKU = PaasContext.getListByComma("pwr.sdr.type.supported.sku");
        public static List<String> DCMI_SUPPORTED_SKU = PaasContext.getListByComma("pwr.dcmi.supported.sku");

        public static List<String> DCMI_CHASSIS_SKU = PaasContext.getListByComma("pwr.dcmi.chassis.sku");
        public static List<String> SDR_ENTITY_CHASSIS_SKU = PaasContext.getListByComma("pwr.sdr.entity.chassis.sku");
        public static List<String> SDR_TYPE_CHASSIS_SKU = PaasContext.getListByComma("pwr.sdr.type.chassis.sku");

        public static List<String> SDR_ENTITY_BACKUP_SKU = PaasContext.getListByComma("pwr.sdr.entity.backup.sku");
        public static List<String> SDR_TYPE_BACKUP_SKU = PaasContext.getListByComma("pwr.sdr.type.backup.sku");


        public static PWRCommand getCommandBySku(String sku){
            for(String skuitem : DCMI_SUPPORTED_SKU){
                if(StringUtils.equalsIgnoreCase(skuitem.trim(),sku)){
                    return DCMI;
                }
            }
            for(String skuitem : SDR_ENTITY_SUPPORTED_SKU){
                if(StringUtils.equalsIgnoreCase(skuitem.trim(),sku)){
                    return SDR_ENTITY;
                }
            }
            for(String skuitem : SDR_TYPE_SUPPORTED_SKU){
                if(StringUtils.equalsIgnoreCase(skuitem.trim(),sku)){
                    return SDR_TYPE;
                }
            }

            return null;
        }

        public static boolean supportingChassisPowerReading(String sku, PWRCommand pwrCommand){
            List<String> skuList = null;
            switch (pwrCommand){
                case SDR_ENTITY:
                    skuList = SDR_ENTITY_CHASSIS_SKU;
                    break;
                case SDR_TYPE:
                    skuList = SDR_TYPE_CHASSIS_SKU;
                    break;
                case DCMI:
                    skuList = DCMI_CHASSIS_SKU;
                    break;

            }
            for(String skuitem : skuList){
                if(StringUtils.equalsIgnoreCase(skuitem.trim(),sku)){
                    return true;
                }
            }

            return false;

        }

        public static PWRCommand getBackupCommandBySku(String sku) {
            for(String skuitem : SDR_ENTITY_BACKUP_SKU){
                if(StringUtils.equalsIgnoreCase(skuitem.trim(),sku)){
                    return SDR_ENTITY;
                }
            }
            for(String skuitem : SDR_TYPE_BACKUP_SKU){
                if(StringUtils.equalsIgnoreCase(skuitem.trim(),sku)){
                    return SDR_TYPE;
                }
            }

            return null;
        }
    }


}

