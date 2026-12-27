<%@page import="java.util.List" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.HashMap" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ConverterUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%
if (pageContext.getAttribute("server") != null) {
    Entity nodeasset = (Entity)pageContext.getAttribute("asset");
    Entity nodeserver = (Entity)pageContext.getAttribute("server");
    pageContext.setAttribute("entity", nodeserver);
%>
		<input type="hidden" value='<%=nodeserver.get(StateConstants.FQDN)%>' id="nodeServerFqdnForTenants">
		<input type="hidden" value='<%=nodeserver.getName()%>' id="nodeServerNameForTenants">
		<input type="hidden" value='<%=!StateServerUtil.isUnknownHypervisor(nodeserver)%>' id="isKnownHypervisor">

        <div class="span11 box" style="margin:4px">
            <div class="box-header" style="background:#EFEFEF">
                <i class="icon-certificate"></i> Node Server
                <span style="float:right">
                <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU))) { %>
                    <a title="Edit Asset Server in CMS" href="/reparo/cms/NodeServer/<%=nodeserver.getName()%>"><small><i class="icon-edit"></i>edit</small></a> &nbsp;
                <% } %>
                </span>
            </div>
            <div class="box-table">
                <div class="content-inner">
                <table class="table table-condensed">
                <tr><td class="span3"><b>Server</b></td><td><%=nodeserver.get(StateConstants.FQDN)%>
                    <% if ("true".equalsIgnoreCase(nodeserver.get(StateConstants.LOCKED_WSM))) { %>
                        <span class="label label-warning">Code Rolling</span>
                    <% } %>
                </td></tr>
                <tr><td><b>Created</b></td>
                    <td><%=StringUtils.defaultString(nodeserver.get(StateConstants.CREATED))%></td></tr>
                <% if (nodeasset != null) { %>
                    <tr><td><b>IP</b></td>
                        <td><a href="/reparo/servers/<%=nodeserver.getName()%>?assetid=<%=nodeasset.getName()%>&rackid=<%=nodeasset.get(StateConstants.RACKID)%>"><%=nodeserver.getName()%></a>
                        <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                            <a class="btn btn-mini" rel="popover" href="ssh://<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)+"@"+nodeserver.get(StateConstants.FQDN)%>">SSH To Server</a></td>
                        <% } %>
                    </tr>
                <% } %>
                <% if (nodeserver.contains(StateConstants.INSTANCE_ID)) { %>
                    <tr><td><b>Service</b></td>
                        <td><a href="/reparo/serviceInstances/details/<%=nodeserver.get(StateConstants.INSTANCE_ID)%>"><%=nodeserver.get(StateConstants.APPSERVICE)%></a></td></tr>
                <% } %>
                <% if (nodeserver.contains(StateConstants.ARCHITECTURE)) { %>
                    <tr><td><b>Architecture</b></td>
                        <td><%=nodeserver.get(StateConstants.ARCHITECTURE)%></td></tr>
                <% } %>
                <tr><td><b>Admin Status</b></td><td>
                    <% if ("NORMAL".equalsIgnoreCase(nodeserver.get(StateConstants.ADMINSTATUS))) { %>
                        <span class="alert-success">NORMAL</span>
                    <% } else if ("SACHECK".equalsIgnoreCase(nodeserver.get(StateConstants.ADMINSTATUS))) { %>
                        <span class="alert-error">SACHECK</span>
                    <% } else { %>
                        <span class="alert-info"><%=nodeserver.get(StateConstants.ADMINSTATUS)%></span>
                    <% } %>
                    <% if (nodeserver.contains(StateConstants.PINGSTATUS)) { %>
                        &nbsp; &nbsp;
                        <% if ("true".equals(nodeserver.get(StateConstants.PINGSTATUS))) { %>
                           <span class="alert-success"><i class="icon-thumbs-up"></i> ping</span>
                        <% } else { %>
                            <span class="alert-error"><i class="icon-thumbs-down"></i> no ping</span>
                        <% } %>
                    <% } %>
                    <% if (nodeserver.contains("pingtarget")) { %>
                        &nbsp; &nbsp;
	                    <span class="hidden node_server_ping_up alert-success"><i class="icon-thumbs-up"></i> ping</span>
	                    <span class="hidden node_server_ping_down alert-error"><i class="icon-thumbs-down"></i> no ping</span>
                     <% } %>

                     &nbsp; &nbsp; <a class="node-port-status-checking" href="javascript:{}" onclick="checkPortStatus('<%=nodeasset.get(StateConstants.ETHMAC)%>', 'node-port-status-checking', 'node-port-status-checking-result')"><i class="icon-check" style="margin-right:2px"></i>Check Port Status</a>
                     &nbsp; &nbsp; <a class="node-salt-status-checking" href="javascript:{}" onclick="checkSaltStatus('<%=nodeserver.get(StateConstants.FQDN)%>', 'node-salt-status-checking', 'node-salt-status-checking-result')"><i class="icon-check" style="margin-right:2px"></i>Check Salt</a>
                 	
                 	<div class="node-port-status-checking-result-container hidden">
	                 	<span style="float:right">
			 				<button type="button" class="close" style="font-size:36px;margin-top:8px;margin-right:8px" onclick="closePortStatus('node-port-status-checking-result-container', 'node-port-status-checking')">&times;</button>
						</span>
                 		<div class="node-port-status-checking-result"></div>
                 	</div>
                 	
					<div class="node-salt-status-checking-result-container hidden">
	                 	<span style="float:right">
			 				<button type="button" class="close" style="font-size:36px;margin-top:8px;margin-right:8px" onclick="closePortStatus('node-salt-status-checking-result-container', 'node-salt-status-checking')">&times;</button>
						</span>
                 		<div class="node-salt-status-checking-result"></div>
                 	</div>
                 	
                 	
                </td></tr>
                <tr><td><b>Asset Status</b></td><td>
                    <% if ("live".equalsIgnoreCase(nodeserver.get(StateConstants.ASSETSTATUS))) { %>
                        <span class="label label-success">live</span>
                    <% } else { %>
                        <span class="label label-warning"><%=nodeserver.get(StateConstants.ASSETSTATUS)%></span>
                    <% } %>
                </td></tr>
                <tr><td><b>Datacenter</b></td>
                    <td><%=StringUtils.defaultString(nodeserver.get(StateConstants.DATACENTER))%></td></tr>
                <tr><td><b>Type</b></td>
                    <td>
                    <% if (!"unknown".equalsIgnoreCase(nodeserver.get(StateConstants.COMPUTETYPE))) { %>
                        <%=StringUtils.defaultString(nodeserver.get(StateConstants.COMPUTETYPE))%>
                    <% } else { %>
                        <%=StringUtils.defaultString(nodeserver.get(StateConstants.TYPE))%>
                    <% } %>
                    </td></tr>
                <tr><td><b>OS Profile</b></td>
                    <td>
                    <% if (nodeserver.contains("ostype")) { %>
                        <%=nodeserver.get("ostype")%> / <%=nodeserver.get("osver")%>
                    <% } else { %>
                        <%=nodeserver.get(StateConstants.OSPROFILE)%>
                    <% } %>
                    </td></tr>
                <tr><td><b>OS Version</b></td>
                    <td>
                    <%=StringUtils.defaultString(nodeserver.get("os"))%>&nbsp;
                    <%=StringUtils.defaultString(nodeserver.get("osversion"))%>
                    </td></tr>
                <tr><td><b>Updated</b></td>
                    <td><%=StringUtils.defaultString(nodeserver.get(StateConstants.UPDATED))%></td></tr>
                <% if (nodeserver.contains(StateConstants.AVAILABLECAPACITY)) { %>
                    <tr><td><b>Capacity</b></td><td>
                        <%=nodeserver.get(StateConstants.USEDCAPACITY)%> Used /
                        <%=nodeserver.get(StateConstants.AVAILABLECAPACITY)%> Available /
                        <%=nodeserver.get(StateConstants.TOTALCAPACITY)%> Total
                    </td></tr>
                <% } %>
                <% if (nodeserver.get("manager") != null) { %>
                    <tr><td><b>Manager</b></td><td>
                        <%=nodeserver.get("manager")%>
                    </td></tr>
                <% } %>
                <% if (nodeserver.contains("instance")) { %>
                    <tr><td><b>Instance</b></td><td>
                        <a href="/reparo/serviceInstances/details/<%=nodeserver.get("instancePath")%>"><%=nodeserver.get("instance")%></a>
                    </td></tr>
                <% } %>
                <% if (nodeserver.contains("contact")) { %>
                    <tr valign=top><td nowrap><b>Team Contact</b></td><td>
                        <i class="icon-user"></i> <%=nodeserver.get("contact")%> &nbsp; 
                        <i class="icon-headphones"></i> <%=nodeserver.get("contactnumber")%> &nbsp;
                        <i class="icon-envelope"></i> <%=ServletUtils.formatEmail(nodeserver.get("teamdl"))%>
                    </td></tr>
                <% } %>
                <% if (nodeserver.contains("escalation")) { %>
                    <tr valign=top><td nowrap><b>Escalation Contact</b></td><td colspan=2>
                        <i class="icon-user"></i> <%=nodeserver.get("escalation")%> &nbsp;
                        <i class="icon-headphones"></i> <%=nodeserver.get("escalationnumber")%>
                    </td></tr>
                <% } %>
                <% if (!StringUtils.isBlank(nodeserver.get(StateConstants.ACCOUNT_LABEL))) { %>
                    <tr valign=top><td nowrap><b>Account</b></td><td colspan=2>
                        <i class="icon-user"></i> <%=nodeserver.get(StateConstants.ACCOUNT_LABEL)%> &nbsp;
                        <i class="icon-envelope"></i> <%=ServletUtils.formatEmail(nodeserver.get(StateConstants.ACCOUNT_DL))%>
                    </td></tr>
                <% } %>
                <% if (!StringUtils.isBlank(nodeserver.get("vcluster-label"))) { %>
                    <tr valign=top><td nowrap><b>Vcluster</b></td><td colspan=2>
                        <%=nodeserver.get("vcluster-label")%> &nbsp;
                        <%=StringUtils.defaultString(nodeserver.get("vcluster-description"))%>
                    </td></tr>
                <% } %>
                <% if (PaasContext.getProperty("computetype." + nodeserver.get("computetype") + ".name") != null) { %>
                    <tr valign=top><td nowrap><b>Compute Support</b></td><td>
                        <i class="icon-user"></i> <a target=_blank href="<%=PaasContext.getProperty("computetype." + nodeserver.get("computetype") + ".website")%>"><%=PaasContext.getProperty("computetype." + nodeserver.get("computetype") + ".name")%></a> &nbsp;
                        <i class="icon-envelope"></i> <%=ServletUtils.formatEmail(PaasContext.getProperty("computetype." + nodeserver.get("computetype") + ".email"))%>
                    </td></tr>
                <% } %>
                </table>
                </div>
            </div>
        </div>
    <% if (nodeserver.contains(StateConstants.SHERLOCK_CPU_STATUS) &&
        nodeserver.contains(StateConstants.SHERLOCK_MEMORY_STATUS) &&
        nodeserver.contains(StateConstants.SHERLOCK_DISK_STATUS)) { %>
        <div id='cpureport' class="spline-chart-border"></div>
        <div id='memoryreport' class="spline-chart-border"></div>
        <div id='diskreport' class="spline-chart-border"></div>
        <script type='text/javascript'>
    
        $(function () {
            REPAROUTIL.createChart("cpureport",
                <%=nodeserver.get(StateConstants.SHERLOCK_CPU_STATUS)%>,
                'CPU Usage % (Last 2hrs)', 'CPU Usage',
                <%=nodeserver.contains("avgcpustatus") ? nodeserver.get("avgcpustatus") : null%>);
            REPAROUTIL.createChart("memoryreport",
                <%=nodeserver.get(StateConstants.SHERLOCK_MEMORY_STATUS)%>,
                'Memory Usage (Last 2hrs)', 'Memory Usage',
                <%=nodeserver.contains("avgmemorystatus") ? nodeserver.get("avgmemorystatus") : null%>);
            REPAROUTIL.createChart("diskreport",
                <%=nodeserver.get(StateConstants.SHERLOCK_DISK_STATUS)%>,
                'Disk Used % (Last 2hrs)', 'Disk Used',
                <%=nodeserver.contains("avgdiskstatus") ? ConverterUtils.readableSize(Long.valueOf(nodeserver.get("avgdiskstatus")), false) : null %>);
        });
        </script>
    <% } %>
    
    
	    <% if (nodeserver.contains("sherlockHealthCheck")) { %>
	        <div class="hidden cpureport" id='cpureport' class="spline-chart-border"></div>
	        <div class="hidden memoryreport" id='memoryreport' class="spline-chart-border"></div>
	        <div class="hidden memoryreport" id='diskreport' class="spline-chart-border"></div>
	    <% } %>
    
<% } %>
