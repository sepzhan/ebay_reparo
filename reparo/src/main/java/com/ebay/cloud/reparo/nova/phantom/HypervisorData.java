package com.ebay.cloud.reparo.nova.phantom;

import org.apache.commons.lang3.StringUtils;

public class HypervisorData {

    private String[] errors;
    private String fqdn;
    private String cell;
    private boolean passed_all_tests;
    private String az;
    private HypervisorProperties properties;

    public HypervisorData() { }

	public String[] getErrors() {
		return errors;
	}
	
	public String expandErrors(String[] errorList) {
		StringBuilder builder = new StringBuilder();
		for (String error : errorList) {
			builder.append(error);
			builder.append(", ");
		}
		return StringUtils.substring(builder.toString(), 0, builder.toString().length()-2);
	}

	public void setErrors(String[] errors) {
		this.errors = errors;
	}

	public String getFqdn() {
		return fqdn;
	}

	public void setFqdn(String fqdn) {
		this.fqdn = fqdn;
	}

	public String getCell() {
		return cell;
	}

	public void setCell(String cell) {
		this.cell = cell;
	}

	public boolean isPassed_all_tests() {
		return passed_all_tests;
	}

	public void setPassed_all_tests(boolean passed_all_tests) {
		this.passed_all_tests = passed_all_tests;
	}

	public String getAz() {
		return az;
	}

	public void setAz(String az) {
		this.az = az;
	}

	public HypervisorProperties getProperties() {
		return properties;
	}

	public void setProperties(HypervisorProperties properties) {
		this.properties = properties;
	}

}
