<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="java.util.List" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.HashMap" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="racks" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ?  null : it.getResult());
if (result == null) {
%>
    <b>Server not found.</b>
<% 
} else {
    Entity server = result.getSingle();
    pageContext.setAttribute("server", server);
    String tyear=server.get("techrefresh_year");
    String tmonth=server.get("techrefresh_month");
    String tbucket=server.get("techrefresh_bucket");
    String tsubBucketName=server.get("techrefresh_sub_bucket");
    String tDateScheduled=server.get("techrefresh_date_scheduled");
    String tNextStep=server.get("techrefresh_next_step");
%>
    <div class="span11 thumbnail" style="margin:4px">
        <h4 style="display:inline"><%=server.getName()%></h4>
            <span style="float:right">
            <script type="text/javascript">
            <% if (StateServerUtil.isVM(server)) { %>
                document.write(writeSaveBox("vm:<%=server.get(StateConstants.FQDN)%>"));
            <% } else { %>
                document.write(writeSaveBox("server:<%=server.getName()%>"));
            <% } %>
            </script>
            </span>
            <div class="navcog" style="margin-left:40px"><ul class="nav nav-list">
                <li class="dropdown" id="iasset">
                <a class="btn dropdown-toggle" data-toggle="dropdown" href="#i-asset">
                <i class="icon-cog"></i> <b class="caret"></b></a>
                <ul class="dropdown-menu">
                <li><a target=_blank href="<%=PaasContext.getProperty("cms.rest.uri")%>/search?query=<%=server.getName()%>">CMS Browser</a></li>
                <li><a target=_blank href="<%=PaasContext.getProperty("odb.rest.uri")%>/search.do?query=<%=server.getName()%>">ODB Browser</a></li>
                <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                    <% if (!"BRCHECK".equals(server.get(StateConstants.ADMINSTATUS))) { %>
                        <li><a href="/reparo/servers/adminstatus/<%=server.getName()%>?rackid=<%=server.get(StateConstants.RACKID)%>&assetid=<%=server.get(StateConstants.ASSETID)%>&action=BRCHECK">Move to BRCHECK</a></li>
                    <% } %>
                    <% if (!"NORMAL".equals(server.get(StateConstants.ADMINSTATUS))) { %>
                        <li><a href="/reparo/servers/adminstatus/<%=server.getName()%>?rackid=<%=server.get(StateConstants.RACKID)%>&assetid=<%=server.get(StateConstants.ASSETID)%>&action=NORMAL">Move to NORMAL</a></li>
                    <% } %>
                    <% if (!"SACHECK".equals(server.get(StateConstants.ADMINSTATUS))) { %>
                        <li><a href="/reparo/servers/adminstatus/<%=server.getName()%>?rackid=<%=server.get(StateConstants.RACKID)%>&assetid=<%=server.get(StateConstants.ASSETID)%>&action=SACHECK">Move to SACHECK</a></li>
                    <% } %>
                    <% if (!StateServerUtil.hasVMs(server)) { %>
                	    <li><a href="/reparo/servers/reimageview/<%=server.getName()%>?rackid=<%=server.get(StateConstants.RACKID)%>&assetid=<%=server.get(StateConstants.ASSETID)%>">Reimage</a></li>
                    <% } %>
                <% } %>
                </ul></li>
            </ul></div>
             <% if (tyear != null) { %>
                 <span class="alert-error">
                 <% if (tNextStep != null) { %>
                	(<%=tNextStep%> scheduled on <%=tDateScheduled%> by Tech Refresh <%=tsubBucketName%>)
                 <% }else{ %>
                	(Tech Refresh scheduled on <%=tyear%>-<%=tmonth%> in <%=tbucket%> Rack: <%=tsubBucketName%>)
                 <% } %>
                 </span>
               <% } %>
          
    </div>

    <%@include file="helpers/nodeserver.jsp"%>
    
