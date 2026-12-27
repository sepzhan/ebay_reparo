package com.ebay.cloud.reparo.api.data;

import java.io.Serializable;
import java.util.List;

import com.ebay.cloud.reparo.workflow.entity.WorkTaskAppearenceDesc;
import com.thoughtworks.xstream.annotations.XStreamAlias;

@XStreamAlias("result")
public class WorkTasksResult implements Serializable{
	private static final long serialVersionUID = 1572725144062286029L;
	
	protected int totalNum = 0;
	private List<WorkTaskAppearenceDesc> result;
	
	
	public WorkTasksResult(){
		
	}
	
	public WorkTasksResult(List<WorkTaskAppearenceDesc> result){
		setResult(result);
	}
	
	public void setResult(List<WorkTaskAppearenceDesc> result) {
        this.result = result;
        if (result != null) {
            this.totalNum = result.size();
        } else {
            this.totalNum = 0;
        }
    }

	public int getTotalNum() {
		return totalNum;
	}

	public void setTotalNum(int totalNum) {
		this.totalNum = totalNum;
	}

	public List<WorkTaskAppearenceDesc> getResult() {
		return result;
	}

	
}
