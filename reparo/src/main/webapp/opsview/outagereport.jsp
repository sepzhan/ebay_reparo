<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.helpers.OutageReport" %>
<%@page import="java.util.Collections" %>
<%@page import="java.util.List" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="outagereport" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ?  null : it.getResult());
if (result == null || result.getSingle() == null || result.getSingle().getChildrenKeys() == null) {
%>
    Outage report not available.
<% 
} else {
    Entity report = result.getSingle();
%>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-file"></i> Outage Report for <%=report.get("startDate")%>
        </div>
        <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed">
            <tr><th></th>
            <th style="text-align:center;background:#ffffcc">Last Day</th>
            <th style="text-align:center">Last Week</th>
            <th style="text-align:center;background:#eeffff">Last Month</th>   
            <th style="text-align:center;background:#efefef">Since 4/2014</th>	
            </tr>
            <% for (String otype : OutageReport.OUTAGE_TYPES) { %> 
                <tr><td nowrap><b><%=otype%>s</b></td>
                    <td style="text-align:center;background:#ffffcc"><b><%=report.get(otype)%></b></td>
                    <td style="text-align:center"><b><%=report.get("7" + otype)%></b></td>                        
                    <td style="text-align:center;background:#eeffff"><b><%=report.get("Month" + otype)%></b></td>                	
                    <td style="text-align:center;background:#efefef"><b><%=report.get("All" + otype)%></b></td>
                </tr>
            <% } %>
            </table>
            </div>
        </div>
    </div>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-pencil"></i> Outages by View
        </div>
        <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed">
            <tr><th></th>
            <th colspan=3 style="text-align:center;background:#ffffcc">Last Day</th>
            <th colspan=3 style="text-align:center">Last Week</th>			
            <th colspan=3 style="text-align:center;background:#eeffff">Last Month</th>   
            <th colspan=2 style="text-align:center;background:#efefef">Since 4/2014</th>	
			</tr>
            <% 
            TreeSet<String> sorted = new TreeSet(report.getChildrenKeys());
            for (String view : sorted) {
                Entity outage = report.getSingleChild(view);
                if (!view.endsWith("-Outage")) {
                    continue;
                }
            %>
                <tr><td nowrap><b><%=view.substring(0, view.length() - 7)%></b></td>
                <td style="text-align:right;background:#ffffcc"><b><%=outage.get("outages")%></b></td>
                <td style="text-align:right;background:#ffffcc"><small><%=StringUtils.defaultString(outage.get("Duration"))%></small></td>
                <td style="text-align:right;background:#ffffcc"><small><span class="alert-error"><%=StringUtils.defaultString(outage.get("Percent"))%></span></small></td>
                                                             
                <td style="text-align:right"><b><%=outage.get("7outages")%></b></td>
                <td style="text-align:right"><small><%=StringUtils.defaultString(outage.get("7Duration"))%></small></td>
                <td style="text-align:right"><small><span class="alert-error"><%=StringUtils.defaultString(outage.get("7Percent"))%></span></small></td>
                                                                   
                <td style="text-align:right;background:#eeffff"><b><%=outage.get("Monthoutages")%></b></td>
                <td style="text-align:right;background:#eeffff"><small><%=StringUtils.defaultString(outage.get("MonthDuration"))%></small></td>
                <td style="text-align:right;background:#eeffff"><small><span class="alert-error"><%=StringUtils.defaultString(outage.get("MonthPercent"))%></span></small></td>
                                   	
                <td style="text-align:right;background:#efefef"><b><%=outage.get("Alloutages")%></b></td>
                <td style="text-align:right;background:#efefef"><small><%=StringUtils.defaultString(outage.get("AllDuration"))%></small></td>
                </tr>
            <% } %>
            </table>
            </div>
        </div>
    </div>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-pencil"></i> Alerts by View
        </div>
        <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed">
            <tr><th></th>
            <th colspan=3 style="text-align:center;background:#ffffcc">Last Day</th>
            <th colspan=3 style="text-align:center">Last Week</th>			
            <th colspan=3 style="text-align:center;background:#eeffff">Last Month</th>   
            <th colspan=2 style="text-align:center;background:#efefef">Since 4/2014</th>	
			</tr>
            <% 
            for (String view : sorted) {
                Entity outage = report.getSingleChild(view);
                if (!view.endsWith("-Alert")) {
                    continue;
                }
            %>
                <tr><td nowrap><b><%=view.substring(0, view.length() - 6)%></b></td>
                <td style="text-align:right;background:#ffffcc"><b><%=outage.get("outages")%></b></td>
                <td style="text-align:right;background:#ffffcc"><small><%=StringUtils.defaultString(outage.get("Duration"))%></small></td>
                <td style="text-align:right;background:#ffffcc"><small><span class="alert-error"><%=StringUtils.defaultString(outage.get("Percent"))%></span></small></td>
                                                             
                <td style="text-align:right"><b><%=outage.get("7outages")%></b></td>
                <td style="text-align:right"><small><%=StringUtils.defaultString(outage.get("7Duration"))%></small></td>
                <td style="text-align:right"><small><span class="alert-error"><%=StringUtils.defaultString(outage.get("7Percent"))%></span></small></td>
                                                                   
                <td style="text-align:right;background:#eeffff"><b><%=outage.get("Monthoutages")%></b></td>
                <td style="text-align:right;background:#eeffff"><small><%=StringUtils.defaultString(outage.get("MonthDuration"))%></small></td>
                <td style="text-align:right;background:#eeffff"><small><span class="alert-error"><%=StringUtils.defaultString(outage.get("MonthPercent"))%></span></small></td>
                                   	
                <td style="text-align:right;background:#efefef"><b><%=outage.get("Alloutages")%></b></td>
                <td style="text-align:right;background:#efefef"><small><%=StringUtils.defaultString(outage.get("AllDuration"))%></small></td>
                </tr>
            <% } %>
            </table>
            </div>
        </div>
    </div>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-pencil"></i> Alerts due to Dependent System Failures
        </div>
        <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed">
            <tr><th></th>
            <th colspan=3 style="text-align:center;background:#ffffcc">Last Day</th>
            <th colspan=3 style="text-align:center">Last Week</th>			
            <th colspan=3 style="text-align:center;background:#eeffff">Last Month</th>   
            <th colspan=2 style="text-align:center;background:#efefef">Since 4/2014</th>	
			</tr>
            <% 
            for (String view : sorted) {
                Entity outage = report.getSingleChild(view);
                if (!view.endsWith("-DependencyAlert")) {
                    continue;
                }
            %>
                <tr><td nowrap><b><%=view.substring(0, view.length() - 16)%></b></td>
                <td style="text-align:right;background:#ffffcc"><b><%=outage.get("outages")%></b></td>
                <td style="text-align:right;background:#ffffcc"><small><%=StringUtils.defaultString(outage.get("Duration"))%></small></td>
                <td style="text-align:right;background:#ffffcc"><small><span class="alert-error"><%=StringUtils.defaultString(outage.get("Percent"))%></span></small></td>
                                                             
                <td style="text-align:right"><b><%=outage.get("7outages")%></b></td>
                <td style="text-align:right"><small><%=StringUtils.defaultString(outage.get("7Duration"))%></small></td>
                <td style="text-align:right"><small><span class="alert-error"><%=StringUtils.defaultString(outage.get("7Percent"))%></span></small></td>
                                                                   
                <td style="text-align:right;background:#eeffff"><b><%=outage.get("Monthoutages")%></b></td>
                <td style="text-align:right;background:#eeffff"><small><%=StringUtils.defaultString(outage.get("MonthDuration"))%></small></td>
                <td style="text-align:right;background:#eeffff"><small><span class="alert-error"><%=StringUtils.defaultString(outage.get("MonthPercent"))%></span></small></td>
                                   	
                <td style="text-align:right;background:#efefef"><b><%=outage.get("Alloutages")%></b></td>
                <td style="text-align:right;background:#efefef"><small><%=StringUtils.defaultString(outage.get("AllDuration"))%></small></td>
                </tr>
            <% } %>
            </table>
            </div>
        </div>
    </div>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
