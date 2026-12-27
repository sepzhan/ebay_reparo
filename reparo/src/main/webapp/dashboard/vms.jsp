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
    <jsp:param name="header" value="vms" />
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
    <%
    Entity metaData = result.getMetadata();
    String filter = it.getFilter();
    if (StringUtils.isNotBlank(filter)) {
        if (filter.indexOf("osprofile:") >= 0) {
            String[] filterSplit = filter.split(",");
            for (String filterString : filterSplit) {
                if (filter.indexOf("osprofile:") >= 0) {
                    filter = filter.substring(filter.indexOf("osprofile:")+11);
                }
            }
            
        }
    }
    %>
    <span style="float:right;font-size:.8em">
        Last Indexed: <%=DateUtil.format(result.getIndexTime())%>
    </span>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><b>Total VMs</b><br/><div class="btn btn-small" onclick="filterContent('all');"><h4><%=metaData.get("totalcount")%></h4></div></td>
    <% if (metaData.getChildren("cosProfiles") != null) { %>
        <% for (Entity cosProfile : metaData.getChildren("cosProfiles")) { %>
            <td style="text-align:center"><small><b><%=cosProfile.get("name")%></b></small><br/><div class="btn btn-small" onclick="filterContent('classOfService:=<%=cosProfile.get("name")%>');"><h4><%=cosProfile.get("count")%></h4></div></td>
        <% } %>
    <% } %>
    </tr></tbody></table>
<% if (metaData.getChildren("assetProfiles") != null) { %>
    <table class="table table-condensed table-nonfluid"><tbody>
       <tr valign=top><td><b>Status</b></td>
       <% for (Entity assetProfile : metaData.getChildren("assetProfiles")) { %>
            <td style="text-align:center"><small><b><%=assetProfile.get("name")%></b></small><br/><div class="btn btn-small" onclick="filterContent('assetstatus:=<%=assetProfile.get("name")%>');"><h4><%=assetProfile.get("count")%></h4></div></td>
        <% } %>
    </tr></tbody></table>
<% } %>
<% if (metaData.getChildren("osProfiles") != null) { %>
    <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b> OS Profile </b></td><td>
        <select id="osprofile" onchange="filterContent('osprofile:='+ this.options[selectedIndex].value);">
        <option value="all">All VMs [<%=metaData.get("totalcount")%>]</option>
        <% for (Entity osprofile : metaData.getChildren("osProfiles")) { %>
            <option value="<%=osprofile.get("name")%>" <%=(osprofile.get("name").equals(filter) ? "selected=\"selected\"" : "")%>><%=osprofile.get("name")%> [<%=osprofile.get("count")%>]</option>
        <% } %>
        </select>
    </td></tr></tbody></table>
<% } %>

<% if (result.getResult().size() > 0) { %>
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr><th>Name</th><th>COS</th><th>Account</th>
        <th nowrap>OS Profile</th><th>Status</th><th>State</th>
        <th>Asset</th><th>App</th><th>Arch</th></tr></thead><tbody>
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
