package com.ebay.cloud.reparo.agent.client;

import org.codehaus.jackson.map.annotate.JsonSerialize;

@JsonSerialize(include = JsonSerialize.Inclusion.NON_DEFAULT)
public class AgentState {
    public enum ERROR {
        UNKNOWN_ERROR(1),
        FILE_NOT_FOUND_ERROR(2),
        SERVICE_NOT_FOUND(101);

        private final int errorCode;

        ERROR(final int errorCode) {
            this.errorCode = errorCode;
        }

        public int getErrorCode() {
            return errorCode;
        }
    }


    private int progress;
    private String status;
    private Object result;
    private int error;
    private String errorMsg;

    @Override
    public String toString() {
        return "AgentState [progress=" + progress + ", status=" + status
                + ", result=" + result + ", error=" + error + ", errorMsg="
                + errorMsg + "]";
    }

    public void setProgress(final int progress) {
        this.progress = progress;
    }

    public int getProgress() {
        return progress;
    }

    public void setStatus(final String status) {
        this.status = status;
    }

    public String getStatus() {
        return status;
    }

    public void setResult(final Object result) {
        this.result = result;
    }

    public Object getResult() {
        return result;
    }

    public void setError(final int error) {
        this.error = error;
    }

    public int getError() {
        return error;
    }

    public void setErrorMsg(final String errorMsg) {
        this.errorMsg = errorMsg;
    }

    public String getErrorMsg() {
        return errorMsg;
    }
}
