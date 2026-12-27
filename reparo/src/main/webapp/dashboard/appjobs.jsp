<%@page import="com.ebay.cloud.reparo.api.data.JobsResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.JobsResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.converters.ConverterUtil" %>
<%@page import="com.ebay.cloud.v1.common.types.JobStatus" %>
<%@page import="com.ebay.cloud.reparo.jobs.JobUtil" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.workflow.WorkflowConstants" %>
<%@include file="../header.jsp"%>

<style type="text/css">

.workflow-detector a:hover {
  opacity:0.8;
  filter: alpha(opacity=80);
}
</style>

<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="jobs" />
</jsp:include>
<div class="resultdata">
<%
int skip = 0;
int limit = 30;
String skipstr = request.getParameter("skip");
if (!StringUtils.isBlank(skipstr)) {
    try {
        skip = Integer.parseInt(skipstr);
    } catch (Exception nfe) {
        //ignore
    }
}

JobsResponse it = (JobsResponse)pageContext.findAttribute("it");
if (it != null) {
%>
    <h4><%=it.getLabel()%></h4>
	<table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead><tr><th>Job</th><th>Target</th><th>Status</th><th>Duration</th><th>Owner</th><th>Created</th><th>Message</th></tr></thead>
    <tbody>
    <% 
    JobsResult result = it.getResult();
    if (result != null && result.getResult() != null && result.getResult().size() > 0) {
        int total = skip + result.getResult().size();
        boolean more = !(result.getResult().size() < limit);

        for (JobStatus status : result.getResult()) {
            String duration = "n/a";
            long ctime = 0;
            if (status.getCreated() != null) {
                ctime = status.getCreated().toGregorianCalendar().getTime().getTime();
            }
            long etime = 0;
            if (status.getEndTime() != null) {
                etime = status.getEndTime().toGregorianCalendar().getTime().getTime();
            }
            etime = ConverterUtil.getEndTime(status.getExecutionStatus().value(), etime);
            if (ctime > 0 && etime > 0) {
                duration = (DateUtil.duration(etime - ctime));            }

            String label = "";
            String stage = "";
            String workflowJobName = "";
            if (!StringUtils.isBlank(status.getResult())) {
                try {
                    JSONObject jresult = JSONObject.fromObject(status.getResult());
                    if (jresult.containsKey("name")) {
                        label = jresult.getString("name");
                    } else if (jresult.containsKey("id")) {
                        label = jresult.getString("id");                    }
                    if (jresult.containsKey("stage")) {
                        stage = jresult.getString("stage");
                    }
                    if (jresult.containsKey(WorkflowConstants.WORKFLOW_DEFINITION_KEY)) {
                    	workflowJobName = jresult.getString(WorkflowConstants.WORKFLOW_DEFINITION_KEY);
                    }
                } catch (Exception je) {
                    //ignore
                }
            }

            String jobname = JobUtil.getJobName(status.getJobId().getId());
            if(StringUtils.isNotBlank(workflowJobName)) {
            	jobname = workflowJobName;
            }
    %>
    		<tr valign=top>
    		
    		<% if(StringUtils.isNotBlank(workflowJobName)) { %>
	            <td nowrap class="workflow-detector" >
	            	<a href="/reparo/jobs/details/<%=ServletUtils.urlEncode(status.getJobId().getId())%>"><%=jobname%>
	            		<i class="icon-th-large" style="opacity:0.5;filter: alpha(opacity=50);" title="Workflow Job" rel="tooltip"></i>
	           		</a>
	            </td>
            <%} else { %>
	            <td>
	            	<a href="/reparo/jobs/details/<%=ServletUtils.urlEncode(status.getJobId().getId())%>"><%=jobname%></a>
	            </td>
            <%} %>
    		
            <td><%=label%></td>
            <td><%
                String jobExecStatus = status.getExecutionStatus().value();
                pageContext.setAttribute("statusUpdate", jobExecStatus);
            %><%@include file="helpers/jobstatus.jsp"%></td>
            <td><%=duration%></td>
            <td><%=status.getOwner()%></td>
            <td><%=DateUtil.formatLocal(status.getCreated())%></td>
            <td><%=StringUtils.defaultString(status.getStatusMessage())%></td>
            </tr>
    	<% } %> 
	    </tbody></table> 

        <% if (total > 0) { %>
            <small>Showing <%=Integer.toString(skip + 1)%> to <%=Integer.toString(total)%></small>
        <% } %>
        <% if (more) { %>
            &nbsp; &nbsp;
            <small><a href="/reparo/jobs/<%=ServletUtils.urlEncode(it.getId())%>?skip=<%=Integer.toString(skip + limit)%>">More Jobs...</a></small>
        <% } %>
          
    <%  } else { %>
        <tr><td colspan="7"><b>No jobs associated with target.</td></tr>
	    </tbody></table> 
    <%  } %> 
<%  } %>          
</div>
<script type="text/javascript">
$("#dTable").tablesorter({sortList: [[5,1]]});

	$(document).ready(
		function() {
			$("[rel=tooltip]").tooltipster({contentAsHTML: true});
		});
</script>
<%@include file="../apifooter.jsp"%>
