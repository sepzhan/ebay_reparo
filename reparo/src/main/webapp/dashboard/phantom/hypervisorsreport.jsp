<%@page import="java.util.*"%>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.opsview.OpsviewUtil" %>
<%@page import="com.ebay.cloud.reparo.opsview.monitors.MonitorConstants" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="hypervisorreport" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null ? null : it.getResult()));
if (result == null || result.getResult() == null) {
%>
    <b>The C3 hypervisors health report is not available.</b>
<% } else { %>
    <% 
        Entity metadata = result.getMetadata();
    	
        List<Entity> hosts = result.getResult();       
        out.write("<h3 style='display:inline'>C3 Hypervisors Health Report</h3>");
        out.write("<br/><br/>");
        
        Map<String, Integer> azmap = result.getMap("az", false, true);
        if (azmap != null && azmap.size() > 0) {
        %>
            <table class="table table-condensed table-nonfluid"><tbody>
            <tr valign=top><td><b>Availability Zones</b></td>
        <%
                TreeSet<String> sorted = new TreeSet(azmap.keySet());
                int num = 0;
                for (String key : sorted) {
                    Integer count = azmap.get(key);
                    num++;
                    if (num > 15) {
                        num = 1;
                    %>
                        </tr><tr valign=top><td></td>
                    <% } %>
                    <td style="text-align:center"><small><b><%=key%></b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), '<%=key%>', ['Availability Zone']);"><h4><%=count%></h4></div></td>
        <%
                }
        %>
            </tr></table>
            
        <% } 
        
        
        Map<String, Integer> errormap = result.getMap("errorlist", false, true);
        if (errormap != null && errormap.size() > 0) {
        %>
            <table class="table table-condensed table-nonfluid"><tbody>
            <tr valign=top><td><b>Errors</b></td>
        <%
                TreeSet<String> sorted = new TreeSet(errormap.keySet());
                int num = 0;
                for (String key : sorted) {
                    Integer count = errormap.get(key);
                    num++;
                    if (num > 15) {
                        num = 1;
                    %>
                        </tr><tr valign=top><td></td>
                    <% } %>
                    <td style="text-align:center"><small><b><%=key%></b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), '<%=key%>', ['Error(s)']);"><h4><%=count%></h4></div></td>
        <%
                }
        %>
            </tr></table>
            
        <% } 
        
        out.write("<h5 style='display:inline'>Recommended Actions</h5>");
        %>
        
        <table id="hTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
        <tr><th>Error</th><th>Action to be taken</th></tr></thead><tbody>
        
        <% 
    	for (Entity action : metadata.getChildren("actions")) {
      	%>
      	<tr><td><%=action.getType()%></td>
      	<td><%=action.getName()%></td></tr>
      	<% } %>        
        </tbody></table>
        
        <%
        out.write("<br/>");
        out.write("<h5 style='display:inline'>List of Hypervisors</h5>");
%>
        
        <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
        <tr><th>Fqdn</th><th>Availability Zone</th><th>Error(s)</th><th>Disabled Status</th></tr></thead><tbody>
        
        <% 
    	for (Entity host : hosts) {
      	%>
      	<tr><td><%=host.getName()%></td>
      	<td><%=host.get("az")%></td>
      	<td><%=host.get("errorlist")%></td>
      	<td><%=host.get("status")%></td></tr>
      	<% } %>        
        </tbody></table>
        
    <br style="clear:both"/>
    
    
<script type="text/javascript">
    $("#sTable").tablesorter();
    </script>
<% } %>
</div>
<%@include file="../../apifooter.jsp"%>
