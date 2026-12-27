package com.ebay.cloud.reparo.salt;

public enum SaltJobType {
    PING("ping"),
    RUN("run"),
    JOBS("jobs")

    ;
    private String job;
    SaltJobType(String job){
        this.job = job;
    }

    public String getJobType() {
        return job;
    }
}
