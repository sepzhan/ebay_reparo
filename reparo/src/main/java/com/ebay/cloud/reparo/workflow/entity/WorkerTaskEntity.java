package com.ebay.cloud.reparo.workflow.entity;

import java.util.List;

public class WorkerTaskEntity {

	private Integer id;
	private String name;
	private String executionEngineId;
	private String description;
	private Boolean mockable;
	private List<WorkerTaskInputEntity> taskInputs;
	private String outputExample;

	public Integer getId() {
		return id;
	}

	public void setId(Integer id) {
		this.id = id;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getExecutionEngineId() {
		return executionEngineId;
	}

	public void setExecutionEngineId(String executionEngineId) {
		this.executionEngineId = executionEngineId;
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public List<WorkerTaskInputEntity> getTaskInputs() {
		return taskInputs;
	}

	public void setTaskInputs(List<WorkerTaskInputEntity> taskInputs) {
		this.taskInputs = taskInputs;
	}

	public String getOutputExample() {
		return outputExample;
	}

	public void setOutputExample(String outputExample) {
		this.outputExample = outputExample;
	}

	public Boolean getMockable() {
		return mockable;
	}

	public void setMockable(Boolean mockable) {
		this.mockable = mockable;
	}
}
