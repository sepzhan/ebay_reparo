<%@page import="com.ebay.cloud.reparo.util.LOG"%>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.jobs.JobConstants" %>
<%@page import="com.ebay.cloud.reparo.jobs.JobUtil" %>
<%@page import="com.ebay.cloud.reparo.jobs.JobIdUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="org.apache.commons.lang.StringEscapeUtils" %>
<%@page import="com.ebay.cloud.v1.common.types.JobStatus" %>
<%@page import="com.ebay.cloud.reparo.api.data.JobsResponse" %>
<%@page import="com.ebay.cloud.reparo.jobs.JobsManager" %>
<%@page import="com.ebay.cloud.reparo.scheduler.JobUtils" %>
<%@page import="java.net.URLEncoder" %>

<%@page import="net.sf.json.JSONObject" %>
<%
if (pageContext.getAttribute("jobStatus") != null) {
    JobStatus jobStatus = (JobStatus)pageContext.getAttribute("jobStatus");
    boolean done = true;	
    String executionStatus = jobStatus.getExecutionStatus().value();
    JSONObject jinput = null;
    JSONObject jresult = null;
    try {
        if (!StringUtils.isBlank(jobStatus.getResult())) {
            jresult = JSONObject.fromObject(jobStatus.getResult());
        }
        if (jresult != null && jresult.containsKey(JobConstants.INPUT)) {
            jinput = (JSONObject)jresult.get(JobConstants.INPUT);
        }
    } catch (Exception je) {
        //ignore
    }

    String jid = "";
    String jstage = "";
    String jreason = "";
    String jname = "";
    String jtype = "";
    String jparent = "";
    if (jresult != null) {
        if (jresult.containsKey(JobConstants.ID)) {
            jid = jresult.getString(JobConstants.ID);
        }
        if (jresult.containsKey("stage")) {
            jstage = jresult.getString("stage");
        }
        if (jresult.containsKey("reason")) {
            jreason = jresult.getString("reason");
        }
    }
    if (jinput != null) {
        if (jid == null && jinput.containsKey(JobConstants.ID)) {
            jid = jinput.getString(JobConstants.ID);
        }
        if (jinput.containsKey(JobConstants.NAME)) {
            jname = jinput.getString(JobConstants.NAME);
        }
        if (jinput.containsKey(JobConstants.TYPE)) {
            jtype = jinput.getString(JobConstants.TYPE);
        }
        if (jinput.containsKey(JobConstants.PARENT)) {
            jparent = jinput.getString(JobConstants.PARENT);
        }
    }
    if (!StringUtils.isBlank(jreason)) {
        if (jreason.startsWith("[") && jreason.endsWith("]")) {
            jreason = jreason.substring(1, jreason.length() - 1);
        }
    }
    StringBuilder summary = new StringBuilder();
    summary.append(jreason);
    summary.append(" "+jtype).append(" ");
    summary.append(JobUtil.getJobName(jobStatus.getJobId().getId()));
    summary.append(" failure ");
    if (!StringUtils.isBlank(jparent)) {
        summary.append(jparent).append(" ");
    }
    summary.append(jname);
    StringBuilder description = new StringBuilder();
    description.append("Please assist resolving the ");
    description.append(JobUtil.getJobName(jobStatus.getJobId().getId()));
    description.append(" failure in Reparo job: ");
    description.append("https://reparo.stratus.ebay.com/reparo/jobs/details/");
    description.append(ServletUtils.urlEncode(jobStatus.getJobId().getId()));
    description.append(" ");
    description.append(PaasContext.getProperty("jira.ticket.description"));
%>
	<%
		 if ("COMPLETED".equals(executionStatus) || "~COMPLETED".equals(executionStatus) || "completed".equals(executionStatus)) {
	%>
	         <span class="label label-success"> <%= executionStatus %></span>
	<% 
	     } else if ("CANCEL_IN_PROGRESS".equals(executionStatus)) { %>
	         <span class="label label-warning"><%= executionStatus %></span>
  		    <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                &nbsp; &nbsp; <a class="btn btn-inverse btn-mini"  onclick="return confirm('Force cancel the job with the sechduler?');" href="/reparo/jobs/forceCancel/<%=ServletUtils.urlEncode(jobStatus.getJobId().getId())%>">Force Cancel</a>  
            <% } %>
	<% 
	     } else if ("CANCELLED".equals(executionStatus) || "UNKNOWN".equals(executionStatus)) {
	%>
	         <span class="label label-warning"><%= executionStatus %></span>
	<% 
	     } else if ("FAILED".equals(executionStatus) || "error".equals(executionStatus)) {
	%>
	         <span class="label label-important"><%= executionStatus %></span>
	<% 
	     } else {
	%>
	         <span class="label" id="executionstatus"><%= executionStatus %></span>
	<% 
	     }
    %>
    <% if("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))){ 
  			  	String id = jobStatus.getJobId().getId();
  		  		JSONObject jsonInput = new JSONObject();
  		  		try {
  		  			// JobsResponse r = new JobsResponse("jobRerun", id , null, null,request);
  		  			// jsonInput = JobsManager.getInstance().retrieveJobInput(r);
  		  			jsonInput = (JSONObject) JobUtils.jsonFromText(jobStatus.getJobInput());
  		  		} catch(Exception e) {
  		  			LOG.ERROR(this, e, "Failed to retrieve job input");
  		  		}
  		  		String jsinput = jsonInput.toString();
  		  		String jobid = id;
  		  		
  		  		//Modify json input
            %>
            <input type=hidden id="jsinput" name="jsinput" value="<%=(ServletUtils.urlEncode(jsinput))%>">
    <%
		 if (!"RUNNING".equals(executionStatus) && !"SCHEDULED".equals(executionStatus) && !"CANCEL_IN_PROGRESS".equals(executionStatus)) {
	%>
  		  
            <input type=hidden id="jobid" name="jobid" value="<%=(ServletUtils.urlEncode(jobid))%>">
            &nbsp; &nbsp; <a class="btn btn-inverse btn-mini"  onclick="rerun()">Rerun Job</a>
	  	  <% } %>
    <% } %>
	<% 
	   if ( !("COMPLETED".equals(executionStatus)) && !("FAILED".equals(executionStatus)) && !("CANCELLED".equals(executionStatus)) && !("CANCEL_IN_PROGRESS".equals(executionStatus))) {
	       done = false;
	       if("PAUSED".equals(executionStatus)) {
	   %>	
	           &nbsp; &nbsp; <a class="btn btn-info btn-large" href="#" onclick="resume('<%=ServletUtils.urlEncode(jobStatus.getJobId().getId())%>');">Resume</a> &nbsp;
	   <% } %>      
	      <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
	   		   &nbsp; &nbsp; <a class="btn btn-warning btn-large" href="/reparo/jobs/cancel/<%=ServletUtils.urlEncode(jobStatus.getJobId().getId())%>">Cancel</a>
	   <% } 
	   } %> 
	   <br/><br/>
	   <% 
        if ("FAILED".equals(executionStatus)) {     
            if (StringUtils.isBlank(jreason)) {
                jreason = "STRATUSERROR";
            }
            String jcontact = PaasContext.getProperty("diagnostics.fault." + jreason + ".contact");
            String jdesc = PaasContext.getProperty("diagnostics.fault." + jreason + ".description");
            String jticket = PaasContext.getProperty("diagnostics.fault." + jreason + ".jira");
            if (jticket != null) {
                if (PaasContext.getBooleanProperty("jira.ticket." + jticket + ".enable", false)) {
                } else {
                    jticket = null;
                }
            }

            if (jcontact == null) {
                jcontact = PaasContext.getProperty("diagnostics.fault.default.contact");
                jdesc = PaasContext.getProperty("diagnostics.fault.default.description");
            }
       %>
           <% if (jname != null) { %>
	            Target: <b>
                <% if (jparent != null) { %>
                    <%=jparent%> / 
                <% } %>
                <%=jname%></b><br/>
           <% } %>
	       Reason: <b><%=jreason%></b><br/>
           Contact: <%=ServletUtils.formatMailto(jcontact)%>
           <% if ((jticket != null) &&
	            ("FAILED".equals(executionStatus) || "error".equals(executionStatus))) { %>
                &nbsp; &nbsp;
                <form style="display:inline" target="_blank" method="POST" action="<%=PaasContext.getProperty("jira.ticket.uri")%>">
                <% for (String field : PaasContext.getListProperty("jira.ticket." + jticket + ".fields")) { %>
                    <input type=hidden name="<%=field%>" value="<%=PaasContext.getProperty("jira.ticket." + jticket + "." + field)%>">
                <% } %>
                <input type=hidden name="reporter" value="<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>">
                <input type=hidden name="summary" value="<%=summary.toString()%>">
                <input type=hidden name="description" value="<%=description.toString()%>">
                <input type="submit" class="btn btn-mini btn-inverse" value="Open Jira">
                </form>
           <% } %>
           <br/>
           Description: <%=jdesc%><br/>
	   <% } else if (!done && !StringUtils.isBlank(jstage)) { %>
	       Stage <b><%=jstage%></b><br/>
	   <% } %> 
	<br/>
	<% if(!StringUtils.isEmpty(jobStatus.getStatusMessage())) { %>
	    <span><%= JobIdUtil.formatStatusMessage(jobStatus.getStatusMessage()) %></span>
	<% } %> 
	
