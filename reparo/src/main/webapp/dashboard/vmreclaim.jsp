<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@include file="../header.jsp"%>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null) ? null : it.getResult());
%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="vmreclaim" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2062661,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
//]]>
</script>
<div class="resultdata">
<% if (result == null) { %>
    <b>No VMs found/indexed.</b>
<% } else { %>
    <span style="float:right;font-size:.8em">
        Last Indexed: <%=DateUtil.format(result.getIndexTime())%>
    </span>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><b>Total</b><br/><div class="btn btn-small" onclick="filterContent('all');"><h4><%=result.getTotalNum()%></h4></div></td>
    </tr></tbody></table>



<% if (result.getResult().size() > 0) { %>
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr><th>Name</th><th>COS</th><th>Account</th>
        <th nowrap>OS Profile</th><th>Status</th><th>State</th>
        <th>Asset</th><th>App</th><th>Arch</th><th>Admin Notes</th></tr></thead><tbody>
    <% 
    
    for (Entity e : result.getResult()) { 
        pageContext.setAttribute("entity", e);
    %>
        <tr valign=top><td nowrap>
        <a href="/reparo/servers/<%=e.get(StateConstants.IP)%>?assetid=<%=e.get(StateConstants.ASSETID)%>&rackid=<%=e.get(StateConstants.RACKID)%>"><%=e.getName()%></a>
        </td>
        <td><%=StringUtils.defaultString(e.get(StateConstants.CLASS_OF_SERVICE))%></td>
        <td><%=StringUtils.defaultString(e.get(StateConstants.ACCOUNT_LABEL))%></td>
        <td><%=e.get(StateConstants.OSPROFILE)%></td>
        <td><% if ("NORMAL".equals(e.get(StateConstants.ADMINSTATUS))) { %>
                <span class="alert-success">NORMAL</span>
            <% } else if (e.contains(StateConstants.ADMINSTATUS)) { %>
                <span class="alert-error"><%=e.get(StateConstants.ADMINSTATUS)%></span>
            <% } %>
        </td>
        <td><%=e.get(StateConstants.ASSETSTATUS)%></td>
        <td><a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=e.get(StateConstants.RACKID)%>/<%=e.get(StateConstants.ASSETID)%>"><%=e.get(StateConstants.ASSETID)%></a></td>
        <td>
        <% if (e.contains(StateConstants.INSTANCE_ID)) { %>
            <a href="/reparo/serviceInstances/details/<%=e.get(StateConstants.INSTANCE_ID)%>"><%=e.get(StateConstants.APPSERVICE)%></a>
        <% } %>
        </td>
        <td><%=StringUtils.defaultString(e.get(StateConstants.ARCHITECTURE))%></td>
        <td>
        <% if (e.contains(StateConstants.ADMINNOTES)) { %>
            <%=e.get(StateConstants.ADMINNOTES)%>
        <% } %>
        </td>
        </tr>
    <% } %>
    </tbody></table>
 <% } %>
    <script type="text/javascript">
    function filterContent(value) {
    	if (value.indexOf("all") >=0 ) {
    		window.location.href = "/reparo/search/vms/*?filter=all";
    	} else {
    		window.location.href = "/reparo/search/vms/*?filter="+value;    		
    	}
    	
    }
    $("#sTable").tablesorter();
    </script>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
