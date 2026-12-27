package com.ebay.cloud.reparo.payload;

import java.sql.Timestamp;
import java.text.DateFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.quartz.core.SchedulerSignalerImpl;

import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;

/**
 * payload persist entity
 * @author lege
 *
 */
public class PayloadRecord {

	private String rack;
	private String assetid;
	private String payload;
	private String last_report;
	private Timestamp createTime;
	
	public PayloadRecord(){
		
	}
	public PayloadRecord(String rack,String assetid,String payload,String last_report){
		this.rack = rack;
		this.assetid = assetid;
		this.payload = payload;
		this.last_report = last_report;
	}
	public String getRack() {
		return rack;
	}
	public void setRack(String rack) {
		this.rack = rack;
	}
	public String getAssetid() {
		return assetid;
	}
	public void setAssetid(String assetid) {
		this.assetid = assetid;
	}
	public String getPayload() {
		return payload;
	}
	public void setPayload(String payload) {
		this.payload = payload;
	}
	
	public String getLastReport() {
		return last_report;
	}
	public void setLastReport(String last_report) {
		this.last_report = last_report;
	}
	public Timestamp getCreateTime() {
		return createTime;
	}
	public void setCreateTime(Timestamp createTime) {
		this.createTime = createTime;
	}
	
    public String getEthIp() {
        String ip = "";
        String re1 = ".*?ipaddress_.*?0: ";
        String ipreg = "((?:(?:25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)\\.){3}(?:25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?))(?![\\d])";
        Pattern pattern = Pattern.compile(re1 + ipreg, Pattern.DOTALL);
        Matcher m = pattern.matcher(payload);
        try {
            if (m.find()) {
                ip = m.group(1).trim();
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Error happens during parse ip address");
        }
        return ip;
    }
	
	@Override
	public boolean equals(Object obj) {
		if(obj instanceof PayloadRecord){
			PayloadRecord record = (PayloadRecord)obj;
			String pd = record.getPayload();
			boolean checkSumResult = CheckSumUtil.checkSum(pd).equals(CheckSumUtil.checkSum(payload));
			
			LOG.DEBUG(PayloadRecord.class, "checkSum:"+checkSumResult);
			if(record.getAssetid().equals(assetid) && (checkSumResult ||CheckSumUtil.isSameSku(pd, payload))){
				return true;
			}	
		}
		return super.equals(obj);
	}
	
	public boolean isLaterThan(PayloadRecord lastRecord){
		if(null == lastRecord) return true;
		String pattern = "yyyy-MM-dd HH:mm:ss";
		SimpleDateFormat simpleDateFormat = new SimpleDateFormat(pattern);
		try {
			Date reportDate = simpleDateFormat.parse(last_report);
			Date lastReportDate = simpleDateFormat.parse(lastRecord.getLastReport());
			LOG.DEBUG(PayloadRecord.class, "report date is"+reportDate+", last report date is "+lastReportDate);
			return reportDate.after(lastReportDate);
		} catch (Exception e) {
			LOG.DEBUG(PayloadRecord.class, "error:"+e);
		}
		
		return false;
	}
	public String toString(){
		return "[payload:"+payload+",reported:"+last_report+"]";
	}
	
}