<%  } else if (pageContext.getAttribute("statusUpdate") != null) {
    	String statusUpExecStat = (String)pageContext.getAttribute("statusUpdate");
    	if ("COMPLETED".equals(statusUpExecStat) || "~COMPLETED".equals(statusUpExecStat) || "completed".equals(statusUpExecStat) || "HEALTHY".equals(statusUpExecStat)) {
    %>
	 		<span class="label label-success"> <%= statusUpExecStat %></span>	
    <%
    	} else if ("DONE".equals(statusUpExecStat)) {
    %>
	 		<span class="label label-info"> <%= statusUpExecStat %></span>	
    <% 
	     } else if ("CANCELLED".equals(statusUpExecStat) || "CANCEL_IN_PROGRESS".equals(statusUpExecStat) || "canceled".equals(statusUpExecStat)) {
	%>
	         <span class="label label-warning"><%= statusUpExecStat %></span>
	<% 
	     } else if ("FAILED".equals(statusUpExecStat) || "error".equals(statusUpExecStat)) {
	%>
	         <span class="label label-important"><%= statusUpExecStat %></span>
	<% 
	     } else {
	%>
	         <span class="label" id="executionstatus"><%= statusUpExecStat %></span>
	<% 
	     }
	
	 %>
	 	
<%  } %>


  <div class="modal fade hide" id="rerunjob">
      <div class="modal-header">
      <a class="close" data-dismiss="modal">&times;</a>
      <h3>Job Input</h3>
      </div>
      <div class="modal-body">
      <form id="rj-form" method="POST" >
      <% if("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))){ %>
      		<textarea name="jobinput"  id="jobinput" class="span11" rows="18" required style="width:500px;" placeholder=""></textarea>
      <% } else {%>
    	   <textarea name="jobinput"  id="jobinput" class="span11" rows="18" required style="width:500px;" placeholder="" readonly ></textarea>
      <%} %>
      </form>
      </div>
      <div class="modal-footer">
      <a href="#" class="btn" data-dismiss="modal">Cancel</a>
      <a href="#" class="btn btn-primary" onClick="rerunJob()">Rerun</a>
      </div>
