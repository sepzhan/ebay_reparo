package com.ebay.cloud.reparo.lifemanagement;

public class L1AutoTicketRule {

	private int id;
	private String fault_type;
	private String vendor_list;
	private String l1_subtype;
	private String keyword;
	private String nokeyword;

	private String sku_list;
	private int enabled;
	
	
	public L1AutoTicketRule() {
		super();		
	}
	
	
	public int getId() {
		return id;
	}



	public void setId(int id) {
		this.id = id;
	}


	
	


	public String getNokeyword() {
		return nokeyword;
	}


	public void setNokeyword(String nokeyword) {
		this.nokeyword = nokeyword;
	}


	public L1AutoTicketRule(String fault_type, String vendor_list, String l1_subtype, String keyword, String nokeyword, String sku_list,
			int enabled) {
		super();
		this.fault_type = fault_type;
		this.vendor_list = vendor_list;
		this.l1_subtype = l1_subtype;
		this.keyword = keyword;
		this.nokeyword = nokeyword;

		this.sku_list = sku_list;
		this.enabled = enabled;
	}







	@Override
	public String toString() {
		return "L1AutoTicketRule [id=" + id + ", fault_type=" + fault_type + ", vendor_list=" + vendor_list
				+ ", l1_subtype=" + l1_subtype + ", keyword=" + keyword + ", nokeyword=" + nokeyword + ", sku_list=" + sku_list + ", enabled="
				+ enabled + "]";
	}





	public String getFault_type() {
		return fault_type;
	}





	public void setFault_type(String fault_type) {
		this.fault_type = fault_type;
	}





	public String getVendor_list() {
		return vendor_list;
	}





	public void setVendor_list(String vendor_list) {
		this.vendor_list = vendor_list;
	}





	public String getL1_subtype() {
		return l1_subtype;
	}





	public void setL1_subtype(String l1_subtype) {
		this.l1_subtype = l1_subtype;
	}





	public String getKeyword() {
		return keyword;
	}





	public void setKeyword(String keyword) {
		this.keyword = keyword;
	}





	public String getSku_list() {
		return sku_list;
	}





	public void setSku_list(String sku_list) {
		this.sku_list = sku_list;
	}





	public int getEnabled() {
		return enabled;
	}





	public void setEnabled(int enabled) {
		this.enabled = enabled;
	}





	public String toInsertSQL(){
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("insert into reparo_auto_ticket_rule (fault_type,vendor_list,l1_subtype,keyword,nokeyword,sku_list,enabled) values (").
		append("'").append(fault_type).append("',").
		append("'").append(vendor_list).append("',").
		append("'").append(l1_subtype).append("',").
		append("'").append(keyword).append("',").	
		append("'").append(nokeyword).append("',").		
		append("'").append(sku_list).append("',").
		append(enabled).append(")");
		return stringBuilder.toString();
				
	}
	
	
}
