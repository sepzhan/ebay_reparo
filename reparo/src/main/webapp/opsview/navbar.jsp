<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.opsview.OpsviewUtil" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<% String header = request.getParameter("header"); %>
    <div class="row-fluid" style="display:table;width:100%">
    <%
        Entity emetaData = null;
        Object ito = pageContext.findAttribute("it");
        if (ito instanceof EntityResponse) {
            EntityResponse itr = (EntityResponse)ito;
            EntityResult eresult = (itr.getResult() == null || itr.getResult().getResult() == null) ? null : itr.getResult();
            if (eresult != null) {
                emetaData = eresult.getMetadata();
            }
        }
        if (emetaData != null) {
    %>
            <span style="float:right"><a href="mailto:joxu@ebay.com"><i class="icon-envelope"></i> Provide Feedback</a></span>
            <h4 style='display:inline'><i>Lumos visualizes cloud control and data plane health checks which Reparo utilizes during auto-remediation</i></h4>
            <div class="thumbnail" style="margin:4px;padding:8px;background:#f5f5f5">
            <b>Traffic</b> <a target=_blank href="<%=PaasContext.getProperty("netranger.traffic.uri")%>">
            <span class="label label-default"><%=StringUtils.defaultString(emetaData.get("Traffic Incoming"), "0/GB")%> In</span> /
            <span class="label label-default"><%=StringUtils.defaultString(emetaData.get("Traffic Outgoing"), "0/GB")%> Out</span></a> &nbsp; &nbsp;
            <a href="/reparo/opsview/appmon"><span class="badge badge-success"><%=StringUtils.defaultString(emetaData.get("Live Apps"), "offline")%></span> Live Apps</a> &nbsp; &nbsp;
            <a href="/reparo/opsview/appmon?page=/opsview/servicemon.jsp&filter=downLive:!0"><span class="badge badge-important"><%=StringUtils.defaultString(emetaData.get("Down Live"), "offline")%></span> Down Live</a> &nbsp; &nbsp;
            <a href="/reparo/opsview/lumos?page=/opsview/views.jsp"><span class="badge badge-inverse"><%=StringUtils.defaultString(emetaData.get("Model Nodes"), "offline")%></span> Monitored Infra</a> &nbsp; &nbsp;
            <a href="/reparo/opsview/coderoll"><span class="badge badge-info"><%=StringUtils.defaultString(emetaData.get("CodeRolls"), "0")%></span> Code Rolls </a>&nbsp; &nbsp;
            </div>
    <%  } %>
        <div class="row-fluid">
            <div class="span2" id="adminnav">
                <div style="padding: 0;">
                    <div class="well" style="padding: 4px 0;">
                    <ul class="nav nav-list">
                    <li class="nav-header<%="opsview".equals(header) ? " active" : ""%>"><a href="/reparo/opsview/lumos"><i class="icon-chevron-right" style="float:right"></i><i class="icon-home"></i>Lumos</a></li>
                    <li class="nav-header<%="messaging".equals(header) ? " active" : ""%>"><a href="/reparo/messaging/find/%23outage?page=/opsview/messaging.jsp"><i class="icon-chevron-right" style="float:right"></i>Activity</a></li>
                    <li <%=("outagereport".equals(header)) ? "class=\"active\"" : ""%>><a href="/reparo/opsview/outagereport"><i class="icon-chevron-right" style="float:right"></i> &nbsp; &nbsp; Outage Report</a></li>
                    <li class="nav-header<%="appmon".equals(header) ? " active" : ""%>"><a href="/reparo/opsview/appmon"><i class="icon-chevron-right" style="float:right"></i><i class="icon-heart"></i>Live Apps</font></a></li>
                    <li class="<%="c3mon".equals(header) ? "active" : ""%>"><a href="/reparo/opsview/appmon?page=/opsview/c3mon.jsp&filter=hasC3:=true"><i class="icon-chevron-right" style="float:right"></i> &nbsp; &nbsp; C3 Reliability</font></a></li>
                    <li class="<%="applabels".equals(header) ? "active" : ""%>"><a href="/reparo/opsview/appmon?page=/opsview/applabels.jsp"><i class="icon-chevron-right" style="float:right"></i> &nbsp; &nbsp; Account Groups</font></a></li>

                    <li class="nav-header<%="servicemon".equals(header) ? " active" : ""%>"><a href="/reparo/opsview/appmon?page=/opsview/servicemon.jsp&filter=downLive:!0"><i class="icon-chevron-right" style="float:right"></i><i class="icon-bell"></i>Service Monitor</font></a></li>
                    <li class="<%="Cassini".equals(header) ? "active" : ""%>"><a href="/reparo/opsview/appmon?page=/opsview/viewmon.jsp&filter=managedby:=Cassini"><i class="icon-chevron-right" style="float:right"></i> &nbsp; &nbsp; Cassini Monitor</font></a></li>
                    <li class="<%="Hadoop".equals(header) ? "active" : ""%>"><a href="/reparo/opsview/appmon?page=/opsview/viewmon.jsp&filter=managedby:=Hadoop"><i class="icon-chevron-right" style="float:right"></i> &nbsp; &nbsp; Hadoop Monitor</font></a></li>
                    
                    <li class="nav-header<%="views".equals(header) ? " active" : ""%>"><a href="/reparo/opsview/lumos?page=/opsview/views.jsp"><i class="icon-chevron-right" style="float:right"></i>Views</a></li>
                    <% for (OpsviewUtil.CATEGORIES cat : OpsviewUtil.CATEGORIES.values()) { %>
                        <li <%=cat.toString().equals(header) ? "class=\"active\"" : ""%>><a href="/reparo/opsview/lumos?page=/opsview/category.jsp&filter=category:=<%=cat.toString()%>"><i class="icon-chevron-right" style="float:right"></i> &nbsp; &nbsp; <%=cat.toString()%></a></li>
                    <% } %>
                    <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                        <li <%="applicationService".equals(header) ? "class=\"active\"" : ""%>><a href="/reparo/opsview/lumos?page=/opsview/add.jsp&label=applicationService"><i class="icon-chevron-right" style="float:right"></i> &nbsp; &nbsp; <i class="icon-plus"></i>App View</a></li>
                        <li <%="cmsQuery".equals(header) ? "class=\"active\"" : ""%>><a href="/reparo/opsview/lumos?page=/opsview/add.jsp&label=cmsQuery"><i class="icon-chevron-right" style="float:right"></i> &nbsp; &nbsp; <i class="icon-plus"></i>CMS Query View</a></li>
                        <li <%="container".equals(header) ? "class=\"active\"" : ""%>><a href="/reparo/opsview/lumos?page=/opsview/add.jsp&label=container"><i class="icon-chevron-right" style="float:right"></i> &nbsp; &nbsp; <i class="icon-plus"></i>Container View</a></li>
                        <li <%="serverGroup".equals(header) ? "class=\"active\"" : ""%>><a href="/reparo/opsview/lumos?page=/opsview/add.jsp&label=serverGroup"><i class="icon-chevron-right" style="float:right"></i> &nbsp; &nbsp; <i class="icon-plus"></i>Server View</a></li>
                        <li <%="zabbixMonitor".equals(header) ? "class=\"active\"" : ""%>><a href="/reparo/opsview/lumos?page=/opsview/add.jsp&label=zabbixMonitor"><i class="icon-chevron-right" style="float:right"></i> &nbsp; &nbsp; <i class="icon-plus"></i>Zabbix View</a></li>
                    <% } %>
                    </ul>
                    </div>
                </div>
                <br/><small>
                <% if (request.getAttribute(LoginUtil.AUTH_COOKIE_NAME) != null) { %>
                    User: <%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%><br/>
                    Role: <%=(String)request.getAttribute(LoginUtil.AUTH_ROLE)%><br/>
                    <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU))) { %>
                        Super User<br/>
                    <% } %>
                <% } else { %>
                    User: Unauthenticated<br/>
                <% } %>
                </small>
            </div>
            <div class="span10">
