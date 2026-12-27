package com.ebay.cloud.reparo.workflow;

public class WorkflowConstants {
	public static final String WORKFLOW_INITIALIZED = "_Activiti_Process_Initialized";
	public static final String WORKFLOW_DEFINITION_KEY = "_Workflow_Definition_Key";
	public static final String WORKFLOW_DEFINITION_KEY_LEGACY = "_Activiti_Process_Definition_Key";
	public static final String WORKFLOW_DEFINITION_ID = "_Workflow_Definition_Id";
	public static final String WORKFLOW_DEFINITION_ID_LEGACY = "_Activiti_Process_Definition_Id";
	public static final String WORKFLOW_INSTANCE_ID = "_Workflow_Instance_Id";
	public static final String WORKFLOW_INSTANCE_ID_LEGACY = "_Activiti_Process_Instance_Id";
	public static final String WORKFLOW_CLUSTER_NAME = "_Workflow_Cluster_Name";
	public static final String WORKFLOW_PROJECT_ID = "_Workflow_Project_Id";
	public static final String WORK_FLOW_INPUT = "_Activiti_Workflow_Input";
	public static final String WORK_FLOW_EXECUTOR = "_Workflow_Executor";
	public static final String REPARO_JOB_ID = "Reparo_Job_Id";
	public static final String FORK_Job_INFO = "FORK_Job_INFO";
	public static final String FLASK_JOB_ID = "Flask_Job_Id";
	public static final String FLASK_JOB_ACTIVE_TIME = "Flask_Job_Active_Time";
	public static final String FLASK_JOB_STATUS = "Flask_Job_Status";
	public static final String REPARO_JOB_RESULT = "Reparo_Job_Result";
	public static final String WORKFLOW_JOB = "WorkflowJob";
	public static final String WORKFLOW_TARGET = "target";
	public static final String WORKFLOW_TARGET_INTERNAL = "_target";
	public static final String WORKFLOW_OUTPUT = "output";
	public static final String WORKFLOW_OUTPUT_KEY = "outputkey";
	public static final String WORKFLOW_TASK_RETRY_COUNT = "retrycount";
	public static final String WORKFLOW_INCLUDE_INPUT = "includeinput";
	public static final String WORKFLOW_OVERRIDE_OUTPUT = "overrideoutput";
	public static final String WORKFLOW_INCLUDE_DRYRUN = "dryrun";
	public static final String WORKFLOW_JSON_PATH = "jsonpath";
	public static final String WORKFLOW_OUTPUT_SCRIPT = "outputscript";
	public static final String WORKFLOW_OUTPUT_SCRIPT_VARIABLES = "outputscriptvariables";

	public static final String WORKFLOW_INFRAHV_REMEDIATION = "Infa-HV-Remediation";
	public static final String WORKFLOW_DISK_CLEANUP = "DiskCleanup";
	public static final String WORKFLOW_OUTPUT_EXAMPLE = "outputExample";
	public static final String WORKFLOW_EXECUTION_ENGIEN_ID = "executionEngineId";

	public static final String WORKFLOW_EXECUTION_TIMEOUT = "workflow:metadata:timeout";
	public static final String WORKFLOW_EXECUTION_TASK_MERGE_COUNT = "workflow:metadata:execution:task:merge:count";
	public static final String WORKFLOW_EXECUTION_NO_PENDING_CHECKED = "workflownopendingtaskchecked";
	public static final String WORKFLOW_EXECUTION_ACTIVATE_TIME = "workflowactivatetime";
	// job wrapper constant
	public static final String WORKFLOW_POWERCYCLE = "powercycle";

	public static final String WORKFLOW_PXEBOOT = "pxeboot";
	public static final String WORKFLOW_RACKVALIDATE = "rackvalidate";
	public static final String WORKFLOW_BOOTSTRAP = "bootstrap";
	public static final String WORKFLOW_FIXNODELOM = "fixnodelom";
	public static final String WORKFLOW_HYPERVISOR_AUTOREMEDIATION = "hypervisorAutoRemediation";

	public static final String WORKFLOW_FIXC3HV = "fixC3hypervisor";

	public static final String WORKFLOW_EXECUTION_ENGINE_ADMIN_USER = "_REPARO_ADMIN";

	public static final String WORKFLOW_PROJECT_CRP_ID = "f50b5ad2170843059ccda745aedbb6d7";
	public static final String WORKFLOW_PROJECT_CEPH_ID = "cec9191fcaca4d7698c3d1ce4902c448";

	public static final String INTERACTION_TASK_DEF_KEY = "InteractionTaskDefKey";
	public static final String INTERACTION_TASK_ID = "Interaction_Task_Id";
	public static final String INTERACTION_TASK_ASSIGNEES = "Interaction_Task_Assignee";
	public static final String INTERACTION_TASK_INTRODUCTION = "Interaction_Task_Introductio";
	public static final String INTERACTION_TASK_Questionnaire = "Interaction_Task_Questionnaire";
	public static final String INTERACTION_TASK_RESULT = "Interaction_Task_Result";
	public static final String INTERACTION_TASK_LOCK = "Interaction_Task_Lock";
	public static final String WORKFLOW_LATEST_MANUAL_TASK_INFO = "Latest_Maunal_Task_INFO";
	public static final String WORKFLOW_VISIBLE_SCOPE = "workflow:visible:scope";
	public static final String WORKFLOW_VISIBLE_SCOPE_PUBLIC = "public";

	public static final String WORKFLOW_SHRAK_CRON = "workflow:shark:cron";
	public static final String WORKFLOW_SHRAK_NAME = "workflow:shark:name";
	public static final String WORKFLOW_SHRAK_INPUT = "workflow:shark:input";
	public static final String WORKFLOW_SHRAK_PROJECT = "workflow:shark:project";
	public static final String WORKFLOW_SHRAK_OWNER = "workflow:shark:owner";
	public static final String WORKFLOW_SHRAK_JOB_ID = "workflow:shark:job:id";

	public static final String WORKFLOW_EXECUTION_ENGINE_JOB_ID = "__workflow_execution_engine_jobid";
	public static final String WORKFLOW_EXECUTION_ENGINE_HOST = "__workflow_execution_engine_host";

	public static final String PAUSE_TASK_ID = "Pause_Task_Id";

	public static final String WORKFLOW_TARGET_LOCK_CHECKING = "workflow:target:lock:check";

	public static final String WORKFLOW_OWNER = "workflow:owner";
	public static final String WORKFLOW_TRIGGER_TYPE = "workflow:trigger:type";

	public static final String WORKFLOW_SHARK_JOB = "SHARK_JOB";
	public static final String WORKFLOW_FORK_JOB = "FORK_JOB";

}
