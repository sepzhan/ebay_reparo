<%@page import="com.ebay.cloud.reparo.test.TestManager" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="java.util.ArrayList" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.List" %>
<%@include file="/header.jsp"%>
<%
TestManager tm = TestManager.getInstance();
HashMap<String, Entity> result = tm.get_cmsresults();
HashMap<String, Integer> highlightmap = tm.get_highlightnumbers();
%>
<div class="container-fluid">
    <h3>Testing ODB vs CMS Results</h3>
    <% if (tm.isRunning()) { %>
        <b>Smoke tests are currently running...</b><br/>
        Refresh this page for status.<br/>
    <% } %>
	
	<div class="main">
     <% if (tm.isRunning() || tm.hasResults())  { %>
    <table id="sTable" class="table table-bordered table-striped table-condensed">
		<thead><tr><th>Test Name</th><th>Start Time</th><th>End Time</th><th>Status</th><th>Avg. Pass %</th><th>Comparison Result</th><th>Regression Result</th>
		<tbody>	

		<% if (result.containsKey("sku")) {
			Entity skuentity = result.get("sku");
		%>
		<tr valign=top>
			<td><%=StringUtils.defaultString(skuentity.getName())%></td>
			<td><%=StringUtils.defaultString(skuentity.get("starttime"))%></td>
			<td><%=StringUtils.defaultString(skuentity.get("endtime"))%></td>
			<td><%=StringUtils.defaultString(skuentity.get("status"))%></td>
			<td><%=StringUtils.defaultString(skuentity.get("percentage"))%>%</td>
			<td><a href="#" onclick="comparionresult('sku')">Sku and validate sku</a></td>
			<td><a href="/test/skuresult.html">Sku and validate sku</a></td>
			
		</tr>
		<% } %>
		
		<% if (result.containsKey("rack")) {
			Entity rackentity = result.get("rack");
		%>
		<tr valign=top>
			<td><%=StringUtils.defaultString(rackentity.getName())%></td>
			<td><%=StringUtils.defaultString(rackentity.get("starttime"))%></td>
			<td><%=StringUtils.defaultString(rackentity.get("endtime"))%></td>
			<td><%=StringUtils.defaultString(rackentity.get("status"))%></td>
			<td><%=StringUtils.defaultString(rackentity.get("percentage"))%>%</td>
			<td><a href="#" onclick="comparionresult('rack')">Racks, Assets and Switches</a></td>
			<td><a href="/test/rackresult.html">Racks, Assets and Switches</a></td>
			
		</tr>
		<% } %>
		
		<% if (result.containsKey("node")) {
			Entity nodeentity = result.get("node");
		%>
		<tr valign=top>
			<td><%=StringUtils.defaultString(nodeentity.getName())%></td>
			<td><%=StringUtils.defaultString(nodeentity.get("starttime"))%></td>
			<td><%=StringUtils.defaultString(nodeentity.get("endtime"))%></td>
			<td><%=StringUtils.defaultString(nodeentity.get("status"))%></td>
			<td><%=StringUtils.defaultString(nodeentity.get("percentage"))%>%</td>
			<td><a href="#" onclick="comparionresult('node')">Racks and Node Server</a></td>
			<td><a href="/test/noderesult.html">Racks and Node Server</a></td>
			
		</tr>
		<% } %>
		
		<% if (result.containsKey("app")) {
			Entity appentity = result.get("app");
		%>
		<tr valign=top>
			<td><%=StringUtils.defaultString(appentity.getName())%></td>
			<td><%=StringUtils.defaultString(appentity.get("starttime"))%></td>
			<td><%=StringUtils.defaultString(appentity.get("endtime"))%></td>
			<td><%=StringUtils.defaultString(appentity.get("status"))%></td>
			<td><%=StringUtils.defaultString(appentity.get("percentage"))%>%</td>
			<td><a href="#" onclick="comparionresult('app')">Environment, Applications and Service Instance</a></td>
			<td><a href="/test/appresult.html">Environment, Applications and Service Instance</a></td>
			
		</tr>
		<% } %>

		</tbody>
	</table>
	
	<b>Count of key field value differences/missing from CMS</b>
	<table id="dTable" class="table table-bordered table-striped table-condensed">
		<%for (Map.Entry entry : highlightmap.entrySet()) { %>
			<tr><th><%=entry.getKey() %></th><td><%=entry.getValue() %></td></tr>
		<% }%>
	</table>
	
	<b>CMS issue tracking</b>
	<table id="iTable" class="table table-bordered table-striped table-condensed">
		<tr><th>Jira/Issue</th><th>Description</th><th>Comments</th></tr>
		<tr><td><a href="https://jirap.corp.ebay.com/browse/SETOOLS-1596">SETOOLS-1596</a></td><td>CMS Asset.assetType is being set to 'esxserver' by TMA sync</td><td></td></tr>
		<tr><td><a href="https://jirap.corp.ebay.com/browse/COMP-244">COMP-244</a></td><td>C3/Jeff is creating AssetServers in CMS that have the same IP for their NodeServer and managementServer</td><td></td></tr>
		<tr><td><a href="https://jirap.corp.ebay.com/browse/COMP-231">COMP-231</a></td><td>Computes in CMS with duplicate resourceIds</td><td></td></tr>
		<tr><td>Reserved Resources</td><td>Moving Reserved resources from AssetServer to Asset</td><td>Thanga's plate</td></tr>
		<tr><td>ethmac</td><td>Differences in ethmac values in odb and cms</td><td>Thanga's plate</td></tr>
	</table>
	
	<% } %>
	</div>

    <% if (tm.isRunning() || tm.hasResults()) { 
    		if (result.containsKey("sku")){ 
    		Entity skuentity = result.get("sku");%>
    			<div class="sku" style="display: none;">
    				<b>Sku and validate sku Comparison Results</b>
        			<blockquote><pre> CMSSkuResult -  <%=skuentity.get("result") %></pre></blockquote>
        			<a href="#" onclick="comparionresult('main')">Return to main page</a>
        		</div>
        	<% } 
    		if (result.containsKey("rack")) { 
    		Entity rackentity = result.get("rack"); %>
    			<div class="rack" style="display: none;">
    				<b>Racks, Assets and Switches Comparison Results</b>
        			<blockquote><pre> CMSRackResult -  <%=rackentity.get("result") %></pre></blockquote>
        			<a href="#" onclick="comparionresult('main')">Return to main page</a>
        		</div>
        	<% } 
    		if (result.containsKey("node")) { 
       		Entity nodeentity = result.get("node"); %>
       			<div class="node" style="display: none;">
       				<b>Racks and Node Server Comparison Results</b>
           			<blockquote><pre> CMSRackResult -  <%=nodeentity.get("result") %></pre></blockquote>
           			<a href="#" onclick="comparionresult('main')">Return to main page</a>
           		</div>
           	<% } 
    		if (result.containsKey("app")) { 
       		Entity appentity = result.get("app"); %>
       			<div class="app" style="display: none;">
       				<b>Environment, Applications and Service Instance Comparison Results</b>
           			<blockquote><pre> CMSRackResult -  <%=appentity.get("result") %></pre></blockquote>
           			<a href="#" onclick="comparionresult('main')">Return to main page</a>
           		</div>
           	<% } 
     } %>

<%@include file="/footer.jsp"%>
</div>
</body>
</html>
<script type="text/javascript">
	function comparionresult(val) {
		$(".main").hide();
		
		if(val.indexOf("sku") != -1) {
			$(".sku").show();
		}
		if(val.indexOf("rack") != -1) {
			$(".rack").show();
		}
		
		if(val.indexOf("node") != -1) {
			$(".node").show();
		}
		
		if(val.indexOf("app") != -1) {
			$(".app").show();
		}
		
		if(val.indexOf("main") != -1) {
			location.reload();
		}
	}
</script>
