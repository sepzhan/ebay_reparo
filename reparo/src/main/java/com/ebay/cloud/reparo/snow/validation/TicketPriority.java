package com.ebay.cloud.reparo.snow.validation;

public enum TicketPriority {

	LOW("Low"),STANDARD("Standard"), HIGH("High"), URGENT("Urgent");
	
	private String value;
	
	private TicketPriority(String value) {
		this.value = value;
	}
	
	public String value() {
		return value;
	}

}
