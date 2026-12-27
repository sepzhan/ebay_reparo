package com.ebay.cloud.reparo.nova.phantom;

public class PhantomApiResponse {

    private String status;
    private PhantomResult result;
    private String uuid;
    private String start_time;
    private String parent_id;
    private String end_time;
    private PhantomTarget[] target;
    private PhantomApiResponse2[] children;
    private String user;

    public PhantomApiResponse() { }

	public String getStatus() {
		return status;
	}

	public void setStatus(String status) {
		this.status = status;
	}

	public PhantomResult getResult() {
		return result;
	}

	public void setResult(PhantomResult result) {
		this.result = result;
	}

	public String getUuid() {
		return uuid;
	}

	public void setUuid(String uuid) {
		this.uuid = uuid;
	}

	public String getStart_time() {
		return start_time;
	}

	public void setStart_time(String start_time) {
		this.start_time = start_time;
	}

	public String getParent_id() {
		return parent_id;
	}

	public void setParent_id(String parent_id) {
		this.parent_id = parent_id;
	}

	public String getEnd_time() {
		return end_time;
	}

	public void setEnd_time(String end_time) {
		this.end_time = end_time;
	}

	public PhantomTarget[] getTarget() {
		return target;
	}

	public void setTarget(PhantomTarget[] target) {
		this.target = target;
	}

	public void setChildren(PhantomApiResponse2[] children) {
		this.children = children;
	}

	public PhantomApiResponse2[] getChildren() {
		return children;
	}

	public String getUser() {
		return user;
	}

	public void setUser(String user) {
		this.user = user;
	}
   
}
