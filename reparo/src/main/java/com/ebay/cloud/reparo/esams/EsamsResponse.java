package com.ebay.cloud.reparo.esams;

public class EsamsResponse {
	public enum ERROR_TYPE {
		UNKNOWN, NONE, HTTP_ERROR, FAILED_TO_PARSE_RESPONSE, CHANNEL_NOT_FOUND, NOT_GRANTED_ACCESS_TO_CHANNEL, CHANNEL_WITH_REQUESTED_VERSION_NOT_FOUND
	};

	private String value;

	private ERROR_TYPE errorType = ERROR_TYPE.UNKNOWN;
	private String errorMessage;

	public EsamsResponse() {
	}

	public EsamsResponse(String value) {
		errorType = ERROR_TYPE.NONE;
		this.value = value;
	}

	public EsamsResponse(ERROR_TYPE errorType, String errorMessage) {
		this.errorType = errorType;
		this.errorMessage = errorMessage;
	}

	public String getValue() {
		return value;
	}

	public void setValue(String value) {
		this.value = value;
	}

	public ERROR_TYPE getErrorType() {
		return errorType;
	}

	public void setErrorType(ERROR_TYPE errorType) {
		this.errorType = errorType;
	}

	public String getErrorMessage() {
		return errorMessage;
	}

	public void setErrorMessage(String errorMessage) {
		this.errorMessage = errorMessage;
	}

}
