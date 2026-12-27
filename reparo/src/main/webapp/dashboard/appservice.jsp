<%@page import="java.net.URLEncoder" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="apps" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2062653,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
//]]>
</script>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result != null) {
    Entity entity = result.getSingle();
    pageContext.setAttribute("app", entity);
    pageContext.setAttribute("label", it.getLabel());
    pageContext.setAttribute("messages", entity.getChildren("messages"));
    String apppath;
    if (entity.contains(StateConstants.APPSERVICE_ID)) {
        apppath = entity.get(StateConstants.APPSERVICE_ID);
    } else {
        apppath = URLEncoder.encode(entity.getName(), "UTF-8");
    }
    Entity appmon = (entity.hasSingleChild("appmon") ? entity.getSingleChild("appmon") :  null);
%>
    <%@include file="helpers/appheader.jsp"%>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-road"></i>
                Application Service
        </div>
        <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed">
            <tr><td nowrap><b>Created</b></td><td colspan=2>
                <%=entity.get(StateConstants.CREATED)%>
            </td></tr>
            <tr><td nowrap><b>Class Of Service</b></td>
                <td><%=entity.get(StateConstants.CLASS_OF_SERVICE)%></td></tr>
            <tr valign=top><td nowrap><b>Application Status</b></td><td colspan=2>
                <% if ("live".equalsIgnoreCase(entity.get(StateConstants.STATUS))) { %>
                    <span class="label label-success">live</span>
                <% } else { %>
                    <span class="label label-warning"><%=entity.get("status")%></span> &nbsp;
                    <i class="icon-bullhorn"></i> This application is not being monitored by the SEC.
                <% } %>
                <% if (appmon != null) { %>
                    &nbsp; &nbsp; &nbsp;
                    <% if ("false".equals(appmon.get("healthy"))) { %>
                        <span class="alert-error">
                    <% } else { %>
                        <span class="alert-success">
                    <% } %>
                    <%=appmon.get("healthstatus")%></span>
                <% } %>
            </td></tr>
            <% if (!StringUtils.isBlank(entity.get(StateConstants.CONTACT))) { %>
                <tr><td nowrap><b>Team Contact</b></td><td colspan=2>
                    <i class="icon-user"></i> <%=entity.get(StateConstants.CONTACT)%> &nbsp;
                    <i class="icon-headphones"></i> <%=entity.get(StateConstants.CONTACTNUMBER)%>
                    <% if (entity.contains(StateConstants.TEAMDL)) { %>
                        &nbsp; <i class="icon-envelope"></i><%=ServletUtils.formatEmail(entity.get(StateConstants.TEAMDL))%></a>
                    <% } %>
                </td></tr>
            <% } else if (!StringUtils.isBlank(entity.get(StateConstants.USERID))) {%>
                <tr><td nowrap><b>Team Contact</b></td><td colspan=2>
                    <i class="icon-user"></i><%=entity.get(StateConstants.USERID)%> &nbsp;
                </td></tr>
            <% } %>
            <% if (!StringUtils.isBlank(entity.get(StateConstants.ESCALATION))) { %>
                <tr><td nowrap><b>Escalation Contact</b></td><td colspan=2>
                    <i class="icon-user"></i> <%=entity.get(StateConstants.ESCALATION)%> &nbsp;
                    <i class="icon-headphones"></i> <%=entity.get(StateConstants.ESCALATIONNUMBER)%>
                </td></tr>
            <% } %>
            <% if (!StringUtils.isBlank(entity.get(StateConstants.ACCOUNT_LABEL))) { %>
                <tr><td nowrap><b>Account</b></td><td colspan=2>
                    <i class="icon-user"></i> <%=entity.get(StateConstants.ACCOUNT_LABEL)%> &nbsp;
                    <i class="icon-envelope"></i> <%=ServletUtils.formatEmail(entity.get(StateConstants.ACCOUNT_DL))%>
                </td></tr>
            <% } %>
            <tr><td nowrap><b>Environment</b></td>
                <td colspan=2><%=entity.get(StateConstants.ENVIRONMENT)%></td></tr>
            <tr><td nowrap><b>Nugget</b>
                <a href="#" id="nuggetPop" rel="popover" data-content="The nugget uniquely identifies the application service being deployed and corresponds with the deliverable utilized by CAL and the identity service." data-original-title="Nugget"><i class="icon-question-sign"></i></a>
            </td><td colspan=2><%=entity.get(StateConstants.NUGGET)%></td></tr>
            <tr><td nowrap><b>Application ID</b>
                <a href="#" id="appidPop" rel="popover" data-content="The application ID comes from the AR system and identifies the service owner." data-original-title="Application ID"><i class="icon-question-sign"></i></a>
                </td><td colspan=2><%=entity.get(StateConstants.APP_ID)%></td></tr>
            <tr><td nowrap><b>Architecture</b>
                <a href="#" id="archPop" rel="popover" data-content="The architecture identifies the framework used to build the deployed applications and most importantly, the Traffic Check URI utilized to determine if the application is up and running." data-original-title="Architecture"><i class="icon-question-sign"></i></a>
                </td><td><%=entity.get(StateConstants.ARCHITECTURE)%></td></tr>
            <tr><td nowrap><b>Active Manifest</b>
                <a href="#" id="manifestPop" rel="popover" data-content="The active manifest (or build) is the manifest last deployed and available on great than 90% of the pool." data-original-title="Active Manifest"><i class="icon-question-sign"></i></a>
                </td><td colspan=2><%=StringUtils.defaultString(entity.get(StateConstants.ACTIVE_MANIFEST_REF), "Never deployed")%></td></tr>
            <tr><td nowrap><b>Last Deploy</b>
                <a href="#" id="lastdeployPop" rel="popover" data-content="The last deployment time is based on the last time the active manifest was updated." data-original-title="Last Deployment"><i class="icon-question-sign"></i></a>
                </td><td colspan=2><%=StringUtils.defaultString(entity.get(StateConstants.ACTIVE_MANIFEST_DATE), "n/a")%></td></tr>
            <tr><td nowrap><b>Instances</b></td><td>
                <a href="/reparo/serviceInstances/<%=ServletUtils.urlEncode(entity.getName())%>"><i class="icon-th-large"></i> <%=entity.get(StateConstants.SIZE)%></a>
                &nbsp; &nbsp; &nbsp; &nbsp;
                <a href="/reparo/applicationServices/health/<%=ServletUtils.urlEncode(entity.getName())%>"><i class="icon-heart"></i> Health &amp; Topology</a>
                &nbsp; &nbsp; &nbsp; &nbsp;
                <a href="/reparo/serviceInstances/<%=ServletUtils.urlEncode(entity.getName())%>?page=/dashboard/instancesphysical.jsp"><i class="icon-hdd"></i> Physical Distribution</a>
            </td></tr>

            <% if (appmon != null) { %>
                <tr><td nowrap><b>Health</b></td><td>
                    <div class="progress">
                        <div class="bar bar-success" style="width:<%=appmon.get("healthPercent")%>%"><%=appmon.get("healthPercent")%>%</div>
                        <div class="bar bar-info" style="width:<%=appmon.get("warnPercent")%>%"><%=appmon.get("warnPercent")%>%</div>
                        <div class="bar bar-danger" style="width:<%=appmon.get("downPercent")%>%"><%=appmon.get("downPercent")%>%</div>
                    </div>
                </td></tr>
            <% } %>

            <tr><td nowrap><b>Approximate Cost</b>
                <a href="#" id="costPop" rel="popover" data-content="The cost per month is approximate and calculated at num_instances * hrs/month * hourly_rate * size_of_instances.  The current cost is $<%=PaasContext.getProperty("cost.hour")%>/hour for a size_1 compute." data-original-title="Approximate Cost"><i class="icon-question-sign"></i></a>
                </td><td colspan=2><span style="color:#006600">$<b><%=entity.get(StateConstants.COST)%></b></span>/month</td></tr>

            <tr><td nowrap><b>Managed By</b>
                <a href="#" id="ownerPop" rel="popover" data-content="The managed by attribute identifies the PAAS service that manages the service instances of this application." data-original-title="Managed By"><i class="icon-question-sign"></i></a>
                </td><td colspan=2><%=StringUtils.defaultString(entity.get(StateConstants.MANAGEDBY), "Unmanaged")%></td></tr>
            <tr><td nowrap><b>Web Tier</b>
                <a href="#" id="webPop" rel="popover" data-content="Load balancer that handles client requests and provides multi-region load balancing.  It also provides SSL termination and other client protocol interfaces." data-original-title="Web Tiers"><i class="icon-question-sign"></i></a>
            </td><td colspan=2>
            <%
            if (entity.getChildren("webTiers") != null) {
                for (Entity webTier : entity.getChildren("webTiers")) {
            %>
                    <%=webTier.get("fqdn")%> 
            <%
                }
            } else { 
            %>
                none
            <% } %>
            </tr>
            </table></div>
        </div>
    </div>
    <%@include file="helpers/activity.jsp"%>
<% 
}
%>
<%@include file="../apifooter.jsp"%>
