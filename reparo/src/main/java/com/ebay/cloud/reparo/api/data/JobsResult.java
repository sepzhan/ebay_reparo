package com.ebay.cloud.reparo.api.data;

import com.ebay.cloud.v1.common.types.JobStatus;
import com.thoughtworks.xstream.annotations.XStreamAlias;

import java.util.List;
import java.util.ArrayList;

@XStreamAlias("result")
final public class JobsResult {
    protected int totalNum = 0;
    protected List<JobStatus> result;

    public JobsResult() {
    }

    public JobsResult(List<JobStatus> result, int totalNum)
    {
        setResult(result);
        this.totalNum = totalNum;
    }

    public JobsResult(List<JobStatus> result)
    {
        setResult(result);
    }

    public JobsResult(JobStatus result)
    {
        if (result != null)
        {
            List<JobStatus> l = new ArrayList<JobStatus>(1);
            l.add(result);
            setResult(l);
        }
    }

    public int getTotalNum()
    {
        return this.totalNum;
    }

    public List<JobStatus> getResult()
    {
        return this.result;
    }

    public void setResult(List<JobStatus> result)
    {
        this.result = result;
        if (result != null)
            this.totalNum = result.size();
    }
}
