package com.ebay.cloud.reparo.heatmap.pipeline;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.heatmap.base.Alert;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.JsonObject;

public class EventAlert {
	
	private String target;
	
	private String alertType;
	
	private List<Alert> alerts = new ArrayList<>();;
	
	protected List<FaultyAlert> faultyAlerts = new ArrayList<>();;
	
	protected List<String> faultyAlertItems = new ArrayList<>();
	
	private boolean isFault = false;
	
	private String faultyMessage;
	
	private FAULTY_TYPE  fType = FAULTY_TYPE.CHASSIS_ERROR;
	
	/**
	 * attach object of event alert
	 */
	private Object attachment;
	
	public EventAlert(String target,String type,List<Alert> alerts){
		this.target = target;
		this.alertType = type;
		this.alerts = alerts;
	}
	
	public List<Alert> getAlerts(){
		return this.alerts;
	}
	
	public void setFault(boolean isFault){
		this.isFault = isFault;
	}
	
	public boolean isFault(){
		return this.isFault;
	}
	
	public String getFaultType(){
		if(isFault()){
			return fType.name();
		}
		return null;
	}
	
	public void setFaultyType(FAULTY_TYPE type){
		fType = type;
		setFault(true);
	}
	
	public String getTarget(){
		return this.target;
	}
	
	public String getAlertType(){
		return this.alertType;
	}
	
	
	public List<String> getFaultyAlertItems(){
		return faultyAlertItems;
	}
	
	public FaultyAlert getFaultyAlert(String alertName){
		if(null != faultyAlerts){
			for(FaultyAlert fAlert : faultyAlerts){
				if(StringUtils.equalsIgnoreCase(fAlert.getAlert().alertName(), alertName)){
					return fAlert;
				}
			}
		}
		return null;
	}
	public void setFaultyMessage(String message){
		
		this.faultyMessage = message;
	}
	
	public String getFaultyMessage(){
		
		return faultyMessage;
	}
	
	
	public void setAttachObject(Object attach){
		this.attachment = attach;
	}
	
	public Object getAttachObject(){
		return this.attachment;
	}
	
	
	public List<FaultyAlert> getFaultyAlerts(){
		return this.faultyAlerts;
	}
	
	public void addFaultAlert(Alert alert,String faultyMessage,FAULTY_TYPE faType){
		FaultyAlert faultyAlert = null;
		boolean exist = false;
		if(null != faultyAlerts){
			for(FaultyAlert fa : faultyAlerts){
				if(StringUtils.equalsIgnoreCase(alert.itemName(), fa.getAlert().itemName())){
					faultyAlert = fa;
					exist = true;
					break;
				}
			}
		}
		if(null == faultyAlert){
			faultyAlert = new FaultyAlert( alert);
		}
		faultyAlert.appendFaultMessage(faultyMessage);
		faultyAlert.addFaultyType(faType);
		
		if(null == faultyAlerts){
			faultyAlerts = new ArrayList<>();
		}
		if(!exist){
			faultyAlerts.add(faultyAlert);
		}
		setFault(true);
	}
	
	
	public enum FAULTY_TYPE{
		CHASSIS_ERROR,SENSOR_STATUS_ERROR,SEL_ERROR,LOM_ERROR,DISK_ERROR;
		
		public static FAULTY_TYPE parseFaulty(String fString){
			for(FAULTY_TYPE fType : FAULTY_TYPE.values()){
				if(StringUtils.equalsIgnoreCase(fString, fType.name()))
					return fType;
			}
			return null;
		}
	}
	public class FaultyAlert implements Comparable<FaultyAlert>{
		
		private Alert alert;
		private String faultyMessage;
		private List<FAULTY_TYPE> faultyTypes;
		
		private String createTime;
		private String processTime;
		private String status="Queued"; //Queued/Accepted/Declined
		

		
		
		public FaultyAlert(Alert alert){
			this.alert = alert;
			faultyTypes = new ArrayList<>();
		}
		
		public String getFaultyMessage(){
			return this.faultyMessage;
		}
		
		public String getFaultyType(){
			return this.alert.getType();
		}
		
		public String getFaultySubType(){
			return this.alert.itemName();
		}
		
		public void appendFaultMessage(String faultyMeg){
			if(StringUtils.isNotBlank(faultyMessage)){
				faultyMessage += " "+faultyMeg;
			}else{
				faultyMessage = faultyMeg;
			}
		}
		
		public void addFaultyType(FAULTY_TYPE type){
			if(!faultyTypes.contains(type)){
				faultyTypes.add(type);
			}
		}
	
		public String getFaultyTypes(){
			if(null != faultyTypes){
				List<String> types = new ArrayList<>();
				for(FAULTY_TYPE type : faultyTypes){
					types.add(type.name());
				}
				return StringUtils.join(types, ",");
			}
			return null;
		}
		
		
		public JsonObject toJsonObject(){
			JsonObject jsonAlert = new JsonObject();
			jsonAlert.addProperty("item", this.alert.itemName());
			jsonAlert.addProperty("faultyMessage", this.getFaultyMessage());
			jsonAlert.addProperty("createTime", this.getCreateTime());
			return jsonAlert;
		}
		
		public List<FAULTY_TYPE> getFaultyTypeList(){
			return faultyTypes;
		}
		public Alert getAlert(){
			return this.alert;
		}

		public String getCreateTime() {
			return createTime;
		}

		public void setCreateTime(String createTime) {
			this.createTime = createTime;
		}

		public String getProcessTime() {
			return processTime;
		}

		public void setProcessTime(String processTime) {
			this.processTime = processTime;
		}

		public String getStatus() {
			return status;
		}

		public void setStatus(String status) {
			this.status = status;
		}

		@Override
		public int compareTo(FaultyAlert o) {
			try {
				if(o instanceof FaultyAlert){
					Date cDate = DateUtil.parse(o.getCreateTime());
					Date dDate = DateUtil.parse(createTime);
					return dDate.after(cDate)?1:-1;
				}
			} catch (Exception e) {
				LOG.ERROR(this, e,"compare error");
			}
			
			return 0;
		}
		
	}
}