</div>

<script type="text/javascript">
function rerunJob() {
            $('#rerunjob').modal('hide');
            handleSuccess("Initiating re run job with user input, please wait one moment...");
            $('body').addClass('loading');
      	 	var rerunjobid = decodeURIComponent(document.getElementById("jobid").value);	
            var url = "/reparo/jobs/rerun/" + encodeURIComponent(rerunjobid.trim());
            $("#rj-form").attr("action", url); 
            $("#rj-form").attr("type", "POST");
            $("#rj-form").submit();
        }
        
  function rerun(){
	  var jsonInput = decodeURIComponent(document.getElementById("jsinput").value);
	  /* console.log(decodeURIComponent(jsonInput)); */
	  document.getElementById("jobinput").placeholder = jsonInput;
	  document.getElementById("jobinput").value = jsonInput;
	  $('#rerunjob').modal('show');
  }
  
  function resume(jobId) {
	  var q = confirm('Resume the job with the sechduler?');
	  if(!q) {
		  return;
	  }
	  $.ajax({
		    type:"POST",
		    url:"/reparo/jobs/resume/" + jobId,
		    data: null,
		    contentType: "application/json",
		    beforeSend:function(){
		    	
		    },
		    success:function(data){
		    	if(data.status.statusCode == 500) {
		    		var errMsg = data.status.message;
		    		handleError(errMsg);
		    	} else {
		    		window.location.reload();
		    	}
		    },
		    complete: function(XMLHttpRequest, textStatus){

		    },
		    error: function(){
		    }
		 });
  }
</script>
