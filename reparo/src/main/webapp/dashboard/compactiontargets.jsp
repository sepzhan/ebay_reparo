<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.api.Assets" %>
<%@page import="java.util.Collections" %>
<%@page import="java.util.List" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.HashMap" %>
<%@page import="com.ebay.cloud.reparo.util.LOG" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="org.apache.commons.lang.StringEscapeUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="filter" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2062665,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
//]]>
</script>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result == null) {
%>
    No instances associated with the application service.
<% } else { 
%>
	<table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><b>Instances</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), '');"><h4><%=result.getTotalNum()%></h4></div></td>
    <td style="text-align:center"><b>Healthy</b><br/><div class="btn btn-success btn-small" onclick="$.uiTableFilter($('#dTable'), 'OK', ['State']);"><h4><%=result.countEntities("health", "OK")%></h4></div></td>
    <td style="text-align:center"><b>Warning</b><br/><div class="btn btn-warning btn-small" onclick="$.uiTableFilter($('#dTable'), 'WARNING', ['State']);"><h4><%=result.countEntities("health", "WARNING")%></h4></div></td>
    <td style="text-align:center"><b>Down</b><br/><div class="btn btn-danger btn-small" onclick="$.uiTableFilter($('#dTable'), 'DOWN', ['State']);"><h4><%=result.countEntities("health", "DOWN")%></h4></div></td>
    </tr></tbody></table>
    <table class="table table-condensed table-nonfluid"><tbody><b>Distribution by total number of windows vms on the hypervisor</b><tr>
    <td style="text-align:center"><b>1 - Instances </b><br/><div class="btn btn-success btn-small" onclick="$.uiTableFilter($('#dTable'), '1', ['HypervisorWindowsVMCount']);"><h4><%=result.countEntities("windowsCount", "1")%></h4></div></td>
    <td style="text-align:center"><b>2 - Instances </b><br/><div class="btn btn-success btn-small" onclick="$.uiTableFilter($('#dTable'), '2', ['HypervisorWindowsVMCount']);"><h4><%=result.countEntities("windowsCount", "2")%></h4></div></td>
    <td style="text-align:center"><b>3 - Instances </b><br/><div class="btn btn-success btn-small" onclick="$.uiTableFilter($('#dTable'), '3', ['HypervisorWindowsVMCount']);"><h4><%=result.countEntities("windowsCount", "3")%></h4></div></td>
    <td style="text-align:center"><b>4 - Instances </b><br/><div class="btn btn-success btn-small" onclick="$.uiTableFilter($('#dTable'), '4', ['HypervisorWindowsVMCount']);"><h4><%=result.countEntities("windowsCount", "4")%></h4></div></td>
    <td style="text-align:center"><b>5 - Instances </b><br/><div class="btn btn-success btn-small" onclick="$.uiTableFilter($('#dTable'), '5', ['HypervisorWindowsVMCount']);"><h4><%=result.countEntities("windowsCount", "5")%></h4></div></td>
    <td style="text-align:center"><b>6 - Instances </b><br/><div class="btn btn-success btn-small" onclick="$.uiTableFilter($('#dTable'), '6', ['HypervisorWindowsVMCount']);"><h4><%=result.countEntities("windowsCount", "6")%></h4></div></td>
    <td style="text-align:center"><b>7 - Instances </b><br/><div class="btn btn-success btn-small" onclick="$.uiTableFilter($('#dTable'), '7', ['HypervisorWindowsVMCount']);"><h4><%=result.countEntities("windowsCount", "7")%></h4></div></td>
    <td style="text-align:center"><b>8 - Instances </b><br/><div class="btn btn-success btn-small" onclick="$.uiTableFilter($('#dTable'), '8', ['HypervisorWindowsVMCount']);"><h4><%=result.countEntities("windowsCount", "8")%></h4></div></td>
    <td style="text-align:center"><b>9 - Instances </b><br/><div class="btn btn-success btn-small" onclick="$.uiTableFilter($('#dTable'), '9', ['HypervisorWindowsVMCount']);"><h4><%=result.countEntities("windowsCount", "9")%></h4></div></td>
    <td style="text-align:center"><b>10 - Instances </b><br/><div class="btn btn-success btn-small" onclick="$.uiTableFilter($('#dTable'), '10', ['HypervisorWindowsVMCount']);"><h4><%=result.countEntities("windowsCount", "10")%></h4></div></td>
    </tr>
    <tr><td style="text-align:center"><b>Non-stratus - Instances </b><br/><div class="btn btn-danger btn-small" onclick="$.uiTableFilter($('#dTable'), 'n/a', ['HypervisorWindowsVMCount']);"><h4><%=result.countEntities("windowsCount", "n/a")%></h4></div></td>
    </tr></tbody></table>
     	

    <table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead>
    <tr><td><input type="checkbox" name="multiselecttargets" id="select-all"></td>
    <td><div class="navcog"><%@include file="helpers/compactionmultiinstancecog.jsp"%></div></td>
    <th nowrap>State</th><th nowrap>Service Instance</th>
    <th nowrap>Asset</th><th>HypervisorWindowsVMCount</th>
    <th nowrap>Load Balancer <a href="#" id="lbPop" rel="popover" data-placement="bottom" data-content="Production instances will show: serving traffic, disabled (the instance is enabled by the software is failing VI), outOfService (disabled in the loadbalancer), or n/a (not configured in any loadbalancer)" data-original-title="Load Balancer Status"><i class="icon-question-sign"></i></a></th>
    <th nowrap>Admin Status <a href="#" id="adminPop" rel="popover" data-placement="bottom" data-content="The admin status is correlated to the operational status with: SACHECK, CMCHECK, and BRCHECK indicating that the node is awaiting an automated or manual operational repair." data-original-title="Administrative Status"><i class="icon-question-sign"></i></a></th>
    <th nowrap>Asset <a href="#" id="assetPop" rel="popover" data-placement="bottom" data-content="The asset status is one of: live | prep | sunset.  Only nodes that are live are monitored by operations." data-original-title="Asset Status"><i class="icon-question-sign"></i></a></th>
    </tr></thead><tbody>
    <%
    for (Entity entity : result.getResult()) {
        pageContext.setAttribute("entity", entity);
    %>
        <tr valign=top>
        <%-- <th><input type="checkbox" name="targets" value="<%= entity.get(StateConstants.IP)%>"></th> --%>
        <% if (!"n/a".equalsIgnoreCase(entity.get("windowsCount"))) { %>
        <th><input type="checkbox" name="targets" value="<%=entity.get(StateConstants.IP)%>"></th>
        <%} else {%>
        	<th><input type="checkbox" disabled name="targets" value="<%=entity.get(StateConstants.IP)%>"></th>
        <%} %>
        <th><div class="navcog"><%@include file="helpers/compactioninstancecog.jsp"%></div></th>
        <td><%@include file="helpers/instancestate.jsp"%></td>
        <td nowrap><a href="/reparo/serviceInstances/details/<%=ServletUtils.urlEncode(entity.getName())%>"><%=entity.get(StateConstants.FQDN)%></a>
        <span style="float:right">
        <script type="text/javascript">
        document.write(writeSaveBox("inst:<%=entity.get(StateConstants.FQDN)%>"));
        </script></span>
        </td>       
        <td>
            <% if (entity.contains(StateConstants.ASSETID)) { 
            	
            	%>
                <a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=entity.get(StateConstants.RACKID)%>/<%=entity.get(StateConstants.ASSETID)%>"><%=entity.get(StateConstants.ASSETID)%></a>
            <% } else { %>
                <%=entity.get(StateConstants.IP)%>
            <% } %>
        </td>
        <td><% 
       %>	
    	<%=entity.get("windowsCount")%>
        </td>
        <td><%@include file="helpers/lbstatus.jsp"%></td>
        <td><%=entity.get(StateConstants.ADMIN_STATUS)%></td>	
        <td>
            <% if ("live".equalsIgnoreCase(entity.get(StateConstants.ASSET_STATUS))) { %>
                <span class="label label-success">live</span>
            <% } else { %>
                <span class="label label-warning"><%=entity.get(StateConstants.ASSET_STATUS)%></span>
            <% } %>
        </td></tr>
    <% } %>
    </tbody></table>
<% } %>
</div>
<script type="text/javascript">
$("#dTable").tablesorter();
</script>
<%@include file="../apifooter.jsp"%>
