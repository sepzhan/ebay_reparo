<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null) ? null : it.getResult());
%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="kvms" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2062660,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
//]]>
</script>
<div class="resultdata">
<% if (result == null) { %>
    <b>No KVMs found.</b>
<% } else { %>
    <% Entity metaData = result.getMetadata(); %>
    <span style="float:right;font-size:.8em">
        Last Indexed: <%=DateUtil.format(result.getIndexTime())%>
    </span>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
        <td style="text-align:center"><b>Total KVMs</b><br/><div class="btn btn-small" onclick="filterContent('all');"><h4><%=metaData.get("totalcount")%></h4></div></td>
    <% if (metaData.getChildren("cosProfiles") != null) { %>
        <% for (Entity cosProfile : metaData.getChildren("cosProfiles")) { %>
            <td style="text-align:center"><b><%=cosProfile.get("name")%></b><br/><div class="btn btn-small" onclick="filterContent('classOfService:=%22<%=cosProfile.get("name")%>%22');"><h4><%=cosProfile.get("count")%></h4></div></td>
        <% } %>
    <% } %>
    </tr></tbody></table>
    <% if (result.getResult().size() > 0) { %>
        <%
        Map<String, Integer> statusmap = result.getMap(StateConstants.STATUS, false, false);
        if (statusmap != null && statusmap.size() > 0) {
        %>
            <table class="table table-condensed table-nonfluid"><tbody>
            <tr valign=top><td><b>Status</b></td>
        <%
            TreeSet<String> sorted = new TreeSet(statusmap.keySet());
            for (String key : sorted) {
        %>
                <td style="text-align:center"><small><b><%=key%></b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), '<%=key%>', ['Status']);"><h4><%=statusmap.get(key)%></h4></div></td>
            <% } %>
            </tr></table>
        <% } %>
        <%
        Map<String, Integer> regionmap = result.getMap(StateConstants.REGION, false, false);
        if (regionmap != null && regionmap.size() > 0) {
        %>
            <table class="table table-condensed table-nonfluid"><tbody>
            <tr valign=top><td><b>Regions</b></td>
        <%
            TreeSet<String> sorted = new TreeSet(regionmap.keySet());
            for (String key : sorted) {
        %>
                <td style="text-align:center"><small><b><%=key%></b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), '<%=key%>', ['Region']);"><h4><%=regionmap.get(key)%></h4></div></td>
            <% } %>
            </tr></table>
        <% } %>
        <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>    
        <tr><th>KVM IP</th>
        <th>Hypervisor</th>
        <th>Asset</th>    
        <th>Username</th>
        <th>COS</th>
        <th>Region</th>
        <th>Nova Name</th>    
        <th>Status</th>    
        <th>VCPU</th>    
        </tr></thead><tbody>
        <% for (Entity entity : result.getResult()) { %>
            <tr valign=top>
                <td><a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=ServletUtils.urlEncode(entity.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(entity.get(StateConstants.ASSETID))%>"><%=entity.get(StateConstants.SERVERIP)%></a></td>
                <td nowrap><%=entity.get(StateConstants.SERVERNAME)%></td>
                <td><a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=ServletUtils.urlEncode(entity.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(entity.get(StateConstants.ASSETID))%>"><%=entity.get(StateConstants.ASSETID)%></a></td>            
                <td><%=entity.get(StateConstants.USERNAME)%></td>
                <td><%=entity.get(StateConstants.CLASS_OF_SERVICE)%></td>
                <td><%=StringUtils.defaultString(entity.get(StateConstants.REGION))%></td>
                <td><%=entity.get(StateConstants.NOVASERVERNAME)%></td>
                <td><%=entity.get(StateConstants.STATUS)%></td>
                <td><%=entity.get(StateConstants.VCPU)%></td>                        
            </tr>
        <% } %>
        <% if (result.getTotalNum() == 0) { %>
            <tr><td colspan=5><b>No KVMs indexed.</b></td></tr>
        <% } %>
        </tbody>
        </table>
        <script type="text/javascript">
        $("#sTable").tablesorter();
        </script>
    <% } else { %>
        <div class="selectFilter">
            <p class="info"> Select a filter above to display the results</p>
        </div>
    <% } %>
    <script type="text/javascript">
    function filterContent(value) {
        if (value.indexOf("all") >=0 ) {
            window.location.href = "/reparo/search/kvms/*?filter=all";
        } else {
            window.location.href = "/reparo/search/kvms/*?filter="+value;
        }
    }
    </script>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
