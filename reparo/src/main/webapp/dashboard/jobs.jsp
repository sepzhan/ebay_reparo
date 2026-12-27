<%@page import="com.ebay.cloud.reparo.workflow.WorkFlowJob"%>
<%@page import="net.sf.json.JSONNull"%>
<%@page import="net.sf.json.JSONObject" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.JobsResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.JobsResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.converters.ConverterUtil" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.jobs.JobUtil" %>
<%@page import="com.ebay.cloud.reparo.jobs.JobIdUtil" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.workflow.WorkflowConstants" %>
<%@page import="com.ebay.cloud.v1.common.types.JobStatus" %>
<%@page import="net.sf.json.JSONObject" %>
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
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2062656,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
//]]>
</script>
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
String limitstr = request.getParameter("limit");
if (!StringUtils.isBlank(limitstr)) {
    try {
        limit = Integer.parseInt(limitstr);
    } catch (Exception nfe) {
        //ignore
    }
}
String jobtype = request.getParameter("jobtype");
if (StringUtils.isBlank(jobtype)) {
    jobtype = "recent";
}
String jobquery = "jobtype=" + jobtype;
if (!StringUtils.isBlank(request.getParameter("excludejobname"))) {
    jobquery += "&excludejobname=" + request.getParameter("excludejobname");
}
if (!StringUtils.isBlank(request.getParameter("jobname")) && !StringUtils.equalsIgnoreCase(request.getParameter("jobname"), "null")) {
    jobquery += "&jobname=" + request.getParameter("jobname");
}
if (!StringUtils.isBlank(request.getParameter("clusterName"))) {
    jobquery += "&clusterName=" + request.getParameter("clusterName");
}
if (!StringUtils.isBlank(request.getParameter("createdBy"))) {
    jobquery += "&createdBy=" + request.getParameter("createdBy");
}
if (!StringUtils.isBlank(request.getParameter("longRunningInMinutes"))) {
    jobquery += "&longRunningInMinutes=" + request.getParameter("longRunningInMinutes");
}
if (!StringUtils.isBlank(request.getParameter("searchFromHistorySite"))) {
    jobquery += "&searchFromHistorySite=" + request.getParameter("searchFromHistorySite");
}
%>
  <div id="DataPanelDiv">
    <div class="well" style="padding:8px; margin-bottom:8px;">
        <input type="text" id="jobsearch" class="input-xxlarge"/>
        <div class="input-prepend">
       		 <span class="add-on"><i class="icon-search"></i></span><input class="btn" style="display:inline;" type="submit" id="searchJob" value="Job Search"/>
        </div>
        <br/><small>Jobs are maintained for <%=PaasContext.getProperty("job.prune.maxDays")%> days.  Use the <a href="/reparo/messaging/find/*">Activity</a> search for other queries.
				<a class="long-running-jobs-checking" href="#">Analyze Jobs Status</a>
				<span class="long-running-jobs-checking-loading hidden"><i class="icon-refresh" style="margin-right: 5px;"></i>Loading ...</span>
             </small>
    </div>
    <div class="subnav">
    <ul class="nav nav-pills">
        <li <%=("recent".equals(jobtype) ? "class=\"active\"" : "")%>><a href="/reparo/jobs?excludejobname=RegisterAssetJob">Recent Jobs</a></li>
        <li <%=("running".equals(jobtype) ? "class=\"active\"" : "")%>><a href="/reparo/jobs?jobtype=running">Running Jobs</a></li>
        <li <%=("paused".equals(jobtype) ? "class=\"active\"" : "")%>><a href="/reparo/jobs?jobtype=paused">Paused Jobs</a></li>
        <li <%=("completed".equals(jobtype) ? "class=\"active\"" : "")%>><a href="/reparo/jobs?jobtype=completed">Completed Jobs</a></li>
        <li <%=("failed".equals(jobtype) ? "class=\"active\"" : "")%>><a href="/reparo/jobs?jobtype=failed">Failed Jobs</a></li>
        <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
            <li <%=("cancel-in-progress".equals(jobtype) ? "class=\"active\"" : "")%>><a href="/reparo/jobs?jobtype=cancel-in-progress">Cancel In Progress</a></li>
        <% } %>
        <li <%=("long-running".equals(jobtype) ? "class=\"active\"" : "")%>><a href="/reparo/jobs?jobtype=long-running">Long Running</a></li>
        <li <%=("register".equals(jobtype) ? "class=\"active\"" : "")%>><a href="/reparo/jobs?jobtype=register&jobname=RegisterAssetJob">RegisterAsset Jobs</a></li>
        <li <%=("cron".equals(jobtype) ? "class=\"active\"" : "")%>><a href="/reparo/jobs?jobtype=cron">Cron Jobs</a></li>
        <li <%=("workflow".equals(jobtype) ? "class=\"active\"" : "")%>><a href="/reparo/jobs?jobtype=workflow&jobname=WorkflowJob">Workflow Jobs</a></li>
    </ul>
    </div>
 </div>
