package com.ebay.cloud.reparo.lifemanagement;

public class L1AutoTicketAssignee {

	private String user_id;
	private float weight;
	private String region;
	private String ava_date;
	private String unava_date;
	private int enabled;
	private String function;
	
	
	





	public L1AutoTicketAssignee(String user_id, float weight, String region, String function, String ava_date, String unava_date, int enabled) {
		super();
		this.user_id = user_id;
		this.weight = weight;
		this.ava_date = ava_date;
		this.unava_date = unava_date;
		this.enabled = enabled;
		this.region = region;
		this.function = function;
	}

	public L1AutoTicketAssignee() {
		super();
		// TODO Auto-generated constructor stub
	}

	
	public String getRegion() {
		return region;
	}

	public void setRegion(String region) {
		this.region = region;
	}

	
	public String getFunction() {
		return function;
	}

	public void setFunction(String function) {
		this.function = function;
	}

	public String getUser_id() {
		return user_id;
	}

	public void setUser_id(String user_id) {
		this.user_id = user_id;
	}

	public float getWeight() {
		return weight;
	}

	public void setWeight(float weight) {
		this.weight = weight;
	}

	public String getAva_date() {
		return ava_date;
	}

	public void setAva_date(String ava_date) {
		this.ava_date = ava_date;
	}

	public String getUnava_date() {
		return unava_date;
	}

	public void setUnava_date(String unava_date) {
		this.unava_date = unava_date;
	}

	public int getEnabled() {
		return enabled;
	}

	public void setEnabled(int enabled) {
		this.enabled = enabled;
	}

	public String toInsertSQL(){
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("insert into reparo_auto_ticket_assignee (user_id, weight, region, `function`, ava_date, unava_date) values (").
		append("'").append(user_id).append("',").
		append("").append(weight).append(",").
		append("'").append(region).append("',").
		append("'").append(function).append("',").
		append("'").append(ava_date).append("',").
		append("'").append(unava_date).append("')");
		return stringBuilder.toString();
				
	}
	
	public String toUpdateSQL(){
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("update reparo_auto_ticket_assignee set weight=")
		.append(weight).append(", `function`='").append(function).append("', region='").append(region).append("', ava_date='").append(ava_date).append("', unava_date='")
		.append(unava_date).append("' where user_id='").append(user_id).append("'");
		return stringBuilder.toString();
				
	}
	
	public String toDeleteSQL(String userId){
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("delete from reparo_auto_ticket_assignee where user_id=").
		append("'").append(user_id).append("'");
		return stringBuilder.toString();
				
	}
	
	
}
