<%@page import="com.ebay.cloud.reparo.workflow.util.JacksonUtil"%>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.JobsResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.JobsResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.converters.ConverterUtil" %>
<%@page import="com.ebay.cloud.reparo.jobs.JobUtil" %>
<%@page import="com.ebay.cloud.reparo.jobs.JobIdUtil" %>
<%@page import="com.ebay.cloud.reparo.jobs.JobConstants" %>
<%@page import="com.ebay.cloud.reparo.workflow.WorkflowConstants" %>
<%@page import="com.ebay.cloud.v1.common.types.ExecutionStatus" %>
<%@page import="com.ebay.cloud.v1.common.types.JobStatus" %>
<%@page import="com.ebay.cloud.v1.common.types.StatusUpdate" %>
<%@page import="com.ebay.cloud.v1.common.types.TaskStatus" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="net.sf.json.JSONObject" %>
<%@page import="net.sf.json.JSON" %>
<%@page import="net.sf.json.JSONArray" %>
<%@page import="java.util.List" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.opsview.OpsviewManager" %>
<%@page import="com.ebay.cloud.reparo.index.IndexManager" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="org.apache.commons.lang.StringEscapeUtils" %>
<%@page import="com.ebay.cloud.reparo.auth.AuthManager" %>


<link rel="shortcut icon" href="/img/<%=PaasContext.getBuildId()%>/favicon.ico" type="image/vnd.microsoft.icon" />
<link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/bootstrap.min.css"/>
<link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/bootstrap-responsive.min.css"/>
<link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/reparo.css"/>
<link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/jquerysteps.css"/>
<link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/font-awesome-4.5.0/css/font-awesome.min.css"/>
<link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/tooltipster.css" />
<link rel="alternative" type="application/rss+xml" href="/reparo/rss/*" title="Reparo Activity Feed" />
<script src="/js/<%=PaasContext.getBuildId()%>/jquery-3.6.0.min.js"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/jquery-migrate-3.3.2.min.js"></script>
<link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/jquery-ui.css"/>
<script src="/js/<%=PaasContext.getBuildId()%>/bootstrap.min.js"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/highcharts-6.0.7.js"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/knob.js"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/nav.js"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/position.js"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/jquery.tooltipster.min.js"></script>

<style type="text/css">
.timeline > li > a{
    background-color: white;
}

.timeline >li.active {
    font-weight:bolder;
    font-size: 1.2em;
}
.tip{
	display:none;
	background-color:#f6f7f7;
	color:#333333;
	line-height:18px;
	border:1px solid #e1e3e2;
	padding:5px;
	width: 680px;
	/* height:500px; */
	border-radius:5px 5px 5px 5px;
	box-shadow: 2px 2px 2px 2px rgba(34, 25, 25, 0.2);
}

.task_highlight{
	height: 100px;
	width: 200px;
	position: absolute;
	border:4px solid #e1e3e2;
	border-radius:4px 4px 4px 4px;
	cursor:pointer;
	display:none;
	border-color:rgba(178,178,178,.75);
}

.iteractioniframe-container {
    position: relative;
    width: 100%;
    height: 0;
    padding-bottom: 58.25%;
}
.iteractioniframe-self {
    position: absolute;
    top: 0;
    left: 0;
    width: 100%;
    height: 100%;
}

/* Splash style */
.splash {
  /* position: fixed; */
  z-index: 2000;
  background: white;
  color: gray;
  top: 0;
  bottom: 0;
  left: 0;
  right: 0;
  /* border: 1px solid; */
}
.splash-title {
  text-align: center;
  max-width: 500px;
  margin: 1% auto;
  padding: 10px;
}
.splash-title h1 {
  font-size: 26px;
}

.spinner {
  margin: 20px auto;
  width: 60px;
  height: 35px;
  text-align: center;
  font-size: 15px;
}
.spinner > div {
  background-color: #62cb31;
  height: 100%;
  width: 6px;
  display: inline-block;
  -webkit-animation: sk-stretchdelay 1.2s infinite ease-in-out;
  animation: sk-stretchdelay 1.2s infinite ease-in-out;
}
.spinner .rect2 {
  -webkit-animation-delay: -1.1s;
  animation-delay: -1.1s;
}
.spinner .rect3 {
  -webkit-animation-delay: -1s;
  animation-delay: -1s;
}
.spinner .rect4 {
  -webkit-animation-delay: -0.9s;
  animation-delay: -0.9s;
}
.spinner .rect5 {
  -webkit-animation-delay: -0.8s;
  animation-delay: -0.8s;
}
@-webkit-keyframes sk-stretchdelay {
  0%,
  40%,
  100% {
    -webkit-transform: scaleY(0.4);
  }
  20% {
    -webkit-transform: scaleY(1);
  }
}
@keyframes sk-stretchdelay {
  0%,
  40%,
  100% {
    transform: scaleY(0.4);
    -webkit-transform: scaleY(0.4);
  }
  20% {
    transform: scaleY(1);
    -webkit-transform: scaleY(1);
  }
}

.margin-left-0 {
  margin-left:0px !important;
}
</style>


<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2062659,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
//]]>

    function getQueryString(name) {
		var reg = new RegExp("(^|&)" + name + "=([^&]*)(&|$)", "i");
		var r = window.location.search.substr(1).match(reg);
		if (r != null)
			return unescape(r[2]);
		return null;
	}
    
    function generateQuestionForm(projectId, jobId, taskDefKey, taskId, lastTask, isJobPaused, isJobDone) {
    	var targetTaskDefkey = getQueryString("target-task");
    	 
		if ((targetTaskDefkey != null && targetTaskDefkey.length != 0 && targetTaskDefkey == taskDefKey) ||
			((targetTaskDefkey == null || targetTaskDefkey.length == 0) && lastTask && !isJobDone)) {
			   $("#workflow-job-question-info-div").removeClass("hidden");
			   $("#workflow-job-question-info-div").show();
			   
			   var val = '<iframe width="100%" height="360px" marginheight="0" frameborder="0" border="0" scrolling="auto" id='+
			   		'"' +taskId+'-frame" src="/reparo/workflow/project/'+projectId+'/job/'+jobId+'/interaction/'+taskDefKey+'/'+taskId+'?style=workflow-interaction-embd"></iframe>';

			   $('#jobQuestionDiv').html(val);
		}
   }
