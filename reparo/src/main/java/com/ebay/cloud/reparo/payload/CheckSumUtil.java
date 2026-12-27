package com.ebay.cloud.reparo.payload;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;

import java.util.zip.CRC32;
import java.util.zip.CheckedInputStream;


import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.util.ConverterUtils;

import com.ebay.cloud.reparo.util.LOG;


public class CheckSumUtil {

	
	public static String checkSum(String str){
		String crc = null;
		CheckedInputStream checkedInputStream = null;
		InputStream in = null;
		try {
			CRC32 crc32 = new CRC32();
			byte[] bytes = str.getBytes();
			in = new ByteArrayInputStream(bytes);
			checkedInputStream = new CheckedInputStream(in, crc32);
			while(checkedInputStream.read() != -1){
				
			}
			crc =  Long.toHexString(checkedInputStream.getChecksum().getValue());
			
		} catch (IOException e) {
			LOG.ERROR(CheckSumUtil.class, "check sum fail");
		}finally {
			if(null != in){
				try {
					in.close();
				} catch (IOException e) {
					// TODO Auto-generated catch block
					e.printStackTrace();
				}
			}
			if(null != checkedInputStream){
				try {
					checkedInputStream.close();
				} catch (IOException e) {
					// TODO Auto-generated catch block
					e.printStackTrace();
				}
			}
		}
		LOG.DEBUG(CheckSumUtil.class, "crc value:"+crc);
		return crc;
	}
	
	public static boolean isSameSku(String sku,String lastSku){
	    try {
	    	LOG.DEBUG(CheckSumUtil.class, "proceed sku consist validation");
	    	Entity skuEntity = ConverterUtils.convertYaml(sku, null).getSingle();
			Entity lastSkuEntity = ConverterUtils.convertYaml(lastSku, null).getSingle();
			
			if(skuEntity.getKeys().size() != lastSkuEntity.getKeys().size()){
				return false;
			}
			
			for(String key : skuEntity.getKeys()){
				if (lastSkuEntity.contains(key)) {
					if(!lastSkuEntity.get(key).equals(skuEntity.get(key))){
						LOG.DEBUG(CheckSumUtil.class, "key value not consist:"+key+",value:"+lastSkuEntity.get(key)+":"+skuEntity.get(key));
						return false;
					}
				}else{
					LOG.DEBUG(CheckSumUtil.class, "key not consist");
					return false;
				}
			}
			return true;
			
		} catch (Exception e) {
			LOG.DEBUG(CheckSumUtil.class, "validation fail");
		}
		
		return false;
	}
	
}
