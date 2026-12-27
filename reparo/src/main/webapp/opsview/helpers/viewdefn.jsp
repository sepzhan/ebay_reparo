<%@page import="java.util.*"%>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.opsview.OpsviewUtil" %>
<%@page import="com.ebay.cloud.reparo.opsview.monitors.MonitorConstants" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%
if (pageContext.getAttribute("view") != null) {
    Entity dview = (Entity)pageContext.getAttribute("view");
%>
    <h4>View Definition</h4>
    <% if (OpsviewUtil.TYPES.container.toString().equals(dview.getType())) { %>
        This container view is a collection of Application Services,  CMS Query Views,
        Server Groups, or other Containers to provide a rollup view for the console.
    <% } else if (OpsviewUtil.TYPES.applicationService.toString().equals(dview.getType())) { %>
        This application service refers to a logical representation of the configured
        application, including it's instance list.  Application services are built out 
        and maintained by PAAS and maintained in CMS.
    <% } else if (OpsviewUtil.TYPES.cmsQuery.toString().equals(dview.getType())) { %>
        This view utilizes a CMS query to pull the server list from the CMS database.
    <% } else if (OpsviewUtil.TYPES.serverGroup.toString().equals(dview.getType())) { %>
        This view is a manually specified collection of FQDNs that defines a 
        functional component.  Hover over each box above to see the servers 
        setup and their respective health.
    <% } %>
        <br/>
        All views utilize the basic collector which performs the following checks:
        <ul>
        <li>Each server identified as part of the view is checked for health via "ping".</li>
        <li>Each VIP configured is checked for a response and if specified a 
        health validation string.</li>
        </ul>
        <b>Important!</b> The term <i>Healthy</i> indicates that the server and/or
        service APIs are <b>responsive</b>.  Unless detailed below, the basic
        serivce checks do not provide a comprehensive check that the service is capable
        of fulfilling all duties.  If any VIP or <i>all servers</i> in the view are 
        not responsive an Outage alert is signaled.  Healthy, Warning, and Alert 
        visuals are calculated based on the <i>Pool Check Calculation</i> identified above.
        <br/>
        <% if (OpsviewUtil.SUBTYPES.GenericApp.toString().equals(dview.get("subtype"))) { %>
            <br/>This view utilizes the generic application monitor which collects 
            load balancer details from CMS (if present), and administrative status 
            details for each server configured to calculate the health of the
            application.
        <% } %>
        <% if (OpsviewUtil.SUBTYPES.RaptorApp.toString().equals(dview.get("subtype")) ||
            OpsviewUtil.SUBTYPES.IAASApp.toString().equals(dview.get("subtype"))) { %>
            <br/>This view assumes the application service is build utilizing the "Raptor" 
            framework and collects supplemental health details based on the
            application architecture if it is one of: r1, v3, ebox, ql, srch, arch
            The default "Validate Internals" URLs checks for TrafficEnabled are
            utilized detmine if each application service is healthy.
        <% } %>
        <% if (OpsviewUtil.SUBTYPES.IAASApp.toString().equals(dview.get("subtype"))) { %>
            <br/>The IAAS application service is also checked for it's ability to respond
            to basic CMS queries (<%=PaasContext.getProperty("iaas.uri") + "environments"%>
            as well as service authentication requests.
        <% } %>
        <% if (OpsviewUtil.SUBTYPES.NovaIdentityServers.toString().equals(dview.get("subtype"))) { %>
            <br/>This view utilizes Open Stack Nova APIs to verify the identity services
            are functional.  Checks consist of verifying the service can respond to
            basic calls in the following areas: authentication, respond with list of regions,
            respond with list of images, respond with list of servers.
        <% } %>
<% } %>