</script>
<div class="resultdata">
<% 
JobsResponse it = (JobsResponse)pageContext.findAttribute("it");
JobsResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if ((result != null) && (result.getResult() != null))  {
    JobStatus status = result.getResult().get(0);
    boolean norefresh = status.getExecutionStatus() == ExecutionStatus.COMPLETED ||
        status.getExecutionStatus() == ExecutionStatus.CANCELLED ||
        status.getExecutionStatus() == ExecutionStatus.PAUSED ||
        status.getExecutionStatus() == ExecutionStatus.FAILED;

    String parent="";
    try{
    	parent = it.getParent();
    }catch(Exception ignore){}
    String duration = "n/a";
    long ctime = 0;
    String jobctime = "n/a";
    if (status.getCreated() != null) {
        ctime = status.getCreated().toGregorianCalendar().getTime().getTime();
        jobctime = DateUtil.formatLocal(status.getCreated());
    }
    
    long etime = 0;
    String jobetime = "n/a";
    if (status.getEndTime() != null) {
        etime = status.getEndTime().toGregorianCalendar().getTime().getTime();
        jobetime = DateUtil.formatLocal(status.getEndTime());
    }
    
    etime = ConverterUtil.getEndTime(status.getExecutionStatus().value(), etime);
    if (ctime > 0 && etime > 0) {
        duration = (DateUtil.duration(etime - ctime));
    }
    pageContext.setAttribute("jobStatus", status);
    String jobname = JobUtil.getJobName(status.getJobId().getId());
    JSONObject jobResult = new JSONObject();
    if (status.getResult() != null) {
        jobResult = JSONObject.fromObject(status.getResult());
    }
    JSONObject jobDetails = null;
    if (jobResult != null && jobResult.containsKey(JobConstants.DETAILS)) {
        jobDetails = (JSONObject)jobResult.get(JobConstants.DETAILS);
    }
    JSONObject jobInput = null;
    if (jobResult != null && jobResult.containsKey(JobConstants.INPUT)) {
        jobInput = (JSONObject)jobResult.get(JobConstants.INPUT);
    }
    JSONObject workflowInput = new JSONObject();
    if(null != jobInput){
    	try{
        	workflowInput = JSONObject.fromObject(jobInput.getString("_Activiti_Workflow_Input").trim());
    	}catch(Exception e){
    		
    	}
    }
    JSONObject taskStatusJsonObject = new JSONObject();
   
    if("workflowjob".equalsIgnoreCase(jobname)){
    	try{
    		JSONObject startNode = new JSONObject();
        	startNode.put("input", workflowInput);
        	taskStatusJsonObject.put("Start", startNode);
        	JSONObject endNode = new JSONObject();
        	List<TaskStatus> taskStatus = status.getTaskStatus();
        	for(TaskStatus ts : taskStatus){
        		taskStatusJsonObject.put(ts.getName(), ts.getResult());
        		
        		if(null != ts.getResult() && !JSONObject.fromObject(ts.getResult()).isNullObject()){
        			JSONObject output = JSONObject.fromObject(ts.getResult());
        			if(null != output && !output.isNullObject()){
        				endNode.putAll(output.getJSONObject("output"));
        			}
        		}
        	}
        	JSONObject totalOutput = new JSONObject();
        	totalOutput.put("output", endNode);
        	taskStatusJsonObject.put("END", totalOutput);
        	
    	}catch(Exception e){
    		e.printStackTrace();
    	}
    }
    
%>
        
    <ul class="thumbnails"><li class="span9">
    <div class="thumbnail" id="jobInfoContainer">
    <h4 style="display:inline" class="jobname-h4" title="<%=jobname%>"><%=jobname%></h4> &nbsp;    
    <br/><table cellpadding="2" cellspacing="0" width="100%">
    <tr valign=top><td width="60%">
    
    <br/><br/>
    Creator <%= status.getOwner() %><%if(StringUtils.isNotBlank(parent)){%>&nbsp;(<%=parent%>)<%}%><br/> 
    Created <%= jobctime %><br/>
    <% if (jobInput != null && jobInput.containsKey("CronPeriod")) { %>
        Cron <%= jobInput.getString("CronPeriod") %><br/>
    <% } %>
    Duration <%=duration %>
    </td>
    
    <% if (jobDetails != null && jobDetails.containsKey("totalTargets")) {
           int totalTargets = jobDetails.getInt("totalTargets");
           int completedTargets = jobDetails.getInt("completedTargets");
           int erroredTargets = jobDetails.getInt("erroredTargets");
    %>
        <td nowrap>
        <span class="badge badge-info"><%= totalTargets %></span> Targets<br/><br/>
            <span class="badge badge-success"><%= completedTargets %></span> Completed<br/><br/>
            <span class="badge badge-important"><%= erroredTargets %></span> Errored<br/><br/>
        </td>
    <% } %>
    </tr></table>
    
    </li></ul>



	<!-- Workflow Job Question Info -->
	<div id="workflow-job-question-info-div" class="hidden">
		<b>Waiting for your decision</b><br />
	
		<ul class="thumbnails">
			<li class="span9">
				<div class="thumbnail-0">
					<div class="splash thumbnail" id="workflow_question_loading_div" >
						<div class="splash-title">
							<h1></h1>
							<p>Please wait a moment</p>
							<div class="spinner">
								<div class="rect1"></div>
								<div class="rect2"></div>
								<div class="rect3"></div>
								<div class="rect4"></div>
								<div class="rect5"></div>
							</div> 
						</div> 
					</div>
	
					<div id="jobQuestionDiv"></div>
					<button class="btn" id="more-job-info-btn" onclick="showMoreInfoOfWorkflowJob();">Show More Info</button>
				</div>
			</li>
		</ul>
	</div>
	






    <!-- Diagram view of Job -->
    <div id="workflow-job-diagram" class="hidden">
		<b>Job Diagram</b><br />
	
		<ul class="thumbnails">
			<li class="span9">
				<div class="thumbnail" id="jobDiagramImgContainer">
					<%
						if ((jobResult.containsKey(WorkflowConstants.WORKFLOW_DEFINITION_ID) || jobResult.containsKey(WorkflowConstants.WORKFLOW_DEFINITION_ID_LEGACY))
								&& (jobResult.containsKey(WorkflowConstants.WORKFLOW_INSTANCE_ID) || jobResult.containsKey(WorkflowConstants.WORKFLOW_INSTANCE_ID_LEGACY))
								&& jobResult.containsKey(WorkflowConstants.WORKFLOW_PROJECT_ID)) {
							
							String workflowDefinitionId = jobResult.containsKey(WorkflowConstants.WORKFLOW_DEFINITION_ID)?jobResult.getString(WorkflowConstants.WORKFLOW_DEFINITION_ID):jobResult.getString(WorkflowConstants.WORKFLOW_DEFINITION_ID_LEGACY);
							String workflowId = jobResult.containsKey(WorkflowConstants.WORKFLOW_INSTANCE_ID)?jobResult.getString(WorkflowConstants.WORKFLOW_INSTANCE_ID):jobResult.getString(WorkflowConstants.WORKFLOW_INSTANCE_ID_LEGACY);
							
							String imgSrc = "/reparo/workflow/project/"+jobResult.getString(WorkflowConstants.WORKFLOW_PROJECT_ID)+"/workflow/"+workflowDefinitionId+"/"+workflowId+"/diagram?m="+(new java.util.Random().nextInt(10000));
					%>
					<span class="process-intance-id-span"
						title="<%=workflowId%>">Workflow ID <%=workflowId%></span><br />
					<div class="jobDiagramImgLoading"><i class="icon-refresh" style="margin-right: 4px;"></i></div>
					<!-- <img alt="" style="margin: 0 0 30px 0;" class="jobDiagramImg" id="jobDiagramImg"  src="" /> -->
					<input type="hidden" value="<%=imgSrc%>" id="jobDiagramImgSrc">
					
					<div class="splash" id="workflow_diagram_loading_dialog" >
						<div class="splash-title">
							<h1></h1>
							<p><!-- Please wait a moment -->Loading Diagram</p>
							<div class="spinner">
								<div class="rect1"></div>
								<div class="rect2"></div>
								<div class="rect3"></div>
								<div class="rect4"></div>
								<div class="rect5"></div>
							</div> 
						</div> 
					</div>
					
					<div id="jobDiagramImgDiv"></div>
					<div class="task_highlight"></div>
					<%
						} else {
					%>
						No related Workflow ID found.
					<%
						}
					%>
					
				</div>
			</li>
		</ul>
	</div>




	<!-- Status Updates of Job OR Summary (conditional) -->
	<div id="job-status-div">
	<%
	   boolean showSummary = request.getParameter("isCheckSummary") != null;
	%>
	<% if (showSummary) { %>
		<div style="display:flex;align-items:center;gap:10px;flex-wrap:wrap;">
			<b>Job Summary</b>
			<button id="DetailBtn" class="btn btn-small btn-info" type="button" title="back to job detail">Check Detail</button>
		</div>
		<div id="summaryTableContainer" style="margin-top:5px;">
			<div class="job-summary-loading"><i class="icon-refresh" style="margin-right:4px;"></i> Loading summary...</div>
		</div>
	<% } else { %>
		<%
		int numStatus = status.getStatusUpdate().size();
		if (numStatus > 0 ) { %>
			<div style="display:flex;align-items:center;gap:10px;flex-wrap:wrap;">
				<b>Job Status</b>
			<% if ("FixAssetJob".equalsIgnoreCase(jobname) || "HWValidationJob".equalsIgnoreCase(jobname) || "HealthyAssetJob".equalsIgnoreCase(jobname)) { %>
				<button id="SummaryBtn" class="btn btn-small btn-info" type="button" title="show job summary as table">Check Summary</button>
			<% } %>
			</div>
			<br/>
			<table id="sTable" class="tablesorter table table-bordered table-striped table-condensed">
			<thead><tr><th>Created</th><th>Status</th><th>Message</th></tr></thead>
			<tbody>
			<%	for (StatusUpdate statusUpdate : status.getStatusUpdate()) {
					numStatus--;
					long statusCreatedTime = 0;
					if (statusUpdate.getCreated() != null) {
						statusCreatedTime = statusUpdate.getCreated().toGregorianCalendar().getTime().getTime();
					}
			%>
					<tr valign=top"><td nowrap><%= DateUtil.formatLocal(statusUpdate.getCreated()) %></td>
					<td><%
						// Show previous stages as "DONE" if there is a subsequent stage
						String statusUpdateExecStatus = (numStatus > 0) ?
							"DONE" : statusUpdate.getExecutionStatus().value();
						pageContext.setAttribute("jobStatus", null);
						pageContext.setAttribute("statusUpdate", statusUpdateExecStatus);
					%><%@include file="helpers/jobstatus.jsp"%></td>
					<td style="max-width:400px;word-wrap:break-word">
						<%=JobIdUtil.formatStatusMessage(statusUpdate.getStatusMessage())%>
					</td></tr>
			<% } %>
			</tbody></table>
		<% } %>
	<% } %>
	</div>

    <!--  Task Status Updates -->
    <% if (status.getTaskStatus().size() > 0 && !jobname.equalsIgnoreCase("workflowjob")) {%>
            <div class="resultdata">
                <table id="tTable" class="tablesorter table table-bordered table-striped table-condensed">
                <thead><tr><th>Target</th><th>Status</th><th>Time</th><th>Details</th></tr></thead>
                <tbody>
                    <%	for (TaskStatus taskStatus : status.getTaskStatus()) { 
                            String taskDuration = "n/a";
                            long taskCreatedTime = 0;
                            String createdTime = "n/a";
                            if (taskStatus.getCreated() != null) {
                                taskCreatedTime = taskStatus.getCreated().toGregorianCalendar().getTime().getTime();
                                createdTime = DateUtil.formatLocal(taskStatus.getCreated());
                            }
                            
                            long taskEndTime = 0;
                            String endedTime = "n/a";
                            if (taskStatus.getEndTime() != null) {
                                taskEndTime = taskStatus.getEndTime().toGregorianCalendar().getTime().getTime();
                                endedTime = DateUtil.formatLocal(taskStatus.getEndTime());
                            }
                            
                            
                            taskEndTime = ConverterUtil.getEndTime(status.getExecutionStatus().value(), etime);
                            if (taskCreatedTime > 0 && taskEndTime > 0) {
                                taskDuration = (DateUtil.duration(taskEndTime - taskCreatedTime));
                            }
                    %>
                        <tr valign=top><td><%=taskStatus.getTarget()%></td>
                        <td>
                        <%
                            String taskExecStatus = taskStatus.getExecutionStatus().value();
                            pageContext.setAttribute("jobStatus", null);
                            pageContext.setAttribute("statusUpdate", taskExecStatus);
                             %><%@include file="helpers/jobstatus.jsp"%>
                        <br/>
                        <%= taskStatus.getAction()%></td>
                        <td style="width:20%;">Created: <%= createdTime %> <br/>
                        Finished: <%= endedTime %> <br/>
                        Duration: <%= taskDuration %></td>
                        
                        <td style="width:60%;"><table class="table table-bordered table-striped table-condensed" style="padding:0;margin-bottom:0px;word-break:break-all;">
                            <tr><th>Created</th><th>Message</th></tr><tbody>
                          <%  for (StatusUpdate taskStatusUpdate : taskStatus.getStatusUpdate()) {  %>
                                <tr valign=top><td style="width:25%"><%= DateUtil.formatLocal(taskStatusUpdate.getCreated())%></td>
                                <td style="width:90%"><%=JobIdUtil.formatStatusMessage(taskStatusUpdate.getStatusMessage())%></td></tr>
                          <% } %>
                            </tbody></table>
                        </td></tr>
                <% } %>
                </tbody></table>
             </div>
    <% } else if (status.getTaskStatus().size() > 0 && jobname.equalsIgnoreCase("workflowjob")){%> 

    <!-- Time Line of Job -->
    <div id="workflow-time-line">
          <div style="margin-bottom: 20px">
          <b>Time Line</b>
		  </div>
		<div style="margin-bottom: 0px">
		       <div class="span3">
				   <ul id="vtab" class="nav nav-tabs nav-stacked timeline">
					   <li>
					   		<a href="#start" data-toggle="pill">Start</a>
					   </li>
					   	<%
					     List<TaskStatus> taskStatues = status.getTaskStatus();
					     for(int i = 0;i<taskStatues.size();i++){
					    	 TaskStatus taskStatus = taskStatues.get(i);
					    	 
					     %>
					     	<script type="text/javascript">
					     		console.log(<%=JacksonUtil.toJSon(i) %>);
					     	</script>
					         <li>
					            <a id="timeline-<%=taskStatus.getTaskId()%>" name="timeline-<%=taskStatus.getTaskId()%>" href="#<%=StringUtils.replace(taskStatus.getTaskId(), ".", "_")%>" data-toggle="pill"><%=taskStatus.getTarget()%></a>
					         </li>
				         <%} %>
				         
				        <% if(norefresh && status.getExecutionStatus() != ExecutionStatus.PAUSED) {%>
						    <li>
						    	<a href="#end" data-toggle="pill">End</a>
						    </li>
					    <%} %>
				  </ul> 
			  </div>
			  
			   <div id="myTabContent" class="tab-content span9">
			         <div class="tab-pane" id="start">
			          <table class="table table-bordered table-condensed">
			    	    <thead><tr><th class="span3">Key</th><th>Value</th></tr></thead>
			    	    <tbody>
			    	     <tr><td colspan="2"><span style="font-weight:bold;" class="label label-info" >INPUT</span></td></tr>
			    	    <% 
			    	    for(Object key : workflowInput.keySet()){
			    	    %>
			    	    <tr><td><span style="font-weight: bold;"><%=key%></span></td><td><pre><%=workflowInput.get(key)%></pre></td></tr>
			    	    <%} %>
			    	    </tbody>
			    	   </table>
			         </div>
			       <%
			       for(int index = 0;index< taskStatues.size();index++){ 
			    	   try{
			    	   TaskStatus taskStatus = taskStatues.get(index);
			    	   Boolean isInteractionTask = StringUtils.startsWith(taskStatus.getTaskId(), "InteractionTask");
			    	   JSONObject taskResult = JSONObject.fromObject(taskStatus.getResult());
			    	   if(taskResult.isNullObject()){%>
			    		<div class="tab-pane" id="<%=taskStatus.getName()%>">
			    	    <table class="table table-bordered table-condensed">
			    	    <thead><tr><th class="span3">Key</th><th>Value</th></tr></thead>
			    	    <tbody><tr><td colspan="2">task input not valid, please check your taskform properties in the workflow</td></tr></tbody></table></div>
			    		   
			    	  <% 
			    	  		continue;
			    	  	}
			    	   JSONObject input = taskResult.getJSONObject("input");
			    	   JSONObject output = taskResult.getJSONObject("output");
			    	   String id = taskResult.containsKey("id")?taskResult.getString("id"):"";
			    	   java.util.Iterator<String>  keysInput = null;
			    	   java.util.Iterator<String>  keysOutput = null;
			    	   if(!input.isNullObject()){
			    		   keysInput = input.keys();
			    	   }
			    	   if(!output.isNullObject()){
			    		   keysOutput = output.keys();
			    	   }
			    	   %>
			    	    <div class="tab-pane" id="<%=StringUtils.replace(taskStatus.getTaskId(), ".", "_")%>">
			    	    <table class="table table-bordered table-condensed">
			    	    <thead><tr><th class="span3">Key</th><th>Value</th></tr></thead>
			    	    <tbody>
			    	    <tr><td colspan="2"><span style="font-weight:bold;" class="label label-info">INPUT</span></td></tr>
			    	    <%
						if(null == keysInput  || !keysInput.hasNext()){
							%>
							<tr><td colspan="2">No Inputs Found</td></tr>
			    	   <%  }else{
			    	    
			    	    while(keysInput.hasNext()){
			    	    	String key = keysInput.next();
			    	    	String value = input.getString(key);
			    	    %>
			    	    <tr><td><span><%=key%></span></td><td><pre><%=value%></pre></td></tr>
			    	    
			    	   <%} %>
			    	   <%} %>
			    	   <tr><td colspan="2"><span style="font-weight:bold;" class="label label-info" >OUTPUT</span></td></tr>
			    	   <% if(null == keysOutput || !keysOutput.hasNext()){ %>
			    	   <tr><td colspan="2">No output</td></tr>
			    	   <% }else{
			    	    while(keysOutput.hasNext()){
			    	    	String key = keysOutput.next();
			    	    	String value = output.getString(key);
			    	  		Boolean lastTask = !keysOutput.hasNext();
			    	  		Boolean isJobPaused = status.getExecutionStatus() == ExecutionStatus.PAUSED;
			    	  		Boolean isJobDone = status.getExecutionStatus() == ExecutionStatus.CANCELLED
								|| status.getExecutionStatus() == ExecutionStatus.FAILED
								|| status.getExecutionStatus() == ExecutionStatus.COMPLETED
								|| status.getExecutionStatus() == ExecutionStatus.UNKNOWN;

			    	    %>
			    	    <tr><td><span><%=key%></span></td><td>
				    	    <% if(isInteractionTask){ %>
	 			    	    	<iframe width="100%" height="360px" marginheight="0" frameborder="0" border="0" scrolling="auto" id="<%=taskStatus.getTaskId() %>-frame" name="<%=taskStatus.getTaskId() %>-frame" src="/reparo/workflow/project/<%=jobResult.getString(WorkflowConstants.WORKFLOW_PROJECT_ID) %>/job/<%=ServletUtils.urlEncode(status.getJobId().getId())%>/interaction/<%=taskStatus.getTaskId() %>/<%=id %>?style=workflow-interaction-embd"></iframe>
	
	 			    	    	<%-- <div class="iteractioniframe-container">
	                                <iframe marginheight="0" frameborder="0" border="0" scrolling="auto" src="/reparo/workflow/project/<%=jobResult.getString(WorkflowConstants.WORKFLOW_PROJECT_ID) %>/job/<%=ServletUtils.urlEncode(status.getJobId().getId())%>/interaction/<%=taskStatus.getTaskId() %>/<%=id %>?style=workflow-interaction-embd" frameborder="0" class="iteractioniframe-self"></iframe>
	                            </div> --%>
								<span id="<%=taskStatus.getTaskId() %>-res" name="<%=taskStatus.getTaskId() %>-res"><pre><%=value%></pre></span>
								<script type="text/javascript">
									generateQuestionForm('<%=jobResult.getString(WorkflowConstants.WORKFLOW_PROJECT_ID) %>',
											'<%=ServletUtils.urlEncode(status.getJobId().getId())%>',
											'<%=taskStatus.getTaskId() %>',
											'<%=id %>',
											<%=lastTask %>,
											<%=isJobPaused %>,
											<%=isJobDone %>);
								</script>
								
	 			    	     <%} else { 
	 			    	     	value = value.replace("<", "&lt;").replace(">", "&gt;").replace("&", "&amp;");%>
	 			    	     	<span class="format" id="<%=taskStatus.getTaskId() %>-res" name="<%=taskStatus.getTaskId() %>-res"><%=value%></span>
	 			    	     <%} %>
				    	     
			    	    </td></tr>
			    	    
			    	   <%
			    	   } } } catch(Exception e){
			    		   
			    		   continue;
			    	   }
			    	   %>
			    	   </tbody>
			    	   </table>
			       </div>
			       <% }%>
			       
			       <%if(norefresh && status.getExecutionStatus() != ExecutionStatus.PAUSED){ %>
			        <div class="tab-pane" id="end">
			          <table class="table table-bordered table-condensed">
			    	    <thead><tr><th class="span3">Key</th><th>Value</th></tr></thead>
			    	    <tbody>
			    	    <tr><td colspan="2"><span style="font-weight:bold;" class="label label-info" >OUTPUT</span></td></tr>
			    	    <% 
			    	    for(Object key : workflowInput.keySet()){
			    	    %>
			    	    <tr><td><span><%=key%></span></td><td><pre><%=workflowInput.get(key)%></pre></td></tr>
			    	    <%} %>
			    	    <% for(int index = 0; index < taskStatues.size();index++){
			    	    	
			    	     TaskStatus taskStatus = taskStatues.get(index);
			    	     try{
			    	    	 JSONObject output = JSONObject.fromObject(taskStatus.getResult()).getJSONObject("output");
					    	 java.util.Iterator<String> keys = output.keys();
					    	 while(keys.hasNext()){
					    		    String key = keys.next();
					    	    	String value = output.getString(key);
					    	    	value = value.replace("<", "&lt;").replace(">", "&gt;").replace("&", "&amp;");
					    	    	
					    	    	%>
					    	    	<tr><td><span><%=key%></span></td><td><span class="format"><%=value%></span></td></tr>
			    	         <%} 
					       }catch(Exception e){
			    	    	 continue;
			    	    
			    	    }
			    	    } %>
			    	    </tbody>
			    	   </table>
			         </div>
			         <%} %>
			      
	          </div>
	         
		</div>
	</div>
    <%} %>
    
    <div id="tooltip" class="tip"></div>  

    <script type="text/javascript">

    // Record for diagram
    var diagramOriginWidth = 0;
    var diagramOriginHeight = 0;
    var lastHighlightedTaskKey = '';
    var lastHighlightedTaskInfo = '';
 
 	// Code to blink the current window title as Paused
    var w = window,d = document,isPaused = false,origTitle = document.title;
    var alerter = {
        intervalId: 0,
        start: function() {
            var show = false;
            alerter.intervalId = window.setInterval(function() {
                if ((show = !show)) {
                    document.title = "** PAUSED **";
                } else {
                    document.title = origTitle;
                }
            }, 1000);
        },
        stop: function() {
            window.clearInterval(alerter.intervalId);
            document.title = origTitle;
        }
    };

    (function($) {
    <% if (status.getExecutionStatus() == ExecutionStatus.PAUSED) { %>
        alerter.start();
    <% } %>
    <% if (!norefresh) { %>
        refreshTimeout = setTimeout(function() { window.location.reload(); },30000);
    <% } %>

    $('div.btn-refresh button').click(function(){
        if ($(this).attr('id') == 'buttonRefresh') {
            $('#buttonRefresh').addClass('btn-info');
            $('#buttonRefresh').removeClass('disabled loading');
            $('#buttonNorefresh').removeClass('btn-info disabled loading');
            window.location.reload();
            if (refreshTimeout == null) {
                refreshTimeout = setTimeout(function() { window.location.reload(); }, 30000);
            }
        } else {
            $('#buttonNorefresh').addClass('btn-info');
            $('#buttonNorefresh').removeClass('disabled loading');
            $('#buttonRefresh').removeClass('btn-info disabled loading');
            if (refreshTimeout != null) {
                clearTimeout(refreshTimeout);
                refreshTimeout = null;
            }
        }
    });
    })(jQuery);

    $(document).ready(
			function() {
				if($(".jobname-h4").html() != "WorkFlowJob") {
					$("#workflow-job-diagram").hide();
					
					if($(".jobname-h4").html() == "WorkflowSharkJob") {
						try {
							var jobInputs = JSON.parse(decodeURIComponent(document
									.getElementById("jsinput").value));
							// console.log(jobInputs);
							$(".jobname-h4").append(": " + jobInputs.target);
						} catch (e) {
						}
					}
				}else{
					try {
						$("#workflow-job-diagram").removeClass("hidden");
						$("#workflow-job-diagram").show();
					} catch (e) {
					}
					try {
						var jobInputs = JSON.parse(decodeURIComponent(document
								.getElementById("jsinput").value));
						if(jobInputs._Workflow_Definition_Key != null) {
							$(".jobname-h4").append(":: " + jobInputs._Workflow_Definition_Key);
						} else if(jobInputs._Activiti_Process_Definition_Key != null) {
							$(".jobname-h4").append(": " + jobInputs._Activiti_Process_Definition_Key);
						}
					} catch (e) {
					}
				}
				$("span[class='format']").each(function(){
					$(this).html(syntaxJson($(this).text()));
				});

				focusActive();
				loadWorkflowDiagram();

				loadPositions();
				
				var targetTaskDefkey = getQueryString("target-task");
				if (targetTaskDefkey == null || targetTaskDefkey.length == 0) {
					try{
						$('#more-job-info-btn').hide()
					} catch(e) {
					}
				} else {
					try {
						$("#timeline-"+targetTaskDefkey).click();
						
						$('#workflow-job-diagram').hide();
						$('#job-status-div').hide();
						$('#workflow-time-line').hide();
						$('#adminnav').hide();
						
						$('#result-data-div').addClass("margin-left-0");
						$('.search-header').addClass("hidden");
					} catch(e) {
						console.log(e)
					}
				}
			});

    function showMoreInfoOfWorkflowJob() {
 	   $('#more-job-info-btn').hide();
 	   $('#workflow-job-diagram').show();
 	   $('#job-status-div').show();
 	   $('#workflow-time-line').show();
 	   $('#adminnav').show();
 	   $('#result-data-div').removeClass("margin-left-0");
 	   $('.search-header').removeClass("hidden");
    }
    
    function loadWorkflowDiagram() {
    	try {
    		var jobDiagramImgSrc = $("#jobDiagramImgSrc").val();
    		//$("#jobDiagramImg").attr('src',jobDiagramImgSrc);
    		$(".jobDiagramImgLoading").addClass("hidden");
			$(".jobDiagramImgLoading").hide();
			
			$("#workflow_diagram_loading_dialog").css("display","block");
			$("<img/>").attr("src", jobDiagramImgSrc).load(function() {
				diagramOriginWidth = this.width;
				diagramOriginHeight = this.height;
				
				var height = diagramOriginHeight * $("#jobInfoContainer").width() / diagramOriginWidth;
				if(height > diagramOriginHeight) {
					height = diagramOriginHeight;
				}
				var width = diagramOriginWidth * height / diagramOriginHeight;
				
				$("#jobDiagramImgDiv")
				.css("height", height+'px')
				.css("width", width+'px')
				.css("background","url(" + jobDiagramImgSrc + ") no-repeat")
				.css("background-size", "100% 100%");
				
				$("#workflow_diagram_loading_dialog").css("display","none");
			});

			// $("#jobDiagramImgContainer").off();
			$(window).resize(function() {
				try {
					// console.log($("#jobDiagramImgContainer").width(), $("#jobDiagramImgContainer").height());
					var height = diagramOriginHeight * $("#jobInfoContainer").width() / diagramOriginWidth;
					if(height > diagramOriginHeight) {
						height = diagramOriginHeight;
					}
					var width = diagramOriginWidth * height / diagramOriginHeight;
					$("#jobDiagramImgDiv").css("height", height+'px').css("width", width+'px');
					$(".task_highlight").css("display","none");
				} catch(e) {
				}
			});
    	} catch (e) {
    		console.log(e)
		}
    }

    function syntaxJson(data) {
		try {
			var unescapeData= htmlEncodeByRegExp(data);
			
			var json = JSON.parse(unescapeData);
			if (typeof json == 'object') {
				json = JSON.stringify(json, undefined, 2);
				return "<pre>" + json + "</pre>";
			}
		} catch (e) {
		}
		return "<pre>"+data+"</pre>"
	}

    function isJson(data) {
    	try {
    		if (typeof data == 'object') {
    			return true;
    		}
			var unescapeData= htmlEncodeByRegExp(data);
			var json = JSON.parse(unescapeData);
			if (typeof json == 'object') {
				return true;
			}
		} catch (e) {
			return false;
		}
    }
    
    function htmlEncodeByRegExp(str){
        
        if(str.length == 0) return "";
        str = str.replace(/</g,"&lt;");
        str = str.replace(/>/g,"&gt;");
        str = str.replace(/&/g,"&amp;");
        return str;
    }
    
   function closeTaskDesc(){
	 $("#tooltip").css("display","none");  
   } 
   
   function loadPositions(){
	   try {
			if(!navigator.userAgent.toLowerCase().indexOf('chrome')) {
				console.log('Only chrome is supported for the tips of tasks.');
				return;
			}
		} catch(e) {}
		
	   try{
		   <%
			if ((jobResult.containsKey(WorkflowConstants.WORKFLOW_DEFINITION_ID) || jobResult.containsKey(WorkflowConstants.WORKFLOW_DEFINITION_ID_LEGACY)) && jobResult.containsKey(WorkflowConstants.WORKFLOW_PROJECT_ID)) {
				String workflowDefinitionId = jobResult.containsKey(WorkflowConstants.WORKFLOW_DEFINITION_ID)?jobResult.getString(WorkflowConstants.WORKFLOW_DEFINITION_ID):jobResult.getString(WorkflowConstants.WORKFLOW_DEFINITION_ID_LEGACY);
		   %>
		    var id = "<%=workflowDefinitionId %>";
	    	var projectId = "<%=jobResult.getString(WorkflowConstants.WORKFLOW_PROJECT_ID) %>";
	   	 	var url = "/reparo/workflow/project/"+projectId+"/workflowdef/"+id+"/json?output=json";
			$.get(url,function(data){
				var taskPositions = data.result.result;
				mouseDownEvent(taskPositions);
				mouseMoveEvent(taskPositions);
			});
			
			<% }else{ %>
				return null;
			<%} %>
			
	   }catch (e) {
		
	}
   }
   
   function retrieveTaskKeyAndName(event,tasks, radio){    
       var oDiv; 
       var mousePosition = new MousePosition();
       oDiv= $("#jobDiagramImgDiv") ;
       var x = mousePosition.getRelativeX(event, oDiv)
       var y = mousePosition.getRelativeY(event, oDiv) + $(window).scrollTop();
       var taskKey = '';
       var taskName = '';
       var targetTask = '';
       var upperleftX = '';
       var upperleftY = '';
       var lowerrightX = '';
       var lowerrightY = '';
       
       $.each(tasks,function(index,task){
       	if(task.upperleftX* radio <= x  && x <= task.lowerrightX* radio && task.upperleftY * radio<=y && y <=task.lowerrightY* radio){
       		taskKey = task.taskKey;
       		taskName = task.taskName;
       		targetTask = task;
       		upperleftX = targetTask.upperleftX;
       		upperleftY = targetTask.upperleftY;
       		lowerrightX = targetTask.lowerrightX;
       		lowerrightY = targetTask.lowerrightY;
       		return false;
       	}
       });
       return taskKey+","+taskName+","+upperleftX+","+upperleftY+","+lowerrightX+","+lowerrightY;
	}

   function mouseMoveEvent(taskPositions){
	   $("#jobDiagramImgDiv").mousemove(function(e){
		   try {
			   var radio = 1;
			   if(diagramOriginWidth != 0) {
				   radio = $(this).width()/diagramOriginWidth;
			   }

				if(null == taskPositions){
					return;
				}
				var taskKeyAndName = retrieveTaskKeyAndName(e, taskPositions, radio);
				var taskKey = taskKeyAndName.split(",")[0];
				var taskName = taskKeyAndName.split(",")[1];
				var upperleftX = taskKeyAndName.split(",")[2];
				var upperleftY = taskKeyAndName.split(",")[3];
				var lowerrightX = taskKeyAndName.split(",")[4];
				var lowerrightY = taskKeyAndName.split(",")[5];

				if(taskKey != '' && lastHighlightedTaskKey != taskKey) {
					lastHighlightedTaskKey = taskKey;
					lastHighlightedTaskInfo = taskKeyAndName;

					var positionX=e.pageX-$(this).offset().left;
				    var positionY=e.pageY-$(this).offset().top;

					$(".task_highlight")
					.css("left", $(this).offset().left + parseInt(upperleftX) * radio - 2 +"px")
					.css("top", $(this).offset().top + parseInt(upperleftY) * radio -2 +"px")
					.css("width", (parseInt(lowerrightX) - parseInt(upperleftX)) * radio -3+ "px")
					.css("height", (parseInt(lowerrightY) - parseInt(upperleftY)) * radio -3 + "px")
					.css("display","block");
				}

				if (taskKey == '') {
					$(".task_highlight").css("display","none");
					lastHighlightedTaskKey = '';
					lastHighlightedTaskInfo = '';
				}
		   } catch(e) {
			   console.log(e);
		   }
	   });
   }

   function mouseDownEvent(taskPositions){
	   $("#jobDiagramImgDiv").mousedown(function(e){
		   $("#tooltip").css("display","none");
	   });

	   $(".task_highlight").mousedown(function(e){
		   if(e.which != 1) {
			   return false;
		   }
		   
		   var radio = 1;
		   if(diagramOriginWidth != 0) {
			   radio = $(this).width()/diagramOriginWidth;
		   }

			if(null == taskPositions){
				return;
			}
			var taskKeyAndName = lastHighlightedTaskInfo;			
			var taskKey = taskKeyAndName.split(",")[0];
			var taskName = taskKeyAndName.split(",")[1];
			var taskKeySum = taskKey+"__summary";
            var taskNameSum = taskName+"__summary";


           // console.log(taskKeyAndName);
			if('' != taskKey){
				var taskStatuses = <%=taskStatusJsonObject%>;
				// console.log(taskKeyAndName, taskStatuses);
				var jobResult = <%=jobResult%>
				var taskDescInfo = null;
				var executed = false;
				var norefresh = <%=norefresh%>;
				var nextTask = false;

				if(norefresh){

                    $.each(taskStatuses,function(key,value){
                        if(key == taskKeySum||key==taskNameSum){
                            taskDescInfo = value;
                            executed = true;
                            return;
                        }
                    });
					if(null==taskDescInfo){
                        $.each(taskStatuses,function(key,value){
                            if(key == taskKey){
                                taskDescInfo = value;
                                executed = true;
                                return;
                            }
                        });
					}
				}else{
                    $.each(taskStatuses,function(key,value){
                        if(key == taskKeySum||key==taskNameSum){
                            taskDescInfo = value;
                            executed = true;
                            return;
                        }
                    });
                    if(null==taskDescInfo){
                        $.each(taskStatuses,function(key,value){
                            if(key == taskKey || key == taskName){
                                taskDescInfo = value;
                                executed = true;
                                return;
                            }
                        });
                    }
					if(null == taskDescInfo) {
                        $.each(taskStatuses, function (key, value) {
                            if (value.nextTask == taskKey || key == taskName) {
                                nextTask = true;
                                return false;
                            }
                        });
                    }
				}
                var subJobIdList = [];
                if (taskKey.includes("ForkJobTask")) {


                    $.each(jobResult, function(key,value){
                        if (key.startsWith('FORK_Job_INFO')&&key.includes(taskKey + "__")) {
                            subJobIdList.push(value);
                        } else if (key.startsWith('FORK_Job_INFO')&&key.includes(taskKey + ":")) {
                            //if is last subtask or reentry task
                            subJobIdList.push(value);
                        }
					});

					if(subJobIdList.length==0){
					    //for old jobs
                        $.each(jobResult, function (key, value) {
                            //task id suffix
                            //if is first N+
                            if ((key.startsWith('Reparo_Job_Id')||key.endsWith('Reparo_Job_Id'))&&
								key.includes(taskKey + "__")) {
                                var v = value.split(':',2);
                                if(v.length==2){
                                    subJobIdList.push({
                                        jobId:v[0],
                                        status:v[1]
                                    });
                                }else{
                                    subJobIdList.push({
                                        jobId:v[0],
                                        status:'COMPLETED'
                                    });
                                }
                            } else if ((key.startsWith('Reparo_Job_Id')||key.endsWith('Reparo_Job_Id'))
								&&key.includes(taskKey + ":")) {
                                //if is last subtask or reentry task
                                var v = value.split(':',2);
                                if(v.length==2){
                                    subJobIdList.push({
                                        jobId:v[0],
                                        status:v[1]
                                    });
                                }else{
                                    subJobIdList.push({
                                        jobId:v[0],
                                        status:'COMPLETED'
                                    });
                                }
                            }
                        });
					}
                }
				
				
				var showPanel;
				var pos = taskKey.lastIndexOf("-");
				if(pos > 0){
					taskKey = taskKey.substring(0, pos);
				}

				$("#tooltip").empty(); 
				if(nextTask){
					showPanel = '<div><div class="modal-header"><button type="button" class="close" onclick="closeTaskDesc()" aria-hidden="true">x</button><h4>'+taskName+' ('+taskKey+')</h4></div>'+
					'<div class="modal-body"><span  style="font-weight:bold">executing at the moment, please wait for the input and output</span></div></div>';
				}else{
					if(null == taskDescInfo && executed){
						showPanel = '<div><div class="modal-header"><button type="button" class="close" onclick="closeTaskDesc()" aria-hidden="true">x</button><h4>'+taskName+' ('+taskKey+')</h4></div>'+
						'<div class="modal-body"><span style="font-weight:bold">Task input not valid, please check your taskform properties in the workflow</span><div></div>';
					}else if(null == taskDescInfo && !executed){
						//$("#tooltip").css("display","none");
						//return;
						showPanel = '<div><div class="modal-header"><button type="button" class="close" onclick="closeTaskDesc()" aria-hidden="true">x</button><h4>'+taskName+' ('+taskKey+')</h4></div>'+
						'<div class="modal-body"><span style="font-weight:bold">Not arrive or available, refresh the page to update</span>';
                        if(subJobIdList.length>0){
                            showPanel+='<table class="table table-bordered table-condensed"><thead><tr><th>Key</th><th>Value</th></tr></thead><tbody>';
                            showPanel+='<tr><td colspan="2"><span style="font-weight:bold;" class="label label-info" >SubJobs</span></td></tr>';
                            showPanel+='<tr><td class="span2"><span>Job details</span></td><td>';
                            if(subJobIdList.length==1){
                                if(subJobIdList[0].jobId =='workflowautomatictrigger'){
                                    showPanel +='Job schedule failed';
								}else{
                                    showPanel +='<a href="/reparo/jobs/details/'+subJobIdList[0].jobId+'">'+ subJobIdList[0].status+' : '+subJobIdList[0].jobId+'</a>';
								}

                            }else{
                                showPanel+='<select class="selectpicker" style="margin-top: 5px;" onchange="location = this.value;">';
                                showPanel += '<option>Select one job to view</option>';
                                for(var jobidindex in subJobIdList){
                                    var subjobid = subJobIdList[jobidindex];
                                    if(subjobid.jobId =='workflowautomatictrigger'){
                                        showPanel +='Job schedule failed';
                                    }else {
                                        showPanel += '<option value="/reparo/jobs/details/' + subjobid.jobId + '">' + subjobid.status + ' : ' + subjobid.jobId + '</option>';
                                    }
                                }

                                showPanel+='</select>'
                            }

                            showPanel+='</td></tr>';
                            showPanel+='</tbody></table></div></div>';

                        }

                    } else{
                        showPanel = '<div><div class="modal-header"><button type="button" class="close" onclick="closeTaskDesc()" aria-hidden="true">x</button><h4>'+taskName+' ('+taskKey+')</h4></div><div class="modal-body">'+
                            '<table class="table table-bordered table-condensed"><thead><tr><th>Key</th><th>Value</th></tr></thead><tbody>';

                        if(subJobIdList.length>0){
                            showPanel+='<tr><td colspan="2"><span style="font-weight:bold;" class="label label-info" >SubJobs</span></td></tr>';
                            showPanel+='<tr><td class="span2"><span>Job details</span></td><td>';
                            if(subJobIdList.length==1){
                                if(subJobIdList[0].jobId =='workflowautomatictrigger'){
                                    showPanel +='Job schedule failed';
                                }else{
                                    showPanel +='<a href="/reparo/jobs/details/'+subJobIdList[0].jobId+'">'+ subJobIdList[0].status+' : '+subJobIdList[0].jobId+'</a>';
                                }
                            }else{
                                showPanel+='<select class="selectpicker" style="margin-top: 5px;"  onchange="location = this.value;">';
                                showPanel += '<option>Select one job to view</option>';
                                for(var jobidindex in subJobIdList){
                                    var subjobid = subJobIdList[jobidindex];
                                    if(subjobid.jobId =='workflowautomatictrigger'){
                                        showPanel +='Job schedule failed';
                                    }else {
                                        showPanel += '<option value="/reparo/jobs/details/' + subjobid.jobId + '">' + subjobid.status + ' : ' + subjobid.jobId + '</option>';
                                    }
                                }

                                showPanel+='</select>'
                            }
                            showPanel+='</td></tr>';
                        }

                        var input = taskDescInfo.input;
                        var output = taskDescInfo.output;
						if (taskKey != 'END'){
							showPanel += '<tr><td colspan="2"><span style="font-weight:bold;" class="label label-info" >INPUT</span></td></tr>';
							if(!$.isEmptyObject(input)){
								$.each(input, function(key,value){
									if (isJson(value)) {
										showPanel+='<tr><td class="span2"><span>'+key+'</span></td><td>'+(JSON.stringify(value))+'</td></tr>';
									} else {
										showPanel+='<tr><td class="span2"><span>'+key+'</span></td><td>'+value+'</td></tr>';
									}
								});
							}else{
								showPanel+='<tr><td colspan="2"><span>No Input</span></td></tr>';
							}
						}
						if(taskKey !='Start'){
							showPanel+='<tr><td colspan="2"><span style="font-weight:bold;" class="label label-info" >OUTPUT</span></td></tr>';
							if(!$.isEmptyObject(output)){
								$.each(output,function(key,value){
									// showPanel+='<tr><td class="span2"><span>'+key+'</span></td><td>'+syntaxJson(JSON.stringify(value))+'</td></tr>';
									if (isJson(value)) {
										showPanel+='<tr><td class="span2"><span>'+key+'</span></td><td>'+syntaxJson(JSON.stringify(value))+'</td></tr>';
									} else {
										showPanel+='<tr><td class="span2"><span>'+key+'</span></td><td>'+value+'</td></tr>';
									}
								});
							}else{
								showPanel+='<tr><td colspan="2"><span>No Output</span></td></tr>';
							}
						}
						
						showPanel+="</tbody></table></div></div>";
					}
					
				}
				
				var mousePos = new MousePosition().mousePosition(e);
		        var  xOffset = 10;  
		        var  yOffset = 10;
		        var x = mousePos.x;
		        var y = mousePos.y;
		        
		        /* if(mousePos.x+630 > $(window).width() && x > 630) {
		        	x = x - 630;
		        } */
		        /* if(mousePos.y+520 > $(window).height() && y - $(window).scrollTop() > 520) {
		        	y = y - 520;
		        } */
		        // $("#tooltip").css("display","block").css("position","absolute").css("top",(y - yOffset) + "px").css("left",(x + xOffset) + "px"); 
		        // $("#tooltip").css("display","block").css("position","absolute").css("top",(mousePos.y - yOffset) + "px").css("left",(mousePos.x + xOffset) + "px"); 
		        $("#tooltip").append(showPanel);
		        if(mousePos.x - $(window).scrollLeft() + $("#tooltip").width() > $(window).width() && x > $("#tooltip").width()) {
		        	x = x - $("#tooltip").width();
		        	xOffset = -10;
		        }
		        if(mousePos.y - $(window).scrollTop() + $("#tooltip").height() > $(window).height() && y - $(window).scrollTop() > $("#tooltip").height()) {
	        		y = y - $("#tooltip").height();
	        		yOffset = -10;
	        	}
		        $("#tooltip").css("display","block").css("position","absolute").css("top",(y + yOffset) + "px").css("left",(x + xOffset) + "px"); 
		        
		        
			}else{
				$("#tooltip").css("display","none");
			}
			
		});
   }
   
   function focusActive(){
	   var norefresh = <%=(norefresh && status.getExecutionStatus() != ExecutionStatus.PAUSED)%>;
	   if(norefresh){
		   $("#vtab li:first").addClass("active");
		   $("#myTabContent div:first").addClass("active");
	   }else{
		   $("#vtab li:last").addClass("active");
		   $("#myTabContent div:last").addClass("active");
	   }
   }

   function hideLoadingDiv() {
	   $('#workflow_question_loading_div').hide();
   }
   
   function updateInteractionFromVal(taskDefKey, values){
	   $("#" + taskDefKey + '-res').html(syntaxJson(values));
   }
   
   function handlerMessage(message){
	   $("html, body").animate({ scrollTop: 0 }, 600);
	   handleError(message);
   }

   function refreshJobDetailPage(){
	   $("html, body").animate({ scrollTop: 0 }, 600);
	   timeLeft = 5;
	   setInterval(function(){
		   handleSuccess("Processing workflow job with user inputs, please wait one moment... <b>" + timeLeft + "</b> seconds left"); 
		   timeLeft = timeLeft - 1;
	   }, 1000);
	   setTimeout(function(){
		   window.location.reload(); }, 5000);
   }

   var summaryData = null;
   var showSummary = <%= (request.getParameter("isCheckSummary") != null) %>;

   function buildSummaryTable(){
	   if(!summaryData || !summaryData.length){
		   $('#summaryTableContainer').html('<span>No summary data available</span>');
		   return;
	   }
	   var preferred = ["Component","Pass/Fail","Failure Summary","Link to Log(s)"]; // same order as CSV
	   var allKeysMap = {};
	   summaryData.forEach(function(r){ Object.keys(r).forEach(function(k){ allKeysMap[k]=true; }); });
	   var allKeys = Object.keys(allKeysMap);
	   var headers = preferred.filter(function(h){ return allKeys.indexOf(h) !== -1; });
	   allKeys.forEach(function(k){ if(headers.indexOf(k) === -1){ headers.push(k); } });
	   var html = '<table id="summaryTable" class="tablesorter table table-bordered table-striped table-condensed">';
	   html += '<thead><tr>' + headers.map(function(h){ return '<th>'+htmlEncodeByRegExp(String(h))+'</th>'; }).join('') + '</tr></thead><tbody>';
	   summaryData.forEach(function(row){
		   html += '<tr>' + headers.map(function(h){
			   var val = row[h];
			   if(val === null || typeof val === 'undefined') val = '';
			   if(typeof val === 'object'){
				   try { val = JSON.stringify(val); } catch(_e){ val = String(val); }
			   }
			   var rawVal = String(val);
			   var cellHtml;
			   if(/^https?:\/\//.test(rawVal)) {
			       var safeUrl = htmlEncodeByRegExp(rawVal);
			       cellHtml = '<a href="'+ safeUrl +'" target="_blank" rel="noopener">'+ safeUrl +'</a>';
			   } else {
			       cellHtml = htmlEncodeByRegExp(rawVal);
			   }
			   return '<td style="word-break:break-word;">'+ cellHtml +'</td>';
		   }).join('') + '</tr>';
	   });
	   html += '</tbody></table>';
	   $('#summaryTableContainer').html(html);
	}

   function initSummaryView(){
	   try {
		   var jobId = '<%=status.getJobId().getId()%>';
		   var url = '/reparo/jobs/hwvalidationsummary/' + encodeURIComponent(jobId);
		   $.getJSON(url, function(resp){
			   if($.isArray(resp) && resp.length > 0){
				   summaryData = resp;
				   buildSummaryTable();
			   } else {
				   $('#summaryTableContainer').html('<span>No summary data available</span>');
			   }
		   }).fail(function(){
			   $('#summaryTableContainer').html('<span>Failed to load summary data</span>');
		   });
	   } catch(e){
		   $('#summaryTableContainer').html('<span>Error loading summary</span>');
	   }
   }

   // Independent ready handler so we don't disturb existing logic
   $(function(){
	   if(showSummary){
		   initSummaryView();
		   var $detailBtn = $('#DetailBtn');
		   if($detailBtn.length){
			   $detailBtn.on('click', function(){
				   try {
					   var current = window.location.href;
					   var url;
					   try { url = new URL(current); } catch(e) {
						   // Fallback: strip isCheckSummary from query string
						   var next = current
							   .replace(/([?&])isCheckSummary=[^&]*&?/, '$1')
							   .replace(/\?&/, '?')
							   .replace(/\?$/, '');
						   window.location.href = next;
						   return;
					   }
					   url.searchParams.delete('isCheckSummary');
					   window.location.href = url.toString();
				   } catch(err) {
					   window.location.href = window.location.pathname;
				   }
			   });
		   }
	   } else {
		   var $btn = $('#SummaryBtn');
		   if($btn.length){
			   $btn.on('click', function(){
				   if($(this).prop('disabled')) return;
				   try {
					   var current = window.location.href;
					   var url;
					   try { url = new URL(current); } catch(e) {
						   if(current.indexOf('?') === -1){
							   window.location.href = current + '?isCheckSummary=on';
						   } else if(/([?&])isCheckSummary=/.test(current)) {
							   window.location.href = current.replace(/([?&])isCheckSummary=[^&]*/, '$1isCheckSummary=on');
						   } else {
							   window.location.href = current + '&isCheckSummary=on';
						   }
						   return;
					   }
					   url.searchParams.set('isCheckSummary','on');
					   window.location.href = url.toString();
				   } catch(err) {
					   window.location.href = current + (current.indexOf('?')===-1?'?':'&') + 'isCheckSummary=on';
				   }
			   });
		   }
	   }
   });
   
   

    </script>
<% }%>
</div>

