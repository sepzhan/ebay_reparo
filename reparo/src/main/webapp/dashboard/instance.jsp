<%@page import="java.net.URLEncoder" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.ConverterUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="apps" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2062654,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
//]]>
</script>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result != null) {
    Entity entity = result.getResult().get(0);
    pageContext.setAttribute("entity", entity);
%>
    <div class="span11 thumbnail" style="margin:4px">
        <%@include file="helpers/instancestate.jsp"%>
        <h4 style="display:inline"><%=entity.get(StateConstants.FQDN)%></h4>
        <span style="float:right">
        <script type="text/javascript">
        document.write(writeSaveBox("inst:<%=entity.get(StateConstants.FQDN)%>"));
        </script>
        </span>
        <div class="navcog" style="margin-left:40px">
            <%@include file="helpers/instancecog.jsp"%>
        </div>
        
    </div>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-th-large"></i>
                Service Instance
        </div>
        <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed">
            <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <tr valign=top><td><b>Instance</b></td><td><%=entity.getName()%>
                    <% if (entity.contains(StateConstants.LOCKED_WSM) && "true".equalsIgnoreCase(entity.get(StateConstants.LOCKED_WSM))) { %>
                        <span class="label label-warning">Code Rolling</span>
            	    <% } %>
                </td></tr>
            <% } %>
            <tr valign=top><td><b>IP</b></td><td>
                <% if (entity.contains(StateConstants.ASSETID)) { %>
                    <a href="/reparo/servers/<%=entity.get(StateConstants.IP)%>?rackid=<%=URLEncoder.encode(entity.get(StateConstants.RACKID), "UTF-8")%>&assetid=<%=URLEncoder.encode(entity.get(StateConstants.ASSETID), "UTF-8")%>"><%=entity.get(StateConstants.IP)%></a>
                    &nbsp; &nbsp; <a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=entity.get(StateConstants.RACKID)%>/<%=entity.get(StateConstants.ASSETID)%>"><%=entity.get(StateConstants.ASSETID)%></a>
                <% } else { %>
                    <a href="/reparo/servers/<%=entity.get(StateConstants.IP)%>"><%=entity.get(StateConstants.IP)%></a>
                <% } %>
            </td></tr>
            <tr valign=top><td><b>OS</b></td><td>
            <%=entity.get(StateConstants.OSPROFILE)%>
            <% if (entity.contains("os")) { %>
                / <%=entity.get("os")%>
            <% } %>
            </td></tr>
            <tr valign=top><td nowrap><b>Current Manifest</b></td><td><%=StringUtils.defaultString(entity.get(StateConstants.ACTIVE_MANIFEST_CUR))%></td></tr>
            <tr valign=top><td nowrap><b>Load Balancer</b> <a href="#" id="lbPop" rel="popover" data-content="Production instances will show: serving traffic, disabled (the instance is enabled by the software is failing VI), outOfService (disabled in the loadbalancer), or n/a (not configured in any loadbalancer)" data-original-title="Load Balancer Status"><i class="icon-question-sign"></i></a></td>
            <td><%@include file="helpers/lbstatus.jsp"%><br/>
                <%
                if (entity.getChildren("services") != null) {
                    for (Entity service : entity.getChildren("services")) {
                        if (service.getChildren("pools") == null) {
                            continue;
                        }
                        for (Entity pool : service.getChildren("pools")) {
                            if (pool.getChildren("lbms") == null) {
                                continue;
                            }
                            for (Entity lbms : pool.getChildren("lbms")) {
                %>
                                <%=service.getName()%> [port: <%=service.get("port")%> lbip: <%=lbms.get("ipaddress")%>]
                <%
                            }
                        }
                    }
                }
                %>
            </td></tr>
            <tr valign=top><td nowrap><b>Service Health</b> <a href="#" id="servicePop" rel="popover" data-content="The service Validate Internals page indicates whether this is a healthy service available to take traffic." data-original-title="Service Health"><i class="icon-question-sign"></i></a></td>
            <td>
                <% if ("OK".equalsIgnoreCase(entity.get(StateConstants.SERVICE_HEALTHY))) { %>
                    <span class="alert-success">healthy</span>
                <% } else if ("WARNING".equalsIgnoreCase(entity.get(StateConstants.SERVICE_HEALTHY))) { %>
                    <span class="alert-info">unknown</span>
                <% } else { %>
                    <span class="alert-error">down</span>
                <% } %>
                <% if (entity.contains("ecv_uri")) { %>
                    &nbsp; &nbsp; <a target=_blank href="<%=entity.get("ecv_uri")%>">ECV check</a>
                <% } %>
            </td></tr>
            <tr valign=top><td nowrap><b>Admin Status</b> <a href="#" id="adminPop" rel="popover" data-content="The admin status is correlated to the operational status with: SACHECK, CMCHECK, and BRCHECK indicating that the node is awaiting an automated or manual operational repair." data-original-title="Administrative Status"><i class="icon-question-sign"></i></a></td>
            <td><%=entity.get(StateConstants.ADMIN_STATUS)%>
                <% if (entity.contains(StateConstants.PINGSTATUS)) { %>
                    &nbsp; &nbsp;
                    <% if ("true".equals(entity.get(StateConstants.PINGSTATUS))) { %>
                        <span class="alert-success"><i class="icon-thumbs-up"></i> ping</span>
                    <% } else { %>
                        <span class="alert-error"><i class="icon-thumbs-down"></i> no ping</span>
                    <% } %>
                <% } %>
            </td></tr>
            <% if ("OK".equals(entity.get(StateConstants.AGENTSTATUS)) &&
                entity.contains("agent_status_version")) { %>
                <tr valign=top><td nowrap><b>Agent</b></td>
                <td>Version <%=entity.get("agent_status_version")%> &nbsp; &nbsp;
                <span class="alert-success"><i class="icon-thumbs-up"></i> agent</span>
                &nbsp; &nbsp;
                <a target=_blank href="<%=PaasContext.getProperty("agents.query.scheme", "https")%>://<%=entity.get(StateConstants.FQDN)%>:<%=PaasContext.getProperty("agents.query.port", "12020")%>/health">System Metrics</a>
                </td></tr>
            <% } %>
            <tr valign=top><td><b>Asset Status</b> <a href="#" id="assetPop" rel="popover" data-content="The asset status is one of: live | prep | sunset.  Only nodes that are live are monitored by operations." data-original-title="Asset Status"><i class="icon-question-sign"></i></a></td>
            <td>
                <% if ("live".equalsIgnoreCase(entity.get(StateConstants.ASSET_STATUS))) { %>
                    <span class="label label-success">live</span>
                <% } else { %>
                    <span class="label label-warning"><%=entity.get(StateConstants.ASSET_STATUS)%></span>
                <% } %>
            </td></tr>
            <% if (entity.hasSingleChild("container") &&
                entity.contains(StateConstants.SERVICEINSTANCE_BM_NODESERVER)) { %>
                <tr valign=top><td nowrap><b>Container</b></td>
                <td><a target=_blank href="http://<%=entity.get(StateConstants.SERVICEINSTANCE_BM_NODESERVER)%>:<%=PaasContext.getProperty("docker.cadvisor.port", "8080")%>/">cAdvisor metrics</a></td></tr>
            <% } %>
            <tr valign=top><td nowrap><b>Datacenter</b></td>
            <td><%=entity.get(StateConstants.DATACENTER)%></td></tr>
            </table>
            </div>
        </div>
    </div>
    <% if (entity.hasSingleChild("container")) {
        pageContext.setAttribute("container", entity.getSingleChild("container"));
    %>
        <%@include file="helpers/container.jsp"%>
    <% } %>
    <% if (entity.contains(StateConstants.SHERLOCK_CPU_STATUS) && 
        entity.contains(StateConstants.SHERLOCK_MEMORY_STATUS) && 
        entity.contains(StateConstants.SHERLOCK_DISK_STATUS)) { %>
	    <div id='cpureport' class="spline-chart-border"></div> 
	    <div id='memoryreport' class="spline-chart-border"></div> 
	    <div id='diskreport' class="spline-chart-border"></div>
        <script type='text/javascript'> 
        
        $(function () {
            REPAROUTIL.createChart("cpureport", 
                <%=entity.get(StateConstants.SHERLOCK_CPU_STATUS)%>, 
                'CPU Usage % (Last 2hrs)', 'CPU Usage', 
                <%=entity.contains("avgcpustatus") ? entity.get("avgcpustatus") : null%>);
            REPAROUTIL.createChart("memoryreport", 
                <%=entity.get(StateConstants.SHERLOCK_MEMORY_STATUS)%>, 
                'Memory Usage (Last 2hrs)', 'Memory Usage', 
                <%=entity.contains("avgmemorystatus") ? entity.get("avgmemorystatus") : null%>);
            REPAROUTIL.createChart("diskreport", 
                <%=entity.get(StateConstants.SHERLOCK_DISK_STATUS)%>, 
                'Disk Used % (Last 2hrs)', 'Disk Used', 
                <%=entity.contains("avgdiskstatus") ? ConverterUtils.readableSize(Long.valueOf(entity.get("avgdiskstatus")), false) : null %>);
        });    
        </script>
    <% } %>
<%
}
%>
<%@include file="../apifooter.jsp"%>