<% if (StateServerUtil.isVM(server) &&
    server.contains("manager") && 
    server.hasSingleChild("vm")) { %>
    <% Entity vm = server.getSingleChild("vm"); %>
        <div class="span11 box" style="margin:4px">
            <div class="box-header" style="background:#EFEFEF">
                <i class="icon-certificate"></i> Virtual Machine
            </div>
            <div class="box-table">
                <div class="content-inner">
                <table class="table table-condensed">
                    <% String vmcapacity = vm.get("vmcapacity");
                       if (StringUtils.isBlank(vmcapacity)) {
                    	   vmcapacity = "Unknown";
                       }
                       String vmfreespace = vm.get("vmfreespace"); 
                       if (StringUtils.isBlank(vmfreespace)) {
                    	   vmfreespace = "Unknown";
                       }
                       String vmguestmemoryusage = vm.get("vmguestmemusage");
                       if (StringUtils.isBlank(vmguestmemoryusage)) {
                    	   vmguestmemoryusage = "Unknown";
                       }
                       String vmguestos = vm.get("vmguestos");
                       if (StringUtils.isBlank(vmguestos)) {
                    	   vmguestos = "Unknown";
                       }
                       String vmipaddress = vm.get("vmipaddress");
                       if (StringUtils.isBlank(vmipaddress)) {
                    	   vmipaddress = "Unknown";
                       }
                       String vmmaxcpuusage = vm.get("vmmaxcpuusage");
                       if (StringUtils.isBlank(vmmaxcpuusage)) {
                    	   vmmaxcpuusage = "Unknown";
                       }
                       String vmmaxmemoryusage = vm.get("vmmaxmemoryusage");
                       if (StringUtils.isBlank(vmmaxmemoryusage)) {
                    	   vmmaxmemoryusage = "Unknown";
                       }
                       String vmmemory = vm.get("vmmemory");
                       if (StringUtils.isBlank(vmmemory)) {
                    	   vmmemory = "Unknown";
                       }
                       String vmnumcpu = vm.get("vmnumcpu");
                       if (StringUtils.isBlank(vmnumcpu)) {
                    	   vmnumcpu = "Unknown";
                       }
                       String vmoverallcpuusage = vm.get("vmoverallcpuusage");
                       if (StringUtils.isBlank(vmoverallcpuusage)) {
                    	   vmoverallcpuusage = "Unknown";
                       }
                       String vmpowerstate = vm.get("vmpowerstate");
                       if (StringUtils.isBlank(vmpowerstate)) {
                    	   vmpowerstate = "Unknown";
                       }
                       String vmuptime = vm.get("vmuptime");
                       if (StringUtils.isBlank(vmuptime)) {
                    	   vmuptime = "Unknown";
                       }
                     %>
                <tr><td><b>Capacity</b></td>
                    <td><%=vmcapacity%></td></tr>                   
                <tr><td><b>Free Space</b></td>
                    <td><%=vmfreespace%></td></tr>
                <tr><td><b>Guest Memory Usage</b></td>
                    <td><%=vmguestmemoryusage%></td></tr>                    
                <tr><td><b>Guest OS</b></td>
                    <td><%=vmguestos%></td></tr>                    
                <tr><td><b>IP Address</b></td>
                    <td><%=vmipaddress%></td></tr>
                <tr><td><b>Maximum CPU Usage</b></td>
                    <td><%=vmmaxcpuusage%></td></tr>                    
                <tr><td><b>Maximum Memory Usage</b></td>
                    <td><%=vmmaxmemoryusage%></td></tr>                    
                <tr><td><b>Memory</b></td>
                    <td><%=vmmemory%></td></tr>                  
                <tr><td><b>Number of CPUs</b></td>
                    <td><%=vmnumcpu%></td></tr>
                <tr><td><b>Overall CPU Usage</b></td>
                    <td><%=vmoverallcpuusage%></td></tr>      
                <tr><td><b>Power State</b></td>
                    <td><%=vmpowerstate%></td></tr>                    
                <tr><td><b>Up Time</b></td>
                    <td><%=vmuptime%></td></tr>
                </table>
                </div>
            </div>
        </div>
    <% } %>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
