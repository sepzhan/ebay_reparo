<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="java.util.Collections" %>
<%@page import="java.util.List" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="reports" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ?  null : it.getResult());
if (result == null || result.getSingle() == null || result.getSingle().getChildrenKeys() == null) {
%>
    Job report not available.
<% 
} else {
    Entity jobreport = result.getSingle();
    Entity jobs = jobreport.getSingleChild("jobs");
    TreeSet<String> sorted = new TreeSet(jobreport.getChildrenKeys());
    String filter = it.getFilter();
%>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF<%=!StringUtils.isBlank(it.getFilter()) ? ";height:50px" : ""%>">
            <i class="icon-file"></i> Job Report for <%=jobreport.get("startDate")%>
            <% if (!StringUtils.isBlank(it.getFilter())) { %>
                <br/><b><i>Report filtered by <%=it.getFilter()%></i></b>
            <% } %>
        </div>
        <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed">
            <tr><th></th>
            <th style="text-align:center;background:#ffffcc" colspan=2>Last Day</th>
            <th style="text-align:center" colspan=2>Last Week</th>
            <th style="text-align:center;background:#eeffff" colspan=2>Last Month</th>   
<!--             <th style="text-align:center;background:#efefef" colspan=2>Since 2/2014</th>	
 -->            </tr>
            <tr class="success"><td nowrap><b>Reliability</b></td>
                <td style="text-align:center" colspan=2><b><%=jobs.get("Reliability")%>%</b></td>
                <td style="text-align:center" colspan=2><b><%=jobs.get("7Reliability")%>%</b></td>
                <td style="text-align:center" colspan=2><b><%=jobs.get("MonthReliability")%>%</b></td>
<%--                 <td style="text-align:center" colspan=2><b><%=jobs.get("AllReliability")%>%</b></td>
 --%>            </tr>
            <tr><td nowrap><b>Jobs Completed</b></td>
                <td style="text-align:right;background:#ffffcc"><b><%=jobs.get("completed")%></b></td>
                <td style="text-align:right;background:#ffffcc"><b><%=jobs.get("Percent")%>%</b></td>
                <td style="text-align:right"><b><%=jobs.get("7completed")%></b></td>
                <td style="text-align:right"><b><%=jobs.get("7Percent")%>%</b></td>
                <td style="text-align:right;background:#eeffff"><b><%=jobs.get("Monthcompleted")%></b></td>
                <td style="text-align:right;background:#eeffff"><b><%=jobs.get("MonthPercent")%>%</b></td>	
<%--                 <td style="text-align:right;background:#efefef"><b><%=jobs.get("Allcompleted")%></b></td>
 --%><%--                 <td style="text-align:right;background:#efefef"><b><%=jobs.get("AllPercent")%>%</b></td>
 --%>            </tr>
            <tr><td nowrap><b>Jobs Failed</b></td>
                <td style="text-align:right;background:#ffffcc"><b><%=jobs.get("errored")%></b></td>
                <td style="text-align:right;background:#ffffcc"><b><%=jobs.get("erroredPercent")%>%</b></td>
                <td style="text-align:right"><b><%=jobs.get("7errored")%></b></td>
                <td style="text-align:right"><b><%=jobs.get("7erroredPercent")%>%</b></td>
                <td style="text-align:right;background:#eeffff"><b><%=jobs.get("Montherrored")%></b></td>
                <td style="text-align:right;background:#eeffff"><b><%=jobs.get("MontherroredPercent")%>%</b></td>	
<%--                 <td style="text-align:right;background:#efefef"><b><%=jobs.get("Allerrored")%></b></td>
 --%><%--                 <td style="text-align:right;background:#efefef"><b><%=jobs.get("AllerroredPercent")%>%</b></td>
 --%>            </tr>
            <tr><td nowrap><b>Subsystem Failures</b></td>
                <td style="text-align:right;background:#ffffcc"><b><%=jobs.get("subsystemerrored")%></b></td>
                <td style="text-align:right;background:#ffffcc"><b><%=jobs.get("subsystemerroredPercent")%>%</b></td>
                <td style="text-align:right"><b><%=jobs.get("7subsystemerrored")%></b></td>
                <td style="text-align:right"><b><%=jobs.get("7subsystemerroredPercent")%>%</b></td>
                <td style="text-align:right;background:#eeffff"><b><%=jobs.get("Monthsubsystemerrored")%></b></td>
                <td style="text-align:right;background:#eeffff"><b><%=jobs.get("MonthsubsystemerroredPercent")%>%</b></td>	
<%--                 <td style="text-align:right;background:#efefef"><b><%=jobs.get("Allsubsystemerrored")%></b></td>
 --%><%--                 <td style="text-align:right;background:#efefef"><b><%=jobs.get("AllsubsystemerroredPercent")%>%</b></td>
 --%>            </tr>
            </table>
            </div>
        </div>
    </div>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-pencil"></i> Job Detail
        </div>
        <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed">
            <tr><th></th>
            <th colspan=3 style="text-align:center;background:#ffffcc">Last Day</th>
            <th colspan=3 style="text-align:center">Last Week</th>
            <th colspan=3 style="text-align:center;background:#eeffff" colspan=2>Last Month</th>   
<!--             <th colspan=3 style="text-align:center;background:#efefef" colspan=2>Since 2/2014</th>	
 -->			</tr>
            <% 
            for (String jobkey : sorted) {
            	if (jobreport.hasSingleChild(jobkey)) {
	                Entity job = jobreport.getSingleChild(jobkey);
	                if ("jobs".equals(job.getType()) || 
	                    "failure".equals(job.getType()) ||
	                    "user".equals(job.getType()) ||
	                    "reservedResource".equals(job.getType())) {
	                    continue;
	                }
            %>
                <tr><td nowrap><a href="/reparo/jobs/search/<%=jobkey%>"><b><%=jobkey%></b></a>
                		<span style ="float:right"><a href="/reparo/status/jobreport?filter=<%=jobkey%>"><i class="icon-filter"></i></a> </span>
                	</td>
                    <td style="text-align:right;background:#ffffcc"><b>
                        <span class="alert-success"><%=job.get("completed")%></span> /
                        <span class="alert-error"><%=job.get("errored")%></span>
                    </b></td>
                    <td style="text-align:right;background:#ffffcc"><b><%=job.get("Percent")%>%</b></td>
                    <td style="text-align:right;background:#ffffcc"><small><%=StringUtils.defaultString(job.get("Duration"))%></small></td>

                    <td style="text-align:right"><b>
                        <span class="alert-success"><%=job.get("7completed")%></span> /
                        <span class="alert-error"><%=job.get("7errored")%></span>
                    </b></td>
                    <td style="text-align:right"><b><%=job.get("7Percent")%>%</b></td>
                    <td style="text-align:right"><small><%=StringUtils.defaultString(job.get("7Duration"))%></small></td>
					
                    <td style="text-align:right;background:#eeffff"><b>
                        <span class="alert-success"><%=job.get("Monthcompleted")%></span> /
                        <span class="alert-error"><%=job.get("Montherrored")%></span>
                    </b></td>
                    <td style="text-align:right;background:#eeffff"><b><%=job.get("MonthPercent")%>%</b></td>
                    <td style="text-align:right;background:#eeffff"><small><%=StringUtils.defaultString(job.get("MonthDuration"))%></small></td>
                    
                    <%-- <td style="text-align:right;background:#efefef"><b>
                        <span class="alert-success"><%=job.get("Allcompleted")%></span> /
                        <span class="alert-error"><%=job.get("Allerrored")%></span>
                    </b></td>
                    <td style="text-align:right;background:#efefef"><b><%=job.get("AllPercent")%>%</b></td>
                    <td style="text-align:right;background:#efefef"><small><%=StringUtils.defaultString(job.get("AllDuration"))%></small></td> --%>
                </tr>
            <% } } %>
            </table>
            </div>
        </div>
    </div>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-pencil"></i> Job Failure Reasons
        </div>
        <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed">
            <tr><th></th>
            <th colspan=2 style="text-align:center;background:#ffffcc">Last Day</th>
            <th colspan=2 style="text-align:center">Last Week</th>
            <th colspan=2 style="text-align:center;background:#eeffff" colspan=2>Last Month</th>   
<!--             <th colspan=2 style="text-align:center;background:#efefef" colspan=2>Last Year</th>	
 -->            </tr>
            <% 
            for (String reasonkey : sorted) {
            	if (jobreport.hasSingleChild(reasonkey)) {
	                Entity failure = jobreport.getSingleChild(reasonkey);
	                if (!"failure".equals(failure.getType())) {
	                    continue;
	                }
            %>
                <tr><td nowrap><a href="/reparo/jobs/search/<%=reasonkey%>?jobtype=failed"><b><%=reasonkey%></b></a></td>
                    <td style="text-align:right;background:#ffffcc"><span class="alert-error"><b><%=failure.get("failed")%></b></span></td>
                    <td style="text-align:right;background:#ffffcc"><b><%=failure.get("Percent")%>%</b></td>
                    <td style="text-align:right"><span class="alert-error"><b><%=failure.get("7failed")%></b></span></td>
                    <td style="text-align:right"><b><%=failure.get("7Percent")%>%</b></td>
                    <td style="text-align:right;background:#eeffff"><span class="alert-error"><b><%=failure.get("Monthfailed")%></b></span></td>
                    <td style="text-align:right;background:#eeffff"><b><%=failure.get("MonthPercent")%>%</b></td>
<%--                     <td style="text-align:right;background:#efefef"><span class="alert-error"><b><%=failure.get("Allfailed")%></b></span></td>
                    <td style="text-align:right;background:#efefef"><b><%=failure.get("AllPercent")%>%</b></td> --%>
                </tr>
            <% } } %>
            </table>
            </div>
        </div>
    </div>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-pencil"></i> Activity by User
        </div>
        <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed">
            <tr><th></th>
            <th colspan=2 style="text-align:center;background:#ffffcc">Last Day</th>
            <th colspan=2 style="text-align:center">Last Week</th>
            <th colspan=2 style="text-align:center;background:#eeffff" colspan=2>Last Month</th>   
<!--             <th colspan=2 style="text-align:center;background:#efefef" colspan=2>Last Year</th>	
 -->            </tr>
            <% 
            for (String key : sorted) {
            	if (jobreport.hasSingleChild(key)) {
	                Entity user = jobreport.getSingleChild(key);
	                if (!"user".equals(user.getType())) {
	                    continue;
	                }
            %>
                <tr><td nowrap><a href="/reparo/jobs?createdBy=<%=key%>"><b><%=key%></b></a></td>
                    <td style="text-align:right;background:#ffffcc"><b><%=user.get("jobs")%></b></td>
                    <td style="text-align:right;background:#ffffcc"><b><%=user.get("Percent")%>%</b></td>
                    <td style="text-align:right"><b><%=user.get("7jobs")%></b></td>
                    <td style="text-align:right"><b><%=user.get("7Percent")%>%</b></td>
                    <td style="text-align:right;background:#eeffff"><b><%=user.get("Monthjobs")%></b></td>
                    <td style="text-align:right;background:#eeffff"><b><%=user.get("MonthPercent")%>%</b></td>
<%--                     <td style="text-align:right;background:#efefef"><b><%=user.get("Alljobs")%></b></td>
                    <td style="text-align:right;background:#efefef"><b><%=user.get("AllPercent")%>%</b></td> --%>
                </tr>
            <% } } %>
            </table>
            </div>
        </div>
    </div>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-pencil"></i> Activity by Reserved Resource
        </div>
        <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed">
            <tr><th></th>
            <th colspan=2 style="text-align:center;background:#ffffcc">Last Day</th>
            <th colspan=2 style="text-align:center">Last Week</th>
            <th colspan=2 style="text-align:center;background:#eeffff" colspan=2>Last Month</th>   
<!--             <th colspan=2 style="text-align:center;background:#efefef" colspan=2>Last Year</th>	
 -->            </tr>
            <% 
            for (String key : sorted) {
            	if (jobreport.hasSingleChild(key)) {
	                Entity rr = jobreport.getSingleChild(key);
	                if (!"reservedResource".equals(rr.getType())) {
	                    continue;
	                }
            %>
                <tr><td nowrap><b><%=key%></b>
                    <span style ="float:right"><a href="/reparo/status/jobreport?filter=<%=key%>"><i class="icon-filter"></i></a> </span>
                    </td>
                    <td style="text-align:right;background:#ffffcc"><b><%=rr.get("jobs")%></b></td>
                    <td style="text-align:right;background:#ffffcc"><b><%=rr.get("Percent")%>%</b></td>
                    <td style="text-align:right"><b><%=rr.get("7jobs")%></b></td>
                    <td style="text-align:right"><b><%=rr.get("7Percent")%>%</b></td>
                    <td style="text-align:right;background:#eeffff"><b><%=rr.get("Monthjobs")%></b></td>
                    <td style="text-align:right;background:#eeffff"><b><%=rr.get("MonthPercent")%>%</b></td>
<%--                     <td style="text-align:right;background:#efefef"><b><%=rr.get("Alljobs")%></b></td>
                    <td style="text-align:right;background:#efefef"><b><%=rr.get("AllPercent")%>%</b></td> --%>
                </tr>
            <% } } %>
            </table>
            </div>
        </div>
    </div>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
