<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="apps" />
</jsp:include>
<%
String loggedUser = (String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result != null) {
    Entity entity = result.getSingle();
    Entity health = entity.getSingleChild("health");
    pageContext.setAttribute("app", entity);
    pageContext.setAttribute("label", it.getLabel());
%>
    <%@include file="helpers/appheader.jsp"%>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-road"></i>
                Application Service
        </div>
        <div class="box-table">
            <div class="content-inner">
            <div style="margin:10px auto 10px auto;width:200px;">
               <a class="btn btn-info btn-large" href="#" onClick="markInUse()">Mark In Use</a>
            </div>
            <table class="table table-condensed">
            <tr><td nowrap><b>Class Of Service</b></td>
                <td><%=entity.get("classOfService")%></td></tr>
            <tr valign=top><td nowrap><b>Application Status</b></td><td colspan=2>
                <% if ("live".equalsIgnoreCase(entity.get(StateConstants.STATUS))) { %>
                    <span class="label label-success">live</span>
                <% } else { %>
                    <span class="label label-warning"><%=entity.get("status")%></span> &nbsp;
                    <i class="icon-bullhorn"></i> This application is not being monitored by the SEC.
                <% } %>
            </td></tr>
            <% if (!StringUtils.isBlank(entity.get("contact"))) { %>
                <tr><td nowrap><b>Team Contact</b></td><td colspan=2>
                    <i class="icon-user"></i> <%=entity.get("contact")%> &nbsp;
                    <i class="icon-headphones"></i> <%=entity.get("contactnumber")%> &nbsp;
                    <i class="icon-envelope"></i> <%=ServletUtils.formatEmail(entity.get("teamdl"))%>
                </td></tr>
            <% } else if (!StringUtils.isBlank(entity.get("userid"))) {%>
                <tr><td nowrap><b>Team Contact</b></td><td colspan=2>
                    <i class="icon-user"></i><%=entity.get("userid")%> &nbsp;
                </td></tr>
            <% } %>
            <% if (!StringUtils.isBlank(entity.get("escalation"))) { %>
                <tr><td nowrap><b>Escalation Contact</b></td><td colspan=2>
                    <i class="icon-user"></i> <%=entity.get("escalation")%> &nbsp;
                    <i class="icon-headphones"></i> <%=entity.get("escalationnumber")%>
                </td></tr>
            <% } %>
            <% if (!StringUtils.isBlank(entity.get(StateConstants.ACCOUNT_LABEL))) { %>
                <tr><td nowrap><b>Account</b></td><td colspan=2>
                    <i class="icon-user"></i> <%=entity.get(StateConstants.ACCOUNT_LABEL)%> &nbsp;
                    <i class="icon-envelope"></i> <%=ServletUtils.formatEmail(entity.get(StateConstants.ACCOUNT_DL))%>
                </td></tr>
            <% } %>
            <tr><td nowrap><b>Environment</b></td>
                <td colspan=2><%=entity.get("environment")%></td></tr>
            <tr><td nowrap><b>Nugget</b>
                <a href="#" id="nuggetPop" rel="popover" data-content="The nugget uniquely identifies the application service being deployed and corresponds with the deliverable utilized by CAL and the identity service." data-original-title="Nugget"><i class="icon-question-sign"></i></a>
            </td><td colspan=2><%=entity.get("nugget")%></td></tr>
            <tr><td nowrap><b>Application ID</b>
                <a href="#" id="appidPop" rel="popover" data-content="The application ID comes from the AR system and identifies the service owner." data-original-title="Application ID"><i class="icon-question-sign"></i></a>
                </td><td colspan=2><%=entity.get("appId")%></td></tr>
            <tr><td nowrap><b>Architecture</b>
                <a href="#" id="archPop" rel="popover" data-content="The architecture identifies the framework used to build the deployed applications and most importantly, the Traffic Check URI utilized to determine if the application is up and running." data-original-title="Architecture"><i class="icon-question-sign"></i></a>
                </td><td><%=entity.get("architecture")%></td></tr>
            <tr><td nowrap><b>Active Manifest</b>
                <a href="#" id="manifestPop" rel="popover" data-content="The active manifest (or build) is the manifest last deployed and available on great than 90% of the pool." data-original-title="Active Manifest"><i class="icon-question-sign"></i></a>
                </td><td colspan=2><%=StringUtils.defaultString(entity.get("active-manifest-ref"), "Never deployed")%></td></tr>
            <tr><td nowrap><b>Last Deploy</b>
                <a href="#" id="lastdeployPop" rel="popover" data-content="The last deployment time is based on the last time the active manifest was updated." data-original-title="Last Deployment"><i class="icon-question-sign"></i></a>
                </td><td colspan=2><%=StringUtils.defaultString(entity.get("active-manifest-date"), "n/a")%></td></tr>
            <tr><td nowrap><b>Instances</b></td><td>
                <a href="/reparo/serviceInstances/<%=ServletUtils.urlEncode(entity.getName())%>"><i class="icon-th-large"></i> <%=entity.get("size")%></td></tr>
            </table></div>
        </div>
    </div>
    
    <script type="text/javascript">
        function updateCB(ss, method) {
            if (ss.JSON.status !== undefined && ss.JSON.status.status == "OK") {
                handleSuccess(ss.JSON.status.message);
            }
        }
        
        function markInUse() {
            SS.call("applicationServices/markinuse",
            {   
        		'serviceid': '<%=URLDecoder.decode(entity.getName(), "UTF-8")%>',
        		'loggedinuser' : '<%= loggedUser %>'
            },
              updateCB);
        }
    </script>
<% 
} 
%>
<%@include file="../apifooter.jsp"%>
