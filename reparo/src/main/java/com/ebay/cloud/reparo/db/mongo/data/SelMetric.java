package com.ebay.cloud.reparo.db.mongo.data;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.mongodb.morphia.annotations.Entity;
import org.mongodb.morphia.annotations.Id;
import org.mongodb.morphia.annotations.Indexed;

import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;




@Entity("sel")
public class SelMetric extends com.ebay.cloud.reparo.api.data.Entity{

	public SelMetric(String service, String type, String name) {
		super(service, type, name);
	}
	
	public SelMetric(){
		super("sel", null, null);
	}
	
	private static final long serialVersionUID = -2484922403390031907L;
	
	
	@Id
	private String assetid;
	private String bmcFMVersion;
	private String selItems;
	
	
	@Indexed
	private Date latestItemDate;
	
	@Indexed
	private List<String> tags;

	public String getAssetid() {
		return assetid;
	}

	public void setAssetid(String assetid) {
		this.assetid = assetid;
	}

	public String getBmcFMVersion() {
		return bmcFMVersion;
	}

	public void setBmcFMVersion(String bmcFMVersion) {
		this.bmcFMVersion = bmcFMVersion;
	}

	public String getSelItems() {
		return selItems;
	}

	public void setSelItems(String selItems) {
		this.selItems = selItems;
	}

	public List<String> getTags() {
		return tags;
	}

	public void setTags(List<String> tags) {
		this.tags = tags;
	}

	public Date getLatestItemDate() {
		return latestItemDate;
	}

	public void setLatestItemDate(Date latestItemDate) {
		LOG.INFO(this, "last item date " + DateUtil.format(latestItemDate));
		this.latestItemDate = latestItemDate;
	}
	
	public boolean merge(SelMetric anotherSelMetric){
		if(null == anotherSelMetric) return false;
		Date anotherLatestDate = anotherSelMetric.getLatestItemDate();
		//deal with invalid sel item whose sel time is in the furture time,eg. 2045
		boolean forceupdate = false;
		if (anotherLatestDate.before(this.getLatestItemDate())) {
			if(anotherLatestDate.before(new Date(this.getLatestItemDate().getTime() - 365*3600*24*1000L))) {
				forceupdate = true;
			}
		}
		boolean needupdate = false;
		if((anotherSelMetric.getLatestItemDate()!=null && anotherLatestDate.after((new Date(this.getLatestItemDate().getTime()-3600*24*1000)))) || forceupdate){
			  
			needupdate = true;
			JsonParser jParser = new JsonParser();
			JsonArray items = jParser.parse(this.selItems).getAsJsonArray();
			JsonArray anotherItems =  jParser.parse(anotherSelMetric.getSelItems()).getAsJsonArray();
			SimpleDateFormat simpleDateFormat = new SimpleDateFormat("MM/dd/yyyy HH:mm:ss");
			Date newFirstItemDate = anotherSelMetric.getLatestItemDate();
			try{
				newFirstItemDate = simpleDateFormat.parse(anotherItems.get(0).getAsJsonObject().get("date").getAsString());
			}catch(Exception ignore){
				try{
					newFirstItemDate = simpleDateFormat.parse(anotherItems.get(1).getAsJsonObject().get("date").getAsString());
				}catch(Exception ignore2){
					try{
						newFirstItemDate = simpleDateFormat.parse(anotherItems.get(2).getAsJsonObject().get("date").getAsString());
					}catch(Exception ignore3){}
				}
			}
			int appendedCount = 0;
			
			
			for(int  i = items.size()-1 ; i >=0  ; i--){
				JsonObject item = items.get(i).getAsJsonObject();
				try {
					if(DateUtil.parse(item.get("date").getAsString()).before(newFirstItemDate)){
						anotherItems.add(item);
						appendedCount++;
						//needupdate = true;
					}
				}catch(Exception ignore) {}
			}
			
			List<String> otherTags = anotherSelMetric.getTags();
			if(null != otherTags && !otherTags.isEmpty()){
				if(null != tags && !tags.isEmpty()){
					if(!tags.containsAll(otherTags)){
						Set<String> unique = new HashSet<>(tags);
						unique.addAll(otherTags);
						this.setTags(new ArrayList<>(unique));
						//needupdate = true;
					}
				}else{
					this.setTags(otherTags);
					//needupdate = true;
				}
			}
			
			if(needupdate){
				JsonObject[] objects = new JsonObject[anotherItems.size()];
				for (int i = 0; i < objects.length; i++) {
				    objects[i] = anotherItems.get(i).getAsJsonObject();		    
				}
				
				Arrays.sort(
				    objects,
				    new Comparator<JsonObject>() {
				        @Override
				        public int compare(JsonObject o1, JsonObject o2) {
				        	SimpleDateFormat simpleDateFormat = new SimpleDateFormat("MM/dd/yyyy HH:mm:ss");
				        	String timestamp1 = o1.get("date").getAsString();
				        	String timestamp2 = o2.get("date").getAsString();
				        	try{
				        		Date time1 = simpleDateFormat.parse(timestamp1);
				        		Date time2 = simpleDateFormat.parse(timestamp2);
				        		return time1.compareTo(time2);
				        	}catch(Exception ignore){}
				            return timestamp1.compareTo(timestamp2);
				        }
				    });
				
				JsonArray selEntities = new JsonArray();
				for (JsonObject o : objects) {
					selEntities.add(o);
				}				
				if(selEntities.size()>0){
					JsonObject o = selEntities.get(selEntities.size()-1).getAsJsonObject();
		        	String timestamp = o.get("date").getAsString();
		        	Date time = null;
		        	try{
		        		time = simpleDateFormat.parse(timestamp);
		        	}catch(Exception ignore){}
		        	if(time!=null){
		        		this.setLatestItemDate(time);
		        	}else{
		        		this.setLatestItemDate(anotherLatestDate);
		        	}
				}
				this.setSelItems(selEntities.toString());
			}else{
				this.setSelItems(items.toString());
			}
			LOG.INFO(this, "appended "+appendedCount+" old sel entries for asset "+this.getAssetid());
		}
		return needupdate;
	}
}
