<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="java.net.URLEncoder" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="inventorymanagement" />
</jsp:include>
<div class="resultdata">
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Inventory Management Tools
        </div>

		<div class="box-table">
			<div class="content-inner">
				<ul>
					<% if (PaasContext.getSetProperty("ih4ws.tools.accesslist").contains((String) request.getAttribute(LoginUtil.AUTH_COOKIE_NAME))) { %>
						<li style="margin-bottom: 8px;"><a href="uploadsheet.jsp">Upload Inventory Sheet WISB/WIRI</a></li>
					<% } %>
					<li style="margin-bottom: 8px;"><a href="partscheckin.jsp">Parts Check-in</a></li>
					<li style="margin-bottom: 8px;"><a href="partscheckout.jsp">Parts Check-out</a></li>
					<% if (PaasContext.getSetProperty("ih4ws.tools.accesslist").contains((String) request.getAttribute(LoginUtil.AUTH_COOKIE_NAME))) { %>
						<li style="margin-bottom: 8px;"><a href="vendormapping.jsp">Vendor - Manufacturer Parts Mapping</a></li>
					<% } %>
					<li style="margin-bottom: 8px;"><a href="partskumapping.jsp">Manufacturer Parts - Server SKU Mapping</a></li>
					<li style="margin-bottom: 8px;"><a href="assetcustomreport.jsp">Asset Custom Report</a></li>
					<li style="margin-bottom: 8px;"><a href="/reparo/inventorymanagement/customreport">Parts Custom Report</a></li>
					<% if (PaasContext.getSetProperty("ih4ws.tools.accesslist").contains((String) request.getAttribute(LoginUtil.AUTH_COOKIE_NAME))) { %>					
						<li style="margin-bottom: 8px;"><a href="bulkdeleteparts.jsp">Bulk Delete Parts</a></li>
						<li style="margin-bottom: 8px;"><a href="bulkupdateparts.jsp">Bulk Update Parts</a></li>
						<li style="margin-bottom: 8px;"><a href="clearinstalledinfo.jsp">Clear Installed Information</a></li>
						<!-- <li style="margin-bottom: 8px;"><a onclick="return confirm('Are you sure you want to clear the inventory DB?');" href="/reparo/inventorymanagement/cleardb">Clear Inventory DB</a></li> -->
					<% } %>
					<li style="margin-bottom: 8px;"><a href="/reparo/inventorymanagement/wirireport">Low Inventory Alerting</a></li>
				</ul>
			</div>

		</div>
	</div>       
</div>
<%@include file="../../apifooter.jsp"%>
