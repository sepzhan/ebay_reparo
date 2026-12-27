package com.ebay.cloud.reparo.agent;

import com.thoughtworks.xstream.annotations.XStreamAlias;
import java.util.List;

@XStreamAlias("result")
final public class AgentResult {
    protected int totalNum = 0;
    protected List<AgentQuery> result;

    public AgentResult(List<AgentQuery> result, int totalNum) {
        setResult(result);
        this.totalNum = totalNum;
    }

    public AgentResult(List<AgentQuery> result) {
        setResult(result);
    }

    public int getTotalNum() {
        return this.totalNum;
    }

    public List<AgentQuery> getResult() {
        return this.result;
    }

    public void setResult(List<AgentQuery> result) {
        this.result = result;
        if (result != null)
            this.totalNum = result.size();
    }
}
