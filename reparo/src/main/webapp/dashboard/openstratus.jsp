<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@include file="../header.jsp"%>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null) ? null : it.getResult());
%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="openstratus" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2062658,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
//]]>
</script>
<div class="resultdata">
<% if (result == null) { %>
    <b>No servers found/indexed.</b>
<% } else { %>
    <span style="float:right;font-size:.8em">
        Last Indexed: <%=DateUtil.format(result.getIndexTime())%>
    </span>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><b>Nova Servers</b><br/><div class="btn btn-small" onclick="filterContent('all');"><h4><%=result.getTotalNum()%></h4></div></td>
    <td style="text-align:center"><b>Ticketed</b><br/><div class="btn btn-warning btn-small" onclick="$.uiTableFilter($('#sTable'), 'ticket', ['Name']);"><h4><%=result.countContains(StateConstants.TICKET)%></h4></div></td>
    <td style="text-align:center"><b>Faulty</b><br/><div class="btn btn-danger btn-small" onclick="$.uiTableFilter($('#sTable'), 'Maintenance', ['Health']);"><h4><%=result.countEntities(StateConstants.HEALTHSTATUS ,  "Maintenance")%></h4></div></td>
    <% 
    for (String datacenter : PaasContext.getListProperty("ctx.datacenters")) { 
        int count = result.countEntitiesLike(StateConstants.RACKID, datacenter);
        if (count == 0) {
            continue;
        }
    %>
        <td style="text-align:center"><b><%=datacenter%></b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), '<%=datacenter%>', ['Rack']);"><h4><%=count%></h4></div></td>
    <% } %>
    </tr></table>

	<% if (result.getResult().size() > 0) { %>
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr><th>Name</th><th>Asset</th><th>KVMs</th><th>OS</th>
    <th>Health</th><th>Status</th><th>Mfg</th>
    </tr></thead><tbody>
    <% for (Entity search : result.getResult()) {
       
        pageContext.setAttribute("entity", search);
    %>
        <tr valign=top ><td nowrap>
        <a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=search.get(StateConstants.RACKID)%>/<%=search.get(StateConstants.ASSETID)%>"><%=search.getName()%></a>
        <% if ("Maintenance".equalsIgnoreCase(search.get(StateConstants.HEALTHSTATUS))) { %>
            <i class="icon-thumbs-down"></i>
        <% } %>
        <% if (search.contains(StateConstants.TICKET)) { %>
            <span style="display:none">ticket</span>
            <% pageContext.setAttribute("ticket", search.get(StateConstants.TICKET)); %>
            <%@include file="helpers/ticket.jsp"%>
        <% } else { %>
            <span style="display:none">none</span>
        <% } %>
        </td>
        <td><%=search.get(StateConstants.ASSETID)%></td>
        <td><%=search.get("vmcount")%></td>
        <td><%=search.get(StateConstants.OSPROFILE)%></td>
        <td>
            <% if ("Healthy".equalsIgnoreCase(search.get(StateConstants.HEALTHSTATUS))) { %>
                    <span class="alert-success">Healthy</span>
            <% } else if (StringUtils.isBlank(search.get(StateConstants.HEALTHSTATUS))) { %>
                <span class="alert-info">Unknown</span>
            <% } else if ("OnProbation".equalsIgnoreCase(search.get(StateConstants.HEALTHSTATUS))) { %>
                <span class="alert-info">OnProbation</span>
            <% } else if ("Maintenance".equalsIgnoreCase(search.get(StateConstants.HEALTHSTATUS))) { %>
                <span class="alert-error">Maintenance</span>
            <% } %>
        </td>
        <td><% if ("NORMAL".equals(search.get(StateConstants.ADMINSTATUS))) { %>
                <span class="alert-success">NORMAL</span>
            <% } else if (search.contains(StateConstants.ADMINSTATUS)) { %>
                <span class="alert-error"><%=search.get(StateConstants.ADMINSTATUS)%></span>
            <% } %>
        </td>
        <td><%=search.get(StateConstants.MANUFACTURER)%></td>
        </tr>
    <% } %>
    </tbody></table>
    <% } else { %>
     	<div class="selectFilter">
     	 	<p class="info"> Select a filter above to display the results</p>
     	</div>
     <% } %>
    <script type="text/javascript">
    function filterContent(value) {
    	if (value.indexOf("all") >=0 ) {
    		window.location.href = "/reparo/search/servers/*?filter=all";
    	} else {
    		window.location.href = "/reparo/search/servers/*?filter="+value;    		
    	}
    	
    }
    $("#sTable").tablesorter();
    </script>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
