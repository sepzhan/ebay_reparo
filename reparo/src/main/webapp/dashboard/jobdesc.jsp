<%@page import="java.util.List" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.jobs.JobsManager" %>
<%@page import="com.ebay.cloud.reparo.scheduler.DescribeUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="jobdesc"/>
</jsp:include>
<div class="resultdata">
<% 
Map<String, Entity> jobmap = JobsManager.getInstance().getDescribeMap();
List<Entity> jobSummary = JobsManager.getInstance().getJobSummary();
int topSummary = jobSummary.size() > 20 ? 20 : jobSummary.size();
TreeSet<String> sorted = new TreeSet(jobmap.keySet());


String job = request.getParameter("job");
if (!StringUtils.isBlank(job) && jobmap.containsKey(job)) {
    Entity describe = jobmap.get(job);
%>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-tasks"></i> Job Description
        </div>
        <div class="box-table">
            <div class="content-inner">
                <h4 style="display:inline"><%=describe.getName()%></h4> 
                <% if (DescribeUtils.JOB_TYPE_SHARK.equals(describe.getType())) { %>
                    <span class="label label-success"><%=describe.getType()%></span>
                <% } else { %>
                    <span class="label label-inverse"><%=describe.getType()%></span>
                <% } %>
                <% if (describe.contains("cron")) { %>
                    <div class="alert alert-block"><b>Runs @</b> <%=describe.get("cron")%></div>
                <% } %>
                <blockquote><%=describe.get("description")%></blockquote>
                <%
                List<Entity> stages = describe.getChildren("stages");
                if (stages != null && stages.size() > 0) {
                %>
                    <table class="table table-striped table-condensed"><thead>
                        <tr><th>Stage</th><th>Task</th><th>Description</th></tr>
                    </thead>
                    <tbody>
                    <% for (Entity stage : stages) { %>
                        <tr valign=top><td><%=stage.getType()%></td>
                        <td><%=stage.getName()%></td>
                        <td>
                        <% if (!Entity.JOB_SERVICE.equals(stage.getService())) { %>
                            <i>Service Dependency: <%=stage.getService()%></i><br/>
                        <% } %>
                        <%=stage.get("description")%>
                        <%
                        List<Entity> conditions = stage.getChildren(DescribeUtils.STAGE_TYPE_CONDITION);
                        if (conditions != null && conditions.size() > 0) {
                        %>
                            <br/><br/>
                            <table class="table table-condensed"><thead>
                                <tr><th>Action</th><th>Condition</th></tr>
                            <% for (Entity cond : conditions) { %>
                                <tr valign=top><td nowrap><%=cond.getName()%></td>
                                <td><%=cond.get("description")%></td></tr>
                            <% } %>
                            </table>
                        <% } %>
                        </td>
                        </tr>
                    <% } %>
                    </tbody></table>
                <% } %>
            </div>
        </div>
    </div>
<% } else { %>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-tasks"></i> Job &amp; Shark Design
        </div>
        <div class="box-table">
            <div class="content-inner">

                The Reparo service automates the eBay cloud infrastructure 
                to provide seamless operation for managed services. We want 
                our customers to focus on provisioning applications knowing 
                that Reparo's mission is to hide the underlying hardware 
                and provide remediation in support of technical refresh, 
                hardware breakfix and patch management. Here we ouline the 
                jobs and daemons (sharks) used to provide proactive anaylysis 
                and turnaround.
                <p/>
                Here's how Reparo works.  Nightly the 
                <a href="jobdesc.jsp?job=IndexSharkJob">IndexSharkJob</a>
                builds a catalog of all Stratus managed assets and services.  
                The <a href="jobdesc.jsp?job=DiscoverySharkJob">DiscoverySharkJob</a>
                then analyzes all servers to verify they can be pinged and 
                have a cronus agent running.  Finally, the 
                <a href="jobdesc.jsp?job=BreakfixSharkJob">BreakfixSharkJob</a>
                analyzes all assets in maintenance, all servers in SACHECK and 
                all servers that don't respond to the discovery process.  
                We throw a suite of analytic tools at the server to check 
                for disk, memory, LOM and system configuration to determine 
                if we should engage the breakfix team to repair the server or 
                if there is some action we can take
                automatically. We're continuously enhancing the 
                <a href="/help/diagnostics.jsp">diagnostic rules</a> 
                associated with our breakfix process.
                <p/>
                Once we have identified a problem asset, we can automatically 
                open a Jira ticket for cloud operations or an SASRV ticket 
                for the breakfix team to get the asset looked at, repaired 
                and back in operation. Reparo comes from Harry Potter; it's 
                the mending charm that seamlessly repairs broken objects.  
                The cloud team has set the ambitious goal of performing that magic for eBay. 
            </div>
        </div>
    </div>
<% } %>
<br style="clear:both"/><br/>
<span class="label label-inverse"><%=DescribeUtils.JOB_TYPE_JOB_SUMMARY%> &nbsp;&nbsp;(Jobs running in recent 2 days)</span><br/>
<table border=0 cellpadding=5 cellspacing=5> 
<tr><th>JobName</th> <th>Running Times</th></tr>
<%  int idx = 0;
for(Entity jobEntiy : jobSummary) { 
	if (idx < topSummary) {
   %>
    <tr><td><%=jobEntiy.getName()%> : </td> <td><%=jobEntiy.get("count")%></td></tr>
    <% } else { %>
    <tr style="display: none;" class = "lessFrequencyJobs"><td><%=jobEntiy.getName()%></td> <td> <%=jobEntiy.get("count")%></td></tr>
    <%} %>
<%
 idx++;
} %>

<% if(topSummary > 20) { %>
<tr><td><a onclick="showOrHide()">...</a></td><td></td></tr>
<%} %>
</table>

<br style="clear:both"/><br/>
<span class="label label-inverse"><%=DescribeUtils.JOB_TYPE_JOB%>s</span><br/>
<table border=0 cellpadding=5 cellspacing=5>
<%
int i = 0;
for (String j : sorted) {
    Entity e = jobmap.get(j);
    if (!DescribeUtils.JOB_TYPE_JOB.equals(e.getType())) {
        continue;
    }
    i++;
    if (i == 1) {
        out.write("<tr>");
    }
%>
    <td><a href="jobdesc.jsp?job=<%=j%>"><%=j%></a></td>
<%
    if (i == 6) {
        i = 0;
        out.write("</tr>");
    }
} 
%>
</table>
<br/>
<span class="label label-success"><%=DescribeUtils.JOB_TYPE_SHARK%>s</span><br/>
<table border=0 cellpadding=5 cellspacing=5>
<%
i = 0;
for (String j : sorted) {
    Entity e = jobmap.get(j);
    if (!DescribeUtils.JOB_TYPE_SHARK.equals(e.getType())) {
        continue;
    }
    i++;
    if (i == 1) {
        out.write("<tr>");
    }
%>
    <td><a href="jobdesc.jsp?job=<%=j%>"><%=j%></a></td>
<%
    if (i == 4) {
        i = 0;
        out.write("</tr>");
    }
} 
%>
</table>
</div>
<script type="text/javascript">

function showOrHide() {
	$(".lessFrequencyJobs").each(function() {
		if($(this).is(":visible")){
            $(this).hide();
        } else{
        	$(this).show();
        }
	});
}
</script>
<%@include file="../apifooter.jsp"%>
