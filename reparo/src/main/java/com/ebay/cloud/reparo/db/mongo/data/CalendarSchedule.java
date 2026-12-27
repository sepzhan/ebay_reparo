package com.ebay.cloud.reparo.db.mongo.data;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.TimeZone;

import org.bson.types.ObjectId;
import org.mongodb.morphia.annotations.Entity;
import org.mongodb.morphia.annotations.Id;
import org.mongodb.morphia.annotations.Indexed;

import net.sf.json.JSONObject;


@Entity("calendar")
public class CalendarSchedule extends com.ebay.cloud.reparo.api.data.Entity{
	
	private static final long serialVersionUID = -2484922403390031907L;
	public static final SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'");
	private Date createTime;	
	private Date updateTime;
	
	
	
	@Id
    private ObjectId _id;
	@Indexed
	private String id;
	@Indexed
	private String calendarId;
	private String title;
	@Indexed
	private Date start;
	@Indexed
	private Date end;
	@Indexed
	private String state;
	private String location;
	private String weight;

	
	@Indexed
	private String category;
	
	private String color;
	private String bgColor;
	private String dragBgColor;
	private String borderColor;
	
	private boolean isAllDay;
	private boolean isFocused;
	private boolean isPending;
	private boolean isVisible;
	private boolean isReadOnly;
	private boolean isPrivate;
	
	
	public CalendarSchedule(String service, String type, String name) {
		super(service, type, name);
	}
	
	public CalendarSchedule(JSONObject schedule){
		super("calendar", null, null);
		try {
			if(schedule!=null) {
				id=schedule.getString("id");
				calendarId=schedule.getString("calendarId");
				title=schedule.getString("title");
				sdf.setTimeZone(TimeZone.getTimeZone("GMT"));
				try {
					start=sdf.parse(schedule.getJSONObject("start").getString("_date"));
				}catch(Exception ignore) {}
				try {
					end=sdf.parse(schedule.getJSONObject("end").getString("_date"));
				}catch(Exception ignore) {}
				state=schedule.containsKey("state")?schedule.getString("state"):"";
				weight=schedule.containsKey("weight")?schedule.getString("weight"):"";
				location=schedule.containsKey("location")?schedule.getString("location"):"";
				category=schedule.containsKey("category")?schedule.getString("category"):"";
				color=schedule.containsKey("color")?schedule.getString("color"):"";
				bgColor=schedule.containsKey("bgColor")?schedule.getString("bgColor"):"";
				dragBgColor=schedule.containsKey("dragBgColor")?schedule.getString("dragBgColor"):"";
				borderColor=schedule.containsKey("borderColor")?schedule.getString("borderColor"):"";

				isAllDay=schedule.containsKey("isAllDay")?schedule.getBoolean("isAllDay"):true;
				isFocused=schedule.containsKey("isFocused")?schedule.getBoolean("isFocused"):false;
				isPending=schedule.containsKey("isPending")?schedule.getBoolean("isPending"):false;
				isVisible=schedule.containsKey("isVisible")?schedule.getBoolean("isVisible"):true;
				isReadOnly=schedule.containsKey("isReadOnly")?schedule.getBoolean("isReadOnly"):false;
				isPrivate=schedule.containsKey("isPrivate")?schedule.getBoolean("isPrivate"):false;

			}
		}catch(Exception ignore) {}
	}
	
	public CalendarSchedule(){
		super("calendar", null, null);
	}
	
	
	

	public Date getCreateTime() {
		return createTime;
	}

	public void setCreateTime(Date createTime) {
		this.createTime = createTime;
	}

	public Date getUpdateTime() {
		return updateTime;
	}

	public void setUpdateTime(Date updateTime) {
		this.updateTime = updateTime;
	}

	public String getId() {
		return id;
	}

	public void setId(String id) {
		this.id = id;
	}

	public String getCalendarId() {
		return calendarId;
	}

	public void setCalendarId(String calendarId) {
		this.calendarId = calendarId;
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
	}

	public Date getStart() {
		return start;
	}

	public void setStart(Date start) {
		this.start = start;
	}

	public Date getEnd() {
		return end;
	}

	public void setEnd(Date end) {
		this.end = end;
	}

	public String getState() {
		return state;
	}

	public void setState(String state) {
		this.state = state;
	}

	public String getLocation() {
		return location;
	}

	public void setLocation(String location) {
		this.location = location;
	}

	public String getCategory() {
		return category;
	}

	public void setCategory(String category) {
		this.category = category;
	}
	
	

	public String getWeight() {
		return weight;
	}

	public void setWeight(String weight) {
		this.weight = weight;
	}

	public boolean isAllDay() {
		return isAllDay;
	}

	public void setAllDay(boolean isAllDay) {
		this.isAllDay = isAllDay;
	}

	public boolean isFocused() {
		return isFocused;
	}

	public void setFocused(boolean isFocused) {
		this.isFocused = isFocused;
	}

	public boolean isPending() {
		return isPending;
	}

	public void setPending(boolean isPending) {
		this.isPending = isPending;
	}

	public boolean isVisible() {
		return isVisible;
	}

	public void setVisible(boolean isVisible) {
		this.isVisible = isVisible;
	}

	public boolean isReadOnly() {
		return isReadOnly;
	}

	public void setReadOnly(boolean isReadOnly) {
		this.isReadOnly = isReadOnly;
	}

	public boolean isPrivate() {
		return isPrivate;
	}

	public void setPrivate(boolean isPrivate) {
		this.isPrivate = isPrivate;
	}

	public ObjectId get_id() {
		return _id;
	}

	public void set_id(ObjectId _id) {
		this._id = _id;
	}

	public static long getSerialversionuid() {
		return serialVersionUID;
	}

	public String getColor() {
		return color;
	}

	public void setColor(String color) {
		this.color = color;
	}

	public String getBgColor() {
		return bgColor;
	}

	public void setBgColor(String bgColor) {
		this.bgColor = bgColor;
	}

	public String getDragBgColor() {
		return dragBgColor;
	}

	public void setDragBgColor(String dragBgColor) {
		this.dragBgColor = dragBgColor;
	}

	public String getBorderColor() {
		return borderColor;
	}

	public void setBorderColor(String borderColor) {
		this.borderColor = borderColor;
	}

	
	
	

	

	
	
	

}