<div class="resultdata">
<% 
String jobsearch = null;
JobsResponse it = (JobsResponse)pageContext.findAttribute("it");
if (it != null) {
    int total = 0;
    boolean more = false;
    if ("jobSearch".equals(it.getAction())) {
        jobsearch = it.getId();
    }
%>
    <table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead><tr><th>Job</th><th>Cluster</th><th>Target</th><th>Status</th><th>Duration</th><th>Owner</th><th>Created</th><th>Message</th></tr></thead>
    <tbody>
    <% 
    JobsResult result = it.getResult();
    if (result != null && result.getResult() != null && result.getResult().size() > 0) {
        total = skip + result.getResult().size();
        more = result.getResult().size() >= limit;        
        for (JobStatus status : result.getResult()) {
        	try {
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
                duration = (DateUtil.duration(etime - ctime));
            }

            String label = "";
            String stage = "";
            String workflowJobName = "";
            if (!StringUtils.isBlank(status.getResult())) {
                try {
                    JSONObject jresult = JSONObject.fromObject(status.getResult());
                    if (jresult.containsKey("name")) {
                        label = jresult.getString("name");
                    } else if (jresult.containsKey("id")) {
                        label = jresult.getString("id");
                    }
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
            		
            String jobExecStatus = status.getExecutionStatus().value();
        	pageContext.setAttribute("jobStatus", null);
        	pageContext.setAttribute("statusUpdate", jobExecStatus);
        	
        	String createdDate ="";
        	try {
        		createdDate = DateUtil.formatLocal(status.getCreated());
        	} catch(Exception e) {
        	}
        	
        	String clusterName = "";
        	try {
	        	clusterName = StringUtils.split(status.getJobId().getId(), "|")[2];
        	} catch(Exception e) {
        	}
    %>
            <tr valign=top>
	            <% if(StringUtils.isNotBlank(workflowJobName)) { %>
		            <td nowrap class="workflow-detector" >
		            	<a href="/reparo/jobs/details/<%=ServletUtils.urlEncode(status.getJobId().getId())%>"><%=jobname%>
		            		<i class="icon-th-large" style="opacity:0.5;filter: alpha(opacity=50);" title="Workflow Job" rel="tooltip"></i>
		           		</a><div style="display:none;">only[[<%=jobname%>]]</div>
		            </td>
	            <%} else { %>
		            <td>
		            	<a href="/reparo/jobs/details/<%=ServletUtils.urlEncode(status.getJobId().getId())%>"><%=jobname%></a><div style="display:none;">only[[<%=jobname%>]]</div>
		            </td>
	            <%} %>
            
            <td><%=clusterName%></td>
            <td><%=label%></td>
            <td><%@include file="helpers/jobstatus.jsp"%><div style="display:none;">only[[<%=jobExecStatus%>]]</div></td>
            <td><%=duration%></td>
            <td style ="word-break:break-all"><%=status.getOwner()%></td>
            <td nowrap><%=createdDate%></td>
            <td style ="word-break:break-all"><%=StringUtils.isEmpty(status.getStatusMessage()) ? "" : JobIdUtil.formatStatusMessage(status.getStatusMessage())%></td>
        <% 
        	}catch(Exception e) {
        		
        	}
        } %>
    <% } else { %>
        <tr><td colspan="7"><b>No jobs found.</td></tr>
    <% } %>
    </tbody></table>
    
    <% if (total > 0) { %>
        <small>Showing <%=Integer.toString(skip + 1)%> to <%=Integer.toString(total)%></small>
    <% } %>
    <% if (more && !StringUtils.isBlank(jobsearch)) { %>
        &nbsp; &nbsp;
        <small><a href="/reparo/jobs/search/<%=ServletUtils.urlEncode(jobsearch)%>?skip=<%=Integer.toString(skip + limit)%>&jobname=<%=request.getParameter("jobname")%>">More Jobs...</a></small>
    <% } else if (more) { %>
        &nbsp; &nbsp;
        <small><a href="/reparo/jobs?<%=jobquery%>&skip=<%=Integer.toString(skip + limit)%>">More Jobs...</a></small>
    <% } %>
    <br/><br/><a href="#" id="export2" style="text-decoration:none;color:#000;background-color:#ddd;border:1px solid #ccc;padding:2px;">Download</a>
<% } %>
</div>
<script type="text/javascript">
<% if (!StringUtils.isBlank(jobsearch)) { %>
	$("#jobsearch").val('<%=jobsearch%>');
<% } %>
$("#dTable").tablesorter({sortList: [[6,1]]});
$("#searchJob").click(function(){
	var jobsearch = $("#jobsearch").val();
	if(jobsearch != '' && jobsearch != null) {
		window.location.href = '/reparo/jobs/search/'+encodeURI(jobsearch);
	}	
});
	$("#jobsearch").keydown(function(e) {
	    if (e.keyCode == 13) {
	    	var jobsearch = $("#jobsearch").val();
	    	if(jobsearch != '' && jobsearch != null) {
	    		window.location.href = '/reparo/jobs/search/'+encodeURI(jobsearch);
	    	}
	    }
	});

	$(document).ready(
		function() {
			$("[rel=tooltip]").tooltipster({contentAsHTML: true});
			
			$(".long-running-jobs-checking")
			.off()
			.click(
				function() {
					$.ajax({
					    type:"GET",
					    url :"/reparo/jobs/checkJobRunningStatus",
					    data: null,
					    contentType: "application/json",
					    beforeSend:function(){
					    	$(".long-running-jobs-checking").hide();
					    	$(".long-running-jobs-checking-loading").removeClass('hidden');
					    	$(".long-running-jobs-checking-loading").show();
					    },
					    success:function(data){
					    	console.log(data);
					    	if(data.status == 'OK') {
					    		if(data.count != 0) {
					    			var index_version = data.indexVersion;
									var dashboard_base_url = data.dashboardBaseUrl;
									var dashboard_url = dashboard_base_url + "?_g=(refreshInterval:(display:Off,pause:!f,value:0),time:(from:now-24h,mode:quick,to:now))&_a=(filters:!(('$state':(store:appState),meta:(alias:!n,disabled:!f,index:'reparo_job_stage_monitoring-*',key:index_version.keyword,negate:!f,value:'"+index_version+"'),query:(match:(index_version.keyword:(query:'"+index_version+"',type:phrase))))))";
									window.location.href = dashboard_url;
					    		} else {
					    			alert('No running jobs info found, please retry later');
					    		}
					    	} else {
					    		alert("Failed to index data or build dashboard, please retry later.");
					    	}
					    },
					    complete: function(XMLHttpRequest, textStatus){
					    	$(".long-running-jobs-checking").show();
					    	$(".long-running-jobs-checking-loading").addClass('hidden');
					    	$(".long-running-jobs-checking-loading").hide();
					    },
					    error: function(){
					    }
					 });
					
				});
		});
	
	
	function exportTableToCSV($table, filename) {
        var $rows = $table.find('tr:has(td),tr:has(th)');

            // Temporary delimiter characters unlikely to be typed by keyboard
            // This is to avoid accidentally splitting the actual contents
            tmpColDelim = String.fromCharCode(11); // vertical tab character
            tmpRowDelim = String.fromCharCode(0); // null character

            // actual delimiter characters for CSV format
            colDelim = '","';
            rowDelim = '"\r\n"';

            // Grab text from table into CSV formatted string
            csv = '"' + $rows.map(
           		 function (i, row) {
		                 var $row = $(row), $cols = $row.find('td,th');
						 //alert($row.html());
						 //var match = /</.exec($row.text());
						 
						 if ($row.html().includes('</table>')) {
						   return '';
						 }
						 if ($row.html().includes('nodownload')) {
							   return '';
						 }						 
		                 return $cols.map(function (j, col) {
		                     var $col = $(col), text = $col.text();
		                     if (text.includes('only[[')) {								   
								   text = text.substring(text.indexOf('only[[')+6, text.indexOf(']]'));
								   //alert(text);
							 }
							 //alert(text);
		                     return text.replace(/"/g, '""'); // escape double quotes
		
		                 }).get().join(tmpColDelim);

            		}
           ).get().join(tmpRowDelim).split(tmpRowDelim).join(rowDelim).split(tmpColDelim).join(colDelim) + '"';



            // Data URI
            csvData = 'data:application/csv;charset=utf-8,' + encodeURIComponent(csv);

            console.log(csv);

            if (window.navigator.msSaveBlob) { // IE 10+
                //alert('IE' + csv);
                window.navigator.msSaveOrOpenBlob(new Blob([csv], {type: "text/plain;charset=utf-8;"}), "csvname.csv")
            } 
            else {
                $(this).attr({ 'download': filename, 'href': csvData, 'target': '_blank' }); 
            }
    }
	$("#export2").on('click', function (event) {
	    exportTableToCSV.apply(this, [$('#dTable'), 'export.csv']);
	});
</script>

<%@include file="../apifooter.jsp"%>
